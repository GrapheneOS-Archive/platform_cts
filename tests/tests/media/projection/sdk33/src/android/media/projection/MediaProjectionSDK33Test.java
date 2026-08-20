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
package android.media.projection;

import static android.app.Activity.RESULT_OK;
import static android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR;
import static android.media.cts.MediaProjectionActivity.ACCEPT_RESOURCE_ID;
import static android.media.cts.MediaProjectionActivity.CANCEL_RESOURCE_ID;
import static android.media.cts.MediaProjectionActivity.ENTIRE_SCREEN_STRING_RES_NAME;
import static android.media.cts.MediaProjectionActivity.SCREEN_SHARE_OPTIONS_RES_PATTERN;
import static android.media.cts.MediaProjectionActivity.getResourceString;
import static android.media.cts.MultiDisplayUtil.assumeDeviceHasOnlyOnePhysicalDisplay;
import static android.server.wm.BuildUtils.HW_TIMEOUT_MULTIPLIER;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.hardware.display.VirtualDisplay;
import android.media.ImageReader;
import android.media.cts.MediaProjectionActivity;
import android.media.cts.MediaProjectionRule;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.UiObjectNotFoundException;
import androidx.test.uiautomator.UiScrollable;
import androidx.test.uiautomator.UiSelector;
import androidx.test.uiautomator.Until;

import com.android.compatibility.common.util.ApiTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Test {@link MediaProjection} detecting when the consent token is re-used by an app with target
 * SDK below U. The platform should re-show the consent dialog and not start capturing until the
 * user has reviewed the dialog.
 * <p>
 * See MediaProjectionTest for general functional tests.
 * <p>
 * Run with:
 * atest CtsMediaProjectionSDK33TestCases:MediaProjectionSDK33Test
 */
public class MediaProjectionSDK33Test {
    private static final String TAG = "MediaProjectionSDK33Test";

    private static final int RECORDING_WIDTH = 500;
    private static final int RECORDING_HEIGHT = 700;
    private static final int RECORDING_DENSITY = 200;
    private static final int MAX_IMAGES = 20;

    @Rule public MediaProjectionRule mMediaProjectionRule = new MediaProjectionRule();

    private ImageReader mSecondImageReader;
    private VirtualDisplay mSecondVirtualDisplay;
    private UiDevice mUiDevice;

