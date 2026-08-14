/*
 * Copyright (C) 2018 The Android Open Source Project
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

package android.app.cts;

import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;
import static android.app.cts.CtsAppTestUtils.getAppTask;
import static android.app.cts.CtsAppTestUtils.getAppTasks;
import static android.app.cts.CtsAppTestUtils.removeAllAppTasks;
import static android.app.cts.CtsAppTestUtils.waitAndAssertCondition;
import static android.content.Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS;
import static android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK;
import static android.content.Intent.FLAG_ACTIVITY_NEW_DOCUMENT;
import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Instrumentation;
import android.app.stubs.MockActivity;
import android.app.stubs.MockListActivity;
import android.app.stubs.MockTopResumedReporterActivity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import androidx.test.filters.FlakyTest;
import androidx.test.filters.MediumTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleCallback;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitor;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * atest CtsAppTestCases:AppTaskTests
 */
@MediumTest
@FlakyTest(detail = "Can be promoted to pre-submit once confirmed stable.")
@RunWith(AndroidJUnit4.class)
public class AppTaskTests {

    private static final String TAG = AppTaskTests.class.getSimpleName();

    private static final String EXTRA_KEY = "key";
    private static final String EXTRA_VALUE = "some_value";

    private Instrumentation mInstrumentation;
    private ActivityLifecycleMonitor mLifecycleMonitor;
    private Context mTargetContext;

    @Rule
    public ActivityTestRule<MockActivity> mActivityRule =
            new ActivityTestRule<MockActivity>(
                    MockActivity.class, false /* initialTouchMode */, false /* launchActivity */) {
        @Override
        public Intent getActivityIntent() {
            Intent intent = new Intent();
            intent.setFlags(FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_NEW_DOCUMENT
                    | FLAG_ACTIVITY_MULTIPLE_TASK);
            intent.putExtra(EXTRA_KEY, EXTRA_VALUE);
            return intent;
        }
    };

    @Before
    public void setUp() throws Exception {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mLifecycleMonitor = ActivityLifecycleMonitorRegistry.getInstance();
        mTargetContext = mInstrumentation.getTargetContext();
        removeAllAppTasks(mTargetContext);
    }

    /**
     * Launch an activity and ensure it is in the app task list.
     */
    @Test
    public void testSingleAppTask() throws Exception {
        final Activity a1 = mActivityRule.launchActivity(null);
        final List<ActivityManager.AppTask> appTasks = getAppTasks(mTargetContext);
        assertTrue(appTasks.size() == 1);
        assertTrue(appTasks.get(0).getTaskInfo().topActivity.equals(a1.getComponentName()));
    }

