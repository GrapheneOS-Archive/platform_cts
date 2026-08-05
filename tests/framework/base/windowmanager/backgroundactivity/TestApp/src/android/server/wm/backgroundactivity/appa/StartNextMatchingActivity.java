/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.server.wm.backgroundactivity.appa;

import static android.server.wm.backgroundactivity.common.Components.EVENT_NOTIFIER_EXTRA;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.os.StrictMode;
import android.server.wm.backgroundactivity.common.Components;
import android.server.wm.backgroundactivity.common.TestService;

import androidx.annotation.Nullable;

/**
 * Activity used to test {@link Activity#startNextMatchingActivity(Intent)}.
 *
 * <p>After launching, this activity registers a callback with {@link TestService} to invoke {@code
 * startNextMatchingActivity} on demand.
 */
public class StartNextMatchingActivity extends Activity {

    private boolean mEventSent = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StrictMode.enableDefaults();

        TestService.setStartNextMatchingRunnable(
                () ->
                        runOnUiThread(
                                () -> {
                                    startNextMatchingActivity(getIntent());
                                    TestService.setStartNextMatchingRunnable(null);
                                }));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mEventSent) {
            mEventSent = true;
            ResultReceiver receiver =
                    getIntent().getParcelableExtra(EVENT_NOTIFIER_EXTRA, ResultReceiver.class);
            if (receiver != null) {
                receiver.send(Components.Event.APP_A_LAUNCHER_MOVING_TO_BACKGROUND_ACTIVITY, null);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TestService.setStartNextMatchingRunnable(null);
    }
}

