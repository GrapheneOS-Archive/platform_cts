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

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.StrictMode;
import android.server.wm.backgroundactivity.common.TestService;

import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * A distinct background activity for testing which of two activity starts succeeds.
 */
public class SecondBackgroundActivity extends Activity {

    private int mActivityId = -1;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StrictMode.enableDefaults();
        Intent intent = Objects.requireNonNull(getIntent());
        mActivityId = intent.getIntExtra(ACTIVITY_ID, -1);
        TestService.onSecondaryActivityCreated(mActivityId, this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TestService.onSecondaryActivityDestroyed(mActivityId, this);
    }
}
