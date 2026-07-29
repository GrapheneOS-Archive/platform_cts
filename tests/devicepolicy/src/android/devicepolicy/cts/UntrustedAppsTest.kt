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
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER
import android.app.admin.flags.Flags
import android.app.admin.policy.AdvancedSecurityOverrides.UNTRUSTED_APPS
import android.app.admin.policy.AdvancedSecurityOverrides.UNTRUSTED_APPS_ALLOWED
import android.app.admin.policy.AdvancedSecurityOverrides.UNTRUSTED_APPS_DISALLOWED
import android.os.UserManager
import android.platform.test.flag.junit.DeviceFlagsValueProvider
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
@RequireFlagsEnabled(
    Flags.FLAG_POLICY_STREAMLINING,
    Flags.FLAG_POLICY_STREAMLINING_UNTRUSTED_APPS,
)
class UntrustedAppsTest {

    private fun dpm() = deviceState.dpc().devicePolicyManager()

    private fun resetPolicy(scope: Int) {
        dpm().setPolicy_integer(UNTRUSTED_APPS, scope, null)
    }

    private fun getRestrictionForScope(scope: Int): String {
        return if (scope == POLICY_SCOPE_USER) {
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES
        } else {
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY
        }
    }

    private fun getOtherRestrictionForScope(scope: Int): String {
        return if (scope == POLICY_SCOPE_USER) {
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY
        } else {
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES
        }
    }

    private fun setUntrustedApps_disallowed_setsRestriction(scope: Int) {
        val restriction = getRestrictionForScope(scope)
        val otherRestriction = getOtherRestrictionForScope(scope)
        try {
            dpm().setPolicy_integer(UNTRUSTED_APPS, scope, UNTRUSTED_APPS_DISALLOWED)
            assertThat(
                    TestApis.devicePolicy()
                        .userRestrictions()
                        .isSet(restriction)
                )
                .isTrue()
            assertThat(
                    TestApis.devicePolicy()
                        .userRestrictions()
                        .isSet(otherRestriction)
                )
                .isFalse()
        } finally {
            resetPolicy(scope)
        }
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [UntrustedAppsPolicyScopeUser::class], singleTestOnly = true)
    fun setUntrustedApps_disallowed_setsRestriction_scopeUser() {
        setUntrustedApps_disallowed_setsRestriction(POLICY_SCOPE_USER)
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [UntrustedAppsPolicyScopeDevice::class], singleTestOnly = true)
    fun setUntrustedApps_disallowed_setsRestriction_scopeDevice() {
        setUntrustedApps_disallowed_setsRestriction(POLICY_SCOPE_DEVICE)
    }

    private fun setUntrustedApps_allowed_clearsRestrictions(scope: Int) {
        val restriction = getRestrictionForScope(scope)
        val otherRestriction = getOtherRestrictionForScope(scope)
        try {
            dpm().setPolicy_integer(UNTRUSTED_APPS, scope, UNTRUSTED_APPS_DISALLOWED)
            dpm().setPolicy_integer(UNTRUSTED_APPS, scope, UNTRUSTED_APPS_ALLOWED)

            assertThat(
                    TestApis.devicePolicy()
                        .userRestrictions()
                        .isSet(restriction)
                )
                .isFalse()
            assertThat(
                    TestApis.devicePolicy()
                        .userRestrictions()
                        .isSet(otherRestriction)
                )
                .isFalse()
        } finally {
            resetPolicy(scope)
        }
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [UntrustedAppsPolicyScopeUser::class], singleTestOnly = true)
    fun setUntrustedApps_allowed_clearsRestriction_scopeUser() {
        setUntrustedApps_allowed_clearsRestrictions(POLICY_SCOPE_USER)
    }

    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [UntrustedAppsPolicyScopeDevice::class], singleTestOnly = true)
    fun setUntrustedApps_allowed_clearsRestriction_scopeDevice() {
        setUntrustedApps_allowed_clearsRestrictions(POLICY_SCOPE_DEVICE)
    }

    companion object {
        @JvmField
        @ClassRule
        @Rule
        val deviceState = DeviceState()
    }

    @get:Rule
    val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
}
