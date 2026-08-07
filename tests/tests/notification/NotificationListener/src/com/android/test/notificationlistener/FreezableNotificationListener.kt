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

package com.android.test.notificationlistener

import android.content.ComponentName
import android.os.RemoteException
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_INTERRUPTION_FILTER_CHANGED
import com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_LISTENER_CONNECTED
import com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_LISTENER_DISCONNECTED
import com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_LISTENER_HINTS_CHANGED
import com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_NOTIFICATION_POSTED
import com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_NOTIFICATION_RANKING_UPDATE
import com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_NOTIFICATION_REMOVED
import com.android.test.notificationlistener.FreezableNotificationListenerConstants.EVENT_ON_SILENT_STATUS_BAR_ICONS_VISIBILITY_CHANGED
class FreezableNotificationListener : NotificationListenerService() {

    private fun notifyEvent(eventType: String) {
        callbackInstance?.let { callback ->
            try {
                callback.onEventReceived(eventType, SystemClock.elapsedRealtime())
            } catch (e: RemoteException) {
                Log.e(TAG, "Failed to send event callback to test runner", e)
            }
        }
    }

    private fun isTestPackage(pkg: String?): Boolean {
        if (pkg == null) return false
        return FreezableNotificationListenerConstants.TEST_PACKAGE_NAMES.any { pkg.contains(it) }
    }

    override fun onListenerConnected() {
        notifyEvent(EVENT_ON_LISTENER_CONNECTED)
    }

    override fun onListenerDisconnected() {
        notifyEvent(EVENT_ON_LISTENER_DISCONNECTED)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        Log.d(TAG, "onNotificationPosted: sbn pkg=${sbn?.packageName}")
        if (isTestPackage(sbn?.packageName)) {
            notifyEvent(EVENT_ON_NOTIFICATION_POSTED)
        }
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int
    ) {
        if (isTestPackage(sbn?.packageName)) {
            notifyEvent(EVENT_ON_NOTIFICATION_REMOVED)
        }
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        if (rankingMap?.orderedKeys?.any { isTestPackage(it) } == true) {
            notifyEvent(EVENT_ON_NOTIFICATION_RANKING_UPDATE)
        }
    }

    override fun onListenerHintsChanged(hints: Int) {
        if ((hints and HINT_HOST_DISABLE_CALL_EFFECTS) != 0) {
            notifyEvent(EVENT_ON_LISTENER_HINTS_CHANGED)
        }
    }

    override fun onInterruptionFilterChanged(interruptionFilter: Int) {
        notifyEvent(EVENT_ON_INTERRUPTION_FILTER_CHANGED)
    }

    override fun onSilentStatusBarIconsVisibilityChanged(hideSilentStatusIcons: Boolean) {
        notifyEvent(EVENT_ON_SILENT_STATUS_BAR_ICONS_VISIBILITY_CHANGED)
    }

    companion object {
        private const val TAG = "FreezableNLS"

        @Volatile
        var callbackInstance: IFreezableNotificationListenerCallback? = null

        val componentName: ComponentName by lazy {
            val className = FreezableNotificationListener::class.java.name
            ComponentName(className.substringBeforeLast('.'), className)
        }
    }
}
