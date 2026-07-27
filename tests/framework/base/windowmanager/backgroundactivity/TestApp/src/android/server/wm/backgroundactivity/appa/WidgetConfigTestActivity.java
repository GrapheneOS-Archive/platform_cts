/*
 * Copyright (C) 2022 The Android Open Source Project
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

import static android.server.wm.backgroundactivity.appa.Components.ForegroundActivityExtra.ACTIVITY_ID;
import static android.server.wm.backgroundactivity.common.Components.EVENT_NOTIFIER_EXTRA;
import static android.server.wm.backgroundactivity.common.Components.Event.APP_A_START_WIDGET_CONFIG_ACTIVITY;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.os.StrictMode;
import android.server.wm.backgroundactivity.common.TestService;

import androidx.annotation.Nullable;

import java.util.Objects;

public class WidgetConfigTestActivity extends Activity {

    private static final int REQUEST_BIND_APPWIDGET = 0;
    private int mActivityId = -1;
    private ResultReceiver mResultReceiver;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StrictMode.enableDefaults();
        Intent intent = Objects.requireNonNull(getIntent());
        mActivityId = intent.getIntExtra(ACTIVITY_ID, -1);
        TestService.onSecondaryActivityCreated(mActivityId, this);
        mResultReceiver = intent.getParcelableExtra(EVENT_NOTIFIER_EXTRA,
                ResultReceiver.class);
        if (savedInstanceState == null) {
            Intent widgetIntent = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
            startActivityForResult(widgetIntent, REQUEST_BIND_APPWIDGET);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TestService.onSecondaryActivityDestroyed(mActivityId, this);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_BIND_APPWIDGET && resultCode == Activity.RESULT_OK) {
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                mResultReceiver.send(APP_A_START_WIDGET_CONFIG_ACTIVITY, null);
                final int appWidgetId = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1);
                AppWidgetHost appWidgetHost = new AppWidgetHost(getApplicationContext(), 0);
                appWidgetHost.startAppWidgetConfigureActivityForResult(this,
                        appWidgetId, 0, 0, null);
            }, 15000);
        }
    }
}