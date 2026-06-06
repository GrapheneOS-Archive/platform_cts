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

package com.android.server.cts.device.statsdatom;


import static org.junit.Assume.assumeFalse;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.res.Resources;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;

import java.util.regex.Pattern;

public class MediaProjectionTests {
    private static final String TAG = "MediaProjectionTests";

    private static final long TIMEOUT_MS = 5000L;
    private static final long POLL_TIMEOUT_MS = 1000L;
    private static final long HANDSHAKE_WAIT_MS = 3000L;
    private static final long INDICATOR_DURATION_MS = 2000L;

    private static final String SYSTEM_UI_PACKAGE = "com.android.systemui";
    private static final String ACCEPT_RESOURCE_ID = "android:id/button1";
    private static final String CANCEL_RESOURCE_ID = "android:id/button2";
    private static final String SHARE_TAB_TEST_TAG = "ShareTabOption";
    private static final Pattern MEDIA_PROJECTION_CONSENT_DIALOG =
            Pattern.compile(
                    SHARE_TAB_TEST_TAG
                            + "|"
                            + SYSTEM_UI_PACKAGE
                            + ":id/screen_share_permission_dialog");
    private static final String SHARE_APP_WINDOW_TEST_TAG = "ShareAppWindowOption";
    private static final String SHARE_ENTIRE_SCREEN_TEST_TAG = "ShareEntireScreenOption";
    private static final String SHARE_BUTTON_TEST_TAG = "ShareButton";

    // Builds from 24Q3 and earlier will have screen_share_mode_spinner, while builds from
    // 24Q4 onwards will have screen_share_mode_options, so need to check both options here
    private static final Pattern SCREEN_SHARE_OPTIONS_RES_PATTERN =
            Pattern.compile(SYSTEM_UI_PACKAGE + ":id/screen_share_mode_(options|spinner)");

    private final Context mContext = InstrumentationRegistry.getInstrumentation().getContext();
    private final UiDevice mDevice =
            UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    private static String sSingleAppString;

    public static class MediaProjectionActivity extends Activity {

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            // Avoid re-launching the intent to prevent duplicate logs (b/469848466).
            if (savedInstanceState != null) {
                return;
            }
            MediaProjectionManager service = getSystemService(MediaProjectionManager.class);
            startActivityForResult(service.createScreenCaptureIntent(), 0);
        }

