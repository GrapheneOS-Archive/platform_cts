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
import android.content.pm.PackageManager;

import com.android.cts.verifier.TestListActivity;
import com.android.cts.verifier.audio.rts.base.AudioRTS;

import java.util.Locale;

/** Utility class containing shared helper methods for the RTS test framework. */
public final class RtsTestUtils {
    private RtsTestUtils() {}

    /**
     * Checks if a test is supported by the device based on its AudioRTS annotation, the active
     * display mode, and system features.
     *
     * @param context The context of the calling component.
     * @param annotation The AudioRTS annotation of the test class.
     * @return true if the test supported and should be executed/listed, false otherwise.
     */
    public static boolean isTestSupported(Context context, AudioRTS annotation) {
        return isTestSupported(context, annotation, TestListActivity.getDisplayMode(context));
    }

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
}
