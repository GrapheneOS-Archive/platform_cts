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

"""Utility for rendering a clean terminal live dashboard alongside logging output."""

import sys
import threading
import time
from typing import Sequence, TextIO

from utils.logger import RtsConsoleHandler


class LiveDashboard:
  """Context manager and renderer for a live status dashboard in the terminal."""

  def __init__(
      self,
      header_lines: Sequence[str] = (),
      footer_lines: Sequence[str] = (),
      stream: TextIO = sys.stdout,
      include_elapsed_time: bool = True,
      buffered_stream_handler: RtsConsoleHandler | None = None,
  ):
    """Initializes the LiveDashboard.

    Args:
      header_lines: Static header lines rendered at the top of the dashboard.
      footer_lines: Static footer lines rendered at the bottom of the dashboard.
      stream: Destination stream for rendering (defaults to sys.stdout).
      include_elapsed_time: Whether to render an elapsed time counter line.
      buffered_stream_handler: Optional RtsConsoleHandler instance to pause and
        flush log output during dashboard redraw updates.
    """
    self.header_lines = list(header_lines)
    self.footer_lines = list(footer_lines)
    self.stream = stream
    self.include_elapsed_time = include_elapsed_time
    self.buffered_stream_handler = buffered_stream_handler
    self.previous_lines_count = 0
    self.start_time = time.time()
    self.is_tty = hasattr(self.stream, "isatty") and self.stream.isatty()
    self._lock = threading.Lock()

  def _clear_lines(self, line_count: int) -> None:
    """Clears line_count lines above the cursor in terminal if stream is a TTY."""
    if self.is_tty and line_count > 0:
      self.stream.write(f"\033[{line_count}A\033[J")
      self.stream.flush()

  def __enter__(self):
    with self._lock:
      if self.is_tty and self.buffered_stream_handler:
        self.buffered_stream_handler.start_buffering()
    return self

  def update(
      self,
      new_lines: Sequence[str],
  ) -> None:
    """Updates and redraws the status dashboard."""
    new_lines = list(new_lines)
    elapsed = int(time.time() - self.start_time)
    lines = (
        self.header_lines
        + ([f"[Elapsed Time: {elapsed}s]"] if self.include_elapsed_time else [])
        + new_lines
        + self.footer_lines
    )

    output = "\n".join(lines) + "\n"
    with self._lock:
      # 1. Clear previous dashboard status lines
      self._clear_lines(self.previous_lines_count)

      # 2. Flush buffered log lines to handler's stream
      if self.is_tty and self.buffered_stream_handler:
        self.buffered_stream_handler.flush_buffered_logs()

      # 3. Write new dashboard status lines
      self.stream.write(output)
      self.stream.flush()
      self.previous_lines_count = len(lines)

  def close(self) -> None:
    """Clears the live dashboard lines from terminal and flushes remaining logs."""
    with self._lock:
      self._clear_lines(self.previous_lines_count)
      if self.is_tty and self.buffered_stream_handler:
        self.buffered_stream_handler.stop_buffering()
      self.previous_lines_count = 0

  def __exit__(self, exc_type, exc_val, exc_tb):
    self.close()
