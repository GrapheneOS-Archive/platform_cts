/*
 * Copyright 2025 The Android Open Source Project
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

import static android.view.Surface.ROTATION_0;
import static android.view.Surface.ROTATION_90;

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.app.Instrumentation;
import android.content.pm.PackageManager;
import android.server.wm.RotationSession;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

/**
 * A utility class to fix device orientation during a test.
 *
 * <p>This class disables auto-rotation and sets the device to a specific orientation. When closed,
 * it restores the original auto-rotation setting.
 *
 * <p>This class also checks whether the device is capable to support rotation and throws an
 * assumption failure if it isn't.
 */
public class FixedDeviceOrientationSession implements AutoCloseable {
    private static final String FIXED_TO_USER_ROTATION_CMD = "cmd window fixed-to-user-rotation";

    private final Instrumentation mInstrumentation = InstrumentationRegistry.getInstrumentation();
    private final RotationSession mRotationSession;

    /** Defines the target orientation for the device. */
    public enum Orientation {
        /** Sets the device to portrait orientation. */
        PORTRAIT,
        /** Sets the device to landscape orientation. */
        LANDSCAPE,
    }

    /**
     * Constructs a new FixedDeviceOrientationSession.
     *
     * <p>TODO - consider to support non-default display.
     *
     * @param targetOrientation The desired orientation to fix the device to.
     */
    public FixedDeviceOrientationSession(Orientation targetOrientation) {
        PackageManager pm = mInstrumentation.getTargetContext().getPackageManager();
        assumeFalse(
                "Screen rotation is not supported on AAOS.",
                pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
        assumeTrue(pm.hasSystemFeature(PackageManager.FEATURE_SCREEN_PORTRAIT));
        assumeTrue(pm.hasSystemFeature(PackageManager.FEATURE_SCREEN_LANDSCAPE));

        boolean isFixedToUserRotation =
                "enabled".equals(SystemUtil.runShellCommand(FIXED_TO_USER_ROTATION_CMD).trim());
        assumeFalse("Device shouldn't have fixed rotation.", isFixedToUserRotation);

        mRotationSession = new RotationSession();
        try {
            setDeviceOrientation(targetOrientation);
        } catch (Throwable t) {
            mRotationSession.close();
            throw t;
        }
    }

    /** Restores the initial auto-rotation setting. */
    @Override
    public void close() {
        if (mRotationSession != null) {
            mRotationSession.close();
        }
    }

    /** Sets the device orientation and wait for device idle. */
    public void setDeviceOrientation(Orientation targetOrientation) {
        switch (targetOrientation) {
            case PORTRAIT -> mRotationSession.set(ROTATION_0);
            case LANDSCAPE -> mRotationSession.set(ROTATION_90);
        }
        mInstrumentation.waitForIdleSync();
    }
}
