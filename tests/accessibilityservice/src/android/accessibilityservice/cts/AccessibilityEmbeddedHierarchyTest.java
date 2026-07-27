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
 * limitations under the License.
 */

package android.accessibilityservice.cts;

import static android.accessibilityservice.cts.utils.AsyncUtils.DEFAULT_TIMEOUT_MS;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import android.accessibility.cts.common.AccessibilityDumpOnFailureRule;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.cts.activities.AccessibilityTestActivity;
import android.accessibilityservice.cts.utils.DisplayUtils;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.platform.test.annotations.Presubmit;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.CtsWindowInfoUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.SurfaceControlViewHost;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.lifecycle.Lifecycle;
import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;

import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.PollingCheck;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.TimeoutException;

/**
 * Tests that AccessibilityNodeInfos from an embedded hierarchy that is present to another
 * hierarchy are properly populated.
 */
@CddTest(requirements = {"3.10/C-1-1,C-1-2"})
@RunWith(AndroidJUnit4.class)
@Presubmit
public class AccessibilityEmbeddedHierarchyTest {
    private static Instrumentation sInstrumentation;
    private static UiAutomation sUiAutomation;
    private static UiDevice sUiDevice;

    private final ActivityScenarioRule<AccessibilityEmbeddedHierarchyActivity> mActivityRule =
            new ActivityScenarioRule<>(AccessibilityEmbeddedHierarchyActivity.class);

    private static final String HOST_PARENT_RESOURCE_NAME =
            "android.accessibilityservice.cts:id/host_surfaceview";
    private static final String EMBEDDED_CONTAINER_RESOURCE_NAME =
            "android.accessibilityservice.cts:id/embedded_scrollView";

    private static final String EMBEDDED_EDITTEXT_RESOURCE_NAME =
            "android.accessibilityservice.cts:id/embedded_editText";

    private final AccessibilityDumpOnFailureRule mDumpOnFailureRule =
            new AccessibilityDumpOnFailureRule();

    private final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule(sUiAutomation);

    private AccessibilityEmbeddedHierarchyActivity mActivity;

    @Rule
    public final RuleChain mRuleChain =
            RuleChain.outerRule(mActivityRule).around(mCheckFlagsRule).around(mDumpOnFailureRule);

    @BeforeClass
    public static void oneTimeSetup() {
        sInstrumentation = InstrumentationRegistry.getInstrumentation();
        sInstrumentation.setInTouchMode(false);
        sUiAutomation = sInstrumentation.getUiAutomation();
        sUiDevice = UiDevice.getInstance(sInstrumentation);
        AccessibilityServiceInfo info = sUiAutomation.getServiceInfo();
        info.flags |=
                AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
                        | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        sUiAutomation.setServiceInfo(info);
    }

    @AfterClass
    public static void postTestTearDown() {
        sUiAutomation.destroy();
        sInstrumentation.resetInTouchMode();
    }

    @Before
    public void setUp() throws Throwable {
        mActivityRule.getScenario()
                .moveToState(Lifecycle.State.RESUMED)
                .onActivity(activity -> mActivity = activity);
        sUiDevice.waitForIdle();
    }

    @Test
    public void testEmbeddedViewCanBeFound() {
        final AccessibilityNodeInfo target =
                findEmbeddedAccessibilityNodeInfo(sUiAutomation.getRootInActiveWindow());
        assertThat(target).isNotNull();
    }

    @Test
    public void testEmbeddedView_PerformActionTransfersWindowInputFocus() {
        final View hostView = mActivity.mInputFocusableView;
        final View embeddedView = mActivity.mViewHost.getView();
        final AccessibilityNodeInfo embeddedNode =
                findEmbeddedAccessibilityNodeInfo(sUiAutomation.getRootInActiveWindow());
        assertThat(hostView.isFocusable()).isTrue();
        assertThat(embeddedView.isFocusable()).isTrue();

        // Start by ensuring the host-side view has window input focus.
        hostView.performClick();
        assertThat(CtsWindowInfoUtils.waitForWindowFocus(hostView, true)).isTrue();
        assertThat(embeddedView.hasWindowFocus()).isFalse();

        // ACTION_ACCESSIBILITY_FOCUS should not transfer window input focus.
        embeddedNode.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
        assertThat(CtsWindowInfoUtils.waitForWindowFocus(embeddedView, true)).isFalse();

        // Other actions like ACTION_CLICK should transfer window input focus.
        embeddedNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        assertThat(CtsWindowInfoUtils.waitForWindowFocus(embeddedView, true)).isTrue();
        assertThat(hostView.hasWindowFocus()).isFalse();
    }

