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

package com.android.cts.verifier.audio.rts.utils;

import static com.android.cts.verifier.TestListAdapter.setTestNameSuffix;
import static com.android.cts.verifier.audio.rts.base.RtsConstants.DISPLAY_MODE_FOLDED;

import android.content.Context;
import android.util.Log;

import androidx.annotation.VisibleForTesting;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Manager for synchronizing test results between Manual and Automated tests on a single DUT. */
public final class TestLinkManager {

    private static final String TAG = TestLinkManager.class.getSimpleName();

    private static final Map<String, String> MANUAL_TO_AUTO_MAP = new HashMap<>();
    private static final Map<String, String> AUTO_TO_MANUAL_MAP = new HashMap<>();

    static {
        // NOTE: Test authors must explicitly register all manual-to-automated test pairs here to
        // enable synchronization.
        // Example:
        // link(ManualTestClass.class, AutoTestClass.class);
    }

    private TestLinkManager() {}

    /** Clears all registered manual and automated test links. Only for use in unit tests. */
    @VisibleForTesting
    public static void clearLinks() {
        MANUAL_TO_AUTO_MAP.clear();
        AUTO_TO_MANUAL_MAP.clear();
    }

    /** Primary implementation: links manual test ID string to automated test FQCN string. */
    public static void link(String manualTestId, String autoTestFqcn) {
        Objects.requireNonNull(manualTestId, "manualTestId must not be null");
        Objects.requireNonNull(autoTestFqcn, "autoTestFqcn must not be null");
        Log.d(TAG, "Linking Manual -> Auto: " + manualTestId + " -> " + autoTestFqcn);
        MANUAL_TO_AUTO_MAP.put(manualTestId, autoTestFqcn);
        AUTO_TO_MANUAL_MAP.put(autoTestFqcn, manualTestId);

        // Also register [folded] variant in case the test is run in folded mode
        String foldedManual = setTestNameSuffix(DISPLAY_MODE_FOLDED, manualTestId);
        String foldedAuto = setTestNameSuffix(DISPLAY_MODE_FOLDED, autoTestFqcn);
        MANUAL_TO_AUTO_MAP.put(foldedManual, foldedAuto);
        AUTO_TO_MANUAL_MAP.put(foldedAuto, foldedManual);
    }

    /** Convenience overload: Java Class references for standard tests. */
    public static void link(Class<?> manualClass, Class<?> autoClass) {
        final String manualTestFqcn = manualClass.getName();
        final String autoTestFqcn = autoClass.getName();
        link(manualTestFqcn, autoTestFqcn);
    }

    /** Convenience overload: Java Class reference for manual test + String automated test. */
    public static void link(Class<?> manualClass, String autoTestFqcn) {
        final String manualTestFqcn = manualClass.getName();
        link(manualTestFqcn, autoTestFqcn);
    }

    /** Convenience overload: String manual test ID + Java Class reference for automated test. */
    public static void link(String manualTestId, Class<?> autoClass) {
        final String autoTestFqcn = autoClass.getName();
        link(manualTestId, autoTestFqcn);
    }

    /** Syncs result when a Manual test finishes with explicit start and end timestamps. */
    public static void syncResultManualToAuto(
            Context context,
            String manualTestId,
            boolean passed,
            String displayMode,
            long startTimeMs,
            long endTimeMs) {
        String autoFqcn = MANUAL_TO_AUTO_MAP.get(manualTestId);
        if (autoFqcn == null) {
            return;
        }

        Log.d(TAG, "Syncing Manual -> Auto result for: " + manualTestId + " -> " + autoFqcn);
        TestStatus status = passed ? TestStatus.TEST_STATUS_PASSED : TestStatus.TEST_STATUS_FAILED;
        RtsTestUtils.setCtsvTestResult(
                context,
                autoFqcn,
                status,
                "Synced from Manual test result",
                displayMode,
                startTimeMs,
                endTimeMs,
                /* isAutomated= */ false);
    }

    /** Syncs result when an Automated test finishes with explicit start and end timestamps. */
    public static void syncResultAutoToManual(
            Context context,
            String autoFqcn,
            TestStatus status,
            String displayMode,
            long startTimeMs,
            long endTimeMs) {
        String manualTestId = AUTO_TO_MANUAL_MAP.get(autoFqcn);
        if (manualTestId == null) {
            return;
        }

        Log.d(TAG, "Syncing Auto -> Manual result for: " + autoFqcn + " -> " + manualTestId);
        RtsTestUtils.setCtsvTestResult(
                context,
                manualTestId,
                status,
                "Synced from Automated test result",
                displayMode,
                startTimeMs,
                endTimeMs,
                /* isAutomated= */ true);
    }
}
