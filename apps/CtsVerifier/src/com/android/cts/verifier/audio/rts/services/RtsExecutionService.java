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

package com.android.cts.verifier.audio.rts.services;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.cts.audiorts.proto.RtsTestEntry;
import com.android.cts.audiorts.proto.RtsTestResult;
import com.android.cts.verifier.R;
import com.android.cts.verifier.TestListActivity;
import com.android.cts.verifier.audio.rts.RtsTestActivity;
import com.android.cts.verifier.audio.rts.RtsTestRegistry;
import com.android.cts.verifier.audio.rts.base.AudioRTS;
import com.android.cts.verifier.audio.rts.base.RigCapability;
import com.android.cts.verifier.audio.rts.base.RtsBaseTest;
import com.android.cts.verifier.audio.rts.base.RtsHostConnection;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Foreground Service process acting as the isolated background execution scheduling engine for RTS
 * test units.
 */
public class RtsExecutionService extends Service {
    private static final String TAG = "RtsExecutionService";
    private static final String CHANNEL_ID = "RtsExecutionServiceChannel";
    private static final int NOTIFICATION_ID = 1;
    private static final int DEFAULT_BRIDGE_PORT = 8080;

    private Thread mTestThread;
    private Thread mDiscoveryThread;
    private final AtomicReference<RtsHostConnection> mActiveConnection = new AtomicReference<>();

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel channel =
                new NotificationChannel(
                        CHANNEL_ID,
                        "Subsystem Automation RTS Test Engine",
                        NotificationManager.IMPORTANCE_DEFAULT);
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(channel);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification notification =
                new Notification.Builder(this, CHANNEL_ID)
                        .setContentTitle("CTS Verifier")
                        .setContentText("Executing Subsystem RTS Automated Test...")
                        .setSmallIcon(R.drawable.icon)
                        .build();

        startForeground(NOTIFICATION_ID, notification);

        if (intent != null && RtsTestActivity.ACTION_LIST_TESTS.equals(intent.getAction())) {
            int port = intent.getIntExtra(RtsTestActivity.EXTRA_PORT, DEFAULT_BRIDGE_PORT);
            performTestDiscovery(startId, port);
            return START_NOT_STICKY;
        }

        String testFqcn =
                (intent != null) ? intent.getStringExtra(RtsTestActivity.EXTRA_TEST_NAME) : null;

