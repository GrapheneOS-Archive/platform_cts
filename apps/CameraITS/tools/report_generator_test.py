# Copyright 2026 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.py/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
"""Tests for report_generator."""

import os
import unittest
from unittest import mock

import report_generator
import report_html_generator
import report_result_parser


class ReportGeneratorTest(unittest.TestCase):

  @mock.patch.object(report_html_generator, 'write_html_report', autospec=True)
  @mock.patch.object(report_result_parser, 'build_report_data', autospec=True)
  def test_generate_report(self, mock_build, mock_write):
    mock_build.return_value = {'cam_id_0': {}}
    result = report_generator.generate_report('/fake/path')
    self.assertEqual(result, '/fake/path/CameraITS_path_report.html')
    mock_build.assert_called_once_with('/fake/path')
    mock_write.assert_called_once_with(
        {'cam_id_0': {}}, '/fake/path/CameraITS_path_report.html'
    )

  @mock.patch.object(report_html_generator, 'write_html_report', autospec=True)
  @mock.patch.object(report_result_parser, 'parse_test_run_dir', autospec=True)
  def test_generate_report_for_single_run(self, mock_parse, mock_write):
    mock_parse.return_value = {'result': 'PASS'}
    result = report_generator.generate_report_for_single_run(
        '/fake/run_dir', '0', 'scene1_1'
    )
    self.assertEqual(
        result, '/fake/run_dir/CameraITS_run_dir_report.html'
    )
    mock_parse.assert_called_once_with('/fake/run_dir', '/fake/run_dir')
    expected_data = {
        'cam_id_0': {
            'scenes': {
                'scene1_1': {
                    'status': 'PASS',
                    'tests': [{'result': 'PASS'}],
                }
            }
        }
    }
    mock_write.assert_called_once_with(
        expected_data, '/fake/run_dir/CameraITS_run_dir_report.html'
    )

  @mock.patch.object(report_html_generator, 'write_html_report', autospec=True)
  @mock.patch.object(report_result_parser, 'parse_test_run_dir', autospec=True)
  def test_generate_report_for_single_run_statuses(self, mock_parse, mock_write):
    cases = {
        'FAIL': 'FAIL',
        'SKIP': 'SKIP',
        'ERROR': 'FAIL',
    }
    for result, expected_status in cases.items():
      mock_parse.return_value = {'result': result}
      report_generator.generate_report_for_single_run(
          '/fake/run_dir', '0', 'scene1_1'
      )
      expected_data = {
          'cam_id_0': {
              'scenes': {
                  'scene1_1': {
                      'status': expected_status,
                      'tests': [{'result': result}],
                  }
              }
          }
      }
      mock_write.assert_called_with(
          expected_data, '/fake/run_dir/CameraITS_run_dir_report.html'
      )


if __name__ == '__main__':
  unittest.main()
