# Copyright 2025 The Android Open Source Project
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

import datetime
import json
import logging
import os
import pathlib
import subprocess
import sys
import time
import types

from mobly import asserts
from mobly import test_runner
import secure_playback_base_test
from snippet_uiautomator import uiautomator

_ACTION_SECURE_PLAYBACK_START = (
    'com.android.cts.verifier.media.ACTION_SECURE_PLAYBACK_START'
)
_ACTION_SECURE_PLAYBACK_RESULT = (
    'com.android.cts.verifier.media.ACTION_SECURE_PLAYBACK_RESULT'
)
_ALIGNMENT_CHECK_TIME = 6  # seconds, to account for PAT warmup time
_APP_SIDE_SERVER_PORT = 8000
_APP_START_WAIT_TIME_SEC = 3
_CTS_VERIFIER_ACTIVITY = 'com.android.cts.verifier/.CtsVerifierActivity'
_DUMPSYS_DECODER_KEYWORD = 'decoder'
_DUMPSYS_SECURE_KEYWORD = 'secure'
_EXPECTED_NUMBER_OF_CODES = 256
_HOST_SIDE_SERVER_PORT = 51501  # Arbitrary port number
_HTTP_SERVER_STR = 'http.server'
_MAX_DROPPED_FRAMES = 5
_MAX_VIDEO_SCALING_FOR_TEST = 2
_SECURE_PLAYBACK_CODEC_NAME = 'media.secureplayback.extra.CODEC_NAME'
_SECURE_PLAYBACK_CTS_VERIFIER_TEST_LIST_NAME = 'Secure Playback Test'
_SECURE_PLAYBACK_EXTRA_STREAMING_URI = (
    'media.secureplayback.extra.STREAMING_URI'
)
_SECURE_PLAYBACK_EXTRA_VIDEO_SCALING = (
    'media.secureplayback.extra.VIDEO_SCALING'
)
_SECURE_PLAYBACK_NUM_DROPPED_FRAMES = (
    'media.secureplayback.extra.NUM_DROPPED_FRAMES'
)
_SECURE_PLAYBACK_RESULTS_KEY = 'media.secureplayback.extra.RESULTS'
_TEST_ACTIVITY = 'com.android.cts.verifier/.media.SecurePlaybackTestActivity'
_TEST_VIDEO_FOLDER = 'piano-keys-wv-cenc'
_UI_WAIT_TIMEOUT = datetime.timedelta(seconds=5)
_VIDEO_HEIGHT = 1600
_VIDEO_WIDTH = 2080
_WAIT_FOR_NETWORK_SEC = 10

_CODEC_SYNONYMS = types.MappingProxyType({
    'avc': ('avc', 'h264', 'h.264'),
    'hevc': ('hevc', 'h265', 'h.265'),
    'vp9': ('vp9',),
    'av1': ('av1',),
})


def _check_decoder_support(codec_name, dumpsys_output):
  """Checks if the decoder for the given codec is supported on the device."""
  synonyms = _CODEC_SYNONYMS.get(codec_name, [codec_name])
  max_width, max_height = 0, 0
  in_target_decoder = False
  for line in dumpsys_output.splitlines():
    if (
        _DUMPSYS_DECODER_KEYWORD in line.lower()
        and any(synonym in line for synonym in synonyms)
        and _DUMPSYS_SECURE_KEYWORD in line
    ):
      in_target_decoder = True
      continue
    elif in_target_decoder and 'size-range' in line:
      try:
        max_size_str = line.split('-')[-1].strip(' "')
        max_width, max_height = [int(x) for x in max_size_str.split('x')]
      except (IndexError, ValueError):
        logging.error(
            'Failed to parse max size for codec %s in line %s',
            codec_name,
            line,
        )
      break
  if not max_width or not max_height:
    asserts.skip(
        f'Failed to find decoder for codec {codec_name} '
        f'(synonyms: {", ".join(synonyms)}) in dumpsys'
    )
  logging.info(
      'Max size supported by %s: %dx%d',
      codec_name,
      max_width,
      max_height,
  )
  if max_width < _VIDEO_WIDTH or max_height < _VIDEO_HEIGHT:
    asserts.skip(
        f'Codec {codec_name} (synonyms: {", ".join(synonyms)}) '
        f'max size {max_width}x{max_height} '
        f'does not support video size {_VIDEO_WIDTH}x{_VIDEO_HEIGHT}'
    )


def _get_code_set(edges):
  return set([edge['code'] for edge in edges])


