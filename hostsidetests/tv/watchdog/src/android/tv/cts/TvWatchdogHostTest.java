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

package android.tv.cts;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.fail;

import android.cts.statsdatom.lib.ConfigUtils;
import android.cts.statsdatom.lib.DeviceUtils;
import android.cts.statsdatom.lib.ReportUtils;

import com.android.internal.os.StatsdConfigProto.StatsdConfig;
import com.android.os.AtomsProto.Atom;
import com.android.os.AtomsProto.CarWatchdogIoOveruseStatsReported;
import com.android.os.AtomsProto.CarWatchdogKillStatsReported;
import com.android.os.StatsLog.EventMetricData;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.CommandResult;
import com.android.tradefed.util.RunUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RunWith(DeviceJUnit4ClassRunner.class)
public class TvWatchdogHostTest extends BaseHostJUnit4Test {
    protected static final String WATCHDOG_TEST_PKG = "android.tv.cts.app.watchdog";
    private static final String ACTIVITY_CLASS = WATCHDOG_TEST_PKG + ".TvWatchdogTestActivity";

    private static final String START_CUSTOM_PERF_COLLECTION_CMD =
            "dumpsys android.automotive.watchdog.ICarWatchdog/default --start_perf --max_duration"
                    + " 600 --interval 1";
    private static final String STOP_CUSTOM_PERF_COLLECTION_CMD =
            "dumpsys android.automotive.watchdog.ICarWatchdog/default --stop_perf";
    private static final String RESET_RESOURCE_OVERUSE_CMD =
            "dumpsys android.automotive.watchdog.ICarWatchdog/default"
                    + " --reset_resource_overuse_stats "
                    + WATCHDOG_TEST_PKG;
    private static final String RESOURCE_OVERUSE_KILL_CMD =
            "cmd tv_watchdog watchdog-inject-ux-state no-interaction";
    private static final String RESOURCE_OVERUSE_RESET_UX_CMD =
            "cmd tv_watchdog watchdog-inject-ux-state user-notification";
    private static final String GET_IO_OVERUSE_FOREGROUND_BYTES_CMD =
            "cmd tv_watchdog watchdog-io-get-3p-foreground-bytes";
    private static final String SET_IO_OVERUSE_FOREGROUND_BYTES_CMD =
            "cmd tv_watchdog watchdog-io-set-3p-foreground-bytes %d";

    private static final String KEY_PACKAGES_DISABLED_ON_RESOURCE_OVERUSE =
            "android.tv.KEY_PACKAGES_DISABLED_ON_RESOURCE_OVERUSE";

    private static final long TWO_HUNDRED_MEGABYTES = 1024 * 1024 * 200L;
    private static final int RECURRING_OVERUSE_COUNT = 3;

    private static final Pattern DUMP_PATTERN = Pattern.compile("TvWatchdogTestActivity:\\s(.+)");
    private static final Pattern FOREGROUND_BYTES_PATTERN =
            Pattern.compile("foregroundModeBytes = (\\d+)");

    private int mCurrentUser;
    private long mOriginalForegroundBytes;
    private boolean mHasService;

    private void reinstallTestApp() throws Exception {
        executeCommand("pm uninstall --user %d %s", mCurrentUser, WATCHDOG_TEST_PKG);
        java.io.File apk =
                getTestInformation().getDependencyFile("CtsTvWatchdogDeviceApp.apk", true);
        getDevice().installPackage(apk, true);
    }

    @Before
    public void setUp() throws Exception {
        mHasService = !executeCommand("service check tv_watchdog").contains("not found");
        org.junit.Assume.assumeTrue(
                "Skipping test: tv_watchdog service is not running", mHasService);

        mCurrentUser = getDevice().getCurrentUser();
        reinstallTestApp();
        ConfigUtils.removeConfig(getDevice());
        ReportUtils.clearReports(getDevice());

        executeCommand("input keyevent KEYCODE_WAKEUP");
        executeCommand(RESOURCE_OVERUSE_RESET_UX_CMD); // FORCE the state to awake

        mOriginalForegroundBytes =
                parseForegroundBytesFromMessage(
                        executeAndCheckCommand(GET_IO_OVERUSE_FOREGROUND_BYTES_CMD));
        executeAndCheckCommand(SET_IO_OVERUSE_FOREGROUND_BYTES_CMD, TWO_HUNDRED_MEGABYTES);
        executeCommand("logcat -c");
        executeCommand(START_CUSTOM_PERF_COLLECTION_CMD);
        executeAndCheckCommand(RESET_RESOURCE_OVERUSE_CMD);
    }

