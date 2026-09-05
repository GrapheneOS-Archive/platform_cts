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

package android.memorylimiter.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.ActivityManager;
import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.CddTest;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/** CTS test validating the output of the 'am memory-limiter status' command. */
@RunWith(AndroidJUnit4.class)
public class MemoryLimitValidatorTest {
    private static final String TAG = "MemoryLimitValidatorTest";
    private static final boolean DEBUG = false;

    private static final long MB = 1024L * 1024L;
    private static final long GB = 1024L * MB;
    private static final long TB = 1024L * GB;

    private static final NavigableMap<Long, Map<String, Map<String, Long>>> sSystemLimits =
            new TreeMap<>();

    static {
        // Keep sorted by <minimumRequiredMemTotal>
        // See https://source.android.com/docs/core/perf/memory-limiter

        sSystemLimits.put(
                3200L * MB,
                createLimitStanza(
                        2048L * MB, 1024L * MB,
                        1024L * MB, 1024L * MB));

        sSystemLimits.put(
                4800L * MB,
                createLimitStanza(
                        4096L * MB, 2048L * MB,
                        2048L * MB, 2048L * MB));

        sSystemLimits.put(
                6800L * MB,
                createLimitStanza(
                        5120L * MB, 3072L * MB,
                        3072L * MB, 3072L * MB));

        sSystemLimits.put(
                9216L * MB,
                createLimitStanza(
                        8192L * MB, 4096L * MB,
                        4096L * MB, 4096L * MB));

        sSystemLimits.put(
                14336L * MB,
                createLimitStanza(
                        10240L * MB, 5120L * MB,
                        5120L * MB, 5120L * MB));
    }

    private static Map<String, Map<String, Long>> createLimitStanza(
            long visibleMemBytes,
            long visibleSwapBytes,
            long notVisibleMemBytes,
            long notVisibleSwapBytes) {
        Map<String, Map<String, Long>> secondary = new LinkedHashMap<>();
        Map<String, Long> visible = new LinkedHashMap<>();
        visible.put("mem", visibleMemBytes);
        visible.put("swap", visibleSwapBytes);
        secondary.put("visible", visible);
        Map<String, Long> notVisible = new LinkedHashMap<>();
        notVisible.put("mem", notVisibleMemBytes);
        notVisible.put("swap", notVisibleSwapBytes);
        secondary.put("not-visible", notVisible);
        return secondary;
    }

