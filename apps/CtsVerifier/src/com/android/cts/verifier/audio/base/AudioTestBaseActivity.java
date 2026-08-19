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

package com.android.cts.verifier.audio.base;

import android.content.Intent;
import android.content.res.Configuration;
import android.mediapc.cts.common.PerformanceClassEvaluator;
import android.os.Bundle;
import android.util.Log;

import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.TestListActivity;
import com.android.cts.verifier.TestResult;
import com.android.cts.verifier.audio.reportlog.AudioArtifactReporter;
import com.android.cts.verifier.audio.reportlog.AudioMetricsRepository;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoManager;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoReporter;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

/**
 * Universal abstract parent class designed to manage and standardize all manual CTS-V UI audio
 * tests. Ensures uniform test status extraction and guarantees state injection directly into the
 * CtsVerifierReportLog.
 */
public abstract class AudioTestBaseActivity extends PassFailButtons.Activity
        implements AudioTestInfoReporter, AudioArtifactReporter {
    private static final String TAG = AudioTestBaseActivity.class.getSimpleName();

    private AudioTestInfoManager mTestInfoManager;

    @Override
    public AudioTestInfoManager getTestInfoManager() {
        return mTestInfoManager;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mTestInfoManager =
                new AudioTestInfoManager(
                        getTestName(), TestListActivity.getDisplayMode(), AudioTestHarness.MANUAL);

        getTestInfoManager().addListener(newInfo -> updateUiState());
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Ensure display mode remains perfectly synchronized if CtsVerifier retains instance
        setTestInfo(
                getTestInfo().toBuilder()
                        .setDisplayMode(TestListActivity.getDisplayMode())
                        .build());
    }

    /** Safely synchronizes the standard PassFailButtons UI with the active TestInfo state. */
    private void updateUiState() {
        if (getPassButton() == null) {
            return;
        }

        boolean canPass = false;
        switch (getTestInfo().getTestStatus()) {
            case TEST_STATUS_PASSED:
            case TEST_STATUS_SKIPPED:
            case TEST_STATUS_SKIPPED_UNSUPPORTED_DEVICE:
            case TEST_STATUS_PASSED_ON_COMPLETION:
            case TEST_STATUS_FAILED_NOT_YET_MANDATED:
            case TEST_STATUS_MARGINAL_PASSED:
                canPass = true;
                break;
            case TEST_STATUS_FAILED:
            case TEST_STATUS_NOT_RUN:
            case TEST_STATUS_UNSPECIFIED:
            default:
                canPass = false;
                break;
        }
        getPassButton().setEnabled(canPass && isReportLogOkToPass());
    }

    @Override
    public final boolean requiresReportLog() {
        return true; // Enables PassFailButtons storage permission and UI checks
    }

    @Override
    public final String getReportFileName() {
        return PassFailButtons.AUDIO_TESTS_REPORT_LOG_NAME;
    }

    @Override
    public final String getReportSectionName() {
        return AudioMetricsRepository.ROOT_METRICS_FIELD_NAME;
    }

    @Override
    public final void recordTestResults() {
        reportTestMetrics();
        try {
            PerformanceClassEvaluator pce = compilePerformanceClassEvaluator();
            if (pce != null && !pce.getRequirements().isEmpty()) {
                pce.submitAndVerify();
            }
        } catch (Throwable e) {
            Log.e(TAG, "Error submitting PerformanceClassEvaluator: ", e);
        }
    }

    @Override
    public void setTestResultAndFinish(boolean passed) {
        TestStatus currentStatus = getTestInfo().getTestStatus();

        if (!passed) {
            // If passed is false, ensure status is FAILED with descriptive details
            switch (currentStatus) {
                case TEST_STATUS_PASSED:
                case TEST_STATUS_SKIPPED:
                case TEST_STATUS_SKIPPED_UNSUPPORTED_DEVICE:
                case TEST_STATUS_PASSED_ON_COMPLETION:
                case TEST_STATUS_FAILED_NOT_YET_MANDATED:
                case TEST_STATUS_MARGINAL_PASSED:
                    // User pressed FAIL button despite passing or skipped metrics
                    markAsFailed("Explicit failure despite passing/skipped metrics.");
                    break;
                case TEST_STATUS_UNSPECIFIED:
                case TEST_STATUS_NOT_RUN:
                    // User pressed FAIL button without completing test
                    markAsFailed("Explicit failure without completing test.");
                    break;
                case TEST_STATUS_FAILED:
                default:
                    // Already failed. Preserve existing custom failure details and metrics.
                    break;
            }
        } else {
            // passed is true
            switch (currentStatus) {
                case TEST_STATUS_FAILED:
                    // The test has been marked as failed.
                    // There are two scenarios we will reach this block:
                    // 1. The pass button was somehow enabled and pressed by the tester.
                    // 2. The test itself accidentally called setTestResultAndFinish(true)

                    // ERROR: This block should never be reached under normal operation.
                    throw new IllegalStateException(
                            "Contradiction! A tester pressed Pass or a test explicitly called"
                                + " setTestResultAndFinish(true) despite the test has been marked"
                                + " as failed.");
                case TEST_STATUS_UNSPECIFIED:
                case TEST_STATUS_NOT_RUN:
                    // Transition to passed
                    markAsPassed("Explicit pass without completing test.");
                    break;
                case TEST_STATUS_PASSED:
                case TEST_STATUS_SKIPPED:
                case TEST_STATUS_SKIPPED_UNSUPPORTED_DEVICE:
                case TEST_STATUS_PASSED_ON_COMPLETION:
                case TEST_STATUS_FAILED_NOT_YET_MANDATED:
                case TEST_STATUS_MARGINAL_PASSED:
                default:
                    // Preserve existing passing/skipped/soft-pass status
                    break;
            }
        }

        Intent intent = getIntent();
        long startTimeMs =
                intent != null ? intent.getLongExtra(TestResult.TEST_START_TIME, 0) : 0;
        long endTimeMs = System.currentTimeMillis();
        if (intent != null) {
            intent.putExtra(TestResult.TEST_END_TIME, endTimeMs);
        }

        syncResultManualToAutoViaReflection(
                getTestId(),
                passed,
                getTestInfo().getDisplayMode(),
                startTimeMs,
                endTimeMs);
        super.setTestResultAndFinish(passed);
    }

    /**
     * TODO(jijielin): Replace with direct invocation of TestLinkManager.syncResultManualToAuto
     * once the Audio RTS is released.
     *
     * Workaround: safely invokes TestLinkManager.syncResultManualToAuto via reflection to support
     * build configurations where Audio RTS is disabled via RELEASE_AUDIO_RTS_ENABLED.
     */
    private void syncResultManualToAutoViaReflection(
            String manualTestId,
            boolean passed,
            String displayMode,
            long startTimeMs,
            long endTimeMs) {
        try {
            Class<?> clazz =
                    Class.forName("com.android.cts.verifier.audio.rts.utils.TestLinkManager");
            java.lang.reflect.Method method =
                    clazz.getMethod(
                            "syncResultManualToAuto",
                            android.content.Context.class,
                            String.class,
                            boolean.class,
                            String.class,
                            long.class,
                            long.class);
            method.invoke(
                    null, this, manualTestId, passed, displayMode, startTimeMs, endTimeMs);
        } catch (ClassNotFoundException e) {
            // Audio RTS is disabled in build via RELEASE_AUDIO_RTS_ENABLED release flag.
        } catch (Exception e) {
            Log.e(TAG, "Error invoking TestLinkManager via reflection", e);
        }
    }
}
