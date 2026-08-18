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

"""Host PySerial driver for Teensy 4.1 rig controller (V0.1.2.ino)."""

from __future__ import annotations

import logging
import shlex
import threading
import time

import audio_rts_api_pb2
from rig.rig_driver_base import RigDriverBase
import serial

# Mappings of RigCapability integers to (connect_cmd, disconnect_cmd) per version
_TEENSY_COMMAND_MAP_REGISTRY: dict[str, dict[int, tuple[str, str]]] = {
    "V0.1.2": {
        # RIG_CAPABILITY_USB_LOOPBACK (1) -> Pin 33 ON/OFF
        audio_rts_api_pb2.RIG_CAPABILITY_USB_LOOPBACK: ("A10", "A00"),
        # RIG_CAPABILITY_USB_REFERENCE_MIC (2) -> Pin 34 ON/OFF
        audio_rts_api_pb2.RIG_CAPABILITY_USB_REFERENCE_MIC: ("B10", "B00"),
        # RIG_CAPABILITY_HDMI (3) -> Pin 35 ON/OFF
        audio_rts_api_pb2.RIG_CAPABILITY_HDMI: ("C10", "C00"),
        # RIG_CAPABILITY_USB_HEADSET (4) -> Pin 36 ON/OFF
        audio_rts_api_pb2.RIG_CAPABILITY_USB_HEADSET: ("D10", "D00"),
        # RIG_CAPABILITY_BUILTIN_SPEAKER (5) -> Pin 38 Tone Gen (F01 1000Hz)
        audio_rts_api_pb2.RIG_CAPABILITY_BUILTIN_SPEAKER: ("F01", "F00"),
        # RIG_CAPABILITY_BUILTIN_MIC (6) -> Pin 38 PDM Mic (F04 8s FFT)
        audio_rts_api_pb2.RIG_CAPABILITY_BUILTIN_MIC: ("F04", "F00"),
        # RIG_CAPABILITY_USB_AUX (7) -> Pin 37 ON/OFF (AUX0)
        audio_rts_api_pb2.RIG_CAPABILITY_USB_AUX: ("E10", "E00"),
    }
}

_DEFAULT_FW_VERSION = "V0.1.2"


def parse_teensy_response(line: str) -> dict:
  """Parses a response line from Teensy V0.1.2 firmware into a structured dict.

  Args:
    line: Raw ASCII string line received from Teensy Serial1 UART.

  Returns:
    A structured dictionary containing 'status', 'CMD', 'MODE', 'STATE', etc.
  """
  tokens = shlex.split(line.strip())
  if not tokens:
    return {}

  payload = {"status": tokens[0]}
  for token in tokens[1:]:
    if "=" in token:
      key, value = token.split("=", 1)
      payload[key] = value

  return payload


