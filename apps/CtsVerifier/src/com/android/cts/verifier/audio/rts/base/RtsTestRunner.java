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

package com.android.cts.verifier.audio.rts.base;

import android.content.Context;
import android.mediapc.cts.common.PerformanceClassEvaluator;
import android.mediapc.cts.common.Requirement;
import android.os.Bundle;
import android.util.Log;

import com.android.cts.audiorts.proto.RigControlServiceGrpc;
import com.android.cts.audiorts.proto.RtsTestResult;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.audio.reportlog.AudioMetricsRepository;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoManager;
import com.android.cts.verifier.audio.rts.utils.RtsTestUtils;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;
import com.google.common.collect.ImmutableSet;

import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Orchestrates the execution lifecycle of RtsBaseTest instances. Handles service binding,
 * connection handshakes, timeouts, and metric reporting. Designed to support Dependency Injection
 * for unit testing.
 */
public class RtsTestRunner {
    private static final String TAG = "RtsTestRunner";

    private final HostConnectionBridge mHostConnection;
    private final Supplier<RtsRigControllerBridge> mRigControllerSupplier;
    private final CtsVerifierReportLog mReportLog;

    private volatile CountDownLatch mConnectionLatch;
    private volatile CountDownLatch mLifecycleLatch;
    private final AtomicBoolean mIsFinished = new AtomicBoolean(false);
    private final Object mThreadLock = new Object();
    private Thread mTestThread;
    private volatile RtsBaseTest mCurrentTest;

    private volatile TestStatus mFirstStatus = TestStatus.TEST_STATUS_UNSPECIFIED;
    private final AtomicBoolean mHasDuplicateWrite = new AtomicBoolean(false);
    private volatile String mDuplicateWriteMessage = "";



    private final HostConnectionBridge.Listener mConnectionListener =
            new HostConnectionBridge.Listener() {
                @Override
                public void onServiceConnected() {
                    Log.d(TAG, "Connection bridge established. Signaling connection latch.");
                    if (mConnectionLatch != null) {
                        mConnectionLatch.countDown();
                    }
                }

                @Override
                public void onServiceDisconnected() {
                    Log.w(TAG, "Connection dropped unexpectedly.");
                    RtsBaseTest currentTest = mCurrentTest;
                    if (currentTest != null) {
                        currentTest.markAsFailed("Remote host connection dropped unexpectedly");
                    }
                    synchronized (mThreadLock) {
                        if (mTestThread != null) {
                            mTestThread.interrupt();
                        }
                    }
                    finishTest();
                }
            };

    /** Primary constructor supporting dependency injection for production and testing. */
    public RtsTestRunner(
            HostConnectionBridge hostConnection,
            Supplier<RtsRigControllerBridge> rigControllerSupplier,
            CtsVerifierReportLog reportLog) {
        mHostConnection = hostConnection;
        mRigControllerSupplier = rigControllerSupplier;
        mReportLog = reportLog;
        if (mHostConnection != null) {
            mHostConnection.setListener(mConnectionListener);
        }
    }

    /** Production constructor using default implementations. */
    public RtsTestRunner(Context context) {
        this(new RtsHostConnection(context));
    }

    private RtsTestRunner(RtsHostConnection hostConnection) {
        this(
                hostConnection,
                () -> {
                    RigControlServiceGrpc.RigControlServiceBlockingStub stub =
                            hostConnection.getRigControlStub();
                    return (stub != null) ? new RtsRigController(stub) : null;
                },
                new CtsVerifierReportLog(
                        PassFailButtons.AUDIO_TESTS_REPORT_LOG_NAME,
                        AudioMetricsRepository.ROOT_METRICS_FIELD_NAME));
    }

