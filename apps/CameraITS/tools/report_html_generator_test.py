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
"""Tests for report_html_generator."""

import importlib.util
import os
import shutil
import tempfile
import unittest

import report_html_generator


class ReportHtmlGeneratorTest(unittest.TestCase):

  def setUp(self):
    super().setUp()
    self.test_dir = tempfile.mkdtemp()

  def tearDown(self):
    shutil.rmtree(self.test_dir)
    super().tearDown()

  def test_write_html_report(self):
    cameras_data = {
        'cam_id_0': {
            'scenes': {
                'scene1_1': {
                    'status': 'PASS',
                    'tests': [
                        {
                            'class_name': 'Scene1Test',
                            'test_name': 'test_scene1_1',
                            'result': 'PASS',
                            'duration': 1.0,
                            'details': None,
                            'stacktrace': None,
                            'device_fingerprint': 'test_fingerprint',
                            'device_product': 'test_product',
                            'device_build_id': 'test_build_id',
                            'metrics': [],
                            'relative_log_path': 'log.DEBUG',
                            'relative_info_log_path': 'log.INFO',
                            'debug_log': 'Debug log content',
                            'info_log': 'Info log content',
                            'images': [],
                            'logcats': [],
                        }
                    ],
                }
            }
        }
    }

    output_path = os.path.join(self.test_dir, 'report.html')
    report_html_generator.write_html_report(cameras_data, output_path)

    self.assertTrue(os.path.exists(output_path))
    with open(output_path, 'r', encoding='utf-8') as f:
      content = f.read()

    self.assertIn('<title>Android Camera ITS Test Report</title>', content)
    self.assertIn('cam_id_0', content)
    self.assertIn('scene1_1', content)
    self.assertIn('test_fingerprint', content)

  def test_html_escaping_protects_script_tag(self):
    cameras_data = {
        'cam_id_0': {
            'scenes': {
                'scene1_1': {
                    'status': 'PASS',
                    'tests': [
                        {
                            'class_name': 'Scene1Test',
                            'test_name': 'test_scene1_1',
                            'result': 'PASS',
                            'duration': 1.0,
                            'details': None,
                            'stacktrace': 'Error: </script><script>alert(1)</script>',
                            'device_fingerprint': 'test_fingerprint',
                            'device_product': 'test_product',
                            'device_build_id': 'test_build_id',
                            'metrics': [],
                            'relative_log_path': 'log.DEBUG',
                            'relative_info_log_path': 'log.INFO',
                            'debug_log': 'Debug log content',
                            'info_log': 'Info log content',
                            'images': [],
                            'logcats': [],
                        }
                    ],
                }
            }
        }
    }

    output_path = os.path.join(self.test_dir, 'report.html')
    report_html_generator.write_html_report(cameras_data, output_path)

    self.assertTrue(os.path.exists(output_path))
    with open(output_path, 'r', encoding='utf-8') as f:
      content = f.read()

    # The string '</script>' should be HTML-escaped by Jinja2
    self.assertNotIn('</script><script>', content)
    self.assertIn('&lt;/script&gt;&lt;script&gt;', content)

  def test_missing_data_robustness(self):
    cameras_data = {
        'cam_id_0': {
            'scenes': {
                'scene1_1': {
                    'status': None,
                    'tests': [
                        {
                            'class_name': 'Scene1Test',
                            'test_name': 'test_scene1_1',
                            'result': None,
                            'duration': 1.0,
                            'details': None,
                            'stacktrace': None,
                            'device_fingerprint': 'test_fingerprint',
                            'device_product': 'test_product',
                            'device_build_id': 'test_build_id',
                            'metrics': [],
                            'relative_log_path': 'log.DEBUG',
                            'relative_info_log_path': 'log.INFO',
                            'debug_log': 'Debug log content',
                            'info_log': 'Info log content',
                            'images': [],
                            'logcats': [],
                        }
                    ],
                }
            }
        }
    }

    output_path = os.path.join(self.test_dir, 'report.html')
    report_html_generator.write_html_report(cameras_data, output_path)

    self.assertTrue(os.path.exists(output_path))
    with open(output_path, 'r', encoding='utf-8') as f:
      content = f.read()

    # Verify that the missing status and result default to UNKNOWN in the HTML
    self.assertIn('UNKNOWN', content)
    self.assertIn('<span class="scene-badge unknown">UNKNOWN</span>', content)
    self.assertIn('<span class="verdict-badge unknown">UNKNOWN</span>', content)

  def test_regex_escaping_for_search(self):
    cameras_data = {'cam_id_0': {'scenes': {}}}
    output_path = os.path.join(self.test_dir, 'report.html')
    report_html_generator.write_html_report(cameras_data, output_path)

    with open(output_path, 'r', encoding='utf-8') as f:
      content = f.read()

    self.assertIn(r"/[-\/\\^$*+?.()|\[\]{}]/g", content)


