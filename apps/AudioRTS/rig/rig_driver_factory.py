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

"""Factory for resolving and instantiating Audio RTS hardware rig drivers."""

from __future__ import annotations

import logging

from rig.rig_driver_base import RigDriverBase
from rig.teensy_rig_driver import TeensyRigDriver


class RigDriverFactory:
  """Factory class for instantiating RigDriverBase implementations."""

  @staticmethod
  def create_driver(rig_config: dict | None = None) -> RigDriverBase | None:
    """Instantiates a RigDriverBase instance based on the rig_config dictionary.

    Args:
      rig_config: Dictionary containing driver configuration options from YAML
        (e.g., {"driver": "teensy", "serial_port": "/dev/ttyACM0"}).

    Returns:
      An instance of RigDriverBase, or None if driver configuration is missing.
    """
    if not rig_config or not isinstance(rig_config, dict):
      logging.info("No rig driver configuration specified.")
      return None

    driver_type = str(rig_config.get("driver", "")).lower()
    serial_port = rig_config.get("serial_port")
    rig_name = str(rig_config.get("name", "unknown_rig")).strip()

    if driver_type == "teensy":
      if not serial_port:
        raise ValueError(
            "Missing required 'serial_port' in rig_config dictionary!"
        )
      return TeensyRigDriver(port=str(serial_port).strip(), rig_name=rig_name)

    logging.warning("Unsupported rig driver type: '%s'", driver_type)
    return None
