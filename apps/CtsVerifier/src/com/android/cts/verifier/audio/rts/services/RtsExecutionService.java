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
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.cts.audiorts.proto.RtsTestEntry;
import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.rts.RtsTestRegistry;
import com.android.cts.verifier.audio.rts.base.AudioRTS;
import com.android.cts.verifier.audio.rts.base.RigCapability;
import com.android.cts.verifier.audio.rts.base.RtsBaseTest;
import com.android.cts.verifier.audio.rts.base.RtsConstants;
import com.android.cts.verifier.audio.rts.base.RtsHostConnection;
import com.android.cts.verifier.audio.rts.utils.RtsTestUtils;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

    private ExecutorService mExecutor;
    private Future<?> mActiveTask;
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
        mExecutor = Executors.newSingleThreadExecutor();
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

        if (intent == null || intent.getStringExtra(RtsConstants.EXTRA_DISPLAY_MODE) == null) {
            Log.e(
                    TAG,
                    "Intent is null or missing required EXTRA_DISPLAY_MODE. Aborting execution.");
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        final String displayMode = intent.getStringExtra(RtsConstants.EXTRA_DISPLAY_MODE);

        if (RtsConstants.ACTION_LIST_TESTS.equals(intent.getAction())) {
            int port = intent.getIntExtra(RtsConstants.EXTRA_PORT, DEFAULT_BRIDGE_PORT);
            performTestDiscovery(startId, port, displayMode);
            return START_NOT_STICKY;
        }

        String testFqcn = intent.getStringExtra(RtsConstants.EXTRA_TEST_FQCN);

        if (testFqcn == null) {
            Log.w(TAG, "onStartCommand received null testFqcn or empty action.");
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        RtsHostConnection connectionToUnbind = mActiveConnection.getAndSet(null);
        if (connectionToUnbind != null) {
            Log.i(
                    TAG,
                    "Cancelling pending or active discovery connection due to new test execution"
                            + " command.");
            connectionToUnbind.unbind();
        }

        if (mActiveTask != null && !mActiveTask.isDone()) {
            Log.w(
                    TAG,
                    "A previous task is still active. Cancelling to clear collision for: "
                            + testFqcn);
            mActiveTask.cancel(true);
        }

        mActiveTask =
                mExecutor.submit(
                        () -> {
                            Log.i(TAG, "Test execution task started for target unit: " + testFqcn);
                            long startTimeMs = System.currentTimeMillis();
                            try {
                                Class<?> testClass = loadTestClass(testFqcn);
                                Constructor<?> constructor =
                                        testClass.getConstructor(Context.class);

                                RtsBaseTest.TestListener listener =
                                        (status, message) -> {
                                            long endTimeMs = System.currentTimeMillis();
                                            Log.i(
                                                    TAG,
                                                    "Test execution finished cleanly. Status: "
                                                            + status
                                                            + " | "
                                                            + message);
                                            Intent broadcastIntent =
                                                    new Intent(
                                                            RtsConstants.ACTION_RTS_TEST_FINISHED);
                                            broadcastIntent.setPackage(getPackageName());
                                            broadcastIntent.putExtra(
                                                    RtsConstants.EXTRA_TEST_FQCN, testFqcn);
                                            broadcastIntent.putExtra(
                                                    RtsConstants.EXTRA_TEST_STATUS,
                                                    status.getNumber());
                                            broadcastIntent.putExtra(
                                                    RtsConstants.EXTRA_TEST_MESSAGE, message);
                                            broadcastIntent.putExtra(
                                                    RtsConstants.EXTRA_DISPLAY_MODE, displayMode);
                                            broadcastIntent.putExtra(
                                                    RtsConstants.EXTRA_START_TIME_MS, startTimeMs);
                                            broadcastIntent.putExtra(
                                                    RtsConstants.EXTRA_END_TIME_MS, endTimeMs);
                                            sendBroadcast(broadcastIntent);
                                        };

                                RtsBaseTest test =
                                        (RtsBaseTest)
                                                constructor.newInstance(getApplicationContext());
                                test.setTestConfig(intent.getExtras());
                                test.setTestListener(listener);
                                test.runTestBlocking();
                                Log.i(TAG, "runTestBlocking execution completed for: " + testFqcn);

                            } catch (InterruptedException e) {
                                Log.i(TAG, "Test task execution was interrupted/cancelled.");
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
                                        testFqcn,
                                        "Reflection Exception: " + e.toString(),
                                        displayMode,
                                        startTimeMs,
                                        System.currentTimeMillis());
                            } catch (RuntimeException e) {
                                Log.e(
                                        TAG,
                                        "Runtime Exception encountered for target test: "
                                                + testFqcn,
                                        e);
                                sendFailureBroadcast(
                                        testFqcn,
                                        "Runtime Exception: " + e.toString(),
                                        displayMode,
                                        startTimeMs,
                                        System.currentTimeMillis());
                            } finally {
                                stopSelf(startId);
                            }
                        });

        return START_NOT_STICKY;
    }

    private void performTestDiscovery(int startId, int port, String displayMode) {
        if (mActiveTask != null && !mActiveTask.isDone()) {
            Log.w(TAG, "A previous task is still active. Cancelling for discovery.");
            mActiveTask.cancel(true);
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
                                if (mActiveConnection.get() != connectionHolder[0]) {
                                    Log.w(
                                            TAG,
                                            "onServiceConnected: Connection is no longer active"
                                                    + " (superseded). Aborting task submission.");
                                    return;
                                }
                                if (mExecutor != null && !mExecutor.isShutdown()) {
                                    mActiveTask =
                                            mExecutor.submit(
                                                    () -> {
                                                        executeDiscoveryPush(
                                                                startId,
                                                                connectionHolder[0],
                                                                displayMode);
                                                    });
                                } else {
                                    Log.w(
                                            TAG,
                                            "onServiceConnected: Executor is shut down. Aborting"
                                                    + " discovery push.");
                                }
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

    private void executeDiscoveryPush(
            int startId, RtsHostConnection connection, String displayMode) {
        try {
            List<RtsTestEntry> entries = new ArrayList<>();
            String[] testFqcns = RtsTestRegistry.RTS_TESTS;
            for (String testFqcn : testFqcns) {
                try {
                    Class<?> clazz = loadTestClass(testFqcn);
                    AudioRTS rtsAnnotation = clazz.getAnnotation(AudioRTS.class);

                    if (!RtsTestUtils.isTestSupported(this, rtsAnnotation, displayMode)) {
                        Log.i(TAG, "Skipping unsupported test: " + clazz.getName());
                        continue;
                    }

                    RtsTestEntry.Builder entryBuilder =
                            RtsTestEntry.newBuilder().setTestFqcn(clazz.getName());

                    if (rtsAnnotation != null) {
                        for (RigCapability capability : rtsAnnotation.requiredRigCapabilities()) {
                            entryBuilder.addRequiredRigCapabilities(capability.name());
                        }
                    }

                    entries.add(entryBuilder.build());
                    Log.i(TAG, "Discovered test target: " + clazz.getName());
                } catch (ClassNotFoundException e) {
                    Log.w(
                            TAG,
                            "Target test class not found during reflection discovery: "
                                    + testFqcn);
                }
            }

            if (connection != null) {
                boolean ack = connection.registerRtsTestTargets(entries, displayMode);
                Log.i(TAG, "gRPC RegisterRtsTests transmission status: acknowledged=" + ack);
            }
        } finally {
            if (connection != null) {
                if (mActiveConnection.compareAndSet(connection, null)) {
                    connection.unbind();
                }
            }
            stopSelf(startId);
        }
    }

    @Override
    public void onDestroy() {
        if (mActiveTask != null) {
            mActiveTask.cancel(true);
        }
        if (mExecutor != null) {
            mExecutor.shutdownNow();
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

    private void sendFailureBroadcast(
            String testFqcn,
            String message,
            String displayMode,
            long startTimeMs,
            long endTimeMs) {
        Intent broadcastIntent = new Intent(RtsConstants.ACTION_RTS_TEST_FINISHED);
        broadcastIntent.setPackage(getPackageName());
        broadcastIntent.putExtra(RtsConstants.EXTRA_TEST_FQCN, testFqcn);
        broadcastIntent.putExtra(
                RtsConstants.EXTRA_TEST_STATUS, TestStatus.TEST_STATUS_FAILED.getNumber());
        broadcastIntent.putExtra(RtsConstants.EXTRA_TEST_MESSAGE, message);
        broadcastIntent.putExtra(RtsConstants.EXTRA_DISPLAY_MODE, displayMode);
        broadcastIntent.putExtra(RtsConstants.EXTRA_START_TIME_MS, startTimeMs);
        broadcastIntent.putExtra(RtsConstants.EXTRA_END_TIME_MS, endTimeMs);
        sendBroadcast(broadcastIntent);
    }
}
