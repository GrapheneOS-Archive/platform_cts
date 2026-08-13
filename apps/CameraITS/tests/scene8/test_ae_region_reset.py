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
"""Verifies setting AE region weight to 0 resets to default auto-exposure."""

import logging
import operator
import os.path

import camera_properties_utils
import capture_request_utils
import cv2
import image_processing_utils
import its_base_test
import its_session_utils
from mobly import test_runner
import opencv_processing_utils


_NAME = os.path.splitext(os.path.basename(__file__))[0]
_CAPTURE_INTENT_PREVIEW = 1
_NUM_FRAMES_SPECIFIED = 15
_NUM_FRAMES_RESET = 15
_SPECIFIED_LUMA_DELTA_THRESH = 0.08
_RESET_LUMA_TOLERANCE = 0.15

# Normalized coordinates and dimensions for the dark patch in Panel 3 of the
# scene8 chart (relative to the detected ArUco chart bounding box).
# Region covers the shaded neck/chin area of Panel 3 (~12% x 20% of chart),
# matching third-party app standards (~15% sensor active array size).
_PATCH_X_OFFSET_RATIO = 0.62  # 62% across chart width (centered on Panel 3)
_PATCH_Y_OFFSET_RATIO = 0.50  # 50% down chart height (shaded neck area)
_PATCH_WIDTH_RATIO = 0.12     # 12% of chart width
_PATCH_HEIGHT_RATIO = 0.20    # 20% of chart height

# Maximum YUV capture size (~3.5MP). High-resolution uncompressed YUV frames
# (12MP+) cause Mobly socket buffer overflows and timeouts during repeated 3A
# capture cycles. 3.5MP (~5.25MB) transfers safely over sockets while providing
# ~4x the resolution of 720p for reliable ArUco marker detection.
_MAX_YUV_MP = 3500000

# AE metering region weights and drawing constants
_AE_REGION_WEIGHT_MAX = 1000
_AE_REGION_WEIGHT_RESET = 0
_COLOR_GREEN_BGR = (0, 255, 0)
_COLOR_RED_BGR = (0, 0, 255)
_OVERLAY_LINE_THICKNESS = 3


