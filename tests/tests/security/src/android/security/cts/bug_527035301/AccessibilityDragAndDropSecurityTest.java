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

package android.security.cts.bug_527035301;

import static com.google.common.truth.Truth.assertThat;

import android.app.Instrumentation;
import android.content.ClipData;
import android.graphics.Point;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.AsbSecurityTest;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;

import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@AppModeFull
@RunWith(AndroidJUnit4.class)
public class AccessibilityDragAndDropSecurityTest extends StsExtraBusinessLogicTestCase {

    private Instrumentation mInstrumentation;

    @Rule
    public ActivityScenarioRule<PocActivity> mActivityRule =
            new ActivityScenarioRule<>(PocActivity.class);

    @Before
    public void setUp() {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        // Obtaining UiAutomation enables accessibility via a testing service
        mInstrumentation.getUiAutomation();
    }

    private View.DragShadowBuilder createFakeShadowBuilder(View view) {
        return new View.DragShadowBuilder(view) {
            @Override
            public void onProvideShadowMetrics(Point outShadowSize, Point outShadowTouchPoint) {
                outShadowSize.set(10, 10);
                outShadowTouchPoint.set(5, 5);
            }
        };
    }

    private void startLegitimateA11yDrag(View sourceView) {
        sourceView.post(
                () -> {
                    sourceView.setId(android.R.id.text1);
                    sourceView.setAccessibilityDelegate(
                            new View.AccessibilityDelegate() {
                                @Override
                                public void onInitializeAccessibilityNodeInfo(
                                        View host,
                                        android.view.accessibility.AccessibilityNodeInfo info) {
                                    super.onInitializeAccessibilityNodeInfo(host, info);
                                    info.addAction(AccessibilityAction.ACTION_DRAG_START);
                                }

                                @Override
                                public boolean performAccessibilityAction(
                                        View host, int action, android.os.Bundle args) {
                                    if (action == AccessibilityAction.ACTION_DRAG_START.getId()) {
                                        ClipData data = ClipData.newPlainText("test", "test");
                                        View.DragShadowBuilder fakeShadowBuilder =
                                                createFakeShadowBuilder(host);
                                        return host.startDragAndDrop(
                                                data,
                                                fakeShadowBuilder,
                                                null,
                                                View.DRAG_FLAG_ACCESSIBILITY_ACTION);
                                    }
                                    return super.performAccessibilityAction(host, action, args);
                                }
                            });
                });
        mInstrumentation.waitForIdleSync();

        android.view.accessibility.AccessibilityNodeInfo sourceNode =
                mInstrumentation
                        .getUiAutomation()
                        .getRootInActiveWindow()
                        .findAccessibilityNodeInfosByViewId("android:id/text1")
                        .get(0);

        boolean dragStarted =
                sourceNode.performAction(AccessibilityAction.ACTION_DRAG_START.getId());
        assertThat(dragStarted).isTrue();
        mInstrumentation.waitForIdleSync();
    }

    @After
    public void tearDown() {
        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            View view = activity.findViewById(android.R.id.text1);
                            if (view != null) {
                                view.cancelDragAndDrop();
                            }
                        });
        if (mInstrumentation != null) {
            mInstrumentation.waitForIdleSync();
        }
    }

    @Test
    @AsbSecurityTest(cveBugId = {514737735, 527035301})
    public void testStartAccessibilityDrag_unauthorized_isBlocked() {
        final boolean[] dragStarted = new boolean[1];

        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            View view = new View(activity);
                            activity.setContentView(view);

                            ClipData data = ClipData.newPlainText("test", "test");
                            View.DragShadowBuilder fakeShadowBuilder =
                                    createFakeShadowBuilder(view);

                            // Attempt to start an accessibility drag without legitimate
                            // authorization from the AccessibilityManagerService.
                            dragStarted[0] =
                                    view.startDragAndDrop(
                                            data,
                                            fakeShadowBuilder,
                                            null,
                                            View.DRAG_FLAG_ACCESSIBILITY_ACTION);
                        });

        mInstrumentation.waitForIdleSync();

        // The drag should have been rejected by WindowManagerService due to the missing
        // accessibility window token.
        assertThat(dragStarted[0]).isFalse();
    }

    @Test
    @AsbSecurityTest(cveBugId = {514737735, 527035301})
    public void testDrop_unauthorized_isBlocked() {
        final View[] sourceView = new View[1];

        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            sourceView[0] = new View(activity);
                            activity.setContentView(sourceView[0]);
                            // Must support drag to accept drops
                            sourceView[0].setOnDragListener((v, event) -> true);
                        });

        mInstrumentation.waitForIdleSync();

        // 1. LEGITIMATE A11Y START:
        // The test acts as the true AccessibilityService, starting the drag legally via IPC.
        startLegitimateA11yDrag(sourceView[0]);

        final boolean[] dropExecuted = new boolean[1];

        // 2. MALICIOUS A11Y DROP:
        // The local unprivileged app attempts to force an A11y drop directly on the View,
        // bypassing IPC, just like the attacker exploit. This will be blocked.
        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            dropExecuted[0] =
                                    sourceView[0].performAccessibilityAction(
                                            AccessibilityAction.ACTION_DRAG_DROP.getId(), null);
                        });

        mInstrumentation.waitForIdleSync();

        // The drop should be blocked by WindowManagerService due to the missing
        // accessibility window token.
        assertThat(dropExecuted[0]).isFalse();
    }

    @Test
    @AsbSecurityTest(cveBugId = {514737735, 527035301})
    public void testDrop_unauthorizedCrossWindow_isBlocked() {
        final View[] sourceView = new View[1];
        final View[] targetView = new View[1];
        final android.widget.PopupWindow[] popupWindow = new android.widget.PopupWindow[1];

        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            // 1. Setup Source Window (Main Activity)
                            sourceView[0] = new View(activity);
                            activity.setContentView(sourceView[0]);

                            // 2. Setup Target Window (distinct token via PopupWindow)
                            targetView[0] = new View(activity);
                            targetView[0].setOnDragListener((v, event) -> true);

                            popupWindow[0] =
                                    new android.widget.PopupWindow(targetView[0], 200, 200);
                            popupWindow[0].showAtLocation(
                                    sourceView[0], android.view.Gravity.CENTER, 0, 0);
                        });

        mInstrumentation.waitForIdleSync();

        // 3. Kick off the drag from the source window legitimately via A11y
        startLegitimateA11yDrag(sourceView[0]);

        final boolean[] dropExecuted = new boolean[1];

        // 4. Attempt to forcibly invoke the drop on the TARGET window locally.
        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            dropExecuted[0] =
                                    targetView[0].performAccessibilityAction(
                                            AccessibilityAction.ACTION_DRAG_DROP.getId(), null);

                            popupWindow[0].dismiss();
                        });

        mInstrumentation.waitForIdleSync();

        // Ensure WMS effectively blocked the drop in the secondary window
        assertThat(dropExecuted[0]).isFalse();
    }
}