    /**
     * Runs the given test synchronously, blocking the calling thread until completion.
     *
     * @param test The test instance to run.
     * @return The final RtsTestResult Protobuf payload.
     * @throws InterruptedException if the execution thread is interrupted.
     */
    public RtsTestResult runTestBlocking(RtsBaseTest test) throws InterruptedException {
        long startTimeMs = System.currentTimeMillis();
        mIsFinished.set(false);
        mFirstStatus = TestStatus.TEST_STATUS_UNSPECIFIED;
        mHasDuplicateWrite.set(false);
        mDuplicateWriteMessage = "";
        synchronized (mThreadLock) {
            mTestThread = Thread.currentThread();
        }
        mCurrentTest = test;
        mConnectionLatch = new CountDownLatch(1);
        mLifecycleLatch = new CountDownLatch(1);

        Bundle config = test.getConfig();
        String rigName = null;
        if (config != null) {
            rigName = config.getString(RtsConstants.EXTRA_RIG_NAME);
        }
        if (rigName == null) {
            rigName = "";
        }
        AudioTestHarness harness = AudioTestHarness.UNSPECIFIED;
        String setupError = null;

        try {
            harness = RtsBaseTest.mapRigNameToHarness(rigName);
        } catch (IllegalArgumentException e) {
            setupError = "Invalid rig configuration: " + e.getMessage();
        }

        String displayMode =
                config != null
                        ? config.getString(
                                RtsConstants.EXTRA_DISPLAY_MODE, RtsConstants.DISPLAY_MODE_UNFOLDED)
                        : RtsConstants.DISPLAY_MODE_UNFOLDED;

        AudioTestInfoManager testInfoManager =
                new AudioTestInfoManager(test.getTestName(), displayMode, harness);
        test.setTestInfoManager(testInfoManager);
        test.setReportLog(mReportLog);

        AudioTestInfoManager.TestInfoListener listener =
                new AudioTestInfoManager.TestInfoListener() {
                    @Override
                    public void onTestInfoChanged(AudioTestInfo newInfo) {
                        TestStatus status = newInfo.getTestStatus();
                        if (status != TestStatus.TEST_STATUS_UNSPECIFIED) {
                            if (mIsFinished.get()) {
                                mHasDuplicateWrite.set(true);
                                mDuplicateWriteMessage =
                                        "Duplicate test status update. Status already finalized"
                                                + " to "
                                                + mFirstStatus.name()
                                                + ". Attempted update: "
                                                + status.name();
                                finishTest();
                                return;
                            }
                            mFirstStatus = status;
                            finishTest();
                        }
                    }
                };
        testInfoManager.addListener(listener);

        RtsTestResult finalResult = null;
        try {
            executeTestSteps(test, config, setupError);
        } catch (TimeoutException e) {
            test.markAsFailed(e.getMessage());
        } catch (InterruptedException e) {
            Log.w(TAG, "Test execution thread interrupted.");
            if (test.getTestInfo().getTestStatus() != TestStatus.TEST_STATUS_FAILED) {
                test.markAsFailed("Test execution interrupted.");
            }
            throw e;
        } catch (Exception e) {
            Log.e(TAG, "Unhandled exception during test run", e);
            test.markAsFailed("Runtime Exception: " + e.toString());
        } finally {
            // 5. Guaranteed cleanup and reporting
            Log.d(TAG, "Performing post-test cleanup and reporting...");
            safeRemoveListener(testInfoManager, listener);
            AudioMetricsRecord record = safeCompileMetrics(test);
            String mpcReportLogJson = safeSubmitPerformanceClassEvaluator(test);
            safeTestCleanup(test);
            try {
                finalResult = buildTestResult(test, startTimeMs, record, mpcReportLogJson);
                reportHostResult(finalResult);
            } finally {
                // Reset thread reference BEFORE calling unbind to avoid self-interrupt
                synchronized (mThreadLock) {
                    mTestThread = null;
                }
                mCurrentTest = null;

                if (mHostConnection != null) {
                    mHostConnection.unbind();
                }
            }
        }
        if (mHasDuplicateWrite.get()) {
            throw new IllegalStateException(mDuplicateWriteMessage);
        }
        return finalResult;
    }

    private void safeRemoveListener(
            AudioTestInfoManager testInfoManager, AudioTestInfoManager.TestInfoListener listener) {
        try {
            testInfoManager.removeListener(listener);
        } catch (Exception e) {
            Log.e(TAG, "Error removing testInfoManager listener", e);
        }
    }

    private AudioMetricsRecord safeCompileMetrics(RtsBaseTest test) {
        try {
            AudioMetricsRecord record = test.compileMetricsRecord();
            test.reportTestMetrics(record);
            return record;
        } catch (Exception e) {
            Log.e(TAG, "Error compiling or reporting test metrics", e);
            return null;
        }
    }

    private String safeSubmitPerformanceClassEvaluator(RtsBaseTest test) {
        try {
            PerformanceClassEvaluator pce = test.compilePerformanceClassEvaluator();
            if (pce != null && !pce.getRequirements().isEmpty()) {
                // Snapshot requirements BEFORE calling submitAndVerify(), because
                // PerformanceClassEvaluator clears mRequirements internally upon submission.
                ImmutableSet<Requirement> requirements = ImmutableSet.copyOf(pce.getRequirements());
                try {
                    pce.submitAndVerify();
                } catch (Throwable t) {
                    Log.e(TAG, "Performance class requirements failed", t);
                }
                return RtsTestUtils.extractMpcReportLogJson(
                        RtsTestUtils.getMpcReportLogFile(), requirements);
            }
        } catch (Throwable t) {
            Log.e(TAG, "Error submitting PerformanceClassEvaluator or extracting MPC log", t);
        }
        return "";
    }