def _define_dark_metering_region(cam, props, fmt, log_path):
  """Detects ArUco markers on the scene8 chart and defines an AE metering region on grey panel.

  Args:
    cam: ItsSession object for camera capture operations.
    props: dict of camera properties queried from the device.
    fmt: dict specifying capture format and resolution ('width', 'height').
    log_path: str directory path where diagnostic ArUco/chart images are saved.

  Returns:
    A tuple of (metering_rect_dark, sc_tl_border, sc_br_border, chart_path):
      metering_rect_dark: dict formatted as an Android MeteringRectangle
        ('x', 'y', 'width', 'height', 'weight') in sensor active array coords.
      sc_tl_border: tuple of (x, y) top-left sensor coords for AE metering region.
      sc_br_border: tuple of (x, y) bottom-right sensor coords for AE metering region.
      chart_path: str file path to the saved diagnostic chart boundary image.
  """
  aa = props['android.sensor.info.activeArraySize']
  aa_width = aa['right'] - aa['left']
  aa_height = aa['bottom'] - aa['top']

  width, height = fmt['width'], fmt['height']
  logging.debug('Capturing %dx%d YUV frame for ArUco detection', width, height)
  req = capture_request_utils.auto_capture_request()
  req['android.control.captureIntent'] = _CAPTURE_INTENT_PREVIEW
  cap = cam.do_capture(req, fmt, reuse_session=True)
  img = image_processing_utils.convert_capture_to_rgb_image(
      cap, props=props)

  img_path = f'{os.path.join(log_path, _NAME)}_aruco_markers.jpg'
  image_processing_utils.write_image(img, img_path)

  img_uint8 = image_processing_utils.convert_image_to_uint8(img)
  aruco_corners, aruco_ids, _ = opencv_processing_utils.find_aruco_markers(
      img_uint8, img_path)

  chart_path = f'{os.path.join(log_path, _NAME)}_chart_boundary.jpg'
  chart_tl, _, chart_br, _ = (
      opencv_processing_utils.get_chart_boundary_from_aruco_markers(
          aruco_corners, aruco_ids, img_uint8, chart_path)
  )

  x_chart_min, y_chart_min = chart_tl[0], chart_tl[1]
  w_chart = chart_br[0] - chart_tl[0]
  h_chart = chart_br[1] - chart_tl[1]

  # Target dark patch in Panel 3 of the scene8 chart
  crop_x = int(round(x_chart_min + w_chart * _PATCH_X_OFFSET_RATIO))
  crop_y = int(round(y_chart_min + h_chart * _PATCH_Y_OFFSET_RATIO))
  crop_w = int(round(w_chart * _PATCH_WIDTH_RATIO))
  crop_h = int(round(h_chart * _PATCH_HEIGHT_RATIO))

  sc_tl_border = (
      image_processing_utils.convert_image_coords_to_sensor_coords(
          aa_width, aa_height, (crop_x, crop_y),
          width, height))
  sc_br_border = (
      image_processing_utils.convert_image_coords_to_sensor_coords(
          aa_width, aa_height,
          (crop_x + crop_w, crop_y + crop_h),
          width, height))

  metering_rect_dark = {
      'x': int(sc_tl_border[0]),
      'y': int(sc_tl_border[1]),
      'width': int(sc_br_border[0] - sc_tl_border[0]),
      'height': int(sc_br_border[1] - sc_tl_border[1]),
      'weight': _AE_REGION_WEIGHT_MAX
  }
  logging.debug('Sensor pixel MeteringRectangle: %s', metering_rect_dark)
  return metering_rect_dark, sc_tl_border, sc_br_border, chart_path



def _get_large_yuv_format(props):
  """Determines a capture size <= 3.5MP matching sensor aspect ratio.

  Args:
    props: dict of camera properties queried from the device.

  Returns:
    dict specifying output format ('yuv'), width, and height.
  """
  yuv_sizes = capture_request_utils.get_available_output_sizes('yuv', props)
  aa = props['android.sensor.info.activeArraySize']
  sensor_aspect_ratio = (aa['right'] - aa['left']) / (aa['bottom'] - aa['top'])

  aspect_ratio_tol = 0.01
  mp_limit = _MAX_YUV_MP

  matching_sizes = [
      s for s in yuv_sizes
      if abs((s[0] / s[1]) - sensor_aspect_ratio) < aspect_ratio_tol
      and (s[0] * s[1]) <= mp_limit
  ]

  if matching_sizes:
    matching_sizes.sort(key=lambda s: s[0] * s[1], reverse=True)
    width_large, height_large = matching_sizes[0]
  else:
    fallback_sizes = [s for s in yuv_sizes if (s[0] * s[1]) <= mp_limit]
    if fallback_sizes:
      fallback_sizes.sort(key=lambda s: s[0] * s[1], reverse=True)
      width_large, height_large = fallback_sizes[0]
    else:
      width_large, height_large = yuv_sizes[-1]

  return {'format': 'yuv', 'width': width_large, 'height': height_large}


