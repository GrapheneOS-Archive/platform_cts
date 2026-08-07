/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.server.wm;

import static android.app.AppOpsManager.MODE_ERRORED;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_STANDARD;
import static android.app.WindowConfiguration.WINDOWING_MODE_PINNED;
import static android.server.wm.ComponentNameUtils.getActivityName;
import static android.server.wm.UiDeviceUtils.pressHomeButton;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_BACKGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_SIMPLE_ADMIN_RECEIVER;
import static android.server.wm.backgroundactivity.appa33.Components.APP_A_33_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appa36.Components.APP_A_36_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appasmoptout.Components.APP_ASM_OPT_OUT_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appb.Components.APP_B_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appb33.Components.APP_B_33_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appc.Components.APP_C_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appc33.Components.APP_C_33_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.common.Components.CommonForegroundActivityExtras;

import static com.android.compatibility.common.util.SystemUtil.runShellCommand;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.UserManager;
import android.server.wm.WindowManagerState.Task;
import android.server.wm.backgroundactivity.common.ITestService;
import android.util.Log;

import androidx.annotation.CallSuper;

import com.android.compatibility.common.util.AppOpsUtils;

import org.junit.After;
import org.junit.Before;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public abstract class BackgroundActivityTestBase extends ActivityManagerTestBase {

    private static final String TAG = BackgroundActivityTestBase.class.getSimpleName();

    private static final List<String> ALL_APPS =
            List.of(
                    APP_A_PACKAGE_NAME,
                    APP_A_33_PACKAGE_NAME,
                    APP_A_36_PACKAGE_NAME,
                    APP_ASM_OPT_OUT_PACKAGE_NAME,
                    APP_B_PACKAGE_NAME,
                    APP_B_33_PACKAGE_NAME,
                    APP_C_PACKAGE_NAME,
                    APP_C_33_PACKAGE_NAME);

    static final String SHELL_PACKAGE = "com.android.shell";
    // This can be long as the activity should start
    static final Duration ACTIVITY_FOCUS_TIMEOUT = Duration.ofSeconds(10);

    private static final Duration TEST_SERVICE_SETUP_TIMEOUT = Duration.ofSeconds(15);
    public static final Duration FOCUS_LOSS_TIMEOUT = Duration.ofSeconds(10);
    protected LogSeparator mLogSeparator;
    final List<TaskStateDump> mTaskStateDumps = new ArrayList<>();
    final long mTestStartTimeMs = SystemClock.elapsedRealtime();

    record ServiceConnectionCacheKey(ComponentName componentName, UserHandle userHandle) {}

    private final Map<ServiceConnectionCacheKey, FutureConnection<ITestService>>
            mServiceConnections = new HashMap<>();

    @Override
    @Before
    @CallSuper
    public void setUp() throws Exception {
        mLogSeparator = separateLogs();
        // press home button to clear any grace period that might have survived from previous test
        pressHomeButton();

        // disable SAW appopp (it's granted automatically when installed in CTS)
        for (String packageName : ALL_APPS) {
            AppOpsUtils.setOpMode(packageName, "android:system_alert_window", MODE_ERRORED);
            assertEquals(
                    AppOpsUtils.getOpMode(packageName, "android:system_alert_window"),
                    MODE_ERRORED);
        }

        super.setUp();

        for (String packageName : ALL_APPS) {
            final ComponentName backgroundActivity =
                    new ComponentName(packageName, APP_A_BACKGROUND_ACTIVITY.getClassName());
            assertNull(mWmState.getTaskByActivity(backgroundActivity));

            final ComponentName foregroundActivity =
                    new ComponentName(packageName, APP_A_FOREGROUND_ACTIVITY.getClassName());
            assertNull(mWmState.getTaskByActivity(foregroundActivity));

            runShellCommand("cmd deviceidle tempwhitelist -d 100000 " + packageName);
        }
        recordTaskStateDump("state before test");
    }

    @After
    public void tearDown() throws Exception {
        // We do this before anything else, because having an active device owner can prevent us
        // from being able to force stop apps. (b/142061276)
        for (String packageName : ALL_APPS) {
            final ComponentName simpleAdminReceiver =
                    new ComponentName(packageName, APP_A_SIMPLE_ADMIN_RECEIVER.getClassName());
            runWithShellPermissionIdentity(
                    () -> {
                        runShellCommand(
                                "dpm remove-active-admin --user 0 "
                                        + simpleAdminReceiver.flattenToString());
                        if (UserManager.isHeadlessSystemUserMode()) {
                            // Must also remove the PO from current user
                            runShellCommand(
                                    "dpm remove-active-admin --user cur "
                                            + simpleAdminReceiver.flattenToString());
                        }
                    });
            stopTestPackage(packageName);
            AppOpsUtils.reset(packageName);
        }
        AppOpsUtils.reset(SHELL_PACKAGE);
        for (FutureConnection<ITestService> fc : mServiceConnections.values()) {
            mContext.unbindService(fc);
        }
    }

    void assertPinnedStackDoesNotExist() {
        mWmState.assertDoesNotContainStack("Must not contain pinned stack.",
                WINDOWING_MODE_PINNED, ACTIVITY_TYPE_STANDARD);
    }
    void assertTaskStackIsEmpty(ComponentName sourceComponent) {
        Task task = mWmState.getTaskByActivity(sourceComponent);
        assertWithMessage("task for %s", sourceComponent.flattenToShortString()).that(task)
                .isNull();
    }

    void assertTaskStackHasComponents(ComponentName sourceComponent,
            ComponentName... expectedComponents) {
        assertTaskStackHasComponents(sourceComponent, false, expectedComponents);
    }

    void assertTaskStackHasComponents(
            ComponentName sourceComponent,
            boolean allowExtraComponents,
            ComponentName... expectedComponents) {
        Task task = mWmState.getTaskByActivity(sourceComponent);
        assertWithMessage("task for %s", sourceComponent.flattenToShortString()).that(task)
                .isNotNull();
        Log.d(TAG, "Task for " + sourceComponent.flattenToShortString() + ": " + task
                + " Activities: " + task.mActivities);
        List<String> actualNames = getActivityNames(task.mActivities);
        List<String> expectedNames = Arrays.stream(expectedComponents)
                .map((c) -> c.flattenToShortString()).collect(Collectors.toList());

        if (allowExtraComponents) {
            assertWithMessage("task activities" + allTaskStateDumps())
                    .that(actualNames)
                    .containsAtLeastElementsIn(expectedNames)
                    .inOrder();
        } else {
            assertWithMessage("task activities" + allTaskStateDumps())
                    .that(actualNames)
                    .containsExactlyElementsIn(expectedNames)
                    .inOrder();
        }
    }

    void assertTaskDoesNotHaveVisibleComponents(ComponentName sourceComponent,
            ComponentName... expectedComponents) {
        Task task = mWmState.getTaskByActivity(sourceComponent);
        Log.d(TAG, "Task for " + sourceComponent.flattenToShortString() + ": " + task);
        List<WindowManagerState.Activity> actual = getVisibleActivities(task.mActivities);
        Log.v(TAG, "Task activities: all=" + task.mActivities + ", visible=" + actual);
        if (actual == null) {
            return;
        }
        List<String> actualNames = getActivityNames(actual);
        List<String> expectedNames = Arrays.stream(expectedComponents)
                .map((c) -> c.flattenToShortString()).collect(Collectors.toList());

        assertWithMessage("task activities").that(actualNames).containsNoneIn(expectedNames);
    }

    List<WindowManagerState.Activity> getVisibleActivities(
            List<WindowManagerState.Activity> activities) {
        return activities.stream().filter(WindowManagerState.Activity::isVisible)
                .collect(Collectors.toList());
    }

    List<String> getActivityNames(List<WindowManagerState.Activity> activities) {
        return activities.stream().map(a -> a.getName()).collect(Collectors.toList());
    }

    class ActivityStartVerifier {
        private Intent mBroadcastIntent = new Intent();
        private Intent mLaunchIntent = new Intent();

        ActivityStartVerifier setupTaskWithForegroundActivity(ComponentName component) {
            return setupTaskWithForegroundActivity(component, -1);
        }

        ActivityStartVerifier setupTaskWithForegroundActivity(ComponentName component, int id) {
            Intent intent = new Intent();
            intent.setComponent(component);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.putExtra(CommonForegroundActivityExtras.ACTIVITY_ID, id);
            mContext.startActivity(intent);
            mWmState.waitForValidState(component);
            return this;
        }

        ActivityStartVerifier setupTaskWithEmbeddingActivity(ComponentName component) {
            Intent intent = new Intent();
            intent.setComponent(component);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(intent);
            mWmState.waitForValidState(component);
            return this;
        }

        ActivityStartVerifier startFromForegroundActivity(String action) {
            mBroadcastIntent.setAction(action);
            return this;
        }

        ActivityStartVerifier startFromForegroundActivity(String action, int id) {
            startFromForegroundActivity(action);
            mBroadcastIntent.putExtra(CommonForegroundActivityExtras.ACTIVITY_ID, id);
            return this;
        }

        ActivityStartVerifier startFromEmbeddingActivity(String action) {
            mBroadcastIntent.setAction(action);
            return this;
        }

        ActivityStartVerifier withBroadcastExtra(String key, boolean value) {
            mBroadcastIntent.putExtra(key, value);
            return this;
        }

        ActivityStartVerifier activity(ComponentName to) {
            mLaunchIntent.setComponent(to);
            mBroadcastIntent.putExtra(
                    CommonForegroundActivityExtras.LAUNCH_INTENTS, new Intent[] {mLaunchIntent});
            return this;
        }

        ActivityStartVerifier activity(ComponentName to, int id) {
            activity(to);
            mLaunchIntent.putExtra(CommonForegroundActivityExtras.ACTIVITY_ID, id);
            return this;
        }

        // Start an action, expecting the given activity's component name to be started
        // for this action.
        ActivityStartVerifier action(String action) {
            mLaunchIntent.setAction(action);
            mBroadcastIntent.putExtra(
                    CommonForegroundActivityExtras.LAUNCH_INTENTS, new Intent[] {mLaunchIntent});
            return this;
        }

        ActivityStartVerifier activityIntoNewTask(ComponentName to) {
            activity(to);
            mLaunchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return this;
        }

        ActivityStartVerifier allowCrossUidLaunch() {
            mLaunchIntent.putExtra(CommonForegroundActivityExtras.ALLOW_CROSS_UID, true);
            return this;
        }

        /**
         * Broadcasts the specified intents, asserts that the launch succeeded or failed, then
         * resets all ActivityStartVerifier state (i.e - intent component and flags) so the
         * ActivityStartVerifier can be reused.
         */
        ActivityStartVerifier executeAndAssertLaunch(boolean succeeds) {
            mContext.sendBroadcast(mBroadcastIntent);

            ComponentName launchedComponent = mLaunchIntent.getComponent();
            mWmState.waitForValidState(launchedComponent);
            if (succeeds) {
                assertActivityFocused(launchedComponent);
            } else {
                assertActivityNotFocused(launchedComponent);
            }

            // Reset intents to remove any added flags
            reset();
            return this;
        }

        void reset() {
            mBroadcastIntent = new Intent();
            mLaunchIntent = new Intent();
        }

        ActivityStartVerifier thenAssert(Runnable run) {
            run.run();
            return this;
        }

        ActivityStartVerifier thenAssertTaskStack(ComponentName... expectedComponents) {
            assertTaskStackHasComponents(expectedComponents[expectedComponents.length - 1],
                    expectedComponents);
            return this;
        }

        ActivityStartVerifier thenAssertTaskStackAtLeast(ComponentName... expectedComponents) {
            assertTaskStackHasComponents(
                    expectedComponents[expectedComponents.length - 1], true, expectedComponents);
            return this;
        }

        ActivityStartVerifier executeAndWaitForFocusLoss(ComponentName activityToLoseFocus) {
            mContext.sendBroadcast(mBroadcastIntent);
            waitForActivityState(
                    FOCUS_LOSS_TIMEOUT,
                    activityToLoseFocus,
                    WindowManagerState.STATE_PAUSED);

            // Reset intents to remove any added flags
            reset();
            return this;
        }

        ComponentName thenAssertTaskHasLostFocus(ComponentName taskWithoutFocus) {
            assertWithMessage("Task should have lost focus: " + taskWithoutFocus).that(
                            mWmState.getFocusedActivity())
                    .isNotEqualTo(getActivityName(taskWithoutFocus));
            return ComponentName.unflattenFromString(mWmState.getFocusedActivity());
        }

        /**
         * Asserts that the embedding task stack contains the expected split hierarchy.
         *
         * <pre>
         * | expectedRootActivity | expectedEmbeddedActivities |
         * |  root TaskFragment   |  embedded TaskFragment    |
         * |----------------------|----------------------------|
         * |                      |             A4             |  top
         * |                      |             A3             |
         * |          A1          |             A2             |  bottom
         * </pre>
         *
         * @param expectedEmbeddedActivities The expected activities in the embedded fragment, top
         *     to bottom
         * @param expectedRootActivity The expected activity in the root fragment
         */
        ActivityStartVerifier thenAssertEmbeddingTaskStack(
                ComponentName[] expectedEmbeddedActivities, ComponentName expectedRootActivity) {
            String expectedRootName = expectedRootActivity.flattenToShortString();
            List<String> expectedEmbeddedNames =
                    Arrays.stream(expectedEmbeddedActivities)
                            .map(ComponentName::flattenToShortString)
                            .toList();

            recordTaskStateDump("thenAssertEmbeddingTaskStack " + expectedRootName);

            // Poll WindowManagerState until TaskFragmentOrganizer finishes asynchronous split-pane
            // TaskFragment hierarchy composition and WMS dispatches updated container bounds.
            mWmState.waitForWithAmState(
                    wmState -> {
                        WindowManagerState.Task task =
                                wmState.getTaskByActivity(expectedRootActivity);
                        if (task == null) return false;
                        List<WindowManagerState.TaskFragment> fragments = task.getTaskFragments();
                        if (fragments.size() != 2) return false;

                        // 1. Resolve root TaskFragment (contains expectedRootName and has exactly 1
                        // activity)
                        WindowManagerState.TaskFragment rootFragment = null;
                        for (WindowManagerState.TaskFragment tf : fragments) {
                            List<WindowManagerState.Activity> acts = tf.getActivities();
                            if (acts.size() == 1
                                    && expectedRootName.equals(acts.get(0).getName())) {
                                rootFragment = tf;
                                break;
                            }
                        }
                        if (rootFragment == null) return false;

                        // 2. Embedded TaskFragment is the complementary container (fixes
                        // empty-array & self-embedding edge cases)
                        WindowManagerState.TaskFragment embeddedFragment =
                                (fragments.get(0) == rootFragment)
                                        ? fragments.get(1)
                                        : fragments.get(0);

                        // 3. Zero-allocation verification of embedded activities
                        List<WindowManagerState.Activity> embeddedActs =
                                embeddedFragment.getActivities();
                        if (embeddedActs.size() != expectedEmbeddedNames.size()) return false;
                        for (int i = 0; i < embeddedActs.size(); i++) {
                            if (!expectedEmbeddedNames
                                    .get(i)
                                    .equals(embeddedActs.get(i).getName())) {
                                return false;
                            }
                        }
                        return true;
                    },
                    "embedding task stack condition");

            recordTaskStateDump("thenAssertEmbeddingTaskStack verified " + expectedRootName);

            // Post-wait assertions with diagnostic state dumps
            String stateDumps = allTaskStateDumps();
            WindowManagerState.Task task = mWmState.getTaskByActivity(expectedRootActivity);
            assertWithMessage("Task for %s%s", expectedRootName, stateDumps).that(task).isNotNull();

            List<WindowManagerState.TaskFragment> fragments = task.getTaskFragments();
            assertWithMessage("TaskFragments count%s", stateDumps).that(fragments).hasSize(2);

            WindowManagerState.TaskFragment rootFragment = null;
            for (WindowManagerState.TaskFragment tf : fragments) {
                List<WindowManagerState.Activity> acts = tf.getActivities();
                if (acts.size() == 1 && expectedRootName.equals(acts.get(0).getName())) {
                    rootFragment = tf;
                    break;
                }
            }
            assertWithMessage("Root TaskFragment containing %s%s", expectedRootName, stateDumps)
                    .that(rootFragment)
                    .isNotNull();

            WindowManagerState.TaskFragment embeddedFragment =
                    (fragments.get(0) == rootFragment) ? fragments.get(1) : fragments.get(0);
            assertWithMessage("Embedded TaskFragment%s", stateDumps)
                    .that(embeddedFragment)
                    .isNotNull();

            List<String> actualRootNames =
                    rootFragment.getActivities().stream()
                            .map(WindowManagerState.Activity::getName)
                            .toList();
            assertWithMessage("Root fragment activities%s", stateDumps)
                    .that(actualRootNames)
                    .containsExactly(expectedRootName);

            List<String> actualEmbeddedNames =
                    embeddedFragment.getActivities().stream()
                            .map(WindowManagerState.Activity::getName)
                            .toList();
            assertWithMessage("Embedded fragment activities (top to bottom)%s", stateDumps)
                    .that(actualEmbeddedNames)
                    .containsExactlyElementsIn(expectedEmbeddedNames)
                    .inOrder();

            return this;
        }
    }

    /** Asserts the activity is the top focused activity among all displays before timeout. */
    protected void assertActivityFocused(ComponentName componentName) {
        assertActivityFocused(ACTIVITY_FOCUS_TIMEOUT, componentName);
    }

    /** Asserts the activity is now the top focused activity among all displays. */
    protected void assertActivityFocusedNoWait(ComponentName componentName) {
        assertActivityFocused(Duration.ofMillis(1), componentName);
    }

    /** Asserts the activity is the top focused activity on its own display before timeout. */
    protected void assertActivityFocusedOnMainDisplay(ComponentName componentName) {
        String activityName = getActivityName(componentName);
        waitForCondition(ACTIVITY_FOCUS_TIMEOUT,
                mWmState -> activityName.equals(mWmState.getTopActivityName(getMainDisplayId())));
        assertWithMessage(
                "activity " + activityName
                        + " should be on top of main display within "
                        + ACTIVITY_FOCUS_TIMEOUT)
                .that(mWmState.getTopActivityName(getMainDisplayId()))
                .isEqualTo(activityName);    }

    protected void assertActivityNotFocused(ComponentName componentName) {
        assertActivityNotFocused(ACTIVITY_FOCUS_TIMEOUT, componentName);
    }

    /**
     * Asserts the activity is focused before timeout.
     *
     * <p>Note: On Automotive multi-display targets, passenger displays run under visible background
     * user sessions and do not hold global WindowManager input focus. Therefore, on Automotive
     * multi-display devices, this check relaxes to verifying that the activity was launched.
     */
    protected void assertActivityFocused(Duration timeout, ComponentName componentName) {
        if (isCar() && supportsMultiDisplay()) {
            waitForCondition(timeout, wmState -> wmState.hasActivityState(componentName, WindowManagerState.STATE_RESUMED));
            recordTaskStateDump("assertActivityFocused " + componentName);
            assertWithMessage("activity " + componentName + " should be resumed within " + timeout)
                    .that(mWmState.hasActivityState(componentName, WindowManagerState.STATE_RESUMED))
                    .isTrue();
            return;
        }
        String activityName = getActivityName(componentName);
        waitForCondition(timeout, wmState -> activityName.equals(wmState.getFocusedActivity()));
        recordTaskStateDump("assertActivityFocused " + componentName);
        assertWithMessage(
                "activity " + activityName + " should be focused within "
                        + timeout
                        + allTaskStateDumps())
                .that(mWmState.getFocusedActivity())
                .isEqualTo(activityName);
    }

    /** Asserts the activity was launched and created in WindowManager (for Automotive targets). */
    protected void assertActivityLaunched(Duration timeout, ComponentName componentName) {
        String activityName = getActivityName(componentName);
        waitForCondition(timeout, wmState -> wmState.containsActivity(componentName));
        recordTaskStateDump("assertActivityLaunched " + componentName);
        boolean isLaunched = mWmState.containsActivity(componentName);
        assertWithMessage("activity " + activityName + " should be launched within " + timeout)
                .that(isLaunched)
                .isTrue();
    }

    protected void assertActivityLaunched(ComponentName componentName) {
        assertActivityLaunched(ACTIVITY_FOCUS_TIMEOUT, componentName);
    }

    /**
     * Asserts the activity is not focused/resumed until timeout.
     *
     * <p>Note: On Automotive multi-display targets, an activity launched on a secondary display does
     * not acquire global WindowManager input focus. To properly verify that an activity launch was
     * blocked (including when the activity already exists lower in the task stack), this check
     * verifies that the activity is not in the RESUMED state on any display.
     */
    protected void assertActivityNotFocused(Duration timeout, ComponentName componentName) {
        if (isCar() && supportsMultiDisplay()) {
            // Wait for the failure condition (activity becoming RESUMED) or until timeout.
            waitForCondition(timeout, wmState -> wmState.hasActivityState(componentName, WindowManagerState.STATE_RESUMED));
            recordTaskStateDump("assertActivityNotFocused " + componentName);
            assertWithMessage(
                            "activity "
                                    + componentName
                                    + " should NOT be resumed within "
                                    + timeout)
                    .that(
                            mWmState.hasActivityState(
                                    componentName, WindowManagerState.STATE_RESUMED))
                    .isFalse();
            return;
        }
        String activityName = getActivityName(componentName);
        waitForCondition(timeout, wmState -> activityName.equals(wmState.getFocusedActivity()));
        recordTaskStateDump("assertActivityNotFocused " + componentName);
        assertWithMessage(
                        "activity " + activityName + " should NOT be focused within "
                                + timeout
                                + " but was after "
                                + (Duration.ofMillis(SystemClock.elapsedRealtime() - mTestStartTimeMs))
                                + allTaskStateDumps())
                .that(mWmState.getFocusedActivity())
                .isNotEqualTo(activityName);
    }

    /** Asserts the activity was not launched in WindowManager (for Automotive targets). */
    protected void assertActivityNotLaunched(Duration timeout, ComponentName componentName) {
        String activityName = getActivityName(componentName);
        // Wait for the failure condition (activity appearing) or until timeout.
        waitForCondition(timeout, wmState -> wmState.containsActivity(componentName));
        recordTaskStateDump("assertActivityNotLaunched " + componentName);
        assertWithMessage("activity " + activityName + " should not be launched")
                .that(mWmState.containsActivity(componentName))
                .isFalse();
    }

    protected void assertActivityNotLaunched(ComponentName componentName) {
        assertActivityNotLaunched(ACTIVITY_FOCUS_TIMEOUT, componentName);
    }

    protected void assertPackageNotFocused(String packageName) {
        assertPackageNotFocused(ACTIVITY_FOCUS_TIMEOUT, packageName);
    }

    /** Asserts the package is not focused until timeout. */
    protected void assertPackageNotFocused(Duration timeout, String packageName) {
        waitForCondition(
                timeout,
                mWmState1 ->
                        // mWmState.hasActivityState(componentName,
                        // WindowManagerState.STATE_RESUMED)
                        mWmState1.getFocusedActivity().startsWith(packageName));
        recordTaskStateDump("assertAppNotFocused " + packageName);
        assertWithMessage(
                        "packageName "
                                + packageName
                                + " should NOT be focused within "
                                + timeout
                                + " but was after "
                                + (Duration.ofMillis(
                                        SystemClock.elapsedRealtime() - mTestStartTimeMs))
                                + allTaskStateDumps())
                .that(mWmState.getFocusedActivity())
                .doesNotContain(packageName + "/");
    }

    protected TestServiceClient getTestService(ComponentName componentName) throws Exception {
        return getTestService(componentName, mContext.getUser());
    }

    protected TestServiceClient getTestService(ComponentName componentName, UserHandle userhandle)
            throws Exception {
        ServiceConnectionCacheKey cacheKey =
                new ServiceConnectionCacheKey(componentName, userhandle);
        FutureConnection<ITestService> futureConnection = mServiceConnections.get(cacheKey);
        if (futureConnection == null) {
            // need to setup new test service connection for the component
            Intent bindIntent = new Intent();
            bindIntent.setComponent(componentName);
            futureConnection = new FutureConnection<>(ITestService.Stub::asInterface);
            mServiceConnections.put(cacheKey, futureConnection);
            boolean success =
                    mContext.bindServiceAsUser(
                            bindIntent, futureConnection, Context.BIND_AUTO_CREATE, userhandle);
            assertTrue("Failed to setup " + componentName.toString(), success);
        }
        ITestService testService = futureConnection.get(TEST_SERVICE_SETUP_TIMEOUT.toMillis());
        if (!testService.asBinder().isBinderAlive()) {
            fail("test service process is dead (" + componentName + ")");
        }
        return new TestServiceClient(testService);
    }

    private void waitForCondition(Duration timeout, Predicate<WindowManagerStateHelper> predicate) {
        long endTime = SystemClock.elapsedRealtime() + timeout.toMillis();
        while (endTime > SystemClock.elapsedRealtime()) {
            recordTaskStateDump("waitForCondition"); // computes mWmState!
            if (predicate.test(mWmState)) {
                break;
            }
            SystemClock.sleep(200);
        }
    }

    void dumpWc(List<String> result, String prefix, WindowManagerState.WindowContainer wc) {
        StringBuilder title = new StringBuilder();
        title.append(prefix + "-name: " + wc.mName + " (" + wc.getClass() + ")");
        if (wc.isVisible()) {
            title.append(" VISIBLE");
        }
        if (wc.isFullscreen()) {
            title.append(" FULLSCREEN");
        }
        if (wc instanceof Task t) {
            title.append(" taskId: " + t.getTaskId());
            title.append(" display: " + t.mDisplayId);
        }
        if (wc instanceof WindowManagerState.TaskFragment t) {
            title.append(" display: " + t.mDisplayId);
        }
        if (wc instanceof WindowManagerState.Activity a) {
            title.append(" type: " + a.getActivityType());
            title.append(" " + a.getState());
        }
        if (wc.getBounds() != null) {
            title.append(" bounds:" + wc.getBounds().toShortString());
        }
        result.add(title.toString());
        dumpWc(result, prefix, wc.getChildren());
    }

    void dumpWc(
            List<String> result,
            String prefix,
            List<? extends WindowManagerState.WindowContainer> wcList) {
        for (WindowManagerState.WindowContainer w : wcList) {
            dumpWc(result, prefix + "  ", w);
        }
    }

    String taskToString(Task t) {
        List<String> result = new ArrayList<>();
        dumpWc(result, "", t);
        return String.join("\n", result);
    }

    record TaskStateDump(
            String name, Instant t, long elapsedRealtimeMs, String meta, List<String> taskStates) {}

    /**
     * Records the current task state for debugging purposes.
     *
     * <p>The progression of state can be retrieved with {@link #allTaskStateDumps()}.
     *
     * @param name A name associated with the point in time the state was recorded.
     */
    public void recordTaskStateDump(String name) {
        mWmState.computeState();
        mTaskStateDumps.add(
                new TaskStateDump(
                        name,
                        Instant.now(),
                        SystemClock.elapsedRealtime(),
                        "focused: "
                                + mWmState.getFocusedActivity()
                                + " displays: "
                                + mWmState.getDisplays(),
                        mWmState.getRootTasks().stream().map(this::taskToString).toList()));
    }

    /**
     * Return a dump of the state progression (as recorded by {@link #recordTaskStateDump(String)}.
     *
     * <p>The text representation is intended to be read by humans and the format may change.
     */
    public String allTaskStateDumps() {
        recordTaskStateDump("final");
        StringBuilder sb = new StringBuilder();
        TaskStateDump lastDump = new TaskStateDump("none", Instant.EPOCH, 0, "none", List.of());
        for (TaskStateDump dump : mTaskStateDumps) {
            if ("waitForCondition".equals(dump.name)
                    && "waitForCondition".equals(lastDump.name)
                    && dump.meta.equals(lastDump.meta)
                    && dump.taskStates.equals(lastDump.taskStates)) {
                // this is just waiting for a change that didn't happen yet
                continue;
            }
            sb.append(
                    "\n----- "
                            + dump.name
                            + " t="
                            + Duration.ofMillis(dump.elapsedRealtimeMs - mTestStartTimeMs)
                            + " ("
                            + dump.t
                            + ") -----\n");
            if (!dump.meta.equals(lastDump.meta)) {
                sb.append(dump.meta + "\n");
            }
            if (!dump.taskStates.equals(lastDump.taskStates)) {
                for (String s : dump.taskStates) {
                    if (lastDump.taskStates.contains(s)) {
                        sb.append(s.substring(0, s.indexOf("\n")) + " <unchanged>");
                    } else {
                        sb.append(s);
                    }
                    sb.append("\n");
                }
            }
            lastDump = dump;
        }
        return sb.toString();
    }

    protected void waitAndAssertActivityRemoved(ComponentName componentName) {
        recordTaskStateDump("waitAndAssertActivityRemoved " + getActivityName(componentName));
        try {
            mWmState.waitAndAssertActivityRemoved(componentName);
            recordTaskStateDump("activityRemoved " + getActivityName(componentName));
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + "\n" + allTaskStateDumps());
        }
    }

    protected void waitForActivityResumed(Duration timeout, ComponentName activityName) {
        waitForActivityResumed((int) timeout.toMillis(), activityName);
    }

    protected void waitForActivityState(Duration timeout, ComponentName activity, String state) {
        waitForActivityState((int) timeout.toMillis(), activity, state);
    }

    /** Asserts that an activity launch was strictly blocked by BAL (logging BAL_BLOCK). */
    protected void assertActivityStartBlockedByBal(ComponentName activity) {
        if (isCar() && supportsMultiDisplay()) {
            assertActivityStartBlockedByBalOrAsm(activity);
            return;
        }
        assertBalLogMatches(activity, "BAL_BLOCK");
    }

    /**
     * Asserts that an activity launch was blocked by BAL or Activity Security Mode (ASM).
     *
     * <p>Note: When a background activity launch is aborted by ASM in a shared task stack or on
     * Automotive multi-window targets, the system aborts the launch with result code 102
     * (START_ABORTED), but the START log line prints BAL_ALLOW_FOREGROUND because App A owns the
     * visible task container.
     */
    protected void assertActivityStartBlockedByBalOrAsm(ComponentName activity) {
        assertBalLogMatches(activity, "BAL_BLOCK|(BAL_ALLOW_.*result code=102)");
    }

    protected void assertActivityStartAllowedByBal(ComponentName activity, String balCode) {
        assertBalLogMatches(activity, balCode);
    }

    protected void assertBalLogMatches(ComponentName activity, String balCodePattern) {
        boolean found = false;
        String expectedCmp = "cmp=" + activity.flattenToShortString();
        String[] logs = null;
        final Pattern balPattern = Pattern.compile(balCodePattern);
        for (int i = 0; i < 40; i++) {
            logs =
                    getDeviceLogsForComponents(
                            mLogSeparator, "ActivityTaskManager", "ActivityStarter");
            for (String log : logs) {
                if (log.contains(expectedCmp) && balPattern.matcher(log).find()) {
                    found = true;
                    break;
                }
            }
            if (found) {
                break;
            }
            SystemClock.sleep(200);
        }
        assertTrue(
                "Expected log line containing '"
                        + expectedCmp
                        + "' matching regex '"
                        + balCodePattern
                        + "', but received logs:\n"
                        + String.join("\n", logs != null ? logs : new String[0]),
                found);
    }
}
