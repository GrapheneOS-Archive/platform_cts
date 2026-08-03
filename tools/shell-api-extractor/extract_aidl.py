#!/usr/bin/env python3
# Copyright (C) 2026 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

import os
import sys
import re
import json
import argparse
import signal

PRIMITIVE_JVM_TYPES = {
    "boolean": "Z",
    "byte": "B",
    "char": "C",
    "short": "S",
    "int": "I",
    "long": "J",
    "float": "F",
    "double": "D",
    "void": "V",
}
PRIMITIVE_TYPES = set(PRIMITIVE_JVM_TYPES.keys())

JAVA_LANG_CLASSES = {
    "String", "Object", "Integer", "Long", "Boolean", "Float", "Double",
    "Byte", "Short", "Character", "CharSequence", "Exception", "Throwable",
    "Class", "Thread", "Runnable",
}

JAVA_UTIL_CLASSES = {
    "List", "Map", "Set", "ArrayList", "HashMap", "HashSet", "Collection", "UUID",
    "Consumer", "Supplier", "Function", "BiConsumer", "BiFunction", "Predicate",
}

def strip_comments(content):
    content = re.sub(r'//.*', '', content)
    content = re.sub(r'/\*.*?\*/', '', content, flags=re.DOTALL)
    return content

def extract_block(content, start_search_idx):
    start_idx = content.find("{", start_search_idx)
    if start_idx == -1:
        return None
    brace_count = 1
    idx = start_idx + 1
    body_chars = []
    while idx < len(content) and brace_count > 0:
        char = content[idx]
        if char == '{':
            brace_count += 1
        elif char == '}':
            brace_count -= 1
        if brace_count > 0:
            body_chars.append(char)
        idx += 1
    return "".join(body_chars)

def strip_type_annotations(type_str):
    type_str = re.sub(r'@\w+(?:\([^)]*\))?\s+', '', type_str).strip()
    type_str = re.sub(r'\b(final|in|out|inout)\s+', '', type_str).strip()
    return type_str

def split_by_comma(text, open_chars="<[(", close_chars=">])"):
    if not text.strip():
        return []
    items = []
    current = []
    depth = 0
    for char in text:
        if char == ',' and depth == 0:
            items.append("".join(current).strip())
            current = []
        else:
            if char in open_chars:
                depth += 1
            elif char in close_chars:
                depth -= 1
            current.append(char)
    if current:
        items.append("".join(current).strip())
    return items

def resolve_base_fqn(type_str, package, imports):
    parts = type_str.split(".")
    outer_simple = parts[0]
    rest_inner = parts[1:]

    outer_fqn = None
    if outer_simple and outer_simple[0].islower():
        outer_fqn = type_str
        rest_inner = []
    elif outer_simple in JAVA_LANG_CLASSES:
        outer_fqn = "java.lang." + outer_simple
    elif outer_simple in JAVA_UTIL_CLASSES:
        outer_fqn = "java.util." + outer_simple
    else:
        for imp in imports:
            if imp.endswith("." + outer_simple):
                outer_fqn = imp
                break
        if not outer_fqn:
            outer_fqn = (package + "." + outer_simple) if package else outer_simple

    if rest_inner:
        return outer_fqn + "." + ".".join(rest_inner)
    return outer_fqn

def find_aidl_and_java_files(root_dir):
    exclude_dirs = ["out", "prebuilts", ".git"]
    aidl_files = []
    java_files = []
    for root, dirs, files in os.walk(root_dir):
        dirs[:] = [d for d in dirs if d not in exclude_dirs]
        for file in files:
            if file.endswith(".aidl"):
                aidl_files.append(os.path.join(root, file))
            elif file.endswith(".java") and not (root.endswith("test") or root.endswith("tests")):
                java_files.append(os.path.join(root, file))
    return aidl_files, java_files

def parse_aidl_interfaces(aidl_files):
    aidl_interfaces = {}
    simple_to_fqns = {}
    for filepath in aidl_files:
        try:
            with open(filepath, 'r', errors='ignore') as f:
                content = f.read()
            pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
            pkg = pkg_match.group(1) if pkg_match else ""
            imports = re.findall(r'import\s+(?:static\s+)?([\w.*]+)\s*;', content)

            iface_match = re.search(r'(?:oneway\s+)?interface\s+(I\w+)', content)
            if not iface_match:
                continue
            iface_name = iface_match.group(1)
            fqn = f"{pkg}.{iface_name}" if pkg else iface_name

            body = extract_block(content, iface_match.end())
            if body is None:
                continue

            # Remove comments from body
            body_clean = strip_comments(body)

            methods = []
            method_matches = re.finditer(r'(?:@\w+(?:\([^)]*\))?\s+)*(?:oneway\s+)?([\w.<>\[\]]+)\s+(\w+)\s*\(([^)]*)\)\s*;', body_clean)
            keywords_to_ignore = {"if", "while", "for", "switch", "catch", "return", "new", "throw", "const", "in", "out", "inout", "oneway"}
            for match in method_matches:
                ret_type = match.group(1)
                m_name = match.group(2)
                params_str = match.group(3)
                if m_name not in keywords_to_ignore and ret_type not in {"package", "import"}:
                    param_types = parse_params_list(params_str)
                    resolved_params = [resolve_fqn_type(t, pkg, imports) for t in param_types]
                    methods.append({
                        "name": m_name,
                        "params_str": params_str,
                        "parameters": resolved_params,
                        "signature": format_method_signature(m_name, params_str, pkg, imports)
                    })

            aidl_interfaces[fqn] = {
                "methods": methods,
                "simple_name": iface_name,
                "package": pkg
            }
            if iface_name not in simple_to_fqns:
                simple_to_fqns[iface_name] = []
            simple_to_fqns[iface_name].append(fqn)
        except Exception as e:
            pass
    return aidl_interfaces, simple_to_fqns

