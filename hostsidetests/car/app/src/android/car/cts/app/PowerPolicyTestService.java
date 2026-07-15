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

package android.car.cts.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.car.Car;
import android.content.pm.ServiceInfo;
import android.car.hardware.power.CarPowerManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;

import java.io.FileDescriptor;
import java.io.PrintWriter;

/**
 * To test car power policy:
 *
 *     <pre class="prettyprint">
 *         adb shell am force-stop android.car.cts.app
 *         adb shell am start-foreground-service -n android.car.cts.app/.PowerPolicyTestService \
 *                --es "powerpolicy" "action"
 *         action:
 *            settest [testcase_name]
 *            cleartest
 *            dumppolicy [policyId]
 *            addlistener [component_name]
 *            removelistener [component_name]
 *            dumplistener [component_name]
 *            resetlisteners
 *            checklisteners
 *     </pre>
 */
public final class PowerPolicyTestService extends Service {
    private static final String TAG = PowerPolicyTestService.class.getSimpleName();
    private static final String NOTIFICATION_CHANNEL_ID = "PowerPolicyTestServiceChannel";
    private static final int NOTIFICATION_ID = 1;

    private final PowerPolicyTestClient mTestClient = new PowerPolicyTestClient();

    private Car mCarApi;

    @Override
    public void dump(FileDescriptor fd, PrintWriter writer, String[] args) {
        mTestClient.dump(writer);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        initCarApi();
        createNotificationChannel();
        start();
        Log.d(TAG, "onCreate");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "onStartCommand");
        if (intent != null) {
            handleCommand(intent);
        }
        return START_NOT_STICKY;
    }

    private void handleCommand(Intent intent) {
        Bundle extras = intent.getExtras();
        if (extras == null) {
            Log.d(TAG, "handleCommand(): empty extras");
            return;
        }

        try {
            PowerPolicyTestCommand cmd = mTestClient.parseCommand(extras);
            if (cmd == null) {
                Log.d(TAG, "handleCommand(): null policy test command");
                return;
            }
            cmd.execute();
        } catch (Exception e) {
            Log.e(TAG, "handleCommand(): failed to handle cmd", e);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        Log.d(TAG, "onDestroy");
        if (mCarApi != null) {
            mCarApi.disconnect();
        }
        super.onDestroy();
    }

    private void initCarApi() {
        if (mCarApi != null && mCarApi.isConnected()) {
            mCarApi.disconnect();
            mCarApi = null;
        }
        mCarApi = Car.createCar(this, null, Car.CAR_WAIT_TIMEOUT_WAIT_FOREVER,
                (Car car, boolean ready) -> {
                    initManagers(car, ready);
                });
    }

    private void initManagers(Car car, boolean ready) {
        if (ready) {
            mTestClient.setPowerManager((CarPowerManager) car.getCarManager(Car.POWER_SERVICE));
            Log.d(TAG, "initManagers() completed");
        } else {
            mTestClient.setPowerManager(null);
            Log.wtf(TAG, "initManagers() set to be null");
        }
    }

    private void createNotificationChannel() {
        NotificationChannel serviceChannel = new NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "Power Policy Test Service Channel",
                NotificationManager.IMPORTANCE_DEFAULT
        );
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(serviceChannel);
        }
    }

    private void start() {
        Notification notification = new Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
                .setContentTitle("Power Policy Test Service")
                .setContentText("Running...")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build();
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
    }
}
