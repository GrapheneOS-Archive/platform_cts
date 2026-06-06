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

package android.camera.cts.api37test;

import android.content.Context;
import android.hardware.Camera;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.internal.camera.flags.Flags;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class CameraDeprecationTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CAMERA1_DISABLE)
    public void testDeprecationBlock() throws Exception {

        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assert.assertEquals(
                "Target SDK should be 37", 37, context.getApplicationInfo().targetSdkVersion);

        // Test getNumberOfCameras
        int numCameras = Camera.getNumberOfCameras();
        Assert.assertEquals(
                "getNumberOfCameras should return 0 for target SDK >= 37", 0, numCameras);

        // Test open() returning null
        Camera cam = Camera.open();
        Assert.assertNull("open() should return null for target SDK >= 37", cam);

        // Test open(int) throwing exception
        try {
            Camera.open(0);
            Assert.fail("open(0) should throw exception for target SDK >= 37");
        } catch (RuntimeException e) {
            // Expected
            Assert.assertEquals("Camera initialization failed", e.getMessage());
        }
    }
}
