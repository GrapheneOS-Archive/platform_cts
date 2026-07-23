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

package android.server.wm;

import static android.content.pm.PackageManager.FEATURE_AUTOMOTIVE;
import static android.content.pm.PackageManager.FEATURE_EMBEDDED;
import static android.content.pm.PackageManager.FEATURE_LEANBACK;
import static android.content.pm.PackageManager.FEATURE_SECURE_LOCK_SCREEN;
import static android.content.pm.PackageManager.FEATURE_WATCH;
import static android.server.wm.ShellCommandHelper.executeShellCommandAndGetStdout;
import static android.server.wm.StateLogger.log;
import static android.server.wm.StateLogger.logE;
import static android.server.wm.UiDeviceUtils.pressBackButton;
import static android.server.wm.UiDeviceUtils.pressEnterButton;
import static android.server.wm.UiDeviceUtils.pressHomeButton;
import static android.server.wm.UiDeviceUtils.pressMenuButton;
import static android.server.wm.UiDeviceUtils.pressSleepButton;
import static android.server.wm.UiDeviceUtils.pressUnlockButton;
import static android.server.wm.UiDeviceUtils.pressWakeupButton;
import static android.server.wm.UiDeviceUtils.waitForDeviceIdle;
import static android.server.wm.WindowManagerState.STATE_RESUMED;
import static android.view.Display.DEFAULT_DISPLAY;

import static com.google.common.truth.Truth.assertWithMessage;

import android.accessibilityservice.AccessibilityService;
import android.app.Instrumentation;
import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Resources;
import android.hardware.display.AmbientDisplayConfiguration;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.view.Display;

import androidx.annotation.NonNull;

import com.android.compatibility.common.util.FeatureUtil;
import com.android.compatibility.common.util.SystemUtil;

import java.util.Locale;

public class LockScreenSession implements AutoCloseable {

    enum LockState {
        LOCK_DISABLED,
        LOCK_ENABLED
    }

    public enum LockType {
        PIN("set-pin", PIN_LOCK_CREDENTIAL),
        PASSWORD("set-password", PASSWORD_LOCK_CREDENTIAL);

        public final String mCommand;
        public final String mCredential;

        LockType(String command, String credential) {
            mCommand = command;
            mCredential = credential;
        }
    }

    private static final boolean DEBUG = true;

    private static final long SHOW_BOUNCER_TIMEOUT =
            3000L * BuildUtils.HW_TIMEOUT_MULTIPLIER;

    private LockType mActiveLockType;
    private final LockType mDefaultSecureLockType;
    private static final String PIN_LOCK_CREDENTIAL = "1234";
    private static final String PASSWORD_LOCK_CREDENTIAL = "password1234";

    private final Instrumentation mInstrumentation;
    private final Context mContext;

    private final LockState mInitialState;
    private final AmbientDisplayConfiguration mAmbientDisplayConfiguration;

    private final WindowManagerStateHelper mWmState;
    private final TouchHelper mTouchHelper;

    private final DisplayManager mDm;
    private final KeyguardManager mKm;

    public LockScreenSession(Instrumentation instrumentation, WindowManagerStateHelper wmState) {
        this(instrumentation, wmState, LockType.PIN);
    }

    public LockScreenSession(
            Instrumentation instrumentation,
            WindowManagerStateHelper wmState,
            LockType defaultSecureLockType) {
        mInstrumentation = instrumentation;
        mWmState = wmState;
        mContext = instrumentation.getContext();
        mTouchHelper = new TouchHelper(instrumentation, wmState);
        mDm = mContext.getSystemService(DisplayManager.class);
        mKm = mContext.getSystemService(KeyguardManager.class);

        // Store the initial state so that it can be restored when the session
        // goes out of scope.
        mInitialState = isLockDisabled() ? LockState.LOCK_DISABLED : LockState.LOCK_ENABLED;

        // Enable lock screen (swipe) by default.
        setLockDisabled(false);
        mAmbientDisplayConfiguration = new AmbientDisplayConfiguration(mContext);

        // On devices that don't support any insecure locks but supports a secure lock, let's
        // enable the requested secure lock.
        mDefaultSecureLockType = defaultSecureLockType;
        if (!supportsInsecureLock() && supportsSecureLock()) {
            setLockCredential(defaultSecureLockType);
        }
    }