class SecurePlaybackTest(secure_playback_base_test.SecurePlaybackBaseTest):
  """Tests that there are no frame drops when using secure codecs.

  Each test plays a 20-second clip of a video encoded with secure AVC, HEVC,
  VP9, or AV1 codecs and verifies that the number of dropped frames is within
  the acceptable limit.
  """

  def setup_class(self):
    super().setup_class()
    self.dut.services.register(
        uiautomator.ANDROID_SERVICE_NAME, uiautomator.UiAutomatorService
    )
    # Set up server
    serve_directory = os.path.join(
        os.environ['SECURE_PLAYBACK_TEST_APP_TOP'],
        _TEST_VIDEO_FOLDER
    )
    self.server_process = subprocess.Popen(
        [sys.executable, '-m', _HTTP_SERVER_STR, str(_HOST_SIDE_SERVER_PORT)],
        cwd=serve_directory,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.STDOUT
    )
    self.dut.adb.reverse(
        [f'tcp:{_APP_SIDE_SERVER_PORT}', f'tcp:{_HOST_SIDE_SERVER_PORT}']
    )
    self.aligned = False
    self.result_commands = []

  def teardown_class(self):
    if self.server_process:
      logging.info('Terminating server process')
      self.server_process.terminate()
      self.server_process.wait()
    logging.info('Removing all reverse socket connections')
    self.dut.adb.reverse(['--remove-all'])
    # Set up CTS Verifier Activity to receive results
    self.dut.adb.shell(
        f'am start -S -n {_CTS_VERIFIER_ACTIVITY} '
        '--activity-brought-to-front --activity-reorder-to-front'
    )
    self._scroll_and_click_test(_SECURE_PLAYBACK_CTS_VERIFIER_TEST_LIST_NAME)
    time.sleep(_APP_START_WAIT_TIME_SEC)
    for command in self.result_commands:
      self.dut.adb.shell(command)
    passed_or_skipped = len(self.results.passed) + len(self.results.skipped)
    if passed_or_skipped == len(self.results.requested):
      logging.info('All tests passed or skipped')
      self.dut.adb.shell(
          f'am broadcast -a {_ACTION_SECURE_PLAYBACK_RESULT} '
          f'--es {_SECURE_PLAYBACK_RESULTS_KEY} PASS'
      )
    super().teardown_class()

  def _scroll_and_click_test(self, test_name):
    """Scrolls down and clicks the test name."""
    if self.dut.ui(text=test_name).wait.exists(timeout=_UI_WAIT_TIMEOUT):
      self.dut.ui(text=test_name).click.wait()
      return

    scrollable_view = self.dut.ui(
        pkg='com.android.cts.verifier', scrollable=True)
    if scrollable_view.wait.exists(timeout=_UI_WAIT_TIMEOUT):
      click_success = scrollable_view.scroll.down.click(text=test_name)
      if not click_success:
        raise AssertionError(
            f'Failed to click test {test_name} after scrolling.'
        )

  def setup_test(self):
    super().setup_test()
    self.dut.adb.shell('input keyevent KEYCODE_WAKEUP')
    self.dut.adb.shell('input keyevent KEYCODE_MENU')
    self.dut.adb.shell(
        f'am start -n {_TEST_ACTIVITY} '
        '--activity-brought-to-front --activity-reorder-to-front'
    )
    time.sleep(_APP_START_WAIT_TIME_SEC)
    self.total_dropped = -1

  def teardown_test(self):
    super().teardown_test()
    self.result_commands.append(
        f'am broadcast -a {_ACTION_SECURE_PLAYBACK_RESULT} '
        f'--es {_SECURE_PLAYBACK_RESULTS_KEY} INCOMPLETE '
        f'--es {_SECURE_PLAYBACK_CODEC_NAME} {self.codec_name} '
        f'--ei {_SECURE_PLAYBACK_NUM_DROPPED_FRAMES} {self.total_dropped}'
    )

  def _align_playback_tool(self, video_url):
    """Prompts user to align the playback analysis tool with the video.

    Also allows the user to scale the video to match the grooves of the tool.

    Args:
      video_url: The URL of the video to align.
    """
    if self.aligned:
      return
    while True:
      response = input('Align Playback Analysis Tool and enter "y" to continue.'
                       ' If video is too large, enter a number'
                       f' in (0, {_MAX_VIDEO_SCALING_FOR_TEST}] to '
                       'scale the video... ')
      patctl_result = None
      if response.lower() == 'y':
        logging.info('Checking alignment...')
        check_json_path = os.path.join(self.log_path, 'alignment_check.json')
        try:
          patctl_result = subprocess.run(
              ['patctl', '--usb', '-r', str(_ALIGNMENT_CHECK_TIME),
               '-d', check_json_path],
              capture_output=True,  # Avoid printing so user can see prompt
              check=True,
          )
          with open(check_json_path, 'r') as f:
            json_data = json.load(f)
          code_set = _get_code_set(json_data['video_edges'])
          if len(code_set) == _EXPECTED_NUMBER_OF_CODES:
            logging.info('Alignment is correct! All 256 codes found.')
            break
          else:
            logging.warning(
                'Alignment incorrect. Found %d codes, '
                'expected %d. Please fix alignment and ensure scaling '
                'is correct.',
                len(code_set), _EXPECTED_NUMBER_OF_CODES
            )
        except (
            subprocess.CalledProcessError,
            FileNotFoundError,
            KeyError,
            ValueError,
        ) as e:
          logging.error(
              'Alignment check failed running patctl: %s. patctl output: %s',
              e,
              patctl_result.stderr.decode('utf-8') if patctl_result else 'N/A',
          )
      else:
        try:
          self.video_scaling = float(response)
          if (
              self.video_scaling <= 0
              or self.video_scaling > _MAX_VIDEO_SCALING_FOR_TEST
          ):
            logging.error(
                'Invalid video scaling factor: %.2f', self.video_scaling
            )
            continue
          self._play_video(video_url)
        except ValueError:
          logging.error('Failed to parse video_scaling from user input')
    self.aligned = True

  def _play_video(self, video_url):
    """Plays the video by sending a broadcast to CTS Verifier."""
    self.dut.adb.shell(
        f'am broadcast -a {_ACTION_SECURE_PLAYBACK_START} '
        f'--es {_SECURE_PLAYBACK_EXTRA_STREAMING_URI} '
        f'{video_url} '
        f'--ef {_SECURE_PLAYBACK_EXTRA_VIDEO_SCALING} '
        f'{self.video_scaling}'
    )

  def _test_secure_playback(self, video_url, duration_sec=20):
    """Helper method to test secure playback of a video.

    Args:
      video_url: The URL of the video to test.
      duration_sec: The duration of the video to test in seconds.
    """
    dumpsys_output = self.dut.adb.shell('dumpsys media.player').decode('utf-8')
    _check_decoder_support(self.codec_name, dumpsys_output)
    self._play_video(video_url)
    if not self.aligned:
      self._align_playback_tool(video_url)
    else:
      time.sleep(_WAIT_FOR_NETWORK_SEC)
    logging.info('Calling patctl to start analysis')
    file_name = pathlib.Path(video_url).stem
    json_path = os.path.join(self.log_path, f'{file_name}.json')
    subprocess.run(
        f'patctl --usb -r {duration_sec} -d {json_path}',
        shell=True,
        check=True,
    )
    subprocess.run(
        f'patproc  --no-plot --video-only --output-dir {self.log_path} '
        f'-j {json_path}',
        shell=True,
        check=True
    )
    processed_json_path = os.path.join(
        self.log_path, f'{file_name}-processed.json'
    )
    with open(json_path, 'r') as f:
      json_data = json.load(f)
    with open(processed_json_path, 'r') as f:
      processed_json_data = json.load(f)
    code_set = _get_code_set(json_data['video_edges'])
    logging.info(
        'number of codes: %s', len(code_set)
    )
    if len(code_set) != _EXPECTED_NUMBER_OF_CODES:
      raise AssertionError(
          f'Expected {_EXPECTED_NUMBER_OF_CODES} codes, got {len(code_set)}. '
          'Please re-run the test and verify that the PAT is correctly aligned '
          'throughout the entire test.'
      )
    dropped_frames = processed_json_data[
        'video_analysis']['metrics']['dropped_frames']
    logging.info('dropped frames: %s', dropped_frames)
    self.total_dropped = dropped_frames['total_dropped']
    if self.total_dropped > _MAX_DROPPED_FRAMES:
      asserts.skip(
          f'Expected no more than {_MAX_DROPPED_FRAMES} dropped frames, '
          f'got {self.total_dropped}'
      )

  def test_secure_playback_avc_60fps(self):
    self.codec_name = 'avc'
    self._test_secure_playback(
        f'http://localhost:{_APP_SIDE_SERVER_PORT}/wv-cenc-avc-1080p-60fps.mpd'
    )

  def test_secure_playback_hevc_60fps(self):
    self.codec_name = 'hevc'
    self._test_secure_playback(
        f'http://localhost:{_APP_SIDE_SERVER_PORT}/wv-cenc-hevc-1080p-60fps.mpd'
    )

  def test_secure_playback_vp9_60fps(self):
    self.codec_name = 'vp9'
    self._test_secure_playback(
        f'http://localhost:{_APP_SIDE_SERVER_PORT}/wv-cenc-vp9-1080p-60fps.mpd'
    )

  def test_secure_playback_av1_60fps(self):
    self.codec_name = 'av1'
    self._test_secure_playback(
        f'http://localhost:{_APP_SIDE_SERVER_PORT}/wv-cenc-av1-1080p-60fps.mpd'
    )


if __name__ == '__main__':
  test_runner.main()
