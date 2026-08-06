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
import concurrent.futures
import copy
import datetime
import functools
import json
import logging
import os
import shutil
import subprocess
import sys
import tempfile
import time
from typing import NamedTuple
import uuid

from utils.ipc import IpcClient
from utils.ipc import IpcConnectionInfo
from utils.ipc import IpcMessage
from utils.ipc import IpcServer
from utils.ipc import ResolvedTargetsEvent
from utils.ipc import RtsTestStatus
from utils.ipc import SequenceCompletedEvent
from utils.ipc import TestStatusChangeEvent
from utils.live_dashboard import LiveDashboard
import utils.logger as logger
import yaml


sys.dont_write_bytecode = True


class TestbedSequenceResult(NamedTuple):
  """Result of executing a sequence of tests on a specific testbed."""

  tb_name: str
  exit_code: int
  executed_tests: list[str]
  duration_seconds: float


class TestbedProgressState(NamedTuple):
  """In-memory execution progress state for a testbed sequence."""

  test_statuses: dict[str, tuple[RtsTestStatus | str, str]]
  has_resolved_targets: bool
  is_completed: bool
  exit_code: int | None


console_handler: logger.RtsConsoleHandler = logger.add_console_handler(
    level=logging.INFO, stream=sys.stdout
)


@functools.cache
def get_runners_dir() -> str:
  """Returns the absolute path to the directory containing this runner script."""
  return os.path.dirname(os.path.abspath(__file__))


@functools.cache
def get_project_top() -> str:
  """Returns the absolute path to the project root directory."""
  return os.path.dirname(get_runners_dir())


@functools.cache
def get_proto_dir() -> str:
  """Returns the absolute path to the proto compilation directory."""
  return os.path.join(get_project_top(), "proto")


@functools.cache
def get_executor_path() -> str:
  """Returns the absolute path to the sibling executor script."""
  return os.path.join(get_runners_dir(), "rts_test_executor.py")


def _get_test_shortname(name: str) -> str:
  """Extracts the short class name from a fully qualified name."""
  return name.split(".")[-1]


def _create_log_dir(base_log_dir: str) -> str:
  """Creates the master root directory for the test suite run, and updates the latest symlink.

  Args:
    base_log_dir: The base directory for saving test results and artifacts.

  Returns:
    The master log directory for the test suite run.
  """
  base_log_dir = os.path.abspath(base_log_dir)
  if os.path.exists(base_log_dir) and not os.path.isdir(base_log_dir):
    raise NotADirectoryError(
        f"Base logs directory {base_log_dir} exists but is not a directory."
    )

  timestamp_str = datetime.datetime.now().strftime("%Y-%m-%d_%H-%M-%S")
  log_dir = os.path.join(base_log_dir, f"run_{timestamp_str}")
  os.makedirs(log_dir, exist_ok=True)

  log_file = os.path.join(log_dir, "run_audio_rts_test_log.INFO")
  logger.add_file_handler(log_file, level=logging.INFO)

  latest_symlink = os.path.join(base_log_dir, "latest")
  temp_symlink = os.path.join(base_log_dir, f"latest.tmp.{uuid.uuid4()}")
  try:
    os.symlink(log_dir, temp_symlink)
    os.rename(temp_symlink, latest_symlink)
  except Exception as e:
    logging.warning("Could not update latest symlink %s: %s", latest_symlink, e)
    try:
      os.remove(temp_symlink)
    except OSError as e:
      logging.warning("Could not remove temporary symlink: %s", e)

  logging.info(f"Test results and artifacts are stored in: {log_dir}")
  logging.info(f"Tip: You can check the most recent run at: {latest_symlink}")
  logging.info(f"Console output is being written to: {log_file}")
  return log_dir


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
      "-hw",
      "--hardware",
      help=(
          "Optional physical hardware capability filter defined in"
          " rig_capabilities_matrix.yaml (e.g., 'RIG_CAPABILITY_USB_HEADSET' or"
          " 'RIG_CAPABILITY_HDMI')"
      ),
  )
  parser.add_argument(
      "-tb",
      "--testbed",
      help="Specific testbed name to target for execution.",
  )
  parser.add_argument(
      "--parallel",
      action="store_true",
      help="Force parallel execution across all matching/detected testbeds.",
  )
  parser.add_argument(
      "-bl",
      "--log_dir",
      default=os.path.join(tempfile.gettempdir(), "AudioRTS"),
      help="Base directory for saving test results and artifacts.",
  )
  return parser.parse_known_args()


