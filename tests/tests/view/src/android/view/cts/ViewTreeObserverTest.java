/*
 * Copyright (C) 2008 The Android Open Source Project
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

package android.view.cts;

import static android.view.flags.Flags.FLAG_ENABLE_DISPATCH_ON_SCROLL_CHANGED;

import static com.android.compatibility.common.util.CtsMockitoUtils.within;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import android.Manifest;
import android.app.Activity;
import android.app.Instrumentation;
import android.os.SystemClock;
import android.platform.test.annotations.AppModeSdkSandbox;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.BarTestUtils;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.test.InstrumentationRegistry;
import androidx.test.annotation.UiThreadTest;
import androidx.test.filters.LargeTest;
import androidx.test.filters.MediumTest;
import androidx.test.rule.ActivityTestRule;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.AdoptShellPermissionsRule;
import com.android.compatibility.common.util.CtsTouchUtils;
import com.android.compatibility.common.util.WidgetTestUtils;
import com.android.compatibility.common.util.WindowUtil;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@MediumTest
@RunWith(AndroidJUnit4.class)
@AppModeSdkSandbox(reason = "Allow test in the SDK sandbox (does not prevent other modes).")
public class ViewTreeObserverTest {
    private static int TIMEOUT_MS = 2000;

    private Instrumentation mInstrumentation;
    private CtsTouchUtils mCtsTouchUtils;

    private Activity mActivity;
    private ViewTreeObserver mViewTreeObserver;

    private LinearLayout mLinearLayout;
    private Button mButton;

    @Rule(order = 0)
    public AdoptShellPermissionsRule mAdoptShellPermissionsRule = new AdoptShellPermissionsRule(
            androidx.test.platform.app.InstrumentationRegistry
                    .getInstrumentation().getUiAutomation(),
            Manifest.permission.START_ACTIVITIES_FROM_SDK_SANDBOX);

    @Rule(order = 1)
    public ActivityTestRule<MockActivity> mActivityRule =
            new ActivityTestRule<>(MockActivity.class);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setup() throws Throwable {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mCtsTouchUtils = new CtsTouchUtils(mInstrumentation.getTargetContext());
        mActivity = mActivityRule.getActivity();
        WindowUtil.waitForFocus(mActivity);
        layout(R.layout.viewtreeobserver_layout);

        mLinearLayout = (LinearLayout) mActivity.findViewById(R.id.linearlayout);
        mButton = (Button) mActivity.findViewById(R.id.button1);
    }

    private void layout(final int layoutId) throws Throwable {
        mActivityRule.runOnUiThread(() -> mActivity.setContentView(layoutId));
        mInstrumentation.waitForIdleSync();
    }

    @Test
    public void testAddOnGlobalFocusChangeListener() throws Throwable {
        final View view1 = mActivity.findViewById(R.id.view1);
        final View view2 = mActivity.findViewById(R.id.view2);

        mActivityRule.runOnUiThread(view1::requestFocus);

        mViewTreeObserver = mLinearLayout.getViewTreeObserver();
        final ViewTreeObserver.OnGlobalFocusChangeListener listener =
                mock(ViewTreeObserver.OnGlobalFocusChangeListener.class);
        mViewTreeObserver.addOnGlobalFocusChangeListener(listener);

        mActivityRule.runOnUiThread(view2::requestFocus);
        mInstrumentation.waitForIdleSync();
        verify(listener, within(TIMEOUT_MS)).onGlobalFocusChanged(view1, view2);
    }

    // To make the test stable on ravenwood, where frames are very fast, we need @UiThreadTest.
    // https://paste.googleplex.com/5928299657297920
    @Test
    @UiThreadTest
    public void testAddOnGlobalLayoutListener() throws Throwable {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.OnGlobalLayoutListener listener =
                mock(ViewTreeObserver.OnGlobalLayoutListener.class);
        mViewTreeObserver.addOnGlobalLayoutListener(listener);
        try {
            mViewTreeObserver.dispatchOnGlobalLayout();
            verify(listener, times(1)).onGlobalLayout();
        } finally {
            mViewTreeObserver.removeOnGlobalLayoutListener(listener);
        }
    }

    @Test
    @UiThreadTest
    public void testAddOnPreDrawListener() throws Throwable {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.OnPreDrawListener listener =
                mock(ViewTreeObserver.OnPreDrawListener.class);
        mViewTreeObserver.addOnPreDrawListener(listener);
        try {
            mViewTreeObserver.dispatchOnPreDraw();
            verify(listener, times(1)).onPreDraw();
        } finally {
            mViewTreeObserver.removeOnPreDrawListener(listener);
        }
    }

    @Test
    @UiThreadTest
    public void testAddOnDrawListener() throws Throwable {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.OnDrawListener listener =
                mock(ViewTreeObserver.OnDrawListener.class);
        mViewTreeObserver.addOnDrawListener(listener);
        try {
            mViewTreeObserver.dispatchOnDraw();
            verify(listener, times(1)).onDraw();
        } finally {
            mViewTreeObserver.removeOnDrawListener(listener);
        }
    }

    @RequiresFlagsEnabled(FLAG_ENABLE_DISPATCH_ON_SCROLL_CHANGED)
    @Test
    @UiThreadTest
    public void testAddOnScrollChangedListener() {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.OnScrollChangedListener listener =
                mock(ViewTreeObserver.OnScrollChangedListener.class);
        mViewTreeObserver.addOnScrollChangedListener(listener);
        mViewTreeObserver.dispatchOnScrollChanged();
        verify(listener, times(1)).onScrollChanged();
    }

    @Test
    public void testFrameCommitListener() throws Throwable {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final Runnable activeListener = mock(Runnable.class);
        final Runnable removedListener = mock(Runnable.class);
        WidgetTestUtils.runOnMainAndDrawSync(mActivityRule, mLinearLayout, () -> {
            mViewTreeObserver.registerFrameCommitCallback(activeListener);
            mViewTreeObserver.registerFrameCommitCallback(removedListener);
            mViewTreeObserver.unregisterFrameCommitCallback(removedListener);
        });
        verify(activeListener, within(TIMEOUT_MS)).run();
        verifyNoMoreInteractions(removedListener);
    }

    @Test(expected=IllegalStateException.class)
    public void testRemoveOnDrawListenerInDispatch() {
        final View view = new View(mActivity);
        mViewTreeObserver = view.getViewTreeObserver();

        final ViewTreeObserver.OnDrawListener listener =
                new ViewTreeObserver.OnDrawListener() {
                    @Override
                    public void onDraw() {
                        mViewTreeObserver.removeOnDrawListener(this);
                    }
                };
        mViewTreeObserver.addOnDrawListener(listener);
        mViewTreeObserver.dispatchOnDraw();
    }

    @Test
    public void testAddOnTouchModeChangeListener() throws Throwable {
        // let the button be touch mode.
        mCtsTouchUtils.emulateTapOnViewCenter(mInstrumentation, mActivityRule, mButton);

        mViewTreeObserver = mButton.getViewTreeObserver();

        final ViewTreeObserver.OnTouchModeChangeListener listener =
                mock(ViewTreeObserver.OnTouchModeChangeListener.class);
        mViewTreeObserver.addOnTouchModeChangeListener(listener);

        mActivityRule.runOnUiThread(mButton::requestFocusFromTouch);
        mInstrumentation.waitForIdleSync();

        verify(listener, within(TIMEOUT_MS)).onTouchModeChanged(anyBoolean());
    }

    @Test
    public void testIsAlive() {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();
        assertTrue(mViewTreeObserver.isAlive());
    }

    @LargeTest
    @Test
    public void testRemoveGlobalOnLayoutListener() {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.OnGlobalLayoutListener listener =
                mock(ViewTreeObserver.OnGlobalLayoutListener.class);
        mViewTreeObserver.addOnGlobalLayoutListener(listener);
        mViewTreeObserver.dispatchOnGlobalLayout();
        verify(listener, times(1)).onGlobalLayout();

        reset(listener);
        mViewTreeObserver.removeGlobalOnLayoutListener(listener);
        mViewTreeObserver.dispatchOnGlobalLayout();
        // Since we've unregistered our listener, we expect it to not be called
        verifyNoMoreInteractions(listener);
    }

    @LargeTest
    @Test
    public void testRemoveOnGlobalLayoutListener() {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.OnGlobalLayoutListener listener =
                mock(ViewTreeObserver.OnGlobalLayoutListener.class);
        mViewTreeObserver.addOnGlobalLayoutListener(listener);
        mViewTreeObserver.dispatchOnGlobalLayout();
        verify(listener, times(1)).onGlobalLayout();

        reset(listener);
        mViewTreeObserver.removeOnGlobalLayoutListener(listener);
        mViewTreeObserver.dispatchOnGlobalLayout();
        // Since we've unregistered our listener, we expect it to not be called
        verifyNoMoreInteractions(listener);
    }

    @LargeTest
    @Test
    public void testRemoveOnGlobalFocusChangeListener() throws Throwable {
        final View view1 = mActivity.findViewById(R.id.view1);
        final View view2 = mActivity.findViewById(R.id.view2);

        mActivityRule.runOnUiThread(view1::requestFocus);

        mViewTreeObserver = mLinearLayout.getViewTreeObserver();
        final ViewTreeObserver.OnGlobalFocusChangeListener listener =
                mock(ViewTreeObserver.OnGlobalFocusChangeListener.class);
        mViewTreeObserver.addOnGlobalFocusChangeListener(listener);
        mActivityRule.runOnUiThread(view2::requestFocus);
        mInstrumentation.waitForIdleSync();
        verify(listener, within(TIMEOUT_MS)).onGlobalFocusChanged(view1, view2);

        reset(listener);
        mViewTreeObserver.removeOnGlobalFocusChangeListener(listener);
        mActivityRule.runOnUiThread(view1::requestFocus);
        mInstrumentation.waitForIdleSync();
        // Since we've unregistered our listener, we expect it to not be called
        verifyNoMoreInteractions(listener);
    }

    @LargeTest
    @Test
    public void testRemoveOnPreDrawListener() throws Throwable {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.OnPreDrawListener listener =
                mock(ViewTreeObserver.OnPreDrawListener.class);
        mActivityRule.runOnUiThread(() -> {
            reset(listener); // in case draw happened before now.
            mViewTreeObserver.addOnPreDrawListener(listener);
            mViewTreeObserver.dispatchOnPreDraw();
            verify(listener, times(1)).onPreDraw();

            reset(listener);
            mViewTreeObserver.removeOnPreDrawListener(listener);
            mViewTreeObserver.dispatchOnPreDraw();
        });
        mInstrumentation.waitForIdleSync();
        // Since we've unregistered our listener, we expect it to not be called
        verifyNoMoreInteractions(listener);
    }

    @LargeTest
    @Test
    public void testRemoveOnTouchModeChangeListener() throws Throwable {
        // let the button be touch mode.
        mCtsTouchUtils.emulateTapOnViewCenter(mInstrumentation, mActivityRule, mButton);

        mViewTreeObserver = mButton.getViewTreeObserver();

        final ViewTreeObserver.OnTouchModeChangeListener listener =
                mock(ViewTreeObserver.OnTouchModeChangeListener.class);
        mViewTreeObserver.addOnTouchModeChangeListener(listener);
        mActivityRule.runOnUiThread(mButton::requestFocusFromTouch);
        mInstrumentation.waitForIdleSync();

        verify(listener, within(TIMEOUT_MS)).onTouchModeChanged(anyBoolean());

        reset(listener);
        mViewTreeObserver.removeOnTouchModeChangeListener(listener);
        mActivityRule.runOnUiThread(mButton::requestFocusFromTouch);
        mInstrumentation.waitForIdleSync();
        // Since we've unregistered our listener we expect it to not be called
        verifyNoMoreInteractions(listener);
    }

    @RequiresFlagsEnabled(FLAG_ENABLE_DISPATCH_ON_SCROLL_CHANGED)
    @LargeTest
    @Test
    public void testRemoveOnScrollChangedListener() {
        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.OnScrollChangedListener listener =
                mock(ViewTreeObserver.OnScrollChangedListener.class);
        mViewTreeObserver.addOnScrollChangedListener(listener);
        mViewTreeObserver.dispatchOnScrollChanged();
        verify(listener, times(1)).onScrollChanged();

        reset(listener);
        mViewTreeObserver.removeOnScrollChangedListener(listener);
        mViewTreeObserver.dispatchOnScrollChanged();
        // Since we've unregistered our listener, we expect it to not be called
        verifyNoMoreInteractions(listener);
    }

    @LargeTest
    @Test
    public void testAccessOnScrollChangedListener() throws Throwable {
        layout(R.layout.scrollview_layout);
        final ScrollView scrollView = (ScrollView) mActivity.findViewById(R.id.scroll_view);

        mViewTreeObserver = scrollView.getViewTreeObserver();

        final ViewTreeObserver.OnScrollChangedListener listener =
                mock(ViewTreeObserver.OnScrollChangedListener.class);
        mViewTreeObserver.addOnScrollChangedListener(listener);

        mActivityRule.runOnUiThread(() -> scrollView.fullScroll(View.FOCUS_DOWN));
        mInstrumentation.waitForIdleSync();
        verify(listener, within(TIMEOUT_MS)).onScrollChanged();

        reset(listener);

        mViewTreeObserver.removeOnScrollChangedListener(listener);
        mActivityRule.runOnUiThread(() -> scrollView.fullScroll(View.FOCUS_UP));

        SystemClock.sleep(TIMEOUT_MS);
        verifyNoMoreInteractions(listener);
    }

    @Test
    @RequiresFlagsEnabled(com.android.window.flags.Flags.FLAG_INSETS_ANIMATION_LIFECYCLE_LISTENER)
    public void testAddWindowInsetsAnimationListener() throws Throwable {
        BarTestUtils.assumeHasBars();

        assumeFalse(mInstrumentation.getTargetContext().getResources().getBoolean(
                android.R.bool.config_remoteInsetsControllerControlsSystemBars));

        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.WindowInsetsAnimationListener listener = mock(
                ViewTreeObserver.WindowInsetsAnimationListener.class);

        mInstrumentation.runOnMainSync(() -> {
            mViewTreeObserver.addWindowInsetsAnimationListener(listener);
        });

        try {
            mInstrumentation.runOnMainSync(() -> {
                mLinearLayout.getWindowInsetsController().hide(WindowInsets.Type.systemBars());
            });
            verify(listener, within(TIMEOUT_MS)).onPrepare(any());
            verify(listener, within(TIMEOUT_MS)).onEnd(any());
        } finally {
            mInstrumentation.runOnMainSync(() -> {
                mViewTreeObserver.removeWindowInsetsAnimationListener(listener);
                mLinearLayout.getWindowInsetsController().show(WindowInsets.Type.systemBars());
            });
        }
    }

    @LargeTest
    @Test
    @RequiresFlagsEnabled(com.android.window.flags.Flags.FLAG_INSETS_ANIMATION_LIFECYCLE_LISTENER)
    public void testRemoveWindowInsetsAnimationListener() throws Throwable {
        BarTestUtils.assumeHasBars();

        assumeFalse(mInstrumentation.getTargetContext().getResources().getBoolean(
                android.R.bool.config_remoteInsetsControllerControlsSystemBars));

        mViewTreeObserver = mLinearLayout.getViewTreeObserver();

        final ViewTreeObserver.WindowInsetsAnimationListener listener = mock(
                ViewTreeObserver.WindowInsetsAnimationListener.class);
        mInstrumentation.runOnMainSync(() -> {
            mViewTreeObserver.addWindowInsetsAnimationListener(listener);
        });

        try {
            mInstrumentation.runOnMainSync(() -> {
                mLinearLayout.getWindowInsetsController().hide(WindowInsets.Type.systemBars());
            });
            verify(listener, within(TIMEOUT_MS)).onPrepare(any());

            mInstrumentation.runOnMainSync(() -> {
                mViewTreeObserver.removeWindowInsetsAnimationListener(listener);
                mLinearLayout.getWindowInsetsController().show(WindowInsets.Type.systemBars());
            });
            mInstrumentation.waitForIdleSync();
            reset(listener);

            mInstrumentation.runOnMainSync(() -> {
                mLinearLayout.getWindowInsetsController().hide(WindowInsets.Type.systemBars());
            });

            // Verify that onPrepare is not called again after removing the listener.
            verify(listener, after(TIMEOUT_MS).never()).onPrepare(any());
        } finally {
            mInstrumentation.runOnMainSync(() -> {
                mViewTreeObserver.removeWindowInsetsAnimationListener(listener);
                mLinearLayout.getWindowInsetsController().show(WindowInsets.Type.systemBars());
            });
        }
    }
}