    @After
    public void tearDown() throws Exception {
        if (!mHasService) return;

        executeCommand("input keyevent KEYCODE_WAKEUP");
        executeCommand(RESOURCE_OVERUSE_RESET_UX_CMD); // RESET the state back to awake
        ConfigUtils.removeConfig(getDevice());
        ReportUtils.clearReports(getDevice());
        executeAndCheckCommand(RESET_RESOURCE_OVERUSE_CMD);
        executeCommand(STOP_CUSTOM_PERF_COLLECTION_CMD);
        executeAndCheckCommand(SET_IO_OVERUSE_FOREGROUND_BYTES_CMD, mOriginalForegroundBytes);
    }

    @Test
    public void testVerifyPackagesDisabledOnResourceOveruseSettingsString() throws Exception {
        assertWithMessage("%s settings default value", KEY_PACKAGES_DISABLED_ON_RESOURCE_OVERUSE)
                .that(readPackagesDisabledOnResourceOveruseSettings())
                .doesNotContain(WATCHDOG_TEST_PKG);

        String output =
                executeAndCheckCommand(
                        "cmd tv_watchdog watchdog-resource-overuse-kill %s --user %d",
                        WATCHDOG_TEST_PKG, mCurrentUser);
        assertWithMessage("Kill command should succeed")
                .that(output)
                .contains("Successfully killed package");

        // Wait for settings to update
        long killDeadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < killDeadline) {
            if (readPackagesDisabledOnResourceOveruseSettings().contains(WATCHDOG_TEST_PKG)) {
                break;
            }
            RunUtil.getDefault().sleep(1000);
        }

        assertWithMessage(
                        "%s settings value after killing test package due to resource overuse",
                        KEY_PACKAGES_DISABLED_ON_RESOURCE_OVERUSE)
                .that(readPackagesDisabledOnResourceOveruseSettings())
                .contains(WATCHDOG_TEST_PKG);

        // UNINSTALL the package.
        // This removes the "disabled by SYSTEM" flag from PackageManager and fires
        // ACTION_PACKAGE_REMOVED, which TvWatchdogService handles to clear the setting.
        executeCommand("pm uninstall --user %d %s", mCurrentUser, WATCHDOG_TEST_PKG);