def format_jvm_class(fqn):
    parts = fqn.split(".")
    res = []
    seen_class = False
    for part in parts:
        if part and part[0].isupper():
            if not seen_class:
                if res:
                    res.append("/")
                res.append(part)
                seen_class = True
            else:
                res.append("$")
                res.append(part)
        else:
            if res:
                res.append("/")
            res.append(part)
    return "".join(res)

def to_jvm_type(type_str, package, imports):
    type_str = strip_type_annotations(type_str)

    array_dim = 0
    while type_str.endswith("[]"):
        array_dim += 1
        type_str = type_str[:-2].strip()
    if type_str.endswith("..."):
        array_dim += 1
        type_str = type_str[:-3].strip()

    if '<' in type_str:
        type_str = re.sub(r'<.*>', '', type_str).strip()

    if type_str in PRIMITIVE_JVM_TYPES:
        return "[" * array_dim + PRIMITIVE_JVM_TYPES[type_str]

    full_name = resolve_base_fqn(type_str, package, imports)
    desc = "L" + format_jvm_class(full_name) + ";"
    return "[" * array_dim + desc

def parse_params_list(params_str):
    if not params_str.strip():
        return []
    params = split_by_comma(params_str)
    types = []
    for param in params:
        cleaned = strip_type_annotations(param)
        parts = cleaned.rsplit(maxsplit=1)
        if len(parts) >= 2:
            types.append(parts[0])
        elif len(parts) == 1:
            types.append(parts[0])
    return types

def resolve_fqn_type(type_str, package, imports):
    type_str = strip_type_annotations(type_str)

    if not type_str:
        return ""

    if '<' in type_str and type_str.endswith('>'):
        idx = type_str.find('<')
        base_type = type_str[:idx].strip()
        gen_args_str = type_str[idx+1:-1].strip()
        resolved_base = resolve_fqn_type(base_type, package, imports)
        resolved_args = [resolve_fqn_type(arg, package, imports) for arg in split_by_comma(gen_args_str)]
        return f"{resolved_base}<{', '.join(resolved_args)}>"

    array_suffix = ""
    while type_str.endswith("[]"):
        array_suffix += "[]"
        type_str = type_str[:-2].strip()
    if type_str.endswith("..."):
        array_suffix += "[]"
        type_str = type_str[:-3].strip()

    if type_str in PRIMITIVE_TYPES:
        return type_str + array_suffix

    full_name = resolve_base_fqn(type_str, package, imports)
    return full_name + array_suffix

def format_method_signature(method_name, params_str, package, imports):
    param_types = parse_params_list(params_str)
    resolved_types = [resolve_fqn_type(t, package, imports) for t in param_types]
    return f"{method_name}({', '.join(resolved_types)})"

def get_jvm_descriptor(return_type, params_str, package, imports):
    param_types = parse_params_list(params_str)
    param_descs = [to_jvm_type(t, package, imports) for t in param_types]
    ret_desc = to_jvm_type(return_type, package, imports)
    return f"({''.join(param_descs)}){ret_desc}"

