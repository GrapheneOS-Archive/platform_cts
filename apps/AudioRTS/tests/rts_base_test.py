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
import time

import audio_rts_api_pb2
import audio_rts_api_pb2_grpc
import grpc
from mobly import base_test
from mobly.controllers import android_device
from mobly.controllers.android_device_lib import adb
from services import test_sync_servicer
from snippet_uiautomator import uiautomator

# Port for the device to connect to
_DEVICE_GRPC_PORT = 8080
_DEFAULT_GRPC_HOST_PORT = 50001
_GRPC_SHUTDOWN_GRACE_SEC = 5

# gRPC server settings
_GRPC_SERVER_MAX_WORKERS = 10
_GRPC_SERVER_ADDRESS = "0.0.0.0"


class RtsBaseTest(base_test.BaseTestClass):
  """Base class for audio RTS tests."""

  server: grpc.Server = None
  grpc_host_port: int = _DEFAULT_GRPC_HOST_PORT
  device_grpc_port: int = _DEVICE_GRPC_PORT
  dut: android_device.AndroidDevice = None

  sync_servicer: test_sync_servicer.TestSyncServicer = None

  _PACKAGE: str = "com.android.cts.verifier"

  def setup_test(self) -> None:
    """Ensures a clean state before each test case."""
    super().setup_test()
    logging.info("Stopping %s to ensure clean state.", self._PACKAGE)
    self.dut.adb.shell(["am", "force-stop", self._PACKAGE])

  def teardown_test(self) -> None:
    """Cleans up the state after each test case."""
    logging.info("Stopping %s after test.", self._PACKAGE)
    self.dut.adb.shell(["am", "force-stop", self._PACKAGE])
    super().teardown_test()

  def setup_class(self) -> None:
    """Sets up the test class.

    Initializes the DUT, starts the gRPC server, and sets up ADB reverse
    port forwarding.
    """
    logging.info("Start RtsBaseTest.setup_class")
    self.dut = self.register_controller(android_device)[0]

    requested_port = self.user_params.get("grpc_host_port", 0)
    self.device_grpc_port = self.user_params.get(
        "device_grpc_port", _DEVICE_GRPC_PORT
    )

    # Start gRPC server
    self.server = grpc.server(
        futures.ThreadPoolExecutor(max_workers=_GRPC_SERVER_MAX_WORKERS)
    )

    # Create instances of the new, separated servicer classes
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

    # Setup ADB reverse port forwarding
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

  def run_rts_test(
      self,
      test_name: str,
      timeout_sec: int = 300,  # Default timeout is 5 minutes. Override for longer tests.
      audio_api: int = 8192,
      **extras,
  ) -> None:
    """Executes the full RTS test lifecycle: launches on DUT and asserts result.

    Args:
      test_name: The name of the test to execute.
      timeout_sec: Baseline timeout for the test. For long-running tests (e.g.,
        immersive audio taking 10+ mins), always override this parameter.
      audio_api: The API to test.
      **extras: Additional parameters passed as intent extras.
    """
    logging.info("Initiating RTS Test Lifecycle for: %s", test_name)

    # 1. Construct and execute launch intent
    cmd = [
        "am",
        "start",
        "-n",
        "com.android.cts.verifier/.audio.rts.RtsTestActivity",
        "-a",
        "com.android.cts.verifier.action.START_RTS_TEST",
        "--es",
        "test_name",
        test_name,
        "--ei",
        "audio_api",
        str(audio_api),
    ]
    for key, val in extras.items():
      cmd.extend(["--es" if isinstance(val, str) else "--ei", key, str(val)])
    self.dut.adb.shell(cmd)

    # 2. Calculate dynamic timeouts
    multiplier = float(self.user_params.get("timeout_multiplier", 1.0))
    scaled_timeout = int(timeout_sec * multiplier)

    # 3. Block, poll for crashes, and assert result over gRPC
    self.wait_and_assert_rts_test_result(test_name, timeout=scaled_timeout)

  def wait_and_assert_rts_test_result(
      self, component_name: str, timeout: int = 30
  ) -> None:
    """Waits for test completion and asserts PASS or SKIP.

    Args:
      component_name: The name of the test component being waited on.
      timeout: The maximum time to wait in seconds.

    Raises:
      TimeoutError: If the device-side test does not complete in time.
      RuntimeError: If the CTS Verifier app crashes prematurely.
      AssertionError: If the test result is None or FAILED.
    """
    logging.info(
        "Waiting for %s to complete (timeout=%ds)...", component_name, timeout
    )
    start_time = time.time()
    while time.time() - start_time < timeout:
      # Check if gRPC event fired (short wait)
      if self.sync_servicer.wait_for_test_completion(timeout=5):
        break
      # Check if package is still alive
      try:
        pids = self.dut.adb.shell("pidof com.android.cts.verifier").strip()
        if not pids:
          raise RuntimeError(
              f"[{component_name}] com.android.cts.verifier crashed or stopped"
              " prematurely during test."
          )
      except adb.AdbError:
        # pidof might error if process not found depending on shell
        raise RuntimeError(
            f"[{component_name}] com.android.cts.verifier process not found on"
            " device."
        ) from None
    else:
      raise TimeoutError(
          f"Test timed out waiting for {component_name} completion."
      )

    result = self.sync_servicer.get_test_result()
    assert (
        result is not None
    ), f"[{component_name}] Test result not received from device."

    verdict_str = audio_rts_api_pb2.RtsTestResult.Name(result)
    logging.info("GRPC_VERDICT: %s", verdict_str)

    assert result in (
        audio_rts_api_pb2.TEST_RESULT_PASSED,
        audio_rts_api_pb2.TEST_RESULT_SKIPPED,
    ), f"[{component_name}] Test failed on device with result: {verdict_str}"
    logging.info("%s completed successfully.", component_name)

  def teardown_class(self) -> None:
    """Tears down the test class.

    Removes ADB reverse port forwarding and stops the gRPC server.
    """

    logging.info("Start RtsBaseTest.teardown_class")
    if self.dut is not None:
      try:
        self.dut.adb.reverse(["--remove-all"])
        logging.info("All ADB reverse forwarding rules successfully purged.")
      except adb.AdbError as e:
        logging.warning("Failed to remove adb reverse: %s", e)

    if self.server:
      self.server.stop(grace=_GRPC_SHUTDOWN_GRACE_SEC)
      logging.info("gRPC server stopped")
