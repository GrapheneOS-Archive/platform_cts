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
"""Verifies android.lens.state and focalLength when the lens is moving."""


import logging
import math
import os

import cv2
from mobly import test_runner
import numpy as np

import its_base_test
import camera_properties_utils
import capture_request_utils
import image_processing_utils
import its_session_utils
import opencv_processing_utils


_NAME = os.path.splitext(os.path.basename(__file__))[0]

_NUM_ARUCO_MARKERS = 4
_NUM_BURST_FRAMES = 18  # Total burst size for focus transition
_NUM_INITIAL_FRAMES = 5  # Number of frames to capture at optimum focus
_START_FRAME = 1  # start on second frame
_VALID_ARUCO_MARKER_IDS = [0, 1, 2, 3]
_EXCLUDE_IMG_PATTERNS = (
    '*_debug_aruco_initial.jpg', '*_debug_aruco_last_detected*'
)

_SIZE_12MP = (4000, 3000)
_UXGA_SIZE = (1600, 1200)
_VGA_SIZE = (640, 480)
_XVGA_SIZE = (1280, 960)

_FOV_CHANGE_TOLERANCE = 0.01  # Rel. distance change limit for stable FOV
_LENS_INTRINSIC_CAL_FX_IDX = 0
_LENS_STATE_MOVING = 1
# Min focus distance should be within 10% of chart distance to
# skip the LENS_INTRINSIC_CALIBRATION check
_MIN_FD_THRESHOLD = 0.1
_MIN_FOCAL_LENGTH_RELATIVE_CHANGE = 0.005  # Min rel. change in focal length
# Max allowable difference in scale ratio for CALIBRATED devices
_CALIBRATED_LENS_SCALE_TOLERANCE = 0.05
_MIN_FOCUS_DIST_MULTIPLIER_STANDARD = 0.8
_MIN_FOCUS_DIST_MULTIPLIER_ULTRAWIDE = 0.5
_ULTRAWIDE_FOV_THRESHOLD = 100


def _capture_and_save_burst(cam, fmt, gain, exp, af_fd, min_fd, log_path):
  """Captures a burst of images and saves them.

  Args:
    cam: An open device session.
    fmt: dict; capture format.
    gain: Sensitivity for the request.
    exp: Exposure time for the request.
    af_fd: Focus distance for optimum focus.
    min_fd: Minimum focus distance.
    log_path: log_path to save the captured image.
  Returns:
    A tuple containing:
      - caps: The list of captured images.
      - fds: The list of focus distances used for each capture.
  """
  # Burst of requests: first few at af_fd, rest at min_fd to induce movement
  fds = ([af_fd] * _NUM_INITIAL_FRAMES +
         [min_fd] * (_NUM_BURST_FRAMES - _NUM_INITIAL_FRAMES))
  reqs = []
  for i, fd in enumerate(fds):
    reqs.append(capture_request_utils.manual_capture_request(gain, exp))
    reqs[i]['android.lens.focusDistance'] = fd

  caps = cam.do_capture(reqs, fmt)
  name_with_log_path = f'{os.path.join(log_path, _NAME)}'

  # Save the burst images
  for i, cap in enumerate(caps[_START_FRAME:]):
    img = image_processing_utils.convert_capture_to_rgb_image(cap)
    fd_reported = cap['metadata']['android.lens.focusDistance']
    image_processing_utils.write_image(
        img,
        f'{name_with_log_path}_frame{i:02d}_fd={fd_reported:.2f}.jpg')

  return caps, fds


