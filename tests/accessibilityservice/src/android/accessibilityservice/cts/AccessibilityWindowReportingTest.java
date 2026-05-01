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

package android.accessibilityservice.cts;

import static android.accessibilityservice.cts.utils.AccessibilityEventFilterUtils.filterWaitForAll;
import static android.accessibilityservice.cts.utils.AccessibilityEventFilterUtils.filterWindowsChangeTypesAndWindowTitle;
import static android.accessibilityservice.cts.utils.AccessibilityEventFilterUtils.filterWindowsChangedWithChangeTypes;
import static android.accessibilityservice.cts.utils.ActivityLaunchUtils.findWindowByTitle;
import static android.accessibilityservice.cts.utils.ActivityLaunchUtils.findWindowByTitleAndDisplay;
import static android.accessibilityservice.cts.utils.ActivityLaunchUtils.supportsMultiDisplay;
import static android.accessibilityservice.cts.utils.CtsTestUtils.DEFAULT_GLOBAL_TIMEOUT_MS;
import static android.accessibilityservice.cts.utils.CtsTestUtils.DEFAULT_IDLE_TIMEOUT_MS;
import static android.accessibilityservice.cts.utils.CtsTestUtils.isAutomotive;
import static android.accessibilityservice.cts.utils.DisplayUtils.VirtualDisplaySession;
import static android.accessibilityservice.cts.utils.WindowCreationUtils.TOP_WINDOW_TITLE;
import static android.content.pm.PackageManager.FEATURE_LEANBACK;
import static android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE;
import static android.view.accessibility.AccessibilityEvent.TYPE_WINDOWS_CHANGED;
import static android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_ACCESSIBILITY_FOCUSED;
import static android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_ACTIVE;
import static android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_ADDED;
import static android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_BOUNDS;
import static android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_CHILDREN;
import static android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_FOCUSED;
import static android.view.accessibility.AccessibilityEvent.WINDOWS_CHANGE_TITLE;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.accessibility.cts.common.AccessibilityDumpOnFailureRule;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.cts.activities.AccessibilityWindowReportingActivity;
import android.accessibilityservice.cts.activities.NonDefaultDisplayActivity;
import android.accessibilityservice.cts.activities.NotTouchableWindowTestActivity;
import android.accessibilityservice.cts.utils.ActivityLaunchUtils;
import android.accessibilityservice.cts.utils.AnimationTestRule;
import android.accessibilityservice.cts.utils.DisplayUtils;
import android.accessibilityservice.cts.utils.WindowCreationUtils;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Instrumentation;
import android.app.PictureInPictureParams;
import android.app.UiAutomation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.SystemUtil;
import com.android.compatibility.common.util.TestUtils;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests that window changes produce the correct events and that AccessibilityWindowInfos are
 * properly populated
 */
@RunWith(AndroidJUnit4.class)
@CddTest(requirements = {"3.10/C-1-1,C-1-2"})
public class AccessibilityWindowReportingTest {
    private static final int TIMEOUT_ASYNC_PROCESSING = 5000;
    private static Instrumentation sInstrumentation;
    private static UiAutomation sUiAutomation;
    private Activity mActivity;
    private CharSequence mActivityTitle;

    private final ActivityScenarioRule<AccessibilityWindowReportingActivity> mActivityRule =
            new ActivityScenarioRule<>(AccessibilityWindowReportingActivity.class);

    private final AccessibilityDumpOnFailureRule mDumpOnFailureRule =
            new AccessibilityDumpOnFailureRule();

    // testDisableWindowAnimations modifies the animation scales. Adding AnimationTestRule to
    // ensure the animation scales are properly restored.
    private final AnimationTestRule mAnimationRule = new AnimationTestRule(sUiAutomation);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final RuleChain mRuleChain =
            RuleChain.outerRule(mAnimationRule)
                    .around(mActivityRule)
                    .around(mDumpOnFailureRule)
                    .around(mCheckFlagsRule);

