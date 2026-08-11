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

"""Universal multi-process IPC messaging and event streaming for Audio RTS."""

from __future__ import annotations

import dataclasses
import enum
import logging
from multiprocessing import connection
import queue
import threading
import time
from typing import Any, Callable, Optional
import uuid

import audio_rts_api_pb2


@dataclasses.dataclass
class IpcConnectionInfo:
  """Connection parameters required for an IpcClient to connect to IpcServer."""

  host: str
  port: int
  auth_key: bytes

  def to_dict(self) -> dict[str, Any]:
    """Converts connection info to a dictionary for config serialization."""
    return {
        "host": self.host,
        "port": self.port,
        "auth_key": (
            self.auth_key.decode("utf-8")
            if isinstance(self.auth_key, bytes)
            else str(self.auth_key)
        ),
    }

  @classmethod
  def from_dict(cls, data: dict[str, Any]) -> IpcConnectionInfo:
    """Reconstructs connection info from a dictionary."""
    key = data["auth_key"]
    return cls(
        host=data["host"],
        port=int(data["port"]),
        auth_key=key.encode("utf-8") if isinstance(key, str) else key,
    )


class RtsTestStatus(str, enum.Enum):
  """Canonical status string enum for Audio RTS test execution."""

  PENDING = "pending"
  IN_PROGRESS = "in progress"
  PASS = "pass"
  PASS_WARN = "pass*"
  SKIP = "skip"
  FAIL_WARN = "fail*"
  FAIL = "fail"

  def __str__(self) -> str:
    return self.value


# ==============================================================================
# Base IPC Message & Payloads
# ==============================================================================


class IpcMessage:
  """Base marker class for all Audio RTS IPC messages, events, and requests."""

  pass


# ==============================================================================
# Testbed Discovery Events (1-Way Notifications)
# ==============================================================================


@dataclasses.dataclass(frozen=True)
class DeviceMetadata:
  """Metadata identifying the DUT build & CTS-V version for Equivalence Grouping."""

  build_fingerprint: str = ""
  ctsv_metadata: audio_rts_api_pb2.CtsvMetadata | None = None


@dataclasses.dataclass
class ResolvedTargetsEvent(IpcMessage):
  """List of verification targets resolved for execution with device metadata."""

  targets: list[str]
  tb_name: str = ""
  display_mode: str = ""
  device_metadata: DeviceMetadata = dataclasses.field(
      default_factory=DeviceMetadata
  )


# ==============================================================================
# Testbed Execution Events (1-Way Notifications)
# ==============================================================================


@dataclasses.dataclass
class TestStatusChangeEvent(IpcMessage):
  """Real-time test status updates (in progress, pass, fail, etc.)."""

  test: str
  status: RtsTestStatus | str
  detail: str = ""
  tb_name: str = ""


@dataclasses.dataclass
class SequenceCompletedEvent(IpcMessage):
  """Completion of a testbed execution sequence."""

  exit_code: int
  executed_tests: list[str]
  tb_name: str = ""


# ==============================================================================
# Result Sync Messages
# ==============================================================================


@dataclasses.dataclass
class TestResultEvent(IpcMessage):
  """Event representing an authoritative test execution result (Phase 2)."""

  test_fqcn: str
  rts_test_result: audio_rts_api_pb2.RtsTestResult
  tb_name: str = ""


@dataclasses.dataclass
class PullTestResultsRequest(IpcMessage):
  """Request from child subprocess to host IPC server to fetch peer test results (Phase 3)."""

  tb_name: str = ""


@dataclasses.dataclass
class PullTestResultsResponse(IpcMessage):
  """Response from host IPC server containing consolidated peer test results (Phase 3)."""

  results: list[audio_rts_api_pb2.RtsTestResult] = dataclasses.field(
      default_factory=list
  )


# ==============================================================================
# Message Handler Configuration
# ==============================================================================


@dataclasses.dataclass
class MessageHandler:
  """Handler configuration and callback for an incoming IPC message or request."""

  callback: Callable[[IpcMessage], IpcMessage | None]
  is_request: bool = False
  enqueue: bool = False


# ==============================================================================
# IPC Server & Client
# ==============================================================================


