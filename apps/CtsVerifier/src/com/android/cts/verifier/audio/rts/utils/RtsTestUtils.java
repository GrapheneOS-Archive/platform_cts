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

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.mediapc.cts.common.Requirement;
import android.os.Environment;
import android.util.Log;

import androidx.annotation.NonNull;

import com.android.compatibility.common.util.TestResultHistory;
import com.android.cts.audiorts.proto.CtsvMetadata;
import com.android.cts.verifier.TestListAdapter;
import com.android.cts.verifier.TestResult;
import com.android.cts.verifier.TestResultHistoryCollection;
import com.android.cts.verifier.TestResultsProvider;
import com.android.cts.verifier.audio.rts.base.AudioRTS;
import com.android.cts.verifier.audio.rts.base.RtsConstants;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Utility class containing shared helper methods for the RTS test framework. */
public final class RtsTestUtils {
    private static final String TAG = RtsTestUtils.class.getSimpleName();

    private RtsTestUtils() {}

    /**
     * Checks if a test is supported by the device based on its AudioRTS annotation, the active
     * display mode, and system features.
     *
     * @param context The context of the calling component.
     * @param annotation The AudioRTS annotation of the test class.
     * @param displayMode The current display mode of the device.
     * @return true if the test supported and should be executed/listed, false otherwise.
     */
    public static boolean isTestSupported(
            Context context, AudioRTS annotation, String displayMode) {
        if (annotation == null) {
            return true;
        }

        // 1. Judge by the current display mode
        String targetDisplayMode = displayMode.toUpperCase(Locale.ROOT);
        AudioRTS.DisplayMode testRequiredDisplayMode = annotation.displayMode();

        switch (testRequiredDisplayMode) {
            case SINGLE_DISPLAY_MODE -> {
                if (!targetDisplayMode.equals("UNFOLDED")) return false;
            }
            case FOLDED_DISPLAY_MODE -> {
                if (!targetDisplayMode.equals("FOLDED")) return false;
            }
            case MULTIPLE_DISPLAY_MODE -> {}
        }

        // 2. Hardware Feature Checks
        PackageManager pm = context.getPackageManager();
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

    /**
     * Collects and builds the {@link CtsvMetadata} proto containing CTS-V package version.
     *
     * @param context The context of the calling component.
     * @return The populated {@link CtsvMetadata} message.
     */
    public static CtsvMetadata getCtsvMetadata(@NonNull Context context) {
        Objects.requireNonNull(context, "context must not be null");
        String versionName = "unknown";
        long versionCode = 0;
        String packageName = context.getPackageName();
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo packageInfo = pm.getPackageInfo(packageName, 0);
            if (packageInfo.versionName != null) {
                versionName = packageInfo.versionName;
            }
            versionCode = packageInfo.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "Could not get package info for " + packageName, e);
        }