    @BeforeClass
    public static void oneTimeSetup() throws Exception {
        sInstrumentation = InstrumentationRegistry.getInstrumentation();
        sUiAutomation = sInstrumentation.getUiAutomation();
        AccessibilityServiceInfo info = sUiAutomation.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        sUiAutomation.setServiceInfo(info);
    }

    @AfterClass
    public static void finalTearDown() {
        sUiAutomation.destroy();
    }

    @Before
    public void setUp() throws Exception {
        sInstrumentation.setInTouchMode(false);
        mActivityRule
                .getScenario()
                .moveToState(Lifecycle.State.RESUMED)
                .onActivity(
                        activity -> {
                            mActivity = activity;
                            mActivityTitle = mActivity.getTitle();
                        });
        sUiAutomation.waitForIdle(DEFAULT_IDLE_TIMEOUT_MS, DEFAULT_GLOBAL_TIMEOUT_MS);
    }

    @After
    public void cleanUp() {
        sInstrumentation.resetInTouchMode();
    }

    private static boolean perDisplayFocusEnabled() {
        return sInstrumentation.getTargetContext().getResources()
                .getBoolean(android.R.bool.config_perDisplayFocusEnabled);
    }

    @Test
    @Presubmit
    public void testUpdatedWindowTitle_generatesEventAndIsReturnedByGetTitle() {
        final String updatedTitle = "Updated Title";
        try {
            sUiAutomation.executeAndWaitForEvent(
                    () -> sInstrumentation.runOnMainSync(() -> mActivity.setTitle(updatedTitle)),
                    filterWindowsChangedWithChangeTypes(WINDOWS_CHANGE_TITLE),
                    TIMEOUT_ASYNC_PROCESSING);
        } catch (TimeoutException exception) {
            throw new RuntimeException(
                    "Failed to get windows changed event for title update", exception);
        }
        final AccessibilityWindowInfo window = findWindowByTitle(sUiAutomation, updatedTitle);
        assertWithMessage("Updated window title not reported to accessibility")
                .that(window).isNotNull();
        window.recycle();
    }

    @Test
    @Presubmit
    public void testWindowAddedMovedAndRemoved_generatesEventsForAllThree() throws Exception {
        final WindowManager.LayoutParams paramsForTop =
                WindowCreationUtils.layoutParamsForWindowOnTop(
                        sInstrumentation, mActivity, TOP_WINDOW_TITLE);
        final WindowManager.LayoutParams paramsForBottom = layoutParamsForWindowOnBottom();
        final Button button = new Button(mActivity);
        button.setText(R.string.button1);

        WindowCreationUtils.addWindowAndWaitForEvent(sUiAutomation, sInstrumentation, mActivity,
                button, paramsForTop, filterWindowsChangedWithChangeTypes(WINDOWS_CHANGE_ADDED));

        // Move window from top to bottom
        sUiAutomation.executeAndWaitForEvent(() -> sInstrumentation.runOnMainSync(
                () -> mActivity.getWindowManager().updateViewLayout(button, paramsForBottom)),
                filterWindowsChangedWithChangeTypes(WINDOWS_CHANGE_BOUNDS),
                TIMEOUT_ASYNC_PROCESSING);
        // Remove the view
        WindowCreationUtils.removeWindow(sUiAutomation, sInstrumentation, mActivity, button);
    }

