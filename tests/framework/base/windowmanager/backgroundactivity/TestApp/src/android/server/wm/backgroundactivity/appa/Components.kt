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

package android.server.wm.backgroundactivity.appa

/** Constants for background activity test components in appa. */
object Components : BackgroundActivityComponentsProvider() {

    @JvmField val APP_A_PACKAGE_NAME = packageName

    @JvmField val APP_A_TEST_SERVICE = TEST_SERVICE
    @JvmField val APP_A_TEST_WALLPAPER_SERVICE = component("TestWallpaperService")

    @JvmField val APP_A_BACKGROUND_ACTIVITY = BACKGROUND_ACTIVITY
    @JvmField val APP_A_SECOND_BACKGROUND_ACTIVITY = SECOND_BACKGROUND_ACTIVITY

    @JvmField val APP_A_FOREGROUND_ACTIVITY = FOREGROUND_ACTIVITY

    /** Action constants for [ForegroundActivity]. */
    object ForegroundActivityAction :
        BackgroundActivityComponentsProvider.ForegroundActivityAction() {
        @JvmField
        val APP_A_LAUNCH_BACKGROUND_ACTIVITIES =
            ACTION_LAUNCH_BACKGROUND_ACTIVITIES_SUFFIX.toFullAction()
        @JvmField val APP_A_FINISH_ACTIVITY = ACTION_FINISH_ACTIVITY_SUFFIX.toFullAction()
    }

    object ForegroundActivityExtra : BackgroundActivityComponentsProvider.ForegroundActivityExtra()

    @JvmField val APP_A_FOREGROUND_EMBEDDING_ACTIVITY = FOREGROUND_EMBEDDING_ACTIVITY

    /** Action constants for [ForegroundEmbeddingActivity]. */
    object ForegroundEmbeddedActivityAction :
        BackgroundActivityComponentsProvider.ForegroundEmbeddedActivityAction() {
        @JvmField
        val APP_A_LAUNCH_EMBEDDED_ACTIVITY = ACTION_LAUNCH_EMBEDDED_ACTIVITY_SUFFIX.toFullAction()
        @JvmField val APP_A_FINISH_ACTIVITY = ACTION_FINISH_ACTIVITY_SUFFIX.toFullAction()
    }

    @JvmField val APP_A_START_PENDING_INTENT_ACTIVITY = START_PENDING_INTENT_ACTIVITY

    object StartPendingIntentActivityExtra :
        BackgroundActivityComponentsProvider.StartPendingIntentActivityExtra()

    @JvmField val APP_A_SIMPLE_BROADCAST_RECEIVER = SIMPLE_BROADCAST_RECEIVER
    @JvmField val APP_A_SIMPLE_ADMIN_RECEIVER = SIMPLE_ADMIN_RECEIVER
    @JvmField val APP_A_ACTIVITY_START_SERVICE = ACTIVITY_START_SERVICE
    @JvmField val APP_A_PIP_ACTIVITY = PIP_ACTIVITY
    object PipActivityExtra : BackgroundActivityComponentsProvider.PipActivityExtra()
    @JvmField val APP_A_RELAUNCHING_ACTIVITY = RELAUNCHING_ACTIVITY

    @JvmField val APP_A_VIRTUAL_DISPLAY_ACTIVITY = VIRTUAL_DISPLAY_ACTIVITY

    object VirtualDisplayActivityExtra :
        BackgroundActivityComponentsProvider.VirtualDisplayActivityExtra()

    @JvmField val APP_A_WIDGET_CONFIG_TEST_ACTIVITY = WIDGET_CONFIG_TEST_ACTIVITY
    @JvmField val APP_A_WIDGET_PROVIDER = WIDGET_PROVIDER
    @JvmField val APP_A_START_NEXT_MATCHING_ACTIVITY = START_NEXT_MATCHING_ACTIVITY
    @JvmField val APP_A_BIND_SERVICE_ACTIVITY = BIND_SERVICE_ACTIVITY
}