def _draw_and_save_default_region_overlay(
    img_base, ae_regions, props, fmt, log_path):
  """Draws default AE regions onto the baseline image and saves it.

  Queries the AE regions returned by the HAL during baseline auto-exposure,
  converts their active array sensor coordinates into 2D image coordinates,
  and draws green bounding boxes onto a copy of the baseline image for visual
  verification of the camera's default metering areas.

  Args:
    img_base: numpy array (float32 RGB), the baseline image captured.
    ae_regions: list of dicts, returned 'android.control.aeRegions' metadata.
    props: dict of camera properties queried from the device.
    fmt: dict specifying capture resolution ('width', 'height').
    log_path: str directory path where the overlay image is saved.
  """
  if not ae_regions:
    return

  aa = props['android.sensor.info.activeArraySize']
  aa_width = aa['right'] - aa['left']
  aa_height = aa['bottom'] - aa['top']

  img_default = img_base.copy()
  img_default_uint8 = (
      image_processing_utils.convert_image_to_uint8(img_default))

  for reg in ae_regions:
    x, y = reg.get('x', 0), reg.get('y', 0)
    w, h = reg.get('width', 0), reg.get('height', 0)
    weight = reg.get('weight', 0)

    if w > 0 and h > 0 and weight > 0:
      pt1 = image_processing_utils.convert_sensor_coords_to_image_coords(
          aa_width, aa_height, (x, y), fmt['width'], fmt['height'])
      pt2 = image_processing_utils.convert_sensor_coords_to_image_coords(
          aa_width, aa_height, (x + w, y + h), fmt['width'], fmt['height'])

      ix1, iy1 = int(pt1[0]), int(pt1[1])
      ix2, iy2 = int(pt2[0]), int(pt2[1])

      cv2.rectangle(
          img_default_uint8,
          (ix1, iy1),
          (ix2, iy2),
          _COLOR_GREEN_BGR,
          _OVERLAY_LINE_THICKNESS)

  image_processing_utils.write_uint8_image(
      img_default_uint8,
      f'{os.path.join(log_path, _NAME)}_default_region.jpg')


