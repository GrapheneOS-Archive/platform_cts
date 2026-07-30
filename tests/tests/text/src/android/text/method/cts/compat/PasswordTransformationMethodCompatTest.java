/*
 * Copyright (C) 2026 The Android Open Source Project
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

package android.text.method.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import android.Manifest;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.app.compat.CompatChanges;
import android.compat.testing.PlatformCompatChangeRule;
import android.os.ParcelFileDescriptor;
import android.provider.Settings.SettingNotFoundException;
import android.provider.Settings.System;
import android.text.ShowSecretsSetting;
import android.text.method.PasswordTransformationMethod;
import android.text.method.TextKeyListener;
import android.util.Log;
import android.util.TypedValue;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.LinearLayout.LayoutParams;

import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.MediumTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.CtsKeyEventUtil;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;
import com.android.compatibility.common.util.UserHelper;
import com.android.compatibility.common.util.WindowUtil;

import libcore.junit.util.compat.CoreCompatChangeRule.DisableCompatChanges;
import libcore.junit.util.compat.CoreCompatChangeRule.EnableCompatChanges;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Scanner;

/**
 * Test {@link PasswordTransformationMethod} compat features.
 */
@MediumTest
@RunWith(AndroidJUnit4.class)
public class PasswordTransformationMethodCompatTest {
    private static final String TAG = PasswordTransformationMethodCompatTest.class.getSimpleName();
    private static final int EDIT_TXT_ID = 1;

    private final Instrumentation mInstrumentation = InstrumentationRegistry.getInstrumentation();
    private CtsKeyEventUtil mCtsKeyEventUtil =
            new CtsKeyEventUtil(mInstrumentation.getTargetContext());
    private final UserHelper mUserHelper = new UserHelper(mInstrumentation.getTargetContext());

    private CtsActivity mActivity;
    private int mPasswordPrefBackUp;
    private boolean mTouchPasswordPrefBackUp;
    private boolean mPhysicalPasswordPrefBackUp;
    private boolean isPasswordPrefSaved;
    private PasswordTransformationMethod mMethod;
    private EditText mEditText;
    private CharSequence mTransformedText;

    @Rule(order = 2)
    public ActivityScenarioRule<CtsActivity> mActivityRule = new ActivityScenarioRule<>(
            CtsActivity.class);

    @Rule(order = 1)
    public TestRule mCompatChangeRule = new PlatformCompatChangeRule();

    @Before
    public void setup() throws Throwable {
        mActivityRule.getScenario()
                .launch(CtsActivity.class, mUserHelper.getActivityOptions().toBundle())
                .onActivity(activity -> mActivity = activity);
        WindowUtil.waitForFocus(mActivity);
        mMethod = spy(new PasswordTransformationMethod());

        mInstrumentation.runOnMainSync(() -> {
            EditText editText = new EditTextNoIme(mActivity);
            editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            editText.setId(EDIT_TXT_ID);
            editText.setTransformationMethod(mMethod);
            Button button = new Button(mActivity);
            LinearLayout layout = new LinearLayout(mActivity);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.addView(editText, new LayoutParams(LayoutParams.MATCH_PARENT,
                    LayoutParams.WRAP_CONTENT));
            layout.addView(button, new LayoutParams(LayoutParams.MATCH_PARENT,
                    LayoutParams.WRAP_CONTENT));
            mActivity.setContentView(layout);
            editText.requestFocus();
        });
        mInstrumentation.waitForIdleSync();

        mEditText = (EditText) mActivity.findViewById(EDIT_TXT_ID);
        assertTrue(mEditText.isFocused());

        enableAppOps();
        savePasswordPref();
        switchShowPassword(true);
    }

    @After
    public void teardown() {
        resumePasswordPref();
    }

    private void enableAppOps() {
        UiAutomation uiAutomation = mInstrumentation.getUiAutomation();

        StringBuilder cmd = new StringBuilder();
        cmd.append(mUserHelper.getAppopsCmd("set"));
        cmd.append(mActivity.getPackageName());
        cmd.append(" android:write_settings allow");
        String shellCommand = cmd.toString();
        Log.d(TAG, "Executing " + shellCommand);
        uiAutomation.executeShellCommand(shellCommand);

        StringBuilder query = new StringBuilder();
        query.append(mUserHelper.getAppopsCmd("get"));
        query.append(mActivity.getPackageName());
        query.append(" android:write_settings");
        String queryStr = query.toString();

        String result = "No operations.";
        while (result.contains("No operations")) {
            Log.d(TAG, "Executing " + queryStr);
            ParcelFileDescriptor pfd = uiAutomation.executeShellCommand(queryStr);
            InputStream inputStream = new FileInputStream(pfd.getFileDescriptor());
            result = convertStreamToString(inputStream);
        }
    }

    private String convertStreamToString(InputStream is) {
        try (Scanner scanner = new Scanner(is).useDelimiter("\\A")) {
            return scanner.hasNext() ? scanner.next() : "";
        }
    }

