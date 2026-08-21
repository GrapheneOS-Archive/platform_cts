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

import audio_rts_api_pb2
import audio_rts_api_pb2_grpc
import grpc
from rig.rig_driver_base import RigDriverBase

RigControlResponse = audio_rts_api_pb2.RigControlResponse


class RigControlServicer(audio_rts_api_pb2_grpc.RigControlServiceServicer):
  """Implements the Host Rig Control gRPC Service for Audio RTS."""

  def __init__(
      self,
      rig_capability_set: set[str] | list[str],
      rig_driver: RigDriverBase | None = None,
  ):
    self._rig_driver = rig_driver
    self._rig_capability_set = set(rig_capability_set)

    logging.info("RigControlServicer initialized.")

  def SetPeripheralConnection(
      self,
      request: audio_rts_api_pb2.SetPeripheralConnectionRequest,
      context: grpc.ServicerContext,
  ) -> RigControlResponse:
    """Handles requests to connect or disconnect a physical rig peripheral capability."""
    cap_val = request.capability
    connected = request.connected

    try:
      cap_name = audio_rts_api_pb2.RigCapability.Name(cap_val)
    except ValueError:
      logging.error("RigControlServicer: Unknown capability value: %s", cap_val)
      return RigControlResponse(
          success=False,
          error_message=f"Unknown capability value: {cap_val}",
      )

    if cap_val == audio_rts_api_pb2.RIG_CAPABILITY_UNSPECIFIED:
      logging.warning("RigControlServicer: Rejected UNSPECIFIED capability")
      return RigControlResponse(
          success=False,
          error_message="Cannot set UNSPECIFIED capability connection",
      )

    if cap_name not in self._rig_capability_set:
      logging.error(
          "RigControlServicer: Capability %s not supported on this rig"
          " (supported: %s)",
          cap_name,
          self._rig_capability_set,
      )
      return RigControlResponse(
          success=False,
          error_message=(
              f"Capability '{cap_name}' is not supported on this rig."
          ),
      )

    logging.info(
        "RigControlServicer: SetPeripheralConnection(%s -> %s)",
        cap_name,
        connected,
    )

    if self._rig_driver:
      success = self._rig_driver.set_peripheral_connection(cap_val, connected)
      if not success:
        return RigControlResponse(
            success=False,
            error_message=(
                f"Physical rig hardware switch execution failed for {cap_name}"
            ),
        )

    return RigControlResponse(success=True)

  def ResetRig(
      self,
      request: audio_rts_api_pb2.ResetRigRequest,
      context: grpc.ServicerContext,
  ) -> RigControlResponse:
    """Resets all physical audio rig switch peripherals back to clean disconnected defaults."""
    logging.info("RigControlServicer: Resetting rig state to clean defaults")

    if self._rig_driver:
      success = self._rig_driver.reset_rig()
      if not success:
        return RigControlResponse(
            success=False,
            error_message="Physical rig hardware reset execution failed",
        )

    return RigControlResponse(success=True)

  def PlaySound(
      self,
      request: audio_rts_api_pb2.PlaySoundRequest,
      context: grpc.ServicerContext,
  ) -> RigControlResponse:
    """Handles requests to play acoustic sound on the physical rig's speaker."""
    sound_val = request.sound_type

    try:
      sound_name = audio_rts_api_pb2.SoundType.Name(sound_val)
    except ValueError:
      logging.error("RigControlServicer: Unknown sound type value: %s", sound_val)
      return RigControlResponse(
          success=False,
          error_message=f"Unknown sound type value: {sound_val}",
      )

    if sound_val == audio_rts_api_pb2.SOUND_TYPE_UNSPECIFIED:
      logging.warning("RigControlServicer: Rejected UNSPECIFIED sound type")
      return RigControlResponse(
          success=False,
          error_message="Cannot play UNSPECIFIED sound type",
      )

    logging.info("RigControlServicer: PlaySound(%s)", sound_name)

    if self._rig_driver:
      success = self._rig_driver.play_sound(sound_val)
      if not success:
        return RigControlResponse(
            success=False,
            error_message=(
                f"Physical rig sound playback execution failed for {sound_name}"
            ),
        )

    return RigControlResponse(success=True)

  def StopSound(
      self,
      request: audio_rts_api_pb2.StopSoundRequest,
      context: grpc.ServicerContext,
  ) -> RigControlResponse:
    """Handles requests to stop any active acoustic sound playback on the rig's speaker."""
    logging.info("RigControlServicer: StopSound()")

    if self._rig_driver:
      success = self._rig_driver.stop_sound()
      if not success:
        return RigControlResponse(
            success=False,
            error_message="Physical rig stop sound execution failed",
        )

    return RigControlResponse(success=True)

