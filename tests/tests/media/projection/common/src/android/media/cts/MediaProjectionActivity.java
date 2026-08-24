/*
 * Copyright (C) 2009 The Android Open Source Project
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
package android.media.cts;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static org.junit.Assert.assertTrue;

import android.annotation.NonNull;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.NameNotFoundException;
import android.content.res.Resources;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.UiObjectNotFoundException;
import androidx.test.uiautomator.UiScrollable;
import androidx.test.uiautomator.UiSelector;
import androidx.test.uiautomator.Until;

import com.android.compatibility.common.util.UiAutomatorUtils2;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

// This is a partial copy of android.view.cts.surfacevalidator.CapturedActivity.
// Common code should be move in a shared library

/** Start this activity to retrieve a MediaProjection through waitForMediaProjection() */
public class MediaProjectionActivity extends Activity {
    private static final int PERMISSION_CODE = 1;
    private static final int PERMISSION_DIALOG_WAIT_MS = 2000;
    private static final int TIMEOUT_MS = 10000;
    private static final String TAG = "MediaProjectionActivity";
    private static final String SYSTEM_UI_PACKAGE = "com.android.systemui";
    private static final String SYSTEM_UI_PACKAGE_WEAR =
            "com.google.android.apps.wearable.systemui";

    // Builds from 24Q3 and earlier will have screen_share_mode_spinner, while builds from
    // 24Q4 onwards will have screen_share_mode_options, so need to check both options here
    private static final String SCREEN_SHARE_OPTIONS_REGEX =
            String.format(
                    "(%s|%s):id/screen_share_mode_(options|spinner)",
                    SYSTEM_UI_PACKAGE, SYSTEM_UI_PACKAGE_WEAR);

    // Extra used to specify a foreground service to use for the MediaProjection session.
    // If unset MediaProjection will default to the LocalMediaProjectionService implementation.
    public static final String EXTRA_FOREGROUND_SERVICE_CLASS = "extra_foreground_service_class";
    public static final String EXTRA_MP_CONFIG = "extra_mp_config";
    public static final String EXTRA_LAUNCH_COOKIE = "extra_launch_cookie";
    public static final String EXTRA_SKIP_CONSENT = "extra_skip_consent";
    public static final String ACCEPT_RESOURCE_ID = "android:id/button1";
    public static final String CANCEL_RESOURCE_ID = "android:id/button2";
    public static final Pattern SCREEN_SHARE_OPTIONS_RES_PATTERN =
            Pattern.compile(SCREEN_SHARE_OPTIONS_REGEX);
    public static final String ENTIRE_SCREEN_STRING_RES_NAME =
            "screen_share_permission_dialog_option_entire_screen";
    public static final String SINGLE_APP_STRING_RES_NAME =
            "screen_share_permission_dialog_option_single_app";
    public static final String CONNECTED_DISPLAY_STRING_RES_NAME =
            "screen_share_permission_dialog_option_text_entire_screen_for_display";

    public static final String SHARE_TAB_TEST_TAG = "ShareTabOption";
    public static final String SHARE_APP_WINDOW_TEST_TAG = "ShareAppWindowOption";
    public static final String SHARE_ENTIRE_SCREEN_TEST_TAG = "ShareEntireScreenOption";
    public static final String SHARE_BUTTON_TEST_TAG = "ShareButton";
    public static final String SHARE_CONTENT_LIST_TEST_TAG = "ShareContentList";

    private static final String KEY_RESULT_CODE = "result_code";
    private static final String KEY_RESULT_DATA = "result_data";
    private static final String KEY_SKIP_CONSENT = "skip_consent";

    private boolean mSkipConsent = false;
    private boolean mHandleActivityResult = false;

    private MediaProjectionManager mProjectionManager;
    private MediaProjection mMediaProjection;
    private CountDownLatch mCountDownLatch;
    private boolean mProjectionServiceBound;

    private int mResultCode;
    private Intent mResultData;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // UI automator need the screen ON in dismissPermissionDialog()
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        mProjectionManager = getSystemService(MediaProjectionManager.class);

        mSkipConsent = getIntent().hasExtra(EXTRA_SKIP_CONSENT);
        if (mSkipConsent) {
            mHandleActivityResult = true;
        }

