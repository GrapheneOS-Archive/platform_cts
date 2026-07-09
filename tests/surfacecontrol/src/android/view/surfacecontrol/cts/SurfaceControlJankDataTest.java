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
package android.view.surfacecontrol.cts;

import static android.server.wm.CtsWindowInfoUtils.assertAndDumpWindowState;
import static android.server.wm.CtsWindowInfoUtils.waitForWindowOnTop;

import static androidx.test.core.app.ActivityScenario.launch;

import static com.google.common.truth.Truth.assertWithMessage;

import android.app.Activity;
import android.graphics.Color;
import android.hardware.HardwareBuffer;
import android.hardware.SyncFence;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.SystemProperties;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.AttachedSurfaceControl;
import android.view.Choreographer;
import android.view.SurfaceControl;
import android.view.SurfaceView;
import android.widget.FrameLayout;

import androidx.test.core.app.ActivityScenario;
import androidx.test.filters.SmallTest;

import com.android.cts.hardware.SyncFenceUtil;
import com.android.window.flags.Flags;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestName;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@SmallTest
public class SurfaceControlJankDataTest {
    private static final String TAG = "SurfaceControlJankDataTest";
    private static final long WAIT_TIMEOUT_S = 5L;
    private static final boolean sHasReliablePresentFences =
            SystemProperties.getBoolean("service.sf.present_timestamp", true);

    @Rule
    public TestName mName = new TestName();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static <A extends Activity> A awaitActivityStart(ActivityScenario<A> scenario,
            ActivityScenario.ActivityAction<A> action) throws InterruptedException {
        CountDownLatch activityReady = new CountDownLatch(1);
        Activity[] activity = new Activity[1];
        scenario.onActivity(a -> {
            activity[0] = a;
            activityReady.countDown();
        });

        assertWithMessage("Failed to wait for activity to start")
                .that(activityReady.await(WAIT_TIMEOUT_S, TimeUnit.SECONDS))
                .isTrue();

        boolean success = waitForWindowOnTop(activity[0].getWindow());
        assertAndDumpWindowState(TAG, "Failed to find window="
                + activity[0].getWindow() + " on top", success);

        if (action != null) {
            scenario.onActivity(action);
        }

        return (A) activity[0];
    }

    private static <A extends Activity> A awaitActivityStart(ActivityScenario<A> scenario)
            throws InterruptedException {
        return awaitActivityStart(scenario, null);
    }

    private static class ActivityAndSurfaceView {
        TestActivity activity;
        SurfaceView surfaceView;
    }

    private ActivityAndSurfaceView setupActivityWithSurfaceView(
            ActivityScenario<TestActivity> scenario) throws InterruptedException {
        final CountDownLatch surfaceCreatedLatch = new CountDownLatch(1);
        final SurfaceView[] hostSurfaceView = new SurfaceView[1];
        final android.view.SurfaceHolder.Callback callback =
                new android.view.SurfaceHolder.Callback() {
                    @Override
                    public void surfaceCreated(android.view.SurfaceHolder holder) {
                        surfaceCreatedLatch.countDown();
                    }

                    @Override
                    public void surfaceChanged(
                            android.view.SurfaceHolder holder, int format, int width, int height) {}

                    @Override
                    public void surfaceDestroyed(android.view.SurfaceHolder holder) {}
                };
        TestActivity activity =
                awaitActivityStart(
                        scenario,
                        a -> {
                            FrameLayout parentLayout = a.getParentLayout();
                            hostSurfaceView[0] = new SurfaceView(a);
                            hostSurfaceView[0].getHolder().addCallback(callback);
                            parentLayout.addView(
                                    hostSurfaceView[0], new FrameLayout.LayoutParams(100, 100));
                        });

        assertWithMessage("Failed to wait for SurfaceView to be ready")
                .that(surfaceCreatedLatch.await(WAIT_TIMEOUT_S, TimeUnit.SECONDS))
                .isTrue();

        ActivityAndSurfaceView result = new ActivityAndSurfaceView();
        result.activity = activity;
        result.surfaceView = hostSurfaceView[0];
        return result;
    }

    private static boolean awaitJankData(SurfaceControl.OnJankDataListenerRegistration registration,
            CountDownLatch latch) throws InterruptedException {
        long endTime = System.currentTimeMillis() + WAIT_TIMEOUT_S * 1000;
        while (System.currentTimeMillis() < endTime) {
            registration.flush();
            if (latch.await(100, TimeUnit.MILLISECONDS)) {
                return true;
            }
        }
        return false;
    }

