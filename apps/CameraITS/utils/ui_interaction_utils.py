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
"""Utility functions for interacting with a device via the UI."""

import ast
import dataclasses
import datetime
import logging
import math
import os
import re
import subprocess
import time
import xml.etree.ElementTree as et

import camera_properties_utils
import error_util
import its_device_utils

# JCA_PATH ui/components/capture/src/main/res/values/strings.xml
FLASH_MODE_ON_CONTENT_DESC = 'Flash on'
FLASH_MODE_OFF_CONTENT_DESC = 'Flash off'
FLASH_MODE_AUTO_CONTENT_DESC = 'Auto flash'
FLASH_MODE_LOW_LIGHT_BOOST_CONTENT_DESC = 'Low Light Boost on'
THREE_TO_FOUR_ASPECT_RATIO_DESC = '3 to 4 aspect ratio'
ONE_TO_ONE_ASPECT_RATIO_DESC = '1 to 1 aspect ratio'
NINE_TO_SIXTEEN_ASPECT_RATIO_DESC = '9 to 16 aspect ratio'
UI_DESCRIPTION_BACK_CAMERA = 'Back Camera'
UI_DESCRIPTION_FRONT_CAMERA = 'Front Camera'
UI_IMAGE_CAPTURE_SUCCESS_TEXT = 'Image Capture Success'
# JCA_PATH ui/components/capture/src/main/res/values/strings.xml

# JCA_PATH ui/components/capture/src/main/java/com/google/jetpackcamera/ui/components/capture/TestTags.kt  pylint: disable=line-too-long
QUICK_SETTINGS_RESOURCE_ID = 'QuickSettingsDropDown'
QUICK_SETTINGS_SCROLL_CONTAINER = 'QuickSettingsScrollContainer'
QUICK_SETTINGS_HDR_RESOURCE_ID = 'QuickSettingsHdrButton'
QUICK_SET_FLASH_RESOURCE_ID = 'QuickSettingsFlashButton'
QUICK_SET_FLIP_CAMERA_RESOURCE_ID = 'QuickSettingsFlipCameraButton'
QUICK_SET_RATIO_RESOURCE_ID = 'QuickSettingsRatioButton'
QUICK_SET_CAPTURE_MODE_RESOURCE_ID = 'quick_settings_btn_focus_capture_mode'
QUICK_SET_FOCUSED_CAPTURE_MODE_STANDARD_RESOURCE_ID = (
    'quick_settings_focused_capture_mode_btn_option_standard'
)
QUICK_SET_FOCUSED_CAPTURE_MODE_IMAGE_ONLY_RESOURCE_ID = (
    'quick_settings_focused_capture_mode_btn_option_image_only'
)
CAPTURE_MODE_TOGGLE_BUTTON_JCA_RES_ID = 'CaptureModeToggleButton'
QUICK_SET_RATIO_3_4_RESOURCE_ID = 'QuickSettingsRatio3:4Button'
QUICK_SET_RATIO_9_16_RESOURCE_ID = 'QuickSettingsRatio9:16Button'
QUICK_SET_RATIO_1_1_RESOURCE_ID = 'QuickSettingsRatio1:1Button'
PREVIEW_DISPLAY_RESOURCE_ID = 'PreviewDisplay'
CAPTURE_BUTTON_RESOURCE_ID = 'CaptureButton'
# JCA_PATH ui/components/capture/src/main/java/com/google/jetpackcamera/ui/components/capture/TestTags.kt  pylint: disable=line-too-long

# JCA_PATH ui/debug/src/main/java/com/google/jetpackcamera/ui/debug/TestTags.kt  pylint: disable=line-too-long
UI_PHYSICAL_CAMERA_RESOURCE_ID = 'PhysicalCameraIdTag'
UI_ZOOM_RATIO_TEXT_RESOURCE_ID = 'ZoomRatioTag'
UI_DEBUG_OVERLAY_BUTTON_RESOURCE_ID = 'DebugOverlayButton'
UI_DEBUG_OVERLAY_SET_ZOOM_RATIO_BUTTON_RESOURCE_ID = (
    'DebugOverlaySetZoomRatioButton'
)
UI_DEBUG_OVERLAY_SET_ZOOM_RATIO_TEXT_FIELD_RESOURCE_ID = (
    'DebugOverlaySetZoomRatioTextField'
)
UI_DEBUG_OVERLAY_SET_ZOOM_RATIO_SET_BUTTON_RESOURCE_ID = (
    'DebugOverlaySetZoomRatioSetButton'
)
# JCA_PATH ui/debug/src/main/java/com/google/jetpackcamera/ui/debug/TestTags.kt  pylint: disable=line-too-long

# JCA_PATH feature/settings/src/main/java/com/google/jetpackcamera/settings/ui/TestTags.kt  pylint: disable=line-too-long
SETTINGS_BACK_BUTTON_RESOURCE_ID = 'BackButton'
SETTINGS_VIDEO_QUALITY_RESOURCE_ID = 'btn_open_dialog_setting_video_quality_tag'
SETTINGS_VIDEO_STABILIZATION_RESOURCE_ID = (
    'btn_open_dialog_setting_video_stabilization_tag'
)
# JCA_PATH feature/settings/src/main/java/com/google/jetpackcamera/settings/ui/TestTags.kt  pylint: disable=line-too-long

# JCA_PATH feature/settings/src/main/res/values/strings.xml
SETTINGS_VIDEO_QUALITY_MODE_TEXT = 'Set Video Quality'
SETTINGS_VIDEO_STABILIZATION_AUTO_TEXT = 'Stabilization Auto'
SETTINGS_MENU_STABILIZATION_HIGH_QUALITY_TEXT = 'Stabilization High Quality'
SETTINGS_VIDEO_STABILIZATION_MODE_TEXT = 'Set Video Stabilization'
SETTINGS_MENU_STABILIZATION_OFF_TEXT = 'Stabilization Off'
STABILIZATION_DESC_OFF = 'Off'
STABILIZATION_DESC_HIGH_QUALITY = 'High Quality'
STABILIZATION_DESC_ON = 'On'
STABILIZATION_DESC_OPTICAL = 'Optical'
# JCA_PATH feature/settings/src/main/res/values/strings.xml

# JCA does not have a CONSTANT for the following strings.
DEBUG_OVERLAY_SET_ZOOM_RATIO_SET_BUTTON_TEXT = 'Confirm'
# JCA does not have a CONSTANT for the preceding strings.

# Module-specific JCA constants
ACTION_ITS_DO_JCA_CAPTURE = (
    'com.android.cts.verifier.camera.its.ACTION_ITS_DO_JCA_CAPTURE'
)
ACTION_ITS_DO_JCA_VIDEO_CAPTURE = (
    'com.android.cts.verifier.camera.its.ACTION_ITS_DO_JCA_VIDEO_CAPTURE'
)
ACTIVITY_WAIT_TIME_SECONDS = 5
FLASH_MODES = (
    FLASH_MODE_ON_CONTENT_DESC,
    FLASH_MODE_OFF_CONTENT_DESC,
    FLASH_MODE_AUTO_CONTENT_DESC,
    FLASH_MODE_LOW_LIGHT_BOOST_CONTENT_DESC
)
ITS_ACTIVITY_TEXT = 'Camera ITS Test'
JCA_STABILIZATION_MODES = {
    0: STABILIZATION_DESC_OFF,
    1: STABILIZATION_DESC_HIGH_QUALITY,
    2: STABILIZATION_DESC_ON,
    3: STABILIZATION_DESC_OPTICAL,
}
JCA_VIDEO_STABILIZATION_MODES_RES_ID = {
    STABILIZATION_DESC_OFF: 'btn_dialog_video_stabilization_option_off_tag',
    STABILIZATION_DESC_HIGH_QUALITY: 'btn_dialog_video_stabilization_option_high_quality_tag' ,
    STABILIZATION_DESC_ON: 'btn_dialog_video_stabilization_option_on_tag',
    STABILIZATION_DESC_OPTICAL: 'btn_dialog_video_stabilization_option_optical_tag',
}
JCA_CAPTURE_MODE_STANDARD_TEXT = 'Standard'
JCA_CAPTURE_MODE_IMAGE_ONLY_TEXT = 'Image only'
JCA_VIDEO_QUALITY_AUTO = 'Auto'
JCA_VIDEO_QUALITY_SD = 'SD'
JCA_VIDEO_QUALITY_HD = 'HD'
JCA_VIDEO_QUALITY_FHD = 'FHD'
JCA_VIDEO_QUALITY_UHD = 'UHD'
JCA_VIDEO_STABILIZATION_MODE_HIGH_QUALITY = 1
JCA_VIDEO_STABILIZATION_MODE_OFF = 0
JCA_VIDEO_STABILIZATION_MODE_ON = 2
JCA_VIDEO_STABILIZATION_MODE_OPTICAL = 3
JCA_WATCH_DUMP_FILE = 'jca_watch_dump.txt'
JETPACK_CAMERA_APP_PACKAGE_NAME = 'com.google.jetpackcamera'
JETPACK_CAMERA_APP_ZOOM_ATOL = 0.041  # to ensure a maximum diff of 0.04
RATIO_TO_UI_DESCRIPTION = {
    ONE_TO_ONE_ASPECT_RATIO_DESC: QUICK_SET_RATIO_1_1_RESOURCE_ID,
    THREE_TO_FOUR_ASPECT_RATIO_DESC: QUICK_SET_RATIO_3_4_RESOURCE_ID,
    NINE_TO_SIXTEEN_ASPECT_RATIO_DESC: QUICK_SET_RATIO_9_16_RESOURCE_ID,
}
SETTINGS_BUTTON_RESOURCE_ID = 'SettingsButton'
SETTINGS_CLOSE_TEXT = 'Close'
UI_OBJECT_WAIT_TIME_SECONDS = datetime.timedelta(seconds=3)
UI_IMAGE_CAPTURE_SUCCESS_WAIT_TIME_SECONDS = datetime.timedelta(seconds=7)
VIEWFINDER_NOT_VISIBLE_PREFIX = 'viewfinder_not_visible'
VIEWFINDER_VISIBLE_PREFIX = 'viewfinder_visible'

