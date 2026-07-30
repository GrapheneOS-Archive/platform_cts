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

package android.view.inputmethod.cts.util;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.cts.mockime.Watermark;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Provides utility methods to test whether test IMEs are visible to the user or not.
 */
public final class InputMethodVisibilityVerifier {

    private static final String TAG = InputMethodVisibilityVerifier.class.getSimpleName();

    private static final long SCREENSHOT_DELAY = 100;  // msec
    private static final long SCREENSHOT_TIME_SLICE = 500;  // msec

    /**
     * Not intended to be instantiated.
     */
    private InputMethodVisibilityVerifier() {
    }

    private static boolean containsWatermark(@NonNull Bitmap screenshot) {
        return Watermark.detect(screenshot);
    }

    private static boolean notContainsWatermark(@NonNull Bitmap screenshot) {
        return !containsWatermark(screenshot);
    }

    @Nullable
    private static Bitmap takeScreenshot(@NonNull UiAutomation uiAutomation, int displayId) {
        try {
            return uiAutomation.takeScreenshot(displayId);
        } catch (IOException e) {
            Log.w(TAG, "Failed to take screenshot on display " + displayId, e);
            return null;
        }
    }

    private static boolean waitUntil(
            @NonNull Duration timeout,
            @NonNull Function<UiAutomation, Bitmap> screenshotProvider,
            @NonNull Predicate<Bitmap> condition) {
        final Duration startTime = Duration.ofMillis(SystemClock.elapsedRealtime());
        final Duration endTime = startTime.plus(timeout);
        SystemClock.sleep(SCREENSHOT_DELAY);

        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

        // Wait until the main thread becomes idle.
        final CountDownLatch latch = new CountDownLatch(1);
        instrumentation.waitForIdle(latch::countDown);
        try {
            if (!latch.await(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupt thread", e);
        }

        final UiAutomation uiAutomation = instrumentation.getUiAutomation();

        Bitmap screenshot = null;
        boolean retrievedScreenshot = false;

        do {
            screenshot = screenshotProvider.apply(uiAutomation);
            retrievedScreenshot = retrievedScreenshot || screenshot != null;

            if (screenshot != null && condition.test(screenshot)) {
                return true;
            }
            SystemClock.sleep(SCREENSHOT_TIME_SLICE);
        } while (Duration.ofMillis(SystemClock.elapsedRealtime()).compareTo(endTime) < 0);

        screenshot = screenshotProvider.apply(uiAutomation);

        if (!retrievedScreenshot && screenshot == null) {
            fail("Failed to retrieve any screenshot.");
        }

        return screenshot != null && condition.test(screenshot);
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is visible to the user.
     *
     * <p>This never succeeds when
     * {@link com.android.cts.mockime.ImeSettings.Builder#setWatermarkEnabled(boolean)} is
     * explicitly called with {@code false}.</p>
     *
     * @param timeout timeout in milliseconds.
     */
    public static void expectImeVisible(long timeout) {
        expectImeVisible(Duration.ofMillis(timeout));
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is visible to the user on the current
     * display.
     *
     * <p>This never succeeds when {@link
     * com.android.cts.mockime.ImeSettings.Builder#setWatermarkEnabled(boolean)} is explicitly
     * called with {@code false}.
     *
     * @param timeout timeout duration
     */
    public static void expectImeVisible(@NonNull Duration timeout) {
        expectImeVisible(
                timeout, "MockIme did not become visible within " + timeout.toMillis() + " ms.");
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is visible to the user on specified
     * display.
     *
     * @param timeout timeout duration
     * @param displayId display ID to check
     */
    public static void expectImeVisible(@NonNull Duration timeout, int displayId) {
        expectImeVisible(
                timeout,
                "MockIme did not become visible within "
                        + timeout.toMillis()
                        + " ms on display "
                        + displayId,
                displayId);
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is visible to the user.
     *
     * @param timeout timeout in milliseconds.
     * @param message error message shown on failure.
     * @see #expectImeVisible(long)
     */
    public static void expectImeVisible(long timeout, String message) {
        expectImeVisible(Duration.ofMillis(timeout), message);
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is visible to the user on the current
     * display.
     *
     * @param timeout timeout duration
     * @param message error message shown on failure
     * @see #expectImeVisible(long)
     */
    public static void expectImeVisible(@NonNull Duration timeout, String message) {
        assertNotNull("Timeout provided to expectImeVisible is null", timeout);
        assertTrue(
                message,
                waitUntil(
                        timeout,
                        UiAutomation::takeScreenshot,
                        InputMethodVisibilityVerifier::containsWatermark));
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is visible to the user on specified
     * display.
     *
     * @param timeout timeout duration
     * @param message error message shown on failure
     * @param displayId display ID to check
     */
    public static void expectImeVisible(@NonNull Duration timeout, String message, int displayId) {
        assertNotNull("Timeout provided to expectImeVisible is null", timeout);
        assertTrue(
                message,
                waitUntil(
                        timeout,
                        uiAutomation -> takeScreenshot(uiAutomation, displayId),
                        InputMethodVisibilityVerifier::containsWatermark));
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is not visible to the user.
     *
     * <p>This always succeeds when
     * {@link com.android.cts.mockime.ImeSettings.Builder#setWatermarkEnabled(boolean)} is
     * explicitly called with {@code false}.</p>
     *
     * @param timeout timeout in milliseconds.
     */
    public static void expectImeInvisible(long timeout) {
        expectImeInvisible(Duration.ofMillis(timeout));
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is not visible to the user on the
     * current display.
     *
     * <p>This always succeeds when {@link
     * com.android.cts.mockime.ImeSettings.Builder#setWatermarkEnabled(boolean)} is explicitly
     * called with {@code false}.
     *
     * @param timeout timeout duration
     */
    public static void expectImeInvisible(@NonNull Duration timeout) {
        expectImeInvisible(
                timeout, "MockIme did not become invisible within " + timeout.toMillis() + " ms.");
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is not visible to the user on specified
     * display.
     *
     * @param timeout timeout duration
     * @param displayId display ID to check
     */
    public static void expectImeInvisible(@NonNull Duration timeout, int displayId) {
        expectImeInvisible(
                timeout,
                "MockIme did not become invisible within "
                        + timeout.toMillis()
                        + " ms on display "
                        + displayId,
                displayId);
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is not visible to the user on the
     * current display.
     *
     * @param timeout timeout duration
     * @param message error message shown on failure
     * @see #expectImeInvisible(long)
     */
    public static void expectImeInvisible(@NonNull Duration timeout, String message) {
        assertNotNull("Timeout provided to expectImeInvisible is null", timeout);
        assertTrue(
                message,
                waitUntil(
                        timeout,
                        UiAutomation::takeScreenshot,
                        InputMethodVisibilityVerifier::notContainsWatermark));
    }

    /**
     * Asserts that {@link com.android.cts.mockime.MockIme} is not visible to the user on specified
     * display.
     *
     * @param timeout timeout duration
     * @param message error message shown on failure
     * @param displayId display ID to check
     */
    public static void expectImeInvisible(
            @NonNull Duration timeout, String message, int displayId) {
        assertNotNull("Timeout provided to expectImeInvisible is null", timeout);
        assertTrue(
                message,
                waitUntil(
                        timeout,
                        uiAutomation -> takeScreenshot(uiAutomation, displayId),
                        InputMethodVisibilityVerifier::notContainsWatermark));
    }
}