    private static void assertPresentTime(SurfaceControl.JankData frame, String reliableMessage,
            boolean allowZero) {
        if (sHasReliablePresentFences) {
            if (allowZero) {
                assertWithMessage(reliableMessage)
                        .that(frame.getPresentTimeNanos())
                        .isAtLeast(0L);
            } else {
                assertWithMessage(reliableMessage)
                        .that(frame.getPresentTimeNanos())
                        .isGreaterThan(0L);
            }
        } else {
            assertWithMessage("Present time should be unknown for unreliable fences")
                    .that(frame.getPresentTimeNanos())
                    .isEqualTo(SurfaceControl.JankData.PRESENTATION_TIME_UNKNOWN);
        }
    }

    private static void assertPresentTime(SurfaceControl.JankData frame, String reliableMessage) {
        assertPresentTime(frame, reliableMessage, false /* allowZero */);
    }

    /**
     * Reusable listener that validates desired present time scheduling and checks for
     * both a dropped frame and a presented frame, in that order.
     */
    private static class JankDataValidator implements SurfaceControl.OnJankDataListener {
        private final CountDownLatch mLatch;
        private final long mTargetTimeInFuture;
        private boolean mSawDropped = false;
        private boolean mSawPresented = false;

        JankDataValidator(CountDownLatch latch, long targetTimeInFuture) {
            mLatch = latch;
            mTargetTimeInFuture = targetTimeInFuture;
        }

        @Override
        public void onJankDataAvailable(java.util.List<SurfaceControl.JankData> data) {
            for (SurfaceControl.JankData frame : data) {
                if (frame.getVsyncId() != -1) {
                    assertWithMessage(
                                    "Desired present time should be 0 for vsync ID scheduled"
                                        + " frames")
                            .that(frame.getDesiredPresentTimeNanos())
                            .isEqualTo(0L);
                    assertPresentTime(frame,
                            "Present time should be valid for vsync ID scheduled frames",
                            true /* allowZero */);
                    continue;
                }

                assertWithMessage("Desired present time should match requested")
                        .that(frame.getDesiredPresentTimeNanos())
                        .isEqualTo(mTargetTimeInFuture);

                if (frame.getPresentTimeNanos() == 0) {
                    assertWithMessage("Dropped frame should come before presented frame")
                            .that(mSawPresented)
                            .isFalse();
                    mSawDropped = true;
                } else {
                    assertPresentTime(frame, "Present time should be greater than 0");
                    assertWithMessage("Presented frame should come after dropped frame")
                            .that(mSawDropped)
                            .isTrue();
                    mSawPresented = true;
                }
            }
            if (mSawDropped && mSawPresented) {
                mLatch.countDown();
            }
        }
    }

    /**
     * Tests that vsync ID scheduling is reported correctly for standard View rendering
     * via AttachedSurfaceControl.
     */
    @Test
    @RequiresFlagsEnabled({Flags.FLAG_JANK_API, Flags.FLAG_EXTENDED_JANK_API})
    public void testAttachedSurfaceControl_reportsVsyncJankData() throws Throwable {
        try (ActivityScenario<TestActivity> scenario = launch(TestActivity.class)) {
            TestActivity activity = awaitActivityStart(scenario);

            final AttachedSurfaceControl asc = activity.getWindow().getRootSurfaceControl();
            final CountDownLatch animationEnd = new CountDownLatch(1);
            final CountDownLatch dataReceived = new CountDownLatch(1);

            SurfaceControl.OnJankDataListenerRegistration listenerRegistration =
                    asc.registerOnJankDataListener(
                            activity.getMainExecutor(),
                            data -> {
                                for (SurfaceControl.JankData frame : data) {
                                    if (frame.getVsyncId() == -1) {
                                        continue;
                                    }

                                    assertPresentTime(frame, "Present time should be populated");
                                    dataReceived.countDown();
                                }
                            });

            activity.runOnUiThread(() -> activity.startJankyAnimation(animationEnd));

            assertWithMessage("Failed to wait for animation to end")
                    .that(animationEnd.await(WAIT_TIMEOUT_S, TimeUnit.SECONDS))
                    .isTrue();

            assertWithMessage("Failed to receive VSYNC_ID jank data")
                    .that(awaitJankData(listenerRegistration, dataReceived))
                    .isTrue();

            listenerRegistration.removeAfter(0);
        }
    }

