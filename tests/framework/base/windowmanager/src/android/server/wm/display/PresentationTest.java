/*
 * Copyright (C) 2020 The Android Open Source Project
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

package android.server.wm.display;

import static android.app.WindowConfiguration.WINDOWING_MODE_UNDEFINED;
import static android.server.wm.WindowManagerState.STATE_STOPPED;
import static android.server.wm.second.Components.SECOND_ACTIVITY;
import static android.server.wm.second.Components.SECOND_TRANSLUCENT_FLOATING_ACTIVITY;
import static android.view.Display.DEFAULT_DISPLAY;
import static android.view.Display.INVALID_DISPLAY;
import static android.view.WindowManager.LayoutParams.TYPE_PRIVATE_PRESENTATION;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.app.ActivityOptions;
import android.app.Presentation;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.platform.test.annotations.AsbSecurityTest;
import android.platform.test.annotations.Presubmit;
import android.server.wm.MultiDisplayTestBase;
import android.server.wm.WindowManagerState;
import android.server.wm.app.Components;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.widget.TextView;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Build/Install/Run:
 *     atest CtsWindowManagerDeviceDisplay:PresentationTest
 *
 * <p>Note: Package cleanup for {@code android.server.wm.app} is automatically handled
 * by the base class {@link android.server.wm.ActivityManagerTestBase} via its teardown rules, so
 * explicit force-stop is not required in this subclass.
 */
@Presubmit
public class PresentationTest extends MultiDisplayTestBase {
    private static final String TAG = "PresentationTest";

    private VirtualDisplaySession mVirtualDisplaySession;

    // WindowManager.LayoutParams.TYPE_PRESENTATION
    private static final int TYPE_PRESENTATION = 2037;

    private static final int[] PRESENTATION_WINDOW_TYPES = {
        TYPE_PRESENTATION, TYPE_PRIVATE_PRESENTATION
    };

    @Before
    @Override
    public void setUp() throws Exception {
        assumeTrue(supportsMultiDisplay());
        super.setUp();
        mVirtualDisplaySession = createManagedVirtualDisplaySession();
    }

    /**
     * Asserts that a presentation can be created on a presentation display, which is the most basic
     * scenario the API is intended for.
     */
    @ApiTest(apis = {"android.app.Presentation#show"})
    @Test
    public void testPresentationAllowedOnPresentationDisplay() {
        final WindowManagerState.DisplayContent displayForActivity = createDisplayForActivity();
        final WindowManagerState.DisplayContent presentationDisplay = createPresentationDisplay();
        launchPresentationActivity(displayForActivity.mId, presentationDisplay.mId);
        waitAndAssertPesentationOnDisplayAndMatchesDisplayMetrics(presentationDisplay.mId);
    }

    /** Asserts that a presentation occludes another activity behind it. */
    @ApiTest(apis = {"android.app.Presentation#show"})
    @Test
    public void testPresentationOccludesOtherActivitiesBehind() {
        final WindowManagerState.DisplayContent displayForActivity = createDisplayForActivity();
        final WindowManagerState.DisplayContent presentationDisplay = createPresentationDisplay();

        launchActivityOnDisplay(
                Components.TEST_ACTIVITY, WINDOWING_MODE_UNDEFINED, presentationDisplay.mId);
        launchPresentationActivity(displayForActivity.mId, presentationDisplay.mId);

        waitAndAssertPesentationOnDisplayAndMatchesDisplayMetrics(presentationDisplay.mId);
        assertTrue(mWmState.waitForActivityState(Components.TEST_ACTIVITY, STATE_STOPPED));
        mWmState.waitAndAssertVisibilityGone(Components.TEST_ACTIVITY);
    }

    /**
     * Asserts that a presentation is disallowed from being shown over the activity that's created
     * the presentation, even if it's a presentation display.
     */
    @ApiTest(apis = {"android.app.Presentation#show"})
    @Test
    public void testPresentationBlockedOverHostActivity() {
        final WindowManagerState.DisplayContent displayForActivity =
                createPresentationDisplayForActivity();
        launchPresentationActivity(displayForActivity.mId, displayForActivity.mId);
        waitAndAssertNoPresentationDisplayed();
    }