        return CtsvMetadata.newBuilder()
                .setVersionName(versionName)
                .setVersionCode(versionCode)
                .build();
    }

    /**
     * Saves a test execution outcome directly into CTS Verifier's persistent SQLite database with
     * execution timing and automation flag.
     *
     * @param context Application context.
     * @param testFqcn Fully qualified class name of the target test.
     * @param status Test execution status.
     * @param message Outcome message or failure detail.
     * @param displayMode Active device display mode ("folded" or "unfolded").
     * @param startTimeMs Execution start timestamp in millis (0 to omit adding a history record).
     * @param endTimeMs Execution end timestamp in millis (0 to omit adding a history record).
     * @param isAutomated Whether the test run was automated.
     */
    public static void setCtsvTestResult(
            @NonNull Context context,
            @NonNull String testFqcn,
            @NonNull TestStatus status,
            String message,
            @NonNull String displayMode,
            long startTimeMs,
            long endTimeMs,
            boolean isAutomated) {
        Objects.requireNonNull(context, "context must not be null");
        Objects.requireNonNull(testFqcn, "testFqcn must not be null");
        Objects.requireNonNull(displayMode, "displayMode must not be null");
        Objects.requireNonNull(status, "status must not be null");
        int testResult;
        switch (status) {
            case TEST_STATUS_PASSED:
            case TEST_STATUS_PASSED_ON_COMPLETION:
            case TEST_STATUS_MARGINAL_PASSED:
            case TEST_STATUS_SKIPPED:
            case TEST_STATUS_SKIPPED_UNSUPPORTED_DEVICE:
            case TEST_STATUS_FAILED_NOT_YET_MANDATED:
                testResult = TestResult.TEST_RESULT_PASSED;
                break;
            case TEST_STATUS_FAILED:
            case TEST_STATUS_NOT_RUN:
            case TEST_STATUS_UNSPECIFIED:
            default:
                testResult = TestResult.TEST_RESULT_FAILED;
                break;
        }

        String ctsvTestId = TestListAdapter.setTestNameSuffix(displayMode, testFqcn);

        // 1. Retrieve existing history collection from SQLite DB to preserve previous runs
        var historyCollection = fetchExistingHistoryFromDb(context, ctsvTestId);
        // Append history record only if valid timestamps are provided.
        if (startTimeMs > 0 && endTimeMs > 0) {
            var record = new TestResultHistory.ExecutionRecord(startTimeMs, endTimeMs, isAutomated);
            historyCollection.addAll(ctsvTestId, new HashSet<>(Set.of(record)));
        }

        Log.i(
                TAG,
                "Test: "
                        + ctsvTestId
                        + " status: "
                        + status.name()
                        + " -> marking as "
                        + (testResult == TestResult.TEST_RESULT_PASSED ? "PASS" : "FAIL")
                        + ". Message: "
                        + message);

        // 2. Direct write to CTS-V SQLite database
        TestResultsProvider.setTestResult(
                context, ctsvTestId, testResult, message, null, historyCollection, null);
    }

    /**
     * Reads existing test result history for a test directly from CTS Verifier's persistent SQLite
     * DB.
     *
     * @param context Application context.
     * @param ctsvTestId Formatted CTS Verifier test ID (with display mode suffix if applicable).
     * @return Existing TestResultHistoryCollection or a new empty collection.
     */
    public static TestResultHistoryCollection fetchExistingHistoryFromDb(
            Context context, String ctsvTestId) {
        TestResultHistoryCollection existingHistory = null;
        ContentResolver resolver = context.getContentResolver();
        try (Cursor cursor =
                resolver.query(
                        TestResultsProvider.getTestNameUri(context, ctsvTestId),
                        new String[] {TestResultsProvider.COLUMN_TEST_RESULT_HISTORY},
                        null,
                        null,
                        null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int colIdx = cursor.getColumnIndex(TestResultsProvider.COLUMN_TEST_RESULT_HISTORY);
                if (colIdx != -1) {
                    byte[] historyBlob = cursor.getBlob(colIdx);
                    if (historyBlob != null) {
                        existingHistory =
                                (TestResultHistoryCollection)
                                        TestListAdapter.deserialize(historyBlob);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not read existing history for " + ctsvTestId, e);
        }
        return existingHistory != null ? existingHistory : new TestResultHistoryCollection();
    }

    /** Returns the target device File for MPC report log storage. */
    public static File getMpcReportLogFile() {
        return new File(
                Environment.getExternalStorageDirectory(),
                RtsConstants.MPC_REPORT_LOG_RELATIVE_PATH);
    }

    /**
     * Extracts JSON stream blocks for the specified requirements from the target MPC report log
     * file.
     *
     * @param mpcFile Target MPC report log file.
     * @param requirements Set of requirements to extract.
     * @return Formatted JSON string containing requirement blocks, or empty string if none found.
     */
    public static String extractMpcReportLogJson(File mpcFile, Set<Requirement> requirements) {
        if (requirements == null
                || requirements.isEmpty()
                || mpcFile == null
                || !mpcFile.exists()) {
            return "";
        }
        JSONObject mpcJson = new JSONObject();
        try {
            String content =
                    new String(Files.readAllBytes(mpcFile.toPath()), StandardCharsets.UTF_8);
            if (content.trim().isEmpty()) {
                return "";
            }
            JSONObject fullJson = new JSONObject(content);
            for (Requirement req : requirements) {
                JSONObject reqBlock = fullJson.optJSONObject(req.id());
                if (reqBlock != null) {
                    mpcJson.put(req.id(), reqBlock);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed reading MPC report log for requirements", e);
        }
        return mpcJson.length() > 0 ? mpcJson.toString() : "";
    }

    /**
     * Merges synced MPC requirement JSON blocks into the target local MPC report log file.
     *
     * @param mpcFile Target MPC report log file.
     * @param syncedMpcJsonStr JSON string containing synced requirement streams from peer DUT.
     */
    public static void mergeMpcReportLogJson(File mpcFile, String syncedMpcJsonStr) {
        if (syncedMpcJsonStr == null || syncedMpcJsonStr.isEmpty() || mpcFile == null) {
            return;
        }
        File dir = mpcFile.getParentFile();
        if (dir != null && !dir.exists()) {
            dir.mkdirs();
        }
        try {
            JSONObject existingJson = new JSONObject();
            if (mpcFile.exists()) {
                String content =
                        new String(Files.readAllBytes(mpcFile.toPath()), StandardCharsets.UTF_8);
                if (!content.trim().isEmpty()) {
                    existingJson = new JSONObject(content);
                }
            }
            JSONObject syncedJson = new JSONObject(syncedMpcJsonStr);
            Iterator<String> keys = syncedJson.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                existingJson.put(key, syncedJson.get(key));
            }
            Files.write(
                    mpcFile.toPath(), existingJson.toString(2).getBytes(StandardCharsets.UTF_8));
            Log.i(
                    TAG,
                    "Successfully merged synced MPC report log entries into "
                            + mpcFile.getAbsolutePath());
        } catch (Exception e) {
            Log.e(TAG, "Failed merging synced MPC report log JSON", e);
        }
    }
}
