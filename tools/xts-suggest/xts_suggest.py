#!/usr/bin/env python3
# Copyright 2026 Google LLC
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

import argparse
import concurrent.futures
import json
import os
import re
import shutil
import subprocess
import sys
SUPPORTED_EXTENSIONS = ('.java', '.kt')

def get_git_info():
    try:
        any_changes_result = subprocess.run(
            ['git', 'diff', 'HEAD', '--name-only'],
            capture_output=True,
            text=True,
            check=True
        )
        has_changes = bool(any_changes_result.stdout.strip())

        root_result = subprocess.run(
            ['git', 'rev-parse', '--show-toplevel'],
            capture_output=True,
            text=True,
            check=True
        )
        git_root = root_result.stdout.strip()

        if not has_changes:
            return "", git_root, False

        pathspecs = [f':(top)*{ext}' for ext in SUPPORTED_EXTENSIONS]
        diff_result = subprocess.run(
            ['git', 'diff', 'HEAD', '-U100000', '--'] + pathspecs,
            capture_output=True,
            text=True,
            check=True
        )
        return diff_result.stdout, git_root, True
    except subprocess.CalledProcessError as e:
        print(f"Error getting git info: {e}", file=sys.stderr)
        sys.exit(1)

def find_android_root(start_dir):
    top = os.environ.get('ANDROID_BUILD_TOP')
    if top and os.path.exists(top):
        return os.path.abspath(top)

    curr = os.path.abspath(start_dir)
    while curr != '/':
        if os.path.exists(os.path.join(curr, '.repo')):
            return curr
        curr = os.path.dirname(curr)
    return None

def validate_environment(mock_response=False):
    if not shutil.which('git'):
        print("Error: 'git' command not found. Please install git.", file=sys.stderr)
        sys.exit(1)

    try:
        subprocess.run(['git', 'rev-parse', '--is-inside-work-tree'],
                       capture_output=True, check=True)
    except subprocess.CalledProcessError:
        print("Error: Not inside a git repository.", file=sys.stderr)
        sys.exit(1)

    if not mock_response and not shutil.which('stubby'):
        print("Error: 'stubby' command not found. Stubby is required to call TargetedTestsService.", file=sys.stderr)
        sys.exit(1)

    atest_available = shutil.which('atest') is not None
    return atest_available

def extract_package(abs_file_path, verbose=False):
    try:
        with open(abs_file_path, 'r', encoding='utf-8') as f:
            for line in f:
                line = line.strip()
                match = re.match(r'^package\s+([a-zA-Z0-9._]+);?$', line)
                if match:
                    return match.group(1).strip()
    except Exception as e:
        if verbose:
            print(f"Warning: Could not read package from {abs_file_path}: {e}", file=sys.stderr)
    return None

def calculate_relevance(file_name, test_signature, package_name=None):
    score = 1
    base_name = os.path.basename(file_name)
    class_name, _ = os.path.splitext(base_name)
    if class_name.lower() in test_signature.lower():
        score += 2
    if package_name and package_name.lower() in test_signature.lower():
        score += 1
    return score

