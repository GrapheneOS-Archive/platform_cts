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

import android.os.Process
import android.server.wm.ShellCommandHelper
import android.server.wm.UiDeviceUtils
import android.server.wm.WakeUpAndUnlockRule
import android.server.wm.WindowManagerState
import android.server.wm.WindowManagerStateHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.android.compatibility.common.util.UiAutomatorUtils2
import com.android.cts.windowmanager.deviceside.Components.PERSIST_ACROSS_REBOOTS_ACTIVITY
import com.android.cts.windowmanager.deviceside.Components.PersistAcrossRebootsActivity.DEFAULT_VALUE
import com.android.cts.windowmanager.deviceside.Components.PersistAcrossRebootsActivity.PERSISTED_VALUE
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistAcrossRebootsActivityTest {
    @get:Rule val wakeUpAndUnlockRule = WakeUpAndUnlockRule()

    val wmState = WindowManagerStateHelper()

    @Before
    fun setUp() {
        // Explicitly go to the home screen before waiting for it to be visible.
        // This ensures any previously open apps or setup wizards don't steal
        // focus and cause the test activity launch to fail or be obscured.
        UiDeviceUtils.pressHomeButton()
        wmState.waitForHomeActivityVisible()
        ShellCommandHelper.executeShellCommand(LAUNCH_ACTIVITY_COMMAND)
        wmState.waitForActivityState(
            PERSIST_ACROSS_REBOOTS_ACTIVITY,
            WindowManagerState.STATE_RESUMED,
        )
    }

    @After
    fun tearDown() {
        UiDeviceUtils.pressHomeButton()
        wmState.waitForActivityState(
            PERSIST_ACROSS_REBOOTS_ACTIVITY,
            WindowManagerState.STATE_STOPPED,
        )
    }

    @Test
    fun testShowDefaultValue_preReboot() {
        UiAutomatorUtils2.waitFindObject(By.text(DEFAULT_VALUE))
    }

    @Test
    fun testShowPersistedValue_postReboot() {
        UiAutomatorUtils2.waitFindObject(By.text(PERSISTED_VALUE))
    }

    companion object {
        private val LAUNCH_ACTIVITY_COMMAND =
            String.format(
                "am start -n %s --user %d",
                PERSIST_ACROSS_REBOOTS_ACTIVITY.flattenToShortString(),
                Process.myUserHandle().identifier,
            )
    }
}
