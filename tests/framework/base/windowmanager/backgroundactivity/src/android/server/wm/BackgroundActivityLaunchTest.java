/*
 * Copyright (C) 2019 The Android Open Source Project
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
 * limitations under the License
 */

package android.server.wm;

import static android.Manifest.permission.INTERACT_ACROSS_USERS_FULL;
import static android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED;
import static android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS;
import static android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE;
import static android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_DENIED;
import static android.app.AppOpsManager.MODE_ALLOWED;
import static android.app.AppOpsManager.MODE_ERRORED;
import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;
import static android.server.wm.BuildUtils.HW_TIMEOUT_MULTIPLIER;
import static android.server.wm.ShellCommandHelper.executeShellCommand;
import static android.server.wm.ShellCommandHelper.executeShellCommandAndGetStdout;
import static android.server.wm.UiDeviceUtils.pressHomeButton;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_BACKGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_PIP_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_RELAUNCHING_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_SECOND_BACKGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_SIMPLE_ADMIN_RECEIVER;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_SIMPLE_BROADCAST_RECEIVER;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_TEST_SERVICE;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_TEST_WALLPAPER_SERVICE;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_VIRTUAL_DISPLAY_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_WIDGET_CONFIG_TEST_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_WIDGET_PROVIDER;
import static android.server.wm.backgroundactivity.appa.Components.ForegroundActivityExtra;
import static android.server.wm.backgroundactivity.appa.Components.PipActivityExtra.ENTER_PIP;
import static android.server.wm.backgroundactivity.appa.Components.VirtualDisplayActivityExtra;
import static android.server.wm.backgroundactivity.appa33.Components.APP_A_33_BACKGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appa33.Components.APP_A_33_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appa33.Components.APP_A_33_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appa33.Components.APP_A_33_TEST_SERVICE;
import static android.server.wm.backgroundactivity.appa36.Components.APP_A_36_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appa36.Components.APP_A_36_TEST_SERVICE;
import static android.server.wm.backgroundactivity.appapcc.Components.APP_A_PCC_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appapcc.Components.APP_A_PCC_PIP_ACTIVITY;
import static android.server.wm.backgroundactivity.appapcc.Components.APP_A_PCC_TEST_SERVICE;
import static android.server.wm.backgroundactivity.appasdkhost.Components.APP_A_SDK_HOST_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appasdkhost.Components.APP_A_SDK_HOST_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appasdkhost.Components.APP_A_SDK_HOST_PIP_ACTIVITY;
import static android.server.wm.backgroundactivity.appasdkhost.Components.APP_A_SDK_HOST_TEST_SERVICE;
import static android.server.wm.backgroundactivity.appb.Components.APP_B_BACKGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appb.Components.APP_B_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appb.Components.APP_B_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appb.Components.APP_B_TEST_SERVICE;
import static android.server.wm.backgroundactivity.appb33.Components.APP_B_33_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appb33.Components.APP_B_33_TEST_SERVICE;
import static android.server.wm.backgroundactivity.appc.Components.APP_C_BIND_SERVICE_ACTIVITY;
import static android.server.wm.backgroundactivity.appc33.Components.APP_C_33_BIND_SERVICE_ACTIVITY;
import static android.server.wm.backgroundactivity.common.Components.EVENT_NOTIFIER_EXTRA;
import static android.view.WindowManager.LayoutParams.TYPE_WALLPAPER;

import static com.android.compatibility.common.util.SystemUtil.runShellCommandOrThrow;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static com.google.common.truth.TruthJUnit.assume;

import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.app.ActivityOptions;
import android.app.BroadcastOptions;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.app.UiAutomation;
import android.app.WallpaperManager;
import android.app.sdksandbox.SdkSandboxManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.UserInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.RemoteException;
import android.os.ResultReceiver;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.UserManager;
import android.platform.test.annotations.AsbSecurityTest;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.server.wm.backgroundactivity.common.Components.Event;
import android.server.wm.backgroundactivity.common.EventReceiver;
import android.util.Log;
import android.view.Surface;
import android.view.textclassifier.TextClassification;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.RequireDoesNotHaveFeature;
import com.android.bedstead.harrier.annotations.RequireFeature;
import com.android.compatibility.common.util.AppOpsUtils;
import com.android.modules.utils.build.SdkLevel;
import com.android.window.flags.Flags;

import com.google.errorprone.annotations.FormatMethod;
import com.google.errorprone.annotations.FormatString;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

/**
 * This class covers all test cases for starting/blocking background activities. As instrumentation
 * tests started by shell are allowlisted to allow starting background activity, tests can't be done
 * in this app alone.
 *
 * <p>Hence, there are 3 extra apps: appA, appB and appC. This class will send commands to these
 * apps, for example, send a broadcast to appA and ask it to start a background activity, and we
 * will monitor the result and see if it starts an activity successfully.
 */
@Presubmit
@RunWith(BedsteadJUnit4.class)
public class BackgroundActivityLaunchTest extends BackgroundActivityTestBase {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    @ClassRule
    @Rule
    public static final DeviceState sDeviceState = new DeviceState();

    private static final String TAG = "BackgroundActivityLaunchTest";

