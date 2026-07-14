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
 *
 */

package com.android.cts.windowmanager.deviceside

import android.content.Intent
import android.os.Process
import android.server.wm.ShellCommandHelper
import android.server.wm.UiDeviceUtils
import android.server.wm.WakeUpAndUnlockRule
import android.server.wm.WindowManagerState
import android.server.wm.WindowManagerStateHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.UiAutomatorUtils2
import com.android.cts.windowmanager.deviceside.Components.DOCUMENT_PERSIST_ACROSS_REBOOTS_ACTIVITY
import com.android.cts.windowmanager.deviceside.Components.DocumentPersistAcrossRebootsActivity.DEFAULT_VALUE
import com.android.cts.windowmanager.deviceside.Components.DocumentPersistAcrossRebootsActivity.PERSISTED_DOC_VALUE
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device-side test helper for verifying that a document activity launched with
 * FLAG_ACTIVITY_NEW_DOCUMENT persists state across reboots when forming the root of a task.
 */
@ApiTest(
    apis =
        [
            "android.app.Activity#onCreate",
            "android.app.Activity#onSaveInstanceState",
            "android.R.attr#persistableMode",
            "android.content.Intent#FLAG_ACTIVITY_NEW_DOCUMENT",
        ]
)
@RunWith(AndroidJUnit4::class)
class DocumentPersistAcrossRebootsActivityTest {
    @get:Rule val wakeUpAndUnlockRule = WakeUpAndUnlockRule()

    val wmState = WindowManagerStateHelper()

    @Before
    fun setUp() {
        UiDeviceUtils.pressHomeButton()
        wmState.waitForHomeActivityVisible()
        ShellCommandHelper.executeShellCommand(LAUNCH_DOCUMENT_ACTIVITY_COMMAND)
        wmState.waitForActivityState(
            DOCUMENT_PERSIST_ACROSS_REBOOTS_ACTIVITY,
            WindowManagerState.STATE_RESUMED,
        )
    }

    @After
    fun tearDown() {
        UiDeviceUtils.pressHomeButton()
        wmState.waitForActivityState(
            DOCUMENT_PERSIST_ACROSS_REBOOTS_ACTIVITY,
            WindowManagerState.STATE_STOPPED,
        )
    }

    /** Verifies that prior to reboot, the document activity displays the default value. */
    @Test
    fun testShowDefaultDocumentValue_preReboot() {
        UiAutomatorUtils2.waitFindObject(By.text(DEFAULT_VALUE))
    }

    /**
     * Verifies that post reboot, the document activity restores and displays the persisted value.
     */
    @Test
    fun testShowPersistedDocumentValue_postReboot() {
        UiAutomatorUtils2.waitFindObject(By.text(PERSISTED_DOC_VALUE))
    }

    companion object {
        private val LAUNCH_DOCUMENT_ACTIVITY_COMMAND =
            String.format(
                "am start -n %s -f 0x%x --user %d",
                DOCUMENT_PERSIST_ACROSS_REBOOTS_ACTIVITY.flattenToShortString(),
                Intent.FLAG_ACTIVITY_NEW_DOCUMENT,
                Process.myUserHandle().identifier,
            )
    }
}
