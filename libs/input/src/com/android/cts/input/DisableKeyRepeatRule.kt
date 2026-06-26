/*
 * Copyright 2026 The Android Open Source Project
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

package com.android.cts.input

import android.content.Context
import android.hardware.input.InputSettings
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.SystemUtil
import org.junit.rules.ExternalResource

/**
 * A [org.junit.rules.TestRule] that disables key repeat during the test and restores the original
 * state afterwards.
 */
class DisableKeyRepeatRule : ExternalResource() {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private var wasEnabled: Boolean? = null

    override fun before() {
        SystemUtil.runWithShellPermissionIdentity(
            {
                wasEnabled = InputSettings.isRepeatKeysEnabled(context)
                InputSettings.setRepeatKeysEnabled(context, false)
            },
            *REQUIRED_PERMISSIONS
        )
    }

    override fun after() {
        SystemUtil.runWithShellPermissionIdentity(
            {
                // wasEnabled should have been initialized in before()
                InputSettings.setRepeatKeysEnabled(context, wasEnabled!!)
            },
            *REQUIRED_PERMISSIONS
        )
    }

    companion object {
        // QUERY_USERS and INTERACT_ACROSS_USERS_FULL are required because InputSettings
        // internally uses UserHandle.USER_CURRENT. If the test runs under a different user
        // context (e.g. system user 0 vs. current user 10), the SettingsProvider enforces
        // these permissions to allow cross-user settings modification.
        private val REQUIRED_PERMISSIONS = arrayOf(
            "android.permission.WRITE_SECURE_SETTINGS",
            "android.permission.QUERY_USERS",
            "android.permission.INTERACT_ACROSS_USERS_FULL"
        )
    }
}