# Default camera app constants
_CONTROL_ZOOM_RATIO_KEY = 'android.control.zoomRatio'
_DIR_EXISTS_TXT = 'Directory exists'
_PERMISSIONS_LIST = (
    'CAMERA', 'RECORD_AUDIO', 'ACCESS_FINE_LOCATION', 'ACCESS_COARSE_LOCATION'
)
_REQ_STR_PATTERN = 'REQ'
_RES_STR_PATTERN = 'RES'
AGREE_BUTTON = 'Agree'
AGREE_AND_CONTINUE_BUTTON = 'Agree and continue'
AUTO_STR = 'AUTO'
CAMERA_FILES_PATHS = ('/sdcard/DCIM/Camera',
                      '/sdcard/DCIM',
                      '/storage/emulated/0/Pictures',)
CANCEL_BUTTON_TXT = 'Cancel'
CROP_REGION_STR = 'cropRegion'
DEFAULT_CAMERA_APP_DUMPSYS_PATH = '/sdcard/default_camera_dumpsys.txt'
DEFAULT_CAMERA_CONTENT_DESC_SEPARATOR = ','
DEFAULT_CAMERA_WATCH_DUMP_FILE = 'default_camera_watch_dump.txt'
DEFAULT_JCA_UI_DUMPSYS_PATH = '/sdcard/jca-ui-dumpsys.txt'
DONE_BUTTON_TXT = 'Done'
JCA_STORAGE_PATH = '/sdcard/DCIM/Camera'
IMG_CAPTURE_CMD = 'am start -a android.media.action.IMAGE_CAPTURE'
JPG_FORMAT_STR = '.jpg'
LOCATION_ON_TXT = 'Turn on'
OK_BUTTON_TXT = 'OK'
REMOVE_CAMERA_FILES_CMD = 'rm -rf'
TAKE_PHOTO_CMD = 'input keyevent KEYCODE_CAMERA'
WAIT_INTERVAL_FIVE_SECONDS = datetime.timedelta(seconds=5)
WATCH_WAIT_TIME_SECONDS = 2
ZOOM_RATIO_STR = 'zoomRatio'
ZOOM_RATIO_TEXT_FIELD_VISIBLE_ATTEMPTS = 10
ZOOM_RATIO_UPDATE_WAIT_TIME = datetime.timedelta(seconds=0.5)
MORE_BUTTON_TXT = 'More'
JCA_HIDE_COMPONENTS_RES_ID = 'btn_debug_hide_components'


@dataclasses.dataclass(frozen=True)
class JcaCapture:
  capture_path: str
  physical_id: int
  zoom_ratio: float


def _find_ui_object_else_click(object_to_await, object_to_click):
  """Waits for a UI object to be visible. If not, clicks another UI object.

  Args:
    object_to_await: A snippet-uiautomator selector object to be awaited.
    object_to_click: A snippet-uiautomator selector object to be clicked.
  """
  if not object_to_await.wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
    object_to_click.click()


def verify_ui_object_visible(ui_object, call_on_fail=None):
  """Verifies that a UI object is visible.

  Args:
    ui_object: A snippet-uiautomator selector object.
    call_on_fail: [Optional] Callable; method to call on failure.
  """
  ui_object_visible = ui_object.wait.exists(UI_OBJECT_WAIT_TIME_SECONDS)
  if not ui_object_visible:
    if call_on_fail is not None:
      call_on_fail()
    raise AssertionError('UI object was not visible!')


def open_jca_viewfinder(dut, log_path, request_video_capture=False):
  """Sends an intent to JCA and open its viewfinder.

  Args:
    dut: An Android controller device object.
    log_path: str; Log path to save screenshots.
    request_video_capture: boolean; True if requesting video capture.
  """
  its_device_utils.start_its_test_activity(dut.serial)
  call_on_fail = lambda: dut.take_screenshot(log_path, prefix='its_not_found')
  verify_ui_object_visible(
      dut.ui(text=ITS_ACTIVITY_TEXT),
      call_on_fail=call_on_fail
  )

  # Send intent to ItsTestActivity, which will start the correct JCA activity.
  if request_video_capture:
    its_device_utils.run(
        f'adb -s {dut.serial} shell am broadcast -a'
        f'{ACTION_ITS_DO_JCA_VIDEO_CAPTURE}'
    )
  else:
    its_device_utils.run(
        f'adb -s {dut.serial} shell am broadcast -a'
        f'{ACTION_ITS_DO_JCA_CAPTURE}'
    )
  jca_capture_button_visible = dut.ui(
      res=CAPTURE_BUTTON_RESOURCE_ID).wait.exists(
          UI_OBJECT_WAIT_TIME_SECONDS)
  if not jca_capture_button_visible:
    dut.take_screenshot(log_path, prefix=VIEWFINDER_NOT_VISIBLE_PREFIX)
    logging.debug('Current UI dump: %s', dut.ui.dump())
    raise AssertionError('JCA was not started successfully!')
  dut.take_screenshot(log_path, prefix=VIEWFINDER_VISIBLE_PREFIX)


def switch_jca_camera(dut, log_path, facing):
  """Interacts with JCA UI to switch camera if necessary.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    facing: str; constant describing the direction the camera lens faces.
  Raises:
    AssertionError: If JCA does not report that camera has been switched.
  """
  if facing == camera_properties_utils.LENS_FACING['BACK']:
    ui_facing_description = UI_DESCRIPTION_BACK_CAMERA
  elif facing == camera_properties_utils.LENS_FACING['FRONT']:
    ui_facing_description = UI_DESCRIPTION_FRONT_CAMERA
  else:
    raise ValueError(f'Unknown facing: {facing}')
  dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
  _find_ui_object_else_click(dut.ui(desc=ui_facing_description),
                             dut.ui(res=QUICK_SET_FLIP_CAMERA_RESOURCE_ID))
  if not dut.ui(desc=ui_facing_description).wait.exists(
      UI_OBJECT_WAIT_TIME_SECONDS):
    logging.debug('Failed to find %s after flip. Refreshing menu.',
                  ui_facing_description)
    # Close and reopen the Quick Settings menu to refresh stale UI hierarchy
    dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
    dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
    if not dut.ui(desc=ui_facing_description).wait.exists(
        UI_OBJECT_WAIT_TIME_SECONDS):
      dut.take_screenshot(log_path, prefix='failed_to_switch_camera')
      logging.debug('JCA UI dump: %s', dut.ui.dump())
      raise AssertionError(f'Failed to switch to {ui_facing_description}!')
  dut.take_screenshot(
      log_path, prefix=f"switched_to_{ui_facing_description.replace(' ', '_')}"
  )
  dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()


def _get_current_flash_mode_desc(dut):
  """Returns the current flash mode description from the JCA UI."""
  dut.ui(res=QUICK_SET_FLASH_RESOURCE_ID).wait.exists(
      UI_OBJECT_WAIT_TIME_SECONDS)
  return dut.ui(res=QUICK_SET_FLASH_RESOURCE_ID).child(depth=1).description


def set_jca_flash_mode(dut, log_path, flash_mode_desc):
  """Interacts with JCA UI to set flash mode if necessary.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    flash_mode_desc: str; flash mode description to set.
      Acceptable values: FLASH_MODES
  Raises:
    AssertionError: If JCA fails to set the desired flash mode.
  """
  if flash_mode_desc not in FLASH_MODES:
    raise ValueError(
        f'Invalid flash mode description: {flash_mode_desc}. '
        f'Valid values: {FLASH_MODES}'
    )
  dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
  current_flash_mode_desc = _get_current_flash_mode_desc(dut)
  initial_flash_mode_desc = current_flash_mode_desc
  logging.debug('Initial flash mode description: %s', initial_flash_mode_desc)
  if initial_flash_mode_desc == flash_mode_desc:
    logging.debug('Initial flash mode %s matches desired flash mode %s',
                  initial_flash_mode_desc, flash_mode_desc)
  else:
    while current_flash_mode_desc != flash_mode_desc:
      dut.ui(res=QUICK_SET_FLASH_RESOURCE_ID).click()
      current_flash_mode_desc = _get_current_flash_mode_desc(dut)
      if current_flash_mode_desc == initial_flash_mode_desc:
        raise AssertionError(f'Failed to set flash mode to {flash_mode_desc}!')
  if not dut.ui(desc=flash_mode_desc).wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
    logging.debug('JCA UI dump: %s', dut.ui.dump())
    dut.take_screenshot(log_path, prefix='cannot_set_flash_mode')
    raise AssertionError(f'Unable to confirm {flash_mode_desc} exists in UI')
  dut.take_screenshot(log_path, prefix='flash_mode_set')
  _dismiss_quick_settings(dut)