        if (savedInstanceState != null) {
            mResultCode = savedInstanceState.getInt(KEY_RESULT_CODE, 0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                mResultData = savedInstanceState.getParcelable(KEY_RESULT_DATA, Intent.class);
            } else {
                mResultData = savedInstanceState.getParcelable(KEY_RESULT_DATA);
            }
            mSkipConsent = savedInstanceState.getBoolean(KEY_SKIP_CONSENT, mSkipConsent);
            mCountDownLatch = new CountDownLatch(mResultData != null ? 0 : 1);
            return;
        }

        mCountDownLatch = new CountDownLatch(1);
        startActivityForResult(createRequestIntent(), PERMISSION_CODE);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_RESULT_CODE, mResultCode);
        outState.putParcelable(KEY_RESULT_DATA, mResultData);
        outState.putBoolean(KEY_SKIP_CONSENT, mSkipConsent);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mProjectionServiceBound) {
            mProjectionServiceBound = false;
        }
    }

    protected Intent getScreenCaptureIntent() {
        return mProjectionManager.createScreenCaptureIntent();
    }

    private Intent createRequestIntent() {
        if (getIntent().hasExtra(EXTRA_MP_CONFIG)) {
            MediaProjectionConfig config =
                    getIntent().getParcelableExtra(EXTRA_MP_CONFIG, MediaProjectionConfig.class);
            return mProjectionManager.createScreenCaptureIntent(config);
        }
        if (getIntent().hasExtra(EXTRA_LAUNCH_COOKIE)) {
            ActivityOptions.LaunchCookie launchCookie =
                    getIntent()
                            .getParcelableExtra(
                                    EXTRA_LAUNCH_COOKIE, ActivityOptions.LaunchCookie.class);
            return mProjectionManager.createScreenCaptureIntent(launchCookie);
        }

        return mProjectionManager.createScreenCaptureIntent();
    }

    /**
     * Request to start a foreground service with type "mediaProjection", it's free to run in either
     * the same process or a different process in the package; passing a messenger object to send
     * signal back when the foreground service is up.
     */
    public MediaProjection startMediaProjection() throws InterruptedException, TimeoutException {
        CountDownLatch latch = new CountDownLatch(1);
        ForegroundServiceUtil.requestStartForegroundService(
                this,
                getForegroundServiceComponentName(),
                () -> {
                    createMediaProjection();
                    latch.countDown();
                },
                null);

        if (!latch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            throw new TimeoutException("Timed out starting MediaProjection");
        }
        return mMediaProjection;
    }

    /**
     * @return the Intent result from navigating the consent dialogs
     */
    public Intent getResultData() {
        return mResultData;
    }

    /**
     * @return The component name of the foreground service for this test.
     */
    private ComponentName getForegroundServiceComponentName() {
        if (getIntent().hasExtra(EXTRA_FOREGROUND_SERVICE_CLASS)) {
            String fgsClass = getIntent().getStringExtra(EXTRA_FOREGROUND_SERVICE_CLASS);
            return new ComponentName(this, fgsClass);
        }

        return new ComponentName(this, android.media.cts.LocalMediaProjectionService.class);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        // Only handle onActivityResult if the caller actually tries to start
        Log.d(TAG, "onActivityResult mHandleActivityResult=" + mHandleActivityResult);
        if (!mHandleActivityResult) {
            return;
        }

        IllegalStateException exception = null;
        if (requestCode != PERMISSION_CODE) {
            exception = new IllegalStateException("Unknown request code: " + requestCode);
        }
        if (resultCode != RESULT_OK) {
            exception = new IllegalStateException("User denied screen sharing permission");
        }

        if (exception != null) {
            Log.e(TAG, exception.getMessage(), exception);
        }
        mResultCode = resultCode;
        mResultData = data;
        mCountDownLatch.countDown();
    }

    private void createMediaProjection() {
        mMediaProjection = mProjectionManager.getMediaProjection(mResultCode, mResultData);
        finish();
    }

    /** Perform the steps required to pass the MediaProjection consent flow */
    public void performMediaProjectionConsent(String displayName, String... targetTags)
            throws InterruptedException {
        if (mSkipConsent) {
            // When consent is bypassed via shell permissions, SystemUI never displays a dialog.
            // Wait directly for onActivityResult delivery.
            assertTrue(
                    "Timed out waiting for bypassed MediaProjection result",
                    mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
            return;
        }

        mHandleActivityResult = true;
        final int retryCount = 5;
        int count = 0;
        UiDevice uiDevice = UiDevice.getInstance(getInstrumentation());

        // Sometimes system decides to rotate the permission activity to another orientation
        // right after showing it. This results in: uiautomation thinks that accept button appears,
        // we successfully click it in terms of uiautomation, but nothing happens,
        // because permission activity is already recreated.
        // Thus, we try to click that button multiple times.
        do {
            assertTrue("Can't get the permission", count <= retryCount);
            dismissPermissionDialog(this, uiDevice, displayName, targetTags);
            count++;
        } while (!mCountDownLatch.await(TIMEOUT_MS, TimeUnit.MILLISECONDS));
    }

    /** The permission dialog will be auto-opened by the activity - find it and accept */
    private static void dismissPermissionDialog(
            Context context,
            UiDevice uiDevice,
            @Nullable String displayName,
            String... targetTags) {
        uiDevice.waitForIdle();

        boolean isWatch =
                context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH);
        String systemUiPackage = isWatch ? SYSTEM_UI_PACKAGE_WEAR : SYSTEM_UI_PACKAGE;

        // Ensure the permission dialog window has appeared before querying child elements
        uiDevice.wait(Until.hasObject(By.pkg(systemUiPackage)), PERMISSION_DIALOG_WAIT_MS);

        BySelector shareTabSelector = By.res(SHARE_TAB_TEST_TAG);
        BySelector shareAppSelector = By.res(SHARE_APP_WINDOW_TEST_TAG);
        BySelector shareEntireSelector = By.res(SHARE_ENTIRE_SCREEN_TEST_TAG);

        boolean isNewUiPresent =
                uiDevice.wait(Until.hasObject(shareTabSelector), PERMISSION_DIALOG_WAIT_MS)
                        || uiDevice.wait(
                                Until.hasObject(shareAppSelector), PERMISSION_DIALOG_WAIT_MS)
                        || uiDevice.wait(
                                Until.hasObject(shareEntireSelector), PERMISSION_DIALOG_WAIT_MS);

        if (isNewUiPresent) {
            Log.d(TAG, "Compose permission UI detected.");
            dismissNewComposePermissionDialog(uiDevice, displayName, targetTags);
        } else {
            Log.d(TAG, "Old AlertDialog permission UI detected.");
            String optionString =
                    displayName != null
                            ? getResourceString(
                                    context, CONNECTED_DISPLAY_STRING_RES_NAME, displayName)
                            : getResourceString(context, ENTIRE_SCREEN_STRING_RES_NAME);
            dismissOldAlertDialog(uiDevice, optionString);
        }
    }

    private static void dismissNewComposePermissionDialog(
            UiDevice uiDevice, @Nullable String displayName, String... targetTags) {
        UiObject2 shareButton =
                findAndEnableNewShareButton(
                        uiDevice, displayName, PERMISSION_DIALOG_WAIT_MS, targetTags);
        if (shareButton == null) {
            Log.e(
                    TAG,
                    "Could not find Compose Share button with testTag: " + SHARE_BUTTON_TEST_TAG);
            return;
        }

        // Wait for the button to be enabled after the target selection.
        boolean enabled = shareButton.wait(Until.enabled(true), PERMISSION_DIALOG_WAIT_MS);
        if (enabled) {
            shareButton.click();
            Log.d(TAG, "Clicked enabled Compose Share button.");
            uiDevice.wait(Until.gone(By.res(SHARE_TAB_TEST_TAG)), PERMISSION_DIALOG_WAIT_MS);
        } else {
            Log.e(
                    TAG,
                    "The 'Share' button did not become enabled after attempting to select a"
                            + " target. The test will likely fail.");
        }
    }

    /**
     * Navigates to the requested sharing modes and enables the "Share" button.
     *
     * <p>This involves clicking through the requested tabs (e.g. for toggle testing) and then
     * selecting a target from the list to enable the share button.
     *
     * @param uiDevice The {@link UiDevice} instance to use.
     * @param displayName The name of the item to select. If {@code null}, any item with text or the
     *     first clickable element will be selected.
     * @param timeoutMs The timeout in milliseconds to wait for UI elements.
     * @param targetTags The sequence of tab tags to click. If null or empty, defaults to "Entire
     *     Screen".
     * @return The "Share" button as a {@link UiObject2}, or {@code null} if not found.
     */
    @Nullable
    public static UiObject2 findAndEnableNewShareButton(
            UiDevice uiDevice, @Nullable String displayName, int timeoutMs, String... targetTags) {
        // If targetTags is null or empty, default to SHARE_ENTIRE_SCREEN_TEST_TAG
        String[] tags =
                (targetTags != null && targetTags.length > 0)
                        ? targetTags
                        : new String[] {SHARE_ENTIRE_SCREEN_TEST_TAG};

        // Click through all requested tags (e.g. for toggle testing)
        for (String tag : tags) {
            UiObject2 tab = uiDevice.wait(Until.findObject(By.res(tag)), timeoutMs);
            if (tab == null) {
                Log.e(TAG, "Could not find tab with testTag: " + tag);
                continue;
            }
            Log.d(TAG, "Clicking tab with testTag: " + tag);
            tab.click();
            uiDevice.waitForIdle();
        }

        UiObject2 contentList =
                uiDevice.wait(Until.findObject(By.res(SHARE_CONTENT_LIST_TEST_TAG)), timeoutMs);

        if (contentList == null) {
            Log.e(TAG, "Could not find content list with testTag: " + SHARE_CONTENT_LIST_TEST_TAG);
            return null;
        }

        Log.d(TAG, "Found content list with testTag: " + SHARE_CONTENT_LIST_TEST_TAG);
        UiObject2 itemToClick = null;

        // 1. Attempt specific search by name if provided.
        if (displayName != null) {
            itemToClick = contentList.findObject(By.textContains(displayName));
        }

        // 2. If name search failed or was skipped, try to find any item that has text.
        if (itemToClick == null) {
            itemToClick = contentList.findObject(By.text(Pattern.compile(".+")));
        }

        // 3. Fallback to first clickable if all else fails.
        if (itemToClick == null) {
            itemToClick = contentList.findObject(By.clickable(true));
        }

        // Final safety check.
        if (itemToClick == null) {
            Log.e(TAG, "No clickable items found in content list.");
            return null;
        }

        String itemText = itemToClick.getText();
        Log.d(TAG, "Clicking item: " + (itemText != null ? itemText : "no-text-node"));
        itemToClick.click();

        uiDevice.waitForIdle();
        // Find and return the "Share" button, which should now be enabled.
        return uiDevice.wait(Until.findObject(By.res(SHARE_BUTTON_TEST_TAG)), timeoutMs);
    }

    private static void dismissOldAlertDialog(UiDevice uiDevice, @Nullable String optionString) {
        if (optionString != null) {
            if (!selectScreenOption(uiDevice, optionString)) {
                Log.e(TAG, "Couldn't select screen option: " + optionString);
            }
        }
        pressStartRecording(uiDevice);
    }

    @Nullable
    private static UiObject2 findUiObject(
            UiDevice uiDevice, BySelector selector, UiSelector uiSelector) {
        // Check if the View can be found on the current screen.
        UiObject2 obj = waitForObject(uiDevice, selector);

        // If the View is not found on the current screen. Try scrolling around to find it.
        if (obj == null) {
            Log.w(TAG, "Couldn't find " + selector + ", now scrolling to find it.");
            try {
                obj = UiAutomatorUtils2.waitFindObjectOrNull(selector, PERMISSION_DIALOG_WAIT_MS);
            } catch (UiObjectNotFoundException e) {
                Log.e(TAG, "Error in looking for " + selector, e);
            }
        }
        if (obj == null) {
            scrollToGivenResource(uiSelector);
            obj = waitForObject(uiDevice, selector);
        }

        if (obj == null) {
            Log.e(TAG, "Unable to find " + selector);
        }

        return obj;
    }

    private static boolean selectScreenOption(UiDevice uiDevice, String optionString) {
        UiObject2 optionSelector =
                findUiObject(
                        uiDevice,
                        By.res(SCREEN_SHARE_OPTIONS_RES_PATTERN),
                        new UiSelector().resourceIdMatches(SCREEN_SHARE_OPTIONS_REGEX));
        if (optionSelector == null) {
            Log.e(
                    TAG,
                    "Couldn't find option selector to select projection mode, "
                            + "even after scrolling");
            return false;
        }
        optionSelector.click();

        uiDevice.waitForWindowUpdate(null, PERMISSION_DIALOG_WAIT_MS);
        UiObject2 optionItem = waitForObject(uiDevice, By.text(optionString));
        if (optionItem == null) {
            try {
                optionItem =
                        UiAutomatorUtils2.waitFindObjectOrNull(
                                By.text(optionString), PERMISSION_DIALOG_WAIT_MS);
            } catch (UiObjectNotFoundException e) {
                Log.e(TAG, "Error looking for optionItem: " + optionString, e);
            }
        }
        if (optionItem == null) {
            Log.e(TAG, "Couldn't find entire screen option: " + optionString);
            uiDevice.pressBack();
            return false;
        }
        optionItem.click();
        return true;
    }

    /** Returns the string for the drop down option to capture the entire screen. */
    @Nullable
    public static String getResourceString(
            @NonNull Context context, String resName, Object... args) {
        boolean isWatch =
                context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH);
        String systemUiPackage = isWatch ? SYSTEM_UI_PACKAGE_WEAR : SYSTEM_UI_PACKAGE;
        return getResourceString(context, systemUiPackage, resName, args);
    }

    @Nullable
    private static String getResourceString(
            Context context, String packageName, String resName, Object[] args) {
        Resources sysUiResources;
        try {
            sysUiResources = context.getPackageManager().getResourcesForApplication(packageName);
        } catch (NameNotFoundException e) {
            return null;
        }
        int resourceId =
                sysUiResources.getIdentifier(resName, /* defType= */ "string", packageName);
        if (resourceId == 0) {
            // Resource id not found
            return null;
        }
        return sysUiResources.getString(resourceId, args);
    }

    private static void pressStartRecording(UiDevice uiDevice) {
        // May need to scroll down to the start button on small screen devices.
        UiObject2 startRecordingButton =
                findUiObject(
                        uiDevice,
                        By.res(ACCEPT_RESOURCE_ID),
                        new UiSelector().resourceId(ACCEPT_RESOURCE_ID));
        if (startRecordingButton != null) {
            startRecordingButton.click();
        }
    }

    /** When testing on a small screen device, scrolls to a given UI element. */
    private static void scrollToGivenResource(UiSelector uiSelector) {
        // Scroll down the dialog; on a device with a small screen the elements may not be visible.
        final UiScrollable scrollable = new UiScrollable(new UiSelector().scrollable(true));
        try {
            if (!scrollable.scrollIntoView(uiSelector)) {
                Log.e(TAG, "Didn't find " + uiSelector + " when scrolling");
                return;
            }
            Log.d(TAG, "We finished scrolling down to the ui element " + uiSelector);
        } catch (UiObjectNotFoundException e) {
            Log.d(TAG, "There was no scrolling (UI may not be scrollable");
        }
    }

    private static UiObject2 waitForObject(UiDevice uiDevice, BySelector selector) {
        return uiDevice.wait(Until.findObject(selector), PERMISSION_DIALOG_WAIT_MS);
    }

    /** Returns true if the MediaProjection permission dialog is using the new Compose UI. */
    public static boolean isComposeUI(UiDevice device) {
        boolean rroEnabled = false;
        try {
            final Context testContext = getInstrumentation().getContext();
            final Context systemUiContext =
                    testContext.createPackageContext("com.android.systemui", 0);
            final Resources systemUiResources = systemUiContext.getResources();
            final int resId =
                    systemUiResources.getIdentifier(
                            "config_enableLargeScreenScreencapture",
                            "bool",
                            "com.android.systemui");

            if (resId != 0) {
                rroEnabled = systemUiResources.getBoolean(resId);
            } else {
                Log.w(
                        TAG,
                        "Could not find resource 'config_enableLargeScreenScreencapture'. "
                                + "Assuming false.");
            }
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "Could not create context for SystemUI package. Assuming false.", e);
        }
        return rroEnabled;
    }

    @Override
    protected void onResume() {
        Log.i(TAG, "onResume");
        super.onResume();
    }

    @Override
    protected void onPause() {
        Log.i(TAG, "onPause");
        super.onPause();
    }

    /** Returns true if the requested tab is present in the Compose UI. */
    public static boolean hasTab(UiDevice uiDevice, String testTag) {
        return uiDevice.wait(Until.hasObject(By.res(testTag)), PERMISSION_DIALOG_WAIT_MS);
    }
}
