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
 */

package android.server.wm.backgroundactivity.appb

import android.server.wm.backgroundactivity.appa.BackgroundActivityComponentsProvider

/** Constants for background activity test components in appb. */
object Components : BackgroundActivityComponentsProvider() {

    @JvmField val APP_B_PACKAGE_NAME = packageName

    @JvmField val APP_B_TEST_SERVICE = TEST_SERVICE

    @JvmField val APP_B_BACKGROUND_ACTIVITY = BACKGROUND_ACTIVITY

    @JvmField val APP_B_FOREGROUND_ACTIVITY = FOREGROUND_ACTIVITY

    object ForegroundActivityAction :
        BackgroundActivityComponentsProvider.ForegroundActivityAction() {
        @JvmField
        val APP_B_LAUNCH_BACKGROUND_ACTIVITIES =
            ACTION_LAUNCH_BACKGROUND_ACTIVITIES_SUFFIX.toFullAction()
    }

    @JvmField
    val APP_B_START_PENDING_INTENT_ACTIVITY = START_PENDING_INTENT_ACTIVITY

    @JvmField val APP_B_SIMPLE_BROADCAST_RECEIVER = SIMPLE_BROADCAST_RECEIVER
}
