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

from __future__ import annotations

from concurrent import futures
import logging
import os
import sys
import time
from typing import Any

from adl.proto.testmetrics import ctsv_audio_metrics_pb2 as audio_metrics
import audio_rts_api_pb2
import audio_rts_api_pb2_grpc
from google.protobuf import json_format
import grpc
from mobly import asserts
from mobly import base_test
from mobly import signals
from mobly import test_runner
from mobly.controllers import android_device
from mobly.controllers.android_device_lib import adb
from rig.rig_driver_base import RigDriverBase
from rig.rig_driver_factory import RigDriverFactory
from services import rig_control_servicer
from services import test_sync_servicer
from utils import rts_constants
from utils.ipc import IpcClient
from utils.ipc import IpcConnectionInfo
from utils.ipc import PullTestResultsRequest
from utils.ipc import ResolvedTargetsEvent
from utils.ipc import RtsTestStatus
from utils.ipc import TestResultEvent
from utils.ipc import TestStatusChangeEvent
import yaml

# Types for audio test metrics
TestStatus = audio_metrics.CtsVerifierAudioTestCases.TestStatus
AudioTestInfo = audio_metrics.CtsVerifierAudioTestCases.AudioTestInfo
SkipReason = AudioTestInfo.SkipReason
AudioTestHarness = AudioTestInfo.AudioTestHarness

# Port for the device to connect to
_DEVICE_GRPC_PORT = 8080
_GRPC_SHUTDOWN_GRACE_SEC = 5

# gRPC server settings
_GRPC_SERVER_MAX_WORKERS = 10
_GRPC_SERVER_ADDRESS = "127.0.0.1"


def _get_test_shortname(test_fqcn: str) -> str:
  """Returns the short name of the test."""
  return test_fqcn.split(".")[-1]


def _format_capability_name(cap_val: int | str) -> str:
  """Normalizes and validates a capability against proto RigCapability enum.

  Raises:
    ValueError: If cap_val is not a valid defined RigCapability in proto.
  """
  if isinstance(cap_val, int):
    return audio_rts_api_pb2.RigCapability.Name(cap_val)

  name = str(cap_val).strip().upper()
  audio_rts_api_pb2.RigCapability.Value(name)
  return name


