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

package android.devicepolicy.cts

import android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
import android.app.admin.flags.Flags
import android.app.admin.policy.AdvancedSecurityOverrides.VERIFY_APPS
import android.app.admin.policy.AdvancedSecurityOverrides.VERIFY_APPS_ENABLED
import android.app.admin.policy.AdvancedSecurityOverrides.VERIFY_APPS_USER_CHOICE
import android.os.UserManager
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.Postsubmit
import com.android.bedstead.nene.TestApis
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import org.junit.ClassRule
import org.junit.Rule
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING, Flags.FLAG_POLICY_STREAMLINING_VERIFY_APPS)
class VerifyAppsTest {

    private fun dpm() = deviceState.dpc().devicePolicyManager()

    private fun resetPolicy() {
        dpm().setPolicy_integer(VERIFY_APPS, POLICY_SCOPE_DEVICE, null)
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [VerifyAppsPolicyScopeDevice::class], singleTestOnly = true)
    fun setVerifyApps_enabled_setsRestriction() {
        try {
            dpm().setPolicy_integer(VERIFY_APPS, POLICY_SCOPE_DEVICE, VERIFY_APPS_ENABLED)
            assertThat(
                    TestApis.devicePolicy().userRestrictions().isSet(UserManager.ENSURE_VERIFY_APPS)
                )
                .isTrue()
        } finally {
            resetPolicy()
        }
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [VerifyAppsPolicyScopeDevice::class], singleTestOnly = true)
    fun setVerifyApps_userChoice_clearsRestriction() {
        try {
            dpm().setPolicy_integer(VERIFY_APPS, POLICY_SCOPE_DEVICE, VERIFY_APPS_ENABLED)

            dpm().setPolicy_integer(VERIFY_APPS, POLICY_SCOPE_DEVICE, VERIFY_APPS_USER_CHOICE)

            assertThat(
                    TestApis.devicePolicy().userRestrictions().isSet(UserManager.ENSURE_VERIFY_APPS)
                )
                .isFalse()
        } finally {
            resetPolicy()
        }
    }

    companion object {
        @JvmField @ClassRule @Rule val deviceState = DeviceState()
    }
}
