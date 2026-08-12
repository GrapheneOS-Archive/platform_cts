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

package android.view.surfacecontrol.cts;

import static android.server.wm.ActivityManagerTestBase.createFullscreenActivityScenarioRule;
import static android.server.wm.BuildUtils.HW_TIMEOUT_MULTIPLIER;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Binder;
import android.os.SystemClock;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.CtsWindowInfoUtils;
import android.util.Log;
import android.view.SurfaceControl;
import android.view.SurfaceControlViewHost;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.window.TrustedPresentationThresholds;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.rules.ActivityScenarioRule;

import com.android.window.flags.Flags;

import junit.framework.Assert;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestName;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

@Presubmit
public class TrustedPresentationListenerTest {
    private static final String TAG = "TrustedPresentationListenerTest";
    private static final int STABILITY_REQUIREMENT_MS = 500;
    private static final long WAIT_TIME_MS = HW_TIMEOUT_MULTIPLIER * 4000L;

    private static final float FRACTION_VISIBLE = 0.1f;


    private TrustedPresentationThresholds mThresholds = new TrustedPresentationThresholds(
            1 /* minAlpha */, FRACTION_VISIBLE, STABILITY_REQUIREMENT_MS);

    @Rule
    public TestName mName = new TestName();

    @Rule
    public ActivityScenarioRule<TestActivity> mActivityRule = createFullscreenActivityScenarioRule(
            TestActivity.class);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    private TestActivity mActivity;

    private SurfaceControlViewHost.SurfacePackage mSurfacePackage = null;

    @Before
    public void setup() {
        mActivityRule.getScenario().onActivity(activity -> mActivity = activity);
        mDefaultListener = new Listener(1);
    }

    @After
    public void tearDown() {
        if (mSurfacePackage != null) {
            new SurfaceControl.Transaction()
                    .reparent(mSurfacePackage.getSurfaceControl(), null).apply();
            mSurfacePackage.release();
        }
    }

    private class Listener implements Consumer<Boolean> {
        CountDownLatch mReceivedResultsLatch;
        final List<Boolean> mResults = Collections.synchronizedList(new ArrayList<>());

        Listener(int numExpectedResults) {
            mReceivedResultsLatch = new CountDownLatch(numExpectedResults);
        }

        @Override
        public void accept(Boolean inTrustedPresentationState) {
            Log.d(TAG, "onTrustedPresentationChanged " + inTrustedPresentationState);
            mResults.add(inTrustedPresentationState);
            mReceivedResultsLatch.countDown();
        }

        void waitForResults() {
            if (!TrustedPresentationListenerTest.wait(mReceivedResultsLatch, WAIT_TIME_MS)) {
                try {
                    CtsWindowInfoUtils.dumpWindowsOnScreen(TAG, "test " + mName.getMethodName());
                } catch (InterruptedException e) {
                    Log.d(TAG, "Couldn't dump windows", e);
                }
                Assert.fail(
                        "Timed out waiting for results mReceivedResultsLatch.count="
                                + mReceivedResultsLatch.getCount()
                                + " mResults="
                                + mResults);
            }
        }
    }

    private Listener mDefaultListener;

    @Test
    public void testAddTrustedPresentationListenerOnWindow() {
        WindowManager windowManager = mActivity.getSystemService(WindowManager.class);
        windowManager.registerTrustedPresentationListener(
                mActivity.getWindow().getDecorView().getWindowToken(), mThresholds, Runnable::run,
                mDefaultListener);
        assertResults(mDefaultListener, List.of(true));
    }

    @Test
    public void testRemoveTrustedPresentationListenerOnWindow() throws InterruptedException {
        WindowManager windowManager = mActivity.getSystemService(WindowManager.class);
        windowManager.registerTrustedPresentationListener(
                mActivity.getWindow().getDecorView().getWindowToken(), mThresholds, Runnable::run,
                mDefaultListener);
        assertResults(mDefaultListener, List.of(true));
        // reset the latch
        mDefaultListener.mReceivedResultsLatch = new CountDownLatch(1);

        windowManager.unregisterTrustedPresentationListener(mDefaultListener);
        // Ensure we waited the full time and never received a notify on the result from the
        // callback.
        assertFalse(
                "Should never have received a callback",
                wait(mDefaultListener.mReceivedResultsLatch, WAIT_TIME_MS));
        // Ensure we waited the full time and never received a notify on the result from the
        // callback.
        // results shouldn't have changed.
        assertEquals(mDefaultListener.mResults, List.of(true));
    }

