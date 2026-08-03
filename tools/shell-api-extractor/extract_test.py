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

if __name__ == "__main__":
    unittest.main()
