/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.server.wm.input;

import static android.Manifest.permission.ACCESS_SURFACE_FLINGER;
import static android.app.AppOpsManager.MODE_ALLOWED;
import static android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW;
import static android.server.wm.BuildUtils.HW_TIMEOUT_MULTIPLIER;
import static android.server.wm.WindowManagerState.STATE_RESUMED;
import static android.server.wm.overlay.Components.UntrustedTouchTestService.EXTRA_DISPLAY_ID;
import static android.view.WindowInsets.Type.navigationBars;
import static android.view.WindowInsets.Type.statusBars;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.cts.input.inputeventmatchers.InputEventMatchersKt.withDisplayId;
import static com.android.cts.input.inputeventmatchers.InputEventMatchersKt.withMotionAction;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static junit.framework.Assert.assertTrue;
import static junit.framework.Assert.fail;

import static org.hamcrest.Matchers.allOf;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Instrumentation;
import android.app.NotificationManager;
import android.app.WindowConfiguration;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Rect;
import android.hardware.input.InputManager;
import android.hardware.input.InputSettings;
import android.os.Bundle;
import android.os.ConditionVariable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Settings;
import android.server.wm.ActivityManagerTestBase;
import android.server.wm.ComponentNameUtils;
import android.server.wm.Condition;
import android.server.wm.CtsWindowInfoUtils;
import android.server.wm.FutureConnection;
import android.server.wm.TouchHelper;
import android.server.wm.WindowInsetsAnimationWaiter;
import android.server.wm.WindowManagerState;
import android.server.wm.WindowManagerStateHelper;
import android.server.wm.overlay.Components;
import android.server.wm.settings.SettingsSession;
import android.server.wm.shared.BlockingResultReceiver;
import android.server.wm.shared.IUntrustedTouchTestService;
import android.util.ArrayMap;
import android.util.ArraySet;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager.LayoutParams;
import android.widget.Toast;

import androidx.annotation.AnimRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.ext.junit.rules.ActivityScenarioRule;

import com.android.compatibility.common.util.AppOpsUtils;
import com.android.compatibility.common.util.SystemUtil;
import com.android.cts.input.BlockingQueueEventVerifier;

import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.rules.TestName;
import org.junit.rules.TestRule;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;

public abstract class WindowUntrustedTouchTestBase {
    // Tags must not exceed 23 chars.
    private static final String TAG = "UntrustedTouchTest";

    /**
     * Opacity (or alpha) is represented as a half-precision floating point number (16b) in surface
     * flinger and the conversion from the single-precision float provided to window manager happens
     * in Layer::setAlpha() by android::half::ftoh(). So, many small non-zero values provided to
     * window manager end up becoming zero due to loss of precision (this is fine as long as the
     * zeros are also used to render the pixels on the screen). So, the minimum opacity possible is
     * actually the minimum positive value representable in half-precision float, which is
     * 0_00001_0000000000, whose equivalent in float is 0_01110001_00000000000000000000000.
     *
     * Note that from float -> half conversion code we don't produce any subnormal half-precision
     * floats during conversion.
     */
    public static final float MIN_POSITIVE_OPACITY =
            Float.intBitsToFloat(0b00111000100000000000000000000000);

    static final float MAXIMUM_OBSCURING_OPACITY = .8f;
    static final long TIMEOUT_MS = 5000L * HW_TIMEOUT_MULTIPLIER;
    static final long MAX_ANIMATION_DURATION_MS = 1500L;
    static final long ANIMATION_DURATION_TOLERANCE_MS = 2000L;

    private static final int OVERLAY_COLOR = 0xFFFF0000;
    private static final int ACTIVITY_COLOR = 0xFFFFFFFF;
    static final String WINDOW_1 = "W1";
    static final String WINDOW_2 = "W2";
    final WindowManagerStateHelper mWmState = new WindowManagerStateHelper();
    private final Map<ComponentName, FutureConnection<IUntrustedTouchTestService>> mConnections =
            new ArrayMap<>();
    private Instrumentation mInstrumentation;
    private Context mContext;
    private String mAppSelf;
    Resources mResources;
    TouchHelper mTouchHelper;
    private Handler mMainHandler;
    InputManager mInputManager;
    private NotificationManager mNotificationManager;
    TestActivity mActivity;
    int mActivityDisplayId;

