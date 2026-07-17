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

package android.view.accessibility.cts.runner;

import androidx.test.runner.AndroidJUnitRunner;

import com.android.compatibility.common.util.UserSettings;

/**
 * Custom runner for accessibility CTS tests. Disables Live Caption settings during the test run to
 * avoid focus-related flakiness.
 */
public class CtsAccessibilityRunner extends AndroidJUnitRunner {
    static final int IDLE_TIMEOUT_MS = 500;
    static final int GLOBAL_TIMEOUT_MS = 2000;
    static final String CAPTIONS_ENABLED = "odi_captions_enabled";
    static final String CAPTIONS_UI_ENABLED = "odi_captions_volume_ui_enabled";

    private UserSettings mSettings;
    private String mOriginalEnabled;
    private String mOriginalVolumeUi;

    @Override
    public void onStart() {
        // Turn off Live Caption.
        mSettings = new UserSettings(getContext());
        mOriginalEnabled = mSettings.get(CAPTIONS_ENABLED);
        mOriginalVolumeUi = mSettings.get(CAPTIONS_UI_ENABLED);
        mSettings.syncSet(CAPTIONS_ENABLED, "0");
        mSettings.syncSet(CAPTIONS_UI_ENABLED, "0");

        try {
            // Since Live Caption popups are in a separate process,
            // we call waitForIdle to ensure all processes settle, not just the test process.
            getUiAutomation().waitForIdle(IDLE_TIMEOUT_MS, GLOBAL_TIMEOUT_MS);
        } catch (java.util.concurrent.TimeoutException e) {
            restoreSettings();
            throw new RuntimeException(
                    "System did not become idle after disabling Live Caption", e);
        }

        super.onStart();
    }

    @Override
    public void onDestroy() {
        // Wait for all activities to complete before restoring settings
        // (in case live caption is re-enabled).
        super.waitForActivitiesToComplete();
        restoreSettings();

        super.onDestroy();
    }

    void restoreSettings() {
        if (mSettings != null) {
            mSettings.set(CAPTIONS_ENABLED, mOriginalEnabled);
            mSettings.set(CAPTIONS_UI_ENABLED, mOriginalVolumeUi);
        }
    }
}
