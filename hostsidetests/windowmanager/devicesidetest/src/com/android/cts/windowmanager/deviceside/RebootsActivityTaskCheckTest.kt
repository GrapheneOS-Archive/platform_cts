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

import android.content.ComponentName
import android.os.Bundle
import android.server.wm.WindowManagerStateHelper
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device-side helper test for retrieving the Task ID of active test activities.
 *
 * This helper is invoked by the host-side PersistsAcrossRebootsTest both before and after device
 * reboot to compare task IDs (preBootTaskId vs. postBootTaskId). By comparing task IDs, host tests
 * can verify whether task persistence across reboots is supported by the target device
 * configuration.
 *
 * On devices where task persistence is disabled (e.g., desktop fresh-start policy where tasks are
 * cleared on boot), post-reboot task ID checks allow host tests to detect that tasks were
 * intentionally purged, safely skipping post-reboot Activity state assertions to prevent false CTS
 * failures.
 */
@RunWith(AndroidJUnit4::class)
class RebootsActivityTaskCheckTest {
    val wmState = WindowManagerStateHelper()

    /**
     * Queries WindowManager state for the active test activity's Task ID and reports it back to the
     * host test via instrumentation status bundle.
     *
     * Depending on the test case, either [PersistAcrossRebootsActivity] or
     * [DocumentPersistAcrossRebootsActivity] will be active. Since recent apps are cleared before
     * each test run, only one test activity exists at a time.
     */
    @Test
    fun checkActivityTask() {
        val taskId =
            getTestActivityTaskId(Components.PERSIST_ACROSS_REBOOTS_ACTIVITY).takeIf {
                it != INVALID_TASK_ID
            } ?: getTestActivityTaskId(Components.DOCUMENT_PERSIST_ACROSS_REBOOTS_ACTIVITY)

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val returnBundle = Bundle()
        returnBundle.putInt(TASK_ID_KEY, taskId)
        instrumentation.sendStatus(IN_PROGRESS_STATUS, returnBundle)
    }

    private fun getTestActivityTaskId(componentName: ComponentName): Int {
        wmState.waitForAppTransitionIdleOnDisplay(Display.DEFAULT_DISPLAY)
        val activity = wmState.getActivity(componentName)
        return activity?.task?.taskId ?: INVALID_TASK_ID
    }

    companion object {
        private const val TASK_ID_KEY = "task_id_key"
        private const val IN_PROGRESS_STATUS = 2
        private const val INVALID_TASK_ID = -1
    }
}