def _dismiss_quick_settings(dut):
  """Dismiss Quick Settings bottom sheet if open by tapping outside on preview."""
  if dut.ui(res=QUICK_SETTINGS_SCROLL_CONTAINER).exists:
    logging.debug('Quick Settings bottom sheet is open, tapping preview to dismiss.')
    if dut.ui(res=PREVIEW_DISPLAY_RESOURCE_ID).exists:
      dut.ui(res=PREVIEW_DISPLAY_RESOURCE_ID).click()
    else:
      dut.ui(pkg=JETPACK_CAMERA_APP_PACKAGE_NAME).click()
    time.sleep(ACTIVITY_WAIT_TIME_SECONDS)


def _make_zoom_ratio_text_field_visible(dut, log_path, text_field):
  """Make sure the text field for setting the zoom ratio is visible.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    text_field: A snippet-uiautomator selector object for the text field.
  Raises:
    AssertionError: If the text field is not found after multiple attempts.
  """
  for attempt in range(ZOOM_RATIO_TEXT_FIELD_VISIBLE_ATTEMPTS):
    logging.debug(
        'Attempt %d to open debug overlay and set zoom ratio', attempt + 1)
    debug_button = dut.ui(res=UI_DEBUG_OVERLAY_BUTTON_RESOURCE_ID)
    if not debug_button.exists:
      debug_button = dut.ui(desc=UI_DEBUG_OVERLAY_BUTTON_RESOURCE_ID)
    if not debug_button.wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
      if dut.ui(res=QUICK_SETTINGS_SCROLL_CONTAINER).exists:
        logging.warning('Quick Settings is open, tapping preview to dismiss.')
        _dismiss_quick_settings(dut)
      else:
        logging.warning(
            'Debug button not found, clicking JCA screen to refresh UI.')
        dut.ui(pkg=JETPACK_CAMERA_APP_PACKAGE_NAME).click()
      dut.take_screenshot(
          log_path, prefix='cannot_find_debug_button')
      continue
    debug_button.click()
    # Wait for debug overlay menu to appear
    set_zoom_ratio_button = dut.ui(
        res=UI_DEBUG_OVERLAY_SET_ZOOM_RATIO_BUTTON_RESOURCE_ID)
    if not set_zoom_ratio_button.wait.exists(
        UI_OBJECT_WAIT_TIME_SECONDS):
      dut.take_screenshot(
          log_path, prefix='cannot_find_set_zoom_ratio_button')
      logging.debug('JCA UI dump: %s', dut.ui.dump())
      logging.warning(
          'Set Zoom Ratio button not found! Trying again on the same screen.')
      continue
    # Click the set zoom ratio button to open the dialog
    set_zoom_ratio_button.click()
    if text_field.wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
      break
    # Attempt unsuccessful, pressing back to try again.
    dut.ui.press.back()
  else:
    dut.take_screenshot(log_path, prefix='cannot_find_text_field')
    logging.debug('JCA UI dump: %s', dut.ui.dump())
    # TODO: b/522622230 - trigger a retry instead of failing.
    raise AssertionError('Text field not found after multiple attempts!')


def jca_ui_zoom(dut, zoom_ratio, log_path):
  """Interacts with the debug JCA overlay UI to zoom to the desired zoom ratio.

  Args:
    dut: An Android controller device object.
    zoom_ratio: float; zoom ratio desired. Will be rounded for compatibility.
    log_path: str; log path to save screenshots.
  Returns:
    float; Zoom ratio after zoom.
  Raises:
    AssertionError: If desired zoom ratio cannot be reached.
  """
  zoom_ratio = round(zoom_ratio, 2)  # JCA only supports 2 decimal places
  if dut.ui(res=QUICK_SETTINGS_SCROLL_CONTAINER).exists:
    logging.debug('Quick Settings is open at start of jca_ui_zoom, dismissing.')
    _dismiss_quick_settings(dut)

  current_zoom_ratio_text = dut.ui(res=UI_ZOOM_RATIO_TEXT_RESOURCE_ID).text
  if current_zoom_ratio_text and current_zoom_ratio_text.endswith('x'):
    try:
      current_zoom_ratio = float(current_zoom_ratio_text[:-1])
      logging.debug(
          'Initial zoom ratio: %.2f, target zoom ratio: %.2f',
          current_zoom_ratio,
          zoom_ratio,
      )
    except ValueError:
      logging.warning(
          'Could not parse zoom ratio text: %s', current_zoom_ratio_text
      )

  text_field = dut.ui(
      res=UI_DEBUG_OVERLAY_SET_ZOOM_RATIO_TEXT_FIELD_RESOURCE_ID
  )
  if not text_field.wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
    _make_zoom_ratio_text_field_visible(dut, log_path, text_field)

  text_field.set_text(str(zoom_ratio))
  set_zoom_ratio_set_button = dut.ui(
      res=UI_DEBUG_OVERLAY_SET_ZOOM_RATIO_SET_BUTTON_RESOURCE_ID
  )
  if not set_zoom_ratio_set_button.exists:
    set_zoom_ratio_set_button = dut.ui(
        text=DEBUG_OVERLAY_SET_ZOOM_RATIO_SET_BUTTON_TEXT
    )
  if not set_zoom_ratio_set_button.wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
    dut.take_screenshot(
        log_path, prefix='cannot_find_set_zoom_ratio_set_button')
    logging.debug('JCA UI dump: %s', dut.ui.dump())
    raise AssertionError('Set Zoom Ratio Set button not found!')
  set_zoom_ratio_set_button.click()
  time.sleep(ZOOM_RATIO_UPDATE_WAIT_TIME.total_seconds())
  if dut.ui(res=UI_DEBUG_OVERLAY_SET_ZOOM_RATIO_BUTTON_RESOURCE_ID).exists:
    logging.debug('Dismissing debug overlay menu via back key.')
    dut.ui.press.back()
  # Wait for zoom ratio text to update to target zoom ratio
  dut.ui(res=UI_ZOOM_RATIO_TEXT_RESOURCE_ID).wait.exists(
      UI_OBJECT_WAIT_TIME_SECONDS
  )
  zoom_ratio_text_after_zoom = dut.ui(res=UI_ZOOM_RATIO_TEXT_RESOURCE_ID).text
  logging.debug('zoom ratio text after zoom: %s', zoom_ratio_text_after_zoom)
  if not zoom_ratio_text_after_zoom or not zoom_ratio_text_after_zoom.endswith('x'):
    dut.take_screenshot(log_path, prefix='invalid_zoom_ratio_text_after_zoom')
    logging.debug('JCA UI dump: %s', dut.ui.dump())
    raise AssertionError(
        f'Invalid zoom ratio text after zoom: "{zoom_ratio_text_after_zoom}"'
    )
  zoom_ratio_after_zoom = float(zoom_ratio_text_after_zoom[:-1])  # remove `x`
  if not math.isclose(
      zoom_ratio, zoom_ratio_after_zoom, abs_tol=JETPACK_CAMERA_APP_ZOOM_ATOL):
    dut.take_screenshot(
        log_path, prefix=f'failed_to_zoom_to_{zoom_ratio}'
    )
    logging.warning(
        'Failed to zoom to %.2f, zoomed to %.2f instead.',
        zoom_ratio,
        zoom_ratio_after_zoom,
    )
  # Ensure that preview is stable by clicking the center of JCA.
  dut.ui(pkg=JETPACK_CAMERA_APP_PACKAGE_NAME).click()
  time.sleep(UI_OBJECT_WAIT_TIME_SECONDS.total_seconds())
  logging.debug('Set zoom ratio to %.2f', zoom_ratio)
  dut.take_screenshot(log_path, prefix=f'zoomed_to_{zoom_ratio}')
  return zoom_ratio_after_zoom


def change_jca_aspect_ratio(dut, log_path, aspect_ratio):
  """Interacts with JCA UI to change aspect ratio if necessary.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    aspect_ratio: str; Aspect ratio that JCA supports.
      Acceptable values: _RATIO_TO_UI_DESCRIPTION
  Raises:
    ValueError: If ratio is not supported in JCA.
    AssertionError: If JCA does not find the requested ratio.
  """
  if aspect_ratio not in RATIO_TO_UI_DESCRIPTION:
    raise ValueError(f'Testing ratio {aspect_ratio} not supported in JCA!')
  dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
  # Change aspect ratio in ratio switching menu if needed
  if not dut.ui(desc=aspect_ratio).wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
    dut.ui(res=QUICK_SET_RATIO_RESOURCE_ID).click()
    try:
      dut.ui(res=RATIO_TO_UI_DESCRIPTION[aspect_ratio]).click()
    except Exception as e:
      dut.take_screenshot(
          log_path, prefix=f'failed_to_find{aspect_ratio.replace(" ", "_")}'
      )
      raise AssertionError(
          f'Testing ratio {aspect_ratio} not found in JCA app UI!') from e
  dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
  dut.ui.press.back()