    @Test
    @EnableCompatChanges({ShowSecretsSetting.SPLIT_SHOW_PASSWORDS_TO_TOUCH_AND_PHYSICAL})
    public void testTextChangedCallBacks_splitEnabled() throws Throwable {
        runTextChangedTest(/* isPhysical= */ false, /* showPassword= */ true);
    }

    @Test
    @DisableCompatChanges({ShowSecretsSetting.SPLIT_SHOW_PASSWORDS_TO_TOUCH_AND_PHYSICAL})
    public void testTextChangedCallBacks_splitDisabled() throws Throwable {
        runTextChangedTest(/* isPhysical= */ false, /* showPassword= */ true);
    }

    @Test
    @EnableCompatChanges({ShowSecretsSetting.SPLIT_SHOW_PASSWORDS_TO_TOUCH_AND_PHYSICAL})
    public void testTextChangedCallBacks_off_splitEnabled() throws Throwable {
        runTextChangedTest(/* isPhysical= */ false, /* showPassword= */ false);
    }

    @Test
    @DisableCompatChanges({ShowSecretsSetting.SPLIT_SHOW_PASSWORDS_TO_TOUCH_AND_PHYSICAL})
    public void testTextChangedCallBacks_off_splitDisabled() throws Throwable {
        runTextChangedTest(/* isPhysical= */ false, /* showPassword= */ false);
    }

    @Test
    @EnableCompatChanges({ShowSecretsSetting.SPLIT_SHOW_PASSWORDS_TO_TOUCH_AND_PHYSICAL})
    public void testTextChangedCallBacks_physical_splitEnabled() throws Throwable {
        runTextChangedTest(/* isPhysical= */ true, /* showPassword= */ true);
    }

    @Test
    @DisableCompatChanges({ShowSecretsSetting.SPLIT_SHOW_PASSWORDS_TO_TOUCH_AND_PHYSICAL})
    public void testTextChangedCallBacks_physical_splitDisabled() throws Throwable {
        runTextChangedTest(/* isPhysical= */ true, /* showPassword= */ true);
    }

    @Test
    @EnableCompatChanges({ShowSecretsSetting.SPLIT_SHOW_PASSWORDS_TO_TOUCH_AND_PHYSICAL})
    public void testTextChangedCallBacks_physical_off_splitEnabled() throws Throwable {
        runTextChangedTest(/* isPhysical= */ true, /* showPassword= */ false);
    }

    @Test
    @DisableCompatChanges({ShowSecretsSetting.SPLIT_SHOW_PASSWORDS_TO_TOUCH_AND_PHYSICAL})
    public void testTextChangedCallBacks_physical_off_splitDisabled() throws Throwable {
        runTextChangedTest(/* isPhysical= */ true, /* showPassword= */ false);
    }

    private void runTextChangedTest(boolean isPhysical, boolean showPassword) throws Throwable {
        if (isPhysical) {
            switchShowPasswordPhysical(showPassword);
        } else {
            switchShowPassword(showPassword);
        }
        if (mEditText instanceof EditTextNoIme) {
            ((EditTextNoIme) mEditText).setSimulatePhysicalKeyboard(isPhysical);
        }

        // 1. Empty check: starting from empty text and appending
        mInstrumentation.runOnMainSync(() ->
            mTransformedText = mMethod.getTransformation(mEditText.getText(), mEditText));

        reset(mMethod);
        appendSpace(isPhysical);

        if (showPassword) {
            assertEquals(" ", mTransformedText.toString());
            verifyCallbacks();
            PollingCheck.waitFor(() -> mTransformedText.toString().equals("\u2022"));
        } else {
            assertEquals("\u2022", mTransformedText.toString());
            verifyCallbacks();
        }

        // 2. Non-empty check: typing initial text and appending
        mInstrumentation.runOnMainSync(() -> {
            mEditText.setText("");
            mTransformedText = mMethod.getTransformation(mEditText.getText(), mEditText);
        });
        reset(mMethod);
        typeHello(isPhysical);

        verifyCallbacks();
        // Note: When showPassword is true, intermediate text is non-deterministic due to async
        // echo timeout. Verification is deferred to the appendSpace() check below.
        if (!showPassword) {
            assertEquals("\u2022\u2022\u2022\u2022\u2022", mTransformedText.toString());
        }

        reset(mMethod);
        appendSpace(isPhysical);

        if (showPassword) {
            assertEquals("\u2022\u2022\u2022\u2022\u2022 ", mTransformedText.toString());
            verifyCallbacks();
            PollingCheck.waitFor(() -> mTransformedText.toString().equals("\u2022\u2022\u2022\u2022\u2022\u2022"));
        } else {
            assertEquals("\u2022\u2022\u2022\u2022\u2022\u2022", mTransformedText.toString());
            verifyCallbacks();
        }
    }

