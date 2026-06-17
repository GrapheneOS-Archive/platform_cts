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

package android.security.cts.BUG_466089378_helper;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.IBinder;
import android.util.Log;

public class PocService extends Service {

    @Override
    public void onCreate() {
        try {
            super.onCreate();

            // Create a notification required to start a foreground service.
            final String notificationChannelId = "bug_466089378_notification_channel";
            final String notificationTitle = "bug_466089378_notification_title";
            final String notificationName = "bug_466089378_notification_name";
            final NotificationManager notificationManager =
                    getSystemService(NotificationManager.class);
            notificationManager.createNotificationChannel(
                    new NotificationChannel(
                            /* id= */ notificationChannelId,
                            /* name= */ notificationName,
                            /* importance= */ NotificationManager.IMPORTANCE_HIGH));
            final Notification notification =
                    new Notification.Builder(this, notificationChannelId)
                            .setSmallIcon(
                                    Icon.createWithData(
                                            /* data= */ new byte[0],
                                            /* offset= */ 0,
                                            /* length= */ 0))
                            .setContentTitle(notificationTitle)
                            .build();

            // Start the foreground service.
            startForeground(
                    /* id= */ 1,
                    /* notification= */ notification,
                    /* foregroundServiceType= */ ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } catch (Exception e) {
            Log.e(
                    "bug_466089378_error",
                    "Exception occurred in 'onCreate()' of 'PocService': " + e.getMessage());
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            // Send a broadcast to 'DeviceTest' indicating that foreground service was started.
            sendBroadcast(
                    new Intent("bug_466089378_broadcast_action")
                            .putExtra("isPocServiceActive", true));
        } catch (Exception e) {
            Log.e(
                    "bug_466089378_error",
                    "Exception occurred in 'onStartCommand()' of 'PocService': " + e.getMessage());
        }

        // Return 'START_NOT_STICKY' to avoid recreating the service all over again if killed.
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
