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

package android.server.wm.backgroundactivity.appa

import android.server.wm.backgroundactivity.common.Components.CommonForegroundActivityExtras
import android.server.wm.backgroundactivity.common.Components.TEST_SERVICE as COMMON_TEST_SERVICE
import android.server.wm.component.ComponentsProvider

/**
 * Base class for background activity test components.
 * Resolves component class names to the 'appa' package where they are compiled,
 * while using the package name of the concrete subclass at runtime.
 */
abstract class BackgroundActivityComponentsProvider : ComponentsProvider() {

    protected val TEST_SERVICE = component(COMMON_TEST_SERVICE.className)

    protected val BACKGROUND_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.BackgroundActivity")
    protected val SECOND_BACKGROUND_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.SecondBackgroundActivity")
    protected val FOREGROUND_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.ForegroundActivity")
    protected val FOREGROUND_EMBEDDING_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.ForegroundEmbeddingActivity")
    protected val START_PENDING_INTENT_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.StartPendingIntentActivity")
    protected val SIMPLE_BROADCAST_RECEIVER =
        component("android.server.wm.backgroundactivity.appa.SimpleBroadcastReceiver")
    protected val SIMPLE_ADMIN_RECEIVER =
        component("android.server.wm.backgroundactivity.appa.SimpleAdminReceiver")
    protected val ACTIVITY_START_SERVICE =
        component("android.server.wm.backgroundactivity.appa.ActivityStarterService")
    protected val PIP_ACTIVITY = component("android.server.wm.backgroundactivity.appa.PipActivity")
    protected val RELAUNCHING_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.RelaunchingActivity")
    protected val VIRTUAL_DISPLAY_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.VirtualDisplayActivity")
    protected val WIDGET_CONFIG_TEST_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.WidgetConfigTestActivity")
    protected val WIDGET_PROVIDER =
        component("android.server.wm.backgroundactivity.appa.WidgetProvider")
    protected val START_NEXT_MATCHING_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.StartNextMatchingActivity")
    protected val BIND_SERVICE_ACTIVITY =
        component("android.server.wm.backgroundactivity.appa.BindServiceActivity")

    /** Action constants for [ForegroundActivity]. */
    abstract class ForegroundActivityAction {
        companion object {
            const val ACTION_LAUNCH_BACKGROUND_ACTIVITIES_SUFFIX =
                "ACTION_LAUNCH_BACKGROUND_ACTIVITIES"
            const val ACTION_FINISH_ACTIVITY_SUFFIX = "ACTION_FINISH_ACTIVITY"
        }
    }

    /** Action constants for [ForegroundEmbeddingActivity]. */
    abstract class ForegroundEmbeddedActivityAction {
        companion object {
            const val ACTION_LAUNCH_EMBEDDED_ACTIVITY_SUFFIX = "ACTION_LAUNCH_EMBEDDED_ACTIVITY"
            const val ACTION_FINISH_ACTIVITY_SUFFIX = "ACTION_FINISH_ACTIVITY"
        }
    }

    /** Extra key constants for [ForegroundActivity]. */
    abstract class ForegroundActivityExtra {
        companion object {
            const val RELAUNCH_FOREGROUND_ACTIVITY_EXTRA = "RELAUNCH_FOREGROUND_ACTIVITY_EXTRA"
            const val DEFAULT_ACTIVITY_ID = -1
            const val ACTIVITY_ID = CommonForegroundActivityExtras.ACTIVITY_ID
            const val ALLOW_CROSS_UID = CommonForegroundActivityExtras.ALLOW_CROSS_UID
            const val LAUNCH_INTENTS = CommonForegroundActivityExtras.LAUNCH_INTENTS
            const val LAUNCH_PENDING_INTENTS = "LAUNCH_PENDING_INTENTS_EXTRA"
            const val LAUNCH_FOR_RESULT_AND_FINISH = "LAUNCH_FOR_RESULT_AND_FINISH"
            const val FINISH_FIRST = CommonForegroundActivityExtras.FINISH_FIRST
        }
    }

    /** Extra key constants for [StartPendingIntentActivity]. */
    abstract class StartPendingIntentActivityExtra {
        companion object {
            const val START_BUNDLE = "START_BUNDLE"
            const val PENDING_INTENT = "PENDING_INTENT_EXTRA"
        }
    }

    /** Extra key constants for [VirtualDisplayActivity]. */
    abstract class VirtualDisplayActivityExtra {
        companion object {
            const val USE_PUBLIC_PRESENTATION = "USE_PUBLIC_PRESENTATION_EXTRA"
        }
    }

    /** Extra key constants for [PipActivity]. */
    abstract class PipActivityExtra {
        companion object {
            const val ENTER_PIP = "ENTER_PIP_EXTRA"
        }
    }

    protected fun String.toFullAction() = buildFullActionName(packageName, this)

    companion object {
        @JvmStatic
        fun buildFullActionName(appPackageName: String, action: String) = "$appPackageName.$action"
    }
}
