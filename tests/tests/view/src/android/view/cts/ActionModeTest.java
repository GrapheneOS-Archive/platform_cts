/*
 * Copyright (C) 2015 The Android Open Source Project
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

package android.view.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import android.Manifest;
import android.app.Instrumentation;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.os.LocaleList;
import android.platform.test.annotations.AppModeSdkSandbox;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.flags.Flags;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.SmallTest;
import androidx.test.rule.ActivityTestRule;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.compatibility.common.util.AdoptShellPermissionsRule;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.regex.Pattern;

@SmallTest
@RunWith(AndroidJUnit4.class)
@AppModeSdkSandbox(reason = "Allow test in the SDK sandbox (does not prevent other modes).")
public class ActionModeTest {
    private Instrumentation mInstrumentation;
    private ActionModeCtsActivity mActivity;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule(order = 0)
    public AdoptShellPermissionsRule mAdoptShellPermissionsRule = new AdoptShellPermissionsRule(
            androidx.test.platform.app.InstrumentationRegistry
                    .getInstrumentation().getUiAutomation(),
            Manifest.permission.START_ACTIVITIES_FROM_SDK_SANDBOX);

    @Rule(order = 1)
    public ActivityTestRule<ActionModeCtsActivity> mActivityRule =
            new ActivityTestRule<>(ActionModeCtsActivity.class);

    @Before
    public void setup() {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mActivity = mActivityRule.getActivity();
    }

    @Test
    public void testSetType() {
        final ActionMode mockActionMode = new MockActionMode();
        assertEquals(ActionMode.TYPE_PRIMARY, mockActionMode.getType());

        mockActionMode.setType(ActionMode.TYPE_FLOATING);
        assertEquals(ActionMode.TYPE_FLOATING, mockActionMode.getType());

        mockActionMode.setType(ActionMode.TYPE_PRIMARY);
        assertEquals(ActionMode.TYPE_PRIMARY, mockActionMode.getType());
    }

    @Test
    public void testInvalidateContentRectDoesNotInvalidateFull() {
        final ActionMode mockActionMode = spy(new MockActionMode());

        mockActionMode.invalidateContentRect();

        verify(mockActionMode, never()).invalidate();
    }

    @Test
    public void testInvalidateContentRectOnFloatingCallsCallback() throws Throwable {
        final View view = mActivity.contentView;
        final ActionMode.Callback2 mockCallback = mock(ActionMode.Callback2.class);
        doReturn(Boolean.TRUE).when(mockCallback).onCreateActionMode(
                any(ActionMode.class), any(Menu.class));
        doReturn(Boolean.TRUE).when(mockCallback).onPrepareActionMode(
                any(ActionMode.class), any(Menu.class));

        mActivityRule.runOnUiThread(() -> {
            ActionMode mode = view.startActionMode(mockCallback, ActionMode.TYPE_FLOATING);
            assertNotNull(mode);
            mode.invalidateContentRect();
        });
        mInstrumentation.waitForIdleSync();

        verify(mockCallback, atLeastOnce()).onGetContentRect(any(ActionMode.class), any(View.class),
                any(Rect.class));
    }

    @Test
    public void testSetAndGetTitleOptionalHint() {
        final ActionMode actionMode = new MockActionMode();

        // Check default value.
        assertFalse(actionMode.getTitleOptionalHint());
        // Test set and get.
        actionMode.setTitleOptionalHint(true);
        assertTrue(actionMode.getTitleOptionalHint());
        actionMode.setTitleOptionalHint(false);
        assertFalse(actionMode.getTitleOptionalHint());
    }

    @Test
    public void testSetAndGetTag() {
        final ActionMode actionMode = new MockActionMode();
        Object tag = new Object();

        // Check default value.
        assertNull(actionMode.getTag());

        actionMode.setTag(tag);
        assertSame(tag, actionMode.getTag());
    }

    @Test
    public void testIsTitleOptional() {
        final ActionMode actionMode = new MockActionMode();

        // Check default value.
        assertFalse(actionMode.isTitleOptional());
    }

    @Test
    public void testIsUiFocusable() {
        final ActionMode actionMode = new MockActionMode();

        // Check default value.
        assertTrue(actionMode.isUiFocusable());
    }

    @Test
    public void testHide() {
        final ActionMode actionMode = new MockActionMode();

        actionMode.hide(0);
        actionMode.hide(ActionMode.DEFAULT_HIDE_DURATION);
    }

    @Test
    public void testOnWindowFocusChanged() {
        final ActionMode actionMode = new MockActionMode();

        actionMode.onWindowFocusChanged(true);
        actionMode.onWindowFocusChanged(false);
    }

    @Test
    @RequiresFlagsEnabled({
        Flags.FLAG_FORWARD_TEXT_SELECTION_TO_SYSTEMUI,
        "android.permission.flags.system_selection_toolbar_session_enabled"
    })
    public void testSetTextSelection() throws Throwable {
        assumeFloatingToolbarSupported();

        ActionMode.Callback2 callback = createActionModeCallback();

        ActionMode[] mode = new ActionMode[1];

        mActivityRule.runOnUiThread(
                () -> {
                    mode[0] = mActivity.startActionMode(callback, ActionMode.TYPE_FLOATING);
                    mode[0].setTextSelection(
                            "https://www.android.com", 0, 23, LocaleList.getDefault());
                    mode[0].invalidate();
                });
        mInstrumentation.waitForIdleSync();

        UiDevice device = UiDevice.getInstance(mInstrumentation);
        UiObject2 mockActionItem =
                device.wait(
                        Until.findObject(By.text(Pattern.compile("(?i)(Browse|Open).*"))), 5000);
        assertNotNull(mockActionItem);

        mActivityRule.runOnUiThread(() -> mode[0].finish());
    }

    @Test
    @RequiresFlagsEnabled({
        Flags.FLAG_FORWARD_TEXT_SELECTION_TO_SYSTEMUI,
        "android.permission.flags.system_selection_toolbar_session_enabled"
    })
    public void testClearTextSelection() throws Throwable {
        assumeFloatingToolbarSupported();

        ActionMode.Callback2 callback = createActionModeCallback();

        ActionMode[] mode = new ActionMode[1];

        mActivityRule.runOnUiThread(
                () -> {
                    mode[0] = mActivity.startActionMode(callback, ActionMode.TYPE_FLOATING);
                    mode[0].setTextSelection(
                            "https://www.android.com", 0, 23, LocaleList.getDefault());
                    mode[0].invalidate();
                });
        mInstrumentation.waitForIdleSync();

        UiDevice device = UiDevice.getInstance(mInstrumentation);
        UiObject2 mockActionItem =
                device.wait(
                        Until.findObject(By.text(Pattern.compile("(?i)(Browse|Open).*"))), 5000);
        assertNotNull(mockActionItem);

        mActivityRule.runOnUiThread(
                () -> {
                    mode[0].clearTextSelection();
                });
        mInstrumentation.waitForIdleSync();

        // The item should disappear
        assertTrue(device.wait(Until.gone(By.text(Pattern.compile("(?i)(Browse|Open).*"))), 5000));

        mActivityRule.runOnUiThread(() -> mode[0].finish());
    }

    private void assumeFloatingToolbarSupported() {
        PackageManager pm = mActivity.getPackageManager();
        // Floating text selection toolbars rendered by SystemUI are not supported on Wear OS or
        // Android Auto, as their custom SystemUI implementations do not include or render floating
        // action modes.
        assumeFalse(
                "Floating selection toolbar is not supported on Wear OS",
                pm.hasSystemFeature(PackageManager.FEATURE_WATCH));
        assumeFalse(
                "Floating selection toolbar is not supported on Android Auto",
                pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
    }

    private ActionMode.Callback2 createActionModeCallback() {
        return new ActionMode.Callback2() {
            @Override
            public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                menu.add("Dummy");
                return true;
            }

            @Override
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                return true;
            }

            @Override
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                return false;
            }

            @Override
            public void onDestroyActionMode(ActionMode mode) {}

            @Override
            public void onGetContentRect(ActionMode mode, View view, Rect outRect) {
                outRect.set(0, 0, 100, 100);
            }
        };
    }

    protected static class MockActionMode extends ActionMode {
        @Override
        public void setTitle(CharSequence title) {}

        @Override
        public void setTitle(int resId) {}

        @Override
        public void setSubtitle(CharSequence subtitle) {}

        @Override
        public void setSubtitle(int resId) {}

        @Override
        public void setCustomView(View view) {}

        @Override
        public void invalidate() {
        }

        @Override
        public void finish() {}

        @Override
        public Menu getMenu() {
            return null;
        }

        @Override
        public CharSequence getTitle() {
            return null;
        }

        @Override
        public CharSequence getSubtitle() {
            return null;
        }

        @Override
        public View getCustomView() {
            return null;
        }

        @Override
        public MenuInflater getMenuInflater() {
            return null;
        }
    }
}
