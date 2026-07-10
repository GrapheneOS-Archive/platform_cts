/*
 * Copyright (C) 2017 The Android Open Source Project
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

import static android.server.wm.ComponentNameUtils.getWindowName;
import static android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
import static android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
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
import static android.view.inputmethod.cts.util.TestUtils.waitOnMainUntil;
import static android.widget.PopupWindow.INPUT_METHOD_NEEDED;
import static android.widget.PopupWindow.INPUT_METHOD_NOT_NEEDED;

import static com.android.cts.input.injectinputinprocess.InjectInputInProcessKt.clickOnViewCenter;
import static com.android.cts.mockime.ImeEventStreamTestUtils.editorMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.editorMatcherRestarting;
import static com.android.cts.mockime.ImeEventStreamTestUtils.editorMatcherRestartingFalse;
import static com.android.cts.mockime.ImeEventStreamTestUtils.eventMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.expectBindInput;
import static com.android.cts.mockime.ImeEventStreamTestUtils.expectCommand;
import static com.android.cts.mockime.ImeEventStreamTestUtils.expectEvent;
import static com.android.cts.mockime.ImeEventStreamTestUtils.hideSoftInputMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.notExpectEvent;
import static com.android.cts.mockime.ImeEventStreamTestUtils.showSoftInputMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.withDescription;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.BuildUtils;
import android.server.wm.WindowManagerStateHelper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.Flags;
import android.view.inputmethod.InputMethod;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.cts.util.AutoCloseableWrapper;
import android.view.inputmethod.cts.util.EndToEndImeTestBase;
import android.view.inputmethod.cts.util.TestActivity;
import android.view.inputmethod.cts.util.TestActivity2;
import android.view.inputmethod.cts.util.TestUtils;
import android.view.inputmethod.cts.util.WindowFocusHandleService;
import android.view.inputmethod.cts.util.WindowFocusStealer;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.test.filters.MediumTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.DeviceState;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.SystemUtil;
import com.android.cts.input.UinputTouchScreen;
import com.android.cts.mockime.ImeCommand;
import com.android.cts.mockime.ImeEvent;
import com.android.cts.mockime.ImeEventStream;
import com.android.cts.mockime.ImeEventStreamTestUtils.DescribedPredicate;
import com.android.cts.mockime.ImeEventStreamTestUtils.EventFilterMode;
import com.android.cts.mockime.ImeSettings;
import com.android.cts.mockime.MockImeSession;

import org.jetbrains.annotations.NotNull;
import org.junit.Assume;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.testng.Assert;

import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@MediumTest
public final class FocusHandlingTest extends EndToEndImeTestBase {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @ClassRule
    @Rule
    public static final DeviceState sDeviceState = new DeviceState();
    static final long TIMEOUT = TimeUnit.SECONDS.toMillis(5) * BuildUtils.HW_TIMEOUT_MULTIPLIER;
    static final long EXPECT_TIMEOUT = TimeUnit.SECONDS.toMillis(2);
    static final long NOT_EXPECT_TIMEOUT = TimeUnit.SECONDS.toMillis(1);

    public EditText launchTestActivity(String marker) {
        final AtomicReference<EditText> editTextRef = new AtomicReference<>();
        TestActivity.startSync(activity-> {
            final LinearLayout layout = new LinearLayout(activity);
            layout.setOrientation(LinearLayout.VERTICAL);

            final EditText editText = new EditText(activity);
            editText.setPrivateImeOptions(marker);
            editText.setHint("editText");
            editText.requestFocus();
            editTextRef.set(editText);

            layout.addView(editText);
            return layout;
        });
        return editTextRef.get();
    }

    @Test
    public void testOnStartInputCalledOnceIme() throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            launchTestActivity(marker);

            // Wait until the MockIme gets bound to the TestActivity.
            expectBindInput(stream, Process.myPid(), TIMEOUT);

            // Wait until "onStartInput" gets called for the EditText.
            final ImeEvent onStart =
                    expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);

            assertFalse(stream.dump(), onStart.getEnterState().hasFallbackInputConnection());
            assertFalse(stream.dump(), onStart.getArguments().getBoolean("restarting"));

            // There shouldn't be onStartInput any more.
            notExpectEvent(stream, editorMatcherRestartingFalse("onStartInput", marker),
                           NOT_EXPECT_TIMEOUT);
        }
    }

    @Test
    public void testSwitchingBetweenEquivalentNonEditableViews() throws Exception {
        // When avoidable IME prevention is enabled, the onStartInput calls do not happen
        // TODO(b/240260832): Refine the assumption when testing a non-preemptible IME.
        Assume.assumeFalse(isPreventImeStartup());
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            // "onStartInput" with a fallback InputConnection for StateInitializeActivity.
            // "debug.imm.optimize_noneditable_views" doesn't prevent startInput when it has
            // WINDOW_GAINED_FOCUS flag.
            expectEvent(stream, startInputWithFallbackInputConnectionMatcher(), EXPECT_TIMEOUT);

            final AtomicReference<TextView> viewRef1 = new AtomicReference<>();
            final AtomicReference<TextView> viewRef2 = new AtomicReference<>();
            final BlockingQueue<KeyEvent> keyEvents = new LinkedBlockingQueue<>();

            final TestActivity testActivity = TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final TextView view1 = new Button(activity);
                view1.setText("View 1");
                layout.addView(view1);
                view1.setFocusableInTouchMode(true);
                viewRef1.set(view1);

                final TextView view2 = new Button(activity) {
                    @Override
                    public boolean dispatchKeyEvent(KeyEvent event) {
                        keyEvents.add(event);
                        return super.dispatchKeyEvent(event);
                    }
                };
                view2.setText("View 2");
                layout.addView(view2);
                view2.setFocusableInTouchMode(true);
                viewRef2.set(view2);

                return layout;
            });

            // "onStartInput" with a fallback InputConnection for TestActivity.
            // "debug.imm.optimize_noneditable_views" doesn't prevent startInput when it has
            // WINDOW_GAINED_FOCUS flag.
            expectEvent(stream, startInputWithFallbackInputConnectionMatcher(), EXPECT_TIMEOUT);

            // The focus change below still triggers "onStartInput".
            // "debug.imm.optimize_noneditable_views" doesn't prevent startInput when
            // StartInputReason is different.
            testActivity.runOnUiThread(() -> viewRef1.get().requestFocus());
            expectEvent(stream, startInputWithFallbackInputConnectionMatcher(), EXPECT_TIMEOUT);

            // If optimization is enabled, we do not expect another call to "onStartInput" after
            // a view focus change.
            testActivity.runOnUiThread(() -> viewRef2.get().requestFocus());
            if (SystemProperties.getBoolean("debug.imm.optimize_noneditable_views", true)) {
                notExpectEvent(stream, startInputWithFallbackInputConnectionMatcher(), NOT_EXPECT_TIMEOUT);
            } else {
                expectEvent(stream, startInputWithFallbackInputConnectionMatcher(), EXPECT_TIMEOUT);
            }

            // Force show the IME and expect it to come up
            testActivity.runOnUiThread(() ->
                    viewRef1.get().getWindowInsetsController().show(WindowInsets.Type.ime()));
            expectEvent(stream, showSoftInputMatcher(0), EXPECT_TIMEOUT);

            final String testInput = "Test";
            final ImeCommand commitText = imeSession.callCommitText(testInput, 0);
            expectCommand(stream, commitText, EXPECT_TIMEOUT);

            waitOnMainUntil(() -> !keyEvents.isEmpty(), EXPECT_TIMEOUT);
            Assert.assertEquals(keyEvents.size(), 1, "Expecting exactly one key event!");
            final KeyEvent keyEvent = keyEvents.remove();
            Assert.assertEquals(keyEvent.getAction(), KeyEvent.ACTION_MULTIPLE);
            Assert.assertEquals(keyEvent.getKeyCode(), KeyEvent.KEYCODE_UNKNOWN);
            Assert.assertEquals(keyEvent.getCharacters(), testInput);
        }
    }

    @NotNull
    private static DescribedPredicate<ImeEvent> startInputWithFallbackInputConnectionMatcher() {
        return withDescription("onStartInput(hasFallbackInputConnection=true)",
                event -> "onStartInput".equals(event.getEventName())
                        && event.getEnterState().hasFallbackInputConnection());
    }

    @Test
    public void testSoftInputStateAlwaysVisibleWithoutFocusedEditorView() throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            final TestActivity testActivity = TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final TextView textView = new TextView(activity) {
                    @Override
                    public boolean onCheckIsTextEditor() {
                        return false;
                    }
                };
                textView.setText("textView");
                textView.setPrivateImeOptions(marker);
                textView.requestFocus();

                activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                layout.addView(textView);
                return layout;
            });

            if (testActivity.getApplicationInfo().targetSdkVersion >= Build.VERSION_CODES.P) {
                // Input shouldn't start
                notExpectEvent(stream, editorMatcher("onStartInput", marker), NOT_EXPECT_TIMEOUT);
                // There shouldn't be onStartInput because the focused view is not an editor.
                notExpectEvent(stream, showSoftInputMatcher(0), NOT_EXPECT_TIMEOUT);
            } else {
                // Wait until the MockIme gets bound to the TestActivity.
                expectBindInput(stream, Process.myPid(), TIMEOUT);
                // For apps that target pre-P devices, onStartInput() should be called.
                expectEvent(stream, showSoftInputMatcher(0), TIMEOUT);
            }
        }
    }

    @Test
    public void testNoEditorNoStartInput() throws Exception {
        Assume.assumeTrue(isPreventImeStartup());
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final TextView textView = new TextView(activity) {
                    @Override
                    public boolean onCheckIsTextEditor() {
                        return false;
                    }
                };
                textView.setText("textView");
                textView.requestFocus();
                textView.setPrivateImeOptions(marker);
                layout.addView(textView);
                return layout;
            });

            // Input shouldn't start
            notExpectEvent(stream, editorMatcher("onStartInput", marker), NOT_EXPECT_TIMEOUT);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_PREVENT_IME_STARTUP_BYPASSED_APPS)
    public void testPreventImeStartupBypassedApps() throws Exception {
        Assume.assumeTrue(isPreventImeStartup());

        final InputMethodManager imm =
                InstrumentationRegistry.getInstrumentation()
                        .getTargetContext()
                        .getSystemService(InputMethodManager.class);

        SystemUtil.runWithShellPermissionIdentity(
                () ->
                        imm.setPreventImeStartupBypassedAppsForTest(
                                Collections.singletonList("android.view.inputmethod.cts")));

        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();
            // No specific views needed
            TestActivity.startSync(activity -> new LinearLayout(activity));

            // Input should start for the bypassed app.
            expectEvent(stream, eventMatcher("onStartInput"), TIMEOUT);
        } finally {
            SystemUtil.runWithShellPermissionIdentity(
                    () -> imm.setPreventImeStartupBypassedAppsForTest(null));
        }
    }

    @Test
    public void testDelayedAddEditorStartsInput() throws Exception {
        Assume.assumeTrue(isPreventImeStartup());
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final AtomicReference<LinearLayout> layoutRef = new AtomicReference<>();
            final TestActivity testActivity = TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);
                layoutRef.set(layout);

                return layout;
            });

            // Activity adds EditText at a later point.
            TestUtils.waitOnMainUntil(() -> layoutRef.get().hasWindowFocus(), TIMEOUT);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            final String marker = getTestMarker();
            testActivity.runOnUiThread(() -> {
                final EditText editText = new EditText(testActivity);
                editText.setText("Editable");
                editText.setPrivateImeOptions(marker);
                layoutRef.get().addView(editText);
                editText.requestFocus();
            });

            // Input should start
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);
        }
    }

    /**
     * Verifies that with config_preventImeStartupUnlessTextEditor, the IME can be destroyed when a
     * focused EditText loses focus, and the IME client will be unbound from the IME. Note that
     * destroying the IME requires another startInput signal, so this test must focus a new Window
     * (but without any EditText).
     */
    @Test
    public void testDestroyImeAfterEditorLostFocusWithPreventImeStartup() throws Exception {
        Assume.assumeTrue(isPreventImeStartup());
        try (MockImeSession imeSession = createTestImeSession()) {
            final var stream = imeSession.openEventStream();

            final String editTextMarker = getTestMarker("EditText");
            TestActivity.startSync(activity -> {
                final var layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setGravity(Gravity.BOTTOM);
                final var editText = new EditText(activity);
                editText.setHint("editText");
                editText.setPrivateImeOptions(editTextMarker);
                editText.requestFocus();
                layout.addView(editText);
                return layout;
            });

            // Input should start
            expectEvent(stream, eventMatcher("onCreate"), TIMEOUT);
            expectEvent(stream, eventMatcher("bindInput"), TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInput", editTextMarker), TIMEOUT);

            // Start a new activity with no EditText.
            final var emptyActivity = TestActivity.startSync(LinearLayout::new);

            // IME should be destroyed, but we should gracefully finish the input connection.
            expectEvent(stream, eventMatcher("onDestroy"), TIMEOUT);
            expectEvent(stream, eventMatcher("onFinishInput"), TIMEOUT);
            notExpectEvent(stream, eventMatcher("onCreate"), NOT_EXPECT_TIMEOUT);

            final var imm = emptyActivity.getSystemService(InputMethodManager.class);
            assertWithMessage("IME client should not be bound")
                    .that(imm.isImeBoundForTesting())
                    .isFalse();
        }
    }

    @Test
    public void testEditorStartsInput() throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                editText.setPrivateImeOptions(marker);
                editText.setText("Editable");
                editText.requestFocus();
                layout.addView(editText);
                return layout;
            });

            // Input should start
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);
        }
    }

    /**
     * This verifies that requesting focus on an EditText, and immediately afterwards calling
     * showSoftInput, will first process the onStartInput for the EditText. If the showSoftInput
     * call is processed first, this can succeed as there is an InputConnection on the DecorView,
     * but the EditText's onStartInput will occur while the IME is showing, potentially causing an
     * unexpected UI change.
     */
    @Test
    public void testRequestFocusCallsOnStartInputBeforeShowSoftInput() throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            final var editTextRef = new AtomicReference<EditText>();
            TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                editText.setPrivateImeOptions(marker);
                editText.setText("Editable");
                editTextRef.set(editText);
                layout.addView(editText);
                return layout;
            });
            final var editText = editTextRef.get();

            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(TIMEOUT);

            assertTrue("showSoftInput must success if the View has IME focus", getOnMainSync(() -> {
                final var imm = editText.getContext().getSystemService(InputMethodManager.class);
                return editText.requestFocus() && imm.showSoftInput(editText, 0);
            }));

            // onStartInput should be called on the EditText before the showSoftInput, not after.
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);
            expectEvent(stream, showSoftInputMatcher(InputMethod.SHOW_EXPLICIT), TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), TIMEOUT);
            expectImeVisible(TIMEOUT);
        }
    }

    @Test
    public void testSoftInputStateAlwaysVisibleFocusedEditorView() throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                editText.setText("editText");
                editText.requestFocus();

                activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                layout.addView(editText);
                return layout;
            });

            // Wait until the MockIme gets bound to the TestActivity.
            expectBindInput(stream, Process.myPid(), TIMEOUT);

            expectEvent(stream, showSoftInputMatcher(0), TIMEOUT);
        }
    }

    @ApiTest(apis = {"android.inputmethodservice.InputMethodService#showSoftInput"})
    @Test
    public void testSoftInputStateAlwaysVisibleFocusEditorAfterLaunch() throws Exception {
        Assume.assumeFalse(isPreventImeStartup());
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            // Launch a test activity with STATE_ALWAYS_VISIBLE without requesting editor focus.
            AtomicReference<EditText> editTextRef = new AtomicReference<>();
            TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                editTextRef.set(editText);
                editText.setText("editText");
                activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                layout.addView(editText);
                return layout;
            });

            // Wait until the MockIme gets bound to the TestActivity.
            expectBindInput(stream, Process.myPid(), TIMEOUT);

            // Not expect showSoftInput called when the editor not yet focused.
            notExpectEvent(stream, showSoftInputMatcher(0),
                    NOT_EXPECT_TIMEOUT);

            // Expect showSoftInput called when the editor is focused.
            instrumentation.runOnMainSync(editTextRef.get()::requestFocus);
            clickOnViewCenter(editTextRef.get());
            assertTrue(TestUtils.getOnMainSync(() -> editTextRef.get().hasFocus()
                    && editTextRef.get().hasWindowFocus()));
            expectEvent(stream, showSoftInputMatcher(0), TIMEOUT);
        }
    }

    /**
     * Makes sure that an existing {@link android.view.inputmethod.InputConnection} will not be
     * invalidated by showing a focusable {@link PopupWindow} with
     * {@link PopupWindow#INPUT_METHOD_NOT_NEEDED}.
     *
     * <p>If {@link android.view.WindowManager.LayoutParams#FLAG_ALT_FOCUSABLE_IM} is set and
     * {@link android.view.WindowManager.LayoutParams#FLAG_NOT_FOCUSABLE} is not set to a
     * {@link android.view.Window}, showing that window must not invalidate an existing valid
     * {@link android.view.inputmethod.InputConnection}.</p>
     *
     * @see android.view.WindowManager.LayoutParams#mayUseInputMethod(int)
     */
    @Test
    public void testFocusableWindowDoesNotInvalidateExistingInputConnection() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker1 = getTestMarker(FIRST_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker1);
            instrumentation.runOnMainSync(editText::requestFocus);

            // Wait until the MockIme gets bound to the TestActivity.
            expectBindInput(stream, Process.myPid(), TIMEOUT);

            expectEvent(stream, editorMatcher("onStartInput", marker1), TIMEOUT);

            // Make sure that InputConnection#commitText() works.
            final ImeCommand commit1 = imeSession.callCommitText("test commit", 1);
            expectCommand(stream, commit1, TIMEOUT);
            TestUtils.waitOnMainUntil(
                    () -> TextUtils.equals(editText.getText(), "test commit"), TIMEOUT);
            instrumentation.runOnMainSync(() -> editText.setText(""));

            // Create then show a popup window that cannot be the IME target.
            try (AutoCloseableWrapper<PopupWindow> popupWindowWrapper = AutoCloseableWrapper.create(
                TestUtils.getOnMainSync(() -> {
                    final Context context = instrumentation.getTargetContext();
                    final PopupWindow popup = new PopupWindow(context);
                    popup.setFocusable(true);
                    popup.setInputMethodMode(INPUT_METHOD_NOT_NEEDED);
                    final TextView textView = new TextView(context);
                    textView.setText("Test Text");
                    popup.setContentView(textView);
                    popup.showAsDropDown(editText);
                    return popup;
                }), popupWindow -> runOnMainSync(popupWindow::dismiss))
            ) {
                instrumentation.waitForIdleSync();

                // Make sure that the EditText no longer has window-focus
                TestUtils.waitOnMainUntil(() -> !editText.hasWindowFocus(), TIMEOUT);

                // Make sure that InputConnection#commitText() works.
                final ImeCommand commit2 = imeSession.callCommitText("Hello!", 1);
                expectCommand(stream, commit2, TIMEOUT);
                TestUtils.waitOnMainUntil(
                        () -> TextUtils.equals(editText.getText(), "Hello!"), TIMEOUT);
                instrumentation.runOnMainSync(() -> editText.setText(""));

                stream.skipAll();

                final String marker2 = getTestMarker(SECOND_EDIT_TEXT_TAG);
                // Call InputMethodManager#restartInput()
                instrumentation.runOnMainSync(() -> {
                    editText.setPrivateImeOptions(marker2);
                    editText.getContext()
                            .getSystemService(InputMethodManager.class)
                            .restartInput(editText);
                });

                // Make sure that onStartInput() is called with restarting == true.
                expectEvent(stream, editorMatcherRestarting("onStartInput", marker2, true),
                        TIMEOUT);

                // Make sure that InputConnection#commitText() works.
                final ImeCommand commit3 = imeSession.callCommitText("World!", 1);
                expectCommand(stream, commit3, TIMEOUT);
                TestUtils.waitOnMainUntil(
                        () -> TextUtils.equals(editText.getText(), "World!"), TIMEOUT);
                instrumentation.runOnMainSync(() -> editText.setText(""));
            }

            instrumentation.waitForIdleSync();

            // Make sure that the EditText now has window-focus again.
            TestUtils.waitOnMainUntil(editText::hasWindowFocus, TIMEOUT);

            // Make sure that InputConnection#commitText() works.
            final ImeCommand commit4 = imeSession.callCommitText("Done!", 1);
            expectCommand(stream, commit4, TIMEOUT);
            TestUtils.waitOnMainUntil(
                    () -> TextUtils.equals(editText.getText(), "Done!"), TIMEOUT);
            instrumentation.runOnMainSync(() -> editText.setText(""));
        }
    }

    /**
     * Test case for Bug 152698568.
     *
     * <p>This test ensures that showing a non-focusable {@link PopupWindow} with
     * {@link PopupWindow#INPUT_METHOD_NEEDED} does not affect IME visibility.</p>
     */
    @Test
    public void testNonFocusablePopupWindowDoesNotAffectImeVisibility() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            final EditText editText = launchTestActivity(marker);

            // Wait until the MockIme is connected to the edit text.
            runOnMainSync(editText::requestFocus);
            expectBindInput(stream, Process.myPid(), TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);

            expectImeInvisible(TIMEOUT);

            // Show IME.
            runOnMainSync(() -> editText.getContext().getSystemService(InputMethodManager.class)
                    .showSoftInput(editText, 0));

            expectEvent(stream, editorMatcher("onStartInputView", marker), TIMEOUT);
            expectImeVisible(TIMEOUT);

            // Create then show a non-focusable PopupWindow with INPUT_METHOD_NEEDED.
            try (AutoCloseableWrapper<PopupWindow> popupWindowWrapper = AutoCloseableWrapper.create(
                TestUtils.getOnMainSync(() -> {
                    final Context context = instrumentation.getTargetContext();
                    final PopupWindow popup = new PopupWindow(context);
                    popup.setFocusable(false);
                    popup.setInputMethodMode(INPUT_METHOD_NEEDED);
                    final TextView textView = new TextView(context);
                    textView.setText("Popup");
                    popup.setContentView(textView);
                    // Show the popup window.
                    popup.showAsDropDown(editText);
                    return popup;
                }), popup -> TestUtils.runOnMainSync(popup::dismiss))
            ) {
                instrumentation.waitForIdleSync();

                // Make sure that the IME remains to be visible.
                expectImeVisible(TIMEOUT);

                SystemClock.sleep(NOT_EXPECT_TIMEOUT);

                // Make sure that the IME remains to be visible.
                expectImeVisible(TIMEOUT);
            }
        }
    }

    /**
     * Verifies that previously having an IME Overlay Layering Target (IME Layering Target with
     * FLAG_NOT_FOCUSABLE and FLAG_ALT_FOCUSABLE_IM) does not lead to an IME hide request when the
     * IME Input Target becomes invisible.
     */
    @Test
    public void testRemovedImeOverlayLayeringTargetDoesNotAffectImeVisibility() throws Exception {
        final var wmState = new WindowManagerStateHelper();

        try (var session = createTestImeSession()) {
            final var stream = session.openEventStream();

            // Launch activity with FLAG_NOT_FOCUSABLE and FLAG_ALT_FOCUSABLE_IM.
            new TestActivity.Starter().startSync(activity -> {
                final int flags = FLAG_NOT_FOCUSABLE | FLAG_ALT_FOCUSABLE_IM;
                activity.getWindow().setFlags(flags, flags);
                return new LinearLayout(activity);
            }, TestActivity2.class);
            notExpectEvent(stream, eventMatcher("onStartInputView"),
                    NOT_EXPECT_TIMEOUT);
            expectImeInvisible(TIMEOUT);

            // Launch a focusable activity
            final String marker = getTestMarker();
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            final TestActivity focusableActivity = TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);
                final EditText editText = new EditText(activity);
                editTextRef.set(editText);
                layout.addView(editText);
                editText.setHint("focused editText");
                editText.setPrivateImeOptions(marker);
                editText.requestFocus();
                return layout;
            });
            wmState.waitAndAssertFocusedActivity(
                    "Focusable activity should be focused after launch",
                    focusableActivity.getComponentName());
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);
            expectImeInvisible(TIMEOUT);

            runOnMainSync(() -> {
                final EditText editText = editTextRef.get();
                editText.requestFocus();
                editText.getContext().getSystemService(InputMethodManager.class)
                        .showSoftInput(editText, 0);
            });

            expectEvent(stream, editorMatcher("onStartInputView", marker), TIMEOUT);
            expectImeVisible(TIMEOUT);

            runOnMainSync(() ->
                    focusableActivity.getWindow().getDecorView().setVisibility(View.INVISIBLE));
            wmState.waitAndAssertWindowSurfaceShown(
                    getWindowName(focusableActivity.getComponentName()), false /* shown */);

            // IME should remain visible after the IME Input Target becomes invisible, when an
            // IME Overlay Layering Target was previously shown.
            expectImeVisible(TIMEOUT);

            runOnMainSync(() ->
                    focusableActivity.getWindow().getDecorView().setVisibility(View.VISIBLE));
            wmState.waitAndAssertWindowSurfaceShown(
                    getWindowName(focusableActivity.getComponentName()), true /* shown */);

            // IME should still be visible when the IME Input Target becomes visible again.
            expectImeVisible(TIMEOUT);
        }
    }

    /**
     * Test case for Bug 70629102.
     *
     * {@link InputMethodManager#restartInput(View)} can be called even when another process
     * temporarily owns focused window. {@link InputMethodManager} should continue to work after
     * the IME target application gains window focus again.
     */
    @Test
    public void testRestartInputWhileOtherProcessHasWindowFocus() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            final EditText editText = launchTestActivity(marker);
            instrumentation.runOnMainSync(editText::requestFocus);

            // Wait until the MockIme gets bound to the TestActivity.
            expectBindInput(stream, Process.myPid(), TIMEOUT);

            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);

            // Get app window token
            final IBinder appWindowToken = TestUtils.getOnMainSync(
                    editText::getApplicationWindowToken);

            try (WindowFocusStealer focusStealer =
                         WindowFocusStealer.connect(instrumentation.getTargetContext(), TIMEOUT)) {

                focusStealer.stealWindowFocus(appWindowToken, TIMEOUT);

                // Wait until the edit text loses window focus.
                TestUtils.waitOnMainUntil(() -> !editText.hasWindowFocus(), TIMEOUT);

                // Call InputMethodManager#restartInput()
                instrumentation.runOnMainSync(() -> {
                    editText.getContext()
                            .getSystemService(InputMethodManager.class)
                            .restartInput(editText);
                });
            }

            // Wait until the edit text gains window focus again.
            TestUtils.waitOnMainUntil(editText::hasWindowFocus, TIMEOUT);

            // Make sure that InputConnection#commitText() still works.
            final ImeCommand command = imeSession.callCommitText("test commit", 1);
            expectCommand(stream, command, TIMEOUT);

            TestUtils.waitOnMainUntil(
                    () -> TextUtils.equals(editText.getText(), "test commit"), TIMEOUT);
        }
    }

    /**
     * Test {@link EditText#setShowSoftInputOnFocus(boolean)}.
     */
    @Test
    public void testSetShowInputOnFocus() throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            final EditText editText = launchTestActivity(marker);
            runOnMainSync(() -> editText.setShowSoftInputOnFocus(false));

            // Wait until "onStartInput" gets called for the EditText.
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);

            clickOnViewCenter(editText);

            // "showSoftInput" must not happen when setShowSoftInputOnFocus(false) is called.
            notExpectEvent(stream, showSoftInputMatcher(0),
                    NOT_EXPECT_TIMEOUT);
        }
    }

    @Test
    public void testMultiWindowFocusHandleOnDifferentUiThread() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (var session = CloseOnce.of(new ServiceSession(instrumentation));
                MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            // Start a TestActivity and verify the edit text will receive focus and keyboard shown.
            final String marker1 = getTestMarker(FIRST_EDIT_TEXT_TAG);
            final EditText editText = launchTestActivity(marker1);

            // Wait until the MockIme gets bound to the TestActivity.
            expectBindInput(stream, Process.myPid(), TIMEOUT);

            final var display = editText.getContext().getDisplay();
            /*
             * Since this test relies on window focus with multiple windows involved, we need to
             * use a global method of emulating touch that goes through the entire pipeline. This
             * ensures that the window manager is aware of the tap that occurred, and provides
             * window focus to the tapped window.
             */
            try (var touch = new UinputTouchScreen(instrumentation, display)) {
                touch.tapOnViewCenter(editText);
                TestUtils.waitOnMainUntil(editText::hasWindowFocus, TIMEOUT);

                expectEvent(stream, editorMatcher("onStartInput", marker1), TIMEOUT);
                expectEvent(stream, showSoftInputMatcher(0), TIMEOUT);

                // Create a popupTextView which from Service with different UI thread.
                final WindowFocusHandleService service = session.get().getService();
                final EditText popupTextView = service.getPopupTextView();
                assertNotSame(popupTextView.getHandler().getLooper(), service.getMainLooper());

                // Verify popupTextView will also receive window focus change and soft keyboard
                // shown after tapping the view.
                final String marker2 = getTestMarker(SECOND_EDIT_TEXT_TAG);
                popupTextView.post(
                        () -> {
                            popupTextView.setPrivateImeOptions(marker2);
                            popupTextView.requestFocus();
                        });
                TestUtils.waitOnMainUntil(service::hasPopupTextViewFocus, TIMEOUT);

                // Calling requestFocus() triggers WindowFocusHandleService's focus listener,
                // which clears FLAG_NOT_FOCUSABLE and makes the window focusable.
                // We must wait for the resulting window focus and onStartInput before tapping,
                // otherwise the showSoftInput request from the tap might be rejected by WMS
                // if it arrives before the IME input target is updated.
                TestUtils.waitOnMainUntil(
                        () -> service.hasPopupTextWindowFocus() && !editText.hasWindowFocus(),
                        TIMEOUT);
                expectEvent(stream, editorMatcher("onStartInput", marker2), TIMEOUT);

                touch.tapOnViewCenter(popupTextView);
                expectEvent(stream, showSoftInputMatcher(0), TIMEOUT);

                // Tap editText again, verify soft keyboard and window focus will come back.
                touch.tapOnViewCenter(editText);
                TestUtils.waitOnMainUntil(
                        () -> editText.hasWindowFocus() && !service.hasPopupTextWindowFocus(),
                        TIMEOUT);
                expectEvent(stream, editorMatcher("onStartInput", marker1), TIMEOUT);

                // Remove the popTextView window and back to test activity, and then verify if
                // commitText is still workable.
                session.close();
                TestUtils.waitOnMainUntil(editText::hasWindowFocus, TIMEOUT);
                final ImeCommand commit = imeSession.callCommitText("test commit", 1);
                expectCommand(stream, commit, TIMEOUT);
                TestUtils.waitOnMainUntil(
                        () -> TextUtils.equals(editText.getText(), "test commit"), TIMEOUT);
            }
        }
    }

    @Test
    public void testKeyboardStateAfterImeFocusableFlagChanged() throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();
            final String marker = getTestMarker();
            final TestActivity testActivity = TestActivity.startSync(activity-> {
                // Initially set activity window to not IME focusable.
                activity.getWindow().addFlags(FLAG_ALT_FOCUSABLE_IM);

                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                editText.setPrivateImeOptions(marker);
                editText.setHint("editText");
                editTextRef.set(editText);
                editText.requestFocus();

                layout.addView(editText);
                return layout;
            });

            // Tap editText, expect there is no "onStartInput", and "showSoftInput" happened.
            final EditText editText = editTextRef.get();
            clickOnViewCenter(editText);
            notExpectEvent(stream, editorMatcher("onStartInput", marker), NOT_EXPECT_TIMEOUT);
            notExpectEvent(stream, showSoftInputMatcher(0),
                    NOT_EXPECT_TIMEOUT);

            // Set testActivity window to be IME focusable.
            testActivity.getWindow().getDecorView().post(() -> {
                testActivity.getWindow().clearFlags(FLAG_ALT_FOCUSABLE_IM);
                editTextRef.get().requestFocus();
            });

            // Make sure test activity's window has changed to be IME focusable.
            TestUtils.waitOnMainUntil(() -> WindowManager.LayoutParams.mayUseInputMethod(
                    testActivity.getWindow().getAttributes().flags), TIMEOUT);

            // Tap editText for the second time.
            clickOnViewCenter(editText);
            assertTrue(TestUtils.getOnMainSync(() -> editText.hasFocus()
                    && editText.hasWindowFocus()));

            // "onStartInput", and "showSoftInput" must happen when editText became IME focusable.
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);
            expectEvent(stream, showSoftInputMatcher(0), TIMEOUT);
        }
    }

    @Test
    public void testOnCheckIsTextEditorRunOnUIThread() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        final CountDownLatch uiThreadSignal = new CountDownLatch(1);
        try (var session = CloseOnce.of(new ServiceSession(instrumentation))) {
            // Create a popupTextView which from Service with different UI thread and set a
            // countDownLatch to verify onCheckIsTextEditor run on UI thread.
            final WindowFocusHandleService service = session.get().getService();
            service.setUiThreadSignal(uiThreadSignal);
            final EditText popupTextView = service.getPopupTextView();
            assertNotSame(popupTextView.getHandler().getLooper(), service.getMainLooper());

            clickOnViewCenter(popupTextView);

            // Wait until the UI thread countDownLatch reach to 0 or timeout
            assertTrue(uiThreadSignal.await(EXPECT_TIMEOUT, TimeUnit.MILLISECONDS));
        }
    }

    /**
     * Make sure that {@link View#isInEditMode()} will never get called on a non-UI thread even if
     * {@link InputMethodManager#isActive()} is called on a background thread.
     *
     * <p>This is basically a regression test for b/286016109.</p>
     */
    @Test
    public void testOnCheckIsTextEditorRunOnUIThreadWithInputMethodManagerIsActive()
            throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = MockImeSession.create(
                instrumentation.getContext(),
                instrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker1 = getTestMarker(FIRST_EDIT_TEXT_TAG);
            final AtomicReference<LinearLayout> layoutRef = new AtomicReference<>();

            // Launch test activity
            TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);
                final EditText editText = new EditText(activity);
                editText.setPrivateImeOptions(marker1);
                editText.setHint("editText");
                layoutRef.set(layout);
                layout.addView(editText);

                editText.requestFocus();
                return layout;
            });

            // "onStartInput" gets called for the EditText.
            expectEvent(stream, editorMatcher("onStartInput", marker1), TIMEOUT);

            final HandlerThread backgroundThread = new HandlerThread("testthread");
            backgroundThread.start();

            final AtomicBoolean nonUiThreadCallMade = new AtomicBoolean(false);
            final CountDownLatch latch = new CountDownLatch(1);
            final String marker2 = getTestMarker(SECOND_EDIT_TEXT_TAG);
            runOnMainSync(() -> {
                final LinearLayout layout = layoutRef.get();
                final EditText editText2 = new EditText(layout.getContext()) {
                    @Override
                    public boolean onCheckIsTextEditor() {
                        if (!Looper.getMainLooper().isCurrentThread()) {
                            nonUiThreadCallMade.set(true);
                        }
                        return super.onCheckIsTextEditor();
                    }
                };
                editText2.setPrivateImeOptions(marker2);
                layout.addView(editText2);
                editText2.requestFocus();

                final InputMethodManager imm =
                        Objects.requireNonNull(
                                layout.getContext().getSystemService(InputMethodManager.class));
                Handler.createAsync(backgroundThread.getLooper()).post(() -> {
                    // IMM#isActive() is known to have side effect to trigger startInput().
                    // Do this on a background thread to emulate b/286016109
                    imm.isActive();
                    latch.countDown();
                });
            });
            backgroundThread.quitSafely();
            assertTrue(latch.await(TIMEOUT, TimeUnit.MILLISECONDS));

            expectEvent(stream, editorMatcher("onStartInput", marker2), TIMEOUT);
            assertFalse(nonUiThreadCallMade.get());
        }
    }

    @Test
    public void testRequestFocusOnWindowFocusChanged() throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();
            final AtomicReference<EditText> editTextRef = new AtomicReference<>();

            // Launch test activity
            TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                editText.setPrivateImeOptions(marker);
                editText.setHint("editText");

                // Request focus when onWindowFocusChanged
                final ViewTreeObserver observer = editText.getViewTreeObserver();
                observer.addOnWindowFocusChangeListener(
                        new ViewTreeObserver.OnWindowFocusChangeListener() {
                            @Override
                            public void onWindowFocusChanged(boolean hasFocus) {
                                editText.requestFocus();
                            }
                        });
                editTextRef.set(editText);
                layout.addView(editText);
                return layout;
            });

            final EditText editText = editTextRef.get();
            clickOnViewCenter(editText);

            // "onStartInput" and "showSoftInput" gets called for the EditText.
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);
            expectEvent(stream, showSoftInputMatcher(0), TIMEOUT);

            // No "hideSoftInput" happened
            notExpectEvent(stream, hideSoftInputMatcher(), NOT_EXPECT_TIMEOUT);
        }
    }

    /**
     * Start an activity with a focused test editor and wait for the IME to become visible,
     * then start another activity with the given {@code softInputMode} and an <b>unfocused</b>
     * test editor.
     *
     * @return the event stream positioned before the second app is launched
     */
    private ImeEventStream startFocusedEditorActivity_thenAnotherUnfocusedEditorActivity(
            int softInputMode)
            throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final String marker = getTestMarker();

            // Launch an activity with a text edit and request focus
            TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                editText.setText("editText");
                editText.setPrivateImeOptions(marker);
                editText.requestFocus();

                activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                layout.addView(editText);
                return layout;
            });

            ImeEventStream stream = imeSession.openEventStream();

            // Wait until the MockIme gets bound and started for the TestActivity.
            expectBindInput(stream, Process.myPid(), TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);
            expectImeVisible(TIMEOUT);

            // Skip events relating to showStateInitializeActivity() and TestActivity1
            stream.skipAll();

            // Launch another activity without a text edit but with the requested softInputMode set
            TestActivity2.startSync(activity -> {
                activity.getWindow().setSoftInputMode(softInputMode);

                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);

                final EditText editText = new EditText(activity);
                // Do not request focus for the editText
                editText.setText("Unfocused editText");
                layout.addView(editText);
                return layout;
            });

            return stream;
        }
    }

    @Test
    public void testUnfocusedEditor_stateUnspecified_hidesIme() throws Exception {
        Assume.assumeFalse(isPreventImeStartup());
        ImeEventStream stream = startFocusedEditorActivity_thenAnotherUnfocusedEditorActivity(
                SOFT_INPUT_STATE_UNSPECIFIED);
        expectEvent(stream, hideSoftInputMatcher(), EXPECT_TIMEOUT);
        expectEvent(stream, eventMatcher("onFinishInput"), EXPECT_TIMEOUT);
    }

    @Test
    public void testUnfocusedEditor_stateHidden_hidesIme() throws Exception {
        Assume.assumeFalse(isPreventImeStartup());
        ImeEventStream stream = startFocusedEditorActivity_thenAnotherUnfocusedEditorActivity(
                SOFT_INPUT_STATE_HIDDEN);
        expectEvent(stream, hideSoftInputMatcher(), EXPECT_TIMEOUT);
        expectEvent(stream, eventMatcher("onFinishInput"), EXPECT_TIMEOUT);
    }

    @Test
    public void testUnfocusedEditor_stateAlwaysHidden_hidesIme() throws Exception {
        Assume.assumeFalse(isPreventImeStartup());
        ImeEventStream stream = startFocusedEditorActivity_thenAnotherUnfocusedEditorActivity(
                SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        expectEvent(stream, hideSoftInputMatcher(), EXPECT_TIMEOUT);
        expectEvent(stream, eventMatcher("onFinishInput"), EXPECT_TIMEOUT);
    }

    @Test
    @ApiTest(apis = {"android.inputmethodservice.InputMethodService#onStartInput",
            "android.inputmethodservice.InputMethodService#showSoftInput"})
    public void testUnfocusedEditor_stateVisible() throws Exception {
        Assume.assumeFalse(isPreventImeStartup());
        ImeEventStream stream = startFocusedEditorActivity_thenAnotherUnfocusedEditorActivity(
                SOFT_INPUT_STATE_VISIBLE);
        // The previous IME should be finished
        expectEvent(stream, eventMatcher("onFinishInput"), EXPECT_TIMEOUT);

        // Input should be started
        expectEvent(stream, eventMatcher("onStartInput"), EXPECT_TIMEOUT);

        // The keyboard should not be shown after launching an activity with
        // SOFT_INPUT_STATE_VISIBLE and no focused editor
        notExpectEvent(stream, showSoftInputMatcher(0), NOT_EXPECT_TIMEOUT);
    }

    @Test
    @ApiTest(apis = {"android.inputmethodservice.InputMethodService#onStartInput",
            "android.inputmethodservice.InputMethodService#showSoftInput"})
    public void testUnfocusedEditor_stateAlwaysVisible() throws Exception {
        Assume.assumeFalse(isPreventImeStartup());
        ImeEventStream stream = startFocusedEditorActivity_thenAnotherUnfocusedEditorActivity(
                SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        // The previous IME should be finished
        expectEvent(stream, eventMatcher("onFinishInput"), EXPECT_TIMEOUT);

        // Input should be started
        expectEvent(stream, eventMatcher("onStartInput"), EXPECT_TIMEOUT);

        // The keyboard should not be shown after launching an activity with
        // SOFT_INPUT_STATE_ALWAYS_VISIBLE and no focused editor
        notExpectEvent(stream, showSoftInputMatcher(0), NOT_EXPECT_TIMEOUT);
    }

    @Test
    @ApiTest(apis = {"android.inputmethodservice.InputMethodService#onStartInput",
            "android.inputmethodservice.InputMethodService#showSoftInput"})
    public void testUnfocusedEditor_stateUnchanged() throws Exception {
        Assume.assumeFalse(isPreventImeStartup());
        ImeEventStream stream = startFocusedEditorActivity_thenAnotherUnfocusedEditorActivity(
                SOFT_INPUT_STATE_UNCHANGED);
        // The previous IME should be finished
        expectEvent(stream, eventMatcher("onFinishInput"), EXPECT_TIMEOUT);

        // Input should be started
        expectEvent(stream, eventMatcher("onStartInput"), EXPECT_TIMEOUT);

        // The keyboard should not be shown after launching an activity with
        // SOFT_INPUT_STATE_UNCHANGED and no focused editor
        notExpectEvent(stream, showSoftInputMatcher(0), NOT_EXPECT_TIMEOUT);
    }

    // Regression test for bug 464373709.
    @RequiresFlagsEnabled(Flags.FLAG_DELAY_START_INPUT_WHEN_WINDOW_WITH_UNFOCUSED_EDITOR_LAUNCHES)
    @Test
    @ApiTest(
            apis = {
                "android.inputmethodservice.InputMethodService#onStartInput",
                "android.inputmethodservice.InputMethodService#onStartInputView",
                "android.inputmethodservice.InputMethodService#showSoftInput"
            })
    public void testNoAdditionalOnStartInputViewOnWindowLaunchWithoutFocusedEditor()
            throws Exception {
        Assume.assumeFalse(isPreventImeStartup());
        try (MockImeSession imeSession = createTestImeSession()) {
            final String marker = getTestMarker();

            // Launch an activity with a text edit and request focus
            TestActivity.startSync(
                    activity -> {
                        final LinearLayout layout = new LinearLayout(activity);
                        layout.setOrientation(LinearLayout.VERTICAL);

                        final EditText editText = new EditText(activity);
                        editText.setText("editText");
                        editText.setPrivateImeOptions(marker);
                        editText.requestFocus();

                        activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                        layout.addView(editText);
                        return layout;
                    });

            ImeEventStream stream = imeSession.openEventStream();

            // Wait until the MockIme gets bound and started for the TestActivity.
            expectBindInput(stream, Process.myPid(), TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), TIMEOUT);
            expectEvent(
                    stream,
                    showSoftInputMatcher(0),
                    EventFilterMode.CHECK_EXIT_EVENT_ONLY,
                    EXPECT_TIMEOUT);
            expectImeVisible(TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInput", marker), NOT_EXPECT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);

            // Launch another activity without a text edit
            TestActivity2.startSync(
                    activity -> {
                        activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_UNCHANGED);

                        final LinearLayout layout = new LinearLayout(activity);
                        layout.setOrientation(LinearLayout.VERTICAL);

                        final EditText editText = new EditText(activity);
                        // Do not request focus for the editText
                        editText.setText("Unfocused editText");
                        layout.addView(editText);
                        return layout;
                    });

            expectEvent(
                    stream,
                    hideSoftInputMatcher(),
                    EventFilterMode.CHECK_ENTER_EVENT_ONLY,
                    EXPECT_TIMEOUT);
            expectEvent(stream, eventMatcher("onFinishInputView"), EXPECT_TIMEOUT);
            expectEvent(stream, eventMatcher("onFinishInput"), EXPECT_TIMEOUT);

            expectEvent(stream, eventMatcher("onStartInput"), EXPECT_TIMEOUT);

            notExpectEvent(stream, eventMatcher("onStartInputView"), NOT_EXPECT_TIMEOUT);
            notExpectEvent(stream, showSoftInputMatcher(0), NOT_EXPECT_TIMEOUT);
        }
    }

    // Regression test for bug 464373709 performed in split-screen.
    @RequiresFlagsEnabled(Flags.FLAG_DELAY_START_INPUT_WHEN_WINDOW_WITH_UNFOCUSED_EDITOR_LAUNCHES)
    @Test
    @ApiTest(
            apis = {
                "android.inputmethodservice.InputMethodService#onStartInput",
                "android.inputmethodservice.InputMethodService#onStartInputView",
                "android.inputmethodservice.InputMethodService#showSoftInput"
            })
    public void testNoAdditionalOnStartInputViewOnWindowLaunchWithoutFocusedEditor_splitScreen()
            throws Exception {
        Assume.assumeFalse(isPreventImeStartup());
        Assume.assumeTrue(TestUtils.supportsSplitScreenMultiWindow());

        try (MockImeSession imeSession = createTestImeSession()) {
            final String marker = getTestMarker();

            // Launch an activity with a text edit and request focus
            final TestActivity splitPrimaryActivity =
                    new TestActivity.Starter()
                            .asNewTask()
                            .startSync(
                                    activity -> {
                                        final LinearLayout layout = new LinearLayout(activity);
                                        layout.setOrientation(LinearLayout.VERTICAL);

                                        final EditText editText = new EditText(activity);
                                        editText.setText("editText");
                                        editText.setPrivateImeOptions(marker);
                                        editText.requestFocus();

                                        activity.getWindow()
                                                .setSoftInputMode(SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                                        layout.addView(editText);
                                        return layout;
                                    },
                                    TestActivity.class);

            ImeEventStream stream = imeSession.openEventStream();

            // Wait until the MockIme gets bound and started for the TestActivity.
            expectBindInput(stream, Process.myPid(), TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);
            expectEvent(stream, editorMatcher("onStartInputView", marker), TIMEOUT);
            expectEvent(
                    stream,
                    showSoftInputMatcher(0),
                    EventFilterMode.CHECK_EXIT_EVENT_ONLY,
                    EXPECT_TIMEOUT);
            expectImeVisible(TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInput", marker), NOT_EXPECT_TIMEOUT);
            notExpectEvent(stream, editorMatcher("onStartInputView", marker), NOT_EXPECT_TIMEOUT);

            new TestActivity.Starter()
                    .asMultipleAdjacentTask()
                    .startSync(
                            splitPrimaryActivity,
                            activity -> {
                                activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_UNCHANGED);

                                final LinearLayout layout = new LinearLayout(activity);
                                layout.setOrientation(LinearLayout.VERTICAL);

                                final EditText editText = new EditText(activity);
                                // Do not request focus for the editText
                                editText.setText("Unfocused editText");
                                layout.addView(editText);
                                return layout;
                            },
                            TestActivity2.class);

            waitOnMainUntil(
                    () -> splitPrimaryActivity.isInMultiWindowMode(),
                    TIMEOUT,
                    "The first test activity should have become multi-window");

            expectEvent(
                    stream,
                    hideSoftInputMatcher(),
                    EventFilterMode.CHECK_ENTER_EVENT_ONLY,
                    EXPECT_TIMEOUT);
            expectEvent(stream, eventMatcher("onFinishInputView"), EXPECT_TIMEOUT);
            expectEvent(stream, eventMatcher("onFinishInput"), EXPECT_TIMEOUT);

            expectEvent(stream, eventMatcher("onStartInput"), EXPECT_TIMEOUT);
            notExpectEvent(stream, eventMatcher("onStartInputView"), NOT_EXPECT_TIMEOUT);
            notExpectEvent(stream, showSoftInputMatcher(0), NOT_EXPECT_TIMEOUT);
        }
    }

    @Test
    public void detachServed_withDifferentNextServed_b211105987() throws Exception {
        final AtomicReference<ViewGroup> layoutRef = new AtomicReference<>();
        final AtomicReference<EditText> firstEditorRef = new AtomicReference<>();
        final AtomicReference<EditText> secondEditorRef = new AtomicReference<>();
        final AtomicReference<InputMethodManager> imm = new AtomicReference<>();

        TestActivity.startSync(activity -> {
            final LinearLayout layout = new LinearLayout(activity);
            layout.setOrientation(LinearLayout.VERTICAL);
            layoutRef.set(layout);

            final EditText editText = new EditText(activity);
            editText.requestFocus();
            firstEditorRef.set(editText);
            layout.addView(editText);
            imm.set(activity.getSystemService(InputMethodManager.class));
            return layout;
        });

        waitOnMainUntil(() -> imm.get().hasActiveInputConnection(firstEditorRef.get()), TIMEOUT);

        runOnMainSync(() -> {
            final ViewGroup layout = layoutRef.get();

            final EditText editText = new EditText(layout.getContext());
            secondEditorRef.set(editText);
            layout.addView(editText);
        });

        waitOnMainUntil(() -> secondEditorRef.get().isLaidOut(), TIMEOUT);

        runOnMainSync(() -> {
            secondEditorRef.get().requestFocus();
            layoutRef.get().removeView(firstEditorRef.get());
        });

        assertTrue(getOnMainSync(() -> imm.get().hasActiveInputConnection(secondEditorRef.get())));
    }

    @Test
    public void testClearCurRootViewWhenDifferentProcessBecomesActive() throws Exception {
        final var editorRef = new AtomicReference<EditText>();
        final var imm = new AtomicReference<InputMethodManager>();

        final var testActivity = TestActivity.startSync(activity -> {
            final var layout = new LinearLayout(activity);
            layout.setOrientation(LinearLayout.VERTICAL);

            final var editText = new EditText(activity);
            editText.requestFocus();
            editorRef.set(editText);
            layout.addView(editText);
            imm.set(activity.getSystemService(InputMethodManager.class));
            return layout;
        });

        waitOnMainUntil(() -> imm.get().hasActiveInputConnection(editorRef.get()), TIMEOUT);

        // launch activity in a different package.
        final var intent = new Intent(Intent.ACTION_MAIN);
        intent.setComponent(new ComponentName(
                "android.view.inputmethod.ctstestapp",
                "android.view.inputmethod.ctstestapp.TranslucentActivity"));
        runOnMainSync(() -> testActivity.startActivity(intent));

        waitOnMainUntil(() -> !imm.get().isCurrentRootView(editorRef.get()), TIMEOUT,
                "Initial activity did not lose IME connection after second activity started.");
    }

    /**
     * A regression test for Bug 260682160.
     *
     * Ensure the input connection will be started eventually when temporary add & remove
     * ALT_FOCUSABLE_IM flag during the editor focus-out and focus-in stage.
     */
    @Test
    public void testInputConnectionWhenAddAndRemoveAltFocusableImFlagInFocus() throws Exception {
        try (MockImeSession imeSession = createTestImeSession()) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker1 = getTestMarker(FIRST_EDIT_TEXT_TAG);
            final String marker2 = getTestMarker(SECOND_EDIT_TEXT_TAG);

            final AtomicReference<EditText> firstEditorRef = new AtomicReference<>();
            final AtomicReference<EditText> secondEditorRef = new AtomicReference<>();

            final TestActivity testActivity = TestActivity.startSync(activity -> {
                final LinearLayout layout = new LinearLayout(activity);
                layout.setOrientation(LinearLayout.VERTICAL);
                final EditText firstEditor = new EditText(activity);
                firstEditor.setPrivateImeOptions(marker1);
                firstEditor.setOnFocusChangeListener((v, hasFocus) -> {
                    if (!hasFocus) {
                        // Test Scenario 1: add ALT_FOCUSABLE_IM flag when the first editor
                        // lost the focus to disable the input and focusing the second editor.
                        activity.getWindow().addFlags(FLAG_ALT_FOCUSABLE_IM);
                        secondEditorRef.get().requestFocus();
                    }
                });
                firstEditor.requestFocus();

                final EditText secondEditor = new EditText(activity);
                secondEditor.setPrivateImeOptions(marker2);
                firstEditorRef.set(firstEditor);
                secondEditorRef.set(secondEditor);
                layout.addView(firstEditor);
                layout.addView(secondEditor);
                activity.getWindow().setSoftInputMode(SOFT_INPUT_STATE_VISIBLE);
                return layout;
            });
            expectEvent(stream, editorMatcher("onStartInput", marker1), TIMEOUT);

            testActivity.runOnUiThread(() -> firstEditorRef.get().clearFocus());
            TestUtils.waitOnMainUntil(() -> secondEditorRef.get().hasFocus(), TIMEOUT);

            testActivity.runOnUiThread(() -> {
                // Test Scenario 2: remove ALT_FOCUSABLE_IM flag & call showSoftInput after
                // the second editor focused.
                testActivity.getWindow().clearFlags(FLAG_ALT_FOCUSABLE_IM);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            final InputMethodManager im =
                    testActivity.getSystemService(InputMethodManager.class);
            // After removing FLAG_ALT_FOCUSABLE_IM, lets wait until InputConnection is created on
            // secondEditor.
            TestUtils.waitOnMainUntil(
                    () -> im.hasActiveInputConnection(secondEditorRef.get()), TIMEOUT);

            testActivity.runOnUiThread(() -> {
                im.showSoftInput(secondEditorRef.get(), 0);
            });

            // Expect the input connection can started and commit the text to the second editor.
            expectEvent(stream, editorMatcher("onStartInput", marker2), TIMEOUT);
            expectImeVisible(TIMEOUT);

            final String testInput = "Test";
            final ImeCommand commitText = imeSession.callCommitText(testInput, 0);
            expectCommand(stream, commitText, EXPECT_TIMEOUT);
            assertThat(secondEditorRef.get().getText().toString()).isEqualTo(testInput);
        }
    }

    @NonNull
    private static MockImeSession createTestImeSession() throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        return MockImeSession.create(
                instrumentation.getContext(),
                instrumentation.getUiAutomation(),
                new ImeSettings.Builder());
    }

    private static class ServiceSession implements ServiceConnection, AutoCloseable {
        private final Context mContext;
        private volatile WindowFocusHandleService mService;

        ServiceSession(Instrumentation instrumentation) {
            mContext = instrumentation.getContext();
            SystemUtil.runWithShellPermissionIdentity(
                    instrumentation.getUiAutomation(),
                    () -> {
                        Intent service = new Intent(mContext, WindowFocusHandleService.class);
                        mContext.bindService(service, this, Context.BIND_AUTO_CREATE);

                        // Wait for service bound.
                        TestUtils.waitOnMainUntil(
                                () -> mService != null,
                                TIMEOUT,
                                "WindowFocusHandleService should be bound");
                        // Wait for the popup text view to be created before returning.
                        // This ensures WindowManager#addView has completed and permission check
                        // passed before subsequent steps drop permissions.
                        mService.waitForPopup();
                    },
                    Manifest.permission.SYSTEM_ALERT_WINDOW);
        }

        @Override
        public void close() throws Exception {
            mContext.unbindService(this);
        }

        WindowFocusHandleService getService() {
            return mService;
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            mService = ((WindowFocusHandleService.LocalBinder) service).getService();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            mService = null;
        }
    }

    private static final class CloseOnce<T extends AutoCloseable> implements AutoCloseable {
        final AtomicBoolean mClosed = new AtomicBoolean(false);
        final T mAutoCloseable;

        private CloseOnce(@NonNull T autoCloseable) {
            mAutoCloseable = autoCloseable;
        }
        @Override
        public void close() throws Exception {
            if (!mClosed.getAndSet(true)) {
                mAutoCloseable.close();
            }
        }

        @NonNull
        T get() {
            return mAutoCloseable;
        }

        @NonNull
        static <T extends AutoCloseable> CloseOnce<T> of(@NonNull T autoCloseable) {
            return new CloseOnce<>(autoCloseable);
        }
    }
}
