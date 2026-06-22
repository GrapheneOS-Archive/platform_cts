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

import audio_rts_api_pb2
import audio_rts_api_pb2_grpc
import grpc
from mobly import asserts
from mobly import base_test
from mobly import test_runner
from mobly.controllers import android_device
from mobly.controllers.android_device_lib import adb
from services import test_sync_servicer
from snippet_uiautomator import uiautomator
import yaml

# Port for the device to connect to
_DEVICE_GRPC_PORT = 8080
_DEFAULT_GRPC_HOST_PORT = 50001
_GRPC_SHUTDOWN_GRACE_SEC = 5

# gRPC server settings
_GRPC_SERVER_MAX_WORKERS = 10
_GRPC_SERVER_ADDRESS = "127.0.0.1"


class RtsTestExecutor(base_test.BaseTestClass):
  """Universal Mobly test suite coordinating dynamic Client-Push discovery and sequential execution."""

  server: grpc.Server | None = None
  grpc_host_port: int = _DEFAULT_GRPC_HOST_PORT
  device_grpc_port: int = _DEVICE_GRPC_PORT
  dut: android_device.AndroidDevice | None = None

  sync_servicer: test_sync_servicer.TestSyncServicer | None = None

  _PACKAGE: str = "com.android.cts.verifier"

  @property
  def dryrun(self) -> bool:
    """Evaluates if dryrun mode is active."""
    dryrun_param = self.user_params.get("dryrun", False)
    if isinstance(dryrun_param, str):
      return dryrun_param.lower() == "true"
    return bool(dryrun_param)

  def setup_test(self) -> None:
    """Ensures a clean sandbox state before each verification module."""
    if self.sync_servicer:
      self.sync_servicer.reset_state()

    test_name = (
        self.current_test_info.name
        if hasattr(self, "current_test_info")
        else "Unknown Test"
    )
    logging.info("========== STARTING TEST: %s ==========", test_name)
    logging.info("Stopping %s to ensure clean state.", self._PACKAGE)
    self.dut.adb.shell(["am", "force-stop", self._PACKAGE])

  def teardown_test(self) -> None:
    """Cleans up the sandbox state after each verification module."""
    logging.info("Stopping %s after test.", self._PACKAGE)
    self.dut.adb.shell(["am", "force-stop", self._PACKAGE])

    test_name = (
        self.current_test_info.name
        if hasattr(self, "current_test_info")
        else "Unknown Test"
    )
    if hasattr(self, "current_test_info"):
      test_log_path = os.path.join(
          self.current_test_info.output_path, "test_log.DEBUG"
      )
      logging.info("--> Test log available at: %s", test_log_path)

    logging.info("========== FINISHED TEST: %s ==========", test_name)

  def setup_generated_tests(self) -> None:
    """Initializes infrastructure, executes dynamic discovery, and generates tests."""
    logging.debug("Start RtsTestExecutor.setup_generated_tests")
    self.dut = self.register_controller(android_device)[0]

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

    self._start_grpc_server_and_forwarding()
    registered_entries = self._discover_verification_targets()
    self._executable_targets = self._filter_targets_by_user_params(
        registered_entries
    )

    if self.dryrun:
      logging.info(
          "DRY-RUN MODE ACTIVE: Discovered targets printed on console; no"
          " test executed."
      )
      return

    if not self._executable_targets:
      logging.info(
          "Skipping execution: zero executable verification targets matched"
          " active parameters."
      )
      return

    def get_test_name(target_name: str) -> str:
      return f"test_{target_name}"

    arg_sets = [(t,) for t in self._executable_targets]
    self.generate_tests(
        test_logic=self.run_rts_test,
        name_func=get_test_name,
        arg_sets=arg_sets,
    )

  def _start_grpc_server_and_forwarding(self) -> None:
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
      raise RuntimeError(f"Failed to set up adb reverse: {e}") from e

    self.dut.services.register(
        uiautomator.ANDROID_SERVICE_NAME, uiautomator.UiAutomatorService
    )

  def _discover_verification_targets(
      self,
  ) -> list[audio_rts_api_pb2.RtsTestEntry]:
    """Transmits discovery intent to DUT and returns dynamically registered targets."""
    logging.info("Requesting verification targets from DUT...")
    cmd = [
        "am",
        "start-foreground-service",
        "-n",
        f"{self._PACKAGE}/.audio.rts.services.RtsExecutionService",
        "-a",
        f"{self._PACKAGE}.action.LIST_TESTS",
        "--ei",
        "port",
        str(self.device_grpc_port),
    ]
    self.dut.adb.shell(cmd)

    try:
      registered_entries = self.sync_servicer.wait_for_test_registration(
          timeout=15.0
      )
    except TimeoutError:
      registered_entries = []
    if not registered_entries:
      logging.warning(
          "No registered verification targets received from DUT via"
          " RegisterRtsTests."
      )
      return []
    return registered_entries

  def _filter_targets_by_user_params(
      self, registered_entries: list[audio_rts_api_pb2.RtsTestEntry]
  ) -> list[str]:
    """Filters discovered verification entries by specific test name and hardware capabilities."""
    logging.info("==================================================")
    logging.info(
        "DUT Client-Push Discovered Test Registry (%d targets):",
        len(registered_entries),
    )
    for entry in registered_entries:
      logging.info(
          "  - %s | Hardware: %s",
          entry.test_name,
          list(entry.required_hardware),
      )
    logging.info("==================================================")

    if self.dryrun:
      logging.info("DRY-RUN MODE ACTIVE: Skipping test execution.")
      return []

    requested_tests = self.user_params.get("tests", "")
    if isinstance(requested_tests, str):
      requested_tests = requested_tests.split(",")

    req_set = (
        {str(t).strip() for t in requested_tests if str(t).strip()}
        if requested_tests
        else set()
    )

    # Validation: If the user explicitly requested specific tests, verify they actually exist on the DUT.
    if req_set:
      discovered_names = {entry.test_name for entry in registered_entries}
      invalid_tests = req_set - discovered_names
      if invalid_tests:
        raise ValueError(
            "Requested tests not supported or discovered on DUT:"
            f" {list(invalid_tests)}"
        )

    target_list = []

    # Load the master capability matrix from YAML
    matrix_path = os.path.join(
        os.path.dirname(__file__),
        "..",
        "config",
        "rig_capabilities_matrix.yaml",
    )
    capabilities_matrix = {}
    if os.path.exists(matrix_path):
      try:
        with open(matrix_path, "r") as f:
          capabilities_matrix = yaml.safe_load(f) or {}
      except yaml.YAMLError as e:
        logging.error("Failed to parse YAML matrix: %s", e)
    else:
      logging.warning("Capabilities matrix not found at: %s", matrix_path)

    # Extract the rig_name from the active Mobly TestBed parameters
    rig_name = self.user_params.get("rig_name")
    if not rig_name:
      err_msg = (
          "Missing 'rig_name' in Mobly TestParams configuration! "
          "You must specify the active rig name."
      )
      logging.error(err_msg)
      raise ValueError(err_msg)

    rig_name = rig_name.lower()
    if rig_name not in capabilities_matrix:
      err_msg = (
          f"Rig name '{rig_name}' is not defined in "
          "rig_capabilities_matrix.yaml!"
      )
      logging.error(err_msg)
      raise ValueError(err_msg)

    raw_caps = capabilities_matrix.get(rig_name) or []
    rig_capabilities_list = (
        [raw_caps] if isinstance(raw_caps, str) else list(raw_caps)
    )

    legacy_hw = self.user_params.get("hardware", "")
    if legacy_hw:
      if isinstance(legacy_hw, str):
        rig_capabilities_list.extend(legacy_hw.split(","))
      else:
        rig_capabilities_list.extend(legacy_hw)

    rig_capabilities = {
        str(cap).strip().upper()
        for cap in rig_capabilities_list
        if str(cap).strip()
    }

    for entry in registered_entries:
      # 1. Filter by explicitly requested tests (CLI manual override)
      if req_set and entry.test_name not in req_set:
        continue

      # 2. Capability-Based Routing: Does the rig have ALL hardware this test requires?
      test_requirements = {
          req.strip().upper() for req in entry.required_hardware if req.strip()
      }

      if not test_requirements.issubset(rig_capabilities):
        missing = test_requirements - rig_capabilities
        logging.warning(
            "Skipping %s (Rig lacks required hardware: %s)",
            entry.test_name,
            list(missing),
        )
        continue

      target_list.append(entry.test_name)

    if not target_list:
      logging.warning(
          "No registered verification targets matched active parameters."
      )
    else:
      logging.info(
          "Successfully resolved %d executable verification targets: %s",
          len(target_list),
          target_list,
      )
    return target_list

  def run_rts_test(
      self,
      test_name: str,
      timeout_sec: int = 300,
      audio_api: int = 8192,
      **extras,
  ) -> None:
    """Executes the full RTS test lifecycle: launches on DUT and asserts result."""
    logging.info("Initiating RTS Test Lifecycle for: %s", test_name)

    cmd = [
        "am",
        "start",
        "-n",
        f"{self._PACKAGE}/.audio.rts.RtsTestActivity",
        "-a",
        f"{self._PACKAGE}.action.START_RTS_TEST",
        "--es",
        "test_name",
        test_name,
        "--ei",
        "audio_api",
        str(audio_api),
        "--ei",
        "port",
        str(self.device_grpc_port),
    ]
    for key, val in extras.items():
      cmd.extend(["--es" if isinstance(val, str) else "--ei", key, str(val)])
    self.dut.adb.shell(cmd)

    multiplier = float(self.user_params.get("timeout_multiplier", 1.0))
    scaled_timeout = int(timeout_sec * multiplier)

    self.wait_and_assert_rts_test_result(test_name, timeout=scaled_timeout)

  def wait_and_assert_rts_test_result(
      self, component_name: str, timeout: int = 30
  ) -> None:
    """Waits for test completion and asserts PASS or SKIP."""
    logging.info(
        "Waiting for %s to complete (timeout=%ds)...", component_name, timeout
    )
    start_time = time.time()
    while time.time() - start_time < timeout:
      if self.sync_servicer.wait_for_test_completion(timeout=5):
        break
      try:
        pids = self.dut.adb.shell(f"pidof {self._PACKAGE}").strip()
        if not pids:
          raise RuntimeError(
              f"[{component_name}] {self._PACKAGE} crashed or stopped"
              " prematurely during test."
          )
      except adb.AdbError:
        raise RuntimeError(
            f"[{component_name}] {self._PACKAGE} process not found on device."
        ) from None
    else:
      raise TimeoutError(
          f"Test timed out waiting for {component_name} completion."
      )

    result = self.sync_servicer.get_test_result()
    asserts.assert_is_not_none(
        result, f"[{component_name}] Test result not received from device."
    )

    verdict_str = audio_rts_api_pb2.RtsTestResult.Name(result)
    logging.info("GRPC_VERDICT: %s", verdict_str)

    if result not in (
        audio_rts_api_pb2.TEST_RESULT_PASSED,
        audio_rts_api_pb2.TEST_RESULT_SKIPPED,
    ):
      asserts.fail(
          f"[{component_name}] Test explicitly failed on device with result:"
          f" {verdict_str}"
      )

    logging.info("%s completed successfully.", component_name)

  def teardown_class(self) -> None:
    """Tears down the universal executor class."""
    logging.info("Start RtsTestExecutor.teardown_class")
    if self.dut is not None:
      try:
        self.dut.adb.reverse(["--remove", f"tcp:{self.device_grpc_port}"])
        logging.info("ADB reverse forwarding rule successfully removed.")
      except adb.AdbError as e:
        logging.warning("Failed to remove adb reverse: %s", e)

    if self.server:
      self.server.stop(grace=_GRPC_SHUTDOWN_GRACE_SEC)
      logging.info("gRPC server stopped")


if __name__ == "__main__":
  test_runner.main()