def create_temp_configs(
    config_content: dict,
    target_testbeds: list[str],
    args: argparse.Namespace,
    is_parallel: bool,
) -> list[tuple[str, str]]:
  """Splits the configuration content into multiple single-testbed configs, and returns paths."""
  all_testbeds = config_content.get("TestBeds", [])
  if not all_testbeds:
    logging.error("No TestBeds defined in configuration.")
    sys.exit(1)

  # Filter testbeds to only those targeted for execution
  testbeds = [
      tb
      for i, tb in enumerate(all_testbeds)
      if tb.get("Name", f"testbed_{i}") in target_testbeds
  ]

  # Verify unique device serials to prevent target collision among active testbeds
  serials = []
  for testbed in testbeds:
    for device in testbed.get("Controllers", {}).get("AndroidDevice", []):
      serial = device.get("serial")
      if serial:
        serials.append(serial)
  if len(serials) != len(set(serials)):
    logging.error(
        "Configuration Error: Duplicate Android Device serials detected across"
        " testbeds!"
    )
    sys.exit(1)

  temp_configs = []

  grpc_host_port_set = set()
  for index, testbed in enumerate(testbeds):
    testbed = copy.deepcopy(testbed)
    tb_name = testbed.get("Name", f"testbed_{index}")
    test_params = testbed.get("TestParams") or {}

    # CLI overrides
    if args.tests:
      test_params["tests"] = args.tests
    if args.hardware:
      test_params["hardware"] = args.hardware

    grpc_host_port = test_params.get("grpc_host_port", 0)
    if str(grpc_host_port).isdigit():
      grpc_host_port = int(grpc_host_port)
    else:
      logging.warning(
          "Rig %s: Invalid grpc_host_port '%s'. Overriding to 0 (dynamic).",
          tb_name,
          grpc_host_port,
      )
      grpc_host_port = 0

    # Override colliding host port to dynamic host port in parallel execution
    if is_parallel:
      if grpc_host_port != 0:
        if grpc_host_port not in grpc_host_port_set:
          grpc_host_port_set.add(grpc_host_port)
        else:
          logging.warning(
              "Rig %s: Overriding hardcoded grpc_host_port %s to 0 (dynamic) to"
              " prevent parallel port collisions.",
              tb_name,
              grpc_host_port,
          )
          grpc_host_port = 0
    test_params["grpc_host_port"] = grpc_host_port

    testbed["TestParams"] = test_params

    # Build a single-testbed config structure
    single_config = {"TestBeds": [testbed]}
    # Keep other top-level keys if any (like MoblyParams)
    for key, value in config_content.items():
      if key != "TestBeds":
        single_config[key] = value

    fd, temp_file_path = tempfile.mkstemp(
        suffix=".yml", prefix=f"config_{tb_name}_"
    )
    with os.fdopen(fd, "w") as f_out:
      yaml.dump(single_config, stream=f_out, default_flow_style=False)
    temp_configs.append((tb_name, temp_file_path))
    logging.debug(
        "Temp config file created for testbed %s: %s", tb_name, temp_file_path
    )

  return temp_configs


def build_mobly_command(
    config_path: str, remaining_args: list[str]
) -> list[str]:
  """Constructs the complete subprocess launch command."""
  cmd = [sys.executable, get_executor_path(), "-c", config_path]
  if remaining_args:
    cmd.extend(remaining_args)
  return cmd


def consolidate_reports(
    log_dir: str,
    temp_configs: list[tuple[str, str]],
    resolved_mapping: dict[str, list[str]],
) -> None:
  """Reads individual testbed summaries and writes a single merged report."""
  consolidated_records = []
  total_stats = {
      "Passed": 0,
      "Failed": 0,
      "Executed": 0,
      "Skipped": 0,
      "Error": 0,
      "Requested": 0,
  }

  for tb_name, _ in temp_configs:
    tests = resolved_mapping.get(tb_name, [])
    if not tests:
      continue

    for test in tests:
      summary_path = get_test_summary_path(log_dir, tb_name, test)
      if not os.path.exists(summary_path):
        logging.warning(
            "No summary report found for testbed %s (test %s)",
            tb_name,
            test,
        )
        continue

      try:
        with open(summary_path, "r") as f:
          documents = list(yaml.safe_load_all(f))

        for doc in documents:
          if not doc:
            continue
          doc_type = doc.get("Type")
          if doc_type == "Record":
            doc["Testbed"] = f"{tb_name} ({test})"
            consolidated_records.append(doc)
          elif doc_type == "Summary":
            for key in total_stats:
              total_stats[key] += doc.get(key, 0)
      except Exception as e:
        logging.error(
            "Failed to parse summary for %s (%s): %s", tb_name, test, e
        )

  consolidated_path = os.path.join(log_dir, "consolidated_summary.yaml")
  total_stats["Type"] = "Summary"
  all_docs = consolidated_records + [total_stats]
  try:
    with open(consolidated_path, "w") as f_out:
      yaml.safe_dump_all(all_docs, stream=f_out, default_flow_style=False)
    logging.info("Consolidated test summary saved in: %s", consolidated_path)
  except Exception as e:
    logging.error("Failed to write consolidated summary: %s", e)


def get_testbed_log_dir(log_dir: str, tb_name: str) -> str:
  """Returns the standardized output directory path for a testbed."""
  return os.path.join(log_dir, tb_name)


def get_test_log_dir(
    log_dir: str, tb_name: str, test_fqcn_or_shortname: str
) -> str:
  """Returns the standardized output directory path for an individual test run within a testbed."""
  short_name = _get_test_shortname(test_fqcn_or_shortname)
  return os.path.join(get_testbed_log_dir(log_dir, tb_name), short_name)


def get_test_summary_path(
    log_dir: str, tb_name: str, test_fqcn_or_shortname: str
) -> str:
  """Returns the standardized file path for an individual test run's Mobly test_summary.yaml."""
  return os.path.join(
      get_test_log_dir(log_dir, tb_name, test_fqcn_or_shortname),
      "test_summary.yaml",
  )


def get_connected_devices() -> list[str]:
  """Returns a list of connected ADB device serials."""
  try:
    output = subprocess.check_output(["adb", "devices"]).decode("utf-8")
    devices = []
    for line in output.strip().split("\n")[1:]:
      if not line:
        continue
      parts = line.split()
      if len(parts) >= 2 and parts[1] == "device":
        devices.append(parts[0])
    return devices
  except Exception as e:
    logging.warning("Failed to get connected adb devices: %s", e)
    return []


