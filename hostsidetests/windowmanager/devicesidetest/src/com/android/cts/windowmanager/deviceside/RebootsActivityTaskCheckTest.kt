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

import android.os.Bundle
import android.server.wm.WindowManagerStateHelper
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.cts.windowmanager.deviceside.PersistAcrossRebootsActivityTest.Companion.PERSIST_ACROSS_REBOOTS_COMPONENT
import org.junit.Test
import org.junit.runner.RunWith

/** Test for fetching the task ID of [PersistAcrossRebootsActivity]. */
@RunWith(AndroidJUnit4::class)
class RebootsActivityTaskCheckTest {
    val wmState = WindowManagerStateHelper()

    @Test
    fun checkActivityTask() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val returnBundle = Bundle()
        returnBundle.putInt(TASK_ID_KEY, getTestActivityTaskId() ?: INVALID_TASK_ID)
        instrumentation.sendStatus(IN_PROGRESS_STATUS, returnBundle)
    }

    private fun getTestActivityTaskId(): Int? {
        wmState.waitForAppTransitionIdleOnDisplay(Display.DEFAULT_DISPLAY)
        val activity = wmState.getActivity(PERSIST_ACROSS_REBOOTS_COMPONENT)
        return activity?.task?.taskId
    }

    companion object {
        private const val TASK_ID_KEY = "task_id_key"
        private const val IN_PROGRESS_STATUS = 2
        private const val INVALID_TASK_ID = -1
    }
}
