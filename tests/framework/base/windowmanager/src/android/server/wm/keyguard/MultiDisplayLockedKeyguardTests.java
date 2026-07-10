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

package android.server.wm.keyguard;

import static android.server.wm.WindowManagerState.STATE_STOPPED;
import static android.server.wm.app.Components.DISMISS_KEYGUARD_ACTIVITY;
import static android.server.wm.app.Components.SHOW_WHEN_LOCKED_ACTIVITY;
import static android.server.wm.app.Components.TEST_ACTIVITY;
import static android.server.wm.app.Components.VIRTUAL_DISPLAY_ACTIVITY;
import static android.view.Display.DEFAULT_DISPLAY;

import static com.android.window.flags.Flags.FLAG_KEYGUARD_DEFAULT_DISPLAY_ON_TOP;

import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;

import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.wm.LockScreenSession;
import android.server.wm.MultiDisplayTestBase;
import android.server.wm.WindowManagerState.DisplayContent;
import android.server.wm.app.Components;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/**
 * Display tests that require a locked keyguard.
 *
 * <p>Build/Install/Run:
 *     atest CtsWindowManagerDeviceMultiDisplay:MultiDisplayLockedKeyguardTests
 */
@Presubmit
@android.server.wm.annotation.Group3
public class MultiDisplayLockedKeyguardTests extends MultiDisplayTestBase {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();

        assumeTrue(supportsMultiDisplay());
        assumeTrue(supportsSecureLock());
        assumeRunNotOnVisibleBackgroundNonProfileUser(
                "Keyguard not supported for visible background users");
    }

    @After
    public void tearDown() {
        Components.forceStopPackage();
    }

    /**
     * Test that virtual display content is hidden when device is locked.
     */
    @Test
    public void testVirtualDisplayHidesContentWhenLocked() {
        final LockScreenSession lockScreenSession = createManagedLockScreenSession();
        lockScreenSession.setLockCredential();

        // Create new usual virtual display.
        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setPublicDisplay(true)
                .createDisplay();
        mWmState.assertVisibility(VIRTUAL_DISPLAY_ACTIVITY, true /* visible */);

        // Launch activity on new secondary display.
        launchActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId);
        mWmState.assertVisibility(TEST_ACTIVITY, true /* visible */);

        // Lock the device.
        lockScreenSession.gotoKeyguard();
        waitAndAssertActivityState(TEST_ACTIVITY, STATE_STOPPED,
                "Expected stopped activity on secondary display ");
        mWmState.assertVisibility(TEST_ACTIVITY, false /* visible */);

        // Unlock and check if visibility is back.
        lockScreenSession.unlock();
        mWmState.waitAndAssertKeyguardGone();
        waitAndAssertResumedActivity(TEST_ACTIVITY);
        mWmState.assertVisibility(TEST_ACTIVITY, true /* visible */);
    }

    /**
     * Tests that private display cannot show content while device locked.
     */
    @Test
    public void testPrivateDisplayHideContentWhenLocked() {
        final LockScreenSession lockScreenSession = createManagedLockScreenSession();
        lockScreenSession.setLockCredential();

        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setPublicDisplay(false)
                .createDisplay();
        launchActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId);

        lockScreenSession.gotoKeyguard();

        waitAndAssertActivityState(TEST_ACTIVITY, STATE_STOPPED,
                "Expected stopped activity on private display");
        mWmState.assertVisibility(TEST_ACTIVITY, false /* visible */);
    }

    /**
     * Tests whether a FLAG_DISMISS_KEYGUARD activity on a secondary display dismisses the keyguard.
     */
    @Test
    public void testDismissKeyguard_secondaryDisplay() {
        final LockScreenSession lockScreenSession =
                createManagedLockScreenSessionAndClearActivitiesOnClose();
        lockScreenSession.setLockCredential();

        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setPublicDisplay(true)
                .createDisplay();

        lockScreenSession.gotoKeyguard();
        mWmState.assertKeyguardShowingAndNotOccluded();
        getLaunchActivityBuilder().setUseInstrumentation()
                .setTargetActivity(DISMISS_KEYGUARD_ACTIVITY).setNewTask(true)
                .setMultipleTask(true).setDisplayId(newDisplay.mId)
                .setWaitForLaunched(false).execute();
        waitAndAssertActivityState(DISMISS_KEYGUARD_ACTIVITY, STATE_STOPPED,
                "Expected stopped activity on secondary display");
        lockScreenSession.enterLockCredentialAndConfirm();
        mWmState.waitAndAssertKeyguardGone();
        waitAndAssertResumedActivity(DISMISS_KEYGUARD_ACTIVITY);
        mWmState.assertVisibility(DISMISS_KEYGUARD_ACTIVITY, true);
    }

    @Test
    public void testDismissKeyguard_whileOccluded_secondaryDisplay() {
        final LockScreenSession lockScreenSession =
                createManagedLockScreenSessionAndClearActivitiesOnClose();
        lockScreenSession.setLockCredential();

        final DisplayContent newDisplay = createManagedVirtualDisplaySession()
                .setPublicDisplay(true)
                .createDisplay();

        lockScreenSession.gotoKeyguard();
        mWmState.assertKeyguardShowingAndNotOccluded();
        launchActivity(SHOW_WHEN_LOCKED_ACTIVITY);
        mWmState.computeState(SHOW_WHEN_LOCKED_ACTIVITY);
        mWmState.assertVisibility(SHOW_WHEN_LOCKED_ACTIVITY, true);
        getLaunchActivityBuilder().setUseInstrumentation()
                .setTargetActivity(DISMISS_KEYGUARD_ACTIVITY).setNewTask(true)
                .setMultipleTask(true).setDisplayId(newDisplay.mId)
                .setWaitForLaunched(false).execute();
        waitAndAssertActivityState(DISMISS_KEYGUARD_ACTIVITY, STATE_STOPPED,
                "Expected stopped activity on secondary display");
        lockScreenSession.enterLockCredentialAndConfirm();
        mWmState.waitAndAssertKeyguardGone();
        mWmState.computeState(DISMISS_KEYGUARD_ACTIVITY);
        mWmState.assertVisibility(DISMISS_KEYGUARD_ACTIVITY, true);
        mWmState.assertVisibility(SHOW_WHEN_LOCKED_ACTIVITY, true);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_KEYGUARD_DEFAULT_DISPLAY_ON_TOP)
    public void testDefaultDisplayOnTopWhenKeyguardShowing() {
        // Create a secondary display
        final DisplayContent newDisplay =
                createManagedVirtualDisplaySession().setPublicDisplay(true).createDisplay();

        // Launch an activity on it to make it the focused display
        launchActivityOnDisplay(TEST_ACTIVITY, newDisplay.mId);
        mWmState.waitForValidState(TEST_ACTIVITY);
        touchAndCancelOnDisplayCenterSync(newDisplay.mId);
        mWmState.waitForFocusedActivity("TestActivity must be focused", TEST_ACTIVITY);
        assertEquals(newDisplay.mId, mWmState.getFocusedDisplayId());

        // Lock the device
        final LockScreenSession lockScreenSession = createManagedLockScreenSession();
        lockScreenSession.gotoKeyguard();

        // Verify that keyguard is showing
        mWmState.assertKeyguardShowingAndNotOccluded();

        // Verify that default display has top focus now
        mWmState.waitAndAssert(
                state -> state.getFocusedDisplayId() == DEFAULT_DISPLAY,
                "Default display should gain focus on lock");
    }
}
