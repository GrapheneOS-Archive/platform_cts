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

package android.security.cts;

import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;
import static android.view.WindowInsets.Type.ime;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Instrumentation;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.os.Bundle;
import android.os.SystemClock;
import android.platform.test.annotations.AsbSecurityTest;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimationControlListener;
import android.view.WindowInsetsAnimationController;
import android.view.WindowInsetsController;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.CtsTouchUtils;
import com.android.cts.mockime.ImeEvent;
import com.android.cts.mockime.ImeEventStream;
import com.android.cts.mockime.ImeEventStreamTestUtils;
import com.android.cts.mockime.ImeSettings;
import com.android.cts.mockime.MockImeSession;
import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;

@RunWith(AndroidJUnit4.class)
public class BUG_493560718 extends StsExtraBusinessLogicTestCase {

    @Test
    @AsbSecurityTest(cveBugId = 493560718)
    public void testImeTouchOcclusionNearlyTransparent() throws Exception {
        testImeTouchOcclusion(0.1f /* alpha */, false /* canBeTouched */);
    }

    @Test
    @AsbSecurityTest(cveBugId = 493560718)
    public void testImeTouchOcclusionNearlyOpaque() throws Exception {
        testImeTouchOcclusion(0.9f /* alpha */, true /* canBeTouched */);
    }

    private void testImeTouchOcclusion(float alpha, boolean canBeTouched) throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        final Context context = instrumentation.getTargetContext();

        assumeTrue(
                "Only run this test on the platform which supports software keyboard.",
                context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_INPUT_METHODS));

        try (MockImeSession imeSession =
                MockImeSession.create(
                        context, instrumentation.getUiAutomation(), new ImeSettings.Builder())) {
            final ActivityOptions option = ActivityOptions.makeBasic();
            option.setLaunchWindowingMode(WINDOWING_MODE_FULLSCREEN);
            try (ActivityScenario<TestActivity> scenario =
                    ActivityScenario.launch(TestActivity.class, option.toBundle())) {
                final CountDownLatch focusLatch = new CountDownLatch(1);
                scenario.onActivity(
                        activity -> {
                            if (activity.hasWindowFocus()) {
                                focusLatch.countDown();
                            } else {
                                activity.setOnWindowFocusChangedListener(
                                        hasFocus -> {
                                            if (hasFocus) focusLatch.countDown();
                                        });
                            }
                        });
                assertTrue(
                        "TestActivity must be focused.",
                        focusLatch.await(3 /* timeout */, TimeUnit.SECONDS));

                final CountDownLatch controlLatch = new CountDownLatch(1);
                scenario.onActivity(
                        activity -> {
                            final WindowInsetsController controller =
                                    activity.getWindow().getDecorView().getWindowInsetsController();
                            controller.addOnControllableInsetsChangedListener(
                                    (c, types) -> {
                                        if ((types & WindowInsets.Type.ime()) != 0) {
                                            controlLatch.countDown();
                                        }
                                    });
                        });
                assumeTrue(
                        "Only run this test on the platforms which allows apps to control IME.",
                        controlLatch.await(1 /* timeout */, TimeUnit.SECONDS));

                final CountDownLatch animControlLatch = new CountDownLatch(1);
                final Insets[] imeInsets = new Insets[1];
                scenario.onActivity(
                        activity -> {
                            final WindowInsetsController controller =
                                    activity.getWindow().getDecorView().getWindowInsetsController();
                            controller.controlWindowInsetsAnimation(
                                    ime(),
                                    -1 /* durationMs */,
                                    null /* interpolator */,
                                    null /* cancellationSignal */,
                                    new WindowInsetsAnimationControlListener() {
                                        @Override
                                        public void onReady(
                                                @NonNull WindowInsetsAnimationController controller,
                                                int types) {
                                            imeInsets[0] = controller.getShownStateInsets();
                                            controller.setInsetsAndAlpha(
                                                    imeInsets[0], alpha, 1.0f /* fraction */);
                                            animControlLatch.countDown();
                                        }

                                        @Override
                                        public void onFinished(
                                                @NonNull WindowInsetsAnimationController c) {}

                                        @Override
                                        public void onCancelled(
                                                @Nullable WindowInsetsAnimationController c) {}
                                    });
                        });
                assertTrue(
                        "Must be able to control IME insets animation within timeout.",
                        animControlLatch.await(1 /* timeout */, TimeUnit.SECONDS));

                // Wait for updating input windows.
                instrumentation.getUiAutomation().syncInputTransactions();

                final int[] tapLocation = new int[2];
                scenario.onActivity(
                        activity -> {
                            final View decor = activity.getWindow().getDecorView();
                            final int[] locationOnScreen = new int[2];
                            decor.getLocationOnScreen(locationOnScreen);
                            final Insets tappableInsets =
                                    decor.getRootWindowInsets()
                                            .getInsets(
                                                    WindowInsets.Type.displayCutout()
                                                            | WindowInsets.Type.tappableElement());
                            // This is the center of the non-occluded area of IME.
                            tapLocation[0] = (locationOnScreen[0] + decor.getWidth()) / 2;
                            tapLocation[1] =
                                    locationOnScreen[1]
                                            + decor.getHeight()
                                            - tappableInsets.bottom
                                            - ((imeInsets[0].bottom - tappableInsets.bottom) / 2);
                        });
                final CtsTouchUtils utils = new CtsTouchUtils(context);
                final long downTime = SystemClock.uptimeMillis();
                utils.injectDownEvent(
                        instrumentation, downTime, tapLocation[0], tapLocation[1], null);
                utils.injectUpEvent(
                        instrumentation, downTime, true, tapLocation[0], tapLocation[1], null);

                final ImeEventStream stream = imeSession.openEventStream();
                final Predicate<ImeEvent> onTouchEvent =
                        e -> e.getEventName().equals("onTouchEvent");
                if (canBeTouched) {
                    ImeEventStreamTestUtils.expectEvent(stream, onTouchEvent, 200 /* timeout */);
                } else {
                    ImeEventStreamTestUtils.notExpectEvent(stream, onTouchEvent, 200 /* timeout */);
                }
            }
        }
    }

    public static class TestActivity extends Activity {

        private Consumer<Boolean> mOnWindowFocusChangedListener;

        @Override
        protected void onCreate(@Nullable Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            final EditText editText = new EditText(this);
            setContentView(editText);
            editText.requestFocus();
        }

        @Override
        public void onWindowFocusChanged(boolean hasFocus) {
            if (mOnWindowFocusChangedListener != null) {
                mOnWindowFocusChangedListener.accept(hasFocus);
            }
        }

        public void setOnWindowFocusChangedListener(Consumer<Boolean> listener) {
            mOnWindowFocusChangedListener = listener;
        }
    }
}
