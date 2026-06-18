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

package android.hid.cts

import android.app.Instrumentation
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiSelector
import org.junit.Assert.assertTrue

object SystemUiPermissionDialogFinder {
    private const val DIALOG_WAIT_MS = 5000L

    fun allowOnlyThisTime(
        instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    ) {
        val uiDevice = UiDevice.getInstance(instrumentation)
        val allowButton = uiDevice.findObject(
            UiSelector().resourceIdMatches(
                ".*:id/hid_device_dialog_allow_only_this_time_button"
            )
        )
        assertTrue(
            "Permission dialog allow button not found in time",
            allowButton.waitForExists(DIALOG_WAIT_MS)
        )
        allowButton.click()
    }
}
