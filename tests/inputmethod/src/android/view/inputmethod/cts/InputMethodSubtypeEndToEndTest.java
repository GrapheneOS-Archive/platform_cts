/*
 * Copyright (C) 2022 The Android Open Source Project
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

import static com.android.cts.mockime.ImeEventStreamTestUtils.editorMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.eventMatcher;
import static com.android.cts.mockime.ImeEventStreamTestUtils.expectCommand;
import static com.android.cts.mockime.ImeEventStreamTestUtils.expectEvent;
import static com.android.cts.mockime.ImeEventStreamTestUtils.notExpectEvent;
import static com.android.cts.mockime.ImeEventStreamTestUtils.withDescription;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;

import android.Manifest;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.text.TextUtils;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.view.inputmethod.cts.util.EndToEndImeTestBase;
import android.view.inputmethod.cts.util.SecureSettingsUtils;
import android.view.inputmethod.cts.util.TestActivity;
import android.view.inputmethod.cts.util.TestUtils;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.test.filters.FlakyTest;
import androidx.test.filters.MediumTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bedstead.harrier.DeviceState;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;
import com.android.cts.mockime.ImeEvent;
import com.android.cts.mockime.ImeEventStream;
import com.android.cts.mockime.ImeEventStreamTestUtils.DescribedPredicate;
import com.android.cts.mockime.ImeSettings;
import com.android.cts.mockime.MockIme;
import com.android.cts.mockime.MockImePackageNames;
import com.android.cts.mockime.MockImeSession;

import org.jetbrains.annotations.NotNull;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

@MediumTest
public final class InputMethodSubtypeEndToEndTest extends EndToEndImeTestBase {

    @ClassRule
    @Rule
    public static final DeviceState sDeviceState = new DeviceState();
    static final long TIMEOUT = TimeUnit.SECONDS.toMillis(5);
    // TODO(b/453929129): Reconsider this long timeout.
    private static final long REGISTRATION_TIMEOUT_MS = TimeUnit.MINUTES.toMillis(2);

    private static final String TEST_IME_ID = "com.android.cts.testime/.TestIme";

    private static final String MOCK_IME_WITH_MANY_SUBTYPES_APK_PATH =
            "/data/local/tmp/cts/inputmethod/CtsMockInputMethodWithManySubtypes.apk";
    private static final ComponentName MOCK_IME_WITH_MANY_SUBTYPES =
            ComponentName.createRelative(
                    MockImePackageNames.MockImeManySubtypes, MockIme.class.getName());

    private static final InputMethodSubtype IMPLICITLY_ENABLED_TEST_SUBTYPE =
            new InputMethodSubtype.InputMethodSubtypeBuilder()
                    .setSubtypeId(0x01234567)
                    .setOverridesImplicitlyEnabledSubtype(true)
                    .build();

    private static final InputMethodSubtype IMPLICITLY_ENABLED_TEST_SUBTYPE2 =
            new InputMethodSubtype.InputMethodSubtypeBuilder()
                    .setSubtypeId(0x12345678)
                    .setOverridesImplicitlyEnabledSubtype(true)
                    .build();

    private static final InputMethodSubtype TEST_SUBTYPE1 =
            new InputMethodSubtype.InputMethodSubtypeBuilder()
                    .setSubtypeId(0x23456789)
                    .build();

    private static final InputMethodSubtype TEST_SUBTYPE2 =
            new InputMethodSubtype.InputMethodSubtypeBuilder()
                    .setSubtypeId(0x3456789a)
                    .build();

    private static final InputMethodSubtype TEST_SUBTYPE3 =
            new InputMethodSubtype.InputMethodSubtypeBuilder()
                    .setSubtypeId(0x456789ab)
                    .build();

    private void launchTestActivity(@NonNull String marker) {
        TestActivity.startSync(activity -> {
            final EditText editText = new EditText(activity);
            editText.setPrivateImeOptions(marker);

            final LinearLayout layout = new LinearLayout(activity);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.addView(editText);

            editText.requestFocus();
            return layout;
        });
    }

    @NonNull
    private final InputMethodManager mImm = Objects.requireNonNull(
            InstrumentationRegistry.getInstrumentation().getTargetContext().getSystemService(
                    InputMethodManager.class));

    /**
     * Verifies that {@link InputMethodManager#getCurrentInputMethodSubtype()} returns {@code null}
     * if the current IME does not have any {@link InputMethodSubtype}.
     */
    @Test
    public void testGetCurrentInputMethodSubtypeNull() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = MockImeSession.create(instrumentation.getContext(),
                instrumentation.getUiAutomation(), new ImeSettings.Builder())) {

            assertThat(mImm.getCurrentInputMethodSubtype()).isNull();
        }
    }

    /**
     * Verifies that {@link InputMethodManager#getCurrentInputMethodSubtype()} returns an expected
     * {@link InputMethodSubtype}.
     */
    @Test
    public void testGetCurrentInputMethodSubtype() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = MockImeSession.create(instrumentation.getContext(),
                instrumentation.getUiAutomation(),
                new ImeSettings.Builder().setAdditionalSubtypes(IMPLICITLY_ENABLED_TEST_SUBTYPE))) {

            assertThat(mImm.getCurrentInputMethodSubtype())
                    .isEqualTo(IMPLICITLY_ENABLED_TEST_SUBTYPE);
        }
    }

    /**
     * Verifies that
     * {@link android.inputmethodservice.InputMethodService#onCurrentInputMethodSubtypeChanged(
     * InputMethodSubtype)} will not happen for the cold startup.
     */
    @FlakyTest(bugId = 416362490)
    @Test
    public void testNoOnCurrentInputMethodSubtypeChangedForColdStartup() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = MockImeSession.create(instrumentation.getContext(),
                instrumentation.getUiAutomation(),
                new ImeSettings.Builder().setAdditionalSubtypes(IMPLICITLY_ENABLED_TEST_SUBTYPE))) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            launchTestActivity(marker);

            expectEvent(stream, eventMatcher("onCreate"), TIMEOUT);
            final ImeEventStream eventsAfterOnCreate = stream.copy();

            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);

            // It's OK to pass 0 to timeout as we've already made sure that "onStartInput" happened.
            notExpectEvent(eventsAfterOnCreate, withDescription(
                    "onCurrentInputMethodSubtypeChanged(newSubtype=any)",
                    event -> "onCurrentInputMethodSubtypeChanged".equals(event.getEventName())), 0);
        }
    }

    /**
     * Verifies that {@link android.inputmethodservice.InputMethodService#switchInputMethod(String,
     * InputMethodSubtype)} works to switch {@link InputMethodSubtype} in the same IME.
     */
    @Test
    public void testSubtypeSwitchingInTheSameIme() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = MockImeSession.create(instrumentation.getContext(),
                instrumentation.getUiAutomation(),
                new ImeSettings.Builder().setAdditionalSubtypes(
                        IMPLICITLY_ENABLED_TEST_SUBTYPE, IMPLICITLY_ENABLED_TEST_SUBTYPE2))) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            launchTestActivity(marker);
            expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);

            final InputMethodSubtype initialSubtype = mImm.getCurrentInputMethodSubtype();
            assertThat(initialSubtype).isEqualTo(IMPLICITLY_ENABLED_TEST_SUBTYPE);

            expectCommand(stream, imeSession.callSwitchInputMethod(
                    imeSession.getImeId(), IMPLICITLY_ENABLED_TEST_SUBTYPE2), TIMEOUT);
            final ImeEvent result = expectEvent(stream, eventMatcher("onCurrentInputMethodSubtypeChanged"), TIMEOUT);
            final InputMethodSubtype actualNewSubtype =
                    result.getArguments().getParcelable("newSubtype", InputMethodSubtype.class);
            assertThat(actualNewSubtype).isEqualTo(IMPLICITLY_ENABLED_TEST_SUBTYPE2);

            assertThat(mImm.getLastInputMethodSubtype()).isEqualTo(IMPLICITLY_ENABLED_TEST_SUBTYPE);
            assertThat(mImm.getCurrentInputMethodSubtype())
                    .isEqualTo(IMPLICITLY_ENABLED_TEST_SUBTYPE2);
        }
    }

    /**
     * Verifies that
     * {@link InputMethodManager#setExplicitlyEnabledInputMethodSubtypes(String, int[])} works.
     */
    @Test
    public void testSetExplicitlyEnabledInputMethodSubtypes() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = MockImeSession.create(instrumentation.getContext(),
                instrumentation.getUiAutomation(),
                new ImeSettings.Builder().setAdditionalSubtypes(TEST_SUBTYPE1, TEST_SUBTYPE2,
                        IMPLICITLY_ENABLED_TEST_SUBTYPE))) {
            final ImeEventStream stream = imeSession.openEventStream();

            final String marker = getTestMarker();
            launchTestActivity(marker);

            expectEvent(stream, eventMatcher("onCreate"), TIMEOUT);

            final InputMethodInfo mockImeInfo = mImm.getEnabledInputMethodList().stream()
                    .filter(imi -> TextUtils.equals(imi.getId(), imeSession.getImeId()))
                    .findFirst()
                    .get();

            // By default, implicitlyEnabled subtypes are enabled.
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, false)).isEmpty();
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, true))
                    .containsExactly(IMPLICITLY_ENABLED_TEST_SUBTYPE);

            // IMM#setEnabledInputMethodSubtypes() should be able to update the enabled subtypes.
            expectCommand(stream, imeSession.callSetExplicitlyEnabledInputMethodSubtypes(
                    imeSession.getImeId(), new int[]{TEST_SUBTYPE1.hashCode()}), TIMEOUT);
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, false))
                    .containsExactly(TEST_SUBTYPE1);
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, true))
                    .containsExactly(TEST_SUBTYPE1);

            // an empty array will reset the enabled subtypes.
            expectCommand(stream, imeSession.callSetExplicitlyEnabledInputMethodSubtypes(
                    imeSession.getImeId(),
                    new int[]{}), TIMEOUT);
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, false)).isEmpty();
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, true))
                    .containsExactly(IMPLICITLY_ENABLED_TEST_SUBTYPE);

            // duplicate entries should be just ignored.
            expectCommand(stream, imeSession.callSetExplicitlyEnabledInputMethodSubtypes(
                    imeSession.getImeId(),
                    new int[]{TEST_SUBTYPE1.hashCode(), TEST_SUBTYPE1.hashCode()}), TIMEOUT);
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, false))
                    .containsExactly(TEST_SUBTYPE1);
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, true))
                    .containsExactly(TEST_SUBTYPE1);

            // nonexistent entries should be just ignored.
            expectCommand(stream, imeSession.callSetExplicitlyEnabledInputMethodSubtypes(
                    imeSession.getImeId(),
                    new int[]{TEST_SUBTYPE2.hashCode(), TEST_SUBTYPE3.hashCode()}), TIMEOUT);
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, false))
                    .containsExactly(TEST_SUBTYPE2);
            assertThat(mImm.getEnabledInputMethodSubtypeList(mockImeInfo, true))
                    .containsExactly(TEST_SUBTYPE2);
        }
    }

    /**
     * This is a regression test against Bug 291762796.
     *
     * <p>Suppose the scenario when the system is switching to an IME whose subtypes are already
     * enabled in {@link android.provider.Settings.Secure#ENABLED_INPUT_METHODS} but such subtypes
     * are not included in {@link InputMethodInfo#getSubtypeAt(int)}. This is rather common when
     * such subtypes are dynamically registered by
     * {@link InputMethodManager#setAdditionalInputMethodSubtypes(String, InputMethodSubtype[])},
     * because the system automatically removes additional subtypes in some cases such as updating
     * the IME APK. Then the IME calls
     * {@link InputMethodManager#setAdditionalInputMethodSubtypes(String, InputMethodSubtype[])} to
     * add enabled {@link InputMethodSubtype}s again.
     *
     * <p>There had been a bug that subsequent call of
     * {@link android.inputmethodservice.InputMethodService#switchInputMethod(String,
     * InputMethodSubtype)} fails if {@code imeId} is the caller's IME ID and {@code subtype} is one
     * of dynamically added {@link InputMethodSubtype} that was already enabled. This test makes
     * sure that the issue is not regressed again.</p>
     */
    @Test
    public void testSetAdditionalInputMethodSubtypesForAlreadyEnabledSubtype() throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        try (MockImeSession imeSession = MockImeSession.create(instrumentation.getContext(),
                instrumentation.getUiAutomation(),
                new ImeSettings.Builder())) {
            // Emulate the scenario when additional subtypes are already enabled.
            SecureSettingsUtils.updateEnabledInputMethods(instrumentation.getContext(),
                    imeSession.getImeId(), new InputMethodSubtype[]{
                            TEST_SUBTYPE1, TEST_SUBTYPE2,
                    });

            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();
            launchTestActivity(marker);

            expectEvent(stream, eventMatcher("attachToken"), TIMEOUT);

            expectCommand(stream, imeSession.callSetAdditionalInputMethodSubtypes(
                    imeSession.getImeId(), new InputMethodSubtype[]{TEST_SUBTYPE2}), TIMEOUT);
            expectCommand(stream, imeSession.callSwitchInputMethod(
                    imeSession.getImeId(), TEST_SUBTYPE2), TIMEOUT);
            expectEvent(stream, onCurrentIMSubtypeChangedMatcher(TEST_SUBTYPE2), TIMEOUT);
        }
    }

    @NonNull
    private static List<InputMethodInfo> getInputMethodListWithQueryAllPackage(
            @NonNull Context context) {
        final InputMethodManager imm =
                Objects.requireNonNull(context.getSystemService(InputMethodManager.class));
        return SystemUtil.runWithShellPermissionIdentity(imm::getInputMethodList,
                Manifest.permission.QUERY_ALL_PACKAGES);
    }

    /**
     * Regression test for Bug 342105635.
     */
    @Test
    public void testSetAdditionalInputMethodSubtypeDoesNotRemoveImesInvisibleFromCaller()
            throws Exception  {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

        final var context = instrumentation.getTargetContext();
        assertThat(getInputMethodListWithQueryAllPackage(context).stream()
                .map(InputMethodInfo::getId).toList()).contains(TEST_IME_ID);

        try (MockImeSession imeSession = MockImeSession.create(context,
                instrumentation.getUiAutomation(), new ImeSettings.Builder())) {

            final ImeEventStream stream = imeSession.openEventStream();
            final String marker = getTestMarker();
            launchTestActivity(marker);

            expectEvent(stream, eventMatcher("attachToken"), TIMEOUT);

            expectCommand(stream, imeSession.callSetAdditionalInputMethodSubtypes(
                    imeSession.getImeId(), new InputMethodSubtype[]{TEST_SUBTYPE2}), TIMEOUT);

            assertThat(getInputMethodListWithQueryAllPackage(context).stream()
                    .map(InputMethodInfo::getId).toList()).contains(TEST_IME_ID);
        }
    }

    /**
     * Verifies the behavior where the service already specifies many subtypes in manifest, and also
     * adding many subtypes dynamically. As long as the data size is within the limit, the framework
     * should be able to handle the large subtypes list.
     */
    @Test
    public void testAddManySubtypes() throws Exception {
        final var instrumentation = InstrumentationRegistry.getInstrumentation();
        final var context = instrumentation.getTargetContext();
        final var imm = context.getSystemService(InputMethodManager.class);

        // This APK contains a large statically declared subtypes, thus not installed by default.
        TestUtils.installApk(MOCK_IME_WITH_MANY_SUBTYPES_APK_PATH);
        try {
            // Wait until the IME is loaded.
            PollingCheck.waitFor(
                    REGISTRATION_TIMEOUT_MS,
                    () ->
                            imm.getInputMethodList().stream()
                                    .map(InputMethodInfo::getComponent)
                                    .toList()
                                    .contains(MOCK_IME_WITH_MANY_SUBTYPES),
                    "MockImeManySubtypes must be loaded");

            try (var session =
                    MockImeSession.create(
                            instrumentation.getContext(),
                            instrumentation.getUiAutomation(),
                            new ImeSettings.Builder()
                                    .setMockImePackageName(
                                            MockImePackageNames.MockImeManySubtypes))) {
                final var stream = session.openEventStream();
                final String marker = getTestMarker();
                launchTestActivity(marker);
                expectEvent(stream, eventMatcher("onCreate"), TIMEOUT);
                expectEvent(stream, editorMatcher("onStartInput", marker), TIMEOUT);

                // The IME initially has 100 subtypes, defined in method_with_many_subtypes.xml.
                waitForNumberOfSubtypes(MOCK_IME_WITH_MANY_SUBTYPES, 100);

                // Request 50 additional subtypes. Total should be 100 + 50 = 150.
                expectCommand(
                        stream,
                        session.callSetAdditionalInputMethodSubtypes(
                                session.getImeId(), createFakeSubtypeArray(50)),
                        TIMEOUT);
                waitForNumberOfSubtypes(MOCK_IME_WITH_MANY_SUBTYPES, 150);

                // Request 300 additional subtypes. Total should be 100 + 300 = 400.
                expectCommand(
                        stream,
                        session.callSetAdditionalInputMethodSubtypes(
                                session.getImeId(), createFakeSubtypeArray(300)),
                        TIMEOUT);
                waitForNumberOfSubtypes(MOCK_IME_WITH_MANY_SUBTYPES, 400);

                // Request 0 additional subtypes again to reset. Total should be back to 100.
                expectCommand(
                        stream,
                        session.callSetAdditionalInputMethodSubtypes(
                                session.getImeId(), createFakeSubtypeArray(0)),
                        TIMEOUT);
                waitForNumberOfSubtypes(MOCK_IME_WITH_MANY_SUBTYPES, 100);
            }
        } finally {
            TestUtils.uninstallPackage(MockImePackageNames.MockImeManySubtypes);
        }
    }

    @NotNull
    private static DescribedPredicate<ImeEvent> onCurrentIMSubtypeChangedMatcher(
            InputMethodSubtype subtype) {
        return withDescription(
                "onCurrentInputMethodSubtypeChanged(newSubtype=" + subtype + ")", event -> {
                    if (!"onCurrentInputMethodSubtypeChanged".equals(event.getEventName())) {
                        return false;
                    }
                    var actual = event.getArguments().getParcelable("newSubtype",
                            InputMethodSubtype.class);
                    return Objects.equals(actual, subtype);
                });
    }

    /**
     * Generates a specified number of InputMethodSubtype objects with intentionally large string
     * values for various fields.
     */
    private InputMethodSubtype[] createFakeSubtypeArray(int numOfSubtypes) {
        ArrayList<InputMethodSubtype> additionalSubtypes = new ArrayList<>(numOfSubtypes);
        for (int i = 0; i < numOfSubtypes; i++) {
            String longText = "a".repeat(128);

            final var largeSubtype =
                    new InputMethodSubtype.InputMethodSubtypeBuilder()
                            .setSubtypeId(0x1234567 + i)
                            .setOverridesImplicitlyEnabledSubtype(true)
                            .setPhysicalKeyboardHint(null, longText)
                            .setLanguageTag(longText)
                            .setSubtypeLocale(longText)
                            .setSubtypeMode("additional mode " + i)
                            .setSubtypeExtraValue(longText)
                            .build();
            additionalSubtypes.add(largeSubtype);
        }
        return additionalSubtypes.toArray(new InputMethodSubtype[0]);
    }

    /** Wait for InputMethodManager returns the specified number of subtypes. */
    private void waitForNumberOfSubtypes(@NonNull ComponentName componentName, int numOfSubtypes) {
        final var imm =
                InstrumentationRegistry.getInstrumentation()
                        .getTargetContext()
                        .getSystemService(InputMethodManager.class);
        PollingCheck.waitFor(
                TIMEOUT,
                () ->
                        imm.getInputMethodList().stream()
                                .filter(im -> im.getComponent().equals(componentName))
                                .anyMatch(im -> im.getSubtypeCount() == numOfSubtypes),
                "MOCK_IME_WITH_MANY_SUBTYPES should have " + numOfSubtypes + " subtypes");

        // getEnabledInputMethodSubtypeList (with allowsImplicitlyEnabledSubtypes = true) returns
        // a list per mode. We intentionally set different mode string for all subtypes for testing
        // in #createFakeSubtypeArray, thus the returned result should have the same number of
        // subtypes.
        assertEquals(
                numOfSubtypes,
                imm.getEnabledInputMethodSubtypeList(
                                imm.getCurrentInputMethodInfo(),
                                /* allowsImplicitlyEnabledSubtypes= */ true)
                        .size());
    }
}