    private boolean getSupportsInsecureLockScreen() {
        boolean insecure;
        try {
            insecure = mContext.getResources().getBoolean(
                    Resources.getSystem().getIdentifier(
                            "config_supportsInsecureLockScreen", "bool", "android"));
        } catch (Resources.NotFoundException e) {
            insecure = true;
        }
        return insecure;
    }

    /** Whether or not the device supports pin/pattern/password lock. */
    private boolean supportsSecureLock() {
        return FeatureUtil.hasSystemFeature(FEATURE_SECURE_LOCK_SCREEN);
    }

    /** Whether or not the device supports "swipe" lock. */
    private boolean supportsInsecureLock() {
        return !FeatureUtil.hasAnySystemFeature(
                FEATURE_LEANBACK, FEATURE_WATCH, FEATURE_EMBEDDED, FEATURE_AUTOMOTIVE)
                && getSupportsInsecureLockScreen();
    }

    protected static String runCommandAndPrintOutput(String command) {
        final String output = executeShellCommandAndGetStdout(command);
        log(output);
        return output;
    }

    /**
     * Sets the default secure lock credential for this session. Uses the default type passed during
     * construction.
     */
    public LockScreenSession setLockCredential() {
        return setLockCredential(mDefaultSecureLockType);
    }

    /** Sets a credential to use with a secure lock method. */
    private LockScreenSession setLockCredential(LockType lockType) {
        if (mActiveLockType != null) {
            logE(
                    "Trying to set secure lock "
                            + lockType
                            + ", but it was already set to "
                            + mActiveLockType);
            return this;
        }
        assertWithMessage("Device does not support secure lock. Cannot set " + lockType)
                .that(supportsSecureLock()).isTrue();
        mActiveLockType = lockType;
        // Depending on the lock type, the locksettings output for a successful command
        // might be "Pin set to '1234'" or "Password set to 'password1234'"
        final String output =
                runCommandAndPrintOutput(
                        "locksettings " + lockType.mCommand + " " + lockType.mCredential);
        assertWithMessage("Failed to set " + lockType + ". Output: " + output)
                .that(output.toLowerCase(Locale.getDefault()))
                .contains("set to");
        return this;
    }

    /**
     * Unlocks the device with the best effort using default credentials.
     *
     * <p>Wakes up the device and either enters the default credential into the bouncer, or requests
     * keyguard dismissal if no lock is set.
     *
     * @return this {@link LockScreenSession} session
     */
    public LockScreenSession unlock() {
        if (mActiveLockType != null) {
            showBouncer();
            enterLockCredentialAndConfirm();
        } else {
            wakeUpDevice();
            requestKeyguardDismissal();
        }
        return this;
    }

    /**
     * Returns whether a secure lock (PIN or PASSWORD) is active.
     *
     * <p>This can be used to determine if the session is in a secure state before calling
     * methods that strictly require a credential, such as {@link #showBouncer()}, to avoid
     * an {@link IllegalStateException}.
     *
     * @return {@code true} if a secure lock type is set.
     */
    public boolean hasActiveLock() {
        return mActiveLockType != null;
    }

    /**
     * Wakes up the device and ensures the bouncer is visible.
     *
     * <p>This method attempts to show the bouncer by pressing the menu button.
     *
     * @throws IllegalStateException if no secure lock is set.
     */
    public void showBouncer() {
        if (mActiveLockType == null) {
            throw new IllegalStateException(
                    "Requested to show bouncer without setting lock credential");
        }
        wakeUpDevice();
        pressMenuButton();
    }

    /** Enters the credential for the active lock type. */
    public LockScreenSession enterLockCredentialAndConfirm() {
        if (mActiveLockType == null) {
            throw new IllegalStateException("No lock credential set.");
        }
        return enterLockCredentialAndConfirm(mActiveLockType.mCredential);
    }

    /**
     * Enters and confirms a wrong lock credential.
     *
     * @param prefix a non-negative integer used as a prefix for the wrong credential. The same
     *     value used twice will result in a duplicate wrong credential confirmed.
     */
    public LockScreenSession enterWrongCredentialAndConfirm(int prefix) {
        if (mActiveLockType == null) {
            throw new IllegalStateException("No lock credential set.");
        }
        return enterLockCredentialAndConfirm(prefix + mActiveLockType.mCredential);
    }

