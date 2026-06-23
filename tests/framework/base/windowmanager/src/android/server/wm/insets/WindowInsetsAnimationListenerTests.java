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

package android.server.wm.insets;

import static android.view.WindowInsets.Type.ime;
import static android.view.WindowInsets.Type.systemBars;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import android.app.Instrumentation;
import android.os.Looper;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.WindowInsetsAnimationTestBase;
import android.view.ViewTreeObserver;
import android.view.WindowInsetsAnimation;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@Presubmit
@android.server.wm.annotation.Group2
@RunWith(AndroidJUnit4.class)
public class WindowInsetsAnimationListenerTests extends WindowInsetsAnimationTestBase {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Instrumentation mInstrumentation;
    private ViewTreeObserver mObserver;
    private ViewTreeObserver.WindowInsetsAnimationListener mListener;
    private volatile boolean mPrepareCalled;
    private volatile boolean mEndCalled;

    @Before
    public void setUp() {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mPrepareCalled = false;
        mEndCalled = false;
        mListener =
                new ViewTreeObserver.WindowInsetsAnimationListener() {
                    @Override
                    public void onPrepare(@NonNull WindowInsetsAnimation animation) {
                        assertTrue(
                                "onPrepare must be called on the main thread",
                                Looper.myLooper() == Looper.getMainLooper());
                        mPrepareCalled = true;
                    }

                    @Override
                    public void onEnd(@NonNull WindowInsetsAnimation animation) {
                        assertTrue(
                                "onEnd must be called on the main thread",
                                Looper.myLooper() == Looper.getMainLooper());
                        mEndCalled = true;
                    }
                };
    }

    @After
    public void tearDown() {
        if (mObserver != null && mObserver.isAlive() && mListener != null) {
            mInstrumentation.runOnMainSync(
                    () -> mObserver.removeWindowInsetsAnimationListener(mListener));
            mObserver = null;
        }
    }

    @Test
    @RequiresFlagsEnabled(com.android.window.flags.Flags.FLAG_INSETS_ANIMATION_LIFECYCLE_LISTENER)
    public void testWindowInsetsAnimationListener_offThreadAnimation() {
        // On some form factors (like car), the IME is controlled by the RemoteInsetsControlTarget.
        assumeFalse("Listener won't be invoked, as a the animation is not controlled by the app's "
                + "InsetsController", isCar());
        // Start UnsyncedInsetsAnimationActivity (which has
        // PROPERTY_COMPAT_ALLOW_SYNCHRONIZED_INSETS_ANIMATION = false)
        // so that the animation runs on the background animation thread.
        final UnsyncedInsetsAnimationActivity activity =
                startActivity(
                        UnsyncedInsetsAnimationActivity.class,
                        android.view.Display.DEFAULT_DISPLAY,
                        true /* hasFocus */,
                        android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN);
        mObserver = activity.getWindow().getDecorView().getViewTreeObserver();

        mInstrumentation.runOnMainSync(() -> mObserver.addWindowInsetsAnimationListener(mListener));

        mInstrumentation.runOnMainSync(
                () -> activity.getWindow().getDecorView().getWindowInsetsController().show(ime()));

        waitForOrFail("Waiting for animation prepare", () -> mPrepareCalled);
        waitForOrFail("Waiting for animation end", () -> mEndCalled);
    }

    @Test
    @RequiresFlagsEnabled({
        com.android.window.flags.Flags.FLAG_INSETS_ANIMATION_LIFECYCLE_LISTENER,
        com.android.window.flags.Flags.FLAG_SYNCED_INSETS_ANIMATION
    })
    public void testWindowInsetsAnimationListener_onThreadAnimation() {
        // Not all form factors have system bars (watch, TV), or animations are controlled by the
        // RemoteInsetsControlTarget.
        assumeFalse("Listener won't be invoked, as a the animation is not controlled by the app's "
                + "InsetsController", isCar());
        assumeFalse("System bars are not available", isWatch() || isLeanBack());
        // Start standard TestActivity (which runs synced insets animation on the main thread)
        final TestActivity activity =
                startActivity(
                        TestActivity.class,
                        android.view.Display.DEFAULT_DISPLAY,
                        true,
                        android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN);
        mObserver = activity.getWindow().getDecorView().getViewTreeObserver();

        mInstrumentation.runOnMainSync(() -> mObserver.addWindowInsetsAnimationListener(mListener));

        mInstrumentation.runOnMainSync(
                () ->
                        activity.getWindow()
                                .getDecorView()
                                .getWindowInsetsController()
                                .hide(systemBars()));

        waitForOrFail("Waiting for animation prepare", () -> mPrepareCalled);
        waitForOrFail("Waiting for animation end", () -> mEndCalled);
    }

    @Test
    @RequiresFlagsEnabled(com.android.window.flags.Flags.FLAG_INSETS_ANIMATION_LIFECYCLE_LISTENER)
    public void testWindowInsetsAnimationListener_coexistenceWithCallback() {
        // Not all form factors have system bars (watch, TV), or animations are controlled by the
        // RemoteInsetsControlTarget.
        assumeFalse("Listener won't be invoked, as a the animation is not controlled by the app's "
                + "InsetsController", isCar());
        assumeFalse("System bars are not available", isWatch() || isLeanBack());
        final TestActivity activity =
                startActivity(
                        TestActivity.class,
                        android.view.Display.DEFAULT_DISPLAY,
                        true,
                        android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN);
        mObserver = activity.getWindow().getDecorView().getViewTreeObserver();

        final WindowInsetsAnimation.Callback callback = mock(WindowInsetsAnimation.Callback.class);

        mInstrumentation.runOnMainSync(
                () -> {
                    mObserver.addWindowInsetsAnimationListener(mListener);
                    activity.mView.setWindowInsetsAnimationCallback(callback);
                    activity.getWindow()
                            .getDecorView()
                            .getWindowInsetsController()
                            .hide(systemBars());
                });

        waitForOrFail("Waiting for listener prepare", () -> mPrepareCalled);
        waitForOrFail("Waiting for listener end", () -> mEndCalled);

        verify(callback).onPrepare(any(WindowInsetsAnimation.class));
        verify(callback)
                .onStart(any(WindowInsetsAnimation.class), any(WindowInsetsAnimation.Bounds.class));
        verify(callback, atLeastOnce()).onProgress(any(), any());
        verify(callback).onEnd(any(WindowInsetsAnimation.class));
    }
}
