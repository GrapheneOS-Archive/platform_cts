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

package com.android.cts.verifier.features;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.R;

/** Manual test to verify proper behavior regarding {@link PackageManager#FEATURE_HOME_SCREEN}. */
public final class HomeScreenFeatureTestActivity extends PassFailButtons.Activity {
    private static final String TAG = HomeScreenFeatureTestActivity.class.getSimpleName();
    private static final int REQUEST_CODE_HOME_SETTINGS = 1;
    private long mLaunchTime;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.home_screen_feature_test);
        setPassFailButtonClickListeners();
        setInfoResources(
                R.string.home_screen_feature_test, R.string.home_screen_feature_test_info, -1);

        TextView instructions = findViewById(R.id.text);
        Button launchSettingsButton = findViewById(R.id.launch_settings_button);

        PackageManager pm = getPackageManager();
        boolean hasHomeFeature = pm.hasSystemFeature(PackageManager.FEATURE_HOME_SCREEN);

        String instructionText =
                hasHomeFeature
                        ? getString(
                                R.string.home_screen_feature_test_instructions_positive,
                                HomeTestConstants.HOME_APP_MESSAGE,
                                HomeTestConstants.HELPER_APP_NAME)
                        : getString(
                                R.string.home_screen_feature_test_instructions_negative,
                                HomeTestConstants.HELPER_APP_NAME,
                                HomeTestConstants.HELPER_APP_PKG);
        instructions.setText(instructionText);

        if (!hasHomeFeature) {
            launchSettingsButton.setText(R.string.home_screen_verify_home_settings);
            triggerAutoVerification();
            launchSettingsButton.setOnClickListener(v -> triggerAutoVerification());
        } else {
            launchSettingsButton.setOnClickListener(
                    v -> {
                        Intent intent = new Intent(Settings.ACTION_HOME_SETTINGS);
                        try {
                            startActivity(intent);
                        } catch (ActivityNotFoundException e) {
                            Log.e(TAG, "Home Settings activity not found", e);
                            Toast.makeText(this, "Home Settings not found", Toast.LENGTH_SHORT)
                                    .show();
                        }
                    });
        }
    }

    private void triggerAutoVerification() {
        Intent intent = new Intent(Settings.ACTION_HOME_SETTINGS);
        try {
            mLaunchTime = System.currentTimeMillis();
            startActivityForResult(intent, REQUEST_CODE_HOME_SETTINGS);
        } catch (ActivityNotFoundException e) {
            Log.e(TAG, "Home Settings activity not found", e);
            handleAutoVerificationResult(true, "Activity not found (Expected). Step 1 Passed.");
        }
    }

    private void handleAutoVerificationResult(boolean passed, String message) {
        TextView statusTextView = findViewById(R.id.status);
        statusTextView.setVisibility(View.VISIBLE);
        statusTextView.setText(message);
        if (passed) {
            statusTextView.setTextColor(getColor(android.R.color.holo_green_light));
        } else {
            statusTextView.setTextColor(getColor(android.R.color.holo_red_light));
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_CODE_HOME_SETTINGS) {
            long duration = System.currentTimeMillis() - mLaunchTime;
            if (duration < 1000) {
                handleAutoVerificationResult(
                        true, "Settings closed immediately (Expected). Step 1 Passed.");
            } else {
                handleAutoVerificationResult(
                        false, "Settings stayed open (Unexpected). Step 1 Failed.");
            }
        }
    }
}