    /**
     * Tests the jank classification API directly on SurfaceControl by applying a transaction
     * with a vsync ID to trigger a jank report.
     */
    @Test
    @RequiresFlagsEnabled({Flags.FLAG_JANK_API, Flags.FLAG_EXTENDED_JANK_API})
    public void testSurfaceControl_reportsVsyncJankData() throws Throwable {
        try (ActivityScenario<TestActivity> scenario = launch(TestActivity.class)) {
            ActivityAndSurfaceView result = setupActivityWithSurfaceView(scenario);
            TestActivity activity = result.activity;
            SurfaceView hostSurfaceView = result.surfaceView;

            final SurfaceControl sc = new SurfaceControl.Builder()
                    .setName("TestSurface")
                    .setBufferSize(100, 100)
                    .build();

            // Reparent to the SurfaceView's control to ensure it gets composited
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            t.reparent(sc, hostSurfaceView.getSurfaceControl());
            t.apply();

            final CountDownLatch dataReceived = new CountDownLatch(1);
            final java.util.concurrent.atomic.AtomicLong submitTimeNs =
                    new java.util.concurrent.atomic.AtomicLong(0);

            activity.runOnUiThread(() -> activity.startJankyAnimation(new CountDownLatch(1)));

            SurfaceControl.OnJankDataListenerRegistration listenerRegistration =
                    sc.registerOnJankDataListener(
                            activity.getMainExecutor(),
                            data -> {
                                for (SurfaceControl.JankData frame : data) {
                                    if (frame.getVsyncId() == -1) {
                                        continue;
                                    }

                                    assertPresentTime(frame, "Present time should be populated");
                                    dataReceived.countDown();
                                }
                            });

            HardwareBuffer buffer = HardwareBuffer.create(100, 100, HardwareBuffer.RGBA_8888, 1,
                    HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);

            final CountDownLatch vsyncLatch = new CountDownLatch(1);
            activity.runOnUiThread(() -> {
                Choreographer.getInstance().postVsyncCallback(frameData -> {
                    long vsyncId = frameData.getPreferredFrameTimeline().getVsyncId();
                    SurfaceControl.Transaction tx = new SurfaceControl.Transaction();
                    tx.setBuffer(sc, buffer);
                    tx.setFrameTimeline(vsyncId);
                    submitTimeNs.set(System.nanoTime());
                    tx.apply();
                    vsyncLatch.countDown();
                });
            });

            assertWithMessage("Failed to wait for vsync")
                    .that(vsyncLatch.await(WAIT_TIMEOUT_S, TimeUnit.SECONDS))
                    .isTrue();

            assertWithMessage("Failed to receive vsync ID jank data")
                    .that(awaitJankData(listenerRegistration, dataReceived))
                    .isTrue();

            listenerRegistration.removeAfter(0);
            sc.release();
            buffer.close();
        }
    }

