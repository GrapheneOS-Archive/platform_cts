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

package com.android.security.cts.bug_444443479_test;

import static androidx.test.core.app.ApplicationProvider.getApplicationContext;
import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static com.android.security.cts.bug_444443479_test.TestUtils.PERSONAL_CALL_TARGET_LABEL;
import static com.android.security.cts.bug_444443479_test.TestUtils.PERSONAL_SEND_TARGET_LABEL;
import static com.android.security.cts.bug_444443479_test.TestUtils.createCallIntent;
import static com.android.security.cts.bug_444443479_test.TestUtils.createSendIntent;
import static com.android.security.cts.bug_444443479_test.TestUtils.deserializeSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.Semaphore;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
    private static final long TIMEOUT_MS = 10_000;
    private static final String IGNORED_COMPONENTS_KEY = "ignoredComponents";

    @Test
    public void testNoCrossProfileSharingWhenTheTargetIntentIsBlocked() throws Exception {
        UiDevice device = null;
        String chooserPackageName = null;
        try {
            Context context = getApplicationContext();
            Instrumentation instrumentation = getInstrumentation();
            device = UiDevice.getInstance(instrumentation);

            Intent chooserIntent = createChooserIntent(
                /*targetIntent = */ createSendIntent(),
                /*alternateIntents = */ new Intent[] { createCallIntent() },
                /*excludedComponents = */ getExcludedComponents());
            chooserPackageName = getChooserPackageName(context, chooserIntent);

            context.startActivity(chooserIntent);
            device.waitForIdle();

            assumeTrue(
                    "Selecting personal tab",
                    clickUiObject(device, By.text("Personal").pkg(chooserPackageName)));

            boolean hasSendTarget = device.wait(
                    Until.hasObject(By.text(PERSONAL_SEND_TARGET_LABEL).pkg(chooserPackageName)),
                    TIMEOUT_MS);
            assertFalse(
                    "The SEND intent should be blocked in ChooserActivity's personal tab",
                    hasSendTarget);
        } catch (Exception e) {
            assumeNoException(e);
        } finally {
            if (device != null) {
                navigateHome(device, chooserPackageName);
            }
        }
    }

    @Test
    public void testCrossProfileSharingWhenTheTargetIntentIsAllowed() throws Exception {
        UiDevice device = null;
        String chooserPackageName = null;
        try {
            Context context = getApplicationContext();
            Instrumentation instrumentation = getInstrumentation();
            device = UiDevice.getInstance(instrumentation);

            Intent chooserIntent = createChooserIntent(
                /*targetIntent = */ createCallIntent(),
                /*alternateIntents = */ new Intent[] { createSendIntent() },
                /*excludedComponents = */ getExcludedComponents());
            chooserPackageName = getChooserPackageName(context, chooserIntent);

            // start the target app
            context.startActivity(chooserIntent);
            device.waitForIdle();

            assumeTrue(
                    "Selecting personal tab",
                    clickUiObject(device, By.text("Personal").pkg(chooserPackageName)));

            boolean hasSendTarget = device.wait(
                    Until.hasObject(By.text(PERSONAL_SEND_TARGET_LABEL).pkg(chooserPackageName)),
                    TIMEOUT_MS);
            assertFalse(
                    "The SEND intent should be blocked in ChooserActivity's personal tab",
                    hasSendTarget);

            boolean hasCallTarget = device.wait(
                    Until.hasObject(By.text(PERSONAL_CALL_TARGET_LABEL).pkg(chooserPackageName)),
                    TIMEOUT_MS);
            assertTrue(
                    "The CALL intent should not be blocked in ChooserActivity's personal tab",
                    hasCallTarget);
        } catch (Exception e) {
            assumeNoException(e);
        } finally {
            if (device != null) {
                navigateHome(device, chooserPackageName);
            }
        }
    }

    private static Intent createChooserIntent(
            Intent targetIntent, Intent[] alternateIntents, ComponentName[] excludedComponents) {
        Intent chooserIntent = Intent.createChooser(targetIntent, null);
        chooserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        chooserIntent.putExtra(Intent.EXTRA_ALTERNATE_INTENTS, alternateIntents);
        chooserIntent.putExtra(Intent.EXTRA_AUTO_LAUNCH_SINGLE_CHOICE, false);
        if (excludedComponents.length > 0) {
            chooserIntent.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excludedComponents);
        }
        return chooserIntent;
    }

    // Wait for UiObject to appear and click on the UiObject if it is visible
    private boolean clickUiObject(UiDevice device, BySelector selector) {
        if (!device.wait(Until.hasObject(selector), TIMEOUT_MS)) {
            return false;
        }
        UiObject2 object = device.findObject(selector);
        if (object == null) {
            return false;
        }
        object.click();
        return true;
    }

    private String getChooserPackageName(Context context, Intent intent) {
        ResolveInfo ri = context.getPackageManager().resolveActivity(
            intent, PackageManager.MATCH_DEFAULT_ONLY);
        return ri.activityInfo.packageName;
    }

    private void navigateHome(@NonNull UiDevice device, @Nullable String chooserPackageName) {
        try {
            device.pressHome();
            if (chooserPackageName != null) {
                device.wait(Until.gone(By.pkg(chooserPackageName).depth(0)), TIMEOUT_MS);
            }
        } catch (Throwable e) {
            Log.w("DeviceTest", "Failed to navigate home", e);
        }
    }

    private ComponentName[] getExcludedComponents() throws Exception {
        Bundle bundle = InstrumentationRegistry.getArguments();
        if (bundle == null) {
            return new ComponentName[0];
        }
        String excludedComponentsArg = bundle.getString(IGNORED_COMPONENTS_KEY);
        if (excludedComponentsArg == null) {
            return new ComponentName[0];
        }
        ComponentName[] componentNames = deserializeSet(excludedComponentsArg).stream()
                .map(ComponentName::unflattenFromString)
                .filter(java.util.Objects::nonNull)
                .toArray(ComponentName[]::new);
        return componentNames;
    }
}
