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
package android.security.cts.bug_487147249_victim;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

public class VulnerableActivity extends Activity {
    private static final String TAG = "STS_BUG_487147249";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG, "VulnerableActivity launched");
        Intent forward = getIntent().getParcelableExtra("forward_intent");
        if (forward != null) {
            try {
                startActivity(forward);
            } catch (Exception e) {
                Log.e(TAG, "Failed to start forward intent", e);
            }
        }
        finish();
    }
}
