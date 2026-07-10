# Copyright 2023 The Android Open Source Project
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
"""Verify preview matches video output during video zoom."""

import logging
import math
import os

import cv2
from mobly import test_runner

import its_base_test
import camera_properties_utils
import capture_request_utils
import image_processing_utils
import its_session_utils
import opencv_processing_utils
import video_processing_utils
import zoom_capture_utils


_MAX_STR = 'max'
_MIN_STR = 'min'
_MIN_RESOLUTION_AREA = 1280*720  # 720P
_MIN_ZOOM_SCALE_CHART = 0.70  # zoom factor to trigger scaled chart
_NAME = os.path.splitext(os.path.basename(__file__))[0]
_OFFSET_TOL = 5  # pixels
_RADIUS_RTOL = 0.1  # 10% tolerance Video/Preview circle size
_RECORDING_DURATION = 2  # seconds
_ZOOM_COMP_MAX_TOL = 0.15  # Max tolerance for zoom ratio difference
_ZOOM_RATIO = 2


class PreviewVideoZoomMatchTest(its_base_test.ItsBaseTest):
  """Tests if preview matches video output when zooming.

  Preview and video are recorded while do_3a() iterate through
  different cameras with minimal zoom to zoom factor 1.5x.

  The recorded preview and video output are processed to dump all
  of the frames to PNG files. Camera movement in zoom is extracted
  from frames by determining if the size of the circle being recorded
  increases as zoom factor increases. Test is a PASS if both recordings
  match in zoom factors.
  """

  def test_preview_video_zoom_match(self):
    video_test_data = {}
    preview_test_data = {}
    log_path = self.log_path
    with its_session_utils.ItsSession(
        device_id=self.dut.serial,
        camera_id=self.camera_id,
        hidden_physical_id=self.hidden_physical_id) as cam:
      props = cam.get_camera_properties()
      props = cam.override_with_hidden_physical_camera_props(props)

      def _do_preview_recording(cam, resolution, zoom_ratio):
        """Record a new set of data from the device.

        Captures camera preview frames while the camera is zooming.

        Args:
          cam: camera object
          resolution: str; preview resolution (ex. '1920x1080')
          zoom_ratio: float; zoom ratio

        Returns:
          preview recording object as described by cam.do_basic_recording
        """

        # Record previews
        preview_recording_obj = cam.do_preview_recording(
            resolution, _RECORDING_DURATION, False, zoom_ratio=zoom_ratio)
        logging.debug('Preview_recording_obj: %s', preview_recording_obj)
        logging.debug('Recorded output path for preview: %s',
                      preview_recording_obj['recordedOutputPath'])

        # Grab and rename the preview recordings from the save location on DUT
        its_session_utils.pull_file_from_dut(
            self.dut, preview_recording_obj, log_path)
        preview_file_name = (
            preview_recording_obj['recordedOutputPath'].split('/')[-1])
        logging.debug('recorded preview name: %s', preview_file_name)

        return preview_file_name

      def _do_video_recording(cam, profile_id, quality, zoom_ratio):
        """Record a new set of data from the device.

        Captures camera video frames while the camera is zooming per zoom_ratio.

        Args:
          cam: camera object
          profile_id: int; profile id corresponding to the quality level
          quality: str; video recording quality such as High, Low, 480P
          zoom_ratio: float; zoom ratio.

        Returns:
          video recording object as described by cam.do_basic_recording
        """

        # Record videos
        video_recording_obj = cam.do_basic_recording(
            profile_id, quality, _RECORDING_DURATION, 0, zoom_ratio=zoom_ratio)
        logging.debug('Video_recording_obj: %s', video_recording_obj)
        logging.debug('Recorded output path for video: %s',
                      video_recording_obj['recordedOutputPath'])

        # Grab and rename the video recordings from the save location on DUT
        its_session_utils.pull_file_from_dut(
            self.dut, video_recording_obj, log_path)
        video_file_name = (
            video_recording_obj['recordedOutputPath'].split('/')[-1])
        logging.debug('recorded video name: %s', video_file_name)

        return video_file_name

      # Find zoom range
      z_range = props['android.control.zoomRatioRange']

      # Skip unless camera has zoom ability
      first_api_level = its_session_utils.get_first_api_level(
          self.dut.serial)
      camera_properties_utils.skip_unless(
          z_range and first_api_level >= its_session_utils.ANDROID14_API_LEVEL)
      logging.debug('Testing zoomRatioRange: %s', z_range)

      # Determine zoom factors
      z_min = z_range[0]
      camera_properties_utils.skip_unless(
          float(z_range[-1]) >= z_min * zoom_capture_utils.ZOOM_MIN_THRESH)
      zoom_ratios_to_be_tested = [z_min]
      if z_min < 1.0:
        zoom_ratios_to_be_tested.append(float(_ZOOM_RATIO))
      else:
        zoom_ratios_to_be_tested.append(float(z_min * 2))
      logging.debug('Testing zoom ratios: %s', str(zoom_ratios_to_be_tested))

      # Load chart for scene
      if z_min > _MIN_ZOOM_SCALE_CHART:
        its_session_utils.load_scene(
            cam, props, self.scene, self.tablet, self.chart_distance)
      else:  # Load full-scale chart for small zoom factor
        its_session_utils.load_scene(
            cam, props, self.scene, self.tablet,
            its_session_utils.CHART_DISTANCE_NO_SCALING)

      # Find supported preview/video sizes, and their smallest and common size
      supported_preview_sizes = cam.get_supported_preview_sizes(self.camera_id)
      supported_video_qualities = cam.get_supported_video_qualities(
          self.camera_id)
      logging.debug(
          'Supported video profiles and ID: %s', supported_video_qualities)

      common_preview_size_info = (
          video_processing_utils.get_preview_video_sizes_union(
              cam, self.camera_id, min_area=_MIN_RESOLUTION_AREA)
      )
      smallest_common_size = common_preview_size_info.smallest_size
      smallest_common_video_quality = common_preview_size_info.smallest_quality

      # Start video recording over minZoom and 2x Zoom
      all_aruco_ids = []
      all_aruco_corners = []
      images = []
      img_name_stem = ''
      recording_size = (0, 0)
      for quality_profile_id_pair in supported_video_qualities:
        quality = quality_profile_id_pair.split(':')[0]
        profile_id = quality_profile_id_pair.split(':')[-1]
        if quality == smallest_common_video_quality:
          for i, z in enumerate(zoom_ratios_to_be_tested):
            logging.debug('Testing video recording for quality: %s', quality)
            req = capture_request_utils.auto_capture_request()
            req['android.control.zoomRatio'] = z
            cam.do_3a(zoom_ratio=z)
            logging.debug('Zoom ratio: %.2f', z)

            # Determine focal length of camera through capture
            cap = cam.do_capture(
                req, {'format': 'yuv'})
            cap_fl = cap['metadata']['android.lens.focalLength']
            result_zoom = float(cap['metadata']['android.control.zoomRatio'])
            logging.debug('Camera focal length: %.2f', cap_fl)

            # Determine width and height of video
            size_to_parse = smallest_common_size.split('x')
            width = int(size_to_parse[0])
            height = int(size_to_parse[1])
            recording_size = (width, height)

            # Start video recording
            video_file_name = _do_video_recording(
                cam, profile_id, quality, zoom_ratio=z)

            # Get key frames from the video recording
            video_img = (
                video_processing_utils.extract_last_key_frame_from_recording(
                    log_path, video_file_name))

            # Find Aruco markers in video img
            img_name_stem = os.path.join(log_path, 'video_zoomRatio')
            video_img_name = (
                f'{img_name_stem}_{z:.2f}_{quality}_ArUco_markers.png')
            corners, ids, _ = opencv_processing_utils.find_aruco_markers(
                video_img, video_img_name, aruco_marker_count=1
            )
            all_aruco_corners.append([corner[0] for corner in corners])
            all_aruco_ids.append([id[0] for id in ids])
            images.append(cv2.cvtColor(video_img, cv2.COLOR_RGB2BGR))
            # Focal length and physical ID are not used in this test.
            video_test_data[i] = zoom_capture_utils.ZoomTestData(
                result_zoom=result_zoom,
                radius_tol=_RADIUS_RTOL,
                offset_tol=_OFFSET_TOL,
            )
            logging.debug('Recorded video name: %s', video_file_name)

      # Find ArUco markers in all captures and update test data
      zoom_capture_utils.update_zoom_test_data_with_shared_aruco_marker(
          video_test_data, all_aruco_ids, all_aruco_corners, recording_size)
      # Mark ArUco marker center and image center
      opencv_processing_utils.mark_zoom_images(
          images, [v for v in video_test_data.values()],
          f'{img_name_stem}_video')

      # Start preview recording over minZoom and maxZoom
      all_aruco_ids = []
      all_aruco_corners = []
      images = []
      img_name_stem = ''
      recording_size = (0, 0)
      for size in supported_preview_sizes:
        if size == smallest_common_size:
          for i, z in enumerate(zoom_ratios_to_be_tested):
            cam.do_3a(zoom_ratio=z)
            preview_file_name = _do_preview_recording(
                cam, size, zoom_ratio=z)

            # Define width and height from size
            width = int(size.split('x')[0])
            height = int(size.split('x')[1])
            recording_size = (width, height)

            # Get key frames from the preview recording
            preview_img = (
                video_processing_utils.extract_last_key_frame_from_recording(
                    log_path, preview_file_name))

            # If front camera, flip preview image to match camera capture
            if (props['android.lens.facing'] ==
                camera_properties_utils.LENS_FACING['FRONT']):
              img_name_stem = os.path.join(log_path, 'flipped_preview')
              img_name = (
                  f'{img_name_stem}_zoomRatio_{z:.2f}.'
                  f'{zoom_capture_utils.JPEG_STR}')
              preview_img = (
                  image_processing_utils.mirror_preview_image_by_sensor_orientation(
                      props['android.sensor.orientation'], preview_img))
              image_processing_utils.write_uint8_image(preview_img, img_name)
            else:
              img_name_stem = os.path.join(log_path, 'rear_preview')

            # Find ArUco markers in preview img
            preview_img_name = (
                f'{img_name_stem}_zoomRatio_{z:.2f}_{size}_ArUco_marker.png')
            corners, ids, _ = opencv_processing_utils.find_aruco_markers(
                preview_img, preview_img_name, aruco_marker_count=1
            )
            all_aruco_corners.append([corner[0] for corner in corners])
            all_aruco_ids.append([id[0] for id in ids])
            images.append(cv2.cvtColor(preview_img, cv2.COLOR_RGB2BGR))
            # Focal length and physical ID are not used in this test.
            preview_test_data[i] = zoom_capture_utils.ZoomTestData(
                result_zoom=z,
                radius_tol=_RADIUS_RTOL,
                offset_tol=_OFFSET_TOL,
            )
      # Find ArUco markers in all captures and update test data
      zoom_capture_utils.update_zoom_test_data_with_shared_aruco_marker(
          preview_test_data, all_aruco_ids, all_aruco_corners, recording_size)
      # Mark ArUco marker center and image center
      opencv_processing_utils.mark_zoom_images(
          images, [v for v in preview_test_data.values()],
          f'{img_name_stem}_preview')

      # Compare size and center of preview's circle to video's circle
      preview_radius = {}
      video_radius = {}
      z_idx = {}
      zoom_factor = {}
      preview_radius[_MIN_STR] = (
          opencv_processing_utils.get_aruco_marker_side_length(
              preview_test_data[0].aruco_corners)
      )
      video_radius[_MIN_STR] = (
          opencv_processing_utils.get_aruco_marker_side_length(
              video_test_data[0].aruco_corners)
      )
      preview_radius[_MAX_STR] = (
          opencv_processing_utils.get_aruco_marker_side_length(
              preview_test_data[1].aruco_corners)
      )
      video_radius[_MAX_STR] = (
          opencv_processing_utils.get_aruco_marker_side_length(
              video_test_data[1].aruco_corners)
      )
      z_idx[_MIN_STR] = (
          preview_radius[_MIN_STR] / video_radius[_MIN_STR])
      z_idx[_MAX_STR] = (
          preview_radius[_MAX_STR] / video_radius[_MAX_STR])
      z_comparison = z_idx[_MAX_STR] / z_idx[_MIN_STR]
      zoom_factor[_MIN_STR] = preview_test_data[0].result_zoom
      zoom_factor[_MAX_STR] = preview_test_data[1].result_zoom

      # Compare preview ArUco marker center with video ArUco marker center
      preview_circle_x, preview_circle_y = (
          opencv_processing_utils.get_aruco_center(
              preview_test_data[1].aruco_corners)
      )
      video_circle_x, video_circle_y = (
          opencv_processing_utils.get_aruco_center(
              video_test_data[1].aruco_corners)
      )
      circles_offset_x = math.isclose(preview_circle_x, video_circle_x,
                                      abs_tol=_OFFSET_TOL)
      circles_offset_y = math.isclose(preview_circle_y, video_circle_y,
                                      abs_tol=_OFFSET_TOL)
      logging.debug('Preview circle x: %.2f, Video circle x: %.2f'
                    ' Preview circle y: %.2f, Video circle y: %.2f',
                    preview_circle_x, video_circle_x,
                    preview_circle_y, video_circle_y)
      logging.debug('Preview circle r: %.2f, Preview circle r zoom: %.2f'
                    ' Video circle r: %.2f, Video circle r zoom: %.2f'
                    ' centers offset x: %s, centers offset y: %s',
                    preview_radius[_MIN_STR], preview_radius[_MAX_STR],
                    video_radius[_MIN_STR], video_radius[_MAX_STR],
                    circles_offset_x, circles_offset_y)
      errors = []
      marginal_messages = []
      for coord, preview_coord, video_coord in [
          ('x', preview_circle_x, video_circle_x),
          ('y', preview_circle_y, video_circle_y),
      ]:
        status, msg = (
            its_session_utils.check_close_threshold_with_marginal_pass(
                preview_coord,
                video_coord,
                _OFFSET_TOL,
                its_session_utils.MARGINAL_PASS_THRESHOLD,
                f'Preview/video circle center {coord}',
            )
        )
        if status == its_session_utils.TestPassingStatus.FAIL:
          errors.append(msg)
        elif status == its_session_utils.TestPassingStatus.MARGINAL:
          marginal_messages.append(msg)

      # Check zoom ratio by size of circles before and after zoom
      for zoom_str, radius_ratio in z_idx.items():
        status, msg = (
            its_session_utils.check_close_threshold_with_marginal_pass(
                radius_ratio,
                1.0,
                _RADIUS_RTOL,
                its_session_utils.MARGINAL_PASS_THRESHOLD,
                f'{zoom_str} zoom radius ratio',
            )
        )
        if status == its_session_utils.TestPassingStatus.FAIL:
          errors.append(f'Preview and video output do not match! {msg}')
        elif status == its_session_utils.TestPassingStatus.MARGINAL:
          marginal_messages.append(msg)

      status, msg = its_session_utils.check_close_threshold_with_marginal_pass(
          z_comparison,
          1.0,
          _ZOOM_COMP_MAX_TOL,
          its_session_utils.MARGINAL_PASS_THRESHOLD,
          'Zoom ratio difference',
      )
      if status == its_session_utils.TestPassingStatus.FAIL:
        errors.append(f'Preview and video output do not match! {msg}')
      elif status == its_session_utils.TestPassingStatus.MARGINAL:
        marginal_messages.append(msg)

      if marginal_messages:
        logging.warning(its_session_utils.MARGINAL_PASSING_MESSAGE)
        for msg in marginal_messages:
          logging.warning(msg)
      if errors:
        raise AssertionError('\n'.join(errors))

if __name__ == '__main__':
  test_runner.main()
