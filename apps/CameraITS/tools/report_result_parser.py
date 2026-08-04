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

"""Library to parse Camera ITS test results from Mobly outputs and logs."""

import base64
import collections
import logging
import os
import re

import yaml


def read_file_content(path, max_lines=5000):
  if not os.path.exists(path):
    return ''
  try:
    with open(path, 'r', encoding='utf-8', errors='ignore') as f:
      lines = collections.deque(f, maxlen=max_lines)
    if len(lines) == max_lines:
      return (
          f'... [Truncated. Showing last {max_lines} lines of {os.path.basename(path)}] ...\n'
          + ''.join(lines)
      )
    return ''.join(lines)
  except Exception as e:  # pylint: disable=broad-exception-caught
    return f'Error reading log file: {e}'


def get_image_base64_data_url(image_path):
  """Reads an image file and returns its Base64 Data URL.

  Args:
    image_path: The absolute path to the image file.

  Returns:
    The Base64 Data URL string, or empty string if failed.
  """
  if not os.path.exists(image_path):
    return ''
  try:
    mime_type = 'image/png'
    if image_path.lower().endswith('.jpg') or image_path.lower().endswith(
        '.jpeg'
    ):
      mime_type = 'image/jpeg'
    with open(image_path, 'rb') as f:
      binary_data = f.read()
      base64_data = base64.b64encode(binary_data).decode('utf-8')
      return f'data:{mime_type};base64,{base64_data}'
  except Exception as e:  # pylint: disable=broad-exception-caught
    logging.warning('Failed to encode image to base64 %s: %s', image_path, e)
    return ''


def parse_summary_yaml(yaml_path):
  """Parses a Mobly test_summary.yaml file and extracts documents.

  Args:
    yaml_path: The path to the test_summary.yaml file.

  Returns:
    A dictionary containing the parsed test record, controllers, and summary.
  """
  if not os.path.exists(yaml_path):
    return None

  test_record = {}
  controller_info = []
  summary_record = {}

  try:
    with open(yaml_path, 'r', encoding='utf-8') as f:
      documents = list(yaml.safe_load_all(f))

    for doc in documents:
      if not doc:
        continue
      doc_type = doc.get('Type')
      if doc_type == 'Record':
        test_record = {
            'class_name': doc.get('Test Class'),
            'test_name': doc.get('Test Name'),
            'result': doc.get('Result'),
            'details': doc.get('Details'),
            'stacktrace': doc.get('Stacktrace'),
            'begin_time': doc.get('Begin Time'),
            'end_time': doc.get('End Time'),
            'duration': (
                (doc.get('End Time', 0) - doc.get('Begin Time', 0)) / 1000.0
                if doc.get('End Time') and doc.get('Begin Time')
                else 0
            ),
        }
      elif doc_type == 'ControllerInfo':
        controller_info.append(doc)
      elif doc_type == 'Summary':
        summary_record = doc
  except Exception as e:  # pylint: disable=broad-exception-caught
    logging.warning('Error parsing YAML %s: %s', yaml_path, e)

  return {
      'record': test_record,
      'controllers': controller_info,
      'summary': summary_record,
  }

