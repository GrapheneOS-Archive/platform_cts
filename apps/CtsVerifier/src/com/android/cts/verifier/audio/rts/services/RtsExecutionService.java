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

import com.android.cts.audiorts.proto.PullTestResultsResponse;
import com.android.cts.audiorts.proto.RigCapability;
import com.android.cts.audiorts.proto.RtsTestEntry;
import com.android.cts.audiorts.proto.RtsTestResult;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.reportlog.AudioMetricsRepository;
import com.android.cts.verifier.audio.rts.RtsTestRegistry;
import com.android.cts.verifier.audio.rts.base.AudioRTS;
import com.android.cts.verifier.audio.rts.base.HostConnectionBridge;
import com.android.cts.verifier.audio.rts.base.RtsBaseTest;
import com.android.cts.verifier.audio.rts.base.RtsConstants;
import com.android.cts.verifier.audio.rts.base.RtsHostConnection;
import com.android.cts.verifier.audio.rts.base.RtsTestRunner;
import com.android.cts.verifier.audio.rts.utils.RtsTestUtils;
import com.android.cts.verifier.audio.rts.utils.TestLinkManager;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import io.grpc.StatusRuntimeException;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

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

        if (intent == null) {
            Log.e(TAG, "Intent is null. Aborting execution.");
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        if (RtsConstants.ACTION_SET_TEST_RESULTS.equals(intent.getAction())) {
            int port = intent.getIntExtra(RtsConstants.EXTRA_PORT, DEFAULT_BRIDGE_PORT);
            executeWithHostConnectionBridge(
                    startId,
                    port,
                    this::executeSyncTestResults);
            return START_NOT_STICKY;
        }

        if (intent.getStringExtra(RtsConstants.EXTRA_DISPLAY_MODE) == null) {
            Log.e(
                    TAG,
                    "Intent is missing required EXTRA_DISPLAY_MODE. Aborting execution.");
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        final String displayMode = intent.getStringExtra(RtsConstants.EXTRA_DISPLAY_MODE);

        if (RtsConstants.ACTION_LIST_TESTS.equals(intent.getAction())) {
            int port = intent.getIntExtra(RtsConstants.EXTRA_PORT, DEFAULT_BRIDGE_PORT);
            executeWithHostConnectionBridge(
                    startId,
                    port,
                    (conn) -> executeDiscoveryPush(conn, displayMode));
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
                            long endTimeMs = -1;
                            TestStatus status = TestStatus.TEST_STATUS_FAILED;
                            String detail = null;

                            try {
                                Class<?> testClass = loadTestClass(testFqcn);
                                Constructor<?> constructor =
                                        testClass.getConstructor(Context.class);

                                RtsBaseTest test =
                                        (RtsBaseTest)
                                                constructor.newInstance(getApplicationContext());
                                test.setTestConfig(intent.getExtras());

                                RtsTestRunner runner = new RtsTestRunner(getApplicationContext());
                                RtsTestResult result = runner.runTestBlocking(test);

                                if (result != null) {
                                    if (result.hasAudioMetricsRecord()
                                            && result.getAudioMetricsRecord().hasTestInfo()) {
                                        AudioMetricsRecord record = result.getAudioMetricsRecord();
                                        status = record.getTestInfo().getTestStatus();
                                        detail = record.getTestInfo().getTestDetail();
                                    } else {
                                        status = TestStatus.TEST_STATUS_FAILED;
                                        detail = "No test info recorded";
                                    }
                                    startTimeMs = result.getStartTimeMs();
                                    endTimeMs = result.getEndTimeMs();
                                } else {
                                    status = TestStatus.TEST_STATUS_FAILED;
                                    detail = "Test execution returned null result";
                                }

                            } catch (InterruptedException e) {
                                Log.i(TAG, "Test task execution was interrupted/cancelled.");
                                status = TestStatus.TEST_STATUS_FAILED;
                                detail = "Test execution interrupted.";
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
                                status = TestStatus.TEST_STATUS_FAILED;
                                detail = "Reflection Exception: " + e.toString();
                            } catch (RuntimeException e) {
                                Log.e(
                                        TAG,
                                        "Runtime Exception encountered for target test: "
                                                + testFqcn,
                                        e);
                                status = TestStatus.TEST_STATUS_FAILED;
                                detail = "Runtime Exception: " + e.toString();
                            } finally {
                                if (endTimeMs < 0) {
                                    endTimeMs = System.currentTimeMillis();
                                }
                                RtsTestUtils.setCtsvTestResult(
                                        getApplicationContext(),
                                        testFqcn,
                                        status,
                                        detail != null ? detail : "",
                                        displayMode,
                                        startTimeMs,
                                        endTimeMs,
                                        /* isAutomated= */ true);
                                TestLinkManager.syncResultAutoToManual(
                                        getApplicationContext(),
                                        testFqcn,
                                        status,
                                        displayMode,
                                        startTimeMs,
                                        endTimeMs);

                                Intent broadcastIntent =
                                        new Intent(RtsConstants.ACTION_RTS_TEST_FINISHED);
                                broadcastIntent.setPackage(getPackageName());
                                sendBroadcast(broadcastIntent);
                                stopSelf(startId);
                            }
                        });

        return START_NOT_STICKY;
    }

    private void executeWithHostConnectionBridge(
            int startId, int port, Consumer<HostConnectionBridge> taskConsumer) {
        if (mActiveTask != null && !mActiveTask.isDone()) {
            Log.w(TAG, "A previous task is still active. Cancelling for new bridge connection.");
            mActiveTask.cancel(true);
        }

        RtsHostConnection connectionToUnbind = mActiveConnection.getAndSet(null);
        if (connectionToUnbind != null) {
            connectionToUnbind.unbind();
        }

        Log.i(TAG, "Initiating bridge connection...");
        final RtsHostConnection[] connectionHolder = new RtsHostConnection[1];
        RtsHostConnection connection =
                new RtsHostConnection(
                        this,
                        new HostConnectionBridge.Listener() {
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
                                                        try {
                                                            taskConsumer.accept(
                                                                    connectionHolder[0]);
                                                        } finally {
                                                            if (mActiveConnection.compareAndSet(
                                                                    connectionHolder[0], null)) {
                                                                connectionHolder[0].unbind();
                                                            }
                                                            stopSelf(startId);
                                                        }
                                                    });
                                } else {
                                    Log.w(
                                            TAG,
                                            "onServiceConnected: Executor is shut down. Aborting"
                                                    + " task submission.");
                                    if (mActiveConnection.compareAndSet(
                                            connectionHolder[0], null)) {
                                        connectionHolder[0].unbind();
                                    }
                                    stopSelf(startId);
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

    private void executeDiscoveryPush(HostConnectionBridge connection, String displayMode) {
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
                        entryBuilder.addRequiredRigCapabilities(capability);
                    }
                }

                entries.add(entryBuilder.build());
                Log.i(TAG, "Discovered test target: " + clazz.getName());
            } catch (ClassNotFoundException e) {
                Log.w(
                        TAG,
                        "Target test class not found during reflection discovery: " + testFqcn);
            }
        }

        if (connection != null) {
            boolean ack = connection.registerRtsTestTargets(entries, displayMode);
            Log.i(TAG, "gRPC RegisterRtsTests transmission status: acknowledged=" + ack);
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

    private void executeSyncTestResults(HostConnectionBridge connection) {
        if (connection == null) {
            Log.e(TAG, "RtsHostConnection is null. Aborting executeSyncTestResults.");
            return;
        }
        boolean success = false;
        int syncedCount = 0;
        String errorMessage = null;
        try {
            PullTestResultsResponse response = connection.pullTestResults();
            if (response == null) {
                errorMessage = "PullTestResultsResponse was null.";
                Log.e(TAG, errorMessage + " Aborting executeSyncTestResults.");
                return;
            }

            Log.i(TAG, "Received " + response.getResultsCount() + " results to record.");

            List<AudioMetricsRecord> recordsToSubmit = new ArrayList<>();
            for (RtsTestResult rtsResult : response.getResultsList()) {
                AudioMetricsRecord record =
                        rtsResult.hasAudioMetricsRecord()
                                ? rtsResult.getAudioMetricsRecord()
                                : null;

                String targetDisplayMode =
                        (record != null && record.hasTestInfo())
                                ? record.getTestInfo().getDisplayMode()
                                : null;

                if (targetDisplayMode == null || targetDisplayMode.isEmpty()) {
                    Log.e(
                            TAG,
                            "RtsTestResult missing required display_mode in test_info for test: "
                                    + rtsResult.getTestFqcn());
                    continue;
                }

                final Context context = getApplicationContext();
                final String testFqcn = rtsResult.getTestFqcn();
                final TestStatus status = record.getTestInfo().getTestStatus();
                RtsTestUtils.setCtsvTestResult(
                        context,
                        testFqcn,
                        status,
                        "Set from host execution",
                        targetDisplayMode,
                        rtsResult.getStartTimeMs(),
                        rtsResult.getEndTimeMs(),
                        /* isAutomated= */ true);
                TestLinkManager.syncResultAutoToManual(
                        context,
                        testFqcn,
                        status,
                        targetDisplayMode,
                        rtsResult.getStartTimeMs(),
                        rtsResult.getEndTimeMs());

                recordsToSubmit.add(record);
                if (!rtsResult.getMpcReportLogJson().isEmpty()) {
                    RtsTestUtils.mergeMpcReportLogJson(
                            RtsTestUtils.getMpcReportLogFile(), rtsResult.getMpcReportLogJson());
                }
                syncedCount++;
            }

            if (!recordsToSubmit.isEmpty()) {
                CtsVerifierReportLog reportLog =
                        new CtsVerifierReportLog(
                                PassFailButtons.AUDIO_TESTS_REPORT_LOG_NAME,
                                AudioMetricsRepository.ROOT_METRICS_FIELD_NAME);
                AudioMetricsRepository.submit(reportLog, recordsToSubmit);
            }
            success = true;
        } catch (StatusRuntimeException e) {
            errorMessage =
                    "gRPC connection error fetching test results from host: " + e.getMessage();
            Log.e(TAG, errorMessage, e);
        } catch (Exception e) {
            errorMessage = "Error recording fetched host test results: " + e.getMessage();
            Log.e(TAG, errorMessage, e);
        } finally {
            try {
                boolean ack = connection.reportResultSyncStatus(success, syncedCount, errorMessage);
                if (!ack) {
                    Log.e(TAG, "Host did not acknowledge reportResultSyncStatus");
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to send reportResultSyncStatus ACK to host", e);
            }
            // Broadcast finish signal to refresh UI Activity if present
            Intent broadcastIntent = new Intent(RtsConstants.ACTION_RTS_TEST_FINISHED);
            broadcastIntent.setPackage(getPackageName());
            sendBroadcast(broadcastIntent);
        }
    }
}
