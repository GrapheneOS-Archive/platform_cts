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

import logging
import threading

import audio_rts_api_pb2
import audio_rts_api_pb2_grpc
import grpc

from utils.ipc import DeviceMetadata

# Message type aliases
StartTestResponse = audio_rts_api_pb2.StartTestResponse
EndTestResponse = audio_rts_api_pb2.EndTestResponse
RegisterRtsTestsResponse = audio_rts_api_pb2.RegisterRtsTestsResponse
RtsTestResult = audio_rts_api_pb2.RtsTestResult


class TestSyncServicer(audio_rts_api_pb2_grpc.TestSyncServiceServicer):
  """Implements the Test Synchronization Service."""

  def __init__(self):
    self._lock = threading.Lock()
    self._test_completion_event = threading.Event()
    self._registration_event = threading.Event()
    self._test_result: audio_rts_api_pb2.RtsTestResult | None = None
    self._registered_test_entries: list[audio_rts_api_pb2.RtsTestEntry] = []
    self._display_mode = ""
    self._device_metadata = DeviceMetadata()
    logging.info("TestSyncServicer initialized.")

  def StartTest(
      self,
      request: audio_rts_api_pb2.StartTestRequest,
      context: grpc.ServicerContext,
  ) -> StartTestResponse:
    logging.debug("gRPC OnTestStart: %s", request.test_fqcn)
    self._test_completion_event.clear()
    with self._lock:
      self._test_result = None
    return StartTestResponse(acknowledged=True)

  def EndTest(
      self,
      request: audio_rts_api_pb2.EndTestRequest,
      context: grpc.ServicerContext,
  ) -> EndTestResponse:
    test_name = request.result.audio_metrics_record.test_info.test_name
    test_status = request.result.audio_metrics_record.test_info.test_status
    logging.debug("gRPC OnTestEnd. Test: %s, Status: %s", test_name, test_status)
    with self._lock:
      self._test_result = request.result
    self._test_completion_event.set()
    return EndTestResponse(acknowledged=True)

  def RegisterRtsTests(
      self,
      request: audio_rts_api_pb2.RegisterRtsTestsRequest,
      context: grpc.ServicerContext,
  ) -> RegisterRtsTestsResponse:
    ctsv_meta = (
        request.ctsv_metadata if request.HasField("ctsv_metadata") else None
    )
    device_meta = DeviceMetadata(
        build_fingerprint=request.build_fingerprint,
        ctsv_metadata=ctsv_meta,
    )
    logging.info(
        "gRPC RegisterRtsTests received %d verification targets (display"
        " mode: %s, metadata: %s).",
        len(request.rts_test_entries),
        request.display_mode,
        device_meta,
    )
    with self._lock:
      self._registered_test_entries = list(request.rts_test_entries)
      self._display_mode = request.display_mode
      self._device_metadata = device_meta
    self._registration_event.set()
    return RegisterRtsTestsResponse(acknowledged=True)

  def reset_state(self) -> None:
    """Resets the completion event and test result state for the next test."""
    self._test_completion_event.clear()
    with self._lock:
      self._test_result = None

  def get_test_result(self) -> audio_rts_api_pb2.RtsTestResult | None:
    """Returns the last test result received from the DUT."""
    with self._lock:
      return self._test_result

  def get_display_mode(self) -> str:
    with self._lock:
      return self._display_mode

  def get_device_metadata(self) -> DeviceMetadata:
    with self._lock:
      return self._device_metadata

  def wait_for_test_completion(self, timeout: float) -> bool:
    """Waits for the test completion event from the DUT."""
    return self._test_completion_event.wait(timeout)

  def wait_for_test_registration(
      self, timeout: float = 15.0
  ) -> tuple[list[audio_rts_api_pb2.RtsTestEntry], str]:
    """Waits for and returns the registered test entries and display mode from the DUT."""
    if not self._registration_event.wait(timeout):
      raise TimeoutError(
          "Timed out waiting for test registration from DUT"
          f" (timeout={timeout}s)."
      )
    with self._lock:
      return list(self._registered_test_entries), self._display_mode