class AeRegionResetTest(its_base_test.ItsBaseTest):
  """Verifies setting AE region weight to 0 resets to default auto-exposure.

  The test executes a 3-phase capture sequence on the scene8 chart:
    1. Baseline: Captures default-weighted/auto-exposure luma (Y_base).
    2. Specified: Locks AE to an off-center dark patch with weight=1000. Asserts
       that the camera compensates by brightening the scene significantly.
    3. Reset: Sends an AE region with weight=0. Asserts that the exposure
       recovers close to baseline within tolerance, adhering to the API spec:
       "If all provided MeteringRectangle objects have a weight of 0, the
       camera device will choose its own metering areas."
  """

  def test_ae_region_reset(self):
    logging.debug('Starting %s', _NAME)
    with its_session_utils.ItsSession(
        device_id=self.dut.serial,
        camera_id=self.camera_id,
        hidden_physical_id=self.hidden_physical_id) as cam:
      props = cam.get_camera_properties()
      props = cam.override_with_hidden_physical_camera_props(props)

      first_api_level = its_session_utils.get_first_api_level(self.dut.serial)
      camera_properties_utils.skip_unless(
          first_api_level >= its_session_utils.ANDROID18_API_LEVEL and
          camera_properties_utils.ae_regions(props))

      its_session_utils.load_scene(
          cam, props, self.scene, self.tablet, self.chart_distance,
          log_path=self.log_path, chart_scaling=self.chart_scaling)

      # Configure stream with PREVIEW use case if supported. Many camera HALs
      # ignore AE regions unless the stream is explicitly marked for PREVIEW use.
      yuv_size = _get_large_yuv_format(props)
      if camera_properties_utils.stream_use_case(props):
        yuv_size['useCase'] = _CAPTURE_INTENT_PREVIEW
        logging.debug('Stream use case set to PREVIEW (1)')

      # Re-use the PREVIEW-configured YUV surface for 3A convergence to prevent
      # the HAL from spinning up a secondary DEFAULT use-case stream during 3A.
      cam.do_3a(out_surfaces=yuv_size, first_surface_for_3a=True)

      metering_rect_dark, sc_tl_border, sc_br_border, chart_path = (
          _define_dark_metering_region(cam, props, yuv_size, self.log_path))

      # Capture baseline image
      req_base = capture_request_utils.auto_capture_request()
      req_base['android.control.captureIntent'] = _CAPTURE_INTENT_PREVIEW
      cap_base = cam.do_capture(req_base, yuv_size, reuse_session=True)
      if isinstance(cap_base, list):
        cap_base = cap_base[-1]
      img_base = image_processing_utils.convert_capture_to_rgb_image(
          cap_base, props=props)

      patch_base, (cx, cy, cw, ch) = (
          opencv_processing_utils.crop_sensor_region_patch(
              img_base, props, sc_tl_border, sc_br_border, yuv_size))
      image_processing_utils.write_image(
          patch_base, f'{os.path.join(self.log_path, _NAME)}_1_baseline.jpg')

      # Draw bounding box of target dark AE metering region on baseline image for visual debugging
      full_img_with_bounding_box = (
          image_processing_utils.convert_image_to_uint8(img_base))
      cv2.rectangle(
          full_img_with_bounding_box,
          (cx, cy),
          (cx + cw, cy + ch),
          _COLOR_RED_BGR,
          _OVERLAY_LINE_THICKNESS)
      image_processing_utils.write_uint8_image(
          full_img_with_bounding_box,
          f'{os.path.join(self.log_path, _NAME)}_targeted_region.jpg')

      # Calculate average luminance (Y channel) of the cropped dark metering patch
      y_base_box = opencv_processing_utils.compute_image_y_average(patch_base)
      logging.debug('Baseline Box Y-average: %.4f', y_base_box)
      if y_base_box == 0.0:
        raise AssertionError(
            'Baseline box luma is 0.0 (completely black frame). '
            'Check scene lighting, chart alignment, and camera lens.')

      meta_base = (
          cap_base.get('metadata', {}) if isinstance(cap_base, dict) else {})
      returned_ae_regions_base = meta_base.get('android.control.aeRegions')
      logging.debug(
          'RETURNED AE Region (Baseline): %s', returned_ae_regions_base)

      _draw_and_save_default_region_overlay(
          img_base, returned_ae_regions_base, props,
          yuv_size, self.log_path)

      # Capture specified image with dark metering region
      req_specified = capture_request_utils.auto_capture_request()
      req_specified['android.control.captureIntent'] = _CAPTURE_INTENT_PREVIEW
      req_specified['android.control.aeRegions'] = [metering_rect_dark]

      caps_specified = cam.do_capture(
          [req_specified] * _NUM_FRAMES_SPECIFIED, yuv_size, reuse_session=True)
      cap_specified = (
          caps_specified[-1]
          if isinstance(caps_specified, list) else caps_specified)
      img_specified = image_processing_utils.convert_capture_to_rgb_image(
          cap_specified, props=props)

      patch_specified, _ = (
          opencv_processing_utils.crop_sensor_region_patch(
              img_specified, props, sc_tl_border, sc_br_border, yuv_size))
      image_processing_utils.write_image(
          patch_specified,
          f'{os.path.join(self.log_path, _NAME)}_2_specified.jpg')

      y_specified_box = opencv_processing_utils.compute_image_y_average(
          patch_specified)
      logging.debug('Specified Box Y-average: %.4f', y_specified_box)

      meta_specified = (
          cap_specified.get('metadata', {})
          if isinstance(cap_specified, dict) else {})
      returned_ae_regions_specified = meta_specified.get(
          'android.control.aeRegions')
      ae_state_specified = meta_specified.get(
          'android.control.aeState')
      logging.debug('REQUESTED AE Region (Specified): %s', metering_rect_dark)
      logging.debug(
          'RETURNED AE Region (Specified): %s (AE State: %s)',
          returned_ae_regions_specified, ae_state_specified)

      # Verify specified luma increased within dark patch AE region box. Setting aeRegions
      # to an off-center dark patch forces 3A AEC to increase gain to brighten the patch.
      luma_increase_pct = (y_specified_box - y_base_box) / y_base_box
      ae_specified_marginal_threshold = (
          _SPECIFIED_LUMA_DELTA_THRESH
          * (1 - its_session_utils.MARGINAL_PASS_THRESHOLD)
      )
      status, msg = its_session_utils.check_threshold_with_marginal_pass(
          luma_increase_pct,
          ae_specified_marginal_threshold,
          operator.ge,
          its_session_utils.MARGINAL_PASS_THRESHOLD,
          f'{_NAME} Specified Luma Increase',
      )
      if status == its_session_utils.TestPassingStatus.FAIL:
        raise AssertionError(msg)
      elif status == its_session_utils.TestPassingStatus.MARGINAL:
        logging.warning(its_session_utils.MARGINAL_PASSING_MESSAGE)
        logging.warning(msg)

      # Capture reset image with weight 0
      req_reset = capture_request_utils.auto_capture_request()
      req_reset['android.control.captureIntent'] = _CAPTURE_INTENT_PREVIEW
      metering_rect_reset = dict(metering_rect_dark)
      metering_rect_reset['weight'] = _AE_REGION_WEIGHT_RESET
      req_reset['android.control.aeRegions'] = [metering_rect_reset]

      caps_reset = cam.do_capture(
          [req_reset] * _NUM_FRAMES_RESET, yuv_size, reuse_session=True)
      cap_reset = (
          caps_reset[-1] if isinstance(caps_reset, list) else caps_reset)
      img_reset = image_processing_utils.convert_capture_to_rgb_image(
          cap_reset, props=props)

      patch_reset, _ = (
          opencv_processing_utils.crop_sensor_region_patch(
              img_reset, props, sc_tl_border, sc_br_border, yuv_size))
      image_processing_utils.write_image(
          patch_reset, f'{os.path.join(self.log_path, _NAME)}_3_reset.jpg')

      y_reset_box = opencv_processing_utils.compute_image_y_average(patch_reset)
      logging.debug('Reset Box Y-average: %.4f', y_reset_box)

      meta_reset = (
          cap_reset.get('metadata', {}) if isinstance(cap_reset, dict) else {})
      returned_ae_regions_reset = meta_reset.get(
          'android.control.aeRegions')
      ae_state_reset = meta_reset.get(
          'android.control.aeState')
      logging.debug(
          'REQUESTED AE Region (Reset): %s', [metering_rect_reset])
      logging.debug(
          'RETURNED AE Region (Reset): %s (AE State: %s)',
          returned_ae_regions_reset, ae_state_reset)

      # Verify reset luma returned to baseline within AE region box
      luma_diff_pct = abs(y_reset_box - y_base_box) / y_base_box
      logging.debug(
          'Reset vs. Baseline box luma difference: %.4f%% (tolerance: %.4f%%)',
          luma_diff_pct * 100, _RESET_LUMA_TOLERANCE * 100)

      # TODO(b/481698701): Add test_ae_region_reset_luma_diff_pct metric parsing to ItsTestActivity.java.
      # Don't change print to logging. Used for KPI.
      print(f'{_NAME}_luma_diff_pct: ', luma_diff_pct * 100)

      ae_reset_marginal_threshold = (
          _RESET_LUMA_TOLERANCE
          * (1 + its_session_utils.MARGINAL_PASS_THRESHOLD)
      )
      status, msg = its_session_utils.check_threshold_with_marginal_pass(
          luma_diff_pct,
          ae_reset_marginal_threshold,
          operator.le,
          its_session_utils.MARGINAL_PASS_THRESHOLD,
          f'{_NAME} Reset Luma Difference',
      )
      if status == its_session_utils.TestPassingStatus.FAIL:
        raise AssertionError(msg)
      elif status == its_session_utils.TestPassingStatus.MARGINAL:
        logging.warning(its_session_utils.MARGINAL_PASSING_MESSAGE)
        logging.warning(msg)

      # Clean up diagnostic chart boundary image on test pass
      if os.path.exists(chart_path):
        os.remove(chart_path)


if __name__ == '__main__':
  test_runner.main()
