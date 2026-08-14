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
package android.uirendering.cts.testclasses;

import static android.view.flags.Flags.FLAG_SURFACE_VIEW_SET_COMPOSITION_ORDER;

import static com.android.graphics.surfaceflinger.flags.Flags.FLAG_BLUR_OUTLINE_REGIONS;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.animation.ObjectAnimator;
import android.graphics.Bitmap;
import android.graphics.Bitmap.Config;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.HardwareBufferRenderer;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.hardware.DataSpace;
import android.hardware.HardwareBuffer;
import android.media.Image;
import android.media.ImageWriter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.uirendering.cts.R;
import android.uirendering.cts.bitmapcomparers.ExactComparer;
import android.uirendering.cts.bitmapverifiers.BlurRegionVerifier;
import android.uirendering.cts.bitmapverifiers.ColorVerifier;
import android.uirendering.cts.bitmapverifiers.RectVerifier;
import android.uirendering.cts.testinfrastructure.ActivityTestBase;
import android.uirendering.cts.testinfrastructure.CanvasClient;
import android.uirendering.cts.testinfrastructure.DrawActivity;
import android.uirendering.cts.testinfrastructure.ViewInitializer;
import android.uirendering.cts.util.BitmapAsserter;
import android.view.BlurRegion;
import android.view.Display;
import android.view.Gravity;
import android.view.OutlineBlurRegion;
import android.view.PixelCopy;
import android.view.RoundedRectBlurRegion;
import android.view.SurfaceControl;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import androidx.test.filters.LargeTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.SynchronousPixelCopy;
import com.android.compatibility.common.util.WidgetTestUtils;
import com.android.graphics.hwui.flags.Flags;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@LargeTest
@RunWith(AndroidJUnit4.class)
public class SurfaceViewTests extends ActivityTestBase {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    static final DrawCallback sGreenCanvasCallback = makeCanvasCallback(
            (canvas, width, height) -> canvas.drawColor(Color.GREEN));
    static final DrawCallback sWhiteCanvasCallback = makeCanvasCallback(
            (canvas, width, height) -> canvas.drawColor(Color.WHITE));
    static final DrawCallback sRedCanvasCallback = makeCanvasCallback(
            (canvas, width, height) -> canvas.drawColor(Color.RED));

    private static DrawCallback makeCanvasCallback(CanvasClient canvasClient) {
        return new DrawCallback((surfaceHolder, width, height) -> {
            Canvas canvas = surfaceHolder.lockCanvas();
            canvasClient.draw(canvas, width, height);
            surfaceHolder.unlockCanvasAndPost(canvas);
        });
    }

    private static DrawCallback makeHardwareBufferRendererCallback(int color, int dataspace) {
        return new DrawCallback((surfaceHolder, width, height) -> {
            ImageWriter writer = new ImageWriter.Builder(surfaceHolder.getSurface())
                    .setWidthAndHeight(width, height)
                    .setHardwareBufferFormat(HardwareBuffer.RGBA_8888)
                    .setDataSpace(dataspace)
                    .setUsage(HardwareBuffer.USAGE_GPU_COLOR_OUTPUT
                            | HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
                            | HardwareBuffer.USAGE_COMPOSER_OVERLAY)
                    .build();
            Image image = writer.dequeueInputImage();
            HardwareBufferRenderer renderer = new HardwareBufferRenderer(image.getHardwareBuffer());
            RenderNode node = new RenderNode("content");
            node.setPosition(0, 0, width, height);
            Canvas canvas = node.beginRecording();
            canvas.drawColor(color);
            node.endRecording();
            renderer.setContentRoot(node);
            renderer.obtainRenderRequest().draw(Runnable::run, result -> {
                try {
                    image.setFence(result.getFence());
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
                writer.queueInputImage(image);
            });
        });
    }

    private static class DrawCallback implements SurfaceHolder.Callback {
        interface SurfaceDrawer {
            void draw(SurfaceHolder holder, int width, int height);
        }
        private SurfaceDrawer mSurfaceDrawer;
        private CountDownLatch mFirstDrawLatch;

        DrawCallback(SurfaceDrawer surfaceDrawer) {
            mSurfaceDrawer = surfaceDrawer;
        }

        @Override
        public void surfaceCreated(SurfaceHolder holder) {
        }

        @Override
        public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            mSurfaceDrawer.draw(holder, width, height);

            if (mFirstDrawLatch != null) {
                mFirstDrawLatch.countDown();
            }
        }

        @Override
        public void surfaceDestroyed(SurfaceHolder holder) {
        }

        public void setFence(CountDownLatch fence) {
            mFirstDrawLatch = fence;
        }
    }

    static ObjectAnimator createInfiniteAnimator(Object target, String prop,
            float start, float end) {
        ObjectAnimator a = ObjectAnimator.ofFloat(target, prop, start, end);
        a.setRepeatMode(ObjectAnimator.REVERSE);
        a.setRepeatCount(ObjectAnimator.INFINITE);
        a.setDuration(200);
        a.setInterpolator(new LinearInterpolator());
        a.start();
        return a;
    }

    private final Screenshotter mScreenshotter = testPositionInfo -> {
        Bitmap source = getInstrumentation().getUiAutomation().takeScreenshot(
            getActivity().getWindow());
        return Bitmap.createBitmap(source,
                testPositionInfo.surfaceOffset.x, testPositionInfo.surfaceOffset.y,
                TEST_WIDTH, TEST_HEIGHT);
    };

    @Test
    public void testMovingWhiteSurfaceView() {
        // A moving SurfaceViews with white content against a white background should be invisible
        CountDownLatch latch = new CountDownLatch(1);
        sWhiteCanvasCallback.setFence(latch);
        ViewInitializer initializer = new ViewInitializer() {
            ObjectAnimator mAnimator;
            @Override
            public void initializeView(View view) {
                FrameLayout root = (FrameLayout) view.findViewById(R.id.frame_layout);
                mAnimator = createInfiniteAnimator(root, "translationY", 0, 50);

                SurfaceView surfaceViewA = new SurfaceView(view.getContext());
                surfaceViewA.getHolder().addCallback(sWhiteCanvasCallback);
                root.addView(surfaceViewA, new FrameLayout.LayoutParams(
                        90, 40, Gravity.START | Gravity.TOP));
            }
            @Override
            public void teardownView() {
                mAnimator.cancel();
            }
        };
        createTest()
                .addLayout(R.layout.frame_layout, initializer, true, latch)
                .withScreenshotter(mScreenshotter)
                .runWithAnimationVerifier(new ColorVerifier(Color.WHITE, 0 /* zero tolerance */));
    }

    private static class SurfaceViewHelper implements ViewInitializer, Screenshotter, SurfaceHolder.Callback {
        private final CanvasClient mCanvasClient;
        private final CountDownLatch mFence = new CountDownLatch(1);
        private SurfaceView mSurfaceView = null;
        private boolean mHasSurface = false;

        public SurfaceViewHelper(CanvasClient canvasClient) {
            mCanvasClient = canvasClient;
        }

        @Override
        public Bitmap takeScreenshot(TestPositionInfo testPositionInfo) {
            SynchronousPixelCopy copy = new SynchronousPixelCopy();
            Bitmap dest = Bitmap.createBitmap(
                    TEST_WIDTH, TEST_HEIGHT, Config.ARGB_8888);
            Rect srcRect = new Rect(0, 0, TEST_WIDTH, TEST_HEIGHT);
            int copyResult = copy.request(mSurfaceView, srcRect, dest);
            Assert.assertEquals(PixelCopy.SUCCESS, copyResult);
            return dest;
        }

