#!/usr/bin/env python3
# Copyright (C) 2026 The Android Open Source Project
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

import unittest
import os
import sys

# Add directory to path
sys.path.insert(0, os.path.dirname(__file__))
import extract

class ExtractTest(unittest.TestCase):
    def setUp(self):
        self.root_dir = os.environ.get("ANDROID_BUILD_TOP") or os.getcwd()

    def test_settings_extraction(self):
        settings_file = os.path.join(
            self.root_dir,
            "frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/SettingsService.java"
        )
        if not os.path.exists(settings_file):
            self.skipTest(f"SettingsService.java not found at {settings_file}")

        mappings, service_class = extract.extract_mappings(settings_file, self.root_dir)
        self.assertEqual(service_class, "SettingsService")
        self.assertIn("get", mappings)
        self.assertIn("put", mappings)
        self.assertIn("delete", mappings)
        self.assertIn("list", mappings)
        self.assertIn("reset", mappings)

        get_mapping = mappings["get"][0]
        self.assertEqual(get_mapping["package"], "com.android.providers.settings")
        self.assertEqual(get_mapping["class"], "SettingsService")
        self.assertEqual(get_mapping["method"], "getForUser")

        put_mapping = mappings["put"][0]
        self.assertEqual(put_mapping["package"], "com.android.providers.settings")
        self.assertEqual(put_mapping["class"], "SettingsService")
        self.assertEqual(put_mapping["method"], "putForUser")

    def test_device_config_extraction(self):
        device_config_file = os.path.join(
            self.root_dir,
            "frameworks/base/packages/SettingsProvider/src/com/android/providers/settings/DeviceConfigService.java"
        )
        if not os.path.exists(device_config_file):
            self.skipTest(f"DeviceConfigService.java not found at {device_config_file}")

        mappings, service_class = extract.extract_mappings(device_config_file, self.root_dir)
        self.assertEqual(service_class, "DeviceConfigService")
        self.assertIn("get_sync_disabled_for_tests", mappings)
        self.assertIn("set_sync_disabled_for_tests", mappings)
        self.assertIn("put", mappings)
        self.assertIn("get", mappings)
        self.assertIn("delete", mappings)

        get_sync_mapping = mappings["get_sync_disabled_for_tests"][0]
        self.assertEqual(get_sync_mapping["package"], "android.provider")
        self.assertEqual(get_sync_mapping["class"], "DeviceConfig")
        self.assertEqual(get_sync_mapping["method"], "getSyncDisabledMode")

        put_mapping = mappings["put"][0]
        self.assertEqual(put_mapping["package"], "android.provider")
        self.assertEqual(put_mapping["class"], "DeviceConfig")
        self.assertEqual(put_mapping["method"], "setProperty")

    def test_setprop_extraction(self):
        mappings, service_class = extract.extract_mappings("setprop", self.root_dir)
        self.assertEqual(service_class, "SystemProperties")
        self.assertIn("setprop", mappings)

        setprop_mapping = mappings["setprop"][0]
        self.assertEqual(setprop_mapping["package"], "android.os")
        self.assertEqual(setprop_mapping["class"], "SystemProperties")
        self.assertEqual(setprop_mapping["method"], "set")
        self.assertEqual(setprop_mapping["parameters"], ["java.lang.String", "java.lang.String"])

    def test_ime_extraction(self):
        ime_file = os.path.join(
            self.root_dir,
            "frameworks/base/services/core/java/com/android/server/inputmethod/ImeShellCommandController.java"
        )
        if not os.path.exists(ime_file):
            self.skipTest(f"ImeShellCommandController.java not found at {ime_file}")

        mappings, service_class = extract.extract_mappings(ime_file, self.root_dir)
        service_name = extract.resolve_service_name(ime_file, service_class, {})
        self.assertEqual(service_name, "ime")
        self.assertIn("list", mappings)
        self.assertIn("enable", mappings)
        self.assertIn("disable", mappings)
        self.assertIn("set", mappings)
        self.assertIn("reset", mappings)
        self.assertIn("tracing", mappings)
        self.assertIn("help", mappings)

        list_mapping = mappings["list"][0]
        self.assertEqual(list_mapping["package"], "com.android.server.inputmethod")
        self.assertEqual(list_mapping["class"], "InputMethodManagerService")
        self.assertEqual(list_mapping["method"], "getInputMethodListInternal")

        enable_mapping = mappings["enable"][0]
        self.assertEqual(enable_mapping["package"], "com.android.server.inputmethod")
        self.assertEqual(enable_mapping["class"], "InputMethodManagerService")
        self.assertEqual(enable_mapping["method"], "userHasDebugPriv")

    def test_input_extraction(self):
        input_file = os.path.join(
            self.root_dir,
            "frameworks/base/services/core/java/com/android/server/input/InputShellCommand.java"
        )
        if not os.path.exists(input_file):
            self.skipTest(f"InputShellCommand.java not found at {input_file}")

        mappings, service_class = extract.extract_mappings(input_file, self.root_dir)
        service_name = extract.resolve_service_name(input_file, service_class, {})
        self.assertEqual(service_name, "input")
        self.assertIn("text", mappings)
        self.assertIn("keyevent", mappings)
        self.assertIn("tap", mappings)
        self.assertIn("swipe", mappings)
        self.assertIn("draganddrop", mappings)
        self.assertIn("press", mappings)
        self.assertIn("roll", mappings)
        self.assertIn("scroll", mappings)
        self.assertIn("motionevent", mappings)
        self.assertIn("keycombination", mappings)

        tap_mapping = mappings["tap"][0]
        self.assertEqual(tap_mapping["package"], "com.android.server.input")
        self.assertEqual(tap_mapping["class"], "InputShellCommand")
        self.assertEqual(tap_mapping["method"], "runTap")

        keyevent_mapping = mappings["keyevent"][0]
        self.assertEqual(keyevent_mapping["package"], "com.android.server.input")
        self.assertEqual(keyevent_mapping["class"], "InputShellCommand")
        self.assertEqual(keyevent_mapping["method"], "runKeyEvent")

        scroll_mapping = mappings["scroll"][0]
        self.assertEqual(scroll_mapping["package"], "com.android.server.input")
        self.assertEqual(scroll_mapping["class"], "InputShellCommand")
        self.assertEqual(scroll_mapping["method"], "runScroll")

    def test_strip_comments(self):
        code = '''
        String url = "http://example.com/api"; // end-of-line comment
        /* block comment with "quoted string" inside */
        String msg = "Hello /* not a comment */ // also not a comment";
        String escaped = "String with \\"escaped quotes\\" inside"; // trailing comment
        '''
        stripped = extract.strip_comments(code)
        self.assertIn('"http://example.com/api"', stripped)
        self.assertNotIn("end-of-line comment", stripped)
        self.assertNotIn("block comment with", stripped)
        self.assertIn('"Hello /* not a comment */ // also not a comment"', stripped)
        self.assertIn('"String with \\"escaped quotes\\" inside"', stripped)
        self.assertNotIn("trailing comment", stripped)

if __name__ == "__main__":
    unittest.main()
