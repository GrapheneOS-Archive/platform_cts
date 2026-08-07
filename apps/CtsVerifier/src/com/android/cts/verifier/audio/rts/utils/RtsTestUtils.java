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

package com.android.cts.verifier.audio.rts.utils;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.util.Log;

import androidx.annotation.NonNull;

import com.android.cts.audiorts.proto.CtsvMetadata;
import com.android.cts.verifier.audio.rts.base.AudioRTS;

import java.util.Locale;
import java.util.Objects;

/** Utility class containing shared helper methods for the RTS test framework. */
public final class RtsTestUtils {
    private static final String TAG = RtsTestUtils.class.getSimpleName();

    private RtsTestUtils() {}

    /**
     * Checks if a test is supported by the device based on its AudioRTS annotation, the active
     * display mode, and system features.
     *
     * @param context The context of the calling component.
     * @param annotation The AudioRTS annotation of the test class.
     * @param displayMode The current display mode of the device.
     * @return true if the test supported and should be executed/listed, false otherwise.
     */
    public static boolean isTestSupported(
            Context context, AudioRTS annotation, String displayMode) {
        if (annotation == null) {
            return true;
        }

        // 1. Judge by the current display mode
        String targetDisplayMode = displayMode.toUpperCase(Locale.ROOT);
        AudioRTS.DisplayMode testRequiredDisplayMode = annotation.displayMode();

        switch (testRequiredDisplayMode) {
            case SINGLE_DISPLAY_MODE -> {
                if (!targetDisplayMode.equals("UNFOLDED")) return false;
            }
            case FOLDED_DISPLAY_MODE -> {
                if (!targetDisplayMode.equals("FOLDED")) return false;
            }
            case MULTIPLE_DISPLAY_MODE -> {}
        }

        // 2. Hardware Feature Checks
        PackageManager pm = context.getPackageManager();
        for (String feature : annotation.excludedFeatures()) {
            if (pm.hasSystemFeature(feature)) {
                return false;
            }
        }

        for (String feature : annotation.requiredFeatures()) {
            if (!pm.hasSystemFeature(feature)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Collects and builds the {@link CtsvMetadata} proto containing CTS-V package version.
     *
     * @param context The context of the calling component.
     * @return The populated {@link CtsvMetadata} message.
     */
    public static CtsvMetadata getCtsvMetadata(@NonNull Context context) {
        Objects.requireNonNull(context, "context must not be null");
        String versionName = "unknown";
        long versionCode = 0;
        String packageName = context.getPackageName();
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo packageInfo = pm.getPackageInfo(packageName, 0);
            if (packageInfo.versionName != null) {
                versionName = packageInfo.versionName;
            }
            versionCode = packageInfo.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            Log.e(TAG, "Could not get package info for " + packageName, e);
        }

        return CtsvMetadata.newBuilder()
                .setVersionName(versionName)
                .setVersionCode(versionCode)
                .build();
    }
}