    private static String runShellCommand(String cmd) throws IOException {
        ParcelFileDescriptor pfd =
                InstrumentationRegistry.getInstrumentation()
                        .getUiAutomation()
                        .executeShellCommand(cmd);
        try (InputStream is = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Parses a memory limit string with an optional unit suffix (such as KB, MB, GB, TB) into
     * bytes. Special values like "max" or "ign" are mapped to appropriate constants.
     */
    private static long parseLimitBytes(String val) {
        if (val == null || val.isEmpty()) {
            throw new IllegalArgumentException("Cannot parse empty limit string");
        }
        String upper = val.trim().toUpperCase(Locale.getDefault());
        if (upper.equals("MAX") || upper.equals("DISABLED")) {
            return -1L; // LIMIT_IS_DISABLED
        }
        if (upper.equals("IGN") || upper.equals("IGNORED")) {
            return -2L; // LIMIT_IS_IGNORED
        }
        long multiplier = 1L;
        String numberPart = val;
        if (upper.endsWith("TB")) {
            multiplier = TB;
            numberPart = val.substring(0, val.length() - 2);
        } else if (upper.endsWith("GB")) {
            multiplier = GB;
            numberPart = val.substring(0, val.length() - 2);
        } else if (upper.endsWith("MB")) {
            multiplier = MB;
            numberPart = val.substring(0, val.length() - 2);
        } else if (upper.endsWith("KB")) {
            multiplier = 1024L;
            numberPart = val.substring(0, val.length() - 2);
        } else if (upper.endsWith("G")) {
            multiplier = GB;
            numberPart = val.substring(0, val.length() - 1);
        } else if (upper.endsWith("M")) {
            multiplier = MB;
            numberPart = val.substring(0, val.length() - 1);
        } else if (upper.endsWith("K")) {
            multiplier = 1024L;
            numberPart = val.substring(0, val.length() - 1);
        } else if (upper.endsWith("B")) {
            numberPart = val.substring(0, val.length() - 1);
        }
        return Long.parseLong(numberPart) * multiplier;
    }

    private long getTotalRamCapacity() {
        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        ActivityManager am = context.getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo memInfo = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(memInfo);
        long totalRamCapacity = memInfo.totalMem;
        if (DEBUG) {
            Log.d(TAG, "Device total RAM capacity: " + totalRamCapacity + " bytes");
        }

        return totalRamCapacity;
    }

    // 1. CDD App Memory Limits
    @CddTest(requirement = "8.6/C-0-1")
    // 2. Platform API Entrypoint (Optional / SDK surface tracking)
    @ApiTest(apis = {"android.app.ActivityManager#getMemoryInfo"})
    @Test
    public void testMemoryLimiterStatus() throws Exception {
        if (DEBUG) {
            Log.d(TAG, "sSystemLimits: " + sSystemLimits);
            for (Map.Entry<Long, Map<String, Map<String, Long>>> entry : sSystemLimits.entrySet()) {
                Log.d(TAG, "  MemTotal " + entry.getKey() + " -> " + entry.getValue());
            }
        }

        // Exempt devices with less RAM than we have configured limits for.
        long totalRamCapacity = getTotalRamCapacity();
        Map.Entry<Long, Map<String, Map<String, Long>>> firstEntry = sSystemLimits.firstEntry();
        assumeTrue(firstEntry.getKey() <= totalRamCapacity);

        // Exempt devices with more RAM than we have configured limits for.
        Map.Entry<Long, Map<String, Map<String, Long>>> lastEntry = sSystemLimits.lastEntry();
        assumeTrue(lastEntry.getKey() >= totalRamCapacity);

        String cmd = "am memory-limiter status";
        String output = runShellCommand(cmd);
        if (DEBUG) {
            Log.d(TAG, "Output of command '" + cmd + "':\n" + output);
        }

        assertNotNull("Output of '" + cmd + "' should not be null", output);

        String[] lines = output.split("\\r?\\n");

        // Verify a status line containing 'enabled', 'limits=true', and 'killing=true'.
        boolean foundStatusLine = false;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] tokens = trimmed.split("\\s+");
            boolean hasEnabled = false;
            String limitsValue = null;
            String killingValue = null;

            for (String token : tokens) {
                if (token.equals("enabled")) {
                    hasEnabled = true;
                } else if (token.contains("=")) {
                    String[] kv = token.split("=", 2);
                    if (kv.length == 2) {
                        if (kv[0].equals("limits")) {
                            limitsValue = kv[1];
                        } else if (kv[0].equals("killing")) {
                            killingValue = kv[1];
                        }
                    }
                }
            }

            if (hasEnabled || limitsValue != null || killingValue != null) {
                foundStatusLine = true;
                assertTrue("Expected status line to contain 'enabled': " + line, hasEnabled);
                assertNotNull("Expected status line to contain 'limits=': " + line, limitsValue);
                assertEquals(
                        "Expected 'limits' to be 'true' in line: " + line, "true", limitsValue);
                assertNotNull("Expected status line to contain 'killing=': " + line, killingValue);
                assertEquals(
                        "Expected 'killing' to be 'true' in line: " + line, "true", killingValue);
                break;
            }
        }
        assertTrue(
                "Output of '"
                        + cmd
                        + "' must contain a status line with 'enabled', 'limits=true', and"
                        + " 'killing=true', got:\n"
                        + output,
                foundStatusLine);

        // Map from process state string (such as 'visible') to secondary map of limit string (such
        // as 'mem')
        // to mem limit in bytes (Long).
        Map<String, Map<String, Long>> processStatesMap = new LinkedHashMap<>();

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] tokens = trimmed.split("\\s+");
            // Lines describing process state memory limits start with a word followed by a colon
            if (tokens.length > 1 && tokens[0].endsWith(":")) {
                String stateKey = tokens[0].substring(0, tokens[0].length() - 1);
                Map<String, Long> limitsMap = new LinkedHashMap<>();

                for (int i = 1; i < tokens.length; i++) {
                    String[] kv = tokens[i].split("=");
                    if (kv.length == 2) {
                        String limitKey = kv[0];
                        long limitBytes = parseLimitBytes(kv[1]);
                        limitsMap.put(limitKey, limitBytes);
                    }
                }
                processStatesMap.put(stateKey, limitsMap);
            }
        }

        if (DEBUG) {
            // Print all the values in the maps to the log
            Log.d(TAG, "Parsed Process States and Memory Limits:");
            for (Map.Entry<String, Map<String, Long>> entry : processStatesMap.entrySet()) {
                String stateKey = entry.getKey();
                Map<String, Long> limitsMap = entry.getValue();
                Log.d(TAG, "Process State: [" + stateKey + "] -> " + limitsMap);
                for (Map.Entry<String, Long> limitEntry : limitsMap.entrySet()) {
                    Log.d(
                            TAG,
                            "  " + limitEntry.getKey() + " = " + limitEntry.getValue() + " bytes");
                }
            }
        }

        // If the test does not find a 'visible' process state config it should fail.
        assertTrue(
                "Must find a 'visible' process state config, found process states: "
                        + processStatesMap.keySet()
                        + "\nFull output:\n"
                        + output,
                processStatesMap.containsKey("visible"));

        Long matchedThresholdKey = sSystemLimits.floorKey(totalRamCapacity);
        assertNotNull(
                "Could not find any threshold in sSystemLimits <= total RAM capacity ("
                        + totalRamCapacity
                        + " bytes)",
                matchedThresholdKey);
        if (DEBUG) {
            Log.d(TAG, "Matched sSystemLimits threshold key: " + matchedThresholdKey + " bytes");
        }

        Map<String, Map<String, Long>> expectedStateLimitsMap =
                sSystemLimits.get(matchedThresholdKey);

        for (String state : new String[] {"visible", "not-visible"}) {
            Map<String, Long> expectedStateLimits = expectedStateLimitsMap.get(state);
            Map<String, Long> actualStateLimits = processStatesMap.get(state);
            assertNotNull(
                    "Missing '" + state + "' state in am memory-limiter status output:\n" + output,
                    actualStateLimits);
            assertEquals(
                    "Mismatch for '" + state + "' state 'mem' value",
                    expectedStateLimits.get("mem"),
                    actualStateLimits.get("mem"));
            assertEquals(
                    "Mismatch for '" + state + "' state 'swap' value",
                    expectedStateLimits.get("swap"),
                    actualStateLimits.get("swap"));
        }
    }
}
