/*
 * Copyright (C) 2016 The Android Open Source Project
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

import static android.app.WindowConfiguration.ACTIVITY_TYPE_DREAM;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_HOME;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_RECENTS;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_STANDARD;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_UNDEFINED;
import static android.app.WindowConfiguration.WINDOWING_MODE_UNDEFINED;
import static android.server.wm.ComponentNameUtils.getActivityName;
import static android.server.wm.ProtoExtractors.extract;
import static android.server.wm.StateLogger.log;
import static android.server.wm.StateLogger.logE;
import static android.server.wm.TestTaskOrganizer.INVALID_TASK_ID;
import static android.util.DisplayMetrics.DENSITY_DEFAULT;
import static android.view.Display.DEFAULT_DISPLAY;
import static android.window.DisplayAreaOrganizer.FEATURE_IME;
import static android.window.DisplayAreaOrganizer.FEATURE_UNDEFINED;

import static androidx.test.InstrumentationRegistry.getInstrumentation;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.fail;

import android.app.ActivityTaskManager;
import android.app.UiAutomation;
import android.content.ComponentName;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.WindowInsets;
import android.view.WindowManager.LayoutParams;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.internal.tracing.winscope.protos.lite.Displaycutout.DisplayCutoutProto;
import com.android.internal.tracing.winscope.protos.lite.Displayinfo.DisplayInfoProto;
import com.android.internal.tracing.winscope.protos.lite.Insets.InsetsProto;
import com.android.internal.tracing.winscope.protos.lite.Insetssource.InsetsSourceProto;
import com.android.internal.tracing.winscope.protos.lite.Insetsstate.InsetsStateProto;
import com.android.internal.tracing.winscope.protos.lite.Rect.RectProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.ActivityRecordProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.AppTransitionProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.BackNavigationProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.ConfigurationContainerProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.DisplayAreaProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.DisplayContentProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.DisplayFramesProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.DisplayRotationProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.IdentifierProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.InsetsSourceProviderProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.InsetsStateControllerProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.KeyguardControllerProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.KeyguardServiceDelegateProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.PinnedTaskControllerProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.RootWindowContainerProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.TaskFragmentProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.TaskProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.WindowContainerChildProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.WindowContainerProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.WindowFramesProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.WindowManagerServiceDumpProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.WindowStateAnimatorProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.WindowStateProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.WindowSurfaceControllerProto;
import com.android.internal.tracing.winscope.protos.lite.Windowmanagerservice.WindowTokenProto;

import com.google.protobuf.InvalidProtocolBufferException;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class WindowManagerState {

    public static final String STATE_INITIALIZING = "INITIALIZING";
    public static final String STATE_STARTED = "STARTED";
    public static final String STATE_RESUMED = "RESUMED";
    public static final String STATE_PAUSING = "PAUSING";
    public static final String STATE_PAUSED = "PAUSED";
    public static final String STATE_STOPPING = "STOPPING";
    public static final String STATE_STOPPED = "STOPPED";
    public static final String STATE_DESTROYED = "DESTROYED";
    public static final String APP_STATE_IDLE = "APP_STATE_IDLE";
    public static final String APP_STATE_RUNNING = "APP_STATE_RUNNING";

    private static final String DUMPSYS_WINDOW = "dumpsys window -a --proto";
    private static final String STARTING_WINDOW_PREFIX = "Starting ";
    private static final String DEBUGGER_WINDOW_PREFIX = "Waiting For Debugger: ";
    /** @see WindowManager.LayoutParams */
    private static final int TYPE_NAVIGATION_BAR = 2019;
    /** @see WindowManager.LayoutParams */
    private static final int TYPE_NAVIGATION_BAR_PANEL = 2024;
    /** @see WindowManager.LayoutParams */
    private static final int TYPE_NOTIFICATION_SHADE = 2040;

    /** Whether accessibility services should be suppressed when taking the WindowManager dump. */
    private boolean mSuppressAccessibilityServices = true;

    private RootWindowContainer mRoot = null;
    // Displays in z-order with the top most at the front of the list, starting with primary.
    private final List<DisplayContent> mDisplays = new ArrayList<>();
    /**
     * Root tasks in z-order with the top most at the front of the list, starting with primary
     * display.
     */
    private final List<Task> mRootTasks = new ArrayList<>();
    // Windows in z-order with the top most at the front of the list.
    private final List<WindowState> mWindowStates = new ArrayList<>();
    private KeyguardControllerState mKeyguardControllerState;
    private KeyguardServiceDelegateState mKeyguardServiceDelegateState;
    private final List<String> mPendingActivities = new ArrayList<>();
    private int mTopFocusedTaskId = -1;
    private int mFocusedDisplayId = DEFAULT_DISPLAY;
    private String mFocusedWindow = null;
    private String mFocusedApp = null;
    private String mTopResumedActivityRecord = null;
    final SparseArray<ArrayList<String>> mResumedActivitiesInRootTasks = new SparseArray<>();
    final List<String> mResumedActivitiesInDisplays = new ArrayList<>();
    private Rect mDefaultPinnedStackBounds = new Rect();
    private Rect mPinnedStackMovementBounds = new Rect();
    private String mInputMethodWindowAppToken = null;
    private boolean mSanityCheckFocusedWindow = true;
    private boolean mWindowFramesValid;
    private BackNavigationState mBackNavigationState;

    static String appStateToString(int appState) {
        switch (appState) {
            case AppTransitionProto.AppState.APP_STATE_IDLE_VALUE:
                return "APP_STATE_IDLE";
            case AppTransitionProto.AppState.APP_STATE_READY_VALUE:
                return "APP_STATE_READY";
            case AppTransitionProto.AppState.APP_STATE_RUNNING_VALUE:
                return "APP_STATE_RUNNING";
            case AppTransitionProto.AppState.APP_STATE_TIMEOUT_VALUE:
                return "APP_STATE_TIMEOUT";
            default:
                fail("Invalid AppTransitionState");
                return null;
        }
    }

    /**
     * For a given WindowContainer, traverse down the hierarchy and add all children of type
     * {@code T} to {@code outChildren}.
     */
    private static <T extends WindowContainer> void collectDescendantsOfType(Class<T> clazz,
            WindowContainer root, List<T> outChildren) {
        collectDescendantsOfTypeIf(clazz, t -> true, root, outChildren);
    }

    /**
     * For a given WindowContainer, traverse down the hierarchy and add all children of type
     * {@code T} to {@code outChildren} if the child passes the test {@code predicate}.
     */
    private static <T extends WindowContainer> void collectDescendantsOfTypeIf(Class<T> clazz,
            Predicate<T> predicate, WindowContainer root, List<T> outChildren) {
        // Traverse top to bottom
        for (int i = root.mChildren.size()-1; i >= 0; i--) {
            final WindowContainer child = root.mChildren.get(i);
            if (clazz.isInstance(child)) {
                if(predicate.test(clazz.cast(child))) {
                    outChildren.add(clazz.cast(child));
                }
            }
            collectDescendantsOfTypeIf(clazz, predicate, child, outChildren);
        }
    }

    /**
     * For a given WindowContainer, traverse down the hierarchy and add all immediate children of
     * type {@code T} to {@code outChildren}.
     */
    private static <T extends WindowContainer> void collectChildrenOfType(Class<T> clazz,
            WindowContainer root, List<T> outChildren) {
        for (int i = root.mChildren.size()-1; i >= 0; i--) {
            final WindowContainer child = root.mChildren.get(i);
            if (clazz.isInstance(child)) {
                outChildren.add(clazz.cast(child));
            }
        }
    }

    /** Enable/disable the mFocusedWindow check during the computeState. */
    public void setSanityCheckWithFocusedWindow(boolean sanityCheckFocusedWindow) {
        mSanityCheckFocusedWindow = sanityCheckFocusedWindow;
    }

    /** Return a retry reason if the retry should occur, null otherwise */
    private String shouldRetry() {
        if (mRootTasks.isEmpty()) {
            return "No root tasks found";
        }
        if (mTopFocusedTaskId == -1) {
            return "mTopFocusedTaskId == -1";
        }
        if (mWindowStates.isEmpty()) {
            return "No windows found";
        }
        if (mFocusedApp == null) {
            return "No focused app found";
        }
        if (mSanityCheckFocusedWindow && mFocusedWindow == null) {
            return "No focused window found";
        }
        if (!mWindowFramesValid) {
            return "Window frames not valid";
        }
        if ((mTopResumedActivityRecord == null || mResumedActivitiesInRootTasks.size() == 0)
                && !mKeyguardControllerState.keyguardShowing) {
            return "No resumed activity found and keyguard is not showing";
        }
        return null;
    }

    public void computeState() {
        // It is possible the system is in the middle of transition to the right state when we get
        // the dump. We try a few times to get the information we need before giving up.
        int retriesLeft = 3;
        byte[] dump = null;

        log("==============================");
        log("     WindowManagerState     ");
        log("==============================");

        do {
            dump = executeShellCommand(DUMPSYS_WINDOW);

            try {
                reset();
                parseDump(dump);
            } catch (IOException ex) {
                final String dumpString = new String(dump, StandardCharsets.UTF_8);
                if (dumpString.contains("SERVICE \'window\' DUMP TIMEOUT")) {
                    // retry and log when dump timeout
                    logE(dumpString);
                } else {
                    String logText = "Failed to parse dumpsys:\n" + dumpString;
                    if (retriesLeft > 0) {
                        logE(logText, ex);
                    } else {
                        throw new RuntimeException(logText, ex);
                    }
                }
            }

            final String retryReason = shouldRetry();
            if (retryReason == null) {
                break;
            } else {

                log("***Incomplete AM state. Sleeping and retrying. Reason: " + retryReason);
                // Wait half a second between retries for activity manager to finish transitioning.
                SystemClock.sleep(500);
            }
        } while (retriesLeft-- > 0);

        if (mRootTasks.isEmpty()) {
            logE("No root tasks found...");
        }
        if (mTopFocusedTaskId == -1) {
            logE("No focused task found...");
        }
        if (mTopResumedActivityRecord == null) {
            logE("No focused activity found...");
        }
        if (mResumedActivitiesInRootTasks.size() == 0) {
            logE("No resumed activities found...");
        }
        if (mWindowStates.isEmpty()) {
            logE("No Windows found...");
        }
        if (mFocusedWindow == null) {
            logE("No Focused Window...");
        }
        if (mFocusedApp == null) {
            logE("No Focused App...");
        }
        if (!mWindowFramesValid) {
            logE("Window Frames Invalid...");
        }
    }

    public void setSuppressAccessibilityServices(boolean suppressAccessibilityServices) {
        mSuppressAccessibilityServices = suppressAccessibilityServices;
    }

    private byte[] executeShellCommand(String command) {
        try {
            ParcelFileDescriptor pfd = getInstrumentation().getUiAutomation(
                            mSuppressAccessibilityServices ? 0
                                    : UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
                    .executeShellCommand(command);
            byte[] buf = new byte[512];
            int bytesRead;
            FileInputStream fis = new ParcelFileDescriptor.AutoCloseInputStream(pfd);
            ByteArrayOutputStream stdout = new ByteArrayOutputStream();
            while ((bytesRead = fis.read(buf)) != -1) {
                stdout.write(buf, 0, bytesRead);
            }
            fis.close();
            return stdout.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** Update WindowManagerState state for a newly added DisplayContent. */
    private void updateForDisplayContent(DisplayContent display) {
        if (display.mResumedActivity != null) {
            mResumedActivitiesInDisplays.add(display.mResumedActivity);
        }

        for (int i = 0; i < display.mRootTasks.size(); i++) {
            Task task = display.mRootTasks.get(i);
            mRootTasks.add(task);
            addResumedActivity(task);
        }

        if (display.mDefaultPinnedStackBounds != null) {
            mDefaultPinnedStackBounds = display.mDefaultPinnedStackBounds;
            mPinnedStackMovementBounds = display.mPinnedStackMovementBounds;
        }
    }

    private void addResumedActivity(Task task) {
        final int numChildTasks = task.mTasks.size();
        if (numChildTasks > 0) {
            for (int i = numChildTasks - 1; i >=0; i--) {
                addResumedActivity(task.mTasks.get(i));
            }
        } else if (task.mResumedActivity != null) {
            final ArrayList<String> resumedActivities =
                    mResumedActivitiesInRootTasks.get(task.mDisplayId, new ArrayList<>());
            resumedActivities.add(task.mResumedActivity);
            mResumedActivitiesInRootTasks.put(task.mDisplayId, resumedActivities);
        }
    }

    private void parseDump(byte[] dump) throws InvalidProtocolBufferException {
        WindowManagerServiceDumpProto state = WindowManagerServiceDumpProto.parseFrom(dump);
        final RootWindowContainerProto root = state.getRootWindowContainer();
        if (state.hasFocusedWindow()) {
            mFocusedWindow = state.getFocusedWindow().getTitle();
        }
        mRoot = new RootWindowContainer(root);
        collectDescendantsOfType(DisplayContent.class, mRoot, mDisplays);
        for (int i = 0; i < mDisplays.size(); i++) {
            DisplayContent display = mDisplays.get(i);
            updateForDisplayContent(display);
        }
        mKeyguardControllerState = new KeyguardControllerState(
                root.hasKeyguardController() ? root.getKeyguardController() : null);
        mKeyguardServiceDelegateState = new KeyguardServiceDelegateState(
                state.getPolicy().hasKeyguardDelegate()
                        ? state.getPolicy().getKeyguardDelegate()
                        : null);
        mFocusedApp = state.getFocusedApp();
        mFocusedDisplayId = state.getFocusedDisplayId();
        final DisplayContent focusedDisplay = getDisplay(mFocusedDisplayId);
        if (focusedDisplay != null) {
            mTopFocusedTaskId = focusedDisplay.mFocusedRootTaskId;
            mTopResumedActivityRecord = focusedDisplay.mResumedActivity;
        }

        for (int i = 0; i < root.getPendingActivitiesCount(); i++) {
            mPendingActivities.add(root.getPendingActivities(i).getTitle());
        }

        collectDescendantsOfType(WindowState.class, mRoot, mWindowStates);

        if (state.hasInputMethodWindow()) {
            mInputMethodWindowAppToken =
                    Integer.toHexString(state.getInputMethodWindow().getHashCode());
        }
        mWindowFramesValid = state.getWindowFramesValid();

        mBackNavigationState = new BackNavigationState(state.hasBackNavigation()
                ? state.getBackNavigation() : null);
    }

    private void reset() {
        mRoot = null;
        mDisplays.clear();
        mRootTasks.clear();
        mWindowStates.clear();
        mTopFocusedTaskId = -1;
        mFocusedDisplayId = DEFAULT_DISPLAY;
        mFocusedWindow = null;
        mFocusedApp = null;
        mTopResumedActivityRecord = null;
        mResumedActivitiesInRootTasks.clear();
        mResumedActivitiesInDisplays.clear();
        mKeyguardControllerState = null;
        mKeyguardServiceDelegateState = null;
        mPendingActivities.clear();
        mDefaultPinnedStackBounds.setEmpty();
        mPinnedStackMovementBounds.setEmpty();
        mInputMethodWindowAppToken = null;
        mWindowFramesValid = false;
    }

    /** Returns the focused app on the provided display. */
    public String getFocusedAppOnDisplay(int displayId) {
        return getDisplay(displayId).mFocusedApp;
    }

    public String getFocusedApp() {
        return mFocusedApp;
    }

    public String getFocusedWindow() {
        return mFocusedWindow;
    }

    public DisplayContent getDisplay(int displayId) {
        for (DisplayContent display : mDisplays) {
            if (display.mId == displayId) {
                return display;
            }
        }
        return null;
    }

    /**
     * Returns the task display area feature id present on a display, or
     * {@code DisplayAreaOrganizer.FEATURE_UNDEFINED} if task display area not found.
     * Note: This is required since an activity can be present on more than one task display areas
     * if there are visible background users.
     */
    public int getTaskDisplayAreaFeatureIdOnDisplay(ComponentName activityName, int displayId) {
        final DisplayArea tda = getDisplay(displayId).getTaskDisplayArea(activityName);
        if (tda != null) {
            return tda.getFeatureId();
        }
        return FEATURE_UNDEFINED;
    }

    @Nullable
    public DisplayArea getTaskDisplayArea(ComponentName activityName) {
        final List<DisplayArea> result = new ArrayList<>();
        for (DisplayContent display : mDisplays) {
            final DisplayArea tda = display.getTaskDisplayArea(activityName);
            if (tda != null) {
                result.add(tda);
            }
        }
        assertWithMessage("There must be exactly one activity among all TaskDisplayAreas.")
                .that(result.size()).isAtMost(1);

        return result.stream().findFirst().orElse(null);
    }

    public int getTaskDisplayAreaFeatureId(ComponentName activityName) {
        final DisplayArea taskDisplayArea = getTaskDisplayArea(activityName);
        if (taskDisplayArea != null) {
            return taskDisplayArea.getFeatureId();
        }

        return FEATURE_UNDEFINED;
    }

    @Nullable
    public DisplayArea getDisplayArea(String windowName) {
        final List<DisplayArea> result = new ArrayList<>();
        for (DisplayContent display : mDisplays) {
            final DisplayArea da = display.getDisplayArea(windowName);
            if (da != null) {
                result.add(da);
            }
        }
        assertWithMessage("There must be exactly one window among all DisplayAreas.")
                .that(result.size()).isAtMost(1);

        return result.stream().findFirst().orElse(null);
    }

    @Nullable
    public DisplayArea getImeContainer(int displayId) {
        final DisplayContent displayContent = getDisplay(displayId);
        if (displayContent == null) {
            return null;
        }
        return displayContent.getImeContainer();
    }

    public int getFrontRootTaskId(int displayId) {
        return getDisplay(displayId).mRootTasks.get(0).mRootTaskId;
    }

    public int getFrontRootTaskActivityType(int displayId) {
        return getDisplay(displayId).mRootTasks.get(0).getActivityType();
    }

    public int getFrontRootTaskWindowingMode(int displayId) {
        return getDisplay(displayId).mRootTasks.get(0).getWindowingMode();
    }

    public String getTopActivityName(int displayId) {
        if (!getDisplay(displayId).mRootTasks.isEmpty()) {
            final Task topRootTask = getDisplay(displayId).mRootTasks.get(0);
            final Task topTask = topRootTask.getTopTask();
            if (!topTask.mActivities.isEmpty()) {
                return topTask.mActivities.get(0).name;
            }
        }
        return null;
    }

    int getFocusedTaskIdOnDisplay(int displayId) {
        return getDisplay(displayId).mFocusedRootTaskId;
    }

    public int getFocusedTaskId() {
        return mTopFocusedTaskId;
    }

    public int getFocusedRootTaskActivityType() {
        final Task rootTask = getRootTask(mTopFocusedTaskId);
        return rootTask != null ? rootTask.getActivityType() : ACTIVITY_TYPE_UNDEFINED;
    }

    public int getFocusedRootTaskWindowingMode() {
        final Task rootTask = getRootTask(mTopFocusedTaskId);
        return rootTask != null ? rootTask.getWindowingMode() : WINDOWING_MODE_UNDEFINED;
    }

    /** Returns the focused activity on the specified display. */
    public String getFocusedActivityOnDisplay(int displayId) {
        return getDisplay(displayId).mResumedActivity;
    }

    public String getFocusedActivity() {
        return mTopResumedActivityRecord;
    }

    public int getResumedActivitiesCount() {
        int count = 0;
        for (int i = 0; i < mResumedActivitiesInRootTasks.size(); i++) {
            final ArrayList<String> resumedActivities = mResumedActivitiesInRootTasks.valueAt(i);
            count += resumedActivities.size();
        }
        return count;
    }

    public int getResumedActivitiesCountOnDisplay(int displayId) {
        final ArrayList<String> resumedActivitiesOnDisplay =
                mResumedActivitiesInRootTasks.get(displayId, new ArrayList<>());
        return resumedActivitiesOnDisplay.size();
    }

    public int getResumedActivitiesCountInPackage(String packageName) {
        final String componentPrefix = packageName + "/";
        int count = 0;
        for (int i = mDisplays.size() - 1; i >= 0; --i) {
            final ArrayList<Task> rootTasks = mDisplays.get(i).getRootTasks();
            for (int j = rootTasks.size() - 1; j >= 0; --j) {
                final String resumedActivity = rootTasks.get(j).mResumedActivity;
                if (resumedActivity != null && resumedActivity.startsWith(componentPrefix)) {
                    count++;
                }
            }
        }
        return count;
    }

    public String getResumedActivityOnDisplay(int displayId) {
        return getDisplay(displayId).mResumedActivity;
    }

    public KeyguardControllerState getKeyguardControllerState() {
        return mKeyguardControllerState;
    }

    public KeyguardServiceDelegateState getKeyguardServiceDelegateState() {
        return mKeyguardServiceDelegateState;
    }

    public BackNavigationState getBackNavigationState() {
        return mBackNavigationState;
    }

    public boolean containsRootTasks(int windowingMode, int activityType) {
        return countRootTasks(windowingMode, activityType) > 0;
    }

    public int countRootTasks(int windowingMode, int activityType) {
        int count = 0;
        for (Task rootTask : mRootTasks) {
            if (activityType != ACTIVITY_TYPE_UNDEFINED
                    && activityType != rootTask.getActivityType()) {
                continue;
            }
            if (windowingMode != WINDOWING_MODE_UNDEFINED
                    && windowingMode != rootTask.getWindowingMode()) {
                continue;
            }
            ++count;
        }
        return count;
    }

    public Task getRootTask(int taskId) {
        for (Task rootTask : mRootTasks) {
            if (taskId == rootTask.mRootTaskId) {
                return rootTask;
            }
        }
        return null;
    }

    public Task getRootTaskByActivityType(int activityType) {
        for (Task rootTask : mRootTasks) {
            if (activityType == rootTask.getActivityType()) {
                return rootTask;
            }
        }
        return null;
    }

    /** Gets the top root task with the {@code windowingMode}. **/
    public Task getTopRootTaskByWindowingMode(int windowingMode) {
        for (Task rootTask : mRootTasks) {
            if (windowingMode == rootTask.getWindowingMode()) {
                return rootTask;
            }
        }
        return null;
    }

    public int getStandardTaskCountByWindowingMode(int windowingMode) {
        int count = 0;
        for (Task rootTask : mRootTasks) {
            if (rootTask.getActivityType() != ACTIVITY_TYPE_STANDARD) {
                continue;
            }
            if (rootTask.getWindowingMode() == windowingMode) {
                count += rootTask.mTasks.isEmpty() ? 1 : rootTask.mTasks.size();
            }
        }
        return count;
    }

    /** Gets the position of root task on its display with the given {@code activityType}. */
    int getRootTaskIndexByActivityType(int activityType) {
        for (DisplayContent display : mDisplays) {
            for (int i = 0; i < display.mRootTasks.size(); i++) {
                if (activityType == display.mRootTasks.get(i).getActivityType()) {
                    return i;
                }
            }
        }
        return -1;
    }

    /** Gets the root task on its display with the given {@code activityName}. */
    @Nullable
    public Task getRootTaskByActivity(ComponentName activityName) {
        for (DisplayContent display : mDisplays) {
            for (int i = display.mRootTasks.size() - 1; i >= 0; --i) {
                final Task rootTask = display.mRootTasks.get(i);
                if (rootTask.containsActivity(activityName)) return rootTask;
            }
        }
        return null;
    }

    /** Get display id by activity on it. */
    public int getDisplayByActivity(ComponentName activityComponent) {
        final Task task = getTaskByActivity(activityComponent);
        if (task == null) {
            return -1;
        }
        return getRootTask(task.mRootTaskId).mDisplayId;
    }

    public List<DisplayContent> getDisplays() {
        return new ArrayList<>(mDisplays);
    }

    public List<Task> getRootTasks() {
        return new ArrayList<>(mRootTasks);
    }

    public int getRootTaskCount() {
        return mRootTasks.size();
    }

    public int getDisplayCount() {
        return mDisplays.size();
    }

    public boolean containsActivity(ComponentName activityName) {
        for (Task rootTask : mRootTasks) {
            if (rootTask.containsActivity(activityName)) return true;
        }
        return false;
    }

    public boolean containsNoneOf(Iterable<ComponentName> activityNames) {
        for (ComponentName activityName : activityNames) {
            for (Task rootTask : mRootTasks) {
                if (rootTask.containsActivity(activityName)) return false;
            }
        }
        return true;
    }

    public boolean containsActivityInWindowingMode(ComponentName activityName, int windowingMode) {
        for (Task rootTask : mRootTasks) {
            final Activity activity = rootTask.getActivity(activityName);
            if (activity != null && activity.getWindowingMode() == windowingMode) {
                return true;
            }
        }
        return false;
    }

    public boolean isActivityVisible(ComponentName activityName) {
        for (Task rootTask : mRootTasks) {
            final Activity activity = rootTask.getActivity(activityName);
            if (activity != null) return activity.visible;
        }
        return false;
    }

    public boolean isActivityTranslucent(ComponentName activityName) {
        for (Task rootTask : mRootTasks) {
            final Activity activity = rootTask.getActivity(activityName);
            if (activity != null) return activity.translucent;
        }
        return false;
    }

    public boolean isBehindOpaqueActivities(ComponentName activityName) {
        final String fullName = getActivityName(activityName);
        for (Task rootTask : mRootTasks) {
            final Activity activity =
                    rootTask.getActivity((a) -> a.name.equals(fullName) || !a.translucent);
            if (activity != null) {
                if (activity.name.equals(fullName)) {
                    return false;
                }
                if (!activity.translucent) {
                    return true;
                }
            }
        }

        return false;
    }

    public boolean isTaskDisplayAreaIgnoringOrientationRequest(ComponentName activityName) {
        return getTaskDisplayArea(activityName).isIgnoringOrientationRequest();
    }

    public boolean hasActivityState(ComponentName activityName, String activityState) {
        for (Task rootTask : mRootTasks) {
            final Activity activity = rootTask.getActivity(activityName);
            if (activity != null) return activity.state.equals(activityState);
        }
        return false;
    }

    int getActivityProcId(ComponentName activityName) {
        for (Task rootTask : mRootTasks) {
            final Activity activity = rootTask.getActivity(activityName);
            if (activity != null) return activity.procId;
        }
        return -1;
    }

    boolean isRecentsActivityVisible() {
        final Activity recentsActivity = getRecentsActivity();
        return recentsActivity != null && recentsActivity.visible;
    }

    public ComponentName getHomeActivityName() {
        Activity activity = getHomeActivity();
        if (activity == null) {
            return null;
        }
        return ComponentName.unflattenFromString(activity.name);
    }

    Task getDreamTask() {
        final Task dreamRootTask = getRootTaskByActivityType(ACTIVITY_TYPE_DREAM);
        if (dreamRootTask != null) {
            return dreamRootTask.getTopTask();
        }
        return null;
    }

    public Task getHomeTask() {
        final Task homeRootTask = getRootTaskByActivityType(ACTIVITY_TYPE_HOME);
        if (homeRootTask != null) {
            return homeRootTask.getTopTask();
        }
        return null;
    }

    private Task getRecentsTask() {
        final Task recentsRootTask = getRootTaskByActivityType(ACTIVITY_TYPE_RECENTS);
        if (recentsRootTask != null) {
            return recentsRootTask.getTopTask();
        }
        return null;
    }

    private Activity getHomeActivity() {
        final Task homeTask = getHomeTask();
        return homeTask != null ? homeTask.mActivities.get(homeTask.mActivities.size() - 1) : null;
    }

    private Activity getRecentsActivity() {
        final Task recentsTask = getRecentsTask();
        return recentsTask != null ? recentsTask.mActivities.get(recentsTask.mActivities.size() - 1)
                : null;
    }

    public int getRootTaskIdByActivity(ComponentName activityName) {
        final Task rootTask = getRootTaskByActivity(activityName);
        return  (rootTask == null) ? INVALID_TASK_ID : rootTask.mRootTaskId;
    }

    public Task getTaskByActivity(ComponentName activityName) {
        return getTaskByActivity(
                activityName, WINDOWING_MODE_UNDEFINED, new int[]{ INVALID_TASK_ID });
    }

    public Task getTaskByActivity(ComponentName activityName, int[] excludeTaskIds) {
        return getTaskByActivity(activityName, WINDOWING_MODE_UNDEFINED, excludeTaskIds);
    }

    private Task getTaskByActivity(ComponentName activityName, int windowingMode,
            int[] excludeTaskIds) {
        Activity activity = getActivity(activityName, windowingMode, excludeTaskIds);
        return activity == null ? null : activity.getTask();
    }

    @Nullable
    public TaskFragment getTaskFragmentByActivity(ComponentName activityName) {
        return getActivity(activityName).getTaskFragment();
    }

    public Activity getActivity(ComponentName activityName) {
        return getActivity(activityName, WINDOWING_MODE_UNDEFINED, new int[]{ INVALID_TASK_ID });
    }

    private Activity getActivity(ComponentName activityName, int windowingMode,
            int[] excludeTaskIds) {
        for (Task rootTask : mRootTasks) {
            if (windowingMode == WINDOWING_MODE_UNDEFINED
                    || windowingMode == rootTask.getWindowingMode()) {
                Activity activity = rootTask.getActivity(activityName, excludeTaskIds);
                if (activity != null) return activity;
            }
        }
        return null;
    }

    /**
     * Get the number of activities in the task, with the option to count only activities with
     * specific name.
     * @param taskId Id of the task where we're looking for the number of activities.
     * @param activityName Optional name of the activity we're interested in.
     * @return Number of all activities in the task if activityName is {@code null}, otherwise will
     *         report number of activities that have specified name.
     */
    public int getActivityCountInTask(int taskId, @Nullable ComponentName activityName) {
        // If activityName is null, count all activities in the task.
        // Otherwise count activities that have specified name.
        for (Task rootTask : mRootTasks) {
            final Task task = rootTask.getTask(taskId);
            if (task == null) continue;

            if (activityName == null) {
                return task.mActivities.size();
            }
            final String fullName = getActivityName(activityName);
            int count = 0;
            for (Activity activity : task.mActivities) {
                if (activity.name.equals(fullName)) {
                    count++;
                }
            }
            return count;
        }
        return 0;
    }

    public int getRootTasksCount() {
        return mRootTasks.size();
    }

    public int getRootTasksCount(int displayId) {
        return getRootTasksCount(t -> t.mDisplayId == displayId);
    }

    /**
     * Count root tasks with a specific activity type.
     */
    public int getRootTaskCountWithActivityType(int activityType) {
        return getRootTasksCount(t -> t.getActivityType() == activityType);
    }

    /**
     * Count root tasks filtered by the predicate passed as argument.
     */
    public int getRootTasksCount(Predicate<? super Task> predicate) {
        return (int) mRootTasks.stream().filter(predicate).count();
    }

    boolean pendingActivityContain(ComponentName activityName) {
        return mPendingActivities.contains(getActivityName(activityName));
    }

    // Get the logical display size of the default display.
    public static Point getLogicalDisplaySize() {
        WindowManagerState mWmState = new WindowManagerState();
        mWmState.computeState();
        Rect size = mWmState.getDisplay(DEFAULT_DISPLAY).getDisplayRect();
        return new Point(size.width(), size.height());
    }

    public List<WindowState> getMatchingVisibleWindowState(final String windowName) {
        return getMatchingWindows(ws -> ws.isSurfaceShown() && windowName.equals(ws.getName()))
                .collect(Collectors.toList());
    }

    public Stream<WindowState> getMatchingWindows(Predicate<WindowState> condition) {
        return mWindowStates.stream().filter(condition);
    }

    @Nullable
    public WindowState getWindowByPackageName(String packageName, int windowType) {
        final List<WindowState> windowList = getWindowsByPackageName(packageName, windowType);
        return windowList.isEmpty() ? null : windowList.get(0);
    }

    public List<WindowState> getWindowsByPackageName(String packageName, int... restrictToTypes) {
        return getMatchingWindows(ws ->
                (ws.getName().equals(packageName) || ws.getName().startsWith(packageName + "/"))
                        && Arrays.stream(restrictToTypes).anyMatch(type -> type == ws.getType()))
                .collect(Collectors.toList());
    }

    public boolean allActivitiesResumed() {
        for (Task rootTask : mRootTasks) {
            final Activity nonResumedActivity =
                    rootTask.getActivity((a) -> !a.state.equals(STATE_RESUMED));
            if (nonResumedActivity != null) return false;
        }
        return true;
    }

    public boolean hasNotificationShade() {
        computeState();
        return !getMatchingWindowType(TYPE_NOTIFICATION_SHADE).isEmpty();
    }

    public List<WindowState> getWindows() {
        return new ArrayList<>(mWindowStates);
    }

    public List<WindowState> getMatchingWindowType(int type) {
        return getMatchingWindows(ws -> type == ws.mType).collect(Collectors.toList());
    }

    public List<WindowState> getAllNavigationBarStates() {
        return mDisplays.stream()
                .filter(dc -> dc.mInsetsStateController != null)
                .flatMap(dc -> dc.mInsetsStateController.mProviders.stream())
                .filter(provider -> (provider.mSource.is(WindowInsets.Type.navigationBars())))
                .map(provider -> getWindowStateForAppToken(provider.mIdentifier.mAppToken))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    @NonNull
    public List<WindowState> getNavBarWindowsOnDisplay(int displayId) {
        return mDisplays.stream()
                .filter(dc -> dc.mId == displayId)
                .filter(dc -> dc.mInsetsStateController != null)
                .flatMap(dc -> dc.mInsetsStateController.mProviders.stream())
                .filter(provider -> (provider.mSource.is(WindowInsets.Type.navigationBars())))
                .map(provider -> getWindowStateForAppToken(provider.mIdentifier.mAppToken))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    WindowState getWindowStateForAppToken(String appToken) {
        return getMatchingWindows(ws -> ws.getToken().equals(appToken))
                .findFirst()
                .orElse(null);
    }

    String getFrontWindow() {
        if (mWindowStates == null || mWindowStates.isEmpty()) {
            return null;
        }
        return mWindowStates.get(0).getName();
    }

    /** Check if there exists a window record with matching windowName. */
    public boolean containsWindow(String windowName) {
        for (WindowState window : mWindowStates) {
            if (window.getName().equals(windowName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Check if at least one window on {@code displayId}. which matches the specified name has shown
     * it's surface.
     */
    public boolean isWindowSurfaceShownOnDisplay(String windowName, int displayId) {
        for (WindowState window : mWindowStates) {
            if (window.getName().equals(windowName) && window.getDisplayId() == displayId) {
                if (window.isSurfaceShown()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Check if at least one window which matches the specified name has shown it's surface. */
    public boolean isWindowSurfaceShown(String windowName) {
        for (WindowState window : mWindowStates) {
            if (window.getName().equals(windowName)) {
                if (window.isSurfaceShown()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Check if at least one window which matches provided window name is visible. */
    public boolean isWindowVisible(String windowName) {
        for (WindowState window : mWindowStates) {
            if (window.getName().equals(windowName)) {
                if (window.isVisible()) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean allWindowSurfacesShown(String windowName) {
        boolean allShown = false;
        for (WindowState window : mWindowStates) {
            if (window.getName().equals(windowName)) {
                if (!window.isSurfaceShown()) {
                    log("[VISIBLE] not visible" + windowName);
                    return false;
                }
                log("[VISIBLE] visible" + windowName);
                allShown = true;
            }
        }
        return allShown;
    }

    /** Checks whether the display contains the given activity. */
    public boolean hasActivityInDisplay(int displayId, ComponentName activityName) {
        for (Task rootTask : getDisplay(displayId).getRootTasks()) {
            if (rootTask.containsActivity(activityName)) {
                return true;
            }
        }
        return false;
    }

    public WindowState findFirstWindowWithType(int type) {
        for (WindowState window : mWindowStates) {
            if (window.getType() == type) {
                return window;
            }
        }
        return null;
    }

    public int getZOrder(WindowState w) {
        return mWindowStates.size() - mWindowStates.indexOf(w);
    }

    public Task getStandardRootTaskByWindowingMode(int windowingMode) {
        for (Task task : mRootTasks) {
            if (task.getActivityType() != ACTIVITY_TYPE_STANDARD) {
                continue;
            }
            if (task.getWindowingMode() == windowingMode) {
                return task;
            }
        }
        return null;
    }

    public WindowManagerState.WindowState getInputMethodWindowState() {
        return getWindowStateForAppToken(mInputMethodWindowAppToken);
    }

    public int getRotation() {
        return getDisplay(DEFAULT_DISPLAY).mRotation;
    }

    public int getLastOrientation() {
        return getDisplay(DEFAULT_DISPLAY).mLastOrientation;
    }

    public int getFocusedDisplayId() {
        return mFocusedDisplayId;
    }

    /** Checks whether the default display is fixed to user rotation or not. */
    public boolean isFixedToUserRotation() {
        return isFixedToUserRotation(DEFAULT_DISPLAY);
    }

    /** Checks whether a given display is fixed to user rotation or not. */
    public boolean isFixedToUserRotation(int displayId) {
        return getDisplay(displayId).mIsFixedToUserRotation;
    }

    public static class DisplayContent extends DisplayArea {
        public int mId;
        ArrayList<Task> mRootTasks = new ArrayList<>();
        int mFocusedRootTaskId;
        String mResumedActivity;
        boolean mSingleTaskInstance;
        Rect mDefaultPinnedStackBounds = null;
        Rect mPinnedStackMovementBounds = null;
        int mMinSizeOfResizeableTaskDp;

        private Rect mDisplayRect = new Rect();
        private Rect mAppRect = new Rect();
        private int mDpi;
        private int mFlags;
        private String mName;
        private int mSurfaceSize;
        private String mFocusedApp;
        private String mAppTransitionState;
        private int mRotation;
        private boolean mFrozenToUserRotation;
        private int mUserRotation;
        private int mFixedToUserRotationMode;
        private int mLastOrientation;
        private boolean mIsFixedToUserRotation;
        private List<Rect> mKeepClearRects;
        private InsetsStateController mInsetsStateController;

        DisplayContent(DisplayContentProto proto) {
            super(proto.getRootDisplayArea());
            mId = proto.getId();
            mFocusedRootTaskId = proto.getFocusedRootTaskId();
            mSingleTaskInstance = proto.getSingleTaskInstance();
            if (proto.hasResumedActivity()) {
                mResumedActivity = proto.getResumedActivity().getTitle();
            }
            addRootTasks();

            mDpi = proto.getDpi();
            if (proto.hasDisplayInfo()) {
                DisplayInfoProto infoProto = proto.getDisplayInfo();
                mDisplayRect.set(0, 0, infoProto.getLogicalWidth(), infoProto.getLogicalHeight());
                mAppRect.set(0, 0, infoProto.getAppWidth(), infoProto.getAppHeight());
                mName = infoProto.getName();
                mFlags = infoProto.getFlags();
            }
            final DisplayFramesProto displayFramesProto = proto.getDisplayFrames();
            mSurfaceSize = proto.getSurfaceSize();
            mFocusedApp = proto.getFocusedApp();
            mMinSizeOfResizeableTaskDp = proto.getMinSizeOfResizeableTaskDp();
            int appState = 0;
            if (proto.hasAppTransition()) {
                final AppTransitionProto appTransitionProto = proto.getAppTransition();
                appState = appTransitionProto.getAppTransitionState().getNumber();
            }
            mAppTransitionState = appStateToString(appState);

            if (proto.hasPinnedTaskController()) {
                PinnedTaskControllerProto pinnedTaskProto = proto.getPinnedTaskController();
                mDefaultPinnedStackBounds = extract(pinnedTaskProto.getDefaultBounds());
                mPinnedStackMovementBounds = extract(pinnedTaskProto.getMovementBounds());
            }

            if (proto.hasDisplayRotation()) {
                final DisplayRotationProto rotationProto = proto.getDisplayRotation();
                mRotation = rotationProto.getRotation();
                mFrozenToUserRotation = rotationProto.getFrozenToUserRotation();
                mUserRotation = rotationProto.getUserRotation();
                mFixedToUserRotationMode = rotationProto.getFixedToUserRotationMode();
                mLastOrientation = rotationProto.getLastOrientation();
                mIsFixedToUserRotation = rotationProto.getIsFixedToUserRotation();
            }
            mKeepClearRects = new ArrayList();
            for (int i = 0; i < proto.getKeepClearAreasCount(); ++i) {
                RectProto r = proto.getKeepClearAreas(i);
                mKeepClearRects.add(new Rect(r.getLeft(), r.getTop(), r.getRight(), r.getBottom()));
            }
            if (proto.hasInsetsStateController()) {
                mInsetsStateController = new InsetsStateController(
                        proto.getInsetsStateController());
            }
        }

        public String getName() {
            return mName;
        }

        public int getMinSizeOfResizeableTaskDp() {
            return mMinSizeOfResizeableTaskDp;
        }

        private void addRootTasks() {
            // TODO(b/149338177): figure out how CTS tests deal with organizer. For now,
            //                    don't treat them as regular root tasks
            collectDescendantsOfTypeIf(Task.class, t -> t.isRootTask(), this,
                    mRootTasks);

            ArrayList<Task> nonOrganizedRootTasks = new ArrayList<>();
            for (int i = 0; i < mRootTasks.size(); i++) {
                final Task task = mRootTasks.get(i);
                if (task.mCreatedByOrganizer) {
                    // Get all tasks inside the root-task created by an organizer
                    List<Task> nonOrganizedDescendants = new ArrayList<>();
                    collectDescendantsOfTypeIf(Task.class, t -> !t.mCreatedByOrganizer, task,
                            nonOrganizedDescendants);
                    nonOrganizedRootTasks.addAll(nonOrganizedDescendants);
                } else {
                    nonOrganizedRootTasks.add(task);
                }
            }

            mRootTasks.clear();
            mRootTasks.addAll(nonOrganizedRootTasks);
        }

        boolean containsActivity(ComponentName activityName) {
            for (Task task : mRootTasks) {
                if (task.containsActivity(activityName)) return true;
            }
            return false;
        }

        public List<DisplayArea> getAllTaskDisplayAreas() {
            final List<DisplayArea> taskDisplayAreas = new ArrayList<>();
            collectDescendantsOfTypeIf(DisplayArea.class, DisplayArea::isTaskDisplayArea, this,
                    taskDisplayAreas);
            return taskDisplayAreas;
        }

        @Nullable
        DisplayArea getTaskDisplayArea(ComponentName activityName) {
            final List<DisplayArea> taskDisplayAreas = getAllTaskDisplayAreas();
            List<DisplayArea> result = taskDisplayAreas.stream().filter(
                    tda -> tda.containsActivity(activityName))
                    .collect(Collectors.toList());

            assertWithMessage("There must be exactly one activity among all TaskDisplayAreas.")
                    .that(result.size()).isAtMost(1);

            return result.stream().findFirst().orElse(null);
        }

        public List<DisplayArea> getAllChildDisplayAreas() {
            final List<DisplayArea> displayAreas = new ArrayList<>();
            collectDescendantsOfType(DisplayArea.class,this, displayAreas);
            return displayAreas;
        }

        @Nullable
        DisplayArea getDisplayArea(String windowName) {
            List<DisplayArea> displayAreas = new ArrayList<>();
            final Predicate<DisplayArea> p = da -> {
                final boolean containsChildWindowToken = !da.mChildren.isEmpty()
                        && da.mChildren.get(0) instanceof WindowToken;
                return !da.isTaskDisplayArea() && containsChildWindowToken;
            };
            collectDescendantsOfTypeIf(DisplayArea.class, p, this, displayAreas);
            List<DisplayArea> result = displayAreas.stream().filter(
                    da -> da.containsWindow(windowName))
                    .collect(Collectors.toList());

            assertWithMessage("There must be exactly one window among all DisplayAreas.")
                    .that(result.size()).isAtMost(1);

            return result.stream().findFirst().orElse(null);
        }

        @NonNull
        public DisplayArea getImeContainer() {
            final List<DisplayArea> imeContainers = new ArrayList<>();
            final Predicate<DisplayArea> p = da -> da.getFeatureId() == FEATURE_IME;
            collectDescendantsOfTypeIf(DisplayArea.class, p, this, imeContainers);

            assertWithMessage("There must be exactly one ImeContainer per DisplayContent.")
                    .that(imeContainers.size()).isEqualTo(1);

            return imeContainers.get(0);
        }

        public ArrayList<Task> getRootTasks() {
            return mRootTasks;
        }

        public int getDpi() {
            return mDpi;
        }

        public Rect getDisplayRect() {
            return mDisplayRect;
        }

        public Rect getAppRect() {
            return mAppRect;
        }

        public int getFlags() {
            return mFlags;
        }

        public int getSurfaceSize() {
            return mSurfaceSize;
        }

        String getFocusedApp() {
            return mFocusedApp;
        }

         public String getAppTransitionState() {
            return mAppTransitionState;
        }

        public List<Rect> getKeepClearRects() {
            return mKeepClearRects;
        }

        @Override
        public String toString() {
            return "Display #" + mId + ": name=" + mName + " mDisplayRect=" + mDisplayRect
                    + " mAppRect=" + mAppRect + " mFlags=" + mFlags;
        }

        @Override
        public boolean equals(Object o) {
            if (o == this) {
                return true;
            }
            if (o == null) {
                return false;
            }
            if (!(o instanceof DisplayContent)) {
                return false;
            }

            DisplayContent dc = (DisplayContent) o;

            return (dc.mDisplayRect == null ? mDisplayRect == null
                    : dc.mDisplayRect.equals(mDisplayRect))
                && (dc.mAppRect == null ? mAppRect == null : dc.mAppRect.equals(mAppRect))
                && dc.mDpi == mDpi
                && dc.mFlags == mFlags
                && (dc.mName == null ? mName == null : dc.mName.equals(mName))
                && dc.mSurfaceSize == mSurfaceSize
                && (dc.mAppTransitionState == null ? mAppTransitionState == null
                    : dc.mAppTransitionState.equals(mAppTransitionState))
                && dc.mRotation == mRotation
                && dc.mFrozenToUserRotation == mFrozenToUserRotation
                && dc.mUserRotation == mUserRotation
                && dc.mFixedToUserRotationMode == mFixedToUserRotationMode
                && dc.mLastOrientation == mLastOrientation
                && dc.mIsFixedToUserRotation == mIsFixedToUserRotation;
        }

        @Override
        public int hashCode() {
            int result = 0;
            if (mDisplayRect != null) {
                result = 31 * result + mDisplayRect.hashCode();
            }
            if (mAppRect != null) {
                result = 31 * result + mAppRect.hashCode();
            }
            result = 31 * result + mDpi;
            result = 31 * result + mFlags;
            if (mName != null) {
                result = 31 * result + mName.hashCode();
            }
            result = 31 * result + mSurfaceSize;
            if (mAppTransitionState != null) {
                result = 31 * result + mAppTransitionState.hashCode();
            }
            result = 31 * result + mRotation;
            result = 31 * result + Boolean.hashCode(mFrozenToUserRotation);
            result = 31 * result + mUserRotation;
            result = 31 * result + mFixedToUserRotationMode;
            result = 31 * result + mLastOrientation;
            result = 31 * result + Boolean.hashCode(mIsFixedToUserRotation);
            return result;
        }
    }

    public static class Task extends ActivityContainer {
        int mTaskId;
        int mRootTaskId;
        public int mDisplayId;
        Rect mLastNonFullscreenBounds;
        String mRealActivity;
        String mOrigActivity;
        ArrayList<Task> mTasks = new ArrayList<>();
        /** Contains TaskFragment but not Task children */
        ArrayList<TaskFragment> mTaskFragments = new ArrayList<>();
        ArrayList<Activity> mActivities = new ArrayList<>();
        int mTaskType;
        private int mResizeMode;
        String mResumedActivity;
        boolean mAnimatingBounds;
        private int mSurfaceWidth;
        private int mSurfaceHeight;
        boolean mCreatedByOrganizer;
        String mAffinity;
        boolean mHasChildPipActivity;
        WindowContainer mParent;

        Task(TaskProto proto, WindowContainer parent) {
            super(proto.getTaskFragment().getWindowContainer());
            mTaskId = proto.getId();
            mRootTaskId = proto.getRootTaskId();
            mParent = parent;
            mDisplayId = proto.getTaskFragment().getDisplayId();
            mLastNonFullscreenBounds = extract(proto.getLastNonFullscreenBounds());
            mRealActivity = proto.getRealActivity();
            mOrigActivity = proto.getOrigActivity();
            mTaskType = proto.getTaskFragment().getActivityType();
            mResizeMode = proto.getResizeMode();
            mFullscreen = proto.getFillsParent();
            mBounds = extract(proto.getBounds());
            mMinWidth = proto.getTaskFragment().getMinWidth();
            mMinHeight = proto.getTaskFragment().getMinHeight();
            mAnimatingBounds = proto.getAnimatingBounds();
            mSurfaceWidth = proto.getSurfaceWidth();
            mSurfaceHeight = proto.getSurfaceHeight();
            mCreatedByOrganizer = proto.getCreatedByOrganizer();
            mAffinity = proto.getAffinity();
            mHasChildPipActivity = proto.getHasChildPipActivity();

            if (proto.hasResumedActivity()) {
                mResumedActivity = proto.getResumedActivity().getTitle();
            }

            collectChildrenOfType(Task.class, this, mTasks);
            collectChildrenOfType(TaskFragment.class, this, mTaskFragments);
            collectChildrenOfType(Activity.class, this, mActivities);
        }

        boolean isEmpty() {
            return mTasks.isEmpty() && mTaskFragments.isEmpty() && mActivities.isEmpty();
        }

        public String getRealActivity() {
            return mRealActivity;
        }

        public boolean hasChildPipActivity() {
            return mHasChildPipActivity;
        }

        /** Gets the pure parent TaskFragment if exist. */
        public TaskFragment getParentTaskFragment() {
            if (mParent instanceof TaskFragment) {
                return (TaskFragment) mParent;
            }
            if (mParent instanceof Task) {
                return ((Task) mParent).getParentTaskFragment();
            }
            // If the parent is a TaskDisplayArea, it means this Task doesn't have TaskFragment
            // parent.
            return null;
        }

        /** Gets the parent Task if exist. */
        public Task getParentTask() {
            if (isRootTask()) {
                return null;
            }
            if (mParent instanceof Task) {
                return (Task) mParent;
            }
            return null;
        }

        public boolean isCreatedByOrganizer() {
            return mCreatedByOrganizer;
        }

        public int getResizeMode() {
            return mResizeMode;
        }

        public int getTaskId() {
            return mTaskId;
        }
        boolean isRootTask() {
            return mTaskId == mRootTaskId;
        }

        boolean isLeafTask() {
            return mTasks.size() == 0;
        }

        public int getRootTaskId() {
            return mRootTaskId;
        }

        public int getSurfaceWidth() {
            return mSurfaceWidth;
        }

        public int getSurfaceHeight() {
            return mSurfaceHeight;
        }

        public String getAffinity() {
            return mAffinity;
        }

        public ArrayList<Activity> getActivities() {
            return mActivities;
        }

        /** @return the top task in the root task. */
        public Task getTopTask() {
            // NOTE: Unlike the WindowManager internals, we dump the state from top to bottom,
            //       so the indices are inverted
            return getTask((t) -> true);
        }

        public String getResumedActivity() {
            return mResumedActivity;
        }

        public List<Task> getTasks() {
            return new ArrayList<>(mTasks);
        }

        /** Returns non-Task leaf {@link TaskFragment} list. */
        public List<TaskFragment> getTaskFragments() {
            return new ArrayList<>(mTaskFragments);
        }

        Task getTask(Predicate<Task> predicate) {
            for (Task task : mTasks) {
                if (predicate.test(task)) return task;
            }
            return predicate.test(this) ? this : null;
        }

        Task getTask(int taskId) {
            return getTask((t) -> t.mTaskId == taskId);
        }

        void forAllTasks(Consumer<Task> consumer) {
            for (Task task : mTasks) {
                consumer.accept(task);
            }
            consumer.accept(this);
        }

        Activity getActivity(Predicate<Activity> predicate) {
            for (Activity activity : mActivities) {
                if (predicate.test(activity)) return activity;
            }
            for (TaskFragment taskFragment : mTaskFragments) {
                final Activity activity = taskFragment.getActivity(predicate);
                if (activity != null) return activity;
            }
            for (Task task : mTasks) {
                final Activity activity = task.getActivity(predicate);
                if (activity != null) return activity;
            }
            return null;
        }

        public Activity getActivity(ComponentName activityName) {
            final String fullName = getActivityName(activityName);
            return getActivity((activity) -> activity.name.equals(fullName));
        }

        public Activity getActivity(ComponentName activityName, int[] excludeTaskIds) {
            final String fullName = getActivityName(activityName);
            return getActivity((activity) -> {
                if (!activity.name.equals(fullName)) {
                    return false;
                }
                for (int excludeTaskId : excludeTaskIds) {
                    if (activity.getTask().mTaskId == excludeTaskId) {
                        return false;
                    }
                }
                return true;
            });
        }

        public boolean containsActivity(ComponentName activityName) {
            return getActivity(activityName) != null;
        }

        public int getActivityCount() {
            int count = mActivities.size();
            for (TaskFragment taskFragment : mTaskFragments) {
                count += taskFragment.getActivityCount();
            }
            for (Task task : mTasks) {
                count += task.getActivityCount();
            }
            return count;
        }

        @Override
        int getActivityType() {
            return mTaskType;
        }

        @Override
        public String toString() {
            return "Task[id=" + mTaskId + ", display=" + mDisplayId
                    + ", mOrigActivity=" + mOrigActivity + ", realActivity=" + mRealActivity
                    + ", activities=" + mActivities + "]";
        }
    }

    public static class TaskFragment extends ActivityContainer {
        public int mDisplayId;
        Task mParentTask;
        ArrayList<Activity> mActivities = new ArrayList<>();
        int mTaskFragmentType;

        TaskFragment(TaskFragmentProto proto, WindowContainer parent) {
            super(proto.getWindowContainer());
            mParentTask = (Task) parent;
            mDisplayId = proto.getDisplayId();
            mTaskFragmentType = proto.getActivityType();
            mMinWidth = proto.getMinWidth();
            mMinHeight = proto.getMinHeight();

            collectChildrenOfType(Activity.class, this, mActivities);
        }

        public List<Activity> getActivities() {
            return mActivities;
        }

        Activity getActivity(Predicate<Activity> predicate) {
            for (Activity activity : mActivities) {
                if (predicate.test(activity)) {
                    return activity;
                }
            }
            return null;
        }

        public int getActivityCount() {
            return mActivities.size();
        }

        @Override
        int getActivityType() {
            return mTaskFragmentType;
        }
    }

    public static class Activity extends ActivityContainer {

        String name;
        String state;
        boolean visible;
        boolean frontOfTask;
        boolean inSizeCompatMode;
        float minAspectRatio;
        boolean providesMaxBounds;
        int procId = -1;
        boolean isAnimating;
        public boolean translucent;
        private WindowContainer mParent;
        private boolean mEnableRecentsScreenshot;
        private int mLastDropInputMode;
        private boolean mShouldSendCompatFakeFocus;
        private int mOverrideOrientation;
        private boolean mShouldForceRotateForCameraCompat;
        private boolean mShouldAllowSimulateRequestedOrientationForCameraCompat;
        private boolean mShouldRefreshActivityForCameraCompat;
        private boolean mShouldRefreshActivityViaPauseForCameraCompat;
        private boolean mShouldOverrideMinAspectRatio;
        private boolean mShouldIgnoreOrientationRequestLoop;
        private boolean mShouldOverrideForceResizeApp;
        private boolean mShouldEnableUserAspectRatioSettings;
        private boolean mIsUserFullscreenOverrideEnabled;
        private long mRequestOpenInBrowserEducationTimestamp;

        Activity(ActivityRecordProto proto, WindowContainer parent) {
            super(proto.getWindowToken().getWindowContainer());
            name = proto.getName();
            state = proto.getState();
            visible = proto.getVisible();
            frontOfTask = proto.getFrontOfTask();
            inSizeCompatMode = proto.getInSizeCompatMode();
            minAspectRatio = proto.getMinAspectRatio();
            providesMaxBounds = proto.getProvidesMaxBounds();
            if (proto.hasProcId()) {
                procId = proto.getProcId();
            }
            isAnimating = proto.getIsAnimating();
            translucent = proto.getTranslucent();
            mEnableRecentsScreenshot = proto.getEnableRecentsScreenshot();
            mLastDropInputMode = proto.getLastDropInputMode();
            mShouldSendCompatFakeFocus = proto.getShouldSendCompatFakeFocus();
            mOverrideOrientation = proto.getOverrideOrientation();
            mParent = parent;
            mShouldForceRotateForCameraCompat = proto.getShouldForceRotateForCameraCompat();
            mShouldRefreshActivityForCameraCompat = proto.getShouldRefreshActivityForCameraCompat();
            mShouldAllowSimulateRequestedOrientationForCameraCompat =
                    proto.getShouldAllowSimulateRequestedOrientationForCameraCompat();
            mShouldRefreshActivityViaPauseForCameraCompat =
                    proto.getShouldRefreshActivityViaPauseForCameraCompat();
            mShouldOverrideMinAspectRatio = proto.getShouldOverrideMinAspectRatio();
            mShouldIgnoreOrientationRequestLoop = proto.getShouldIgnoreOrientationRequestLoop();
            mShouldOverrideForceResizeApp = proto.getShouldOverrideForceResizeApp();
            mShouldEnableUserAspectRatioSettings = proto.getShouldEnableUserAspectRatioSettings();
            mIsUserFullscreenOverrideEnabled = proto.getIsUserFullscreenOverrideEnabled();
            mRequestOpenInBrowserEducationTimestamp =
                    proto.getRequestOpenInBrowserEducationTimestamp();
        }

        @NonNull
        public Task getTask() {
            if (mParent instanceof Task) {
                return (Task) mParent;
            }
            return ((TaskFragment) mParent).mParentTask;
        }

        @Nullable
        public TaskFragment getTaskFragment() {
            if (mParent instanceof TaskFragment) {
                return (TaskFragment) mParent;
            }
            return ((Task) mParent).getParentTaskFragment();
        }

        public String getName() {
            return name;
        }

        public String getState() {
            return state;
        }

        public boolean inSizeCompatMode() {
            return inSizeCompatMode;
        }

        public boolean isAnimating() {
            return isAnimating;
        }

        public float getMinAspectRatio() {
            return minAspectRatio;
        }

        public boolean providesMaxBounds() {
            return providesMaxBounds;
        }

        public boolean enableRecentsScreenshot() {
            return mEnableRecentsScreenshot;
        }

        public int getLastDropInputMode() {
            return mLastDropInputMode;
        }

        public boolean getShouldSendCompatFakeFocus() {
            return mShouldSendCompatFakeFocus;
        }

        public int getUiMode() {
            return mFullConfiguration.uiMode;
        }

        public int getOverrideOrientation() {
            return mOverrideOrientation;
        }

        public boolean getShouldForceRotateForCameraCompat() {
            return mShouldForceRotateForCameraCompat;
        }

        public boolean getShouldRefreshActivityForCameraCompat() {
            return mShouldRefreshActivityForCameraCompat;
        }

        public boolean getShouldAllowSimulateRequestedOrientationForCameraCompat() {
            return mShouldAllowSimulateRequestedOrientationForCameraCompat;
        }

        public boolean getShouldRefreshActivityViaPauseForCameraCompat() {
            return mShouldRefreshActivityViaPauseForCameraCompat;
        }

        public boolean getShouldOverrideMinAspectRatio() {
            return mShouldOverrideMinAspectRatio;
        }

        public boolean getShouldIgnoreOrientationRequestLoop() {
            return mShouldIgnoreOrientationRequestLoop;
        }

        public boolean getShouldOverrideForceResizeApp() {
            return mShouldOverrideForceResizeApp;
        }

        public boolean getShouldEnableUserAspectRatioSettings() {
            return mShouldEnableUserAspectRatioSettings;
        }

        public boolean getIsUserFullscreenOverrideEnabled() {
            return mIsUserFullscreenOverrideEnabled;
        }

        public long getRequestOpenInBrowserEducationTimestamp() {
            return mRequestOpenInBrowserEducationTimestamp;
        }

        @Override
        public Rect getBounds() {
            if (mBounds == null) {
                return mFullConfiguration.windowConfiguration.getBounds();
            }
            return mBounds;
        }

        public Rect getMaxBounds() {
            return mFullConfiguration.windowConfiguration.getMaxBounds();
        }

        public Rect getAppBounds() {
            return mFullConfiguration.windowConfiguration.getAppBounds();
        }

        /** Returns true if the activity has a shown surface that is not a starting window. */
        public boolean hasShownSurface() {
            for (final WindowContainer child : getChildren()) {
                if (child instanceof WindowState ws) {
                    if (ws.isSurfaceShown()
                            && ws.getType() != LayoutParams.TYPE_APPLICATION_STARTING) {
                        return true;
                    }
                }
            }
            return false;
        }

        @Override
        public String toString() {
            return "Activity[name=" + name + ", state=" + state + ", visible=" + visible + "]";
        }
    }

    static abstract class ActivityContainer extends WindowContainer {
        protected boolean mFullscreen;
        protected Rect mBounds;
        protected int mMinWidth = -1;
        protected int mMinHeight = -1;

        ActivityContainer(WindowContainerProto proto) {
            super(proto);
        }

        public Rect getBounds() {
            return mBounds;
        }

        public boolean isFullscreen() {
            return mFullscreen;
        }

        int getMinWidth() {
            return mMinWidth;
        }

        int getMinHeight() {
            return mMinHeight;
        }
    }

    public static class KeyguardControllerState {

        boolean aodShowing = false;
        boolean keyguardShowing = false;
        boolean mKeyguardGoingAway = false;
        SparseArray<Boolean> mKeyguardOccludedStates = new SparseArray<>();

        public boolean isKeyguardShowing() {
            return keyguardShowing;
        }

        public boolean isKeyguardGoingAway() {
            return mKeyguardGoingAway;
        }

        public boolean isAodShowing() {
            return aodShowing;
        }

        public SparseArray<Boolean> getKeyguardOccludedStates() {
            return mKeyguardOccludedStates;
        }

        KeyguardControllerState(KeyguardControllerProto proto) {
            if (proto != null) {
                aodShowing = proto.getAodShowing();
                keyguardShowing = proto.getKeyguardShowing();
                mKeyguardGoingAway = proto.getKeyguardGoingAway();
                for (int i = 0;  i < proto.getKeyguardPerDisplayCount(); i++) {
                    mKeyguardOccludedStates.append(proto.getKeyguardPerDisplay(i).getDisplayId(),
                            proto.getKeyguardPerDisplay(i).getKeyguardOccluded());
                }
            }
        }

        boolean isKeyguardOccluded(int displayId) {
            if (mKeyguardOccludedStates.get(displayId) != null) {
                return mKeyguardOccludedStates.get(displayId);
            }
            return false;
        }
    }

    static class KeyguardServiceDelegateState {

        // copy from KeyguardServiceDelegate.java
        private static final int INTERACTIVE_STATE_SLEEP = 0;
        private static final int INTERACTIVE_STATE_WAKING = 1;
        private static final int INTERACTIVE_STATE_AWAKE = 2;
        private static final int INTERACTIVE_STATE_GOING_TO_SLEEP = 3;

        private int mInteractiveState = -1;

        KeyguardServiceDelegateState(KeyguardServiceDelegateProto proto) {
            if (proto != null) {
                mInteractiveState = proto.getInteractiveState().getNumber();
            }
        }

        boolean isKeyguardAwake() {
            return mInteractiveState == INTERACTIVE_STATE_AWAKE;
        }
    }

    public static class ConfigurationContainer {
        final Configuration mOverrideConfiguration = new Configuration();
        final Configuration mFullConfiguration = new Configuration();
        final Configuration mMergedOverrideConfiguration = new Configuration();

        ConfigurationContainer(ConfigurationContainerProto proto) {
            if (proto == null) {
                return;
            }
            mOverrideConfiguration.setTo(extract(proto.getOverrideConfiguration()));
            mFullConfiguration.setTo(extract(proto.getFullConfiguration()));
            mMergedOverrideConfiguration.setTo(extract(proto.getMergedOverrideConfiguration()));
        }

        public Configuration getOverrideConfiguration() {
            return mOverrideConfiguration;
        }

        public Configuration getFullConfiguration() {
            return mFullConfiguration;
        }

        public Configuration getMergedOverrideConfiguration() {
            return mMergedOverrideConfiguration;
        }

        boolean isWindowingModeCompatible(int requestedWindowingMode) {
            if (requestedWindowingMode == WINDOWING_MODE_UNDEFINED) {
                return true;
            }
            return getWindowingMode() == requestedWindowingMode;
        }

        public int getWindowingMode() {
            if (mFullConfiguration == null) {
                return WINDOWING_MODE_UNDEFINED;
            }
            return mFullConfiguration.windowConfiguration.getWindowingMode();
        }

        int getActivityType() {
            if (mFullConfiguration == null) {
                return ACTIVITY_TYPE_UNDEFINED;
            }
            return mFullConfiguration.windowConfiguration.getActivityType();
        }
    }

    public static class RootWindowContainer extends WindowContainer {
        RootWindowContainer(RootWindowContainerProto proto) {
            super(proto.getWindowContainer());
        }
    }

    public static class DisplayArea extends WindowContainer {
        private final boolean mIsTaskDisplayArea;
        private final boolean mIsRootDisplayArea;
        private final int mFeatureId;
        private final boolean mIsOrganized;
        private final boolean mIsIgnoringOrientationRequest;
        private ArrayList<Activity> mActivities;
        private final ArrayList<WindowState> mWindows = new ArrayList<>();

        DisplayArea(DisplayAreaProto proto) {
            super(proto.getWindowContainer());
            mIsTaskDisplayArea = proto.getIsTaskDisplayArea();
            mIsRootDisplayArea = proto.getIsRootDisplayArea();
            mFeatureId = proto.getFeatureId();
            mIsOrganized = proto.getIsOrganized();
            mIsIgnoringOrientationRequest = proto.getIsIgnoringOrientationRequest();
            if (mIsTaskDisplayArea) {
                mActivities = new ArrayList<>();
                collectDescendantsOfType(Activity.class, this, mActivities);
            }
            collectDescendantsOfType(WindowState.class, this, mWindows);
        }

        public boolean isTaskDisplayArea() {
            return mIsTaskDisplayArea;
        }

        public boolean isRootDisplayArea() {
            return mIsRootDisplayArea;
        }

        public int getFeatureId() {
            return mFeatureId;
        }

        public boolean isOrganized() {
            return mIsOrganized;
        }

        public Rect getAppBounds() {
            return mFullConfiguration.windowConfiguration.getAppBounds();
        }

        public boolean isIgnoringOrientationRequest() {
            return mIsIgnoringOrientationRequest;
        }

        @Override
        public Rect getBounds() {
            if (mBounds == null) {
                return mFullConfiguration.windowConfiguration.getBounds();
            }
            return mBounds;
        }

        boolean containsActivity(ComponentName activityName) {
            if (!mIsTaskDisplayArea) {
                return false;
            }

            final String fullName = getActivityName(activityName);
            for (Activity a : mActivities) {
                if (a.name.equals(fullName)) {
                    return true;
                }
            }
            return false;
        }

        boolean containsWindow(String windowName) {
            for (WindowState w : mWindows) {
                if (w.mName.equals(windowName)) {
                    return true;
                }
            }
            return false;
        }
    }
    public static class WindowToken extends WindowContainer {
        WindowToken(WindowTokenProto proto) {
            super(proto.getWindowContainer());
        }
    }

    /**
     * Represents WindowContainer classes such as DisplayContent.WindowContainers and
     * DisplayContent.NonAppWindowContainers. This can be expanded into a specific class
     * if we need track and assert some state in the future.
     */
    public static class GenericWindowContainer extends WindowContainer {
        GenericWindowContainer(WindowContainerProto proto) {
            super(proto);
        }
    }

    static WindowContainer getWindowContainer(WindowContainerChildProto proto,
            WindowContainer parent) {
        if (proto.hasDisplayContent()) {
            return new DisplayContent(proto.getDisplayContent());
        }

        if (proto.hasDisplayArea()) {
            return new DisplayArea(proto.getDisplayArea());
        }

        if (proto.hasTask()) {
            return new Task(proto.getTask(), parent);
        }

        if (proto.hasTaskFragment()) {
            return new TaskFragment(proto.getTaskFragment(), parent);
        }

        if (proto.hasActivity()) {
            return new Activity(proto.getActivity(), parent);
        }

        if (proto.hasWindowToken()) {
            return new WindowToken(proto.getWindowToken());
        }

        if (proto.hasWindow()) {
            return new WindowState(proto.getWindow());
        }

        if (proto.hasWindowContainer()) {
            return new GenericWindowContainer(proto.getWindowContainer());
        }
        return null;
    }

    public abstract static class WindowContainer extends ConfigurationContainer {

        protected String mName;
        protected final String mAppToken;
        protected boolean mFullscreen;
        protected Rect mBounds;
        protected int mOrientation;
        protected boolean mVisible;
        protected List<WindowState> mSubWindows = new ArrayList<>();
        protected List<WindowContainer> mChildren = new ArrayList<>();

        WindowContainer(WindowContainerProto proto) {
            super(proto.hasConfigurationContainer() ? proto.getConfigurationContainer() : null);
            IdentifierProto identifierProto = proto.getIdentifier();
            mName = identifierProto.getTitle();
            mAppToken = Integer.toHexString(identifierProto.getHashCode());
            mOrientation = proto.getOrientation();
            for (int i = 0; i < proto.getChildrenCount(); i++) {
                final WindowContainer child = getWindowContainer(proto.getChildren(i), this);
                if (child != null) {
                    mChildren.add(child);
                }
            }
            mVisible = proto.getVisible();
        }

        @NonNull
        public String getName() {
            return mName;
        }

        @NonNull
        public String getPackageName() {
            int sep = mName.indexOf('/');
            return sep == -1 ? mName : mName.substring(0, sep);
        }

        public List<WindowContainer> getChildren() {
            return mChildren;
        }

        public String getToken() {
            return mAppToken;
        }

        public Rect getBounds() {
            return mBounds;
        }

        boolean isFullscreen() {
            return mFullscreen;
        }

        public boolean isVisible() {
            return mVisible;
        }

        List<WindowState> getWindows() {
            return mSubWindows;
        }
    }

    public static class WindowState extends WindowContainer {

        private static final int WINDOW_TYPE_NORMAL = 0;
        public static final int WINDOW_TYPE_STARTING = 1;
        private static final int WINDOW_TYPE_EXITING = 2;
        private static final int WINDOW_TYPE_DEBUGGER = 3;

        private final int mWindowType;
        private int mType = 0;
        private int mDisplayId;
        private int mStackId;
        private int mLayer;
        private boolean mShown;
        private Rect mParentFrame;
        private Rect mFrame;
        private Rect mCompatFrame;
        private Rect mSurfaceInsets;
        private Rect mGivenContentInsets;
        private Rect mCrop = new Rect();
        private boolean mHasCompatScale;
        private float mGlobalScale;
        private int mRequestedWidth;
        private int mRequestedHeight;
        private List<Rect> mKeepClearRects;
        private List<Rect> mUnrestrictedKeepClearRects;
        private List<InsetsSource> mMergedLocalInsetsSources;
        private int mFlags;
        private int mForciblyShownTypes;
        private int mGravity;
        private Rect mDimBounds;

        WindowState(WindowStateProto proto) {
            super(proto.getWindowContainer());
            mDisplayId = proto.getDisplayId();
            mStackId = proto.getStackId();
            if (proto.hasAttributes()) {
                mType = proto.getAttributes().getType();
                mFlags = proto.getAttributes().getFlags();
                mForciblyShownTypes = proto.getAttributes().getForciblyShownTypes();
                mGravity = proto.getAttributes().getGravity();
            }
            if (proto.hasAnimator()) {
                WindowStateAnimatorProto animatorProto = proto.getAnimator();
                if (animatorProto.hasSurface()) {
                    WindowSurfaceControllerProto surfaceProto = animatorProto.getSurface();
                    mShown = surfaceProto.getShown();
                    mLayer = surfaceProto.getLayer();
                }
                mCrop = extract(animatorProto.getLastClipRect());
            }
            mGivenContentInsets = extract(proto.getGivenContentInsets());
            if (proto.hasWindowFrames()) {
                WindowFramesProto windowFramesProto = proto.getWindowFrames();
                mFrame = extract(windowFramesProto.getFrame());
                mParentFrame = extract(windowFramesProto.getParentFrame());
                mCompatFrame = extract(windowFramesProto.getCompatFrame());
            }
            mSurfaceInsets = extract(proto.getSurfaceInsets());
            if (mName.startsWith(STARTING_WINDOW_PREFIX)) {
                mWindowType = WINDOW_TYPE_STARTING;
                // Existing code depends on the prefix being removed
                mName = mName.substring(STARTING_WINDOW_PREFIX.length());
            } else if (proto.getAnimatingExit()) {
                mWindowType = WINDOW_TYPE_EXITING;
            } else if (mName.startsWith(DEBUGGER_WINDOW_PREFIX)) {
                mWindowType = WINDOW_TYPE_DEBUGGER;
                mName = mName.substring(DEBUGGER_WINDOW_PREFIX.length());
            } else {
                mWindowType = 0;
            }
            collectDescendantsOfType(WindowState.class, this, mSubWindows);
            mHasCompatScale = proto.getHasCompatScale();
            mGlobalScale = proto.getGlobalScale();
            mRequestedWidth = proto.getRequestedWidth();
            mRequestedHeight = proto.getRequestedHeight();
            mKeepClearRects = new ArrayList();
            for (int i = 0; i < proto.getKeepClearAreasCount(); ++i) {
                RectProto r = proto.getKeepClearAreas(i);
                mKeepClearRects.add(new Rect(r.getLeft(), r.getTop(), r.getRight(), r.getBottom()));
            }
            mUnrestrictedKeepClearRects = new ArrayList();
            for (int i = 0; i < proto.getUnrestrictedKeepClearAreasCount(); ++i) {
                RectProto r = proto.getUnrestrictedKeepClearAreas(i);
                mUnrestrictedKeepClearRects.add(
                        new Rect(r.getLeft(), r.getTop(), r.getRight(), r.getBottom()));
            }
            mMergedLocalInsetsSources = new ArrayList();
            for (int i = 0; i < proto.getMergedLocalInsetsSourcesCount(); ++i) {
                InsetsSourceProto insets = proto.getMergedLocalInsetsSources(i);
                mMergedLocalInsetsSources.add(new InsetsSource(insets));
            }
            final RectProto r = proto.getDimBounds();
            mDimBounds = new Rect(r.getLeft(), r.getTop(), r.getRight(), r.getBottom());
        }

        boolean isStartingWindow() {
            return mWindowType == WINDOW_TYPE_STARTING;
        }

        boolean isExitingWindow() {
            return mWindowType == WINDOW_TYPE_EXITING;
        }

        boolean isDebuggerWindow() {
            return mWindowType == WINDOW_TYPE_DEBUGGER;
        }

        public int getDisplayId() {
            return mDisplayId;
        }

        public int getStackId() {
            return mStackId;
        }

        public Rect getFrame() {
            return mFrame;
        }

        Rect getSurfaceInsets() {
            return mSurfaceInsets;
        }

        Rect getGivenContentInsets() {
            return mGivenContentInsets;
        }

        public Rect getParentFrame() {
            return mParentFrame;
        }

        public Rect getCompatFrame() {
            return mCompatFrame;
        }

        Rect getCrop() {
            return mCrop;
        }

        public boolean isSurfaceShown() {
            return mShown;
        }

        public int getType() {
            return mType;
        }

        public boolean hasCompatScale() {
            return mHasCompatScale;
        }

        public float getGlobalScale() {
            return mGlobalScale;
        }

        public int getRequestedWidth() {
            return mRequestedWidth;
        }

        public int getRequestedHeight() {
            return mRequestedHeight;
        }

        public List<Rect> getKeepClearRects() {
            return mKeepClearRects;
        }

        public List<Rect> getUnrestrictedKeepClearRects() {
            return mUnrestrictedKeepClearRects;
        }

        public List<InsetsSource> getMergedLocalInsetsSources() {
            return mMergedLocalInsetsSources;
        }

        public int getFlags() {
            return mFlags;
        }

        public int getForciblyShownTypes() {
            return mForciblyShownTypes;
        }

        public int getGravity() {
            return mGravity;
        }

        @Nullable
        public Rect getDimBounds() {
            return mDimBounds;
        }

        private String getWindowTypeSuffix(int windowType) {
            switch (windowType) {
                case WINDOW_TYPE_STARTING:
                    return " STARTING";
                case WINDOW_TYPE_EXITING:
                    return " EXITING";
                case WINDOW_TYPE_DEBUGGER:
                    return " DEBUGGER";
                default:
                    break;
            }
            return "";
        }

        @Override
        public String toString() {
            return "WindowState: {" + mAppToken + " " + mName
                    + getWindowTypeSuffix(mWindowType) + "}" + " type=" + mType
                    + " pf=" + mParentFrame;
        }

        public String toLongString() {
            return toString() + " f=" + mFrame + " crop=" + mCrop + " isSurfaceShown="
                    + isSurfaceShown();
        }
    }

    public static class BackNavigationState {
        private boolean mAnimationInProgress;
        private int mLastBackType;
        private boolean mShowWallpaper;

        BackNavigationState(BackNavigationProto proto) {
            if (proto != null) {
                mAnimationInProgress = proto.getAnimationInProgress();
                mLastBackType = proto.getLastBackType();
                mShowWallpaper = proto.getShowWallpaper();
            }
        }

        boolean isAnimationInProgress() {
            return mAnimationInProgress;
        }

        public int getLastBackType() {
            return mLastBackType;
        }

        boolean isShowWallpaper() {
            return mShowWallpaper;
        }
    }

    public static int dpToPx(float dp, int densityDpi) {
        return (int) (dp * densityDpi / DENSITY_DEFAULT + 0.5f);
    }

    int defaultMinimalTaskSize(int displayId) {
        final DisplayContent dc = getDisplay(displayId);
        return dpToPx(dc.mMinSizeOfResizeableTaskDp, dc.getDpi());
    }

    int defaultMinimalDisplaySizeForSplitScreen(int displayId) {
        return dpToPx(ActivityTaskManager.DEFAULT_MINIMAL_SPLIT_SCREEN_DISPLAY_SIZE_DP,
                getDisplay(displayId).getDpi());
    }

    public static class InsetsSource {
        private int mType;
        private Rect mFrame;
        private Rect mVisibleFrame;
        private boolean mVisible;
        private Insets mAttachedInsets;

        InsetsSource(InsetsSourceProto proto) {
            mType = proto.getTypeNumber();
            if (proto.hasFrame()) {
                RectProto frame = proto.getFrame();
                mFrame =
                        new Rect(
                                frame.getLeft(),
                                frame.getTop(),
                                frame.getRight(),
                                frame.getBottom());
            }
            if (proto.hasVisibleFrame()) {
                RectProto frame = proto.getFrame();
                mVisibleFrame =
                        new Rect(
                                frame.getLeft(),
                                frame.getTop(),
                                frame.getRight(),
                                frame.getBottom());
            }
            if (proto.hasAttachedInsets()) {
                InsetsProto attachedInsets = proto.getAttachedInsets();
                mAttachedInsets =
                        Insets.of(
                                attachedInsets.getLeft(),
                                attachedInsets.getTop(),
                                attachedInsets.getRight(),
                                attachedInsets.getBottom());
            }
            mVisible = proto.getVisible();
        }

        int getType() {
            return mType;
        }

        Rect getFrame() {
            return mFrame;
        }

        Rect getVisibleFrame() {
            return mVisibleFrame;
        }

        boolean isVisible() {
            return mVisible;
        }

        Insets getAttachedInsets() {
            return mAttachedInsets;
        }

        /**
         * Check whether this InsetsSource is with given type.
         * @param type The type to which check against.
         * @return {@code true} if this insets source is with the given type.
         */
        public boolean is(int type) {
            return (mType & type) != 0;
        }

        public void insetGivenFrame(Rect inOutFrame) {
            if (mAttachedInsets != null) {
                inOutFrame.inset(mAttachedInsets);
                return;
            }
            if (inOutFrame.left == mFrame.left && inOutFrame.right == mFrame.right) {
                if (inOutFrame.top == mFrame.top) {
                    inOutFrame.top = mFrame.bottom;
                    return;
                }
                if (inOutFrame.bottom == mFrame.bottom) {
                    inOutFrame.bottom = mFrame.top;
                    return;
                }
            }
            if (inOutFrame.top == mFrame.top && inOutFrame.bottom == mFrame.bottom) {
                if (inOutFrame.left == mFrame.left) {
                    inOutFrame.left = mFrame.right;
                    return;
                }
                if (inOutFrame.right == mFrame.right) {
                    inOutFrame.right = mFrame.left;
                    return;
                }
            }
        }

        @Override
        public String toString() {
            return "InsetsSource: {type="
                    + WindowInsets.Type.toString(mType)
                    + " frame="
                    + mFrame
                    + " visibleFrame="
                    + mVisibleFrame
                    + " visible="
                    + mVisible
                    + " attachedInsets="
                    + mAttachedInsets
                    + "}";
        }
    }

    public static class InsetsSourceProvider {
        private Identifier mIdentifier;
        private InsetsSource mSource;
        private WindowState mWindowState;

        InsetsSourceProvider(InsetsSourceProviderProto proto) {
            if (proto.hasSource()) {
                mSource = new InsetsSource(proto.getSource());
            }
            if (proto.hasSourceWindowState()) {
                mWindowState = new WindowState(proto.getSourceWindowState());
            }
            if (proto.hasSourceWindowStateIdentifier()) {
                mIdentifier = new Identifier(proto.getSourceWindowStateIdentifier());
            }
        }

        int getType() {
            return mSource.getType();
        }

        WindowState getWindowState() {
            return mWindowState;
        }

        @Override
        public String toString() {
            return "InsetsSourceProvider: mSource=" + mSource + " mWindowState=" + mWindowState;
        }

    }

    public static class DisplayCutout {
        private Rect mSafeInsets;
        private Rect mBoundLeft;
        private Rect mBoundRight;
        private Rect mBoundTop;
        private Rect mBoundBottom;
        private Rect mWaterfallInsets;
        private int[] mSideOverrides;

        DisplayCutout(DisplayCutoutProto proto) {
            if (proto.hasInsets()) {
                mSafeInsets = extract(proto.getInsets());
            }
            if (proto.hasBoundLeft()) {
                mBoundLeft = extract(proto.getBoundLeft());
            }
            if (proto.hasBoundRight()) {
                mBoundRight = extract(proto.getBoundRight());
            }
            if (proto.hasBoundTop()) {
                mBoundTop = extract(proto.getBoundTop());
            }
            if (proto.hasBoundBottom()) {
                mBoundBottom = extract(proto.getBoundBottom());
            }
            if (proto.hasWaterfallInsets()) {
                mWaterfallInsets = extract(proto.getWaterfallInsets());
            }
            mSideOverrides = proto.getSideOverridesList().stream()
                    .mapToInt(Integer::intValue)
                    .toArray();

        }

        @Override
        public String toString() {
            return "DisplayCutout: mSafeInsets=" + mSafeInsets + " mBoundLeft=" + mBoundLeft
                    + " mBoundRight=" + mBoundRight + " mBoundTop=" + mBoundTop + " mBoundBottom="
                    + mBoundBottom + " mWaterfallInsets=" + mWaterfallInsets + " mSideOverrides="
                    + Arrays.toString(mSideOverrides);
        }
    }

    public static class InsetsState {
        private final ArrayList<InsetsSource> mSources = new ArrayList<>();
        private Rect mDisplayFrame;
        private DisplayCutout mDisplayCutout;

        InsetsState(InsetsStateProto proto) {
            final List<InsetsSourceProto> sourcesProto = proto.getSourcesList();
            for (int i = 0; i < sourcesProto.size(); i++) {
                mSources.add(new InsetsSource(sourcesProto.get(i)));
            }
            if (proto.hasDisplayFrame()) {
                mDisplayFrame = extract(proto.getDisplayFrame());
            }
            if (proto.hasDisplayCutout()) {
                mDisplayCutout = new DisplayCutout(proto.getDisplayCutout());
            }
        }

        @Override
        public String toString() {
            return "InsetsState: mSources=" + mSources + " mDisplayFrame=" + mDisplayFrame
                    + " mDisplayCutout=" + mDisplayCutout;
        }
    }

    public static class InsetsStateController {
        private InsetsState mState;
        private final ArrayList<InsetsSourceProvider> mProviders = new ArrayList<>();

        InsetsStateController(InsetsStateControllerProto proto) {
            if (proto.hasInsetsState()) {
                mState = new InsetsState(proto.getInsetsState());
            }
            final List<InsetsSourceProviderProto> providersProto =
                    proto.getInsetsSourceProvidersList();
            for (int i = 0; i < providersProto.size(); i++) {
                mProviders.add(new InsetsSourceProvider(providersProto.get(i)));
            }
        }

        @Override
        public String toString() {
            return "InsetsStateController: mState=" + mState + " mProviders=" + mProviders;
        }
    }

    public static class Identifier {
        protected final String mName;
        protected final String mAppToken;

        Identifier(IdentifierProto proto) {
            mName = proto.getTitle();
            mAppToken = Integer.toHexString(proto.getHashCode());
        }
    }
}
