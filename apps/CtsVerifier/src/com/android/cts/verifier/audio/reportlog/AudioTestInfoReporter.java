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

package com.android.cts.verifier.audio.reportlog;

import android.mediapc.cts.common.PerformanceClassEvaluator;

import androidx.annotation.NonNull;

import com.android.cts.verifier.CtsVerifierReportLog;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.SkipReason;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import java.util.Locale;

/**
 * Unified contract for tracking, scaling, and reporting the execution metrics of audio tests.
 * Standardizes status compilation across both manual UI activities and automated test runners via
 * default interface traits.
 */
public interface AudioTestInfoReporter {

    /** Implementing classes instantiate and provide their active AudioTestInfoManager. */
    AudioTestInfoManager getTestInfoManager();

    /** Implementing classes provide their active CtsVerifierReportLog. */
    CtsVerifierReportLog getReportLog();

    /**
     * @return true if the test actually executed physically.
     */
    boolean hasRun();

    /**
     * @return The expected oneof case for the metrics record.
     */
    AudioMetricsRecord.MetricsRecordCase getMetricRecordType();

    /** Subclass contract to populate custom metrics into the builder. */
    void recordAudioMetrics(AudioMetricsRecord.Builder recordBuilder);

    /** Subclass contract to populate Media Performance Class (MPC) evaluations into the evaluator. */
    default void recordPerformanceClassTestResults(PerformanceClassEvaluator pce) {}

    /** Compiles the finalized PerformanceClassEvaluator instance. */
    default PerformanceClassEvaluator compilePerformanceClassEvaluator() {
        PerformanceClassEvaluator pce = new PerformanceClassEvaluator(getTestName());
        if (hasRun()) {
            recordPerformanceClassTestResults(pce);
        }
        return pce;
    }

    /**
     * Retrieves the canonical snake_case test name used for dashboard tracking and report logging.
     *
     * <p>By default, this method automatically derives the test name from the active Protobuf union
     * case (e.g., {@code AUDIO_WORKLOAD_TEST} becomes {@code "audio_workload_test"}).
     *
     * <p><b>Subclass Overriding Rules:</b>
     *
     * <ul>
     *   <li>If {@link #getMetricRecordType()} returns {@code METRICSRECORD_NOT_SET} (such as for
     *       decoupled custom schemas), subclasses <b>must</b> override this method to provide an
     *       explicit, non-empty test name.
     *   <li>Subclasses may optionally override this method at any time to decouple their dashboard
     *       test name from the underlying Protobuf field name.
     * </ul>
     *
     * @return The canonical test name string.
     * @throws UnsupportedOperationException if {@code METRICSRECORD_NOT_SET} is active and this
     *     method was not overridden.
     */
    default String getTestName() {
        AudioMetricsRecord.MetricsRecordCase recordCase = getMetricRecordType();
        if (recordCase == AudioMetricsRecord.MetricsRecordCase.METRICSRECORD_NOT_SET) {
            throw new UnsupportedOperationException(
                    "Subclasses returning METRICSRECORD_NOT_SET must override getTestName()!");
        }
        return recordCase.name().toLowerCase(Locale.ROOT);
    }

    /** Compiles the finalized structured metrics record protobuf. */
    default AudioMetricsRecord compileMetricsRecord() {
        AudioMetricsRecord.Builder recordBuilder =
                AudioMetricsRecord.newBuilder().setTestInfo(getTestInfo());

        // 1. Subclass contract populates custom metrics only if the test physically ran
        if (hasRun()) {
            recordAudioMetrics(recordBuilder);

            // Safeguard: Verify the populated union case exactly matches getMetricRecordType()!
            if (recordBuilder.getMetricsRecordCase() != getMetricRecordType()) {
                throw new IllegalStateException(
                        "Subclass populated incorrect metric record type! Expected: "
                                + getMetricRecordType().name()
                                + ", but found: "
                                + recordBuilder.getMetricsRecordCase().name());
            }
        }
        return recordBuilder.build();
    }

    /** Universal contract to compile, verify, and submit metrics to disk. */
    default void reportTestMetrics() {
        reportTestMetrics(compileMetricsRecord());
    }

    /** Submits a pre-compiled metrics record directly to disk without rebuilding. */
    default void reportTestMetrics(AudioMetricsRecord record) {
        AudioMetricsRepository.submit(getReportLog(), record);
    }

    default AudioTestInfo getTestInfo() {
        return getTestInfoManager().getTestInfo();
    }

    default void setTestInfo(AudioTestInfo testInfo) {
        getTestInfoManager().setTestInfo(testInfo);
    }

    default void markAsPassed(String detail) {
        AudioTestInfo.Builder builder =
                getTestInfo().toBuilder()
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .clearSkipReason();
        if (detail != null) {
            builder.setTestDetail(detail);
        } else {
            builder.clearTestDetail();
        }
        setTestInfo(builder.build());
    }

    default void markAsFailed(String detail) {
        AudioTestInfo.Builder builder =
                getTestInfo().toBuilder()
                        .setTestStatus(TestStatus.TEST_STATUS_FAILED)
                        .clearSkipReason();
        if (detail != null) {
            builder.setTestDetail(detail);
        } else {
            builder.clearTestDetail();
        }
        setTestInfo(builder.build());
    }

    default void markAsSkipped(@NonNull SkipReason reason, String detail) {
        AudioTestInfo.Builder builder =
                getTestInfo().toBuilder()
                        .setTestStatus(TestStatus.TEST_STATUS_SKIPPED)
                        .setSkipReason(reason);
        if (detail != null) {
            builder.setTestDetail(detail);
        } else {
            builder.clearTestDetail();
        }
        setTestInfo(builder.build());
    }

    default void markAsSkipped(@NonNull SkipReason reason) {
        markAsSkipped(reason, null);
    }

    default void markAsFailedButNotMandated(String detail) {
        AudioTestInfo.Builder builder =
                getTestInfo().toBuilder()
                        .setTestStatus(TestStatus.TEST_STATUS_FAILED_NOT_YET_MANDATED)
                        .clearSkipReason();
        if (detail != null) {
            builder.setTestDetail(detail);
        } else {
            builder.clearTestDetail();
        }
        setTestInfo(builder.build());
    }

    default void markAsMarginalPassed(String detail) {
        AudioTestInfo.Builder builder =
                getTestInfo().toBuilder()
                        .setTestStatus(TestStatus.TEST_STATUS_MARGINAL_PASSED)
                        .clearSkipReason();
        if (detail != null) {
            builder.setTestDetail(detail);
        } else {
            builder.clearTestDetail();
        }
        setTestInfo(builder.build());
    }

    default void resetTestStatus() {
        setTestInfo(
                getTestInfo().toBuilder()
                        .setTestStatus(TestStatus.TEST_STATUS_UNSPECIFIED)
                        .clearSkipReason()
                        .clearTestDetail()
                        .build());
    }
}
