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
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.android.cts.audiorts.proto.RtsTestResult;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.audio.reportlog.AudioArtifactReporter;
import com.android.cts.verifier.audio.reportlog.AudioMetricsRepository;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoManager;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoReporter;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Universal abstract framework template class extended by individual automated Subsystem Test Suite
 * (RTS) items. Governs isolated execution worker threads, time-bounded lifecycle blocks, and
 * thread-safe teardown consolidations.
 */
// TODO(fredjksung): Remove AudioRTS annotation for base class once actual tests are implemented.
@AudioRTS(enabled = false)
public abstract class RtsBaseTest implements AudioTestInfoReporter, AudioArtifactReporter {
    private static final String TAG = "RtsBaseTest";

    private final AtomicBoolean mIsFinished = new AtomicBoolean(false);
    private final CountDownLatch mLifecycleLatch = new CountDownLatch(1);
    private RtsHostConnection mHostConnection;
    private Thread mTestThread;
    private final Handler mMainHandler;

    private final Context mContext;

    protected TestListener mTestListener;
    protected Bundle mConfig;
    protected CtsVerifierReportLog mReportLog;
    private AudioTestInfoManager mTestInfoManager;

    public interface TestListener {
        void onTestFinished(TestStatus status, String message);
    }

    public void onServiceConnected() {
        Log.d(
                TAG,
                "onServiceConnected: Host connection ready, spawning background execution thread.");

        mTestThread =
                new Thread(
                        () -> {
                            try {
                                if (mHostConnection != null) {
                                    mHostConnection.startTest(getTestName());
                                } else {
                                    markAsFailed("Host connection not available");
                                }
                            } catch (Exception e) {
                                Log.e(TAG, "Failed to submit remote host handshake: ", e);
                                markAsFailed(
                                        "Host bridge connection handshake failed during setup");
                            }

                            if (getTestInfo().getTestStatus() != TestStatus.TEST_STATUS_FAILED) {
                                try {
                                    clearArtifacts(getTestInfo());
                                    runTestLogic();
                                } catch (Exception e) {
                                    Log.e(TAG, "Unhandled exception inside runTestLogic: ", e);
                                    markAsFailed("Runtime Exception inside logic: " + e.toString());
                                }
                            }

                            // TIME-BOUNDED FRAMEWORK LIFECYCLE BLOCK: Suspends execution safely.
                            // Prevents framework from hanging indefinitely if an asynchronous
                            // callback fails to fire.
                            int timeoutSec = getConfigInt("timeout_sec", 20);
                            try {
                                Log.d(
                                        TAG,
                                        "RtsBaseTest Loop: Entering time-bounded lifecycle latch"
                                                + " sleep state (timeout="
                                                + timeoutSec
                                                + "s)...");
                                boolean completedInTime =
                                        mLifecycleLatch.await(timeoutSec, TimeUnit.SECONDS);
                                if (!completedInTime) {
                                    Log.w(
                                            TAG,
                                            "RtsBaseTest Loop: Test execution timed out! Forcing"
                                                    + " failure result.");
                                    markAsFailed(
                                            "Framework execution timeout after "
                                                    + timeoutSec
                                                    + " seconds.");
                                }
                            } catch (InterruptedException e) {
                                Log.w(TAG, "Framework lifecycle thread interrupted.");
                                Thread.currentThread().interrupt();
                                markAsFailed("Framework lifecycle thread execution interrupted.");
                            }

                            // Centralized, safe framework thread consolidation!
                            Log.d(
                                    TAG,
                                    "RtsBaseTest Loop: Thread context ready, processing final"
                                            + " consolidations...");

                            AudioMetricsRecord finalRecord = compileMetricsRecord();
                            reportTestMetrics(finalRecord);
                            onTestCleanup();

                            // Wrap the record inside the gRPC message wrapper
                            RtsTestResult.Builder resultBuilder =
                                    RtsTestResult.newBuilder().setAudioMetricsRecord(finalRecord);
                            File artifactDir = getArtifactDir(getTestInfo());
                            if (artifactDir != null
                                    && artifactDir.exists()
                                    && artifactDir.isDirectory()) {
                                File[] list = artifactDir.listFiles();
                                if (list != null && list.length > 0) {
                                    // Only set the artifact dir if there are files in it.
                                    resultBuilder.setArtifactDir(artifactDir.getAbsolutePath());
                                }
                            }

                            try {
                                if (mHostConnection != null && mHostConnection.isBound()) {
                                    mHostConnection.reportTestResult(resultBuilder.build());
                                }
                            } catch (Exception e) {
                                Log.e(
                                        TAG,
                                        "Failed to transmit final test result via host connection"
                                                + " tether",
                                        e);
                            }
                            mHostConnection.unbind();

                            mMainHandler.post(
                                    () -> {
                                        if (mTestListener != null) {
                                            mTestListener.onTestFinished(
                                                    finalRecord.getTestInfo().getTestStatus(),
                                                    finalRecord.getTestInfo().getTestDetail());
                                        }
                                    });
                        },
                        "RtsTestThread_" + getTestName());
        mTestThread.start();
    }

