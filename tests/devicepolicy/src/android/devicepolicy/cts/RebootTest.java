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

package android.devicepolicy.cts;

import static org.junit.Assert.assertThrows;

import android.app.admin.DevicePolicyManager;
import android.app.admin.flags.Flags;
import android.content.ComponentName;
import android.content.Context;

import com.android.bedstead.enterprise.annotations.EnsureHasNoDpc;
import com.android.bedstead.flags.annotations.RequireFlagsDisabled;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission;
import com.android.compatibility.common.util.ApiTest;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(BedsteadJUnit4.class)
public final class RebootTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final Context sContext = TestApis.context().instrumentedContext();
    private static final DevicePolicyManager sDevicePolicyManager =
            sContext.getSystemService(DevicePolicyManager.class);

    private static final String MANAGE_DEVICE_POLICY_REBOOT =
            "android.permission.MANAGE_DEVICE_POLICY_REBOOT";
    private static final ComponentName NOT_AN_ADMIN =
            new ComponentName("android.devicepolicy.cts", "FakeAdminReceiver");

    // Note: We cannot test calling reboot() successfully when authorized (with
    // MANAGE_DEVICE_POLICY_REBOOT or as Device Owner) in device-side CTS tests because it would
    // reboot the device and abort the test execution.

    @Postsubmit(reason = "new test")
    @Test
    @EnsureHasNoDpc
    @EnsureDoesNotHavePermission(MANAGE_DEVICE_POLICY_REBOOT)
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#reboot")
    @RequireFlagsEnabled(Flags.FLAG_ALLOW_DEVICE_CONTROLLER_REBOOT)
    public void reboot_notAuthorized_nullAdmin_throwsSecurityException() {
        assertThrows(SecurityException.class, () -> sDevicePolicyManager.reboot(/* admin= */ null));
    }

    @Postsubmit(reason = "new test")
    @Test
    @EnsureHasNoDpc
    @EnsureDoesNotHavePermission(MANAGE_DEVICE_POLICY_REBOOT)
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#reboot")
    @RequireFlagsEnabled(Flags.FLAG_ALLOW_DEVICE_CONTROLLER_REBOOT)
    public void reboot_notAuthorized_nonNullAdmin_throwsSecurityException() {
        assertThrows(SecurityException.class, () -> sDevicePolicyManager.reboot(NOT_AN_ADMIN));
    }

    @Postsubmit(reason = "new test")
    @Test
    @RequireFlagsDisabled(Flags.FLAG_ALLOW_DEVICE_CONTROLLER_REBOOT)
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#reboot")
    public void reboot_nullAdmin_flagDisabled_throwsNullPointerException() {
        assertThrows(
                NullPointerException.class, () -> sDevicePolicyManager.reboot(/* admin= */ null));
    }
}