def do_jca_video_setup(dut, log_path, facing, aspect_ratio, stabilization_mode,
                       video_quality):
  """Change video capture settings using the UI.

  Selects UI elements to modify settings.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    facing: str; constant describing the direction the camera lens faces.
      Acceptable values: camera_properties_utils.LENS_FACING[BACK, FRONT]
    aspect_ratio: str; Aspect ratios that JCA supports.
      Acceptable values: _RATIO_TO_UI_DESCRIPTION
    stabilization_mode: int; constant describing the video stabilization mode.
      Acceptable values: 0, 1, 2
    video_quality: int; constant describing the video quality.
      Acceptable values: 0, 1, 2, 3, 4
  """
  open_jca_viewfinder(dut, log_path, request_video_capture=True)
  switch_jca_camera(dut, log_path, facing)
  change_jca_aspect_ratio(dut, log_path, aspect_ratio)
  _set_jca_video_stabilization(dut, log_path, stabilization_mode)
  _set_jca_video_quality(dut, log_path, video_quality)


def _click_jca_settings_button(dut):
  """Click Quick Settings then scroll to find and click Settings button.

  Args:
    dut: An Android controller device object.
  """
  dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
  scrollable_menu = dut.ui(res=QUICK_SETTINGS_SCROLL_CONTAINER)
  if not scrollable_menu.exists:
    # Fallback to generic scrollable if container not found
    scrollable_menu = dut.ui(scrollable=True)

  # Try scrolling down first (vertical layout)
  found = scrollable_menu.scroll.down(res=SETTINGS_BUTTON_RESOURCE_ID)
  if not found:
    # Try scrolling right (horizontal layout - common on foldables)
    found = scrollable_menu.scroll.right(res=SETTINGS_BUTTON_RESOURCE_ID)

  if not found and not dut.ui(res=SETTINGS_BUTTON_RESOURCE_ID).exists:
    raise AssertionError('Settings button not found even after scrolling!')

  dut.ui(res=SETTINGS_BUTTON_RESOURCE_ID).click()


def _click_jca_video_stabilization_settings(dut, log_path, stabilization_mode):
  """Click Video Stabilization settings in JCA settings menu.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    stabilization_mode: int; constant describing the video stabilization mode.
      Acceptable values: JCA_VIDEO_STABILIZATION_MODE_OFF,
                         JCA_VIDEO_STABILIZATION_MODE_HIGH_QUALITY,
                         JCA_VIDEO_STABILIZATION_MODE_ON,
                         JCA_VIDEO_STABILIZATION_MODE_OPTICAL

  Returns:
    True if the stabilization settings menu was opened, False if it was not
    opened because the mode was already OFF and the settings were disabled.
  """
  scrollable_menu = dut.ui(scrollable=True)

  # Try scrolling down
  found = scrollable_menu.scroll.down(
      res=SETTINGS_VIDEO_STABILIZATION_RESOURCE_ID)
  if not found and not dut.ui(
      res=SETTINGS_VIDEO_STABILIZATION_RESOURCE_ID).exists:
    raise AssertionError(
        'Video Stabilization button not found even after scrolling!')

  # Ensure that the stabilization options are enabled.
  # They will be disabled if the camera does not support stabilization
  if not dut.ui(res=SETTINGS_VIDEO_STABILIZATION_RESOURCE_ID).enabled:
    logging.debug('Setting video stabilization mode is disabled on JCA.')
    dut.take_screenshot(
        log_path, prefix='setting_video_stabilization_disabled')
    if stabilization_mode == JCA_VIDEO_STABILIZATION_MODE_OFF:
      return False
    else:
      raise AssertionError(
          'Set Video Stabilization settings is disabled! '
          'Default camera app is using stabilization '
          '(such as PREVIEW, VIDEO, or OIS), but that '
          'stabilization mode is not available to 3P apps.'
      )
  else:
    dut.ui(res=SETTINGS_VIDEO_STABILIZATION_RESOURCE_ID).click()
    return True


def _select_jca_video_stabilization_mode(dut, log_path, stabilization_mode):
  """Selects the specific stabilization mode within the opened sub-dialog.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    stabilization_mode: int; constant describing the video stabilization mode.
  """
  stabilization_mode_desc = JCA_STABILIZATION_MODES[stabilization_mode]
  stabilization_mode_res_id = (
      JCA_VIDEO_STABILIZATION_MODES_RES_ID[stabilization_mode_desc])

  # Check if object is already selected.
  is_mode_selected = dut.ui(res=stabilization_mode_res_id).selected

  if not is_mode_selected:
    logging.debug('%s not immediately selected. Attempting to scroll.',
                  stabilization_mode_res_id)
    scrollable_menu = dut.ui(scrollable=True)
    if scrollable_menu.wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
      logging.debug('Scrolling down to find %s...', stabilization_mode_res_id)

      # NOTE: We pass a dummy resource ID like "forced_scrolling" to force
      # UIAutomator to perform a full scroll. Elements clipped by scrolling
      # containers often return True for exists(), causing targeted scroll
      # operations to bypass scrolling entirely.
      scrollable_menu.scroll.down(res="forced_scrolling")

      if not dut.ui(res=stabilization_mode_res_id).exists:
        dut.take_screenshot(
            log_path, prefix='failed_to_find_video_stabilization_mode')
        raise AssertionError(
            f'Video Stabilization Mode "{stabilization_mode_res_id}"'
            f' not found even after scrolling!')
      else:
        logging.debug('Found %s after scrolling.', stabilization_mode_res_id)

  dut.ui(res=stabilization_mode_res_id).click()
  time.sleep(ACTIVITY_WAIT_TIME_SECONDS)
  logging.debug('JCA Video Stabilization set to %s successfully.',
                stabilization_mode_res_id)
  screenshot_prefix = (
      f'jca_stabilization_mode_{stabilization_mode_res_id}_set'
  )
  dut.take_screenshot(log_path, prefix=screenshot_prefix)
  dut.ui(text=SETTINGS_CLOSE_TEXT).click()


def _set_jca_video_stabilization(dut, log_path, stabilization_mode):
  """Change video stabilization mode using the UI.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    stabilization_mode: int; constant describing the video stabilization mode.
      Acceptable values: JCA_VIDEO_STABILIZATION_MODE_OFF,
                         JCA_VIDEO_STABILIZATION_MODE_HIGH_QUALITY,
                         JCA_VIDEO_STABILIZATION_MODE_ON
                         JCA_VIDEO_STABILIZATION_MODE_OPTICAL
  Mapping of JCA modes:
  ON: corresponds to setting android.control.videoStabilizationMode
    to PREVIEW_STABILIZATION.
  HIGH_QUALITY: corresponds to setting android.control.videoStabilizationMode
    to ON
  AUTO: will set the stabilization mode to PREVIEW_STABILIZATION,
    if the lens supports it, and if not, it will set it to OIS.
    If neither preview stabilization or OIS are supported it will be OFF.
  OPTICAL: optical stabilization is turned on in the default camera app
    when the video stabilization mode is OFF
  """
  _click_jca_settings_button(dut)
  if _click_jca_video_stabilization_settings(
      dut, log_path, stabilization_mode):
    _select_jca_video_stabilization_mode(dut, log_path, stabilization_mode)

  dut.ui(res=SETTINGS_BACK_BUTTON_RESOURCE_ID).click()
  # Verify that the setting was applied
  if stabilization_mode == JCA_VIDEO_STABILIZATION_MODE_ON:
    if not dut.ui(desc='Preview is Stabilized').wait.exists(
        UI_OBJECT_WAIT_TIME_SECONDS):
      raise AssertionError('JCA video stabilization_mode not set to ON.')
  elif stabilization_mode == JCA_VIDEO_STABILIZATION_MODE_HIGH_QUALITY:
    if not dut.ui(desc='Only Video is Stabilized').wait.exists(
        UI_OBJECT_WAIT_TIME_SECONDS):
      raise AssertionError(
          'JCA video stabilization_mode not set to HIGH_QUALITY.')
  elif stabilization_mode == JCA_VIDEO_STABILIZATION_MODE_OPTICAL:
    if not dut.ui(desc='Optical stabilization is Enabled').wait.exists(
        UI_OBJECT_WAIT_TIME_SECONDS):
      raise AssertionError(
          'JCA video stabilization_mode not set to OPTICAL.')
  else:
    if 'stabilize' in dut.ui.dump().lower():
      raise AssertionError('JCA video stabilization_mode not set to OFF.')




def _set_jca_video_quality(dut, log_path, video_quality):
  """Change video quality using the UI.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    video_quality: str.
  """
  _click_jca_settings_button(dut)
  scrollable_menu = dut.ui(scrollable=True)
  scrollable_menu.scroll.down(res=SETTINGS_VIDEO_QUALITY_RESOURCE_ID)
  if not dut.ui(res=SETTINGS_VIDEO_QUALITY_RESOURCE_ID).wait.exists(
      UI_OBJECT_WAIT_TIME_SECONDS):
    dut.take_screenshot(
        log_path, prefix='failed_to_find_video_quality_settings')
    raise AssertionError('Set Video Quality settings not found!'
                         'Make sure you have the latest JCA app.')
  dut.ui(res=SETTINGS_VIDEO_QUALITY_RESOURCE_ID).click()

  # Check if the element is already visible
  if not dut.ui(text=video_quality).wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
    logging.debug(
        '%s not immediately visible. Attempting to scroll.', video_quality)

    if scrollable_menu.wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
      logging.debug('Scrolling down to find %s...', video_quality)

      scrollable_menu.scroll.down(text=video_quality)
      if not dut.ui(text=video_quality).exists:
        dut.take_screenshot(
            log_path, prefix='failed_to_find_video_quality_mode')
        raise AssertionError(
            f'Video Quality Mode "{video_quality}"'
            f' not found even after scrolling!')
      else:
        logging.debug('Found %s after scrolling.', video_quality)
    else:
      # No scrollable element found on the screen
      dut.take_screenshot(log_path, prefix='no_scrollable_for_video_quality')
      raise AssertionError(
          f'Cannot find "{video_quality}"'
          f' and no scrollable view found to search within.')

  dut.ui(text=video_quality).click()
  time.sleep(ACTIVITY_WAIT_TIME_SECONDS)
  logging.debug(
      'JCA Video Video Quality set to %s successfully.', video_quality)
  screenshot_prefix = (f'jca_stabilization_mode_{video_quality}_set')
  dut.take_screenshot(log_path, prefix=screenshot_prefix)
  dut.ui(text=SETTINGS_CLOSE_TEXT).click()
  dut.ui(res=SETTINGS_BACK_BUTTON_RESOURCE_ID).click()