def analyze_manager_class(filepath, aidl_interfaces, simple_to_fqns, aidl_map):
    try:
        with open(filepath, 'r', errors='ignore') as f:
            content = f.read()

        pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
        package = pkg_match.group(1) if pkg_match else ""
        class_name = os.path.basename(filepath).replace(".java", "")
        manager_fqn = f"{package}.{class_name}" if package else class_name

        imports = re.findall(r'import\s+(?:static\s+)?([\w.*]+)\s*;', content)

        associated_ifaces = set()

        # 1. From imports
        for imp in imports:
            if imp in aidl_interfaces:
                associated_ifaces.add(imp)
            else:
                simple = imp.split(".")[-1]
                if simple in simple_to_fqns:
                    for fqn in simple_to_fqns[simple]:
                        associated_ifaces.add(fqn)

        # 2. From fields
        field_matches = re.findall(r'\b(I[A-Z]\w*)\b\s+(\w+)\s*;', content)
        for iface_simple, var_name in field_matches:
            if iface_simple in simple_to_fqns:
                for fqn in simple_to_fqns[iface_simple]:
                    associated_ifaces.add(fqn)

        # 3. Heuristic naming
        target_iface_name = "I" + class_name
        if target_iface_name in simple_to_fqns:
            for fqn in simple_to_fqns[target_iface_name]:
                associated_ifaces.add(fqn)

        if not associated_ifaces:
            return

        method_pattern = re.compile(
            r'((?:@\w+(?:\([^)]*\))?\s+)*(?:public|protected|private|static|final|synchronized|\s)+)([\w.<>\[\]]+)\s+(\w+)\s*\(([^)]*)\)\s*(?:throws\s+[\w.,\s]+)?\s*\{'
        )

        for match in method_pattern.finditer(content):
            modifiers_and_annotations = match.group(1)
            return_type = match.group(2)
            method_name = match.group(3)
            params_str = match.group(4)

            if method_name == class_name or method_name in {"if", "while", "for", "switch", "catch"}:
                continue

            is_public_or_system = ("public" in modifiers_and_annotations or
                                   "@SystemApi" in modifiers_and_annotations or
                                   "@TestApi" in modifiers_and_annotations)

            start_idx = match.end() - 1
            body = extract_block(content, start_idx)
            if body is None:
                continue
            body_clean = strip_comments(body)

            manager_sig = format_method_signature(method_name, params_str, package, imports)
            manager_params = [resolve_fqn_type(t, package, imports) for t in parse_params_list(params_str)]

            for iface_fqn in associated_ifaces:
                iface_info = aidl_interfaces[iface_fqn]
                aidl_pkg = iface_info["package"]
                aidl_cls = iface_info["simple_name"]
                for aidl_method in iface_info["methods"]:
                    if re.search(r'\b' + aidl_method["name"] + r'\s*\(', body_clean):
                        same_name_iface_methods = [m for m in iface_info["methods"] if m["name"] == aidl_method["name"]]
                        aidl_sig = aidl_method["signature"]
                        if len(same_name_iface_methods) > 1:
                            if aidl_sig != manager_sig:
                                continue

                        if aidl_pkg not in aidl_map:
                            aidl_map[aidl_pkg] = {}
                        if aidl_cls not in aidl_map[aidl_pkg]:
                            aidl_map[aidl_pkg][aidl_cls] = {}

                        existing = aidl_map[aidl_pkg][aidl_cls].get(aidl_sig)
                        should_update = False
                        if not existing:
                            should_update = True
                        else:
                            existing_mapped = existing.get("mapped_api", {})
                            existing_sig = f'{existing_mapped.get("method", "")}({", ".join(existing_mapped.get("parameters", []))})'
                            if method_name == aidl_method["name"] and existing_sig != manager_sig:
                                should_update = True
                            elif is_public_or_system and existing.get("is_public") == False:
                                should_update = True

                        if should_update:
                            aidl_map[aidl_pkg][aidl_cls][aidl_sig] = {
                                "method": aidl_method["name"],
                                "parameters": aidl_method["parameters"],
                                "mapped_api": {
                                    "package": package,
                                    "class": class_name,
                                    "method": method_name,
                                    "parameters": manager_params
                                },
                                "is_public": is_public_or_system
                            }
    except Exception as e:
        pass

def main():
    if hasattr(signal, "SIGPIPE"):
        signal.signal(signal.SIGPIPE, signal.SIG_DFL)

    parser = argparse.ArgumentParser(description="Extract AIDL interface calls to Manager API mappings.")
    parser.add_argument("--root", help="Android build top directory (defaults to ANDROID_BUILD_TOP env or current dir).")
    args = parser.parse_args()

    root_dir = args.root or os.environ.get("ANDROID_BUILD_TOP") or os.getcwd()

    print(f"Scanning for AIDL and Java files in {root_dir}...", file=sys.stderr)
    aidl_files, java_files = find_aidl_and_java_files(root_dir)
    print(f"Found {len(aidl_files)} AIDL files and {len(java_files)} Java files.", file=sys.stderr)

    aidl_interfaces, simple_to_fqns = parse_aidl_interfaces(aidl_files)
    print(f"Parsed {len(aidl_interfaces)} AIDL interfaces.", file=sys.stderr)

    manager_files = [f for f in java_files if os.path.basename(f).endswith("Manager.java")]
    print(f"Analyzing {len(manager_files)} Manager classes...", file=sys.stderr)

    aidl_map = {}
    for filepath in manager_files:
        analyze_manager_class(filepath, aidl_interfaces, simple_to_fqns, aidl_map)

    for aidl_pkg, classes in aidl_map.items():
        for aidl_cls, methods in classes.items():
            for aidl_sig, data in list(methods.items()):
                data.pop("is_public", None)

    print(json.dumps(aidl_map, indent=2))

if __name__ == "__main__":
    main()