    @Test
    public void testRemovingUnknownListenerIsANoop() {
        WindowManager windowManager = mActivity.getSystemService(WindowManager.class);
        assertNotNull(windowManager);
        windowManager.unregisterTrustedPresentationListener(mDefaultListener);
    }

    @Test
    public void testAddDuplicateListenerUpdatesThresholds() throws InterruptedException {
        Binder nonExistentWindow = new Binder();
        WindowManager windowManager = mActivity.getSystemService(WindowManager.class);
        windowManager.registerTrustedPresentationListener(
                nonExistentWindow, mThresholds,
                Runnable::run, mDefaultListener);

        // Ensure we waited the full time and never received a notify on the result from the
        // callback.
        assertFalse(
                "Should never have received a callback",
                wait(mDefaultListener.mReceivedResultsLatch, WAIT_TIME_MS));

        windowManager.registerTrustedPresentationListener(
                mActivity.getWindow().getDecorView().getWindowToken(), mThresholds,
                Runnable::run, mDefaultListener);
        assertResults(mDefaultListener, List.of(true));
    }

    @Test
    public void testAddDuplicateThresholds() {
        var listener1 = new Listener(1 /*numExpectedResults*/);
        WindowManager windowManager = mActivity.getSystemService(WindowManager.class);
        windowManager.registerTrustedPresentationListener(
                mActivity.getWindow().getDecorView().getWindowToken(),
                mThresholds,
                Runnable::run,
                listener1);

        var listener2 = new Listener(1 /*numExpectedResults*/);
        windowManager.registerTrustedPresentationListener(
                mActivity.getWindow().getDecorView().getWindowToken(),
                mThresholds,
                Runnable::run,
                listener2);

        assertResults(listener1, List.of(true));
        assertResults(listener2, List.of(true));
    }

