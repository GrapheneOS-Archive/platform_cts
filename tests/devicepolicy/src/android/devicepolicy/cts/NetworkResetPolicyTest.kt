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

import android.app.admin.flags.Flags
import android.app.admin.policy.DeviceConnectivityManagement.NETWORK_RESET
import android.app.admin.policy.DeviceConnectivityManagement.NETWORK_RESET_ALLOWED
import android.app.admin.policy.DeviceConnectivityManagement.NETWORK_RESET_DISALLOWED
import android.os.UserManager
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest
import com.android.bedstead.enterprise.annotations.PolicyAppliesTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.Postsubmit
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.utils.Assert.assertThrows
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import org.junit.ClassRule
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING, Flags.FLAG_POLICY_STREAMLINING_NETWORK_RESET)
class NetworkResetPolicyTest {

    private fun setNetworkReset_disallowed_setsRestriction(scope: Int) {
        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(NETWORK_RESET, scope, NETWORK_RESET_DISALLOWED)
            assertThat(
                    TestApis.devicePolicy()
                        .userRestrictions()
                        .isSet(UserManager.DISALLOW_NETWORK_RESET)
                )
                .isTrue()
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(NETWORK_RESET, scope, NETWORK_RESET_ALLOWED)
        }
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [NetworkResetPolicyScopeDevice::class])
    fun setNetworkReset_disallowed_setsRestriction_scopeDevice() {
        setNetworkReset_disallowed_setsRestriction(
            android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
        )
    }

    private fun setNetworkReset_allowed_clearsRestriction(scope: Int) {
        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(NETWORK_RESET, scope, NETWORK_RESET_DISALLOWED)

            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(NETWORK_RESET, scope, NETWORK_RESET_ALLOWED)

            assertThat(
                    TestApis.devicePolicy()
                        .userRestrictions()
                        .isSet(UserManager.DISALLOW_NETWORK_RESET)
                )
                .isFalse()
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(NETWORK_RESET, scope, NETWORK_RESET_ALLOWED)
        }
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [NetworkResetPolicyScopeDevice::class])
    fun setNetworkReset_allowed_clearsRestriction_scopeDevice() {
        setNetworkReset_allowed_clearsRestriction(
            android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
        )
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @CannotSetPolicyTest(
        policy = [NetworkResetPolicyScopeDevice::class],
        includeNonDeviceAdminStates = false,
    )
    @Postsubmit(reason = "new test")
    fun setNetworkReset_notAllowed_throwsException() {
        assertThrows(SecurityException::class.java) {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(
                    NETWORK_RESET,
                    android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE,
                    NETWORK_RESET_DISALLOWED,
                )
        }
    }

    companion object {
        @JvmField @ClassRule val deviceState = DeviceState()
    }

    @JvmField
    @Rule
    val mCheckFlagsRule =
        RuleChain.outerRule(DeviceFlagsValueProvider.createCheckFlagsRule()).around(deviceState)
}
