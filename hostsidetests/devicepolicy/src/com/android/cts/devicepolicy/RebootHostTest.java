/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.cts.devicepolicy;

import static com.android.cts.devicepolicy.DeviceAndProfileOwnerTest.DELEGATE_APP_APK;
import static com.android.cts.devicepolicy.DeviceAndProfileOwnerTest.DELEGATE_APP_PKG;

import static com.google.common.truth.Truth.assertThat;

import android.app.admin.flags.Flags;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.host.HostFlagsValueProvider;

import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Tests for {@link android.app.admin.DevicePolicyManager#reboot}. */
@RunWith(DeviceJUnit4ClassRunner.class)
public final class RebootHostTest extends BaseDevicePolicyTest {

    private static final String PERMISSION_MANAGE_DEVICE_POLICY_REBOOT =
            "android.permission.MANAGE_DEVICE_POLICY_REBOOT";

    private int mUserId;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            HostFlagsValueProvider.createCheckFlagsRule(this::getDevice, this.getClass());

    @Override
    public void setUp() throws Exception {
        super.setUp();
        mUserId = getInitialCurrentUserId();
        installAppAsUser(DELEGATE_APP_APK, mUserId);
    }

    @Override
    public void tearDown() throws Exception {
        getDevice().uninstallPackage(DELEGATE_APP_PKG);
        super.tearDown();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ALLOW_DEVICE_CONTROLLER_REBOOT)
    public void testReboot_withPermission() throws Exception {
        getDevice()
                .executeShellCommand(
                        String.format(
                                "pm grant --user %d %s %s",
                                mUserId, DELEGATE_APP_PKG, PERMISSION_MANAGE_DEVICE_POLICY_REBOOT));

        String initialBootId =
                getDevice().executeShellCommand("cat /proc/sys/kernel/random/boot_id").trim();

        try {
            runDeviceTestsAsUser(
                    DELEGATE_APP_PKG, ".RebootDelegateTest", "testReboot_withPermission", mUserId);
        } catch (Exception e) {
            // Expected: Calling dpm.reboot() from device kills the instrumentation runner and
            // disconnects ADB.
        }

        // Wait for the reboot initiated by DevicePolicyManager to complete.
        getDevice().waitForDeviceAvailable();

        String newBootId =
                getDevice().executeShellCommand("cat /proc/sys/kernel/random/boot_id").trim();
        assertThat(newBootId).isNotEmpty();
        assertThat(newBootId).isNotEqualTo(initialBootId);
    }
}
