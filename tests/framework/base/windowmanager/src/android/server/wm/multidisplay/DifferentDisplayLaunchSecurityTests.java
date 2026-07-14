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

package android.server.wm.multidisplay;

import static android.app.WindowConfiguration.WINDOWING_MODE_FREEFORM;
import static android.server.wm.ComponentNameUtils.getActivityName;
import static android.server.wm.app.Components.BROADCAST_RECEIVER_ACTIVITY;
import static android.server.wm.app.Components.BroadcastReceiverActivity.ACTION_TRIGGER_BROADCAST;
import static android.server.wm.app.Components.TEST_ACTIVITY;
import static android.server.wm.second.Components.SECOND_ACTIVITY;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import static java.time.temporal.ChronoUnit.MILLIS;
import static java.time.temporal.ChronoUnit.SECONDS;

import android.content.ComponentName;
import android.content.Intent;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.ActivityLauncher;
import android.server.wm.MultiDisplayTestBase;

import com.android.window.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.time.Duration;

/**
 * Build/Install/Run: atest CtsWindowManagerDeviceMultiDisplay:DifferentDisplayLaunchSecurityTests
 */
@Presubmit
@android.server.wm.annotation.Group3
public class DifferentDisplayLaunchSecurityTests extends MultiDisplayTestBase {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private int mDisplayId;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        assumeTrue(supportsMultiDisplay());
        assumeTrue(supportsFreeform());
        createMirrorBuiltInDisplaySession().set(0); // disable mirroring
        mDisplayId =
                createManagedVirtualDisplaySession()
                        .setSimulateDisplay(true)
                        .setAllowContentModeSwitch(true)
                        .createDisplay()
                        .mId;
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_DIFFERENT_DISPLAY_LAUNCH_FOCUS_RESTRICTION)
    public void testFreeformLaunchOnDifferentDisplayWithFocus() {
        launchAndAssertFocus(BROADCAST_RECEIVER_ACTIVITY, mDisplayId);

        sendBroadcastToLaunchNewActivityOnDisplay(getMainDisplayId(), TEST_ACTIVITY);

        mWmState.assertActivityDisplayed(TEST_ACTIVITY);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_DIFFERENT_DISPLAY_LAUNCH_FOCUS_RESTRICTION)
    public void testFreeformLaunchOnDifferentDisplayWithoutFocusWithinGracePeriod()
            throws Exception {
        // setting lost focus period to be smaller than the grace period, see
        // DifferentDisplayLaunchCheck for grace period length
        freeformScenarioLaunchOnDifferentDisplayWithoutFocus(
                /* lostFocusDuration= */ Duration.of(1, SECONDS),
                () ->
                        assertTrue(
                                "Activity should be allowed to launch because it's within grace"
                                        + " period of losing focus",
                                mWmState.containsActivity(TEST_ACTIVITY)));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_DIFFERENT_DISPLAY_LAUNCH_FOCUS_RESTRICTION)
    public void testFreeformLaunchOnDifferentDisplayWithoutFocusAfterGracePeriod()
            throws Exception {
        // setting lost focus period to be slightly bigger than the grace period, see
        // DifferentDisplayLaunchCheck for grace period length
        freeformScenarioLaunchOnDifferentDisplayWithoutFocus(
                /* lostFocusDuration= */ Duration.of(3001, MILLIS),
                () ->
                        assertFalse(
                                "Activity must not be launched on main display because creator UID"
                                        + " is not in focus",
                                mWmState.containsActivity(TEST_ACTIVITY)));
    }

    /**
     * Verifies that launching activities on a secondary display from a non-focused app is
     * restricted in freeform windowing mode.
     *
     * <p>Normally, any resumed app can launch activities on other displays. However, in freeform
     * mode, where all visible tasks are resumed, this capability is restricted to the currently
     * focused app. Non-focused apps cannot launch activities on other displays, subject to a brief
     * grace period after focus loss.
     *
     * @param lostFocusDuration the grace period to wait after focus loss
     * @param assertion the verification step to execute after the scenario completes
     */
    private void freeformScenarioLaunchOnDifferentDisplayWithoutFocus(
            Duration lostFocusDuration, Runnable assertion) throws Exception {
        launchAndAssertFocus(BROADCAST_RECEIVER_ACTIVITY, mDisplayId);
        // SECOND_ACTIVITY because we must use a different process - focus checking is done per
        // app/process
        launchAndAssertFocus(SECOND_ACTIVITY, mDisplayId);
        assertVisibleButNotFocused(BROADCAST_RECEIVER_ACTIVITY);

        Thread.sleep(lostFocusDuration);

        // use BROADCAST_RECEIVER_ACTIVITY to launch a new task on a different display
        sendBroadcastToLaunchNewActivityOnDisplay(getMainDisplayId(), TEST_ACTIVITY);

        mWmState.computeState(TEST_ACTIVITY);
        assertion.run();
    }

    private void sendBroadcastToLaunchNewActivityOnDisplay(
            int displayId, ComponentName newActivity) {
        mContext.sendBroadcast(
                new Intent(ACTION_TRIGGER_BROADCAST)
                        .putExtra(ActivityLauncher.KEY_LAUNCH_ACTIVITY, true)
                        .putExtra(ActivityLauncher.KEY_NEW_TASK, true)
                        .putExtra(ActivityLauncher.KEY_DISPLAY_ID, displayId)
                        .putExtra(
                                ActivityLauncher.KEY_TARGET_COMPONENT, getActivityName(newActivity))
                        .setFlags(Intent.FLAG_RECEIVER_FOREGROUND));
    }

    private void assertVisibleButNotFocused(ComponentName activity) {
        mWmState.assertVisibility(activity, true);
        mWmState.assertNotFocusedActivity(
                "Activity " + activity + " should not be focused", activity);
    }

    private void launchAndAssertFocus(ComponentName activity, int displayId) {
        launchActivityOnDisplay(activity, WINDOWING_MODE_FREEFORM, displayId);
        waitAndAssertResumedAndFocusedActivityOnDisplay(
                activity,
                displayId,
                "Activity " + activity + " must be focused on display with id " + displayId);
    }

    @After
    public void tearDown() {
        // Required to ensure tasks are removed before the display is removed in
        // ActivityManagerBaseRule#after. When display is removed first, the tasks won't be
        // removed and when the display is created again, they will reappear there.
        // stop process containing BROADCAST_RECEIVER_ACTIVITY
        android.server.wm.app.Components.forceStopPackage();
        // stop process containing SECOND_ACTIVITY
        android.server.wm.second.Components.forceStopPackage();
    }
}
