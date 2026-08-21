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

"""Firmware profile definitions and command mappings for Teensy 4.1 rig controller."""

from __future__ import annotations

import dataclasses
import enum
import logging

import audio_rts_api_pb2

DEFAULT_FW_VERSION = "V0.1.5"
DEFAULT_BAUD_RATE = 921600


class Command(str, enum.Enum):
  """Universal core commands sent to Teensy firmware."""

  VERSION = "VERSION"
  STATUS = "STATUS"
  RESET = "RESET"


class ResponseKey(str, enum.Enum):
  """Structured response dictionary keys returned by Teensy firmware."""

  STATUS = "STATUS"
  CMD = "CMD"
  STATE = "STATE"
  MSG = "MSG"
  VERSION = "VERSION"


class ExecutionResult(str, enum.Enum):
  """Command execution result returned by Teensy firmware."""

  OK = "OK"
  ERR = "ERR"


class ExecutionState(str, enum.Enum):
  """Physical switch/relay hardware execution state or mode."""

  ON = "ON"
  OFF = "OFF"


@dataclasses.dataclass(frozen=True)
class TeensyFirmwareProfile:
  """Consolidated command protocol and capability profile for a Teensy firmware version."""

  version: str
  baud_rate: int
  relays: dict[int, tuple[str, str]]

  # Acoustic Speaker Playback (Optional)
  supports_speaker: bool = False
  sounds: dict[int, str] = dataclasses.field(default_factory=dict)
  sound_stop: str | None = None

  def get_relay_commands(self, capability: int) -> tuple[str, str] | None:
    """Returns (on_cmd, off_cmd) for a capability, or None if unsupported."""
    return self.relays.get(capability)

  def get_sound_command(self, sound_type: int) -> str | None:
    """Returns the sound command string for a sound type, or None if unsupported."""
    return self.sounds.get(sound_type) if self.supports_speaker else None


TEENSY_FIRMWARE_REGISTRY: dict[str, TeensyFirmwareProfile] = {
    "V0.1.5": TeensyFirmwareProfile(
        version="V0.1.5",
        baud_rate=DEFAULT_BAUD_RATE,
        relays={
            # RIG_CAPABILITY_USB_LOOPBACK (1) -> Pin 33 ON/OFF
            audio_rts_api_pb2.RIG_CAPABILITY_USB_LOOPBACK: ("A10", "A00"),
            # RIG_CAPABILITY_USB_REFERENCE_MIC (2) -> Pin 34 ON/OFF
            audio_rts_api_pb2.RIG_CAPABILITY_USB_REFERENCE_MIC: ("B10", "B00"),
            # RIG_CAPABILITY_HDMI (3) -> Pin 35 ON/OFF
            audio_rts_api_pb2.RIG_CAPABILITY_HDMI: ("C10", "C00"),
            # RIG_CAPABILITY_USB_HEADSET (4) -> Pin 36 ON/OFF
            audio_rts_api_pb2.RIG_CAPABILITY_USB_HEADSET: ("D10", "D00"),
            # RIG_CAPABILITY_USB_AUX (7) -> Pin 37 ON/OFF (AUX0)
            audio_rts_api_pb2.RIG_CAPABILITY_USB_AUX: ("E10", "E00"),
        },
        supports_speaker=True,
        sounds={
            audio_rts_api_pb2.SOUND_TYPE_SINE_WAVE: "F01",
            audio_rts_api_pb2.SOUND_TYPE_HIFI_ULTRASOUND: "F02",
            audio_rts_api_pb2.SOUND_TYPE_WHITE_NOISE: "F03",
            audio_rts_api_pb2.SOUND_TYPE_PINK_NOISE: "F05",
        },
        sound_stop="F00",
    ),
}


def get_firmware_profile(version: str | None = None) -> TeensyFirmwareProfile:
  """Retrieves the TeensyFirmwareProfile for the given version string.

  Args:
    version: Firmware version string (e.g. 'V0.1.5', 'v0.1.5', '0.1.5'). If None
      or not found, falls back to DEFAULT_FW_VERSION.

  Returns:
    The matching TeensyFirmwareProfile.
  """
  if version:
    cleaned_version = version.strip().upper()
    if not cleaned_version.startswith("V") and cleaned_version:
      cleaned_version = f"V{cleaned_version}"
    if cleaned_version in TEENSY_FIRMWARE_REGISTRY:
      return TEENSY_FIRMWARE_REGISTRY[cleaned_version]

    logging.warning(
        "Unknown Teensy firmware version '%s' (normalized '%s'). Falling back"
        " to default firmware profile: %s",
        version,
        cleaned_version,
        DEFAULT_FW_VERSION,
    )
  else:
    logging.warning(
        "No firmware version specified. Using default firmware profile: %s",
        DEFAULT_FW_VERSION,
    )

  return TEENSY_FIRMWARE_REGISTRY[DEFAULT_FW_VERSION]