    private void waitForViewAttach(View view) {
        final CountDownLatch viewAttached = new CountDownLatch(1);
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                viewAttached.countDown();
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {

            }
        });
        try {
            viewAttached.await(2000, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        if (!wait(viewAttached, 2000 /* waitTimeMs */)) {
            fail("Couldn't attach view=" + view);
        }
    }

    @Test
    public void testAddListenerToScvh() {
        WindowManager windowManager = mActivity.getSystemService(WindowManager.class);
        var hostSurfaceView = new SurfaceView(mActivity);
        hostSurfaceView.setZOrderOnTop(true);
        var embeddedView = new View(mActivity);
        embeddedView.setBackgroundColor(Color.GREEN);
        mActivityRule.getScenario().onActivity(activity -> {
            activity.setContentView(hostSurfaceView);
            var scvh = new SurfaceControlViewHost(mActivity, mActivity.getDisplay(),
                    hostSurfaceView.getHostToken());
            mSurfacePackage = scvh.getSurfacePackage();
            scvh.setView(embeddedView, mActivity.getWindow().getDecorView().getWidth(),
                    mActivity.getWindow().getDecorView().getHeight());
            hostSurfaceView.setChildSurfacePackage(mSurfacePackage);
        });

        waitForViewAttach(embeddedView);
        windowManager.registerTrustedPresentationListener(
                embeddedView.getWindowToken(), mThresholds, Runnable::run, mDefaultListener);

        assertResults(mDefaultListener, List.of(true));
    }

    @Test
    public void testTrustedPresentationThresholdGetters() {
        float alpha = 0.5f;
        float fractionRendered = 0.9f;
        int stabilityRequirementMs = 20;
        TrustedPresentationThresholds thresholds = new TrustedPresentationThresholds(alpha,
                fractionRendered, stabilityRequirementMs);
        Assert.assertEquals(alpha, thresholds.getMinAlpha());
        Assert.assertEquals(fractionRendered, thresholds.getMinFractionRendered());
        Assert.assertEquals(stabilityRequirementMs, thresholds.getStabilityRequirementMillis());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_TRUSTED_PRESENTATION_STRICT_OCCLUSION)
    public void testTrustedPresentationThresholdGetters_defaultMode() {
        float alpha = 0.5f;
        float fractionRendered = 0.9f;
        int stabilityRequirementMs = 20;
        TrustedPresentationThresholds thresholds =
                new TrustedPresentationThresholds(alpha, fractionRendered, stabilityRequirementMs);
        Assert.assertEquals(
                TrustedPresentationThresholds.SIGNAL_MODE_TRUSTED_PRESENTATION,
                thresholds.getSignalMode());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_TRUSTED_PRESENTATION_STRICT_OCCLUSION)
    public void testTrustedPresentationThresholdGetters_strictMode() {
        float alpha = 0.5f;
        float fractionRendered = 0.9f;
        int stabilityRequirementMs = 20;
        TrustedPresentationThresholds thresholds =
                new TrustedPresentationThresholds(
                        alpha,
                        fractionRendered,
                        stabilityRequirementMs,
                        TrustedPresentationThresholds.SIGNAL_MODE_STRICT_OCCLUSION);
        Assert.assertEquals(alpha, thresholds.getMinAlpha());
        Assert.assertEquals(fractionRendered, thresholds.getMinFractionRendered());
        Assert.assertEquals(stabilityRequirementMs, thresholds.getStabilityRequirementMillis());
        Assert.assertEquals(
                TrustedPresentationThresholds.SIGNAL_MODE_STRICT_OCCLUSION,
                thresholds.getSignalMode());
    }

    @Test
    public void testEquals() {
        float alpha = 0.5f;
        float fractionRendered = 0.9f;
        int stabilityRequirementMs = 20;
        TrustedPresentationThresholds thresholdsA = new TrustedPresentationThresholds(alpha,
                fractionRendered, stabilityRequirementMs);
        TrustedPresentationThresholds thresholdsB =
                new TrustedPresentationThresholds(alpha, fractionRendered, stabilityRequirementMs);
        Assert.assertEquals(thresholdsA, thresholdsB);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_TRUSTED_PRESENTATION_STRICT_OCCLUSION)
    public void testEquals_strictMode() {
        float alpha = 0.5f;
        float fractionRendered = 0.9f;
        int stabilityRequirementMs = 20;
        TrustedPresentationThresholds thresholdsA =
                new TrustedPresentationThresholds(
                        alpha,
                        fractionRendered,
                        stabilityRequirementMs,
                        TrustedPresentationThresholds.SIGNAL_MODE_STRICT_OCCLUSION);
        TrustedPresentationThresholds thresholdsB =
                new TrustedPresentationThresholds(
                        alpha,
                        fractionRendered,
                        stabilityRequirementMs,
                        TrustedPresentationThresholds.SIGNAL_MODE_STRICT_OCCLUSION);
        Assert.assertEquals(thresholdsA, thresholdsB);

        TrustedPresentationThresholds thresholdsC =
                new TrustedPresentationThresholds(
                        alpha,
                        fractionRendered,
                        stabilityRequirementMs,
                        TrustedPresentationThresholds.SIGNAL_MODE_TRUSTED_PRESENTATION);
        Assert.assertFalse(thresholdsA.equals(thresholdsC));
    }

    @Test
    public void testInvisibleWindowsDoesNotOcclude() {
        WindowManager windowManager = mActivity.getSystemService(WindowManager.class);
        var hostSurfaceView = new SurfaceView(mActivity);
        hostSurfaceView.setZOrderOnTop(true);
        var embeddedView = new View(mActivity);
        embeddedView.setBackgroundColor(Color.GREEN);
        mActivityRule
                .getScenario()
                .onActivity(
                        activity -> {
                            activity.setContentView(hostSurfaceView);
                            var scvh =
                                    new SurfaceControlViewHost(
                                            mActivity,
                                            mActivity.getDisplay(),
                                            hostSurfaceView.getHostToken());
                            mSurfacePackage = scvh.getSurfacePackage();
                            scvh.setView(
                                    embeddedView,
                                    mActivity.getWindow().getDecorView().getWidth(),
                                    mActivity.getWindow().getDecorView().getHeight());
                            hostSurfaceView.setChildSurfacePackage(mSurfacePackage);
                        });

        waitForViewAttach(embeddedView);
        Log.d(TAG, "Embedded window added");

        // at this point the main window should be occluded.

        // make the occluding surface invisible
        new SurfaceControl.Transaction().setAlpha(mSurfacePackage.getSurfaceControl(), 0f).apply();

        var listener = new Listener(1 /*numExpectedResults*/);
        windowManager.registerTrustedPresentationListener(
                mActivity.getWindow().getDecorView().getWindowToken(),
                mThresholds,
                Runnable::run,
                listener);
        assertResults(listener, List.of(true));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_TRUSTED_PRESENTATION_STRICT_OCCLUSION)
    public void testStrictOcclusionMode() throws InterruptedException {
        WindowManager windowManager = mActivity.getSystemService(WindowManager.class);

        SurfaceView presentationSurfaceView = new SurfaceView(mActivity);
        SurfaceView occluderSurfaceView = new SurfaceView(mActivity);

        View presentationView = new View(mActivity);
        presentationView.setBackgroundColor(Color.GREEN);

        View occluderView = new View(mActivity);
        occluderView.setBackgroundColor(Color.RED);

        final SurfaceControlViewHost[] scvhs = new SurfaceControlViewHost[2];
        final SurfaceControlViewHost.SurfacePackage[] packages =
                new SurfaceControlViewHost.SurfacePackage[2];

        try {
            mActivityRule
                    .getScenario()
                    .onActivity(
                            activity -> {
                                android.widget.FrameLayout frameLayout =
                                        new android.widget.FrameLayout(activity);
                                frameLayout.addView(
                                        presentationSurfaceView,
                                        new android.widget.FrameLayout.LayoutParams(100, 100));
                                frameLayout.addView(
                                        occluderSurfaceView,
                                        new android.widget.FrameLayout.LayoutParams(100, 100));
                                activity.setContentView(frameLayout);

                                // 1. Setup Presentation (Bottom)
                                scvhs[0] =
                                        new SurfaceControlViewHost(
                                                mActivity,
                                                mActivity.getDisplay(),
                                                presentationSurfaceView.getHostToken());
                                packages[0] = scvhs[0].getSurfacePackage();
                                scvhs[0].setView(presentationView, 100, 100);
                                presentationSurfaceView.setChildSurfacePackage(packages[0]);

                                // 2. Setup Occluder (Top) - initially translucent
                                scvhs[1] =
                                        new SurfaceControlViewHost(
                                                mActivity,
                                                mActivity.getDisplay(),
                                                occluderSurfaceView.getHostToken());
                                packages[1] = scvhs[1].getSurfacePackage();
                                // Set occluder as TRANSLUCENT initially
                                WindowManager.LayoutParams lp =
                                        new WindowManager.LayoutParams(
                                                100,
                                                100,
                                                WindowManager.LayoutParams.TYPE_APPLICATION,
                                                0,
                                                PixelFormat.TRANSLUCENT);
                                scvhs[1].setView(occluderView, lp);
                                occluderSurfaceView.setChildSurfacePackage(packages[1]);
                            });

            waitForViewAttach(presentationView);
            waitForViewAttach(occluderView);

            // Register listener on the presentation's window token
            TrustedPresentationThresholds strictThresholds =
                    new TrustedPresentationThresholds(
                            1.0f /* minAlpha */,
                            0.9f /* minFractionRendered */,
                            100 /* stabilityRequirementMs */,
                            TrustedPresentationThresholds.SIGNAL_MODE_STRICT_OCCLUSION);
            Listener listener = new Listener(1 /*numExpectedResults*/);
            windowManager.registerTrustedPresentationListener(
                    presentationView.getWindowToken(), strictThresholds, Runnable::run, listener);

            // Should be trusted because occluder is TRANSLUCENT (contentOpaque=false)
            assertResults(listener, List.of(true));

            // 3. Make the Occluder OPAQUE
            listener.mReceivedResultsLatch = new CountDownLatch(1);
            mActivityRule
                    .getScenario()
                    .onActivity(
                            activity -> {
                                WindowManager.LayoutParams lp =
                                        new WindowManager.LayoutParams(
                                                100,
                                                100,
                                                WindowManager.LayoutParams.TYPE_APPLICATION,
                                                0,
                                                PixelFormat.OPAQUE);
                                scvhs[1].relayout(lp);
                            });

            // Should become untrusted because strictFraction becomes 0.0
            assertResults(listener, List.of(true, false));

        } finally {
            mActivityRule
                    .getScenario()
                    .onActivity(
                            activity -> {
                                for (int i = 0; i < 2; i++) {
                                    if (packages[i] != null) {
                                        SurfaceControl sc = packages[i].getSurfaceControl();
                                        if (sc != null) {
                                            new SurfaceControl.Transaction()
                                                    .reparent(sc, null)
                                                    .apply();
                                        }
                                        packages[i].release();
                                    }
                                    if (scvhs[i] != null) {
                                        scvhs[i].release();
                                    }
                                }
                            });
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_TRUSTED_PRESENTATION_STRICT_OCCLUSION)
    public void testCompareOcclusionModes() throws InterruptedException {
        WindowManager windowManager = mActivity.getSystemService(WindowManager.class);

        SurfaceView presentationASurfaceView = new SurfaceView(mActivity);
        SurfaceView presentationBSurfaceView = new SurfaceView(mActivity);
        SurfaceView occluderSurfaceView = new SurfaceView(mActivity);

        View presentationAView = new View(mActivity);
        presentationAView.setBackgroundColor(Color.BLUE);
        View presentationBView = new View(mActivity);
        presentationBView.setBackgroundColor(Color.GREEN);
        View occluderView = new View(mActivity);
        occluderView.setBackgroundColor(Color.argb(128, 255, 0, 0)); // Translucent Red

        final SurfaceControlViewHost[] scvhs = new SurfaceControlViewHost[3];
        final SurfaceControlViewHost.SurfacePackage[] packages =
                new SurfaceControlViewHost.SurfacePackage[3];

        try {
            mActivityRule
                    .getScenario()
                    .onActivity(
                            activity -> {
                                android.widget.FrameLayout root =
                                        new android.widget.FrameLayout(activity);
                                android.widget.LinearLayout container =
                                        new android.widget.LinearLayout(activity);
                                container.setOrientation(android.widget.LinearLayout.HORIZONTAL);

                                container.addView(
                                        presentationASurfaceView,
                                        new android.widget.LinearLayout.LayoutParams(100, 100));
                                container.addView(
                                        presentationBSurfaceView,
                                        new android.widget.LinearLayout.LayoutParams(100, 100));

                                root.addView(
                                        container,
                                        new android.widget.FrameLayout.LayoutParams(200, 100));
                                root.addView(
                                        occluderSurfaceView,
                                        new android.widget.FrameLayout.LayoutParams(200, 100));
                                activity.setContentView(root);

                                // 1. Setup Presentation A (Default Mode)
                                scvhs[0] =
                                        new SurfaceControlViewHost(
                                                mActivity,
                                                mActivity.getDisplay(),
                                                presentationASurfaceView.getHostToken());
                                packages[0] = scvhs[0].getSurfacePackage();
                                scvhs[0].setView(presentationAView, 100, 100);
                                presentationASurfaceView.setChildSurfacePackage(packages[0]);

                                // 2. Setup Presentation B (Strict Mode)
                                scvhs[1] =
                                        new SurfaceControlViewHost(
                                                mActivity,
                                                mActivity.getDisplay(),
                                                presentationBSurfaceView.getHostToken());
                                packages[1] = scvhs[1].getSurfacePackage();
                                scvhs[1].setView(presentationBView, 100, 100);
                                presentationBSurfaceView.setChildSurfacePackage(packages[1]);

                                // 3. Setup Occluder (Initially Translucent)
                                scvhs[2] =
                                        new SurfaceControlViewHost(
                                                mActivity,
                                                mActivity.getDisplay(),
                                                occluderSurfaceView.getHostToken());
                                packages[2] = scvhs[2].getSurfacePackage();
                                WindowManager.LayoutParams lp =
                                        new WindowManager.LayoutParams(
                                                200,
                                                100,
                                                WindowManager.LayoutParams.TYPE_APPLICATION,
                                                0,
                                                PixelFormat.TRANSLUCENT);
                                scvhs[2].setView(occluderView, lp);
                                occluderSurfaceView.setChildSurfacePackage(packages[2]);
                            });

            waitForViewAttach(presentationAView);
            waitForViewAttach(presentationBView);
            waitForViewAttach(occluderView);

            TrustedPresentationThresholds defaultThresholds =
                    new TrustedPresentationThresholds(
                            1.0f /* minAlpha */,
                            0.9f /* minFractionRendered */,
                            100 /* stabilityRequirementMs */,
                            TrustedPresentationThresholds.SIGNAL_MODE_TRUSTED_PRESENTATION);
            TrustedPresentationThresholds strictThresholds =
                    new TrustedPresentationThresholds(
                            1.0f /* minAlpha */,
                            0.9f /* minFractionRendered */,
                            100 /* stabilityRequirementMs */,
                            TrustedPresentationThresholds.SIGNAL_MODE_STRICT_OCCLUSION);

            Listener defaultListener = new Listener(1);
            Listener strictListener = new Listener(1);

            windowManager.registerTrustedPresentationListener(
                    presentationAView.getWindowToken(),
                    defaultThresholds,
                    Runnable::run,
                    defaultListener);
            windowManager.registerTrustedPresentationListener(
                    presentationBView.getWindowToken(),
                    strictThresholds,
                    Runnable::run,
                    strictListener);

            // Behavior Comparison:
            // Default Mode (A): Should be UNTRUSTED because it's covered by a translucent window
            // handle.
            // Strict Mode (B): Should be TRUSTED because the occluder is not OPAQUE.

            // Note: Since default starts as untrusted, it won't send 'true'.
            // We expect strictListener to receive 'true'.
            assertResults(strictListener, List.of(true));
            assertEquals(0, defaultListener.mResults.size());

            // Now make the occluder OPAQUE
            strictListener.mReceivedResultsLatch = new CountDownLatch(1);
            defaultListener.mReceivedResultsLatch = new CountDownLatch(1);

            mActivityRule
                    .getScenario()
                    .onActivity(
                            activity -> {
                                WindowManager.LayoutParams lp =
                                        new WindowManager.LayoutParams(
                                                200,
                                                100,
                                                WindowManager.LayoutParams.TYPE_APPLICATION,
                                                0,
                                                PixelFormat.OPAQUE);
                                scvhs[2].relayout(lp);
                            });

            // Now Strict Mode should also become UNTRUSTED
            assertResults(strictListener, List.of(true, false));
            // Default Mode still untrusted (size stays 0 or receives false if it ever flickered
            // true)
            assertTrue(
                    defaultListener.mResults.isEmpty()
                            || !defaultListener.mResults.get(defaultListener.mResults.size() - 1));

        } finally {
            mActivityRule
                    .getScenario()
                    .onActivity(
                            activity -> {
                                for (int i = 0; i < 3; i++) {
                                    if (packages[i] != null) packages[i].release();
                                    if (scvhs[i] != null) scvhs[i].release();
                                }
                            });
        }
    }

    static boolean wait(CountDownLatch latch, long waitTimeMs) {
        while (true) {
            long now = SystemClock.uptimeMillis();
            try {
                return latch.await(waitTimeMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                long elapsedTime = SystemClock.uptimeMillis() - now;
                waitTimeMs = Math.max(0, waitTimeMs - elapsedTime);
            }
        }

    }

    private void assertResults(Listener listener, List<Boolean> expectedResults) {
        listener.waitForResults();
        assertEquals(expectedResults.toArray(), listener.mResults.toArray());
    }

    public static class TestActivity extends Activity {
    }
}