def _parse_yuv_jpeg_sameness(lines):
  """Parses logs for YuvJpegCaptureSamenessTest."""
  metrics = []
  current_use_case = ''
  lab_values = []

  use_case_regex = re.compile(r'Use Case:\s*(\w+)', re.IGNORECASE)
  lab_regex = re.compile(
      r'L,\s*A,\s*B\s+values:\s*([\d\.-]+)\s+([\d\.-]+)\s+([\d\.-]+)',
      re.IGNORECASE,
  )
  diff_regex = re.compile(
      r'(ERROR|Marginal pass).*?diff for (?:single )?(.*?) (?:use'
      r' case|usecase).*?YUV:\s*([\d\.]+).*?ATOL:\s*([\d\.]+)',
      re.IGNORECASE,
  )
  marginal_regex = re.compile(
      r'Marginal pass for use case (.*?),\s*(?:E76|RMS)'
      r' diff:\s*([\d\.]+),\s*ATOL:\s*([\d\.]+)',
      re.IGNORECASE,
  )

  for line in lines:
    use_case_match = use_case_regex.search(line)
    if use_case_match:
      current_use_case = use_case_match.group(1)
      lab_values = []

    lab_match = lab_regex.search(line)
    if lab_match:
      lab_values.append([
          float(lab_match.group(1)),
          float(lab_match.group(2)),
          float(lab_match.group(3)),
      ])

    diff_match = diff_regex.search(line)
    if diff_match:
      is_error = diff_match.group(1).upper() == 'ERROR'
      use_case = diff_match.group(2)
      diff_val = diff_match.group(3)
      atol = diff_match.group(4)

      metric = {
          'type': 'diff',
          'use_case': use_case,
          'status': 'FAIL' if is_error else 'MARGINAL',
          'diff': diff_val,
          'atol': atol,
          'details': None,
      }

      if use_case == current_use_case and len(lab_values) >= 2:
        baseline = lab_values[0]
        val = lab_values[1]
        delta_l = val[0] - baseline[0]
        metric['details'] = {
            'baseline': baseline,
            'usecase_lab': val,
            'delta_l': delta_l,
        }
      metrics.append(metric)
    else:
      marg_match = marginal_regex.search(line)
      if marg_match:
        use_case = marg_match.group(1)
        diff_val = marg_match.group(2)
        atol = marg_match.group(3)

        metric = {
            'type': 'diff',
            'use_case': use_case,
            'status': 'MARGINAL PASS',
            'diff': diff_val,
            'atol': atol,
            'details': None,
        }

        if use_case == current_use_case and len(lab_values) >= 2:
          baseline = lab_values[0]
          val = lab_values[1]
          delta_l = val[0] - baseline[0]
          metric['details'] = {
              'baseline': baseline,
              'usecase_lab': val,
              'delta_l': delta_l,
          }
        metrics.append(metric)

  return metrics


def _parse_feature_combination(lines):
  """Parses logs for FeatureCombinationTest."""
  metrics = []
  vr_regex = re.compile(r'Verification result:\s*{(.*)}', re.IGNORECASE)
  for line in lines:
    vr_match = vr_regex.search(line)
    if vr_match:
      content = vr_match.group(1)
      passed_match = re.search(r"'passed':\s*(True|False)", content)
      is_passed = passed_match.group(1) == 'True' if passed_match else True

      if not is_passed:
        name_match = re.search(r"'name':\s*'(.*?)'", content)
        failure_msg_match = re.search(r"'failure_msg':\s*'(.*?)'", content)

        combo_name = (
            name_match.group(1)
            if name_match
            else 'Unknown Stream Combination'
        )
        failure_msg = (
            failure_msg_match.group(1) if failure_msg_match else ''
        )
        sub_failures = [
            s.strip() for s in failure_msg.split(';') if s.strip()
        ]

        metrics.append({
            'type': 'feature_combination',
            'combination': combo_name,
            'status': 'FAIL',
            'failures': sub_failures,
        })
  return metrics


def _parse_solid_color_test_pattern(lines):
  """Parses logs for SolidColorTestPattern."""
  metrics = []
  rgb_regex = re.compile(
      r'(Image not expected value for color|Primary color) (\w+)(?: not'
      r' bright enough)?\.RGB'
      r' means:\s*\[np\.float64\(([\d\.]+)\),\s*np\.float64\(([\d\.]+)\),\s*np\.float64\(([\d\.]+)\)\],\s*expected:\s*\(([\d\s,]+)\)',
      re.IGNORECASE,
  )
  var_regex = re.compile(
      r'Image (?:primary )?color has too much variance for (\w+)\. RGB'
      r' variances:\s*\[np\.float64\(([\d\.]+)\),\s*np\.float64\(([\d\.]+)\),\s*np\.float64\(([\d\.]+)\)\]',
      re.IGNORECASE,
  )

  for line in lines:
    rgb_match = rgb_regex.search(line)
    if rgb_match:
      color_name = rgb_match.group(2)
      r = float(rgb_match.group(3))
      g = float(rgb_match.group(4))
      b = float(rgb_match.group(5))
      expected = rgb_match.group(6)

      metrics.append({
          'type': 'solid_color_rgb',
          'color': color_name,
          'status': 'FAIL',
          'actual': [r, g, b],
          'expected': expected,
      })

    var_match = var_regex.search(line)
    if var_match:
      color_name = var_match.group(1)
      vr = float(var_match.group(2))
      vg = float(var_match.group(3))
      vb = float(var_match.group(4))

      metrics.append({
          'type': 'solid_color_variance',
          'color': color_name,
          'status': 'FAIL',
          'variance': [vr, vg, vb],
      })
  return metrics


