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

package com.android.cts.verifier.audio.sts.services;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.cts.audiosts.proto.StsTestResult;
import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.sts.StsTestActivity;
import com.android.cts.verifier.audio.sts.base.StsBaseTest;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;

/**
 * Foreground Service process acting as the isolated background execution scheduling engine for STS
 * test units.
 */
public class StsExecutionService extends Service {
    private static final String TAG = "StsExecutionService";
    private static final String CHANNEL_ID = "StsExecutionServiceChannel";
    private static final int NOTIFICATION_ID = 1;

    private Thread mTestThread;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel channel =
                new NotificationChannel(
                        CHANNEL_ID,
                        "Subsystem Automation STS Test Engine",
                        NotificationManager.IMPORTANCE_DEFAULT);
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(channel);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification notification =
                new Notification.Builder(this, CHANNEL_ID)
                        .setContentTitle("CTS Verifier")
                        .setContentText("Executing Subsystem STS Automated Test...")
                        .setSmallIcon(R.drawable.icon)
                        .build();

        startForeground(NOTIFICATION_ID, notification);

        String testName = intent.getStringExtra(StsTestActivity.EXTRA_TEST_NAME);

        if (mTestThread != null && mTestThread.isAlive()) {
            Log.w(
                    TAG,
                    "A previous test thread worker is still active. Interrupting to clear thread"
                            + " collision.");
            mTestThread.interrupt();
        }

        mTestThread =
                new Thread(
                        () -> {
                            Log.i(
                                    TAG,
                                    "Test execution thread spawned for target unit: " + testName);
                            try {
                                String className;
                                if (testName.contains(".")) {
                                    className = testName; // Direct FQCN string mapping support
                                } else {
                                    className =
                                            "com.android.cts.verifier.audio.sts.tests."
                                                    + testName; // Backward compatible fallback
                                }
                                Log.i(
                                        TAG,
                                        "Loading target test via string reflection FQCN path: "
                                                + className);
                                Class<?> testClass = Class.forName(className);
                                Constructor<?> constructor =
                                        testClass.getConstructor(Context.class);

                                StsBaseTest.TestListener listener =
                                        (result, message) -> {
                                            Log.i(
                                                    TAG,
                                                    "Test execution finished cleanly. Result: "
                                                            + result
                                                            + " | "
                                                            + message);
                                            Intent broadcastIntent =
                                                    new Intent(
                                                            StsTestActivity
                                                                    .ACTION_STS_TEST_FINISHED);
                                            broadcastIntent.setPackage(getPackageName());
                                            broadcastIntent.putExtra(
                                                    StsTestActivity.EXTRA_TEST_NAME, testName);
                                            broadcastIntent.putExtra(
                                                    StsTestActivity.EXTRA_TEST_RESULT,
                                                    result.getNumber());
                                            broadcastIntent.putExtra(
                                                    StsTestActivity.EXTRA_TEST_MESSAGE, message);
                                            sendBroadcast(broadcastIntent);
                                            stopSelf(startId);
                                        };

                                StsBaseTest test =
                                        (StsBaseTest)
                                                constructor.newInstance(getApplicationContext());
                                test.setTestConfig(intent.getExtras());
                                test.setTestListener(listener);
                                test.runTest();
                                Log.i(
                                        TAG,
                                        "runTest execution launched successfully for: " + testName);

                            } catch (ClassNotFoundException
                                    | NoSuchMethodException
                                    | InstantiationException
                                    | IllegalAccessException
                                    | InvocationTargetException e) {
                                Log.e(
                                        TAG,
                                        "Reflection Exception encountered for target test: "
                                                + testName,
                                        e);
                                sendFailureBroadcast(
                                        testName, "Reflection Exception: " + e.toString(), startId);
                            } catch (RuntimeException e) {
                                Log.e(
                                        TAG,
                                        "Runtime Exception encountered for target test: "
                                                + testName,
                                        e);
                                sendFailureBroadcast(
                                        testName, "Runtime Exception: " + e.toString(), startId);
                            }
                        });
        mTestThread.start();

        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (mTestThread != null && mTestThread.isAlive()) {
            Log.w(
                    TAG,
                    "Service reclamation active while worker thread is running. Forcing thread"
                            + " interrupt.");
            mTestThread.interrupt();
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void sendFailureBroadcast(String testName, String message, int startId) {
        Intent broadcastIntent = new Intent(StsTestActivity.ACTION_STS_TEST_FINISHED);
        broadcastIntent.setPackage(getPackageName());
        broadcastIntent.putExtra(StsTestActivity.EXTRA_TEST_NAME, testName);
        broadcastIntent.putExtra(
                StsTestActivity.EXTRA_TEST_RESULT, StsTestResult.TEST_RESULT_FAILED_VALUE);
        broadcastIntent.putExtra(StsTestActivity.EXTRA_TEST_MESSAGE, message);
        sendBroadcast(broadcastIntent);
        stopSelf(startId);
    }
}
