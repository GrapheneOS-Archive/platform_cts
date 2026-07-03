/*
 * Copyright (C) 2024 The Android Open Source Project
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

import static android.app.WindowConfiguration.ACTIVITY_TYPE_ASSISTANT;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_RECENTS;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_STANDARD;
import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;
import static android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK;
import static android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP;
import static android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK;
import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;
import static android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP;
import static android.server.wm.ActivityLauncher.KEY_ACTION;
import static android.server.wm.ActivityLauncher.KEY_LAUNCH_ACTIVITY;
import static android.server.wm.ActivityLauncher.KEY_LAUNCH_IMPLICIT;
import static android.server.wm.ActivityLauncher.KEY_LAUNCH_PENDING;
import static android.server.wm.ActivityLauncher.KEY_NEW_TASK;
import static android.server.wm.ActivityLauncher.KEY_USE_APPLICATION_CONTEXT;
import static android.server.wm.CliIntentExtra.extraBool;
import static android.server.wm.CliIntentExtra.extraString;
import static android.server.wm.ComponentNameUtils.getActivityName;
import static android.server.wm.ShellCommandHelper.executeShellCommand;
import static android.server.wm.UiDeviceUtils.pressHomeButton;
import static android.server.wm.WindowManagerState.STATE_DESTROYED;
import static android.server.wm.WindowManagerState.STATE_RESUMED;
import static android.server.wm.WindowManagerState.STATE_STOPPED;
import static android.server.wm.app.Components.ALT_LAUNCHING_ACTIVITY;
import static android.server.wm.app.Components.BROADCAST_RECEIVER_ACTIVITY;
import static android.server.wm.app.Components.LAUNCHING_ACTIVITY;
import static android.server.wm.app.Components.NON_RESIZEABLE_ACTIVITY;
import static android.server.wm.app.Components.NO_HISTORY_ACTIVITY;
import static android.server.wm.app.Components.NO_HISTORY_ACTIVITY2;
import static android.server.wm.app.Components.RESIZEABLE_ACTIVITY;
import static android.server.wm.app.Components.SHOW_WHEN_LOCKED_ACTIVITY;
import static android.server.wm.app.Components.SINGLE_TOP_ACTIVITY;
import static android.server.wm.app.Components.TEST_ACTIVITY;
import static android.server.wm.app.Components.TOP_ACTIVITY;
import static android.server.wm.app.Components.VIRTUAL_DISPLAY_ACTIVITY;
import static android.server.wm.second.Components.IMPLICIT_TARGET_SECOND_ACTIVITY;
import static android.server.wm.second.Components.IMPLICIT_TARGET_SECOND_TEST_ACTION;
import static android.server.wm.second.Components.SECOND_ACTIVITY;
import static android.server.wm.second.Components.SECOND_LAUNCH_BROADCAST_ACTION;
import static android.server.wm.second.Components.SECOND_LAUNCH_BROADCAST_RECEIVER;
import static android.server.wm.third.Components.THIRD_ACTIVITY;
import static android.view.WindowManager.DISPLAY_IME_POLICY_LOCAL;

import static com.android.server.display.feature.flags.Flags.FLAG_ENABLE_DISPLAY_CONTENT_MODE_MANAGEMENT;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.app.TaskInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Bundle;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.CommandSession.ActivitySession;
import android.server.wm.CommandSession.SizeInfo;
import android.server.wm.MultiDisplayTestBase;
import android.server.wm.WindowManagerState.DisplayContent;
import android.server.wm.WindowManagerState.Task;
import android.view.Display;
import android.view.SurfaceView;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.Before;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;

import java.util.List;

/**
 * Build/Install/Run:
 *     atest CtsWindowManagerDeviceMultiDisplay:MultiDisplayActivityLaunchTests
 *
 *  Tests activity launching behavior on multi-display environment.
 */
@Presubmit
@android.server.wm.annotation.Group3
public class MultiDisplayActivityLaunchTests extends MultiDisplayTestBase {