def default_camera_app_setup(device_id, pkg_name):
  """Setup Camera app by providing required permissions.

  Args:
    device_id: serial id of device.
    pkg_name: pkg name of the app to setup.
  Returns:
    Runtime exception from called function or None.
  """
  logging.debug('Setting up the app with permission.')
  for permission in _PERMISSIONS_LIST:
    cmd = f'pm grant {pkg_name} android.permission.{permission}'
    its_device_utils.run_adb_shell_command(device_id, cmd)
  allow_manage_storage_cmd = (
      f'appops set {pkg_name} MANAGE_EXTERNAL_STORAGE allow'
  )
  its_device_utils.run_adb_shell_command(device_id, allow_manage_storage_cmd)


def _get_current_camera_facing(content_desc, resource_id):
  """Returns the current camera facing based on UI elements."""
  # If separator is present, the last element is the current camera facing.
  if DEFAULT_CAMERA_CONTENT_DESC_SEPARATOR in content_desc:
    current_facing = content_desc.split(
        DEFAULT_CAMERA_CONTENT_DESC_SEPARATOR)[-1].lower()
    if 'rear' in current_facing or 'back' in current_facing:
      return 'rear'
    elif ('front' in current_facing
          or 'selfie' in current_facing):
      return 'front'

  # If separator is not present, the element describes the other camera facing.
  if ('rear' in content_desc.lower() or 'rear' in resource_id.lower()
      or 'back' in content_desc.lower() or 'back' in resource_id.lower()):
    return 'front'
  elif ('front' in content_desc.lower() or 'front' in resource_id.lower()
        or 'selfie' in content_desc.lower() or 'selfie' in resource_id.lower()):
    return 'rear'
  else:
    return None


def switch_default_camera(dut, facing, log_path):
  """Interacts with default camera app UI to switch camera.

  Args:
    dut: An Android controller device object.
    facing: str; constant describing the direction the camera lens faces.
    log_path: str; log path to save screenshots.
  Raises:
    AssertionError: If default camera app does not report that
      camera has been switched.
  """
  flip_camera_pattern = (
      r'(switch to|flip camera|switch camera|camera switch|camera_switch|'
      r'switch to front camera|switch_control_default_button_icon|'
      r'toggle_button|front_back_switcher|switch_camera_button|'
      r'camera_switch_button|switch to rear camera|capture_bar_camera_switch)'
  )
  non_switch_pattern = (r'(flash|panorama|video|photo|portrait|supermode|mode|'
                        r'bg|fast_function_bar|beauty|night|more|exposure|'
                        r'quick_switcher|mode_chip_text|add|hot_area|'
                        r'function_toggle_button)')
  default_ui_dump = dut.ui.dump()
  logging.debug('Default camera UI dump: %s', default_ui_dump)
  root = et.fromstring(default_ui_dump)
  found_nodes = []
  for node in root.iter('node'):
    resource_id = node.get('resource-id')
    content_desc = node.get('content-desc')
    # Ignore resource ids for flash on/off and other modes
    if (re.search(non_switch_pattern, content_desc, re.IGNORECASE) or
        re.search(non_switch_pattern, resource_id, re.IGNORECASE)):
      continue

    # Check if the node matches the pattern for a flip camera button.
    if (re.search(flip_camera_pattern, resource_id, re.IGNORECASE) or
        re.search(flip_camera_pattern, content_desc, re.IGNORECASE)):
      logging.debug('Pattern matches. Found flip camera button.')
      logging.debug('Resource id: %s', resource_id)
      logging.debug('Flip camera content-desc: %s', content_desc)
      found_nodes.append(node)

  flip_camera_node = None
  current_facing = None

  # Iterate through the found nodes to find one that works without raising an exception.
  for node in found_nodes:
    current_facing = _get_current_camera_facing(
        node.get('content-desc', ''),
        node.get('resource-id', '')
    )

    if current_facing is not None:
      # If the call succeeds, we have found our node.
      flip_camera_node = node
      break

    else:
      # Log the error and continue to the next node.
      logging.warning(
          'Could not determine camera facing from node with resource_id="%s" '
          'and content_desc="%s".',
          node.get('resource-id', ''),
          node.get('content-desc', ''),
      )

  # If no valid flip camera button was found, raise an assertion error.
  if flip_camera_node is None:
    raise AssertionError('No valid flip camera resource found that can be used.')

  # If the camera is already in the desired state, log a message and exit.
  if facing == current_facing:
    logging.debug('Camera is already switched to the correct direction (%s).', facing)
  else:
    # Click the flip camera button.
    if flip_camera_node.get('content-desc'):
      dut.ui(desc=flip_camera_node.get('content-desc')).click.wait()
    else:
      dut.ui(res=flip_camera_node.get('resource-id')).click.wait()

  # Use custom screenshot to avoid Mobly's default 10s timeout issue
  timestamp = time.strftime('%Y-%m-%d_%H-%M-%S')
  screenshot_name = f'switched_to_{facing}_default_camera,{dut.serial},{timestamp}.png'
  device_path = f'/storage/emulated/0/{screenshot_name}'
  its_device_utils.run_adb_shell_command(
      dut.serial, f'screencap -p {device_path}')
  dut.adb.pull([device_path, os.path.join(log_path, screenshot_name)])
  dut.adb.shell(f'rm {device_path}')


def pull_img_files(device_id, input_path, output_path):
  """Pulls files from the input_path on the device to output_path.

  Args:
    device_id: serial id of device.
    input_path: File location on device.
    output_path: Location to save the file on the host.
  """
  logging.debug('Pulling files from the device')
  pull_cmd = f'adb -s {device_id} pull {input_path} {output_path}'
  its_device_utils.run(pull_cmd)


def _click_if_exists(dut, button_text, timeout=WAIT_INTERVAL_FIVE_SECONDS):
  """Clicks a UI element if it exists within the given timeout.

  Args:
    dut: An Android controller device object.
    button_text: str; The text of the button to click.
    timeout: datetime.timedelta; How long to wait for the element to appear.
  """
  if dut.ui(text=button_text).wait.exists(timeout=timeout):
    logging.debug('Clicking button: %s', button_text)
    dut.ui(text=button_text).click.wait()


