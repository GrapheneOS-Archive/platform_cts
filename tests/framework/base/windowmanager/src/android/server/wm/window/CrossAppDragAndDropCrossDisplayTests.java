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

package android.server.wm.window;

import static android.provider.Settings.Secure.INCLUDE_DEFAULT_DISPLAY_IN_TOPOLOGY;
import static android.server.wm.WindowManagerState.STATE_RESUMED;
import static android.server.wm.dndsourceapp.Components.DRAG_SOURCE;
import static android.server.wm.dndsourceapp.Components.DRAG_SOURCE_DROP_TARGET;
import static android.server.wm.dndtargetapp.Components.DROP_TARGET;
import static android.view.Display.DEFAULT_DISPLAY;
import static android.view.Surface.ROTATION_0;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.Presubmit;
import android.provider.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;

import platform.test.desktop.DesktopModeTestUtil;
import platform.test.desktop.DesktopMouseTestRule;
import platform.test.desktop.LogicalDisplayPointPx;
import platform.test.desktop.SimulatedConnectedDisplayTestRule;

import java.util.List;

/** Build/Install/Run: atest CtsWindowManagerDeviceWindow:CrossAppDragAndDropCrossDisplayTests */
@Presubmit
@AppModeFull(reason = "Requires android.permission.MANAGE_ACTIVITY_TASKS")
@android.server.wm.annotation.Group2
public class CrossAppDragAndDropCrossDisplayTests extends CrossAppDragAndDropTestBase {

    @ClassRule
    public static final SimulatedConnectedDisplayTestRule sConnectedDisplayTestRule =
            new SimulatedConnectedDisplayTestRule();

    @Rule
    public final DesktopMouseTestRule mMouseTestRule =
            new DesktopMouseTestRule(/* deferSetup= */ true);

    private int mEnableDefaultDisplayInTopologyState;

    @BeforeClass
    public static void setUpClass() throws Exception {
        assumeDeviceSupportsLaunchMode();
        sConnectedDisplayTestRule.setupTestDisplays(1);
    }

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        mEnableDefaultDisplayInTopologyState = isDefaultDisplayInTopologyEnabled();
    }

    @After
    @Override
    public void tearDown() {
        super.tearDown();
        setEnableDefaultDisplayInTopology(mEnableDefaultDisplayInTopologyState);
    }

    private static void assumeDeviceSupportsLaunchMode() throws Exception {
        final Context context = getInstrumentation().getContext();
        assumeDesktopModeSupported(context);
        assumeFalse(
                context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
    }

    private static void assumeDesktopModeSupported(Context context) {
        Resources resources = context.getResources();
        boolean isDesktopModeSupported = new DesktopModeTestUtil(resources).canEnterDesktopMode();
        assumeTrue("Device does not support desktop mode", isDesktopModeSupported);
    }

    @Override
    protected void launchActivities(
            ComponentName sourceComponentName,
            String sourceMode,
            ComponentName targetComponentName,
            String targetMode) {
        setDeviceRotationTo0();
        setEnableDefaultDisplayInTopology(/* enable= */ 1);

        List<Integer> displayIds = sConnectedDisplayTestRule.getAddedDisplays();
        mWmState.waitForAppTransitionIdleOnDisplay(displayIds.get(0));
        mWmState.waitForAppTransitionIdleOnDisplay(DEFAULT_DISPLAY);

        runWithShellPermission(() -> mMouseTestRule.setupMouse());

        // Launch primary activity.
        getLaunchActivityBuilder()
                .setTargetActivity(sourceComponentName)
                .setUseInstrumentation()
                .setWaitForLaunched(true)
                .setIntentExtra(
                        bundle -> {
                            bundle.putString(EXTRA_MODE, sourceMode);
                            bundle.putString(EXTRA_LOGTAG, mSourceLogTag);
                        })
                .setDisplayId(DEFAULT_DISPLAY)
                .execute();
        mWmState.waitForActivityState(sourceComponentName, STATE_RESUMED);

        // Launch secondary activity.
        getLaunchActivityBuilder()
                .setTargetActivity(targetComponentName)
                .setUseInstrumentation()
                .setWaitForLaunched(true)
                .setIntentExtra(
                        bundle -> {
                            bundle.putString(EXTRA_MODE, targetMode);
                            bundle.putString(EXTRA_LOGTAG, mTargetLogTag);
                        })
                .setDisplayId(displayIds.get(0))
                .execute();
        mWmState.waitForActivityState(targetComponentName, STATE_RESUMED);
    }

    // TODO(b/449871044): Temporary workaround due to events from mouse with associated
    //   displayId are not processed correctly when default display and external display
    //   has a different rotation
    private void setDeviceRotationTo0() {
        if (getDeviceRotation(DEFAULT_DISPLAY) == ROTATION_0) {
            return;
        }
        mWmState.waitForAppTransitionIdleOnDisplay(DEFAULT_DISPLAY);
        createManagedRotationSession().set(ROTATION_0, /* waitForRotation= */ true);
        mWmState.waitForAppTransitionIdleOnDisplay(DEFAULT_DISPLAY);
    }

    private int isDefaultDisplayInTopologyEnabled() {
        return Settings.Secure.getInt(
                mContext.getContentResolver(), INCLUDE_DEFAULT_DISPLAY_IN_TOPOLOGY, 0);
    }

    private void setEnableDefaultDisplayInTopology(int enable) {
        Settings.Secure.putInt(
                mContext.getContentResolver(), INCLUDE_DEFAULT_DISPLAY_IN_TOPOLOGY, enable);
    }

    @Override
    protected void injectInput(LogicalDisplayPointPx from, LogicalDisplayPointPx to, int steps) {
        runWithShellPermission(
                () -> {
                    mMouseTestRule.move(from);
                    mMouseTestRule.startDrag();
                    mMouseTestRule.move(to);
                    mMouseTestRule.stopDrag();
                });
    }

    @Test
    public void testFileUriLocal() throws Exception {
        assertNoGlobalDragEvents(DRAG_SOURCE, FILE_LOCAL, DROP_TARGET, RESULT_OK);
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
}
