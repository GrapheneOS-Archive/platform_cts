# Copyright 2026 Google LLC
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

import unittest
from unittest.mock import patch, mock_open
import os
import xts_suggest

class XtsSuggestTest(unittest.TestCase):

    @patch.dict(os.environ, {'ANDROID_BUILD_TOP': '/mock/android/top'})
    @patch('os.path.exists')
    def test_find_android_root_from_env(self, mock_exists):
        mock_exists.return_value = True
        root = xts_suggest.find_android_root('/any/path')
        self.assertEqual(root, '/mock/android/top')

    @patch.dict(os.environ, {}, clear=True)
    @patch('os.path.exists')
    def test_find_android_root_from_repo(self, mock_exists):
        # Simulate .repo existing at /work/dir/.repo
        def side_effect(path):
            return path == '/work/dir/.repo'
        mock_exists.side_effect = side_effect

        root = xts_suggest.find_android_root('/work/dir/subdir/subsubdir')
        self.assertEqual(root, '/work/dir')

    @patch.dict(os.environ, {}, clear=True)
    @patch('os.path.exists')
    def test_find_android_root_not_found(self, mock_exists):
        mock_exists.return_value = False
        root = xts_suggest.find_android_root('/work/dir')
        self.assertIsNone(root)

    def test_extract_package_java(self):
        content = "package com.android.test;\nimport foo;\n"
        with patch('builtins.open', mock_open(read_data=content)):
            package = xts_suggest.extract_package('/path/to/File.java')
            self.assertEqual(package, 'com.android.test')

    def test_extract_package_kotlin(self):
        content = "package com.example.kotlin\nclass Bar {}"
        with patch('builtins.open', mock_open(read_data=content)):
            package = xts_suggest.extract_package('/path/to/File.kt')
            self.assertEqual(package, 'com.example.kotlin')

    def test_calculate_relevance(self):
        # Class name in test signature
        score = xts_suggest.calculate_relevance('MyClass.java', 'com.android.test.MyClassTest#testMethod')
        self.assertEqual(score, 3) # 1 (base) + 2 (class match)

        # Package name and class name in test signature
        score = xts_suggest.calculate_relevance('MyClass.java', 'com.android.test.MyClassTest#testMethod', 'com.android.test')
        self.assertEqual(score, 4) # 1 (base) + 2 (class match) + 1 (package match)

        # Only package name in test signature
        score = xts_suggest.calculate_relevance('OtherClass.java', 'com.android.test.MyClassTest#testMethod', 'com.android.test')
        self.assertEqual(score, 2) # 1 (base) + 1 (package match)

        # No match
        score = xts_suggest.calculate_relevance('OtherClass.java', 'com.android.other.Test#testMethod', 'com.android.test')
        self.assertEqual(score, 1)

    def test_parse_diff(self):
        diff_text = """diff --git a/path/to/File.java b/path/to/File.java
index 123456..789012 100644
--- a/path/to/File.java
+++ b/path/to/File.java
@@ -10,6 +10,8 @@
 unchanged line 1
 unchanged line 2
-removed line
+added line 1
+added line 2
 unchanged line 3
"""
        requests = xts_suggest.parse_diff(diff_text)
        self.assertEqual(len(requests), 1)
        req = requests[0]
        self.assertEqual(req['file_name'], 'path/to/File.java')

        # We expect 3 blocks: context, change, context
        self.assertEqual(len(req['contents']), 3)

        self.assertEqual(req['contents'][0]['diff_abs'], ['unchanged line 1', 'unchanged line 2'])
        self.assertEqual(req['contents'][0]['diff_as'], [])
        self.assertEqual(req['contents'][0]['diff_bs'], [])

        self.assertEqual(req['contents'][1]['diff_abs'], [])
        self.assertEqual(req['contents'][1]['diff_as'], ['removed line'])
        self.assertEqual(req['contents'][1]['diff_bs'], ['added line 1', 'added line 2'])

        self.assertEqual(req['contents'][2]['diff_abs'], ['unchanged line 3'])
        self.assertEqual(req['contents'][2]['diff_as'], [])
        self.assertEqual(req['contents'][2]['diff_bs'], [])

    def test_construct_text_proto(self):
        req = {
            'file_name': 'path/to/File.java',
            'contents': [
                {
                    'diff_abs': ['unchanged'],
                    'diff_as': ['removed'],
                    'diff_bs': ['added']
                }
            ]
        }
        proto = xts_suggest.construct_text_proto(req, 'my_branch')
        expected = (
            'file_name: "path/to/File.java"\n'
            'branch: "my_branch"\n'
            'contents {\n'
            '  diff_abs: "unchanged"\n'
            '  diff_as: "removed"\n'
            '  diff_bs: "added"\n'
            '}'
        )
        self.assertEqual(proto, expected)

    def test_parse_response_dict(self):
        response_json = {
            "module_test_cases": {
                "CtsAppTestCases": {
                    "test_signatures": [
                        "android.app.cts.Test1",
                        "android.app.cts.Test2"
                    ]
                }
            }
        }
        suggestions = xts_suggest.parse_response(response_json)
        self.assertEqual(len(suggestions), 1)
        self.assertIn('CtsAppTestCases', suggestions)
        self.assertCountEqual(suggestions['CtsAppTestCases'], ["android.app.cts.Test1", "android.app.cts.Test2"])

    def test_parse_response_list(self):
        response_json = {
            "module_test_cases": [
                {
                    "key": "CtsAppTestCases",
                    "value": {
                        "test_signatures": [
                            "android.app.cts.Test1"
                        ]
                    }
                }
            ]
        }
        suggestions = xts_suggest.parse_response(response_json)
        self.assertEqual(len(suggestions), 1)
        self.assertIn('CtsAppTestCases', suggestions)
        self.assertEqual(suggestions['CtsAppTestCases'], ["android.app.cts.Test1"])

if __name__ == '__main__':
    unittest.main()