def resolve_target_testbeds(
    config_content: dict, args: argparse.Namespace
) -> list[str]:
  """Determines which testbeds should execute.

  Args:
    config_content: The parsed YAML configuration content.
    args: The parsed command-line arguments.

  Returns:
    A list of testbed name strings targeting execution.
  """
  testbeds = config_content.get("TestBeds", [])
  if not testbeds:
    logging.error("No TestBeds defined in configuration.")
    sys.exit(1)

  # Explicit CLI selection takes priority
  if args.testbed:
    all_names = [
        tb.get("Name", f"testbed_{i}") for i, tb in enumerate(testbeds)
    ]
    if args.testbed not in all_names:
      logging.error(
          "Target testbed '%s' not found in config. Defined testbeds: %s",
          args.testbed,
          all_names,
      )
      sys.exit(1)
    return [args.testbed]

  # If parallel execution is requested, target all defined testbeds
  if args.parallel:
    return [tb.get("Name", f"testbed_{i}") for i, tb in enumerate(testbeds)]

  # Otherwise, attempt automatic single matching using adb devices
  if len(testbeds) == 1:
    return [testbeds[0].get("Name", "testbed_0")]

  connected_serials = get_connected_devices()
  matching_names = []
  for index, tb in enumerate(testbeds):
    name = tb.get("Name", f"testbed_{index}")
    dut_serial = None
    for device in tb.get("Controllers", {}).get("AndroidDevice", []):
      serial = device.get("serial")
      if serial:
        dut_serial = serial
        break
    if dut_serial and dut_serial in connected_serials:
      matching_names.append(name)

  if len(matching_names) == 1:
    logging.info("Auto-matched single online testbed: %s", matching_names[0])
    return [matching_names[0]]
  elif len(matching_names) > 1:
    logging.error(
        "Multiple online testbeds detected: %s. Please specify a target with"
        " --testbed (-tb) or run all with --parallel.",
        matching_names,
    )
    sys.exit(1)
  else:
    config_serials = []
    for tb in testbeds:
      for device in tb.get("Controllers", {}).get("AndroidDevice", []):
        serial = device.get("serial")
        if serial:
          config_serials.append(serial)

    logging.error(
        "No online devices match any testbeds in the config. "
        "Connected devices: %s. Config serials: %s. "
        "Please check connections or specify --parallel / --testbed.",
        connected_serials,
        config_serials,
    )
    sys.exit(1)


def _prepare_test_config(
    source_config_path: str,
    target_tests: list[str],
    first_run: bool,
    output_config_path: str,
    tb_name: str = "",
    discovery_output_path: str | None = None,
    ipc_connection_info: IpcConnectionInfo | None = None,
) -> None:
  """Reads a source config, modifies the tests and first_run params, and writes to output_config_path."""
  with open(source_config_path, "r") as f:
    config_content = yaml.safe_load(f) or {}
  testbed = config_content.get("TestBeds", [])[0]
  test_params = testbed.get("TestParams") or {}
  test_params["tests"] = target_tests
  test_params["first_run"] = first_run
  test_params["tb_name"] = tb_name or testbed.get("Name") or "unknown_testbed"
  if discovery_output_path:
    test_params["discovery_output_path"] = discovery_output_path
  else:
    test_params.pop("discovery_output_path", None)
  if ipc_connection_info is not None:
    test_params["ipc_connection_info"] = ipc_connection_info.to_dict()
  else:
    test_params.pop("ipc_connection_info", None)
  test_params.pop("event_log_path", None)
  testbed["TestParams"] = test_params
  with open(output_config_path, "w") as f_out:
    yaml.dump(config_content, stream=f_out, default_flow_style=False)


def _merge_and_remove_dir(src_dir: str, dst_dir: str) -> None:
  """Moves files from src_dir into dst_dir, merging subdirectories, then removes src_dir."""
  if not os.path.isdir(src_dir):
    logging.error(f"Can't merge from {src_dir}: src_dir is not a valid dir.")
    return
  if not os.path.isdir(dst_dir):
    logging.error(f"Can't merge into {dst_dir}: dst_dir is not a valid dir.")
    return
  for item in os.listdir(src_dir):
    src_item = os.path.join(src_dir, item)
    dst_item = os.path.join(dst_dir, item)
    if (
        os.path.isdir(src_item)
        and os.path.isdir(dst_item)
        and not os.path.islink(src_item)
        and not os.path.islink(dst_item)
    ):
      # Merge subdirectories recursively instead of overwriting
      _merge_and_remove_dir(src_item, dst_item)
    else:
      if os.path.exists(dst_item) or os.path.islink(dst_item):
        if os.path.isdir(dst_item) and not os.path.islink(dst_item):
          shutil.rmtree(dst_item)
        else:
          os.remove(dst_item)
      shutil.move(src_item, dst_item)
  shutil.rmtree(src_dir, ignore_errors=True)


def _flatten_and_move_mobly_output(mobly_tb_dir: str, target_dir: str) -> None:
  """Flattens Mobly testbed output into target_dir, then removes mobly_tb_dir."""
  if not os.path.isdir(mobly_tb_dir):
    logging.warning(f"Mobly output: {mobly_tb_dir} missing. Skip flattening.")
    return

  sym = os.path.join(mobly_tb_dir, "latest")
  if not os.path.islink(sym):
    logging.warning(f"latest link missing in {mobly_tb_dir}. Skip flattening.")
    return

  timestamp_dir = os.path.join(mobly_tb_dir, os.readlink(sym))
  os.remove(sym)

  if not os.path.isdir(timestamp_dir):
    logging.warning(f"Mobly run dir {timestamp_dir} missing. Skip flattening.")
    return

  # Flatten the inner RtsTestExecutor/ and subfolders into timestamp_dir
  for sub in os.listdir(timestamp_dir):
    if sub.endswith("RtsTestExecutor"):
      rts = os.path.join(timestamp_dir, sub)
      if os.path.isdir(rts):
        for t in os.listdir(rts):
          if t.startswith("test_") and os.path.isdir(os.path.join(rts, t)):
            _merge_and_remove_dir(os.path.join(rts, t), rts)
      _merge_and_remove_dir(rts, timestamp_dir)

  # Move the clean, flattened timestamp folder into target_dir and clean up.
  _merge_and_remove_dir(timestamp_dir, target_dir)
  if os.path.abspath(mobly_tb_dir) != os.path.abspath(target_dir):
    shutil.rmtree(mobly_tb_dir, ignore_errors=True)