    private void appendSpace(boolean isPhysical) throws Exception {
        if (isPhysical) {
            sendKeysPhysical(" ");
        } else {
            mInstrumentation.runOnMainSync(() -> mEditText.append(" "));
        }
    }

    private void typeHello(boolean isPhysical) throws Exception {
        if (isPhysical) {
            sendKeysPhysical("hello");
        } else {
            // 12-key support
            KeyCharacterMap keymap = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
            if (keymap.getKeyboardType() == KeyCharacterMap.NUMERIC) {
                mCtsKeyEventUtil.sendKeys(mInstrumentation, mEditText,
                        "6*4 6*3 7*5 DPAD_RIGHT 7*5 7*6 DPAD_RIGHT");
            } else {
                mCtsKeyEventUtil.sendKeys(mInstrumentation, mEditText, "H E 2*L O");
            }
        }
    }

    private void verifyCallbacks() {
        verify(mMethod, atLeastOnce()).beforeTextChanged(any(), anyInt(), anyInt(), anyInt());
        verify(mMethod, atLeastOnce()).onTextChanged(any(), anyInt(), anyInt(), anyInt());
        verify(mMethod, atLeastOnce()).afterTextChanged(any());
    }

    private void savePasswordPref() {
        try {
            if (areSplitSettingsEnabled()) {
                mTouchPasswordPrefBackUp = ShowSecretsSetting.shouldShowTouchInput(mActivity);
                mPhysicalPasswordPrefBackUp = ShowSecretsSetting.shouldShowPhysicalInput(mActivity);
            } else {
                mPasswordPrefBackUp =
                        System.getInt(mActivity.getContentResolver(), System.TEXT_SHOW_PASSWORD);
            }
            isPasswordPrefSaved = true;
        } catch (SettingNotFoundException e) {
            isPasswordPrefSaved = false;
        }
    }

    private void resumePasswordPref() {
        if (isPasswordPrefSaved) {
            if (areSplitSettingsEnabled()) {
                SystemUtil.runWithShellPermissionIdentity(
                        () -> {
                            ShowSecretsSetting.setShouldShowTouchInput(
                                    mActivity, mTouchPasswordPrefBackUp);
                            ShowSecretsSetting.setShouldShowPhysicalInput(
                                    mActivity, mPhysicalPasswordPrefBackUp);
                        },
                        Manifest.permission.WRITE_SECURE_SETTINGS);
            } else {
                System.putInt(
                        mActivity.getContentResolver(), System.TEXT_SHOW_PASSWORD, mPasswordPrefBackUp);
            }
        }
    }

    private void switchShowPassword(boolean on) {
        if (areSplitSettingsEnabled()) {
            if (ShowSecretsSetting.shouldShowTouchInput(mActivity) != on) {
                SystemUtil.runWithShellPermissionIdentity(
                        () -> {
                            ShowSecretsSetting.setShouldShowTouchInput(mActivity, on);
                        },
                        Manifest.permission.WRITE_SECURE_SETTINGS);
                PollingCheck.waitFor(() -> ShowSecretsSetting.shouldShowTouchInput(mActivity) == on);
            }
        } else {
            System.putInt(mActivity.getContentResolver(), System.TEXT_SHOW_PASSWORD, on ? 1 : 0);
        }
        TextKeyListener.getInstance().release();
    }

    private void switchShowPasswordPhysical(boolean on) {
        if (areSplitSettingsEnabled()) {
            if (ShowSecretsSetting.shouldShowPhysicalInput(mActivity) != on) {
                SystemUtil.runWithShellPermissionIdentity(
                        () -> {
                            ShowSecretsSetting.setShouldShowPhysicalInput(mActivity, on);
                        },
                        Manifest.permission.WRITE_SECURE_SETTINGS);
                PollingCheck.waitFor(() -> ShowSecretsSetting.shouldShowPhysicalInput(mActivity) == on);
            }
        } else {
            System.putInt(mActivity.getContentResolver(), System.TEXT_SHOW_PASSWORD, on ? 1 : 0);
        }
        TextKeyListener.getInstance().release();
    }

    private void sendKeysPhysical(String keys) {
        KeyCharacterMap keymap = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
        KeyEvent[] events = keymap.getEvents(keys.toCharArray());
        if (events != null) {
            for (KeyEvent event : events) {
                KeyEvent physicalEvent = new KeyEvent(
                        event.getDownTime(), event.getEventTime(), event.getAction(),
                        event.getKeyCode(), event.getRepeatCount(), event.getMetaState(),
                        1, event.getScanCode(), event.getFlags(), event.getSource());
                SystemUtil.runWithShellPermissionIdentity(
                        () -> mInstrumentation.sendKeySync(physicalEvent),
                        Manifest.permission.INJECT_EVENTS);
            }
        }
    }

    private boolean areSplitSettingsEnabled() {
        return CompatChanges.isChangeEnabled(
                        ShowSecretsSetting.SPLIT_SHOW_PASSWORDS_TO_TOUCH_AND_PHYSICAL);
    }
}
