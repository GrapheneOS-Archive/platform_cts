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
import android.app.admin.policy.DeviceConnectivityManagement.Vpn.USER_CONFIGURED_VPN
import android.app.admin.policy.DeviceConnectivityManagement.Vpn.USER_CONFIGURED_VPN_ALLOWED
import android.app.admin.policy.DeviceConnectivityManagement.Vpn.USER_CONFIGURED_VPN_DISALLOWED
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
@RequireFlagsEnabled(
    Flags.FLAG_POLICY_STREAMLINING,
    Flags.FLAG_POLICY_STREAMLINING_USER_CONFIGURED_VPN,
)
class UserConfiguredVpnTest {

    private fun setUserConfiguredVpn_disallowed_setsRestriction(scope: Int) {
        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(USER_CONFIGURED_VPN, scope, USER_CONFIGURED_VPN_DISALLOWED)
            assertThat(
                    TestApis.devicePolicy()
                        .userRestrictions()
                        .isSet(UserManager.DISALLOW_CONFIG_VPN)
                )
                .isTrue()
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(USER_CONFIGURED_VPN, scope, USER_CONFIGURED_VPN_ALLOWED)
        }
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [UserConfiguredVpnPolicyScopeUser::class])
    fun setUserConfiguredVpn_disallowed_setsRestriction_scopeUser() {
        setUserConfiguredVpn_disallowed_setsRestriction(
            android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER
        )
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [UserConfiguredVpnPolicyScopeDevice::class])
    fun setUserConfiguredVpn_disallowed_setsRestriction_scopeDevice() {
        setUserConfiguredVpn_disallowed_setsRestriction(
            android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
        )
    }

    private fun setUserConfiguredVpn_allowed_clearsRestriction(scope: Int) {
        try {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(USER_CONFIGURED_VPN, scope, USER_CONFIGURED_VPN_DISALLOWED)

            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(USER_CONFIGURED_VPN, scope, USER_CONFIGURED_VPN_ALLOWED)

            assertThat(
                    TestApis.devicePolicy()
                        .userRestrictions()
                        .isSet(UserManager.DISALLOW_CONFIG_VPN)
                )
                .isFalse()
        } finally {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(USER_CONFIGURED_VPN, scope, USER_CONFIGURED_VPN_ALLOWED)
        }
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [UserConfiguredVpnPolicyScopeUser::class])
    fun setUserConfiguredVpn_allowed_clearsRestriction_scopeUser() {
        setUserConfiguredVpn_allowed_clearsRestriction(
            android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER
        )
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [UserConfiguredVpnPolicyScopeDevice::class])
    fun setUserConfiguredVpn_allowed_clearsRestriction_scopeDevice() {
        setUserConfiguredVpn_allowed_clearsRestriction(
            android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
        )
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @CannotSetPolicyTest(
        policy =
            [UserConfiguredVpnPolicyScopeUser::class, UserConfiguredVpnPolicyScopeDevice::class],
        includeNonDeviceAdminStates = false,
    )
    @Postsubmit(reason = "new test")
    fun setUserConfiguredVpn_notAllowed_throwsException() {
        assertThrows(SecurityException::class.java) {
            deviceState
                .dpc()
                .devicePolicyManager()
                .setPolicy_integer(
                    USER_CONFIGURED_VPN,
                    android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER,
                    USER_CONFIGURED_VPN_DISALLOWED,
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
