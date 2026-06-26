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

package android.accessibilityservice.cts.utils;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.provider.Settings;

import java.util.Optional;
import java.util.function.Consumer;

public class CtsTestUtils {
    private CtsTestUtils() {}

    /** The timeout in milliseconds between two events to consider the device idle. */
    public static final long DEFAULT_IDLE_TIMEOUT_MS = 500L;

    /** The maximal global timeout in milliseconds in which to wait for an idle state. */
    public static final long DEFAULT_GLOBAL_TIMEOUT_MS = 5000L;

    public static Throwable assertThrows(Runnable action) {
        return assertThrows(Throwable.class, action);
    }

    public static <E extends Throwable> E assertThrows(Class<E> exceptionClass, Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected an exception");
        } catch (Throwable e) {
            if (exceptionClass.isInstance(e)) {
                return (E) e;
            }
            throw new RuntimeException(e);
        }
    }

    public static <T> void runIfNotNull(T callee, Consumer<T> action) {
        Optional.ofNullable(callee).ifPresent(action);
    }

    /** Returns {@code true} if run on an Automotive device */
    public static boolean isAutomotive(Context context) {
        PackageManager pm = context.getPackageManager();
        return pm != null && pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE);
    }

    /** Returns {@code true} if run on a TV device */
    public static boolean isTv(Context context) {
        PackageManager pm = context.getPackageManager();
        return pm != null && pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK);
    }

    /** Returns {@code true} if run on a device that supports touch or faketouch */
    public static boolean supportsTouch(Context context) {
        PackageManager pm = context.getPackageManager();
        return pm != null
                && (pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
                        || pm.hasSystemFeature(PackageManager.FEATURE_FAKETOUCH));
    }

    /** Returns {@code true} if the default display supports freeform windowing. */
    public static boolean supportsFreeformOnDefaultDisplay(Context context) {
        if (!context.getPackageManager()
                .hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)) {
            return false;
        }

        // Check if the developer option "Enable freeform windows" is turned on.
        boolean devOptionEnabled =
                Settings.Global.getInt(context.getContentResolver(), "enable_freeform_support", 0)
                        != 0;
        if (devOptionEnabled) {
            return true;
        }

        // Check if the device configuration allows freeform on the internal display.
        Resources res = context.getResources();
        int resId = res.getIdentifier("config_canInternalDisplayHostDesktops", "bool", "android");
        boolean canInternalDisplayHostDesktops = resId != 0 && res.getBoolean(resId);

        int resIdSupport = res.getIdentifier("config_isDesktopModeSupported", "bool", "android");
        boolean isDesktopModeSupported = resIdSupport != 0 && res.getBoolean(resIdSupport);

        return canInternalDisplayHostDesktops && isDesktopModeSupported;
    }
}
