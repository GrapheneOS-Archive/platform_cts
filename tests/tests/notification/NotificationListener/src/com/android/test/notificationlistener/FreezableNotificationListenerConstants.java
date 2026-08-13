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

package com.android.test.notificationlistener;

/**
 * Constants shared between the helper app and test runner for Freezable
 * NotificationListenerService.
 */
public final class FreezableNotificationListenerConstants {

    private FreezableNotificationListenerConstants() {}

    public static final String EVENT_ON_LISTENER_CONNECTED = "onListenerConnected";
    public static final String EVENT_ON_LISTENER_DISCONNECTED = "onListenerDisconnected";
    public static final String EVENT_ON_NOTIFICATION_POSTED = "onNotificationPosted";
    public static final String EVENT_ON_NOTIFICATION_REMOVED = "onNotificationRemoved";
    public static final String EVENT_ON_NOTIFICATION_RANKING_UPDATE = "onNotificationRankingUpdate";
    public static final String EVENT_ON_LISTENER_HINTS_CHANGED = "onListenerHintsChanged";
    public static final String EVENT_ON_INTERRUPTION_FILTER_CHANGED = "onInterruptionFilterChanged";
    public static final String EVENT_ON_SILENT_STATUS_BAR_ICONS_VISIBILITY_CHANGED =
            "onSilentStatusBarIconsVisibilityChanged";
    public static final String[] TEST_PACKAGE_NAMES =
            new String[] {"android.app.stubs", "android.app.notification.current.cts"};
}
