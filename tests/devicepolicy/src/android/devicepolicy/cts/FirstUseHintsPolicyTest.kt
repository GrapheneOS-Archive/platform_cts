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

import android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER
import android.app.admin.flags.Flags as AdminFlags
import android.app.admin.policy.SystemPolicies.FIRST_USE_HINTS
import android.app.admin.policy.SystemPolicies.FIRST_USE_HINTS_DISABLED
import android.app.admin.policy.SystemPolicies.FIRST_USE_HINTS_ENABLED
import android.provider.Settings
import com.android.bedstead.enterprise.annotations.PolicyAppliesTest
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
import org.junit.Test
import org.junit.runner.RunWith

/** CTS tests for FIRST_USE_HINTS enum policy streamlining across DPCs and Scopes. */
@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(
    AdminFlags.FLAG_POLICY_STREAMLINING,
    AdminFlags.FLAG_POLICY_STREAMLINING_FIRST_USE_HINTS,
)
class FirstUseHintsPolicyTest {

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setPolicy",
                "android.provider.Settings.Secure#SKIP_FIRST_USE_HINTS",
            ]
    )
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [FirstUseHintsPolicyScopeUser::class])
    fun setPolicy_userScope_disabled_updatesSecureSettingToOne() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        try {
            remoteDpm.setPolicy_integer(
                FIRST_USE_HINTS,
                POLICY_SCOPE_USER,
                FIRST_USE_HINTS_DISABLED,
            )

            assertThat(
                    TestApis.settings()
                        .secure()
                        .getInt(deviceState.dpc().user(), Settings.Secure.SKIP_FIRST_USE_HINTS, 0)
                )
                .isEqualTo(1)
        } finally {
            remoteDpm.setPolicy_integer(FIRST_USE_HINTS, POLICY_SCOPE_USER, null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setPolicy",
                "android.provider.Settings.Secure#SKIP_FIRST_USE_HINTS",
            ]
    )
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [FirstUseHintsPolicyScopeUser::class])
    fun setPolicy_userScope_enabled_updatesSecureSettingToZero() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        try {
            remoteDpm.setPolicy_integer(
                FIRST_USE_HINTS,
                POLICY_SCOPE_USER,
                FIRST_USE_HINTS_DISABLED,
            )
            remoteDpm.setPolicy_integer(FIRST_USE_HINTS, POLICY_SCOPE_USER, FIRST_USE_HINTS_ENABLED)

            assertThat(
                    TestApis.settings()
                        .secure()
                        .getInt(deviceState.dpc().user(), Settings.Secure.SKIP_FIRST_USE_HINTS, 1)
                )
                .isEqualTo(0)
        } finally {
            remoteDpm.setPolicy_integer(FIRST_USE_HINTS, POLICY_SCOPE_USER, null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setPolicy",
                "android.provider.Settings.Secure#SKIP_FIRST_USE_HINTS",
            ]
    )
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [FirstUseHintsPolicyScopeUser::class])
    fun setPolicy_userScope_null_restoresSecureSettingToZero() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        try {
            remoteDpm.setPolicy_integer(
                FIRST_USE_HINTS,
                POLICY_SCOPE_USER,
                FIRST_USE_HINTS_DISABLED,
            )
            assertThat(
                    TestApis.settings()
                        .secure()
                        .getInt(deviceState.dpc().user(), Settings.Secure.SKIP_FIRST_USE_HINTS, 0)
                )
                .isEqualTo(1)

            remoteDpm.setPolicy_integer(FIRST_USE_HINTS, POLICY_SCOPE_USER, null)

            assertThat(
                    TestApis.settings()
                        .secure()
                        .getInt(deviceState.dpc().user(), Settings.Secure.SKIP_FIRST_USE_HINTS, 1)
                )
                .isEqualTo(0)
        } finally {
            remoteDpm.setPolicy_integer(FIRST_USE_HINTS, POLICY_SCOPE_USER, null)
        }
    }

    companion object {

        @Rule @ClassRule @JvmField val deviceState = DeviceState()
    }
}
