# Copyright 2026 The Android Open Source Project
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

import argparse
import logging
import os
import subprocess
import sys
import tempfile
import yaml

sys.dont_write_bytecode = True

logging.basicConfig(
    level=logging.INFO, format="%(asctime)s - %(levelname)s - %(message)s"
)


def parse_args() -> tuple[argparse.Namespace, list[str]]:
  """Parses known CLI launch parameters and forwards remaining arguments."""
  parser = argparse.ArgumentParser(
      description="Launch Audio RTS Universal Automation Engine."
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
          "Optional comma-separated list of specific verification targets to"
          " run (e.g., 'RtsLoopbackLatencyActivity')"
      ),
  )
  parser.add_argument(
      "--hardware",
      help=(
          "Optional physical hardware dependency filter (e.g., 'USB_INTERFACE'"
          " or 'USB_HEADSET')"
      ),
  )

  parser.add_argument(
      "--dryrun",
      action="store_true",
      help=(
          "Only perform dynamic Client-Push discovery and print the"
          " discovered test registry on the console, without running the"
          " tests."
      ),
  )
  return parser.parse_known_args()


def resolve_paths(config_arg: str) -> tuple[str, str]:
  """Resolves absolute paths for external partner execution."""
  config_path = os.path.abspath(config_arg)
  if not os.path.exists(config_path):
    logging.error("Config file not found: %s", config_path)
    sys.exit(1)

  project_top = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
  return config_path, project_top


def create_temp_config(config_path: str, args: argparse.Namespace) -> str:
  """Reads the original config, merges command-line overrides, and writes a temp config."""
  with open(config_path, "r") as f:
    config_content = yaml.safe_load(f) or {}

  # Inject CLI parameters into TestParams
  if "TestBeds" in config_content:
    for testbed in config_content["TestBeds"]:
      test_params = testbed.get("TestParams") or {}
      if args.tests:
        test_params["tests"] = args.tests
      if args.hardware:
        test_params["hardware"] = args.hardware
      if args.dryrun:
        test_params["dryrun"] = True
      testbed["TestParams"] = test_params

  fd, temp_file_path = tempfile.mkstemp(suffix=".yml", prefix="config_")
  with os.fdopen(fd, "w") as f:
    yaml.dump(config_content, stream=f, default_flow_style=False)
  return temp_file_path


def build_mobly_command(
    executor_path: str, config_path: str, remaining_args: list[str]
) -> list[str]:
  """Constructs the complete subprocess launch command."""
  cmd = [sys.executable, executor_path, "-c", config_path]
  if remaining_args:
    cmd.extend(remaining_args)
  return cmd


def main():
  """CLI bootstrap launcher delegating execution to Universal Host Orchestrator."""
  args, remaining_args = parse_args()

  config_path, project_top = resolve_paths(args.config)
  temp_config_path = create_temp_config(config_path, args)

  runners_dir = os.path.join(project_top, "runners")
  proto_dir = os.path.join(project_top, "proto")
  env = os.environ.copy()
  current_pythonpath = env.get("PYTHONPATH", "")
  additional_paths = f"{project_top}:{runners_dir}:{proto_dir}"
  env["PYTHONPATH"] = (
      f"{additional_paths}:{current_pythonpath}"
      if current_pythonpath
      else additional_paths
  )

  executor_path = os.path.join(
      os.path.dirname(os.path.abspath(__file__)), "rts_test_executor.py"
  )
  if not os.path.exists(executor_path):
    logging.error(
        "Universal executor script missing from repository: %s", executor_path
    )
    os.remove(temp_config_path)
    sys.exit(1)

  cmd = build_mobly_command(executor_path, temp_config_path, remaining_args)
  logging.debug("Spawning Universal Mobly Test Engine: %s", " ".join(cmd))

  try:
    result = subprocess.run(cmd, env=env, check=False)
    sys.exit(result.returncode)
  except KeyboardInterrupt:
    logging.info("Execution aborted by operator (Ctrl+C).")
    sys.exit(130)
  finally:
    if os.path.exists(temp_config_path):
      os.remove(temp_config_path)


if __name__ == "__main__":
  main()