    public void onServiceDisconnected() {
        Log.w(TAG, "onServiceDisconnected: Bound host connection channel dropped unexpectedly.");
        if (mTestThread != null && mTestThread.isAlive()) {
            Log.i(TAG, "Interrupting running test worker thread due to link connection failure.");
            mTestThread.interrupt();
        }
        markAsFailed("Remote host connection dropped unexpectedly");
    }

    public RtsBaseTest(Context context) {
        mContext = context;
        mMainHandler = new Handler(Looper.getMainLooper());
        mHostConnection =
                new RtsHostConnection(
                        context,
                        new RtsHostConnection.Listener() {
                            @Override
                            public void onServiceConnected() {
                                RtsBaseTest.this.onServiceConnected();
                            }

                            @Override
                            public void onServiceDisconnected() {
                                RtsBaseTest.this.onServiceDisconnected();
                            }
                        });
        mReportLog =
                new CtsVerifierReportLog(
                        PassFailButtons.AUDIO_TESTS_REPORT_LOG_NAME,
                        AudioMetricsRepository.ROOT_METRICS_FIELD_NAME);
    }

    protected Context getContext() {
        return mContext;
    }

    @Override
    public Context getReporterContext() {
        return getContext();
    }

    protected void writeArtifact(String fileName, byte[] content) {
        File dir = getArtifactDir(getTestInfo());
        if (!dir.exists()) {
            if (!dir.mkdirs()) {
                Log.e(TAG, "Failed to create directory: " + dir.getAbsolutePath());
                return;
            }
        }
        File file = new File(dir, fileName);
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content);
            Log.i(TAG, "Saved artifact: " + file.getAbsolutePath());
        } catch (IOException e) {
            Log.e(TAG, "Failed to write artifact: " + fileName, e);
        }
    }

    protected void writeArtifact(String fileName, String content) {
        writeArtifact(fileName, content.getBytes());
    }

    public void setTestConfig(Bundle config) {
        mConfig = config;
    }

    protected String getConfigString(String key, String defaultValue) {
        return (mConfig != null && mConfig.containsKey(key))
                ? mConfig.getString(key)
                : defaultValue;
    }

    protected int getConfigInt(String key, int defaultValue) {
        return (mConfig != null && mConfig.containsKey(key)) ? mConfig.getInt(key) : defaultValue;
    }

    protected boolean getConfigBoolean(String key, boolean defaultValue) {
        return (mConfig != null && mConfig.containsKey(key))
                ? mConfig.getBoolean(key)
                : defaultValue;
    }

    public void setTestListener(TestListener listener) {
        mTestListener = listener;
    }

    private static AudioTestHarness mapRigNameToHarness(String rigName) {
        if (rigName == null || rigName.isEmpty()) {
            return AudioTestHarness.UNSPECIFIED;
        }

        String upperRigName = rigName.toUpperCase(Locale.ROOT);
        for (AudioTestHarness harness : AudioTestHarness.values()) {
            if (harness.name().equals(upperRigName)) {
                return harness;
            }
        }

        throw new IllegalArgumentException(
                "Unknown rigName: "
                        + rigName
                        + ". Must match one of AudioTestHarness enum values.");
    }

    /** Triggers host connection binding. */
    public void runTest() {
        mIsFinished.set(false);

        String rigName = getConfigString(RtsConstants.EXTRA_RIG_NAME, "");
        AudioTestHarness harness = AudioTestHarness.UNSPECIFIED;
        String setupError = null;

        try {
            harness = mapRigNameToHarness(rigName);
        } catch (IllegalArgumentException e) {
            setupError = "Invalid rig configuration: " + e.getMessage();
        }

        String displayMode =
                getConfigString(
                        RtsConstants.EXTRA_DISPLAY_MODE, RtsConstants.DISPLAY_MODE_UNFOLDED);
        mTestInfoManager = new AudioTestInfoManager(getTestName(), displayMode, harness);

        mTestInfoManager.addListener(
                new AudioTestInfoManager.TestInfoListener() {
                    @Override
                    public void onTestInfoChanged(AudioTestInfo newInfo) {
                        TestStatus status = newInfo.getTestStatus();
                        if (status != TestStatus.TEST_STATUS_UNSPECIFIED) {
                            finishTest();
                            // Remove the listener to avoid triggering finishTest() multiple
                            // times.
                            mTestInfoManager.removeListener(this);
                        }
                    }
                });

        if (setupError != null) {
            markAsFailed(setupError);
        }

        String host = getConfigString("host", "localhost");
        int port = getConfigInt("port", 8080);
        mHostConnection.bind(host, port);
    }

    /**
     * Executed entirely on a dedicated background Java worker thread after host handshakes
     * complete.
     */
    protected abstract void runTestLogic();

    /** Teardown hook allowing concrete tests to safely release local resources before reporting. */
    protected void onTestCleanup() {}

    private void finishTest() {
        if (!mIsFinished.compareAndSet(false, true)) {
            return;
        }
        Log.i(
                TAG,
                "finishTest caught - status: "
                        + getTestInfo().getTestStatus()
                        + " | description: "
                        + getTestInfo().getTestDetail());

        // Trigger latch reduction to immediately awaken the background executor thread
        mLifecycleLatch.countDown();
    }

    @Override
    public AudioTestInfoManager getTestInfoManager() {
        return mTestInfoManager;
    }

    @Override
    public CtsVerifierReportLog getReportLog() {
        return mReportLog;
    }
}