    @Test
    public void testEmbeddedViewCanFindItsHostParent() {
        final AccessibilityNodeInfo target =
                findEmbeddedAccessibilityNodeInfo(
                        sUiAutomation.getRootInActiveWindow(), EMBEDDED_CONTAINER_RESOURCE_NAME);
        final AccessibilityNodeInfo parent = target.getParent();
        assertThat(parent.getViewIdResourceName()).isEqualTo(HOST_PARENT_RESOURCE_NAME);
    }

    @Test
    public void testEmbeddedViewHasCorrectBound() {
        final AccessibilityNodeInfo target =
                findEmbeddedAccessibilityNodeInfo(sUiAutomation.getRootInActiveWindow());
        final AccessibilityNodeInfo parent = target.getParent();

        final Rect hostViewBoundsInScreen = new Rect();
        final Rect embeddedViewBoundsInScreen = new Rect();
        parent.refresh();
        target.refresh();
        parent.getBoundsInScreen(hostViewBoundsInScreen);
        target.getBoundsInScreen(embeddedViewBoundsInScreen);

        assertWithMessage(
                "hostViewBoundsInScreen" + hostViewBoundsInScreen.toShortString()
                        + " doesn't contain embeddedViewBoundsInScreen"
                        + embeddedViewBoundsInScreen.toShortString()).that(
                DisplayUtils.fuzzyBoundsInScreenContains(
                        hostViewBoundsInScreen, embeddedViewBoundsInScreen)).isTrue();
    }

    @Test
    public void testEmbeddedViewHasCorrectBoundAfterHostViewMove() throws TimeoutException {
        final AccessibilityNodeInfo target =
                findEmbeddedAccessibilityNodeInfo(sUiAutomation.getRootInActiveWindow());
        final AccessibilityNodeInfo parent = target.getParent();

        final Rect hostViewBoundsInScreen = new Rect();
        final Rect newEmbeddedViewBoundsInScreen = new Rect();
        final Rect oldEmbeddedViewBoundsInScreen = new Rect();
        target.refresh();
        target.getBoundsInScreen(oldEmbeddedViewBoundsInScreen);

        // Move the host's SurfaceView away from (0,0).
        int moveAmountPx = mActivity.getResources().getDimensionPixelSize(
                R.dimen.embedded_hierarchy_embedded_layout_movement_size);
        mActivity.moveSurfaceViewLayoutPosition(moveAmountPx, moveAmountPx, false);

        parent.refresh();
        target.refresh();
        parent.getBoundsInScreen(hostViewBoundsInScreen);
        target.getBoundsInScreen(newEmbeddedViewBoundsInScreen);

        assertWithMessage(
                "hostViewBoundsInScreen" + hostViewBoundsInScreen.toShortString()
                        + " doesn't contain newEmbeddedViewBoundsInScreen"
                        + newEmbeddedViewBoundsInScreen.toShortString()).that(
                DisplayUtils.fuzzyBoundsInScreenContains(hostViewBoundsInScreen,
                        newEmbeddedViewBoundsInScreen)).isTrue();
        assertWithMessage(
                "newEmbeddedViewBoundsInScreen" + newEmbeddedViewBoundsInScreen.toShortString()
                        + " shouldn't be the same with oldEmbeddedViewBoundsInScreen"
                        + oldEmbeddedViewBoundsInScreen.toShortString()).that(
                newEmbeddedViewBoundsInScreen.equals(oldEmbeddedViewBoundsInScreen)).isFalse();
    }

