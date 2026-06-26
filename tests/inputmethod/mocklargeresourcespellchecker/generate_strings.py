#!/usr/bin/python3
#
# Copyright 2026 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the 'License');
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an 'AS IS' BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

# A simple python script to generate res/values/strings.xml.
#
# Usage:
#   $ python3 generate_strings.py --length 100 500 1000 > res/values/strings.xml
#

import argparse
import datetime

def generate_strings_xml(lengths, args_to_dump):
  """
  Generates XML content for strings.xml containing strings of specified lengths
  and prints it to standard output.

  Args:
    lengths (list of int): The lengths of the strings to generate.
  """
  current_year = datetime.datetime.now().year

  string_elements = []
  for length in lengths:
      string_elements.append(f'    <!-- The length of long_string{length} is {length}. -->')
      string_elements.append(f'    <string name="long_string{length}">{"A" * length}</string>')

  formatted_strings = '\n'.join(string_elements)

  xml_content = f"""<?xml version="1.0" encoding="utf-8"?>
<!--
  Copyright {current_year} The Android Open Source Project

  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
-->

<!-- Generated using generate_strings.py with arguments {vars(args_to_dump)} -->
<resources>
    <string name="short_string">dummy</string>
{formatted_strings}
</resources>
"""

  print(xml_content)

if __name__ == '__main__':
  parser = argparse.ArgumentParser(
      description="Generates XML content for strings.xml containing strings of specified lengths.",
      epilog="Example: python3 generate_strings.py --length 100 500 1000 > res/values/strings.xml")

  parser.add_argument('--length', type=int, nargs='+', default=[100, 500, 1000],
                      help='The length(s) of the string to generate. Space-separated values allowed.')
  args = parser.parse_args()

  generate_strings_xml(args.length, args)