        if (testFqcn == null) {
            Log.w(TAG, "onStartCommand received null testFqcn or empty action.");
            stopSelf(startId);
            return START_NOT_STICKY;
        }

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
                                    "Test execution thread spawned for target unit: " + testFqcn);
                            try {
                                Class<?> testClass = loadTestClass(testFqcn);
                                Constructor<?> constructor =
                                        testClass.getConstructor(Context.class);

                                RtsBaseTest.TestListener listener =
                                        (result, message) -> {
                                            Log.i(
                                                    TAG,
                                                    "Test execution finished cleanly. Result: "
                                                            + result
                                                            + " | "
                                                            + message);
                                            Intent broadcastIntent =
                                                    new Intent(
                                                            RtsTestActivity
                                                                    .ACTION_RTS_TEST_FINISHED);
                                            broadcastIntent.setPackage(getPackageName());
                                            broadcastIntent.putExtra(
                                                    RtsTestActivity.EXTRA_TEST_NAME, testFqcn);
                                            broadcastIntent.putExtra(
                                                    RtsTestActivity.EXTRA_TEST_RESULT,
                                                    result.getNumber());
                                            broadcastIntent.putExtra(
                                                    RtsTestActivity.EXTRA_TEST_MESSAGE, message);
                                            sendBroadcast(broadcastIntent);
                                            stopSelf(startId);
                                        };

                                RtsBaseTest test =
                                        (RtsBaseTest)
                                                constructor.newInstance(getApplicationContext());
                                test.setTestConfig(intent.getExtras());
                                test.setTestListener(listener);
                                test.runTest();
                                Log.i(
                                        TAG,
                                        "runTest execution launched successfully for: " + testFqcn);

                            } catch (ClassNotFoundException
                                    | NoSuchMethodException
                                    | InstantiationException
                                    | IllegalAccessException
                                    | InvocationTargetException e) {
                                Log.e(
                                        TAG,
                                        "Reflection Exception encountered for target test: "
                                                + testFqcn,
                                        e);
                                sendFailureBroadcast(
                                        testFqcn, "Reflection Exception: " + e.toString(), startId);
                            } catch (RuntimeException e) {
                                Log.e(
                                        TAG,
                                        "Runtime Exception encountered for target test: "
                                                + testFqcn,
                                        e);
                                sendFailureBroadcast(
                                        testFqcn, "Runtime Exception: " + e.toString(), startId);
                            }
                        });
        mTestThread.start();

        return START_NOT_STICKY;
    }

    private void performTestDiscovery(int startId, int port) {
        if (mDiscoveryThread != null && mDiscoveryThread.isAlive()) {
            Log.w(
                    TAG,
                    "A previous discovery thread is still active. Interrupting to clear thread"
                            + " collision.");
            mDiscoveryThread.interrupt();
        }

        RtsHostConnection connectionToUnbind = mActiveConnection.getAndSet(null);
        if (connectionToUnbind != null) {
            connectionToUnbind.unbind();
        }

        Log.i(TAG, "Initiating dynamic test target discovery handshake...");
        final RtsHostConnection[] connectionHolder = new RtsHostConnection[1];
        RtsHostConnection connection =
                new RtsHostConnection(
                        this,
                        new RtsHostConnection.Listener() {
                            @Override
                            public void onServiceConnected() {
                                mDiscoveryThread =
                                        new Thread(
                                                () -> {
                                                    executeDiscoveryPush(
                                                            startId, connectionHolder[0]);
                                                },
                                                "RtsDiscoveryThread");
                                mDiscoveryThread.start();
                            }

                            @Override
                            public void onServiceDisconnected() {}
                        });
        connectionHolder[0] = connection;
        mActiveConnection.set(connection);
        if (!connection.bind("localhost", port)) {
            Log.e(TAG, "Failed to bind to RtsHostBridgeService.");
            mActiveConnection.set(null);
            stopSelf(startId);
        }
    }

    private void executeDiscoveryPush(int startId, RtsHostConnection connection) {
        List<RtsTestEntry> entries = new ArrayList<>();
        String[] testFqcns = RtsTestRegistry.RTS_TESTS;
        PackageManager pm = getPackageManager();

        for (String testFqcn : testFqcns) {
            try {
                Class<?> clazz = loadTestClass(testFqcn);
                AudioRTS rtsAnnotation = clazz.getAnnotation(AudioRTS.class);

                if (!isTestSupportedByDevice(rtsAnnotation, pm)) {
                    Log.i(TAG, "Skipping unsupported test: " + clazz.getName());
                    continue;
                }

                RtsTestEntry.Builder entryBuilder =
                        RtsTestEntry.newBuilder().setTestName(clazz.getName());

                if (rtsAnnotation != null) {
                    for (RigCapability hw : rtsAnnotation.requiredHardware()) {
                        entryBuilder.addRequiredHardware(hw.name());
                    }
                }

                entries.add(entryBuilder.build());
                Log.i(TAG, "Discovered test target: " + clazz.getName());
            } catch (ClassNotFoundException e) {
                Log.w(TAG, "Target test class not found during reflection discovery: " + testFqcn);
            }
        }

        if (connection != null) {
            boolean ack = connection.registerRtsTestTargets(entries);
            Log.i(TAG, "gRPC RegisterRtsTests transmission status: acknowledged=" + ack);
            if (mActiveConnection.compareAndSet(connection, null)) {
                connection.unbind();
            }
        }
        stopSelf(startId);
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
        if (mDiscoveryThread != null && mDiscoveryThread.isAlive()) {
            mDiscoveryThread.interrupt();
        }
        RtsHostConnection connectionToUnbind = mActiveConnection.getAndSet(null);
        if (connectionToUnbind != null) {
            connectionToUnbind.unbind();
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Class<?> loadTestClass(String testFqcn) throws ClassNotFoundException {
        Class<?> testClass = Class.forName(testFqcn);
        Log.i(TAG, "Loaded target test via direct string mapping: " + testFqcn);
        return testClass;
    }

    private void sendFailureBroadcast(String testFqcn, String message, int startId) {
        Intent broadcastIntent = new Intent(RtsTestActivity.ACTION_RTS_TEST_FINISHED);
        broadcastIntent.setPackage(getPackageName());
        broadcastIntent.putExtra(RtsTestActivity.EXTRA_TEST_NAME, testFqcn);
        broadcastIntent.putExtra(
                RtsTestActivity.EXTRA_TEST_RESULT, RtsTestResult.TEST_RESULT_FAILED_VALUE);
        broadcastIntent.putExtra(RtsTestActivity.EXTRA_TEST_MESSAGE, message);
        sendBroadcast(broadcastIntent);
        stopSelf(startId);
    }

    private boolean isTestSupportedByDevice(AudioRTS annotation, PackageManager pm) {
        if (annotation == null) {
            return true;
        }

        // Judge by the current display mode
        String currentMode = TestListActivity.getDisplayMode(this).toUpperCase(Locale.getDefault());
        AudioRTS.DisplayMode mode = annotation.displayMode();

        if (mode != null) {
            switch (mode) {
                case SINGLE_DISPLAY_MODE -> {
                    if (!currentMode.equals("UNFOLDED")) return false;
                }
                case FOLDED_DISPLAY_MODE -> {
                    if (!currentMode.equals("FOLDED")) return false;
                }
                case MULTIPLE_DISPLAY_MODE -> {
                    // Do nothing
                }
            }
        }

        // --- Hardware Feature Checks ---
        for (String feature : annotation.excludedFeatures()) {
            if (pm.hasSystemFeature(feature)) {
                return false;
            }
        }

        for (String feature : annotation.requiredFeatures()) {
            if (!pm.hasSystemFeature(feature)) {
                return false;
            }
        }

        return true;
    }
}
