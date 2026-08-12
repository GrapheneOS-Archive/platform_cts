/*
 * Copyright (C) 2017 The Android Open Source Project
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

package android.alarmmanager.cts;

import static android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP;
import static android.app.AppOpsManager.MODE_IGNORED;
import static android.app.AppOpsManager.OPSTR_SCHEDULE_EXACT_ALARM;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.alarmmanager.alarmtestapp.cts.TestAlarmReceiver;
import android.alarmmanager.alarmtestapp.cts.TestAlarmScheduler;
import android.alarmmanager.util.AlarmManagerDeviceConfigHelper;
import android.alarmmanager.util.Utils;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.PowerManager;
import android.os.SystemClock;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;
import android.util.LongArray;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.LargeTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.AppOpsUtils;
import com.android.compatibility.common.util.AppStandbyUtils;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.Description;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * Tests that app standby imposes the appropriate restrictions on alarms
 */
@AppModeFull
@LargeTest
@RunWith(AndroidJUnit4.class)
public class AppStandbyTests {
    private static final String TAG = AppStandbyTests.class.getSimpleName();
    static final String TEST_APP_PACKAGE = "android.alarmmanager.alarmtestapp.cts";
    private static final String TEST_APP_RECEIVER = TEST_APP_PACKAGE + ".TestAlarmScheduler";

    private static final long DEFAULT_WAIT = 2_000;
    private static final long POLL_INTERVAL = 200;

    // Tweaked alarm manager constants to facilitate testing
    private static final long MIN_FUTURITY = 0;

    // Not touching ACTIVE and RARE parameters for this test
    private static final int WORKING_INDEX = 0;
    private static final int FREQUENT_INDEX = 1;
    private static final int RARE_INDEX = 2;
    private static final String[] APP_BUCKET_TAGS = {
            "working_set",
            "frequent",
            "rare",
    };

    private static final long APP_STANDBY_WINDOW = 10_000;
    private static final long MIN_WINDOW = 50;
    private static final String[] APP_BUCKET_QUOTA_KEYS = {
            "standby_quota_working",
            "standby_quota_frequent",
            "standby_quota_rare",
    };
    private static final int[] APP_STANDBY_QUOTAS = {
            5,  // Working set
            3,  // Frequent
            1,  // Rare
    };

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public DumpLoggerRule mFailLoggerRule =
            new DumpLoggerRule(TAG) {
                @Override
                protected void failed(Throwable e, Description description) {
                    super.failed(e, description);
                    Log.d(TAG, "onFailure: Recorded alarm history: " + sAlarmHistory);
                }

                @Override
                protected void finished(Description description) {
                    try {
                        // Explicit tearDown() after failed() to allow for logs to capture
                        // the most relevant state. It is important to NOT have this annotated with
                        // @After to avoid errors.
                        onFinish();
                    } catch (Throwable e) {
                        // Not throwing here to avoid overwriting any exception from the test.
                        Log.e(TAG, "Teardown failed with exception: " + e.getMessage(), e);
                    }
                }
            };

    // Save the state before running tests to restore it after we finish testing.
    private static boolean sOrigAppStandbyEnabled;
    // Test app's alarm history to help predict when a subsequent alarm is going to get deferred.
    private static TestAlarmHistory sAlarmHistory;
    private static Context sContext = InstrumentationRegistry.getTargetContext();

    private final ComponentName mAlarmScheduler = new ComponentName(TEST_APP_PACKAGE,
            TEST_APP_RECEIVER);
    private final AtomicLong mLastAlarmId = new AtomicLong(-1);

    private final AlarmManagerDeviceConfigHelper mConfigHelper =
            new AlarmManagerDeviceConfigHelper();

