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
"""Tool to check camera alignment to test chart."""

import logging
import os.path

import capture_request_utils
import cv2
import image_processing_utils
import its_base_test
import its_session_utils
from mobly import test_runner
import numpy as np
import opencv_processing_utils

_ARUCO_MARKER_COUNT = 4  # We expect 4 markers in scene8
_FMT = 'JPEG'
_NAME = os.path.basename(__file__).split('.')[0]
_SCENE = 'scene8'  # Using scene8 with ArUco markers
_CV2_MARKER_LINE_WIDTH = 3
_CV2_MARKER_SIZE = 20
_CV2_RED = (255, 0, 0)
_CV2_WHITE = (255, 255, 255)


def _aruco_and_image_center_offset(cam, props, name_with_log_path):
  """Find offset between ArUco markers center and image center.

  Args:
    cam: its_session_utils.ItsSession object
    props: camera properties object
    name_with_log_path: path to saved data

  Returns:
    x_offset: ArUco center's x-position vs. image center in pixels
    y_offset: ArUco center's y-position vs. image center in pixels
  """

  # Take a single JPEG capture
  cam.do_3a()
  logging.debug('Using %s for reference', _FMT)
  fmt = capture_request_utils.get_largest_format('jpeg', props)
  req = capture_request_utils.auto_capture_request()
  cap = cam.do_capture(req, fmt)
  logging.debug('Captured %s %dx%d', _FMT, cap['width'], cap['height'])
  img = image_processing_utils.convert_capture_to_rgb_uint8_image(cap, props)
  size = (cap['height'], cap['width'])

  # Get image size
  w = size[1]
  h = size[0]
  img_name = f'{name_with_log_path}_{_FMT}_w{w}_h{h}.png'
  image_processing_utils.write_uint8_image(img, img_name)

  # Find ArUco markers
  corners, _, _ = opencv_processing_utils.find_aruco_markers(
      img, img_name, aruco_marker_count=_ARUCO_MARKER_COUNT)

  # Calculate the center of all detected markers
  all_corners = []
  for marker_corners in corners:
    all_corners.extend(marker_corners.reshape(4, 2))
  all_corners = np.array(all_corners)

  aruco_center_x = np.mean(all_corners[:, 0])
  aruco_center_y = np.mean(all_corners[:, 1])

  logging.debug('ArUco center: %.1f x %.1f', aruco_center_x, aruco_center_y)
  logging.debug('Image center: %.1f x %.1f', w/2, h/2)

  # Calculate offset in pixels
  x_offset = aruco_center_x - w/2
  y_offset = h/2 - aruco_center_y

  # Draw ArUco center (Red +)
  aruco_center = (int(aruco_center_x), int(aruco_center_y))
  cv2.line(img, (aruco_center[0] - _CV2_MARKER_SIZE, aruco_center[1]),
           (aruco_center[0] + _CV2_MARKER_SIZE, aruco_center[1]),
           _CV2_RED, _CV2_MARKER_LINE_WIDTH)
  cv2.line(img, (aruco_center[0], aruco_center[1] - _CV2_MARKER_SIZE),
           (aruco_center[0], aruco_center[1] + _CV2_MARKER_SIZE),
           _CV2_RED, _CV2_MARKER_LINE_WIDTH)

  # Draw Image center (White +)
  image_center = (w // 2, h // 2)
  cv2.line(img, (image_center[0] - _CV2_MARKER_SIZE, image_center[1]),
           (image_center[0] + _CV2_MARKER_SIZE, image_center[1]),
           _CV2_WHITE, _CV2_MARKER_LINE_WIDTH)
  cv2.line(img, (image_center[0], image_center[1] - _CV2_MARKER_SIZE),
           (image_center[0], image_center[1] + _CV2_MARKER_SIZE),
           _CV2_WHITE, _CV2_MARKER_LINE_WIDTH)

  # Add annotations to image
  image_processing_utils.write_uint8_image(img, img_name)

  return x_offset, y_offset, img_name


class CheckAlignmentTest(its_base_test.ItsBaseTest):
  """Create a single capture that checks for scene center vs. ArUco center.
  """

  def test_check_alignment(self):
    with its_session_utils.ItsSession(
        device_id=self.dut.serial,
        camera_id=self.camera_id,
        hidden_physical_id=self.hidden_physical_id) as cam:
      props = cam.get_camera_properties()
      props = cam.override_with_hidden_physical_camera_props(props)
      name_with_log_path = os.path.join(self.log_path, _NAME)
      logging.info('Starting %s for camera %s', _NAME, cam.get_camera_name())

      # Load chart for scene
      its_session_utils.copy_scenes_to_tablet(_SCENE, self.tablet.serial)
      its_session_utils.load_scene(
          cam, props, _SCENE, self.tablet, self.chart_distance)

      # Find offset between ArUco center and image center
      x_offset, y_offset, img_name = _aruco_and_image_center_offset(
          cam, props, name_with_log_path)
      logging.info(
          'ArUco center %.1f,%.1f (x,y) pixels wrt to image center',
          x_offset, y_offset)

      # Predict final log path after teardown_class renames the directory
      final_root_output_path = (
          f'{self.root_output_path}_{self.__class__.__name__}')
      rel_log_path = os.path.relpath(self.log_path, self.root_output_path)
      final_log_path = os.path.join(final_root_output_path, rel_log_path)
      final_img_name = os.path.join(final_log_path, os.path.basename(img_name))
      logging.info(
          "View offset with: 'eog %s'", final_img_name)

if __name__ == '__main__':
  test_runner.main()

