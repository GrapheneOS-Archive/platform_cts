/*
 * Copyright (C) 2009 The Android Open Source Project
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

package android.os.cts;

import static android.os.Flags.batterySaverSupportedCheckApi;

import static com.android.compatibility.common.util.TestUtils.waitUntil;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.app.Instrumentation;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;
import android.os.PowerManager.WakeLock;
import android.os.RemoteException;
import android.os.SystemClock;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings.Global;
import android.view.Display;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;

import com.android.compatibility.common.util.BatteryUtils;
import com.android.compatibility.common.util.CallbackAsserter;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;

@AppModeFull(reason = "Instant Apps don't have the WRITE_SECURE_SETTINGS permission "
        + "required in tearDown for Global#putInt")
@RunWith(AndroidJUnit4.class)
public class PowerManagerTest {
    private static final String TAG = "PowerManagerTest";
    public static final long THREE_SECONDS = 3000;
    public static final int ONE_SECOND = 1000;
    public static final int SHORT_TIME = 300;
    public static final int EXTRA_SHORT_TIME = 30;
    private static final int BROADCAST_TIMEOUT_SECONDS = 70;
    private static final Duration LONG_DISCHARGE_DURATION = Duration.ofMillis(2000);
    private static final Duration SHORT_DISCHARGE_DURATION = Duration.ofMillis(1000);
    private static final int GO_TO_SLEEP_FLAG_NO_DOZE = 1;

    private int mInitialPowerSaverMode;
    private int mInitialDynamicPowerSavingsEnabled;
    private int mInitialThreshold;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    /**
     * test points:
     * 1 Get a wake lock at the level of the flags parameter
     * 2 Force the device to go to sleep
     * 3 User activity happened
     */
    @Test
    public void testPowerManager() throws InterruptedException {
        PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);

        WakeLock wl = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, TAG);
        wl.acquire(THREE_SECONDS);
        assertTrue(wl.isHeld());
        Thread.sleep(THREE_SECONDS + SHORT_TIME);
        assertFalse(wl.isHeld());

        try {
            pm.reboot("Testing");
            fail("reboot should throw SecurityException");
        } catch (SecurityException e) {
            // expected
        }
    }

    @Before
    public void setUp() {
        // store the current value so we can restore it
        ContentResolver resolver = getContext().getContentResolver();
        mInitialPowerSaverMode = Global.getInt(resolver, Global.AUTOMATIC_POWER_SAVE_MODE, 0);
        mInitialDynamicPowerSavingsEnabled =
                Global.getInt(resolver, Global.DYNAMIC_POWER_SAVINGS_ENABLED, 0);
        mInitialThreshold =
                Global.getInt(resolver, Global.DYNAMIC_POWER_SAVINGS_DISABLE_THRESHOLD, 0);

    }

    @After
    public void tearDown() {
        BatteryUtils.runDumpsysBatteryReset();
        SystemUtil.runWithShellPermissionIdentity(() -> {
            ContentResolver resolver = getContext().getContentResolver();

            // Verify we can change it to dynamic.
            Global.putInt(resolver, Global.AUTOMATIC_POWER_SAVE_MODE, mInitialPowerSaverMode);
            Global.putInt(resolver,
                    Global.DYNAMIC_POWER_SAVINGS_ENABLED, mInitialDynamicPowerSavingsEnabled);
            Global.putInt(resolver,
                    Global.DYNAMIC_POWER_SAVINGS_DISABLE_THRESHOLD, mInitialThreshold);
        });
    }

    @Test
    public void testPowerManager_getPowerSaveMode() {
        PowerManager manager = BatteryUtils.getPowerManager();
        if (batterySaverSupportedCheckApi() && !manager.isBatterySaverSupported()) {
            return;
        }

        SystemUtil.runWithShellPermissionIdentity(() -> {
            ContentResolver resolver = getContext().getContentResolver();

            // Verify we can change it to percentage.
            Global.putInt(resolver, Global.AUTOMATIC_POWER_SAVE_MODE, 0);
            assertEquals(
                    PowerManager.POWER_SAVE_MODE_TRIGGER_PERCENTAGE,
                    manager.getPowerSaveModeTrigger());

            // Verify we can change it to dynamic.
            Global.putInt(resolver, Global.AUTOMATIC_POWER_SAVE_MODE, 1);
            assertEquals(
                    PowerManager.POWER_SAVE_MODE_TRIGGER_DYNAMIC,
                    manager.getPowerSaveModeTrigger());
        });
    }

    @Test
    public void testPowerManager_setDynamicPowerSavings() {
        PowerManager manager = BatteryUtils.getPowerManager();
        if (batterySaverSupportedCheckApi() && !manager.isBatterySaverSupported()) {
            return;
        }

        SystemUtil.runWithShellPermissionIdentity(() -> {
            ContentResolver resolver = getContext().getContentResolver();

            // Verify settings are actually updated.
            manager.setDynamicPowerSaveHint(true, 80);
            assertEquals(1, Global.getInt(resolver, Global.DYNAMIC_POWER_SAVINGS_ENABLED, 0));
            assertEquals(80, Global.getInt(resolver,
                    Global.DYNAMIC_POWER_SAVINGS_DISABLE_THRESHOLD, 0));

            manager.setDynamicPowerSaveHint(false, 20);
            assertEquals(0, Global.getInt(resolver, Global.DYNAMIC_POWER_SAVINGS_ENABLED, 1));
            assertEquals(20, Global.getInt(resolver,
                    Global.DYNAMIC_POWER_SAVINGS_DISABLE_THRESHOLD, 0));
        });
    }

    @LargeTest
    @Test
    public void testPowerManager_batteryDischargePrediction() throws Exception {
        final PowerManager manager = BatteryUtils.getPowerManager();
        if (batterySaverSupportedCheckApi() && !manager.isBatterySaverSupported()) {
            return;
        }

        if (!BatteryUtils.hasBattery()) {
            assertNull(manager.getBatteryDischargePrediction());
            return;
        }

        // Unplug to ensure the plugged in broadcast is sent.
        BatteryUtils.runDumpsysBatteryUnplug();

        // Plugged in. No prediction should be given.
        final CallbackAsserter pluggedBroadcastAsserter = CallbackAsserter.forBroadcast(
                new IntentFilter(Intent.ACTION_POWER_CONNECTED));
        BatteryUtils.runDumpsysBatterySetPluggedIn(true);
        pluggedBroadcastAsserter.assertCalled("Didn't get power connected broadcast",
                BROADCAST_TIMEOUT_SECONDS);
        // PowerManagerService may get the BATTERY_CHANGED broadcast after we get our broadcast,
        // so we have to have a little wait.
        waitUntil("PowerManager doesn't think the device has connected power",
                () -> manager.getBatteryDischargePrediction() == null);

        // Not plugged in. At the very least, the basic discharge estimation should be returned.
        final CallbackAsserter unpluggedBroadcastAsserter = CallbackAsserter.forBroadcast(
                new IntentFilter(Intent.ACTION_POWER_DISCONNECTED));
        BatteryUtils.runDumpsysBatteryUnplug();
        unpluggedBroadcastAsserter.assertCalled("Didn't get power disconnected broadcast",
                BROADCAST_TIMEOUT_SECONDS);
        // PowerManagerService may get the BATTERY_CHANGED broadcast after we get our broadcast,
        // so we have to have a little wait.
        waitUntil("PowerManager still thinks the device has connected power",
                () -> manager.getBatteryDischargePrediction() != null);

        CallbackAsserter predictionChangedBroadcastAsserter = CallbackAsserter.forBroadcast(
                new IntentFilter(PowerManager.ACTION_ENHANCED_DISCHARGE_PREDICTION_CHANGED));
        setDischargePrediction(LONG_DISCHARGE_DURATION, true);
        assertDischargePrediction(LONG_DISCHARGE_DURATION, true);
        predictionChangedBroadcastAsserter.assertCalled("Prediction changed broadcast not received",
                BROADCAST_TIMEOUT_SECONDS);


        predictionChangedBroadcastAsserter = CallbackAsserter.forBroadcast(
                new IntentFilter(PowerManager.ACTION_ENHANCED_DISCHARGE_PREDICTION_CHANGED));
        setDischargePrediction(SHORT_DISCHARGE_DURATION, false);
        assertDischargePrediction(SHORT_DISCHARGE_DURATION, false);
        predictionChangedBroadcastAsserter.assertCalled("Prediction changed broadcast not received",
                BROADCAST_TIMEOUT_SECONDS);
    }

    @RequiresFlagsEnabled(com.android.server.power.feature.flags.Flags.FLAG_PARTIAL_SLEEP_WAKELOCKS)
    @Test
    public void testSleepLock_deviceDoesntWake() {
        assumeTrue(
                "Skipping test due to partial sleep wake locks disabled on this device",
                getContext()
                        .getResources()
                        .getBoolean(
                                getContext()
                                        .getResources()
                                        .getIdentifier(
                                                "config_allowPartialSleepWakeLocks",
                                                "bool",
                                                "android")));
        final PowerManager pm = getContext().getSystemService(PowerManager.class);
        Assert.assertNotNull(pm);
        UiDevice uiDevice;
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        uiDevice = UiDevice.getInstance(instrumentation);
        final PowerManager.SleepLock sleeplock = pm.newSleepLock(Display.DEFAULT_DISPLAY, TAG);
        try {
            SystemUtil.runWithShellPermissionIdentity(
                    () -> {
                        // acquire sleeplock with long timeout
                        sleeplock.acquire(THREE_SECONDS * 10);

                        // put device to sleep
                        pm.goToSleep(SystemClock.uptimeMillis(), 0, GO_TO_SLEEP_FLAG_NO_DOZE);

                        // wait for device to sleep
                        PollingCheck.check(
                                "Device is still interactive",
                                ONE_SECOND,
                                () -> !pm.isInteractive(Display.DEFAULT_DISPLAY));
                        PollingCheck.check(
                                "Sleeplock is not yet held", ONE_SECOND, sleeplock::isHeld);
                        PollingCheck.check(
                                "Device screen did not go off.",
                                ONE_SECOND,
                                () -> {
                                    try {
                                        return !uiDevice.isScreenOn();
                                    } catch (RemoteException e) {
                                        throw new RuntimeException(e);
                                    }
                                });

                        // try to wake device - should stay asleep
                        executeShellCommand("input keyevent KEYCODE_WAKEUP");
                        // required sleep time to allow for device to turn on (if it would)
                        Thread.sleep(ONE_SECOND);
                        assertFalse(
                                "Device didn't stay asleep",
                                pm.isInteractive(Display.DEFAULT_DISPLAY));

                        // release sleeplock
                        sleeplock.release();

                        PollingCheck.check(
                                "SleepLock is still held.", ONE_SECOND, () -> !sleeplock.isHeld());

                        // try to wake device - should wake
                        executeShellCommand("input keyevent KEYCODE_WAKEUP");
                        PollingCheck.check(
                                "Device didn't wake up",
                                ONE_SECOND,
                                () -> pm.isInteractive(Display.DEFAULT_DISPLAY));
                    },
                    Manifest.permission.ACQUIRE_SLEEP_LOCK,
                    Manifest.permission.DEVICE_POWER);

        } finally {
            sleeplock.release();
        }
    }

    @RequiresFlagsEnabled(com.android.server.power.feature.flags.Flags.FLAG_PARTIAL_SLEEP_WAKELOCKS)
    @Test
    public void testSleepLock_timeoutWorks() {
        assumeTrue(
                "Skipping test due to partial sleep wake locks disabled on this device",
                getContext()
                        .getResources()
                        .getBoolean(
                                getContext()
                                        .getResources()
                                        .getIdentifier(
                                                "config_allowPartialSleepWakeLocks",
                                                "bool",
                                                "android")));
        SystemUtil.runWithShellPermissionIdentity(
                () -> {
                    final PowerManager pm = getContext().getSystemService(PowerManager.class);
                    Assert.assertNotNull(pm);
                    final PowerManager.SleepLock sleeplock =
                            pm.newSleepLock(Display.DEFAULT_DISPLAY, TAG);
                    sleeplock.acquire(ONE_SECOND);
                    assertTrue("SleepLock is not held", sleeplock.isHeld());

                    Thread.sleep(ONE_SECOND + EXTRA_SHORT_TIME);
                    assertFalse("SleepLock is still held", sleeplock.isHeld());
                },
                Manifest.permission.ACQUIRE_SLEEP_LOCK);
    }

    private void executeShellCommand(String cmd) throws Exception {
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).executeShellCommand(cmd);
    }

    private Context getContext() {
        return InstrumentationRegistry.getInstrumentation().getContext();
    }

    private void setDischargePrediction(Duration d, boolean isPersonalized) {
        final PowerManager manager = BatteryUtils.getPowerManager();
        SystemUtil.runWithShellPermissionIdentity(
                () -> manager.setBatteryDischargePrediction(d, isPersonalized),
                android.Manifest.permission.BATTERY_PREDICTION);
    }

    private void assertDischargePrediction(Duration d, boolean isPersonalized) {
        final PowerManager manager = BatteryUtils.getPowerManager();
        // We can't pause time so must use >= because the time remaining should decrease as
        // time goes on.
        Duration prediction = manager.getBatteryDischargePrediction();
        assertTrue("Prediction is greater than " + d.toMillis() + "ms: "
                + prediction, d.toMillis() >= prediction.toMillis());
        assertEquals(isPersonalized, manager.isBatteryDischargePredictionPersonalized());
    }
}
