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
import android.app.admin.dataleakprevention.CheckContentUriAccessParams
import android.app.admin.dataleakprevention.CheckContentUriOperationParams
import android.app.admin.dataleakprevention.DataLeakPreventionManager
import android.app.admin.dataleakprevention.DataLeakPreventionRule
import android.app.admin.dataleakprevention.DataLeakPreventionRules
import android.app.admin.dataleakprevention.DataLeakPreventionVerdictAllow
import android.app.admin.dataleakprevention.DataLeakPreventionVerdictBlock
import android.app.admin.dataleakprevention.DestinationMatcher
import android.app.admin.dataleakprevention.EnforcementAction
import android.app.admin.dataleakprevention.SharedStorageMatcher
import android.app.admin.dataleakprevention.StorageDestinationMatcher
import android.app.admin.dataleakprevention.TransferAction
import android.app.admin.dataleakprevention.TransferActionMatcher
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.print.PrintJobInfo
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.enterprise.policies.DataLeakPreventionRulesPolicy
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.Postsubmit
import com.android.bedstead.nene.TestApis
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequiresFlagsEnabled(android.app.dataleakprevention.flags.Flags.FLAG_ENABLE_DATA_LEAK_PREVENTION)
class DataLeakPreventionManagerTest {

    @get:Rule val mCheckFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#isDataLeakPreventionEnabled"
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class])
    fun isDataLeakPreventionEnabled_default_returnsFalse() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!

        assertThat(dlpManager.isDataLeakPreventionEnabled).isFalse()
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#isDataLeakPreventionEnabled",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun isDataLeakPreventionEnabled_policySet_returnsTrue() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!

        try {
            devicePolicyManager.setDataLeakPreventionRules(COMPLEX_POLICY)

            assertThat(dlpManager.isDataLeakPreventionEnabled).isTrue()
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#isDataLeakPreventionEnabled",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun isDataLeakPreventionEnabled_policyCleared_returnsFalse() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!

        try {
            devicePolicyManager.setDataLeakPreventionRules(COMPLEX_POLICY)
            devicePolicyManager.setDataLeakPreventionRules(null)

            assertThat(dlpManager.isDataLeakPreventionEnabled).isFalse()
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.dataleakprevention.CheckContentUriAccessParams#builder"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriAccess_nullUri_throwsException() {
        assertThrows(NullPointerException::class.java) {
            @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
            CheckContentUriAccessParams.builder(
                null!!,
                Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.dataleakprevention.CheckContentUriAccessParams#builder"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriAccess_negativeUid_throwsException() {
        assertThrows(IllegalArgumentException::class.java) {
            CheckContentUriAccessParams.builder(
                SETTINGS_CONTENT_URI,
                -1,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    @Test
    @ApiTest(
        apis =
            ["android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriAccess"]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriAccess_nullParams_throwsException() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!

        assertThrows(NullPointerException::class.java) {
            @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
            dlpManager.checkContentUriAccess(
                null!!,
                DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
            )
        }
    }

    @Test
    @ApiTest(
        apis =
            ["android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriAccess"]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriAccess_nonContentUri_returnsAllow() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val params =
            CheckContentUriAccessParams.builder(
                    NON_CONTENT_URI,
                    Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                .build()

        val verdict =
            dlpManager.checkContentUriAccess(
                params,
                DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
            )

        assertThat(verdict.isAllow).isTrue()
        assertThat(verdict.isBlock).isFalse()
        assertThat(verdict).isInstanceOf(DataLeakPreventionVerdictAllow::class.java)
    }

    @Test
    @ApiTest(
        apis =
            ["android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriAccess"]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class])
    fun checkContentUriAccess_defaultNoPolicy_returnsAllow() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val params =
            CheckContentUriAccessParams.builder(
                    SETTINGS_CONTENT_URI,
                    Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                .build()

        val verdict =
            dlpManager.checkContentUriAccess(
                params,
                DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
            )

        assertThat(verdict.isAllow).isTrue()
        assertThat(verdict.isBlock).isFalse()
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriAccess",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriAccess_policySet_matchingBlockedRule_returnsBlock() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val policy = createBlockingPolicy(SETTINGS_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)

        try {
            devicePolicyManager.setDataLeakPreventionRules(policy)
            val params =
                CheckContentUriAccessParams.builder(
                        SETTINGS_CONTENT_URI,
                        Process.myUid(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                    .build()

            val verdict =
                dlpManager.checkContentUriAccess(
                    params,
                    DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
                )

            assertThat(verdict.isBlock).isTrue()
            assertThat(verdict.isAllow).isFalse()
            assertThat(verdict).isInstanceOf(DataLeakPreventionVerdictBlock::class.java)
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriAccess",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriAccess_policySet_notMatchingRule_returnsAllow() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val policy = createBlockingPolicy("com.other.unrelated.package", TEST_APP_PACKAGE_NAME)

        try {
            devicePolicyManager.setDataLeakPreventionRules(policy)
            val params =
                CheckContentUriAccessParams.builder(
                        SETTINGS_CONTENT_URI,
                        Process.myUid(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                    .build()

            val verdict =
                dlpManager.checkContentUriAccess(
                    params,
                    DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
                )

            assertThat(verdict.isAllow).isTrue()
            assertThat(verdict.isBlock).isFalse()
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriAccess",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriAccess_policyCleared_returnsAllow() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val policy = createBlockingPolicy(SETTINGS_PACKAGE_NAME, TEST_APP_PACKAGE_NAME)

        try {
            devicePolicyManager.setDataLeakPreventionRules(policy)
            devicePolicyManager.setDataLeakPreventionRules(null)
            val params =
                CheckContentUriAccessParams.builder(
                        SETTINGS_CONTENT_URI,
                        Process.myUid(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                    .build()

            val verdict =
                dlpManager.checkContentUriAccess(
                    params,
                    DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
                )

            assertThat(verdict.isAllow).isTrue()
            assertThat(verdict.isBlock).isFalse()
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriAccess",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriAccess_writeMode_evaluatesWriteFlow() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val policy = createBlockingPolicy(TEST_APP_PACKAGE_NAME, SETTINGS_PACKAGE_NAME)

        try {
            devicePolicyManager.setDataLeakPreventionRules(policy)
            val params =
                CheckContentUriAccessParams.builder(
                        SETTINGS_CONTENT_URI,
                        Process.myUid(),
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                    .build()

            val verdict =
                dlpManager.checkContentUriAccess(
                    params,
                    DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
                )

            assertThat(verdict.isBlock).isTrue()
            assertThat(verdict.isAllow).isFalse()
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.dataleakprevention.CheckContentUriOperationParams#builder"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriOperation_nullSourceUri_throwsException() {
        assertThrows(NullPointerException::class.java) {
            @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
            CheckContentUriOperationParams.builder(null!!, CONTACTS_CONTENT_URI)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.dataleakprevention.CheckContentUriOperationParams#builder"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriOperation_nullDestinationUri_throwsException() {
        assertThrows(NullPointerException::class.java) {
            @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
            CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, null!!)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriOperation"
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriOperation_nullParams_throwsException() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!

        assertThrows(NullPointerException::class.java) {
            @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
            dlpManager.checkContentUriOperation(
                null!!,
                DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
            )
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriOperation"
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriOperation_nonContentUri_returnsAllow() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val params1 =
            CheckContentUriOperationParams.builder(NON_CONTENT_URI, CONTACTS_CONTENT_URI).build()

        val verdict1 =
            dlpManager.checkContentUriOperation(
                params1,
                DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
            )
        assertThat(verdict1.isAllow).isTrue()

        val params2 =
            CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, NON_CONTENT_URI).build()

        val verdict2 =
            dlpManager.checkContentUriOperation(
                params2,
                DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
            )
        assertThat(verdict2.isAllow).isTrue()
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriOperation"
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class])
    fun checkContentUriOperation_defaultNoPolicy_returnsAllow() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val params =
            CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                .build()

        val verdict =
            dlpManager.checkContentUriOperation(
                params,
                DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
            )

        assertThat(verdict.isAllow).isTrue()
        assertThat(verdict.isBlock).isFalse()
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriOperation",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriOperation_policySet_matchingBlockedRule_returnsBlock() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val policy = createBlockingPolicy(SETTINGS_PACKAGE_NAME, CONTACTS_PACKAGE_NAME)

        try {
            devicePolicyManager.setDataLeakPreventionRules(policy)
            val params =
                CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                    .setFileOperationType(
                        CheckContentUriOperationParams.FILE_OPERATION_TYPE_COPY_AND_PASTE
                    )
                    .build()

            val verdict =
                dlpManager.checkContentUriOperation(
                    params,
                    DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
                )

            assertThat(verdict.isBlock).isTrue()
            assertThat(verdict.isAllow).isFalse()
            assertThat(verdict).isInstanceOf(DataLeakPreventionVerdictBlock::class.java)
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriOperation",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriOperation_policySet_notMatchingRule_returnsAllow() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val policy = createBlockingPolicy("com.other.unrelated.package", CONTACTS_PACKAGE_NAME)

        try {
            devicePolicyManager.setDataLeakPreventionRules(policy)
            val params =
                CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                    .build()

            val verdict =
                dlpManager.checkContentUriOperation(
                    params,
                    DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
                )

            assertThat(verdict.isAllow).isTrue()
            assertThat(verdict.isBlock).isFalse()
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriOperation",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriOperation_policyCleared_returnsAllow() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val policy = createBlockingPolicy(SETTINGS_PACKAGE_NAME, CONTACTS_PACKAGE_NAME)

        try {
            devicePolicyManager.setDataLeakPreventionRules(policy)
            devicePolicyManager.setDataLeakPreventionRules(null)
            val params =
                CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                    .build()

            val verdict =
                dlpManager.checkContentUriOperation(
                    params,
                    DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
                )

            assertThat(verdict.isAllow).isTrue()
            assertThat(verdict.isBlock).isFalse()
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriOperation",
                "android.app.admin.DevicePolicyManager#setDataLeakPreventionRules",
            ]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkContentUriOperation_sharedStoragePolicy_matchingBlockedRule_returnsBlock() {
        val devicePolicyManager = sDeviceState.dpc().devicePolicyManager()
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val policy = createSharedStorageBlockingPolicy(SETTINGS_PACKAGE_NAME)

        try {
            devicePolicyManager.setDataLeakPreventionRules(policy)
            val params =
                CheckContentUriOperationParams.builder(
                        SETTINGS_CONTENT_URI,
                        MEDIA_DOCUMENTS_CONTENT_URI,
                    )
                    .setFileOperationType(
                        CheckContentUriOperationParams.FILE_OPERATION_TYPE_COPY_AND_PASTE
                    )
                    .build()

            val verdict =
                dlpManager.checkContentUriOperation(
                    params,
                    DataLeakPreventionManager.UI_HANDLING_MODE_SILENT,
                )

            assertThat(verdict.isBlock).isTrue()
            assertThat(verdict.isAllow).isFalse()
        } finally {
            devicePolicyManager.setDataLeakPreventionRules(null)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#builder",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#getUri",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#getUid",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#getModeFlags",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#getFilePath",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams.Builder#build",
            ]
    )
    @Postsubmit(reason = "new test")
    fun checkContentUriAccessParams_builder_defaultValues() {
        val params =
            CheckContentUriAccessParams.builder(
                    SETTINGS_CONTENT_URI,
                    Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                .build()

        assertThat(params.uri).isEqualTo(SETTINGS_CONTENT_URI)
        assertThat(params.uid).isEqualTo(Process.myUid())
        assertThat(params.modeFlags).isEqualTo(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertThat(params.filePath).isNull()
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#builder",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#getUri",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#getUid",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#getFilePath",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#getModeFlags",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams.Builder#setFilePath",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams.Builder#build",
            ]
    )
    @Postsubmit(reason = "new test")
    fun checkContentUriAccessParams_builder_customValues() {
        val filePath = "/data/user/0/com.example/test.txt"
        val modeFlags =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val params =
            CheckContentUriAccessParams.builder(SETTINGS_CONTENT_URI, Process.myUid(), modeFlags)
                .setFilePath(filePath)
                .build()

        assertThat(params.uri).isEqualTo(SETTINGS_CONTENT_URI)
        assertThat(params.uid).isEqualTo(Process.myUid())
        assertThat(params.filePath).isEqualTo(filePath)
        assertThat(params.modeFlags).isEqualTo(modeFlags)
    }

    @Test
    @ApiTest(apis = ["android.app.admin.dataleakprevention.CheckContentUriAccessParams#builder"])
    @Postsubmit(reason = "new test")
    fun checkContentUriAccessParams_invalidModeFlags_throwsException() {
        assertThrows(IllegalArgumentException::class.java) {
            CheckContentUriAccessParams.builder(SETTINGS_CONTENT_URI, Process.myUid(), 0)
        }
    }

    @Test
    @ApiTest(
        apis =
            ["android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriAccess"]
    )
    @Postsubmit(reason = "new test")
    fun checkContentUriAccessParams_invalidUiHandlingMode_throwsException() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val params =
            CheckContentUriAccessParams.builder(
                    SETTINGS_CONTENT_URI,
                    Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                .build()

        assertThrows(IllegalArgumentException::class.java) {
            dlpManager.checkContentUriAccess(params, -1)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams#builder",
                "android.app.admin.dataleakprevention.CheckContentUriAccessParams.Builder#build",
            ]
    )
    @Postsubmit(reason = "new test")
    fun checkContentUriAccessParams_equalsAndHashCode() {
        val params1 =
            CheckContentUriAccessParams.builder(
                    SETTINGS_CONTENT_URI,
                    Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                .setFilePath("/path/to/file")
                .build()
        val params2 =
            CheckContentUriAccessParams.builder(
                    SETTINGS_CONTENT_URI,
                    Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                .setFilePath("/path/to/file")
                .build()
        val params3 =
            CheckContentUriAccessParams.builder(
                    SETTINGS_CONTENT_URI,
                    Process.myUid(),
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                .setFilePath("/path/to/file")
                .build()
        val params4 =
            CheckContentUriAccessParams.builder(
                    CONTACTS_CONTENT_URI,
                    Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                .setFilePath("/path/to/file")
                .build()
        val params5 =
            CheckContentUriAccessParams.builder(
                    SETTINGS_CONTENT_URI,
                    Process.myUid(),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                .setFilePath("/other/path/to/file")
                .build()

        assertThat(params1).isEqualTo(params2)
        assertThat(params1.hashCode()).isEqualTo(params2.hashCode())
        assertThat(params1).isNotEqualTo(params3)
        assertThat(params1).isNotEqualTo(params4)
        assertThat(params1).isNotEqualTo(params5)
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams#builder",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams#getSource",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams#getDestination",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams#getFileOperationType",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams.Builder#build",
            ]
    )
    @Postsubmit(reason = "new test")
    fun checkContentUriOperationParams_builder_defaultValues() {
        val params =
            CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                .build()

        assertThat(params.source).isEqualTo(SETTINGS_CONTENT_URI)
        assertThat(params.destination).isEqualTo(CONTACTS_CONTENT_URI)
        assertThat(params.fileOperationType)
            .isEqualTo(CheckContentUriOperationParams.FILE_OPERATION_TYPE_UNKNOWN)
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams#builder",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams#getSource",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams#getDestination",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams#getFileOperationType",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams.Builder#setFileOperationType",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams.Builder#build",
            ]
    )
    @Postsubmit(reason = "new test")
    fun checkContentUriOperationParams_builder_customValues() {
        val params =
            CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                .setFileOperationType(
                    CheckContentUriOperationParams.FILE_OPERATION_TYPE_COPY_AND_PASTE
                )
                .build()

        assertThat(params.source).isEqualTo(SETTINGS_CONTENT_URI)
        assertThat(params.destination).isEqualTo(CONTACTS_CONTENT_URI)
        assertThat(params.fileOperationType)
            .isEqualTo(CheckContentUriOperationParams.FILE_OPERATION_TYPE_COPY_AND_PASTE)
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.DataLeakPreventionManager#checkContentUriOperation"
            ]
    )
    @Postsubmit(reason = "new test")
    fun checkContentUriOperationParams_invalidUiHandlingMode_throwsException() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val params =
            CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                .build()

        assertThrows(IllegalArgumentException::class.java) {
            dlpManager.checkContentUriOperation(params, -1)
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams#builder",
                "android.app.admin.dataleakprevention.CheckContentUriOperationParams.Builder#build",
            ]
    )
    @Postsubmit(reason = "new test")
    fun checkContentUriOperationParams_equalsAndHashCode() {
        val params1 =
            CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                .setFileOperationType(CheckContentUriOperationParams.FILE_OPERATION_TYPE_MOVE)
                .build()
        val params2 =
            CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                .setFileOperationType(CheckContentUriOperationParams.FILE_OPERATION_TYPE_MOVE)
                .build()
        val params3 =
            CheckContentUriOperationParams.builder(SETTINGS_CONTENT_URI, CONTACTS_CONTENT_URI)
                .setFileOperationType(CheckContentUriOperationParams.FILE_OPERATION_TYPE_COMPRESS)
                .build()
        val params4 =
            CheckContentUriOperationParams.builder(
                    SETTINGS_CONTENT_URI,
                    MEDIA_DOCUMENTS_CONTENT_URI,
                )
                .setFileOperationType(CheckContentUriOperationParams.FILE_OPERATION_TYPE_MOVE)
                .build()

        assertThat(params1).isEqualTo(params2)
        assertThat(params1.hashCode()).isEqualTo(params2.hashCode())
        assertThat(params1).isNotEqualTo(params3)
        assertThat(params1).isNotEqualTo(params4)
    }

    @Test
    @ApiTest(
        apis =
            ["android.app.admin.dataleakprevention.DataLeakPreventionManager#checkPrintingAction"]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkPrintingAction_nullInfo_throwsException() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!

        assertThrows(NullPointerException::class.java) {
            @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
            dlpManager.checkPrintingAction(null!!)
        }
    }

    @Test
    @ApiTest(
        apis =
            ["android.app.admin.dataleakprevention.DataLeakPreventionManager#checkPrintingAction"]
    )
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [DataLeakPreventionRulesPolicy::class], singleTestOnly = true)
    fun checkPrintingAction_defaultNoPolicy_returnsAllow() {
        val dlpManager =
            TestApis.context()
                .instrumentedContext()
                .getSystemService(DataLeakPreventionManager::class.java)!!
        val info = PrintJobInfo.Builder(null).build()

        val verdict = dlpManager.checkPrintingAction(info)

        assertThat(verdict).isNotNull()
        assertThat(verdict).isInstanceOf(DataLeakPreventionVerdictAllow::class.java)
    }

    companion object {
        @JvmField @ClassRule @Rule val sDeviceState = DeviceState()

        private val SETTINGS_PACKAGE_NAME = "com.android.providers.settings"
        private val CONTACTS_PACKAGE_NAME = "com.android.providers.contacts"
        private val TEST_APP_PACKAGE_NAME = TestApis.context().instrumentedContext().packageName

        private val SETTINGS_CONTENT_URI = Uri.parse("content://settings/system")
        private val CONTACTS_CONTENT_URI = Uri.parse("content://contacts/people")
        private val MEDIA_DOCUMENTS_CONTENT_URI =
            Uri.parse("content://com.android.providers.media.documents/document/1")
        private val NON_CONTENT_URI = Uri.parse("file:///sdcard/test.txt")

        private val COMPLEX_POLICY = createComplexPolicy()

        private fun createBlockingPolicy(
            sourcePackage: String,
            destPackage: String,
        ): DataLeakPreventionRules {
            val rule =
                DataLeakPreventionRule.Builder(
                        "rule_block_transfer",
                        EnforcementAction(
                            EnforcementAction.VERDICT_BLOCKED,
                            /* reportingEnabled= */ false,
                        ),
                    )
                    .setSourceMatcher(AppSourceMatcher(AppMatcher(listOf(sourcePackage))))
                    .setDestinationMatcher(
                        AppDestinationMatcher(
                            intArrayOf(DestinationMatcher.USER_AFFILIATED_STATE_SELF),
                            AppMatcher(listOf(destPackage)),
                        )
                    )
                    .setTransferActionMatcher(
                        TransferActionMatcher(
                            listOf(TransferAction(TransferAction.ACTION_TYPE_DATA_TRANSFER))
                        )
                    )
                    .build()
            return DataLeakPreventionRules(listOf(rule))
        }

        private fun createSharedStorageBlockingPolicy(
            sourcePackage: String
        ): DataLeakPreventionRules {
            val rule =
                DataLeakPreventionRule.Builder(
                        "rule_block_shared_storage",
                        EnforcementAction(
                            EnforcementAction.VERDICT_BLOCKED,
                            /* reportingEnabled= */ false,
                        ),
                    )
                    .setSourceMatcher(AppSourceMatcher(AppMatcher(listOf(sourcePackage))))
                    .setDestinationMatcher(
                        StorageDestinationMatcher(
                            SharedStorageMatcher(
                                intArrayOf(
                                    DestinationMatcher.USER_AFFILIATED_STATE_SELF,
                                    DestinationMatcher.USER_AFFILIATED_STATE_AFFILIATED,
                                )
                            )
                        )
                    )
                    .setTransferActionMatcher(
                        TransferActionMatcher(
                            listOf(TransferAction(TransferAction.ACTION_TYPE_DATA_TRANSFER))
                        )
                    )
                    .build()
            return DataLeakPreventionRules(listOf(rule))
        }

        private fun createComplexPolicy(): DataLeakPreventionRules {
            val ruleId = "rule_1"
            val sourceMatcher = AppSourceMatcher(AppMatcher(listOf("com.source")))
            val destMatcher =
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