    private final MediaProjection.Callback mSecondCallback = new MediaProjection.Callback() {
        @Override
        public void onStop() {
            cleanupImageReader(mSecondImageReader);
            cleanupVirtualDisplay(mSecondVirtualDisplay);
        }
    };
    private Context mContext;
    private int mTimeoutMs;


    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        mUiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        assumeDeviceHasOnlyOnePhysicalDisplay(mContext);
        mTimeoutMs = 1000 * HW_TIMEOUT_MULTIPLIER;
        mMediaProjectionRule.enableConsentFlow();
    }

    @After
    public void cleanup() {
        mUiDevice.pressHome();
    }

    /**
     * Test that an app re-using the user's consent token is prevented, by the platform re-showing
     * the permission dialog.
     * <p>
     * The user's consent token is bundled in the result Intent returned after the user navigates
     * the consent dialogs. An app may cache this Intent & pass it to
     * MediaProjectionManager#getMediaProjection multiple times to get different
     * MediaProjection instances tied to the same consent token.
     * <p>
     * During the second capture, the app should not receive any buffers until the user reviews the
     * re-shown permission dialog.
     */
    @ApiTest(apis = "android.media.projection.MediaProjection#createVirtualDisplay")
    @Test
    public void testCreateVirtualDisplay_reusedResultData_reshowsPermissionDialog()
            throws Exception {
        assumeFalse(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH));

        // Navigate the dialog and retrieve the first projection instance.
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();
        assertNotNull(
                "MediaProjection should be a non-null object if projection started "
                        + "successfully",
                mediaProjection);

        // Re-use the result data to retrieve a new media projection instance.
        Intent resultWithConsent = mMediaProjectionRule.getActivity().getResultData();
        final MediaProjection anotherProjection =
                mMediaProjectionRule
                        .getMediaProjectionManager()
                        .getMediaProjection(RESULT_OK, resultWithConsent);
        assertNotNull("MediaProjection should be a non-null object if projection started "
                + "successfully", anotherProjection);

        // Prepare latches to validate that nothing is captured before the user reviews the second
        // permission dialog.
        final CountDownLatch firstBufferLatch = new CountDownLatch(1);
        final CountDownLatch dismissPermissionDialogLatch = new CountDownLatch(1);

        // Prepare for capturing a single buffer from the entire screen.
        anotherProjection.registerCallback(mSecondCallback, new Handler(Looper.getMainLooper()));
        mSecondImageReader =
                ImageReader.newInstance(
                        RECORDING_WIDTH,
                        RECORDING_HEIGHT,
                        PixelFormat.RGBA_8888,
                        /* maxImages= */ 1);
        mSecondImageReader.setOnImageAvailableListener(
                (ImageReader imageReader) -> firstBufferLatch.countDown(),
                new Handler(Looper.getMainLooper()));

        // The permission dialog should be launched again when trying to start capture on the second
        // projection.
        mSecondVirtualDisplay =
                anotherProjection.createVirtualDisplay(
                        TAG + "VirtualDisplay",
                        RECORDING_WIDTH,
                        RECORDING_HEIGHT,
                        RECORDING_DENSITY,
                        VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        mSecondImageReader.getSurface(),
                        /* VirtualDisplay.Callback= */ null,
                        new Handler(Looper.getMainLooper()));

        // Find the confirmation button on the re-shown permission dialog.
        final UiObject2 confirmationButton = findConfirmationButton();
        if (confirmationButton == null) {
            Log.e(TAG, "Couldn't find confirmation button, something is really wrong");
        } else {
            Log.d(TAG, "Found confirmation button after reshowing the permission dialog, clicked.");
            // No image buffers should have arrived before we dismiss the dialog.
            assertThat(firstBufferLatch.getCount()).isEqualTo(1);
            dismissPermissionDialogLatch.countDown();
            confirmationButton.click();
        }

        // Validate that the permission dialog is dismissed before the first screenshot arrives.
        assertTrue("Could not dismiss the second permission dialog in " + mTimeoutMs + "ms",
                dismissPermissionDialogLatch.await(mTimeoutMs, TimeUnit.MILLISECONDS));
        assertTrue("No buffers arrived from a screen capture after " + mTimeoutMs
                + " ms", firstBufferLatch.await(mTimeoutMs, TimeUnit.MILLISECONDS));
    }

    /**
     * Test that an app re-using the user's consent token is prevented, by the platform re-showing
     * the permission dialog.
     * <p>
     * The user's consent token is bundled within MediaProjection. An app may try to capture
     * multiple times without re-showing the permission dialog by invoking
     * MediaProjection#createVirtualDisplay more than once on the same MediaProjection instance.
     */
    @ApiTest(apis = "android.media.projection.MediaProjection#createVirtualDisplay")
    @Test
    public void testCreateVirtualDisplay_reusedMediaProjection_reshowPermissionDialog()
            throws Exception {
        assumeFalse(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH));

        // Start capture once.
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();
        mMediaProjectionRule.createVirtualDisplay();

        // Prepare latches to validate that nothing is captured before the user reviews the second
        // permission dialog.
        final CountDownLatch firstBufferLatch = new CountDownLatch(1);
        final CountDownLatch dismissPermissionDialogLatch = new CountDownLatch(1);

        // Now try to capture again on the same mMediaProjection instance; this should re-show the
        // permission dialog.
        // Prepare for capturing a single buffer from the entire screen.
        mediaProjection.registerCallback(mSecondCallback, new Handler(Looper.getMainLooper()));
        mSecondImageReader = ImageReader.newInstance(RECORDING_WIDTH, RECORDING_HEIGHT,
                PixelFormat.RGBA_8888, MAX_IMAGES);
        mSecondImageReader.setOnImageAvailableListener((ImageReader imageReader) ->
                firstBufferLatch.countDown(), new Handler(Looper.getMainLooper()));
        mSecondVirtualDisplay =
                mediaProjection.createVirtualDisplay(
                        TAG + "VirtualDisplay",
                        RECORDING_WIDTH,
                        RECORDING_HEIGHT,
                        RECORDING_DENSITY,
                        VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        mSecondImageReader.getSurface(),
                        /* VirtualDisplay.Callback= */ null,
                        new Handler(Looper.getMainLooper()));

        // Find the confirmation button on the re-shown permission dialog.
        final UiObject2 confirmationButton = findConfirmationButton();
        if (confirmationButton == null) {
            Log.e(TAG, "Couldn't find confirmation button, something is really wrong");
        } else {
            Log.d(TAG, "Found confirmation button after reshowing the permission dialog, clicked.");
            // No image buffers should have arrived before we dismiss the dialog.
            assertThat(firstBufferLatch.getCount()).isEqualTo(1);
            dismissPermissionDialogLatch.countDown();
            confirmationButton.click();
            mUiDevice.pressHome();
        }

        // Validate that the permission dialog is dismissed before the first screenshot arrives.
        assertTrue("Could not dismiss the second permission dialog in " + mTimeoutMs + "ms",
                dismissPermissionDialogLatch.await(mTimeoutMs, TimeUnit.MILLISECONDS));
        assertTrue("No buffers arrived from a screen capture after " + mTimeoutMs
                + " ms", firstBufferLatch.await(mTimeoutMs, TimeUnit.MILLISECONDS));
    }

    /**
     * Test that an app re-using the user's consent token is stopped when the user cancels the
     * re-shown permission dialog.
     */
    @ApiTest(apis = "android.media.projection.MediaProjection#createVirtualDisplay")
    @Test
    public void testCreateVirtualDisplay_reusedResultData_cancelPermissionDialog()
            throws Exception {
        assumeFalse(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH));

        // Navigate the dialog and retrieve the first projection instance.
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();
        assertNotNull(
                "MediaProjection should be a non-null object if projection started "
                        + "successfully",
                mediaProjection);

        // Re-use the result data to retrieve a new media projection instance.
        Intent resultWithConsent = mMediaProjectionRule.getActivity().getResultData();
        final MediaProjection anotherProjection =
                mMediaProjectionRule
                        .getMediaProjectionManager()
                        .getMediaProjection(RESULT_OK, resultWithConsent);
        assertNotNull(
                "MediaProjection should be a non-null object if projection started "
                        + "successfully",
                anotherProjection);

        // Prepare latches to validate that nothing is captured before the user reviews the second
        // permission dialog.
        final CountDownLatch firstBufferLatch = new CountDownLatch(1);
        final CountDownLatch onStopLatch = new CountDownLatch(1);

        // Prepare for capturing a single buffer from the entire screen.
        final MediaProjection.Callback testCallback =
                new MediaProjection.Callback() {
                    @Override
                    public void onStop() {
                        onStopLatch.countDown();
                        cleanupImageReader(mSecondImageReader);
                        cleanupVirtualDisplay(mSecondVirtualDisplay);
                    }
                };
        mediaProjection.registerCallback(testCallback, new Handler(Looper.getMainLooper()));
        anotherProjection.registerCallback(testCallback, new Handler(Looper.getMainLooper()));

        mSecondImageReader =
                ImageReader.newInstance(
                        RECORDING_WIDTH,
                        RECORDING_HEIGHT,
                        PixelFormat.RGBA_8888,
                        /* maxImages= */ 1);
        mSecondImageReader.setOnImageAvailableListener(
                (ImageReader imageReader) -> firstBufferLatch.countDown(),
                new Handler(Looper.getMainLooper()));

        // The permission dialog should be launched again when trying to start capture on the second
        // projection.
        mSecondVirtualDisplay =
                anotherProjection.createVirtualDisplay(
                        TAG + "VirtualDisplay",
                        RECORDING_WIDTH,
                        RECORDING_HEIGHT,
                        RECORDING_DENSITY,
                        VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        mSecondImageReader.getSurface(),
                        /* VirtualDisplay.Callback= */ null,
                        new Handler(Looper.getMainLooper()));

        // Find the cancel button on the re-shown permission dialog.
        final UiObject2 cancelButton = findCancelButton();
        assertNotNull(
                "Cancel button should be present on the re-shown permission dialog", cancelButton);

        // No image buffers should have arrived before we dismiss the dialog.
        assertThat(firstBufferLatch.getCount()).isEqualTo(1);
        cancelButton.click();

        // Validate that onStop is called after the user cancels the permission dialog.
        assertTrue(
                "onStop callback was not called after cancelling permission dialog",
                onStopLatch.await(5L * mTimeoutMs, TimeUnit.MILLISECONDS));

        // Validate that no buffers arrived.
        assertThat(firstBufferLatch.getCount()).isEqualTo(1);
    }

    /**
     * Test that an app re-using the user's consent token by invoking createVirtualDisplay more than
     * once on the same MediaProjection instance is stopped when the user cancels the re-shown
     * permission dialog.
     */
    @ApiTest(apis = "android.media.projection.MediaProjection#createVirtualDisplay")
    @Test
    public void testCreateVirtualDisplay_reusedMediaProjection_cancelPermissionDialog()
            throws Exception {
        assumeFalse(mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH));

        // Start capture once.
        MediaProjection mediaProjection = mMediaProjectionRule.startMediaProjection();
        mMediaProjectionRule.createVirtualDisplay();

        // Prepare latches to validate that nothing is captured before the user reviews the second
        // permission dialog.
        final CountDownLatch firstBufferLatch = new CountDownLatch(1);
        final CountDownLatch onStopLatch = new CountDownLatch(1);

        // Now try to capture again on the same mMediaProjection instance; this should re-show the
        // permission dialog.
        // Prepare for capturing a single buffer from the entire screen.
        mediaProjection.registerCallback(
                new MediaProjection.Callback() {
                    @Override
                    public void onStop() {
                        onStopLatch.countDown();
                        cleanupImageReader(mSecondImageReader);
                        cleanupVirtualDisplay(mSecondVirtualDisplay);
                    }
                },
                new Handler(Looper.getMainLooper()));

        mSecondImageReader =
                ImageReader.newInstance(
                        RECORDING_WIDTH,
                        RECORDING_HEIGHT,
                        PixelFormat.RGBA_8888,
                        /* maxImages= */ 1);
        mSecondImageReader.setOnImageAvailableListener(
                (ImageReader imageReader) -> firstBufferLatch.countDown(),
                new Handler(Looper.getMainLooper()));

        mSecondVirtualDisplay =
                mediaProjection.createVirtualDisplay(
                        TAG + "VirtualDisplay",
                        RECORDING_WIDTH,
                        RECORDING_HEIGHT,
                        RECORDING_DENSITY,
                        VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        mSecondImageReader.getSurface(),
                        /* VirtualDisplay.Callback= */ null,
                        new Handler(Looper.getMainLooper()));

        // Find the cancel button on the re-shown permission dialog.
        final UiObject2 cancelButton = findCancelButton();
        assertNotNull(
                "Cancel button should be present on the re-shown permission dialog", cancelButton);

        // No image buffers should have arrived before we dismiss the dialog.
        assertThat(firstBufferLatch.getCount()).isEqualTo(1);
        cancelButton.click();

        // Validate that onStop is called after the user cancels the permission dialog.
        assertTrue(
                "onStop callback was not called after cancelling permission dialog",
                onStopLatch.await(5L * mTimeoutMs, TimeUnit.MILLISECONDS));

        // Validate that no buffers arrived.
        assertThat(firstBufferLatch.getCount()).isEqualTo(1);
    }

    private static void cleanupImageReader(ImageReader imageReader) {
        if (imageReader != null) {
            imageReader.close();
            imageReader = null;
        }
    }

    private static void cleanupVirtualDisplay(VirtualDisplay virtualDisplay) {
        if (virtualDisplay != null) {
            final Surface surface = virtualDisplay.getSurface();
            if (surface != null) {
                surface.release();
            }
            virtualDisplay.release();
        }
    }

    /**
     * Finds the confirmation button on the permission dialog, handling both old and new UIs.
     *
     * @return The confirmation button (`UiObject2`), or `null` if not found.
     */
    private UiObject2 findConfirmationButton() {
        mUiDevice.waitForIdle();
        boolean isComposeUI = MediaProjectionActivity.isComposeUI(mUiDevice);
        if (isComposeUI) {
            return MediaProjectionActivity.findAndEnableNewShareButton(
                    mUiDevice, /* displayName= */ null, mTimeoutMs);
        }
        final boolean isWatch =
                mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH);
        if (!isWatch) {
            String entireScreenString = getResourceString(mContext, ENTIRE_SCREEN_STRING_RES_NAME);
            // if not testing on a watch device, then we need to select the entire screen option
            // (if available) before pressing "Start recording" button.
            if (entireScreenString != null && !selectEntireScreenOption(entireScreenString)) {
                Log.e(TAG, "Couldn't select entire screen option");
            }
        }

        if (isWatch) {
            scrollToStartRecordingButton();
        }

        return waitForObject(By.res(ACCEPT_RESOURCE_ID));
    }

    private boolean selectEntireScreenOption(String entireScreenString) {
        UiObject2 spinner = waitForObject(By.res(SCREEN_SHARE_OPTIONS_RES_PATTERN));
        if (spinner == null) {
            Log.e(TAG, "Couldn't find spinner to select projection mode");
            return false;
        }
        spinner.click();

        UiObject2 entireScreenOption = waitForObject(By.text(entireScreenString));
        if (entireScreenOption == null) {
            Log.e(TAG, "Couldn't find entire screen option");
            return false;
        }
        entireScreenOption.click();
        return true;
    }

    /** When testing on a small screen device, scrolls to a Start Recording button. */
    private void scrollToStartRecordingButton() {
        // Scroll down the dialog; on a device with a small screen the elements may not be visible.
        final UiScrollable scrollable = new UiScrollable(new UiSelector().scrollable(true));
        try {
            if (!scrollable.scrollIntoView(new UiSelector().resourceId(ACCEPT_RESOURCE_ID))) {
                Log.e(TAG, "Didn't find " + ACCEPT_RESOURCE_ID + " when scrolling");
                return;
            }
            Log.d(TAG, "This is a watch; we finished scrolling down to the ui elements");
        } catch (UiObjectNotFoundException e) {
            Log.d(TAG, "This is a watch, but there was no scrolling (UI may not be scrollable");
        }
    }

    /**
     * Finds the cancel button on the permission dialog, handling both old and new UIs.
     *
     * @return The cancel button (`UiObject2`), or `null` if not found.
     */
    private UiObject2 findCancelButton() {
        mUiDevice.waitForIdle();
        UiObject2 cancelButton = waitForObject(By.res(CANCEL_RESOURCE_ID));
        if (cancelButton == null) {
            cancelButton = waitForObject(By.text(Pattern.compile("(?i)cancel")));
        }
        if (cancelButton == null) {
            // Scroll down to find the cancel button if it's below the fold in ScrollView
            scrollToCancelButton();
            cancelButton = waitForObject(By.res(CANCEL_RESOURCE_ID));
        }
        if (cancelButton == null) {
            cancelButton = waitForObject(By.text(Pattern.compile("(?i)cancel")));
        }
        if (cancelButton == null) {
            cancelButton = waitForObject(By.desc(Pattern.compile("(?i)close|cancel")));
        }
        return cancelButton;
    }

    /** Scrolls to the Cancel button if it is in a scrollable view. */
    private void scrollToCancelButton() {
        final UiScrollable scrollable = new UiScrollable(new UiSelector().scrollable(true));
        try {
            if (!scrollable.scrollIntoView(new UiSelector().resourceId(CANCEL_RESOURCE_ID))) {
                scrollable.scrollIntoView(new UiSelector().textMatches("(?i)cancel"));
            }
            Log.d(TAG, "Finished scrolling down to cancel button");
        } catch (UiObjectNotFoundException e) {
            Log.d(TAG, "ScrollView not found or not scrollable");
        }
    }

    private UiObject2 waitForObject(BySelector selector) {
        return mUiDevice.wait(Until.findObject(selector), mTimeoutMs);
    }
}
