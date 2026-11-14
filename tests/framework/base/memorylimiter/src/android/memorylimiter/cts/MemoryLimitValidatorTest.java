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
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.MemoryBudgetInfo;
import android.content.pm.PackageManager;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.SystemClock;
import android.platform.test.annotations.Presubmit;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.PropertyUtil;
import com.android.compatibility.common.util.SystemUtil;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

/** CTS test validating the output of the 'am memory-limiter status' command. */
@Presubmit
@RunWith(AndroidJUnit4.class)
public class MemoryLimitValidatorTest {
    private static final String TAG = "MemoryLimitValidatorTest";
    private static final boolean DEBUG = false;

    private static final long MB = 1024L * 1024L;
    private static final long GB = 1024L * MB;
    private static final long TB = 1024L * GB;

    // Dedicated system UIDs with manifest package memory budgets (<application><memory-budget>).
    private static final int BLUETOOTH_UID = 1002;
    private static final int NFC_UID = 1027;
    private static final int NETWORK_STACK_UID = 1073;
    private static final int[] BUDGETED_SYSTEM_UIDS = {BLUETOOTH_UID, NFC_UID, NETWORK_STACK_UID};

    // Known system UIDs whose parent /sys/fs/cgroup/system/uid_<uid> directories are created at
    // boot.
    private static final int[] KNOWN_SYSTEM_UIDS = {
        Process.SYSTEM_UID, Process.PHONE_UID, BLUETOOTH_UID, NFC_UID, NETWORK_STACK_UID
    };

    private static final String CMD_IGNORE_NONE = "am memory-limiter ignore none";
    private static final String CMD_STATUS_VERSION = "am memory-limiter status version";
    private static final long PARENT_UID_LIMIT_READY_TIMEOUT_MS = 10_000L;
    private static final long PARENT_UID_LIMIT_POLL_INTERVAL_MS = 50L;

    // Non-none ignore targets ("all" or numeric UID) observed before clearing ignore state.
    private static final Set<String> sPreviouslyIgnoredTargets = new LinkedHashSet<>();

    // Expected cgroup v2 filenames for memory controller attributes in task_profiles.json.
    private static final Map<String, String> EXPECTED_MEMORY_CGROUP_V2_FILES =
            new LinkedHashMap<>();

    private static final NavigableMap<Long, Map<String, Map<String, Long>>> sSystemLimits =
            new TreeMap<>();

    static {
        EXPECTED_MEMORY_CGROUP_V2_FILES.put("MemLimit", "memory.max");
        EXPECTED_MEMORY_CGROUP_V2_FILES.put("MemSoftLimit", "memory.low");
        EXPECTED_MEMORY_CGROUP_V2_FILES.put("MemHigh", "memory.high");
        EXPECTED_MEMORY_CGROUP_V2_FILES.put("SwapMax", "memory.swap.max");
        EXPECTED_MEMORY_CGROUP_V2_FILES.put("MemCurrent", "memory.current");
        EXPECTED_MEMORY_CGROUP_V2_FILES.put("MemEvents", "memory.events");
        EXPECTED_MEMORY_CGROUP_V2_FILES.put("MemEventsLocal", "memory.events.local");
        EXPECTED_MEMORY_CGROUP_V2_FILES.put("MemStats", "memory.stat");
        EXPECTED_MEMORY_CGROUP_V2_FILES.put("MemSwappiness", "memory.swappiness");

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
            String memKey = actualStateLimits.containsKey("memMax") ? "memMax" : "mem";
            String swapKey = actualStateLimits.containsKey("swapMax") ? "swapMax" : "swap";
            assertEquals(
                    "Mismatch for '" + state + "' state '" + memKey + "' value",
                    expectedStateLimits.get("mem"),
                    actualStateLimits.get(memKey));
            assertEquals(
                    "Mismatch for '" + state + "' state '" + swapKey + "' value",
                    expectedStateLimits.get("swap"),
                    actualStateLimits.get(swapKey));
        }

