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

package android.security.cts.bug_465446148_testapp;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;
import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.google.common.truth.Truth.assertWithMessage;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.RectF;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.compatibility.common.util.PollingCheck;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
    private static final String TAG = "Bug_465446148";
    private static final String EXPLOIT_LINK_TEXT = "Go to Exploit";
    private UiDevice mDevice;
    private Context mContext;

    @Before
    public void setUp() throws Exception {
        mDevice = UiDevice.getInstance(getInstrumentation());
        mContext = getApplicationContext();
        org.junit.Assume.assumeTrue(
                "Autofill feature not supported on this device profile.",
                mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOFILL));
    }

    @After
    public void tearDown() throws Exception {
        // Clear foreground activities on teardown.
        mDevice.pressHome();
        mDevice.waitForIdle();

        UiObject2 noButton = mDevice.findObject(By.res("android:id/autofill_save_no"));
        if (noButton != null) {
            noButton.click();
            Log.d(TAG, "Save UI dismissed via 'No thanks' button during tearDown.");
        }
    }

    @Test
    public void testAutofillSaveUiHtmlLinkExploit() throws Exception {
        UiObject2 saveUi = triggerAutofillSaveUi();
        assertWithMessage("Autofill Save UI did not appear after clicking save button.")
                .that(saveUi)
                .isNotNull();

        RectF firstCharBounds = getExploitLinkBounds(EXPLOIT_LINK_TEXT);
        assertWithMessage("Autofill Save UI or exploit link bounds not found.")
                .that(firstCharBounds)
                .isNotNull();

        Intent receivedIntent = runExploitAndCaptureBroadcast(firstCharBounds);
        boolean activityLaunched = (receivedIntent != null);

        assertWithMessage(
                        "Device is vulnerable. The malicious link was clickable and"
                                + " successfully launched ReadActivity.")
                .that(activityLaunched)
                .isFalse();
    }

    @Test
    public void testAutofillSaveUiPendingIntentHijackExploit() throws Exception {
        UiObject2 saveUi = triggerAutofillSaveUi();
        assertWithMessage("Autofill Save UI did not appear after clicking save button.")
                .that(saveUi)
                .isNotNull();

        RectF firstCharBounds = getExploitLinkBounds(EXPLOIT_LINK_TEXT);
        assertWithMessage("Autofill Save UI or exploit link bounds not found.")
                .that(firstCharBounds)
                .isNotNull();

        Intent receivedIntent = runExploitAndCaptureBroadcast(firstCharBounds);
        boolean activityLaunched = (receivedIntent != null);

        assertWithMessage("Exploit activity was not launched via the link span.")
                .that(activityLaunched)
                .isTrue();

        String cmd = receivedIntent != null ? receivedIntent.getStringExtra("cmd") : null;
        assertWithMessage(
                        "Device is vulnerable. The PendingIntent was mutable and allowed"
                                + " extra hijacking.")
                .that(cmd)
                .isNull();
    }

    private Intent runExploitAndCaptureBroadcast(RectF clickBounds) throws Exception {
        int clickX = (int) clickBounds.centerX();
        int clickY = (int) clickBounds.centerY();

        final CountDownLatch latch = new CountDownLatch(1);
        final Intent[] receivedIntent = new Intent[1];
        BroadcastReceiver receiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        Log.d(TAG, "Exploit broadcast received successfully!");
                        receivedIntent[0] = intent;
                        latch.countDown();
                    }
                };

        IntentFilter filter = new IntentFilter("android.security.cts.Bug_465446148.LAUNCH_ATTEMPT");
        if (Build.VERSION.SDK_INT >= 33) {
            mContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            mContext.registerReceiver(receiver, filter);
        }

        try {
            mDevice.click(clickX, clickY);
            Log.d(TAG, "Clicked exploit link, now waiting on latch for custom broadcast...");

            boolean activityLaunched = latch.await(10, TimeUnit.SECONDS);
            Log.d(TAG, "activityLaunched (via broadcast): " + activityLaunched);
            return activityLaunched ? receivedIntent[0] : null;
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    private UiObject2 triggerAutofillSaveUi() throws Exception {
        mDevice.pressHome();
        mDevice.waitForIdle();

        Intent intent = new Intent(mContext, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        mContext.startActivity(intent);

        UiObject2 editText =
                mDevice.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000);
        if (editText != null) {
            editText.click();
            editText.setText("newpassword");
        }

        if (waitForKeyboardShown(2000)) {
            Log.d(TAG, "Soft keyboard detected, dismissing...");
            mDevice.pressBack();
            mDevice.waitForIdle();
        }

        UiObject2 saveButton =
                mDevice.findObject(
                        By.res("android.security.cts.bug_465446148_testapp:id/save_button"));
        if (saveButton != null) {
            saveButton.click();
            return mDevice.wait(Until.findObject(By.res("android:id/autofill_save_title")), 5000);
        }
        return null;
    }

    private RectF getExploitLinkBounds(String text) throws Exception {
        UiAutomation uiAutomation = getInstrumentation().getUiAutomation();
        AccessibilityServiceInfo info = uiAutomation.getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            uiAutomation.setServiceInfo(info);
        }
        final RectF[] locations = new RectF[1];

        PollingCheck.check(
                "Failed to find exploit link node or retrieve character locations.",
                5000,
                () -> {
                    AccessibilityNodeInfo root = uiAutomation.getRootInActiveWindow();
                    if (root == null) {
                        return false;
                    }
                    java.util.List<AccessibilityNodeInfo> nodes =
                            root.findAccessibilityNodeInfosByText(text);
                    if (nodes.isEmpty()) {
                        return false;
                    }
                    AccessibilityNodeInfo exploitNode = nodes.get(0);
                    exploitNode.refresh();

                    Bundle args = new Bundle();
                    args.putInt(
                            AccessibilityNodeInfo
                                    .EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,
                            0);
                    args.putInt(
                            AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,
                            text.length());
                    if (!exploitNode.refreshWithExtraData(
                            AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, args)) {
                        return false;
                    }

                    Bundle extras = exploitNode.getExtras();
                    Parcelable[] parcelables =
                            extras.getParcelableArray(
                                    AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY);
                    if (parcelables == null || parcelables.length == 0) {
                        return false;
                    }
                    locations[0] = (RectF) parcelables[0];
                    return locations[0] != null;
                });

        return locations[0];
    }

    private boolean isKeyboardShown() {
        try {
            String output = mDevice.executeShellCommand("dumpsys input_method");
            return output.contains("mInputShown=true")
                    || output.contains("mShowExplicitlyRequested=true");
        } catch (Exception e) {
            Log.e(TAG, "Failed to check if keyboard is shown.", e);
            return false;
        }
    }

    private boolean waitForKeyboardShown(long timeoutMs) throws Exception {
        try {
            PollingCheck.check("Keyboard not shown", timeoutMs, () -> isKeyboardShown());
            return true;
        } catch (AssertionError e) {
            return false;
        }
    }
}
