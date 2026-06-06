/*
 * Copyright (C) 2017 The Android Open Source Project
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

package android.inputmethodservice.cts.devicetest;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.inputmethodservice.cts.DeviceEvent;
import android.inputmethodservice.cts.common.EventProviderConstants.EventTableConstants;
import android.net.Uri;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Helper object for device side test.
 */
final class TestHelper {

    /** Content URI of device event provider. */
    private static final Uri DEVICE_EVENTS_CONTENT_URI = Uri.parse(EventTableConstants.CONTENT_URI);
    private static final long TIMEOUT = TimeUnit.SECONDS.toMillis(5);

    private final ContentResolver mResolver;
    private final UiDevice mUiDevice;

    /** Construct a helper object. */
    TestHelper() {
        final Context testContext = InstrumentationRegistry.getInstrumentation().getContext();
        mResolver = testContext.getContentResolver();
        mUiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    }

    /**
     * Execute a shell {@code command} and return its standard out.
     * @param command a shell command text to execute.
     * @return command's standard output without ending newline.
     * @throws IOException
     */
    String shell(String command) throws IOException {
        return mUiDevice.executeShellCommand(command).trim();
    }

    /**
     * Launching an Activity for test, and wait for completions of launch.
     * @param packageName activity's app package name.
     * @param className activity's class name.
     * @param uri uri to be handled.
     */
    void launchActivity(String packageName, String className, String uri) {
        final Intent intent = new Intent()
                .setAction(Intent.ACTION_VIEW)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .addCategory(Intent.CATEGORY_DEFAULT)
                .setData(Uri.parse(uri))
                .setClassName(packageName, className)
                // The intent may contain a web URI but we want to ensure an app is launched rather
                // than a browser.
                .addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        InstrumentationRegistry.getInstrumentation().getContext().startActivity(intent);
        mUiDevice.wait(Until.hasObject(By.pkg(packageName).depth(0)), TIMEOUT);
    }

    /**
     * Find an UI element from resource ID.
     * @param resourceName name of finding UI element.
     * @return {@link UiObject2} of found UI element.
     */
    UiObject2 findUiObject(String resourceName) {
        return mUiDevice.findObject(By.res(resourceName));
    }

    /**
     * Return all device events as {@link Stream}
     * @return {@link Stream<DeviceEvent>} of all device events.
     */
    Stream<DeviceEvent> queryAllEvents() {
        try (Cursor cursor = mResolver.query(
                DEVICE_EVENTS_CONTENT_URI,
                null /* projection */,
                null /* selection */,
                null /* selectionArgs */,
                null /* sortOrder */)) {
            return DeviceEvent.buildStream(cursor);
        }
    }
}

