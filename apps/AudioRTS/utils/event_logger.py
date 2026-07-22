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

"""Helper utilities for structured event logging."""

import dataclasses
import enum
import json
import logging
import os
import time
import typing


class RtsEventType(enum.Enum):
  RESOLVED_TARGETS = "resolved_targets"
  TEST_STATUS_CHANGE = "test_status_change"
  SEQUENCE_COMPLETED = "sequence_completed"


class RtsTestStatus(str, enum.Enum):
  PENDING = "pending"
  IN_PROGRESS = "in progress"
  PASS = "pass"
  PASS_WARN = "pass*"
  SKIP = "skip"
  FAIL_WARN = "fail*"
  FAIL = "fail"

  def __str__(self) -> str:
    return self.value


class RtsExecutionEvent:
  """Base class for all Audio RTS events."""

  event_type: typing.ClassVar[RtsEventType]


@dataclasses.dataclass
class ResolvedTargetsEvent(RtsExecutionEvent):
  targets: list[str]
  event_type: typing.ClassVar[RtsEventType] = RtsEventType.RESOLVED_TARGETS


@dataclasses.dataclass
class TestStatusChangeEvent(RtsExecutionEvent):
  test: str
  status: RtsTestStatus
  detail: str = ""
  event_type: typing.ClassVar[RtsEventType] = RtsEventType.TEST_STATUS_CHANGE


@dataclasses.dataclass
class SequenceCompletedEvent(RtsExecutionEvent):
  exit_code: int
  executed_tests: list[str]
  event_type: typing.ClassVar[RtsEventType] = RtsEventType.SEQUENCE_COMPLETED


class EventLogger:
  """Logger for emitting structured JSON events to a file."""

  def __init__(self, event_log_path: str | None):
    """Initializes the logger.

    Args:
      event_log_path: Path to the log file. If None, emit calls are ignored.
    """
    self.event_log_path = event_log_path
    if self.event_log_path:
      try:
        log_dir = os.path.dirname(os.path.abspath(self.event_log_path))
        os.makedirs(log_dir, exist_ok=True)
      except Exception as e:
        logging.warning(
            "Failed to create log directory for %s: %s", self.event_log_path, e
        )

  def emit(self, event: RtsExecutionEvent) -> None:
    """Emits a structured event to the log file.

    Args:
      event: An instance of RtsExecutionEvent (e.g. ResolvedTargetsEvent,
        TestStatusChangeEvent, or SequenceCompletedEvent).
    """
    if not self.event_log_path:
      return

    try:
      # Convert dataclass to dictionary
      data = dataclasses.asdict(event)

      with open(self.event_log_path, "a") as f:
        # Construct payload, ensuring event metadata cannot be overridden
        payload = {
            **data,
            "event": event.event_type.value,
            "timestamp": time.time(),
        }
        f.write(json.dumps(payload, default=str) + "\n")
    except Exception as e:
      # Catching all exceptions to ensure logging failures never crash the runner
      logging.warning(
          "Failed to write to event log (%s): %s", self.event_log_path, e
      )
