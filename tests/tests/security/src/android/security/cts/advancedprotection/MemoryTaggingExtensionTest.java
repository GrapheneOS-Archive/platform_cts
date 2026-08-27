/*
 * Copyright (C) 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.security.cts.advancedprotection;

import static android.security.advancedprotection.AdvancedProtectionManager.FEATURE_ID_ENABLE_MTE;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.admin.DevicePolicyManager;
import android.os.SystemProperties;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.security.Flags;

import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.Test;

public class MemoryTaggingExtensionTest extends BaseAdvancedProtectionFeatureTest {
    private static final String MTE_CONTROL_PROPERTY = "arm64.memtag.bootctl";
    private static final String DEVICE_CONFIG_PROP =
            "persist.device_config.runtime_native_boot.bootloader_override";
    private static final String DEVICE_CONFIG_NAMESPACE = "runtime_native_boot";
    private static final String DEVICE_CONFIG_KEY = "bootloader_override";

    @Override
    protected int getFeatureId() {
        return FEATURE_ID_ENABLE_MTE;
    }

    @Override
    protected String getFeatureName() {
        return "Memory Tagging";
    }

    @Override
    protected boolean isSupportedOnDevice() {
        final String mteDpmSystemProperty = "ro.arm64.memtag.bootctl_device_policy_manager";
        final String mteSettingsSystemProperty = "ro.arm64.memtag.bootctl_settings_toggle";

        return SystemProperties.getBoolean(
                        mteDpmSystemProperty,
                        SystemProperties.getBoolean(mteSettingsSystemProperty, false))
                && !SystemProperties.get(DEVICE_CONFIG_PROP).equals("force_off");
    }

    @Override
    protected void assertFeatureEnabled() {
        assertEquals(
                "The MTE system is not enabled",
                "memtag",
                SystemProperties.get(MTE_CONTROL_PROPERTY));
        assertEquals(
                "The DevicePolicyManager did not return correct value",
                DevicePolicyManager.MTE_ENABLED,
                getMtePolicyFromDpm());
    }

    @Override
    protected void assertFeatureDisabled() {
        String mtePropertyValue = SystemProperties.get(MTE_CONTROL_PROPERTY);
        // "default" is the value that should be set by the DevicePolicyManager, but
        // "none" is also valid since that's the default value on the device.
        boolean mteIsDefaultOrNone =
                mtePropertyValue.equals("default") || mtePropertyValue.equals("none");
        assertTrue(
                "The MTE system is not in default state: " + mtePropertyValue, mteIsDefaultOrNone);
        assertEquals(
                "The DevicePolicyManager did not return correct value",
                DevicePolicyManager.MTE_NOT_CONTROLLED_BY_POLICY,
                getMtePolicyFromDpm());
    }

    @RequiresFlagsEnabled(Flags.FLAG_AAPM_DEVICE_CONFIG_BOOTLOADER_OVERRIDE_MTE_FIX)
    @Test
    public void testMteForcedOffByDeviceConfig() throws Exception {
        assumeTrue(isSupportedOnDevice());

        String originalValue = SystemProperties.get(DEVICE_CONFIG_PROP);
        try {
            SystemUtil.runShellCommand(
                    "device_config put "
                            + DEVICE_CONFIG_NAMESPACE
                            + " "
                            + DEVICE_CONFIG_KEY
                            + " force_off");
            PollingCheck.waitFor(
                    () ->
                            mManager.getAdvancedProtectionFeatures().stream()
                                    .noneMatch(feature -> feature.getId() == FEATURE_ID_ENABLE_MTE));

            long numFeatures =
                    mManager.getAdvancedProtectionFeatures().stream()
                            .filter(feature -> feature.getId() == FEATURE_ID_ENABLE_MTE)
                            .count();
            assertEquals("MTE should not be in the feature list when forced off", 0, numFeatures);
        } finally {
            if (originalValue.isEmpty()) {
                SystemUtil.runShellCommand(
                        "device_config delete "
                                + DEVICE_CONFIG_NAMESPACE
                                + " "
                                + DEVICE_CONFIG_KEY);
            } else {
                SystemUtil.runShellCommand(
                        "device_config put "
                                + DEVICE_CONFIG_NAMESPACE
                                + " "
                                + DEVICE_CONFIG_KEY
                                + " "
                                + originalValue);
            }
        }
    }

    private int getMtePolicyFromDpm() {
        return mInstrumentation
                .getContext()
                .getSystemService(DevicePolicyManager.class)
                .getMtePolicy();
    }
}
