/*
 * Copyright (C) 2020 The Android Open Source Project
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

import static android.server.wm.UiDeviceUtils.pressEnterButton;

import static com.android.cts.input.inputeventmatchers.InputEventMatchersKt.withKeyAction;
import static com.android.cts.input.inputeventmatchers.InputEventMatchersKt.withKeyCode;

import static org.hamcrest.CoreMatchers.allOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;

import android.content.ComponentName;
import android.platform.test.annotations.Presubmit;
import android.server.wm.KeyEventActivity;
import android.server.wm.KeyguardTestBase;
import android.server.wm.LockScreenSession;
import android.view.KeyEvent;

import androidx.test.ext.junit.rules.ActivityScenarioRule;

import com.android.compatibility.common.util.WindowUtil;
import com.android.cts.input.BlockingQueueEventVerifier;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/**
 * Build/Install/Run:
 *     atest CtsWindowManagerDeviceInput:KeyguardInputTests
 */
@Presubmit
public class KeyguardInputTests extends KeyguardTestBase {
    @Rule
    public ActivityScenarioRule<KeyEventActivity> mActivityRule =
            new ActivityScenarioRule<>(KeyEventActivity.class);

    private BlockingQueueEventVerifier mVerifier;
    private KeyEventActivity mActivity;

    @Before
    @Override
    public void setUp() {
        assumeTrue(supportsInsecureLock());
        mActivityRule.getScenario().onActivity(activity -> mActivity = activity);
        WindowUtil.waitForFocus(mActivity);
        mVerifier = new BlockingQueueEventVerifier(mActivity.getEventQueue());
    }

    @After
    public void tearDown() {
        // If the device does not support an insecure lock screen, setUp() will throw an
        // AssumptionViolatedException before assigning mActivity. In this case, we can safely
        // return early as there is no activity state to validate.
        if (mActivity == null) {
            return;
        }
        mActivityRule
                .getScenario()
                .onActivity(
                        activity ->
                                assertEquals(
                                        "The activity was recreated during the test",
                                        mActivity,
                                        activity));
    }

    /**
     * Launch an activity on top of the keyguard, and inject ENTER key. Ensure that the ENTER key
     * goes to the activity.
     */
    @Test
    public void testReceiveKeysOnTopOfKeyguard() {
        final LockScreenSession lockScreenSession = createManagedLockScreenSession();
        final ComponentName KEY_EVENT_ACTIVITY = new ComponentName("android.server.wm.cts",
                "android.server.wm.KeyEventActivity");
        lockScreenSession.gotoKeyguard(KEY_EVENT_ACTIVITY);
        WindowUtil.waitForFocus(mActivity);

        pressEnterButton();
        mVerifier.assertReceivedKey(
                allOf(withKeyCode(KeyEvent.KEYCODE_ENTER), withKeyAction(KeyEvent.ACTION_DOWN)));
        mVerifier.assertReceivedKey(
                allOf(withKeyCode(KeyEvent.KEYCODE_ENTER), withKeyAction(KeyEvent.ACTION_UP)));
        mVerifier.assertNoEvents();
    }
}
