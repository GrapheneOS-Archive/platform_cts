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

"""Custom logger utilities for Audio RTS."""

import logging
import sys
from typing import TextIO


class RtsLogFormatter(logging.Formatter):
  """Custom logging formatter that formats log levels as 4-character level tags ([INFO], [WARN], [DEBU]) with optional ANSI colors and timestamps."""

  RESET = "\033[0m"
  LEVEL_MAP = {
      logging.DEBUG: ("[DEBU]", "\033[90m"),  # Gray
      logging.INFO: ("[INFO]", "\033[36m"),  # Cyan
      logging.WARNING: ("[WARN]", "\033[33m"),  # Yellow
      logging.ERROR: ("[ERRO]", "\033[91m"),  # Light Red
      logging.CRITICAL: ("[CRIT]", "\033[91m"),  # Light Red
  }

  def __init__(self, use_color: bool = True, include_timestamp: bool = True):
    super().__init__()
    self.use_color = use_color
    self.include_timestamp = include_timestamp

  def format(self, record: logging.LogRecord) -> str:
    level_tag, color = self.LEVEL_MAP.get(
        record.levelno, (f"[{record.levelname}]", "")
    )
    if self.use_color and color:
      formatted_level = f"{color}{level_tag}{self.RESET}"
    else:
      formatted_level = level_tag

    message = record.getMessage()
    if record.exc_info:
      if not record.exc_text:
        record.exc_text = self.formatException(record.exc_info)
      if record.exc_text:
        message = f"{message}\n{record.exc_text}"

    if self.include_timestamp:
      asctime = self.formatTime(record, self.datefmt or "%Y-%m-%d %H:%M:%S")
      return f"{asctime} {formatted_level} {message}"

    return f"{formatted_level} {message}"


class RtsConsoleHandler(logging.StreamHandler):
  """Custom StreamHandler for Audio RTS console logging that supports buffering during live dashboard updates."""

  def __init__(self, stream: TextIO = sys.stdout):
    super().__init__(stream)
    self._is_buffering = False
    self._buffer: list[str] = []

  def start_buffering(self) -> None:
    """Enables buffering of formatted log outputs."""
    self.acquire()
    try:
      self._is_buffering = True
    finally:
      self.release()

  def _flush_buffer(self) -> None:
    """Flushes buffered log lines to stream (must be called with handler lock acquired)."""
    if self._buffer:
      self.stream.write("".join(self._buffer))
      self.flush()
      self._buffer.clear()

  def flush_buffered_logs(self) -> None:
    """Flushes pre-formatted buffered log lines directly to self.stream."""
    self.acquire()
    try:
      self._flush_buffer()
    finally:
      self.release()

  def stop_buffering(self) -> None:
    """Disables log buffering, flushes remaining logs, and returns to direct streaming mode."""
    self.acquire()
    try:
      self._flush_buffer()
      self._is_buffering = False
    finally:
      self.release()

  def emit(self, record: logging.LogRecord) -> None:
    try:
      msg = self.format(record)
      if self._is_buffering:
        self._buffer.append(msg + self.terminator)
      else:
        self.stream.write(msg + self.terminator)
        self.flush()
    except RecursionError:
      raise
    except Exception:
      self.handleError(record)


def _adjust_root_logger_level(level: int) -> None:
  """Widens the root logger's level if level is lower or NOTSET."""
  root_logger = logging.getLogger()
  if root_logger.level == logging.NOTSET or level < root_logger.level:
    root_logger.setLevel(level)


def add_console_handler(
    level: int = logging.INFO, stream: TextIO = sys.stdout
) -> RtsConsoleHandler:
  """Configures an RtsConsoleHandler on the root logger (no timestamps and adds color if stream is a TTY)."""

  _adjust_root_logger_level(level)

  use_color = hasattr(stream, "isatty") and stream.isatty()
  handler = RtsConsoleHandler(stream)
  handler.setLevel(level)
  handler.setFormatter(
      RtsLogFormatter(use_color=use_color, include_timestamp=False)
  )

  logging.getLogger().addHandler(handler)
  return handler


def add_file_handler(
    log_file_path: str, level: int = logging.INFO
) -> logging.FileHandler:
  """Adds a FileHandler with plain (non-colored) [LEVEL] formatting and full timestamps to the root logger."""
  _adjust_root_logger_level(level)

  file_handler = logging.FileHandler(log_file_path, encoding="utf-8")
  file_handler.setLevel(level)
  file_handler.setFormatter(
      RtsLogFormatter(use_color=False, include_timestamp=True)
  )
  logging.getLogger().addHandler(file_handler)
  return file_handler
