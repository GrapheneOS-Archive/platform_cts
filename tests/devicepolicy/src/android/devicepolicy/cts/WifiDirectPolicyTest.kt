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
import android.app.admin.policy.DeviceConnectivityManagement.Wifi.WIFI_DIRECT
import android.app.admin.policy.DeviceConnectivityManagement.Wifi.WIFI_DIRECT_ALLOWED
import android.app.admin.policy.DeviceConnectivityManagement.Wifi.WIFI_DIRECT_DISALLOWED
import android.os.UserManager
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.enterprise.isUserRestrictionSet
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
@RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING, Flags.FLAG_POLICY_STREAMLINING_WIFI_DIRECT)
class WifiDirectPolicyTest {

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [WifiDirectPolicyScopeDevice::class], singleTestOnly = true)
    fun setWifiDirect_disallowed_setsRestriction_scopeDevice() {
        try {
            dpm().setPolicy_integer(WIFI_DIRECT, POLICY_SCOPE_DEVICE, WIFI_DIRECT_DISALLOWED)
            assertThat(TestApis.isUserRestrictionSet(UserManager.DISALLOW_WIFI_DIRECT)).isTrue()
        } finally {
            resetPolicy()
        }
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [WifiDirectPolicyScopeDevice::class], singleTestOnly = true)
    fun setWifiDirect_allowed_clearsRestriction_scopeDevice() {
        try {
            dpm().setPolicy_integer(WIFI_DIRECT, POLICY_SCOPE_DEVICE, WIFI_DIRECT_DISALLOWED)

            dpm().setPolicy_integer(WIFI_DIRECT, POLICY_SCOPE_DEVICE, WIFI_DIRECT_ALLOWED)

            assertThat(TestApis.isUserRestrictionSet(UserManager.DISALLOW_WIFI_DIRECT)).isFalse()
        } finally {
            resetPolicy()
        }
    }

    private fun resetPolicy() {
        dpm().setPolicy_integer(WIFI_DIRECT, POLICY_SCOPE_DEVICE, null)
    }

    private fun dpm() = deviceState.dpc().devicePolicyManager()

    companion object {
        @JvmField @ClassRule @Rule val deviceState = DeviceState()
    }
}
