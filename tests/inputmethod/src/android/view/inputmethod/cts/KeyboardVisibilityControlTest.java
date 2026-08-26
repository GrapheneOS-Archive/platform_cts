/*
 * Copyright (C) 2018 The Android Open Source Project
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

package android.view.inputmethod.cts;

import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;
import static android.inputmethodservice.InputMethodService.BACK_DISPOSITION_ADJUST_NOTHING;
import static android.inputmethodservice.InputMethodService.BACK_DISPOSITION_DEFAULT;
import static android.inputmethodservice.InputMethodService.FINISH_INPUT_NO_FALLBACK_CONNECTION;
import static android.server.wm.BuildUtils.HW_TIMEOUT_MULTIPLIER;
import static android.view.Display.DEFAULT_DISPLAY;
import static android.view.View.VISIBLE;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.WindowInsets.Type.ime;
import static android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS;
import static android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN;
import static android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE;
import static android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
import static android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
import static android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED;
import static android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
import static android.view.inputmethod.cts.util.InputMethodVisibilityVerifier.expectImeInvisible;
import static android.view.inputmethod.cts.util.InputMethodVisibilityVerifier.expectImeVisible;
import static android.view.inputmethod.cts.util.TestUtils.getOnMainSync;
import static android.view.inputmethod.cts.util.TestUtils.runOnMainSync;
import static android.view.inputmethod.cts.util.TestUtils.runOnMainSyncWithRethrowing;

import static com.android.cts.mockime.ImeEventStreamTestUtils.DEFAULT_TIMEOUT;
import static com.android.cts.mockime.ImeEventStreamTestUtils.NOT_EXPECT_TIMEOUT;
import static com.android.cts.mockime.ImeEventStreamTestUtils.SYSTEM_OPERATION_TIMEOUT;
import static com.android.cts.mockime.ImeEventStreamTestUtils.editorMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.editorMatcherPassword;
import static com.android.cts.mockime.ImeEventStreamTestUtils.eventMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.expectCommand;
import static com.android.cts.mockime.ImeEventStreamTestUtils.expectEvent;
import static com.android.cts.mockime.ImeEventStreamTestUtils.expectEventWithKeyValue;
import static com.android.cts.mockime.ImeEventStreamTestUtils.hideSoftInputMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.notExpectEvent;
import static com.android.cts.mockime.ImeEventStreamTestUtils.showSoftInputMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.waitForInputViewLayoutStable;
import static com.android.cts.mockime.ImeEventStreamTestUtils.withDescription;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.CtsWindowInfoUtils;
import android.server.wm.LockScreenSession;
import android.server.wm.WindowManagerState;
import android.server.wm.WindowManagerStateHelper;
import android.text.TextUtils;
import android.util.Log;
import android.util.Pair;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.Flags;
import android.view.inputmethod.InputMethod;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.cts.util.AutoCloseableWrapper;
import android.view.inputmethod.cts.util.EndToEndImeTestBase;
import android.view.inputmethod.cts.util.FixedDeviceOrientationSession;
import android.view.inputmethod.cts.util.FixedDeviceOrientationSession.Orientation;
import android.view.inputmethod.cts.util.MockTestActivityUtil;
import android.view.inputmethod.cts.util.RequireImeCompatFlagRule;
import android.view.inputmethod.cts.util.TestActivity;
import android.view.inputmethod.cts.util.TestActivity2;
import android.view.inputmethod.cts.util.TestUtils;
import android.view.inputmethod.cts.util.TestWebView;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.test.filters.FlakyTest;
import androidx.test.filters.MediumTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.RequireNotAutomotive;
import com.android.bedstead.harrier.annotations.RequireNotWatch;
import com.android.bedstead.multiuser.annotations.RequireVisibleBackgroundUsersNotSupported;
import com.android.compatibility.common.util.SystemUtil;
import com.android.compatibility.common.util.UserHelper;
import com.android.cts.input.UinputTouchScreen;
import com.android.cts.mockime.ImeCommand;
import com.android.cts.mockime.ImeEvent;
import com.android.cts.mockime.ImeEventStream;
import com.android.cts.mockime.ImeEventStreamTestUtils.DescribedPredicate;
import com.android.cts.mockime.ImeLayoutInfo;
import com.android.cts.mockime.ImeSettings;
import com.android.cts.mockime.MockImeSession;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

@MediumTest
public final class KeyboardVisibilityControlTest extends EndToEndImeTestBase {

    @ClassRule
    @Rule
    public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();
    private static final String TAG = KeyboardVisibilityControlTest.class.getSimpleName();

    private static final Duration LAYOUT_STABLE_THRESHOLD =
            Duration.ofSeconds(3L * HW_TIMEOUT_MULTIPLIER);

    private static final int NEW_KEYBOARD_HEIGHT = 400;
    private static final PreBackPressProcedure NO_OP_PRE_BACK_PRESS_PROCEDURE =
            (instrumentation, editorRef, imeSession) -> {};

    @Rule
    public final RequireImeCompatFlagRule mRequireImeCompatFlagRule = new RequireImeCompatFlagRule(
            FINISH_INPUT_NO_FALLBACK_CONNECTION, true);

    private static final long BACK_DISPOSITION_CONTROLS_BACK_INTERCEPTION = 454542168L;

    @Rule
    public final RequireImeCompatFlagRule mRequireBackDispositionCompatFlagRule =
            new RequireImeCompatFlagRule(BACK_DISPOSITION_CONTROLS_BACK_INTERCEPTION, true);

    private Instrumentation mInstrumentation;

    private TestActivity mTestActivity;

    private final UserHelper mUserHelper = new UserHelper();

    @Before
    public void setup() {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
    }

    private static DescribedPredicate<ImeEvent> onFinishInputViewMatcher(boolean expectedFinishingInput) {
        Predicate<ImeEvent> matcher = event -> {
            if (!TextUtils.equals("onFinishInputView", event.getEventName())) {
                return false;
            }
            final boolean finishingInput = event.getArguments().getBoolean("finishingInput");
            return finishingInput == expectedFinishingInput;
        };
        return withDescription("onFinishInputView(finishingInput=" + expectedFinishingInput + ")",
                matcher);
    }

    private Pair<EditText, EditText> launchTestActivity(
            @NonNull String focusedMarker,
            @NonNull String nonFocusedMarker,
            boolean forceFullscreen) {
        final AtomicReference<EditText> focusedEditTextRef = new AtomicReference<>();
        final AtomicReference<EditText> nonFocusedEditTextRef = new AtomicReference<>();
        final var activityStarter =
                new TestActivity.Starter().withDisplayId(mUserHelper.getMainDisplayId());
        if (forceFullscreen) {
            activityStarter.asNewTask().withWindowingMode(WINDOWING_MODE_FULLSCREEN);
        }
        mTestActivity = activityStarter.startSync(activity -> {
            final LinearLayout layout = new LinearLayout(activity);
            layout.setOrientation(LinearLayout.VERTICAL);

            final EditText focusedEditText = new EditText(activity);
            focusedEditText.setHint("focused editText");
            focusedEditText.setPrivateImeOptions(focusedMarker);
            focusedEditText.requestFocus();
            focusedEditTextRef.set(focusedEditText);
            layout.addView(focusedEditText);

            final EditText nonFocusedEditText = new EditText(activity);
            nonFocusedEditText.setPrivateImeOptions(nonFocusedMarker);
            nonFocusedEditText.setHint("target editText");
            nonFocusedEditTextRef.set(nonFocusedEditText);
            layout.addView(nonFocusedEditText);
            return layout;
        }, TestActivity.class);
        return new Pair<>(focusedEditTextRef.get(), nonFocusedEditTextRef.get());
    }

    private EditText launchTestActivity(@NonNull String marker) {
        return launchTestActivity(
                        marker,
                        getTestMarker(NON_FOCUSED_EDIT_TEXT_TAG),
                        /* forceFullscreen= */ false)
                .first;
    }

    private EditText launchTestActivity2(@NonNull String marker, boolean forceFullscreen) {
        final AtomicReference<EditText> focusedEditTextRef = new AtomicReference<>();

        final var activityStarter = new TestActivity.Starter();
        if (forceFullscreen) {
            activityStarter.asNewTask().withWindowingMode(WINDOWING_MODE_FULLSCREEN);
        }

        mTestActivity = activityStarter.startSync(activity -> {
            final LinearLayout layout = new LinearLayout(activity);
            layout.setOrientation(LinearLayout.VERTICAL);

            final EditText focusedEditText = new EditText(activity);
            focusedEditText.setHint("focused editText");
            focusedEditText.setPrivateImeOptions(marker);
            focusedEditText.requestFocus();
            focusedEditTextRef.set(focusedEditText);
            layout.addView(focusedEditText);
            return layout;
        }, TestActivity2.class);
        return focusedEditTextRef.get();
    }

    @Test
    public void testBasicShowHideSoftInput() throws Exception {
        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker);

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            final InputMethodManager imm = mTestActivity.getSystemService(InputMethodManager.class);
            assertTrue("hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(editText)));

            // Test showSoftInput() flow
            assertTrue("showSoftInput must success if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText, 0)));

            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Test hideSoftInputFromWindow() flow
            assertTrue("hideSoftInputFromWindow must success if the View has IME focus",
                    getOnMainSync(() -> imm.hideSoftInputFromWindow(editText.getWindowToken(), 0)));

            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        }
    }

    @FunctionalInterface
    private interface PreBackPressProcedure {
        void run(
                Instrumentation instrumentation,
                AtomicReference<EditText> editorRef,
                MockImeSession imeSession)
                throws Exception;
    }

    private void verifyHideImeBackPressed(
            boolean appRequestsBackCallback,
            boolean imeRequestsBackCallback,
            boolean fullscreenInteraction,
            @NonNull PreBackPressProcedure preBackPressProcedure)
            throws Exception {
        final Instrumentation instrumentation = mInstrumentation;
        final Context context = instrumentation.getTargetContext();

        // Whether 'OnBackInvokedCallback' or 'onBackPressed' (legacy back) is used is defined by
        // the 'enableOnBackInvokedCallback' flag in the Application manifest.
        // Registering a callback is only authorized if the flag is set to true. Since the
        // WindowOnBackDispatcher is created at the same time as the ViewRootImpl, for test purpose,
        // we need to manually set the flag on ApplicationInfo before the window is created which
        // happens during the MockIme creation and TestActivity creation.
        final boolean onBackCallbackEnabled =
                context.getApplicationInfo().isOnBackInvokedCallbackEnabled();

        final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
        final AtomicInteger backCallbackInvocationCount = new AtomicInteger();

        if (appRequestsBackCallback) {
            context.getApplicationInfo().setEnableOnBackInvokedCallback(true);
        }

        final EditText editText =
                launchTestActivity(
                                marker,
                                getTestMarker(NON_FOCUSED_EDIT_TEXT_TAG),
                                /* forceFullscreen= */ fullscreenInteraction)
                        .first;
        final AtomicReference<EditText> editorRef = new AtomicReference<>();
        editorRef.set(editText);
        final TestActivity testActivity = (TestActivity) editText.getContext();

        try (MockImeSession imeSession =
                MockImeSession.create(
                        instrumentation.getContext(),
                        instrumentation.getUiAutomation(),
                        new ImeSettings.Builder()
                                .setOnBackCallbackEnabled(imeRequestsBackCallback)
                                .setInputViewHeight(calculateNewKeyboardHeight(testActivity)))) {
            final ImeEventStream stream = imeSession.openEventStream();

            runOnMainSync(() -> {
                if (appRequestsBackCallback) {
                    testActivity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                            backCallbackInvocationCount::getAndIncrement);
                } else {
                    testActivity.setIgnoreBackKey(true);
                }
            });

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            final InputMethodManager imm = testActivity.getSystemService(InputMethodManager.class);
            assertTrue("hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(editText)));

            // Test showSoftInput() flow
            assertTrue("showSoftInput must success if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText, 0)));

            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            preBackPressProcedure.run(instrumentation, editorRef, imeSession);

            // Pressing back key, expect soft-keyboard will become invisible.
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            if (appRequestsBackCallback) {
                // Verify that IME callback is removed after IME is hidden.
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                assertEquals(1, backCallbackInvocationCount.get());
            }
        } finally {
            context.getApplicationInfo().setEnableOnBackInvokedCallback(onBackCallbackEnabled);
        }
    }

    /**
     * Verifies that the IME back invoked callback is registered and unregistered on the correct
     * dispatcher, when switching processes and activities. The test will first start TestActivity1
     * on the main process, show the IME, then start a RemoteTestActivity in a separate process
     * which will hide the IME, and then launch TestActivity2 on the main process, verifying the
     * next back event is sent to the app.
     */
    @Test
    public void testHideImeAfterBackPressed_inSecondActivityAfterProcessSwitch() throws Exception {
        final Context context = mInstrumentation.getTargetContext();

        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder().setOnBackCallbackEnabled(true))) {
            context.getApplicationInfo().setEnableOnBackInvokedCallback(true);

            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker);

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            final var imm = editText.getContext().getSystemService(InputMethodManager.class);
            assertNotNull("InputMethodManager should be found", imm);
            assertTrue("hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(editText)));

            // Test showSoftInput() flow
            assertTrue("showSoftInput must success if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText, 0)));

            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            final var marker2 = getTestMarker(SECOND_EDIT_TEXT_TAG);
            try (var ignored =
                    MockTestActivityUtil.launchSync(
                            DEFAULT_TIMEOUT.toMillis(),
                            Map.of(MockTestActivityUtil.EXTRA_KEY_PRIVATE_IME_OPTIONS, marker2))) {
                expectEvent(stream, eventMatcher("onFinishInput"), DEFAULT_TIMEOUT);
                expectEvent(
                        stream, editorMatcher("onStartInput", marker2), SYSTEM_OPERATION_TIMEOUT);
                expectImeInvisible(DEFAULT_TIMEOUT);

                // Launch the second test activity from the main process.
                final var backCallbackInvocationCount = new AtomicInteger();
                TestActivity.startSync((activity) -> {
                    // We must register this before the activity is attached, otherwise it would
                    // overwrite the IME callback/
                    activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                            backCallbackInvocationCount::getAndIncrement);
                    return new LinearLayout(activity);
                });

                notExpectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT),
                        NOT_EXPECT_TIMEOUT);
                expectImeInvisible(DEFAULT_TIMEOUT);

                mInstrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);

                assertEquals("The back event should be received by the app",
                        1, backCallbackInvocationCount.get());
            }
        }
    }

    @Test
    public void testHideImeAfterBackPressed_legacyAppLegacyIme() throws Exception {
        verifyHideImeBackPressed(
                /* appRequestsBackCallback= */ false,
                /* imeRequestsBackCallback= */ false,
                /* fullscreenInteraction= */ false,
                NO_OP_PRE_BACK_PRESS_PROCEDURE);
    }

    @Test
    public void testHideImeAfterBackPressed_migratedAppLegacyIme() throws Exception {
        verifyHideImeBackPressed(
                /* appRequestsBackCallback= */ true,
                /* imeRequestsBackCallback= */ false,
                /* fullscreenInteraction= */ false,
                NO_OP_PRE_BACK_PRESS_PROCEDURE);
    }

    @Test
    public void testHideImeAfterBackPressed_migratedAppMigratedIme() throws Exception {
        verifyHideImeBackPressed(
                /* appRequestsBackCallback= */ true,
                /* imeRequestsBackCallback= */ true,
                /* fullscreenInteraction= */ false,
                NO_OP_PRE_BACK_PRESS_PROCEDURE);
    }

    @Test
    public void testHideImeAfterBackPressed_legacyAppMigratedIme() throws Exception {
        verifyHideImeBackPressed(
                /* appRequestsBackCallback= */ false,
                /* imeRequestsBackCallback= */ true,
                /* fullscreenInteraction= */ false,
                NO_OP_PRE_BACK_PRESS_PROCEDURE);
    }

    /**
     * This test ensures that the custom IME back callbacks cannot be registered in the app process
     * while the IME is not visible. It also verifies that the custom IME back callbacks get
     * registered in the app process as soon as the IME gets visible (when the app has
     * enableOnBackInvokedCallback=true).
     */
    @Test
    public void testCustomImeBackCallbackNotRegisteredUntilSystemCallbackRegistered()
            throws Exception {
        verifyCustomImeBackCallbackRegistration(
                /* verifyUnregistration= */ false, /* appRequestsBackCallback */ true);
    }

    /**
     * This test ensures that the custom IME back callbacks cannot be registered in the app process
     * while the IME is not visible. It also verifies that the custom IME back callbacks get
     * registered in the app process as soon as the IME gets visible (when the app has
     * enableOnBackInvokedCallback=false).
     */
    @Test
    public void testCustomImeBackCallbackNotRegisteredUntilSystemCallbackRegistered_legacyApp()
            throws Exception {
        verifyCustomImeBackCallbackRegistration(
                /* verifyUnregistration= */ false, /* appRequestsBackCallback */ false);
    }

    /**
     * This test ensures that any registered custom IME back callbacks get cleared in the app
     * process when the IME gets hidden (when the app has enableOnBackInvokedCallback=true).
     */
    @Test
    public void testCustomImeBackCallbackUnregisteredWhenSystemCallbackUnregistered()
            throws Exception {
        verifyCustomImeBackCallbackRegistration(
                /* verifyUnregistration= */ true, /* appRequestsBackCallback */ true);
    }

    /**
     * This test ensures that any registered custom IME back callbacks get cleared in the app
     * process when the IME gets hidden (when the app has enableOnBackInvokedCallback=false).
     */
    @Test
    public void testCustomImeBackCallbackUnregisteredWhenSystemCallbackUnregistered_legacyApp()
            throws Exception {
        verifyCustomImeBackCallbackRegistration(
                /* verifyUnregistration= */ true, /* appRequestsBackCallback */ false);
    }

    private void verifyCustomImeBackCallbackRegistration(
            boolean verifyUnregistration, boolean appRequestsBackCallback) throws Exception {
        final Instrumentation instrumentation = mInstrumentation;
        final Context context = instrumentation.getTargetContext();
        final boolean onBackCallbackEnabled =
                context.getApplicationInfo().isOnBackInvokedCallbackEnabled();

        // Setup IME session
        try (MockImeSession imeSession =
                MockImeSession.create(
                        instrumentation.getContext(),
                        instrumentation.getUiAutomation(),
                        new ImeSettings.Builder().setOnBackCallbackEnabled(true))) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final AtomicInteger appBackCallbackInvocationCount = new AtomicInteger();
            context.getApplicationInfo().setEnableOnBackInvokedCallback(appRequestsBackCallback);
            final EditText editText = launchTestActivity(marker);
            final TestActivity testActivity = (TestActivity) editText.getContext();
            runOnMainSync(() -> {
                if (appRequestsBackCallback) {
                    testActivity
                            .getOnBackInvokedDispatcher()
                            .registerOnBackInvokedCallback(
                                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                                    appBackCallbackInvocationCount::getAndIncrement);
                } else {
                    testActivity.setIgnoreBackKey(true);
                }
            });

            // register custom back callback while IME is invisible
            imeSession.registerCustomImeBackCallback();

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // Verify that custom back callback is not registered in app process yet (by pressing
            // back key and expecting app's back callback to be called)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            assertEquals(
                    1,
                    appRequestsBackCallback
                            ? appBackCallbackInvocationCount.get()
                            : testActivity.getOnBackPressedCallCount());

            // Now show the IME
            final InputMethodManager imm = testActivity.getSystemService(InputMethodManager.class);
            assertTrue(
                    "hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(editText)));
            runOnMainSync(
                    () -> testActivity.getWindow().getDecorView().getWindowInsetsController().show(ime()));
            expectEvent(stream, showSoftInputMatcher(0), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Verify that custom back callback is registered in app process (by pressing back key
            // and expecting IME's custom back callback to be called)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            expectEvent(stream, eventMatcher("onCustomBackInvoked"), DEFAULT_TIMEOUT);

            if (!verifyUnregistration) return;

            // Now hide the IME
            assertTrue(
                    "hideSoftInputFromWindow must success if the View has IME focus",
                    getOnMainSync(
                            () -> imm.hideSoftInputFromWindow(editText.getWindowToken(), 0)));

            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // Verify that custom back callback is no longer registered in app process (by pressing
            // back key and expecting app's back callback to be called)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            assertEquals(
                    2,
                    appRequestsBackCallback
                            ? appBackCallbackInvocationCount.get()
                            : testActivity.getOnBackPressedCallCount());
        } finally {
            context.getApplicationInfo().setEnableOnBackInvokedCallback(onBackCallbackEnabled);
        }
    }

    /**
     * This test ensures that any registered custom IME back callbacks get transferred to the new
     * ImeOnBackInvokedDispatcher whenever it changes (e.g. after a new activity was launched in the
     * app process).
     */
    @Test
    public void testCustomImeBackCallbackTransferredToNewDispatcher() throws Exception {
        final Context context = mInstrumentation.getTargetContext();
        final boolean onBackCallbackEnabled =
                context.getApplicationInfo().isOnBackInvokedCallbackEnabled();

        try (MockImeSession imeSession =
                MockImeSession.create(
                        mInstrumentation.getContext(),
                        mInstrumentation.getUiAutomation(),
                        new ImeSettings.Builder().setOnBackCallbackEnabled(true))) {
            context.getApplicationInfo().setEnableOnBackInvokedCallback(true);

            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);

            final EditText editText = launchTestActivity(marker);

            imeSession.registerCustomImeBackCallback();

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            final var imm = editText.getContext().getSystemService(InputMethodManager.class);
            assertNotNull("InputMethodManager should be found", imm);
            assertTrue(
                    "hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(editText)));

            assertTrue(
                    "showSoftInput must success if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText, 0)));
            expectEvent(stream, showSoftInputMatcher(0), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Launch the second test activity from the main process.
            final var marker2 = getTestMarker(SECOND_EDIT_TEXT_TAG);
            final var secondActivityBackCallbackInvocationCount = new AtomicInteger();
            final var editText2 = launchTestActivity2(marker2, /* forceFullscreen= */ false);
            final TestActivity testActivity2 = (TestActivity) editText2.getContext();
            testActivity2.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    secondActivityBackCallbackInvocationCount::getAndIncrement);

            // IME should hide after switching activity.
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // Show IME on the second activity.
            assertTrue(
                    "showSoftInput must success if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText2, 0)));

            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker2), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Press back, IME's custom back callback should be called.
            mInstrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            expectEvent(stream, eventMatcher("onCustomBackInvoked"), DEFAULT_TIMEOUT);
            assertEquals(0, secondActivityBackCallbackInvocationCount.get());
            expectImeVisible(DEFAULT_TIMEOUT);
        } finally {
            context.getApplicationInfo().setEnableOnBackInvokedCallback(onBackCallbackEnabled);
        }
    }

    @RequireVisibleBackgroundUsersNotSupported(reason =
            "Background visible user devices (primarily Android auto) currently doesn't support "
            + "per display interactiveness. So when the screen Off event is sent, "
            + "PowerManager#IsInteractive is still true while driver screen is off as passenger "
            + "screens are on. It also doesn't trigger the code path related to global "
            + "wakefulness in power manager. The test will be enabled once per display "
            + "interactiveness is supported and power manager to IME communication is enabled on "
            + "partial interactiveness. relevant bugs: b/330610015 b/366045308 b/366037029")
    @Test
    public void testHideImeAfterBackPressed_ScreenOffOn() throws Exception {
        final var wmState = new WindowManagerStateHelper();
        try (var ignored = new FixedDeviceOrientationSession(Orientation.PORTRAIT);
                var lockScreenSession =
                        new LockScreenSession(
                                mInstrumentation, wmState)) {
            verifyHideImeBackPressed(
                    /* appRequestsBackCallback= */ true,
                    /* imeRequestsBackCallback= */ true,
                    /* fullscreenInteraction= */ false,
                    (instrumentation, editorRef, unusedImeSession) -> {
                        lockScreenSession.sleepDevice();
                        TestUtils.waitOnMainUntil(
                                () -> ((TestActivity) editorRef.get().getContext()).isPaused(),
                                DEFAULT_TIMEOUT);
                        lockScreenSession.unlock();
                        TestUtils.waitOnMainUntil(
                                () -> !((TestActivity) editorRef.get().getContext()).isPaused(),
                                DEFAULT_TIMEOUT);
                        // Before testing the back procedure, ensure the test activity has the
                        // window focus and the IME visible after screen-on.
                        TestUtils.waitOnMainUntil(editorRef.get()::hasWindowFocus, DEFAULT_TIMEOUT);
                        expectImeVisible(DEFAULT_TIMEOUT);
                    } /* pre back press procedure */);
        }
    }

    @Test
    public void testHideImeAfterBackPressed_rootViewChanges() throws Exception {
        verifyHideImeBackPressed(
                /* appRequestsBackCallback= */ true,
                /* imeRequestsBackCallback= */ true,
                /* fullscreenInteraction= */ true,
                (instrumentation, editorRef, unusedImeSession) -> {
                    try (AutoCloseableWrapper<Dialog> dialogWrapper =
                            createDialogWrapper(editorRef.get())) {
                        instrumentation.waitForIdleSync();
                        // Verify IME became invisible when the Dialog is shown.
                        // Note: the IME is partially visible behind dimmed layer and it won't match
                        // the screenshot.
                        // TODO(b/552520812): Follow up with the long term decision on handling
                        // this test under multi-window environment.
                        if (getWindowingMode(editorRef.get()) == WINDOWING_MODE_FULLSCREEN) {
                            expectImeInvisible(NOT_EXPECT_TIMEOUT);
                        }
                    }
                    // Verify IME became visible when the Dialog has dismissed.
                    expectImeVisible(DEFAULT_TIMEOUT);
                } /* pre back press procedure */);
    }

    @Test
    public void testShowHideSoftInputShouldBeIgnoredOnNonFocusedView() throws Exception {
        final InputMethodManager imm = mInstrumentation
                .getTargetContext().getSystemService(InputMethodManager.class);

        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String focusedMarker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final String nonFocusedMarker = getTestMarker(NON_FOCUSED_EDIT_TEXT_TAG);
            final Pair<EditText, EditText> editTextPair =
                    launchTestActivity(
                            focusedMarker, nonFocusedMarker, /* forceFullscreen= */ false);
            final EditText nonFocusedEditText = editTextPair.second;

            expectEvent(stream, editorMatcher("onStartInput", focusedMarker), DEFAULT_TIMEOUT);

            expectImeInvisible(DEFAULT_TIMEOUT);
            assertFalse("hasActiveInputConnection() must return false if the View does not have IME"
                            + " focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(nonFocusedEditText)));
            assertFalse("showSoftInput must fail if the View does not have IME focus",
                    getOnMainSync(() -> imm.showSoftInput(nonFocusedEditText, 0)));
            notExpectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT),
                    NOT_EXPECT_TIMEOUT);

            getOnMainSync(() -> imm.hideSoftInputFromWindow(
                    nonFocusedEditText.getWindowToken(), 0));
            // IME was never shown, so there should be no hideSoftInput.
            notExpectEvent(stream, hideSoftInputMatcher(), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        }
    }

    @Test
    public void testToggleSoftInput() throws Exception {
        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker);

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // Test toggleSoftInputFromWindow() flow
            final InputMethodManager imm = mTestActivity.getSystemService(InputMethodManager.class);
            runOnMainSync(() -> imm.toggleSoftInputFromWindow(editText.getWindowToken(), 0, 0));

            expectEvent(
                    stream.copy(),
                    showSoftInputMatcher(InputMethod.SHOW_EXPLICIT),
                    DEFAULT_TIMEOUT);
            expectEvent(stream.copy(), editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Calling toggleSoftInputFromWindow() must hide the IME.
            runOnMainSync(() -> imm.toggleSoftInputFromWindow(editText.getWindowToken(), 0, 0));

            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        }
    }

    @Test
    public void testShowHideKeyboardOnWebView() throws Exception {
        final PackageManager pm =
                mInstrumentation.getContext().getPackageManager();
        assumeTrue(pm.hasSystemFeature("android.software.webview"));

        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();
            final WebView webView = TestWebView.launchTestWebViewActivity(DEFAULT_TIMEOUT, marker);
            assertNotNull("WebView must exist", webView);
            expectImeInvisible(DEFAULT_TIMEOUT);

            try (var touch = new UinputTouchScreen(mInstrumentation, webView.getDisplay())) {
                touch.tapOnViewCenter(webView);
            }
            expectEvent(
                    stream.copy(),
                    showSoftInputMatcher(InputMethod.SHOW_EXPLICIT),
                    DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);
        }
    }

    @Test
    public void testShowHideKeyboardWithInterval() throws Exception {
        final InputMethodManager imm = mInstrumentation
                .getTargetContext().getSystemService(InputMethodManager.class);

        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker);
            expectImeInvisible(DEFAULT_TIMEOUT);

            runOnMainSync(() -> imm.showSoftInput(editText, 0));
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Intervals = 10, 20, 30, ..., 100, 150, 200, ...
            final List<Integer> intervals = new ArrayList<>();
            for (int i = 10; i < 100; i += 10) intervals.add(i);
            for (int i = 100; i < 500; i += 50) intervals.add(i);
            // Regression test for b/221483132.
            // WindowInsetsController tries to clean up IME window after IME hide animation is done.
            // Makes sure that IMM#showSoftInput during IME hide animation cancels the cleanup.
            for (int intervalMillis : intervals) {
                runOnMainSync(() -> imm.hideSoftInputFromWindow(editText.getWindowToken(), 0));
                SystemClock.sleep(intervalMillis);
                runOnMainSync(() -> imm.showSoftInput(editText, 0));
                expectImeVisible(
                        DEFAULT_TIMEOUT, "IME should be visible. Interval = " + intervalMillis);
            }
        }
    }

    /**
     * Verifies that a hideSoftInputFromWindow call just after a showSoftInput call can succeed.
     *
     * <p>This is a regression test for Bug 21727232.</p>
     */
    @Test
    public void testShowHideKeyboardImmediately() throws Exception {
        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker);

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);

            final var imm = mTestActivity.getSystemService(InputMethodManager.class);
            assertTrue("hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(editText)));

            // Issue a command with no effect to wait until MockIme becomes idle
            expectCommand(stream, imeSession.callGetWindowLayoutInfo(), DEFAULT_TIMEOUT);
            // Copy event stream to check assertion starting from the start of the stream
            notExpectEvent(imeSession.openEventStream(), editorMatcher("onStartInputView", marker),
                    0);

            // Test calling showSoftInput() immediately followed by hideSoftInputFromWindow()
            runOnMainSyncWithRethrowing(() -> {
                assertTrue("showSoftInput must success if the View has IME focus",
                        imm.showSoftInput(editText, 0 /* flags */));
                assertTrue("hideSoftInputFromWindow must success when called right"
                                + " after showSoftInput",
                        imm.hideSoftInputFromWindow(editText.getWindowToken(), 0 /* flags */));
            });

            // Assert showSoftInput() flow was observed
            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);

            // Assert hideSoftInputFromWindow() flow was observed
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
        }
    }

    @Test
    @Ignore("b/418178877")
    public void testShowSoftInputWithShowForcedFlagWhenAppIsLeaving() throws Exception {
        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();

            // Launch a simple test activity
            final TestActivity testActivity = TestActivity.startSync(activity -> {
                activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                return new LinearLayout(activity);
            });
            TestUtils.waitOnMainUntil(testActivity::hasWindowFocus, DEFAULT_TIMEOUT);

            // Launch a test editor activity
            final String marker = getTestMarker();
            final AtomicReference<EditText> ediTextRef = new AtomicReference<>();
            final TestActivity testEditorActivity =
                    new TestActivity.Starter().asNewTask().startSync(activity -> {
                        final LinearLayout layout = new LinearLayout(activity);
                        layout.setOrientation(LinearLayout.VERTICAL);

                        final EditText focusedEditText = new EditText(activity);
                        focusedEditText.setHint("focused editText");
                        focusedEditText.setPrivateImeOptions(marker);
                        focusedEditText.requestFocus();
                        layout.addView(focusedEditText);
                        ediTextRef.set(focusedEditText);
                        return layout;
                    }, TestActivity.class);

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            final InputMethodManager imm = testActivity.getSystemService(InputMethodManager.class);
            assertTrue("hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(ediTextRef.get())));

            // Test showSoftInput() flow with adding SHOW_FORCED flag
            assertTrue("showSoftInput must success if the View has IME focus",
                    getOnMainSync(() ->
                            imm.showSoftInput(ediTextRef.get(), InputMethodManager.SHOW_FORCED)));

            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Finish testEditorActivity
            runOnMainSync(testEditorActivity::finish);

            notExpectEvent(stream, eventMatcher("showSoftInput"),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        }
    }

    @Test
    public void testFloatingImeHideKeyboardAfterBackPressed() throws Exception {
        final Instrumentation instrumentation = mInstrumentation;

        // Initial MockIme with floating IME settings.
        try (MockImeSession imeSession = MockImeSession.create(
                instrumentation.getContext(), instrumentation.getUiAutomation(),
                getFloatingImeSettings(Color.BLACK))) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker);

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            final InputMethodManager imm = mTestActivity.getSystemService(InputMethodManager.class);
            assertTrue("hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(editText)));

            // Test showSoftInput() flow
            assertTrue("showSoftInput must success if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText, 0)));

            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Pressing back key, expect soft-keyboard will become invisible.
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        }
    }

    @Test
    public void testImeVisibilityWhenDismissingDialogWithImeFocused() throws Exception {
        // TODO(b/391378502): Write an equivalent test for Android Multi-Window surface.
        assumeFalse(
                "Skip in automotive multi-window: IME attaches to display, but test "
                        + "requires it on the activity.",
                isAutomotiveMultiWindow());

        final Instrumentation instrumentation = mInstrumentation;
        try (MockImeSession imeSession = MockImeSession.create(
                instrumentation.getContext(),
                instrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();

            // Launch a simple test activity.
            // The activity must be fullscreen to give the test activity the control of ime insets.
            final TestActivity testActivity =
                    new TestActivity.Starter()
                            .withWindowingMode(WINDOWING_MODE_FULLSCREEN)
                            .asNewTask()
                            .startSync(LinearLayout::new, TestActivity.class);

            // Launch a dialog
            final String marker = getTestMarker();
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            final AtomicReference<AlertDialog> dialogRef = new AtomicReference<>();
            TestUtils.runOnMainSync(() -> {
                final EditText editText = new EditText(testActivity);
                editText.setHint("focused editText");
                editText.setPrivateImeOptions(marker);
                editText.requestFocus();
                final AlertDialog dialog = new AlertDialog.Builder(testActivity)
                        .setView(editText)
                        .create();
                final WindowInsetsController.OnControllableInsetsChangedListener listener =
                        new WindowInsetsController.OnControllableInsetsChangedListener() {
                            @Override
                            public void onControllableInsetsChanged(
                                    @NonNull WindowInsetsController controller, int typeMask) {
                                if ((typeMask & ime()) != 0) {
                                    editText.getWindowInsetsController()
                                            .removeOnControllableInsetsChangedListener(this);
                                    editText.getWindowInsetsController().show(ime());
                                }
                            }
                        };
                dialog.show();
                editText.getWindowInsetsController().addOnControllableInsetsChangedListener(
                        listener);
                editTextRef.set(editText);
                dialogRef.set(dialog);
            });
            TestUtils.waitOnMainUntil(
                    () -> dialogRef.get().isShowing() && editTextRef.get().hasFocus(),
                    DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            expectEvent(stream, eventMatcher("showSoftInput"), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Hide keyboard and dismiss dialog.
            TestUtils.runOnMainSync(() -> {
                editTextRef.get().getWindowInsetsController().hide(ime());
                dialogRef.get().dismiss();
            });

            // Expect onFinishInput called and keyboard should hide successfully.
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // onWindowVisibilityChanged event can be out of sequence. Creating
            // a copy of the ImeEventStream to handle this event.
            final ImeEventStream streamCopy = stream.copy();

            // Expect fallback input connection started and keyboard invisible after activity
            // focused unless avoidable keyboard startup is desired,
            // in which case, no fallback will be started.
            if (!isPreventImeStartup()) {
                final ImeEvent onStart =
                        expectEvent(stream, eventMatcher("onStartInput"), DEFAULT_TIMEOUT);
                assertTrue(onStart.getEnterState().hasFallbackInputConnection());
            }
            TestUtils.waitOnMainUntil(testActivity::hasWindowFocus, DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    streamCopy, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        }
    }

    @RequireVisibleBackgroundUsersNotSupported(reason =
            "Background visible user devices (primarily Android auto) currently doesn't support "
            + "per display interactiveness. So when the screen Off event is sent, "
            + "PowerManager#IsInteractive is still true while driver screen is off as passenger "
            + "screens are on. It also doesn't trigger the code path related to global "
            + "wakefulness in power manager. The test will be enabled once per display "
            + "interactiveness is supported and power manager to IME communication is enabled on "
            + "partial interactiveness. relevant bugs: b/330610015 b/366045308 b/366037029")
    @Test
    public void testImeState_Unspecified_EditorDialogLostFocusAfterUnlocked() throws Exception {
        runImeDoesntReshowAfterKeyguardTest(SOFT_INPUT_STATE_UNSPECIFIED);
    }

    @RequireVisibleBackgroundUsersNotSupported(reason =
            "Background visible user devices (primarily Android auto) currently doesn't support "
            + "per display interactiveness. So when the screen Off event is sent, "
            + "PowerManager#IsInteractive is still true while driver screen is off as passenger "
            + "screens are on. It also doesn't trigger the code path related to global "
            + "wakefulness in power manager. The test will be enabled once per display "
            + "interactiveness is supported and power manager to IME communication is enabled on "
            + "partial interactiveness. relevant bugs: b/330610015 b/366045308 b/366037029")
    @Test
    public void testImeState_Visible_EditorDialogLostFocusAfterUnlocked() throws Exception {
        runImeDoesntReshowAfterKeyguardTest(SOFT_INPUT_STATE_VISIBLE);
    }

    @RequireVisibleBackgroundUsersNotSupported(reason =
            "Background visible user devices (primarily Android auto) currently doesn't support "
            + "per display interactiveness. So when the screen Off event is sent, "
            + "PowerManager#IsInteractive is still true while driver screen is off as passenger "
            + "screens are on. It also doesn't trigger the code path related to global "
            + "wakefulness in power manager. The test will be enabled once per display "
            + "interactiveness is supported and power manager to IME communication is enabled on "
            + "partial interactiveness. relevant bugs: b/330610015 b/366045308 b/366037029")
    @Test
    public void testImeState_AlwaysVisible_EditorDialogLostFocusAfterUnlocked() throws Exception {
        runImeDoesntReshowAfterKeyguardTest(SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }

    @RequireVisibleBackgroundUsersNotSupported(reason =
            "Background visible user devices (primarily Android auto) currently doesn't support "
            + "per display interactiveness. So when the screen Off event is sent, "
            + "PowerManager#IsInteractive is still true while driver screen is off as passenger "
            + "screens are on. It also doesn't trigger the code path related to global "
            + "wakefulness in power manager. The test will be enabled once per display "
            + "interactiveness is supported and power manager to IME communication is enabled on "
            + "partial interactiveness. relevant bugs: b/330610015 b/366045308 b/366037029")
    @Test
    public void testImeState_Hidden_EditorDialogLostFocusAfterUnlocked() throws Exception {
        runImeDoesntReshowAfterKeyguardTest(SOFT_INPUT_STATE_HIDDEN);
    }

    @RequireVisibleBackgroundUsersNotSupported(reason =
            "Background visible user devices (primarily Android auto) currently doesn't support "
            + "per display interactiveness. So when the screen Off event is sent, "
            + "PowerManager#IsInteractive is still true while driver screen is off as passenger "
            + "screens are on. It also doesn't trigger the code path related to global "
            + "wakefulness in power manager. The test will be enabled once per display "
            + "interactiveness is supported and power manager to IME communication is enabled on "
            + "partial interactiveness. relevant bugs: b/330610015 b/366045308 b/366037029")
    @FlakyTest(bugId = 533442409)
    @Test
    public void testImeState_AlwaysHidden_EditorDialogLostFocusAfterUnlocked() throws Exception {
        runImeDoesntReshowAfterKeyguardTest(SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        // TODO(b/486765752): The code below is a temporary workaround for b/459725967, where this
        //  test could finish in a dirty state and cause the next test to misleadingly fail. Simply
        //  attempting to show the IME at the end is sufficient to work around the issue.
        try (MockImeSession imeSession =
                MockImeSession.create(
                        mInstrumentation.getContext(),
                        mInstrumentation.getUiAutomation(),
                        new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker);
            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);

            final InputMethodManager imm = mTestActivity.getSystemService(InputMethodManager.class);
            final int targetDisplayId = getOnMainSync(() ->
                    editText.getDisplay() != null
                            ? editText.getDisplay().getDisplayId()
                            : mUserHelper.getMainDisplayId());
            runOnMainSync(() -> imm.showSoftInput(editText, 0));
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);

            final var wmState = new WindowManagerStateHelper();
            wmState.waitAndAssertImeWindowShownOnDisplay(targetDisplayId);
        }
    }

    private void runImeDoesntReshowAfterKeyguardTest(int softInputState) throws Exception {
        final var wmState = new WindowManagerStateHelper();
        try (MockImeSession imeSession =
                        MockImeSession.create(
                                mInstrumentation.getContext(),
                                mInstrumentation.getUiAutomation(),
                                new ImeSettings.Builder());
                var lockScreenSession =
                        new LockScreenSession(
                                mInstrumentation, wmState, LockScreenSession.LockType.PASSWORD)) {
            final ImeEventStream stream = imeSession.openEventStream();
            // Launch a simple test activity
            final TestActivity testActivity = TestActivity.startSync(LinearLayout::new);

            // Launch a dialog and show keyboard
            final String marker = getTestMarker();
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            final AtomicReference<AlertDialog> dialogRef = new AtomicReference<>();
            TestUtils.runOnMainSync(() -> {
                final EditText editText = new EditText(testActivity);
                editText.setHint("focused editText");
                editText.setPrivateImeOptions(marker);
                editText.requestFocus();
                final AlertDialog dialog = new AlertDialog.Builder(testActivity)
                        .setView(editText)
                        .create();
                dialog.getWindow().setSoftInputMode(softInputState);
                // Tracking onFocusChange callback for debugging purpose.
                editText.setOnFocusChangeListener((v, hasFocus) -> {
                    if (Log.isLoggable(TAG, Log.VERBOSE)) {
                        Log.v(TAG, "Editor " + editText + " hasFocus=" + hasFocus, new Throwable());
                    }
                });
                dialog.show();
                editText.getWindowInsetsController().show(ime());
                editTextRef.set(editText);
                dialogRef.set(dialog);
            });

            try (AutoCloseableWrapper<AlertDialog> dialogCloseWrapper = AutoCloseableWrapper.create(
                    dialogRef.get(), dialog -> TestUtils.runOnMainSync(dialog::dismiss))) {
                TestUtils.waitOnMainUntil(
                        () -> dialogRef.get().isShowing() && editTextRef.get().hasFocus(),
                        DEFAULT_TIMEOUT);
                expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
                expectEvent(stream, eventMatcher("showSoftInput"), DEFAULT_TIMEOUT);
                // Copy the event stream to verify both events in case expectEvent missed the
                // event verification if the actual event sequence has flipped.
                expectEvent(
                        stream.copy(), editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
                expectEventWithKeyValue(
                        stream.copy(),
                        "onWindowVisibilityChanged",
                        "visible",
                        View.VISIBLE,
                        DEFAULT_TIMEOUT);
                expectImeVisible(DEFAULT_TIMEOUT);

                lockScreenSession.sleepDevice();
                // Clear editor focus after screen-off
                TestUtils.runOnMainSync(editTextRef.get()::clearFocus);

                TestUtils.waitOnMainUntil(
                        () -> editTextRef.get().getWindowVisibility() != VISIBLE, DEFAULT_TIMEOUT);
                expectEvent(stream, onFinishInputViewMatcher(true), DEFAULT_TIMEOUT);
                if (imeSession.isFinishInputNoFallbackConnectionEnabled()) {
                    // When IME enabled the new app compat behavior to finish input without fallback
                    // input connection when device interactive state changed,
                    // we expect onFinishInput happens without any additional fallback input
                    // connection started and no showShowSoftInput requested.
                    expectEvent(stream, eventMatcher("onFinishInput"), DEFAULT_TIMEOUT);
                    notExpectEvent(stream, eventMatcher("showSoftInput"),
                            NOT_EXPECT_TIMEOUT);
                } else {
                    // For legacy IME, the fallback input connection will start after screen-off.
                    expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
                    expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
                    // Expect showSoftInput comes when system notify InsetsController to apply
                    // show IME insets after IME input target updated.
                    expectEvent(stream, eventMatcher("showSoftInput"), DEFAULT_TIMEOUT);
                    notExpectEvent(stream, hideSoftInputMatcher(), NOT_EXPECT_TIMEOUT);
                }

                // Verify IME will invisible after device unlocked
                // Use the MockIme injection fix if a secure lock is active;
                // otherwise, fall back to swiping.
                if (lockScreenSession.hasActiveLock()) {
                    showLockBouncerAndUnlock(lockScreenSession, stream, imeSession);
                } else {
                    lockScreenSession.unlock();
                }

                TestUtils.waitOnMainUntil(
                        () -> editTextRef.get().hasWindowFocus() && !editTextRef.get().hasFocus(),
                        DEFAULT_TIMEOUT);
                if (isPreventImeStartup()) {
                    // If preventImeStartup is enabled, the IME will be unbound rather than hidden
                    final InputMethodManager imm =
                            testActivity.getSystemService(InputMethodManager.class);
                    assertFalse(imm.isImeBoundForTesting());
                } else {
                    // Expect hideSoftInput will be called by IMMS when the same window focused
                    // since the editText view focus has been cleared.
                    expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
                    if (!imeSession.isFinishInputNoFallbackConnectionEnabled()) {
                        expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
                    }
                }
                expectImeInvisible(DEFAULT_TIMEOUT);
            }
        }
    }

    private static void showLockBouncerAndUnlock(LockScreenSession lockScreenSession,
            ImeEventStream stream,
            MockImeSession imeSession) throws TimeoutException {
        // Show lock bouncer first.
        lockScreenSession.showBouncer();

        // Wait for MockIme to be visible and ready before committing text
        expectEvent(stream, editorMatcherPassword("onStartInputView"), DEFAULT_TIMEOUT);

        imeSession.callCommitText(LockScreenSession.LockType.PASSWORD.mCredential,
                /* newCursorPosition= */ 1);
        imeSession.callSendDefaultEditorAction(/* fromEnterKey= */ true);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_REPORT_ANIMATING_INSETS_TYPES)
    public void testImeVisibleAfterRotationAndUnlockWithConfigChanges() throws Exception {
        final var wmState = new WindowManagerStateHelper();
        try (var orientationSession = new FixedDeviceOrientationSession(Orientation.PORTRAIT);
             var lockScreenSession = new LockScreenSession(mInstrumentation, wmState);
             MockImeSession imeSession = MockImeSession.create(mInstrumentation.getContext(),
                     mInstrumentation.getUiAutomation(), new ImeSettings.Builder()
                             .setInputViewHeight(NEW_KEYBOARD_HEIGHT))) {
            final ImeEventStream stream = imeSession.openEventStream();

            orientationSession.setDeviceOrientation(Orientation.LANDSCAPE);

            // show keyboard
            final String marker = getTestMarker();

            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            // Launch a simple test activity that handles configuration changes
            TestActivity testActivity = TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                layout.addView(editText);
                editTextRef.set(editText);
                editText.setHint("focused editText");
                editText.setPrivateImeOptions(marker);
                editText.requestFocus();
                activity.getWindow().getDecorView().getWindowInsetsController().show(ime());
                return layout;
            });
            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            expectEvent(stream, eventMatcher("showSoftInput"), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Wait until screen is turned off before rotating
            lockScreenSession.sleepDevice();
            wmState.waitForNonActivityWindowFocused();

            orientationSession.setDeviceOrientation(Orientation.PORTRAIT);

            // Unlock and verify that the IME is showing again
            lockScreenSession.unlock();
            assertTrue("TestActivity should be focused after wakeup",
                    wmState.waitForFocusedActivity(testActivity.getComponentName()));
            assertTrue("EditText should remain focused after wakeup",
                    editTextRef.get().isFocused());

            expectImeVisible(DEFAULT_TIMEOUT);
        }
    }

    @Test
    public void testImeVisibilityWhenImeTransitionBetweenActivities() throws Exception {
        try (MockImeSession imeSession =
                MockImeSession.create(
                        mInstrumentation.getContext(),
                        mInstrumentation.getUiAutomation(),
                        new ImeSettings.Builder()
                                .setInputViewHeight(NEW_KEYBOARD_HEIGHT)
                                .setDrawsBehindNavBar(true))) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();

            AtomicReference<EditText> editTextRef = new AtomicReference<>();
            // Launch test activity with focusing editor
            final TestActivity testActivity =
                    TestActivity.startSync(
                            activity -> {
                                final LinearLayout layout = new LinearLayout(activity);
                                layout.setOrientation(LinearLayout.VERTICAL);
                                layout.setGravity(Gravity.BOTTOM);
                                final EditText editText = new EditText(activity);
                                editTextRef.set(editText);
                                editText.setHint("focused editText");
                                editText.setPrivateImeOptions(marker);
                                editText.requestFocus();
                                layout.addView(editText);
                                final View decorView = activity.getWindow().getDecorView();
                                decorView.setFitsSystemWindows(true);
                                decorView.getWindowInsetsController().show(ime());
                                return layout;
                            });
            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            expectEvent(stream, eventMatcher("showSoftInput"), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);
            // Wait for layout being stable in case insets visibility might not align with the
            // input view visibility.
            waitForInputViewLayoutStable(stream, LAYOUT_STABLE_THRESHOLD);

            WindowInsets initialRootWindowInsets =
                    testActivity.getWindow().getDecorView().getRootWindowInsets();

            // Launch another test activity from another process with popup dialog.
            MockTestActivityUtil.launchSync(
                    DEFAULT_TIMEOUT.toMillis(),
                    Map.of(MockTestActivityUtil.EXTRA_KEY_SHOW_DIALOG, "true"));
            BySelector dialogSelector = By.clazz(AlertDialog.class).depth(0);
            UiDevice uiDevice = UiDevice.getInstance(mInstrumentation);
            assertNotNull(
                    uiDevice.wait(Until.hasObject(dialogSelector), DEFAULT_TIMEOUT.toMillis()));

            // Dismiss dialog and back to original test activity
            MockTestActivityUtil.sendBroadcastAction(
                    MockTestActivityUtil.EXTRA_DISMISS_DIALOG, mUserHelper.getUserId());

            // Verify keyboard visibility should aligned with IME insets visibility.
            TestUtils.waitOnMainUntil(
                    () ->
                            testActivity.getWindow().getDecorView().getVisibility() == VISIBLE
                                    && testActivity.getWindow().getDecorView().hasWindowFocus(),
                    DEFAULT_TIMEOUT);
            // Wait for layout being stable in case insets visibility might not align with the
            // input view visibility.
            waitForInputViewLayoutStable(stream, LAYOUT_STABLE_THRESHOLD);

            if (initialRootWindowInsets.isVisible(WindowInsets.Type.ime())) {
                expectImeVisible(DEFAULT_TIMEOUT);
            } else {
                expectImeInvisible(DEFAULT_TIMEOUT);
            }
            assertEquals(
                    initialRootWindowInsets.getInsets(WindowInsets.Type.ime()),
                    testActivity
                            .getWindow()
                            .getDecorView()
                            .getRootWindowInsets()
                            .getInsets(WindowInsets.Type.ime()));
        }
    }

    @Test
    public void testImeInvisibleWhenForceStopPkgProcess() throws Exception {
        try (MockImeSession imeSession =
                MockImeSession.create(
                        mInstrumentation.getContext(),
                        mInstrumentation.getUiAutomation(),
                        new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();

            // Make sure that MockIme isn't shown in the initial state.
            final ImeLayoutInfo lastLayout =
                    waitForInputViewLayoutStable(stream, LAYOUT_STABLE_THRESHOLD);
            assertNull(lastLayout);
            expectImeInvisible(DEFAULT_TIMEOUT);
            // Flush all the events happened before launching the test Activity.
            stream.skipAll();

            // Launch test activity with focusing an editor from remote process and expect the
            // IME is visible.
            try (AutoCloseable closable =
                    MockTestActivityUtil.launchSync(
                            DEFAULT_TIMEOUT.toMillis(),
                            Map.of(MockTestActivityUtil.EXTRA_KEY_PRIVATE_IME_OPTIONS, marker))) {
                expectEvent(stream, eventMatcher("bindInput"), DEFAULT_TIMEOUT);
                expectEvent(
                        stream, editorMatcher("onStartInput", marker), SYSTEM_OPERATION_TIMEOUT);
                expectImeInvisible(DEFAULT_TIMEOUT);

                // Request showSoftInput, expect the request is valid and soft-keyboard visible.
                MockTestActivityUtil.sendBroadcastAction(
                        MockTestActivityUtil.EXTRA_SHOW_SOFT_INPUT, mUserHelper.getUserId());
                expectEvent(stream, eventMatcher("showSoftInput"), DEFAULT_TIMEOUT);
                expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
                expectEventWithKeyValue(
                        stream,
                        "onWindowVisibilityChanged",
                        "visible",
                        View.VISIBLE,
                        DEFAULT_TIMEOUT);
                expectImeVisible(DEFAULT_TIMEOUT);

                // Force stop test app package, and then expect IME should be invisible after the
                // remote process stopped by forceStopPackage.
                MockTestActivityUtil.forceStopPackage();
                expectEvent(stream, eventMatcher("unbindInput"), DEFAULT_TIMEOUT);
                expectImeInvisible(DEFAULT_TIMEOUT);
            }
        }
    }

    private void verifyBackEventsBypassImeWithBackDisposition(
            int backDisposition, boolean expectBypassIme, boolean predictiveBack) throws Exception {
        final var instrumentation = InstrumentationRegistry.getInstrumentation();
        final var context = instrumentation.getTargetContext();
        final boolean onBackCallbackEnabled =
                context.getApplicationInfo().isOnBackInvokedCallbackEnabled();

        try (var imeSession =
                MockImeSession.create(
                        context,
                        instrumentation.getUiAutomation(),
                        new ImeSettings.Builder().setOnBackCallbackEnabled(true))) {
            context.getApplicationInfo().setEnableOnBackInvokedCallback(predictiveBack);

            final var stream = imeSession.openEventStream();
            final var marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final var editText = launchTestActivity(marker);
            final var backCallbackInvocationCount = new AtomicInteger();
            final var testActivity = (TestActivity) editText.getContext();
            runOnMainSync(() -> testActivity
                    .getOnBackInvokedDispatcher()
                    .registerOnBackInvokedCallback(
                            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                            backCallbackInvocationCount::getAndIncrement));

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
            // Set back disposition
            expectCommand(
                    stream, imeSession.callSetBackDisposition(backDisposition), DEFAULT_TIMEOUT);

            final var imm = editText.getContext().getSystemService(InputMethodManager.class);
            assertNotNull("InputMethodManager should be found", imm);
            assertTrue(
                    "hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(editText)));
            assertTrue(
                    "showSoftInput must success if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText, 0)));
            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Send back event
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);

            if (expectBypassIme) {
                // back event bypasses IME and is directly sent to app
                assertEquals(1, backCallbackInvocationCount.get());
                expectImeVisible(DEFAULT_TIMEOUT);
            } else {
                // back event is sent to IME and hides IME
                assertEquals(0, backCallbackInvocationCount.get());
                expectImeInvisible(DEFAULT_TIMEOUT);
            }
        } finally {
            context.getApplicationInfo().setEnableOnBackInvokedCallback(onBackCallbackEnabled);
        }
    }


    @Test
    public void testBackBehaviour_backDispositionAdjustNothing_predictiveBack() throws Exception {
        verifyBackEventsBypassImeWithBackDisposition(
                BACK_DISPOSITION_ADJUST_NOTHING,
                /* expectBypassIme= */ true,
                /* predictiveBack= */ true);
    }

    @Test
    public void testBackBehaviour_backDispositionDefault_predictiveBack() throws Exception {
        verifyBackEventsBypassImeWithBackDisposition(
                BACK_DISPOSITION_DEFAULT,
                /* expectBypassIme= */ false,
                /* predictiveBack= */ true);
    }

    @Test
    public void testBackBehaviour_backDispositionAdjustNothing_legacyBack() throws Exception {
        verifyBackEventsBypassImeWithBackDisposition(
                BACK_DISPOSITION_ADJUST_NOTHING,
                /* expectBypassIme= */ false,
                /* predictiveBack= */ false);
    }

    @Test
    public void testBackBehaviour_backDispositionDefault_legacyBack() throws Exception {
        verifyBackEventsBypassImeWithBackDisposition(
                BACK_DISPOSITION_DEFAULT,
                /* expectBypassIme= */ false,
                /* predictiveBack= */ false);
    }

    @Test
    public void testRestoreImeVisibility() throws Exception {
        // TODO(b/226110728): Remove after we can send ime restore signal to DisplayAreaOrganizer.
        assumeFalse(isImeOrganized(DEFAULT_DISPLAY));
        runRestoreImeVisibility(TestSoftInputMode.UNCHANGED_WITH_BACKWARD_NAV, true);
    }

    @Test
    public void testRestoreImeVisibility_noRestoreForAlwaysHidden() throws Exception {
        runRestoreImeVisibility(TestSoftInputMode.ALWAYS_HIDDEN_WITH_BACKWARD_NAV, false);
    }

    @Test
    public void testRestoreImeVisibility_noRestoreForHiddenWithForwardNav() throws Exception {
        runRestoreImeVisibility(TestSoftInputMode.HIDDEN_WITH_FORWARD_NAV, false);
    }

    /**
     * Test case for Bug 225028378.
     *
     * <p>This test ensures that showing a non-ime-focusable window with {@link
     * WindowManager.LayoutParams#FLAG_ALT_FOCUSABLE_IM} will be on top of the IME.
     */
    @Test
    public void testNonImeFocusablePopupWindow_onTopOfIme() throws Exception {
        final Instrumentation instrumentation = mInstrumentation;

        final String marker = getTestMarker();
        final AtomicReference<EditText> editorRef = new AtomicReference<>();
        final TestActivity testActivity =
                new TestActivity.Starter()
                        .asNewTask()
                        .withWindowingMode(WINDOWING_MODE_FULLSCREEN)
                        .startSync(
                                activity -> {
                                    final LinearLayout layout = new LinearLayout(activity);
                                    layout.setOrientation(LinearLayout.VERTICAL);
                                    layout.setGravity(Gravity.BOTTOM);
                                    final EditText editText = new EditText(activity);
                                    editorRef.set(editText);
                                    editText.setHint("focused editText");
                                    editText.setPrivateImeOptions(marker);
                                    editText.requestFocus();
                                    layout.addView(editText);
                                    return layout;
                                },
                                TestActivity.class);

        try (MockImeSession imeSession =
                MockImeSession.create(
                        mInstrumentation.getContext(),
                        mInstrumentation.getUiAutomation(),
                        new ImeSettings.Builder()
                                .setInputViewHeight(calculateNewKeyboardHeight(testActivity)))) {
            final ImeEventStream stream = imeSession.openEventStream();
            // Show IME.
            runOnMainSync(
                    () ->
                            editorRef
                                    .get()
                                    .getContext()
                                    .getSystemService(InputMethodManager.class)
                                    .showSoftInput(editorRef.get(), 0));

            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Create then show a Dialog.
            try (AutoCloseableWrapper<Dialog> dialogWrapper =
                    createDialogWrapper(editorRef.get())) {
                instrumentation.waitForIdleSync();
                // Verify IME became invisible when the Dialog is shown.
                // Note: the IME is partially visible behind dimmed layer and it won't match
                // the screenshot.
                // TODO(b/552520812): Follow up with the long term decision on handling
                // this test under multi-window environment.
                if (getWindowingMode(editorRef.get()) == WINDOWING_MODE_FULLSCREEN) {
                    expectImeInvisible(NOT_EXPECT_TIMEOUT);
                }
                notExpectEvent(stream, eventMatcher("onFinishInputView"), NOT_EXPECT_TIMEOUT);

                runOnMainSync(() -> dialogWrapper.get().dismiss());
                // Verify IME became visible when the Dialog has dismissed.
                expectImeVisible(DEFAULT_TIMEOUT);
            }
        }
    }

    /**
     * Test case for Bug 228766370.
     *
     * <p>This test ensures that IME will visible on an ime-focusable overlay window when another
     * activity behind the overlay that requests to show IME.
     */
    @Test
    public void testImeVisibleOnImeFocusableOverlay() throws Exception {
        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder()
                        .setInputViewHeight(NEW_KEYBOARD_HEIGHT)
                        .setDrawsBehindNavBar(true))) {
            final ImeEventStream stream = imeSession.openEventStream();
            TestActivity testActivity = TestActivity.startSync(activity -> {
                final View view = new View(activity);
                view.setLayoutParams(new LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
                return view;
            });

            // Show an overlay with "IME Focusable" (NOT_FOCUSABLE | ALT_FOCUSABLE_IM) flags.
            runOnMainSync(() -> SystemUtil.runWithShellPermissionIdentity(() ->
                    testActivity.showOverlayWindow(true /* imeFocusable */)));
            mInstrumentation.waitForIdleSync();

            // Start a next activity to expect IME should visible on top of the overlay.
            final String marker = getTestMarker();
            final AtomicReference<EditText> editorRef = new AtomicReference<>();
            new TestActivity.Starter().asNewTask().startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setGravity(Gravity.BOTTOM);
                final EditText editText = new EditText(activity);
                editorRef.set(editText);
                editText.setHint("focused editText");
                editText.setPrivateImeOptions(marker);
                editText.requestFocus();
                layout.addView(editText);
                return layout;
            }, TestActivity.class);
            // Show IME.
            runOnMainSync(() -> editorRef.get().getContext().getSystemService(
                    InputMethodManager.class).showSoftInput(editorRef.get(), 0));

            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);
        }
    }

    private enum TestSoftInputMode {
        UNCHANGED_WITH_BACKWARD_NAV,
        ALWAYS_HIDDEN_WITH_BACKWARD_NAV,
        HIDDEN_WITH_FORWARD_NAV
    }

    private void runRestoreImeVisibility(TestSoftInputMode mode, boolean expectImeVisible)
            throws Exception {
        final Instrumentation instrumentation = mInstrumentation;
        final WindowManager wm = instrumentation.getContext().getSystemService(WindowManager.class);
        // As restoring IME visibility behavior is only available when TaskSnapshot mechanism
        // enabled, skip the test when TaskSnapshot is not supported.
        assumeTrue("Restoring IME visibility not available when TaskSnapshot unsupported",
                wm.isTaskSnapshotSupported());

        try (MockImeSession imeSession = MockImeSession.create(
                instrumentation.getContext(), instrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String markerForActivity1 = getTestMarker(FIRST_EDIT_TEXT_TAG);
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            // Launch a test activity with focusing editText to show keyboard
            TestActivity.startSync(
                    activity -> {
                        final LinearLayout layout = new LinearLayout(activity);
                        final EditText editText = new EditText(activity);
                        editTextRef.set(editText);
                        editText.setHint("focused editText");
                        editText.setPrivateImeOptions(markerForActivity1);
                        editText.requestFocus();
                        layout.addView(editText);
                        activity.getWindow().getDecorView().getWindowInsetsController().show(ime());
                        if (mode == TestSoftInputMode.ALWAYS_HIDDEN_WITH_BACKWARD_NAV) {
                            activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                        }
                        return layout;
                    });

            expectEvent(stream, editorMatcher("onStartInput", markerForActivity1), DEFAULT_TIMEOUT);
            expectEvent(
                    stream, editorMatcher("onStartInputView", markerForActivity1), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Launch another app task activity to hide keyboard
            final TestActivity secondActivity =
                    new TestActivity.Starter()
                            .asNewTask()
                            .startSync(
                                    activity -> {
                                        activity.getWindow()
                                                .setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                                        return new LinearLayout(activity);
                                    },
                                    TestActivity.class);
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            if (mode == TestSoftInputMode.HIDDEN_WITH_FORWARD_NAV) {
                // Start new TestActivity on the same task with STATE_HIDDEN softInputMode.
                final String markerForActivity2 = getTestMarker(SECOND_EDIT_TEXT_TAG);
                new TestActivity.Starter().asSameTaskAndClearTop().startSync(activity -> {
                            final LinearLayout layout = new LinearLayout(activity);
                            final EditText editText = new EditText(activity);
                            editText.setHint("focused editText");
                            editText.setPrivateImeOptions(markerForActivity2);
                            editText.requestFocus();
                            layout.addView(editText);
                            activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_HIDDEN);
                            return layout;
                        }, TestActivity.class);
                expectEvent(
                        stream, editorMatcher("onStartInput", markerForActivity2), DEFAULT_TIMEOUT);
            } else {
                // Finish the second activity to go back to the first test activity
                runOnMainSync(secondActivity::finish);
                expectEvent(
                        stream, editorMatcher("onStartInput", markerForActivity1), DEFAULT_TIMEOUT);
            }

            // Expect the IME visibility according to expectImeVisible
            // The expected result could be:
            //  1) The system can restore the IME visibility to show IME up when navigated back to
            //     the original app task, even the IME is hidden when switching to the next task.
            //  2) The system won't restore the IME visibility in some softInputMode cases.
            if (expectImeVisible) {
                expectImeVisible(DEFAULT_TIMEOUT);
            } else {
                expectImeInvisible(DEFAULT_TIMEOUT);
            }
        }
    }

    /**
     * Test case for Bug 254624767.
     *
     * <p>This test ensures that when the app requests to show/hide IME according to the IME insets
     * visibility with {@link WindowInsets#isVisible(int)} during switching apps, verify the system
     * dispatches the IME insets visibility to the app correctly during that time. </p>
     */
    @Test
    public void testImeInsetsInvisibleAfterBackingFromImeHiddenActivity() throws Exception {
        assumeFalse(isPreventImeStartup());
        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);

            // Launch the first activity
            final EditText editText = launchTestActivity(marker);
            AtomicReference<CountDownLatch> imeInsetsHiddenLatchRef = new AtomicReference<>();
            expectEvent(stream, editorMatcher("onStartInput", marker), SYSTEM_OPERATION_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            TestUtils.runOnMainSync(() -> {
                        // Show IME with WindowInsets API and register onApplyWindowInsetsListener
                        editText.getRootView().setOnApplyWindowInsetsListener(
                                (v, insets) -> {
                                    if (!insets.isVisible(WindowInsets.Type.ime())) {
                                        if (imeInsetsHiddenLatchRef.get() != null) {
                                            imeInsetsHiddenLatchRef.get().countDown();
                                        }
                                    }
                                    return v.onApplyWindowInsets(insets);
                                });
                        editText.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
                            // Test scenario: emulate the issue app implements to show IME when
                            // focusing back if the last requested IME insets visibility is true.
                            // And hides IME with clearing the editor focus when the app focus-out.
                            if (hasFocus) {
                                final boolean hasImeShown =
                                        editText.getRootWindowInsets().isVisible(ime());
                                if (hasImeShown) {
                                    editText.getWindowInsetsController().show(ime());
                                }
                            } else {
                                editText.getWindowInsetsController().hide(ime());
                                editText.clearFocus();
                            }
                        });
                        editText.getWindowInsetsController().show(ime());
                    }
            );
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Launch the second test activity with expecting to hide the IME.
            final TestActivity secondActivity = new TestActivity.Starter()
                    .asNewTask().startSync(activity -> {
                        activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                        return new LinearLayout(activity);
                    }, TestActivity.class);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // Back to first activity
            imeInsetsHiddenLatchRef.set(new CountDownLatch(1));
            runOnMainSync(secondActivity::onBackPressed);

            // Verify the visibility of IME insets should be hidden in onApplyWindowInsets and
            // expect the first activity hides the IME according to the received IME insets
            // visibility when backing from the second activity.
            imeInsetsHiddenLatchRef.get().await(DEFAULT_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        }
    }

    /**
     * Test case for Bug 256739702.
     *
     * <p>This test ensures that when "android:screenSize|Orientation" is not set and the keyboard
     * is shown implicitly in fullscreen mode, it will not disappear after the user rotates screen.
     */
    @Test
    @RequiresFlagsEnabled(
            Flags
                    .FLAG_DISABLE_IME_RESTORE_ON_ACTIVITY_CREATE) // Flaky without flag; see
                                                                  // b/419921374
    public void testRotateScreenWithKeyboardShownImplicitly() throws Exception {
        // Set FullscreenModePolicy as OS_DEFAULT to call the original
        // InputMethodService#onEvaluateFullscreenMode()
        try (var orientationSession = new FixedDeviceOrientationSession(Orientation.PORTRAIT);
                MockImeSession imeSession =
                        MockImeSession.create(
                                mInstrumentation.getContext(),
                                mInstrumentation.getUiAutomation(),
                                new ImeSettings.Builder()
                                        .setFullscreenModePolicy(
                                                ImeSettings.FullscreenModePolicy.OS_DEFAULT))) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            // TestActivity2 is identical to TestActivity but doesn't handle any configChanges.
            // Forcing fullscreen as only the fullscreen mode windows will get rotation update.
            final EditText editText = launchTestActivity2(marker, /* forceFullscreen= */ true);

            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
            final InputMethodManager imm = editText.getContext().getSystemService(
                    InputMethodManager.class);

            assertTrue("hasActiveInputConnection() must return true if the View has IME focus",
                    getOnMainSync(() -> imm.hasActiveInputConnection(editText)));
            assumeFalse(
                    "onEvaluateFullscreenMode() should be false for portrait",
                    expectCommand(
                                    stream,
                                    imeSession.callGetOnEvaluateFullscreenMode(),
                                    DEFAULT_TIMEOUT)
                            .getReturnBooleanValue());

            // Call ShowSoftInput() implicitly
            assertTrue("showSoftInput must success if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText,
                            InputMethodManager.SHOW_IMPLICIT)));

            expectEvent(stream, showSoftInputMatcher(0), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Rotate screen to landscape.
            orientationSession.setDeviceOrientation(Orientation.LANDSCAPE);
            if (android.view.inputmethod.Flags.disableImeRestoreOnActivityCreate()) {
                // IME was not explicitly requested again, so it should not be restored.
                expectImeInvisible(DEFAULT_TIMEOUT);
            } else {
                expectImeVisible(DEFAULT_TIMEOUT);
                assertTrue("IME should be in fullscreen mode",
                        getOnMainSync(() -> imm.isFullscreenMode()));
            }
        }
    }


    /**
     * Test case for Bug 425538294
     *
     * <p> This test ensures that the dialog position will still be centered after the IME is shown.
     */
    @Test
    public void testDialogPositionChangedAfterImeIsShown() throws Exception {
        // Test activity is forced fullscreen so that only dialog position would be changed.
        final var testActivity =
                new TestActivity.Starter()
                        .withWindowingMode(WINDOWING_MODE_FULLSCREEN)
                        .asNewTask()
                        .startSync(
                                activity -> {
                                    return new LinearLayout(activity);
                                },
                                TestActivity.class);
        CtsWindowInfoUtils.waitForStableWindowGeometry(LAYOUT_STABLE_THRESHOLD);

        final AtomicReference<AlertDialog> dialogRef = new AtomicReference<>();
        try (MockImeSession imeSession =
                MockImeSession.create(
                        InstrumentationRegistry.getInstrumentation().getContext(),
                        InstrumentationRegistry.getInstrumentation().getUiAutomation(),
                        new ImeSettings.Builder()
                                .setInputViewHeight(calculateNewKeyboardHeight(testActivity))
                                .setDrawsBehindNavBar(true))) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();

            TestUtils.runOnMainSync(
                    () -> {
                        openDialogAndShowIme(testActivity, marker, dialogRef, editTextRef);
                    });

            expectEvent(stream, eventMatcher("onStartInput"), DEFAULT_TIMEOUT);
            expectEvent(stream, eventMatcher("onStartInputView"), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            int[] dialogPositionImeHidden = new int[2];
            int[] dialogPositionImeShown = new int[2];

            final AlertDialog dialog1 = dialogRef.get();
            // Hide the IME first, then the dialog
            TestUtils.runOnMainSync(() -> {
                dialog1.getWindow().getDecorView().getLocationOnScreen(
                        dialogPositionImeShown);
                editTextRef.get().getWindowInsetsController().hide(WindowInsets.Type.ime());
            });
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(
                    stream,
                    onFinishInputViewMatcher(false /* expectedFinishingInput */),
                    DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);

            TestUtils.runOnMainSync(() -> {
                dialog1.getWindow().getDecorView().getLocationOnScreen(
                        dialogPositionImeHidden);
                dialog1.hide();
            });
            TestUtils.waitOnMainUntil(
                    () -> !dialog1.isShowing() && !editTextRef.get().isShown(), DEFAULT_TIMEOUT);
            assertNotEquals("Dialog position when IME is hidden should be different",
                    dialogPositionImeShown[1], dialogPositionImeHidden[1]);

            TestUtils.runOnMainSync(() -> {
                openDialogAndShowIme(testActivity, marker, dialogRef, editTextRef);
            });

            expectEvent(stream, eventMatcher("onStartInput"), DEFAULT_TIMEOUT);
            expectEvent(stream, eventMatcher("onStartInputView"), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            TestUtils.runOnMainSync(() -> {
                // Position of the 2nd shown dialog
                dialogRef.get().getWindow().getDecorView().getLocationOnScreen(
                        dialogPositionImeShown);
            });
            assertNotEquals("Dialog position when IME is shown should be different",
                    dialogPositionImeHidden[1], dialogPositionImeShown[1]);

        } finally {
            // dismiss dialog, in case it wasn't closed properly
            if (dialogRef.get() != null) {
                dialogRef.get().dismiss();
            }
        }
    }

    private int calculateNewKeyboardHeight(TestActivity testActivity) {
        if (!isAutomotiveMultiWindow()) {
            return NEW_KEYBOARD_HEIGHT;
        }
        // To ensure the mock IME overlaps the test dialog in automotive multi-window,
        // set IME height to 50% of test activity wherever it is located.

        // 1. Determine the total display height from maximum window metrics.
        final var display = testActivity.getDisplay();
        final var displayContext = testActivity.createWindowContext(display,
                WindowManager.LayoutParams.TYPE_APPLICATION, /* options= */ null);
        final var windowManager = displayContext.getSystemService(WindowManager.class);
        final var maxWindowMetrics = windowManager.getMaximumWindowMetrics();
        final int totalDisplayHeight = maxWindowMetrics.getBounds().height();

        // 2. Calculate the vertical midpoint of the activity on the screen.
        final var decorView = testActivity.getWindow().getDecorView();
        final int[] locationOnScreen = new int[2];
        decorView.getLocationOnScreen(locationOnScreen);
        final int activityHeight = decorView.getHeight();
        final int activityCenterY = locationOnScreen[1] + (activityHeight / 2);

        // 3. Return the distance from the bottom of the display to the activity midpoint.
        return totalDisplayHeight - activityCenterY;
    }

    private static void openDialogAndShowIme(TestActivity activity, String marker,
            AtomicReference<AlertDialog> dialogRef, AtomicReference<EditText> editTextRef) {
        final EditText editText = new EditText(activity);
        editText.setHint("focused editText");
        editText.setPrivateImeOptions(marker);
        final AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(
                "DialogWithEditText").setCancelable(false).setView(editText).create();
        dialogRef.set(dialog);
        editTextRef.set(editText);

        dialog.show();
        editText.requestFocus();
        editText.getWindowInsetsController().show(WindowInsets.Type.ime());
    }

    /**
     * Test case for Bug 222064495.
     *
     * <p>Test that the IME should be hidden when the IME layering target overlay with
     * "NOT_FOCUSABLE | ALT_FOCUSABLE_IM" flags popup during pressing the recents key to the
     * overview screen.</b>
     */
    @RequireVisibleBackgroundUsersNotSupported(reason =
            "To pass on secondary user on secondary display, this test should use UinputKeyboard "
            + "instead of `mInstrumentation.sendKeyDownUpSync`. b/368974455 will allow "
            + "UinputKeyboard to send KeyEvents to specific displays.")
    @Test
    public void testImeHiddenWhenImeLayeringTargetDelayedToShowInAppSwitch() throws Exception {
        assumeFalse(
                "Skip in automotive multi-window: IME attaches to display, but test "
                        + "requires it on the activity.",
                isAutomotiveMultiWindow());

        assumeTrue(hasRecentsScreen());

        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();

            final TestActivity testActivity = TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                layout.addView(editText);
                editText.setHint("focused editText");
                editText.setPrivateImeOptions(marker);
                editText.requestFocus();
                activity.getWindow().getDecorView().getWindowInsetsController().show(ime());
                return layout;
            });

            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Intentionally showing an overlay with "IME Focusable" (NOT_FOCUSABLE |
            // ALT_FOCUSABLE_IM) flags during pressing the recents key to the overview screen.
            testActivity.getWindow().getDecorView().postDelayed(
                    () -> SystemUtil.runWithShellPermissionIdentity(() ->
                    testActivity.showOverlayWindow(true /* imeFocusable */)), 100);
            // TODO(b/368974455): Use UinputKeyboard instead.
            mInstrumentation.sendKeyDownUpSync(
                    KeyEvent.KEYCODE_RECENT_APPS);

            // Expect the IME should hidden by the IME not attachable on the activity when the
            // overlay popup.
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        } finally {
            // Back to home to clean up states after the test finished.
            // TODO(b/368974455): Use UinputKeyboard instead.
            UiDevice.getInstance(mInstrumentation).pressHome();
        }
    }

    /**
     * Test that during the IME hide animation, there will be no other show request dispatched to
     * IMS. This could happen, as we set clientVisibility first, but the IME is still animating out.
     */
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_REPORT_ANIMATING_INSETS_TYPES)
    public void testImeNoShowSoftInputCallDuringHideAnimation() throws Exception {
        try (MockImeSession imeSession =
                MockImeSession.create(
                        mInstrumentation.getContext(),
                        mInstrumentation.getUiAutomation(),
                        new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();

            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            TestActivity.startSync(
                    activity -> {
                        final LinearLayout layout = new LinearLayout(activity);
                        layout.setOrientation(LinearLayout.VERTICAL);

                        final EditText editText = new EditText(activity);
                        layout.addView(editText);
                        editText.setHint("focused editText");
                        editText.setPrivateImeOptions(marker);
                        editText.requestFocus();
                        editTextRef.set(editText);
                        activity.getWindow().getDecorView().getWindowInsetsController().show(ime());
                        return layout;
                    });

            expectEvent(stream, showSoftInputMatcher(0), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Compatibility layer may cause multiple onStartInput events when TestActivity is
            // created. Clear out the stream events to make sure only new events are detected.
            stream.skipAll();

            TestUtils.runOnMainSync(
                    () -> {
                        editTextRef.get().getWindowInsetsController().hide(ime());
                    });

            // During the hide animation, no other showSoftInput should be called
            expectImeInvisible(DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                    NOT_EXPECT_TIMEOUT);
            notExpectEvent(stream, showSoftInputMatcher(0), NOT_EXPECT_TIMEOUT);
        }
    }

    /**
     * Test the IME visibility when in split-screen mode, switching the focus to the app task with
     * {@link WindowManager.LayoutParams#SOFT_INPUT_STATE_HIDDEN} flag from the app showing the
     * IME will expect to be hidden.
     */
    @Test
    public void testImeHiddenWhenFocusToAppWithStateHiddenFlagInMultiWindowMode() throws Exception {
        assumeTrue(TestUtils.supportsSplitScreenMultiWindow());

        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();

            // Launch an editor activity to be on the split primary task.
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            final TestActivity splitPrimaryActivity = new TestActivity.Starter()
                    .asNewTask()
                    .withWindowingMode(WINDOWING_MODE_FULLSCREEN)
                    .startSync(activity -> {
                        final LinearLayout layout = new LinearLayout(activity);
                        layout.setOrientation(LinearLayout.VERTICAL);
                        final EditText editText = new EditText(activity);
                        editTextRef.set(editText);
                        layout.addView(editText);
                        editText.setHint("focused editText");
                        editText.setPrivateImeOptions(marker);
                        editText.requestFocus();
                        return layout;
                    }, TestActivity.class);
            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // Launch another activity with SOFT_INPUT_STATE_HIDDEN flag to be on the split
            // secondary task, expect the IME won't receive onStartInputView and invisible.
            final TestActivity splitSecondaryActivity =
                    new TestActivity.Starter()
                            .asMultipleAdjacentTask()
                            .startSync(
                                    splitPrimaryActivity,
                                    activity -> {
                                        activity.getWindow()
                                                .setSoftInputMode(SOFT_INPUT_STATE_HIDDEN);
                                        return new LinearLayout(activity);
                                    },
                                    TestActivity2.class);
            notExpectEvent(stream, eventMatcher("onStartInputView"),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            final var editText = editTextRef.get();
            final var display = editText.getContext().getDisplay();
            /*
             * Since this test relies on window focus with multiple windows involved, we need to
             * use a global method of emulating touch that goes through the entire pipeline. This
             * ensures that the window manager is aware of the tap that occurred, and provides
             * window focus to the tapped window.
             */
            try (var touch = new UinputTouchScreen(mInstrumentation, display)) {
                // Tap the editor on the split primary task to focus the window and show the IME.
                touch.tapOnViewCenter(editText);
                // TODO(b/280797309): The first tap sends the IME show request before the
                //  input focus changes, so we have to wait for that and tap again.
                TestUtils.waitOnMainUntil(editText::hasWindowFocus, DEFAULT_TIMEOUT);
                touch.tapOnViewCenter(editText);

                expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
                expectImeVisible(DEFAULT_TIMEOUT);

                // Tap the split secondary task to switch focus and expect the IME will be hidden.
                touch.tapOnViewCenter(splitSecondaryActivity.getWindow().getDecorView());
            }
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        }
    }

    /**
     * Test case for Bug 226689544.
     *
     * Test to verify that the IME is visible, after the following actions:
     * 1. Open primary activity.
     * 2. Open second activity from the first activity in split screen.
     * 3. Open and show a dialog with editText in the second activity.
     * 4. Focus/click on first activity, then click on the editText.
     */
    @FlakyTest(bugId = 541224638)
    @Test
    public void testIMEVisibleInSplitScreenAfterGainingFocus() throws Exception {
        assumeTrue(TestUtils.supportsSplitScreenMultiWindow());

        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();

            final TestActivity splitPrimaryActivity =
                    new TestActivity.Starter()
                            .asNewTask()
                            .withWindowingMode(WINDOWING_MODE_FULLSCREEN)
                            .startSync(LinearLayout::new, TestActivity.class);

            final AtomicReference<AlertDialog> dialogRef = new AtomicReference<>();
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            try {
                // Launch another activity with SOFT_INPUT_STATE_UNCHANGED flag to be on the split
                // secondary task as well as on its dialog, so that the IME is not visible by
                // default on large screens, when showing the dialog.
                new TestActivity.Starter()
                        .asMultipleAdjacentTask()
                        .startSync(
                                splitPrimaryActivity,
                                activity -> {
                                    activity.getWindow()
                                            .setSoftInputMode(SOFT_INPUT_STATE_UNCHANGED);

                                    final EditText editText = new EditText(activity);
                                    editText.setHint("focused editText");
                                    editText.setPrivateImeOptions(marker);
                                    editText.requestFocus();
                                    final AlertDialog dialog =
                                            new AlertDialog.Builder(activity)
                                                    .setTitle("DialogWithEditText")
                                                    .setCancelable(false)
                                                    .setView(editText)
                                                    .create();
                                    dialog.getWindow().setSoftInputMode(SOFT_INPUT_STATE_UNCHANGED);
                                    dialog.show();
                                    dialogRef.set(dialog);
                                    editTextRef.set(editText);
                                    return new LinearLayout(activity);
                                },
                                TestActivity2.class);

                View decor = splitPrimaryActivity.getWindow().getDecorView();
                CountDownLatch latch = new CountDownLatch(1);
                ViewTreeObserver observer = decor.getViewTreeObserver();
                observer.addOnDrawListener(() -> {
                    if (splitPrimaryActivity.isInMultiWindowMode()) {
                        // check activity in multi-window mode after relayoutWindow.
                        latch.countDown();
                    }
                });

                latch.await(LAYOUT_STABLE_THRESHOLD.toMillis(), TimeUnit.MILLISECONDS);

                final var editText = editTextRef.get();
                final var display = editText.getContext().getDisplay();
                /*
                 * Since this test relies on window focus with multiple windows involved, we need
                 * to use a global method of emulating touch that goes through the entire pipeline.
                 * This ensures that the window manager is aware of the tap that occurred, and
                 * provides window focus to the tapped window.
                 */
                try (var touch = new UinputTouchScreen(mInstrumentation, display)) {
                    // Tap on the first activity to change focus
                    touch.tapOnViewCenter(splitPrimaryActivity.getWindow().getDecorView());

                    notExpectEvent(stream, eventMatcher("onStartInputView"),
                            NOT_EXPECT_TIMEOUT);
                    expectImeInvisible(DEFAULT_TIMEOUT);

                    // Tap on the edit text in the split dialog to show the IME.
                    touch.tapOnViewCenter(editText);
                    // TODO(b/280797309): The first tap sends the IME show request before the
                    //  input focus changes, so we have to wait for that and tap again.
                    TestUtils.waitOnMainUntil(editText::hasWindowFocus, DEFAULT_TIMEOUT);
                    touch.tapOnViewCenter(editText);
                    // wait on event to make sure touch event is injected.
                    expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
                    expectImeVisible(DEFAULT_TIMEOUT);
                }
            } finally {
                // dismiss dialog, in case it wasn't closed properly
                if (dialogRef.get() != null) {
                    dialogRef.get().dismiss();
                }
            }
        }
    }

    /**
     * A regression Test for Bug 283342812
     *
     * 1. Open primary activity.
     * 2. Open second activity with 2 editText views from the first activity in split screen.
     * 3. Focus the 1st editor and invoke {@link WindowInsetsController#show} to make IME visible.
     * 4. Press the back key to make IME invisible.
     * 5. Focus the 2nd editor and invoke {@link WindowInsetsController#show} to make IME visible.
     * 6. Finish the primary activity to exit split screen mode.
     * 7. Test step 3-5 again to ensure it passes after exiting split screen mode.
     */
    @Test
    public void testIMEVisibleInSplitScreenWithWindowInsetsApi() throws Throwable {
        assumeTrue(TestUtils.supportsSplitScreenMultiWindow());
        final var wmState = new WindowManagerStateHelper();

        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final TestActivity splitPrimaryActivity =
                    new TestActivity.Starter()
                            .asNewTask()
                            .withWindowingMode(WINDOWING_MODE_FULLSCREEN)
                            .startSync(LinearLayout::new, TestActivity.class);

            // Launch another test activity in split-screen with 2 editor views
            final AtomicReference<EditText> editText1Ref = new AtomicReference<>();
            final AtomicReference<EditText> editText2Ref = new AtomicReference<>();
            final String editText1Marker = getTestMarker(FIRST_EDIT_TEXT_TAG);
            final String editText2Marker = getTestMarker(SECOND_EDIT_TEXT_TAG);
            final TestActivity testActivity2 =
                    new TestActivity.Starter()
                            .asMultipleAdjacentTask()
                            .startSync(
                                    splitPrimaryActivity,
                                    activity -> {
                                        LinearLayout layout = new LinearLayout(activity);
                                        activity.getWindow()
                                                .setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_HIDDEN);

                                        final EditText editText1 = new EditText(activity);
                                        editText1.setHint("This is editText1");
                                        editText1.setPrivateImeOptions(editText1Marker);
                                        editText1Ref.set(editText1);

                                        final EditText editText2 = new EditText(activity);
                                        editText2.setHint("This is editText2");
                                        editText2.setPrivateImeOptions(editText2Marker);
                                        editText2Ref.set(editText2);

                                        layout.addView(editText1);
                                        layout.addView(editText2);
                                        return layout;
                                    },
                                    TestActivity2.class);

            CtsWindowInfoUtils.waitForWindowOnTop(testActivity2.getWindow());

            notExpectEvent(stream, eventMatcher("onStartInputView"),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            final var display = editText1Ref.get().getContext().getDisplay();
            /*
             * Since this test relies on window focus with multiple windows involved, we need to
             * use a global method of emulating touch that goes through the entire pipeline. This
             * ensures that the window manager is aware of the tap that occurred, and provides
             * window focus to the tapped window.
             */
            try (var touch = new UinputTouchScreen(mInstrumentation, display)) {
                // Tap on the test activity to change focus
                touch.tapOnViewCenter(testActivity2.getWindow().getDecorView());

                ThrowingRunnable testProcedureForTestActivity2 =
                        () -> {
                            // Focus the 1st editor and show the IME with WindowInsets API.
                            testActivity2.runOnUiThread(
                                    () -> {
                                        editText1Ref.get().requestFocus();
                                        editText1Ref
                                                .get()
                                                .getWindowInsetsController()
                                                .show(WindowInsets.Type.ime());
                                    });
                            expectEvent(
                                    stream,
                                    editorMatcher("onStartInputView", editText1Marker),
                                    DEFAULT_TIMEOUT);
                            expectImeVisible(DEFAULT_TIMEOUT);

                            // Press the back key to make the IME invisible.
                            mInstrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
                            expectImeInvisible(DEFAULT_TIMEOUT);

                            assertTrue(
                                    "TestActivity2 is still focused after IME is hidden",
                                    testActivity2.hasWindowFocus());

                            // Focus the 2nd editor and show the IME with WindowInsets API.
                            testActivity2.runOnUiThread(
                                    () -> {
                                        editText2Ref.get().requestFocus();
                                        editText2Ref
                                                .get()
                                                .getWindowInsetsController()
                                                .show(WindowInsets.Type.ime());
                                    });
                            expectEvent(
                                    stream,
                                    editorMatcher("onStartInputView", editText2Marker),
                                    DEFAULT_TIMEOUT);
                            expectImeVisible(DEFAULT_TIMEOUT);

                            // Hide before exiting runnable to leave a consistent state.
                            testActivity2.runOnUiThread(
                                    () ->
                                            editText2Ref
                                                    .get()
                                                    .getWindowInsetsController()
                                                    .hide(WindowInsets.Type.ime()));
                            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
                            expectImeInvisible(DEFAULT_TIMEOUT);
                        };
                testProcedureForTestActivity2.run();

                // Finish the primary activity to exit split-screen mode.
                splitPrimaryActivity.runOnUiThread(splitPrimaryActivity::finish);

                wmState.waitForAppTransitionIdleOnDisplay(display.getDisplayId());
                TestUtils.waitOnMainUntil(
                        () -> {
                            final View decorView = testActivity2.getWindow().getDecorView();
                            return decorView.hasWindowFocus()
                                    && decorView.getVisibility() == VISIBLE;
                        },
                        DEFAULT_TIMEOUT,
                        "Activity should visible & focused when exiting split-screen mode");

                // IME is still hidden after exiting split screen.
                notExpectEvent(stream, eventMatcher("onStartInputView"), NOT_EXPECT_TIMEOUT);
                expectImeInvisible(DEFAULT_TIMEOUT);

                // Rerun the test procedure to ensure it passes after exiting split-screen mode.
                testProcedureForTestActivity2.run();
            }
        }
    }

    /**
     * Test show the IME with {@link InputMethodManager#showSoftInput(View, int)} and then hide the
     * IME in multi window mode via public WindowInsetsController API.
     */
    @Test
    public void testImeShowWithInputMethodManagerHideInsetsControllerInSplitScreen()
            throws Throwable {
        assumeTrue(TestUtils.supportsSplitScreenMultiWindow());

        try (MockImeSession imeSession = MockImeSession.create(mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(), new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final TestActivity splitPrimaryActivity =
                    new TestActivity.Starter()
                            .asNewTask()
                            .withWindowingMode(WINDOWING_MODE_FULLSCREEN)
                            .startSync(LinearLayout::new, TestActivity.class);

            // Launch another test activity in split-screen with edit field
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            final String marker = getTestMarker();
            final TestActivity testActivity2 =
                    new TestActivity.Starter()
                            .asMultipleAdjacentTask()
                            .startSync(
                                    splitPrimaryActivity,
                                    activity -> {
                                        LinearLayout layout = new LinearLayout(activity);
                                        activity.getWindow()
                                                .setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_HIDDEN);

                                        final EditText editText = new EditText(activity);
                                        editText.setHint("This is editText");
                                        editText.setPrivateImeOptions(marker);
                                        editTextRef.set(editText);

                                        layout.addView(editText);
                                        return layout;
                                    },
                                    TestActivity2.class);

            notExpectEvent(stream, eventMatcher("onStartInputView"), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // Show IME via WindowInsetsController
            final InputMethodManager imm = mInstrumentation.getTargetContext().getSystemService(
                    InputMethodManager.class);
            runOnMainSync(() -> {
                editTextRef.get().requestFocus();
                imm.showSoftInput(editTextRef.get(), 0);
            });
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Hide IME via WindowInsetsController
            testActivity2.runOnUiThread(() -> {
                editTextRef.get().getWindowInsetsController().hide(WindowInsets.Type.ime());
            });
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectEvent(stream, onFinishInputViewMatcher(false), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.GONE, DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);
        }
    }

    /**
     * A regression Test for Bug 420907225
     * 1. Open two activities in horizontal split screen.
     * 2. Click on editText and verify that the correct insets have been dispatched only once.
     */
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SET_SOURCE_INVISIBLE_ON_MULTI_WINDOW_MODE)
    public void testImeOnApplyWindowInsetsListenerInSplitScreen() throws Throwable {
        assumeTrue(TestUtils.supportsSplitScreenMultiWindow());

        try (var orientationSession = new FixedDeviceOrientationSession(Orientation.LANDSCAPE);
            final MockImeSession imeSession = MockImeSession.create(mInstrumentation.getContext(),
                     mInstrumentation.getUiAutomation(), new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final Pair<EditText, EditText> editTextPair =
                    launchTestActivity(
                            getTestMarker(FOCUSED_EDIT_TEXT_TAG),
                            getTestMarker(NON_FOCUSED_EDIT_TEXT_TAG),
                            /* forceFullscreen= */ true);
            final TestActivity splitPrimaryActivity =
                    (TestActivity) editTextPair.first.getContext();

            // Launch another test activity in split-screen with
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            final String marker = getTestMarker(FIRST_EDIT_TEXT_TAG);
            final TestActivity splitSecondaryActivity =
                    new TestActivity.Starter()
                            .asMultipleAdjacentTask()
                            .startSync(
                                    splitPrimaryActivity,
                                    activity -> {
                                        LinearLayout layout = new LinearLayout(activity);
                                        activity.getWindow()
                                                .setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_HIDDEN);

                                        final EditText editText = new EditText(activity);
                                        editText.setHint("This is editText1");
                                        editText.setPrivateImeOptions(marker);

                                        editTextRef.set(editText);
                                        layout.addView(editText);
                                        return layout;
                                    },
                                    TestActivity.class);
            final var wmState = new WindowManagerStateHelper();
            final var editText = editTextRef.get();
            final var display = editText.getContext().getDisplay();

            assumeTrue(
                    "Test requires side-by-side split-screen layout",
                    ensureSideBySideSplit(
                            orientationSession,
                            splitPrimaryActivity,
                            splitSecondaryActivity,
                            wmState,
                            display.getDisplayId()));

            notExpectEvent(stream, eventMatcher("onStartInputView"), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            /*
             * Since this test relies on window focus with multiple windows involved, we need to
             * use a global method of emulating touch that goes through the entire pipeline. This
             * ensures that the window manager is aware of the tap that occurred, and provides
             * window focus to the tapped window.
             */
            try (var touch = new UinputTouchScreen(mInstrumentation, display)) {
                // Tap on the test activity to make sure it is focussed
                touch.tapOnViewCenter(splitSecondaryActivity.getWindow().getDecorView());
                TestUtils.waitOnMainUntil(
                        splitSecondaryActivity.getWindow().getDecorView()::hasWindowFocus,
                        DEFAULT_TIMEOUT);

                final AtomicInteger counter = new AtomicInteger(0);
                final Insets[] lastImeInsets = new Insets[1];

                // Focus the 1st editor and show the IME with WindowInsets API.
                splitSecondaryActivity.runOnUiThread(() -> {
                    // Show IME with WindowInsets API and register onApplyWindowInsetsListener
                    splitSecondaryActivity.getWindow().getDecorView().setOnApplyWindowInsetsListener(
                            (v, insets) -> {
                                counter.incrementAndGet();
                                lastImeInsets[0] = insets.getInsets(WindowInsets.Type.ime());
                                return v.onApplyWindowInsets(insets);
                            });
                    editText.requestFocus();
                    editText.getWindowInsetsController().show(WindowInsets.Type.ime());
                });
                expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
                expectImeVisible(DEFAULT_TIMEOUT);

                mInstrumentation.waitForIdleSync();
                assertEquals("Insets should only be dispatched once", 1, counter.get());
                assertNotEquals("Received IME insets should be greater than zero",
                        Insets.NONE, lastImeInsets[0]);
            }
        }
    }

    /**
     * A regression Test for Bug 226033399.
     *
     * <p>This test verifies that the keyboard remains visible when a notification comes.
     * This test runs only when the screen is big enough. If the screen is small, it may make sense
     * to dismiss the keyboard while a notification is being displayed. We also skip this test on
     * non-phone, non-tablet form factors.
     */
    @Test
    public void testIMEVisibleWhenNotificationComes() throws Throwable {
        final Context targetContext = mInstrumentation.getTargetContext();
        final PackageManager pm = targetContext.getPackageManager();
        // Exclude major known non-phone, non-tablet form factors which have different notification
        // UIs.
        assumeFalse(pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK_ONLY));
        assumeFalse(pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
        assumeFalse(pm.hasSystemFeature(PackageManager.FEATURE_WATCH));
        final NotificationManager notificationManager =
                targetContext.getSystemService(NotificationManager.class);
        assumeNotNull(notificationManager);
        // Usually notification permission should be auto-granted by the test runner.
        // Skip the test if notification is disabled for some other reason.
        assumeTrue(notificationManager.areNotificationsEnabled());

        final InputMethodManager imm = targetContext.getSystemService(InputMethodManager.class);
        final int notificationId = 12345;
        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            final EditText editText = launchTestActivity(marker);

            // Skip the test if the screen size is small.
            final int smallestScreenWidthDp =
                    editText.getContext().getResources().getConfiguration().smallestScreenWidthDp;
            Log.d(TAG, "smallestScreenWidthDp = " + smallestScreenWidthDp);
            assumeTrue(smallestScreenWidthDp >= 400);

            // 1. Show keyboard.
            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            assertTrue("showSoftInput must success if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText, 0)));
            expectImeVisible(DEFAULT_TIMEOUT);

            // 2. Post a notification and verify that the keyboard is still visible.
            final NotificationChannel channel = new NotificationChannel("test" /* id */,
                    "Test Channel" /* name */, NotificationManager.IMPORTANCE_HIGH);
            notificationManager.createNotificationChannel(channel);
            final String notificationTitle = "notification-" + marker;
            notificationManager.notify(
                    notificationId,
                    new Notification.Builder(targetContext, channel.getId())
                            .setContentTitle(notificationTitle)
                            .setContentText("testIMEVisibleWhenNotificationComes")
                            .setSmallIcon(android.R.drawable.ic_info)
                            .build());
            UiDevice uiDevice = UiDevice.getInstance(mInstrumentation);
            // Wait until the notification is visible. If DEFAULT_TIMEOUT has passed and the
            // notification
            // is not visible, it's fine - the keyboard should remain visible in that case too.
            uiDevice.wait(Until.hasObject(By.text(notificationTitle)), DEFAULT_TIMEOUT.toMillis());
            expectImeVisible(DEFAULT_TIMEOUT);

            // 3. Dismiss the notification and verify that the keyboard is still visible.
            notificationManager.cancel(notificationId);
            uiDevice.wait(Until.gone(By.text(notificationTitle)), DEFAULT_TIMEOUT.toMillis());
            expectImeVisible(DEFAULT_TIMEOUT);
        } finally {
            // Make sure to dismiss the notification even if the test failed.
            notificationManager.cancel(notificationId);
        }
    }

    /**
     * A regression test for Bug 291740458
     *
     * <p>This test verifies that the IME stays hidden in an activity with
     * SOFT_INPUT_STATE_UNCHANGED. For that, the following steps are executed: 1. Launch activity
     * with SOFT_INPUT_STATE_UNCHANGED and show the IME there. 2. Go to another activity where the
     * IME is not shown. 3. Go back to first activity, IME should still be shown. 4. Hide IME. 5.
     * Focus other editText (notification bar) and show the IME there. 6. Hide IME, close
     * notification shade and make sure the IME is still hidden on the launched activity.
     */
    @FlakyTest(bugId = 542854051)
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_DISABLE_IME_RESTORE_ON_ACTIVITY_CREATE)
    @RequireNotAutomotive(reason = "Auto has a different notification UI")
    @RequireNotWatch(reason = "Watch has a different notification UI")
    public void testImeHiddenWhenSoftInputStateUnchanged() throws Exception {
        final Context targetContext = mInstrumentation.getTargetContext();
        final PackageManager pm = targetContext.getPackageManager();
        // Exclude major known non-phone, non-tablet form factors which have different notification
        // UIs. Watch and automotive are already handled by bedstead annotations.
        assumeFalse(pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK_ONLY));

        final NotificationManager notificationManager =
                targetContext.getSystemService(NotificationManager.class);
        assumeNotNull(notificationManager);
        // Usually notification permission should be auto-granted by the test runner.
        // Skip the test if notification is disabled for some other reason.
        assumeTrue(notificationManager.areNotificationsEnabled());

        final int notificationId = 123456;
        try (MockImeSession imeSession =
                MockImeSession.create(
                        mInstrumentation.getContext(),
                        mInstrumentation.getUiAutomation(),
                        new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();

            // Make sure to dismiss all notifications before
            notificationManager.cancelAll();
            // Hide notification shade, if it was not properly closed
            targetContext.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));

            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            TestActivity testActivity =
                    new TestActivity.Starter()
                            .withAdditionalFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .startSync(
                                    activity -> {
                                        activity.getWindow()
                                                .setSoftInputMode(SOFT_INPUT_STATE_UNCHANGED);
                                        final LinearLayout layout = new LinearLayout(activity);
                                        layout.setOrientation(LinearLayout.VERTICAL);
                                        final EditText editText = new EditText(activity);
                                        editTextRef.set(editText);
                                        layout.addView(editText);
                                        editText.setHint("focused editText");
                                        editText.setPrivateImeOptions(marker);
                                        editText.requestFocus();
                                        return layout;
                                    },
                                    TestActivity.class);
            // 1. Show IME and make sure it has window focus
            TestUtils.runOnMainSync(
                    () -> {
                        editTextRef.get().requestFocus();
                        editTextRef.get().getWindowInsetsController().show(WindowInsets.Type.ime());
                    });
            expectImeVisible(DEFAULT_TIMEOUT);

            // 2. Launch second activity with no IME shown
            TestActivity testActivity2 =
                    new TestActivity.Starter()
                            .withAdditionalFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                            .startSync(LinearLayout::new, TestActivity2.class);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // 3. Finish the second activity to show the first activity with the IME visible.
            runOnMainSync(testActivity2::finish);
            mInstrumentation.waitForIdleSync();
            TestUtils.waitOnMainUntil(testActivity2::isStopped, DEFAULT_TIMEOUT);
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // 4. Hide the IME
            TestUtils.runOnMainSync(
                    () -> {
                        editTextRef.get().requestFocus();
                        editTextRef.get().getWindowInsetsController().hide(WindowInsets.Type.ime());
                    });
            expectEvent(stream, hideSoftInputMatcher(), DEFAULT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // 5. Create notification with reply field and show it
            final String replyButtonLabel = "REPLY_IME_BTN";
            Intent intent = new Intent(targetContext, BroadcastReceiver.class);
            intent.putExtra("ID", 0);
            RemoteInput remoteInput =
                    new RemoteInput.Builder("REPLY").setLabel(replyButtonLabel).build();
            PendingIntent replyPendingIntent =
                    PendingIntent.getBroadcast(
                            targetContext,
                            0,
                            intent,
                            PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Action action =
                    new Notification.Action.Builder(0, replyButtonLabel, replyPendingIntent)
                            .addRemoteInput(remoteInput)
                            .build();
            final NotificationChannel channel =
                    new NotificationChannel(
                            "test" /* id */,
                            "Test Channel" /* name */,
                            NotificationManager.IMPORTANCE_HIGH);
            notificationManager.createNotificationChannel(channel);
            final String notificationContent = "notification-" + marker;
            final String notificationTitle = "IME-test-notif";
            notificationManager.notify(
                    notificationId,
                    new Notification.Builder(targetContext, channel.getId())
                            .setContentTitle(notificationTitle)
                            .addAction(action)
                            .setStyle(new Notification.BigTextStyle().bigText(notificationContent))
                            .setContentText("Tap to expand")
                            .setSmallIcon(android.R.drawable.ic_info)
                            .build());

            UiDevice uiDevice = UiDevice.getInstance(mInstrumentation);
            assertTrue("Notification Shade must have been opened", uiDevice.openNotification());
            notExpectEvent(stream, hideSoftInputMatcher(), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // Sometimes the notification is at the bottom, so we need to scroll down
            UiObject2 scrollableContainer = null;
            if (uiDevice.hasObject(By.res("com.android.systemui:id/notification_stack_scroller"))) {
                scrollableContainer =
                        uiDevice.findObject(
                                By.res("com.android.systemui:id/notification_stack_scroller"));
            } else if (uiDevice.hasObject(By.clazz("android.widget.ScrollView").scrollable(true))) {
                scrollableContainer =
                        uiDevice.findObject(By.clazz("android.widget.ScrollView").scrollable(true));
            } else {
                fail("Could not find the scrollable container in the notification shade.");
            }
            scrollableContainer.scrollUntil(
                    Direction.DOWN, Until.hasObject(By.text(notificationTitle)));
            UiObject2 targetNotification = uiDevice.findObject(By.text(notificationTitle));
            assertNotNull(
                    "Notification '" + notificationTitle + "' not found after scrolling.",
                    targetNotification);

            // Try to enlarge the notification if the reply button is not yet found
            if (!uiDevice.hasObject(By.text(replyButtonLabel))) {
                Rect bounds = targetNotification.getVisibleBounds();
                uiDevice.swipe(
                        bounds.centerX(),
                        bounds.top + 10,
                        bounds.centerX(),
                        bounds.bottom + 100,
                        20);
            }

            final var replyButton =
                    uiDevice.wait(
                            Until.findObject(By.text(replyButtonLabel)),
                            DEFAULT_TIMEOUT.toMillis());
            assertNotNull("Reply button of the notification should be found", replyButton);

            // Tap on the reply button of the notification to show the IME.
            replyButton.click();
            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            // Hide the IME via back button and close the notification shade
            mInstrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            mInstrumentation.waitForIdleSync();
            expectImeInvisible(DEFAULT_TIMEOUT);
            targetContext.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));

            // Result: initial activity should be focussed and IME not being shown
            TestUtils.waitOnMainUntil(
                    () -> {
                        final View decorView = testActivity.getWindow().getDecorView();
                        return decorView.hasWindowFocus() && decorView.getVisibility() == VISIBLE;
                    },
                    DEFAULT_TIMEOUT,
                    "Activity should be focused when dismissing notification shade");

            expectImeInvisible(DEFAULT_TIMEOUT);
        } finally {
            // Make sure to dismiss the notification even if the test failed.
            notificationManager.cancelAll();
            // Hide notification shade, if it was not properly closed
            targetContext.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
        }
    }



    /**
     * Verifies that after clearing the data of the IME, it can be shown again by clicking on the
     * the editText.
     */
    @Test
    public void testImeUnbindsOnImePackageCleared() throws Exception {
        final String marker = getTestMarker();
        AtomicReference<EditText> editTextRef = new AtomicReference<>();
        final TestActivity testActivity = TestActivity.startSync(activity -> {
            final LinearLayout layout = new LinearLayout(activity);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setGravity(Gravity.BOTTOM);
            final EditText editText = new EditText(activity);
            editTextRef.set(editText);
            editText.setHint("focused editText");
            editText.requestFocus();
            editText.setPrivateImeOptions(marker);
            layout.addView(editText);
            return layout;
        });

        final InputMethodManager inputManager = testActivity.getSystemService(
                InputMethodManager.class);
        assertNotNull(inputManager);
        final List<InputMethodInfo> enabledImes = inputManager.getEnabledInputMethodList();
        try {
            final var editText = editTextRef.get();
            final var display = editText.getContext().getDisplay();

            try (var session = MockImeSession.create(mInstrumentation.getContext(),
                    mInstrumentation.getUiAutomation(),
                    new ImeSettings.Builder().setSuppressDeleteSettings(true))) {
                final var stream = session.openEventStream();

                // disable all other IMEs
                for (var ime : enabledImes) {
                    if (!ime.getPackageName().equals(session.getMockImePackageName())) {
                        SystemUtil.runShellCommand(
                                "ime disable --user " + mUserHelper.getUserId() + " "
                                        + ime.getPackageName());
                    }
                }

                expectImeInvisible(DEFAULT_TIMEOUT);

                expectEvent(stream, eventMatcher("onCreate"), DEFAULT_TIMEOUT);
                expectEvent(stream, eventMatcher("bindInput"), DEFAULT_TIMEOUT);
                expectEvent(stream, eventMatcher("onStartInput"), DEFAULT_TIMEOUT);
                // Show IME
                TestUtils.runOnMainSync(() -> {
                    editText.getRootView().getWindowInsetsController().show(ime());
                });
                expectEvent(stream, showSoftInputMatcher(0), DEFAULT_TIMEOUT);
                expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
                expectImeVisible(DEFAULT_TIMEOUT);

                // Clearing the IME package should hide it.
                SystemUtil.runShellCommand("pm clear --user " + mUserHelper.getUserId() + " "
                        + session.getMockImePackageName());
                expectImeInvisible(DEFAULT_TIMEOUT);
            }

            // Re-start MockIme, it should show after tapping on the editText again
            try (var session = MockImeSession.create(mInstrumentation.getContext(),
                    mInstrumentation.getUiAutomation(),
                    new ImeSettings.Builder().setSuppressDeleteSettings(true))) {
                final var stream = session.openEventStream();

                expectImeInvisible(DEFAULT_TIMEOUT);

                try (var touch = new UinputTouchScreen(mInstrumentation, display)) {
                    // Tap the editor again and check that the IME is showing
                    touch.tapOnViewCenter(editText);

                    expectEvent(stream, showSoftInputMatcher(0), DEFAULT_TIMEOUT);
                    expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
                    expectImeVisible(DEFAULT_TIMEOUT);

                    // Compatibility layer may try to scale up certain apps at runtime. This
                    // may cause multiple onStartInput events when MockIme is created and
                    // shown for the first time. Clear out the stream events to make sure only
                    // new events are detected.
                    stream.skipAll();
                    // another show request should not result in a showSoftInput
                    touch.tapOnViewCenter(editText);
                    notExpectEvent(stream, showSoftInputMatcher(0), NOT_EXPECT_TIMEOUT);
                    notExpectEvent(stream, editorMatcher("onStartInputView", marker),
                            NOT_EXPECT_TIMEOUT);
                }
            }
        } finally {
            // restore all previous IMEs
            SystemUtil.runShellCommand("ime reset --user " + mUserHelper.getUserId());
        }
    }

    @Test
    public void testQuickDoubleSwipeBackHidesImeAndSendsEventToApp_OnBackInvokedCallbackEnabled()
            throws Exception {
        testQuickDoubleSwipeBackHidesImeAndSendsEventToApp(true);
    }

    @Test
    public void testQuickDoubleSwipeBackHidesImeAndSendsEventToApp_OnBackInvokedCallbackDisabled()
            throws Exception {
        testQuickDoubleSwipeBackHidesImeAndSendsEventToApp(false);
    }

    /**
     * A regression test for Bug 375986921.
     *
     * This test verifies that invoking a key back event twice quickly after each other will hide
     * the IME first and then go back to the previous activity.
     */
    private void testQuickDoubleSwipeBackHidesImeAndSendsEventToApp(
            boolean onBackInvokedCallbackEnabled) throws Exception {
        try (MockImeSession imeSession = MockImeSession.create(
                mInstrumentation.getContext(),
                mInstrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();

            mInstrumentation.getTargetContext().getApplicationInfo().setEnableOnBackInvokedCallback(
                    onBackInvokedCallbackEnabled);

            // Launch an editor activity in fullscreen.
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            final TestActivity testActivity =
                    new TestActivity.Starter()
                            .startSync(
                                    activity -> {
                                        final LinearLayout layout = new LinearLayout(activity);
                                        layout.setOrientation(LinearLayout.VERTICAL);
                                        final EditText editText = new EditText(activity);
                                        editTextRef.set(editText);
                                        layout.addView(editText);
                                        editText.setHint("focused editText");
                                        editText.setPrivateImeOptions(marker);
                                        editText.requestFocus();
                                        return layout;
                                    },
                                    TestActivity.class);
            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);

            final AtomicInteger backCallbackInvocationCount = new AtomicInteger();
            runOnMainSync(
                    () -> {
                        if (onBackInvokedCallbackEnabled) {
                            testActivity
                                    .getOnBackInvokedDispatcher()
                                    .registerOnBackInvokedCallback(
                                            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                                            backCallbackInvocationCount::getAndIncrement);
                        } else {
                            testActivity.setIgnoreBackKey(true);
                        }
                    });

            // Show IME and make sure it has window focus
            TestUtils.runOnMainSync(() -> {
                editTextRef.get().requestFocus();
                editTextRef.get().getWindowInsetsController().show(WindowInsets.Type.ime());
            });
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);
            assertTrue(testActivity.hasWindowFocus());

            // First back event should hide the IME
            mInstrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            CtsWindowInfoUtils.waitForStableWindowGeometry(LAYOUT_STABLE_THRESHOLD);

            // Second back Event should be ignored by the IME and sent to the activity
            mInstrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            mInstrumentation.waitForIdleSync();

            assertWithMessage("Exactly one back event should reach the app")
                    .that(
                            onBackInvokedCallbackEnabled
                                    ? backCallbackInvocationCount.get()
                                    : testActivity.getOnBackPressedCallCount())
                    .isEqualTo(1);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_REQUEST_APPLY_INSETS_ON_SHOW)
    public void testShowSoftInputAfterHideWindow() throws Exception {
        try (MockImeSession imeSession =
                MockImeSession.create(
                        mInstrumentation.getContext(),
                        mInstrumentation.getUiAutomation(),
                        new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker(FOCUSED_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker);

            // Confirm startInput but no startInputView, and IME is invisible.
            expectEvent(stream, editorMatcher("onStartInput", marker), DEFAULT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(DEFAULT_TIMEOUT);

            // Call hideWindow() on the IME.
            final ImeCommand hideWindowCommand = imeSession.callHideWindow();
            expectCommand(stream, hideWindowCommand, DEFAULT_TIMEOUT);

            // Wait for the next frame to ensure hideWindow layout finished.
            final ImeCommand frameCommand = imeSession.callSignalNextFrame();
            expectCommand(stream, frameCommand, DEFAULT_TIMEOUT);
            expectEvent(stream, eventMatcher("onNextFrame"), DEFAULT_TIMEOUT);

            // Call InputMethodManager.showSoftInput to show IME.
            final InputMethodManager imm = mTestActivity.getSystemService(InputMethodManager.class);
            assertTrue(
                    "showSoftInput must succeed if the View has IME focus",
                    getOnMainSync(() -> imm.showSoftInput(editText, 0)));

            // Verify it's correctly shown.
            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), DEFAULT_TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), DEFAULT_TIMEOUT);
            expectEventWithKeyValue(
                    stream, "onWindowVisibilityChanged", "visible", View.VISIBLE, DEFAULT_TIMEOUT);
            expectImeVisible(DEFAULT_TIMEOUT);

            // Verify that correct bottom insets are delivered to the IME.
            final int expectedPadding =
                    getOnMainSync(
                            () -> {
                                final WindowInsets insets =
                                        mTestActivity
                                                .getWindow()
                                                .getDecorView()
                                                .getRootWindowInsets();
                                return insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                            });

            final ImeCommand paddingCommand = imeSession.callGetKeyboardLayoutViewPaddingBottom();
            final ImeEvent paddingEvent = expectCommand(stream, paddingCommand, DEFAULT_TIMEOUT);
            final int actualPadding = paddingEvent.getReturnIntegerValue();

            assertTrue(
                    "IME padding bottom ("
                            + actualPadding
                            + ") must be at least expected ("
                            + expectedPadding
                            + ")",
                    actualPadding >= expectedPadding);
        }
    }

    private static ImeSettings.Builder getFloatingImeSettings(@ColorInt int navigationBarColor) {
        final ImeSettings.Builder builder = new ImeSettings.Builder();
        builder.setWindowFlags(0, FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        // As documented, Window#setNavigationBarColor() is actually ignored when the IME window
        // does not have FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS.  We are calling setNavigationBarColor()
        // to ensure it.
        builder.setNavigationBarColor(navigationBarColor);
        return builder;
    }

    /** Whether the IME DisplayArea is organized by WM Shell. */
    private static boolean isImeOrganized(int displayId) {
        final WindowManagerState wmState = new WindowManagerState();
        wmState.computeState();
        WindowManagerState.DisplayArea imeContainer =  wmState.getImeContainer(displayId);
        assertNotNull("ImeContainer not found for display id: " + displayId, imeContainer);
        return imeContainer.isOrganized();
    }

    private static AutoCloseableWrapper<Dialog> createDialogWrapper(@NonNull EditText editor) {
        return AutoCloseableWrapper.create(
                TestUtils.getOnMainSync(
                        () -> {
                            final Dialog dialog = new Dialog(editor.getContext());
                            final TextView textView = new TextView(editor.getContext());
                            textView.setText("Dialog");
                            dialog.setContentView(textView);

                            // Dim the background.
                            WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
                            lp.copyFrom(dialog.getWindow().getAttributes());
                            lp.width = MATCH_PARENT;
                            lp.height = MATCH_PARENT;
                            lp.flags =
                                    WindowManager.LayoutParams.FLAG_DIM_BEHIND
                                            | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
                            lp.dimAmount = 0.3f;
                            dialog.getWindow().setAttributes(lp);
                            dialog.show();
                            return dialog;
                        }),
                dialog -> TestUtils.runOnMainSync(dialog::dismiss));
    }

    /** Returns the windowing mode for the given view. */
    private static int getWindowingMode(@NonNull View view) {
        return view.getContext()
                .getResources()
                .getConfiguration()
                .windowConfiguration
                .getWindowingMode();
    }

    /**
     * Whether the device has supported the recents screen.
     */
    private boolean hasRecentsScreen() {
        try {
            Context context = mInstrumentation.getContext();
            return context.getResources().getBoolean(
                    Resources.getSystem().getIdentifier("config_hasRecents", "bool", "android"));
        } catch (Resources.NotFoundException e) {
            return false;
        }
    }

    private boolean ensureSideBySideSplit(
            FixedDeviceOrientationSession orientationSession,
            Activity primary,
            Activity secondary,
            WindowManagerStateHelper wmState,
            int displayId)
            throws android.os.RemoteException {
        // We prefer LANDSCAPE for split-screen tests.
        orientationSession.setDeviceOrientation(Orientation.LANDSCAPE);
        wmState.waitForAppTransitionIdleOnDisplay(displayId);
        wmState.waitForActivityState(
                secondary.getComponentName(), WindowManagerStateHelper.STATE_RESUMED);

        if (TestUtils.isStackedVertically(primary, secondary)) {
            // If LANDSCAPE results in stacked layout (e.g. foldables), fallback to PORTRAIT.
            orientationSession.setDeviceOrientation(Orientation.PORTRAIT);
            wmState.waitForAppTransitionIdleOnDisplay(displayId);
            wmState.waitForActivityState(
                    secondary.getComponentName(), WindowManagerStateHelper.STATE_RESUMED);
        }

        return !TestUtils.isStackedVertically(primary, secondary);
    }
}