    private void safeTestCleanup(RtsBaseTest test) {
        try {
            test.onTestCleanup();
        } catch (Exception e) {
            Log.e(TAG, "Error in test cleanup hook", e);
        }
    }

    private RtsTestResult buildTestResult(
            RtsBaseTest test,
            long startTimeMs,
            AudioMetricsRecord record,
            String mpcReportLogJson) {
        if (record == null) {
            record = AudioMetricsRecord.newBuilder().setTestInfo(test.getTestInfo()).build();
        }

        RtsTestResult.Builder builder =
                RtsTestResult.newBuilder()
                        .setTestFqcn(test.getClass().getName())
                        .setStartTimeMs(startTimeMs)
                        .setEndTimeMs(System.currentTimeMillis())
                        .setAudioMetricsRecord(record);

        if (mpcReportLogJson != null && !mpcReportLogJson.isEmpty()) {
            builder.setMpcReportLogJson(mpcReportLogJson);
        }

        File artifactDir = test.getArtifactDir(test.getTestInfo());
        if (artifactDir != null && artifactDir.exists() && artifactDir.isDirectory()) {
            File[] list = artifactDir.listFiles();
            if (list != null && list.length > 0) {
                builder.setArtifactDir(artifactDir.getAbsolutePath());
            }
        }
        return builder.build();
    }

    private void reportHostResult(RtsTestResult result) {
        if (mHostConnection != null && mHostConnection.isBound()) {
            try {
                mHostConnection.reportTestResult(result);
            } catch (Exception e) {
                Log.e(TAG, "Error reporting test result to host connection", e);
            }
        }
    }

    private void executeTestSteps(RtsBaseTest test, Bundle config, String setupError)
            throws InterruptedException, TimeoutException {
        String host = config != null ? config.getString("host") : null;
        if (host == null) {
            host = "localhost";
        }
        int port = config != null ? config.getInt("port", 8080) : 8080;
        int executionTimeoutSec =
                config != null
                        ? config.getInt(
                                RtsConstants.EXTRA_EXECUTION_TIMEOUT_SEC,
                                RtsConstants.DEFAULT_EXECUTION_TIMEOUT_SEC)
                        : RtsConstants.DEFAULT_EXECUTION_TIMEOUT_SEC;

        Log.d(TAG, "Connecting to host bridge at " + host + ":" + port);
        if (!mHostConnection.bind(host, port)) {
            test.markAsFailed("Failed to bind to RtsHostBridgeService");
            return;
        }

        // 1. Wait for gRPC connection bridge to connect
        Log.d(TAG, "Waiting for host connection bridge...");
        if (!mConnectionLatch.await(10, TimeUnit.SECONDS)) {
            throw new TimeoutException("Timed out waiting for host connection bridge (10s)");
        }

        if (test.getTestInfo().getTestStatus() == TestStatus.TEST_STATUS_FAILED) {
            return;
        }

        // 2. Handshake start
        mHostConnection.startTest(test.getTestName());

        if (setupError != null) {
            test.markAsFailed(setupError);
            return;
        }

        // 3. Run test setup and test logic
        test.clearArtifacts(test.getTestInfo());
        if (mRigControllerSupplier != null) {
            test.setRigController(mRigControllerSupplier.get());
        }
        test.onTestSetup();
        if (test.getTestInfo().getTestStatus() == TestStatus.TEST_STATUS_FAILED) {
            return;
        }

        test.runTestLogic();

        // 4. Block thread waiting for test completion (or timeout)
        Log.d(TAG, "Waiting for test completion (timeout=" + executionTimeoutSec + "s)...");
        if (!mLifecycleLatch.await(executionTimeoutSec, TimeUnit.SECONDS)) {
            test.markAsFailed(
                    "Framework execution timeout after " + executionTimeoutSec + " seconds.");
        }
    }

    private void finishTest() {
        if (mIsFinished.compareAndSet(false, true)) {
            Log.i(TAG, "finishTest: Signalling test completion.");
            if (mConnectionLatch != null) {
                mConnectionLatch.countDown();
            }
            if (mLifecycleLatch != null) {
                mLifecycleLatch.countDown();
            }
        }
    }
}