        // Wait for settings to clear (Verifies the service cleans up uninstalled apps)
        long deadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < deadline) {
            if (!readPackagesDisabledOnResourceOveruseSettings().contains(WATCHDOG_TEST_PKG)) {
                break;
            }
            RunUtil.getDefault().sleep(1000);
        }

        assertWithMessage(
                        "%s settings value after package removal",
                        KEY_PACKAGES_DISABLED_ON_RESOURCE_OVERUSE)
                .that(readPackagesDisabledOnResourceOveruseSettings())
                .doesNotContain(WATCHDOG_TEST_PKG);
    }

    @Test
    public void testIoOveruseKill() throws Exception {
        uploadStatsdConfig(WATCHDOG_TEST_PKG);

        for (int i = 0; i < RECURRING_OVERUSE_COUNT; ++i) {
            overuseDiskIo(WATCHDOG_TEST_PKG, mCurrentUser);
            verifyAtomIoOveruseStatsReported(WATCHDOG_TEST_PKG, mCurrentUser);
            ReportUtils.clearReports(getDevice());
        }

        // TV doesn't have display power policy, so we inject the UX_STATE_NO_INTERACTION state
        // directly to simulate the screen turning off, which logs the kill atom.
        executeAndCheckCommand(RESOURCE_OVERUSE_KILL_CMD);

        verifyTestAppsKilled(WATCHDOG_TEST_PKG);
        verifyAtomKillStatsReported(WATCHDOG_TEST_PKG, mCurrentUser);
    }

    private void uploadStatsdConfig(String packageName) throws Exception {
        StatsdConfig.Builder config = ConfigUtils.createConfigBuilder("AID_SYSTEM");
        ConfigUtils.addEventMetricForUidAtom(
                config,
                Atom.CAR_WATCHDOG_IO_OVERUSE_STATS_REPORTED_FIELD_NUMBER,
                false,
                packageName);
        ConfigUtils.addEventMetricForUidAtom(
                config, Atom.CAR_WATCHDOG_KILL_STATS_REPORTED_FIELD_NUMBER, false, packageName);
        ConfigUtils.uploadConfig(getDevice(), config);
    }

    private void verifyAtomIoOveruseStatsReported(String packageName, int userId) throws Exception {
        List<EventMetricData> data = null;
        long deadline = System.currentTimeMillis() + 10000; // 10 second timeout for metric to sync
        while (System.currentTimeMillis() < deadline) {
            data = ReportUtils.getEventMetricDataList(getDevice());
            if (data != null && !data.isEmpty()) {
                break;
            }
            RunUtil.getDefault().sleep(1000);
        }
        assertWithMessage("Reported I/O overuse event metrics data").that(data).isNotEmpty();
        int appUid = DeviceUtils.getAppUidForUser(getDevice(), packageName, userId);
        boolean found = false;
        for (EventMetricData event : data) {
            CarWatchdogIoOveruseStatsReported atom =
                    event.getAtom().getCarWatchdogIoOveruseStatsReported();
            if (event.getAtom().hasCarWatchdogIoOveruseStatsReported() && atom.getUid() == appUid) {
                found = true;
                break;
            }
        }
        assertWithMessage("UID in atom").that(found).isTrue();
    }

    private void verifyAtomKillStatsReported(String packageName, int userId) throws Exception {
        List<EventMetricData> data = ReportUtils.getEventMetricDataList(getDevice());
        assertWithMessage("Reported kill event metrics data").that(data).isNotEmpty();
        int appUid = DeviceUtils.getAppUidForUser(getDevice(), packageName, userId);
        boolean found = false;
        for (EventMetricData event : data) {
            CarWatchdogKillStatsReported atom = event.getAtom().getCarWatchdogKillStatsReported();
            if (event.getAtom().hasCarWatchdogKillStatsReported() && atom.getUid() == appUid) {
                found = true;
                break;
            }
        }
        assertWithMessage("UID in kill stats").that(found).isTrue();
    }

    private void overuseDiskIo(String packageName, int userId) throws Exception {
        executeCommand("pm clear --user %d %s", userId, packageName);
        executeCommand(
                "am start --user %d -W -a android.intent.action.MAIN -n %s/%s",
                userId, packageName, ACTIVITY_CLASS);

        long remainingBytes =
                TWO_HUNDRED_MEGABYTES + (10 * 1024 * 1024); // 210MB to guarantee breach
        executeCommand(
                "am start --user %d -W -a android.intent.action.MAIN -n %s/%s --el bytes_to_kill"
                        + " %d",
                userId, packageName, ACTIVITY_CLASS, remainingBytes);

        long deadline = System.currentTimeMillis() + 60000;
        boolean finished = false;
        while (System.currentTimeMillis() < deadline) {
            String dump = fetchActivityDumpsys(packageName);
            if (dump.startsWith("INFO") && dump.contains("--Notification--")) {
                finished = true;
                break;
            }
            RunUtil.getDefault().sleep(2000);
        }
        assertWithMessage("Application " + packageName + " finished writing")
                .that(finished)
                .isTrue();
    }

    private void verifyTestAppsKilled(String packageName) throws Exception {
        long deadline = System.currentTimeMillis() + 30000;
        boolean isKilled = false;
        while (System.currentTimeMillis() < deadline) {
            String result = executeCommand("dumpsys activity %s/%s", packageName, ACTIVITY_CLASS);
            if (!result.contains("ACTIVITY ")) {
                isKilled = true;
                break;
            }
            RunUtil.getDefault().sleep(1000);
        }
        assertWithMessage("Application killed").that(isKilled).isTrue();
    }

    private String fetchActivityDumpsys(String packageName) throws Exception {
        String dump = executeCommand("dumpsys activity %s/%s", packageName, ACTIVITY_CLASS);
        Matcher m = DUMP_PATTERN.matcher(dump);
        if (!m.find()) return "";
        String message = Objects.requireNonNull(m.group(1)).trim();
        if (message.startsWith("ERROR")) throw new Exception(message);
        return message;
    }

    private long parseForegroundBytesFromMessage(String message) {
        Matcher m = FOREGROUND_BYTES_PATTERN.matcher(message);
        if (m.find()) return Long.parseLong(m.group(1));
        return TWO_HUNDRED_MEGABYTES; // Fallback
    }

    @com.google.errorprone.annotations.FormatMethod
    private String executeAndCheckCommand(String command, Object... args) throws Exception {
        String fullCommand = String.format(command, args);
        CommandResult result =
                getDevice().executeShellV2Command(fullCommand, 60000, TimeUnit.MILLISECONDS, 0);
        if (result.getExitCode() != 0) {
            fail(
                    String.format(
                            "Command '%s' failed with exit code %d. Stderr: %s",
                            fullCommand, result.getExitCode(), result.getStderr()));
        }
        return result.getStdout() == null ? "" : result.getStdout();
    }

    private String executeCommand(String command, Object... args) throws Exception {
        String fullCommand = String.format(command, args);
        return getDevice().executeShellCommand(fullCommand);
    }

    private String readPackagesDisabledOnResourceOveruseSettings() throws Exception {
        String value =
                executeCommand(
                                "settings get --user %d secure %s",
                                mCurrentUser, KEY_PACKAGES_DISABLED_ON_RESOURCE_OVERUSE)
                        .trim();
        return value.equals("null") ? "" : value;
    }
}
