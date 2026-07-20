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
package android.openxr.cts.test_application;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class CtsOpenXrDeviceTest {
    static {
        System.loadLibrary("ctsopenxrtestapplication_jni");
    }

    private Context getContext() {
        return ApplicationProvider.getApplicationContext();
    }

    @Test
    public void testRuntimeInterfaceWithInitLoader() {
        String result = testRuntimeInterfaceNative(getContext(), /* initializeLoader= */ true);
        Assert.assertEquals("XR_SUCCESS", result);
    }

    @Test
    public void testRuntimeInterfaceWithoutInitLoader() {
        String result = testRuntimeInterfaceNative(getContext(), /* initializeLoader= */ false);
        Assert.assertEquals("XR_ERROR_INITIALIZATION_FAILED", result);
    }

    @Test
    public void testLoaderInterfaceWithInitLoader() {
        String result = testLoaderInterfaceNative(getContext(), /* initializeLoader= */ true);
        Assert.assertEquals("XR_SUCCESS", result);
    }

    @Test
    public void testLoaderInterfaceWithoutInitLoader() {
        String result = testLoaderInterfaceNative(getContext(), /* initializeLoader= */ false);
        Assert.assertEquals("XR_ERROR_RUNTIME_UNAVAILABLE", result);
    }

    @Test
    public void testRuntimeJni() {
        String result = testRuntimeJniNative(getContext());
        Assert.assertEquals("XR_SUCCESS", result);
    }

    @Test
    public void testRuntimeInterfaceUnsupportedVersion() {
        String result = testRuntimeInterfaceUnsupportedVersionNative(getContext());
        Assert.assertEquals("XR_ERROR_API_VERSION_UNSUPPORTED", result);
    }

    private native String testRuntimeInterfaceNative(Context context, boolean initializeLoader);

    private native String testLoaderInterfaceNative(Context context, boolean initializeLoader);

    private native String testRuntimeJniNative(Context context);

    private native String testRuntimeInterfaceUnsupportedVersionNative(Context context);
}