class RtsTestExecutor(base_test.BaseTestClass):
  """Universal Mobly test suite.

  Coordinates dynamic Client-Push discovery and test execution.
  """

  server: grpc.Server | None = None
  grpc_host_port: int = 0
  device_grpc_port: int = _DEVICE_GRPC_PORT
  dut: android_device.AndroidDevice | None = None
  test_shortname_to_fqcn_mapping: dict[str, str] = {}
  ipc_client: IpcClient | None = None

  sync_servicer: test_sync_servicer.TestSyncServicer | None = None
  rig_servicer: rig_control_servicer.RigControlServicer | None = None
  rig_driver: RigDriverBase | None = None
  _rig_info: dict[str, Any] = {}
  _pre_run_executed: bool = False
  _PACKAGE: str = "com.android.cts.verifier"

  @property
  def tb_name(self) -> str:
    return self.user_params.get("tb_name", "unknown_testbed")

  def __init__(self, configs):
    super().__init__(configs)

    matrix_path = os.path.join(
        os.path.dirname(__file__),
        "..",
        "config",
        "rig_capabilities_matrix.yaml",
    )
    if not os.path.exists(matrix_path):
      raise FileNotFoundError(
          f"Capabilities matrix file not found at: {matrix_path}"
      )

    try:
      with open(matrix_path, "r") as f:
        self._capability_matrix = yaml.safe_load(f) or {}
    except yaml.YAMLError as e:
      raise ValueError(
          f"Failed to parse YAML matrix at {matrix_path}: {e}"
      ) from e

    ipc_info = self.user_params.get("ipc_connection_info")
    if ipc_info:
      conn_info = (
          ipc_info
          if isinstance(ipc_info, IpcConnectionInfo)
          else IpcConnectionInfo.from_dict(ipc_info)
      )
      self.ipc_client = IpcClient(connection_info=conn_info)
    else:
      self.ipc_client = None

  def setup_class(self) -> None:
    """Class-level setup."""
    # self.dut is registered and initialized during pre_run dynamic discovery
    first_run_param = self.user_params.get("first_run", True)
    first_run = (
        first_run_param.lower() == "true"
        if isinstance(first_run_param, str)
        else bool(first_run_param)
    )

    if first_run:
      logging.info(
          "Stopping %s on first run to ensure clean state.", self._PACKAGE
      )
      self.dut.adb.shell(["am", "force-stop", self._PACKAGE])
    else:
      logging.info("Warm start: %s is already running.", self._PACKAGE)

  def setup_test(self) -> None:
    """Ensures a clean sandbox state before each verification module."""
    if self.sync_servicer:
      self.sync_servicer.reset_state()

    logging.info("========== STARTING TEST ==========")

  def teardown_test(self) -> None:
    """Cleans up the sandbox state after each verification module."""
    logging.info(
        "Preserving running state of %s for next test case.", self._PACKAGE
    )

    if hasattr(self, "current_test_info"):
      test_log_path = os.path.join(
          os.path.dirname(self.log_path), "test_log.DEBUG"
      )
      logging.info("--> Test log available at: %s", test_log_path)

    logging.info("========== FINISHED TEST ==========")

  def _unlock_and_wake_device(self) -> None:
    """Wakes screen and dismisses keyguard."""
    try:
      logging.info("Ensuring device is awake and unlocked...")
      # Wake screen (does not turn off if already awake)
      self.dut.adb.shell(["input", "keyevent", "KEYCODE_WAKEUP"])
      # Dismiss lockscreen (if Swipe/None)
      self.dut.adb.shell(["wm", "dismiss-keyguard"])
    except Exception as e:
      logging.warning("Failed to wake or unlock device via ADB: %s", e)

  def pre_run(self) -> None:
    """Initializes infrastructure, executes dynamic discovery, and generates tests."""
    if self._pre_run_executed:
      return
    self._pre_run_executed = True

    if self.ipc_client is None:
      asserts.fail(
          "No IPC client is configured. Messages and events will not be"
          " transmitted to the orchestrator."
      )

    logging.debug("Start RtsTestExecutor.pre_run")
    self.dut = self.register_controller(android_device)[0]
    self._unlock_and_wake_device()

    # Inject custom console formatter to strip Mobly's hardcoded tracebacks
    class ConsoleFormatter(logging.Formatter):

      def formatException(self, ei):
        return ""

      def format(self, record):
        s = super().format(record)
        if record.exc_text:
          s = s.replace("\n" + record.exc_text, "")
          s = s.replace(record.exc_text, "")
        return s

    root_logger = logging.getLogger()
    for handler in root_logger.handlers:
      if isinstance(handler, logging.StreamHandler) and not isinstance(
          handler, logging.FileHandler
      ):
        if handler.formatter:
          # pylint: disable=protected-access
          original_fmt = handler.formatter._fmt
        else:
          original_fmt = "%(asctime)s - %(levelname)s - %(message)s"
        handler.setFormatter(ConsoleFormatter(original_fmt))

    self._rig_info = self._resolve_rig_info(self._capability_matrix)
    self._start_grpc_server_and_forwarding(self._rig_info)

    if self.user_params.get("sync_results"):
      logging.info("Result Sync mode enabled.")
      try:
        self.execute_result_sync_from_ipc()
      finally:
        # Dedicated result sync in a subprocess: call teardown_class() to
        # clean up the gRPC server and ADB reverse rules before exiting.
        self.teardown_class()
      sys.exit(0)
    req_tests = self._get_requested_tests_from_params()

    # If FQCN targets are explicitly requested, skip discovery and execute them
    # directly.
    if bool(req_tests) and all("." in t for t in req_tests):
      logging.info("Executing FQCN targets directly. Skipping discovery.")
      self._executable_targets = list(req_tests)
      self.test_shortname_to_fqcn_mapping = {
          _get_test_shortname(t): t for t in self._executable_targets
      }
    else:
      registered_entries = self._discover_verification_targets()
      self._executable_targets = self._filter_targets_by_user_params(
          registered_entries
      )

    if self.user_params.get("discovery_mode", False):
      logging.info(
          "Discovery mode active: Emitting %d targets and exiting.",
          len(self._executable_targets),
      )
      self.ipc_client.emit(
          ResolvedTargetsEvent(
              tb_name=self.tb_name,
              targets=self._executable_targets,
              display_mode=self.sync_servicer.get_display_mode(),
              device_metadata=self.sync_servicer.get_device_metadata(),
          )
      )
      # Dedicated discovery in a subprocess: call teardown_class() to
      # clean up the gRPC server and ADB reverse rules before exiting.
      self.teardown_class()
      sys.exit(0)

    if not self._executable_targets:
      logging.info(
          "Skipping execution: zero executable verification targets matched"
          " active parameters."
      )
      return

    def get_mobly_test_name(target_name: str) -> str:
      return f"test_{target_name}"

    arg_sets = [(t,) for t in self._executable_targets]
    self.generate_tests(
        test_logic=self.run_rts_test,
        name_func=get_mobly_test_name,
        arg_sets=arg_sets,
    )

  def execute_result_sync_from_ipc(self) -> None:
    """Executes result sync by fetching peer results via IPC socket."""
    logging.info("=" * 40)
    logging.info("Result Sync: Requesting results to sync...")
    response = self.ipc_client.request(
        PullTestResultsRequest(tb_name=self.tb_name)
    )
    if response and hasattr(response, "results"):
      results = response.results
      logging.info(
          "Received %d test results to sync.",
          len(results),
      )
      self.sync_results(results)
      logging.info("Result Sync completed successfully.")
    else:
      asserts.fail("No response received from host IPC server for result sync.")

  def _start_grpc_server_and_forwarding(
      self, rig_config: dict[str, Any]
  ) -> None:
    """Spawns the local gRPC host server and sets up ADB reverse port forwarding."""
    requested_port = self.user_params.get("grpc_host_port", 0)
    self.device_grpc_port = self.user_params.get(
        "device_grpc_port", _DEVICE_GRPC_PORT
    )

    self.server = grpc.server(
        futures.ThreadPoolExecutor(max_workers=_GRPC_SERVER_MAX_WORKERS)
    )

    self.sync_servicer = test_sync_servicer.TestSyncServicer()
    audio_rts_api_pb2_grpc.add_TestSyncServiceServicer_to_server(
        self.sync_servicer, self.server
    )
    logging.info("TestSyncServicer registered.")

    self.rig_driver = RigDriverFactory.create_driver(rig_config)
    self.rig_servicer = rig_control_servicer.RigControlServicer(
        rig_driver=self.rig_driver,
        rig_capability_set=rig_config["capabilities"],
    )
    audio_rts_api_pb2_grpc.add_RigControlServiceServicer_to_server(
        self.rig_servicer, self.server
    )
    logging.info("RigControlServicer registered.")

    try:
      server_credentials = grpc.local_server_credentials()
      assigned_port = self.server.add_secure_port(
          f"{_GRPC_SERVER_ADDRESS}:{requested_port}", server_credentials
      )
      self.grpc_host_port = assigned_port
      self.server.start()
      logging.info("gRPC server started on port %d", self.grpc_host_port)
    except Exception as e:
      raise RuntimeError(f"Failed to start gRPC server: {e}") from e

    # Proactively clean up pre-existing adb reverse rules for target port
    try:
      rules_list = self.dut.adb.reverse(["--list"])
      if isinstance(rules_list, bytes):
        rules_list = rules_list.decode("utf-8")
      for line in rules_list.splitlines():
        if f"tcp:{self.device_grpc_port}" in line:
          logging.info(
              "Found conflicting reverse rule: %s. Cleaning up...", line.strip()
          )
          self.dut.adb.reverse(["--remove", f"tcp:{self.device_grpc_port}"])
    except Exception as e:
      logging.warning("Failed to list/clean existing adb reverse rules: %s", e)

    try:
      self.dut.adb.reverse(
          [f"tcp:{self.device_grpc_port}", f"tcp:{self.grpc_host_port}"]
      )
      logging.info(
          "ADB reverse forwarding set up: device:%d -> host:%d",
          self.device_grpc_port,
          self.grpc_host_port,
      )
    except Exception as e:
      self.server.stop(grace=_GRPC_SHUTDOWN_GRACE_SEC)
      raise RuntimeError(f"Failed to set up adb reverse forwarding: {e}") from e

  def _discover_verification_targets(
      self,
  ) -> list[audio_rts_api_pb2.RtsTestEntry]:
    """Transmits discovery intent to DUT and returns dynamically registered targets."""
    logging.info("Requesting verification targets from DUT...")
    cmd = [
        "am",
        "start",
        "-n",
        f"{self._PACKAGE}/.audio.rts.RtsTestActivity",
        "-a",
        f"{self._PACKAGE}.action.LIST_TESTS",
        "--ei",
        "port",
        str(self.device_grpc_port),
    ]
    self.dut.adb.shell(cmd)

    try:
      registered_entries, device_display_mode = (
          self.sync_servicer.wait_for_test_registration(timeout=15.0)
      )
    except TimeoutError:
      registered_entries = []
      device_display_mode = ""
    if not registered_entries:
      logging.warning(
          "No registered verification targets received from DUT via"
          " RegisterRtsTests."
      )
      return []

    expected_display_mode = (
        self.user_params.get("display_mode")
        or rts_constants.DISPLAY_MODE_UNFOLDED
    )
    if device_display_mode.lower() != expected_display_mode.lower():
      raise ValueError(
          f"Display mode mismatch! Device reported '{device_display_mode}'"
          f" but host configuration expected '{expected_display_mode}'."
          " Aborting execution."
      )

    self.test_shortname_to_fqcn_mapping = {
        _get_test_shortname(entry.test_fqcn): entry.test_fqcn
        for entry in registered_entries
    }

    return registered_entries

  def _get_requested_tests_from_params(self) -> set[str]:
    """Parses and sanitizes the requested tests from user_params."""
    requested_tests = self.user_params.get("tests", "")
    if isinstance(requested_tests, str):
      requested_tests = requested_tests.split(",")

    return (
        {
            str(test_shortname).strip()
            for test_shortname in requested_tests
            if str(test_shortname).strip()
        }
        if requested_tests
        else set()
    )

  def _validate_requested_tests(self, requested_set: set[str]) -> None:
    """Verifies that all requested short names actually exist on the DUT."""
    if not requested_set:
      return
    invalid_tests = {
        test_shortname
        for test_shortname in requested_set
        if test_shortname not in self.test_shortname_to_fqcn_mapping.keys()
    }
    if invalid_tests:
      raise ValueError(
          "Requested tests not supported or discovered on DUT:"
          f" {list(invalid_tests)}"
      )

  def _resolve_rig_info(
      self, capability_matrix: dict[str, Any]
  ) -> dict[str, Any]:
    """Resolves the active rig's hardware capabilities and connection info."""
    rig_name = self.user_params.get("rig_name")
    if not rig_name:
      raise ValueError("Missing 'rig_name' in Mobly TestParams configuration!")

    rig_name = rig_name.lower()
    if rig_name not in capability_matrix:
      raise ValueError(
          f"Rig name '{rig_name}' is not defined in "
          "rig_capabilities_matrix.yaml!"
      )

    rig_entry = capability_matrix.get(rig_name) or {}
    if not isinstance(rig_entry, dict):
      raise ValueError(
          f"Rig entry '{rig_name}' must be defined as a dictionary in YAML!"
      )

    raw_caps = rig_entry.get("capabilities") or []
    driver = rig_entry.get("driver")
    serial_port = self.user_params.get("serial_port")

    if not driver:
      raise ValueError(
          f"Missing required 'driver' definition for rig '{rig_name}' "
          "in rig_capabilities_matrix.yaml!"
      )
    if driver == "teensy" and not serial_port:
      raise ValueError(
          "Missing required 'serial_port' in Mobly TestParams for teensy rig!"
      )

    rig_capabilities_list = (
        [raw_caps] if isinstance(raw_caps, str) else list(raw_caps)
    )

    # Convert and validate rig capabilities once
    rig_caps_set = {
        _format_capability_name(capability)
        for capability in rig_capabilities_list
    }

    return {
        "name": str(rig_name).strip(),
        "capabilities": rig_caps_set,
        "serial_port": str(serial_port).strip() if serial_port else None,
        "driver": str(driver).strip(),
    }

  def _filter_targets_by_user_params(
      self, registered_entries: list[audio_rts_api_pb2.RtsTestEntry]
  ) -> list[str]:
    """Filters discovered verification entries by specific test name and hardware capabilities.

    Args:
      registered_entries: List of discovered RTS test entry objects.

    Returns:
      A list of resolved test name strings.
    """
    logging.info("==================================================")
    logging.info(
        "DUT Client-Push Discovered Test Registry (%d targets):",
        len(registered_entries),
    )
    for entry in registered_entries:
      test_shortname = _get_test_shortname(entry.test_fqcn)
      logging.info(
          "  - %s | Hardware: %s",
          test_shortname,
          [
              _format_capability_name(req)
              for req in entry.required_rig_capabilities
              if req != audio_rts_api_pb2.RIG_CAPABILITY_UNSPECIFIED
          ],
      )
    logging.info("==================================================")

    req_set = self._get_requested_tests_from_params()
    self._validate_requested_tests(req_set)

    effective_rig_capabilities = self._rig_info["capabilities"]
    hardware_param = self.user_params.get("hardware")
    if hardware_param:
      hw_items = (
          hardware_param.split(",")
          if isinstance(hardware_param, str)
          else hardware_param
      )
      chosen_hw = {
          _format_capability_name(item)
          for item in hw_items
          if str(item).strip()
      }
      effective_rig_capabilities = self._rig_info["capabilities"] & chosen_hw
      logging.info(
          "Applied 'hardware' user filter: %s (Effective capabilities: %s)",
          chosen_hw,
          effective_rig_capabilities,
      )

    target_list = []

    for entry in registered_entries:
      # 1. Filter by explicitly requested tests (CLI manual override)
      test_shortname = _get_test_shortname(entry.test_fqcn)
      if req_set and test_shortname not in req_set:
        continue

      test_requirements = {
          _format_capability_name(req)
          for req in entry.required_rig_capabilities
          if req != audio_rts_api_pb2.RIG_CAPABILITY_UNSPECIFIED
      }

      if not test_requirements.issubset(effective_rig_capabilities):
        missing = test_requirements - effective_rig_capabilities
        logging.warning(
            "Skipping %s (Rig lacks required hardware: %s)",
            entry.test_fqcn,
            list(missing),
        )
        if req_set and test_shortname in req_set:
          self.ipc_client.emit(
              TestStatusChangeEvent(
                  test=entry.test_fqcn,
                  status=RtsTestStatus.SKIP,
                  tb_name=self.tb_name,
              )
          )
        continue

      target_list.append(entry.test_fqcn)

    if not target_list:
      logging.warning(
          "No registered verification targets matched active parameters."
      )
    else:
      display_targets = [_get_test_shortname(t) for t in target_list]
      logging.info(
          "Successfully resolved %d executable verification targets: %s",
          len(target_list),
          display_targets,
      )

    return target_list

  def run_rts_test(
      self,
      test_fqcn: str,
      execution_timeout_sec: int = rts_constants.DEFAULT_EXECUTION_TIMEOUT_SEC,
      audio_api: int = 8192,
      **extras,
  ) -> None:
    """Executes the full RTS test lifecycle: launches on DUT and asserts result.

    Args:
      test_fqcn: FQCN of the test case to execute on device.
      execution_timeout_sec: Max allowed duration in seconds for the test.
      audio_api: Flag identifying the audio backend to invoke (Oboe/AAudio/etc).
      **extras: Additional intent parameters to inject on start.
    """
    logging.info("Initiating RTS Test Lifecycle for: %s", test_fqcn)

    multiplier = float(self.user_params.get("timeout_multiplier", 1.0))
    scaled_timeout = int(execution_timeout_sec * multiplier)
    rig_name = self.user_params.get("rig_name", "")

    cmd = [
        "am",
        "start",
        "-n",
        f"{self._PACKAGE}/.audio.rts.RtsTestActivity",
        "-a",
        f"{self._PACKAGE}.action.START_RTS_TEST",
        "--es",
        "test_fqcn",
        test_fqcn,
        "--ei",
        "audio_api",
        str(audio_api),
        "--ei",
        "port",
        str(self.device_grpc_port),
        "--ei",
        rts_constants.EXTRA_EXECUTION_TIMEOUT_SEC,
        str(scaled_timeout),
        "--es",
        "rig_name",
        rig_name,
    ]
    for key, val in extras.items():
      cmd.extend(["--es" if isinstance(val, str) else "--ei", key, str(val)])

    self.ipc_client.emit(
        TestStatusChangeEvent(
            test=test_fqcn,
            status=RtsTestStatus.IN_PROGRESS,
            tb_name=self.tb_name,
        )
    )
    self.dut.adb.shell(cmd)

    try:
      self.wait_and_assert_rts_test_result(
          test_fqcn,
          timeout=scaled_timeout + rts_constants.HOST_TIMEOUT_BUFFER_SEC,
      )
    except Exception as e:
      if isinstance(e, (signals.TestPass, signals.TestSkip)):
        raise

      logging.error(
          "Test execution failed: %s. Forcing stop to reset state.", e
      )
      self.dut.adb.shell(["am", "force-stop", self._PACKAGE])
      detail_str = getattr(e, "details", str(e))
      self.ipc_client.emit(
          TestStatusChangeEvent(
              test=test_fqcn,
              status=RtsTestStatus.FAIL,
              detail=detail_str,
              tb_name=self.tb_name,
          )
      )
      raise

  def _save_rts_test_result(
      self, result: audio_rts_api_pb2.RtsTestResult, output_dir: str
  ) -> None:
    """Serializes and saves the RtsTestResult to JSON."""
    result_json_path = os.path.join(output_dir, "rts_test_result.json")
    try:
      os.makedirs(output_dir, exist_ok=True)
      with open(result_json_path, "w", encoding="utf-8") as f:
        f.write(json_format.MessageToJson(result, indent=2))
      logging.info("Saved RtsTestResult JSON to: %s", result_json_path)
    except Exception as e:
      logging.warning(
          "Failed to save RtsTestResult JSON to %s: %s", result_json_path, e
      )

  def _pull_test_artifacts(
      self, result: audio_rts_api_pb2.RtsTestResult, output_dir: str
  ) -> None:
    """Pulls any generated test artifacts from the device."""
    artifact_dir = result.artifact_dir
    if not artifact_dir:
      return
    try:
      host_artifact_path = os.path.join(output_dir, "artifacts")
      os.makedirs(host_artifact_path, exist_ok=True)
      self.dut.adb.pull([f"{artifact_dir.rstrip('/')}/.", host_artifact_path])
      logging.info(
          "Pulled on-device test artifacts from %s to %s",
          artifact_dir,
          host_artifact_path,
      )
    except adb.AdbError as e:
      logging.warning(
          "Failed to pull on-device test artifacts from %s: %s",
          artifact_dir,
          e,
      )

  def wait_and_assert_rts_test_result(
      self,
      test_fqcn: str,
      timeout: int = rts_constants.DEFAULT_EXECUTION_TIMEOUT_SEC,
  ) -> None:
    """Waits for test completion and asserts PASS or SKIP.

    Args:
      test_fqcn: FQCN of the test target.
      timeout: Maximum duration in seconds to await result.

    Raises:
      RuntimeError: If the DUT application process terminates early.
      TimeoutError: If the execution timeout threshold is exceeded.
    """
    logging.info(
        "Waiting for %s to complete (timeout=%ds)...", test_fqcn, timeout
    )
    start_time = time.time()
    while time.time() - start_time < timeout:
      if self.sync_servicer.wait_for_test_completion(timeout=5):
        break
      try:
        pids = self.dut.adb.shell(f"pidof {self._PACKAGE}").strip()
        if not pids:
          raise RuntimeError(
              f"{self._PACKAGE} crashed or stopped prematurely during test."
          )
      except adb.AdbError:
        raise RuntimeError(
            f"{self._PACKAGE} process not found on device."
        ) from None
    else:
      raise TimeoutError("Test timed out waiting for completion.")

    result = self.sync_servicer.get_test_result()
    asserts.assert_is_not_none(result, "Test result not received from device.")

    # Unpack the nested AudioMetricsRecord protobuf
    asserts.assert_true(
        result.HasField("audio_metrics_record"),
        "Metrics record not received from the test result.",
    )
    metrics_record = result.audio_metrics_record

    # Extract test info block
    test_info = metrics_record.test_info
    status = test_info.test_status
    skip_reason = test_info.skip_reason
    test_detail = test_info.test_detail
    display_mode = test_info.display_mode
    test_harness_str = AudioTestHarness.Name(test_info.test_harness)
    status_str = TestStatus.Name(status)
    skip_reason_str = SkipReason.Name(skip_reason)

    logging.info("--- Test Result Received ---")
    logging.info("Test: %s", test_fqcn)
    logging.info("Display Mode: %s", display_mode)
    logging.info("Test Harness: %s", test_harness_str)
    logging.info("Test Status: %s", status_str)
    if skip_reason:
      logging.info("Skip Reason: %s", skip_reason_str)
    if test_detail:
      logging.info("Test Detail: %s", test_detail)
    logging.info("---------------------------------------")

    status_map = {
        TestStatus.TEST_STATUS_PASSED: RtsTestStatus.PASS,
        TestStatus.TEST_STATUS_MARGINAL_PASSED: RtsTestStatus.PASS_WARN,
        TestStatus.TEST_STATUS_SKIPPED: RtsTestStatus.SKIP,
        TestStatus.TEST_STATUS_FAILED_NOT_YET_MANDATED: RtsTestStatus.FAIL_WARN,
        TestStatus.TEST_STATUS_FAILED: RtsTestStatus.FAIL,
    }
    shortened_status = status_map.get(status, RtsTestStatus.FAIL)
    detail_parts = []
    if status == TestStatus.TEST_STATUS_SKIPPED:
      detail_parts.append(f"(reason: {skip_reason_str})")
    if test_detail:
      detail_parts.append(test_detail)
    detail_str = " ".join(detail_parts)
    self.ipc_client.emit(
        TestStatusChangeEvent(
            test=test_fqcn,
            status=shortened_status,
            detail=detail_str,
            tb_name=self.tb_name,
        )
    )

    self._save_rts_test_result(result, self.current_test_info.output_path)
    self._pull_test_artifacts(result, self.current_test_info.output_path)
    self.ipc_client.emit(
        TestResultEvent(
            test_fqcn=test_fqcn,
            rts_test_result=result,
            tb_name=self.tb_name,
        )
    )

    # Centrally map outcomes directly to Mobly native verdicts & assertions
    if status in (
        TestStatus.TEST_STATUS_PASSED,
        TestStatus.TEST_STATUS_MARGINAL_PASSED,
        TestStatus.TEST_STATUS_FAILED_NOT_YET_MANDATED,
    ):
      logging.info(
          "[%s] Test completed successfully: %s", test_fqcn, status_str
      )

    elif status == TestStatus.TEST_STATUS_SKIPPED:
      asserts.skip(skip_reason_str)

    else:
      logging.error(
          "Test explicitly failed on device with status: %s. Detail: %s",
          status_str,
          test_detail if test_detail else "None",
      )
      asserts.fail(test_detail if test_detail else "")

  def sync_results(
      self,
      results: list[audio_rts_api_pb2.RtsTestResult],
      timeout: float = rts_constants.DEFAULT_RESULT_SYNC_TIMEOUT_SEC,
  ) -> None:
    """Result Sync: Pre-loads peer results, triggers ACTION_SET_TEST_RESULTS on DUT, and waits for ACK."""
    logging.info(
        "Starting Result Sync: Pre-loading %d peer results into gRPC"
        " servicer...",
        len(results),
    )
    self.sync_servicer.set_results_to_sync(results)

    cmd = [
        "am",
        "startservice",
        "-n",
        f"{self._PACKAGE}/.audio.rts.services.RtsExecutionService",
        "-a",
        f"{self._PACKAGE}.action.SET_TEST_RESULTS",
        "--ei",
        "port",
        str(self.device_grpc_port),
    ]
    logging.info(
        "Triggering Result Sync on DUT with port %d...",
        self.device_grpc_port,
    )
    self.dut.adb.shell(cmd)
    logging.info("Triggering Result Sync on DUT. Waiting for completion...")

    success, synced_count, error_msg = (
        self.sync_servicer.wait_for_sync_completion(timeout=timeout)
    )
    if not success:
      raise RuntimeError(
          f"Result Sync failed on DUT: {error_msg} (synced"
          f" {synced_count}/{len(results)} results)."
      )

    logging.info(
        "Result Sync completed successfully on DUT (%d results synced).",
        synced_count,
    )

  def teardown_class(self) -> None:
    """Tears down the universal executor class."""
    logging.debug("Start RtsTestExecutor.teardown_class")
    if self.dut is not None:
      try:
        self.dut.adb.reverse(["--remove", f"tcp:{self.device_grpc_port}"])
        logging.debug("ADB reverse forwarding rule successfully removed.")
      except adb.AdbError as e:
        logging.warning("Failed to remove adb reverse: %s", e)

    if self.server:
      self.server.stop(grace=_GRPC_SHUTDOWN_GRACE_SEC)
      logging.debug("gRPC server stopped")

    if self.rig_driver:
      try:
        self.rig_driver.close()
        logging.debug("Rig driver successfully closed")
      except Exception as e:  # pylint: disable=broad-except
        logging.warning("Failed to close rig driver cleanly: %s", e)


if __name__ == "__main__":
  test_runner.main()
