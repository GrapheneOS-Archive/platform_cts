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

"""Host PySerial driver for Teensy 4.1 rig controller."""

from __future__ import annotations

import logging
import shlex
import threading
import time

import audio_rts_api_pb2
from rig.rig_driver_base import RigDriverBase
from rig.teensy_firmware_profile import Command
from rig.teensy_firmware_profile import DEFAULT_BAUD_RATE
from rig.teensy_firmware_profile import DEFAULT_FW_VERSION
from rig.teensy_firmware_profile import ExecutionResult
from rig.teensy_firmware_profile import ExecutionState
from rig.teensy_firmware_profile import get_firmware_profile
from rig.teensy_firmware_profile import ResponseKey
from rig.teensy_firmware_profile import TeensyFirmwareProfile
import serial


def parse_teensy_response(line: str) -> dict:
  """Parses a response line from Teensy firmware into a structured dict.

  Args:
    line: Raw ASCII string line received from Teensy Serial1 UART.

  Returns:
    A structured dictionary containing 'status', 'CMD', 'MODE', 'STATE', etc.
  """
  tokens = shlex.split(line.strip())
  if not tokens:
    return {}

  payload = {ResponseKey.STATUS: tokens[0]}
  for token in tokens[1:]:
    if "=" in token:
      key, value = token.split("=", 1)
      payload[key] = value

  return payload