def _process_frame(cap, i, fd, props, white_level, patch_coords,
                   name_with_log_path, timestamp_init):
  """Processes a single frame to extract sharpness and ArUco marker data.

  Args:
    cap: The capture result for the frame.
    i: The index of the frame in the burst (0-based).
    fd: The focus distance requested for the frame.
    props: Camera properties.
    white_level: The sensor's white level.
    patch_coords: Tuple (x, y, w, h) defining the chart area.
    name_with_log_path: Base name for saving debug images.
    timestamp_init: The timestamp of the first frame for relative timing.

  Returns:
    A tuple containing:
      - data: Dictionary with extracted frame information.
      - img_bgr: The BGR image of the frame with ArUco markers drawn.
      - aruco_detected: Boolean indicating if ArUco markers were detected.
  """
  patch_x, patch_y, patch_w, patch_h = patch_coords
  data = {'fd': fd}
  data['frame_num'] = i + _START_FRAME
  data['loc'] = cap['metadata']['android.lens.focusDistance']
  data['lens_moving'] = (
      cap['metadata']['android.lens.state'] == _LENS_STATE_MOVING)
  data['lens_intrinsic_calibration'] = (
      cap['metadata']['android.lens.intrinsicCalibration'])
  data['focal_length'] = (
      cap['metadata']['android.lens.focalLength'])
  timestamp = cap['metadata']['android.sensor.timestamp'] * 1E-6
  if timestamp_init is None:
    timestamp_init = timestamp
  data['timestamp'] = timestamp - timestamp_init

  if data['lens_moving']:
    data['marker_distance'] = 0
    data['sharpness'] = 0
    return data, None, False

  # Calculate ArUco markers centers and inter-marker distance
  img = image_processing_utils.convert_capture_to_rgb_image(cap)
  img_bgr = cv2.cvtColor(
      image_processing_utils.convert_image_to_uint8(img), cv2.COLOR_RGB2BGR)
  aruco_detected = False
  try:
    corners, ids, _ = opencv_processing_utils.find_aruco_markers(
        img_bgr, f'{name_with_log_path}_aruco_frame{i:02d}.jpg',
        _NUM_ARUCO_MARKERS, save_images=False,
        use_relaxed_thresholds=True)
    data['marker_distance'] = (
        opencv_processing_utils.calculate_inter_marker_distance(
            corners, ids, _VALID_ARUCO_MARKER_IDS))
    opencv_processing_utils.draw_aruco_markers(
        img_bgr, corners, ids, _VALID_ARUCO_MARKER_IDS)
    aruco_detected = True
  except AssertionError:
    logging.debug('Frame %d: Could not detect enough ArUco markers.', i)
    data['marker_distance'] = 0

  y, _, _ = image_processing_utils.convert_capture_to_planes(cap, props)
  chart = image_processing_utils.get_image_patch(
      y, patch_x, patch_y, patch_w, patch_h)
  image_processing_utils.write_image(
      chart, f'{name_with_log_path}_sharpness_{i}.jpg')
  data['sharpness'] = (
      white_level * image_processing_utils.compute_image_sharpness(chart))
  return data, img_bgr, aruco_detected


def take_caps_and_determine_sharpness(
    cam, props, fmt, gain, exp, af_fd, min_fd, log_path):
  """Return sharpness and ArUco marker distance of the captured images.

  Args:
    cam: An open device session.
    props: Properties of cam.
    fmt: dict; capture format.
    gain: Sensitivity for the request.
    exp: Exposure time for the request.
    af_fd: Focus distance for optimum focus.
    min_fd: Minimum focus distance.
    log_path: log_path to save the captured image.

  Returns:
    Object containing reported sharpness and marker distance of the output
    image.
  """
  white_level = int(props['android.sensor.info.whiteLevel'])
  name_with_log_path = f'{os.path.join(log_path, _NAME)}'

  caps, fds = _capture_and_save_burst(
      cam, fmt, gain, exp, af_fd, min_fd, log_path)
  caps = caps[_START_FRAME:]
  fds = fds[_START_FRAME:]

  # Determine chart area with first frame.
  patch_x, patch_y, patch_w, patch_h = (
      opencv_processing_utils.get_chart_boundary_scene3(
          caps[0], _NUM_ARUCO_MARKERS, name_with_log_path))

  first_aruco_saved = False
  last_aruco_drawn_img = None
  last_aruco_frame_num = None
  timestamp_init = caps[0]['metadata']['android.sensor.timestamp'] * 1E-6
  data_set = {}

  for i, cap in enumerate(caps):
    fd = fds[i]
    patch_coords = (patch_x, patch_y, patch_w, patch_h)
    data, img_bgr, aruco_detected = _process_frame(
        cap, i, fd, props, white_level, patch_coords,
        name_with_log_path, timestamp_init)

    if img_bgr is not None:
      img_rgb = cv2.cvtColor(img_bgr, cv2.COLOR_BGR2RGB) / 255.0
      if aruco_detected and not first_aruco_saved:
        image_processing_utils.write_image(
            img_rgb, f'{name_with_log_path}_debug_aruco_initial.jpg')
        first_aruco_saved = True

      last_aruco_drawn_img = img_rgb
      last_aruco_frame_num = i + _START_FRAME
    data_set[i + _START_FRAME] = data

  if last_aruco_drawn_img is not None:
    frame_str = (
        f'_frame{last_aruco_frame_num}'
        if last_aruco_frame_num is not None else '')
    image_processing_utils.write_image(
        last_aruco_drawn_img,
        f'{name_with_log_path}_debug_aruco_last_detected{frame_str}.jpg')
  return data_set