def _run_single_config(
    config_path: str,
    tb_name: str,
    run_name: str,
    log_dir: str,
    remaining_args: list[str],
) -> int:
  """Executes a single test run using the specified config and logs stdout/stderr."""
  test_log_dir = get_test_log_dir(log_dir, tb_name, run_name)
  os.makedirs(test_log_dir, exist_ok=True)
  stdout_log_path = os.path.join(test_log_dir, "stdout.log")
  cmd = build_mobly_command(config_path, remaining_args)
  sub_env = _get_subprocess_env()
  sub_env["MOBLY_LOGPATH"] = test_log_dir

  try:
    with open(stdout_log_path, "w") as f:
      result = subprocess.run(
          cmd, env=sub_env, stdout=f, stderr=subprocess.STDOUT, check=False
      )
      code = result.returncode

    mobly_tb_dir = os.path.join(test_log_dir, tb_name)
    _flatten_and_move_mobly_output(mobly_tb_dir, test_log_dir)

    latest_info_log = os.path.join(test_log_dir, "test_log.INFO")
    if os.path.exists(latest_info_log) and os.path.exists(stdout_log_path):
      # Remove console capture if Mobly successfully generated
      # test_log.INFO, since they are almost identical.
      os.remove(stdout_log_path)
    return code
  except Exception as e:
    logging.error("Failed executing %s on %s: %s", run_name, tb_name, e)
    return -1


def _discover_tests_for_testbed(
    tb_name: str,
    temp_config_path: str,
    remaining_args: list[str],
    log_dir: str,
    ipc_connection_info: IpcConnectionInfo | None = None,
) -> list[str] | None:
  """Performs the dynamic discovery phase for a single testbed."""
  logging.debug(
      "[%s] No target tests configured. Initiating dynamic discovery phase...",
      tb_name,
  )
  try:
    tb_log_dir = get_testbed_log_dir(log_dir, tb_name)
    discovery_dir = os.path.join(tb_log_dir, "discovery")
    os.makedirs(discovery_dir, exist_ok=True)
    discovery_output_path = os.path.join(tb_log_dir, "discovered_tests.json")
    single_config_path = os.path.join(discovery_dir, "config.yml")
    _prepare_test_config(
        temp_config_path,
        target_tests=[],
        first_run=True,
        output_config_path=single_config_path,
        tb_name=tb_name,
        discovery_output_path=discovery_output_path,
        ipc_connection_info=ipc_connection_info,
    )
    code = _run_single_config(
        config_path=single_config_path,
        tb_name=tb_name,
        run_name="discovery",
        log_dir=log_dir,
        remaining_args=remaining_args,
    )
    if code != 0:
      logging.error(
          "[%s] Discovery phase failed with exit code %d.", tb_name, code
      )
      return None

    if os.path.exists(discovery_output_path):
      with open(discovery_output_path, "r") as f:
        discovered_test_fqcns = json.load(f)
      # Remove discovery log if successful. Otherwise, keep it for debugging.
      shutil.rmtree(discovery_dir, ignore_errors=True)
    else:
      logging.error(
          "[%s] Discovery output file %s not found.",
          tb_name,
          discovery_output_path,
      )
      return None

    return discovered_test_fqcns

  except Exception as e:
    logging.error("[%s] Discovery phase crashed: %s", tb_name, e)
    return None


def _resolve_testbed_test_targets(
    tb_name: str,
    temp_config_path: str,
    requested_tests: list[str],
    remaining_args: list[str],
    log_dir: str,
    ipc_connection_info: IpcConnectionInfo | None = None,
) -> list[str] | None:
  """Performs dynamic discovery if needed, and maps/filters the target tests."""
  # If we only have FQCNs (no short names, not empty), we can skip discovery.
  has_short_names = not requested_tests or any(
      "." not in t for t in requested_tests
  )
  if not has_short_names:
    return list(requested_tests)

  discovered_tests = _discover_tests_for_testbed(
      tb_name=tb_name,
      temp_config_path=temp_config_path,
      remaining_args=remaining_args,
      log_dir=log_dir,
      ipc_connection_info=ipc_connection_info,
  )

  if discovered_tests is None:
    logging.error("[%s] Discovery phase failed.", tb_name)
    return None
  if not discovered_tests:
    logging.warning(
        "[%s] Discovery returned no executable RTS tests on device.",
        tb_name,
    )
    return []

  # If requested tests were specified, filter the tests that can be executed on the device.
  if requested_tests:
    requested_test_set = {t.strip() for t in requested_tests}
    return [
        t
        for t in discovered_tests
        if t in requested_test_set or t.split(".")[-1] in requested_test_set
    ]

  return discovered_tests


