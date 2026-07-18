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

package android.accessibility.cts.common;

import static android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.annotation.NonNull;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.TestUtils;

import org.junit.rules.ExternalResource;

import java.util.List;

/**
 * Waits for the test window to become active and gain focus. Use this following an
 * ActivityScenarioRule to ensure the test window becomes interactable before test setup.
 */
public class WaitForActiveFocusedWindowRule extends ExternalResource {

    private final String mPackageName;
    private final UiAutomation mUiAutomation;

    public WaitForActiveFocusedWindowRule(@NonNull UiAutomation uiAutomation) {
        mUiAutomation = uiAutomation;
        mPackageName =
                InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName();
    }

    @Override
    protected void before() throws Throwable {
        // Ensure we can retrieve interactive windows, otherwise getWindows() returns empty.
        TestUtils.waitUntil(
                "Unable to set interactive window flag for test service",
                () -> {
                    AccessibilityServiceInfo serviceInfo = mUiAutomation.getServiceInfo();
                    if (serviceInfo == null) {
                        return false;
                    }

                    if ((serviceInfo.flags & FLAG_RETRIEVE_INTERACTIVE_WINDOWS) == 0) {
                        serviceInfo.flags |= FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                        mUiAutomation.setServiceInfo(serviceInfo);
                    }
                    return true;
                });

        TestUtils.waitUntil(
                "Timed out waiting for active focused window of package: " + mPackageName,
                () -> {
                    // Check that the active window is ours.
                    AccessibilityNodeInfo root = mUiAutomation.getRootInActiveWindow();
                    if (root == null) {
                        return false;
                    } else if (!TextUtils.equals(root.getPackageName(), mPackageName)) {
                        root.recycle();
                        return false;
                    }
                    root.recycle();

                    // Then, check if there is a focused window belonging to our package
                    final List<AccessibilityWindowInfo> windowInfos = mUiAutomation.getWindows();
                    try {
                        for (AccessibilityWindowInfo windowInfo : windowInfos) {
                            if (windowInfo.isFocused()) {
                                AccessibilityNodeInfo windowRoot = windowInfo.getRoot();
                                if (windowRoot == null) {
                                    continue;
                                } else if (TextUtils.equals(
                                        windowRoot.getPackageName(), mPackageName)) {
                                    windowRoot.recycle();
                                    return true;
                                }
                                windowRoot.recycle();
                            }
                        }
                    } finally {
                        for (AccessibilityWindowInfo windowInfo : windowInfos) {
                            windowInfo.recycle();
                        }
                    }

                    return false;
                });
    }
}