def _parse_camera_switch(lines):
  """Parses logs for MultiCameraSwitchTeleTest and MultiCameraSwitchTest."""
  metrics = []
  crossover_info = ''
  crossover_regex = re.compile(
      r'Active physical id (\d+) changed to (\d+) at frame (\d+) and zoom'
      r' ratio ([\d\.]+)',
      re.IGNORECASE,
  )
  state_regex = re.compile(
      r'AE, AWB, AF state:\s*(\d+),\s*(\d+),\s*(\d+)', re.IGNORECASE
  )

  for line in lines:
    crossover_match = crossover_regex.search(line)
    if crossover_match:
      crossover_info = (
          f'Switch Physical ID {crossover_match.group(1)} ->'
          f' {crossover_match.group(2)} (Frame: {crossover_match.group(3)},'
          f' Zoom: {float(crossover_match.group(4)):.2f}x)'
      )

    state_match = state_regex.search(line)
    if state_match:
      ae = int(state_match.group(1))
      awb = int(state_match.group(2))
      af = int(state_match.group(3))

      af_names = {
          0: 'INACTIVE',
          1: 'PASSIVE_SCAN',
          2: 'PASSIVE_FOCUSED',
          3: 'ACTIVE_SCAN',
          4: 'FOCUSED_LOCKED',
          5: 'NOT_FOCUSED_LOCKED',
          6: 'PASSIVE_UNFOCUSED',
      }
      ae_names = {
          0: 'INACTIVE',
          1: 'SEARCHING',
          2: 'CONVERGED',
          3: 'LOCKED',
          4: 'FLASH_REQUIRED',
          5: 'PRECAPTURE',
      }
      awb_names = {
          0: 'INACTIVE',
          1: 'SEARCHING',
          2: 'CONVERGED',
          3: 'LOCKED',
      }

      is_passed = (ae in (2, 3)) and (awb in (2, 3)) and (af in (2, 4))

      metrics.append({
          'type': 'camera_switch_3a',
          'event': crossover_info,
          'status': 'PASS' if is_passed else 'FAIL',
          'ae': ae_names.get(ae, f'UNKNOWN ({ae})'),
          'awb': awb_names.get(awb, f'UNKNOWN ({awb})'),
          'af': af_names.get(af, f'UNKNOWN ({af})'),
      })
  return metrics


def _parse_night_extension(lines):
  """Parses logs for NightExtensionTest."""
  metrics = []
  avg_lum = ''
  avg_diff = ''
  lum_regex = re.compile(
      r'average luminance of the \d+ boxes:\s*([\d\.]+)', re.IGNORECASE
  )
  diff_regex = re.compile(
      r'average difference in luminance of \d+ successive'
      r' boxes:\s*([\d\.]+)',
      re.IGNORECASE,
  )

  for line in lines:
    lum_match = lum_regex.search(line)
    if lum_match:
      avg_lum = float(lum_match.group(1))
    diff_match = diff_regex.search(line)
    if diff_match:
      avg_diff = float(diff_match.group(1))

  if avg_lum or avg_diff:
    lum_passed = avg_lum >= 80.0 if avg_lum else False
    metrics.append({
        'type': 'night_extension_luminance',
        'status': 'PASS' if lum_passed else 'FAIL',
        'mean_luminance': avg_lum,
        'successive_diff': avg_diff,
    })
  return metrics