    /** Asserts that hiding a presentation leads to removing it automatically. */
    @ApiTest(apis = {"android.app.Presentation#show", "android.app.Presentation#hide"})
    @Test
    public void testInvisiblePresentationDisallowed() {
        final WindowManagerState.DisplayContent displayForActivity = createDisplayForActivity();
        final WindowManagerState.DisplayContent presentationDisplay = createPresentationDisplay();
        launchPresentationActivity(displayForActivity.mId, presentationDisplay.mId);
        waitAndAssertPesentationOnDisplayAndMatchesDisplayMetrics(presentationDisplay.mId);

        // Have the host activity hide the presentation, but Window Manager doesn't allow an
        // invisible presentation and immediately kills it.
        Intent intent = new Intent(Components.PresentationActivity.HIDE_PRESENTATION);
        mContext.sendBroadcast(intent);
        waitAndAssertNoPresentationDisplayed();
    }

    /**
     * Asserts that a presentation is blocked on an internal display if the config overlay is
     * disabled.
     */
    @ApiTest(apis = {"android.app.Presentation#show"})
    @Test
    public void testPresentationDisallowedOnInternalWithConfigFlagDisabled() {
        assumeDefaultDisplayIsInternal();
        assumeFalse(getAllowPresentationOnInternalDisplay());

        final WindowManagerState.DisplayContent displayForActivity = createDisplayForActivity();
        launchPresentationActivity(displayForActivity.mId, DEFAULT_DISPLAY);
        waitAndAssertNoPresentationDisplayed();
    }

    /**
     * Asserts that a presentation is allowed even on an internal display as long as the activity
     * that's created the presentation is globally focused on another display.
     */
    @ApiTest(apis = {"android.app.Presentation#show"})
    @Test
    public void testPresentationAllowedOnInternalDisplayWithFocusedHostTaskOnAnotherDisplay() {
        assumeDefaultDisplayIsInternal();
        assumeTrue(getAllowPresentationOnInternalDisplay());

        final WindowManagerState.DisplayContent displayForActivity = createDisplayForActivity();
        launchPresentationActivity(displayForActivity.mId, DEFAULT_DISPLAY);
        waitAndAssertPesentationOnDisplayAndMatchesDisplayMetrics(DEFAULT_DISPLAY);
    }

    /** Asserts that a presentation isn't dismissed with display resize. */
    @ApiTest(apis = {"android.app.Presentation#show"})
    @Test
    public void testPresentationNotDismissAfterResizeDisplay() {
        final WindowManagerState.DisplayContent displayForActivity = createDisplayForActivity();
        final WindowManagerState.DisplayContent display =
                createDisplay(
                        false /* isSimulated */,
                        true /* isPresentation */,
                        false /* resizeDisplay */,
                        true /* isPublic */);

        assertThat(display.getFlags() & Display.FLAG_PRESENTATION)
                .isEqualTo(Display.FLAG_PRESENTATION);

        launchPresentationActivity(displayForActivity.mId, display.mId);
        waitAndAssertPesentationOnDisplayAndMatchesDisplayMetrics(display.mId);

        mVirtualDisplaySession.resizeDisplay();

        assertTrue("Presentation must not dismiss on external public display even if"
                + "display resize", mWmState.waitForWithAmState(
                state -> isPresentationOnDisplay(state, display.mId),
                "Presentation window still shows"));
    }

    /** Asserts that a private presentation is created on a private presentation display. */
    @ApiTest(apis = {"android.app.Presentation#show"})
    @Test
    public void testPrivatePresentationCreatedOnPrivatePresentationDisplay() {
        final WindowManagerState.DisplayContent displayForActivity = createDisplayForActivity();
        final WindowManagerState.DisplayContent privatePresentationDisplay =
                createPrivatePresentationDisplay();
        launchPresentationActivity(displayForActivity.mId, privatePresentationDisplay.mId);
        waitAndAssertPesentationOnDisplayAndMatchesDisplayMetrics(privatePresentationDisplay.mId);
    }