    @Test
    public void testEmbeddedViewIsInvisibleAfterMovingOutOfScreen() throws TimeoutException {
        final AccessibilityNodeInfo target =
                findEmbeddedAccessibilityNodeInfo(sUiAutomation.getRootInActiveWindow());
        PollingCheck.waitFor(DEFAULT_TIMEOUT_MS, () -> {
            target.refresh();
            return target.isVisibleToUser();
        });
        assertWithMessage("Embedded view should be visible at beginning.").that(
                target.isVisibleToUser()).isTrue();

        // Move Host SurfaceView out of screen
        final Point screenSize = getScreenSize();
        mActivity.moveSurfaceViewLayoutPosition(screenSize.x * 2, screenSize.y * 2, true);

        target.refresh();
        assertWithMessage("Embedded view should be invisible after moving out of screen.").that(
                target.isVisibleToUser()).isFalse();
    }

    @Test
    public void testEmbeddedViews_nodesAndEventsUseHostWindowId() throws TimeoutException {
        final AccessibilityNodeInfo root = sUiAutomation.getRootInActiveWindow();
        final AccessibilityNodeInfo hostWindowNode = findHostAccessibilityNodeInfo(root);
        final int hostWindowId = hostWindowNode.getWindowId();

        final AccessibilityNodeInfo embeddedNode =
                findEmbeddedAccessibilityNodeInfo(root, EMBEDDED_CONTAINER_RESOURCE_NAME);
        assertNodeAndEventsUseWindowId(embeddedNode, hostWindowId);
        final AccessibilityNodeInfo embeddedChild = embeddedNode.getChild(0);
        assertNodeAndEventsUseWindowId(embeddedChild, hostWindowId);
    }

    @Test
    public void testEmbeddedViews_nodesAndEventsUseHostDisplayId() throws TimeoutException {
        final AccessibilityNodeInfo root = sUiAutomation.getRootInActiveWindow();
        final AccessibilityNodeInfo hostWindowNode = findHostAccessibilityNodeInfo(root);
        final int hostDisplayId = hostWindowNode.getWindow().getDisplayId();
        assertThat(hostDisplayId).isNotEqualTo(Display.INVALID_DISPLAY);

        final AccessibilityNodeInfo embeddedNode =
                findEmbeddedAccessibilityNodeInfo(root, EMBEDDED_CONTAINER_RESOURCE_NAME);
        assertNodeAndEventsUseDisplayId(embeddedNode, hostDisplayId);
        final AccessibilityNodeInfo embeddedChild = embeddedNode.getChild(0);
        assertNodeAndEventsUseDisplayId(embeddedChild, hostDisplayId);
    }

    private void assertNodeAndEventsUseWindowId(AccessibilityNodeInfo node, int expectedWindowId)
            throws TimeoutException {
        assertThat(node.getWindowId()).isEqualTo(expectedWindowId);
        assertThat(node.getWindow().getId()).isEqualTo(expectedWindowId);

        final AccessibilityEvent embeddedWindowEvent =
                sUiAutomation.executeAndWaitForEvent(
                        () -> node.performAction(AccessibilityNodeInfo.ACTION_CLICK),
                        event -> event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED,
                        DEFAULT_TIMEOUT_MS);
        assertThat(embeddedWindowEvent.getWindowId()).isEqualTo(expectedWindowId);
    }

    private void assertNodeAndEventsUseDisplayId(AccessibilityNodeInfo node, int expectedDisplayId)
            throws TimeoutException {
        assertThat(node.getWindow().getDisplayId()).isEqualTo(expectedDisplayId);

        final AccessibilityEvent embeddedWindowEvent =
                sUiAutomation.executeAndWaitForEvent(
                        () -> node.performAction(AccessibilityNodeInfo.ACTION_CLICK),
                        event -> event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED,
                        DEFAULT_TIMEOUT_MS);
        assertThat(embeddedWindowEvent.getDisplayId()).isEqualTo(expectedDisplayId);
    }

    private AccessibilityNodeInfo findEmbeddedAccessibilityNodeInfo(AccessibilityNodeInfo root) {
        return findEmbeddedAccessibilityNodeInfo(root, EMBEDDED_EDITTEXT_RESOURCE_NAME);
    }