class IpcServer:
  """IPC server managing a background socket listener and event dispatch queue."""

  def __init__(
      self, name: str = "", host: str = "localhost", port: int = 0
  ) -> None:
    self.name = name
    self._host = host
    self._port = port
    self._auth_token = uuid.uuid4().hex.encode("utf-8")
    self._listener: Optional[connection.Listener] = None
    self._server_thread: Optional[threading.Thread] = None
    self._running = False
    self._queue: queue.Queue[IpcMessage] = queue.Queue()
    self._client_connections: list[Any] = []
    self._handlers: dict[type[IpcMessage], MessageHandler] = {}
    self._condition = threading.Condition()

  def pull_messages(self) -> list[IpcMessage]:
    """Drains and returns all currently queued IPC messages without blocking."""
    messages = []
    while not self._queue.empty():
      try:
        messages.append(self._queue.get_nowait())
      except queue.Empty:
        break
    return messages

  @property
  def connection_info(self) -> IpcConnectionInfo:
    """Returns connection parameters for clients to connect to this server instance."""
    if not self._running or not self._listener:
      raise RuntimeError(
          "IpcServer is not running. Call start() before querying"
          " connection_info."
      )
    _, port = self._listener.address
    return IpcConnectionInfo(
        host=self._host,
        port=port,
        auth_key=self._auth_token,
    )

  def register_handler(
      self,
      message_type: type[IpcMessage],
      handler: MessageHandler | Callable[[IpcMessage], IpcMessage | None],
  ) -> MessageHandler:
    """Registers a MessageHandler or callback function for a message type.

    Only one handler can be registered per message type. If a handler already
    exists for this message type, it will be replaced.

    Args:
      message_type: The IpcMessage class type to match.
      handler: MessageHandler instance or callback function.

    Returns:
      The registered MessageHandler instance.
    """
    message_handler = (
        handler
        if isinstance(handler, MessageHandler)
        else MessageHandler(callback=handler)
    )
    with self._condition:
      self._handlers[message_type] = message_handler
    return message_handler

  def remove_handler(self, message_type: type[IpcMessage]) -> bool:
    """Removes the registered handler for a message type."""
    with self._condition:
      return self._handlers.pop(message_type, None) is not None

  def __enter__(self) -> IpcServer:
    self.start()
    return self

  def __exit__(self, exc_type: Any, exc_val: Any, exc_tb: Any) -> None:
    self.stop()

  def start(self) -> None:
    """Starts the background IPC listener thread."""
    if self._running:
      return

    try:
      self._listener = connection.Listener(
          (self._host, self._port), authkey=self._auth_token
      )
      _, port = self._listener.address

      self._running = True
      thread_name = (
          f"IpcServerThread_{self.name}" if self.name else "IpcServerThread"
      )
      self._server_thread = threading.Thread(
          target=self._accept_loop, name=thread_name, daemon=True
      )
      self._server_thread.start()
      logging.debug(
          "IpcServer(%s) started on %s:%d",
          self.name or "default",
          self._host,
          port,
      )
    except Exception as e:
      logging.error("Failed to start IpcServer: %s", e)
      self.stop()
      raise

  def wait_until_idle(
      self, timeout: float = 0.5, grace_period: float = 0.05
  ) -> None:
    """Waits until all active client connections have finished transmitting."""
    if grace_period > 0:
      time.sleep(grace_period)
    with self._condition:
      self._condition.wait_for(
          lambda: not self._client_connections,
          timeout=max(0.0, timeout - grace_period),
      )

  def stop(self) -> None:
    """Stops the IPC listener and closes all connected client sockets."""
    if not self._running:
      return
    self._running = False

    if self._listener:
      try:
        self._listener.close()
      except Exception:
        pass
      self._listener = None

    with self._condition:
      for conn in self._client_connections:
        try:
          conn.close()
        except Exception:
          pass
      self._client_connections.clear()
      self._condition.notify_all()

    logging.debug("IpcServer(%s) stopped cleanly.", self.name or "default")

  def _accept_loop(self) -> None:
    """Accepts incoming socket connections in the background."""
    assert self._listener is not None
    while self._running:
      try:
        conn = self._listener.accept()
        with self._condition:
          self._client_connections.append(conn)
        threading.Thread(
            target=self._receive_loop, args=(conn,), daemon=True
        ).start()
      except Exception as e:
        if self._running:
          logging.error("Error accepting IPC connection: %s", e)
        break

  def _receive_loop(self, conn: Any) -> None:
    """Receives messages from connected socket and dispatches to registered handler."""
    try:
      while self._running:
        try:
          message = conn.recv()
        except (EOFError, ConnectionResetError, BrokenPipeError, OSError):
          break

        logging.debug(
            "IpcServer(%s): Received message: %s",
            self.name or "default",
            message,
        )

        with self._condition:
          handler = self._handlers.get(type(message))

        if handler:
          try:
            response = handler.callback(message)
            if handler.is_request and response is not None:
              logging.debug(
                  "IpcServer(%s): Sending response for %s: %s",
                  self.name or "default",
                  type(message).__name__,
                  response,
              )
              conn.send(response)
            if handler.enqueue:
              self._queue.put(response if response is not None else message)
          except Exception as e:
            logging.error(
                "Error executing handler for %s: %s",
                type(message).__name__,
                e,
                exc_info=True,
            )
        else:
          # Default fallback: put unhandled message into the queue
          self._queue.put(message)
    finally:
      with self._condition:
        try:
          conn.close()
        except Exception:
          pass
        if conn in self._client_connections:
          self._client_connections.remove(conn)
        if not self._client_connections:
          self._condition.notify_all()


class IpcClient:
  """IPC client instance for emitting messages and sending requests to an IpcServer."""

  def __init__(self, connection_info: IpcConnectionInfo) -> None:
    self.connection_info = connection_info

  def emit(self, message: IpcMessage) -> bool:
    """Emits a 1-way message/event to the configured IpcServer."""
    try:
      logging.debug(
          "IpcClient: Emitting message to %s:%d: %s",
          self.connection_info.host,
          self.connection_info.port,
          message,
      )
      conn = connection.Client(
          (self.connection_info.host, self.connection_info.port),
          authkey=self.connection_info.auth_key,
      )
      conn.send(message)
      conn.close()
      return True
    except Exception as e:
      logging.error("IpcClient.emit failed for %s: %s", message, e)
      return False

  def request(self, message: IpcMessage) -> IpcMessage | None:
    """Emits a 2-way request to host IpcServer and receives response synchronously."""
    try:
      logging.debug(
          "IpcClient: Sending request to %s:%d: %s",
          self.connection_info.host,
          self.connection_info.port,
          message,
      )
      conn = connection.Client(
          (self.connection_info.host, self.connection_info.port),
          authkey=self.connection_info.auth_key,
      )
      conn.send(message)
      response = conn.recv()
      conn.close()
      logging.debug(
          "IpcClient: Received response for %s: %s",
          type(message).__name__,
          response,
      )
      return response
    except Exception as e:
      logging.error("IpcClient.request failed for %s: %s", message, e)
      return None