class ReportHtmlModularTemplatesTest(unittest.TestCase):

  def setUp(self):
    super().setUp()
    self.env = report_html_generator.jinja2.Environment(
        loader=report_html_generator.jinja2.FileSystemLoader(
            report_html_generator.TEMPLATES_DIR
        ),
        autoescape=report_html_generator.jinja2.select_autoescape(
            ['html', 'xml']
        ),
    )

  def test_sidebar_menu_module(self):
    template = self.env.get_template('sidebar_menu.html')
    html = template.render(
        cam_id='cam0',
        camera_data={
            'scenes': {
                'scene1_1': {
                    'status': 'PASS',
                    'tests': [
                        {
                            'class_name': 'TestA',
                            'result': 'PASS',
                        }
                    ],
                }
            }
        },
    )
    self.assertIn('id="group-cam0-scene1_1"', html)
    self.assertIn('<span class="scene-badge pass">PASS</span>', html)
    self.assertIn('id="nav-scene1_1-TestA"', html)
    self.assertIn('onclick="selectTest(\'cam0\', \'scene1_1\', \'TestA\')"', html)

  def test_test_detail_module(self):
    template = self.env.get_template('test_detail.html')
    html = template.render(
        cam_id='cam0',
        scene_name='scene1_1',
        test={
            'test_name': 'test_a',
            'class_name': 'TestA',
            'result': 'FAIL',
            'duration': 2.5,
            'device_build_id': 'build123',
            'device_product': 'prodX',
            'device_fingerprint': 'fingerprintZ',
            'stacktrace': 'Traceback: error',
            'details': 'Details',
            'images': [
                {'base64_data': 'data:image/png;base64,abc', 'filename': '1.png'}
            ],
            'debug_log': 'Debug log',
            'info_log': None,
            'logcats': [],
        },
    )
    self.assertIn('id="details-cam0-scene1_1-TestA"', html)
    self.assertIn('<h1>test_a</h1>', html)
    self.assertIn('<span class="verdict-badge fail">FAIL</span>', html)
    self.assertIn('⏱️ 2.50s', html)
    self.assertIn('build123', html)
    self.assertIn('Traceback: error', html)
    self.assertIn('src="data:image/png;base64,abc"', html)
    self.assertIn('alt="1.png"', html)
    self.assertIn('📁 Diagnostic Logs', html)

  def test_log_viewer_module_truncation(self):
    from bs4 import BeautifulSoup
    template = self.env.get_template('log_viewer.html')
    # Generate > 2000 lines
    large_log = '\n'.join([f'Line {i}' for i in range(2500)])
    html = template.render(
        cam_id='cam0',
        scene_name='scene1_1',
        test={
            'class_name': 'TestA',
            'debug_log': large_log,
            'info_log': None,
            'logcats': [],
        },
    )
    soup = BeautifulSoup(html, 'html.parser')
    warning_banner = soup.find(class_='log-warning-banner')
    self.assertIsNotNone(warning_banner)
    self.assertEqual(warning_banner.get('style', ''), 'display: none;')

    viewer_box = soup.find(class_='log-viewer-box')
    self.assertIsNotNone(viewer_box)
    self.assertEqual(viewer_box.text, '')
    self.assertEqual(viewer_box.get('style', ''), 'display: none;')

    line_info = soup.find(class_='log-line-info')
    self.assertIsNotNone(line_info)
    self.assertEqual(line_info.text, '')

    full_log = soup.find(class_='log-full')
    self.assertIsNotNone(full_log)
    self.assertEqual(full_log.get('style', ''), 'display: none;')
    self.assertIn('Line 0\n', full_log.text)
    self.assertIn('Line 2499', full_log.text)

    # Verify that the log content is embedded EXACTLY ONCE in the HTML file
    self.assertEqual(html.count('Line 0\n'), 1)
    self.assertEqual(html.count('Line 2499'), 1)

  def test_log_viewer_module_no_logs(self):
    template = self.env.get_template('log_viewer.html')
    html = template.render(
        cam_id='cam0',
        scene_name='scene1_1',
        test={
            'class_name': 'TestA',
            'debug_log': None,
            'info_log': None,
            'logcats': [],
        },
    )
    self.assertIn('No diagnostic logs found.', html)


class ReportHtmlGeneratorSymlinkTest(unittest.TestCase):

  def test_templates_dir_with_symlink(self):
    test_dir = tempfile.mkdtemp()
    try:
      real_script_path = os.path.realpath(report_html_generator.__file__)
      real_dir = os.path.dirname(real_script_path)

      symlink_script_path = os.path.join(test_dir, 'symlinked_generator.py')
      os.symlink(real_script_path, symlink_script_path)

      spec = importlib.util.spec_from_file_location(
          'symlinked_generator', symlink_script_path
      )
      module = importlib.util.module_from_spec(spec)
      spec.loader.exec_module(module)

      expected_templates_dir = os.path.join(real_dir, 'templates')
      self.assertEqual(module.TEMPLATES_DIR, expected_templates_dir)
    finally:
      shutil.rmtree(test_dir)


if __name__ == '__main__':
  unittest.main()