    /** Enters the credential set in mActiveLockType. */
    private LockScreenSession enterLockCredentialAndConfirm(String credential) {
        if (mActiveLockType == null) {
            throw new IllegalStateException(
                    "Requested to enter credential without setting lock credential.");
        }

        // Ensure focus will switch to default display. Meanwhile, we cannot tap on center area,
        // which may tap on input credential area.
        mTouchHelper.touchAndCancelOnDisplayCenterSync(DEFAULT_DISPLAY);
        mWmState.waitForNonActivityWindowFocused();

        log("Entering credential: " + credential);

        waitForDeviceIdle(SHOW_BOUNCER_TIMEOUT);
        SystemUtil.runWithShellPermissionIdentity(
                () -> mInstrumentation.sendStringSync(credential));
        pressEnterButton();
        return this;
    }

    /** Waits for keyguard to report transition to the gone state. */
    public void waitForKeyguardGone() {
        mWmState.waitForKeyguardGone();
    }

    private void removeLockCredential() {
        if (mActiveLockType != null) {
            runCommandAndPrintOutput("locksettings clear --old " + mActiveLockType.mCredential);
        }
    }

    /**
     * Disables the lock screen. Clears the secure credential first if one is set.
     */
    public LockScreenSession disableLockScreen() {
        if (mActiveLockType != null) {
            removeLockCredential();
            mActiveLockType = null;
        }
        setLockDisabled(true);
        return this;
    }

    private boolean isDisplayOn() {
        final Display display = mDm.getDisplay(DEFAULT_DISPLAY);
        return display != null && display.getState() == Display.STATE_ON;
    }

