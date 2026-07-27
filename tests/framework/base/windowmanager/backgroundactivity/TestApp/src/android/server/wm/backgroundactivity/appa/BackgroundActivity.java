/*
 * Copyright (C) 2019 The Android Open Source Project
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
 * limitations under the License
 */

package android.server.wm.backgroundactivity.appa;

import static android.server.wm.backgroundactivity.appa.Components.ForegroundActivityExtra.ACTIVITY_ID;
import static android.server.wm.backgroundactivity.common.Components.EVENT_NOTIFIER_EXTRA;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Process;
import android.os.ResultReceiver;
import android.os.StrictMode;
import android.server.wm.backgroundactivity.common.Components;
import android.server.wm.backgroundactivity.common.TestService;
import android.util.Log;

import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * A background activity that will be launched, for testing if app is able to start background
 * activity.
 */
public class BackgroundActivity extends Activity {

    public static final String TAG = "BackgroundActivity";
    private int mActivityId = -1;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StrictMode.enableDefaults();
        Log.i(TAG, "onCreate(" + Process.myUserHandle() + ")");
        Intent intent = Objects.requireNonNull(getIntent());
        mActivityId = intent.getIntExtra(ACTIVITY_ID, -1);
        TestService.onSecondaryActivityCreated(mActivityId, this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TestService.onSecondaryActivityDestroyed(mActivityId, this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.i(TAG, "onResume(" + Process.myUserHandle() + ")");
        Intent intent = getIntent();
        if (intent != null) {
            ResultReceiver receiver =
                    intent.getParcelableExtra(EVENT_NOTIFIER_EXTRA, ResultReceiver.class);
            if (receiver != null) {
                receiver.send(Components.Event.APP_A_BACKGROUND_ACTIVITY_RESUMED, null);
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Log.i(TAG, "onPause(" + Process.myUserHandle() + ")");
    }
}
