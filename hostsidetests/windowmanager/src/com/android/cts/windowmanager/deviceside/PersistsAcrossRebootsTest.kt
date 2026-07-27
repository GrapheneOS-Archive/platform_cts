/*
 * Copyright (C) 2025 The Android Open Source Project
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
 *
 */

package com.android.cts.windowmanager.deviceside

import com.android.compatibility.common.util.ApiTest
import com.android.ddmlib.Log
import com.android.tradefed.result.TestDescription
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(DeviceJUnit4ClassRunner::class)
class PersistsAcrossRebootsTest : BaseHostJUnit4Test() {
    @Before
    fun setUp() {
        // Clear recent apps to ensure no persisted value exists.
        device.executeAdbCommand(*"shell am clear-recent-apps".split(" ").toTypedArray())
    }

    /**
     * Tests the persisted bundle is persisted across reboots through
     * [android.app.Activity.onSaveInstanceState] and [android.app.Activity.onCreate] when the
     * activity's [android.R.attr.persistableMode]
     */
    @Test
    @ApiTest(
        apis =
            [
                "android.app.Activity#onSaveInstanceState",
                "android.app.Activity#onCreate",
                "android.R.attr#persistableMode",
            ]
    )
    fun testPersistsAcrossReboots() {
        assertTrue(runDeviceTests(TEST_PKG, TEST_CLASS, TEST_METHOD_PREBOOT))
        val preBootTaskId = getTestActivityTaskId()

        device.frameworkReboot()

        val postBootTaskId = getTestActivityTaskId()
        if (shouldSkipTestAfterReboot(preBootTaskId, postBootTaskId)) {
            return
        }

        assertTrue(runDeviceTests(TEST_PKG, TEST_CLASS, TEST_METHOD_POSTBOOT))
    }

    /**
     * Tests that a document activity launched with FLAG_ACTIVITY_NEW_DOCUMENT persists state across
     * reboots.
     */
    @Test
    @ApiTest(
        apis =
            [
                "android.app.Activity#onSaveInstanceState",
                "android.app.Activity#onCreate",
                "android.R.attr#persistableMode",
                "android.content.Intent#FLAG_ACTIVITY_NEW_DOCUMENT",
            ]
    )
    fun testDocumentPersistsAcrossReboots() {
        assertTrue(runDeviceTests(TEST_PKG, TEST_DOC_CLASS, TEST_METHOD_DOC_PREBOOT))
        val preBootTaskId = getTestActivityTaskId()

        device.frameworkReboot()

        val postBootTaskId = getTestActivityTaskId()
        if (shouldSkipTestAfterReboot(preBootTaskId, postBootTaskId)) {
            return
        }

        assertTrue(runDeviceTests(TEST_PKG, TEST_DOC_CLASS, TEST_METHOD_DOC_POSTBOOT))
    }

    private fun shouldSkipTestAfterReboot(preBootTaskId: Int?, postBootTaskId: Int?): Boolean {
        if (preBootTaskId != null && postBootTaskId != preBootTaskId) {
            Log.i(
                TAG,
                "Task did not persist reboot (pre=$preBootTaskId, post=$postBootTaskId), " +
                    "skipping Activity persistence check"
            )
            return true
        }
        return false
    }

    private fun getTestActivityTaskId(): Int? {
        assertTrue(runDeviceTests(TEST_PKG, TASK_CHECK_TEST_CLASS, TASK_CHECK_TEST_METHOD))
        val testRunResult = getLastDeviceRunResults()
        val metrics = testRunResult.testResults[TASK_CHECK_TEST_DESCRIPTION]?.metrics ?: return null
        val taskId = metrics[TASK_ID_KEY]?.toIntOrNull()
        return if (taskId != INVALID_TASK_ID) taskId else null
    }

    companion object {
        private const val TAG = "PersistsAcrossRebootsTest"
        private const val APP_PKG = "com.android.cts.windowmanager.deviceside"
        private const val TEST_PKG = "$APP_PKG.test"
        private const val TEST_CLASS = "$APP_PKG.PersistAcrossRebootsActivityTest"
        private const val TEST_DOC_CLASS = "$APP_PKG.DocumentPersistAcrossRebootsActivityTest"
        private const val TEST_METHOD_PREBOOT = "testShowDefaultValue_preReboot"
        private const val TEST_METHOD_POSTBOOT = "testShowPersistedValue_postReboot"
        private const val TEST_METHOD_DOC_PREBOOT = "testShowDefaultDocumentValue_preReboot"
        private const val TEST_METHOD_DOC_POSTBOOT = "testShowPersistedDocumentValue_postReboot"

        private const val TASK_CHECK_TEST_CLASS = "$APP_PKG.RebootsActivityTaskCheckTest"
        private const val TASK_CHECK_TEST_METHOD = "checkActivityTask"
        private val TASK_CHECK_TEST_DESCRIPTION =
            TestDescription(TASK_CHECK_TEST_CLASS, TASK_CHECK_TEST_METHOD)
        private const val TASK_ID_KEY = "task_id_key"
        private const val INVALID_TASK_ID = -1
    }
}
