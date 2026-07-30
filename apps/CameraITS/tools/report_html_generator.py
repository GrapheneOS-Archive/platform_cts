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

"""Library to generate HTML report for Camera ITS test results."""

import os
import jinja2

TEMPLATES_DIR = os.path.join(
    os.path.dirname(os.path.realpath(__file__)), 'templates'
)


def write_html_report(cameras_data, output_path):
  """Writes the formatted camera test data into a self-contained HTML file.

  Args:
    cameras_data: A dictionary containing all cameras, scenes, and test logs.
    output_path: The file path to write the generated HTML report.
  """
  env = jinja2.Environment(
      loader=jinja2.FileSystemLoader(TEMPLATES_DIR),
      autoescape=jinja2.select_autoescape(['html', 'xml'])
  )
  template = env.get_template('base.html')
  html_content = template.render(cameras_data=cameras_data)

  with open(output_path, 'w', encoding='utf-8') as f:
    f.write(html_content)