    /**
     * Launch a couple tasks and ensure they are in the app tasks list.
     */
    @Test
    public void testMultipleAppTasks() throws Exception {
        final ArrayList<Activity> activities = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            activities.add(mActivityRule.launchActivity(null));
        }
        final List<ActivityManager.AppTask> appTasks = getAppTasks(mTargetContext);
        assertTrue(appTasks.size() == activities.size());
        for (int i = 0; i < appTasks.size(); i++) {
            assertTrue(appTasks.get(i).getTaskInfo().topActivity.equals(
                    activities.get(i).getComponentName()));
        }
    }

    /**
     * Remove an app task and ensure that it is actually removed.
     */
    @Test
    public void testFinishAndRemoveTask() throws Exception {
        final Activity a1 = mActivityRule.launchActivity(null);
        waitAndAssertCondition(() -> getAppTasks(mTargetContext).size() == 1,
                "Expected 1 running task");
        getAppTask(mTargetContext, a1).finishAndRemoveTask();
        waitAndAssertCondition(() -> getAppTasks(mTargetContext).isEmpty(),
                "Expected no running tasks");
    }

    /**
     * Ensure that moveToFront will bring the first activity forward.
     */
    @Test
    public void testMoveToFront() throws Exception {
        final Intent firstActivityIntent = new Intent();
        firstActivityIntent.setComponent(
                new ComponentName(mTargetContext, MockTopResumedReporterActivity.class));
        firstActivityIntent.setFlags(FLAG_ACTIVITY_NEW_TASK);
        MockTopResumedReporterActivity firstActivity =
                (MockTopResumedReporterActivity) mInstrumentation.startActivitySync(
                        firstActivityIntent);

        // Launch fullscreen activity as an another task to hide the first activity
        final Intent secondActivityIntent = new Intent();
        secondActivityIntent.setComponent(new ComponentName(mTargetContext, MockActivity.class));
        secondActivityIntent.setFlags(FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_NEW_DOCUMENT
                    | FLAG_ACTIVITY_MULTIPLE_TASK);
        final ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchWindowingMode(WINDOWING_MODE_FULLSCREEN);
        mInstrumentation.startActivitySync(secondActivityIntent, options.toBundle());
        waitAndAssertCondition(() -> !firstActivity.isTopResumed,
                "First activity is not top resumed");
        final BooleanValue targetResumed = new BooleanValue();
        mLifecycleMonitor.addLifecycleCallback(new ActivityLifecycleCallback() {
            public void onActivityLifecycleChanged(Activity activity, Stage stage) {
                if (activity == firstActivity && stage == Stage.RESUMED) {
                    targetResumed.value = true;
                }
            }
        });

        final ActivityManager.AppTask appTask = getAppTask(mTargetContext, firstActivity);
        appTask.moveToFront();
        // Different form factors may force tasks to be multi-window (e.g. in freeform windowing
        // mode). a1 would still be resumed and visible without a lifecycle change even when
        // another activity is launched in this case.
        if (!firstActivity.isInMultiWindowMode()) {
            waitAndAssertCondition(() -> targetResumed.value,
                    "Expected activity brought to front and resumed");
        }
        waitAndAssertCondition(() -> appTask.getTaskInfo().isVisible(), "Waiting for task visible");
        assertEquals(appTask.getTaskInfo().topActivity, firstActivity.getComponentName());
        waitAndAssertCondition(() -> firstActivity.isTopResumed,
                "First activity is top resumed");
    }

    /**
     * Ensure that starting a new activity in the same task results in two activities in the task.
     */
    @Test
    public void testStartActivityInTask_NoNewTask() throws Exception {
        final Activity a1 = mActivityRule.launchActivity(null);
        final ActivityManager.AppTask task = getAppTask(mTargetContext, a1);
        final Intent intent = new Intent();
        intent.setComponent(new ComponentName(mTargetContext, MockListActivity.class));
        task.startActivity(mTargetContext, intent, null);
        waitAndAssertCondition(() -> {
            final ActivityManager.AppTask appTask = getAppTask(getAppTasks(mTargetContext), a1);
            return appTask != null && appTask.getTaskInfo().numActivities == 2;
        }, "Waiting for activity launch");

        final ActivityManager.RecentTaskInfo taskInfo = task.getTaskInfo();
        assertTrue(taskInfo.numActivities == 2);
        assertTrue(taskInfo.baseActivity.equals(a1.getComponentName()));
        assertTrue(taskInfo.topActivity.equals(intent.getComponent()));
    }

    /**
     * Ensure that an activity with FLAG_ACTIVITY_NEW_TASK causes the task to be brought forward
     * and the new activity not being started.
     */
    @Test
    public void testStartActivityInTask_NewTask() throws Exception {
        final Activity a1 = mActivityRule.launchActivity(null);
        final ActivityManager.AppTask task = getAppTask(mTargetContext, a1);
        final Intent intent = new Intent();
        intent.setComponent(new ComponentName(mTargetContext, MockActivity.class));
        intent.setFlags(FLAG_ACTIVITY_NEW_TASK);
        task.startActivity(mTargetContext, intent, null);

        final ActivityManager.RecentTaskInfo taskInfo = task.getTaskInfo();
        assertTrue(taskInfo.numActivities == 1);
        assertTrue(taskInfo.baseActivity.equals(a1.getComponentName()));
    }

    /**
     * Ensure that the activity that is excluded from recents is reflected in the recent task info.
     */
    @Test
    public void testSetExcludeFromRecents() throws Exception {
        final Activity a1 = mActivityRule.launchActivity(null);
        final ActivityManager.AppTask t1 = getAppTask(mTargetContext, a1);

        t1.setExcludeFromRecents(true);
        assertTrue((t1.getTaskInfo().baseIntent.getFlags() & FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                != 0);
        t1.setExcludeFromRecents(false);
        assertTrue((t1.getTaskInfo().baseIntent.getFlags() & FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                == 0);
    }

    /**
     * Ensure that the activity has the extras from the base intent.
     */
    @Test
    @ApiTest(apis = {"android.app.ActivityManager.AppTask#getTaskInfo"})
    public void testBaseIntentHasExtras() throws Exception {
        final Activity a1 = mActivityRule.launchActivity(null);
        final List<ActivityManager.AppTask> appTasks = getAppTasks(mTargetContext);
        final ActivityManager.AppTask t1 = appTasks.get(0);
        assertTrue(t1.getTaskInfo().baseIntent.getStringExtra(EXTRA_KEY).equals(EXTRA_VALUE));
    }

    private class BooleanValue {
        boolean value;
    }
}