def run_testbed_sequence(
    tb_name: str,
    temp_config_path: str,
    requested_tests: list[str],
    remaining_args: list[str],
    log_dir: str,
    ipc_connection_info: IpcConnectionInfo | None = None,
) -> TestbedSequenceResult:
  """Executes a list of tests sequentially in separate subprocesses for a single testbed."""
  tb_start_time = time.monotonic()
  ipc_client = (
      IpcClient(connection_info=ipc_connection_info)
      if ipc_connection_info
      else None
  )

  final_test_targets = _resolve_testbed_test_targets(
      tb_name=tb_name,
      temp_config_path=temp_config_path,
      requested_tests=requested_tests,
      remaining_args=remaining_args,
      log_dir=log_dir,
      ipc_connection_info=ipc_connection_info,
  )

  if final_test_targets is None or not final_test_targets:
    exit_code = -1 if final_test_targets is None else 0

    if ipc_client:
      if final_test_targets is not None:
        ipc_client.emit(ResolvedTargetsEvent(targets=[], tb_name=tb_name))

      ipc_client.emit(
          SequenceCompletedEvent(
              exit_code=exit_code, executed_tests=[], tb_name=tb_name
          )
      )
    return TestbedSequenceResult(
        tb_name, exit_code, [], time.monotonic() - tb_start_time
    )

  if ipc_client:
    ipc_client.emit(
        ResolvedTargetsEvent(targets=final_test_targets, tb_name=tb_name)
    )

  # Run configured tests 1-by-1 sequentially (process isolation)
  overall_code = 0
  for index, test in enumerate(final_test_targets):
    short_name = _get_test_shortname(test)
    try:
      with tempfile.TemporaryDirectory(
          prefix=f"arts_{tb_name}_{short_name}_"
      ) as temp_dir:
        single_config_path = os.path.join(temp_dir, "config.yml")
        _prepare_test_config(
            temp_config_path,
            target_tests=[test],
            first_run=(index == 0),
            output_config_path=single_config_path,
            tb_name=tb_name,
            ipc_connection_info=ipc_connection_info,
        )
        code = _run_single_config(
            config_path=single_config_path,
            tb_name=tb_name,
            run_name=short_name,
            log_dir=log_dir,
            remaining_args=remaining_args,
        )
        if code != 0:
          overall_code = code
    except Exception as e:
      logging.error("Failed executing test %s on %s: %s", test, tb_name, e)
      overall_code = -1

  if ipc_client:
    ipc_client.emit(
        SequenceCompletedEvent(
            exit_code=overall_code,
            executed_tests=final_test_targets,
            tb_name=tb_name,
        )
    )
  tb_duration = time.monotonic() - tb_start_time
  return TestbedSequenceResult(
      tb_name, overall_code, final_test_targets, tb_duration
  )


def resolve_tests_for_testbeds(
    temp_configs: list[tuple[str, str]],
    args: argparse.Namespace,
) -> dict[str, list[str]]:
  """Resolves the test list for each testbed, using explicit parameters or configuration file."""
  resolved_mapping = {}

  # If explicit tests are specified, use them for all testbeds.
  if args.tests:
    explicit_tests = [t.strip() for t in args.tests.split(",") if t.strip()]
    for tb_name, _ in temp_configs:
      resolved_mapping[tb_name] = explicit_tests

    logging.info("Explicit tests from cmd line: %s", resolved_mapping)
    return resolved_mapping

  # Otherwise, use the configuration file to resolve the tests for each testbed.
  for tb_name, temp_config_path in temp_configs:
    tb_tests = []
    try:
      with open(temp_config_path, "r") as f:
        content = yaml.safe_load(f) or {}

      testbeds = content.get("TestBeds", [])
      if testbeds:
        tb_tests = testbeds[0].get("TestParams", {}).get("tests", [])
        if isinstance(tb_tests, str):
          tb_tests = [t.strip() for t in tb_tests.split(",") if t.strip()]

      if tb_tests:
        logging.info(
            "Explicit tests from config for testbed %s: %s", tb_name, tb_tests
        )
    except Exception:
      logging.warning("Failed to resolve tests for testbed %s", tb_name)
    resolved_mapping[tb_name] = tb_tests

  return resolved_mapping


def _get_test_rolling_window(
    test_statuses: dict[str, tuple[RtsTestStatus | str, str]],
    num_recent_completed: int = 5,
    num_upcoming_pending: int = 3,
) -> tuple[list[tuple[str, RtsTestStatus | str]], int]:
  """Filters test statuses into a rolling window of recent completed, running, and upcoming pending tests."""
  completed, running, pending = [], [], []
  num_recent_completed = max(0, num_recent_completed)
  num_upcoming_pending = max(0, num_upcoming_pending)

  for t, (s, _) in test_statuses.items():
    if s == RtsTestStatus.PENDING:
      pending.append((t, s))
    elif s == RtsTestStatus.IN_PROGRESS:
      running.append((t, s))
    else:
      completed.append((t, s))

  recent = completed[-num_recent_completed:] if num_recent_completed > 0 else []
  visible = recent + running + pending[:num_upcoming_pending]
  return visible, len(test_statuses) - len(visible)


def format_testbed_progress_lite(
    tb_name: str, tb_state: TestbedProgressState, is_tty: bool
) -> list[str]:
  """Formats testbed progress lines (detailed when is_tty=True, lite summary when is_tty=False)."""
  test_statuses = tb_state.test_statuses

  if test_statuses:
    unfinished = (RtsTestStatus.PENDING, RtsTestStatus.IN_PROGRESS)
    done_count = sum(1 for s, _ in test_statuses.values() if s not in unfinished)
    header = f"{tb_name} ({done_count}/{len(test_statuses)}):"
  else:
    header = f"{tb_name}:"

  lines = [header]

  if tb_state.is_completed and not test_statuses:
    if tb_state.exit_code != 0:
      lines.append(" - Failed during initialization")
    else:
      lines.append(" - No tests matched capabilities")
  elif not tb_state.has_resolved_targets:
    lines.append(" - Initializing...")
  elif is_tty:
    visible_tests, hidden_count = _get_test_rolling_window(test_statuses)
    for tname, tstatus in visible_tests:
      lines.append(f" - {tname}: {tstatus}")
    if hidden_count > 0:
      lines.append(f" - ... (+{hidden_count} tests hidden)")
  else:
    if tb_state.is_completed:
      lines.append(" - Status: Completed")
    else:
      running = [
          tname
          for tname, (s, _) in test_statuses.items()
          if s == RtsTestStatus.IN_PROGRESS
      ]
      status_msg = f"{running[0]} in progress" if running else "Pending"
      lines.append(f" - Status: {status_msg}")

  return lines if is_tty else [" ".join(lines)]