def launch_and_take_capture(dut, pkg_name, camera_facing, log_path,
                            dumpsys_path=DEFAULT_CAMERA_APP_DUMPSYS_PATH,
                            flip_camera=True):
  """Launches the camera app and takes still capture.

  Args:
    dut: An Android controller device object.
    pkg_name: pkg_name of the default camera app to
      be used for captures.
    camera_facing: camera lens facing orientation
    log_path: str; log path to save screenshots.
    dumpsys_path: path of the file on device to store the report
    flip_camera: Boolean; Whether to flip the camera or not.
      Some devices will have only 1 primary camera which is opened
      by default so we need to skip the camera_switch logic.

  Returns:
    img_path_on_dut: Path of the captured image on the device
  """
  device_id = dut.serial
  # start cameraservice watch command to monitor default camera pkg
  watch_dump_path = os.path.join(log_path, DEFAULT_CAMERA_WATCH_DUMP_FILE)
  watch_process = start_cameraservice_watch(device_id, watch_dump_path,
                                            pkg_name)
  try:
    logging.debug('Launching app: %s', pkg_name)
    launch_cmd = f'monkey -p {pkg_name} 1'
    output = its_device_utils.run_adb_shell_command(device_id, launch_cmd)
    if 'No activities found to run' in output.stdout.decode('utf-8', errors='ignore'):
      logging.warning(
          'Failed to launch via monkey for %s (no launcher activity). '
          'Falling back to STILL_IMAGE_CAMERA intent.', pkg_name
      )
      launch_cmd = (
          f'am start -a android.media.action.STILL_IMAGE_CAMERA -p {pkg_name}'
      )
      its_device_utils.run_adb_shell_command(device_id, launch_cmd)

    logging.debug('disable auto rotate')
    its_device_utils.run_adb_shell_command(
        device_id, 'settings put system accelerometer_rotation 0')

    # Click OK/Done button on initial pop up windows
    _click_if_exists(dut, AGREE_BUTTON)
    _click_if_exists(dut, AGREE_AND_CONTINUE_BUTTON)
    _click_if_exists(dut, OK_BUTTON_TXT)

    # Click More button ONLY if it is a pop-up and not the mode scroll item
    more_obj = dut.ui(text=MORE_BUTTON_TXT)
    if more_obj.wait.exists(timeout=WAIT_INTERVAL_FIVE_SECONDS):
      # Exclude the mode scroll text which is not the pop-up we want
      resource_name = more_obj.resource_id
      if 'scroll' not in resource_name:
        logging.debug('Clicking pop-up More button (resource: %s)', resource_name)
        more_obj.click.wait()
      else:
        logging.debug('Skipping scroll menu More button')

    _click_if_exists(dut, DONE_BUTTON_TXT)
    _click_if_exists(dut, CANCEL_BUTTON_TXT)
    _click_if_exists(dut, LOCATION_ON_TXT)
    if flip_camera:
      switch_default_camera(dut, camera_facing, log_path)

    take_dumpsys_report(dut, dumpsys_path)
    time.sleep(ACTIVITY_WAIT_TIME_SECONDS)
    logging.debug('Taking photo')
    its_device_utils.run_adb_shell_command(device_id, TAKE_PHOTO_CMD)

    # pull the dumpsys output
    dut.adb.pull([dumpsys_path, log_path])
    time.sleep(ACTIVITY_WAIT_TIME_SECONDS)
    # stop cameraservice watch immediately after capturing image
    stop_cameraservice_watch(watch_process)
    # handle retrieval of files on device
    current_user = its_device_utils.get_current_user(device_id)
    if current_user != its_device_utils.SYSTEM_USER:
      return its_device_utils.pull_file_from_content_provider(
          device_id,
          content_location='content://media/external/images/media',
          directory_on_host=log_path,
          file_name='jp'  # we don't know the image name, only .jpg or .jpeg
      )
    img_path_on_dut = ''
    photo_storage_path = ''
    for path in CAMERA_FILES_PATHS:
      check_path_cmd = (
          f'ls {path} && echo "Directory exists" || '
          'echo "Directory does not exist"'
      )
      cmd_output = dut.adb.shell(check_path_cmd).decode('utf-8').strip()
      if _DIR_EXISTS_TXT in cmd_output:
        photo_storage_path = path
        break
    find_file_path = (
        f'find {photo_storage_path} ! -empty -a ! -name \'.pending*\''
        ' -a -type f -iname "*.jpg" -o -iname "*.jpeg"'
    )
    find_output = dut.adb.shell(find_file_path).decode('utf-8').strip()
    img_paths = [p.strip() for p in find_output.split('\n') if p.strip()]
    if not img_paths:
      raise AssertionError('Failed to find jpg files!')
    img_paths.sort()
    img_path_on_dut = img_paths[-1].lower()
    logging.debug('Image path on DUT: %s', img_path_on_dut)
    if JPG_FORMAT_STR not in img_path_on_dut:
      raise AssertionError('Failed to find jpg files!')
  finally:
    force_stop_app(dut, pkg_name)
  return img_path_on_dut


def restart_cts_verifier(dut, package_name):
  """Sends ADB commands to restart CtsVerifier app."""
  # Set correct intent flags so that JCA finishes successfully (b/353830655)
  force_stop_app(dut, package_name)
  dut.adb.shell('am start -n com.android.cts.verifier/.CtsVerifierActivity')
  its_device_utils.start_its_test_activity(dut.serial)


def force_stop_app(dut, pkg_name):
  """Force stops an app with given pkg_name.

  Args:
    dut: An Android controller device object.
    pkg_name: pkg_name of the app to be stopped.
  """
  logging.debug('Closing app: %s', pkg_name)
  force_stop_cmd = f'am force-stop {pkg_name}'
  dut.adb.shell(force_stop_cmd)


def default_camera_app_dut_setup(device_id, pkg_name):
  """Setup the device for testing default camera app.

  Args:
    device_id: serial id of device.
    pkg_name: pkg_name of the app.
  Returns:
    Runtime exception from called function or None.
  """
  default_camera_app_setup(device_id, pkg_name)
  for path in CAMERA_FILES_PATHS:
    its_device_utils.run_adb_shell_command(
        device_id, f'{REMOVE_CAMERA_FILES_CMD} {path}/*')


def _ensure_jca_can_take_photo(dut, log_path):
  """Ensures the JCA app is in a state where a photo can be taken.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
  """
  entered_sub_menu = False
  success = False
  dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()  # Open QS

  capture_mode_quick_setting_button = dut.ui(
      res=QUICK_SET_CAPTURE_MODE_RESOURCE_ID)
  if capture_mode_quick_setting_button.wait.exists(UI_OBJECT_WAIT_TIME_SECONDS):
    supports_photo_capture_texts = (
        JCA_CAPTURE_MODE_STANDARD_TEXT,
        JCA_CAPTURE_MODE_IMAGE_ONLY_TEXT,
    )
    if any(capture_mode_quick_setting_button.has(text=mode) for mode in supports_photo_capture_texts):
      logging.debug('Photo capture supported in current capture mode.')
      success = True

    elif capture_mode_quick_setting_button.enabled:
      logging.debug('Attempting to switch to capture mode that supports photo capture...')
      dut.ui(res=QUICK_SET_CAPTURE_MODE_RESOURCE_ID).click()
      entered_sub_menu = True
      # List of capture modes that support photo capture, in order of precedence
      supports_photo_capture_resource_ids = (
          QUICK_SET_FOCUSED_CAPTURE_MODE_STANDARD_RESOURCE_ID,
          QUICK_SET_FOCUSED_CAPTURE_MODE_IMAGE_ONLY_RESOURCE_ID,
      )
      for capture_mode_res in supports_photo_capture_resource_ids:
        capture_mode_button = dut.ui(res=capture_mode_res)
        if capture_mode_button.wait.exists(
            UI_OBJECT_WAIT_TIME_SECONDS
        ) and (capture_mode_button.enabled):
          capture_mode_button.click()
          time.sleep(ACTIVITY_WAIT_TIME_SECONDS)
          success = True
          break  # exit the for loop

  if not success:
    dut.take_screenshot(log_path, prefix='no_supported_photo_capture_mode')
    raise AssertionError('Camera does not support a photo capture mode')

  if entered_sub_menu:
    dut.ui.press.back()


def launch_jca_and_capture(dut, log_path, camera_facing, zoom_ratio=None,
                           video_stabilization=None, jca_aspect_ratio=None,
                           enable_hdr=False, take_preview_snap=False):
  """Launches the jetpack camera app and takes still capture.

  Args:
    dut: An Android controller device object.
    log_path: str; log path to save screenshots.
    camera_facing: camera lens facing orientation
    zoom_ratio: optional; zoom_ratio to be set while taking the JCA capture.
    By default it will be set to 1 if the value is None.
    video_stabilization: optional; video stabilization mode to be set while
    taking the JCA capture. By default, JCA uses AUTO mode.
    jca_aspect_ratio: optional; Aspect ratio used while taking JCA captures
    By default 3:4 is used.
    enable_hdr: True if the HDR should be enabled during JCA capture
    take_preview_snap: bool; True if snapshot is needed, False otherwise

    AUTO in JCA will set the stabilization mode to PREVIEW_STABILIZATION,
    if the lens supports it, and if not, it will set it to OIS. If neither
    preview stabilization or OIS are supported it will be OFF.

  Returns:
    img_path_on_dut: Path of the captured image on the device
    jca_screenshot: Path of the preview snapshot. None if take_preview_snap is False
  """
  device_id = dut.serial
  jca_screenshot = None
  remove_command = f'rm -rf {JCA_STORAGE_PATH}/*'
  its_device_utils.run_adb_shell_command(device_id, remove_command)
  watch_dump_path = os.path.join(log_path, JCA_WATCH_DUMP_FILE)
  watch_process = start_cameraservice_watch(device_id, watch_dump_path,
                                            JETPACK_CAMERA_APP_PACKAGE_NAME)
  try:
    logging.debug('Launching JCA app')
    launch_cmd = (
        'am start -n '
        f'{JETPACK_CAMERA_APP_PACKAGE_NAME}/{JETPACK_CAMERA_APP_PACKAGE_NAME}.MainActivity '
        '--ez "KEY_DEBUG_MODE" true'
    )
    its_device_utils.run_adb_shell_command(device_id, launch_cmd)
    switch_jca_camera(dut, log_path, camera_facing)
    if enable_hdr:
      enable_jca_hdr(dut, log_path)
    aspect_ratio = THREE_TO_FOUR_ASPECT_RATIO_DESC  # default value
    if jca_aspect_ratio is not None:
      aspect_ratio = jca_aspect_ratio
    change_jca_aspect_ratio(dut, log_path,
                            aspect_ratio=aspect_ratio)
    if video_stabilization is not None:
      _set_jca_video_stabilization(dut, log_path, video_stabilization)
    # Set zoom_ratio after setting video stabilization to avoid reset to default
    if zoom_ratio is not None:
      jca_ui_zoom(dut, zoom_ratio, log_path)
    # Ensure JCA is in a state where a photo can be taken
    _ensure_jca_can_take_photo(dut, log_path)

    # Give the camera HAL time to converge 3A (specifically Auto Focus)
    # after dismissing the Quick Settings UI overlay.
    logging.debug('Waiting for AF/AE to converge before capturing...')
    time.sleep(ACTIVITY_WAIT_TIME_SECONDS)

    # Take dumpsys before capturing the image
    take_dumpsys_report(dut, file_path=DEFAULT_JCA_UI_DUMPSYS_PATH)
    if dut.ui(res=CAPTURE_BUTTON_RESOURCE_ID).wait.exists(
        timeout=WAIT_INTERVAL_FIVE_SECONDS
    ):
      if take_preview_snap:
        logging.debug('Taking preview snapshot before taking the capture')
        dut.ui(res=JCA_HIDE_COMPONENTS_RES_ID).click.wait()
        time.sleep(ACTIVITY_WAIT_TIME_SECONDS)
        jca_screenshot = dut.take_screenshot(log_path, prefix='jca_preview_snapshot')
        # Click on the hide components button again to show the capture button
        dut.ui(res=JCA_HIDE_COMPONENTS_RES_ID).click.wait()
      dut.ui(res=CAPTURE_BUTTON_RESOURCE_ID).click.wait()
    time.sleep(ACTIVITY_WAIT_TIME_SECONDS)
    stop_cameraservice_watch(watch_process)
    # pull the dumpsys output
    dut.adb.pull([DEFAULT_JCA_UI_DUMPSYS_PATH, log_path])
    find_output = (
        dut.adb.shell(
            "find {} ! -empty -a ! -name '.pending*' -a -type f".format(
                JCA_STORAGE_PATH
            )
        )
        .decode('utf-8')
        .strip()
    )
    img_paths = [p.strip() for p in find_output.split('\n') if p.strip()]
    if not img_paths:
      raise AssertionError('Failed to find jpg files!')
    img_paths.sort()
    img_path_on_dut = img_paths[-1].lower()
    logging.debug('Image path on DUT: %s', img_path_on_dut)
    if JPG_FORMAT_STR not in img_path_on_dut:
      raise AssertionError('Failed to find jpg files!')
  finally:
    force_stop_app(dut, JETPACK_CAMERA_APP_PACKAGE_NAME)
  # TODO(b/427212603): Flip the preview snapshot
  return img_path_on_dut, jca_screenshot


