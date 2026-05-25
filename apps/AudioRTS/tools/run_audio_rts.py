import argparse
import logging
import os
import subprocess
import sys
import tempfile

# Disable writing bytecode (.pyc) to keep the source tree clean
sys.dont_write_bytecode = True


def discover_tests(tests_dir):
  """Recursively discovers all test scripts under the tests directory."""
  discovered_tests = []
  if not os.path.isdir(tests_dir):
    return discovered_tests
  for root, _, files in os.walk(tests_dir):
    for file in files:
      if file.startswith("test_") and file.endswith(".py"):
        # Store the relative path from tests_dir
        relative_path = os.path.relpath(os.path.join(root, file), tests_dir)
        discovered_tests.append(relative_path)
  discovered_tests.sort()
  return discovered_tests


def run_command(cmd, log_file=None):
  """Executes a subprocess command, directing stdout/stderr to a file if provided."""
  if log_file:
    with open(log_file, "w") as fp:
      fp.write(f"Running command: {" ".join(cmd)}\n")
      fp.write("=" * 80 + "\n\n")
      fp.flush()
      result = subprocess.run(
          cmd, stdout=fp, stderr=subprocess.STDOUT, check=False
      )
  else:
    result = subprocess.run(cmd, capture_output=True, text=True, check=False)
  return result.returncode


def main():
  """Master execution runner for Audio RTS automated tests."""
  parser = argparse.ArgumentParser(
      description="Run Audio RTS automated tests sequentially."
  )
  parser.add_argument(
      "-c",
      "--config",
      required=True,
      help="Path to Mobly YAML configuration file.",
  )
  parser.add_argument(
      "--tests",
      help=(
          "Comma-separated list of specific tests to run. Ex: 'test_audio_aec'"
      ),
  )
  args = parser.parse_args()

  logging.basicConfig(
      level=logging.INFO, format="%(asctime)s - %(levelname)s - %(message)s"
  )

  # Resolve config against live workspace if running via 'blaze run'
  work_dir = os.environ.get("BUILD_WORKING_DIRECTORY")
  config_path = args.config
  if not os.path.isabs(config_path):
    if work_dir:
      config_path = os.path.join(work_dir, config_path)
    else:
      config_path = os.path.abspath(config_path)

  if not os.path.exists(config_path):
    logging.error("Config file not found: %s", config_path)
    sys.exit(1)

  # Locate base project directory in live workspace
  if work_dir:
    project_top = os.path.join(work_dir, "cts/apps/AudioRTS")
  else:
    project_top = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
  tests_dir = os.path.join(project_top, "tests")

  # Ensure project paths are in PYTHONPATH for all spawned test subprocesses
  proto_dir = os.path.join(project_top, "proto")
  current_pythonpath = os.environ.get("PYTHONPATH", "")
  additional_paths = f"{project_top}:{proto_dir}"
  if current_pythonpath:
    os.environ["PYTHONPATH"] = f"{additional_paths}:{current_pythonpath}"
  else:
    os.environ["PYTHONPATH"] = additional_paths

  # Dynamically discover available tests
  all_tests = discover_tests(tests_dir)
  if not all_tests:
    logging.error("No test scripts found in tests directory: %s", tests_dir)
    sys.exit(1)

  # Determine tests to run
  tests_to_run = []
  if args.tests:
    for t in args.tests.split(","):
      clean_name = t.strip()
      if not clean_name.endswith(".py"):
        clean_name += ".py"

      # Match against discovered tests (supports exact relative paths or basenames)
      matched = False
      for discovered in all_tests:
        if clean_name == discovered or clean_name == os.path.basename(
            discovered
        ):
          tests_to_run.append(discovered)
          matched = True
          break

      if not matched:
        logging.error("Unknown test script specified: %s", clean_name)
        sys.exit(1)
  else:
    tests_to_run = all_tests

  # Setup output directory
  topdir = tempfile.mkdtemp(prefix="AudioRTS_")
  logging.info("Saving execution logs to master directory: %s", topdir)

  logging.info("Initiating Audio RTS Suite Execution...")
  logging.info("Target configuration: %s", config_path)
  logging.info("Tests scheduled: %s", tests_to_run)

  results = {}
  total_passed = 0
  total_failed = 0
  total_skipped = 0

  total_tests = len(tests_to_run)
  for idx, test_script in enumerate(tests_to_run, 1):
    test_name = test_script.replace(".py", "")
    print()
    logging.info("==================================================")
    logging.info("[%d/%d] Executing: %s", idx, total_tests, test_script)
    logging.info("==================================================")

    script_path = os.path.join(tests_dir, test_script)
    if not os.path.exists(script_path):
      logging.error("Script missing from repository: %s", script_path)
      results[test_name] = "ERROR: Missing File"
      total_failed += 1
      continue

    test_log_dir = os.path.join(topdir, test_name)
    os.mkdir(test_log_dir)
    log_summary_file = os.path.join(test_log_dir, "execution_stdout.log")

    cmd = ["python3", script_path, "-c", config_path]
    return_code = run_command(cmd, log_file=log_summary_file)

    if return_code == 0:
      # Scan execution log to extract raw GRPC_VERDICT truth
      verdict = "PASS"
      if os.path.exists(log_summary_file):
        with open(log_summary_file, "r") as fp:
          for line in fp:
            if "GRPC_VERDICT:" in line:
              raw_status = line.split("GRPC_VERDICT:")[1].strip()
              if raw_status == "TEST_RESULT_SKIPPED":
                verdict = "SKIP"
              elif raw_status == "TEST_RESULT_PASSED":
                verdict = "PASS"

      logging.info("Result: %s", verdict)
      results[test_name] = verdict
      if verdict == "SKIP":
        total_skipped += 1
      else:
        total_passed += 1
    else:
      logging.error("Result: FAIL (Exit code: %d)", return_code)
      results[test_name] = "FAIL"
      total_failed += 1
      logging.info("Check execution output at: %s", log_summary_file)

  # Final Terminal Summary Matrix
  print()
  logging.info("==================================================")
  logging.info("Audio RTS Master Suite Execution Summary")
  logging.info("==================================================")
  for t_name, verdict in results.items():
    logging.info("%-35s : %s", t_name, verdict)
  logging.info("--------------------------------------------------")
  logging.info("Total Passed  : %d", total_passed)
  logging.info("Total Skipped : %d", total_skipped)
  logging.info("Total Failed  : %d", total_failed)
  logging.info("Master Logs   : %s", topdir)
  logging.info("==================================================\n")

  if total_failed > 0:
    sys.exit(1)
  else:
    sys.exit(0)


if __name__ == "__main__":
  main()