    /**
     * Tests the jank classification API directly on SurfaceControl by applying transactions
     * with a desired present time in the future to trigger a dropped frame jank report.
     */
    @Test
    @RequiresFlagsEnabled({Flags.FLAG_JANK_API, Flags.FLAG_EXTENDED_JANK_API})
    public void testSurfaceControl_droppedFrame_reportsExtendedJankData() throws Throwable {
        try (ActivityScenario<TestActivity> scenario = launch(TestActivity.class)) {
            ActivityAndSurfaceView result = setupActivityWithSurfaceView(scenario);
            TestActivity activity = result.activity;
            SurfaceView hostSurfaceView = result.surfaceView;

            final SurfaceControl sc = new SurfaceControl.Builder()
                    .setName("TestSurface")
                    .setBufferSize(100, 100)
                    .build();

            // Reparent to the SurfaceView's control
            SurfaceControl.Transaction t = new SurfaceControl.Transaction();
            t.reparent(sc, hostSurfaceView.getSurfaceControl());
            t.apply();

            final CountDownLatch dataReceived = new CountDownLatch(1);
            final long targetTimeInFuture = System.nanoTime() + 200_000_000;

            activity.runOnUiThread(() -> activity.startJankyAnimation(new CountDownLatch(1)));

            SurfaceControl.OnJankDataListenerRegistration listenerRegistration =
                    sc.registerOnJankDataListener(activity.getMainExecutor(),
                            new JankDataValidator(dataReceived, targetTimeInFuture));

            SurfaceControl.Transaction tA = new SurfaceControl.Transaction();
            HardwareBuffer bufferA = HardwareBuffer.create(100, 100, HardwareBuffer.RGBA_8888, 1,
                    HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
            SyncFence fenceA = SyncFenceUtil.createUselessFence();
            tA.setBuffer(sc, bufferA, fenceA);
            tA.setDesiredPresentTimeNanos(targetTimeInFuture);
            tA.apply();

            // Submit second buffer immediately, targeting the same future time.
            // This should cause bufferA to be dropped.
            SurfaceControl.Transaction tB = new SurfaceControl.Transaction();
            HardwareBuffer bufferB = HardwareBuffer.create(100, 100, HardwareBuffer.RGBA_8888, 1,
                    HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);
            SyncFence fenceB = SyncFenceUtil.createUselessFence();
            tB.setBuffer(sc, bufferB, fenceB);
            tB.setDesiredPresentTimeNanos(targetTimeInFuture);
            tB.apply();

            assertWithMessage("Failed to receive both dropped and presented jank data")
                    .that(awaitJankData(listenerRegistration, dataReceived))
                    .isTrue();

            listenerRegistration.removeAfter(0);
            sc.release();
            bufferA.close();
            bufferB.close();
        }
    }

    /**
     * Tests the jank classification API on SurfaceView by setting a buffer timestamp in the future
     * using Java EGL bindings to cause a dropped frame.
     */
    @Test
    @RequiresFlagsEnabled({Flags.FLAG_JANK_API, Flags.FLAG_EXTENDED_JANK_API})
    public void testSurfaceView_droppedFrame_reportsExtendedJankData() throws Throwable {
        try (ActivityScenario<TestActivity> scenario = launch(TestActivity.class)) {
            ActivityAndSurfaceView result = setupActivityWithSurfaceView(scenario);
            TestActivity activity = result.activity;
            SurfaceView surfaceView = result.surfaceView;

            final CountDownLatch dataReceived = new CountDownLatch(1);
            final long targetTimeInFuture = System.nanoTime() + 200_000_000;

            activity.runOnUiThread(() -> activity.startJankyAnimation(new CountDownLatch(1)));

            SurfaceControl.OnJankDataListenerRegistration listenerRegistration =
                    surfaceView.registerOnJankDataListener(
                            activity.getMainExecutor(),
                            new JankDataValidator(dataReceived, targetTimeInFuture));

            // Use EGL to draw and set presentation time
            EGLDisplay eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            EGL14.eglInitialize(eglDisplay, version, 0, version, 1);
            int[] attribList = {
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] numConfigs = new int[1];
            EGL14.eglChooseConfig(
                    eglDisplay, attribList, 0, configs, 0, configs.length, numConfigs, 0);
            int[] contextAttribs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            EGLContext eglContext =
                    EGL14.eglCreateContext(
                            eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0);
            int[] surfaceAttribs = {EGL14.EGL_NONE};
            EGLSurface eglSurface =
                    EGL14.eglCreateWindowSurface(
                            eglDisplay,
                            configs[0],
                            surfaceView.getHolder().getSurface(),
                            surfaceAttribs,
                            0);
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext);

            try {
                // Frame A
                GLES20.glClearColor(1.0f, 0.0f, 0.0f, 1.0f);
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, targetTimeInFuture);
                EGL14.eglSwapBuffers(eglDisplay, eglSurface);

                // Frame B (causes A to drop)
                GLES20.glClearColor(0.0f, 1.0f, 0.0f, 1.0f);
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, targetTimeInFuture);
                EGL14.eglSwapBuffers(eglDisplay, eglSurface);

                assertWithMessage("Failed to receive both dropped and presented jank data")
                        .that(awaitJankData(listenerRegistration, dataReceived))
                        .isTrue();

                listenerRegistration.removeAfter(0);
            } finally {
                EGL14.eglMakeCurrent(
                        eglDisplay,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT);
                EGL14.eglDestroySurface(eglDisplay, eglSurface);
                EGL14.eglDestroyContext(eglDisplay, eglContext);
            }
        }
    }
}