    @ApiTest(apis = {"android.app.Presentation#show"})
    @AsbSecurityTest(cveBugId = 527038421)
    @Test
    public void testPresentationDisallowedWithoutGlobalFocus_noActivity() throws Exception {
        final WindowManagerState.DisplayContent presentationDisplayContent =
                createPresentationDisplayForActivity();
        final Display presentationDisplay =
                mContext.getSystemService(DisplayManager.class)
                        .getDisplay(presentationDisplayContent.mId);
        assertNotNull(presentationDisplay);

        final Handler handler = new Handler(Looper.getMainLooper());
        final CountDownLatch latch = new CountDownLatch(1);

        final boolean[] success = new boolean[1];
        handler.post(
                () -> {
                    final TextView view = new TextView(mContext);
                    view.setText("I'm a presentation");
                    view.setGravity(Gravity.CENTER);
                    view.setBackgroundColor(Color.RED);
                    final Presentation presentation =
                            new Presentation(mContext, presentationDisplay);
                    presentation.setContentView(view);
                    presentation.setTitle(mContext.getPackageName());
                    try {
                        presentation.show();
                        success[0] = true;
                    } catch (Exception e) {
                        Log.i(TAG, "Got the exception.", e);
                        success[0] = false;
                    } finally {
                        latch.countDown();
                    }
                });
        assertTrue(latch.await(5, TimeUnit.SECONDS));

        assertFalse(
                "The test doesn't have any activity, but the presentation is shown.", success[0]);
    }

    @ApiTest(apis = {"android.app.Presentation#show"})
    @AsbSecurityTest(cveBugId = 527038421)
    @Test
    public void testPresentationDisallowedWithoutGlobalFocus_unfocusedActivity() throws Exception {
        final WindowManagerState.DisplayContent displayForActivity = createDisplayForActivity();
        final WindowManagerState.DisplayContent presentationDisplay = createPresentationDisplay();

        launchPresentationActivity(displayForActivity.mId, INVALID_DISPLAY);

        launchActivityOnDisplay(SECOND_ACTIVITY, WINDOWING_MODE_UNDEFINED, DEFAULT_DISPLAY);

        mWmState.assertVisibility(Components.PRESENTATION_ACTIVITY, true);
        mWmState.assertFocusedActivity("Second activity must be focused", SECOND_ACTIVITY);

        Intent showIntent = new Intent(Components.PresentationActivity.SHOW_PRESENTATION);
        showIntent.setPackage(Components.PRESENTATION_ACTIVITY.getPackageName());
        showIntent.putExtra(
                Components.PresentationActivity.KEY_DISPLAY_ID, presentationDisplay.mId);
        mContext.sendBroadcast(showIntent);

        waitAndAssertNoPresentationDisplayed();
    }

    @ApiTest(apis = {"android.app.Presentation#show"})
    @AsbSecurityTest(cveBugId = 527038421)
    @Test
    public void testPresentationDisallowedWithoutGlobalFocus_unfocusedActivityOnSameDisplay()
            throws Exception {
        final WindowManagerState.DisplayContent displayForActivity = createDisplayForActivity();
        final WindowManagerState.DisplayContent presentationDisplay = createPresentationDisplay();

        launchPresentationActivity(displayForActivity.mId, INVALID_DISPLAY);

        launchActivityOnDisplay(
                SECOND_TRANSLUCENT_FLOATING_ACTIVITY,
                WINDOWING_MODE_UNDEFINED,
                displayForActivity.mId);

        mWmState.assertVisibility(Components.PRESENTATION_ACTIVITY, true);
        mWmState.assertFocusedActivity(
                "Second translucent activity must be focused",
                SECOND_TRANSLUCENT_FLOATING_ACTIVITY);

        Intent showIntent = new Intent(Components.PresentationActivity.SHOW_PRESENTATION);
        showIntent.setPackage(Components.PRESENTATION_ACTIVITY.getPackageName());
        showIntent.putExtra(
                Components.PresentationActivity.KEY_DISPLAY_ID, presentationDisplay.mId);
        mContext.sendBroadcast(showIntent);

        waitAndAssertNoPresentationDisplayed();
    }

    private boolean isPresentationOnDisplay(WindowManagerState windowManagerState, int displayId) {
        final List<WindowManagerState.WindowState> states =
                windowManagerState.getMatchingWindowType(TYPE_PRESENTATION);
        for (WindowManagerState.WindowState ws : states) {
            if (ws.getDisplayId() == displayId) return true;
        }
        return false;
    }

    private void waitAndAssertNoPresentationDisplayed() {
        mWmState.computeState();
        assertFalse(
                "Presentation window must not be displayed",
                mWmState.waitForWithAmState(
                        state ->
                                !mWmState.getWindowsByPackageName(
                                                Components.PRESENTATION_ACTIVITY.getPackageName(),
                                                PRESENTATION_WINDOW_TYPES)
                                        .isEmpty(),
                        "Presentation window displayed"));
    }