def parse_diff(diff_text):
    requests = []
    current_request = None

    lines = diff_text.splitlines()
    i = 0
    while i < len(lines):
        line = lines[i]
        if line.startswith('diff --git'):
            if current_request:
                requests.append(current_request)

            match = re.match(r'diff --git a/(.*) b/(.*)', line)
            file_path = match.group(2) if match else "unknown"

            if file_path == "/dev/null" or file_path == "unknown":
                current_request = None
                i += 1
                while i < len(lines) and not lines[i].startswith('diff --git'):
                    i += 1
                continue

            current_request = {
                'file_path': file_path,
                'contents': []
            }
            i += 1
            while i < len(lines) and not lines[i].startswith('@@') and not lines[i].startswith('diff --git'):
                i += 1
            continue

        if line.startswith('@@'):
            i += 1
            hunk_contents = []
            state = 'NONE'  # 'CONTEXT', 'CHANGE', 'NONE'
            current_block = None

            def commit_block():
                nonlocal current_block, state
                if current_block:
                    hunk_contents.append(current_block)
                    current_block = None
                state = 'NONE'

            while i < len(lines) and not lines[i].startswith('diff --git') and not lines[i].startswith('@@'):
                hunk_line = lines[i]

                if hunk_line.startswith(' '):
                    if state != 'CONTEXT':
                        commit_block()
                        state = 'CONTEXT'
                        current_block = {'diff_abs': [], 'diff_as': [], 'diff_bs': []}
                    current_block['diff_abs'].append(hunk_line[1:])
                elif hunk_line.startswith('-') and not hunk_line.startswith('---'):
                    if state != 'CHANGE':
                        commit_block()
                        state = 'CHANGE'
                        current_block = {'diff_abs': [], 'diff_as': [], 'diff_bs': []}
                    current_block['diff_as'].append(hunk_line[1:])
                elif hunk_line.startswith('+') and not hunk_line.startswith('+++'):
                    if state != 'CHANGE':
                        commit_block()
                        state = 'CHANGE'
                        current_block = {'diff_abs': [], 'diff_as': [], 'diff_bs': []}
                    current_block['diff_bs'].append(hunk_line[1:])
                i += 1

            commit_block()
            if current_request is not None:
                current_request['contents'].extend(hunk_contents)
            continue

        i += 1

    if current_request:
        requests.append(current_request)

    return requests

def construct_text_proto(req, branch):
    lines = []
    lines.append(f'file_path: "{req["file_path"]}"')
    if branch:
        lines.append(f'branch: "{branch}"')
    for content in req['contents']:
        lines.append('contents {')
        for line in content['diff_abs']:
            lines.append(f'  diff_abs: {json.dumps(line)}')
        for line in content['diff_as']:
            lines.append(f'  diff_as: {json.dumps(line)}')
        for line in content['diff_bs']:
            lines.append(f'  diff_bs: {json.dumps(line)}')
        lines.append('}')
    return '\n'.join(lines)

def call_stubby(service, text_proto):
    cmd = [
        'stubby', 'call',
        '--output_json',
        service,
        'tooltopia.ctsm.TargetedTestsService.GetTestsByFileDiffs'
    ]
    try:
        result = subprocess.run(
            cmd,
            input=text_proto,
            capture_output=True,
            text=True,
            check=True
        )
        return json.loads(result.stdout)
    except subprocess.CalledProcessError as e:
        print(f"Error calling stubby: {e}", file=sys.stderr)
        print(f"Stderr: {e.stderr}", file=sys.stderr)
        return None
    except json.JSONDecodeError as e:
        print(f"Error decoding JSON response: {e}", file=sys.stderr)
        return None

def parse_response(response_json):
    suggestions = {}
    module_test_cases = response_json.get('module_test_cases') or response_json.get('moduleTestCases')
    if not module_test_cases:
        return suggestions

    if isinstance(module_test_cases, dict):
        for module, test_case_list in module_test_cases.items():
            signatures = test_case_list.get('test_signatures') or test_case_list.get('testSignatures') or []
            suggestions[module] = list(set(signatures))
    elif isinstance(module_test_cases, list):
        for entry in module_test_cases:
            if isinstance(entry, dict):
                module = entry.get('key')
                test_case_list = entry.get('value')
                if module and isinstance(test_case_list, dict):
                    signatures = test_case_list.get('test_signatures') or test_case_list.get('testSignatures') or []
                    suggestions[module] = list(set(signatures))
    return suggestions