    private AccessibilityNodeInfo findEmbeddedAccessibilityNodeInfo(
            AccessibilityNodeInfo root, String resourceName) {
        final int childCount = root.getChildCount();
        for (int i = 0; i < childCount; i++) {
            final AccessibilityNodeInfo info = root.getChild(i);
            if (info == null) {
                continue;
            }
            if (resourceName.equals(info.getViewIdResourceName())) {
                return info;
            }
            if (info.getChildCount() != 0) {
                return findEmbeddedAccessibilityNodeInfo(info, resourceName);
            }
        }
        return null;
    }

    private static AccessibilityNodeInfo findHostAccessibilityNodeInfo(
            AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> nodes =
                root.findAccessibilityNodeInfosByViewId(HOST_PARENT_RESOURCE_NAME);
        return nodes.isEmpty() ? null : nodes.get(0);
    }

    private Point getScreenSize() {
        final DisplayManager dm = sInstrumentation.getContext().getSystemService(
                DisplayManager.class);
        final Display display = dm.getDisplay(Display.DEFAULT_DISPLAY);
        final DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        return new Point(metrics.widthPixels, metrics.heightPixels);
    }

    /**
     * This class is an placeholder {@link android.app.Activity} used to perform embedded hierarchy
     * testing of the accessibility feature by interaction with the UI widgets.
     */
    public static class AccessibilityEmbeddedHierarchyActivity extends
            AccessibilityTestActivity implements SurfaceHolder.Callback {
        private SurfaceView mSurfaceView;
        private View mInputFocusableView;
        private SurfaceControlViewHost mViewHost;

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            setContentView(R.layout.accessibility_embedded_hierarchy_test_host_side);
            mSurfaceView = findViewById(R.id.host_surfaceview);
            mSurfaceView.getHolder().addCallback(this);
            mInputFocusableView = findViewById(R.id.host_editText);
        }

        @Override
        public void surfaceCreated(SurfaceHolder holder) {
            mViewHost = new SurfaceControlViewHost(this, this.getDisplay(),
                    mSurfaceView.getHostToken());

            mSurfaceView.setChildSurfacePackage(mViewHost.getSurfacePackage());

            View layout = getLayoutInflater().inflate(
                    R.layout.accessibility_embedded_hierarchy_test_embedded_side, null);
            // Set clickable so tests can perform ACTION_CLICK
            layout.setClickable(true);

            final int viewSizePx = getResources().getDimensionPixelSize(
                    R.dimen.embedded_hierarchy_embedded_layout_size);
            mViewHost.setView(layout, viewSizePx, viewSizePx);
        }

        @Override
        public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            // No-op
        }

        @Override
        public void surfaceDestroyed(SurfaceHolder holder) {
            // No-op
        }

        private void moveSurfaceViewLayoutPosition(int x, int y, boolean offScreen)
                throws TimeoutException {
            final AccessibilityNodeInfo surfaceViewNode = findHostAccessibilityNodeInfo(
                    sUiAutomation.getRootInActiveWindow());
            final Rect expectedBounds = new Rect(), boundsAfter = new Rect();
            surfaceViewNode.getBoundsInScreen(expectedBounds);
            expectedBounds.offset(x, y);
            sUiAutomation.executeAndWaitForEvent(
                    () -> sInstrumentation.runOnMainSync(() -> {
                        mSurfaceView.setTranslationX(x);
                        mSurfaceView.setTranslationY(y);
                    }),
                    (event) -> {
                        surfaceViewNode.refresh();
                        surfaceViewNode.getBoundsInScreen(boundsAfter);
                        final boolean hasExpectedPosition;
                        if (offScreen) {
                            hasExpectedPosition = !surfaceViewNode.isVisibleToUser();
                        } else {
                            hasExpectedPosition = DisplayUtils.fuzzyBoundsInScreenSameOrigin(
                                    expectedBounds, boundsAfter);
                        }
                        if (!hasExpectedPosition) {
                            Log.i(AccessibilityEmbeddedHierarchyTest.class.getSimpleName(),
                                    "mSurfaceView expected bounds: " + expectedBounds
                                            + "\tActual bounds: " + boundsAfter);
                        }
                        return hasExpectedPosition;
                    }, DEFAULT_TIMEOUT_MS);
            sUiDevice.waitForIdle();
        }
    }
}