    private void waitAndAssertPesentationOnDisplayAndMatchesDisplayMetrics(int displayId) {
        waitForOrFail(
                "Presentation that matches display metrics didn't show up",
                () -> {
                    mWmState.computeState();
                    WindowManagerState.DisplayContent display = mWmState.getDisplay(displayId);
                    final boolean isPrivate =
                            (display.getFlags() & Display.FLAG_PRIVATE) == Display.FLAG_PRIVATE;
                    final List<WindowManagerState.WindowState> presentationWindows =
                            mWmState.getWindowsByPackageName(
                                    Components.PRESENTATION_ACTIVITY.getPackageName(),
                                    isPrivate ? TYPE_PRIVATE_PRESENTATION : TYPE_PRESENTATION);
                    if (presentationWindows.isEmpty()) return false;
                    WindowManagerState.WindowState presentationWindowState =
                            presentationWindows.get(0);
                    if (presentationWindowState.getDisplayId() != display.mId) return false;

                    return display.getDisplayRect()
                            .equals(
                                    presentationWindowState
                                            .getFullConfiguration()
                                            .windowConfiguration
                                            .getBounds());
                });
    }

    private WindowManagerState.DisplayContent createDisplayForActivity() {
        return createDisplay(
                true /* isSimulated */,
                false /* isPresentation */,
                true /* resizeDisplay */,
                true /* isPublic */);
    }

    private WindowManagerState.DisplayContent createPresentationDisplayForActivity() {
        return createDisplay(
                true /* isSimulated */,
                true /* isPresentation */,
                true /* resizeDisplay */,
                true /* isPublic */);
    }

    private WindowManagerState.DisplayContent createPresentationDisplay() {
        return createDisplay(
                false /* isSimulated */,
                true /* isPresentation */,
                true /* resizeDisplay */,
                true /* isPublic */);
    }

    private WindowManagerState.DisplayContent createNonPresentationDisplay() {
        return createDisplay(
                false /* isSimulated */,
                false /* isPresentation */,
                true /* resizeDisplay */,
                true /* isPublic */);
    }

    private WindowManagerState.DisplayContent createPrivatePresentationDisplay() {
        return createDisplay(
                false /* isSimulated */,
                true /* isPresentation */,
                true /* resizeDisplay */,
                false /* isPublic */);
    }

    private WindowManagerState.DisplayContent createDisplay(
            boolean isSimulated, boolean isPresentation, boolean resizeDisplay, boolean isPublic) {
        // TODO(b/399505380): Use setPublicDisplay() and add a test with it.
        final WindowManagerState.DisplayContent display =
                mVirtualDisplaySession
                        .setSimulateDisplay(isSimulated)
                        .setPresentationDisplay(isPresentation)
                        .setPublicDisplay(isPublic)
                        .setResizeDisplay(resizeDisplay)
                        .createDisplay();
        assertThat((display.getFlags() & Display.FLAG_PRESENTATION) == Display.FLAG_PRESENTATION)
                .isEqualTo(isSimulated || isPresentation);
        assertThat((display.getFlags() & Display.FLAG_PRIVATE) == Display.FLAG_PRIVATE)
                .isEqualTo(!isPublic);
        assertThat((display.getFlags() & Display.FLAG_TRUSTED) == Display.FLAG_TRUSTED)
                .isEqualTo(isSimulated);
        return display;
    }

    private void launchPresentationActivity(
            int displayIdForActivity, int displayIdForPresentation) {
        Intent intent = new Intent();
        intent.setComponent(Components.PRESENTATION_ACTIVITY);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra(Components.PresentationActivity.KEY_DISPLAY_ID, displayIdForPresentation);
        final ActivityOptions launchOptions = ActivityOptions.makeBasic();
        launchOptions.setLaunchDisplayId(displayIdForActivity);
        final Bundle bundle = launchOptions.toBundle();
        mContext.startActivity(intent, bundle);
        waitAndAssertResumedAndFocusedActivityOnDisplay(
                Components.PRESENTATION_ACTIVITY,
                displayIdForActivity,
                "Launched activity must be on top");
    }

    private boolean getAllowPresentationOnInternalDisplay() {
        return mContext.getResources()
                .getBoolean(
                        Resources.getSystem()
                                .getIdentifier(
                                        "config_allowPresentationOnInternalDisplay",
                                        "bool",
                                        "android"));
    }

    private void assumeDefaultDisplayIsInternal() {
        final DisplayManager displayManager = mContext.getSystemService(DisplayManager.class);
        final Display defaultDisplay = displayManager.getDisplay(DEFAULT_DISPLAY);
        assumeTrue(defaultDisplay.isInternal());
    }
}