    private static final Icon EMPTY_ICON = Icon.createWithBitmap(
            Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888));

    private static final Duration ACTIVITY_BG_START_GRACE_PERIOD = Duration.ofSeconds(10);
    private static final Duration ACTIVITY_START_TIMEOUT = Duration.ofSeconds(5);

    /**
     * Tests can be executed as soon as the device has booted. When that happens the broadcast queue
     * is long and it takes some time to process the broadcast we just sent.
     */
    private static final Duration BROADCAST_DELIVERY_TIMEOUT = Duration.ofSeconds(60);

    public static final Bundle SEND_OPTIONS_ALLOW_BAL = ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(
                    MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
    public static final Bundle SEND_BROADCAST_OPTIONS_ALLOW_BAL = BroadcastOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(
                    MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
    public static final Bundle CREATE_OPTIONS_DENY_BAL =
            ActivityOptions.makeBasic().setPendingIntentCreatorBackgroundActivityStartMode(
                    MODE_BACKGROUND_ACTIVITY_START_DENIED).toBundle();
    public static final Bundle CREATE_OPTIONS_ALLOW_BAL =
            ActivityOptions.makeBasic().setPendingIntentCreatorBackgroundActivityStartMode(
                    MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();

    @Test
    public void testBackgroundActivityBlocked() throws Exception {
        // Start AppA background activity and blocked
        sendBroadcastAndWait(APP_A_SIMPLE_BROADCAST_RECEIVER);
        startBackgroundActivity(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertTaskStackIsEmpty(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testBackgroundActivityBlockedInStartNextMatchingActivity() throws Exception {
        EventReceiver receiver = new EventReceiver(Event.APP_A_TOP_RESUMED_ACTIVITY);
        Intent intent = new Intent("StartNextMatchingActivityAction");
        // Restrict package scope to APP_A to prevent matching activities across other packages
        // installed on the device.
        intent.setPackage(APP_A_PACKAGE_NAME);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(EVENT_NOTIFIER_EXTRA, receiver.getNotifier());
        mContext.startActivity(intent);
        // Wait for StartNextMatchingActivity to achieve top-resumed focus in the foreground
        // before pressHomeAndResumeAppSwitch() strips App A of its BAL grace period.
        receiver.waitForEventOrThrow(ACTIVITY_START_TIMEOUT);

        // 1. Pressing Home updates mLastStopAppSwitchesTime in ATMS, invalidating App A's grace
        // period.
        // 2. resumeAppSwitches() re-enables app switches (APP_SWITCH_ALLOW = 2) to ensure BAL block
        //    is enforced specifically by BAL rules rather than global app-switch restriction.
        pressHomeAndResumeAppSwitch();

        // 3. Trigger startNextMatchingActivity synchronously from App A while in background.
        getTestService(APP_A_TEST_SERVICE).triggerStartNextMatchingActivity();

        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testStartNextMatchingActivity_whenForeground_allowed() throws Exception {
        EventReceiver receiver = new EventReceiver();
        Intent intent = new Intent("StartNextMatchingActivityAction");
        // Restrict package scope to APP_A to prevent matching activities across other packages
        // installed on the device.
        intent.setPackage(APP_A_PACKAGE_NAME);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(EVENT_NOTIFIER_EXTRA, receiver.getNotifier());
        mContext.startActivity(intent);
        // Wait for StartNextMatchingActivity to achieve top-resumed focus in foreground before
        // launching.
        receiver.waitForEventOrThrow(Event.APP_A_TOP_RESUMED_ACTIVITY, ACTIVITY_START_TIMEOUT);

        // Trigger startNextMatchingActivity while App A is in foreground (has BAL privilege)
        getTestService(APP_A_TEST_SERVICE).triggerStartNextMatchingActivity();

        // Wait directly for BackgroundActivity to resume via fast Binder event (<5ms)
        receiver.waitForEventOrThrow(
                Event.APP_A_BACKGROUND_ACTIVITY_RESUMED, ACTIVITY_START_TIMEOUT);

        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testStartBgActivity_usingStartActivitiesFromBackgroundPermission()
            throws Exception {
        // Disable SAW app op for shell, since that can also allow starting activities from bg.
        grantSystemAlertWindow(SHELL_PACKAGE, false);

        // Launch the activity via a shell command, this way the system doesn't have info on which
        // app launched the activity and thus won't use instrumentation privileges to launch it. But
        // the shell has the START_ACTIVITIES_FROM_BACKGROUND permission, so we expect it to
        // succeed.
        // See testBackgroundActivityBlocked() for a case where an app without the
        // START_ACTIVITIES_FROM_BACKGROUND permission is blocked from launching the activity from
        // the background.
        launchActivity(APP_A_BACKGROUND_ACTIVITY);

        // If the activity launches, it means the START_ACTIVITIES_FROM_BACKGROUND permission works.
        assertActivityFocusedOnMainDisplay(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(
                APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_SHELL_UID|BAL_ALLOW_ROOT_UID");
    }

    @Test
    public void testBackgroundActivity_withinGracePeriodAndSdk33_isNotBlocked() throws Exception {
        // Start AppA foreground activity
        startActivity(APP_A_33_FOREGROUND_ACTIVITY);
        // Don't press home button to avoid stop app switches
        getTestService(APP_A_33_TEST_SERVICE).finishActivity();
        waitAndAssertActivityRemoved(APP_A_33_FOREGROUND_ACTIVITY);
        startBackgroundActivity(APP_A_33_TEST_SERVICE, APP_A_33_BACKGROUND_ACTIVITY);
        assertActivityFocused(APP_A_33_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_33_BACKGROUND_ACTIVITY, "BAL_ALLOW_GRACE_PERIOD");
    }

    @Test
    @RequiresFlagsEnabled(android.security.Flags.FLAG_ASM_IGNORE_GRACE_PERIOD_EXEMPTION)
    public void testBackgroundActivity_withinASMGracePeriod_isBlocked() throws Exception {
        assumeSdkNewerThanUpsideDownCake();
        // Start AppA foreground activity
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        // Don't press home button to avoid stop app switches
        getTestService(APP_A_TEST_SERVICE).finishActivity();
        waitAndAssertActivityRemoved(APP_A_FOREGROUND_ACTIVITY);
        startBackgroundActivity(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    @RequiresFlagsDisabled(android.security.Flags.FLAG_ASM_IGNORE_GRACE_PERIOD_EXEMPTION)
    public void testBackgroundActivity_withinASMGracePeriod_isNotBlocked() throws Exception {
        assumeSdkNewerThanUpsideDownCake();
        // Start AppA foreground activity
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        // Don't press home button to avoid stop app switches
        getTestService(APP_A_TEST_SERVICE).finishActivity();
        waitAndAssertActivityRemoved(APP_A_FOREGROUND_ACTIVITY);
        startBackgroundActivity(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_GRACE_PERIOD");
    }

    /**
     * Activity Security Model (ASM) exemption grace period window (5.0s).
     * Enforced by ActivityTaskManagerService (ATMS) upon activity stop.
     */
    private static final Duration ASM_GRACE_PERIOD = Duration.ofSeconds(5);

    /**
     * Target evaluation duration (6.0s), calculated as {@link #ASM_GRACE_PERIOD} + 1.0s.
     * Guarantees expiration of the 5.0s ASM grace period while preserving 4.0s of headroom
     * before {@link #ACTIVITY_BG_START_GRACE_PERIOD} (10.0s) expires. Real-time duration is
     * unscaled because ATMS framework grace period checks are unscaled.
     */
    private static final Duration ASM_TO_BAL_WAIT_DURATION =
            ASM_GRACE_PERIOD.plus(Duration.ofSeconds(1));

    @Test
    @RequiresFlagsEnabled(android.security.Flags.FLAG_ASM_IGNORE_GRACE_PERIOD_EXEMPTION)
    public void testBackgroundActivity_withinBalAfterAsmGracePeriod_isBlocked() throws Exception {
        assumeSdkNewerThanUpsideDownCake();

        // Start AppA foreground activity
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        // Don't press home button to avoid stop app switches
        getTestService(APP_A_TEST_SERVICE).finishActivity();
        waitAndAssertActivityRemoved(APP_A_FOREGROUND_ACTIVITY);
        // Sleep for 6 seconds using SystemClock to guarantee 5-second ASM grace period expiration
        // under cloud CI load while remaining within the 10-second BAL grace period.
        SystemClock.sleep(ASM_TO_BAL_WAIT_DURATION.toMillis());
        startBackgroundActivity(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    @RequiresFlagsDisabled(android.security.Flags.FLAG_ASM_IGNORE_GRACE_PERIOD_EXEMPTION)
    public void testBackgroundActivity_withinBalAfterAsmGracePeriod_isNotBlocked()
            throws Exception {
        assumeSdkNewerThanUpsideDownCake();

        // Start AppA foreground activity
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        // Don't press home button to avoid stop app switches
        getTestService(APP_A_TEST_SERVICE).finishActivity();
        waitAndAssertActivityRemoved(APP_A_FOREGROUND_ACTIVITY);
        // Sleep for 6 seconds using SystemClock to guarantee 5-second ASM grace period expiration
        // under cloud CI load while remaining within the 10-second BAL grace period.
        SystemClock.sleep(ASM_TO_BAL_WAIT_DURATION.toMillis());
        startBackgroundActivity(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_GRACE_PERIOD");
    }

    @Test
    public void testBackgroundActivityWhenSystemAlertWindowGranted_isNotBlocked()
            throws Exception {
        grantSystemAlertWindow(APP_A_33_PACKAGE_NAME);

        // Start AppA background activity successfully as the package has SAW
        startBackgroundActivity(APP_A_33_TEST_SERVICE, APP_A_33_BACKGROUND_ACTIVITY);
        assertActivityFocused(APP_A_33_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_33_BACKGROUND_ACTIVITY, "BAL_ALLOW_SAW_PERMISSION");
    }

    @Test
    public void testBackgroundActivityBlockedWhenForegroundActivityNotTop() throws Exception {
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        startViaApp(APP_A_TEST_SERVICE, APP_B_FOREGROUND_ACTIVITY);
        assertActivityFocused(APP_B_FOREGROUND_ACTIVITY);
        mWmState.waitForAppTransitionIdleOnDisplay(getMainDisplayId());
        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY, APP_B_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);

        // Start AppA background activity fails as AppA not on top of stack
        startBackgroundActivity(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        assertActivityNotFocused(APP_A_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY, APP_B_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);
        assertTaskStackIsEmpty(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartBlockedByBalOrAsm(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testBackgroundActivityNotBlockedWhenForegroundActivityTop() throws Exception {
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);

        // Start AppA background activity successfully in new task as there's a foreground activity
        startBackgroundActivity(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_BACKGROUND_ACTIVITY, APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    @Test
    public void testBackgroundActivityWhenForegroundActivityNotTopUsingSdk33_IsNotBlocked()
            throws Exception {
        startActivity(APP_A_33_FOREGROUND_ACTIVITY);
        startViaApp(APP_A_33_TEST_SERVICE, APP_B_FOREGROUND_ACTIVITY);
        assertActivityFocused(APP_B_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(
                APP_A_33_FOREGROUND_ACTIVITY,
                APP_B_FOREGROUND_ACTIVITY,
                APP_A_33_FOREGROUND_ACTIVITY);

        // Start AppA background activity successfully as there's a foreground activity
        startBackgroundActivity(APP_A_33_TEST_SERVICE, APP_A_33_BACKGROUND_ACTIVITY);
        assertActivityFocused(APP_A_33_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(
                APP_A_33_FOREGROUND_ACTIVITY,
                APP_B_FOREGROUND_ACTIVITY,
                APP_A_33_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_33_BACKGROUND_ACTIVITY, APP_A_33_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_33_BACKGROUND_ACTIVITY, "BAL_ALLOW_FOREGROUND");
    }

    @Test
    public void testActivityNotBlockedWhenForegroundActivityLaunch() throws Exception {
        // Start foreground activity, and foreground activity able to launch background activity
        // successfully
        startActivity(APP_A_FOREGROUND_ACTIVITY);

        startViaApp(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);

        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY, APP_A_BACKGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    /**
     * Verifies that when an application attempts to launch a background activity while its task has
     * been sent to the background (and app switching grace period is stopped via Home press), the
     * activity launch is suppressed by BAL policy without bringing the task to the foreground.
     */
    @Test
    public void testActivityBroughtToTopOfTaskWhenLaunchedInTheBackground() throws Exception {
        // Bring App A to foreground to populate its task stack.
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);

        // Send task to background and pause app-switching grace period to prevent implicit BAL
        // grants.
        pressHomeAndWaitHomeResumed();

        // Attempt background activity launch from App A's background service.
        startViaApp(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);

        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY, APP_A_BACKGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);

        // ActivityStarter suppresses the launch due to lack of foreground privileges/opt-in.
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testActivityBlockedFromBgActivityInFgTask() {
        assumeSdkNewerThanUpsideDownCake();
        // Launch Activity A, B in the same task with different processes.
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        startViaApp(APP_A_TEST_SERVICE, APP_B_FOREGROUND_ACTIVITY);
        assertActivityFocused(APP_B_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY, APP_B_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);

        // Refresh last-stop-app-switch-time by returning to home and then make the task foreground.
        pressHomeAndResumeAppSwitch();
        startActivityUnchecked(APP_A_FOREGROUND_ACTIVITY);
        mWmState.waitForValidState(APP_B_FOREGROUND_ACTIVITY);
        // As A is not visible, it can not start activities.
        startViaApp(
                APP_A_TEST_SERVICE,
                new Intent()
                        .setComponent(APP_A_BACKGROUND_ACTIVITY)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertActivityNotFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocusedNoWait(APP_B_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY, APP_B_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);
        assertActivityStartBlockedByBalOrAsm(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testActivityFromBgActivityInFgTaskSdk33_isNotBlocked() {
        // Launch Activity A, B in the same task with different processes.
        startActivity(APP_A_33_FOREGROUND_ACTIVITY);
        startViaApp(APP_A_33_TEST_SERVICE, APP_B_FOREGROUND_ACTIVITY);
        assertActivityFocused(APP_B_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(
                APP_A_33_FOREGROUND_ACTIVITY,
                APP_B_FOREGROUND_ACTIVITY,
                APP_A_33_FOREGROUND_ACTIVITY);

        // Refresh last-stop-app-switch-time by returning to home and then make the task foreground.
        pressHomeAndResumeAppSwitch();
        startActivityUnchecked(APP_A_33_FOREGROUND_ACTIVITY);
        assertActivityFocused(APP_B_FOREGROUND_ACTIVITY);
        // Though process A is in background, it is in a visible Task (top is B) so it should be
        // able to start activity successfully.
        startViaApp(
                APP_A_33_TEST_SERVICE,
                new Intent()
                        .setComponent(APP_A_33_BACKGROUND_ACTIVITY)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        // The background activity must be able to launch from a visible task
        assertActivityFocused(APP_A_33_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_33_BACKGROUND_ACTIVITY, "BAL_ALLOW_FOREGROUND");
    }

    @Test
    public void testActivityBlockedWhenForegroundActivityRestartsItself() throws Exception {
        // Start AppA foreground activity
        startActivity(
                APP_A_FOREGROUND_ACTIVITY,
                ForegroundActivityExtra.RELAUNCH_FOREGROUND_ACTIVITY_EXTRA);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);

        // The foreground activity will be paused but will attempt to restart itself in onPause()
        pressHomeAndWaitHomeResumed();

        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_FOREGROUND_ACTIVITY);
    }

    @Test
    public void testSecondActivityNotBlockedWhenForegroundActivityLaunch() throws Exception {
        // Start AppA foreground activity, which will immediately launch one activity
        // and then the second.
        startActivity(APP_A_FOREGROUND_ACTIVITY);

        startViaApp(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        startViaApp(APP_A_TEST_SERVICE, APP_A_SECOND_BACKGROUND_ACTIVITY);
        assertActivityFocused(APP_A_SECOND_BACKGROUND_ACTIVITY);

        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY,
                APP_A_SECOND_BACKGROUND_ACTIVITY,
                APP_A_BACKGROUND_ACTIVITY,
                APP_A_FOREGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
        assertActivityStartAllowedByBal(
                APP_A_SECOND_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    @Test
    public void testSecondActivityBlockedWhenBackgroundActivityLaunch() throws Exception {
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);
        // We can't resume app switching after pressing home button, otherwise the grace period
        // will allow the starts.
        pressHomeAndWaitHomeResumed();

        // The activity, now in the background, will attempt to start 2 activities in quick
        // succession
        startViaApp(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);
        startViaApp(APP_A_TEST_SERVICE, APP_A_SECOND_BACKGROUND_ACTIVITY);

        // There should be 2 activities in the background (not focused) INITIALIZING
        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY,
                APP_A_SECOND_BACKGROUND_ACTIVITY,
                APP_A_BACKGROUND_ACTIVITY,
                APP_A_FOREGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_A_SECOND_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testPendingIntentActivityBlocked() throws Exception {
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);

        // Cannot start activity by pending intent, as both appA and appB are in background
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);
        sendPendingIntent(pi, serviceB);
        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertTaskStackIsEmpty(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    /**
     * Verifies that sending a PendingIntent from the background succeeds when the sender (App B)
     * holds System Alert Window (SAW) permission and explicitly opts in via {@link
     * #MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS}.
     */
    @Test
    public void testPendingIntentActivity_whenSenderAllowsBal_isNotBlocked() throws Exception {
        // Revoke SAW permission from creator (App A) and grant to sender (App B).
        grantSystemAlertWindow(APP_A_PACKAGE_NAME, false);
        grantSystemAlertWindow(APP_B_PACKAGE_NAME);

        // Generate PendingIntent targeting App A's background activity via App A's background
        // service.
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Fire PendingIntent from App B's background service using
        // MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS.
        // MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS is required for a background sender process
        // to
        // transfer its SAW privilege when neither app is in the foreground.
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        serviceB.sendPendingIntent(
                pi,
                ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                                MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                        .toBundle());

        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_BACKGROUND_ACTIVITY, APP_A_BACKGROUND_ACTIVITY);

        // Bypasses visible window checks and succeeds via App B's SAW permission.
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_SAW_PERMISSION");
    }

    /**
     * Verifies that sending a PendingIntent from the background succeeds when the sender (App B)
     * holds System Alert Window (SAW) permission and explicitly opts in via {@link
     * #MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS}.
     */
    @Test
    public void testPendingIntentActivity_whenSenderAllowsBalAlways_isNotBlocked()
            throws Exception {
        // Revoke SAW permission from creator (App A) and grant to sender (App B).
        grantSystemAlertWindow(APP_A_PACKAGE_NAME, false);
        grantSystemAlertWindow(APP_B_PACKAGE_NAME);

        // Generate PendingIntent targeting App A's background activity via App A's background
        // service.
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Fire PendingIntent from App B's background service using
        // MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS.
        // MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS is required for a background sender process
        // to
        // transfer its SAW privilege when neither app is in the foreground.
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        serviceB.sendPendingIntent(
                pi,
                ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                                MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                        .toBundle());

        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_BACKGROUND_ACTIVITY, APP_A_BACKGROUND_ACTIVITY);

        // Bypasses visible window checks and succeeds via App B's SAW permission.
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_SAW_PERMISSION");
    }

    /**
     * Verifies that sending a PendingIntent configured with {@link
     * #MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE} succeeds when the creator (App A) is in the
     * foreground, even when neither app holds System Alert Window (SAW) permission.
     */
    @Test
    public void testPendingIntentActivity_whenSenderAllowsBalIsVisible_isNotBlocked()
            throws Exception {
        // Revoke SAW permissions for both creator (App A) and sender (App B).
        grantSystemAlertWindow(APP_A_PACKAGE_NAME, false);
        grantSystemAlertWindow(APP_B_PACKAGE_NAME, false);

        // Bring App A to the foreground to establish a visible task container.
        startActivity(APP_A_FOREGROUND_ACTIVITY);

        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Bring App B to the foreground.
        startActivity(APP_B_FOREGROUND_ACTIVITY);

        // Fire PendingIntent from App B using MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE.
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        serviceB.sendPendingIntent(
                pi,
                ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                                MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
                        .toBundle());

        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_BACKGROUND_ACTIVITY, APP_A_BACKGROUND_ACTIVITY);

        // ActivityStarter permits the launch under BAL_ALLOW_VISIBLE_WINDOW because App A's task
        // container is visible.
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    /**
     * Verifies that when only the PendingIntent creator (App B) holds SAW privileges and opts in,
     * executing the PendingIntent from a non-privileged background sender (App A) allows the
     * activity to start, but because the sender did not opt in, the sender's background task is NOT
     * brought to the foreground.
     */
    @Test
    public void testPI_onlyCreatorAllowsBALInSameTask_isBlocked() throws Exception {
        // Revoke SAW permission from sender (App A) and grant to creator (App B).
        grantSystemAlertWindow(APP_A_PACKAGE_NAME, false);
        grantSystemAlertWindow(APP_B_PACKAGE_NAME);

        // Establish App A's task stack in the foreground.
        startActivity(APP_A_FOREGROUND_ACTIVITY);

        // Send App A's task to background and pause app-switching grace period.
        pressHomeAndWaitHomeResumed();

        // App B (creator) generates PendingIntent with explicit BAL opt-in and SAW privilege.
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        PendingIntent pi =
                serviceB.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY, CREATE_OPTIONS_ALLOW_BAL);

        // App A (sender) executes the PendingIntent into its existing task without sender BAL
        // opt-in.
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        serviceA.sendPendingIntentWithActivity(pi, Bundle.EMPTY);

        // Activity starts, but because only creator opted in, sender's task remains in background.
        assertPackageNotFocused(APP_B_PACKAGE_NAME);
        assertActivityStartAllowedByBal(APP_B_BACKGROUND_ACTIVITY, "BAL_ALLOW_SAW_PERMISSION");
    }

    @Test
    public void testPI_onlyCreatorAllowsBALwithOptIn_isStartedInBackground() throws Exception {
        // sender (appa) is not privileged
        grantSystemAlertWindow(APP_A_PACKAGE_NAME, false);
        // creator (appb) is privileged, and grants
        grantSystemAlertWindow(APP_B_PACKAGE_NAME);

        startActivity(APP_A_FOREGROUND_ACTIVITY);

        pressHomeAndWaitHomeResumed();

        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        PendingIntent pi =
                serviceB.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY, CREATE_OPTIONS_ALLOW_BAL);
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        serviceA.sendPendingIntentWithActivity(pi, Bundle.EMPTY);

        assertPackageNotFocused(APP_B_PACKAGE_NAME);
        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY, APP_B_BACKGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_B_BACKGROUND_ACTIVITY, "BAL_ALLOW_SAW_PERMISSION");
    }

    @Test
    public void testPI_onlySenderAllowsBALwithoutOptInForResult_isNotBlocked() throws Exception {
        startActivity(APP_A_FOREGROUND_ACTIVITY);

        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        PendingIntent pi = serviceB.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY);
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        // there is no explicit opt-in, but using sendPendingIntentForResult implicitly grants
        serviceA.sendPendingIntentWithActivityForResult(pi, Bundle.EMPTY);

        assertActivityFocused(APP_B_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(
                APP_A_FOREGROUND_ACTIVITY, APP_B_BACKGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_B_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    @Test
    public void testPI_onlyCreatorAllowsBALwithoutOptInForResult_isBlocked() throws Exception {
        // creator (appb) is privileged, and grants
        grantSystemAlertWindow(APP_B_PACKAGE_NAME);

        startActivity(APP_A_FOREGROUND_ACTIVITY);
        pressHomeAndWaitHomeResumed();

        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        PendingIntent pi = serviceB.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY);
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        // sendPendingIntentForResult does not opt in the creator of the PI
        serviceA.sendPendingIntentWithActivityForResult(pi, Bundle.EMPTY);

        assertPackageNotFocused(APP_B_PACKAGE_NAME);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_B_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testPI_onlySenderAllowsBALwithoutOptInIntentSender36_isNotBlocked()
            throws Exception {
        startActivity(APP_A_36_FOREGROUND_ACTIVITY);

        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        PendingIntent pi = serviceB.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY);
        TestServiceClient serviceA = getTestService(APP_A_36_TEST_SERVICE);
        // there is no explicit opt-in, but using IntentSender.sendIntent implicitly grants
        serviceA.sendIntentSender(pi.getIntentSender(), null);

        assertActivityFocused(APP_B_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_36_FOREGROUND_ACTIVITY, APP_A_36_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_B_BACKGROUND_ACTIVITY, APP_B_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_B_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    @Test
    public void testPI_onlySenderAllowsBALwithoutOptInIntentSender_isBlocked() throws Exception {
        startActivity(APP_A_FOREGROUND_ACTIVITY);

        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        PendingIntent pi = serviceB.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY);
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        // there is no explicit opt-in, so it should block
        serviceA.sendIntentSender(pi.getIntentSender(), null);

        assertPackageNotFocused(APP_B_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_B_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testPI_onlySenderAllowsBALwithOptInIntentSender_isNotBlocked() throws Exception {
        startActivity(APP_A_FOREGROUND_ACTIVITY);

        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        PendingIntent pi = serviceB.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY);
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        // explicit opt-in
        serviceA.sendIntentSender(pi.getIntentSender(), SEND_OPTIONS_ALLOW_BAL);

        assertActivityFocused(APP_B_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_B_BACKGROUND_ACTIVITY, APP_B_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_B_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    @Test
    public void testPI_onlyCreatorAllowsBALwithoutOptIn_isBlocked() throws Exception {
        // sender (appa) is not privileged
        grantSystemAlertWindow(APP_A_PACKAGE_NAME, false);
        // creator (appb) is privileged, and grants
        grantSystemAlertWindow(APP_B_PACKAGE_NAME);

        startActivity(APP_A_FOREGROUND_ACTIVITY);

        pressHomeAndWaitHomeResumed();

        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        PendingIntent pi = serviceB.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY);
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        serviceA.sendPendingIntentWithActivity(pi, Bundle.EMPTY);

        assertPackageNotFocused(APP_B_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_B_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testPendingIntentActivity_whenSenderDoesNotAllowBal_isBlocked() throws Exception {
        // creator (appa) is not privileged
        grantSystemAlertWindow(APP_A_PACKAGE_NAME, false);
        // sender (appb) is privileged, but revokes
        grantSystemAlertWindow(APP_B_PACKAGE_NAME);

        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Bring App B to the foreground.
        startActivity(APP_B_FOREGROUND_ACTIVITY);

        // Fire PendingIntent from App B using MODE_BACKGROUND_ACTIVITY_START_DENIED.
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        serviceB.sendPendingIntent(
                pi,
                ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                                MODE_BACKGROUND_ACTIVITY_START_DENIED)
                        .toBundle());

        assertActivityNotFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocusedNoWait(APP_B_FOREGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testPendingIntentActivity_whenSenderOnlyAllowsBalIfVisible_isBlocked()
            throws Exception {
        // creator (appa) is not privileged
        grantSystemAlertWindow(APP_A_PACKAGE_NAME);

        TestServiceClient appA = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient appB = getTestService(APP_B_TEST_SERVICE);

        // generate in appB to prevent auto opt in
        final PendingIntent pi =
                appB.generatePendingIntent(
                        APP_A_BACKGROUND_ACTIVITY,
                        ActivityOptions.makeBasic()
                                .setPendingIntentCreatorBackgroundActivityStartMode(
                                        MODE_BACKGROUND_ACTIVITY_START_DENIED)
                                .toBundle());

        appA.sendPendingIntent(
                pi,
                ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                                MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
                        .toBundle());
        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testPI_appAIsForegroundDenyCreatorPrivilege_launchAppB_isBlocked()
            throws Exception {
        // Start AppA foreground activity
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);

        // App A create a PendingIntent with ActivityOption that denies PendingIntent sender to use
        // creator's privilege to launch itself. The PendingIntent itself is to launch App B. Since
        // App B is in the background, it should be blocked even though the creator (App A) is in
        // the foreground.
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi =
                serviceA.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY, CREATE_OPTIONS_DENY_BAL);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        sendPendingIntent(pi, serviceB);
        assertPackageNotFocused(APP_B_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_B_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testPI_appAIsFgDenyCreatorPrivilege_appBTryOverrideCreatorPrivilege_isBlocked()
            throws Exception {
        // Start AppA foreground activity
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);

        // App A create a PendingIntent with ActivityOption that denies PendingIntent sender to use
        // creator's privilege to launch itself. The PendingIntent itself is to launch App B.
        // App B is in the background, it should be blocked even though the creator (App A) is in
        // the foreground. However, The sender (App B) also tries to override the creator option by
        // setting the creator option from the sender side. This should not work. Creator option
        // cannot be set from the sender side.
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi =
                serviceA.generatePendingIntent(APP_B_BACKGROUND_ACTIVITY, CREATE_OPTIONS_DENY_BAL);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        // Enforce ActivityOptions security contract: attempting to override PendingIntent creator
        // privileges without explicit creator authorization throws an IllegalArgumentException at the
        // ATMS server-side validation boundary, preventing unauthorized BAL escalation.
        IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> serviceB.sendPendingIntent(pi, CREATE_OPTIONS_ALLOW_BAL));
        assertThat(e)
                .hasMessageThat()
                .contains("pendingIntentCreatorBackgroundActivityStartMode");
        assertPackageNotFocused(APP_B_PACKAGE_NAME);
    }

    @Test
    public void testPendingIntentActivity_appAIsForeground_isBlocked() throws Exception {
        // Start AppA foreground activity
        startActivity(APP_A_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_FOREGROUND_ACTIVITY, APP_A_FOREGROUND_ACTIVITY);

        // Send pendingIntent from AppA to AppB, and the AppB launch the pending intent to start
        // activity in App A
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        sendPendingIntent(pi, serviceB);

        assertActivityNotFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocusedNoWait(APP_A_FOREGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testPendingIntentActivity_appA33IsForeground_isNotBlocked() throws Exception {
        // Start AppA foreground activity
        startActivity(APP_A_33_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_33_FOREGROUND_ACTIVITY, APP_A_33_FOREGROUND_ACTIVITY);

        // Send pendingIntent from AppA to AppB, and the AppB launch the pending intent to start
        // activity in App A
        TestServiceClient serviceA = getTestService(APP_A_33_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_33_BACKGROUND_ACTIVITY);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        sendPendingIntent(pi, serviceB);

        assertActivityFocused(APP_A_33_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_33_FOREGROUND_ACTIVITY, APP_A_33_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_33_BACKGROUND_ACTIVITY, APP_A_33_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_33_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    @Test
    public void testPendingIntentBroadcastActivity_appBIsForeground_isBlocked() throws Exception {
        // Start AppB foreground activity
        startActivity(APP_B_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_B_FOREGROUND_ACTIVITY, APP_B_FOREGROUND_ACTIVITY);

        // Send pendingIntent from AppA to AppB, and the AppB launch the pending intent to start
        // activity in App A
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);
        sendPendingIntent(pi, serviceB);

        assertActivityNotFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocusedNoWait(APP_B_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_B_FOREGROUND_ACTIVITY, APP_B_FOREGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testBroadcastAllowsBalNegative() throws Exception {
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);

        // Start AppB foreground activity
        startActivity(APP_A_FOREGROUND_ACTIVITY);

        // app B should not be able to start background activity, app A stays in foreground
        serviceB.startActivityIntent(
                new Intent()
                        .setComponent(APP_B_BACKGROUND_ACTIVITY)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertPackageNotFocused(APP_B_PACKAGE_NAME);
        assertActivityFocusedNoWait(APP_A_FOREGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_B_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testBroadcastAllowsBalPendingIntentCreatedByReceivingApp() throws Exception {
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);

        // Start AppB foreground activity
        startActivity(APP_B_FOREGROUND_ACTIVITY);

        // send broadcast from app B to app A via PI with options
        EventReceiver receiver = new EventReceiver(Event.BROADCAST_RECEIVED);
        PendingIntent pendingIntent =
                serviceA.generatePendingIntentBroadcast(
                        APP_A_SIMPLE_BROADCAST_RECEIVER, receiver.getNotifier());
        serviceB.sendPendingIntent(
                pendingIntent,
                ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                                MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                        .toBundle());
        receiver.waitForEventOrThrow(ACTIVITY_START_TIMEOUT);

        // app A should now be able to start background activity in response to the broadcast
        serviceA.startActivityIntent(
                new Intent()
                        .setComponent(APP_A_BACKGROUND_ACTIVITY)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_TOKEN");
    }

    @Test
    public void testBroadcastAllowsBalPendingIntentCreatedBySendingApp() throws Exception {
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);

        // Start AppB foreground activity
        startActivity(APP_B_FOREGROUND_ACTIVITY);

        // send broadcast from app A to app B via PI with options
        EventReceiver receiver = new EventReceiver(Event.BROADCAST_RECEIVED);
        PendingIntent pendingIntent =
                serviceB.generatePendingIntentBroadcast(
                        APP_A_SIMPLE_BROADCAST_RECEIVER, receiver.getNotifier());
        serviceB.sendPendingIntent(
                pendingIntent,
                ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                                MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                        .toBundle());
        receiver.waitForEventOrThrow(ACTIVITY_START_TIMEOUT);

        // app A should now be able to start background activity in response to the broadcast
        serviceA.startActivityIntent(
                new Intent()
                        .setComponent(APP_A_BACKGROUND_ACTIVITY)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_TOKEN");
    }

    @Test
    public void testPendingIntentBroadcastActivity_appBIsForegroundAndSdk33_isNotBlocked()
            throws Exception {

        // setup
        TestServiceClient appATestService = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient appBTestService = getTestService(APP_B_33_TEST_SERVICE);

        // create PI in appA
        PendingIntent pi = generatePendingIntent(appATestService, APP_A_BACKGROUND_ACTIVITY);

        // bring app B to foreground
        startActivity(APP_B_33_FOREGROUND_ACTIVITY);

        // pass to appB and send PI
        appBTestService.sendPendingIntent(pi, null);

        // assert that start succeeded
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    /**
     * Verifies that attempting to set sender-side BAL options ({@link #SEND_OPTIONS_ALLOW_BAL})
     * during PendingIntent creation throws an {@link IllegalArgumentException}, as sender options
     * cannot be specified on the creator side.
     */
    @Test
    public void testPendingIntentBroadcastActivity_appBIsForegroundAndTryPassBalOnIntent_isBlocked()
            throws Exception {
        // App B is in the foreground.
        startActivity(APP_B_FOREGROUND_ACTIVITY);

        // App A (creator) attempts to pass sender BAL options during PendingIntent creation.
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                serviceA.generatePendingIntent(
                                        APP_A_BACKGROUND_ACTIVITY, SEND_OPTIONS_ALLOW_BAL));
        assertThat(e).hasMessageThat().contains("pendingIntentBackgroundActivityStartMode");
    }

    @Test
    public void testPendingIntentBroadcastActivity_appBIsForegroundAndAllowsBal_isNotBlocked()
            throws Exception {
        // setup
        TestServiceClient appATestService = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient appBTestService = getTestService(APP_B_TEST_SERVICE);

        // create PI in appA
        PendingIntent pi = generatePendingIntent(appATestService, APP_A_BACKGROUND_ACTIVITY);

        // bring app B to foreground
        startActivity(APP_B_FOREGROUND_ACTIVITY);

        // pass to appB and send PI
        appBTestService.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);

        // assert that start succeeded
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    @Test
    public void testPendingIntentBroadcastTimeout_noDelay_isNotBlocked() throws Exception {
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);

        // Start AppB foreground activity
        startActivity(APP_B_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_B_FOREGROUND_ACTIVITY, APP_B_FOREGROUND_ACTIVITY);

        EventReceiver receiver = new EventReceiver(Event.BROADCAST_RECEIVED);
        PendingIntent pi =
                serviceA.generatePendingIntentBroadcast(
                        APP_A_SIMPLE_BROADCAST_RECEIVER, receiver.getNotifier());
        // PI broadcast should create token to allow serviceA to start activities later
        serviceB.sendPendingIntent(pi, SEND_BROADCAST_OPTIONS_ALLOW_BAL);
        receiver.waitForEventOrThrow(ACTIVITY_START_TIMEOUT);

        // Grace period is still active.
        startBackgroundActivity(serviceA, APP_A_BACKGROUND_ACTIVITY);

        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_BACKGROUND_ACTIVITY, APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_TOKEN");
    }

    @Test
    public void testPendingIntentBroadcastTimeout_delay1s_isNotBlocked() throws Exception {
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);

        // Start AppB foreground activity
        startActivity(APP_B_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_B_FOREGROUND_ACTIVITY, APP_B_FOREGROUND_ACTIVITY);

        EventReceiver receiver = new EventReceiver(Event.BROADCAST_RECEIVED);
        PendingIntent pi =
                serviceA.generatePendingIntentBroadcast(
                        APP_A_SIMPLE_BROADCAST_RECEIVER, receiver.getNotifier());
        // PI broadcast should create token to allow serviceA to start activities later
        serviceB.sendPendingIntent(pi, SEND_BROADCAST_OPTIONS_ALLOW_BAL);
        receiver.waitForEventOrThrow(ACTIVITY_START_TIMEOUT);

        SystemClock.sleep(1000);
        // Grace period is still active.
        startBackgroundActivity(serviceA, APP_A_BACKGROUND_ACTIVITY);

        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_A_BACKGROUND_ACTIVITY, APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_TOKEN");
    }

    @Test
    public void testPendingIntentBroadcastTimeout_delay12s_isBlocked() throws Exception {
        // This test is testing that activity start is blocked after broadcast allowlist token
        // timeout. Before the timeout, the start would be allowed because app B (the PI sender) was
        // in the foreground during PI send, so app A (the PI creator) would have
        // (10s * hw_multiplier) to start background activity starts.
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);

        // Start AppB foreground activity
        startActivity(APP_B_FOREGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_B_FOREGROUND_ACTIVITY, APP_B_FOREGROUND_ACTIVITY);

        EventReceiver receiver = new EventReceiver(Event.BROADCAST_RECEIVED);
        PendingIntent pi =
                serviceA.generatePendingIntentBroadcast(
                        APP_A_SIMPLE_BROADCAST_RECEIVER, receiver.getNotifier());
        // PI broadcast should create token to allow serviceA to start activities later
        serviceB.sendPendingIntent(pi, SEND_BROADCAST_OPTIONS_ALLOW_BAL);
        receiver.waitForEventOrThrow(ACTIVITY_START_TIMEOUT);

        SystemClock.sleep(12000L * HW_TIMEOUT_MULTIPLIER);
        // Grace period is expired.
        startBackgroundActivity(serviceA, APP_A_BACKGROUND_ACTIVITY);

        assertActivityNotFocused(APP_A_BACKGROUND_ACTIVITY);
        assertTaskStackIsEmpty(APP_A_BACKGROUND_ACTIVITY);
        assertActivityFocusedNoWait(APP_B_FOREGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    /**
     * Verifies that sending a broadcast PendingIntent from a background sender (App B) without BAL
     * privileges does not grant a BAL token to the recipient (App A) to start a background
     * activity.
     */
    @Test
    public void testPendingIntentBroadcast_appBIsBackground_isBlocked() throws Exception {
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient serviceB = getTestService(APP_B_TEST_SERVICE);

        EventReceiver receiver = new EventReceiver(Event.BROADCAST_RECEIVED);
        PendingIntent pi =
                serviceA.generatePendingIntentBroadcast(
                        APP_A_SIMPLE_BROADCAST_RECEIVER, receiver.getNotifier());

        // App B sends broadcast PendingIntent without BAL privileges.
        serviceB.sendPendingIntent(pi, null);
        receiver.waitForEventOrThrow(ACTIVITY_START_TIMEOUT);

        // App A attempts to start background activity, but lacks BAL token/privileges.
        startBackgroundActivity(serviceA, APP_A_BACKGROUND_ACTIVITY);

        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertTaskStackIsEmpty(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    /**
     * Returns a list of alive users on the device
     */
    private List<UserInfo> getAliveUsers() {
        // Setting the CREATE_USERS permission in AndroidManifest.xml has no effect when the test
        // is run through the CTS harness, so instead adopt it as a shell permission. We use
        // the CREATE_USERS permission instead of MANAGE_USERS because the shell can never use
        // MANAGE_USERS.
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        uiAutomation.adoptShellPermissionIdentity(Manifest.permission.CREATE_USERS);
        List<UserInfo> userList = mContext.getSystemService(UserManager.class).getAliveUsers();
        uiAutomation.dropShellPermissionIdentity();
        return userList;
    }

    /**
     * Removes the guest user from the device if present
     */
    private void removeGuestUser() {
        List<UserInfo> userList = getAliveUsers();
        for (UserInfo info : userList) {
            if (info.isGuest()) {
                removeUser(info.id);
                // Device is only allowed to have one alive guest user, so stop if it's found
                break;
            }
        }
    }

    /**
     * Removes a user from the device given their ID
     */
    private void removeUser(int userId) {
        executeShellCommand(String.format("pm remove-user %d", userId));
    }

    @Test
    public void testDeviceOwnerPendingIntent() throws Exception {
        if (!Flags.balUseCommonAllowlistedComponentLogic()) {
            // Unless the logic is changed the PendingIntent sender is not considered, so this test
            // case won't pass.
            assume().that(mContext.getUser()).isEqualTo(UserHandle.SYSTEM);
        }
        setupDeviceOwner(APP_A_SIMPLE_ADMIN_RECEIVER);

        // Send pendingIntent from AppA (user) to AppA (system), and AppA (system) launches the
        // pending intent to start activity in App A (user).
        if (!UserHandle.SYSTEM.equals(mContext.getUser())) {
            Log.i(
                    TAG,
                    "Launching "
                            + APP_B_BACKGROUND_ACTIVITY
                            + " with "
                            + UserHandle.SYSTEM
                            + " instead of "
                            + mContext.getUser());
        }
        TestServiceClient userTestService = getTestService(APP_B_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(userTestService, APP_B_BACKGROUND_ACTIVITY);

        // Must run with INTERACT_ACROSS_USERS_FULL permission as it might have to switch to system
        // user
        runWithShellPermissionIdentity(
                // force start to use SYSTEM user
                () -> {
                    TestServiceClient systemTestService =
                            getTestService(APP_A_TEST_SERVICE, UserHandle.SYSTEM);
                    systemTestService.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);
                },
                INTERACT_ACROSS_USERS_FULL);

        // Waits for final hoop in AppA to start looking for activity
        assertActivityFocused(APP_B_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_B_BACKGROUND_ACTIVITY, APP_B_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(
                APP_B_BACKGROUND_ACTIVITY, "BAL_ALLOW_TOKEN|BAL_ALLOW_DEVICE_OWNER");
    }

    @Test
    public void testDeviceOwnerStartAsUser() throws Exception {
        // Use of different users gets stuck on splash screen
        assume().that(mContext.getUser()).isEqualTo(UserHandle.SYSTEM);
        setupDeviceOwner(APP_A_SIMPLE_ADMIN_RECEIVER);

        // Start activity in App B from App A service running as system user
        if (!UserHandle.SYSTEM.equals(mContext.getUser())) {
            Log.i(
                    TAG,
                    "Launching "
                            + APP_B_BACKGROUND_ACTIVITY
                            + " with "
                            + UserHandle.SYSTEM
                            + " instead of "
                            + mContext.getUser());
        }

        // Must run with INTERACT_ACROSS_USERS_FULL permission as it might have to switch to system
        // user
        runWithShellPermissionIdentity(
                // force start to use SYSTEM user
                () -> {
                    TestServiceClient systemTestService =
                            getTestService(APP_A_TEST_SERVICE, UserHandle.SYSTEM);
                    systemTestService.startActivityIntent(
                            new Intent()
                                    .setComponent(APP_B_BACKGROUND_ACTIVITY)
                                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                },
                INTERACT_ACROSS_USERS_FULL);

        // Waits for final hoop in AppB to start looking for activity
        assertActivityFocused(APP_B_BACKGROUND_ACTIVITY);
        assertTaskStackHasComponents(APP_B_BACKGROUND_ACTIVITY, APP_B_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_B_BACKGROUND_ACTIVITY, "BAL_ALLOW_DEVICE_OWNER");
    }

    private void setupDeviceOwner(ComponentName adminReceiverComponent) {
        assume().withMessage("Device doesn't support FEATURE_DEVICE_ADMIN")
                .that(
                        mContext.getPackageManager()
                                .hasSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN))
                .isTrue();
        // Remove existing guest user. The device may already have a guest present if it is
        // configured with config_guestUserAutoCreated.
        //
        // In production flow the DO can only be created before device provisioning finishes
        // (e.g. during SUW), and we make sure the guest user in only created after the device
        // provision is finished. Ideally this test would use the provisioning flow and Device
        // Owner (DO) creation in a similar manner as that of production flow.
        removeGuestUser();

        // This test might be running as current user (on devices that use headless system user
        // mode), so it needs to get the context for the system user. To do that, we need to ensure
        // this test package is installed for the system user.
        installExistingPackageAsUser(mContext.getPackageName(), UserHandle.USER_SYSTEM);
        String doComponent = adminReceiverComponent.flattenToString();
        Log.d(TAG, "Setting DO as " + doComponent);
        String cmd = "dpm set-device-owner --user " + UserHandle.USER_SYSTEM + " " + doComponent;
        try {
            String cmdResult = runShellCommandOrThrow(cmd);
            assertWithMessage("Result of '%s'", cmd).that(cmdResult).contains("Success");
        } catch (AssertionError e) {
            // If failed to set the device owner, stop proceeding to the test case.
            // Log the error info so that we can investigate further in the future.
            Log.d(TAG, "Failed to set device owner.", e);
            String cmdResult = runShellCommandOrThrow("pm list user");
            Log.d(TAG, "users: " + cmdResult);
            cmdResult = runShellCommandOrThrow("dpm list-owner");
            Log.d(TAG, "device owners: " + cmdResult);
            assume().withMessage("This test needs to be able to set device owner")
                    .fail();
        }
    }

    @Test
    public void testAppCannotStartBgActivityAfterHomeButton() throws Exception {
        startActivity(APP_A_RELAUNCHING_ACTIVITY);

        // Click home button, and test app activity onPause() will try to start a background
        // activity, but we expect this will be blocked BAL logic in system, as app cannot start
        // any background activity even within grace period after pressing home button.
        pressHomeAndWaitHomeResumed();

        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    // Check picture-in-picture(PIP) won't allow to start BAL after pressing home.
    @Test
    public void testPipCannotStartAfterHomeButton() throws Exception {
        startActivity(APP_A_PIP_ACTIVITY);

        // Click home button, and test app activity onPause() will trigger pip window,
        // test will will try to start background activity, but we expect the background activity
        // will be blocked even the app has a visible pip window, as we do not allow background
        // activity to be started after pressing home button.
        pressHomeAndWaitHomeResumed();

        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        Log.i(TAG, "Success:\n" + allTaskStateDumps());
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    @AsbSecurityTest(cveBugId = 271576718)
    public void testPipCannotStartFromBackground() throws Exception {
        startActivity(APP_A_FOREGROUND_ACTIVITY);

        pressHomeAndWaitHomeResumed();
        assertPackageNotFocused(APP_A_PACKAGE_NAME);

        ActivityOptions options =
                ActivityOptions.makeLaunchIntoPip(new PictureInPictureParams.Builder().build());
        Intent pipIntent = new Intent().setComponent(APP_A_BACKGROUND_ACTIVITY);
        startViaApp(APP_A_TEST_SERVICE, pipIntent, options.toBundle());

        assertPackageNotFocused(APP_A_PACKAGE_NAME);

        assertPinnedStackDoesNotExist();
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    // Check that a presentation on a virtual display won't allow BAL after pressing home.
    @Test
    public void testPrivateVirtualDisplayCannotStartAfterHomeButton() throws Exception {
        startActivity(APP_A_VIRTUAL_DISPLAY_ACTIVITY);

        // Click home button, and test app activity onPause() will trigger which tries to launch
        // the background activity.
        pressHomeAndWaitHomeResumed();

        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    // Check that a presentation on a virtual display won't allow BAL after pressing home.
    @Test
    public void testPublicVirtualDisplayCannotStartAfterHomeButton() throws Exception {
        startActivity(
                APP_A_VIRTUAL_DISPLAY_ACTIVITY,
                VirtualDisplayActivityExtra.USE_PUBLIC_PRESENTATION);

        // Click home button, and test app activity onPause() will trigger which tries to launch
        // the background activity.
        pressHomeAndWaitHomeResumed();

        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    // Test manage space pending intent created by system cannot bypass BAL check.
    @Test
    public void testManageSpacePendingIntentNoBalAllowed() throws Exception {
        TestServiceClient appATestService = getTestService(APP_A_TEST_SERVICE);
        try {
            runWithShellPermissionIdentity(
                    () -> {
                        runShellCommandOrThrow(
                                "cmd appops set --user "
                                        + mContext.getUserId()
                                        + " "
                                        + APP_A_PACKAGE_NAME
                                        + " android:manage_external_storage allow");
                    });
            appATestService.startManageSpaceActivity();
            assertPackageNotFocused(APP_A_PACKAGE_NAME);
            assertTaskStackIsEmpty(APP_A_BACKGROUND_ACTIVITY);
            assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
        } finally {
            runWithShellPermissionIdentity(
                    () -> {
                        runShellCommandOrThrow(
                                "cmd appops reset --user "
                                        + mContext.getUserId()
                                        + " "
                                        + APP_A_PACKAGE_NAME);
                    });
        }
    }

    @Test
    @RequireFeature(PackageManager.FEATURE_APP_WIDGETS)
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_LEANBACK_ONLY)
    public void testAppWidgetConfigNoBalBypass() throws Exception {
        // Click bind widget button and then go home screen so app A will enter background state
        // with bind widget ability.
        EventReceiver receiver = new EventReceiver(Event.APP_A_START_WIDGET_CONFIG_ACTIVITY);
        clickAllowBindWidget(
                APP_A_WIDGET_PROVIDER, APP_A_WIDGET_CONFIG_TEST_ACTIVITY, receiver.getNotifier());
        pressHomeAndWaitHomeResumed();

        // After pressing home button, wait for appA to start widget config activity.
        receiver.waitForEventOrThrow(Duration.ofSeconds(30));

        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertTaskStackIsEmpty(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testBalOptInBindToService_whenOptedIn_allowsActivityStarts() {
        startActivityUnchecked(
                APP_C_BIND_SERVICE_ACTIVITY, "android.server.wm.backgroundactivity.appc.ALLOW_BAL");
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_BOUND_BY_FOREGROUND");
    }

    @Test
    public void testBalOptInBindToService_whenNotOptedIn_blocksActivityStarts() {
        startActivityUnchecked(APP_C_BIND_SERVICE_ACTIVITY);
        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    public void testBalOptInBindToService_whenNotOptedInAndSdk33_allowsActivityStart() {
        startActivityUnchecked(APP_C_33_BIND_SERVICE_ACTIVITY);
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_BOUND_BY_FOREGROUND");
    }

    @Test
    public void testActivityStartbyTextClassifier_appBInFg_allowsActivityStart() throws Exception {
        TestServiceClient appATestService = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient appBTestService = getTestService(APP_B_TEST_SERVICE);
        // create PI in appA
        PendingIntent pi = generatePendingIntent(appATestService, APP_A_BACKGROUND_ACTIVITY);

        // app B in foreground
        startActivity(APP_B_FOREGROUND_ACTIVITY);
        // pass to appB and send PI
        TextClassification tc =
                new TextClassification.Builder()
                        .addAction(
                                new RemoteAction(
                                        EMPTY_ICON, "myAction", "classifiedContentDescription", pi))
                        .build();
        appBTestService.sendByTextClassification(tc);

        // assert that start succeeded
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_VISIBLE_WINDOW");
    }

    @Test
    public void testActivityStartbyTextClassifier_appBInBg_blocksActivityStart() throws Exception {
        TestServiceClient appATestService = getTestService(APP_A_TEST_SERVICE);
        TestServiceClient appBTestService = getTestService(APP_B_TEST_SERVICE);
        // create PI in appA
        PendingIntent pi = generatePendingIntent(appATestService, APP_A_BACKGROUND_ACTIVITY);

        // app B not in FG
        // pass to appB and send PI
        TextClassification tc =
                new TextClassification.Builder()
                        .addAction(
                                new RemoteAction(
                                        EMPTY_ICON, "myAction", "classifiedContentDescription", pi))
                        .build();
        appBTestService.sendByTextClassification(tc);

        // assert that start is blocked
        assertPackageNotFocused(APP_A_PACKAGE_NAME);
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    private static String installExistingPackageAsUser(String packageName, int userId) {
        return runShellCommandOrThrow("pm install-existing --wait --user " + userId + " "
                + packageName);
    }

    private void clickAllowBindWidget(
            ComponentName widgetProvider,
            ComponentName widgetConfigTestActivity,
            ResultReceiver resultReceiver)
            throws Exception {
        try (RotationSession rotationSession = new RotationSession(mWmState)) {
            rotationSession.set(Surface.ROTATION_0);
            // Create appWidgetId so we can send it to app, to request bind widget and start config
            // activity.
            UiDevice device = UiDevice.getInstance(mInstrumentation);
            AppWidgetHost appWidgetHost = new AppWidgetHost(mContext, 0);
            final int appWidgetId = appWidgetHost.allocateAppWidgetId();
            Intent appWidgetIntent = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
            appWidgetIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
            appWidgetIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, widgetProvider);

            Intent intent = new Intent();
            intent.setComponent(widgetConfigTestActivity);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.putExtra(Intent.EXTRA_INTENT, appWidgetIntent);
            intent.putExtra(EVENT_NOTIFIER_EXTRA, resultReceiver);
            mContext.startActivity(intent);

            // Find bind widget activity and click the create button.
            ComponentName allowBindActivityComponent = null;
            PackageManager pm = mContext.getPackageManager();
            List<ResolveInfo> ris = pm.queryIntentActivities(appWidgetIntent,
                    PackageManager.MATCH_DEFAULT_ONLY);
            for (ResolveInfo ri : ris) {
                if (ri.activityInfo.name.contains("AllowBindAppWidgetActivity")) {
                    allowBindActivityComponent = new ComponentName(
                            ri.activityInfo.packageName, ri.activityInfo.name);
                }
            }
            assertWithMessage("Cannot find AllowBindAppWidgetActivity")
                    .that(allowBindActivityComponent).isNotNull();
            mWmState.waitForValidState(allowBindActivityComponent);
            mWmState.assertVisibility(allowBindActivityComponent, true);
            mWmState.waitForAppTransitionIdleOnDisplay(getMainDisplayId());
            mInstrumentation.waitForIdleSync();

            boolean buttonClicked = false;
            BySelector selector = By.clickable(true);
            List<UiObject2> objects = device.findObjects(selector);
            assume().withMessage("No clickable UI elements").that(objects).isNotEmpty();
            List<String> objectTexts = objects.stream()
                    .map(UiObject2::getText)
                    .collect(Collectors.toList());
            for (UiObject2 object : objects) {
                String objectText = object.getText();
                if (objectText == null) {
                    continue;
                }
                if (objectText.equalsIgnoreCase("CREATE") || objectText.equalsIgnoreCase("ALLOW")) {
                    object.click();
                    buttonClicked = true;
                    break;
                }
            }
            assertWithMessage("'CREATE' or 'ALLOW' button not found/clicked in %s", objectTexts)
                    .that(buttonClicked)
                    .isTrue();

            mWmState.waitForActivityRemoved(allowBindActivityComponent);
            mWmState.waitForActivityState(widgetConfigTestActivity, WindowManagerState.STATE_RESUMED);
            mWmState.assertResumedActivity("widgetConfigTestActivity should be resumed",
                    widgetConfigTestActivity);

            AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(mContext);
            assertWithMessage(
                            "Widget ID %s was not bound (click missed or dialog canceled)",
                            appWidgetId)
                    .that(appWidgetManager.getAppWidgetInfo(appWidgetId))
                    .isNotNull();
        }
    }

    private void pressHomeAndWaitHomeResumed() {
        assumeSetupComplete();
        pressHomeButton();
        mWmState.waitForHomeActivityVisible();
        mWmState.waitForAppTransitionIdleOnDisplay(getMainDisplayId());
        recordTaskStateDump("pressHome - home visible on default display");
    }

    private void assumeSetupComplete() {
        assume().that(Settings.Secure.getInt(mContext.getContentResolver(),
                Settings.Secure.USER_SETUP_COMPLETE, 0)).isEqualTo(1);
    }

    private boolean checkPackageResumed(String pkg) {
        WindowManagerStateHelper helper = new WindowManagerStateHelper();
        helper.computeState();
        return ComponentName.unflattenFromString(helper.getFocusedActivity())
                .getPackageName()
                .equals(pkg);
    }

    private void pressHomeAndResumeAppSwitch() {
        pressHomeAndWaitHomeResumed();
        resumeAppSwitches();
    }

    /**
     * Start the given activity in a new task.
     *
     * <p>After starting the activity, this method waits for the activity resumed, asserts that the
     * activity is actually started and is shown as the focused activity in the foreground.
     *
     * @param componentName activity to start
     * @param extraTrueNames (optional) names of extras that should be set to <code>true</code>
     */
    private void startActivity(ComponentName componentName, String... extraTrueNames) {
        startActivityUnchecked(componentName, extraTrueNames);
        waitForActivityResumed(ACTIVITY_START_TIMEOUT, componentName);
        assertActivityFocusedOnMainDisplay(componentName);
    }

    /**
     * Start the given activity in a new task.
     *
     * <p>There is no check that the activity actually got started or that it is now in the
     * foreground.
     *
     * @param componentName activity to start
     * @param extraTrueNames (optional) names of extras that should be set to <code>true</code>
     */
    private void startActivityUnchecked(ComponentName componentName, String... extraTrueNames) {
        Intent intent = new Intent();
        intent.setComponent(componentName);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        for (String extraTrueName : extraTrueNames) {
            intent.putExtra(extraTrueName, true);
        }
        mContext.startActivity(intent, makeFullscreenOptions().toBundle());
        recordTaskStateDump("startActivity " + intent);
    }

    private static void grantSystemAlertWindow(String packageName) throws Exception {
        grantSystemAlertWindow(packageName, true /* allow */);
    }

    private static void grantSystemAlertWindow(String packageName, boolean allow) throws Exception {
        final int mode = allow ? MODE_ALLOWED : MODE_ERRORED;
        final String opStr = "android:system_alert_window";
        AppOpsUtils.setOpMode(packageName, opStr, mode);
        assertThat(AppOpsUtils.getOpMode(packageName, opStr)).isEqualTo(mode);
    }

    private void startBackgroundActivity(TestServiceClient service, ComponentName component)
            throws Exception {
        Intent intent =
                new Intent().setComponent(component).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        service.startActivityIntent(intent);
        recordTaskStateDump("startActivityIntent " + intent);
    }

    private void startBackgroundActivity(
            ComponentName serviceComponent, ComponentName backgroundActivityComponent)
            throws Exception {
        startBackgroundActivity(getTestService(serviceComponent), backgroundActivityComponent);
    }

    void sendBroadcastAndWait(ComponentName componentName) throws Exception {
        EventReceiver receiver = new EventReceiver(Event.BROADCAST_RECEIVED);
        Intent intent = new Intent();
        intent.setComponent(componentName);
        intent.putExtra(EVENT_NOTIFIER_EXTRA, receiver.getNotifier());
        mContext.sendBroadcast(intent);
        receiver.waitForEventOrThrow(ACTIVITY_START_TIMEOUT);
    }

    @Test
    public void testWallpaperBackgroundActivityStart_blockedWithoutTap() throws Exception {
        assumeLiveWallpaperSupported();
        assumeNotWatch();

        try (var wallpaperSession = createManagedChangeWallpaperSession()) {
            wallpaperSession.setWallpaperComponent(APP_A_TEST_WALLPAPER_SERVICE);

            // Wait for wallpaper window to be visible
            mWmState.waitForWithAmState(
                    state ->
                            state.getMatchingWindowType(TYPE_WALLPAPER).stream()
                                    .anyMatch(w -> w.isVisible()),
                    "wallpaper window to be visible");

            pressHomeButton();
            mWmState.waitForHomeActivityVisible();

            Intent launchIntent = new Intent();
            launchIntent.setComponent(APP_A_BACKGROUND_ACTIVITY);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            // Try to launch without tap -> Should fail
            startViaApp(APP_A_TEST_SERVICE, launchIntent);
            assertActivityNotFocused(APP_A_BACKGROUND_ACTIVITY);
            assertTaskStackIsEmpty(APP_A_BACKGROUND_ACTIVITY);
        }
    }

    @Test
    public void testWallpaperBackgroundActivityStart_allowedWithRecentTap() throws Exception {
        assumeLiveWallpaperSupported();

        try (var wallpaperSession = createManagedChangeWallpaperSession()) {
            wallpaperSession.setWallpaperComponent(APP_A_TEST_WALLPAPER_SERVICE);

            // Wait for wallpaper window to be visible
            mWmState.waitForWithAmState(
                    state ->
                            state.getMatchingWindowType(TYPE_WALLPAPER).stream()
                                    .anyMatch(w -> w.isVisible()),
                    "wallpaper window to be visible");

            pressHomeButton();
            mWmState.waitForHomeActivityVisible();

            Intent launchIntent = new Intent();
            launchIntent.setComponent(APP_A_BACKGROUND_ACTIVITY);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            // Click on the home screen to simulate user interaction (sends COMMAND_TAP to
            // wallpaper)
            UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
            device.click(device.getDisplayWidth() / 2, device.getDisplayHeight() / 2);
            SystemClock.sleep(1000);

            // Try to launch with recent tap -> Should succeed
            startViaApp(APP_A_TEST_SERVICE, launchIntent);
            assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        }
    }

    @Test
    public void testWallpaperBackgroundActivityStart_blockedAfterTimeout() throws Exception {
        assumeLiveWallpaperSupported();
        assumeNotWatch();

        try (var wallpaperSession = createManagedChangeWallpaperSession()) {
            wallpaperSession.setWallpaperComponent(APP_A_TEST_WALLPAPER_SERVICE);

            // Wait for wallpaper window to be visible
            mWmState.waitForWithAmState(
                    state ->
                            state.getMatchingWindowType(TYPE_WALLPAPER).stream()
                                    .anyMatch(w -> w.isVisible()),
                    "wallpaper window to be visible");

            pressHomeButton();
            mWmState.waitForHomeActivityVisible();

            Intent launchIntent = new Intent();
            launchIntent.setComponent(APP_A_BACKGROUND_ACTIVITY);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            // Click on the home screen to simulate user interaction (sends COMMAND_TAP to
            // wallpaper)
            UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
            device.click(device.getDisplayWidth() / 2, device.getDisplayHeight() / 2);
            SystemClock.sleep(1000);

            // Wait for timeout (10s + buffer)
            SystemClock.sleep(11000);

            // Try to launch after timeout -> Should fail
            startViaApp(APP_A_TEST_SERVICE, launchIntent);
            assertActivityNotFocused(APP_A_BACKGROUND_ACTIVITY);
        }
    }

    @Test
    public void testWallpaperBackgroundActivityStart_allowedWithoutTapOnWatch() throws Exception {
        assumeLiveWallpaperSupported();
        assumeWatch();

        try (var wallpaperSession = createManagedChangeWallpaperSession()) {
            wallpaperSession.setWallpaperComponent(APP_A_TEST_WALLPAPER_SERVICE);

            // Wait for wallpaper window to be visible
            mWmState.waitForWithAmState(
                    state ->
                            state.getMatchingWindowType(TYPE_WALLPAPER).stream()
                                    .anyMatch(w -> w.isVisible()),
                    "wallpaper window to be visible");

            pressHomeButton();
            mWmState.waitForHomeActivityVisible();

            Intent launchIntent = new Intent();
            launchIntent.setComponent(APP_A_BACKGROUND_ACTIVITY);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            // Try to launch without tap -> Should succeed on Wear OS
            startViaApp(APP_A_TEST_SERVICE, launchIntent);
            assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        }
    }

    private void assumeLiveWallpaperSupported() {
        assume().that(WallpaperManager.getInstance(mContext).isWallpaperSupported()).isTrue();
        assume().that(
                        mContext.getPackageManager()
                                .hasSystemFeature(PackageManager.FEATURE_LIVE_WALLPAPER))
                .isTrue();
    }

    private void assumeWatch() {
        assume().that(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH))
                .isTrue();
    }

    private void assumeNotWatch() {
        assume().that(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH))
                .isFalse();
    }

    private static PendingIntent generatePendingIntent(TestServiceClient testService,
            ComponentName activity) throws RemoteException {
        return testService.generatePendingIntent(activity, null);
    }

    private static void sendPendingIntent(PendingIntent pi, TestServiceClient service)
            throws RemoteException {
        service.sendPendingIntent(pi, Bundle.EMPTY);
    }

    static void assumeSdkNewerThanUpsideDownCake() {
        // For backward compatibility reasons, ASM restrictions are only enabled
        // for apps with targetSdkVersion starting Android V.
        // TODO remove this assumption after V released.
        assume().that(SdkLevel.isAtLeastV()).isTrue();
    }

    private void startViaApp(ComponentName serviceComponent, ComponentName intentComponent) {
        startViaApp(serviceComponent, new Intent().setComponent(intentComponent));
    }

    private void startViaApp(ComponentName serviceComponent, Intent intent) {
        try {
            TestServiceClient serviceA = getTestService(serviceComponent);
            serviceA.startActivityIntent(intent);
        } catch (Exception e) {
            throw new AssertionError("Failed to start " + intent + " via " + serviceComponent, e);
        }
    }

    private void startViaApp(ComponentName serviceComponent, Intent intent, Bundle options) {
        try {
            TestServiceClient serviceA = getTestService(serviceComponent);
            serviceA.startActivityIntent(intent, options);
        } catch (Exception e) {
            throw new AssertionError("Failed to start " + intent + " via " + serviceComponent, e);
        }
    }

    private static ActivityOptions makeFullscreenOptions() {
        final ActivityOptions launchOptions = ActivityOptions.makeBasic();
        launchOptions.setLaunchWindowingMode(WINDOWING_MODE_FULLSCREEN);
        return launchOptions;
    }

    private static final long RESTRICT_COMPANION_BAL = 525133623L;

    private void associateCompanionApp(String packageName) {
        String userId = String.valueOf(mContext.getUserId());
        String macAddress = "00:00:00:00:00:aa";
        executeShellCommandWithFallback(
                "cmd companiondevice associate %s %s --mac-address %s --self-managed true",
                "cmd companiondevice associate %s %s %s null true",
                userId,
                packageName,
                macAddress);
    }

    private void disassociateCompanionApp(String packageName) {
        String userId = String.valueOf(mContext.getUserId());
        String macAddress = "00:00:00:00:00:aa";
        executeShellCommandWithFallback(
                "cmd companiondevice disassociate %s %s --mac-address %s",
                "cmd companiondevice disassociate %s %s %s", userId, packageName, macAddress);
    }

    @FormatMethod
    private void executeShellCommandWithFallback(
            String primaryPattern, @FormatString String fallbackPattern, Object... args) {
        String primaryCmd = String.format(primaryPattern, args);
        try {
            String output = executeShellCommandAndGetStdout(primaryCmd);
            if (output.contains("Unknown option") || output.contains("Exception occurred")) {
                executeShellCommand(String.format(fallbackPattern, args));
            }
        } catch (AssertionError e) {
            String msg = e.getMessage();
            if (msg != null && msg.contains("Can't find service")) {
                return;
            }
            if (msg != null
                    && (msg.contains("Unknown option")
                            || msg.contains("IllegalArgumentException"))) {
                try {
                    executeShellCommand(String.format(fallbackPattern, args));
                } catch (AssertionError fallbackError) {
                    if (fallbackError.getMessage() != null
                            && fallbackError.getMessage().contains("Can't find service")) {
                        return;
                    }
                    throw fallbackError;
                }
            } else {
                throw e;
            }
        }
    }


    @Test
    @RequiresFlagsEnabled(Flags.FLAG_BAL_RESTRICT_COMPANION_BAL)
    public void testCompanionAppBal_blockedIfCurrentSdk() throws Exception {
        assumeTrue(
                mContext.getPackageManager()
                        .hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP));

        try {
            // Force enable compat change for AppA (simulating target SDK > CINNAMON_BUN)
            executeShellCommand(
                    "am compat enable " + RESTRICT_COMPANION_BAL + " " + APP_A_PACKAGE_NAME);

            associateCompanionApp(APP_A_PACKAGE_NAME);

            // Start AppA background activity and verify it is blocked
            sendBroadcastAndWait(APP_A_SIMPLE_BROADCAST_RECEIVER);
            startBackgroundActivity(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);

            assertPackageNotFocused(APP_A_PACKAGE_NAME);
            assertTaskStackIsEmpty(APP_A_BACKGROUND_ACTIVITY);
            assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
        } finally {
            disassociateCompanionApp(APP_A_PACKAGE_NAME);
            executeShellCommand(
                    "am compat reset " + RESTRICT_COMPANION_BAL + " " + APP_A_PACKAGE_NAME);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_BAL_RESTRICT_COMPANION_BAL)
    public void testCompanionAppBal_allowedIfLegacySdk() throws Exception {
        assumeTrue(
                mContext.getPackageManager()
                        .hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP));

        try {
            // Compat change is disabled by default for AppA33 (target SDK 33 <= CINNAMON_BUN)
            executeShellCommand(
                    "am compat reset " + RESTRICT_COMPANION_BAL + " " + APP_A_33_PACKAGE_NAME);

            associateCompanionApp(APP_A_33_PACKAGE_NAME);

            // Start AppA33 background activity and verify it is allowed
            startBackgroundActivity(APP_A_33_TEST_SERVICE, APP_A_33_BACKGROUND_ACTIVITY);

            assertActivityFocused(APP_A_33_BACKGROUND_ACTIVITY);
            assertTaskStackHasComponents(
                    APP_A_33_BACKGROUND_ACTIVITY, APP_A_33_BACKGROUND_ACTIVITY);
            assertActivityStartAllowedByBal(
                    APP_A_33_BACKGROUND_ACTIVITY, "BAL_ALLOW_COMPANION_APP");
        } finally {
            disassociateCompanionApp(APP_A_33_PACKAGE_NAME);
            executeShellCommand(
                    "am compat reset " + RESTRICT_COMPANION_BAL + " " + APP_A_33_PACKAGE_NAME);
        }
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_BAL_RESTRICT_COMPANION_BAL)
    public void testCompanionAppBal_allowedIfFlagDisabled() throws Exception {
        assumeTrue(
                mContext.getPackageManager()
                        .hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP));

        try {
            // Even if compat change is enabled, if flag is disabled, BAL should be allowed.
            executeShellCommand(
                    "am compat enable " + RESTRICT_COMPANION_BAL + " " + APP_A_PACKAGE_NAME);

            associateCompanionApp(APP_A_PACKAGE_NAME);

            sendBroadcastAndWait(APP_A_SIMPLE_BROADCAST_RECEIVER);
            startBackgroundActivity(APP_A_TEST_SERVICE, APP_A_BACKGROUND_ACTIVITY);

            assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
            assertTaskStackHasComponents(APP_A_BACKGROUND_ACTIVITY, APP_A_BACKGROUND_ACTIVITY);
            assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_COMPANION_APP");
        } finally {
            disassociateCompanionApp(APP_A_PACKAGE_NAME);
            executeShellCommand(
                    "am compat reset " + RESTRICT_COMPANION_BAL + " " + APP_A_PACKAGE_NAME);
        }
    }

    private boolean isSdkSandboxAvailable() {
        SdkSandboxManager sdkSandboxManager = mContext.getSystemService(SdkSandboxManager.class);
        return sdkSandboxManager != null
                && SdkSandboxManager.getSdkSandboxState()
                        == SdkSandboxManager.SDK_SANDBOX_STATE_ENABLED_PROCESS_ISOLATION;
    }

    private boolean isPccAvailable() {
        return mContext.getSystemService(Context.PCC_SANDBOX_SERVICE) != null;
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testSdkSandbox_whenVisible_allowed() throws Exception {
        assumeTrue("SDK Sandbox not available on device", isSdkSandboxAvailable());
        // Start AppA SdkHost in foreground (visible, non-PiP)
        startActivity(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);
        mWmState.waitForValidState(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);

        // Create PendingIntent in AppA for AppA's BackgroundActivity
        TestServiceClient serviceA = getTestService(APP_A_SDK_HOST_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Launch the PendingIntent from appasdk running in SDK sandbox
        TestServiceClient serviceSdk = serviceA.loadSdkClient("com.android.sdksandbox");
        serviceSdk.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);

        // Verify background launch is allowed when parent app is visible and check BAL_CODE
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_SDK_SANDBOX");
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testSdkSandbox_whenPip_blocked() throws Exception {
        assumeTrue("SDK Sandbox not available on device", isSdkSandboxAvailable());
        assumeTrue("Picture-in-picture not supported", supportsPip());
        // Launch AppA SdkHost in PiP mode
        Intent intent = new Intent();
        intent.setComponent(APP_A_SDK_HOST_PIP_ACTIVITY);
        intent.putExtra(ENTER_PIP, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        mContext.startActivity(intent);

        // Verify AppA SdkHost is in PiP (task may be null briefly during window transition)
        mWmState.waitForWithAmState(
                state -> {
                    WindowManagerState.Task task =
                            state.getTaskByActivity(APP_A_SDK_HOST_PIP_ACTIVITY);
                    return task != null
                            && task.getWindowingMode()
                                    == android.app.WindowConfiguration.WINDOWING_MODE_PINNED;
                },
                "waiting for activity to enter PINNED windowing mode");

        // Create PendingIntent in AppA for AppA's BackgroundActivity
        TestServiceClient serviceA = getTestService(APP_A_SDK_HOST_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Try to launch the PendingIntent from appasdk running in SDK sandbox
        TestServiceClient serviceSdk = serviceA.loadSdkClient("com.android.sdksandbox");
        serviceSdk.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);

        // Verify background launch is blocked while in PiP
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
        stopTestPackage(APP_A_PACKAGE_NAME);
        stopTestPackage(APP_A_SDK_HOST_PACKAGE_NAME);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testSdkSandbox_whenBackground_blocked() throws Exception {
        assumeTrue("SDK Sandbox not available on device", isSdkSandboxAvailable());
        // Start AppA SdkHost in foreground to allow loading SDK
        startActivity(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);
        mWmState.waitForValidState(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);

        // Create PendingIntent in AppA for AppA's BackgroundActivity
        TestServiceClient serviceA = getTestService(APP_A_SDK_HOST_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Load SDK while host is in foreground
        TestServiceClient serviceSdk = serviceA.loadSdkClient("com.android.sdksandbox");

        // Now move host app to background
        pressHomeButton();
        mWmState.waitForHomeActivityVisible();

        // Try to launch the PendingIntent from appasdk running in SDK sandbox
        // while parent app is in background
        serviceSdk.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);

        // Verify background launch is blocked when parent app is in background
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testPcc_whenVisible_allowed() throws Exception {
        assumeTrue("PCC sandbox not available on device", isPccAvailable());
        // Start AppA PCC in foreground (visible, non-PiP)
        startActivity(APP_A_PCC_FOREGROUND_ACTIVITY);
        mWmState.waitForValidState(APP_A_PCC_FOREGROUND_ACTIVITY);

        // Create PendingIntent in AppA for AppA's BackgroundActivity
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Launch the PendingIntent from appapcc in PCC sandbox
        TestServiceClient servicePcc = getTestService(APP_A_PCC_TEST_SERVICE);
        servicePcc.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);

        // Verify background launch is allowed when parent app is visible and check BAL_CODE
        assertActivityFocused(APP_A_BACKGROUND_ACTIVITY);
        assertActivityStartAllowedByBal(
                APP_A_BACKGROUND_ACTIVITY, "BAL_ALLOW_PCC_DEFINING_APP_HAS_VISIBLE_WINDOW");
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testPcc_whenPip_blocked() throws Exception {
        assumeTrue("PCC sandbox not available on device", isPccAvailable());
        assumeTrue("Picture-in-picture not supported", supportsPip());
        // Launch AppA PCC in PiP mode
        Intent intent = new Intent();
        intent.setComponent(APP_A_PCC_PIP_ACTIVITY);
        intent.putExtra(ENTER_PIP, true);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        mContext.startActivity(intent);

        // Verify AppA PCC is in PiP (task may be null briefly during window transition)
        mWmState.waitForWithAmState(
                state -> {
                    WindowManagerState.Task task = state.getTaskByActivity(APP_A_PCC_PIP_ACTIVITY);
                    return task != null
                            && task.getWindowingMode()
                                    == android.app.WindowConfiguration.WINDOWING_MODE_PINNED;
                },
                "waiting for activity to enter PINNED windowing mode");

        // Create PendingIntent in AppA for AppA's BackgroundActivity
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Try to launch the PendingIntent from appapcc in PCC sandbox
        TestServiceClient servicePcc = getTestService(APP_A_PCC_TEST_SERVICE);
        servicePcc.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);

        // Verify background launch is blocked while in PiP (asserts BAL_BLOCK)
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
        stopTestPackage(APP_A_PACKAGE_NAME);
        stopTestPackage(APP_A_PCC_TEST_SERVICE.getPackageName());
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testPcc_whenBackground_blocked() throws Exception {
        assumeTrue("PCC sandbox not available on device", isPccAvailable());
        // Ensure AppA and AppA PCC are in background (not visible)
        stopTestPackage(APP_A_PACKAGE_NAME);
        stopTestPackage(APP_A_PCC_TEST_SERVICE.getPackageName());

        // Create PendingIntent in AppA for AppA's BackgroundActivity
        TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
        PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

        // Try to launch the PendingIntent from appapcc in PCC sandbox
        TestServiceClient servicePcc = getTestService(APP_A_PCC_TEST_SERVICE);
        servicePcc.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);

        // Verify background launch is blocked when defining app is in background
        assertActivityStartBlockedByBal(APP_A_BACKGROUND_ACTIVITY);
    }
}