class TeensyRigDriver(RigDriverBase):
  """Host PySerial driver for Teensy controller."""

  def __init__(
      self,
      port: str = "/dev/ttyACM0",
      baud_rate: int = DEFAULT_BAUD_RATE,
      rig_name: str = "unknown_rig",
  ):
    self._port = port
    self._baud_rate = baud_rate
    self._rig_name = rig_name
    self._lock = threading.RLock()
    self._serial: serial.Serial | None = None
    self._fw_version: str | None = None
    self._profile: TeensyFirmwareProfile = get_firmware_profile()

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
        self._profile = get_firmware_profile(self._fw_version)

        logging.info(
            "Connected to %s at %s (firmware: %s, applied firmware profile:"
            " %s)",
            self._rig_name,
            self._port,
            self._fw_version,
            self._profile.version,
        )

        return True
      except Exception as e:  # pylint: disable=broad-except
        logging.error(
            "Failed to connect to %s at %s: %s", self._rig_name, self._port, e
        )
        return False

  def _query_firmware_version(self) -> str:
    """Queries the connected Teensy board for its firmware version."""
    try:
      # Direct write to bypass send_command recursion checks
      formatted_cmd = (Command.VERSION + "\n").encode("ascii")
      self._serial.write(formatted_cmd)
      self._serial.flush()

      response_line = self._serial.readline().decode("ascii", errors="ignore")
      response = parse_teensy_response(response_line)

      if (
          response.get(ResponseKey.STATUS) == ExecutionResult.OK
          and ResponseKey.VERSION in response
      ):
        return str(response[ResponseKey.VERSION]).strip()
      else:
        logging.warning(
            "Failed to parse firmware version from response, %s, using"
            " default value instead ",
            response,
        )
        return DEFAULT_FW_VERSION
    except Exception as e:  # pylint: disable=broad-except
      logging.warning("Failed to query Teensy firmware version: %s", e)

    return DEFAULT_FW_VERSION

  def send_command(self, cmd: str) -> dict:
    """Sends ASCII command string to Teensy and synchronously reads response."""
    with self._lock:
      if not self._serial or not self._serial.is_open:
        if not self.connect():
          return {
              ResponseKey.STATUS: ExecutionResult.ERR,
              ResponseKey.MSG: "SERIAL_CONNECTION_FAILED",
          }
      try:
        formatted_cmd = (cmd.strip() + "\n").encode("ascii")
        self._serial.write(formatted_cmd)
        self._serial.flush()

        response_line = self._serial.readline().decode("ascii", errors="ignore")
        stripped_line = response_line.strip()

        if not stripped_line:
          logging.warning(
              "Serial timeout: No response received from %s (%s) for '%s'",
              self._rig_name,
              self._port,
              cmd,
          )
          return {
              ResponseKey.STATUS: ExecutionResult.ERR,
              ResponseKey.MSG: "SERIAL_TIMEOUT",
          }

        logging.info(
            "%s (%s) Serial Rx for '%s': %s",
            self._rig_name,
            self._port,
            cmd,
            stripped_line,
        )
        return parse_teensy_response(stripped_line)
      except Exception as e:  # pylint: disable=broad-except
        logging.error(
            "Serial communication error sending '%s' to %s (%s): %s",
            cmd,
            self._rig_name,
            self._port,
            e,
        )
        return {
            ResponseKey.STATUS: ExecutionResult.ERR,
            ResponseKey.MSG: str(e),
        }

  def _verify_response(
      self,
      cmd: str,
      response: dict,
      expected_state: ExecutionState | None = None,
  ) -> bool:
    """Verifies that the Teensy response has OK status, matching CMD, and optional matching STATE."""
    if response.get(ResponseKey.STATUS) != ExecutionResult.OK:
      logging.error(
          "Teensy command '%s' failed on %s (%s): %s",
          cmd,
          self._rig_name,
          self._port,
          response.get(ResponseKey.MSG, "UNKNOWN_ERROR"),
      )
      return False

    returned_cmd = response.get(ResponseKey.CMD)
    if returned_cmd and returned_cmd != cmd:
      logging.error(
          "Teensy command mismatch on %s (%s): sent '%s', received CMD='%s'",
          self._rig_name,
          self._port,
          cmd,
          returned_cmd,
      )
      return False

    if expected_state is not None:
      returned_state = response.get(ResponseKey.STATE)
      if returned_state and returned_state != expected_state:
        logging.error(
            "Teensy state mismatch for '%s' on %s (%s): expected STATE=%s,"
            " received STATE=%s",
            cmd,
            self._rig_name,
            self._port,
            expected_state,
            returned_state,
        )
        return False

    return True

  def set_peripheral_connection(
      self, capability_val: int, connected: bool
  ) -> bool:
    """Toggles physical switch/relay connection for the given capability enum integer."""
    with self._lock:
      if not self._serial or not self._serial.is_open:
        if not self.connect():
          return False

      relay_cmds = self._profile.get_relay_commands(capability_val)
      if not relay_cmds:
        try:
          cap_name = audio_rts_api_pb2.RigCapability.Name(capability_val)
        except ValueError:
          cap_name = str(capability_val)
        logging.error(
            "Capability '%s' not supported by %s on %s (firmware: %s, applied"
            " firmware profile: %s)",
            cap_name,
            self._rig_name,
            self._port,
            self._fw_version,
            self._profile.version,
        )
        return False

      connect_cmd, disconnect_cmd = relay_cmds
      cmd = connect_cmd if connected else disconnect_cmd
      response = self.send_command(cmd)

    expected_state = ExecutionState.ON if connected else ExecutionState.OFF
    return self._verify_response(cmd, response, expected_state=expected_state)

  def play_sound(self, sound_type_val: int) -> bool:
    """Plays acoustic sound on the rig's speaker for the given SoundType enum integer."""
    with self._lock:
      if not self._serial or not self._serial.is_open:
        if not self.connect():
          return False

      cmd = self._profile.get_sound_command(sound_type_val)
      if not cmd:
        try:
          sound_name = audio_rts_api_pb2.SoundType.Name(sound_type_val)
        except ValueError:
          sound_name = str(sound_type_val)
        logging.error(
            "SoundType '%s' not supported by %s on %s (firmware: %s, applied"
            " firmware profile: %s)",
            sound_name,
            self._rig_name,
            self._port,
            self._fw_version,
            self._profile.version,
        )
        return False

      response = self.send_command(cmd)

    return self._verify_response(
        cmd, response, expected_state=ExecutionState.ON
    )

  def stop_sound(self) -> bool:
    """Stops any active acoustic sound playback on the rig's speaker."""
    with self._lock:
      if not self._serial or not self._serial.is_open:
        if not self.connect():
          return False

      if not self._profile.supports_speaker or not self._profile.sound_stop:
        logging.warning(
            "Stop sound called on %s on %s without speaker support (firmware:"
            " %s, applied firmware profile: %s)",
            self._rig_name,
            self._port,
            self._fw_version,
            self._profile.version,
        )
        return True

      cmd = self._profile.sound_stop
      response = self.send_command(cmd)

    return self._verify_response(
        cmd, response, expected_state=ExecutionState.OFF
    )

  def reset_rig(self) -> bool:
    """Resets all physical rig switch relays back to clean disconnected defaults."""
    response = self.send_command(Command.RESET)
    return self._verify_response(Command.RESET, response)

  def __enter__(self) -> TeensyRigDriver:
    """Enters the runtime context related to this driver object."""
    self.connect()
    return self

  def __exit__(self, exc_type, exc_val, exc_tb) -> None:
    """Exits the runtime context and closes serial connection."""
    self.close()

  def close(self) -> None:
    """Closes the PySerial UART connection if open."""
    with self._lock:
      if self._serial:
        try:
          if self._serial.is_open:
            self._serial.close()
            logging.info(
                "Closed serial connection to %s at %s",
                self._rig_name,
                self._port,
            )
        except Exception as e:  # pylint: disable=broad-except
          logging.error(
              "Error closing serial port %s for %s: %s",
              self._port,
              self._rig_name,
              e,
          )
        finally:
          self._serial = None
