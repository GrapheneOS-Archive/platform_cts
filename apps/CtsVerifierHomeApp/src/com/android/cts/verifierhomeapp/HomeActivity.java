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

package com.android.cts.verifierhomeapp;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;

import com.android.cts.verifier.features.HomeTestConstants;

/** A simple home activity that displays a "Home, Sweet Home!" message and utility buttons. */
public final class HomeActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.home_activity);

        TextView textView = findViewById(R.id.text);
        textView.setText(HomeTestConstants.HOME_APP_MESSAGE);

        Button launchTestButton = findViewById(R.id.launch_test_button);
        launchTestButton.setOnClickListener(
                v -> {
                    Intent intent = new Intent();
                    intent.setComponent(
                            new ComponentName(
                                    HomeTestConstants.CTS_VERIFIER_PKG,
                                    HomeTestConstants.TEST_ACTIVITY_NAME));
                    intent.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                });
    }
}
