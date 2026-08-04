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
"""Tests for report_result_parser."""

import os
import shutil
import tempfile
import unittest

import report_result_parser


class ReportResultParserTest(unittest.TestCase):

  def setUp(self):
    super().setUp()
    self.test_dir = tempfile.mkdtemp()

  def tearDown(self):
    shutil.rmtree(self.test_dir)
    super().tearDown()

  def test_parse_summary_yaml(self):
    yaml_content = """---
Type: Record
Test Class: FeatureCombinationTest
Test Name: test_feature_combination
Result: FAIL
Details: 'Failed'
Begin Time: 1000
End Time: 2000
---
Type: ControllerInfo
Controller Info:
  - build_info:
      build_fingerprint: 'test_fingerprint'
"""
    yaml_path = os.path.join(self.test_dir, 'test_summary.yaml')
    with open(yaml_path, 'w', encoding='utf-8') as f:
      f.write(yaml_content)

    parsed = report_result_parser.parse_summary_yaml(yaml_path)
    self.assertIsNotNone(parsed)
    self.assertEqual(
        parsed['record']['class_name'], 'FeatureCombinationTest'
    )
    self.assertEqual(parsed['record']['duration'], 1.0)
    self.assertEqual(
        parsed['controllers'][0]['Controller Info'][0]['build_info'][
            'build_fingerprint'
        ],
        'test_fingerprint',
    )

  def test_extract_metrics_feature_combination(self):
    log_content = """
Verification result: {'passed': False, 'name': 'Combo1', 'failure_msg': 'Fail1; Fail2'}
"""
    log_path = os.path.join(self.test_dir, 'test_log.DEBUG')
    with open(log_path, 'w', encoding='utf-8') as f:
      f.write(log_content)

    metrics = report_result_parser.extract_metrics(
        'FeatureCombinationTest', log_path
    )
    self.assertEqual(len(metrics), 1)
    self.assertEqual(metrics[0]['type'], 'feature_combination')
    self.assertEqual(metrics[0]['combination'], 'Combo1')
    self.assertEqual(metrics[0]['status'], 'FAIL')
    self.assertEqual(metrics[0]['failures'], ['Fail1', 'Fail2'])

  def test_extract_metrics_yuv_jpeg_capture_sameness(self):
    log_content = """
Use Case: video
L, A, B values: 50.0 10.0 20.0
L, A, B values: 45.0 12.0 22.0
Marginal pass for use case video, RMS diff: 5.0, ATOL: 10.0
"""
    log_path = os.path.join(self.test_dir, 'test_log.DEBUG')
    with open(log_path, 'w', encoding='utf-8') as f:
      f.write(log_content)

    metrics = report_result_parser.extract_metrics(
        'YuvJpegCaptureSamenessTest', log_path
    )
    self.assertEqual(len(metrics), 1)
    self.assertEqual(metrics[0]['type'], 'diff')
    self.assertEqual(metrics[0]['use_case'], 'video')
    self.assertEqual(metrics[0]['status'], 'MARGINAL PASS')
    self.assertIsNotNone(metrics[0]['details'])
    self.assertEqual(
        metrics[0]['details']['baseline'], [50.0, 10.0, 20.0]
    )
    self.assertEqual(
        metrics[0]['details']['usecase_lab'], [45.0, 12.0, 22.0]
    )
    self.assertEqual(metrics[0]['details']['delta_l'], -5.0)

  def test_build_report_data(self):
    # Create directory structure:
    # cam_id_0/scene1_1/TEST_BED_TABLET_SCENES/run1/test_summary.yaml
    cam_dir = os.path.join(self.test_dir, 'cam_id_0')
    scene_dir = os.path.join(cam_dir, 'scene1_1')
    testbed_dir = os.path.join(scene_dir, 'TEST_BED_TABLET_SCENES')
    run_dir = os.path.join(testbed_dir, 'run1')
    os.makedirs(run_dir)

    yaml_content = """---
Type: Record
Test Class: Scene1Test
Test Name: test_scene1
Result: PASS
---
"""
    with open(
        os.path.join(run_dir, 'test_summary.yaml'), 'w', encoding='utf-8'
    ) as f:
      f.write(yaml_content)

    report_data = report_result_parser.build_report_data(self.test_dir)
    self.assertIn('cam_id_0', report_data)
    self.assertIn('scene1_1', report_data['cam_id_0']['scenes'])
    self.assertEqual(
        report_data['cam_id_0']['scenes']['scene1_1']['status'], 'PASS'
    )
    self.assertEqual(
        len(report_data['cam_id_0']['scenes']['scene1_1']['tests']), 1
    )

  def test_build_report_data_statuses(self):
    scenes = {
        'scene_pass': 'PASS',
        'scene_fail': 'FAIL',
        'scene_skip': 'SKIP',
        'scene_error': 'ERROR',
    }
    cam_dir = os.path.join(self.test_dir, 'cam_id_0')
    for scene_name, result in scenes.items():
      scene_dir = os.path.join(cam_dir, scene_name)
      testbed_dir = os.path.join(scene_dir, 'TEST_BED_TABLET_SCENES')
      run_dir = os.path.join(testbed_dir, 'run1')
      os.makedirs(run_dir)
      yaml_content = f"""---
Type: Record
Test Class: {scene_name}Test
Test Name: test_{scene_name}
Result: {result}
---
"""
      with open(
          os.path.join(run_dir, 'test_summary.yaml'), 'w', encoding='utf-8'
      ) as f:
        f.write(yaml_content)

    # Test mixed: PASS and SKIP should be PASS
    scene_mixed_dir = os.path.join(cam_dir, 'scene_mixed')
    testbed_mixed = os.path.join(scene_mixed_dir, 'TEST_BED_TABLET_SCENES')
    run1 = os.path.join(testbed_mixed, 'run1')
    run2 = os.path.join(testbed_mixed, 'run2')
    os.makedirs(run1)
    os.makedirs(run2)
    with open(os.path.join(run1, 'test_summary.yaml'), 'w') as f:
      f.write("---\nType: Record\nTest Class: T1\nTest Name: t1\nResult: PASS\n---\n")
    with open(os.path.join(run2, 'test_summary.yaml'), 'w') as f:
      f.write("---\nType: Record\nTest Class: T2\nTest Name: t2\nResult: SKIP\n---\n")

    report_data = report_result_parser.build_report_data(self.test_dir)
    scenes_data = report_data['cam_id_0']['scenes']
    self.assertEqual(scenes_data['scene_pass']['status'], 'PASS')
    self.assertEqual(scenes_data['scene_fail']['status'], 'FAIL')
    self.assertEqual(scenes_data['scene_skip']['status'], 'SKIP')
    self.assertEqual(scenes_data['scene_error']['status'], 'FAIL')
    self.assertEqual(scenes_data['scene_mixed']['status'], 'PASS')

  def test_extract_metrics_solid_color_test_pattern(self):
    log_content = """
Primary color red.RGB means: [np.float64(10.0), np.float64(20.0), np.float64(30.0)], expected: (12, 22, 32)
Image primary color has too much variance for blue. RGB variances: [np.float64(1.0), np.float64(2.0), np.float64(3.0)]
"""
    log_path = os.path.join(self.test_dir, 'test_log.DEBUG')
    with open(log_path, 'w', encoding='utf-8') as f:
      f.write(log_content)

    metrics = report_result_parser.extract_metrics(
        'SolidColorTestPattern', log_path
    )
    self.assertEqual(len(metrics), 2)
    self.assertEqual(metrics[0]['type'], 'solid_color_rgb')
    self.assertEqual(metrics[0]['color'], 'red')
    self.assertEqual(metrics[0]['actual'], [10.0, 20.0, 30.0])
    self.assertEqual(metrics[0]['expected'], '12, 22, 32')
    self.assertEqual(metrics[1]['type'], 'solid_color_variance')
    self.assertEqual(metrics[1]['color'], 'blue')
    self.assertEqual(metrics[1]['variance'], [1.0, 2.0, 3.0])

  def test_extract_metrics_camera_switch(self):
    log_content = """
Active physical id 0 changed to 1 at frame 15 and zoom ratio 2.0
AE, AWB, AF state: 2, 2, 4
"""
    log_path = os.path.join(self.test_dir, 'test_log.DEBUG')
    with open(log_path, 'w', encoding='utf-8') as f:
      f.write(log_content)

    metrics = report_result_parser.extract_metrics(
        'MultiCameraSwitchTeleTest', log_path
    )
    self.assertEqual(len(metrics), 1)
    self.assertEqual(metrics[0]['type'], 'camera_switch_3a')
    self.assertEqual(metrics[0]['status'], 'PASS')
    self.assertEqual(
        metrics[0]['event'],
        'Switch Physical ID 0 -> 1 (Frame: 15, Zoom: 2.00x)',
    )

  def test_extract_metrics_night_extension(self):
    log_content = """
average luminance of the 5 boxes: 85.0
average difference in luminance of 5 successive boxes: 10.0
"""
    log_path = os.path.join(self.test_dir, 'test_log.DEBUG')
    with open(log_path, 'w', encoding='utf-8') as f:
      f.write(log_content)

    metrics = report_result_parser.extract_metrics(
        'NightExtensionTest', log_path
    )
    self.assertEqual(len(metrics), 1)
    self.assertEqual(metrics[0]['type'], 'night_extension_luminance')
    self.assertEqual(metrics[0]['status'], 'PASS')
    self.assertEqual(metrics[0]['mean_luminance'], 85.0)

  def test_extract_metrics_preview_min_frame_rate(self):
    log_content = """
Testing preview recording FPS for size: 1920x1080
Average FPS: 15.0
"""
    log_path = os.path.join(self.test_dir, 'test_log.DEBUG')
    with open(log_path, 'w', encoding='utf-8') as f:
      f.write(log_content)

    metrics = report_result_parser.extract_metrics(
        'PreviewMinFrameRateTest', log_path
    )
    self.assertEqual(len(metrics), 1)
    self.assertEqual(metrics[0]['type'], 'preview_fps')
    self.assertEqual(metrics[0]['status'], 'PASS')
    self.assertEqual(metrics[0]['size'], '1920x1080')
    self.assertEqual(metrics[0]['fps'], 15.0)

  def test_read_file_content_truncation(self):
    log_path = os.path.join(self.test_dir, 'large_log.txt')
    with open(log_path, 'w', encoding='utf-8') as f:
      for i in range(6000):
        f.write(f'Line {i}\n')
    content = report_result_parser.read_file_content(log_path, max_lines=5000)
    self.assertTrue(content.startswith('... [Truncated. Showing last 5000 lines'))
    self.assertTrue(content.endswith('Line 5999\n'))
    self.assertNotIn('Line 0\n', content)
    self.assertIn('Line 1000\n', content)


if __name__ == '__main__':
  unittest.main()