def _process_testbed_execution_events(
    ev: IpcMessage,
    tb_progress_states: dict[str, TestbedProgressState],
) -> None:
  """Routes and processes incoming IPC events to update in-memory state."""
  if isinstance(ev, ResolvedTargetsEvent):
    tb_name = ev.tb_name or "unknown_testbed"
    old = tb_progress_states.get(
        tb_name, TestbedProgressState({}, False, False, None)
    )
    initial_statuses = {
        _get_test_shortname(t): (RtsTestStatus.PENDING, "") for t in ev.targets
    }
    tb_progress_states[tb_name] = old._replace(
        test_statuses={**initial_statuses, **old.test_statuses},
        has_resolved_targets=True,
    )
  elif isinstance(ev, TestStatusChangeEvent):
    tb_name = ev.tb_name or "unknown_testbed"
    old = tb_progress_states.get(
        tb_name, TestbedProgressState({}, False, False, None)
    )
    short_name = _get_test_shortname(ev.test)
    new_statuses = {**old.test_statuses, short_name: (ev.status, ev.detail)}
    tb_progress_states[tb_name] = old._replace(test_statuses=new_statuses)
  elif isinstance(ev, SequenceCompletedEvent):
    tb_name = ev.tb_name or "unknown_testbed"
    old = tb_progress_states.get(
        tb_name, TestbedProgressState({}, False, False, None)
    )
    tb_progress_states[tb_name] = old._replace(
        is_completed=True,
        exit_code=ev.exit_code,
    )


def execute_parallel_pool(
    temp_configs: list[tuple[str, str]],
    resolved_mapping: dict[str, list[str]],
    remaining_args: list[str],
    log_dir: str,
) -> tuple[dict[str, int], dict[str, float], dict[str, TestbedProgressState]]:
  """Runs multiple testbed subprocesses concurrently with a live dashboard.

  Args:
    temp_configs: A list of tuples containing (testbed_name, config_file_path).
    resolved_mapping: A dictionary mapping testbed names to their resolved tests
      list.
    remaining_args: Unparsed remaining command-line arguments to forward.
    log_dir: Log directory where testbed stdout files are written.

  Returns:
    A tuple of (exit_codes_dict, tb_durations_dict, tb_progress_states).
  """
  futures_mapping = {}
  exit_codes = {}
  tb_durations = {}
  tb_progress_states: dict[str, TestbedProgressState] = {}

  for tb_name, _ in temp_configs:
    tb_progress_states[tb_name] = TestbedProgressState({}, False, False, None)

  ipc_server = IpcServer()
  ipc_server.start()

  executor = concurrent.futures.ThreadPoolExecutor(
      max_workers=len(temp_configs)
  )
  is_cancelled = False
  try:
    for tb_name, temp_config_path in temp_configs:
      requested_tests = resolved_mapping.get(tb_name, [])

      if not requested_tests:
        logging.info(
            "No target tests configured for testbed %s. Discover tests from"
            " device.",
            tb_name,
        )

      future = executor.submit(
          run_testbed_sequence,
          tb_name,
          temp_config_path,
          requested_tests,
          remaining_args,
          log_dir,
          ipc_server.connection_info,
      )
      futures_mapping[future] = tb_name

    active_futures = {f: name for f, name in futures_mapping.items()}

    with LiveDashboard(
        header_lines=["Running tests. Live dashboard:", "=" * 40],
        footer_lines=["=" * 40],
        buffered_stream_handler=console_handler,
    ) as dashboard:
      last_update_time = 0.0
      update_interval = 1.0 if dashboard.is_tty else 30.0
      if not dashboard.is_tty:
        logging.warning(
            "Non-TTY terminal detected. Update interval is set to"
            f" {update_interval} seconds. For real-time progress updates,"
            " please run in an interactive TTY terminal."
        )

      while active_futures:
        # Drain IPC queue for live progress updates
        for msg in ipc_server.pull_messages():
          _process_testbed_execution_events(msg, tb_progress_states)

        # Check completion states
        done_futures = [f for f in active_futures if f.done()]
        for f in done_futures:
          tb_name = active_futures.pop(f)
          try:
            res = f.result()
            exit_codes[tb_name] = res.exit_code
            resolved_mapping[tb_name] = res.executed_tests
            tb_durations[tb_name] = res.duration_seconds
          except Exception as e:
            logging.error("Testbed %s: Exception raised: %s", tb_name, e)
            exit_codes[tb_name] = -1
            tb_durations[tb_name] = 0.0

        now = time.monotonic()
        if done_futures or (now - last_update_time) >= update_interval:
          last_update_time = now
          status_lines = []
          for _, tb_name in futures_mapping.items():
            tb_state = tb_progress_states.get(
                tb_name, TestbedProgressState({}, False, False, None)
            )
            status_lines.extend(
                format_testbed_progress_lite(
                    tb_name, tb_state, dashboard.is_tty
                )
            )

          dashboard.update(status_lines)

        time.sleep(1.0)

      # Wait for in-flight client socket transmissions to finish, then drain
      ipc_server.wait_until_idle(timeout=1.0)
      for msg in ipc_server.pull_messages():
        _process_testbed_execution_events(msg, tb_progress_states)

    return exit_codes, tb_durations, tb_progress_states
  except KeyboardInterrupt:
    is_cancelled = True
    logging.info(
        "Parallel execution cancelled by operator (Ctrl+C). Terminating..."
    )
    if sys.version_info >= (3, 9):
      executor.shutdown(wait=False, cancel_futures=True)
    else:
      executor.shutdown(wait=False)
    sys.exit(130)
  finally:
    try:
      ipc_server.stop()
    except Exception:
      pass
    if not is_cancelled:
      executor.shutdown(wait=True)