def _parse_preview_min_frame_rate(lines):
  """Parses logs for PreviewMinFrameRateTest."""
  metrics = []
  test_size = ''
  avg_fps = ''
  size_regex = re.compile(
      r'Testing preview recording FPS for size:\s*(\d+x\d+)', re.IGNORECASE
  )
  fps_regex = re.compile(r'Average FPS:\s*([\d\.]+)', re.IGNORECASE)

  for line in lines:
    size_match = size_regex.search(line)
    if size_match:
      test_size = size_match.group(1)
    fps_match = fps_regex.search(line)
    if fps_match:
      avg_fps = float(fps_match.group(1))

  if avg_fps:
    fps_passed = 14.0 <= avg_fps <= 16.0
    metrics.append({
        'type': 'preview_fps',
        'status': 'PASS' if fps_passed else 'FAIL',
        'size': test_size,
        'fps': avg_fps,
    })
  return metrics


_METRIC_PARSERS = {
    'YuvJpegCaptureSamenessTest': _parse_yuv_jpeg_sameness,
    'FeatureCombinationTest': _parse_feature_combination,
    'SolidColorTestPattern': _parse_solid_color_test_pattern,
    'MultiCameraSwitchTeleTest': _parse_camera_switch,
    'MultiCameraSwitchTest': _parse_camera_switch,
    'NightExtensionTest': _parse_night_extension,
    'PreviewMinFrameRateTest': _parse_preview_min_frame_rate,
}


def extract_metrics(class_name, log_path):
  """Extracts performance metrics from log files for specific test classes.

  Args:
    class_name: The name of the test class.
    log_path: The path to the test log file.

  Returns:
    A list of dictionaries containing extracted metrics.
  """
  if not os.path.exists(log_path):
    return []

  parser_func = _METRIC_PARSERS.get(class_name)
  if not parser_func:
    return []

  try:
    with open(log_path, 'r', encoding='utf-8', errors='ignore') as f:
      return parser_func(f)
  except Exception as e:  # pylint: disable=broad-exception-caught
    logging.warning('Error extracting metrics from log %s: %s', log_path, e)
    return []