    View mContainer;
    private Toast mToast;
    float mPreviousTouchOpacity;
    private int mPreviousSawAppOp;
    private final Set<String> mSawWindowsAdded = new ArraySet<>();
    private BlockingQueueEventVerifier mEventVerifier;
    private final WindowInsetsAnimationWaiter mInsetsAnimationWaiter =
            new WindowInsetsAnimationWaiter();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    @ClassRule
    public static ActivityManagerTestBase.DisableImmersiveModeConfirmationRule
            mDisableImmersiveModeConfirmationRule =
            new ActivityManagerTestBase.DisableImmersiveModeConfirmationRule();

    @ClassRule
    public static final TestRule enableTransitionAnimationRule = SettingsSession.overrideForTest(
            Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE),
            Settings.Global::getFloat,
            Settings.Global::putFloat,
            1.0f);

    @Rule
    public TestName testNameRule = new TestName();

    @Rule
    public ActivityScenarioRule<TestActivity> activityRule =
            new ActivityScenarioRule<>(TestActivity.class, createLaunchActivityOptionsBundle());

    private boolean shouldSkipToastBoundsCheck() {
        final PackageManager pm = mContext.getPackageManager();
        return pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)
                && pm.hasSystemFeature("android.software.car.splitscreen_multitasking");
    }

    @Before
    public void setUp() throws Exception {
        activityRule.getScenario().onActivity(activity -> {
            mActivity = activity;
            mContainer = mActivity.view;
            // On ARC++, text toast is fixed on the screen. Its position may overlays the navigation
            // bar. Hide it to ensure the text toast overlays the app. b/191075641
            mContainer.setWindowInsetsAnimationCallback(mInsetsAnimationWaiter);
            mContainer.getWindowInsetsController().hide(statusBars() | navigationBars());
            mContainer.setOnTouchListener(this::onTouchEvent);
        });
        assertTrue(
                "Failed to wait for activity to be on top",
                CtsWindowInfoUtils.waitForWindowOnTop(mActivity.getWindow()));
        mActivityDisplayId = mActivity.getDisplayId();
        mEventVerifier = new BlockingQueueEventVerifier(new LinkedBlockingQueue<>());
        mInstrumentation = getInstrumentation();
        mContext = mInstrumentation.getContext();
        mAppSelf = mContext.getPackageName();
        mResources = mContext.getResources();
        mTouchHelper = new TouchHelper(mInstrumentation, mWmState);
        mMainHandler = new Handler(Looper.getMainLooper());
        mInputManager = mContext.getSystemService(InputManager.class);
        mNotificationManager = mContext.getSystemService(NotificationManager.class);

        mPreviousSawAppOp = AppOpsUtils.getOpMode(mAppSelf, OPSTR_SYSTEM_ALERT_WINDOW);
        AppOpsUtils.setOpMode(mAppSelf, OPSTR_SYSTEM_ALERT_WINDOW, MODE_ALLOWED);
        mPreviousTouchOpacity = setMaximumObscuringOpacityForTouch(MAXIMUM_OBSCURING_OPACITY);
        SystemUtil.runWithShellPermissionIdentity(
                () -> mNotificationManager.setToastRateLimitingEnabled(false));
    }

    @After
    public void tearDown() throws Throwable {
        mWmState.waitForAppTransitionIdleOnDisplay(mActivityDisplayId);
        removeOverlays();
        for (FutureConnection<IUntrustedTouchTestService> connection : mConnections.values()) {
            mContext.unbindService(connection);
        }
        mConnections.clear();
        forceStopAllTestPackages();
        SystemUtil.runWithShellPermissionIdentity(
                () -> mNotificationManager.setToastRateLimitingEnabled(true));
        setMaximumObscuringOpacityForTouch(mPreviousTouchOpacity);
        AppOpsUtils.setOpMode(mAppSelf, OPSTR_SYSTEM_ALERT_WINDOW, mPreviousSawAppOp);
    }

    private boolean onTouchEvent(View unused, MotionEvent event) {
        return mEventVerifier.getQueue().add(MotionEvent.obtain(event));
    }

    void assertTouchReceived() {
        mInstrumentation.waitForIdleSync();
        mEventVerifier.assertReceivedMotion(
                allOf(
                        withMotionAction(MotionEvent.ACTION_DOWN),
                        withDisplayId(mActivityDisplayId)));
        mEventVerifier.assertReceivedMotion(
                allOf(withMotionAction(MotionEvent.ACTION_UP), withDisplayId(mActivityDisplayId)));
    }

    void assertTouchNotReceived() {
        mInstrumentation.waitForIdleSync();
        mEventVerifier.assertNoEvents();
    }

    void assertAnimationRunning() {
        assertThat(mWmState.getDisplay(mActivityDisplayId).getAppTransitionState())
                .isEqualTo(WindowManagerStateHelper.APP_STATE_RUNNING);
    }

    /**
     * Waits for the animations that hide system bars (such as the taskbar) to finish after the
     * initial creation of the test activity.
     *
     * <p>This is necessary for tests that inject touches near the edges of the screen, as {@code
     * WindowManagerService} doesn't know about inset animations, so they're not covered by {@link
     * #mTouchHelper}'s waitForAnimations logic. (b/440842960)
     */
    protected void waitForInsetsAnimation() throws InterruptedException {
        mInsetsAnimationWaiter.waitForFinishing();
    }

    void addToastOverlay(@NonNull ComponentName component, boolean custom) throws Exception {
        // Making sure there are no toasts currently since we can only check for the presence of
        // *any* toast afterwards and we don't want to be in a situation where this method returned
        // because another toast was being displayed.
        waitForNoToastOverlays();
        if (custom) {
            if (component.getPackageName().equals(mAppSelf)) {
                // We add the custom toast here because we already have foreground status due to
                // the activity rule, so no need to start another activity.
                addMyCustomToastOverlay();
            } else {
                // We have to use an activity that will display the toast then finish itself because
                // custom toasts cannot be posted from the background.
                Intent intent = new Intent();
                intent.setComponent(component);
                mActivity.startActivity(intent);
            }
        } else {
            getService(component).showToast();
        }

        Condition.waitFor(
                new Condition<WindowManagerState.WindowState>(null)
                        .setRetryIntervalMs(100)
                        .setRetryLimit(20)
                        .setResultSupplier(
                                () -> {
                                    mWmState.computeState();
                                    return mWmState.findFirstWindowWithType(
                                            LayoutParams.TYPE_TOAST);
                                })
                        .setResultValidator(
                                toastWindow -> {
                                    String invalidReason = validateToastWindow(toastWindow);
                                    if (invalidReason != null) {
                                        Log.d(
                                                TAG,
                                                "Failed to validate toast window: "
                                                        + invalidReason);
                                        return false;
                                    }
                                    return true;
                                })
                        .setOnFailure(
                                toastWindow ->
                                        fail(
                                                "Toast from app "
                                                        + component.getPackageName()
                                                        + " did not appear on time or is outside of"
                                                        + " container bounds. Last reason: "
                                                        + validateToastWindow(toastWindow))));
    }

    private String validateToastWindow(WindowManagerState.WindowState toastWindow) {
        if (toastWindow == null) {
            return "toast window not found";
        }
        if (toastWindow.getType() != LayoutParams.TYPE_TOAST) {
            return "window is not a toast window";
        }
        if (!toastWindow.isSurfaceShown()) {
            return "toast surface not shown";
        }
        // TODO(b/440669095): Improve the test.
        if (!shouldSkipToastBoundsCheck()) {
            // In some non-phone targets, e.g. Automotive's multi tasking environments based on
            // multiple root tasks where the activities are not launched in full screen,
            // there are scenarios that the toast does not appear within the test activity's
            // bounds. Skipping this check for these targets.
            Rect toastBounds = toastWindow.getFrame();
            int[] viewXY = new int[2];
            mContainer.getLocationOnScreen(viewXY);
            Rect containerRect =
                    new Rect(
                            viewXY[0],
                            viewXY[1],
                            viewXY[0] + mContainer.getWidth(),
                            viewXY[1] + mContainer.getHeight());
            if (!containerRect.contains(toastBounds.centerX(), toastBounds.centerY())) {
                return "toast window is outside container bounds";
            }
        }
        // Toast window is valid
        return null;
    }

    private void addMyCustomToastOverlay() {
        mActivity.runOnUiThread(() -> {
            mToast = new Toast(mContext);
            View view = new View(mContext);
            view.setBackgroundColor(OVERLAY_COLOR);
            mToast.setView(view);
            mToast.setGravity(Gravity.FILL, 0, 0);
            mToast.setDuration(Toast.LENGTH_LONG);
            mToast.show();
        });
        mInstrumentation.waitForIdleSync();
    }

    private void removeMyCustomToastOverlay() {
        mActivity.runOnUiThread(() -> {
            if (mToast != null) {
                mToast.cancel();
                mToast = null;
            }
        });
        mInstrumentation.waitForIdleSync();
    }

    private void waitForNoToastOverlays() {
        waitForNoToastOverlays("Toast windows did not hide on time");
    }

    private void waitForNoToastOverlays(String message) {
        if (!mWmState.waitFor("no toast windows",
                state -> state.getMatchingWindowType(LayoutParams.TYPE_TOAST).isEmpty())) {
            fail(message + " Still visible toasts: " + mWmState.getMatchingWindowType(
                    LayoutParams.TYPE_TOAST));
        }
    }

    void addExitAnimationActivity(@NonNull ComponentName component) {
        // This activity responds to broadcasts to exit with animations and it's opaque (translucent
        // activities don't honor custom exit animations).
        addActivity(component, /* extras */ null, /* options */ null);
    }

    void sendFinishToExitAnimationActivity(@NonNull ComponentName component, int exitAnimation) {
        Intent intent = new Intent(Components.ExitAnimationActivityReceiver.ACTION_FINISH);
        intent.setPackage(component.getPackageName());
        intent.putExtra(Components.ExitAnimationActivityReceiver.EXTRA_ANIMATION, exitAnimation);
        mContext.sendBroadcast(intent);
    }

    void addAnimatedActivityOverlay(
            @NonNull ComponentName component,
            boolean touchable,
            @AnimRes int enterAnim,
            @AnimRes int exitAnim) {
        ConditionVariable animationsStarted = new ConditionVariable(false);
        ActivityOptions options = ActivityOptions.makeCustomAnimation(mContext, enterAnim, exitAnim,
                0, mMainHandler, (t) -> animationsStarted.open(), /* finishedListener */ null);
        // We're testing the opacity coming from the animation here, not the one declared in the
        // activity, so we set its opacity to 1
        addActivityOverlay(component, /* opacity */ 1, touchable, options.toBundle());
        animationsStarted.block();
    }

    void addActivityChildWindow(
            @NonNull ComponentName component, String windowSuffix, IBinder token) throws Exception {
        String name = getWindowName(component, windowSuffix);
        getService(component).showActivityChildWindow(name, token);
        if (!mWmState.waitFor(
                "activity child window " + name,
                state -> state.isWindowVisible(name) && state.isWindowSurfaceShown(name))) {
            fail("Activity child window " + name + " did not appear on time");
        }
    }

    void addActivityOverlay(@NonNull ComponentName component, float opacity) {
        addActivityOverlay(component, opacity, /* touchable */ false, /* options */ null);
    }

    void addActivityOverlay(
            @NonNull ComponentName component, float opacity, boolean allowPassThrough) {
        ActivityOptions options = ActivityOptions.makeBasic();
        options.setAllowPassThroughOnTouchOutside(allowPassThrough);
        addActivityOverlay(component, opacity, /* touchable */ false, options.toBundle());
    }

    private void addActivityOverlay(
            @NonNull ComponentName component,
            float opacity,
            boolean touchable,
            @Nullable Bundle options) {
        Bundle extras = new Bundle();
        extras.putFloat(Components.OverlayActivity.EXTRA_OPACITY, opacity);
        extras.putBoolean(Components.OverlayActivity.EXTRA_TOUCHABLE, touchable);
        addActivity(component, extras, options);
    }

    void addActivityOverlay(
            @NonNull ComponentName component, float opacity, BlockingResultReceiver tokenReceiver) {
        addActivityOverlay(component, opacity, tokenReceiver, /* options */ null);
    }

    void addActivityOverlay(
            @NonNull ComponentName component,
            float opacity,
            BlockingResultReceiver tokenReceiver,
            @Nullable Bundle options) {
        Bundle extras = new Bundle();
        extras.putFloat(Components.OverlayActivity.EXTRA_OPACITY, opacity);
        extras.putParcelable(Components.OverlayActivity.EXTRA_TOKEN_RECEIVER, tokenReceiver);
        addActivity(component, extras, options);
    }

    private void addActivity(ComponentName component, @Nullable Bundle extras,
            @Nullable Bundle options) {
        Intent intent = new Intent();
        intent.setComponent(component);
        if (extras != null) {
            intent.putExtras(extras);
        }
        mActivity.startActivity(intent, options);
        String packageName = component.getPackageName();
        String activity = ComponentNameUtils.getActivityName(component);
        if (!mWmState.waitFor("activity window " + activity,
                state ->
                        activity.equals(state.getFocusedActivityOnDisplay(mActivityDisplayId))
                                && state.hasActivityState(component, STATE_RESUMED)
                                && state.isWindowSurfaceShown(activity))) {
            fail("Activity from app " + packageName + " did not appear on time");
        }

        // We need to make sure that InputFlinger has populated window info with correct bounds
        // before proceeding.
        // Note that com.android.server.wm.WindowState computes InputWindowHandle's name by
        // concatenating its hash and title.
        WindowManagerState.WindowState focusedWindowState = mWmState.getWindowState(component);
        Rect expectedBounds = mWmState.getActivity(component).getBounds();
        SystemUtil.runWithShellPermissionIdentity(() -> {
            if (!CtsWindowInfoUtils.waitForWindowOnTop(
                    Duration.ofSeconds(5L * HW_TIMEOUT_MULTIPLIER),
                    window -> window.name.contains(focusedWindowState.getToken())
                            && window.name.contains(focusedWindowState.getName()))) {
                fail("Window " + focusedWindowState.getName() + " did not appear in InputFlinger "
                        + "with an expected bounds " + expectedBounds);
            }
        }, ACCESS_SURFACE_FLINGER);
    }

    private void removeActivityOverlays() {
        Intent intent = new Intent(mContext, mActivity.getClass());
        // Will clear any activity on top of it and it will become the new top
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        mActivity.startActivity(intent);
    }

    private void waitForNoActivityOverlays(String message) {
        // Base activity focused means no activities on top
        ComponentName component = mActivity.getComponentName();
        String name = ComponentNameUtils.getActivityName(component);
        if (!mWmState.waitFor(
                "test rule activity focused",
                state ->
                        name.equals(state.getFocusedActivityOnDisplay(mActivityDisplayId))
                                && state.hasActivityState(component, STATE_RESUMED))) {
            fail(message);
        }
    }

    void addSawOverlay(@NonNull ComponentName component, String windowSuffix, float opacity)
            throws Throwable {
        String name = getWindowName(component, windowSuffix);
        int[] viewXY = new int[2];
        mContainer.getLocationOnScreen(viewXY);
        getService(component).showSystemAlertWindow(name, opacity, viewXY[0], viewXY[1]);
        mSawWindowsAdded.add(name);
        if (!mWmState.waitFor("saw window " + name,
                state -> state.isWindowVisible(name) && state.isWindowSurfaceShown(name))) {
            fail("Saw window " + name + " did not appear on time");
        }

        // Make sure the System Alert Window is displayed on top of the container activity.
        Rect sawBounds = mWmState.waitForResult("saw bounds",
                state -> state.findFirstWindowWithType(
                        LayoutParams.TYPE_APPLICATION_OVERLAY).getFrame());
        Rect containerRect = new Rect(viewXY[0], viewXY[1], viewXY[0] + mContainer.getWidth(),
                viewXY[1] + mContainer.getHeight());
        assumeTrue("Saw displayed outside of container bounds.",
                containerRect.contains(sawBounds.centerX(), sawBounds.centerY()));
    }

    private void waitForNoSawOverlays(String message) {
        if (!mWmState.waitFor("no SAW windows",
                state -> mSawWindowsAdded.stream().allMatch(w -> !state.isWindowVisible(w)))) {
            // Log errors if any of the SAW windows remains visible.
            mSawWindowsAdded.stream()
                    .filter(mWmState::isWindowVisible)
                    .forEach(w -> Log.e(TAG, "Unexpected visible SAW " + w));
            fail(message);
        }
        mSawWindowsAdded.clear();
    }

    private void removeOverlays() throws Throwable {
        for (FutureConnection<IUntrustedTouchTestService> connection : mConnections.values()) {
            IUntrustedTouchTestService service = connection.getCurrent();
            if (service != null) {
                service.removeOverlays();
            }
        }
        // We need to stop the app because not every overlay is created via the service (eg.
        // activity overlays and custom toasts)
        forceStopAllTestPackages();
        waitForNoSawOverlays("SAWs not removed on time");
        removeActivityOverlays();
        waitForNoActivityOverlays("Activities not removed on time");
        removeMyCustomToastOverlay();
        waitForNoToastOverlays("Toasts not removed on time");
    }

    private void forceStopAllTestPackages() {
        android.server.wm.third.Components.forceStopPackage();
        android.server.wm.second.Components.forceStopPackage();
        android.server.wm.overlay.Components.forceStopPackage();
    }

    float setMaximumObscuringOpacityForTouch(float opacity) throws Exception {
        return SystemUtil.callWithShellPermissionIdentity(
                () -> {
                    float previous = mInputManager.getMaximumObscuringOpacityForTouch();
                    InputSettings.setMaximumObscuringOpacityForTouch(mContext, opacity);
                    return previous;
                });
    }

    private IUntrustedTouchTestService getService(@NonNull ComponentName component)
            throws Exception {
        return mConnections.computeIfAbsent(component, this::connect).get(TIMEOUT_MS);
    }

    private FutureConnection<IUntrustedTouchTestService> connect(@NonNull ComponentName component) {
        FutureConnection<IUntrustedTouchTestService> connection =
                new FutureConnection<>(IUntrustedTouchTestService.Stub::asInterface);
        Intent intent = new Intent();
        intent.putExtra(EXTRA_DISPLAY_ID, mActivityDisplayId);
        intent.setComponent(component);
        assertTrue(mContext.bindService(intent, connection, Context.BIND_AUTO_CREATE));
        return connection;
    }

    private static String getWindowName(@NonNull ComponentName component, String windowSuffix) {
        return component.getPackageName() + "." + windowSuffix;
    }

    private static Bundle createLaunchActivityOptionsBundle() {
        final ActivityOptions options = ActivityOptions.makeBasic();
        // Launch test in the fullscreen mode with navigation bar hidden,
        // in order to ensure text toast is tappable and overlays above the test app
        // on freeform first devices. b/191075641.
        options.setLaunchWindowingMode(WindowConfiguration.WINDOWING_MODE_FULLSCREEN);
        return options.toBundle();
    }

    public static class TestActivity extends Activity {
        public View view;

        @Override
        protected void onCreate(@Nullable Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            view = new View(this);
            view.setBackgroundColor(ACTIVITY_COLOR);
            setContentView(view);
        }
    }

    void assertTouchCanPassThrough() {
        mTouchHelper.tapOnViewCenter(mContainer);
        mInstrumentation.waitForIdleSync();
        shortDelay();
        mTouchHelper.tapOnViewCenter(mContainer);
        mInstrumentation.waitForIdleSync();
        shortDelay();
        mTouchHelper.tapOnViewCenter(mContainer);
        mInstrumentation.waitForIdleSync();
        assertTouchReceived();
        assertTouchReceived();
        assertTouchReceived();
    }

    void assertTouchCanNotPassThrough() {
        mTouchHelper.tapOnViewCenter(mContainer);
        mInstrumentation.waitForIdleSync();
        shortDelay();
        mTouchHelper.tapOnViewCenter(mContainer);
        mInstrumentation.waitForIdleSync();
        shortDelay();
        mTouchHelper.tapOnViewCenter(mContainer);
        mInstrumentation.waitForIdleSync();
        assertTouchNotReceived();
    }

    private static void shortDelay() {
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }
}