def enable_jca_hdr(dut, log_path):
  """Enable HDR while capturing image in JCA.

  Args:
    dut: An android controller device object
    log_path: str; log path to save screenshots
  """
  dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
  dut.ui(scrollable=True).scroll.down(
      res=QUICK_SETTINGS_HDR_RESOURCE_ID)
  if not dut.ui(res=QUICK_SETTINGS_HDR_RESOURCE_ID).enabled:
    logging.debug('Device does not support HDR on JCA.')
    dut.take_screenshot(
        log_path, prefix='JCA_HDR_disabled')
    dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
  else:
    dut.ui(res=QUICK_SETTINGS_HDR_RESOURCE_ID).click()
    time.sleep(ACTIVITY_WAIT_TIME_SECONDS)
    call_on_fail = lambda: dut.take_screenshot(log_path, prefix='hdr_not_enabled')
    verify_ui_object_visible(dut.ui(desc='High dynamic range'), call_on_fail=call_on_fail)
    logging.debug('Enabled HDR on JCA')
    dut.take_screenshot(log_path, prefix='enabled_hdr_jca')
    dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()


def jca_hdr_supported(dut, log_path, camera_facing):
  """Checks whether the device supports HDR on JCA or not.

  Args:
    dut: An android controller device object
    log_path: str; log path to save screenshots
    camera_facing: camera lens facing orientation
  Returns:
    supports_hdr: bool, True if the device supports HDR, False otherwise
  """
  device_id = dut.serial
  supports_hdr = False
  try:
    logging.debug('Checking if HDR is supported or not.')
    launch_cmd = (
        'am start -n '
        f'{JETPACK_CAMERA_APP_PACKAGE_NAME}/{JETPACK_CAMERA_APP_PACKAGE_NAME}.MainActivity '
        '--ez "KEY_DEBUG_MODE" true'
    )
    its_device_utils.run_adb_shell_command(device_id, launch_cmd)
    switch_jca_camera(dut, log_path, camera_facing)
    dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
    dut.ui(scrollable=True).scroll.down(
        res=QUICK_SETTINGS_HDR_RESOURCE_ID)
    if not dut.ui(res=QUICK_SETTINGS_HDR_RESOURCE_ID).enabled:
      logging.debug('Device does not support HDR on JCA.')
      dut.take_screenshot(
          log_path, prefix='JCA_HDR_not_supported')
    else:
      logging.debug('Device supports HDR on JCA.')
      dut.take_screenshot(
          log_path, prefix='JCA_HDR_supported')
      supports_hdr = True
    dut.ui(res=QUICK_SETTINGS_RESOURCE_ID).click()
  finally:
    force_stop_app(dut, JETPACK_CAMERA_APP_PACKAGE_NAME)
  return supports_hdr


def take_dumpsys_report(dut, file_path):
  """Takes dumpsys report of camera service and stores the report in the file.

  Args:
    dut: An Android controller device object.
    file_path: Path of the file on device to store the report.
  """
  dut.adb.shell(['dumpsys', 'media.camera', '>', file_path])


def _watch_clear(device_id):
  """Clears cameraservice watch cache.

  Args:
    device_id: serial id of device.
  """
  cmd = f'adb -s {device_id} shell cmd media.camera watch clear'.split(' ')
  subprocess.run(cmd, check=True)
  logging.debug('Cleared watch cache')


def _watch_start(device_id, pkg_name):
  """Starts cameraservice watch command.

  Args:
    device_id: serial id of device.
    pkg_name: pkg_name of the app.
  """
  cmd = [
      'adb',
      '-s',
      device_id,
      'shell',
      'cmd',
      'media.camera',
      'watch',
      'start',
      '-m',
      (
          'android.control.captureIntent,'
          'android.jpeg.quality,'
          'android.control.zoomRatio,'
          'android.scaler.cropRegion,'
          'android.control.zoomMethod,'
          'android.tonemap.mode,'
          'android.shading.mode,'
          'android.sensor.sensitivity,'
          'android.sensor.exposureTime,'
          'android.control.aeMode,'
          'android.control.afMode,'
          'android.control.awbMode,'
          'android.control.aeState,'
          'android.control.afState,'
          'android.control.awbState,'
          'android.control.aeLock,'
          'android.control.awbLock,'
          'android.control.aeAntibandingMode,'
          'android.control.aeTargetFpsRange,'
          'android.control.effectMode,'
          'android.control.mode,'
          'android.control.sceneMode,'
          'android.control.videoStabilizationMode'
      ),
      '-c',
      pkg_name,
  ]
  subprocess.run(cmd, check=True)
  logging.debug('Started watching 3a for %s', pkg_name)


def _watch_live(device_id, file_path):
  """Starts cameraservice watch live command.

  Args:
    device_id: serial id of device.
    file_path: Path of the file to store the report.

  Returns:
    watch_process: subprocess.Popen object for the watch live command.
  """
  cmd = f'adb -s {device_id} shell cmd media.camera watch live'.split(' ')
  f = open(file_path, 'w')
  try:
    logging.debug('Starting watch live')
    watch_process = subprocess.Popen(
        cmd, stdout=f, stdin=subprocess.PIPE
    )
    watch_process.stdout_file = f
  except Exception:
    f.close()
    raise
  logging.debug('watch live output written to the file_path: %s', file_path)
  return watch_process


def start_cameraservice_watch(device_id, file_path, pkg_name):
  """Starts cameraservice watch command.

  Args:
    device_id: serial id of device.
    file_path: Path of the file to store the report.
    pkg_name: pkg_name of the app.

  Returns:
    watch_process: subprocess.Popen object for the watch live command.
  """
  _watch_start(device_id, pkg_name)
  watch_process = _watch_live(device_id, file_path)
  watch_process.its_watch_process_device_id = device_id

  # Wait for the watch live command to start outputting data
  # This ensures that we don't miss initial events when the app starts
  logging.debug('Waiting for watch live to be ready...')
  end_time = time.time() + ACTIVITY_WAIT_TIME_SECONDS
  while time.time() < end_time:
    if os.path.exists(file_path):
      with open(file_path, 'r', errors='ignore') as f:
        content = f.read()
        if 'Press return to exit' in content:
          logging.debug('watch live is ready.')
          time.sleep(2)  # Add buffer to ensure listener is fully hooked up
          return watch_process
    time.sleep(0.5)

  logging.warning('Timed out waiting for watch live to be ready after %ds. '
                  'Initial events might be missed.', ACTIVITY_WAIT_TIME_SECONDS)
  return watch_process


def stop_cameraservice_watch(watch_process):
  """Stops cameraservice watch command.

  Args:
    watch_process: subprocess.Popen object returned by start_cameraservice_watch
  Raises:
    CameraItsError: If watch_process not created by start_cameraservice_watch
  """
  if not hasattr(watch_process, 'its_watch_process_device_id'):
    raise error_util.CameraItsError(
        'watch_process was not created by start_cameraservice_watch'
    )
  device_id = watch_process.its_watch_process_device_id
  watch_process.stdin.write(b'\n')
  watch_process.stdin.flush()
  watch_process.wait()
  logging.debug('Stopping watch live')
  cmd = f'adb -s {device_id} shell cmd media.camera watch stop'.split(' ')
  subprocess.run(cmd, check=True)
  logging.debug('Stopped watching 3a')