def _get_testbed_rig_mapping(config_content: dict) -> dict[str, str]:
  """Parses the configuration content to extract the mapping of testbed Name to rig_name."""
  tb_rig_names = {}
  try:
    for index, tb in enumerate(config_content.get("TestBeds", [])):
      tb_name = tb.get("Name", f"testbed_{index}")
      rig_name = tb.get("TestParams", {}).get("rig_name")
      if tb_name and rig_name:
        tb_rig_names[tb_name] = rig_name
  except Exception:
    pass
  return tb_rig_names


def _get_subprocess_env() -> dict[str, str]:
  """Constructs and returns the environment dictionary for subprocess execution."""
  env = os.environ.copy()
  current_pythonpath = env.get("PYTHONPATH", "")
  additional_paths = os.pathsep.join([
      get_project_top(),
      get_runners_dir(),
      get_proto_dir(),
  ])
  env["PYTHONPATH"] = (
      f"{additional_paths}{os.pathsep}{current_pythonpath}"
      if current_pythonpath
      else additional_paths
  )
  return env


def _get_test_duration_sec(summary_path: str, test_fqcn: str) -> float:
  """Extracts test duration in seconds from Mobly's test_summary.yaml."""
  if not os.path.exists(summary_path):
    logging.debug("Summary path does not exist: %s", summary_path)
    return 0.0
  total_duration = 0.0
  try:
    with open(summary_path, "r") as f:
      short_name = _get_test_shortname(test_fqcn)
      for d in yaml.safe_load_all(f):
        if (
            isinstance(d, dict)
            and d.get("Type") == "Record"
            and (
                test_fqcn in str(d.get("Test Name") or "")
                or short_name in str(d.get("Test Name") or "")
                or short_name in str(d.get("Test Class") or "")
            )
            and d.get("Begin Time") is not None
            and d.get("End Time") is not None
        ):
          total_duration += (d["End Time"] - d["Begin Time"]) / 1000.0
  except Exception as e:
    logging.warning("Failed to extract duration from %s: %s", summary_path, e)
  return total_duration


def _write_and_log_testbed_summary(
    log_dir: str,
    tb_name: str,
    tb_duration: float,
    tests: list[str],
    tb_state: TestbedProgressState,
) -> None:
  """Builds, writes, and logs the execution summary for a single testbed."""
  tb_log_dir = get_testbed_log_dir(log_dir, tb_name)
  tb_summary_lines: list[str] = []

  def log(msg: str, level: int = logging.INFO) -> None:
    tb_summary_lines.append(msg)
    logging.log(level, msg)

  header_line = f"{'=' * 16} Testbed Execution Summary ({tb_name}) {'=' * 16}"
  log(header_line)
  log(f"Testbed: {tb_name}")
  log(f"Output Directory: {tb_log_dir}")

  if not tests:
    if tb_state.exit_code is None or tb_state.exit_code != 0:
      log(
          f"Testbed execution failed (exit code: {tb_state.exit_code})",
          level=logging.ERROR,
      )
    else:
      log("No tests are discovered or resolved")
  else:
    recorded_map = tb_state.test_statuses

    summaries = []
    for test_fqcn in tests:
      short_name = _get_test_shortname(test_fqcn)
      raw_status, detail = recorded_map.get(
          short_name, (RtsTestStatus.PENDING.value, "")
      )
      if hasattr(raw_status, "value"):
        raw_status = raw_status.value
      summary_path = get_test_summary_path(log_dir, tb_name, test_fqcn)
      duration_s = _get_test_duration_sec(summary_path, test_fqcn)
      summaries.append({
          "name": f"[{short_name}]",
          "status": f"({raw_status})",
          "runtime": f" [Runtime: {duration_s:.1f}s]",
          "detail": detail,
          "raw_status": raw_status,
      })

    max_name_len = max_status_len = max_runtime_len = 0
    passed_count = failed_count = skipped_count = pending_count = 0
    for s in summaries:
      max_name_len = max(max_name_len, len(s["name"]))
      max_status_len = max(max_status_len, len(s["status"]))
      max_runtime_len = max(max_runtime_len, len(s["runtime"]))
      status = s["raw_status"]
      if status in (
          RtsTestStatus.PASS.value,
          RtsTestStatus.PASS_WARN.value,
          RtsTestStatus.FAIL_WARN.value,
      ):
        passed_count += 1
      elif status == RtsTestStatus.FAIL.value:
        failed_count += 1
      elif status == RtsTestStatus.SKIP.value:
        skipped_count += 1
      elif status == RtsTestStatus.PENDING.value:
        pending_count += 1

    log(f"Total Testbed Runtime: {tb_duration:.1f}s")
    total_tests = len(summaries)
    pass_ratio = (
        (passed_count / total_tests * 100.0) if total_tests > 0 else 0.0
    )

    summary_level = (
        logging.ERROR
        if (failed_count > 0 or pending_count > 0)
        else logging.INFO
    )
    pending_str = f", Pending: {pending_count}" if pending_count > 0 else ""
    log(
        f"Total: {total_tests}, Passed: {passed_count}, Failed: {failed_count},"
        f" Skipped: {skipped_count}{pending_str}, Compatibility Score"
        f" (Passed/Total): {pass_ratio:.1f}%",
        level=summary_level,
    )
    log("Assigned Tests:")
    for s in summaries:
      padded_name = s["name"].ljust(max_name_len)
      padded_status = s["status"].ljust(max_status_len)
      padded_runtime = s["runtime"].ljust(max_runtime_len)
      line_parts = [f"  - {padded_name} {padded_status}{padded_runtime}"]
      if s["detail"]:
        line_parts.append(f"Detail: {s['detail']}")

      line_msg = " ".join(line_parts)
      raw_status = s["raw_status"]
      if raw_status in (RtsTestStatus.FAIL.value, RtsTestStatus.PENDING.value):
        log(line_msg, level=logging.ERROR)
      elif raw_status in (
          RtsTestStatus.FAIL_WARN.value,
          RtsTestStatus.PASS_WARN.value,
      ):
        log(line_msg, level=logging.WARNING)
      else:
        log(line_msg, level=logging.INFO)

  log("=" * len(header_line))

  # Write summary to file
  summary_txt_path = os.path.join(tb_log_dir, "testbed_execution_summary.txt")
  try:
    os.makedirs(tb_log_dir, exist_ok=True)
    with open(summary_txt_path, "w") as f_sum:
      f_sum.write("\n".join(tb_summary_lines) + "\n")
  except OSError as e:
    logging.warning(
        "Failed to write testbed summary to %s: %s", summary_txt_path, e
    )


