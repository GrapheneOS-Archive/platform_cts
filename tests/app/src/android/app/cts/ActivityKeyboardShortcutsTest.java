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
 * limitations under the License
 */

package android.app.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.stubs.KeyboardShortcutsActivity;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.KeyEvent;
import android.view.KeyboardShortcutGroup;
import android.view.Menu;
import android.widget.PopupMenu;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.WindowUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/** Tests functionality in Activity related to Keyboard Shortcuts. */
@RunWith(AndroidJUnit4.class)
public class ActivityKeyboardShortcutsTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private KeyboardShortcutsActivity mActivity;
    private Menu mMenu;

    private ActivityScenario<KeyboardShortcutsActivity> mScenario;

    @Before
    public void setUp() throws Exception {
        assumeTrue(keyboardShortcutsSupported());
        mScenario = ActivityScenario.launch(KeyboardShortcutsActivity.class);
        mScenario.onActivity(
                activity -> {
                    mActivity = activity;
                    mMenu = new PopupMenu(mActivity, null).getMenu();
                });
        WindowUtil.waitForFocus(mActivity.getWindow());
    }

    @After
    public void tearDown() throws Exception {
        if (mScenario != null) {
            mScenario.close();
        }
        mActivity = null;
        mMenu = null;
    }

    /**
     * Tests that requestShowKeyboardShortcuts fetches app specific shortcuts even when triggered
     * from an overflow menu (options menu in the test)
     */
    @Test
    public void testRequestShowKeyboardShortcuts() throws InterruptedException {
        // Open activity's options menu
        InstrumentationRegistry.getInstrumentation()
                .runOnMainSync(() -> mActivity.openOptionsMenu());
        mActivity.waitForMenuToBeOpen();

        // Request keyboard shortcuts
        InstrumentationRegistry.getInstrumentation()
                .runOnMainSync(() -> mActivity.requestShowKeyboardShortcuts());
        mActivity.waitForKeyboardShortcutsToBeRequested();

        // Close the shortcuts helper
        InstrumentationRegistry.getInstrumentation()
                .runOnMainSync(() -> mActivity.dismissKeyboardShortcutsHelper());

        // THEN the activity's onProvideKeyboardShortcuts should have been
        // triggered to get app specific shortcuts
        assertTrue(mActivity.onProvideKeyboardShortcutsCalled());
    }

    @Test
    public void testOnProvideKeyboardShortcuts() {
        List<KeyboardShortcutGroup> data = new ArrayList<>();
        mActivity.onCreateOptionsMenu(mMenu);
        mActivity.onProvideKeyboardShortcuts(data, mMenu, -1);

        assertEquals(1, data.size());
        assertEquals(1, data.get(0).getItems().size());
        assertEquals(KeyboardShortcutsActivity.ITEM_1_NAME,
            data.get(0).getItems().get(0).getLabel());
        assertEquals(KeyboardShortcutsActivity.ITEM_1_SHORTCUT,
            data.get(0).getItems().get(0).getBaseCharacter());
        assertEquals(KeyEvent.META_CTRL_ON, data.get(0).getItems().get(0).getModifiers());
    }

    @Test
    @RequiresFlagsEnabled("com.android.hardware.input.enable_ctrl_w_fallback")
    public void testCloseActivityOnCtrlW() throws Throwable {
        verifyCloseShortcutFinishesActivity(KeyEvent.KEYCODE_W, /* withCtrl= */ true);
    }

    @Test
    @RequiresFlagsEnabled("com.android.hardware.input.enable_ctrl_w_fallback")
    public void testCloseActivityOnKeycodeClose() throws Throwable {
        verifyCloseShortcutFinishesActivity(KeyEvent.KEYCODE_CLOSE, /* withCtrl= */ false);
    }

    private void verifyCloseShortcutFinishesActivity(int keyCode, boolean withCtrl) {
        mActivity.setFinishOnTouchOutside(true);
        sendKeySequence(keyCode, withCtrl);
        PollingCheck.waitFor(mActivity::isFinishing);
    }

    private static void sendKeySequence(int keyCode, boolean withCtrl) {
        long ctrlDownTime = SystemClock.uptimeMillis();
        long eventTime = ctrlDownTime;
        int metaState = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;

        if (withCtrl) {
            InstrumentationRegistry.getInstrumentation()
                    .sendKeySync(
                            new KeyEvent(
                                    /* downTime= */ ctrlDownTime,
                                    /* eventTime= */ eventTime,
                                    /* action= */ KeyEvent.ACTION_DOWN,
                                    /* code= */ KeyEvent.KEYCODE_CTRL_LEFT,
                                    /* repeat= */ 0,
                                    /* metaState= */ metaState));
            eventTime += 10;
            long keyDownTime = eventTime;
            InstrumentationRegistry.getInstrumentation()
                    .sendKeySync(
                            new KeyEvent(
                                    /* downTime= */ keyDownTime,
                                    /* eventTime= */ eventTime,
                                    /* action= */ KeyEvent.ACTION_DOWN,
                                    /* code= */ keyCode,
                                    /* repeat= */ 0,
                                    /* metaState= */ metaState));
            eventTime += 10;
            InstrumentationRegistry.getInstrumentation()
                    .sendKeySync(
                            new KeyEvent(
                                    /* downTime= */ keyDownTime,
                                    /* eventTime= */ eventTime,
                                    /* action= */ KeyEvent.ACTION_UP,
                                    /* code= */ keyCode,
                                    /* repeat= */ 0,
                                    /* metaState= */ metaState));
            eventTime += 10;
            InstrumentationRegistry.getInstrumentation()
                    .sendKeySync(
                            new KeyEvent(
                                    /* downTime= */ ctrlDownTime,
                                    /* eventTime= */ eventTime,
                                    /* action= */ KeyEvent.ACTION_UP,
                                    /* code= */ KeyEvent.KEYCODE_CTRL_LEFT,
                                    /* repeat= */ 0,
                                    /* metaState= */ 0));
        } else {
            long keyDownTime = eventTime;
            InstrumentationRegistry.getInstrumentation()
                    .sendKeySync(
                            new KeyEvent(
                                    /* downTime= */ keyDownTime,
                                    /* eventTime= */ eventTime,
                                    /* action= */ KeyEvent.ACTION_DOWN,
                                    /* code= */ keyCode,
                                    /* repeat= */ 0,
                                    /* metaState= */ 0));
            eventTime += 10;
            InstrumentationRegistry.getInstrumentation()
                    .sendKeySync(
                            new KeyEvent(
                                    /* downTime= */ keyDownTime,
                                    /* eventTime= */ eventTime,
                                    /* action= */ KeyEvent.ACTION_UP,
                                    /* code= */ keyCode,
                                    /* repeat= */ 0,
                                    /* metaState= */ 0));
        }
    }

    @Test
    @RequiresFlagsEnabled("com.android.hardware.input.enable_ctrl_w_fallback")
    public void testDoNotCloseActivityOnWWithoutCtrl() throws Throwable {
        mActivity.setFinishOnTouchOutside(true);

        sendKeySequence(KeyEvent.KEYCODE_W, /* withCtrl= */ false);

        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        assertFalse(mActivity.isFinishing());
    }

    private static boolean keyboardShortcutsSupported() {
        PackageManager pm =
                InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageManager();
        return !pm.hasSystemFeature(PackageManager.FEATURE_WATCH)
                && !pm.hasSystemFeature(PackageManager.FEATURE_EMBEDDED)
                && !pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)
                && !pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK);
    }
}
