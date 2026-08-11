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

package android.widget.cts;

import static android.server.wm.CtsWindowInfoUtils.waitForWindowOnTop;

import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import android.Manifest;
import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.Rect;
import android.os.SystemClock;
import android.server.wm.CtsWindowInfoUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.SeekBar;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.MediumTest;
import androidx.test.rule.ActivityTestRule;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.AdoptShellPermissionsRule;
import com.android.compatibility.common.util.UserHelper;
import com.android.compatibility.common.util.WidgetTestUtils;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * Test {@link SeekBar}.
 */
@MediumTest
@RunWith(AndroidJUnit4.class)
public class SeekBarTest {
    private final Instrumentation mInstrumentation = InstrumentationRegistry.getInstrumentation();
    private final UserHelper mUserHelper = new UserHelper(mInstrumentation.getTargetContext());
    private Activity mActivity;
    private SeekBar mSeekBar;

    // Normally, ACCESS_SURFACE_FLINGER permission is automatically set for waitForWindowOnTop() and
    // there is no need to set it explicitly. However, since we are overriding default permissions
    // to include other required permissions, ACCESS_SURFACE_FLINGER also needs to be explicitly
    // added.
    @Rule(order = 0)
    public AdoptShellPermissionsRule mAdoptShellPermissionsRule = new AdoptShellPermissionsRule(
            androidx.test.platform.app.InstrumentationRegistry
                    .getInstrumentation().getUiAutomation(),
            Manifest.permission.START_ACTIVITIES_FROM_SDK_SANDBOX,
            Manifest.permission.ACCESS_SURFACE_FLINGER);

    @Rule(order = 1)
    public ActivityTestRule<SeekBarCtsActivity> mActivityRule =
            new ActivityTestRule<>(SeekBarCtsActivity.class);

    @Before
    public void setup() throws Throwable {
        mActivity = mActivityRule.getActivity();
        assertTrue("Window did not become visible", waitForWindowOnTop(mActivity.getWindow()));
        mSeekBar = mActivity.findViewById(R.id.seekBar);
        if (mSeekBar.isAttachedToWindow()) {
            updateExclusionRects();
        } else {
            mSeekBar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {
                    mSeekBar.removeOnAttachStateChangeListener(this);
                    updateExclusionRects();
                }

                @Override
                public void onViewDetachedFromWindow(View view) {
                }
            });
        }
    }

    private void updateExclusionRects() {
        // "Mark" the left edge of our seek bar to be excluded from system gestures.
        // This does not need to be RTL-aware since the logic in the change listener
        // always injects the events from left to right.
        WindowInsets rootWindowInsets = mSeekBar.getRootWindowInsets();
        List<Rect> exclusion = new ArrayList<>();
        exclusion.add(new Rect(0, 0,
                rootWindowInsets.getSystemGestureInsets().left,
                mSeekBar.getHeight()));
        mSeekBar.setSystemGestureExclusionRects(exclusion);
    }

    @Test
    public void testConstructor() {
        new SeekBar(mActivity);

        new SeekBar(mActivity, null);

        new SeekBar(mActivity, null, android.R.attr.seekBarStyle);

        new SeekBar(mActivity, null, 0, android.R.style.Widget_DeviceDefault_SeekBar);

        new SeekBar(mActivity, null, 0, android.R.style.Widget_DeviceDefault_Light_SeekBar);

        new SeekBar(mActivity, null, 0, android.R.style.Widget_Material_SeekBar);

        new SeekBar(mActivity, null, 0, android.R.style.Widget_Material_Light_SeekBar);
    }

    @Test
    public void testSetOnSeekBarChangeListener() throws InterruptedException {
        SeekBar.OnSeekBarChangeListener mockChangeListener =
                mock(SeekBar.OnSeekBarChangeListener.class);

        mSeekBar.setOnSeekBarChangeListener(mockChangeListener);
        long downTime = SystemClock.uptimeMillis();
        long eventTime = SystemClock.uptimeMillis();
        int seekBarXY[] = new int[2];
        mSeekBar.getLocationOnScreen(seekBarXY);
        int startX = seekBarXY[0] + mSeekBar.getPaddingLeft();
        int middleY = seekBarXY[1] + (mSeekBar.getHeight() >> 1);
        MotionEvent event =
                MotionEvent.obtain(
                        downTime, eventTime, MotionEvent.ACTION_DOWN, startX, middleY, 0);
        mUserHelper.injectDisplayIdIfNeeded(event);
        try {
            mInstrumentation.sendPointerSync(event);
        } catch (IllegalArgumentException exception) {
            CtsWindowInfoUtils.dumpWindowsOnScreen("SeekBarTest", "Injection failed");
            throw exception;
        }
        WidgetTestUtils.runOnMainAndDrawSync(mActivityRule, mSeekBar, null);
        verify(mockChangeListener, times(1)).onStartTrackingTouch(mSeekBar);
        // while starting to track, the progress is changed also
        verify(mockChangeListener, atLeastOnce()).onProgressChanged(eq(mSeekBar), anyInt(),
                eq(true));

        reset(mockChangeListener);
        downTime = SystemClock.uptimeMillis();
        eventTime = SystemClock.uptimeMillis();
        event =
                MotionEvent.obtain(
                        downTime,
                        eventTime,
                        MotionEvent.ACTION_MOVE,
                        seekBarXY[0] + (mSeekBar.getWidth() >> 1),
                        middleY,
                        0);
        mUserHelper.injectDisplayIdIfNeeded(event);
        mInstrumentation.sendPointerSync(event);
        WidgetTestUtils.runOnMainAndDrawSync(mActivityRule, mSeekBar, null);
        verify(mockChangeListener, atLeastOnce()).onProgressChanged(eq(mSeekBar), anyInt(),
                eq(true));

        reset(mockChangeListener);
        downTime = SystemClock.uptimeMillis();
        eventTime = SystemClock.uptimeMillis();
        event =
                MotionEvent.obtain(
                        downTime,
                        eventTime,
                        MotionEvent.ACTION_UP,
                        seekBarXY[0] + (mSeekBar.getWidth() >> 1),
                        middleY,
                        0);
        mUserHelper.injectDisplayIdIfNeeded(event);
        mInstrumentation.sendPointerSync(event);
        WidgetTestUtils.runOnMainAndDrawSync(mActivityRule, mSeekBar, null);
        verify(mockChangeListener, times(1)).onStopTrackingTouch(mSeekBar);
    }
}