        @Override
        protected void onActivityResult(int requestCode, int resultCode, Intent data) {
            if (resultCode == RESULT_OK && data != null) {
                Intent serviceIntent =
                        new Intent(this, MediaProjectionFgs.class)
                                .putExtra("resultCode", resultCode)
                                .putExtra("data", data);
                startForegroundService(serviceIntent);
            }
        }
    }

    public static class MediaProjectionFgs extends Service {
        private static final String CHANNEL_ID = "MediaProjectionFgs";

        @Override
        public void onCreate() {
            super.onCreate();
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(
                    new NotificationChannel(
                            CHANNEL_ID, CHANNEL_ID, NotificationManager.IMPORTANCE_LOW));
        }

        @Override
        public int onStartCommand(Intent intent, int flags, int startId) {
            startForeground(
                    1,
                    new Notification.Builder(this, CHANNEL_ID)
                            .setContentTitle("MediaProjection Test")
                            .setSmallIcon(android.R.drawable.ic_secure)
                            .build(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);

            int res = intent.getIntExtra("resultCode", 0);
            Intent data = intent.getParcelableExtra("data", Intent.class);
            if (res == Activity.RESULT_OK && data != null) {
                try {
                    MediaProjectionManager mpm = getSystemService(MediaProjectionManager.class);
                    android.media.projection.MediaProjection mp = mpm.getMediaProjection(res, data);
                    if (mp != null) {
                        Log.i(TAG, "MediaProjection established successfully");
                        // Keep session alive long enough for privacy indicator to show
                        SystemClock.sleep(INDICATOR_DURATION_MS);
                        mp.stop();
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error in FGS handshake", e);
                }
            }
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        @Override
        public IBinder onBind(Intent intent) {
            return null;
        }
    }

    @Rule
    public ActivityTestRule<MediaProjectionActivity> mActivityRule =
            new ActivityTestRule<>(MediaProjectionActivity.class, false, false);


    /** Get relevant text strings from SysUI Resources */
    @BeforeClass
    public static void setUp() throws PackageManager.NameNotFoundException {
        Resources sysUiResources;
        sysUiResources = InstrumentationRegistry.getInstrumentation().getContext()
                .getPackageManager().getResourcesForApplication(SYSTEM_UI_PACKAGE);

        final String singleAppResName = "screen_share_permission_dialog_option_single_app";

        int singleAppResId = sysUiResources.getIdentifier(
                singleAppResName, "string", SYSTEM_UI_PACKAGE);

        sSingleAppString = sysUiResources.getString(singleAppResId);
    }

    @After
    public void tearDown() {
        mActivityRule.finishActivity();
    }

    @Test
    public void testMediaProjectionPermissionDialogCancel() {
        assumeFalse(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH));

        mActivityRule.launchActivity(null);
        mDevice.waitForIdle();

        // Wait for either the new UI or the old UI to appear
        UiObject2 dialog =
                mDevice.wait(Until.findObject(By.res(MEDIA_PROJECTION_CONSENT_DIALOG)), TIMEOUT_MS);
        if (dialog == null) {
            Log.e(TAG, "Media projection consent dialog not found");
            return;
        }

        // Dismiss the dialog using the back gesture.
        mDevice.waitForIdle();
        mDevice.pressBack();
        mDevice.wait(Until.gone(By.res(MEDIA_PROJECTION_CONSENT_DIALOG)), TIMEOUT_MS);
    }

    @Test
    public void testMediaProjectionShowAppSelector() {
        assumeFalse(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH));

        mActivityRule.launchActivity(null);
        mDevice.waitForIdle();

        // Check for the new Large Screen UI (ShareTabOption)
        boolean isLargeScreenUi =
                mDevice.wait(Until.hasObject(By.res(SHARE_TAB_TEST_TAG)), TIMEOUT_MS);
        if (isLargeScreenUi) {
            Log.d(TAG, "Compose permission UI detected via testTag: " + SHARE_TAB_TEST_TAG);
            if (clickObjectWithRetry(SHARE_APP_WINDOW_TEST_TAG)) {
                Log.i(TAG, SHARE_APP_WINDOW_TEST_TAG + " selection confirmed. Success");
            } else {
                Log.e(TAG, SHARE_APP_WINDOW_TEST_TAG + " selection failed after retries.");
            }
            return;
        }

        // OEMs aren't guaranteed to support partial screenshare, so we only attempt
        // to reach the app selector if possible, and end the test prematurely if it isn't
        boolean hasModeSpinner = mDevice.hasObject(By.res(SCREEN_SHARE_OPTIONS_RES_PATTERN));
        if (!hasModeSpinner) {
            Log.i(TAG, "Unable to find a screen share mode spinner");
            return;
        }

        UiObject2 modeSpinner =
                mDevice.wait(
                        Until.findObject(By.res(SCREEN_SHARE_OPTIONS_RES_PATTERN)), TIMEOUT_MS);
        modeSpinner.click();

        boolean hasSingleAppOption = mDevice.hasObject(By.text(sSingleAppString));
        if (!hasSingleAppOption) {
            Log.i(TAG, "Unable to find single app option in spinner");
            return;
        }

        UiObject2 singleAppOption =
                mDevice.wait(Until.findObject(By.text(sSingleAppString)), TIMEOUT_MS);
        singleAppOption.click();

        // Go to app selector page
        UiObject2 consentDialog =
                mDevice.wait(Until.findObject(By.res(MEDIA_PROJECTION_CONSENT_DIALOG)), TIMEOUT_MS);
        if (consentDialog == null) {
            Log.e(TAG, "Media projection consent dialog not found");
            return;
        }
        UiObject2 startRecordingButton =
                consentDialog.scrollUntil(
                        Direction.DOWN, Until.findObject(By.res(ACCEPT_RESOURCE_ID)));
        startRecordingButton.click();
        mDevice.wait(Until.gone(By.res(MEDIA_PROJECTION_CONSENT_DIALOG)), TIMEOUT_MS);
    }

    @Test
    public void testMediaProjectionShowDisplaySelected() {
        assumeFalse(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH));

        mActivityRule.launchActivity(null);
        mDevice.waitForIdle();

        // Check for the new Large Screen UI (ShareTabOption)
        mDevice.wait(Until.hasObject(By.res(SHARE_TAB_TEST_TAG)), TIMEOUT_MS);

        Log.d(TAG, "Found " + SHARE_TAB_TEST_TAG + ", attempting selection.");
        if (clickObjectWithRetry(SHARE_ENTIRE_SCREEN_TEST_TAG)) {
            Log.i(TAG, SHARE_ENTIRE_SCREEN_TEST_TAG + " selection confirmed. Success");
        } else {
            Log.e(TAG, SHARE_ENTIRE_SCREEN_TEST_TAG + " selection failed after retries.");
        }
        mDevice.waitForIdle();
    }

    @Test
    public void testMediaProjectionAppContentApproved() {
        assumeFalse(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH));

        mActivityRule.launchActivity(null);
        mDevice.waitForIdle();

        // Check for the new Large Screen UI (ShareTabOption)
        boolean isLargeScreenUi =
                mDevice.wait(Until.hasObject(By.res(SHARE_TAB_TEST_TAG)), TIMEOUT_MS);
        if (isLargeScreenUi) {
            Log.d(TAG, "Compose permission UI detected via testTag: " + SHARE_TAB_TEST_TAG);
            // 1. Select the App Content tab
            if (!clickObjectWithRetry(SHARE_TAB_TEST_TAG)) {
                Log.e(TAG, SHARE_TAB_TEST_TAG + " selection failed after retries.");
                return;
            }

            // 2. Select an item and wait for the Share button to enable
            BySelector itemSelector = By.text("StatsdAtomApp Content 1");
            BySelector shareSelector = By.res(SHARE_BUTTON_TEST_TAG);

            boolean enabled = false;
            for (int i = 0; i < 3; i++) {
                UiObject2 item = mDevice.wait(Until.findObject(itemSelector), TIMEOUT_MS);
                if (item == null) continue;

                Log.d(TAG, "Clicking app content item, attempt " + i);
                item.click();
                mDevice.waitForIdle();

                // Check if Share button is enabled via fresh lookup
                UiObject2 share = mDevice.wait(Until.findObject(shareSelector), POLL_TIMEOUT_MS);
                if (share != null && share.isEnabled()) {
                    Log.i(TAG, "Successfully selected item and enabled Share button.");
                    share.click();
                    enabled = true;
                    break;
                }
            }

            if (enabled) {
                Log.i(TAG, "App content sharing approved. Success");
                // Wait for FGS handshake to complete
                SystemClock.sleep(HANDSHAKE_WAIT_MS);
            } else {
                Log.e(TAG, "Failed to select item or enable Share button.");
            }
        }
    }

    private boolean clickObjectWithRetry(String testTag) {
        BySelector selector = By.res(testTag);
        for (int i = 0; i < 3; i++) {
            UiObject2 object = mDevice.wait(Until.findObject(selector), TIMEOUT_MS);
            if (object == null) {
                Log.w(TAG, "clickObjectWithRetry: attempt=" + i + ", element not found.");
                continue;
            }

            if (object.isChecked() || object.isSelected()) {
                Log.d(TAG, "clickObjectWithRetry: already checked/selected.");
                return true;
            }

            Log.d(TAG, "clickObjectWithRetry: attempt=" + i + ", clicking.");
            object.click();
            mDevice.waitForIdle();

            // Explicitly wait for the property to change on a fresh object lookup
            for (int j = 0; j < 4; j++) {
                SystemClock.sleep(POLL_TIMEOUT_MS / 2);
                UiObject2 reFound = mDevice.findObject(selector);
                if (reFound != null && (reFound.isChecked() || reFound.isSelected())) {
                    Log.d(TAG, "clickObjectWithRetry: success.");
                    return true;
                }
            }
        }
        return false;
    }
}
