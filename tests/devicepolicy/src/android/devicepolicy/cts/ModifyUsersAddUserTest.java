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

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;
import static com.android.bedstead.nene.userrestrictions.CommonUserRestrictions.DISALLOW_ADD_USER;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.app.admin.flags.Flags;
import android.platform.test.annotations.RequiresFlagsEnabled;

import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest;
import com.android.bedstead.enterprise.annotations.PolicyAppliesTest;
import com.android.bedstead.enterprise.policies.DisallowAddUserForMultiUserManagedDevices;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.compatibility.common.util.ApiTest;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(BedsteadJUnit4.class)
public class ModifyUsersAddUserTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Test
    @CannotSetPolicyTest(
            policy = DisallowAddUserForMultiUserManagedDevices.class,
            includeNonDeviceAdminStates = false)
    @Postsubmit(reason = "new test")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_ADD_USER_DISABLED_FOR_MULTIUSER_MANAGEMENT_PO)
    @ApiTest(apis = "android.os.UserManager#DISALLOW_ADD_USER")
    public void setUserRestriction_disallowAddUser_cannotSet_throwsException() {
        assertThrows(
                SecurityException.class,
                () ->
                        dpc(sDeviceState)
                                .devicePolicyManager()
                                .addUserRestriction(
                                        dpc(sDeviceState).componentName(), DISALLOW_ADD_USER));
    }

    @Test
    @PolicyAppliesTest(policy = DisallowAddUserForMultiUserManagedDevices.class)
    @Postsubmit(reason = "new test")
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_ADD_USER_DISABLED_FOR_MULTIUSER_MANAGEMENT_PO)
    @ApiTest(apis = "android.os.UserManager#DISALLOW_ADD_USER")
    public void setUserRestriction_disallowAddUser_isSet() {
        try {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .addUserRestriction(dpc(sDeviceState).componentName(), DISALLOW_ADD_USER);

            assertThat(TestApis.devicePolicy().userRestrictions().isSet(DISALLOW_ADD_USER))
                    .isTrue();
        } finally {
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .clearUserRestriction(dpc(sDeviceState).componentName(), DISALLOW_ADD_USER);
        }
    }
}
