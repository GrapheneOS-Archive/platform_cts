# Copyright 2024 The Android Open Source Project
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
"""Check if the default camera app capture is Ultra HDR or not.
"""
import logging
import time

from mobly import test_runner

import its_base_test
import camera_properties_utils
import its_device_utils
import its_session_utils
import ui_interaction_utils
from snippet_uiautomator import uiautomator

_CLOSE_CAMERA_WAIT_TIME_SEC = 5


class DefaultCameraHdrTest(its_base_test.ItsBaseTest):
  """Checks if the default camera capture is Ultra HDR or not.

  Test default camera capture is Ultra HDR for VIC performance class as
  specified in CDD.

  [2.2.7.2/7.5/H-1-20] MUST by default output JPEG_R for the primary rear
  and primary front cameras in the default camera app.
  """

  def setup_class(self):
    super().setup_class()
    self.dut.services.register(
        uiautomator.ANDROID_SERVICE_NAME, uiautomator.UiAutomatorService
    )

  def on_fail(self, record):
    super().on_fail(record)
    self.dut.take_screenshot(self.log_path, prefix='on_test_fail')

  def test_default_camera_hdr(self):
    with its_session_utils.ItsSession(
        device_id=self.dut.serial,
        camera_id=self.camera_id,
        hidden_physical_id=self.hidden_physical_id) as cam:

      device_id = self.dut.serial
      # Check SKIP conditions
      first_api_level = its_session_utils.get_first_api_level(self.dut.serial)
      current_user = its_device_utils.get_current_user(device_id)
      camera_properties_utils.skip_unless(
          first_api_level >= its_session_utils.ANDROID15_API_LEVEL and
          cam.is_primary_camera())

      # Load chart for scene
      props = cam.get_camera_properties()
      its_session_utils.load_scene(
          cam, props, self.scene, self.tablet, self.chart_distance)

      lens_facing = props['android.lens.facing']
      if lens_facing == camera_properties_utils.LENS_FACING['FRONT']:
        camera_facing = 'front'
      else:
        camera_facing = 'rear'
      logging.debug('Camera facing: %s', camera_facing)

      self.dut.adb.shell(['input', 'keyevent', 'KEYCODE_POWER'])
      self.dut.adb.shell(['input', 'keyevent', 'KEYCODE_WAKEUP'])
      # Dismiss keyguard
      self.dut.adb.shell(['wm', 'dismiss-keyguard'])
      self.dut.adb.shell(
          'am start -n com.android.cts.verifier/.CtsVerifierActivity'
      )
      time.sleep(_CLOSE_CAMERA_WAIT_TIME_SEC)
      # Get default camera app pkg name
      pkg_name = cam.get_default_camera_pkg()
      logging.debug('Default camera pkg name: %s', pkg_name)
      camera_ids = cam.get_camera_ids()
      primary_rear_cam = camera_ids.get('primaryRearCameraId')
      primary_front_cam = camera_ids.get('primaryFrontCameraId')
      flip_camera = True
      logging.debug('Camera ids on device: %s', camera_ids)
      if primary_rear_cam is None or primary_front_cam is None:
        logging.debug('Device only has one primary camera')
        flip_camera = False

      # Close camera so that default camera app can open it without contention
      cam.close_camera()

      ui_interaction_utils.default_camera_app_dut_setup(device_id, pkg_name)

      ui_interaction_utils.force_stop_app(
          self.dut, its_device_utils.CTS_VERIFIER_PKG
      )
      time.sleep(_CLOSE_CAMERA_WAIT_TIME_SEC)
      device_img_path = ui_interaction_utils.launch_and_take_capture(
          self.dut, pkg_name, camera_facing, self.log_path,
          flip_camera=flip_camera)
      if current_user == its_device_utils.SYSTEM_USER:
        ui_interaction_utils.pull_img_files(
            device_id, device_img_path, self.log_path)

      # Analyze the captured image
      logging.debug('device_img_path: %s', device_img_path)
      its_device_utils.start_its_test_activity(device_id)
      cam.__init__(device_id=self.dut.serial, camera_id=self.camera_id,
                   hidden_physical_id=self.hidden_physical_id)
      gainmap_present = cam.check_gain_map_present(device_img_path)
      logging.debug('gainmap_present: %s', gainmap_present)

      # Log has_gainmap so that the corresponding MPC level can be written
      # to report log. Text must match HAS_GAINMAP_PATTERN in
      # ItsTestActivity.java.
      # Note: Do not change from print to logging.
      print(f'has_gainmap:{gainmap_present}')

      # Assert gainmap_present if device claims performance class
      if cam.is_vic_performance_class() and not gainmap_present:
        raise AssertionError(f'has_gainmap: {gainmap_present}')

if __name__ == '__main__':
  test_runner.main()