    @Test
    @ApiTest(apis = {"android.view.accessibility.AccessibilityWindowInfo#refresh"})
    @RequiresFlagsEnabled(android.view.accessibility.Flags.FLAG_ENABLE_REFRESH_WINDOW_INFO)
    public void testRefreshWindowInfo() throws Throwable {
        View topWindowView = null;
        try {
            AccessibilityWindowInfo activityWindow =
                    findWindowByTitle(sUiAutomation, mActivityTitle);
            assertThat(activityWindow).isNotNull();
            assertWithMessage("Refresh should have succeeded for a valid window")
                    .that(activityWindow.refresh())
                    .isTrue();

            // Add a window on top, and test refresh().
            topWindowView = showTopWindowAndWaitForItToShowUp();
            final AccessibilityWindowInfo topWindow =
                    findWindowByTitle(sUiAutomation, TOP_WINDOW_TITLE);
            assertThat(topWindow).isNotNull();
            final int topWindowId = topWindow.getId();
            assertThat(topWindow.refresh()).isTrue();

            // Remove the added window, and test refresh() fails.
            WindowCreationUtils.removeWindow(
                    sUiAutomation, sInstrumentation, mActivity, topWindowView);
            topWindowView = null;
            sUiAutomation.waitForIdle(DEFAULT_IDLE_TIMEOUT_MS, DEFAULT_GLOBAL_TIMEOUT_MS);
            assertWithMessage("Refresh should fail if the window has become stale")
                    .that(topWindow.refresh())
                    .isFalse();
            assertThat(topWindow.getId()).isEqualTo(topWindowId);

            // Update the window property (title), and test refresh() gets the updated title.
            final String updatedActivityTitle = "Updated Title";
            sUiAutomation.executeAndWaitForEvent(
                    () ->
                            sInstrumentation.runOnMainSync(
                                    () -> mActivity.setTitle(updatedActivityTitle)),
                    filterWindowsChangedWithChangeTypes(WINDOWS_CHANGE_TITLE),
                    TIMEOUT_ASYNC_PROCESSING);
            assertThat(activityWindow.getTitle().toString()).isEqualTo(mActivityTitle.toString());
            assertThat(activityWindow.refresh()).isTrue();
            assertWithMessage("Refresh should update the window info")
                    .that(activityWindow.getTitle().toString())
                    .isEqualTo(updatedActivityTitle.toString());

            // Refresh should also fail after the activity window is recycled.
            activityWindow.recycle();
            assertThat(activityWindow.refresh()).isFalse();
        } finally {
            if (topWindowView != null) {
                WindowCreationUtils.removeWindow(
                        sUiAutomation, sInstrumentation, mActivity, topWindowView);
            }
        }
    }

    @Test
    public void putWindowInPictureInPicture_generatesEventAndReportsProperty() throws Exception {
        if (!sInstrumentation.getContext().getPackageManager()
                .hasSystemFeature(FEATURE_PICTURE_IN_PICTURE)) {
            return;
        }
        // TODO(b/434237438) Remove once TV sends AccessibilityEvent.WINDOWS_CHANGE_PIP
        assumeFalse(sInstrumentation.getContext().getPackageManager()
                .hasSystemFeature(FEATURE_LEANBACK));

        sUiAutomation.executeAndWaitForEvent(
                () ->
                        mActivityRule
                                .getScenario()
                                .onActivity(
                                        activity ->
                                                activity.enterPictureInPictureMode(
                                                        new PictureInPictureParams.Builder()
                                                                .build())),
                (event) -> event.getEventType() == TYPE_WINDOWS_CHANGED,
                TIMEOUT_ASYNC_PROCESSING);
        TestUtils.waitUntil(
                "Waiting for picture-in-picture window",
                TIMEOUT_ASYNC_PROCESSING / 1000,
                () ->
                        sUiAutomation.getWindows().stream()
                                .anyMatch(AccessibilityWindowInfo::isInPictureInPictureMode));
        // wait for activity fully enter picture in picture mode, so that the ActivityScenario
        // recognize it and able to close it properly after the test finishes.
        sUiAutomation.waitForIdle(DEFAULT_IDLE_TIMEOUT_MS, DEFAULT_GLOBAL_TIMEOUT_MS);
    }

    @Test
    @Presubmit
    public void moveFocusToAnotherWindow_generatesEventsAndMovesActiveAndFocus() throws Exception {
        final View topWindowView = showTopWindowAndWaitForItToShowUp();
        final AccessibilityWindowInfo topWindow =
                findWindowByTitle(sUiAutomation, TOP_WINDOW_TITLE);

        AccessibilityWindowInfo activityWindow = findWindowByTitle(sUiAutomation, mActivityTitle);
        final AccessibilityNodeInfo buttonNode =
                topWindow.getRoot().findAccessibilityNodeInfosByText(
                        sInstrumentation.getContext().getString(R.string.button1)).get(0);

        // Make sure activityWindow is not focused
        if (activityWindow.isFocused()) {
            sUiAutomation.executeAndWaitForEvent(
                    () -> buttonNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS),
                    filterWindowsChangedWithChangeTypes(WINDOWS_CHANGE_FOCUSED),
                    TIMEOUT_ASYNC_PROCESSING);
        }