        @Override
        public void initializeView(View view) {
            FrameLayout root = (FrameLayout) view.findViewById(R.id.frame_layout);
            mSurfaceView = new SurfaceView(view.getContext());
            mSurfaceView.getHolder().addCallback(this);
            onSurfaceViewCreated(mSurfaceView);
            root.addView(mSurfaceView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        }

        public SurfaceView getSurfaceView() {
            return mSurfaceView;
        }


        public boolean hasSurface() {
            return mHasSurface;
        }


        public void onSurfaceViewCreated(SurfaceView surfaceView) {

        }

        @Override
        public void surfaceCreated(SurfaceHolder holder) {
            mHasSurface = true;
        }

        @Override
        public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            // TODO: Remove the post() which is a temporary workaround for b/32484713
            mSurfaceView.post(() -> {
                Canvas canvas = holder.lockHardwareCanvas();
                mCanvasClient.draw(canvas, width, height);
                holder.unlockCanvasAndPost(canvas);
                mFence.countDown();
            });
        }

        @Override
        public void surfaceDestroyed(SurfaceHolder holder) {
            mHasSurface = false;
        }

        public CountDownLatch getFence() {
            return mFence;
        }
    }

    @Test
    public void testSurfaceHolderHardwareCanvas() {
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            Assert.assertTrue(canvas.isHardwareAccelerated());
            canvas.drawColor(Color.GREEN);
        });
        createTest()
                .addLayout(R.layout.frame_layout, helper, true, helper.getFence())
                .withScreenshotter(helper)
                .runWithVerifier(new ColorVerifier(Color.GREEN, 0 /* zero tolerance */));
    }

    @Test
    public void testSurfaceViewHolePunchWithLayer() {
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            Assert.assertTrue(canvas.isHardwareAccelerated());
            canvas.drawColor(Color.GREEN);
        }
        ) {
            @Override
            public void onSurfaceViewCreated(SurfaceView surfaceView) {
                surfaceView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }
        };
        createTest()
                .addLayout(R.layout.frame_layout, helper, true, helper.getFence())
                .withScreenshotter(helper)
                .runWithVerifier(new ColorVerifier(Color.GREEN, 0 /* zero tolerance */));

    }

    @Test
    public void surfaceViewMediaLayer() {
        // Add a shared latch which will fire after both callbacks are complete.
        CountDownLatch latch = new CountDownLatch(2);
        sGreenCanvasCallback.setFence(latch);
        sRedCanvasCallback.setFence(latch);

        ViewInitializer initializer = new ViewInitializer() {
            @Override
            public void initializeView(View view) {
                FrameLayout root = (FrameLayout) view.findViewById(R.id.frame_layout);
                SurfaceView surfaceViewA = new SurfaceView(view.getContext());
                surfaceViewA.setZOrderMediaOverlay(true);
                surfaceViewA.getHolder().addCallback(sRedCanvasCallback);

                root.addView(surfaceViewA, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));

                SurfaceView surfaceViewB = new SurfaceView(view.getContext());
                surfaceViewB.getHolder().addCallback(sGreenCanvasCallback);

                root.addView(surfaceViewB, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
            }
        };

        createTest()
                .addLayout(R.layout.frame_layout, initializer, true, latch)
                .withScreenshotter(mScreenshotter)
                // The red layer is the media overlay, so it must be on top.
                .runWithVerifier(new ColorVerifier(Color.RED, 0 /* zero tolerance */));
    }

    @Test
    public void surfaceViewBlendZAbove() {
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            Assert.assertTrue(canvas.isHardwareAccelerated());
            canvas.drawColor(Color.BLACK);
        }
        ) {
            @Override
            public void onSurfaceViewCreated(SurfaceView surfaceView) {
                surfaceView.setAlpha(0.25f);
                surfaceView.setZOrderOnTop(true);
            }
        };
        createTest()
                .addLayout(R.layout.frame_layout, helper, true, helper.getFence())
                .withScreenshotter(mScreenshotter)
                .runWithVerifier(new ColorVerifier(
                        Color.rgb(191, 191, 191), 1 /* blending tolerance */));
    }

    @Test
    public void surfaceViewBlendZBelow() {
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            Assert.assertTrue(canvas.isHardwareAccelerated());
            canvas.drawColor(Color.BLACK);
        }
        ) {
            @Override
            public void onSurfaceViewCreated(SurfaceView surfaceView) {
                surfaceView.setAlpha(0.25f);
            }
        };
        createTest()
                .addLayout(R.layout.frame_layout, helper, true, helper.getFence())
                .withScreenshotter(mScreenshotter)
                .runWithVerifier(new ColorVerifier(
                        Color.rgb(191, 191, 191), 1 /* blending tolerance */));
    }

    @Test
    public void surfaceViewSurfaceLifecycleFollowsVisibilityByDefault() {
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            canvas.drawColor(Color.BLACK);
        });

        DrawActivity activity = getActivity();
        try {
            activity.enqueueRenderSpecAndWait(R.layout.frame_layout, null, helper, false, false);
            assertTrue(helper.hasSurface());
            activity.runOnUiThread(() -> helper.getSurfaceView().setVisibility(View.INVISIBLE));
            activity.waitForRedraw();
            assertFalse(helper.hasSurface());
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewSurfaceLifecycleFollowsVisibility() {
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            canvas.drawColor(Color.BLACK);
        });

        DrawActivity activity = getActivity();
        try {
            activity.enqueueRenderSpecAndWait(R.layout.frame_layout, null, helper, false, false);
            assertTrue(helper.hasSurface());
            activity.runOnUiThread(() -> {
                helper.getSurfaceView()
                       .setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_VISIBILITY);
                helper.getSurfaceView().setVisibility(View.INVISIBLE);
            });
            activity.waitForRedraw();
            assertFalse(helper.hasSurface());
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewSurfaceLifecycleFollowsAttachment() {
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            canvas.drawColor(Color.BLACK);
        });

        DrawActivity activity = getActivity();
        try {
            activity.enqueueRenderSpecAndWait(R.layout.frame_layout, null, helper, false, false);
            assertTrue(helper.hasSurface());
            activity.runOnUiThread(() -> {
                helper.getSurfaceView()
                        .setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_ATTACHMENT);
                helper.getSurfaceView().setVisibility(View.INVISIBLE);
            });
            activity.waitForRedraw();
            assertTrue(helper.hasSurface());
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewSurfaceLifecycleFollowsAttachmentWithOverlaps() {
        // Add a shared latch which will fire after both callbacks are complete.
        CountDownLatch latch = new CountDownLatch(2);
        sGreenCanvasCallback.setFence(latch);
        sRedCanvasCallback.setFence(latch);

        ViewInitializer initializer = new ViewInitializer() {
            @Override
            public void initializeView(View view) {
                FrameLayout root = (FrameLayout) view.findViewById(R.id.frame_layout);
                SurfaceView surfaceViewA = new SurfaceView(view.getContext());
                surfaceViewA.setVisibility(View.VISIBLE);
                surfaceViewA.setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_VISIBILITY);
                surfaceViewA.getHolder().addCallback(sRedCanvasCallback);

                root.addView(surfaceViewA, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));

                SurfaceView surfaceViewB = new SurfaceView(view.getContext());
                surfaceViewB.setVisibility(View.INVISIBLE);
                surfaceViewB.setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_ATTACHMENT);
                surfaceViewB.getHolder().addCallback(sGreenCanvasCallback);

                root.addView(surfaceViewB, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
            }
        };

        createTest()
                .addLayout(R.layout.frame_layout, initializer, true, latch)
                .withScreenshotter(mScreenshotter)
                .runWithVerifier(new ColorVerifier(Color.RED, 0 /* zero tolerance */));
    }

    @Test
    public void surfaceViewSurfaceLifecycleChangesFromFollowsAttachmentToFollowsVisibility() {
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            canvas.drawColor(Color.BLACK);
        });

        DrawActivity activity = getActivity();
        try {
            activity.enqueueRenderSpecAndWait(R.layout.frame_layout, null, helper, false, false);
            assertTrue(helper.hasSurface());
            activity.runOnUiThread(() -> {
                helper.getSurfaceView()
                        .setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_ATTACHMENT);
                helper.getSurfaceView().setVisibility(View.INVISIBLE);
            });
            activity.waitForRedraw();
            assertTrue(helper.hasSurface());
            activity.runOnUiThread(() -> {
                helper.getSurfaceView()
                        .setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_VISIBILITY);
            });
            activity.waitForRedraw();
            assertFalse(helper.hasSurface());
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewSurfaceLifecycleChangesFromFollowsVisibilityToFollowsAttachment() {
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            canvas.drawColor(Color.BLACK);
        });

        DrawActivity activity = getActivity();
        try {
            activity.enqueueRenderSpecAndWait(R.layout.frame_layout, null, helper, false, false);
            assertTrue(helper.hasSurface());
            activity.runOnUiThread(() -> {
                helper.getSurfaceView()
                        .setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_VISIBILITY);
                helper.getSurfaceView().setVisibility(View.INVISIBLE);
            });
            activity.waitForRedraw();
            assertFalse(helper.hasSurface());
            activity.runOnUiThread(() -> {
                helper.getSurfaceView()
                        .setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_ATTACHMENT);
            });
            activity.waitForRedraw();
            assertTrue(helper.hasSurface());
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewAppliesTransactionsToFrame()
            throws InterruptedException {
        SurfaceControl blueLayer = new SurfaceControl.Builder()
                .setName("SurfaceViewTests")
                .setHidden(false)
                .build();
        SurfaceViewHelper helper = new SurfaceViewHelper((canvas, width, height) -> {
            Assert.assertNotNull(canvas);
            canvas.drawColor(Color.RED);
        });

        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo = activity
                    .enqueueRenderSpecAndWait(R.layout.frame_layout, null, helper, true, false);
            assertTrue(helper.hasSurface());
            helper.getFence().await(3, TimeUnit.SECONDS);
            CountDownLatch latch = new CountDownLatch(1);
            CountDownLatch transactionCommitted = new CountDownLatch(1);
            activity.runOnUiThread(() -> {
                SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()
                        .reparent(blueLayer, helper.getSurfaceView().getSurfaceControl())
                        .setLayer(blueLayer, 1)
                        .addTransactionCommittedListener(Runnable::run,
                                transactionCommitted::countDown);

                int width = helper.getSurfaceView().getWidth();
                int height = helper.getSurfaceView().getHeight();
                long usage = HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
                        | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT
                        | HardwareBuffer.USAGE_COMPOSER_OVERLAY;
                HardwareBuffer buffer = HardwareBuffer.create(
                        width, height, HardwareBuffer.RGBA_8888, 1, usage);
                HardwareBufferRenderer renderer = new HardwareBufferRenderer(buffer);
                RenderNode node = new RenderNode("content");
                node.setPosition(0, 0, width, height);
                Canvas canvas = node.beginRecording();
                canvas.drawColor(Color.BLUE);
                node.endRecording();
                renderer.setContentRoot(node);
                Handler handler = new Handler(Looper.getMainLooper());
                renderer.obtainRenderRequest().draw(Executors.newSingleThreadExecutor(), result -> {
                    handler.post(() -> {
                        transaction.setBuffer(blueLayer, buffer, result.getFence());
                        helper.getSurfaceView().applyTransactionToFrame(transaction);
                        latch.countDown();
                    });
                });
            });

            assertTrue(latch.await(5, TimeUnit.SECONDS));
            // Wait for an additional second to ensure that the transaction reparenting the blue
            // layer is not applied.
            assertFalse(transactionCommitted.await(1, TimeUnit.SECONDS));
            Bitmap screenshot = mScreenshotter.takeScreenshot(testInfo);

            BitmapAsserter.assertBitmapIsVerified(
                    screenshot, new ColorVerifier(Color.RED, 2), "");
            activity.runOnUiThread(() -> {
                SurfaceHolder holder = helper.getSurfaceView().getHolder();
                Canvas canvas = holder.lockHardwareCanvas();
                canvas.drawColor(Color.GREEN);
                holder.unlockCanvasAndPost(canvas);
            });
            assertTrue(transactionCommitted.await(1, TimeUnit.SECONDS));
            screenshot = mScreenshotter.takeScreenshot(testInfo);
            // Now that a new frame was drawn, the blue layer should be overlaid now.
            BitmapAsserter.assertBitmapIsVerified(
                    screenshot, new ColorVerifier(Color.BLUE, 2), "");
        } finally {
            activity.reset();
        }
    }

    @Test
    @ApiTest(
            apis = {
                "android.view.BlurRegion#getAlpha",
                "android.view.BlurRegion#getBlurRadius",
                "android.view.BlurRegion#setAlpha",
                "android.view.BlurRegion#setBlurRadius",
            })
    public void testBlurRegionAttributes() {
        RectF rect = new RectF(0.0f, 0.0f, TEST_WIDTH, TEST_HEIGHT);
        float[] cornerRadius = new float[8];
        Arrays.fill(cornerRadius, 1.0f);
        BlurRegion blurRegion = new RoundedRectBlurRegion(rect, cornerRadius, 1.0f, 10.0f);
        blurRegion.setAlpha(0.5f);
        blurRegion.setBlurRadius(5.0f);
        Assert.assertEquals(0.5f, blurRegion.getAlpha(), 0.0f);
        Assert.assertEquals(5.0f, blurRegion.getBlurRadius(), 0.0f);
    }

    @Test
    @ApiTest(
            apis = {
                "android.view.RoundedRectBlurRegion#RoundedRectBlurRegion",
                "android.view.RoundedRectBlurRegion#copy",
                "android.view.RoundedRectBlurRegion#getAlpha",
                "android.view.RoundedRectBlurRegion#getBlurRadius",
                "android.view.RoundedRectBlurRegion#getBounds",
                "android.view.RoundedRectBlurRegion#getCornerRadii",
                "android.view.RoundedRectBlurRegion#setAlpha",
                "android.view.RoundedRectBlurRegion#setBlurRadius",
                "android.view.RoundedRectBlurRegion#setBounds",
                "android.view.RoundedRectBlurRegion#setCornerRadii"
            })
    public void testRoundedRectBlurRegionAttributes() {
        RectF rect = new RectF(0.0f, 0.0f, TEST_WIDTH, TEST_HEIGHT);
        float[] cornerRadius = new float[8];
        Arrays.fill(cornerRadius, 1.0f);

        RoundedRectBlurRegion blurRegionOne = new RoundedRectBlurRegion();
        blurRegionOne.setAlpha(1.0f);
        blurRegionOne.setBlurRadius(10.0f);
        blurRegionOne.setBounds(rect);
        blurRegionOne.setCornerRadii(cornerRadius);
        Assert.assertEquals(1.0f, blurRegionOne.getAlpha(), 0.0f);
        Assert.assertEquals(10.0f, blurRegionOne.getBlurRadius(), 0.0f);
        Assert.assertEquals(rect, blurRegionOne.getBounds());
        Assert.assertArrayEquals(cornerRadius, blurRegionOne.getCornerRadii(), 0.0f);
        RoundedRectBlurRegion blurRegionTwo = blurRegionOne.copy();
        Assert.assertEquals(blurRegionTwo, blurRegionOne);
        blurRegionTwo.setCornerRadii(0.0f);
        Assert.assertArrayEquals(new float[8], blurRegionTwo.getCornerRadii(), 0.0f);
    }

    @Test
    @ApiTest(
            apis = {
                "android.view.OutlineBlurRegion#OutlineBlurRegion",
                "android.view.OutlineBlurRegion#copy",
                "android.view.OutlineBlurRegion#getAlpha",
                "android.view.OutlineBlurRegion#getBlurRadius",
                "android.view.OutlineBlurRegion#getOutline",
                "android.view.OutlineBlurRegion#setAlpha",
                "android.view.OutlineBlurRegion#setBlurRadius",
                "android.view.OutlineBlurRegion#setOutline"
            })
    @RequiresFlagsEnabled(FLAG_BLUR_OUTLINE_REGIONS)
    public void testOutlineBlurRegionAttributes() {
        Outline outline = new Outline();
        Rect rect = new Rect(0, 0, TEST_WIDTH, TEST_HEIGHT);
        outline.setRect(rect);
        OutlineBlurRegion blurRegionOne = new OutlineBlurRegion();
        blurRegionOne.setAlpha(1.0f);
        blurRegionOne.setBlurRadius(10.0f);
        blurRegionOne.setOutline(outline);
        Assert.assertEquals(1.0f, blurRegionOne.getAlpha(), 0.0f);
        Assert.assertEquals(10.0f, blurRegionOne.getBlurRadius(), 0.0f);
        Assert.assertNotNull(blurRegionOne.getOutline());
        OutlineBlurRegion blurRegionTwo = blurRegionOne.copy();
        Assert.assertEquals(blurRegionOne, blurRegionTwo);

        Path trianglePath = new Path();
        trianglePath.moveTo(TEST_WIDTH / 2.0f, 0.0f);
        trianglePath.lineTo(TEST_WIDTH, TEST_HEIGHT);
        trianglePath.lineTo(0.0f, TEST_HEIGHT);
        trianglePath.close();
        outline.setPath(trianglePath);

        blurRegionOne.setOutline(outline);
        Assert.assertNotEquals(blurRegionOne, blurRegionTwo);

        OutlineBlurRegion blurRegionThree = blurRegionOne.copy();
        Assert.assertEquals(blurRegionOne, blurRegionThree);
    }

    @Test
    @ApiTest(
            apis = {
                "android.view.SurfaceView#setBlurRegions",
                "android.view.SurfaceView#getBlurRegions"
            })
    public void surfaceViewSetBlurRegions() throws InterruptedException {
        SurfaceViewHelper helper =
                new SurfaceViewHelper(
                        (canvas, width, height) -> {
                            Assert.assertNotNull(canvas);
                            Paint redPaint = new Paint();
                            redPaint.setColor(Color.RED);
                            Paint bluePaint = new Paint();
                            bluePaint.setColor(Color.BLUE);
                            // Draw half the surface red, half blue.
                            canvas.drawRect(0.0f, 0.0f, width / 2.0f, height, bluePaint);
                            canvas.drawRect(width / 2.0f, 0.0f, width, height, redPaint);
                        });
        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo =
                    activity.enqueueRenderSpecAndWait(
                            R.layout.frame_layout, null, helper, true, false);
            assertTrue(helper.hasSurface());
            waitForScreenshottable();
            Bitmap initialScreenshot = mScreenshotter.takeScreenshot(testInfo);
            // Create a blur region that covers the entire SurfaceView.
            float[] cornerRadius = new float[8];
            int width = helper.getSurfaceView().getWidth();
            int height = helper.getSurfaceView().getHeight();
            RectF rect = new RectF(0.0f, 0.0f, width, height);
            RoundedRectBlurRegion blurRegionOne =
                    new RoundedRectBlurRegion(rect, cornerRadius, 1.0f, 10.0f);
            ArrayList<BlurRegion> blurRegions = new ArrayList<>();
            blurRegions.add(blurRegionOne);

            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView().setBlurRegions(blurRegions);
                        List<BlurRegion> currentRegions = helper.getSurfaceView().getBlurRegions();
                        Assert.assertEquals(1, currentRegions.size());
                        Assert.assertEquals(blurRegionOne, currentRegions.get(0));
                    });
            waitForScreenshottable();
            Rect blurRect = new Rect(0, 0, width, height);
            BitmapAsserter.assertBitmapIsVerified(
                    mScreenshotter.takeScreenshot(testInfo),
                    new BlurRegionVerifier(blurRect, 10, 3),
                    "");
            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView().setBlurRegions(null);
                        List<BlurRegion> currentRegions = helper.getSurfaceView().getBlurRegions();
                        Assert.assertEquals(0, currentRegions.size());
                    });

            // Verify after clearing blur regions
            waitForScreenshottable();
            BitmapAsserter.assertBitmapsAreSimilar(
                    initialScreenshot,
                    mScreenshotter.takeScreenshot(testInfo),
                    new ExactComparer(),
                    "");
        } finally {
            activity.reset();
        }
    }

    @Test
    @ApiTest(
            apis = {
                "android.view.SurfaceView#setBlurRegions",
                "android.view.SurfaceView#getBlurRegions"
            })
    public void surfaceViewSetBlurRegionsWithTranslation() throws InterruptedException {
        SurfaceViewHelper helper =
                new SurfaceViewHelper(
                        (canvas, width, height) -> {
                            Assert.assertNotNull(canvas);
                            Paint redPaint = new Paint();
                            redPaint.setColor(Color.RED);
                            Paint bluePaint = new Paint();
                            bluePaint.setColor(Color.BLUE);
                            // Draw half the surface red, half blue.
                            canvas.drawRect(0.0f, 0.0f, width / 2.0f, height, bluePaint);
                            canvas.drawRect(width / 2.0f, 0.0f, width, height, redPaint);
                        });
        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo =
                    activity.enqueueRenderSpecAndWait(
                            R.layout.frame_layout, null, helper, true, false);
            assertTrue(helper.hasSurface());
            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView()
                                .setLayoutParams(
                                        new FrameLayout.LayoutParams(TEST_WIDTH, TEST_HEIGHT / 2));
                    });
            activity.waitForRedraw();
            // Create a blur region that covers the entire surface.
            float[] cornerRadius = new float[8];
            int width = helper.getSurfaceView().getWidth();
            int height = helper.getSurfaceView().getHeight();
            RectF rect = new RectF(0.0f, 0.0f, width, height);
            RoundedRectBlurRegion blurRegionOne =
                    new RoundedRectBlurRegion(rect, cornerRadius, 1.0f, 10.0f);
            ArrayList<BlurRegion> blurRegions = new ArrayList<>();
            blurRegions.add(blurRegionOne);

            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView().setBlurRegions(blurRegions);
                    });
            waitForScreenshottable();
            Rect blurRect = new Rect(0, 0, TEST_WIDTH, TEST_HEIGHT / 2);
            BitmapAsserter.assertBitmapIsVerified(
                    mScreenshotter.takeScreenshot(testInfo),
                    new BlurRegionVerifier(blurRect, 10, 3),
                    "");

            float translationY = TEST_HEIGHT / 2;

            activity.runOnUiThread(
                    () -> {
                        // Move the SurfaceView
                        helper.getSurfaceView().setTranslationY(translationY);
                        List<BlurRegion> currentRegions = helper.getSurfaceView().getBlurRegions();
                        Assert.assertEquals(1, currentRegions.size());
                        Assert.assertEquals(blurRegionOne, currentRegions.get(0));
                    });
            waitForScreenshottable();
            blurRect = new Rect(0, TEST_HEIGHT / 2, TEST_WIDTH, TEST_HEIGHT);
            BitmapAsserter.assertBitmapIsVerified(
                    mScreenshotter.takeScreenshot(testInfo),
                    new BlurRegionVerifier(blurRect, 10, 3),
                    "");
        } finally {
            activity.reset();
        }
    }

    @Test
    @ApiTest(
            apis = {
                "android.view.SurfaceView#setBlurRegions",
                "android.view.SurfaceView#getBlurRegions"
            })
    @RequiresFlagsEnabled(FLAG_SURFACE_VIEW_SET_COMPOSITION_ORDER)
    public void surfaceViewSetBlurRegionsZOrderOnTop() throws InterruptedException {
        SurfaceViewHelper helper =
                new SurfaceViewHelper(
                        (canvas, width, height) -> {
                            Assert.assertNotNull(canvas);
                            Paint redPaint = new Paint();
                            redPaint.setColor(Color.RED);
                            Paint bluePaint = new Paint();
                            bluePaint.setColor(Color.BLUE);
                            // Draw half the surface red, half blue.
                            canvas.drawRect(0.0f, 0.0f, width / 2.0f, height, bluePaint);
                            canvas.drawRect(width / 2.0f, 0.0f, width, height, redPaint);
                        });
        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo =
                    activity.enqueueRenderSpecAndWait(
                            R.layout.frame_layout, null, helper, true, false);
            assertTrue(helper.hasSurface());
            waitForScreenshottable();
            Bitmap initialScreenshot = mScreenshotter.takeScreenshot(testInfo);

            // Create a blur region that covers the entire SurfaceView.
            float[] cornerRadius = new float[8];
            int width = helper.getSurfaceView().getWidth();
            int height = helper.getSurfaceView().getHeight();
            RectF rect = new RectF(0.0f, 0.0f, width, height);
            RoundedRectBlurRegion blurRegionOne =
                    new RoundedRectBlurRegion(rect, cornerRadius, 1.0f, 10.0f);
            ArrayList<BlurRegion> blurRegions = new ArrayList<>();
            blurRegions.add(blurRegionOne);

            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView().setCompositionOrder(1);
                        helper.getSurfaceView().setBlurRegions(blurRegions);
                        List<BlurRegion> currentRegions = helper.getSurfaceView().getBlurRegions();
                        Assert.assertEquals(1, currentRegions.size());
                        Assert.assertEquals(blurRegionOne, currentRegions.get(0));
                    });
            waitForScreenshottable();
            Rect blurRect = new Rect(0, 0, width, height);
            BitmapAsserter.assertBitmapIsVerified(
                    mScreenshotter.takeScreenshot(testInfo),
                    new BlurRegionVerifier(blurRect, 10, 3),
                    "");

            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView().setBlurRegions(null);
                    });

            // Verify after clearing blur regions
            waitForScreenshottable();
            BitmapAsserter.assertBitmapsAreSimilar(
                    initialScreenshot,
                    mScreenshotter.takeScreenshot(testInfo),
                    new ExactComparer(),
                    "");
        } finally {
            activity.reset();
        }
    }

    @Test
    @ApiTest(
            apis = {
                "android.view.SurfaceView#setBlurRegions",
                "android.view.SurfaceView#getBlurRegions"
            })
    public void surfaceViewSetBlurRegionsOnFixedSize() throws InterruptedException {
        SurfaceViewHelper helper =
                new SurfaceViewHelper(
                        (canvas, width, height) -> {
                            Assert.assertNotNull(canvas);
                            Paint redPaint = new Paint();
                            redPaint.setColor(Color.RED);
                            Paint bluePaint = new Paint();
                            bluePaint.setColor(Color.BLUE);
                            // Draw half the surface red, half blue.
                            canvas.drawRect(
                                    0.0f,
                                    0.0f,
                                    canvas.getWidth() / 2.0f,
                                    canvas.getHeight(),
                                    bluePaint);
                            canvas.drawRect(
                                    canvas.getWidth() / 2.0f,
                                    0.0f,
                                    canvas.getWidth(),
                                    canvas.getHeight(),
                                    redPaint);
                        }) {
                    @Override
                    public void surfaceCreated(SurfaceHolder holder) {
                        super.surfaceCreated(holder);
                        holder.setFixedSize(TEST_WIDTH / 2, TEST_HEIGHT / 2);
                    }
                };
        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo =
                    activity.enqueueRenderSpecAndWait(
                            R.layout.frame_layout, null, helper, true, false);
            assertTrue(helper.hasSurface());
            waitForScreenshottable();
            Bitmap initialScreenshot = mScreenshotter.takeScreenshot(testInfo);

            // Create a blur region that covers the entire SurfaceView.
            float[] cornerRadius = new float[8];
            int width = helper.getSurfaceView().getWidth();
            int height = helper.getSurfaceView().getHeight();
            RectF rect = new RectF(0.0f, 0.0f, width, height);
            RoundedRectBlurRegion blurRegionOne =
                    new RoundedRectBlurRegion(rect, cornerRadius, 1.0f, 10.0f);
            ArrayList<BlurRegion> blurRegions = new ArrayList<>();
            blurRegions.add(blurRegionOne);

            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView().setBlurRegions(blurRegions);
                        List<BlurRegion> currentRegions = helper.getSurfaceView().getBlurRegions();
                        Assert.assertEquals(1, currentRegions.size());
                        Assert.assertEquals(blurRegionOne, currentRegions.get(0));
                    });
            waitForScreenshottable();
            Rect blurRect = new Rect(0, 0, width, height);
            BitmapAsserter.assertBitmapIsVerified(
                    mScreenshotter.takeScreenshot(testInfo),
                    new BlurRegionVerifier(blurRect, 10, 3),
                    "");

            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView().setBlurRegions(null);
                    });

            // Verify after clearing blur regions
            waitForScreenshottable();
            BitmapAsserter.assertBitmapsAreSimilar(
                    initialScreenshot,
                    mScreenshotter.takeScreenshot(testInfo),
                    new ExactComparer(),
                    "");
        } finally {
            activity.reset();
        }
    }

    @Test
    @ApiTest(
            apis = {
                "android.view.SurfaceView#setBlurRegions",
                "android.view.SurfaceView#getBlurRegions"
            })
    @RequiresFlagsEnabled(FLAG_BLUR_OUTLINE_REGIONS)
    public void surfaceViewSetOutlineBlurRegions() throws InterruptedException {
        SurfaceViewHelper helper =
                new SurfaceViewHelper(
                        (canvas, width, height) -> {
                            Assert.assertNotNull(canvas);
                            Paint redPaint = new Paint();
                            redPaint.setColor(Color.RED);
                            Paint bluePaint = new Paint();
                            bluePaint.setColor(Color.BLUE);
                            // Draw left half blue, right half red.
                            canvas.drawRect(0.0f, 0.0f, width / 2.0f, height, bluePaint);
                            canvas.drawRect(width / 2.0f, 0.0f, width, height, redPaint);
                        });
        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo =
                    activity.enqueueRenderSpecAndWait(
                            R.layout.frame_layout, null, helper, true, false);
            assertTrue(helper.hasSurface());
            waitForScreenshottable();
            Bitmap initialScreenshot = mScreenshotter.takeScreenshot(testInfo);

            int width = helper.getSurfaceView().getWidth();
            int height = helper.getSurfaceView().getHeight();
            float centerX = width / 2.0f;
            float centerY = height / 2.0f;
            float radius = 20.0f;
            float blurRadius = 10.0f;

            // Create an arbitrary polygon (triangle) outline positioned in the center to test
            // arbitrary path blurring,
            Outline outline = new Outline();
            Path trianglePath = new Path();
            trianglePath.moveTo(centerX, centerY - radius);
            trianglePath.lineTo(centerX + radius, centerY + radius);
            trianglePath.lineTo(centerX - radius, centerY + radius);
            trianglePath.close();
            outline.setPath(trianglePath);

            OutlineBlurRegion blurRegionOne = new OutlineBlurRegion(outline, 1.0f, blurRadius);
            ArrayList<BlurRegion> blurRegions = new ArrayList<>();
            blurRegions.add(blurRegionOne);

            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView().setBlurRegions(blurRegions);
                        List<BlurRegion> currentRegions = helper.getSurfaceView().getBlurRegions();
                        Assert.assertEquals(1, currentRegions.size());
                    });
            waitForScreenshottable();

            // Calculate an inner rectangle completely enclosed inside the triangular outline.
            int innerRectOffset = (int) (radius * 0.3f);
            Rect innerRect =
                    new Rect(
                            (int) (centerX - innerRectOffset),
                            (int) (centerY + radius * 0.2f - innerRectOffset),
                            (int) (centerX + innerRectOffset),
                            (int) (centerY + radius * 0.2f + innerRectOffset));

            // Verify the blurred region using BlurRegionVerifier on the inner rectangle.
            Bitmap blurredScreenshot = mScreenshotter.takeScreenshot(testInfo);
            BitmapAsserter.assertBitmapIsVerified(
                    blurredScreenshot, new BlurRegionVerifier(innerRect, 10, 3), "");

            // Verify that regions outside the centered blur triangle retain their original colors.
            int offset = 10;
            Assert.assertEquals(Color.BLUE, blurredScreenshot.getPixel(offset, offset));
            Assert.assertEquals(Color.RED, blurredScreenshot.getPixel(TEST_WIDTH - offset, offset));

            activity.runOnUiThread(
                    () -> {
                        helper.getSurfaceView().setBlurRegions(null);
                        List<BlurRegion> currentRegions = helper.getSurfaceView().getBlurRegions();
                        Assert.assertEquals(0, currentRegions.size());
                    });

            // Verify after clearing blur regions.
            waitForScreenshottable();
            BitmapAsserter.assertBitmapsAreSimilar(
                    initialScreenshot,
                    mScreenshotter.takeScreenshot(testInfo),
                    new ExactComparer(),
                    "");
        } finally {
            activity.reset();
        }
    }

    // Regression test for b/269113414
    @Test
    public void surfaceViewOffscreenDoesNotPeekThrough() throws InterruptedException {

        // Add a shared latch which will fire after both callbacks are complete.
        CountDownLatch latch = new CountDownLatch(2);
        sGreenCanvasCallback.setFence(latch);
        sRedCanvasCallback.setFence(latch);

        DrawActivity activity = getActivity();

        SurfaceView surfaceViewRed = new SurfaceView(activity);
        surfaceViewRed.getHolder().addCallback(sRedCanvasCallback);
        SurfaceView surfaceViewGreen = new SurfaceView(activity);
        surfaceViewGreen.setZOrderMediaOverlay(true);
        surfaceViewGreen.getHolder().addCallback(sGreenCanvasCallback);

        int width = activity.getWindow().getDecorView().getWidth();
        int height = activity.getWindow().getDecorView().getHeight();

        ViewInitializer initializer = (View view) -> {
            FrameLayout root = view.findViewById(R.id.frame_layout);
            root.addView(surfaceViewRed, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));

            root.addView(surfaceViewGreen, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        };

        try {
            TestPositionInfo testInfo = activity.enqueueRenderSpecAndWait(
                    R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));

            // Layout the SurfaceView way offscreen which would cause it to get quick rejected.
            WidgetTestUtils.runOnMainAndDrawSync(surfaceViewGreen, () -> {
                surfaceViewGreen.layout(
                        width * 2,
                        height * 2,
                        width * 2 + TEST_WIDTH,
                        height * 2 + TEST_HEIGHT);
            });
            waitForScreenshottable();
            Bitmap screenshot = mScreenshotter.takeScreenshot(testInfo);
            BitmapAsserter.assertBitmapIsVerified(
                    screenshot,
                    new ColorVerifier(Color.RED, 0),
                    "Verifying red SurfaceControl");
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewRespectsClipBounds() throws InterruptedException {
        Rect clipRect = new Rect(20, 20, 70, 70);
        CountDownLatch latch = new CountDownLatch(1);
        sRedCanvasCallback.setFence(latch);
        ViewInitializer initializer = (View view) -> {
            FrameLayout root = view.findViewById(R.id.frame_layout);
            root.setBackgroundColor(Color.GREEN);
            SurfaceView surfaceView = new SurfaceView(view.getContext());
            surfaceView.setZOrderOnTop(true);
            surfaceView.setClipBounds(clipRect);
            surfaceView.getHolder().addCallback(sRedCanvasCallback);
            root.addView(surfaceView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        };

        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo = activity.enqueueRenderSpecAndWait(
                    R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));

            waitForScreenshottable();
            Bitmap screenshot = mScreenshotter.takeScreenshot(testInfo);
            BitmapAsserter.assertBitmapIsVerified(
                    screenshot,
                    new RectVerifier(Color.GREEN, Color.RED, clipRect),
                    "Verifying red clipped SurfaceView");
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewRespectsParentClipBounds() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        sRedCanvasCallback.setFence(latch);
        ViewInitializer initializer = (View view) -> {
            FrameLayout root = view.findViewById(R.id.frame_layout);
            root.setBackgroundColor(Color.GREEN);
            SurfaceView surfaceView = new SurfaceView(view.getContext());
            surfaceView.setZOrderOnTop(true);
            surfaceView.getHolder().addCallback(sRedCanvasCallback);
            surfaceView.setTranslationX(20);
            surfaceView.setTranslationY(30);
            root.addView(surfaceView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        };

        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo = activity.enqueueRenderSpecAndWait(
                    R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));


            waitForScreenshottable();
            Bitmap screenshot = mScreenshotter.takeScreenshot(testInfo);
            BitmapAsserter.assertBitmapIsVerified(
                    screenshot,
                    new RectVerifier(Color.GREEN, Color.RED,
                            new Rect(20, 30, TEST_WIDTH, TEST_HEIGHT)),
                    "Verifying red clipped SurfaceView");
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewDisabledClip() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        sRedCanvasCallback.setFence(latch);
        ViewInitializer initializer = (View view) -> {
            FrameLayout root = view.findViewById(R.id.frame_layout);
            root.setBackgroundColor(Color.GREEN);
            SurfaceView surfaceView = new SurfaceView(view.getContext());
            surfaceView.setZOrderOnTop(true);
            root.setClipChildren(false);
            surfaceView.getHolder().addCallback(sRedCanvasCallback);
            root.addView(surfaceView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        };

        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo = activity.enqueueRenderSpecAndWait(
                    R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));


            waitForScreenshottable();
            Bitmap screenshot = mScreenshotter.takeScreenshot(testInfo);
            BitmapAsserter.assertBitmapIsVerified(
                    screenshot,
                    new ColorVerifier(Color.RED),
                    "Verifying unclipped SurfaceView");
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewScaledClipZAbove() throws InterruptedException {
        Rect clipRect = new Rect(21, 20, 60, 60);
        CountDownLatch latch = new CountDownLatch(1);
        sRedCanvasCallback.setFence(latch);
        ViewInitializer initializer = (View view) -> {
            FrameLayout root = view.findViewById(R.id.frame_layout);
            root.setBackgroundColor(Color.GREEN);
            SurfaceView surfaceView = new SurfaceView(view.getContext());
            surfaceView.setZOrderOnTop(true);
            surfaceView.setClipBounds(clipRect);
            surfaceView.getHolder().setFixedSize(30, 250);
            surfaceView.getHolder().addCallback(sRedCanvasCallback);
            root.addView(surfaceView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        };

        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo = activity.enqueueRenderSpecAndWait(
                    R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));


            waitForScreenshottable();
            Bitmap screenshot = mScreenshotter.takeScreenshot(testInfo);
            BitmapAsserter.assertBitmapIsVerified(
                    screenshot,
                    new RectVerifier(Color.GREEN, Color.RED, clipRect),
                    "Verifying red clipped SurfaceView");
        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewScaledClipZBelow() throws InterruptedException {
        Rect clipRect = new Rect(20, 20, 60, 60);
        CountDownLatch latch = new CountDownLatch(1);
        sRedCanvasCallback.setFence(latch);
        ViewInitializer initializer = (View view) -> {
            FrameLayout root = view.findViewById(R.id.frame_layout);
            root.setBackgroundColor(Color.GREEN);
            SurfaceView surfaceView = new SurfaceView(view.getContext());
            surfaceView.setZOrderOnTop(false);
            surfaceView.setClipBounds(clipRect);
            surfaceView.getHolder().setFixedSize(30, 250);
            surfaceView.getHolder().addCallback(sRedCanvasCallback);
            root.addView(surfaceView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        };

        DrawActivity activity = getActivity();
        try {
            TestPositionInfo testInfo = activity.enqueueRenderSpecAndWait(
                    R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));


            waitForScreenshottable();
            Bitmap screenshot = mScreenshotter.takeScreenshot(testInfo);
            BitmapAsserter.assertBitmapIsVerified(
                    screenshot,
                    new RectVerifier(Color.GREEN, Color.RED, clipRect),
                    "Verifying red clipped SurfaceView");
        } finally {
            activity.reset();
        }
    }

    private static class SurfaceViewHolder implements ViewInitializer {
        private SurfaceView mSurfaceView;
        private final DrawCallback mCallback;

        SurfaceViewHolder(DrawCallback callback) {
            mCallback = callback;
        }
        public void initializeView(View view) {
            FrameLayout root = (FrameLayout) view.findViewById(R.id.frame_layout);
            mSurfaceView = new SurfaceView(view.getContext());
            mSurfaceView.getHolder().addCallback(mCallback);

            root.addView(mSurfaceView, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        }
        SurfaceView getSurfaceView() {
            return mSurfaceView;
        }
    }

    private float getStableHdrSdrRatio(Display display) {
        float ratio = -1f;
        float incomingRatio = display.getHdrSdrRatio();
        long startMillis = SystemClock.uptimeMillis();
        try {
            do {
                ratio = incomingRatio;
                TimeUnit.MILLISECONDS.sleep(500);
                incomingRatio = display.getHdrSdrRatio();
                // Bail if the ratio settled or if it's been way too long.
            } while (Math.abs(ratio - incomingRatio) > 0.01
                    && SystemClock.uptimeMillis() - startMillis < 10000);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        return ratio;
    }

    @Test
    public void surfaceViewDesiredHdrHeadroom() throws InterruptedException {
        Assume.assumeTrue(Flags.limitedHdr());

        CountDownLatch latch = new CountDownLatch(1);
        DrawCallback callback = makeHardwareBufferRendererCallback(
                Color.GREEN, DataSpace.DATASPACE_BT2020_HLG);
        callback.setFence(latch);

        SurfaceViewHolder initializer = new SurfaceViewHolder(callback);

        DrawActivity activity = getActivity();

        try {
            TestPositionInfo testInfo = activity.enqueueRenderSpecAndWait(
                    R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));
            waitForScreenshottable();

            SurfaceView surfaceView = initializer.getSurfaceView();

            getInstrumentation().runOnMainSync(() -> {
                // Boundary conditions should throw
                assertThrows(IllegalArgumentException.class,
                        () -> surfaceView.setDesiredHdrHeadroom(0.5f));
                assertThrows(IllegalArgumentException.class,
                        () -> surfaceView.setDesiredHdrHeadroom(-1f));
                assertThrows(IllegalArgumentException.class,
                        () -> surfaceView.setDesiredHdrHeadroom(Float.NaN));
                assertThrows(IllegalArgumentException.class,
                        () -> surfaceView.setDesiredHdrHeadroom(1000000f));
            });

            Display display = activity.getDisplay();

            if (display.isHdrSdrRatioAvailable()) {
                float ratio = getStableHdrSdrRatio(display);
                // cut the headroom in half, wait for it to settle, then check that we're
                // upper-bounded. Only do that if we have some headroom to slice in half,
                // since otherwise we're not testing much
                Assume.assumeTrue(ratio > 1.02f);
                float newRatio = 1.f + (ratio - 1.f) / 2;
                getInstrumentation().runOnMainSync(() -> {
                    surfaceView.setDesiredHdrHeadroom(newRatio);
                });
                assertTrue("Headroom restriction is not respected",
                        getStableHdrSdrRatio(display) <= (newRatio + 0.01));
                getInstrumentation().runOnMainSync(() -> {
                    surfaceView.setDesiredHdrHeadroom(0.f);
                });
                assertTrue("Removed headroom restriction is not respected",
                        getStableHdrSdrRatio(display) > newRatio);
            }

        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewDesiredHdrHeadroomPreservesWithReconfiguration() throws InterruptedException {
        Assume.assumeTrue(Flags.limitedHdr());

        CountDownLatch latch = new CountDownLatch(1);
        DrawCallback callback = makeHardwareBufferRendererCallback(
                Color.GREEN, DataSpace.DATASPACE_BT2020_HLG);
        callback.setFence(latch);

        SurfaceViewHolder initializer = new SurfaceViewHolder(callback);

        DrawActivity activity = getActivity();

        try {
            TestPositionInfo testInfo = activity.enqueueRenderSpecAndWait(
                    R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));
            waitForScreenshottable();

            SurfaceView surfaceView = initializer.getSurfaceView();
            surfaceView.setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_VISIBILITY);
            Display display = activity.getDisplay();

            if (display.isHdrSdrRatioAvailable()) {
                float ratio = getStableHdrSdrRatio(display);
                // cut the headroom in half, wait for it to settle, then check that we're
                // upper-bounded. Only do that if we have some headroom to slice in half,
                // since otherwise we're not testing much
                Assume.assumeTrue(ratio > 1.02f);
                float newRatio = 1.f + (ratio - 1.f) / 2;
                getInstrumentation().runOnMainSync(() -> {
                    surfaceView.setDesiredHdrHeadroom(newRatio);
                });
                assertTrue("Headroom restriction is not respected",
                        getStableHdrSdrRatio(display) <= (newRatio + 0.01));
                getInstrumentation().runOnMainSync(() -> {
                    surfaceView.setVisibility(View.INVISIBLE);
                    surfaceView.setVisibility(View.VISIBLE);
                });
                assertTrue("Headroom restriction got removed",
                        getStableHdrSdrRatio(display) <= (newRatio + 0.01));
            }

        } finally {
            activity.reset();
        }
    }

    @Test
    public void surfaceViewThrottlesHLGHeadroom() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        DrawCallback callback =
                makeHardwareBufferRendererCallback(Color.GREEN, DataSpace.DATASPACE_BT2020_HLG);
        callback.setFence(latch);

        SurfaceViewHolder initializer = new SurfaceViewHolder(callback);

        DrawActivity activity = getActivity();

        try {
            TestPositionInfo testInfo =
                    activity.enqueueRenderSpecAndWait(
                            R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));
            waitForScreenshottable();

            SurfaceView surfaceView = initializer.getSurfaceView();
            Display display = activity.getDisplay();

            Assume.assumeTrue(display.isHdrSdrRatioAvailable());

            // Sample a few brightnesses
            float[] screenBrightnesses = {0.01f, 1.0f, 0.75f, 0.5f, 0.25f, -1f};

            for (float brightness : screenBrightnesses) {
                activity.getWindow().getAttributes().screenBrightness = brightness;
                // Wait for the screenBrightness to be picked up by VRI
                WidgetTestUtils.runOnMainAndDrawSync(surfaceView, () -> {});
                float headroom = getStableHdrSdrRatio(display);
                assertTrue(
                        "Headroom is too high for HLG at brightness: " + brightness,
                        headroom < 4.927f);
            }
        } finally {
            activity.reset();
        }
    }

    @Test
    public void testSurfaceViewDesiredHdrHeadroomClampsChildren() throws InterruptedException {
        Assume.assumeTrue(Flags.limitedHdr());

        CountDownLatch latch = new CountDownLatch(1);
        SurfaceViewHolder initializer =
                new SurfaceViewHolder(new DrawCallback((holder, w, h) -> latch.countDown()));

        DrawActivity activity = getActivity();

        try {
            TestPositionInfo testInfo =
                    activity.enqueueRenderSpecAndWait(
                            R.layout.frame_layout, null, initializer, true, false);
            assertTrue(latch.await(5, TimeUnit.SECONDS));

            SurfaceView surfaceView = initializer.getSurfaceView();
            Display display = activity.getDisplay();

            if (display.isHdrSdrRatioAvailable()) {
                SurfaceControl childSc =
                        new SurfaceControl.Builder()
                                .setName("HLG Child")
                                .setParent(surfaceView.getSurfaceControl())
                                .setBufferSize(100, 100)
                                .setFormat(HardwareBuffer.RGBA_8888)
                                .build();

                HardwareBuffer buffer =
                        HardwareBuffer.create(
                                100,
                                100,
                                HardwareBuffer.RGBA_8888,
                                1,
                                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
                                        | HardwareBuffer.USAGE_COMPOSER_OVERLAY
                                        | HardwareBuffer.USAGE_GPU_COLOR_OUTPUT);

                HardwareBufferRenderer renderer = new HardwareBufferRenderer(buffer);
                RenderNode node = new RenderNode("content");
                node.setPosition(0, 0, 100, 100);
                Canvas canvas = node.beginRecording();
                canvas.drawColor(Color.WHITE);
                node.endRecording();
                renderer.setContentRoot(node);
                CountDownLatch drawLatch = new CountDownLatch(1);
                renderer.obtainRenderRequest().draw(Runnable::run, result -> drawLatch.countDown());
                assertTrue(drawLatch.await(5, TimeUnit.SECONDS));

                new SurfaceControl.Transaction()
                        .setBuffer(childSc, buffer)
                        .setDataSpace(childSc, DataSpace.DATASPACE_BT2020_HLG)
                        .setVisibility(childSc, true)
                        .apply();

                float ratio = getStableHdrSdrRatio(display);
                Assume.assumeTrue(
                        "Device does not have enough headroom currently to test this",
                        ratio > 1.02f);

                float limitRatio = 1.f + (ratio - 1.f) / 2;
                getInstrumentation()
                        .runOnMainSync(
                                () -> {
                                    surfaceView.setDesiredHdrHeadroom(limitRatio);
                                });

                float clampedRatio = getStableHdrSdrRatio(display);
                assertTrue(
                        "Headroom " + clampedRatio + " should be clamped to limit " + limitRatio,
                        clampedRatio <= (limitRatio + 0.01f));

                // Cleanup
                new SurfaceControl.Transaction().reparent(childSc, null).apply();
                childSc.release();
                buffer.close();
            }
        } finally {
            activity.reset();
        }
    }

    @Test
    public void testSurfaceViewRotatedClip() {
        Assume.assumeTrue(Flags.rotatedClipWorkaroundSurfaceviews());

        CountDownLatch latch = new CountDownLatch(1);
        sGreenCanvasCallback.setFence(latch);
        ViewInitializer initializer =
                new ViewInitializer() {
                    @Override
                    public void initializeView(View view) {
                        FrameLayout root = (FrameLayout) view.findViewById(R.id.frame_layout);
                        root.setBackgroundColor(Color.WHITE);

                        // Create a clipping container that clips the bottom half of the 90x90 area
                        FrameLayout clipContainer = new FrameLayout(view.getContext());
                        clipContainer.setClipChildren(true);
                        root.addView(
                                clipContainer,
                                new FrameLayout.LayoutParams(90, 45, Gravity.START | Gravity.TOP));

                        // Create a rotated container inside the clipping container
                        FrameLayout rotatedContainer = new FrameLayout(view.getContext());
                        rotatedContainer.setPivotX(0);
                        rotatedContainer.setPivotY(0);
                        rotatedContainer.setRotation(90);
                        rotatedContainer.setTranslationX(90);
                        clipContainer.addView(
                                rotatedContainer, new FrameLayout.LayoutParams(90, 90));

                        // Add the SurfaceView inside the rotated container
                        SurfaceView surfaceView = new SurfaceView(view.getContext());
                        surfaceView.getHolder().addCallback(sGreenCanvasCallback);
                        rotatedContainer.addView(surfaceView, new FrameLayout.LayoutParams(90, 90));
                    }
                };
        createTest()
                .addLayout(R.layout.frame_layout, initializer, true, latch)
                .withScreenshotter(mScreenshotter)
                .runWithVerifier(
                        new RectVerifier(Color.WHITE, Color.GREEN, new Rect(0, 0, 90, 45)));
    }
}
