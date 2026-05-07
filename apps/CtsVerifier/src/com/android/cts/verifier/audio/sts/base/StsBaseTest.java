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

package com.android.cts.verifier.audio.sts.base;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.android.cts.audiosts.proto.StsTestResult;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.TestListActivity;
import com.android.cts.verifier.TestListAdapter;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Universal abstract framework template class extended by individual automated Subsystem Test Suite
 * (STS) items. Governs isolated execution worker threads, time-bounded lifecycle blocks, and
 * thread-safe teardown consolidations.
 */
public abstract class StsBaseTest {
    private static final String TAG = "StsBaseTest";

    private final AtomicBoolean mIsFinished = new AtomicBoolean(false);
    private StsHostConnection mHostConnection;
    private Thread mTestThread;
    private final Handler mMainHandler;

    private final Context mContext;

    protected TestListener mTestListener;
    protected Bundle mConfig;
    protected CtsVerifierReportLog mReportLog;

    private final CountDownLatch mLifecycleLatch = new CountDownLatch(1);
    private StsTestResult mFinalResult = StsTestResult.TEST_RESULT_UNKNOWN;
    private String mFinalMessage = "";

    public interface TestListener {
        void onTestFinished(StsTestResult result, String message);
    }

    public void onServiceConnected() {
        Log.d(
                TAG,
                "onServiceConnected: Host connection ready, spawning background execution thread.");

        createReportLog(getReportSectionName());

        mTestThread =
                new Thread(
                        () -> {
                            try {
                                if (mHostConnection != null) {
                                    mHostConnection.startTest(getTestId());
                                } else {
                                    mFinalResult = StsTestResult.TEST_RESULT_FAILED;
                                    mFinalMessage = "Host connection not available";
                                    mLifecycleLatch.countDown();
                                }
                            } catch (Exception e) {
                                Log.e(TAG, "Failed to submit remote host handshake: ", e);
                                mFinalResult = StsTestResult.TEST_RESULT_FAILED;
                                mFinalMessage =
                                        "Host bridge connection handshake failed during setup";
                                mLifecycleLatch.countDown();
                            }

                            if (mFinalResult != StsTestResult.TEST_RESULT_FAILED) {
                                try {
                                    runTestLogic();
                                } catch (Exception e) {
                                    Log.e(TAG, "Unhandled exception inside runTestLogic: ", e);
                                    finishTest(
                                            StsTestResult.TEST_RESULT_FAILED,
                                            "Runtime Exception inside logic: " + e.toString());
                                }
                            }

                            // TIME-BOUNDED FRAMEWORK LIFECYCLE BLOCK: Suspends execution safely.
                            // Prevents framework from hanging indefinitely if an asynchronous
                            // callback fails to fire.
                            int timeoutSec = getConfigInt("timeout_sec", 20);
                            try {
                                Log.d(
                                        TAG,
                                        "StsBaseTest Loop: Entering time-bounded lifecycle latch"
                                            + " sleep state (timeout="
                                                + timeoutSec
                                                + "s)...");
                                boolean completedInTime =
                                        mLifecycleLatch.await(timeoutSec, TimeUnit.SECONDS);
                                if (!completedInTime) {
                                    Log.w(
                                            TAG,
                                            "StsBaseTest Loop: Test execution timed out! Forcing"
                                                + " failure result.");
                                    mFinalResult = StsTestResult.TEST_RESULT_FAILED;
                                    mFinalMessage =
                                            "Framework execution timeout after "
                                                    + timeoutSec
                                                    + " seconds.";
                                }
                            } catch (InterruptedException e) {
                                Log.w(TAG, "Framework lifecycle thread interrupted.");
                                Thread.currentThread().interrupt();
                                mFinalResult = StsTestResult.TEST_RESULT_FAILED;
                                mFinalMessage = "Framework lifecycle thread execution interrupted.";
                            }

                            // Centralized, safe framework thread consolidation!
                            Log.d(
                                    TAG,
                                    "StsBaseTest Loop: Thread context ready, processing final"
                                        + " consolidations...");
                            reportTestMetrics();
                            onTestCleanup();

                            try {
                                if (mHostConnection != null && mHostConnection.isBound()) {
                                    mHostConnection.reportTestResult(getTestId(), mFinalResult);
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
                                                    mFinalResult, mFinalMessage);
                                        }
                                    });
                        },
                        "StsTestThread_" + getTestId());
        mTestThread.start();
    }

    public void onServiceDisconnected() {
        Log.w(TAG, "onServiceDisconnected: Bound host connection channel dropped unexpectedly.");
        if (mTestThread != null && mTestThread.isAlive()) {
            Log.i(TAG, "Interrupting running test worker thread due to link connection failure.");
            mTestThread.interrupt();
        }
        finishTest(StsTestResult.TEST_RESULT_FAILED, "Remote host connection dropped unexpectedly");
    }

    public StsBaseTest(Context context) {
        mContext = context;
        mMainHandler = new Handler(Looper.getMainLooper());
        mHostConnection =
                new StsHostConnection(
                        context,
                        new StsHostConnection.Listener() {
                            @Override
                            public void onServiceConnected() {
                                StsBaseTest.this.onServiceConnected();
                            }

                            @Override
                            public void onServiceDisconnected() {
                                StsBaseTest.this.onServiceDisconnected();
                            }
                        });
    }

    protected Context getContext() {
        return mContext;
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

    protected abstract String getTestId();

    protected abstract String getReportSectionName();

    protected abstract void reportTestMetrics();

    /** Triggers host connection binding. */
    public void runTest() {
        mIsFinished.set(false);
        mFinalResult = StsTestResult.TEST_RESULT_UNKNOWN;
        mFinalMessage = "";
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

    protected void createReportLog(String sectionName) {
        String reportSectionName =
                TestListAdapter.setTestNameSuffix(
                        TestListActivity.sCurrentDisplayMode, sectionName);
        mReportLog =
                new CtsVerifierReportLog(
                        PassFailButtons.AUDIO_TESTS_REPORT_LOG_NAME, reportSectionName);
    }

    protected void finishTest(StsTestResult result, String message) {
        if (!mIsFinished.compareAndSet(false, true)) {
            return;
        }
        Log.i(TAG, "finishTest caught - result: " + result + " | description: " + message);
        mFinalResult = result;
        mFinalMessage = message;

        // Trigger latch reduction to immediately awaken the background executor thread
        mLifecycleLatch.countDown();
    }
}
