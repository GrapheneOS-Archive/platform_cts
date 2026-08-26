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

package android.devicepolicy.cts.dataleakprevention

import android.app.admin.dataleakprevention.AppDestinationMatcher
import android.app.admin.dataleakprevention.AppMatcher
import android.app.admin.dataleakprevention.AppSourceMatcher
import android.app.admin.dataleakprevention.DataLeakPreventionRule
import android.app.admin.dataleakprevention.DataLeakPreventionRules
import android.app.admin.dataleakprevention.DestinationMatcher
import android.app.admin.dataleakprevention.EnforcementAction
import android.app.admin.dataleakprevention.SourceMatcher
import android.app.admin.dataleakprevention.TransferAction
import android.app.admin.dataleakprevention.TransferActionMatcher
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.enterprise.policies.DataLeakPreventionRulesPolicy
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.Postsubmit
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequiresFlagsEnabled(android.app.dataleakprevention.flags.Flags.FLAG_ENABLE_DATA_LEAK_PREVENTION)
class DataLeakPreventionRulesTest {

    @get:Rule val mCheckFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#getDataLeakPreventionRules"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class])
    fun getDataLeakPreventionRules_default_returnsNull() {
        assertThat(sDeviceState.dpc().devicePolicyManager().dataLeakPreventionRules).isNull()
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#getDataLeakPreventionRules"])
    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class])
    fun getDataLeakPreventionRules_notAllowed_throwsSecurityException() {
        assertThrows(SecurityException::class.java) {
            sDeviceState.dpc().devicePolicyManager().dataLeakPreventionRules
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
                "android.app.admin.DevicePolicyManager#getDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class])
    fun setDataLeakPreventionRules_emptyPolicy_setsRules() {
        try {
            sDeviceState.dpc().devicePolicyManager().setDataLeakPreventionRules(EMPTY_POLICY)

            assertThat(sDeviceState.dpc().devicePolicyManager().dataLeakPreventionRules)
                .isEqualTo(EMPTY_POLICY)
        } finally {
            sDeviceState.dpc().devicePolicyManager().setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
                "android.app.admin.DevicePolicyManager#getDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class])
    fun setDataLeakPreventionRules_complexPolicy_setsRules() {
        try {
            sDeviceState.dpc().devicePolicyManager().setDataLeakPreventionRules(COMPLEX_POLICY)

            assertThat(sDeviceState.dpc().devicePolicyManager().dataLeakPreventionRules)
                .isEqualTo(COMPLEX_POLICY)
        } finally {
            sDeviceState.dpc().devicePolicyManager().setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
                "android.app.admin.DevicePolicyManager#getDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class])
    fun setDataLeakPreventionRules_clearsRules() {
        try {
            sDeviceState.dpc().devicePolicyManager().setDataLeakPreventionRules(COMPLEX_POLICY)
            sDeviceState.dpc().devicePolicyManager().setDataLeakPreventionRules(null)

            assertThat(sDeviceState.dpc().devicePolicyManager().dataLeakPreventionRules).isNull()
        } finally {
            sDeviceState.dpc().devicePolicyManager().setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setDataLeakPreventionRules"])
    @Postsubmit(reason = "new test")
    @CannotSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class])
    fun setDataLeakPreventionRules_notAllowed_throwsSecurityException() {
        assertThrows(SecurityException::class.java) {
            sDeviceState.dpc().devicePolicyManager().setDataLeakPreventionRules(COMPLEX_POLICY)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.EnforcementAction#createAllowWithHelpMessage",
                "android.app.admin.dataleakprevention.EnforcementAction#getBriefHelpMessage",
                "android.app.admin.dataleakprevention.EnforcementAction#getDetailedHelpMessage",
                "android.app.admin.dataleakprevention.EnforcementAction#getVerdict",
                "android.app.admin.dataleakprevention.EnforcementAction#isReportingEnabled",
            ]
    )
    @Postsubmit(reason = "new test")
    fun enforcementAction_createAllowWithHelpMessage() {
        val action =
            EnforcementAction.createAllowWithHelpMessage(
                /* reportingEnabled= */ true,
                "brief",
                "detailed",
            )
        assertThat(action.verdict).isEqualTo(EnforcementAction.VERDICT_ALLOWED)
        assertThat(action.isReportingEnabled).isTrue()
        assertThat(action.briefHelpMessage).isEqualTo("brief")
        assertThat(action.detailedHelpMessage).isEqualTo("detailed")
    }

    @Test
    @ApiTest(apis = ["android.app.admin.dataleakprevention.DataLeakPreventionRule.Builder#build"])
    @Postsubmit(reason = "new test")
    fun buildDataLeakPreventionRule_invalidRule_throwsException() {
        assertThrows(IllegalArgumentException::class.java, ::createInvalidRule)
    }

    companion object {
        @JvmField @ClassRule @Rule val sDeviceState = DeviceState()

        private val COMPLEX_POLICY = createComplexPolicy()
        private val EMPTY_POLICY = DataLeakPreventionRules(emptyList())

        /**
         * Creates an invalid {@link DataLeakPreventionRule}.
         *
         * The rule is invalid because currently {@link EnforcementAction.VERDICT_REDACTED} can only
         * be used with {@link TransferAction.ACTION_TYPE_SCREEN_CAPTURE}.
         */
        private fun createInvalidRule(): DataLeakPreventionRule {
            val enforcement =
                EnforcementAction(EnforcementAction.VERDICT_REDACTED, /* reportingEnabled= */ true)
            val transferMatcher =
                TransferActionMatcher(
                    listOf(TransferAction(TransferAction.ACTION_TYPE_DATA_TRANSFER))
                )
            return DataLeakPreventionRule.Builder("invalid_rule_1", enforcement)
                .setTransferActionMatcher(transferMatcher)
                .build()
        }

        private fun createComplexPolicy(): DataLeakPreventionRules {
            val ruleId = "rule_1"
            val sourceMatcher: SourceMatcher = AppSourceMatcher(AppMatcher(listOf("com.source")))
            val destMatcher: DestinationMatcher =
                AppDestinationMatcher(
                    intArrayOf(DestinationMatcher.USER_AFFILIATED_STATE_SELF),
                    AppMatcher(listOf("com.dest")),
                )
            val transferMatcher =
                TransferActionMatcher(
                    listOf(TransferAction(TransferAction.ACTION_TYPE_DATA_TRANSFER))
                )
            val enforcement =
                EnforcementAction(EnforcementAction.VERDICT_BLOCKED, /* reportingEnabled= */ true)
            val rule =
                DataLeakPreventionRule.Builder(ruleId, enforcement)
                    .setSourceMatcher(sourceMatcher)
                    .setDestinationMatcher(destMatcher)
                    .setTransferActionMatcher(transferMatcher)
                    .build()
            return DataLeakPreventionRules(listOf(rule))
        }
    }
}