class TeensyRigDriver(RigDriverBase):
  """Host PySerial driver for Teensy 4.1 rig controller running V0.1.2.ino."""

  def __init__(self, port: str = "/dev/ttyACM0", baud_rate: int = 9600):
    self._port = port
    self._baud_rate = baud_rate
    self._lock = threading.RLock()
    self._serial: serial.Serial | None = None
    self._fw_version: str | None = None
    self._active_command_map: dict[int, tuple[str, str]] = {}

  def connect(self) -> bool:
    """Establishes PySerial UART connection to Teensy 4.1 hardware."""
    with self._lock:
      if self._serial and self._serial.is_open:
        return True
      try:
        self._serial = serial.Serial(self._port, self._baud_rate, timeout=2.0)
        time.sleep(0.15)  # Brief delay for CH340B UART sync & boot sequence
        self._serial.reset_input_buffer()

        # Query firmware version to resolve command map protocol version
        self._fw_version = self._query_firmware_version()

        if self._fw_version in _TEENSY_COMMAND_MAP_REGISTRY:
          self._active_command_map = _TEENSY_COMMAND_MAP_REGISTRY[
              self._fw_version
          ]
          logging.info(
              "Connected to Teensy at %s. Using protocol version: %s",
              self._port,
              self._fw_version,
          )
        else:
          logging.warning(
              "Teensy reported firmware version '%s' not explicitly supported."
              " Falling back to default protocol %s.",
              self._fw_version,
              _DEFAULT_FW_VERSION,
          )
          self._active_command_map = _TEENSY_COMMAND_MAP_REGISTRY[
              _DEFAULT_FW_VERSION
          ]

        return True
      except Exception as e:  # pylint: disable=broad-except
        logging.error("Failed to connect to Teensy at %s: %s", self._port, e)
        return False

  def _query_firmware_version(self) -> str:
    """Queries the connected Teensy board for its firmware version."""
    try:
      # Direct write to bypass send_command recursion checks
      self._serial.write(b"VERSION\n")
      self._serial.flush()

      response_line = self._serial.readline().decode("ascii", errors="ignore")
      response = parse_teensy_response(response_line)

      if response.get("status") == "OK" and "VERSION" in response:
        return str(response["VERSION"]).strip()
    except Exception as e:  # pylint: disable=broad-except
      logging.warning("Failed to query Teensy firmware version: %s", e)

    return _DEFAULT_FW_VERSION

  def send_command(self, cmd: str) -> dict:
    """Sends ASCII command string to Teensy and synchronously reads response."""
    with self._lock:
      if not self._serial or not self._serial.is_open:
        if not self.connect():
          return {"status": "ERR", "MSG": "SERIAL_CONNECTION_FAILED"}
      try:
        formatted_cmd = (cmd.strip() + "\n").encode("ascii")
        self._serial.write(formatted_cmd)
        self._serial.flush()

        response_line = self._serial.readline().decode("ascii", errors="ignore")
        stripped_line = response_line.strip()

        if not stripped_line:
          logging.warning(
              "Serial timeout: No response received from Teensy for '%s'", cmd
          )
          return {"status": "ERR", "MSG": "SERIAL_TIMEOUT"}

        logging.info("Teensy 4.1 Serial Rx for '%s': %s", cmd, stripped_line)
        return parse_teensy_response(stripped_line)
      except Exception as e:  # pylint: disable=broad-except
        logging.error("Serial communication error sending '%s': %s", cmd, e)
        return {"status": "ERR", "MSG": str(e)}

  def set_peripheral_connection(
      self, capability_val: int, connected: bool
  ) -> bool:
    """Toggles physical switch/relay connection for the given capability enum integer."""
    with self._lock:
      if not self._serial or not self._serial.is_open:
        if not self.connect():
          return False

      if capability_val not in self._active_command_map:
        try:
          cap_name = audio_rts_api_pb2.RigCapability.Name(capability_val)
        except ValueError:
          cap_name = str(capability_val)
        logging.error(
            "Capability '%s' not supported by Teensy driver", cap_name
        )
        return False

      connect_cmd, disconnect_cmd = self._active_command_map[capability_val]
      cmd = connect_cmd if connected else disconnect_cmd
      response = self.send_command(cmd)

    # Check 1: Verify status is OK
    if response.get("status") != "OK":
      logging.error(
          "Teensy command '%s' failed: %s",
          cmd,
          response.get("MSG", "UNKNOWN_ERROR"),
      )
      return False

    # Check 2: Verify returned CMD matches sent command
    returned_cmd = response.get("CMD")
    if returned_cmd and returned_cmd != cmd:
      logging.error(
          "Teensy command mismatch: sent '%s', but received CMD='%s'",
          cmd,
          returned_cmd,
      )
      return False

    # Check 3: Verify hardware STATE matches requested state
    expected_state = "ON" if connected else "OFF"
    returned_state = response.get("STATE")
    if returned_state and returned_state != expected_state:
      logging.error(
          "Teensy state mismatch for '%s': expected STATE=%s, got STATE=%s",
          cmd,
          expected_state,
          returned_state,
      )
      return False

    return True

  def reset_rig(self) -> bool:
    """Resets all physical rig switch relays back to clean disconnected defaults."""
    response = self.send_command("RESET")
    return response.get("status") == "OK"

  def close(self) -> None:
    """Closes the PySerial UART connection if open."""
    with self._lock:
      if self._serial:
        try:
          if self._serial.is_open:
            self._serial.close()
            logging.info("Closed serial connection to Teensy at %s", self._port)
        except Exception as e:  # pylint: disable=broad-except
          logging.error("Error closing serial port %s: %s", self._port, e)
        finally:
          self._serial = None
