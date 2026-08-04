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
"""Tool to generate interactive HTML reports for Camera ITS test results.

This script coordinates the parsing of Mobly test outputs and the generation of
structured, self-contained HTML reports. It is used to visualize test results,
including passing/failing scenes, captured images, metrics, and logcat logs.

Architecture:
  - Parsing: Relies on `report_result_parser` to scan Mobly output directories,
    read `test_summary.yaml`, extract metrics, and embed media as Base64/text.
  - HTML Generation: Relies on `report_html_generator` to render the parsed
    data using Jinja2 templates (located in the `templates/` directory).

Modes of Operation:
  1. Full Suite Report: Generates a consolidated report for an entire test
     execution directory containing one or more cameras (e.g., CameraITS_...).
     Can be invoked via `generate_report()` or directly via CLI.
  2. Single Run Report: Generates a report for a specific test run directory
     (e.g., a single scene/test). Triggered programmatically via
     `generate_report_for_single_run()`.

Integration:
  - Single run reports are automatically generated at the end of each test class
    execution via integration in `its_base_test.py`.
  - Full suite reports are generated at the end of a full ITS run via
    integration in `run_all_tests.py`.
"""

import logging
import os
import sys

import report_html_generator
import report_result_parser


def generate_report(base_dir, output_path=None):
  """Generates an HTML report scanning all results in base_dir.

  This function scans the given base directory for camera subdirectories
  (e.g., 'cam_id_*') and their scenes, parses the test results, and generates
  a consolidated HTML report.

  Args:
    base_dir: The base directory containing test results (e.g., the main
      Mobly output logs directory or the top-level run directory).
    output_path: Optional path to write the output HTML file. If not
      provided, it defaults to `CameraITS_<folder_name>_report.html` in
      the `base_dir`.

  Returns:
    The path to the generated HTML report file.
  """
  if output_path is None:
    folder_name = os.path.basename(os.path.normpath(base_dir))
    if folder_name.startswith('CameraITS'):
      report_name = f'{folder_name}_report.html'
    else:
      report_name = f'CameraITS_{folder_name}_report.html'
    output_path = os.path.join(base_dir, report_name)

  cameras_data = report_result_parser.build_report_data(base_dir)
  report_html_generator.write_html_report(cameras_data, output_path)
  return output_path


def generate_report_for_single_run(
    run_dir, camera_id, scene_name, device_info=None, output_path=None
):
  """Generates an HTML report for a single test run directory.

  This function is typically called from `its_base_test.py` to generate a
  report immediately after a single test class completes. It constructs
  the structured data for a single scene and camera, and renders the HTML report.

  Args:
    run_dir: The directory containing the single test execution output (the
      final output path of the test run).
    camera_id: The camera ID being tested.
    scene_name: The name of the scene being tested.
    device_info: Optional dictionary containing DUT build fingerprint, product,
      and build_id to be included in the report header.
    output_path: Optional path to write the output HTML file. If not
      provided, it defaults to `CameraITS_<folder_name>_report.html` in
      the `run_dir`.

  Returns:
    The path to the generated HTML report file, or None if no report was
    generated (e.g., if no test results were found in `run_dir`).
  """
  if output_path is None:
    folder_name = os.path.basename(os.path.normpath(run_dir))
    output_path = os.path.join(run_dir, f'CameraITS_{folder_name}_report.html')

  test_entry = report_result_parser.parse_test_run_dir(run_dir, run_dir)
  if not test_entry:
    logging.warning('No test results found in %s to generate report', run_dir)
    return None

  if device_info:
    if device_info.get('fingerprint'):
      test_entry['device_fingerprint'] = device_info['fingerprint']
    if device_info.get('product'):
      test_entry['device_product'] = device_info['product']
    if device_info.get('build_id'):
      test_entry['device_build_id'] = device_info['build_id']

  cam_key = f'cam_id_{camera_id}'
  cameras_data = {
      cam_key: {
          'scenes': {
              scene_name: {
                  'status': (
                      'SKIP'
                      if test_entry['result'] == 'SKIP'
                      else ('PASS' if test_entry['result'] == 'PASS' else 'FAIL')
                  ),
                  'tests': [test_entry],
              }
          }
      }
  }
  report_html_generator.write_html_report(cameras_data, output_path)
  return output_path


if __name__ == '__main__':
  if len(sys.argv) > 1:
    print(f'Report generated at: {generate_report(sys.argv[1])}')
  else:
    print('Usage: python3 report_generator.py <base_dir>')
