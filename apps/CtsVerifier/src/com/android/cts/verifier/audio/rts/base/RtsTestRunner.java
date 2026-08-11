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
import android.os.Bundle;
import android.util.Log;

import com.android.cts.audiorts.proto.RigControlServiceGrpc;
import com.android.cts.audiorts.proto.RtsTestResult;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.audio.reportlog.AudioMetricsRepository;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoManager;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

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

    /** Carrier class for test execution results. */
    public static class TestResult {
        private final TestStatus mStatus;
        private final String mMessage;

        public TestResult(TestStatus status, String message) {
            mStatus = status;
            mMessage = message;
        }

        public TestStatus getStatus() {
            return mStatus;
        }

        public String getMessage() {
            return mMessage;
        }
    }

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
     * @return The final TestResult.
     * @throws InterruptedException if the execution thread is interrupted.
     */
    public TestResult runTestBlocking(RtsBaseTest test) throws InterruptedException {
        long startTime = System.currentTimeMillis();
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

        try {
            String host = null;
            if (config != null) {
                host = config.getString("host");
            }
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
                return new TestResult(
                        test.getTestInfo().getTestStatus(), test.getTestInfo().getTestDetail());
            }
            // 1. Wait for gRPC connection bridge to connect
            Log.d(TAG, "Waiting for host connection bridge...");
            if (!mConnectionLatch.await(10, TimeUnit.SECONDS)) {
                throw new TimeoutException("Timed out waiting for host connection bridge (10s)");
            }

            if (test.getTestInfo().getTestStatus() == TestStatus.TEST_STATUS_FAILED) {
                return new TestResult(
                        test.getTestInfo().getTestStatus(), test.getTestInfo().getTestDetail());
            }

            // 2. Handshake start
            mHostConnection.startTest(test.getTestName());

            if (setupError != null) {
                test.markAsFailed(setupError);
                return new TestResult(
                        test.getTestInfo().getTestStatus(), test.getTestInfo().getTestDetail());
            }

            // 3. Run test setup and test logic
            test.clearArtifacts(test.getTestInfo());
            if (mRigControllerSupplier != null) {
                test.setRigController(mRigControllerSupplier.get());
            }
            test.onTestSetup();
            if (test.getTestInfo().getTestStatus() != TestStatus.TEST_STATUS_FAILED) {
                test.runTestLogic();

                // 4. Block thread waiting for test completion (or timeout)
                Log.d(TAG, "Waiting for test completion (timeout=" + executionTimeoutSec + "s)...");
                if (!mLifecycleLatch.await(executionTimeoutSec, TimeUnit.SECONDS)) {
                    test.markAsFailed(
                            "Framework execution timeout after "
                                    + executionTimeoutSec
                                    + " seconds.");
                }
            }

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
            try {
                testInfoManager.removeListener(listener);
                AudioMetricsRecord finalRecord = test.compileMetricsRecord();
                test.reportTestMetrics(finalRecord);
                test.onTestCleanup();

                if (mHostConnection != null && mHostConnection.isBound()) {
                    RtsTestResult.Builder resultBuilder =
                            RtsTestResult.newBuilder()
                                    .setTestFqcn(test.getClass().getName())
                                    .setAudioMetricsRecord(finalRecord)
                                    .setStartTimeMs(startTime)
                                    .setEndTimeMs(System.currentTimeMillis());
                    File artifactDir = test.getArtifactDir(test.getTestInfo());
                    if (artifactDir != null && artifactDir.exists() && artifactDir.isDirectory()) {
                        File[] list = artifactDir.listFiles();
                        if (list != null && list.length > 0) {
                            resultBuilder.setArtifactDir(artifactDir.getAbsolutePath());
                        }
                    }
                    mHostConnection.reportTestResult(resultBuilder.build());
                }
            } catch (Exception e) {
                Log.e(TAG, "Error in post-test reporting/cleanup", e);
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
        return new TestResult(
                test.getTestInfo().getTestStatus(), test.getTestInfo().getTestDetail());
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