        // Verify that /vendor/etc/task_profiles.json maps memory attributes to cgroup v2 filenames
        // and that system_server can write to the parent uid_<uid> cgroup in /sys/fs/cgroup/
        // (catching 0644 root:root EACCES permission defects). Skip only on pre-Android-17
        // vendor kernels where memcg v2 is not enabled.
        assertVendorTaskProfilesCgroupV2FilenamesSelfTest();
        if (!isPre17VendorWithoutMemcgV2()) {
            assertVendorTaskProfilesCgroupV2Filenames();
            unignoreMemoryLimiter();
            int myUid = Process.myUid();
            assertParentUidCgroupWritable(myUid, "memory.max", "test app UID");
            assertParentUidCgroupWritable(myUid, "memory.high", "test app UID");
            reapplyDroppedAppUidLimitIfNeeded(myUid);
            assertParentUidLimitNotMax("MemHigh", myUid, "test app UID");
        }
    }

    /**
     * Verifies that parent {@code uid_<uid>} cgroup limits in {@code /sys/fs/cgroup/} are writable
     * by {@code system_server} (UID 1000), that {@code /vendor/etc/task_profiles.json} maps memory
     * attributes to cgroup v2 filenames, and that parent UID limits are not left at {@code "max"}
     * when {@code MemoryLimiter} is enabled, covering:
     *
     * <ul>
     *   <li>Vendor {@code /vendor/etc/task_profiles.json} memory controller attribute definitions
     *       (verifying that {@code MemLimit}, {@code MemSoftLimit}, {@code MemHigh}, etc. resolve
     *       to cgroup v2 filenames via {@code FileV2} or {@code File}).
     *   <li>The active test application's parent {@code /sys/fs/cgroup/apps/uid_<uid>} directory
     *       (both write permissions via {@code stat} on {@code memory.max} and {@code memory.high}
     *       and non-{@code "max"} {@code memory.high} when system limits are enabled).
     *   <li>All present system UID cgroup directories under {@code /sys/fs/cgroup/system/uid_<uid>}
     *       (verifying via {@code stat} that {@code memory.high} and {@code memory.max} are
     *       writable by {@code system_server} UID/GID 1000).
     *   <li>Dedicated system UIDs ({@code 1002} Bluetooth, {@code 1027} NFC, {@code 1073}
     *       NetworkStack) whose code-bearing packages all declare eligible manifest package memory
     *       budgets (verifying non-{@code "max"} parent {@code uid_<uid>/memory.high}).
     * </ul>
     */
    @CddTest(requirement = "8.6/C-0-1")
    @Test
    public void testParentUidCgroupLimits() throws Exception {
        assertVendorTaskProfilesCgroupV2FilenamesSelfTest();
        String versionRaw = runShellCommand(CMD_STATUS_VERSION).trim();
        assumeTrue("MemoryLimiter is disabled on device", !"0".equals(versionRaw));
        assumeTrue(
                "memcg v2 is not enabled on pre-Android-17 vendor",
                !isPre17VendorWithoutMemcgV2());

        assertVendorTaskProfilesCgroupV2Filenames();
        unignoreMemoryLimiter();

        long totalRamCapacity = getTotalRamCapacity();
        if (isSystemLimitsEnabled()) {
            int myUid = Process.myUid();
            assertParentUidCgroupWritable(myUid, "memory.max", "test app UID");
            assertParentUidCgroupWritable(myUid, "memory.high", "test app UID");
            reapplyDroppedAppUidLimitIfNeeded(myUid);
            assertParentUidLimitNotMax("MemHigh", myUid, "test app UID");
            verifySystemUidCgroupsWritableBySystemServer();
        }

        Context context = InstrumentationRegistry.getInstrumentation().getContext();
        PackageManager pm = context.getPackageManager();
        for (int uid : BUDGETED_SYSTEM_UIDS) {
            if (!allCodePackagesHaveEligibleManifestBudget(pm, uid, totalRamCapacity)) {
                continue;
            }
            if (!isUidInEnforcedState(uid)) {
                continue;
            }
            String memCurrentRaw =
                    runShellCommand("am memory-limiter read-cgroup-file MemCurrent " + uid).trim();
            if (memCurrentRaw.isEmpty() || memCurrentRaw.startsWith("Error:")) {
                continue;
            }
            long memCurrentBytes = Long.parseLong(memCurrentRaw);
            if (memCurrentBytes <= 0) {
                continue;
            }
            assertParentUidCgroupWritable(uid, "memory.high", "budgeted system UID");
            if (wasUidPreviouslyIgnored(uid) && "max".equals(readUidCgroupAttr("MemHigh", uid))) {
                continue;
            }
            assertParentUidLimitNotMax("MemHigh", uid, "budgeted system UID");
        }
    }

    private static boolean isMemcgV2Enabled() throws IOException {
        String controllers = runShellCommand("cat /sys/fs/cgroup/cgroup.controllers").trim();
        if (!controllers.isEmpty()) {
            for (String token : controllers.split("\\s+")) {
                if ("memory".equals(token)) {
                    return true;
                }
            }
            return false;
        }
        String procCgroups = runShellCommand("cat /proc/cgroups");
        for (String line : procCgroups.split("\\r?\\n")) {
            String[] fields = line.trim().split("\\s+");
            if (fields.length >= 4
                    && "memory".equals(fields[0])
                    && "0".equals(fields[1])
                    && "1".equals(fields[3])) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPre17VendorWithoutMemcgV2() throws IOException {
        int vsrApiLevel = PropertyUtil.getVsrApiLevel();
        return !isMemcgV2Enabled()
                && vsrApiLevel < 202604
                && vsrApiLevel != PropertyUtil.API_LEVEL_CURRENT;
    }

    private static void unignoreMemoryLimiter() throws IOException {
        String status = runShellCommand("am memory-limiter status");
        String ignoredTarget = parseIgnoredTarget(status);
        if (ignoredTarget == null || "none".equals(ignoredTarget)) {
            return;
        }
        sPreviouslyIgnoredTargets.add(ignoredTarget);
        runShellCommand(CMD_IGNORE_NONE);
        long deadlineUptimeMs = SystemClock.uptimeMillis() + 2000L;
        while (SystemClock.uptimeMillis() < deadlineUptimeMs) {
            status = runShellCommand("am memory-limiter status");
            if ("none".equals(parseIgnoredTarget(status))) {
                return;
            }
            SystemClock.sleep(20L);
        }
        fail(
                "Timed out waiting for '"
                        + CMD_IGNORE_NONE
                        + "' to clear ignored state, last status:\n"
                        + status);
    }

    private static String parseIgnoredTarget(String statusOutput) {
        for (String line : statusOutput.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("enabled")) {
                continue;
            }
            for (String token : trimmed.split("\\s+")) {
                if (token.startsWith("ignored=")) {
                    return token.substring("ignored=".length());
                }
            }
        }
        return null;
    }

    private static boolean wasUidPreviouslyIgnored(int uid) {
        return sPreviouslyIgnoredTargets.contains("all")
                || sPreviouslyIgnoredTargets.contains(Integer.toString(uid));
    }

    private static long parseNotVisibleMinLimitMb(String statusOutput) {
        long minBytes = Long.MAX_VALUE;
        for (String line : statusOutput.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("not-visible:")) {
                continue;
            }
            String[] tokens = trimmed.split("\\s+");
            for (int i = 1; i < tokens.length; i++) {
                String[] kv = tokens[i].split("=", 2);
                if (kv.length == 2) {
                    long bytes = parseLimitBytes(kv[1]);
                    if (bytes > 0 && bytes < minBytes) {
                        minBytes = bytes;
                    }
                }
            }
        }
        return (minBytes == Long.MAX_VALUE) ? 512L : (minBytes / MB);
    }

    private static void reapplyDroppedAppUidLimitIfNeeded(int myUid) throws IOException {
        if (!wasUidPreviouslyIgnored(myUid) || !"max".equals(readUidCgroupAttr("MemHigh", myUid))) {
            return;
        }
        // Clearing an ignored state leaves LimiterEnabled's cached mLimit intact, so toggle a
        // valid manual override within the not-visible ceiling to force a fresh MESSAGE_CONFIG.
        long tempLimitMb =
                Math.max(
                        128L,
                        parseNotVisibleMinLimitMb(runShellCommand("am memory-limiter status"))
                                / 2L);
        try {
            runShellCommand("am memory-limiter manual -u " + myUid + " " + tempLimitMb + "MB");
        } finally {
            runShellCommand("am memory-limiter manual -u " + myUid + " none");
        }
    }

    private static void assertVendorTaskProfilesCgroupV2FilenamesSelfTest() throws Exception {
        // Verify that trailing commas in objects and arrays (accepted by libprocessgroup's
        // jsoncpp parser on devices such as Gambit TV) are accepted even when the device under
        // test has no trailing commas in /vendor/etc/task_profiles.json.
        assertVendorTaskProfilesCgroupV2Filenames(
                "{\n"
                        + "  \"Profiles\": [\n"
                        + "    {\n"
                        + "      \"Name\": \"HighEnergySaving\",\n"
                        + "    },\n"
                        + "  ],\n"
                        + "  \"Attributes\": [\n"
                        + "    {\n"
                        + "      \"Name\": \"MemLimit\",\n"
                        + "      \"Controller\": \"memory\",\n"
                        + "      \"File\": \"memory.limit_in_bytes\",\n"
                        + "      \"FileV2\": \"memory.max\",\n"
                        + "    },\n"
                        + "  ],\n"
                        + "}");
        boolean rejectedMissingFile = false;
        try {
            assertVendorTaskProfilesCgroupV2Filenames(
                    "{\"Attributes\":[{\"Name\":\"MemLimit\",\"Controller\":\"memory\","
                            + "\"FileV2\":\"memory.max\"}]}");
        } catch (AssertionError expected) {
            rejectedMissingFile = true;
        }
        assertTrue(
                "Expected FileV2 without non-empty File to fail validation", rejectedMissingFile);
    }

    private static void assertVendorTaskProfilesCgroupV2Filenames() throws Exception {
        String vendorJson = runShellCommand("cat /vendor/etc/task_profiles.json").trim();
        if (vendorJson.isEmpty()) {
            return;
        }
        assertVendorTaskProfilesCgroupV2Filenames(vendorJson);
    }

    private static void assertVendorTaskProfilesCgroupV2Filenames(String vendorJson)
            throws Exception {
        JSONObject root = new JSONObject(stripTrailingCommasFromJson(vendorJson));
        JSONArray attributes = root.optJSONArray("Attributes");
        if (attributes == null) {
            return;
        }
        for (int i = 0; i < attributes.length(); i++) {
            JSONObject attr = attributes.optJSONObject(i);
            if (attr == null) {
                continue;
            }
            String controller = attr.optString("Controller", "").trim();
            if (!"memory".equals(controller)) {
                continue;
            }
            String name = attr.optString("Name", "").trim();
            String expectedV2File = EXPECTED_MEMORY_CGROUP_V2_FILES.get(name);
            if (expectedV2File == null) {
                continue;
            }
            String file = attr.optString("File", "").trim();
            String fileV2 = attr.optString("FileV2", "").trim();
            if (!fileV2.isEmpty() && file.isEmpty()) {
                fail(
                        "WHAT IS WRONG: /vendor/etc/task_profiles.json defines memory attribute '"
                                + name
                                + "' with FileV2='"
                                + fileV2
                                + "' and an empty or missing 'File' property. WHY IT MUST BE"
                                + " FIXED: TaskProfiles::Load in libprocessgroup rejects any"
                                + " attribute that specifies FileV2 without a non-empty File"
                                + " property, aborting loading /vendor/etc/task_profiles.json."
                                + " HOW TO FIX IT: Keep the non-empty 'File' property alongside"
                                + " \"FileV2\": \""
                                + expectedV2File
                                + "\" on the '"
                                + name
                                + "' attribute in /vendor/etc/task_profiles.json.");
            }
            String effectiveV2File = !fileV2.isEmpty() ? fileV2 : file;
            if (!expectedV2File.equals(effectiveV2File)) {
                fail(
                        "WHAT IS WRONG: /vendor/etc/task_profiles.json overrides memory attribute"
                                + " '"
                                + name
                                + "' with File='"
                                + file
                                + "' and FileV2='"
                                + fileV2
                                + "', which resolves to '"
                                + effectiveV2File
                                + "' instead of the cgroup v2 filename '"
                                + expectedV2File
                                + "'. WHY IT MUST BE FIXED: In libprocessgroup"
                                + " (TaskProfiles::Load), /vendor/etc/task_profiles.json"
                                + " calls ProfileAttribute::Reset() and overwrites the"
                                + " platform /etc/task_profiles.json definition. Omitting"
                                + " \"FileV2\": \""
                                + expectedV2File
                                + "\" causes libprocessgroup to resolve the cgroup v1"
                                + " filename '"
                                + effectiveV2File
                                + "' on a cgroup v2 hierarchy, failing with ENOENT and"
                                + " breaking "
                                + name
                                + ". HOW TO FIX IT: Keep \"File\" non-empty and add"
                                + " \"FileV2\": \""
                                + expectedV2File
                                + "\" to the '"
                                + name
                                + "' attribute in /vendor/etc/task_profiles.json.");
            }
        }
    }

    /**
     * Strips trailing commas before {@code }} and {@code ]} outside string literals and comments so
     * {@link JSONObject} accepts {@code task_profiles.json} files that are valid under {@code
     * libprocessgroup}'s {@code jsoncpp} parser.
     */
    private static String stripTrailingCommasFromJson(String json) {
        int len = json.length();
        StringBuilder sb = new StringBuilder(len);
        int i = 0;
        while (i < len) {
            char c = json.charAt(i);
            if (c == '"' || c == '\'') {
                char quote = c;
                sb.append(c);
                i++;
                while (i < len) {
                    char sc = json.charAt(i);
                    sb.append(sc);
                    i++;
                    if (sc == '\\' && i < len) {
                        sb.append(json.charAt(i));
                        i++;
                    } else if (sc == quote) {
                        break;
                    }
                }
            } else if (c == '/' && i + 1 < len && json.charAt(i + 1) == '/') {
                while (i < len && json.charAt(i) != '\n' && json.charAt(i) != '\r') {
                    sb.append(json.charAt(i));
                    i++;
                }
            } else if (c == '#') {
                while (i < len && json.charAt(i) != '\n' && json.charAt(i) != '\r') {
                    sb.append(json.charAt(i));
                    i++;
                }
            } else if (c == '/' && i + 1 < len && json.charAt(i + 1) == '*') {
                sb.append("/*");
                i += 2;
                while (i < len) {
                    if (json.charAt(i) == '*' && i + 1 < len && json.charAt(i + 1) == '/') {
                        sb.append("*/");
                        i += 2;
                        break;
                    }
                    sb.append(json.charAt(i));
                    i++;
                }
            } else if (c == ',') {
                if (!isTrailingCommaInJson(json, i + 1)) {
                    sb.append(c);
                }
                i++;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    private static boolean isTrailingCommaInJson(String json, int index) {
        int len = json.length();
        int i = index;
        while (i < len) {
            char c = json.charAt(i);
            if (c <= ' ') {
                i++;
            } else if (c == '/' && i + 1 < len && json.charAt(i + 1) == '/') {
                i += 2;
                while (i < len && json.charAt(i) != '\n' && json.charAt(i) != '\r') {
                    i++;
                }
            } else if (c == '#') {
                i++;
                while (i < len && json.charAt(i) != '\n' && json.charAt(i) != '\r') {
                    i++;
                }
            } else if (c == '/' && i + 1 < len && json.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < len && !(json.charAt(i) == '*' && json.charAt(i + 1) == '/')) {
                    i++;
                }
                i = (i + 1 < len) ? (i + 2) : len;
            } else {
                return c == '}' || c == ']';
            }
        }
        return false;
    }

    private static void verifySystemUidCgroupsWritableBySystemServer() throws IOException {
        Set<Integer> systemUids = new LinkedHashSet<>();
        for (int uid : KNOWN_SYSTEM_UIDS) {
            systemUids.add(uid);
        }
        String lsOutput = runShellCommand("ls -1 /sys/fs/cgroup/system").trim();
        for (String line : lsOutput.split("\\r?\\n")) {
            String entry = line.trim();
            if (entry.startsWith("uid_")) {
                try {
                    systemUids.add(Integer.parseInt(entry.substring("uid_".length())));
                } catch (NumberFormatException ignored) {
                    // Ignore non-numeric entries.
                }
            }
        }

        List<String> candidatePaths = new ArrayList<>(systemUids.size() * 2);
        for (int uid : systemUids) {
            candidatePaths.add("/sys/fs/cgroup/system/uid_" + uid + "/memory.high");
            candidatePaths.add("/sys/fs/cgroup/system/uid_" + uid + "/memory.max");
        }
        Map<String, CgroupFileStat> statsByPath = statCgroupFiles(candidatePaths);

        int checkedCount = 0;
        for (int uid : systemUids) {
            String highPath = "/sys/fs/cgroup/system/uid_" + uid + "/memory.high";
            CgroupFileStat highStat = statsByPath.get(highPath);
            if (highStat == null) {
                highStat = statCgroupFile("/sys/fs/cgroup/uid_" + uid + "/memory.high");
            }
            if (highStat != null) {
                checkedCount++;
                if (!highStat.isWritableBySystemServer()) {
                    fail(
                            buildParentUidCgroupDiagnosticMessage(
                                    "Parent system UID cgroup file is not writable by"
                                            + " system_server (UID 1000)",
                                    uid,
                                    "memory.high",
                                    readUidCgroupAttrOrUnknown("MemHigh", uid, highStat),
                                    highStat));
                }
            }
            String maxPath = "/sys/fs/cgroup/system/uid_" + uid + "/memory.max";
            CgroupFileStat maxStat = statsByPath.get(maxPath);
            if (maxStat == null) {
                maxStat = statCgroupFile("/sys/fs/cgroup/uid_" + uid + "/memory.max");
            }
            if (maxStat != null && !maxStat.isWritableBySystemServer()) {
                fail(
                        buildParentUidCgroupDiagnosticMessage(
                                "Parent system UID cgroup file is not writable by"
                                        + " system_server (UID 1000)",
                                uid,
                                "memory.max",
                                readUidCgroupAttrOrUnknown("MemLimit", uid, maxStat),
                                maxStat));
            }
        }
        assertTrue(
                "Expected at least one system UID parent cgroup (/sys/fs/cgroup/system/uid_<uid>)"
                        + " with memory.high to exist when MemoryLimiter system limits are enabled",
                checkedCount > 0);
    }

    private static boolean isSystemLimitsEnabled() throws IOException {
        String output = runShellCommand("am memory-limiter status");
        for (String line : output.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            boolean hasEnabled = false;
            boolean limitsTrue = false;
            for (String token : trimmed.split("\\s+")) {
                if ("enabled".equals(token)) {
                    hasEnabled = true;
                } else if ("limits=true".equals(token)) {
                    limitsTrue = true;
                }
            }
            if (hasEnabled && limitsTrue) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns {@code true} only when {@code uid} has at least one code-bearing package installed
     * and every code-bearing package in {@code uid} declares an eligible {@code
     * <application><memory-budget>}. Shared UIDs that also contain unbudgeted code-bearing packages
     * leave the parent UID {@code memory.high} at {@code "max"} by design.
     */
    private static boolean allCodePackagesHaveEligibleManifestBudget(
            PackageManager pm, int uid, long totalRamCapacity) {
        return SystemUtil.runWithShellPermissionIdentity(
                () -> {
                    String[] packages = pm.getPackagesForUid(uid);
                    if (packages == null || packages.length == 0) {
                        return false;
                    }
                    boolean foundCodePackage = false;
                    for (String pkg : packages) {
                        try {
                            ApplicationInfo appInfo =
                                    pm.getApplicationInfo(
                                            pkg,
                                            PackageManager.ApplicationInfoFlags.of(
                                                    PackageManager.MATCH_KNOWN_PACKAGES));
                            if ((appInfo.flags & ApplicationInfo.FLAG_HAS_CODE) == 0) {
                                continue;
                            }
                            foundCodePackage = true;
                            ApplicationInfo targetAppInfo = new ApplicationInfo(appInfo);
                            targetAppInfo.uid = uid;
                            List<MemoryBudgetInfo> budgets = pm.getMemoryBudgets(targetAppInfo);
                            boolean hasEligibleBudget = false;
                            for (MemoryBudgetInfo budget : budgets) {
                                if (budget.getState() != MemoryBudgetInfo.STATE_FOREGROUND) {
                                    continue;
                                }
                                if (budget.getFeature() != MemoryBudgetInfo.FEATURE_UNSPECIFIED) {
                                    continue;
                                }
                                long maxDeviceRamMb = getMaxDeviceRamMbIfPresent(budget);
                                if (maxDeviceRamMb == 0
                                        || maxDeviceRamMb * MB >= totalRamCapacity) {
                                    hasEligibleBudget = true;
                                    break;
                                }
                            }
                            if (!hasEligibleBudget) {
                                return false;
                            }
                        } catch (PackageManager.NameNotFoundException e) {
                            return false;
                        }
                    }
                    return foundCodePackage;
                },
                Manifest.permission.INTERACT_ACROSS_USERS,
                Manifest.permission.QUERY_ALL_PACKAGES);
    }

    private static long getMaxDeviceRamMbIfPresent(MemoryBudgetInfo budget) {
        try {
            Object val = MemoryBudgetInfo.class.getMethod("getMaxDeviceRamMb").invoke(budget);
            if (val instanceof Number) {
                return ((Number) val).longValue();
            }
        } catch (ReflectiveOperationException ignored) {
            // MemoryBudgetInfo#getMaxDeviceRamMb was added in 27Q1; 26Q4 builds
            // have no RAM tier cap.
        }
        return 0L;
    }

    private static boolean isUidInEnforcedState(int uid) throws IOException {
        String stateOutput = runShellCommand("am get-uid-state " + uid).trim();
        if (stateOutput.isEmpty()
                || stateOutput.contains("NONEXISTENT")
                || stateOutput.contains("UNKNOWN")
                || stateOutput.contains("(HOME)")
                || stateOutput.contains("(LAST_ACTIVITY)")
                || stateOutput.contains("CACHED_")) {
            return false;
        }
        return true;
    }

    private static String readUidCgroupAttr(String attr, int uid) throws IOException {
        String output =
                runShellCommand("am memory-limiter read-cgroup-file " + attr + " " + uid).trim();
        if (output.isEmpty() || output.startsWith("Error:")) {
            String cgroupFileName = "MemLimit".equals(attr) ? "memory.max" : "memory.high";
            fail(
                    buildParentUidCgroupDiagnosticMessage(
                            "Failed reading parent uid_" + uid + " cgroup attribute " + attr,
                            uid,
                            cgroupFileName,
                            output,
                            findUidCgroupFileStat(uid, cgroupFileName)));
        }
        return output;
    }

    private static String readUidCgroupAttrOrUnknown(
            String attr, int uid, CgroupFileStat knownStat) {
        try {
            String output =
                    runShellCommand("am memory-limiter read-cgroup-file " + attr + " " + uid)
                            .trim();
            if (output.isEmpty() || output.startsWith("Error:")) {
                CgroupFileStat stat =
                        (knownStat != null)
                                ? knownStat
                                : findUidCgroupFileStat(
                                        uid,
                                        "MemLimit".equals(attr) ? "memory.max" : "memory.high");
                if (stat != null) {
                    String direct = runShellCommand("cat " + stat.mPath).trim();
                    if (!direct.isEmpty()) {
                        return direct;
                    }
                }
                return "unknown";
            }
            return output;
        } catch (IOException e) {
            return "unknown";
        }
    }

    private static void assertParentUidCgroupWritable(
            int uid, String cgroupFileName, String description) throws IOException {
        CgroupFileStat stat = findUidCgroupFileStat(uid, cgroupFileName);
        if (stat == null) {
            fail(
                    buildParentUidCgroupDiagnosticMessage(
                            "Expected parent uid_"
                                    + uid
                                    + " cgroup file "
                                    + cgroupFileName
                                    + " to exist for "
                                    + description,
                            uid,
                            cgroupFileName,
                            "missing",
                            null));
        }
        if (!stat.isWritableBySystemServer()) {
            String attr = "memory.max".equals(cgroupFileName) ? "MemLimit" : "MemHigh";
            fail(
                    buildParentUidCgroupDiagnosticMessage(
                            "Parent uid_"
                                    + uid
                                    + " cgroup file "
                                    + cgroupFileName
                                    + " for "
                                    + description
                                    + " is not writable by system_server (UID 1000)",
                            uid,
                            cgroupFileName,
                            readUidCgroupAttrOrUnknown(attr, uid, stat),
                            stat));
        }
    }

    private static void assertParentUidLimitNotMax(String attr, int uid, String description)
            throws IOException {
        // MemoryLimiter receives UID state updates asynchronously via UidObserverController and
        // applies parent uid_<uid> cgroup limits on BackgroundThread, so poll while a newly
        // spawned or newly active UID cgroup still holds the kernel default "max".
        long deadlineUptimeMs = SystemClock.uptimeMillis() + PARENT_UID_LIMIT_READY_TIMEOUT_MS;
        String raw = readUidCgroupAttr(attr, uid);
        while ("max".equals(raw) && SystemClock.uptimeMillis() < deadlineUptimeMs) {
            if (uid != Process.myUid() && !isUidInEnforcedState(uid)) {
                return;
            }
            SystemClock.sleep(PARENT_UID_LIMIT_POLL_INTERVAL_MS);
            raw = readUidCgroupAttr(attr, uid);
        }
        if ("max".equals(raw) && uid != Process.myUid() && !isUidInEnforcedState(uid)) {
            return;
        }
        String cgroupFileName = "MemLimit".equals(attr) ? "memory.max" : "memory.high";
        if ("max".equals(raw)) {
            fail(
                    buildParentUidCgroupDiagnosticMessage(
                            "Parent uid_"
                                    + uid
                                    + " cgroup attribute "
                                    + attr
                                    + " ("
                                    + cgroupFileName
                                    + ") is 'max' for "
                                    + description,
                            uid,
                            cgroupFileName,
                            raw,
                            findUidCgroupFileStat(uid, cgroupFileName)));
        }
        long bytes = Long.parseLong(raw);
        if (bytes <= 0) {
            fail(
                    buildParentUidCgroupDiagnosticMessage(
                            "Expected positive byte limit for parent uid_"
                                    + uid
                                    + " cgroup attribute "
                                    + attr
                                    + " ("
                                    + cgroupFileName
                                    + ") for "
                                    + description,
                            uid,
                            cgroupFileName,
                            raw,
                            findUidCgroupFileStat(uid, cgroupFileName)));
        }
    }

    private static CgroupFileStat findUidCgroupFileStat(int uid, String fileName)
            throws IOException {
        String[] prefixes = {
            "/sys/fs/cgroup/apps/uid_", "/sys/fs/cgroup/system/uid_", "/sys/fs/cgroup/uid_"
        };
        for (String prefix : prefixes) {
            CgroupFileStat stat = statCgroupFile(prefix + uid + "/" + fileName);
            if (stat != null) {
                return stat;
            }
        }
        return null;
    }

    private static Map<String, CgroupFileStat> statCgroupFiles(List<String> paths)
            throws IOException {
        Map<String, CgroupFileStat> result = new HashMap<>();
        final int batchSize = 48;
        for (int start = 0; start < paths.size(); start += batchSize) {
            int end = Math.min(start + batchSize, paths.size());
            StringBuilder cmd = new StringBuilder("stat -c %a:%u:%g:%U:%G:%n");
            for (int i = start; i < end; i++) {
                cmd.append(' ').append(paths.get(i));
            }
            String out = runShellCommand(cmd.toString());
            for (String line : out.split("\\r?\\n")) {
                CgroupFileStat stat = parseStatLineWithPath(line);
                if (stat != null) {
                    result.put(stat.mPath, stat);
                }
            }
        }
        return result;
    }

    private static CgroupFileStat statCgroupFile(String path) throws IOException {
        String out = runShellCommand("stat -c %a:%u:%g:%U:%G:%n " + path);
        for (String line : out.split("\\r?\\n")) {
            CgroupFileStat stat = parseStatLineWithPath(line);
            if (stat != null) {
                return stat;
            }
        }
        return null;
    }

    private static CgroupFileStat parseStatLineWithPath(String rawLine) {
        String cleaned = rawLine.replace("\"", "").replace("'", "").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        String[] tokens = cleaned.split(":", 6);
        if (tokens.length < 6) {
            return null;
        }
        try {
            String modeStr = tokens[0].trim();
            int modeOctal = Integer.parseInt(modeStr, 8);
            int ownerUid = Integer.parseInt(tokens[1].trim());
            int ownerGid = Integer.parseInt(tokens[2].trim());
            String ownerName = tokens[3].trim() + ":" + tokens[4].trim();
            String path = tokens[5].trim();
            if (!path.startsWith("/")) {
                return null;
            }
            return new CgroupFileStat(path, modeOctal, modeStr, ownerUid, ownerGid, ownerName);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String readMemoryControllerCgroupsJsonDiagnostic() {
        try {
            String json = runShellCommand("cat /system/etc/cgroups.json").trim();
            if (json.isEmpty()) {
                return "/system/etc/cgroups.json could not be read";
            }
            try {
                JSONObject root = new JSONObject(stripTrailingCommasFromJson(json));
                JSONObject cgroups2 = root.optJSONObject("Cgroups2");
                JSONArray controllers =
                        (cgroups2 != null) ? cgroups2.optJSONArray("Controllers") : null;
                if (controllers != null) {
                    for (int i = 0; i < controllers.length(); i++) {
                        JSONObject entry = controllers.optJSONObject(i);
                        if (entry != null
                                && "memory".equals(entry.optString("Controller", "").trim())
                                && !entry.optBoolean("NeedsActivation", true)) {
                            return "/system/etc/cgroups.json has \"NeedsActivation\": false on the"
                                    + " \"memory\" controller";
                        }
                    }
                }
            } catch (JSONException e) {
                return "/system/etc/cgroups.json parse failed: " + e.getMessage();
            }
            return "/system/etc/cgroups.json present";
        } catch (IOException e) {
            return "/system/etc/cgroups.json read failed: " + e.getMessage();
        }
    }

    private static String buildParentUidCgroupDiagnosticMessage(
            String whatFailed,
            int uid,
            String cgroupFileName,
            String observedValue,
            CgroupFileStat stat) {
        String statSummary =
                (stat != null)
                        ? stat.describe()
                        : "path=/sys/fs/cgroup/{apps,system}/uid_"
                                + uid
                                + "/"
                                + cgroupFileName
                                + " (stat unavailable)";
        String cgroupsJsonDiag = readMemoryControllerCgroupsJsonDiagnostic();
        return "WHAT IS WRONG: "
                + whatFailed
                + " for UID "
                + uid
                + " ("
                + statSummary
                + ", observed value='"
                + observedValue
                + "', expected writable by system_server UID/GID 1000 such as mode 0664 or"
                + " 0775 system:system, cgroups.json status: "
                + cgroupsJsonDiag
                + "). "
                + "WHY IT MUST BE FIXED: MemoryLimiter in system_server (UID 1000) writes"
                + " parent /sys/fs/cgroup/{apps,system}/uid_<uid>/memory.{high,max,swap.max}"
                + " to enforce system-wide UID memory limits, manifest"
                + " <application><memory-budget> caps on system processes (such as Bluetooth"
                + " and NFC) and multi-process apps,"
                + " MemoryBudgetManager.setPackageBudgetBytes(), and orphan page-cache limits"
                + " on exited child PIDs. When parent uid_<uid>/memory.* files are not"
                + " writable by UID 1000 (EACCES), all UID-level limits and system-process"
                + " memory budgets silently remain 'max' (unenforced) even though depth-3"
                + " memcg is enabled. "
                + "HOW TO FIX IT: In /system/etc/cgroups.json under Cgroups2.Controllers,"
                + " set \"NeedsActivation\": true on the \"memory\" controller so early-init"
                + " CgroupSetup() activates +memory in"
                + " /sys/fs/cgroup/{.,apps,system}/cgroup.subtree_control before uid_<uid>"
                + " directories are created and libprocessgroup MkdirAndChown() grants"
                + " system:system write permissions on uid_<uid>/memory.* (or chown"
                + " system:system and chmod 0664 parent uid_<uid>/memory.* if +memory is"
                + " enabled later in boot). See"
                + " https://source.android.com/docs/core/perf/memory-limiter and"
                + " https://source.android.com/docs/core/perf/system-memory-budgets";
    }

    private static final class CgroupFileStat {
        final String mPath;
        final int mModeOctal;
        final String mModeStr;
        final int mOwnerUid;
        final int mOwnerGid;
        final String mOwnerName;

        CgroupFileStat(
                String path,
                int modeOctal,
                String modeStr,
                int ownerUid,
                int ownerGid,
                String ownerName) {
            mPath = path;
            mModeOctal = modeOctal;
            mModeStr = modeStr;
            mOwnerUid = ownerUid;
            mOwnerGid = ownerGid;
            mOwnerName = ownerName;
        }

        boolean isWritableBySystemServer() {
            if (mOwnerUid == Process.SYSTEM_UID) {
                return (mModeOctal & 0200) != 0;
            }
            if (mOwnerGid == Process.SYSTEM_UID) {
                return (mModeOctal & 0020) != 0;
            }
            return (mModeOctal & 0002) != 0;
        }

        String describe() {
            return String.format(
                    Locale.US,
                    "path=%s mode=0%s owner=%s (%d:%d) writableBySystemServer=%b",
                    mPath,
                    mModeStr,
                    mOwnerName,
                    mOwnerUid,
                    mOwnerGid,
                    isWritableBySystemServer());
        }
    }
}