def get_jca_zoom_ratios(file_name, request_zoom_ratios):
  """Returns the zoom_ratios used by JCA.

  Args:
    file_name: str; file name storing JCA camera pkg watch
      cameraservice dump output.
    request_zoom_ratios: list of zoom ratios requested by the test.
  Returns:
    zoom_ratios: zoom_ratios used by JCA
  Raises:
    FileNotFoundError: If file_name does not exist
  """
  zoom_ratios = []
  if not os.path.exists(file_name):
    raise FileNotFoundError(f'File not found: {file_name}')
  with open(file_name, 'r') as f:
    lines = f.readlines()

  # Due to b/505193038: RES pattern not sent by TagMonitor.
  check_res = any(_RES_STR_PATTERN in line for line in lines)
  for line in lines:
    if _CONTROL_ZOOM_RATIO_KEY in line:
      if check_res and _RES_STR_PATTERN not in line:
        continue
      zoom_ratio = re.findall(r'\[(.*?)\]', line)
      if len(zoom_ratio) != 1:
        raise ValueError(f'Failed to parse zoom ratio: {line}')
      try:
        zoom_ratios.append(float(zoom_ratio[0]))
      except ValueError as e:
        logging.debug('Failed to parse zoom ratio: %s', line)
        raise e
  logging.debug('zoom_ratios from JCA watch dump: %s', zoom_ratios)
  return match_zoom_ratios(zoom_ratios, request_zoom_ratios)


def match_zoom_ratios(
    result_zoom_ratios, request_zoom_ratios,
    abs_tol=JETPACK_CAMERA_APP_ZOOM_ATOL):
  """Returns zoom ratios that match request zoom ratios within a tolerance."""
  result_index = 0
  aligned_ratios = []
  for request_ratio in request_zoom_ratios:
    found = False
    while result_index < len(result_zoom_ratios):
      current_result_ratio = result_zoom_ratios[result_index]
      # Check if this result matches the request within a tolerance
      if math.isclose(current_result_ratio, request_ratio, abs_tol=abs_tol):
        aligned_ratios.append(current_result_ratio)
        result_index += 1
        found = True
        break
      else:
        logging.debug(
            'Skipping result zoom ratio %s while looking for %s',
            current_result_ratio,
            request_ratio,
        )
        result_index += 1

    if not found:
      raise ValueError(
          f'Could not find a match for request {request_ratio} in results.'
          f' Mismatch too great at result index {result_index}.')

  if len(aligned_ratios) != len(request_zoom_ratios):
    raise ValueError(
        f'Mismatch in number of ratios: {len(aligned_ratios)} vs'
        f' {len(request_zoom_ratios)}')

  return aligned_ratios


def get_default_camera_zoom_ratio(file_name):
  """Returns the zoom_ratio used by default camera capture.

  Args:
    file_name: str; file name storing default camera pkg watch
    cameraservice dump output.
  Returns:
    zoom_ratio: zoom_ratio rounded up to 2 decimal places
  Raises:
    FileNotFoundError: If file_name does not exist
  """
  zoom_ratio_values = []
  if not os.path.exists(file_name):
    raise FileNotFoundError(f'File not found: {file_name}')
  with open(file_name, 'r') as file:
    for line in file:
      if _CONTROL_ZOOM_RATIO_KEY in line:
        if re.search(r'ns:\s+\d+', line):
          continue
        if _RES_STR_PATTERN not in line:
          continue
        logging.debug('zoomRatio line: %s', line)
        values = line.split(':')
        value_str = values[-1]
        match = re.search(r'[\d.]+', value_str)
        if match:
          value = float(match.group())
          rounded_value = round(value, 2)
          logging.debug('zoomRatio found: %s', rounded_value)
          zoom_ratio_values.append(rounded_value)

  if zoom_ratio_values:
    logging.debug('zoom_ratio_values: %s', zoom_ratio_values)
    return zoom_ratio_values[-1]
  return None


def get_default_camera_video_stabilization(file_name):
  """Returns the video stabilization mode used by default camera capture.

  Args:
    file_name: str; file name storing default camera pkg watch
    cameraservice dump output.
  Returns:
    video_stabilization_mode: str; video stabilization mode used by
    default camera app during the capture
  Raises:
    FileNotFoundError: If file_name does not exist
  """
  video_stabilization_modes = []
  if not os.path.exists(file_name):
    raise FileNotFoundError(f'File not found: {file_name}')
  with open(file_name, 'r') as file:
    for line in file:
      if 'videoStabilizationMode' in line:
        if re.search(r'ns:\s+\d+', line):
          continue
        logging.debug('videoStabilizationMode line: %s', line)
        values = line.split(':')
        value_str = values[-1]
        match = re.search(r'[a-zA-Z]+', value_str)
        if match:
          value = str(match.group())
          logging.debug('videoStabilizationMode found: %s', value)
          video_stabilization_modes.append(value)
  if video_stabilization_modes:
    logging.debug('video_stabilization_modes: %s', video_stabilization_modes)
    logging.debug('videoStabilizationMode used for default captures: %s',
                  video_stabilization_modes[-1])
    return video_stabilization_modes[-1].strip()
  return None


def get_default_camera_ois_mode(file_name):
  """Returns the optical stabilization mode used by default camera capture.

  Args:
    file_name: str; file name storing default camera pkg watch
    cameraservice dump output.
  Returns:
    optical_stabilization_mode: str; optical stabilization mode used by
    default camera app during the capture
  Raises:
    FileNotFoundError: If file_name does not exist
  """
  optical_stabilization_modes = []
  if not os.path.exists(file_name):
    raise FileNotFoundError(f'File not found: {file_name}')
  with open(file_name, 'r') as file:
    for line in file:
      if 'opticalStabilizationMode' in line:
        if re.search(r'ns:\s+\d+', line):
          continue
        if _REQ_STR_PATTERN not in line:
          continue
        logging.debug('opticalStabilizationMode line: %s', line)
        values = line.split(':')
        value_str = values[-1]
        match = re.search(r'[a-zA-Z]+', value_str)
        if match:
          value = str(match.group())
          logging.debug('opticalStabilizationMode found: %s', value)
          optical_stabilization_modes.append(value)
  if optical_stabilization_modes:
    logging.debug('optical_stabilization_modes: %s',
                  optical_stabilization_modes)
    logging.debug('opticalStabilizationMode used for default captures: %s',
                  optical_stabilization_modes[-1])
    return optical_stabilization_modes[-1].strip()
  return None


def get_default_camera_zoom_method(file_name):
  """Returns the zoomMethod used by the app.

  Parses the watch dump output file and returns the
  zoomMethod used by the app while taking the capture.
  If the zoomMethod being used is AUTO, then it checks for
  android.scaler.cropRegion. If android.scaler.cropRegion is
  set, then it indicates that the HAL uses cropRegion to determine
  the zoomRatio or else it uses the value in android.control.zoomRatio.

  Args:
    file_name: file path of the watch dump output.
  Returns:
    zoom_method: zoom_method used by the app while taking capture
  Raises:
    FileNotFoundError: If file_name does not exist
  """
  zoom_method_values = []
  zoom_method = ZOOM_RATIO_STR
  if not os.path.exists(file_name):
    raise FileNotFoundError(f'File not found: {file_name}')
  with open(file_name, 'r') as file:
    for line in file:
      if 'zoomMethod' in line:
        if re.search(r'ns:\s+\d+', line):
          continue
        logging.debug('zoomMethod line: %s', line)
        values = line.split(':')
        value_str = values[-1].strip()
        match = ('AUTO' in value_str) or ('ZOOM_RATIO' in value_str)
        if match:
          value = values[-1].strip().replace('[', '').replace(']', '')
          logging.debug('zoomMethod found: %s', value)
          zoom_method_values.append(value)
  if zoom_method_values:
    logging.debug('zoom_method_values: %s',
                  zoom_method_values)
    logging.debug('zoom_method used for default captures: %s',
                  zoom_method_values[-1])
    zoom_method = zoom_method_values[-1].strip()
    if zoom_method == AUTO_STR:
      zoom_ratio = get_default_camera_zoom_ratio(file_name)
      if zoom_ratio != 1.0:
        zoom_method = ZOOM_RATIO_STR
      else:
        zoom_method = CROP_REGION_STR
  logging.debug('zoomMethod for Default camera app: %s', zoom_method)
  return zoom_method


def get_default_camera_crop_region(file_name):
  """Returns the scaler cropRegion values used by the app.

  Parses the watch dump output file and returns the
  cropRegion used by the app while taking the capture.

  Args:
    file_name: file path of the watch dump output.
  Returns:
    crop_region: cropRegion used by the app while taking capture
  Raises:
    FileNotFoundError: If file_name does not exist
  """
  crop_region_values = []
  if not os.path.exists(file_name):
    raise FileNotFoundError(f'File not found: {file_name}')
  with open(file_name, 'r') as file:
    for line in file:
      if 'cropRegion' in line:
        if re.search(r'ns:\s+\d+', line):
          continue
        if _RES_STR_PATTERN not in line:
          continue
        logging.debug('cropRegion line: %s', line)
        values = line.split(':')
        value_str = values[-1].strip()
        match = re.search(r'[\d \d \d \d]+', value_str)
        if match:
          value = str(match.group())
          logging.debug('cropRegion found: %s', value)
          crop_region_values.append(value)
  if crop_region_values:
    logging.debug('crop_region_values: %s',
                  crop_region_values)
    logging.debug('crop_region used for default captures: %s',
                  f'[{crop_region_values[-1].strip()}]')
  formatted_scaler_crop_region = (crop_region_values[-1].
                                  strip().replace(' ', ','))
  scaler_crop_region = ast.literal_eval(formatted_scaler_crop_region)
  logging.debug('scaler_crop_region: %s', scaler_crop_region)
  return scaler_crop_region
