/*
 * Copyright 2017 The Android Open Source Project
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

package android.media.misc.cts;

import android.os.Build;
import android.platform.test.annotations.AppModeFull;
import android.test.AndroidTestCase;
import android.util.Log;
import android.view.Surface;

import androidx.test.filters.SdkSuppress;

import com.android.compatibility.common.util.FrameworkSpecificTest;
import com.android.compatibility.common.util.MediaUtils;
import com.android.compatibility.common.util.UserHelper;

import org.junit.Before;

/**
 * Verification test for AImageReader.
 */
@AppModeFull(reason = "TODO: evaluate and port to instant")
@FrameworkSpecificTest
public class NativeImageReaderTest extends AndroidTestCase {
    private static final String TAG = "NativeImageReaderTest";
    private static final boolean VERBOSE = Log.isLoggable(TAG, Log.VERBOSE);

    private UserHelper mUserHelper;

    /** Load jni on initialization */
    static {
        Log.i("NativeImageReaderTest", "before loadlibrary");
        System.loadLibrary("ctsmediamisc_jni");
        Log.i("NativeImageReaderTest", "after loadlibrary");
    }

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();

        mUserHelper = new UserHelper();
    }

    public void testSucceedsWithSupportedUsageFormat() {
        assertTrue(
                "Native test failed, see log for details",
                testSucceedsWithSupportedUsageFormatNative());
    }

    public void testTakePictures() {
        if (mUserHelper.isVisibleBackgroundUser()) {
            MediaUtils.skipTest("Camera is not supported for visible background users");
            return;
        }

        assertTrue("Native test failed, see log for details", testTakePicturesNative());
    }

    public void testCreateSurface() {
        Surface surface = testCreateSurfaceNative();
        assertNotNull("Surface created is null.", surface);
        assertTrue("Surface created is invalid.", surface.isValid());
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    public void testSucceedsWithHardwareBufferFormatAndDataSpace() {
        assertTrue(
                "Native test failed, see log for details",
                 testSucceedsWithHardwareBufferFormatAndDataSpaceNative());
    }

    @SdkSuppress(minSdkVersion = 37)
    public void testSucceedsWithBufferConfigureAfterCreation() {
        assertTrue(
                "Native test failed, see log for details",
                 testSucceedsWithBufferConfigureAfterCreationNative());
    }

    private static native boolean testSucceedsWithSupportedUsageFormatNative();
    private static native boolean testSucceedsWithHardwareBufferFormatAndDataSpaceNative();
    private static native boolean testSucceedsWithBufferConfigureAfterCreationNative();
    private static native boolean testTakePicturesNative();
    private static native Surface testCreateSurfaceNative();
}