        // Windows may have changed - refresh
        activityWindow = findWindowByTitle(sUiAutomation, mActivityTitle);
        assertThat(activityWindow.isActive()).isFalse();
        assertThat(activityWindow.isFocused()).isFalse();

        // Find a focusable view in the main activity menu
        final AccessibilityNodeInfo autoCompleteTextInfo = activityWindow.getRoot()
                .findAccessibilityNodeInfosByViewId(
                        "android.accessibilityservice.cts:id/autoCompleteLayout")
                .get(0);
        assertThat(autoCompleteTextInfo).isNotNull();

        // Remove the top window and focus on the main activity
        sUiAutomation.executeAndWaitForEvent(
                () -> {
                    sInstrumentation.runOnMainSync(
                            () -> mActivity.getWindowManager().removeView(topWindowView));
                    buttonNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                },
                filterWindowsChangedWithChangeTypes(WINDOWS_CHANGE_FOCUSED | WINDOWS_CHANGE_ACTIVE),
                TIMEOUT_ASYNC_PROCESSING);
    }

    @Test
    @Presubmit
    public void moveFocusToAnotherDisplay_movesActiveAndFocusWindow() throws Exception {
        assumeTrue(supportsMultiDisplay(sInstrumentation.getContext()));

        // Makes sure activityWindow on default display is focused
        AccessibilityWindowInfo activityWindow = findWindowByTitle(sUiAutomation, mActivityTitle);
        assertThat(activityWindow.isActive()).isTrue();
        assertThat(activityWindow.isFocused()).isTrue();

        // Creates a virtual display.
        VirtualDisplaySession displaySession = new VirtualDisplaySession();
        AtomicReference<ActivityScenario<NonDefaultDisplayActivity>> activityOnVirtualDisplay =
                new AtomicReference<>();
        try {
            final int virtualDisplayId =
                    displaySession.createDisplayWithDefaultDisplayMetricsAndWait(
                            sInstrumentation.getContext(), false).getDisplayId();
            // Launches an activity on virtual display.
            SystemUtil.runWithShellPermissionIdentity(
                    sUiAutomation,
                    () -> {
                        final ActivityOptions options = ActivityOptions.makeBasic();
                        options.setLaunchDisplayId(virtualDisplayId);
                        activityOnVirtualDisplay.set(
                                ActivityScenario.launch(
                                                NonDefaultDisplayActivity.class, options.toBundle())
                                        .moveToState(Lifecycle.State.RESUMED));
                    });

            AtomicReference<CharSequence> activityTitleOnVirtualDisplay = new AtomicReference<>();
            activityOnVirtualDisplay
                    .get()
                    .onActivity(
                            activity -> {
                                activityTitleOnVirtualDisplay.set(activity.getTitle());
                            });

            // Window manager changed the behavior of focused window at a virtual display. A window
            // at virtual display needs to be touched then it becomes to be focused one. Adding this
            // touch event on the activity window of the virtual display to pass this test case.
            AtomicReference<AccessibilityWindowInfo> activityWindowOnVirtualDisplay =
                    new AtomicReference<>();
            TestUtils.waitUntil(
                    "Waiting for activityWindow on virtual display",
                    TIMEOUT_ASYNC_PROCESSING / 1000,
                    () -> {
                        AccessibilityWindowInfo window =
                                findWindowByTitleAndDisplay(
                                        sUiAutomation,
                                        activityTitleOnVirtualDisplay.get(),
                                        virtualDisplayId);
                        if (window != null) {
                            activityWindowOnVirtualDisplay.set(window);
                            return true;
                        }
                        return false;
                    });
            sUiAutomation.executeAndWaitForEvent(
                    () ->
                            DisplayUtils.touchDisplay(
                                    sUiAutomation,
                                    virtualDisplayId,
                                    activityTitleOnVirtualDisplay.get()),
                    filterWindowsChangedWithChangeTypes(
                            WINDOWS_CHANGE_FOCUSED | WINDOWS_CHANGE_ACTIVE),
                    TIMEOUT_ASYNC_PROCESSING);

            // Windows should have changed - refresh the window objects
            assertThat(activityWindow.refresh()).isTrue();
            assertThat(activityWindowOnVirtualDisplay.get().refresh()).isTrue();

            if (!perDisplayFocusEnabled()) {
                assertThat(activityWindow.isActive()).isFalse();
                assertThat(activityWindow.isFocused()).isFalse();
            } else {
                assertThat(activityWindow.isActive()).isTrue();
                assertThat(activityWindow.isFocused()).isTrue();
            }
            // Make sure activityWindow on virtual display is active and focused.
            assertThat(activityWindowOnVirtualDisplay.get().isActive()).isTrue();
            assertThat(activityWindowOnVirtualDisplay.get().isFocused()).isTrue();
        } finally {
            if (activityOnVirtualDisplay.get() != null) {
                activityOnVirtualDisplay.get().close();
            }
            displaySession.close();
        }
    }

    @Test
    @Presubmit
    public void testChangeAccessibilityFocusWindow_getEvent() throws Exception {
        final AccessibilityServiceInfo info = sUiAutomation.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
        sUiAutomation.setServiceInfo(info);
        View topWindowView = null;
        try {
            topWindowView = showTopWindowAndWaitForItToShowUp();

            final AccessibilityWindowInfo activityWindow =
                    findWindowByTitle(sUiAutomation, mActivityTitle);
            final AccessibilityWindowInfo topWindow =
                    findWindowByTitle(sUiAutomation, TOP_WINDOW_TITLE);
            final AccessibilityNodeInfo win2Node =
                    topWindow.getRoot().findAccessibilityNodeInfosByText(
                            sInstrumentation.getContext().getString(R.string.button1)).get(0);
            final AccessibilityNodeInfo win1Node = activityWindow.getRoot()
                    .findAccessibilityNodeInfosByViewId(
                            "android.accessibilityservice.cts:id/autoCompleteLayout")
                    .get(0);

            sUiAutomation.executeAndWaitForEvent(
                    () -> {
                        win2Node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
                        win1Node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
                    },
                    filterWindowsChangedWithChangeTypes(WINDOWS_CHANGE_ACCESSIBILITY_FOCUSED),
                    TIMEOUT_ASYNC_PROCESSING);
        } finally {
            info.flags &= ~AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
            sUiAutomation.setServiceInfo(info);
            // Remove the view
            if (topWindowView != null) {
                WindowCreationUtils.removeWindow(sUiAutomation, sInstrumentation, mActivity,
                        topWindowView);
            }
        }
    }

    @Test
    public void testGetAnchorForDropDownForAutoCompleteTextView_returnsTextViewNode() {
        final AutoCompleteTextView autoCompleteTextView =
                mActivity.findViewById(R.id.autoCompleteLayout);
        final AccessibilityNodeInfo autoCompleteTextInfo = sUiAutomation.getRootInActiveWindow()
                .findAccessibilityNodeInfosByViewId(
                        "android.accessibilityservice.cts:id/autoCompleteLayout")
                .get(0);

        // For the drop-down
        final String[] countries = new String[]{"Belgium", "France", "Italy", "Germany", "Spain"};

        try {
            sUiAutomation.executeAndWaitForEvent(() -> sInstrumentation.runOnMainSync(
                    () -> {
                        final ArrayAdapter<String> adapter = new ArrayAdapter<>(
                                mActivity, android.R.layout.simple_dropdown_item_1line, countries);
                        autoCompleteTextView.setAdapter(adapter);
                        autoCompleteTextView.showDropDown();
                    }),
                    filterWindowsChangeTypesAndWindowTitle(sUiAutomation, WINDOWS_CHANGE_CHILDREN,
                            mActivityTitle.toString()), TIMEOUT_ASYNC_PROCESSING);
        } catch (TimeoutException exception) {
            throw new RuntimeException(
                    "Failed to get window changed event when showing dropdown", exception);
        }

        // Find the pop-up window
        boolean foundPopup = false;
        final List<AccessibilityWindowInfo> windows = sUiAutomation.getWindows();
        for (int i = 0; i < windows.size(); i++) {
            final AccessibilityWindowInfo window = windows.get(i);
            if (window.getAnchor() == null) {
                continue;
            }
            assertThat(window.getAnchor()).isEqualTo(autoCompleteTextInfo);
            assertWithMessage("Found multiple pop-ups anchored to one text view")
                    .that(foundPopup).isFalse();
            foundPopup = true;
        }
        assertWithMessage("Failed to find accessibility window for auto-complete pop-up")
                .that(foundPopup).isTrue();
    }

    @AppModeFull
    @Test
    public void showNotTouchableWindow_activityWindowIsNotVisible() throws TimeoutException {
        // TODO: b/336552993 - Investigate and re-enable this test on Android Auto.
        assumeFalse(isAutomotive(sInstrumentation.getTargetContext()));
        try {
            launchNotTouchableWindowTestActivityFromShell();

            Intent intent = new Intent();
            intent.setAction(NotTouchableWindowTestActivity.ADD_WINDOW);
            intent.setPackage(sInstrumentation.getContext().getPackageName());

            // Waits for two events, whose order is nondeterministic:
            //  (1) the test activity is covered by the untrusted non-touchable window.
            //  (2) the untrusted non-touchable window is added.
            sendIntentAndWaitForEvent(intent,
                    filterWaitForAll(
                            event -> {
                                final AccessibilityWindowInfo coveredWindow =
                                        findWindowByTitle(sUiAutomation,
                                                NotTouchableWindowTestActivity.TITLE);
                                return coveredWindow == null;
                            },
                            filterWindowsChangeTypesAndWindowTitle(sUiAutomation,
                                    WINDOWS_CHANGE_ADDED,
                                    NotTouchableWindowTestActivity.NON_TOUCHABLE_WINDOW_TITLE)
                    ));
        } finally {
            closeNotTouchableWindowTestActivity();
        }
    }

    @AppModeFull
    @Test
    public void showNotTouchableTrustedWindow_activityWindowIsVisible() {
        // TODO: b/336552993 - Investigate and re-enable this test on Android Auto.
        assumeFalse(isAutomotive(sInstrumentation.getTargetContext()));
        try {
            launchNotTouchableWindowTestActivityFromShell();

            Intent intent = new Intent();
            intent.setAction(NotTouchableWindowTestActivity.ADD_TRUSTED_WINDOW);
            intent.setPackage(sInstrumentation.getContext().getPackageName());

            SystemUtil.runWithShellPermissionIdentity(sUiAutomation,
                    () -> sendIntentAndWaitForEvent(intent,
                            filterWindowsChangeTypesAndWindowTitle(sUiAutomation,
                                    WINDOWS_CHANGE_ADDED,
                                    NotTouchableWindowTestActivity.NON_TOUCHABLE_WINDOW_TITLE)),
                    Manifest.permission.INTERNAL_SYSTEM_WINDOW);

            assertThat(findWindowByTitle(sUiAutomation, NotTouchableWindowTestActivity.TITLE))
                    .isNotNull();
        } finally {
            closeNotTouchableWindowTestActivity();
        }
    }

    // We want to test WindowState#isTrustedOverlay which refers to flag stored in the
    // Session class and is not updated since the Session is created.
    // Use shell command instead of ActivityLaunchUtils to get INTERNAL_SYSTEM_WINDOW
    // permission when the Session is created.
    private void launchNotTouchableWindowTestActivityFromShell() {
        SystemUtil.runWithShellPermissionIdentity(
                sUiAutomation,
                () -> {
                    final ComponentName componentName =
                            new ComponentName(
                                    sInstrumentation.getContext(),
                                    NotTouchableWindowTestActivity.class);

                    String command = "am start -n " + componentName.flattenToString();
                    SystemUtil.runShellCommand(sUiAutomation, command);
                    TestUtils.waitUntil(
                            "Waiting for NotTouchableWindowTestActivity window",
                            TIMEOUT_ASYNC_PROCESSING / 1000,
                            () -> {
                                final AccessibilityWindowInfo window =
                                        findWindowByTitleAndDisplay(
                                                sUiAutomation,
                                                NotTouchableWindowTestActivity.TITLE,
                                                0);
                                return window != null;
                            });
                },
                Manifest.permission.INTERNAL_SYSTEM_WINDOW);
    }

    private void closeNotTouchableWindowTestActivity() {
        final Intent intent = new Intent();
        intent.setAction(NotTouchableWindowTestActivity.FINISH_ACTIVITY);
        intent.setPackage(sInstrumentation.getContext().getPackageName());
        // Call finish() on the window. This is required to launch more activities in any subsequent
        // tests from this same app process.
        sInstrumentation.runOnMainSync(() -> sInstrumentation.getContext().sendBroadcast(intent));
        // Ensure we're at the home screen before continuing to other tests.
        // finish() should do this, but sometimes takes longer than expected.
        ActivityLaunchUtils.homeScreenOrBust(sInstrumentation.getContext(), sUiAutomation);
    }

    /**
     * Test whether we can successfully enable and disable window animations.
     */
    @Test
    public void testDisableWindowAnimations() {
        setAndAssertAnimationScale(0.0f);
        setAndAssertAnimationScale(0.5f);
        setAndAssertAnimationScale(1.0f);
    }

    /** Sets the animation scale to a specified value and asserts that the value has been set. */
    private void setAndAssertAnimationScale(float value) {
        Context context = sInstrumentation.getContext();
        sUiAutomation.setAnimationScale(value);
        assertThat(getGlobalFloat(context, Settings.Global.WINDOW_ANIMATION_SCALE))
                .isEqualTo(value);
        assertThat(getGlobalFloat(context, Settings.Global.TRANSITION_ANIMATION_SCALE))
                .isEqualTo(value);
        assertThat(getGlobalFloat(context, Settings.Global.ANIMATOR_DURATION_SCALE))
                .isEqualTo(value);
    }

    /** Returns value of constants in Settings.Global. */
    private static float getGlobalFloat(Context context, String constantName) {
        return Settings.Global.getFloat(context.getContentResolver(), constantName, -1);
    }

    private View showTopWindowAndWaitForItToShowUp() throws Exception {
        final WindowManager.LayoutParams paramsForTop =
                WindowCreationUtils.layoutParamsForWindowOnTop(
                        sInstrumentation, mActivity, TOP_WINDOW_TITLE);
        final Button button = new Button(mActivity);
        button.setText(R.string.button1);

        sInstrumentation.runOnMainSync(
                () -> mActivity.getWindowManager().addView(button, paramsForTop));

        TestUtils.waitUntil(
                "Waiting for top window to show up",
                TIMEOUT_ASYNC_PROCESSING / 1000,
                () ->
                        (findWindowByTitle(sUiAutomation, mActivityTitle) != null)
                                && (findWindowByTitle(sUiAutomation, TOP_WINDOW_TITLE) != null));
        return button;
    }

    private WindowManager.LayoutParams layoutParamsForWindowOnBottom() {
        final WindowManager.LayoutParams params = WindowCreationUtils.layoutParamsForTestWindow(
                sInstrumentation, mActivity);
        params.gravity = Gravity.BOTTOM;
        return params;
    }

    private void sendIntentAndWaitForEvent(Intent intent,
            UiAutomation.AccessibilityEventFilter filter) throws TimeoutException {
        sUiAutomation.executeAndWaitForEvent(() -> sInstrumentation.runOnMainSync(
                () -> sInstrumentation.getContext().sendBroadcast(intent)),
                filter,
                TIMEOUT_ASYNC_PROCESSING);
    }
}