def parse_test_run_dir(run_path, base_dir):
  """Parses a single test run directory and collects execution metadata and logs.

  Args:
    run_path: The directory of a specific testbed run.
    base_dir: The base directory of the report to calculate relative paths.

  Returns:
    A dictionary containing the parsed test details, metrics, and log text.
  """
  yaml_path = os.path.join(run_path, 'test_summary.yaml')
  if not os.path.exists(yaml_path):
    return None

  parsed_yaml = parse_summary_yaml(yaml_path)
  if not parsed_yaml or not parsed_yaml['record']:
    return None

  record = parsed_yaml['record']
  class_name = record['class_name']
  result = record['result']

  # Gather images
  images = []
  class_sub_dir = os.path.join(run_path, class_name)
  if os.path.exists(class_sub_dir) and os.path.isdir(class_sub_dir):
    for file_item in os.listdir(class_sub_dir):
      file_path = os.path.join(class_sub_dir, file_item)
      if os.path.isfile(file_path) and file_item.lower().endswith(
          ('.png', '.jpg', '.jpeg')
      ):
        images.append({
            'filename': file_item,
            'relative_path': os.path.relpath(file_path, base_dir),
            'base64_data': get_image_base64_data_url(file_path),
        })

  # Gather logcats
  logcats = []
  if os.path.exists(class_sub_dir) and os.path.isdir(class_sub_dir):
    for sub_item in os.listdir(class_sub_dir):
      sub_path = os.path.join(class_sub_dir, sub_item)
      if os.path.isdir(sub_path) and sub_item.startswith('AndroidDevice'):
        for device_file in os.listdir(sub_path):
          device_file_path = os.path.join(sub_path, device_file)
          if os.path.isfile(device_file_path) and device_file.startswith(
              'logcat'
          ):
            logcats.append({
                'device_serial': sub_item.replace('AndroidDevice', ''),
                'filename': device_file,
                'relative_path': os.path.relpath(device_file_path, base_dir),
                'content': read_file_content(device_file_path),
            })

  # Extract logs
  log_debug = os.path.join(run_path, 'test_log.DEBUG')
  log_info = os.path.join(run_path, 'test_log.INFO')

  debug_log_content = read_file_content(log_debug)
  info_log_content = read_file_content(log_info)

  # Extract failure metrics
  metrics = extract_metrics(class_name, log_debug)

  # Get device model/fingerprint
  device_fingerprint = ''
  device_product = ''
  device_build_id = ''
  if parsed_yaml['controllers']:
    ctrl_info = parsed_yaml['controllers'][0].get('Controller Info', [])
    dut_info = None
    for dev in ctrl_info:
      if dev.get('build_info', {}).get('build_characteristics') != 'tablet':
        dut_info = dev
        break
    if not dut_info and ctrl_info:
      dut_info = ctrl_info[0]
    if dut_info:
      build_info = dut_info.get('build_info', {})
      device_fingerprint = build_info.get('build_fingerprint', '')
      device_product = build_info.get('build_product', '')
      device_build_id = build_info.get('build_id', '')

  return {
      'class_name': class_name,
      'test_name': record['test_name'],
      'result': result,
      'duration': record['duration'],
      'details': record['details'],
      'stacktrace': record['stacktrace'],
      'device_fingerprint': device_fingerprint,
      'device_product': device_product,
      'device_build_id': device_build_id,
      'metrics': metrics,
      'relative_log_path': (
          os.path.relpath(log_debug, base_dir)
          if os.path.exists(log_debug)
          else None
      ),
      'relative_info_log_path': (
          os.path.relpath(log_info, base_dir)
          if os.path.exists(log_info)
          else None
      ),
      'debug_log': debug_log_content,
      'info_log': info_log_content,
      'images': images,
      'logcats': logcats,
  }


def build_report_data(base_dir):
  """Scans the base_dir and collects all camera/scene/test execution results."""
  base_dir = os.path.normpath(base_dir)
  camera_dirs = []
  if os.path.basename(base_dir).startswith('cam_id_'):
    camera_dirs = [base_dir]
  else:
    for item in os.listdir(base_dir):
      path = os.path.join(base_dir, item)
      if os.path.isdir(path) and item.startswith('cam_id_'):
        camera_dirs.append(path)

  cameras_data = {}

  for cam_dir in camera_dirs:
    cam_id = os.path.basename(cam_dir)
    cameras_data[cam_id] = {'scenes': {}}

    # Scan scenes
    for scene_item in os.listdir(cam_dir):
      scene_path = os.path.join(cam_dir, scene_item)
      if not os.path.isdir(scene_path):
        continue
      if not (scene_item.startswith('scene') or scene_item == 'sensor_fusion'):
        continue

      scene_status = 'NOT_EXECUTED'
      scene_tests = []

      # Scan testbed runs
      testbed_root = os.path.join(scene_path, 'TEST_BED_TABLET_SCENES')
      scene_run = False

      if os.path.exists(testbed_root) and os.path.isdir(testbed_root):
        for run_item in os.listdir(testbed_root):
          run_path = os.path.join(testbed_root, run_item)
          if not os.path.isdir(run_path) or run_item == 'latest':
            continue

          test_result = parse_test_run_dir(run_path, base_dir)
          if not test_result:
            continue

          scene_run = True
          scene_tests.append(test_result)

      if scene_run:
        if any(t['result'] in ('FAIL', 'ERROR') for t in scene_tests):
          scene_status = 'FAIL'
        elif all(t['result'] == 'SKIP' for t in scene_tests):
          scene_status = 'SKIP'
        else:
          scene_status = 'PASS'
      cameras_data[cam_id]['scenes'][scene_item] = {
          'status': scene_status,
          'tests': scene_tests,
      }

  return cameras_data

