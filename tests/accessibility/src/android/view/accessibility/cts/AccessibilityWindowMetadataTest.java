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

package android.view.accessibility.cts;

import static com.google.common.truth.Truth.assertWithMessage;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.cts.utils.ActivityLaunchUtils;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.LocaleList;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.AsbSecurityTest;
import android.text.TextUtils;
import android.util.Log;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.TestUtils;
import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Optional;

@AppModeFull
@RunWith(AndroidJUnit4.class)
public class AccessibilityWindowMetadataTest extends StsExtraBusinessLogicTestCase {
    private static final String TAG = "A11yWinMetadataTest";
    private static final int DEFAULT_TIMEOUT_SECONDS = 5;
    private static final int WINDOW_TIMEOUT_SECONDS = 10;
    private Instrumentation mInstrumentation;
    private UiAutomation mUiAutomation;
    private Context mContext;

    @Before
    public void setUp() throws Exception {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mUiAutomation = mInstrumentation.getUiAutomation();
        mContext = mInstrumentation.getTargetContext();

        ActivityLaunchUtils.homeScreenOrBust(mContext, mUiAutomation);

        AccessibilityServiceInfo info = mUiAutomation.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        mUiAutomation.setServiceInfo(info);

        TestUtils.waitUntil(
                "Service info not updated",
                DEFAULT_TIMEOUT_SECONDS,
                () -> {
                    AccessibilityServiceInfo updatedInfo = mUiAutomation.getServiceInfo();
                    return updatedInfo != null
                            && (updatedInfo.flags
                                            & AccessibilityServiceInfo
                                                    .FLAG_RETRIEVE_INTERACTIVE_WINDOWS)
                                    != 0;
                });
    }

    @After
    public void tearDown() {
        if (mUiAutomation != null) {
            mUiAutomation.performGlobalAction(
                    android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        }
    }

    @Test
    public void testSetAccessibilityWindowAttributes_ownWindow_succeeds() throws Exception {
        final String uniqueTitle = "Own Title " + System.currentTimeMillis();

        Intent intent = new Intent(mContext, AccessibilityRequestFocusActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        mContext.startActivity(intent);

        AccessibilityWindowInfo ownWindow = waitForWindowByPackageName(mContext.getPackageName());
        assertWithMessage("Could not find own window").that(ownWindow).isNotNull();

        setAttributes(ownWindow.getDisplayId(), ownWindow.getId(), uniqueTitle);

        TestUtils.waitUntil(
                "Own window title should have been updated",
                DEFAULT_TIMEOUT_SECONDS,
                () -> {
                    return mUiAutomation.getWindows().stream()
                            .anyMatch(window -> TextUtils.equals(uniqueTitle, window.getTitle()));
                });
    }

    @Test
    @AsbSecurityTest(cveBugId = {494816520})
    public void testSetAccessibilityWindowAttributes_foreignWindow_isBlocked() throws Exception {
        final String maliciousTitle = "Malicious Title " + System.currentTimeMillis();

        // Launch Settings to have a definite foreign window
        Intent intent = new Intent(android.provider.Settings.ACTION_SETTINGS);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        ResolveInfo ri = mContext.getPackageManager().resolveActivity(intent, 0);
        String settingsPackage = ri != null ? ri.activityInfo.packageName : "com.android.settings";

        mContext.startActivity(intent);

        AccessibilityWindowInfo foreignWindow = waitForWindowByPackageName(settingsPackage);
        assertWithMessage("Could not find Settings window").that(foreignWindow).isNotNull();

        setAttributes(foreignWindow.getDisplayId(), foreignWindow.getId(), maliciousTitle);

        // Now launch our own activity to use as a marker.
        // Launching it now ensures it's on top and detectable by waitForWindowByPackageName.
        Intent ownIntent = new Intent(mContext, AccessibilityRequestFocusActivity.class);
        ownIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        mContext.startActivity(ownIntent);

        AccessibilityWindowInfo ownWindow = waitForWindowByPackageName(mContext.getPackageName());
        assertWithMessage("Could not find own window").that(ownWindow).isNotNull();

        final String markerTitle = "Marker Title " + System.currentTimeMillis();
        setAttributes(ownWindow.getDisplayId(), ownWindow.getId(), markerTitle);

        TestUtils.waitUntil(
                "Marker title should have been updated",
                DEFAULT_TIMEOUT_SECONDS,
                () -> {
                    return mUiAutomation.getWindows().stream()
                            .anyMatch(window -> TextUtils.equals(markerTitle, window.getTitle()));
                });

        // Verify title DID NOT change for the foreign window
        for (AccessibilityWindowInfo window : mUiAutomation.getWindows()) {
            assertWithMessage(
                            "Security Failure: Successfully spoofed window ID "
                                    + foreignWindow.getId()
                                    + " with malicious title!")
                    .that(window.getTitle() == null ? null : window.getTitle().toString())
                    .isNotEqualTo(maliciousTitle);
        }
        Log.d(TAG, "Verified: Malicious title was NOT applied to foreign window.");
    }

    private void setAttributes(int displayId, int windowId, String title) throws Exception {
        AccessibilityManager am = mContext.getSystemService(AccessibilityManager.class);
        Class<?> attributesClass =
                Class.forName("android.view.accessibility.AccessibilityWindowAttributes");
        Constructor<?> constructor =
                attributesClass.getDeclaredConstructor(
                        WindowManager.LayoutParams.class, LocaleList.class);
        constructor.setAccessible(true);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
        lp.accessibilityTitle = title;
        Object attrs = constructor.newInstance(lp, LocaleList.getEmptyLocaleList());

        Method method =
                am.getClass()
                        .getMethod(
                                "setAccessibilityWindowAttributes",
                                int.class,
                                int.class,
                                attributesClass);
        method.invoke(am, displayId, windowId, attrs);
    }

    private AccessibilityWindowInfo waitForWindowByPackageName(String packageName)
            throws Exception {
        AccessibilityWindowInfo[] result = new AccessibilityWindowInfo[1];
        TestUtils.waitUntil(
                "Could not find window for package " + packageName,
                WINDOW_TIMEOUT_SECONDS,
                () -> {
                    Optional<AccessibilityWindowInfo> match =
                            mUiAutomation.getWindows().stream()
                                    .filter(
                                            window -> {
                                                AccessibilityNodeInfo root = window.getRoot();
                                                if (root == null) return false;
                                                return TextUtils.equals(
                                                        packageName, root.getPackageName());
                                            })
                                    .findFirst();

                    match.ifPresent(window -> result[0] = window);
                    return match.isPresent();
                });
        return result[0];
    }
}