def _write_and_log_execution_summary(
    log_dir: str,
    temp_configs: list[tuple[str, str]],
    resolved_mapping: dict[str, list[str]],
    start_run_time: float,
    tb_durations: dict[str, float],
    tb_progress_states: dict[str, TestbedProgressState],
) -> None:
  """Builds, writes, and logs the execution summary for all testbeds."""
  header_line = "=============== Execution Summary ==============="
  logging.info(header_line)
  for tb_name, _ in temp_configs:
    tests = resolved_mapping.get(tb_name, [])
    tb_duration = tb_durations.get(tb_name, 0.0)
    tb_state = tb_progress_states.get(
        tb_name, TestbedProgressState({}, False, False, None)
    )
    _write_and_log_testbed_summary(
        log_dir, tb_name, tb_duration, tests, tb_state
    )

  total_elapsed = int(time.monotonic() - start_run_time)
  logging.info("Total suite execution time: %ds", total_elapsed)
  logging.info("=" * len(header_line))


def main() -> int:
  """CLI bootstrap launcher delegating execution to Universal Host Orchestrator."""
  args, remaining_args = parse_args()

  # Verify that the executor script exists.
  if not os.path.exists(get_executor_path()):
    logging.error("Required executor script not found: %s", get_executor_path())
    return 1

  config_path = os.path.abspath(args.config)
  if not os.path.exists(config_path):
    logging.error("Config file not found: %s", config_path)
    return 1

  # Load master capabilities matrix
  matrix_path = os.path.join(
      get_project_top(), "config", "rig_capabilities_matrix.yaml"
  )
  capabilities_matrix = {}
  if os.path.exists(matrix_path):
    with open(matrix_path, "r") as f:
      capabilities_matrix = yaml.safe_load(f) or {}
  else:
    logging.warning("Rig capabilities matrix not found: %s", matrix_path)

  # Load configuration yaml file
  try:
    with open(config_path, "r") as f:
      config_content = yaml.safe_load(f) or {}
  except Exception as e:
    logging.error("Failed to parse YAML configuration %s: %s", config_path, e)
    return 1

  # Load raw config to map testbed name to rig_name
  tb_rig_names = _get_testbed_rig_mapping(config_content)

  # Resolve target testbeds using connected devices and CLI flags
  target_testbeds = resolve_target_testbeds(config_content, args)
  is_parallel = args.parallel and len(target_testbeds) > 1

  # Create isolated temp configs for each targeted testbed
  temp_configs = create_temp_configs(
      config_content, target_testbeds, args, is_parallel
  )

  log_dir = _create_log_dir(args.log_dir)

  start_run_time = time.monotonic()
  try:
    resolved_mapping = resolve_tests_for_testbeds(temp_configs, args)
    logging.debug("Resolved tests for testbeds: %s", resolved_mapping)

    logging.info("Target Testbeds and Assigned Tests:")
    for tb_name, _ in temp_configs:
      tests = resolved_mapping.get(tb_name, [])
      rig_name = tb_rig_names.get(tb_name, "unknown")
      capabilities = capabilities_matrix.get(rig_name, [])
      logging.info(
          "  - %s (Rig: %s, Capabilities: %s):",
          tb_name,
          rig_name,
          capabilities,
      )
      if tests:
        for test in tests:
          logging.info("    - %s", test)
      else:
        logging.info("    - (no tests assigned from config or CLI)")

    exit_codes, tb_durations, tb_progress_states = execute_parallel_pool(
        temp_configs,
        resolved_mapping,
        remaining_args,
        log_dir,
    )
  finally:
    # Clean up all temp configs
    for _, path in temp_configs:
      if os.path.exists(path):
        os.remove(path)

  consolidate_reports(log_dir, temp_configs, resolved_mapping)
  _write_and_log_execution_summary(
      log_dir,
      temp_configs,
      resolved_mapping,
      start_run_time,
      tb_durations,
      tb_progress_states,
  )

  failures = [name for name, code in exit_codes.items() if code != 0]
  if failures:
    logging.error("Run completed with failures in testbeds: %s", failures)
    return 1
  else:
    logging.info("All testbeds executed successfully.")
    return 0


if __name__ == "__main__":
  sys.exit(main())
