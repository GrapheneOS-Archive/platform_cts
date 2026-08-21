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

"""Abstract base class for all Audio RTS hardware rig drivers."""

from __future__ import annotations

import abc


class RigDriverBase(abc.ABC):
  """Abstract base class defining the hardware interface for physical rig controllers."""

  @abc.abstractmethod
  def set_peripheral_connection(
      self, capability_val: int, connected: bool
  ) -> bool:
    """Toggles physical switch/relay connection for the given capability enum integer.

    Args:
      capability_val: Integer enum value from RigCapability protobuf.
      connected: True to connect/enable, False to disconnect/disable.

    Returns:
      True if the hardware command succeeded and was confirmed by the rig.
    """
    pass

  @abc.abstractmethod
  def reset_rig(self) -> bool:
    """Resets all physical rig switch relays back to safe disconnected default states.

    Returns:
      True if the hardware reset command succeeded and was confirmed by the rig.
    """
    pass

  @abc.abstractmethod
  def play_sound(self, sound_type_val: int) -> bool:
    """Starts playing acoustic sound on the rig's speaker for the given SoundType enum.

    Args:
      sound_type_val: Integer enum value from SoundType protobuf.

    Returns:
      True if the hardware command succeeded and was confirmed by the rig.
    """
    pass

  @abc.abstractmethod
  def stop_sound(self) -> bool:
    """Stops any active acoustic sound playback on the rig's speaker.

    Returns:
      True if the hardware stop command succeeded and was confirmed by the rig.
    """
    pass

  @abc.abstractmethod
  def close(self) -> None:
    """Closes the underlying communication interface and releases hardware handles."""
    pass
