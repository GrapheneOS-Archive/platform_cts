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
 * limitations under the License.
 */

package android.server.wm.window;

import static android.app.WindowConfiguration.WINDOWING_MODE_FREEFORM;
import static android.server.wm.CliIntentExtra.extraString;
import static android.server.wm.UiDeviceUtils.dragPointer;
import static android.view.Display.DEFAULT_DISPLAY;

import static org.junit.Assume.assumeTrue;

import android.content.ComponentName;
import android.graphics.Point;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.Presubmit;

import org.junit.Before;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import platform.test.desktop.LogicalDisplayPointPx;

/** Build/Install/Run: atest CtsWindowManagerDeviceWindow:CrossAppDragAndDropTests */
@Presubmit
@AppModeFull(reason = "Requires android.permission.MANAGE_ACTIVITY_TASKS")
@RunWith(Parameterized.class)
@android.server.wm.annotation.Group2
public class CrossAppDragAndDropTests extends CrossAppDragAndDropTestBase {

    public enum LaunchMode {
        FREEFORM,
        SPLIT_SCREEN
    }

    @Parameterized.Parameter public LaunchMode mLaunchMode;

    @Parameterized.Parameters(name = "{0}")
    public static Object[] activityLaunchModes() {
        return LaunchMode.values();
    }

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        assumeDeviceSupportsLaunchMode();
    }

    private void assumeDeviceSupportsLaunchMode() {
        switch (mLaunchMode) {
            case FREEFORM -> assumeTrue(supportsFreeform());
            case SPLIT_SCREEN -> assumeTrue(supportsSplitScreenMultiWindow());
        }
    }

    @Override
    protected void launchActivities(
            ComponentName sourceComponentName,
            String sourceMode,
            ComponentName targetComponentName,
            String targetMode)
            throws Exception {
        switch (mLaunchMode) {
            case FREEFORM ->
                    launchFreeformActivities(
                            sourceComponentName, sourceMode, targetComponentName, targetMode);
            case SPLIT_SCREEN ->
                    launchSplitScreenActivities(
                            sourceComponentName, sourceMode, targetComponentName, targetMode);
        }
    }

    @Override
    protected void injectInput(LogicalDisplayPointPx from, LogicalDisplayPointPx to, int steps) {
        dragPointer(from.getPoint(), to.getPoint(), steps);
    }

    private void launchFreeformActivities(ComponentName sourceComponentName,
            String sourceMode, ComponentName targetComponentName, String targetMode)
            throws Exception {
        // Fallback to try to launch two freeform windows side by side.
        Point displaySize = getDisplaySize();
        launchFreeformActivity(sourceComponentName, sourceMode, mSourceLogTag,
                displaySize, true /* leftSide */);
        launchFreeformActivity(targetComponentName, targetMode, mTargetLogTag,
                displaySize, false /* leftSide */);
    }

    /**
     * @param displaySize size of the display
     * @param leftSide    {@code true} to launch the app taking up the left half of the display,
     *                    {@code false} to launch the app taking up the right half of the display.
     */
    private void launchFreeformActivity(ComponentName componentName, String mode,
            String logtag, Point displaySize, boolean leftSide) throws Exception {
        launchActivity(componentName, WINDOWING_MODE_FREEFORM, extraString("mode", mode),
                extraString("logtag", logtag));
        Point topLeft = new Point(leftSide ? 0 : displaySize.x / 2, 0);
        Point bottomRight = new Point(leftSide ? displaySize.x / 2 : displaySize.x, displaySize.y);
        resizeActivityTask(componentName, topLeft.x, topLeft.y, bottomRight.x, bottomRight.y);
        waitAndAssertResumedAndFocusedActivityOnDisplay(componentName, DEFAULT_DISPLAY,
                "Activity launched as freeform should be resumed");
    }

    private void launchSplitScreenActivities(ComponentName sourceComponentName,
            String sourceMode, ComponentName targetComponentName, String targetMode) {
        // Launch primary activity.
        getLaunchActivityBuilder()
                .setTargetActivity(sourceComponentName)
                .setUseInstrumentation()
                .setWaitForLaunched(true)
                .setIntentExtra(bundle -> {
                    bundle.putString(EXTRA_MODE, sourceMode);
                    bundle.putString(EXTRA_LOGTAG, mSourceLogTag);
                }).execute();

        // Launch secondary activity.
        getLaunchActivityBuilder().setTargetActivity(targetComponentName)
                .setUseInstrumentation()
                .setWaitForLaunched(true)
                .setIntentExtra(bundle -> {
                    bundle.putString(EXTRA_MODE, targetMode);
                    bundle.putString(EXTRA_LOGTAG, mTargetLogTag);
                }).execute();
        moveActivitiesToSplitScreen(sourceComponentName, targetComponentName);
    }

    private Point getDisplaySize() {
        final Point displaySize = new Point();
        mDm.getDisplay(DEFAULT_DISPLAY).getRealSize(displaySize);
        return displaySize;
    }
}