    /**
     * Puts the device to sleep with intention of locking if a lock is enabled.
     */
    public LockScreenSession sleepDevice() {
        pressSleepButton();
        // Not all device variants lock when we go to sleep, so we need to explicitly lock the
        // device. Note that pressSleepButton() above is redundant because the action also
        // puts the device to sleep, but kept around for clarity.
        if (FeatureUtil.isWatch()) {
            mInstrumentation.getUiAutomation().performGlobalAction(
                    AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
        }
        if (mAmbientDisplayConfiguration.alwaysOnEnabled(
                android.os.Process.myUserHandle().getIdentifier())) {
            mWmState.waitForAodShowing();
        } else {
            Condition.waitFor("display to turn off", () -> !isDisplayOn());
        }
        if (!isLockDisabled()) {
            mWmState.waitFor(
                    state -> state.getKeyguardControllerState().keyguardShowing,
                    "Keyguard showing");
        }
        return this;
    }

    /**
     * Wakes the device up.
     */
    public LockScreenSession wakeUpDevice() {
        pressWakeupButton();
        return this;
    }

    /**
     * Presses the unlock button.
     *
     * <p>On devices with insecure keyguard, this unlocks the device. On devices only with secure
     * keyguard, this shows the bouncer.
     */
    public LockScreenSession requestKeyguardDismissal() {
        // Make sure the unlock button event is sent to the default display.
        mTouchHelper.touchAndCancelOnDisplayCenterSync(DEFAULT_DISPLAY);

        pressUnlockButton();
        return this;
    }

    /**
     * Locks the device and wakes it up so that the keyguard is shown.
     *
     * @param showWhenLockedActivities Activities to check for after showing the keyguard.
     */
    public LockScreenSession gotoKeyguard(ComponentName... showWhenLockedActivities) {
        if (DEBUG && isLockDisabled()) {
            logE("LockScreenSession.gotoKeyguard() is called without lock enabled.");
        }
        sleepDevice();
        wakeUpDevice();
        if (showWhenLockedActivities.length == 0) {
            mWmState.waitForKeyguardShowingAndNotOccluded();
        } else {
            mWmState.waitForValidState(showWhenLockedActivities);
        }
        return this;
    }

    private boolean isKeyguardLocked() {
        return mKm != null && mKm.isKeyguardLocked();
    }

    @Override
    public void close() {
        // If keyguard is occluded, credential cannot be removed as expected.
        // LockScreenSession#close is always called before stopping all test activities,
        // which could cause the keyguard to stay occluded after wakeup.
        // If Keyguard is occluded, pressing the back key can hide the ShowWhenLocked activity.
        wakeUpDevice();
        mWmState.computeState();
        if (WindowManagerStateHelper.isKeyguardOccluded(mWmState)) {
            pressBackButton();
        }

        final boolean wasCredentialSet = mActiveLockType != null;
        boolean wasDeviceLocked = false;
        if (wasCredentialSet) {
            wasDeviceLocked = mKm != null && mKm.isDeviceLocked();
            long firstRemovalAttempt = -1;
            // The first 2 lockouts in the recommended lockout schedule are at 60s and 5m.
            // KeyguardLockedTests#testKeyguardStaysLocked_afterWrongCredentials may cause the
            // device to be stuck in a lockout state. Keep retrying the correct credential, but only
            // for 1m to cover the first lockout, as CTS tests time out in 5 minutes anyway.
            do {
                if (firstRemovalAttempt > 0) {
                    SystemClock.sleep(2000);
                }
                removeLockCredential();
                if (firstRemovalAttempt == -1) {
                    firstRemovalAttempt = SystemClock.elapsedRealtime();
                }
            } while (mKm != null
                    && mKm.isDeviceSecure()
                    && SystemClock.elapsedRealtime() - firstRemovalAttempt < 60000);
            mActiveLockType = null;
        }

        // Restore the initial state.
        switch (mInitialState) {
            case LOCK_DISABLED -> setLockDisabled(true);
            case LOCK_ENABLED -> setLockDisabled(false);
        }

        if (FeatureUtil.isWatch() || FeatureUtil.isAutomotive()) {
            // Keyguard will be dismissed when the credential is removed.
            mWmState.waitForKeyguardGone();
        }

        if (!isKeyguardLocked()) {
            // we can return early if keyguard is not locked
            log("Returning early since keyguard is not locked");
            return;
        }

        // Dismiss active keyguard after credential is cleared, so keyguard doesn't ask for
        // the stale credential.

        // If the credential wasn't set, the steps for restoring can be simpler.
        if (!wasCredentialSet) {
            mWmState.computeState();
            if (WindowManagerStateHelper.isKeyguardShowingAndNotOccluded(mWmState)) {
                // Keyguard is showing and not occluded so only need to unlock.
                requestKeyguardDismissal();
                return;
            }

            final ComponentName home = mWmState.getHomeActivityName();
            if (home != null && mWmState.hasActivityState(home, STATE_RESUMED)) {
                // Home is resumed so nothing to do (e.g. after finishing show-when-locked app).
                return;
            }
        }

        // If device is unlocked, there might have ShowWhenLocked activity runs on,
        // use home key to clear all activity at foreground.
        pressHomeButton();
        if (wasDeviceLocked) {
            // The removal of credential needs an extra cycle to take effect.
            sleepDevice();
            wakeUpDevice();
        }
        // After sleep and wakeup cycle, it might take a while for UI to stabilize. Wait for all
        // animations to complete before checking keyguard state.
        mWmState.waitForAppTransitionIdleOnDisplay(DEFAULT_DISPLAY);
        if (isKeyguardLocked()) {
            requestKeyguardDismissal();
        }
    }

    /**
     * Returns whether the lock screen is disabled.
     *
     * @return true if the lock screen is disabled, false otherwise.
     */
    private boolean isLockDisabled() {
        final String isLockDisabled = runCommandAndPrintOutput(
                "locksettings get-disabled " + oldIfNeeded()).trim();
        return !"null".equals(isLockDisabled) && Boolean.parseBoolean(isLockDisabled);
    }

    /**
     * Disable the lock screen.
     *
     * @param lockDisabled true if should disable, false otherwise.
     */
    private void setLockDisabled(boolean lockDisabled) {
        runCommandAndPrintOutput("locksettings set-disabled " + lockDisabled);
    }

    @NonNull
    private String oldIfNeeded() {
        // Check if an active lock type is set, and use its specific credential
        if (mActiveLockType != null) {
            return " --old " + mActiveLockType.mCredential + " ";
        }
        return "";
    }
}