    private final BroadcastReceiver mAlarmStateReceiver =
            new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    final long nowElapsed = SystemClock.elapsedRealtime();
                    sAlarmHistory.addTime(nowElapsed);
                    mLastAlarmId.set(
                            intent.getLongExtra(TestAlarmScheduler.EXTRA_ALARM_ID, -1L));
                    Log.d(TAG, "Listener alarm with id: " + mLastAlarmId
                            + " received, elapsed: " + nowElapsed);

                }
            };

    @BeforeClass
    public static void setUpTests() {
        sAlarmHistory = new TestAlarmHistory();
        sOrigAppStandbyEnabled = AppStandbyUtils.isAppStandbyEnabledAtRuntime();
        if (!sOrigAppStandbyEnabled) {
            AppStandbyUtils.setAppStandbyEnabledAtRuntime(true);

            // Give system sometime to initialize itself.
            SystemClock.sleep(100);
        }
    }

    @Before
    public void setUp() throws Exception {
        assumeTrue("App Standby not enabled on device", AppStandbyUtils.isAppStandbyEnabled());
        // To make sure it doesn't get pinned to working_set on older versions.
        AppOpsUtils.setUidMode(Utils.getPackageUid(TEST_APP_PACKAGE), OPSTR_SCHEDULE_EXACT_ALARM,
                MODE_IGNORED);

        final IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(TestAlarmReceiver.ACTION_REPORT_ALARM_EXPIRED);
        sContext.registerReceiver(mAlarmStateReceiver, intentFilter,
                Context.RECEIVER_EXPORTED_UNAUDITED);

        setBatteryCharging(false);

        disableBatterySaverAndAdaptiveBattery();
        updateAlarmManagerConstants();
    }

    private void schedulePIAlarm(long triggerMillis, long interval) throws InterruptedException {
        final Intent setAlarmIntent = new Intent(TestAlarmScheduler.ACTION_SET_ALARM);
        setAlarmIntent.putExtra(TestAlarmScheduler.EXTRA_ALARM_ID, triggerMillis);
        setAlarmIntent.putExtra(TestAlarmScheduler.EXTRA_TYPE, ELAPSED_REALTIME_WAKEUP);
        setAlarmIntent.putExtra(TestAlarmScheduler.EXTRA_TRIGGER_TIME, triggerMillis);
        setAlarmIntent.putExtra(TestAlarmScheduler.EXTRA_WINDOW_LENGTH, MIN_WINDOW);
        setAlarmIntent.putExtra(TestAlarmScheduler.EXTRA_REPEAT_INTERVAL, interval);

        sendBroadcastAndWait(setAlarmIntent);
    }

    private void scheduleExactAndAwiCallbackAlarm(long triggerMillis, long interval)
            throws InterruptedException {
        final Intent setAlarmIntent =
                new Intent(TestAlarmScheduler.ACTION_SET_EXACT_AND_AWI_CALLBACK_ALARM);
        setAlarmIntent.putExtra(TestAlarmScheduler.EXTRA_ALARM_ID, triggerMillis);
        setAlarmIntent.putExtra(TestAlarmScheduler.EXTRA_TYPE, ELAPSED_REALTIME_WAKEUP);
        setAlarmIntent.putExtra(TestAlarmScheduler.EXTRA_TRIGGER_TIME, triggerMillis);
        setAlarmIntent.putExtra(TestAlarmScheduler.EXTRA_REPEAT_INTERVAL, interval);

        sendBroadcastAndWait(setAlarmIntent);
    }

    private void sendBroadcastAndWait(Intent intent) throws InterruptedException {
        intent.setComponent(mAlarmScheduler);
        intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        final CountDownLatch resultLatch = new CountDownLatch(1);
        sContext.sendOrderedBroadcast(intent, null,
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        resultLatch.countDown();
                    }
                }, null, Activity.RESULT_CANCELED, null, null);
        assertTrue(
                "Request did not complete for action: " + intent.getAction(),
                resultLatch.await(10, TimeUnit.SECONDS));
    }

    private long getInitialAlarmStartTime() {
        long startElapsed = SystemClock.elapsedRealtime();
        // Ensure no alarms in the recent history to have a clean App StandBy window for test.
        final long freshWindowPoint =
                sAlarmHistory.getLastOrDefault(startElapsed) + APP_STANDBY_WINDOW;
        if (freshWindowPoint > startElapsed) {
            SystemClock.sleep(freshWindowPoint - startElapsed);
            return freshWindowPoint;
        }
        return startElapsed;
    }

    public void testSimpleQuotaDeferral(int bucketIndex, boolean isExactAndAwiCallbackAlarm)
            throws Exception {
        // Duration between start timestamp and the first scheduled alarm.
        final int startToFirstDelta = 4_000;

        // Futurity to use for scheduling subsequent alarms in each iteration.
        final long minFuturityHere = 400;

        setTestAppStandbyBucket(APP_BUCKET_TAGS[bucketIndex]);
        final int quota = APP_STANDBY_QUOTAS[bucketIndex];

        long startElapsed = getInitialAlarmStartTime();

        final long desiredOutOfQuotaTrigger = startElapsed + APP_STANDBY_WINDOW;
        final long firstTrigger = startElapsed + startToFirstDelta;
        assertTrue("Quota too large for test",
                firstTrigger + ((quota - 1) * minFuturityHere) < desiredOutOfQuotaTrigger);
        for (int i = 0; i < quota; i++) {
            final long nowElapsed = SystemClock.elapsedRealtime();
            final long trigger;
            if (i == 0) {
                // A little paranoia to make sure we haven't spent startToFirstDelta seconds since
                // startElapsed was initialized.
                assertTrue(firstTrigger >= nowElapsed);
                trigger = firstTrigger;
            } else {
                trigger = nowElapsed + minFuturityHere;
            }
            if (isExactAndAwiCallbackAlarm) {
                scheduleExactAndAwiCallbackAlarm(trigger, 0);
            } else {
                schedulePIAlarm(trigger, 0);
            }
            SystemClock.sleep(trigger - nowElapsed);
            assertTrue("Alarm within quota not firing as expected", waitForAlarm(trigger));
        }

        // Now quota is reached, any subsequent alarm should get deferred.
        if (isExactAndAwiCallbackAlarm) {
            scheduleExactAndAwiCallbackAlarm(desiredOutOfQuotaTrigger, 0);
        } else {
            schedulePIAlarm(desiredOutOfQuotaTrigger, 0);
        }

        long nowElapsed = SystemClock.elapsedRealtime();
        // Ensure we are not too late for a reliable test because of delayed alarms.
        assertTrue("Alarms within quota consumed the full window",
                desiredOutOfQuotaTrigger >= nowElapsed);
        SystemClock.sleep(desiredOutOfQuotaTrigger - nowElapsed);
        assertFalse("Alarm exceeding quota not deferred", waitForAlarm(desiredOutOfQuotaTrigger));
        final long minTrigger = firstTrigger + APP_STANDBY_WINDOW;
        nowElapsed = SystemClock.elapsedRealtime();
        assertTrue(minTrigger >= nowElapsed);
        SystemClock.sleep(minTrigger - nowElapsed);
        assertTrue(
                "Alarm exceeding quota not delivered after expected delay",
                waitForAlarm(desiredOutOfQuotaTrigger));
    }

    @Test
    public void testActiveQuota() throws Exception {
        setTestAppStandbyBucket("active");
        long nextTrigger = SystemClock.elapsedRealtime() + MIN_FUTURITY;
        for (int i = 0; i < 3; i++) {
            schedulePIAlarm(nextTrigger, 0);
            SystemClock.sleep(MIN_FUTURITY);
            assertTrue(
                    "Alarm not received as expected when app is in active",
                    waitForAlarm(nextTrigger));
            nextTrigger += MIN_FUTURITY;
        }
    }

    @Test
    public void testWorkingQuota() throws Exception {
        testSimpleQuotaDeferral(WORKING_INDEX, false);
    }

    @Test
    public void testFrequentQuota() throws Exception {
        testSimpleQuotaDeferral(FREQUENT_INDEX, false);
    }

    @Test
    public void testRareQuota() throws Exception {
        testSimpleQuotaDeferral(RARE_INDEX, false);
    }

    @Test
    public void testNeverQuota() throws Exception {
        setTestAppStandbyBucket("never");
        final long expectedTrigger = SystemClock.elapsedRealtime() + MIN_FUTURITY;
        schedulePIAlarm(expectedTrigger, 0);
        SystemClock.sleep(10_000);
        assertFalse("Alarm received when app was in never bucket", waitForAlarm(expectedTrigger));
    }

    @Test
    public void testPowerWhitelistedAlarmNotBlocked() throws Exception {
        setTestAppStandbyBucket(APP_BUCKET_TAGS[RARE_INDEX]);
        setPowerAllowlisted(true);
        final long triggerTime = SystemClock.elapsedRealtime() + MIN_FUTURITY;
        schedulePIAlarm(triggerTime, 0);
        SystemClock.sleep(MIN_FUTURITY);
        assertTrue(
                "Alarm did not go off for whitelisted app in rare bucket",
                waitForAlarm(triggerTime));
        setPowerAllowlisted(false);
    }

    /**
     * Similar to tearDown() but deliberately not annotated with {@link org.junit.After}. This is
     * instead explicitly called by {@link #mFailLoggerRule} in
     * {@code TestWatcher.finished(Description)} to allow for most useful logs when tests fail.
     * The name has been chosen to emphasize this distinction.
     */
    public void onFinish() throws Exception {
        if (!AppStandbyUtils.isAppStandbyEnabled()) {
            return;
        }
        setPowerAllowlisted(false);
        setBatteryCharging(true);
        mConfigHelper.restoreAll();
        cancelAlarms();
        sContext.unregisterReceiver(mAlarmStateReceiver);
    }

    private void cancelAlarms() throws InterruptedException {
        final Intent cancelAlarmsIntent = new Intent(TestAlarmScheduler.ACTION_CANCEL_ALL_ALARMS);
        sendBroadcastAndWait(cancelAlarmsIntent);
    }

    @AfterClass
    public static void tearDownTests() {
        if (!sOrigAppStandbyEnabled) {
            AppStandbyUtils.setAppStandbyEnabledAtRuntime(sOrigAppStandbyEnabled);
        }
    }

    private void disableBatterySaverAndAdaptiveBattery() {
        final PowerManager powerManager = sContext.getSystemService(PowerManager.class);

        // This prevents the system from automatically re-enabling Battery Saver when it
        // re-evaluates its power policy.
        executeAndLog("settings put global low_power 0");

        SystemUtil.runWithShellPermissionIdentity(
                () -> {
                    powerManager.setPowerSaveModeEnabled(false);
                    // Disables adaptive power saving, which can enable force-app-standby.
                    powerManager.setAdaptivePowerSaveEnabled(false);
                },
                Manifest.permission.DEVICE_POWER);

        assumeTrue(
                "Timed out waiting for Force all apps standby to be disabled, Alarms will be "
                        + "deferred based on battery saver",
                waitUntil(
                        () ->
                                !powerManager.getPowerSaveState(
                                                PowerManager.ServiceType.FORCE_ALL_APPS_STANDBY)
                                        .batterySaverEnabled,
                        TimeUnit.SECONDS.toMillis(5)));
    }

    private void updateAlarmManagerConstants() {
        mConfigHelper.with("min_futurity", MIN_FUTURITY)
                .with("app_standby_window", APP_STANDBY_WINDOW)
                .with("min_window", MIN_WINDOW);
        for (int i = 0; i < APP_STANDBY_QUOTAS.length; i++) {
            mConfigHelper.with(APP_BUCKET_QUOTA_KEYS[i], APP_STANDBY_QUOTAS[i]);
        }
        mConfigHelper.commitAndAwaitPropagation();
    }

    private void setPowerAllowlisted(boolean whitelist) {
        final StringBuffer cmd = new StringBuffer("cmd deviceidle whitelist ");
        cmd.append(whitelist ? "+" : "-");
        cmd.append(TEST_APP_PACKAGE);
        executeAndLog(cmd.toString());
    }

    static void setTestAppStandbyBucket(String bucket) {
        executeAndLog("am set-standby-bucket " + TEST_APP_PACKAGE + " " + bucket);
    }

    private void setBatteryCharging(final boolean charging) {
        final BatteryManager bm = sContext.getSystemService(BatteryManager.class);
        if (charging) {
            executeAndLog("dumpsys battery reset");
        } else {
            executeAndLog("dumpsys battery unplug");
            executeAndLog("dumpsys battery set status " +
                    BatteryManager.BATTERY_STATUS_DISCHARGING);
            assertTrue("Battery could not be unplugged", waitUntil(() -> !bm.isCharging(), 5_000));
        }
    }

    private static String executeAndLog(String cmd) {
        final String output = SystemUtil.runShellCommand(cmd).trim();
        Log.d(TAG, "command: [" + cmd + "], output: [" + output + "]");
        return output;
    }

    private boolean waitForAlarm(long alarmId) {
        final boolean success = waitUntil(() -> (mLastAlarmId.get() == alarmId), DEFAULT_WAIT);
        mLastAlarmId.set(-1);
        return success;
    }

    private boolean waitUntil(BooleanSupplier condition, long timeout) {
        final long deadLine = SystemClock.uptimeMillis() + timeout;
        while (!condition.getAsBoolean() && SystemClock.uptimeMillis() < deadLine) {
            SystemClock.sleep(POLL_INTERVAL);
        }
        return condition.getAsBoolean();
    }

    private static final class TestAlarmHistory {
        private LongArray mHistory = new LongArray();

        private synchronized void addTime(long timestamp) {
            mHistory.add(timestamp);
        }

        /**
         * Gets the last alarm time recorded.
         * Returns the default value provided when there is no recorded value.
         */
        private synchronized long getLastOrDefault(long defaultValue) {
            if (mHistory.size() == 0) {
                return defaultValue;
            }
            return mHistory.get(mHistory.size() - 1);
        }

        @Override
        public String toString() {
            return "TestAlarmHistory{mHistory=" + Arrays.toString(mHistory.toArray()) + '}';
        }
    }
}