class LensMovementFocalLengthTest(its_base_test.ItsBaseTest):
  """Test lens movement reporting using ArUco markers for FOV changes."""

  def test_lens_movement_focal_length(self):
    """Test android.lens.state and focalLength reporting with FOV analysis."""

    with its_session_utils.ItsSession(
        device_id=self.dut.serial,
        camera_id=self.camera_id,
        hidden_physical_id=self.hidden_physical_id) as cam:
      props = cam.get_camera_properties()
      props = cam.override_with_hidden_physical_camera_props(props)
      # Check if camera is tele
      is_tele = cam.get_camera_type(props) == (
          its_session_utils.CAMERA_TYPE_TELE)
      camera_properties_utils.skip_unless(not is_tele)

      # Check skip conditions
      first_api_level = its_session_utils.get_first_api_level(self.dut.serial)
      camera_properties_utils.skip_unless(
          first_api_level >= its_session_utils.ANDROID18_API_LEVEL)
      camera_properties_utils.skip_unless(
          not camera_properties_utils.fixed_focus(props) and
          camera_properties_utils.read_3a(props) and
          camera_properties_utils.lens_approx_calibrated(props))
      lens_calibrated = camera_properties_utils.lens_calibrated(props)
      logging.debug('lens_calibrated: %d', lens_calibrated)
      if lens_calibrated:
        logging.debug(
            'Lens is fully CALIBRATED. '
            'Enforcing stricter projection ratio rules.'
        )
      min_focus_distance = props['android.lens.info.minimumFocusDistance']

      fov = float(cam.calc_camera_fov(props))
      logging.debug('Calculated camera FOV: %.2f degrees', fov)

      is_ultrawide = fov > _ULTRAWIDE_FOV_THRESHOLD
      multiplier = (_MIN_FOCUS_DIST_MULTIPLIER_ULTRAWIDE if is_ultrawide
                    else _MIN_FOCUS_DIST_MULTIPLIER_STANDARD)

      logging.debug(
          'Lens detected (FOV: %.2f). Using %.1fx minimum focus distance '
          'to prevent extreme blur.', fov, multiplier)
      min_focus_distance *= multiplier

      # Load scene
      its_session_utils.load_scene(
          cam, props, self.scene, self.tablet, self.chart_distance)

      mono_camera = camera_properties_utils.mono_camera(props)
      s, e, _, _, af_fd = cam.do_3a(get_results=True, mono_camera=mono_camera)

      # Check if minimum focus distance is too close to the chart distance
      min_focus_distance_cm = (1/min_focus_distance) * 100
      camera_properties_utils.skip_unless(
          not math.isclose(min_focus_distance_cm, self.chart_distance,
                           rel_tol=_MIN_FD_THRESHOLD),
          f'Min focus distance ({min_focus_distance_cm:.2f}cm) is too close '
          f'to chart distance ({self.chart_distance:.2f}cm). '
          f'Lens movement will be too small to reliably detect.'
      )

      # Use higher 4:3 resolution for better ArUco marker detection accuracy
      yuv_4_by_3_sizes = capture_request_utils.get_available_output_sizes(
          'yuv', props, match_ar_size=(4, 3))
      logging.debug('Available yuv_4_by_3_sizes: %s', yuv_4_by_3_sizes)
      preferred_sizes = (_SIZE_12MP, _UXGA_SIZE, _XVGA_SIZE, _VGA_SIZE)
      target_size = next((s for s in preferred_sizes if s in yuv_4_by_3_sizes),
                         yuv_4_by_3_sizes[-1])
      fmt = {'format': 'yuv', 'width': target_size[0], 'height': target_size[1]}
      logging.debug('Using YUV capture size: %s', target_size)

      frame_data = take_caps_and_determine_sharpness(
          cam, props, fmt, s, e, af_fd, min_focus_distance, self.log_path)

      # Analyze distance changes vs focal length changes
      # Compare initial frames (at af_fd) to final frames (at min_fd)
      initial_frames = [
          f for f in frame_data.values()
          if f['fd'] == af_fd and not f['lens_moving']
      ]
      final_frames = [
          f for f in frame_data.values()
          if f['fd'] == min_focus_distance and not f['lens_moving']
      ]
      if not initial_frames or not final_frames:
        raise AssertionError('Missing initial or final frames data')

      initial_distances = [
          f['marker_distance'] for f in initial_frames
          if f['marker_distance'] > 0
      ]
      final_distances = [
          f['marker_distance'] for f in final_frames
          if f['marker_distance'] > 0
      ]
      if not initial_distances or not final_distances:
        raise AssertionError(
            'ArUco markers could not be detected in initial or final frames')

      initial_distance = np.mean(initial_distances)
      final_distance = np.mean(final_distances)

      # Use intrinsic calibration f_x to determine effective focal length change
      # Intrinsic calibration format: [f_x, f_y, c_x, c_y, s]
      initial_fl = np.mean(
          [f['lens_intrinsic_calibration'][_LENS_INTRINSIC_CAL_FX_IDX]
           for f in initial_frames])
      final_fl = np.mean(
          [f['lens_intrinsic_calibration'][_LENS_INTRINSIC_CAL_FX_IDX]
           for f in final_frames])

      distance_diff = final_distance - initial_distance
      distance_rel_diff = (
          abs(distance_diff) / initial_distance if initial_distance > 0 else 0)
      distance_change_dir = 'increased' if distance_diff > 0 else 'decreased'

      fl_diff = final_fl - initial_fl
      fl_rel_diff = abs(fl_diff) / initial_fl if initial_fl > 0 else 0
      fl_change_dir = 'increased' if fl_diff > 0 else 'decreased'

      logging.debug(
          'Initial marker distance: %.2f, Final marker distance: %.2f '
          '(%s by %.2f, rel_diff: %.4f)',
          initial_distance, final_distance, distance_change_dir,
          abs(distance_diff), distance_rel_diff)
      logging.debug(
          'Initial focal length (f_x): %.4f, Final focal length (f_x): %.4f '
          '(%s by %.4f, rel_diff: %.4f)',
          initial_fl, final_fl, fl_change_dir, abs(fl_diff), fl_rel_diff)

      # SKIP if FoV stays close to the same
      if distance_rel_diff < _FOV_CHANGE_TOLERANCE:
        its_session_utils.remove_tmp_files(
            self.log_path, its_session_utils.JPG_FILE,
            exclude_patterns=_EXCLUDE_IMG_PATTERNS)
        camera_properties_utils.skip_unless(
            False,
            'Marker distance stays close to the same '
            f'(diff: {distance_rel_diff:.4f}, '
            f'tolerance: {_FOV_CHANGE_TOLERANCE:.4f}), skipping test.'
        )
      else:
        logging.debug(
            'Marker distance changed significantly '
            '(diff: %.4f), checking focal length.',
            distance_rel_diff
        )

        # Determine if the focal length change is meaningful for testing
        # Determine validation checks depending on focus calibration quality
        if lens_calibrated:
          # Enforce that focal length ratio closely tracks the physical marker
          # distance ratio under pinhole geometry for CALIBRATED devices.
          fl_ratio = final_fl / initial_fl
          distance_ratio = final_distance / initial_distance
          ratio_diff = abs(fl_ratio - distance_ratio)
          logging.debug(
              'Focal length ratio: %.4f, Marker distance ratio: %.4f '
              '(diff: %.4f)',
              fl_ratio, distance_ratio, ratio_diff
          )
          if ratio_diff > _CALIBRATED_LENS_SCALE_TOLERANCE:
            raise AssertionError(
                f'Focal length ratio ({fl_ratio:.4f}) differs from physical '
                f'marker distance ratio ({distance_ratio:.4f}) '
                f'by {ratio_diff:.4f} (MAX allowable tolerance: '
                f'{_CALIBRATED_LENS_SCALE_TOLERANCE:.4f})'
            )
          # Marginal pass if close to the ceiling
          elif ratio_diff > _CALIBRATED_LENS_SCALE_TOLERANCE * (
              1 - its_session_utils.MARGINAL_PASS_THRESHOLD):
            logging.debug(its_session_utils.MARGINAL_PASSING_MESSAGE)
        else:
          # Verify simple directionality / monotonicity for APPROXIMATE devices.
          fl_changed_meaningfully = (
              fl_rel_diff >= _MIN_FOCAL_LENGTH_RELATIVE_CHANGE)
          if (distance_diff > 0 and
              (not fl_changed_meaningfully or fl_diff <= 0) or
              distance_diff < 0 and
              (not fl_changed_meaningfully or fl_diff >= 0)):
            raise AssertionError(
                f'Marker distance change ({distance_diff:.2f}) is inconsistent '
                f'with focal length change ({fl_diff:.4f})'
            )
          # Marginal pass based on minimum relative change limit
          if fl_rel_diff < _MIN_FOCAL_LENGTH_RELATIVE_CHANGE * (
              1 + its_session_utils.MARGINAL_PASS_THRESHOLD):
            logging.debug(its_session_utils.MARGINAL_PASSING_MESSAGE)

        logging.debug(
            'Focal length change (%.4f, rel_diff: %.4f, tolerance: %.4f) '
            'is consistent with marker distance change '
            '(%.2f).',
            fl_diff, fl_rel_diff, _MIN_FOCAL_LENGTH_RELATIVE_CHANGE,
            distance_diff
        )

      # Clean up intermediate images on pass
      its_session_utils.remove_tmp_files(
          self.log_path, its_session_utils.JPG_FILE,
          exclude_patterns=_EXCLUDE_IMG_PATTERNS)


if __name__ == '__main__':
  test_runner.main()
