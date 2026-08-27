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
import android.app.admin.dataleakprevention.PortableStorageMatcher
import android.app.admin.dataleakprevention.SharedStorageMatcher
import android.app.admin.dataleakprevention.SourceMatcher
import android.app.admin.dataleakprevention.StorageDestinationMatcher
import android.app.admin.dataleakprevention.StorageMatcher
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
    fun setDataLeakPreventionRules_sharedStoragePolicy_setsRules() {
        try {
            sDeviceState
                .dpc()
                .devicePolicyManager()
                .setDataLeakPreventionRules(SHARED_STORAGE_POLICY)

            assertThat(sDeviceState.dpc().devicePolicyManager().dataLeakPreventionRules)
                .isEqualTo(SHARED_STORAGE_POLICY)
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
    fun setDataLeakPreventionRules_portableStoragePolicy_setsRules() {
        try {
            sDeviceState
                .dpc()
                .devicePolicyManager()
                .setDataLeakPreventionRules(PORTABLE_STORAGE_POLICY)

            assertThat(sDeviceState.dpc().devicePolicyManager().dataLeakPreventionRules)
                .isEqualTo(PORTABLE_STORAGE_POLICY)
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
    fun setDataLeakPreventionRules_printPolicy_setsRules() {
        try {
            sDeviceState.dpc().devicePolicyManager().setDataLeakPreventionRules(PRINT_POLICY)

            assertThat(sDeviceState.dpc().devicePolicyManager().dataLeakPreventionRules)
                .isEqualTo(PRINT_POLICY)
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

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionRule.Builder#setDestinationMatcher"
            ]
    )
    @Postsubmit(reason = "new test")
    fun buildDataLeakPreventionRule_withSharedStorageDestinationMatcher_buildsCorrectly() {
        val sourceMatcher: SourceMatcher = AppSourceMatcher(AppMatcher(listOf("com.source")))
        val destMatcher: DestinationMatcher =
            StorageDestinationMatcher(
                SharedStorageMatcher(intArrayOf(DestinationMatcher.USER_AFFILIATED_STATE_SELF))
            )
        val transferMatcher =
            TransferActionMatcher(listOf(TransferAction(TransferAction.ACTION_TYPE_DATA_TRANSFER)))
        val enforcement =
            EnforcementAction(EnforcementAction.VERDICT_BLOCKED, /* reportingEnabled= */ true)

        val rule =
            DataLeakPreventionRule.Builder("rule_shared_storage", enforcement)
                .setSourceMatcher(sourceMatcher)
                .setDestinationMatcher(destMatcher)
                .setTransferActionMatcher(transferMatcher)
                .build()

        assertThat(rule.ruleId).isEqualTo("rule_shared_storage")
        assertThat(rule.sourceMatcher).isEqualTo(sourceMatcher)
        assertThat(rule.destinationMatcher).isEqualTo(destMatcher)
        assertThat(rule.transferActionMatcher).isEqualTo(transferMatcher)
        assertThat(rule.enforcementAction).isEqualTo(enforcement)
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionRule.Builder#setDestinationMatcher"
            ]
    )
    @Postsubmit(reason = "new test")
    fun buildDataLeakPreventionRule_withPortableStorageDestinationMatcher_buildsCorrectly() {
        val sourceMatcher: SourceMatcher = AppSourceMatcher(AppMatcher(listOf("com.source")))
        val destMatcher: DestinationMatcher = StorageDestinationMatcher(PortableStorageMatcher())
        val transferMatcher =
            TransferActionMatcher(listOf(TransferAction(TransferAction.ACTION_TYPE_DATA_TRANSFER)))
        val enforcement =
            EnforcementAction(EnforcementAction.VERDICT_BLOCKED, /* reportingEnabled= */ true)

        val rule =
            DataLeakPreventionRule.Builder("rule_portable_storage", enforcement)
                .setSourceMatcher(sourceMatcher)
                .setDestinationMatcher(destMatcher)
                .setTransferActionMatcher(transferMatcher)
                .build()

        assertThat(rule.ruleId).isEqualTo("rule_portable_storage")
        assertThat(rule.sourceMatcher).isEqualTo(sourceMatcher)
        assertThat(rule.destinationMatcher).isEqualTo(destMatcher)
        assertThat(rule.transferActionMatcher).isEqualTo(transferMatcher)
        assertThat(rule.enforcementAction).isEqualTo(enforcement)
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionRule.Builder#setTransferActionMatcher"
            ]
    )
    @Postsubmit(reason = "new test")
    fun buildDataLeakPreventionRule_withPrintTransferAction_buildsCorrectly() {
        val sourceMatcher: SourceMatcher = AppSourceMatcher(AppMatcher(listOf("com.source")))
        val transferMatcher =
            TransferActionMatcher(listOf(TransferAction(TransferAction.ACTION_TYPE_PRINT)))
        val enforcement =
            EnforcementAction(EnforcementAction.VERDICT_BLOCKED, /* reportingEnabled= */ true)

        val rule =
            DataLeakPreventionRule.Builder("rule_print", enforcement)
                .setSourceMatcher(sourceMatcher)
                .setTransferActionMatcher(transferMatcher)
                .build()

        assertThat(rule.ruleId).isEqualTo("rule_print")
        assertThat(rule.sourceMatcher).isEqualTo(sourceMatcher)
        assertThat(rule.transferActionMatcher).isEqualTo(transferMatcher)
        assertThat(rule.enforcementAction).isEqualTo(enforcement)
    }

    @Test
    @ApiTest(
        apis = ["android.app.admin.dataleakprevention.StorageDestinationMatcher#getStorageMatcher"]
    )
    @Postsubmit(reason = "new test")
    fun storageDestinationMatcher_sharedStorage_returnsCorrectStorageMatcher() {
        val storageMatcher =
            SharedStorageMatcher(intArrayOf(DestinationMatcher.USER_AFFILIATED_STATE_SELF))
        val destMatcher = StorageDestinationMatcher(storageMatcher)

        assertThat(destMatcher.storageMatcher).isEqualTo(storageMatcher)
    }

    @Test
    @ApiTest(
        apis = ["android.app.admin.dataleakprevention.StorageDestinationMatcher#getStorageMatcher"]
    )
    @Postsubmit(reason = "new test")
    fun storageDestinationMatcher_portableStorage_returnsCorrectStorageMatcher() {
        val storageMatcher = PortableStorageMatcher()
        val destMatcher = StorageDestinationMatcher(storageMatcher)

        assertThat(destMatcher.storageMatcher).isEqualTo(storageMatcher)
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.StorageDestinationMatcher#StorageDestinationMatcher"
            ]
    )
    @Postsubmit(reason = "new test")
    fun storageDestinationMatcher_nullStorageMatcher_throwsException() {
        assertThrows(IllegalArgumentException::class.java) {
            @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
            StorageDestinationMatcher(null!!)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.StorageDestinationMatcher#StorageDestinationMatcher"
            ]
    )
    @Postsubmit(reason = "new test")
    fun storageDestinationMatcher_invalidStorageMatcher_throwsException() {
        val customMatcher = object : StorageMatcher {}
        assertThrows(IllegalArgumentException::class.java) {
            StorageDestinationMatcher(customMatcher)
        }
    }

    @Test
    @ApiTest(
        apis = ["android.app.admin.dataleakprevention.SharedStorageMatcher#getUserAffiliatedStates"]
    )
    @Postsubmit(reason = "new test")
    fun sharedStorageMatcher_returnsCorrectUserAffiliatedStates() {
        val userAffiliatedStates =
            intArrayOf(
                DestinationMatcher.USER_AFFILIATED_STATE_SELF,
                DestinationMatcher.USER_AFFILIATED_STATE_AFFILIATED,
                DestinationMatcher.USER_AFFILIATED_STATE_OTHER,
            )
        val matcher = SharedStorageMatcher(userAffiliatedStates)

        assertThat(matcher.userAffiliatedStates).isEqualTo(userAffiliatedStates)
    }

    @Test
    @ApiTest(
        apis = ["android.app.admin.dataleakprevention.SharedStorageMatcher#SharedStorageMatcher"]
    )
    @Postsubmit(reason = "new test")
    fun sharedStorageMatcher_nullUserAffiliatedStates_throwsException() {
        assertThrows(NullPointerException::class.java) {
            @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS") SharedStorageMatcher(null!!)
        }
    }

    @Test
    @ApiTest(
        apis = ["android.app.admin.dataleakprevention.SharedStorageMatcher#SharedStorageMatcher"]
    )
    @Postsubmit(reason = "new test")
    fun sharedStorageMatcher_invalidUserAffiliatedState_throwsException() {
        assertThrows(IllegalArgumentException::class.java) { SharedStorageMatcher(intArrayOf(-1)) }
    }

    @Test
    @ApiTest(
        apis =
            ["android.app.admin.dataleakprevention.PortableStorageMatcher#PortableStorageMatcher"]
    )
    @Postsubmit(reason = "new test")
    fun portableStorageMatcher_constructsSuccessfully() {
        val matcher = PortableStorageMatcher()
        assertThat(matcher).isNotNull()
    }

    companion object {
        @JvmField @ClassRule @Rule val sDeviceState = DeviceState()

        private val COMPLEX_POLICY = createComplexPolicy()
        private val EMPTY_POLICY = DataLeakPreventionRules(emptyList())
        private val SHARED_STORAGE_POLICY = createSharedStoragePolicy()
        private val PORTABLE_STORAGE_POLICY = createPortableStoragePolicy()
        private val PRINT_POLICY = createPrintPolicy()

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

        private fun createSharedStoragePolicy(): DataLeakPreventionRules {
            val ruleId = "rule_shared_storage"
            val sourceMatcher: SourceMatcher = AppSourceMatcher(AppMatcher(listOf("com.source")))
            val destMatcher: DestinationMatcher =
                StorageDestinationMatcher(
                    SharedStorageMatcher(
                        intArrayOf(
                            DestinationMatcher.USER_AFFILIATED_STATE_SELF,
                            DestinationMatcher.USER_AFFILIATED_STATE_AFFILIATED,
                        )
                    )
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

        private fun createPortableStoragePolicy(): DataLeakPreventionRules {
            val ruleId = "rule_portable_storage"
            val sourceMatcher: SourceMatcher = AppSourceMatcher(AppMatcher(listOf("com.source")))
            val destMatcher: DestinationMatcher =
                StorageDestinationMatcher(PortableStorageMatcher())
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

        private fun createPrintPolicy(): DataLeakPreventionRules {
            val ruleId = "rule_print"
            val sourceMatcher: SourceMatcher = AppSourceMatcher(AppMatcher(listOf("com.source")))
            val transferMatcher =
                TransferActionMatcher(listOf(TransferAction(TransferAction.ACTION_TYPE_PRINT)))
            val enforcement =
                EnforcementAction(EnforcementAction.VERDICT_BLOCKED, /* reportingEnabled= */ true)
            val rule =
                DataLeakPreventionRule.Builder(ruleId, enforcement)
                    .setSourceMatcher(sourceMatcher)
                    .setTransferActionMatcher(transferMatcher)
                    .build()
            return DataLeakPreventionRules(listOf(rule))
        }

        private fun createComplexPolicy(): DataLeakPreventionRules {
            val appRule =
                DataLeakPreventionRule.Builder(
                        "rule_app",
                        EnforcementAction(
                            EnforcementAction.VERDICT_BLOCKED,
                            /* reportingEnabled= */ true,
                        ),
                    )
                    .setSourceMatcher(AppSourceMatcher(AppMatcher(listOf("com.source"))))
                    .setDestinationMatcher(
                        AppDestinationMatcher(
                            intArrayOf(DestinationMatcher.USER_AFFILIATED_STATE_SELF),
                            AppMatcher(listOf("com.dest")),
                        )
                    )
                    .setTransferActionMatcher(
                        TransferActionMatcher(
                            listOf(TransferAction(TransferAction.ACTION_TYPE_DATA_TRANSFER))
                        )
                    )
                    .build()

            val sharedStorageRule =
                DataLeakPreventionRule.Builder(
                        "rule_shared_storage",
                        EnforcementAction(
                            EnforcementAction.VERDICT_BLOCKED,
                            /* reportingEnabled= */ false,
                        ),
                    )
                    .setSourceMatcher(AppSourceMatcher(AppMatcher(listOf("com.source.storage"))))
                    .setDestinationMatcher(
                        StorageDestinationMatcher(
                            SharedStorageMatcher(
                                intArrayOf(DestinationMatcher.USER_AFFILIATED_STATE_OTHER)
                            )
                        )
                    )
                    .setTransferActionMatcher(
                        TransferActionMatcher(
                            listOf(TransferAction(TransferAction.ACTION_TYPE_DATA_TRANSFER))
                        )
                    )
                    .build()

            val portableStorageRule =
                DataLeakPreventionRule.Builder(
                        "rule_portable_storage",
                        EnforcementAction(
                            EnforcementAction.VERDICT_BLOCKED,
                            /* reportingEnabled= */ true,
                        ),
                    )
                    .setSourceMatcher(AppSourceMatcher(AppMatcher(listOf("com.source.usb"))))
                    .setDestinationMatcher(StorageDestinationMatcher(PortableStorageMatcher()))
                    .setTransferActionMatcher(
                        TransferActionMatcher(
                            listOf(TransferAction(TransferAction.ACTION_TYPE_DATA_TRANSFER))
                        )
                    )
                    .build()

            val printRule =
                DataLeakPreventionRule.Builder(
                        "rule_print",
                        EnforcementAction(
                            EnforcementAction.VERDICT_BLOCKED,
                            /* reportingEnabled= */ true,
                        ),
                    )
                    .setSourceMatcher(AppSourceMatcher(AppMatcher(listOf("com.source.print"))))
                    .setTransferActionMatcher(
                        TransferActionMatcher(
                            listOf(TransferAction(TransferAction.ACTION_TYPE_PRINT))
                        )
                    )
                    .build()

            return DataLeakPreventionRules(
                listOf(appRule, sharedStorageRule, portableStorageRule, printRule)
            )
        }
    }
}
