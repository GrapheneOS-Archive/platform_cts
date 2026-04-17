/*
 * Copyright (C) 2023 The Android Open Source Project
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
package android.media.projection.cts;

import static android.server.wm.BuildUtils.HW_TIMEOUT_MULTIPLIER;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;
import static com.android.media.projection.flags.Flags.FLAG_RECORDING_OVERLAY_STOP_AT_LAYER;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.VirtualDisplay;
import android.media.cts.MediaProjectionRule;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.server.wm.CtsWindowInfoUtils;
import android.view.View;
import android.view.WindowManager;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.FrameworkSpecificTest;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Test {@link MediaProjection} lifecycle & callbacks.
 *
 * Note that there are other tests verifying that screen capturing actually works correctly in
 * CtsWindowManagerDeviceTestCases.
 *
 * Run with:
 * atest CtsMediaProjectionTestCases:MediaProjectionTest
 */
@FrameworkSpecificTest
public class MediaProjectionTest {
    private static final String TAG = "MediaProjectionTest";
    private static final int RECORDING_WIDTH = 500;
    private static final int RECORDING_HEIGHT = 700;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule public MediaProjectionRule mMediaProjectionRule = new MediaProjectionRule();

    private MediaProjection.Callback mCallback = null;
    private Context mContext;
    private int mTimeoutMs;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        runWithShellPermissionIdentity(() -> {
            mContext.getPackageManager().revokeRuntimePermission(
                    mContext.getPackageName(),
                    android.Manifest.permission.SYSTEM_ALERT_WINDOW,
                    new UserHandle(mContext.getUserId()));
        });
        mTimeoutMs = 1000 * HW_TIMEOUT_MULTIPLIER;
    }

    /**
     * This test starts and stops a MediaProjection screen capture session using
     * MediaProjectionActivity.
     *
     * Currently, we check that we are able to draw overlay windows during the session but not
     * before
     * or after. (We request SYSTEM_ALERT_WINDOW permission, but it is not granted, so by default
     * we
     * cannot).
     */
    @Test
    public void testOverlayAllowedDuringScreenCapture() throws Exception {
        assertFalse(Settings.canDrawOverlays(mContext));

        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();
        assertTrue(Settings.canDrawOverlays(mContext));

        CountDownLatch latch = new CountDownLatch(1);
        mMediaProjectionRule.registerCallback(
                new MediaProjection.Callback() {
                    @Override
                    public void onStop() {
                        latch.countDown();
                    }
                });
        mediaProjection.stop();

        assertTrue("Could not stop the MediaProjection in " + mTimeoutMs + "ms",
                latch.await(mTimeoutMs, TimeUnit.MILLISECONDS));

        assertFalse(Settings.canDrawOverlays(mContext));
    }

    @ApiTest(apis = "android.media.projection.MediaProjection#createVirtualDisplay")
    @Test
    public void testCreateVirtualDisplay() throws Exception {
        mMediaProjectionRule.startMediaProjection();
        VirtualDisplay virtualDisplay =
                mMediaProjectionRule.createVirtualDisplay(RECORDING_WIDTH, RECORDING_HEIGHT);

        assertThat(virtualDisplay).isNotNull();
        Point virtualDisplayDimensions = new Point();
        virtualDisplay.getDisplay().getSize(virtualDisplayDimensions);
        assertThat(virtualDisplayDimensions).isEqualTo(
                new Point(RECORDING_WIDTH, RECORDING_HEIGHT));
    }

    @ApiTest(apis = "android.media.projection.MediaProjection#unregisterCallback")
    @Test
    public void testUnregisterCallback() throws Exception {
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();

        CountDownLatch latch = new CountDownLatch(1);
        mCallback = new MediaProjection.Callback() {
            @Override
            public void onStop() {
                latch.countDown();
            }
        };
        mediaProjection.registerCallback(mCallback, new Handler(Looper.getMainLooper()));
        mediaProjection.unregisterCallback(mCallback);

        mMediaProjectionRule.createVirtualDisplay();
        mediaProjection.stop();
        assertFalse("Callback is not invoked after " + mTimeoutMs + " ms if unregistere",
                latch.await(mTimeoutMs, TimeUnit.MILLISECONDS));
    }

    @ApiTest(apis = {
            "android.media.projection.MediaProjection#registerCallback",
            "android.media.projection.MediaProjection#stop",
            "android.media.projection.MediaProjection.Callback#onStop"
    })
    @Test
    public void testCallbackOnStop() throws Exception {
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();

        CountDownLatch latch = new CountDownLatch(1);
        mMediaProjectionRule.registerCallback(
                new MediaProjection.Callback() {
                    @Override
                    public void onStop() {
                        latch.countDown();
                    }
                });
        mMediaProjectionRule.createVirtualDisplay();
        mediaProjection.stop();

        assertTrue("Could not stop the MediaProjection in " + mTimeoutMs + "ms",
                latch.await(mTimeoutMs, TimeUnit.MILLISECONDS));
    }

    @ApiTest(apis = "android.media.projection.MediaProjection.Callback#onCapturedContentResize")
    @Test
    public void testCallbackOnCapturedContentResize() throws Exception {
        mMediaProjectionRule.startMediaProjection();

        CountDownLatch latch = new CountDownLatch(1);
        Point mContentSize = new Point();

        mMediaProjectionRule.registerCallback(
                new MediaProjection.Callback() {
                    @Override
                    public void onCapturedContentResize(int width, int height) {
                        mContentSize.x = width;
                        mContentSize.y = height;
                        latch.countDown();
                    }
                });
        mMediaProjectionRule.createVirtualDisplay();
        assertTrue(
                "Did not get callback after starting recording on the MediaProjection in "
                        + mTimeoutMs
                        + "ms",
                latch.await(mTimeoutMs, TimeUnit.MILLISECONDS));
        Rect maxWindowMetrics =
                mMediaProjectionRule
                        .getActivity()
                        .getSystemService(WindowManager.class)
                        .getMaximumWindowMetrics()
                        .getBounds();
        assertThat(mContentSize).isEqualTo(
                new Point(maxWindowMetrics.width(), maxWindowMetrics.height()));
    }

    @ApiTest(apis = "android.media.projection.MediaProjection#setRecordingOverlayStopAtLayer")
    @RequiresFlagsEnabled(FLAG_RECORDING_OVERLAY_STOP_AT_LAYER)
    @Test
    public void testSetRecordingOverlayStopAtLayer_overlayNotCaptured() throws Exception {
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();

        Context context = mMediaProjectionRule.getActivity();
        View overlayView = new View(context);
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                WindowManager wm = context.getSystemService(WindowManager.class);
                WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT);
                params.width = 100;
                params.height = 100;
                wm.addView(overlayView, params);
            });

            assertThat(CtsWindowInfoUtils.waitForWindowVisible(overlayView)).isTrue();

            // Verify overlay is not captured when set as the stop layer
            runWithShellPermissionIdentity(() -> {
                mediaProjection.setRecordingOverlayStopAtLayer(overlayView);
            }, android.Manifest.permission.REMOTE_DISPLAY_PROVIDER);

            VirtualDisplay virtualDisplay =
                    mMediaProjectionRule.createVirtualDisplay(RECORDING_WIDTH, RECORDING_HEIGHT);
            int virtualDisplayId = virtualDisplay.getDisplay().getDisplayId();

            assertWithMessage("Overlay should not be captured when set as the stop layer")
                    .that(CtsWindowInfoUtils.waitForWindowInfo(
                            windowInfo -> true, Duration.ofSeconds(5),
                            overlayView::getWindowToken, virtualDisplayId)).isFalse();
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                WindowManager wm = context.getSystemService(WindowManager.class);
                wm.removeView(overlayView);
            });
        }
    }

    @ApiTest(apis = "android.media.projection.MediaProjection#setRecordingOverlayStopAtLayer")
    @RequiresFlagsEnabled(FLAG_RECORDING_OVERLAY_STOP_AT_LAYER)
    @Test
    public void testSetRecordingOverlayStopAtLayer_multipleOverlays_onlyTopOverlayNotCaptured()
            throws Exception {
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();

        Context context = mMediaProjectionRule.getActivity();
        View overlayView1 = new View(context);
        View overlayView2 = new View(context);
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                WindowManager wm = context.getSystemService(WindowManager.class);
                WindowManager.LayoutParams params1 = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT);
                params1.width = 100;
                params1.height = 100;
                wm.addView(overlayView1, params1);

                WindowManager.LayoutParams params2 = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT);
                params2.width = 100;
                params2.height = 100;
                wm.addView(overlayView2, params2);
            });

            assertThat(CtsWindowInfoUtils.waitForWindowVisible(overlayView1)).isTrue();
            assertThat(CtsWindowInfoUtils.waitForWindowVisible(overlayView2)).isTrue();

            // Verify only the first overlay is captured when the second overlay
            // is set as the stop layer
            runWithShellPermissionIdentity(() -> {
                mediaProjection.setRecordingOverlayStopAtLayer(overlayView2);
            }, android.Manifest.permission.REMOTE_DISPLAY_PROVIDER);

            VirtualDisplay virtualDisplay =
                    mMediaProjectionRule.createVirtualDisplay(RECORDING_WIDTH, RECORDING_HEIGHT);
            int virtualDisplayId = virtualDisplay.getDisplay().getDisplayId();

            assertWithMessage("First overlay should be captured when second is set as stop layer")
                    .that(CtsWindowInfoUtils.waitForWindowInfo(
                            windowInfo -> true, Duration.ofSeconds(5),
                            overlayView1::getWindowToken, virtualDisplayId)).isTrue();
            assertWithMessage("Second overlay should not be captured when it is set as stop layer")
                    .that(CtsWindowInfoUtils.waitForWindowInfo(
                            windowInfo -> true, Duration.ofSeconds(5),
                            overlayView2::getWindowToken, virtualDisplayId)).isFalse();
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                WindowManager wm = context.getSystemService(WindowManager.class);
                if (overlayView1.isAttachedToWindow()) {
                    wm.removeView(overlayView1);
                }
                if (overlayView2.isAttachedToWindow()) {
                    wm.removeView(overlayView2);
                }
            });
        }
    }

    @ApiTest(apis = "android.media.projection.MediaProjection#setRecordingOverlayStopAtLayer")
    @RequiresFlagsEnabled(FLAG_RECORDING_OVERLAY_STOP_AT_LAYER)
    @Test
    public void testSetRecordingOverlayStopAtLayer_multipleOverlays_neitherCaptured()
            throws Exception {
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();

        Context context = mMediaProjectionRule.getActivity();
        View overlayView1 = new View(context);
        View overlayView2 = new View(context);
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                WindowManager wm = context.getSystemService(WindowManager.class);
                WindowManager.LayoutParams params1 = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT);
                params1.width = 100;
                params1.height = 100;
                wm.addView(overlayView1, params1);

                WindowManager.LayoutParams params2 = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT);
                params2.width = 100;
                params2.height = 100;
                wm.addView(overlayView2, params2);
            });

            assertThat(CtsWindowInfoUtils.waitForWindowVisible(overlayView1)).isTrue();
            assertThat(CtsWindowInfoUtils.waitForWindowVisible(overlayView2)).isTrue();

            // Verify neither overlay is captured when the first overlay is set as the stop layer
            runWithShellPermissionIdentity(() -> {
                mediaProjection.setRecordingOverlayStopAtLayer(overlayView1);
            }, android.Manifest.permission.REMOTE_DISPLAY_PROVIDER);

            VirtualDisplay virtualDisplay =
                    mMediaProjectionRule.createVirtualDisplay(RECORDING_WIDTH, RECORDING_HEIGHT);
            int virtualDisplayId = virtualDisplay.getDisplay().getDisplayId();

            assertWithMessage("First overlay should not be captured when it is set as stop layer")
                    .that(CtsWindowInfoUtils.waitForWindowInfo(
                            windowInfo -> true, Duration.ofSeconds(5),
                            overlayView1::getWindowToken, virtualDisplayId)).isFalse();
            assertWithMessage(
                    "Second overlay should not be captured when first is set as stop layer")
                    .that(CtsWindowInfoUtils.waitForWindowInfo(
                            windowInfo -> true, Duration.ofSeconds(5),
                            overlayView2::getWindowToken, virtualDisplayId)).isFalse();
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                WindowManager wm = context.getSystemService(WindowManager.class);
                if (overlayView1.isAttachedToWindow()) {
                    wm.removeView(overlayView1);
                }
                if (overlayView2.isAttachedToWindow()) {
                    wm.removeView(overlayView2);
                }
            });
        }
    }

    @ApiTest(apis = "android.media.projection.MediaProjection#setRecordingOverlayStopAtLayer")
    @RequiresFlagsEnabled(FLAG_RECORDING_OVERLAY_STOP_AT_LAYER)
    @Test
    public void testSetRecordingOverlayStopAtLayer_overlayRemoved_secondOverlayCaptured()
            throws Exception {
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();

        Context context = mMediaProjectionRule.getActivity();
        View overlayView1 = new View(context);
        View overlayView2 = new View(context);
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                WindowManager wm = context.getSystemService(WindowManager.class);
                WindowManager.LayoutParams params1 = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT);
                params1.width = 100;
                params1.height = 100;
                wm.addView(overlayView1, params1);

                WindowManager.LayoutParams params2 = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        android.graphics.PixelFormat.TRANSLUCENT);
                params2.width = 100;
                params2.height = 100;
                wm.addView(overlayView2, params2);
            });

            assertThat(CtsWindowInfoUtils.waitForWindowVisible(overlayView1)).isTrue();
            assertThat(CtsWindowInfoUtils.waitForWindowVisible(overlayView2)).isTrue();

            // Verify neither overlay is captured when the first overlay is set as the stop layer
            runWithShellPermissionIdentity(() -> {
                mediaProjection.setRecordingOverlayStopAtLayer(overlayView1);
            }, android.Manifest.permission.REMOTE_DISPLAY_PROVIDER);

            VirtualDisplay virtualDisplay =
                    mMediaProjectionRule.createVirtualDisplay(RECORDING_WIDTH, RECORDING_HEIGHT);
            int virtualDisplayId = virtualDisplay.getDisplay().getDisplayId();

            assertWithMessage("First overlay should not be captured when it is set as stop layer")
                    .that(CtsWindowInfoUtils.waitForWindowInfo(
                            windowInfo -> true, Duration.ofSeconds(5),
                            overlayView1::getWindowToken, virtualDisplayId)).isFalse();
            assertWithMessage(
                    "Second overlay should not be captured when first is set as stop layer")
                    .that(CtsWindowInfoUtils.waitForWindowInfo(
                            windowInfo -> true, Duration.ofSeconds(5),
                            overlayView2::getWindowToken, virtualDisplayId)).isFalse();

            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                WindowManager wm = context.getSystemService(WindowManager.class);
                wm.removeView(overlayView1);
            });

            assertWithMessage("First overlay should still not be captured when it is removed")
                    .that(CtsWindowInfoUtils.waitForWindowInfo(
                            windowInfo -> true, Duration.ofSeconds(5),
                            overlayView1::getWindowToken, virtualDisplayId)).isFalse();
            assertWithMessage("Second overlay should be captured when first is removed")
                    .that(CtsWindowInfoUtils.waitForWindowInfo(
                            windowInfo -> true, Duration.ofSeconds(5),
                            overlayView2::getWindowToken, virtualDisplayId)).isTrue();

        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                WindowManager wm = context.getSystemService(WindowManager.class);
                if (overlayView1.isAttachedToWindow()) {
                    wm.removeView(overlayView1);
                }
                if (overlayView2.isAttachedToWindow()) {
                    wm.removeView(overlayView2);
                }
            });
        }
    }

    @ApiTest(apis = "android.media.projection.MediaProjection"
            + ".Callback#onCapturedContentVisibilityChanged")
    @Test
    public void testCallbackOnCapturedContentVisibilityChanged() throws Exception {
        mMediaProjectionRule.startMediaProjection();
        CountDownLatch latch = new CountDownLatch(1);
        final boolean[] isVisibleUpdate = {false};
        mMediaProjectionRule.registerCallback(
                new MediaProjection.Callback() {
                    @Override
                    public void onCapturedContentVisibilityChanged(boolean isVisible) {
                        super.onCapturedContentVisibilityChanged(isVisible);
                        isVisibleUpdate[0] = isVisible;
                        latch.countDown();
                    }
                });
        mMediaProjectionRule.createVirtualDisplay();
        assertTrue("Did not get callback after starting recording on the MediaProjection in "
                        + mTimeoutMs + "ms",
                latch.await(mTimeoutMs, TimeUnit.MILLISECONDS));
        assertThat(isVisibleUpdate[0]).isTrue();
    }
}