def main():
    parser = argparse.ArgumentParser(description="xts-suggest prototype")
    parser.add_argument('--limit', type=int, default=5, help="Limit the number of suggested tests")
    parser.add_argument('--service', type=str, default='blade:targeted-tests-service-prod', help="Stubby service address")
    parser.add_argument('--branch', type=str, default='git_main', help="Branch name (default: git_main)")
    parser.add_argument('--mock-response', action='store_true', help="Use mock response for testing")
    parser.add_argument('--verbose', action='store_true', help="Print verbose debug info")
    parser.add_argument('-y', '--yes', action='store_true', help="Run suggested tests without prompting")
    args = parser.parse_args()

    atest_available = validate_environment(args.mock_response)

    diff_text, git_root, has_changes = get_git_info()
    if not has_changes:
        print("No local changes detected.")
        return

    if not diff_text:
        print("No supported files changed (only Java/Kotlin files are currently supported for test suggestion).")
        return

    android_root = find_android_root(os.getcwd())
    path_prefix = ""
    if android_root and git_root.startswith(android_root):
        rel_path = os.path.relpath(git_root, android_root)
        if rel_path != '.':
            path_prefix = rel_path

    requests = parse_diff(diff_text)

    # Filter requests by supported extensions
    filtered_requests = [
        r for r in requests
        if r['file_path'].endswith(SUPPORTED_EXTENSIONS)
    ]

    if not filtered_requests:
        print("No supported files changed (only Java/Kotlin files are currently supported for test suggestion).")
        return

    all_suggestions = []

    def process_request(req):
        abs_path = os.path.join(git_root, req['file_path'])
        package_name = extract_package(abs_path, args.verbose)
        display_path = req['file_path']
        if path_prefix:
            display_path = os.path.join(path_prefix, req['file_path'])

        if args.verbose:
            print(f"Analyzing local diff in '{display_path}'...")

        text_proto = construct_text_proto(req, args.branch)
        if args.verbose:
            print("--- Request Proto ---")
            print(text_proto)
            print("---------------------")

        if args.mock_response:
            response_json = {
                "module_test_cases": {
                    "CtsAppTestCases": {
                        "test_signatures": [
                            "android.app.cts.RemoteActionTest#testParcel",
                            "android.app.cts.OtherAppTest"
                        ]
                    },
                    "CtsNetTestCases": {
                        "test_signatures": [
                            "android.net.cts.ConnectivityManagerTest#testNetworkCallback"
                        ]
                    }
                }
            }
        else:
            response_json = call_stubby(args.service, text_proto)

        if args.verbose:
            print(f"--- Response JSON for {display_path} ---")
            print(json.dumps(response_json, indent=2))
            print("---------------------")

        return display_path, response_json, package_name

    # Run Stubby calls in parallel
    with concurrent.futures.ThreadPoolExecutor() as executor:
        future_to_req = {
            executor.submit(process_request, req): req
            for req in filtered_requests
        }

        for req in filtered_requests:
            for future, r in future_to_req.items():
                if r == req:
                    try:
                        display_path, response_json, package_name = future.result()
                        if response_json:
                            suggestions = parse_response(response_json)
                            for module, signatures in suggestions.items():
                                for sig in signatures:
                                    score = calculate_relevance(display_path, sig, package_name)
                                    all_suggestions.append((score, f"{module}:{sig}"))
                    except Exception as exc:
                        print(f"Error analyzing {display_path}: {exc}", file=sys.stderr)
                    break

    if not all_suggestions:
        print("No relevant tests found.")
        return

    # Deduplicate while preserving highest score
    unique_suggestions = {}
    for score, test in all_suggestions:
        if test not in unique_suggestions or score > unique_suggestions[test]:
            unique_suggestions[test] = score

    # Sort by score descending, then by test name ascending
    sorted_tests = sorted(
        unique_suggestions.keys(),
        key=lambda t: (-unique_suggestions[t], t)
    )

    suggested_tests = sorted_tests[:args.limit]
    if suggested_tests:
        cmd = f"atest {' '.join(suggested_tests)}"
        print(f"\nSuggested command:\n{cmd}")
        if len(sorted_tests) > args.limit:
            print(f"... and {len(sorted_tests) - args.limit} more tests (use --limit to see more)")

        if atest_available:
            if args.yes:
                print(f"Executing: {cmd}")
                subprocess.run(cmd, shell=True)
            elif sys.stdin.isatty():
                try:
                    response = input("\nRun these tests now? [Y/n]: ").strip().lower()
                    if response in ('', 'y', 'yes'):
                        print(f"Executing: {cmd}")
                        subprocess.run(cmd, shell=True)
                except (KeyboardInterrupt, EOFError):
                    print("\nCancelled.")
            else:
                print("\nNote: Non-interactive shell and no --yes flag. Use --yes to run tests automatically.")
        else:
            print("\nNote: 'atest' is not available in your PATH. Please run this command in an Android build environment.")
    else:
        print("No tests to suggest.")

if __name__ == '__main__':
    main()