    @Rule public CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        assumeTrue(supportsMultiDisplay());
        acquirePartialWakeLock();
    }

    @Override
    protected void finishAndRemoveCurrentTestActivityTasks() {
        super.finishAndRemoveCurrentTestActivityTasks();
        // Finish all the existing transitions first. Otherwise, the subsequent force stop
        // operations could unexpectedly trigger "self-kill recovery on display move".
        mWmState.waitForAppTransitionIdleOnDisplay(getMainDisplayId());
    }

    /**
     * Tests launching an activity on virtual display.
     */
    @Test
    public void testLaunchActivityOnSecondaryDisplay() throws Exception {
        validateActivityLaunchOnNewDisplay(ACTIVITY_TYPE_STANDARD);
    }

    /**
     * Tests launching a recent activity on virtual display.
     */
    @Test
    public void testLaunchRecentActivityOnSecondaryDisplay() throws Exception {
        validateActivityLaunchOnNewDisplay(ACTIVITY_TYPE_RECENTS);
    }

    /**
     * Tests launching an assistant activity on virtual display.
     */
    @Test
    public void testLaunchAssistantActivityOnSecondaryDisplay() {
        validateActivityLaunchOnNewDisplay(ACTIVITY_TYPE_ASSISTANT);
    }

    private void validateActivityLaunchOnNewDisplay(int activityType) {
        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true).createDisplay();

        // Launch activity on new secondary display.
        separateTestJournal();
        getLaunchActivityBuilder().setUseInstrumentation().setWithShellPermission(true)
                .setTargetActivity(TEST_ACTIVITY).setNewTask(true)
                .setMultipleTask(true).setActivityType(activityType)
                .setDisplayId(newDisplay.mId).execute();
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be focused and on top");

        // Check that activity config corresponds to display config.
        final SizeInfo reportedSizes = getLastReportedSizesForActivity(TEST_ACTIVITY);
        assertEquals("Activity launched on secondary display must have proper configuration",
                CUSTOM_DENSITY_DPI, reportedSizes.densityDpi);

        assertEquals("Top activity must have correct activity type", activityType,
                mWmState.getFrontRootTaskActivityType(newDisplay.mId));
    }

    /**
     * Tests launching an activity on primary display explicitly.
     */
    @Test
    public void testLaunchActivityOnPrimaryDisplay() throws Exception {
        // Launch activity on primary display explicitly.
        launchActivityOnDisplay(LAUNCHING_ACTIVITY, getMainDisplayId());

        waitAndAssertResumedAndFocusedActivityOnDisplay(LAUNCHING_ACTIVITY, getMainDisplayId(),
                "Activity launched on main display assigned to the user must be focused "
                        + "and on top");

        // Launch another activity on primary display using the first one
        getLaunchActivityBuilder().setTargetActivity(TEST_ACTIVITY).setNewTask(true)
                .setMultipleTask(true).setDisplayId(getMainDisplayId()).execute();
        mWmState.computeState(TEST_ACTIVITY);

        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, getMainDisplayId(),
                "Activity launched on main display assigned to the user must be focused");
    }

    /**
     * Tests launching an existing activity from an activity that resides on secondary display. An
     * existing activity on a different display should be moved to the display of the launching
     * activity.
     */
    @Test
    @Ignore("TODO: b/478922443 - Update test following flag rollout.")
    public void testLaunchActivityFromSecondaryDisplay() {
        getLaunchActivityBuilder().setUseInstrumentation()
                .setTargetActivity(TEST_ACTIVITY).setNewTask(true)
                .setDisplayId(getMainDisplayId()).execute();

        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();
        final int newDisplayId = newDisplay.mId;

        getLaunchActivityBuilder().setUseInstrumentation()
                .setTargetActivity(BROADCAST_RECEIVER_ACTIVITY).setNewTask(true)
                .setDisplayId(newDisplayId).execute();
        waitAndAssertResumedAndFocusedActivityOnDisplay(
                BROADCAST_RECEIVER_ACTIVITY, newDisplay.mId,
                "Activity should be resumed on secondary display");

        mayLaunchHomeActivityForCar();
        mBroadcastActionTrigger.launchActivityNewTask(getActivityName(TEST_ACTIVITY));
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, newDisplayId,
                "Activity should be resumed on secondary display");

        getLaunchActivityBuilder().setUseInstrumentation()
                .setTargetActivity(TEST_ACTIVITY).setNewTask(true)
                .setDisplayId(getMainDisplayId()).execute();
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, getMainDisplayId(),
                "Activity should be the top resumed on main display assigned to the user");
    }

    /**
     * Tests that an activity can be launched on a secondary display while the primary
     * display is off.
     */
    @Test
    public void testLaunchExternalDisplayActivityWhilePrimaryOff() {
        // TODO(b/371004199): Skip this test for visible background users,
        // since the turning off the primary display using the sleep key is only allowed
        // for the current user, and visible background users cannot put the device to sleep.
        assumeRunNotOnVisibleBackgroundNonProfileUser(
                "Visible background users cannot sleep the device.");

        // Leanback devices may launch a live broadcast app during screen off-on cycles.
        final boolean mayLaunchActivityOnScreenOff = isLeanBack();

        // Launch something on the primary display so we know there is a resumed activity there
        launchActivity(RESIZEABLE_ACTIVITY);
        waitAndAssertResumedAndFocusedActivityOnDisplay(RESIZEABLE_ACTIVITY, getMainDisplayId(),
                "Activity launched on main display assigned to the user must be resumed");

        final PrimaryDisplayStateSession displayStateSession =
                mObjectTracker.manage(new PrimaryDisplayStateSession());
        final ExternalDisplaySession externalDisplaySession = createManagedExternalDisplaySession();
        displayStateSession.turnScreenOff();

        // Make sure there is no resumed activity when the primary display is off
        if (!mayLaunchActivityOnScreenOff) {
            waitAndAssertActivityState(RESIZEABLE_ACTIVITY, STATE_STOPPED,
                    "Activity launched on primary display must be stopped after turning off");
            assertEquals("Unexpected resumed activity",
                    0, mWmState.getResumedActivitiesCountOnDisplay(getMainDisplayId()));
        }

        final DisplayContent newDisplay = externalDisplaySession
                .setCanShowWithInsecureKeyguard(true).createVirtualDisplay();

        launchActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId);

        // Check that the test activity is resumed on the external display
        waitAndAssertActivityStateOnDisplay(TEST_ACTIVITY, STATE_RESUMED, newDisplay.mId,
                "Activity launched on external display must be resumed");
        if (!mayLaunchActivityOnScreenOff) {
            mWmState.assertFocusedAppOnDisplay("App on main display assigned to the user must "
                    + "still be focused", RESIZEABLE_ACTIVITY, getMainDisplayId());
        }
    }

    /**
     * Tests launching a non-resizeable activity on virtual display. It should land on the
     * virtual display with correct configuration.
     */
    @Test
    public void testLaunchNonResizeableActivityOnSecondaryDisplay() {
        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true).createDisplay();

        // Launch activity on new secondary display.
        launchActivityOnDisplay(NON_RESIZEABLE_ACTIVITY, WINDOWING_MODE_FULLSCREEN, newDisplay.mId);

        waitAndAssertResumedAndFocusedActivityOnDisplay(NON_RESIZEABLE_ACTIVITY, newDisplay.mId,
                "Activity requested to launch on secondary display must be focused");

        final Configuration taskConfig = mWmState
                .getTaskByActivity(NON_RESIZEABLE_ACTIVITY).getFullConfiguration();
        final Configuration displayConfig = mWmState
                .getDisplay(newDisplay.mId).getFullConfiguration();

        // Check that activity config corresponds to display config.
        assertEquals("Activity launched on secondary display must have proper configuration",
                taskConfig.densityDpi, displayConfig.densityDpi);

        assertEquals("Activity launched on secondary display must have proper configuration",
                taskConfig.windowConfiguration.getBounds(),
                displayConfig.windowConfiguration.getBounds());
    }

    /**
     * Tests successfully moving a non-resizeable activity to a virtual display.
     */
    @Test
    public void testMoveNonResizeableActivityToSecondaryDisplay() {
        final VirtualDisplayLauncher virtualLauncher =
                mObjectTracker.manage(new VirtualDisplayLauncher());
        // Create new virtual display.
        final DisplayContent newDisplay = virtualLauncher
                .setSimulateDisplay(true).createDisplay();
        // Launch a non-resizeable activity on a primary display.
        final ActivitySession nonResizeableSession = virtualLauncher.launchActivity(
                builder -> builder.setTargetActivity(NON_RESIZEABLE_ACTIVITY)
                        .setDisplayId(getMainDisplayId()).setNewTask(true));

        // Launch a resizeable activity on new secondary display to create a new task there.
        virtualLauncher.launchActivityOnDisplay(RESIZEABLE_ACTIVITY, newDisplay);
        final int externalFrontRootTaskId = mWmState
                .getFrontRootTaskId(newDisplay.mId);

        // Clear lifecycle callback history before moving the activity so the later verification
        // can get the callbacks which are related to the reparenting.
        nonResizeableSession.takeCallbackHistory();

        mayLaunchHomeActivityForCar();
        // Try to move the non-resizeable activity to the top of the root task on secondary display.
        moveActivityToRootTaskOrOnTop(NON_RESIZEABLE_ACTIVITY, externalFrontRootTaskId);
        // Wait for a while to check that it will move.
        assertTrue("Non-resizeable activity should be moved",
                mWmState.waitForWithAmState(
                        state -> newDisplay.mId == state
                                .getDisplayByActivity(NON_RESIZEABLE_ACTIVITY),
                        "seeing if activity won't be moved"));

        waitAndAssertResumedAndFocusedActivityOnDisplay(NON_RESIZEABLE_ACTIVITY, newDisplay.mId,
                "The moved non-resizeable activity must be focused");
        assertActivityLifecycle(nonResizeableSession, true /* relaunched */);
    }

    /**
     * Tests launching a non-resizeable activity on virtual display from activity there. It should
     * land on the secondary display based on the resizeability of the root activity of the task.
     */
    @Test
    public void testLaunchNonResizeableActivityFromSecondaryDisplaySameTask() {
        // Create new simulated display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        // Launch activity on new secondary display.
        launchActivityOnDisplay(BROADCAST_RECEIVER_ACTIVITY, newDisplay.mId);
        waitAndAssertResumedAndFocusedActivityOnDisplay(BROADCAST_RECEIVER_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be focused");

        // Launch non-resizeable activity from secondary display.
        mBroadcastActionTrigger.launchActivityNewTask(getActivityName(NON_RESIZEABLE_ACTIVITY));
        waitAndAssertResumedAndFocusedActivityOnDisplay(NON_RESIZEABLE_ACTIVITY, newDisplay.mId,
                "Launched activity must be on the secondary display and resumed");
    }

    /**
     * Tests launching a non-resizeable activity on virtual display in a new task from activity
     * there. It must land on the display as its caller.
     */
    @Test
    public void testLaunchNonResizeableActivityFromSecondaryDisplayNewTask() {
        // TODO(b/496765654): Re-enable all such skipped tests once per user last focused
        // display fallback is implemented.
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true).createDisplay();

        // Launch activity on new secondary display.
        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId);
        waitAndAssertResumedAndFocusedActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be focused");

        // Launch non-resizeable activity from secondary display in a new task.
        getLaunchActivityBuilder().setTargetActivity(NON_RESIZEABLE_ACTIVITY)
                .setNewTask(true).setMultipleTask(true).execute();

        mWmState.waitForActivityState(NON_RESIZEABLE_ACTIVITY, STATE_RESUMED);

        // Check that non-resizeable activity is on the same display.
        final int newFrontRootTaskId = mWmState.getFocusedTaskId();
        final Task newFrontRootTask = mWmState.getRootTask(newFrontRootTaskId);
        assertEquals("Launched activity must be on the same display", newDisplay.mId,
                newFrontRootTask.mDisplayId);
        assertEquals("Launched activity must be resumed",
                getActivityName(NON_RESIZEABLE_ACTIVITY),
                newFrontRootTask.getResumedActivity());
        mWmState.assertFocusedRootTask(
                "Top task must be the one with just launched activity",
                newFrontRootTaskId);
        mWmState.assertResumedActivity("NON_RESIZEABLE_ACTIVITY not resumed",
                NON_RESIZEABLE_ACTIVITY);
    }

    /**
     * Tests launching an activity on virtual display and then launching another activity
     * via shell command and without specifying the display id - the second activity
     * must appear on the same display due to process affinity.
     */
    @Test
    public void testConsequentLaunchActivity() {
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true).createDisplay();

        // Launch activity on new secondary display.
        launchActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId);

        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be on top");

        // Launch second activity without specifying display.
        launchActivity(LAUNCHING_ACTIVITY);

        // Check that activity is launched in focused task on the new display.
        waitAndAssertResumedAndFocusedActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                "Launched activity must be focused");
        mWmState.assertResumedActivity("LAUNCHING_ACTIVITY must be resumed", LAUNCHING_ACTIVITY);
    }

    /**
     * Tests launching an activity on a virtual display and then launching another activity in a new
     * process via shell command and without specifying the display id - the second activity must
     * appear on the focused display (i.e. the virtual display).
     */
    @Test
    public void testConsequentLaunchActivityInNewProcess_onFocusedDisplay() {
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        // Create new virtual display.
        final DisplayContent newDisplay =
                createManagedVirtualDisplaySession().setSimulateDisplay(true).createDisplay();

        // Launch activity on new secondary display.
        launchActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId);

        waitAndAssertResumedAndFocusedActivityOnDisplay(
                TEST_ACTIVITY,
                newDisplay.mId,
                "Activity launched on secondary display must be on top");

        // Ensure that the virtual display is now the top focused display.
        assertEquals(
                "The display should be the top focused display",
                newDisplay.mId,
                mWmState.getFocusedDisplayId());

        // Launch second activity without specifying display.
        launchActivity(SECOND_ACTIVITY);

        // Check that activity is launched on the focused display.
        waitAndAssertResumedAndFocusedActivityOnDisplay(
                SECOND_ACTIVITY, newDisplay.mId, "Launched activity must be focused");
    }

    /**
     * Tests launching an activity on simulated display and then launching another activity from the
     * first one - it must appear on the secondary display, because it was launched from there.
     */
    @Test
    public void testConsequentLaunchActivityFromSecondaryDisplay() {
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        // Create new simulated display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        // Launch activity on new secondary display.
        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId);

        waitAndAssertResumedAndFocusedActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be on top");

        // Launch second activity from app on secondary display without specifying display id.
        getLaunchActivityBuilder().setTargetActivity(TEST_ACTIVITY).execute();

        // Check that activity is launched in focused task on external display.
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId,
                "Launched activity must be on top");
    }

    /**
     * Tests launching an activity on virtual display and then launching another activity from the
     * first one - it must appear on the secondary display, because it was launched from there.
     */
    @Test
    public void testConsequentLaunchActivityFromVirtualDisplay() {
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true).createDisplay();

        // Launch activity on new secondary display.
        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId);

        waitAndAssertResumedAndFocusedActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be on top");

        // Launch second activity from app on secondary display without specifying display id.
        getLaunchActivityBuilder().setTargetActivity(TEST_ACTIVITY).execute();
        mWmState.computeState(TEST_ACTIVITY);

        // Check that activity is launched in focused task on external display.
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId,
                "Launched activity must be on top");
    }

    /**
     * Tests launching an activity on virtual display and then launching another activity from the
     * first one with specifying the target display - it must appear on the secondary display.
     */
    @Test
    public void testConsequentLaunchActivityFromVirtualDisplayToTargetDisplay() {
        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true).createDisplay();

        // Launch activity on new secondary display.
        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId);

        waitAndAssertResumedAndFocusedActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be on top");

        // Launch second activity from app on secondary display specifying same display id.
        getLaunchActivityBuilder()
                .setTargetActivity(SECOND_ACTIVITY)
                .setDisplayId(newDisplay.mId)
                .execute();

        // Check that activity is launched in focused task on external display.
        waitAndAssertResumedAndFocusedActivityOnDisplay(SECOND_ACTIVITY, newDisplay.mId,
                "Launched activity must be on top");

        // Launch other activity with different uid and check if it has launched successfully.
        getLaunchActivityBuilder()
                .setUseBroadcastReceiver(SECOND_LAUNCH_BROADCAST_RECEIVER,
                        SECOND_LAUNCH_BROADCAST_ACTION)
                .setDisplayId(newDisplay.mId)
                .setTargetActivity(THIRD_ACTIVITY)
                .execute();

        // Check that activity is launched in focused task on external display.
        waitAndAssertResumedAndFocusedActivityOnDisplay(THIRD_ACTIVITY, newDisplay.mId,
                "Launched activity must be on top");
    }

    /**
     * Tests that when an {@link Activity} is running on one display but is started from a second
     * display then the {@link Activity} is moved to the second display.
     */
    @Test
    public void testLaunchExistingActivityReparentDisplay() {
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true).createDisplay();

        launchActivityOnDisplay(SECOND_ACTIVITY, getMainDisplayId());

        waitAndAssertResumedAndFocusedActivityOnDisplay(SECOND_ACTIVITY, getMainDisplayId(),
                "Must launch activity on same display.");

        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                extraBool(KEY_USE_APPLICATION_CONTEXT, true), extraBool(KEY_NEW_TASK, true),
                extraBool(KEY_LAUNCH_ACTIVITY, true), extraBool(KEY_LAUNCH_IMPLICIT, true),
                extraString(KEY_ACTION, IMPLICIT_TARGET_SECOND_TEST_ACTION));

        waitAndAssertResumedAndFocusedActivityOnDisplay(
                IMPLICIT_TARGET_SECOND_ACTIVITY, newDisplay.mId,
                "Must launch activity on same display.");
    }

    /**
     * Tests launching an activity to secondary display from activity on primary display.
     */
    @Test
    public void testLaunchActivityFromAppToSecondaryDisplay() {
        // Start launching activity.
        launchActivity(LAUNCHING_ACTIVITY);

        // Create new simulated display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        // Launch activity on secondary display from the app on primary display.
        getLaunchActivityBuilder().setTargetActivity(TEST_ACTIVITY)
                .setDisplayId(newDisplay.mId).execute();

        // Check that activity is launched on external display.
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be focused");
        assertBothDisplaysHaveResumedActivities(pair(getMainDisplayId(), LAUNCHING_ACTIVITY),
                pair(newDisplay.mId, TEST_ACTIVITY));
    }

    /** Tests that launching app from pending activity queue on external display is allowed. */
    @Test
    public void testLaunchPendingActivityOnSecondaryDisplay() {
        pressHomeButton();
        // Create new simulated display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();
        final Bundle bundle = ActivityOptions.makeBasic().
                setLaunchDisplayId(newDisplay.mId).toBundle();
        final Intent intent = new Intent(Intent.ACTION_VIEW)
                .setComponent(SECOND_ACTIVITY)
                .setFlags(FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_MULTIPLE_TASK)
                .putExtra(KEY_LAUNCH_ACTIVITY, true)
                .putExtra(KEY_NEW_TASK, true);
        mContext.startActivity(intent, bundle);

        // If home key was pressed, stopAppSwitches will be called.
        // Since this test case is not start activity from shell, it won't grant
        // STOP_APP_SWITCHES and this activity should be put into pending activity queue
        // and this activity should been launched after
        // ActivityTaskManagerService.APP_SWITCH_DELAY_TIME
        mWmState.waitForPendingActivityContain(SECOND_ACTIVITY);
        // If the activity is not pending, skip this test.
        mWmState.assumePendingActivityContain(SECOND_ACTIVITY);
        // In order to speed up test case without waiting for APP_SWITCH_DELAY_TIME, we launch
        // another activity with LaunchActivityBuilder, in this way the activity can be start
        // directly and also trigger pending activity to be launched.
        getLaunchActivityBuilder()
                .setTargetActivity(THIRD_ACTIVITY)
                .execute();
        mWmState.waitForValidState(SECOND_ACTIVITY);
        waitAndAssertResumedAndFocusedActivityOnDisplay(THIRD_ACTIVITY, getMainDisplayId(),
                "Top activity must be the newly launched one");
        mWmState.assertVisibility(SECOND_ACTIVITY, true);
        assertEquals("Activity launched by app on secondary display must be on that display",
                newDisplay.mId, mWmState.getDisplayByActivity(SECOND_ACTIVITY));
    }

    /**
     * Tests that when an activity is launched with displayId specified and there is an existing
     * matching task on some other display - that task will moved to the target display.
     */
    @Test
    public void testMoveToDisplayOnLaunch() {
        // Launch activity with unique affinity, so it will the only one in its task.
        launchActivity(LAUNCHING_ACTIVITY);

        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession().createDisplay();
        mWmState.assertVisibility(VIRTUAL_DISPLAY_ACTIVITY, true /* visible */);
        // Launch something to that display so that a new task is created. We need this to be
        // able to compare task numbers in tasks later.
        launchActivityOnDisplay(RESIZEABLE_ACTIVITY, newDisplay.mId);
        mWmState.assertVisibility(RESIZEABLE_ACTIVITY, true /* visible */);

        final int rootTaskNum = mWmState.getDisplay(getMainDisplayId()).getRootTasks().size();
        final int rootTaskNumOnSecondary =
                mWmState.getDisplay(newDisplay.mId).getRootTasks().size();

        // Launch activity on new secondary display.
        // Using custom command here, because normally we add flags
        // {@link Intent#FLAG_ACTIVITY_NEW_TASK} and {@link Intent#FLAG_ACTIVITY_MULTIPLE_TASK}
        // when launching on some specific display. We don't do it here as we want an existing
        // task to be used.
        final String launchCommand = "am start -n " + getActivityName(LAUNCHING_ACTIVITY)
                + " --display " + newDisplay.mId + " --user " + mContext.getUserId();
        executeShellCommand(launchCommand);

        // Check that activity is brought to front.
        waitAndAssertActivityStateOnDisplay(LAUNCHING_ACTIVITY, STATE_RESUMED, newDisplay.mId,
                "Existing task must be brought to front");

        // Check that task has moved from primary display to secondary.
        // Since it is 1-to-1 relationship between task and root task for standard type &
        // fullscreen activity, we check the number of root tasks here
        final int rootTaskNumFinal = mWmState.getDisplay(getMainDisplayId()).getRootTasks().size();
        assertEquals(
                "Root task number in default root task must be decremented.",
                rootTaskNum - 1,
                rootTaskNumFinal);
        final int rootTaskNumFinalOnSecondary =
                mWmState.getDisplay(newDisplay.mId).getRootTasks().size();
        assertEquals("Root task number on external display must be incremented.",
                rootTaskNumOnSecondary + 1, rootTaskNumFinalOnSecondary);
    }

    /**
     * Tests that when an activity is launched with displayId specified and there is an existing
     * matching task on some other display - that task will moved to the target display.
     */
    @Test
    public void testMoveToEmptyDisplayOnLaunch() {
        // Launch activity with unique affinity, so it will the only one in its task. And choose
        // resizeable activity to prevent the test activity be relaunched when launch it to another
        // display, which may affect on this test case.
        launchActivity(RESIZEABLE_ACTIVITY);

        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession().createDisplay();
        mWmState.assertVisibility(VIRTUAL_DISPLAY_ACTIVITY, true /* visible */);

        final int rootTaskNum = mWmState.getDisplay(getMainDisplayId()).getRootTasks().size();

        // Launch activity on new secondary display.
        // Using custom command here, because normally we add flags
        // {@link Intent#FLAG_ACTIVITY_NEW_TASK} and {@link Intent#FLAG_ACTIVITY_MULTIPLE_TASK}
        // when launching on some specific display. We don't do it here as we want an existing
        // task to be used.
        final String launchCommand = "am start -n " + getActivityName(RESIZEABLE_ACTIVITY)
                + " --display " + newDisplay.mId + " --user " + mContext.getUserId();
        executeShellCommand(launchCommand);

        // Check that activity is brought to front.
        waitAndAssertActivityStateOnDisplay(RESIZEABLE_ACTIVITY, STATE_RESUMED, newDisplay.mId,
                "Existing task must be brought to front");

        // Check that task has moved from primary display to secondary.
        final int rootTaskNumFinal = mWmState.getDisplay(getMainDisplayId()).getRootTasks().size();
        assertEquals(
                "Root task number in default root task must be decremented.",
                rootTaskNum - 1,
                rootTaskNumFinal);
    }

    /**
     * Tests that if a second task has the same affinity as a running task but in a separate
     * process the second task launches in the same display.
     */
    @Test
    public void testLaunchSameAffinityLaunchesSameDisplay() {
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true).createDisplay();

        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId);
        mWmState.computeState(LAUNCHING_ACTIVITY);

        // Check that activity is on the secondary display.
        final int frontRootTaskId = mWmState.getFrontRootTaskId(newDisplay.mId);
        final Task firstFrontRootTask = mWmState.getRootTask(frontRootTaskId);
        assertEquals("Activity launched on secondary display must be resumed",
                getActivityName(LAUNCHING_ACTIVITY),
                firstFrontRootTask.getResumedActivity());
        mWmState.assertFocusedRootTask("Top root task must be on secondary display",
                frontRootTaskId);

        executeShellCommand("am start -n " + getActivityName(ALT_LAUNCHING_ACTIVITY)
                + " --user " + mContext.getUserId());
        mWmState.waitForValidState(ALT_LAUNCHING_ACTIVITY);

        // Check that second activity gets launched on the main display assigned to the user
        // despite the affinity match on the secondary display.
        final int displayFrontRootTaskId = mWmState.getFrontRootTaskId(newDisplay.mId);
        final Task displayFrontRootTask = mWmState.getRootTask(displayFrontRootTaskId);
        waitAndAssertResumedAndFocusedActivityOnDisplay(ALT_LAUNCHING_ACTIVITY, newDisplay.mId,
                "Activity launched on same display must be resumed");
        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId);
        waitAndAssertResumedAndFocusedActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                "Existing task must be brought to front");

        // Check that the third intent is redirected to the first task due to the root
        // component match on the secondary display.
        final Task secondFrontRootTask = mWmState.getRootTask(frontRootTaskId);
        final int secondFrontRootTaskId = mWmState.getFrontRootTaskId(newDisplay.mId);
        assertEquals("Activity launched on secondary display must be resumed",
                getActivityName(ALT_LAUNCHING_ACTIVITY),
                displayFrontRootTask.getResumedActivity());
        mWmState.assertFocusedRootTask(
                "Top root task must be on primary display", secondFrontRootTaskId);
        assertEquals("Second display must contain 2 root tasks", 2,
                mWmState.getDisplay(newDisplay.mId).getRootTasks().size());
        assertEquals("Top task must contain 2 activities", 2,
                secondFrontRootTask.getActivities().size());
    }

    /**
     * Tests that an activity is launched on the preferred display where the caller resided when
     * both displays have matching tasks.
     */
    @Test
    public void testTaskMatchOrderAcrossDisplays() {
        getLaunchActivityBuilder().setUseInstrumentation()
                .setTargetActivity(TEST_ACTIVITY).setNewTask(true)
                .setDisplayId(getMainDisplayId()).execute();
        final int rootTaskId = mWmState.getFrontRootTaskId(getMainDisplayId());
        final int taskId = mWmState.getRootTask(rootTaskId).getTaskId();

        getLaunchActivityBuilder().setUseInstrumentation()
                .setTargetActivity(BROADCAST_RECEIVER_ACTIVITY).setNewTask(true)
                .setDisplayId(getMainDisplayId()).execute();

        mayLaunchHomeActivityForCar();

        final DisplayContent newDisplay = createManagedVirtualDisplaySession().createDisplay();
        getLaunchActivityBuilder().setUseInstrumentation().setWithShellPermission(true)
                .setTargetActivity(TEST_ACTIVITY).setNewTask(true)
                .setDisplayId(newDisplay.mId).execute();
        assertNotEquals("Top focus root task should not be on main display assigned to the user",
                taskId, mWmState.getRootTask(mWmState.getFocusedTaskId()).getTaskId());

        mBroadcastActionTrigger.launchActivityNewTask(getActivityName(TEST_ACTIVITY));
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, getMainDisplayId(),
                "Activity must be launched on main display assigned to the user");
        mWmState.assertFocusedRootTask("Top focus root task must be on the main display "
                + "assigned to the user", rootTaskId);
    }

    /**
     * Tests that the task affinity search respects the launch display id.
     */
    @Test
    public void testLaunchDisplayAffinityMatch() {
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true).createDisplay();

        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId);

        // Check that activity is on the secondary display.
        final int frontRootTaskId = mWmState.getFrontRootTaskId(newDisplay.mId);
        final Task firstFrontRootTask = mWmState.getRootTask(frontRootTaskId);
        assertEquals(
                "Activity launched on secondary display must be resumed",
                getActivityName(LAUNCHING_ACTIVITY),
                firstFrontRootTask.getResumedActivity());
        mWmState.assertFocusedRootTask("Focus must be on secondary display", frontRootTaskId);

        // We don't want FLAG_ACTIVITY_MULTIPLE_TASK, so we can't use launchActivityOnDisplay
        executeShellCommand("am start -n " + getActivityName(ALT_LAUNCHING_ACTIVITY)
                + " -f 0x10000000" // FLAG_ACTIVITY_NEW_TASK
                + " --display " + newDisplay.mId + " --user " + mContext.getUserId());
        mWmState.computeState(ALT_LAUNCHING_ACTIVITY);

        // Check that second activity gets launched into the affinity matching
        // task on the secondary display
        final int secondFrontRootTaskId = mWmState.getFrontRootTaskId(newDisplay.mId);
        final Task secondFrontRootTask =
                mWmState.getRootTask(secondFrontRootTaskId);
        assertEquals("Activity launched on secondary display must be resumed",
                getActivityName(ALT_LAUNCHING_ACTIVITY),
                secondFrontRootTask.getResumedActivity());
        mWmState.assertFocusedRootTask("Top root task must be on secondary display",
                secondFrontRootTaskId);
        assertEquals("Second display must only contain 1 task",
                1, mWmState.getDisplay(newDisplay.mId).getRootTasks().size());
        assertEquals("Top root task must contain 2 activities",
                2, secondFrontRootTask.getActivities().size());
    }

    /**
     * Tests that a new activity launched by an activity will end up on the same display
     * even if the root task is not on the top for the display.
     */
    @Test
    public void testNewTaskSameDisplay() {
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        launchActivityOnDisplay(BROADCAST_RECEIVER_ACTIVITY, newDisplay.mId);

        // Check that the first activity is launched onto the secondary display
        waitAndAssertResumedAndFocusedActivityOnDisplay(
                BROADCAST_RECEIVER_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be resumed");

        executeShellCommand("am start -n " + getActivityName(TEST_ACTIVITY)
                + " --user " + mContext.getUserId());

        // Check that the second activity is launched on the same display
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId,
                "Activity launched on main display assigned to the user must be resumed");

        mBroadcastActionTrigger.launchActivityNewTask(getActivityName(LAUNCHING_ACTIVITY));

        // Check that the third activity ends up in a new task in the same display where the
        // first activity lands
        waitAndAssertResumedAndFocusedActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                "Activity must be launched on secondary display");
        assertEquals(
                "Secondary display must contain 2 root tasks",
                2,
                mWmState.getDisplay(newDisplay.mId).getRootTasks().size());
    }

    /**
     * Tests that a new task launched by an activity will end up on the same display
     * even if the focused task is not on that activity's display.
     */
    @Test
    public void testNewTaskDefaultDisplay() {
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        launchActivityOnDisplay(BROADCAST_RECEIVER_ACTIVITY, newDisplay.mId);

        // Check that the first activity is launched onto the secondary display
        waitAndAssertResumedAndFocusedActivityOnDisplay(
                BROADCAST_RECEIVER_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be resumed");

        launchActivityOnDisplay(SECOND_ACTIVITY, getMainDisplayId());

        // Check that the second activity is launched on the main display assigned to the user
        // because the affinity is different
        waitAndAssertResumedAndFocusedActivityOnDisplay(SECOND_ACTIVITY, getMainDisplayId(),
                "Activity launched on main display assigned to the user must be resumed");
        assertBothDisplaysHaveResumedActivities(pair(getMainDisplayId(), SECOND_ACTIVITY),
                pair(newDisplay.mId, BROADCAST_RECEIVER_ACTIVITY));

        mBroadcastActionTrigger.launchActivityNewTask(getActivityName(LAUNCHING_ACTIVITY));

        // Check that the third activity ends up in a new task in the same display where the
        // first activity lands
        waitAndAssertResumedAndFocusedActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                "Activity must be launched on secondary display");
        assertEquals(
                "Secondary display must contain 2 root tasks",
                2,
                mWmState.getDisplay(newDisplay.mId).getRootTasks().size());
        assertBothDisplaysHaveResumedActivities(pair(getMainDisplayId(), SECOND_ACTIVITY),
                pair(newDisplay.mId, LAUNCHING_ACTIVITY));
    }

    /**
     * Test that launching an activity implicitly will end up on the same display
     */
    @Test
    public void testLaunchingFromApplicationContext() {
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                extraBool(KEY_LAUNCH_ACTIVITY, true), extraBool(KEY_LAUNCH_IMPLICIT, true),
                extraBool(KEY_NEW_TASK, true), extraBool(KEY_USE_APPLICATION_CONTEXT, true),
                extraString(KEY_ACTION, IMPLICIT_TARGET_SECOND_TEST_ACTION));
        waitAndAssertResumedAndFocusedActivityOnDisplay(
                IMPLICIT_TARGET_SECOND_ACTIVITY, newDisplay.mId,
                "Implicitly launched activity must launch on the same display");
    }

    /**
     * Test that launching an activity from pending intent will end up on the same display
     */
    @Test
    public void testLaunchingFromPendingIntent() {
        assumeFalse(
                "Fallback to last focused display is not currently supported on MUMD devices",
                isVisibleBackgroundUserSupported());

        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        launchActivityOnDisplay(LAUNCHING_ACTIVITY, newDisplay.mId,
                extraBool(KEY_LAUNCH_ACTIVITY, true),
                extraBool(KEY_LAUNCH_IMPLICIT, true),
                extraBool(KEY_NEW_TASK, true),
                extraBool(KEY_USE_APPLICATION_CONTEXT, true),
                extraBool(KEY_LAUNCH_PENDING, true),
                extraString(KEY_ACTION, IMPLICIT_TARGET_SECOND_TEST_ACTION));

        waitAndAssertResumedAndFocusedActivityOnDisplay(
                IMPLICIT_TARGET_SECOND_ACTIVITY, newDisplay.mId,
                "Activity launched from pending intent must launch on the same display");
    }

    /**
     * Tests than an immediate launch after new display creation is handled correctly.
     */
    @Test
    public void testImmediateLaunchOnNewDisplay() {
        // Create new virtual display and immediately launch an activity on it.
        SurfaceView surfaceView = new SurfaceView(mContext);
        final VirtualDisplay virtualDisplay = mDm.createVirtualDisplay(
                "testImmediateLaunchOnNewDisplay", /*width=*/ 400, /*height=*/ 400,
                /*densityDpi=*/ 320, surfaceView.getHolder().getSurface(),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        try {
            int displayId = virtualDisplay.getDisplay().getDisplayId();
            ComponentName componentName = new ComponentName(mContext,
                    ImmediateLaunchTestActivity.class);
            getLaunchActivityBuilder().setTargetActivity(componentName).setDisplayId(
                    displayId).setUseInstrumentation().execute();

            // Check that activity is launched and placed correctly.
            waitAndAssertActivityStateOnDisplay(componentName, STATE_RESUMED, displayId,
                    "Test activity must be on top");
            final int frontRootTaskId = mWmState.getFrontRootTaskId(displayId);
            final Task firstFrontRootTask = mWmState.getRootTask(frontRootTaskId);
            assertEquals("Activity launched on secondary display must be resumed",
                    getActivityName(componentName), firstFrontRootTask.getResumedActivity());
        } finally {
            virtualDisplay.release();
        }

    }

    @Test
    public void testLaunchPendingIntentActivity() throws Exception {
        final DisplayContent displayContent = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        // Activity should be launched on primary display by default.
        getPendingIntentActivity(TEST_ACTIVITY).send();
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, getMainDisplayId(),
                "Activity launched on main display assigned to the user and on top");

        final int resultCode = 1;
        // Activity should be launched on target display according to the caller context.
        final Context displayContext =
                mContext.createDisplayContext(mDm.getDisplay(displayContent.mId));
        getPendingIntentActivity(TOP_ACTIVITY).send(displayContext, resultCode, null /* intent */);
        waitAndAssertResumedAndFocusedActivityOnDisplay(TOP_ACTIVITY, displayContent.mId,
                "Activity launched on secondary display and on top");

        // Activity should be brought to front on the same display if it already existed.
        getPendingIntentActivity(TEST_ACTIVITY).send(displayContext, resultCode, null /* intent */);
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, getMainDisplayId(),
                "Activity launched on main display assigned to the user and on top");

        mayLaunchHomeActivityForCar();
        // Activity should be moved to target display.
        final ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchDisplayId(displayContent.mId);
        getPendingIntentActivity(TEST_ACTIVITY).send(mContext, resultCode, null /* intent */,
                null /* onFinished */, null /* handler */, null /* requiredPermission */,
                options.toBundle());
        waitAndAssertResumedAndFocusedActivityOnDisplay(TEST_ACTIVITY, displayContent.mId,
                "Activity launched on secondary display and on top");
    }

    @Test
    public void testLaunchActivityClearTask() {
        assertBroughtExistingTaskToAnotherDisplay(FLAG_ACTIVITY_CLEAR_TASK, LAUNCHING_ACTIVITY);
    }

    @Test
    public void testLaunchActivityClearTop() {
        assertBroughtExistingTaskToAnotherDisplay(FLAG_ACTIVITY_CLEAR_TOP, LAUNCHING_ACTIVITY);
    }

    @Test
    public void testLaunchActivitySingleTop() {
        assertBroughtExistingTaskToAnotherDisplay(FLAG_ACTIVITY_SINGLE_TOP, TEST_ACTIVITY);
    }

    @Test
    public void testLaunchActivitySingleTopOnNewDisplay() {
        launchActivity(SINGLE_TOP_ACTIVITY);
        waitAndAssertResumedAndFocusedActivityOnDisplay(SINGLE_TOP_ACTIVITY, getMainDisplayId(),
                "Activity launched on main display assigned to the user and on top");
        final int taskId = mWmState.getTaskByActivity(SINGLE_TOP_ACTIVITY).getTaskId();

        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        mayLaunchHomeActivityForCar();
        // Launch activity on new secondary display.
        getLaunchActivityBuilder()
                .setUseInstrumentation()
                .setTargetActivity(SINGLE_TOP_ACTIVITY)
                .allowMultipleInstances(false)
                .setDisplayId(newDisplay.mId).execute();

        waitAndAssertResumedAndFocusedActivityOnDisplay(SINGLE_TOP_ACTIVITY, newDisplay.mId,
                "Activity launched on secondary display must be on top");

        final int taskId2 = mWmState.getTaskByActivity(SINGLE_TOP_ACTIVITY).getTaskId();
        assertEquals("Activity must be in the same task.", taskId, taskId2);
        assertEquals("Activity is the only member of its task", 1,
                mWmState.getActivityCountInTask(taskId2, null));
    }

    /**
     * This test case tests the behavior that a fullscreen activity was started on top of the
     * no-history activity from main display assigned to the user while sleeping. The no-history
     * activity from the external display should not be finished.
     */
    @Test
    public void testLaunchNoHistoryActivityOnNewDisplay() {
        launchActivity(NO_HISTORY_ACTIVITY);
        waitAndAssertResumedAndFocusedActivityOnDisplay(NO_HISTORY_ACTIVITY, getMainDisplayId(),
                "Activity launched on main display assigned to the user and on top");

        final int taskId = mWmState.getTaskByActivity(NO_HISTORY_ACTIVITY).getTaskId();

        final PrimaryDisplayStateSession displayStateSession =
                mObjectTracker.manage(new PrimaryDisplayStateSession());

        // Create new virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        launchActivityOnDisplay(NO_HISTORY_ACTIVITY2, newDisplay.mId);

        // Check that the activity is resumed on the external display
        waitAndAssertActivityStateOnDisplay(NO_HISTORY_ACTIVITY2, STATE_RESUMED, newDisplay.mId,
                "Activity launched on external display must be resumed");
        final int taskId2 = mWmState.getTaskByActivity(NO_HISTORY_ACTIVITY2).getTaskId();

        displayStateSession.turnScreenOff();
        launchActivityOnDisplay(SHOW_WHEN_LOCKED_ACTIVITY, getMainDisplayId());

        assertNotEquals("Activity must not be in the same task.", taskId, taskId2);
        assertEquals("No-history activity is the member of its task", 1,
                mWmState.getActivityCountInTask(taskId2, NO_HISTORY_ACTIVITY2));
        assertFalse("No-history activity should not be finished.",
                mWmState.hasActivityState(NO_HISTORY_ACTIVITY2, STATE_DESTROYED));
    }

    /**
     * Tests that an activity cannot be launched on a display that cannot host tasks.
     */
    @RequiresFlagsEnabled(FLAG_ENABLE_DISPLAY_CONTENT_MODE_MANAGEMENT)
    @ApiTest(apis = {
            "android.app.ActivityOptions#setLaunchDisplayId",
            "android.app.ActivityManager#isActivityStartAllowedOnDisplay"
    })
    @Test
    public void testLaunchActivityOnDisplayCannotHostTasks() {
        final MirrorBuiltInDisplaySession mirrorSession = createMirrorBuiltInDisplaySession();
        // Enable external display mirroring setting.
        mirrorSession.set(1);

        // Create a simulated display that allows content mode switch. It should be unable to host
        // tasks as the external display mirroring has been enabled.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .setAllowContentModeSwitch(true)
                .setDisplayImePolicy(DISPLAY_IME_POLICY_LOCAL)
                .createDisplay();

        // Verify that the display is allowed to switch content mode. If not, it means the system
        // doesn't support the feature and the test isn't meaningful.
        Display display = mDm.getDisplay(newDisplay.mId);
        assumeTrue(
                display != null
                        && (display.getFlags() & Display.FLAG_ALLOWS_CONTENT_MODE_SWITCH) != 0);

        final ActivityManager activityManager =
                mTargetContext.getSystemService(ActivityManager.class);
        final Intent intent = new Intent(Intent.ACTION_VIEW).setComponent(TEST_ACTIVITY);
        mWmState.waitAndAssert(state ->
                !activityManager.isActivityStartAllowedOnDisplay(mTargetContext, newDisplay.mId,
                        intent),
                "The activity should not be allowed to launch on the secondary display");

        try {
            final String launchCommand = "am start -n " + getActivityName(TEST_ACTIVITY)
                    + " --display " + newDisplay.mId + " --user " + mContext.getUserId();
            executeShellCommand(launchCommand);
        } catch (AssertionError e) {
            // Expected
        }

        assertFalse("The activity should not be launched on the secondary display",
                mWmState.hasActivityInDisplay(newDisplay.mId, TEST_ACTIVITY));
    }

    /**
     * Verifying that the activities launched on the different displays are returned in the list of
     * running Tasks and the Tasks are associated to the corresponding target display id.
     */
    @Test
    @ApiTest(apis = {"android.app.TaskInfo#getDisplayId"})
    public void testRunningTasksOnMultipleDisplays() {
        final DisplayContent secondaryDisplay =
                createManagedVirtualDisplaySession().createDisplay();
        final ActivityManager activityManager =
                mTargetContext.getSystemService(ActivityManager.class);
        try {
            // start TEST_ACTIVITY on the default display.
            launchActivity(TEST_ACTIVITY);
            // start SECOND_ACTIVITY on the secondary display.
            launchActivityOnDisplay(SECOND_ACTIVITY, secondaryDisplay.mId);

            final List<ActivityManager.RunningTaskInfo> runningTaskList =
                    SystemUtil.runWithShellPermissionIdentity(
                            () -> activityManager.getRunningTasks(20),
                            android.Manifest.permission.REAL_GET_TASKS);
            final TaskInfo taskInfoTest = getTaskInfo(runningTaskList, TEST_ACTIVITY);
            final TaskInfo taskInfoSecond = getTaskInfo(runningTaskList, SECOND_ACTIVITY);
            assertThat(taskInfoTest).isNotNull();
            assertThat(taskInfoSecond).isNotNull();

            // The tasks are running on the corresponding target display
            assertThat(taskInfoTest.getDisplayId()).isEqualTo(getMainDisplayId());
            assertThat(taskInfoSecond.getDisplayId()).isEqualTo(secondaryDisplay.mId);
        } finally {
            // Manually finish the activities to ensure transitions settle before teardown
            activityManager.getAppTasks().forEach(ActivityManager.AppTask::finishAndRemoveTask);
            mWmState.waitForAppTransitionIdleOnDisplay(secondaryDisplay.mId);
            mWmState.waitForAppTransitionIdleOnDisplay(getMainDisplayId());
        }
    }

    private <T extends TaskInfo> TaskInfo getTaskInfo(
            List<T> taskList, ComponentName activityComponentName) {
        for (TaskInfo ti : taskList) {
            if (ti.baseActivity != null && ti.baseActivity.equals(activityComponentName)) {
                return ti;
            }
        }
        return null;
    }

    private void assertBroughtExistingTaskToAnotherDisplay(int flags, ComponentName topActivity) {
        // Start TEST_ACTIVITY on top of LAUNCHING_ACTIVITY within the same task
        getLaunchActivityBuilder().setTargetActivity(TEST_ACTIVITY).execute();

        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setSimulateDisplay(true)
                .createDisplay();

        mayLaunchHomeActivityForCar();
        // Start LAUNCHING_ACTIVITY on secondary display with target flags, verify the task
        // be reparented to secondary display
        getLaunchActivityBuilder()
                .setUseInstrumentation()
                .setTargetActivity(LAUNCHING_ACTIVITY)
                .setIntentFlags(flags)
                .allowMultipleInstances(false)
                .setDisplayId(newDisplay.mId).execute();
        waitAndAssertResumedAndFocusedActivityOnDisplay(topActivity, newDisplay.mId,
                "Activity launched on secondary display and on top");
    }

    private void mayLaunchHomeActivityForCar() {
        if (isCar()) {
            // CarLauncher has a TaskView, and which launches the embedded task when it becomes
            // visible and this can disrupt the top focused state of the test activity.
            // So we'd like to make Home visible in advance to prevent that.
            launchHomeActivity();
        }
    }

    private PendingIntent getPendingIntentActivity(ComponentName activity) {
        final Intent intent = new Intent();
        intent.setClassName(activity.getPackageName(), activity.getClassName());
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ActivityOptions options = ActivityOptions.makeBasic()
                .setPendingIntentCreatorBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        return PendingIntent.getActivity(mContext, 1 /* requestCode */, intent,
                PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE,
                options.toBundle());
    }

    public static class ImmediateLaunchTestActivity extends Activity {}
}
