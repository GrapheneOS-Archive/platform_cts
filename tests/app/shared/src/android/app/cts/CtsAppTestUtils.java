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
 * limitations under the License.
 */

package android.app.cts;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.Instrumentation;
import android.app.KeyguardManager;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import android.os.Process;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.AppOpsUtils;
import com.android.compatibility.common.util.CommonTestUtils;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;

import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;

public class CtsAppTestUtils {
    private static final long APP_TASK_TIMEOUT_MS = 5000;
    private static final String TAG = CtsAppTestUtils.class.getName();

    public static String executeShellCmd(Instrumentation instrumentation, String cmd)
            throws Exception {
        final String result = SystemUtil.runShellCommand(instrumentation, cmd);
        Log.d(TAG, String.format("Output for '%s': %s", cmd, result));
        return result;
    }

    public static boolean isScreenInteractive(Context context) {
        final PowerManager powerManager =
                (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return powerManager.isInteractive();
    }

    public static boolean isKeyguardLocked(Context context) {
        final KeyguardManager keyguardManager =
                (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        return keyguardManager.isKeyguardLocked();
    }

    public static void turnScreenOn(Instrumentation instrumentation, Context context)
            throws Exception {
        executeShellCmd(instrumentation, "input keyevent KEYCODE_WAKEUP");
        executeShellCmd(instrumentation, "wm dismiss-keyguard");
        // Wait for the display to turn on (interactive) and the keyguard to be dismissed.
        // Unlocking the keyguard is asynchronous and can take significantly longer on slow virtual
        // devices (e.g. keyguard transition animations under emulator CPU load).
        CommonTestUtils.waitUntil("Device does not wake up after 5 seconds", 5,
                () -> isScreenInteractive(context));
        CommonTestUtils.waitUntil("Device does not unlock after 30 seconds", 30,
                () -> !isKeyguardLocked(context));
    }

    public static String makeUidIdle(Instrumentation instrumentation, String packageName)
            throws Exception {
        // Force app to go idle now
        String cmd = "am make-uid-idle " + packageName;
        return executeShellCmd(instrumentation, cmd);
    }

    public static void unstopApp(String packageName, int userId) throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        final String cmd = String.format("cmd package unstop --user %d %s", userId, packageName);
        executeShellCmd(instrumentation, cmd);
    }

    /** Clear the bad process state for the given process name for the current user. */
    public static void clearBadProcess(String processName) throws Exception {
        clearBadProcess(processName, Process.myUserHandle().getIdentifier());
    }

    /** Clear the bad process state for the given process name and user ID. */
    public static void clearBadProcess(String processName, int userId) throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        final String cmd =
                String.format("cmd activity clear-bad-process --user %d %s", userId, processName);
        executeShellCmd(instrumentation, cmd);
    }

    /**
     * Bypass the Background Activity Launch restriction for the provided packages as long as the
     * returned AutoCloseable is open.
     */
    public static AutoCloseable allowBackgroundActivityLaunch(String... packageNames)
            throws IOException {
        // Allow the packages to launch activities from background via AppOp.
        for (String packageName : packageNames) {
            AppOpsUtils.setOpMode(
                    packageName,
                    AppOpsManager.OPSTR_SYSTEM_EXEMPT_FROM_ACTIVITY_BG_START_RESTRICTION,
                    AppOpsManager.MODE_ALLOWED);
        }

        // Revoke the exemption when the AutoCloseable is closed.
        return () -> {
            for (String packageName : packageNames) {
                AppOpsUtils.setOpMode(
                        packageName,
                        AppOpsManager.OPSTR_SYSTEM_EXEMPT_FROM_ACTIVITY_BG_START_RESTRICTION,
                        AppOpsManager.MODE_DEFAULT);
            }
        };
    }

    /**
     * Find a line containing {@code label} in {@code lines}.
     */
    public static String findLine(String[] lines, CharSequence label) {
        for (String line : lines) {
            if (line.contains(label)) {
                return line;
            }
        }
        return null;
    }

    /**
     * This method returns the ambiguously nullable platform type <code>T!</code> in Kotlin.
     * This allows Kotlin tests cases to pass <code>null</code> to a Java method parameter annotated
     * with <code>@NonNull</code>, which can be important for validating that the Java code under
     * test implements runtime <code>null</code> checks.
     */
    public static <T> T platformNull() {
        return null;
    }

    /**
     * @return all the {@link ActivityManager.AppTask}s for the current app.
     */
    public static List<ActivityManager.AppTask> getAppTasks(Context context) {
        ActivityManager am = context.getSystemService(ActivityManager.class);
        return am.getAppTasks();
    }

    /**
     * @return the {@link ActivityManager.AppTask} for the associated activity.
     */
    public static ActivityManager.AppTask getAppTask(
            List<ActivityManager.AppTask> tasks, Activity activity) {
        for (ActivityManager.AppTask task : tasks) {
            final ActivityManager.RecentTaskInfo taskInfo = task.getTaskInfo();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (taskInfo.taskId == activity.getTaskId()) {
                    return task;
                }
            } else {
                if (taskInfo.id == activity.getTaskId()) {
                    return task;
                }
            }
        }
        return null;
    }

    /**
     * @return the {@link ActivityManager.AppTask} for the associated activity.
     */
    public static ActivityManager.AppTask getAppTask(Context context, Activity activity) {
        PollingCheck.waitFor(APP_TASK_TIMEOUT_MS,
                () -> getAppTask(getAppTasks(context), activity) != null,
                "Waiting for app task");
        return getAppTask(getAppTasks(context), activity);
    }

    /**
     * Remove all {@link ActivityManager.AppTask}s for the current app.
     */
    public static void removeAllAppTasks(Context context) {
        List<ActivityManager.AppTask> tasks = getAppTasks(context);
        for (ActivityManager.AppTask task : tasks) {
            try {
                task.finishAndRemoveTask();
            } catch (IllegalArgumentException e) {
                // There may be a timing issue that the task is removing.
                Log.w(TAG, "Task=" + task + " does not exist.");
            }
        }
        PollingCheck.waitFor(APP_TASK_TIMEOUT_MS,
                () -> getAppTasks(context).isEmpty(),
                "Expected no app tasks after all removed");
    }

    /**
     * Wait for a condition to be met, or fail the test.
     */
    public static void waitAndAssertCondition(BooleanSupplier condition, String failMsgContext) {
        PollingCheck.waitFor(APP_TASK_TIMEOUT_MS, condition, "Timed out waiting for: "
                + failMsgContext);
    }
}
