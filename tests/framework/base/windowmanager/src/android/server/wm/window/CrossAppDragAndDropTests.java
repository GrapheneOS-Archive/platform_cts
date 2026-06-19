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
import static android.server.wm.dndsourceapp.Components.DRAG_SOURCE;
import static android.server.wm.dndsourceapp.Components.DRAG_SOURCE_DROP_TARGET;
import static android.server.wm.dndtargetapp.Components.DROP_TARGET;
import static android.server.wm.dndtargetappsdk23.Components.DROP_TARGET_SDK23;
import static android.view.Display.DEFAULT_DISPLAY;

import static org.junit.Assume.assumeTrue;

import android.content.ComponentName;
import android.graphics.Point;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.Presubmit;

import org.junit.Before;
import org.junit.Test;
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

    @Test
    public void testCancelSoon() throws Exception {
        assertDropResult(CANCEL_SOON, REQUEST_NONE, RESULT_MISSING);
    }

    @Test
    public void testDisallowGlobal() throws Exception {
        // Verify that dragging to another window doesn't work without FLAG_DRAG_GLOBAL
        assertNoGlobalDragEvents(DRAG_SOURCE, DISALLOW_GLOBAL, DROP_TARGET, RESULT_OK);
    }

    @Test
    public void testDisallowGlobalBelowSdk24() throws Exception {
        assertNoGlobalDragEvents(DRAG_SOURCE, GRANT_NONE, DROP_TARGET_SDK23, RESULT_OK);
    }

    @Test
    public void testDisallowGlobalSameAppWithDifferentUids() throws Exception {
        // Verify that dragging to another window from a different app doesn't work with
        // FLAG_DRAG_GLOBAL_SAME_APP
        assertNoGlobalDragEvents(DRAG_SOURCE, GLOBAL_SAME_APP, DROP_TARGET, RESULT_OK);
    }

    @Test
    public void testGlobalSameAppWithSameUids() throws Exception {
        // Verify that dragging to another window from the same app works with
        // FLAG_DRAG_GLOBAL_SAME_APP
        assertDragAndDropResults(
                DRAG_SOURCE,
                GLOBAL_SAME_APP,
                DRAG_SOURCE_DROP_TARGET,
                REQUEST_NONE,
                RESULT_OK,
                RESULT_OK,
                RESULT_IGNORE);
    }

    @Test
    public void testFileUriLocal() throws Exception {
        assertNoGlobalDragEvents(DRAG_SOURCE, FILE_LOCAL, DROP_TARGET, RESULT_OK);
    }

    @Test
    public void testFileUriGlobal() throws Exception {
        assertNoGlobalDragEvents(DRAG_SOURCE, FILE_GLOBAL, DROP_TARGET, RESULT_EXCEPTION);
    }

    @Test
    public void testGrantNoneRequestNone() throws Exception {
        assertDropResult(GRANT_NONE, REQUEST_NONE, RESULT_EXCEPTION);
    }

    @Test
    public void testGrantNoneRequestRead() throws Exception {
        assertDropResult(GRANT_NONE, REQUEST_READ, RESULT_NULL_DROP_PERMISSIONS);
    }

    @Test
    public void testGrantNoneRequestWrite() throws Exception {
        assertDropResult(GRANT_NONE, REQUEST_WRITE, RESULT_NULL_DROP_PERMISSIONS);
    }

    @Test
    public void testGrantReadRequestNone() throws Exception {
        assertDropResult(GRANT_READ, REQUEST_NONE, RESULT_EXCEPTION);
    }

    @Test
    public void testGrantReadRequestRead() throws Exception {
        assertDropResult(GRANT_READ, REQUEST_READ, RESULT_OK);
    }

    @Test
    public void testGrantReadRequestWrite() throws Exception {
        assertDropResult(GRANT_READ, REQUEST_WRITE, RESULT_EXCEPTION);
    }

    @Test
    public void testGrantReadNoPrefixRequestReadNested() throws Exception {
        assertDropResult(GRANT_READ_NOPREFIX, REQUEST_READ_NESTED, RESULT_EXCEPTION);
    }

    @Test
    public void testGrantReadPrefixRequestReadNested() throws Exception {
        assertDropResult(GRANT_READ_PREFIX, REQUEST_READ_NESTED, RESULT_OK);
    }

    @Test
    public void testGrantPersistableRequestTakePersistable() throws Exception {
        assertDropResult(GRANT_READ_PERSISTABLE, REQUEST_TAKE_PERSISTABLE, RESULT_OK);
    }

    @Test
    public void testGrantReadRequestTakePersistable() throws Exception {
        assertDropResult(GRANT_READ, REQUEST_TAKE_PERSISTABLE, RESULT_EXCEPTION);
    }

    @Test
    public void testGrantWriteRequestNone() throws Exception {
        assertDropResult(GRANT_WRITE, REQUEST_NONE, RESULT_EXCEPTION);
    }

    @Test
    public void testGrantWriteRequestRead() throws Exception {
        assertDropResult(GRANT_WRITE, REQUEST_READ, RESULT_EXCEPTION);
    }

    @Test
    public void testGrantWriteRequestWrite() throws Exception {
        assertDropResult(GRANT_WRITE, REQUEST_WRITE, RESULT_OK);
    }

    @Test
    public void testOnReceiveContentListener_TextView_GrantRead() throws Exception {
        assertDropResult(GRANT_READ, TARGET_ON_RECEIVE_CONTENT_LISTENER_TEXT_VIEW, RESULT_OK);
    }

    @Test
    public void testOnReceiveContentListener_TextView_GrantNone() throws Exception {
        assertDropResult(
                GRANT_NONE, TARGET_ON_RECEIVE_CONTENT_LISTENER_TEXT_VIEW, RESULT_EXCEPTION);
    }

    @Test
    public void testOnReceiveContentListener_EditText_GrantRead() throws Exception {
        assertDropResult(GRANT_READ, TARGET_ON_RECEIVE_CONTENT_LISTENER_EDIT_TEXT, RESULT_OK);
    }

    @Test
    public void testOnReceiveContentListener_EditText_GrantNone() throws Exception {
        assertDropResult(
                GRANT_NONE, TARGET_ON_RECEIVE_CONTENT_LISTENER_EDIT_TEXT, RESULT_EXCEPTION);
    }

    @Test
    public void testOnReceiveContentListener_LinearLayout_GrantRead() throws Exception {
        assertDropResult(GRANT_READ, TARGET_ON_RECEIVE_CONTENT_LISTENER_LINEAR_LAYOUT, RESULT_OK);
    }

    @Test
    public void testOnReceiveContentListener_LinearLayout_GrantNone() throws Exception {
        assertDropResult(
                GRANT_NONE, TARGET_ON_RECEIVE_CONTENT_LISTENER_LINEAR_LAYOUT, RESULT_EXCEPTION);
    }
}
