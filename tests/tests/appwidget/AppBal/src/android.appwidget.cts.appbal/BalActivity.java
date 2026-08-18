/*
 * Copyright (C) 2018 The Android Open Source Project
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
package android.appwidget.cts.appbal;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

public class BalActivity extends Activity {
    private static final String TAG = "BalActivity";
    private boolean mHasRequestedAppWidget;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mHasRequestedAppWidget) {
            mHasRequestedAppWidget = requestAppWidget();
            if (mHasRequestedAppWidget) {
                finish();
            }
        }
    }

    private boolean requestAppWidget() {
        try {
            PendingIntent pinResult;
            if (getIntent().getBooleanExtra("DIRECT_LAUNCH", false)) {
                // pinResult launches an activity directly.
                Intent intent = new Intent()
                    .setComponent(new ComponentName("android.appwidget.cts",
                        "android.appwidget.cts.activity.EmptyActivity"));
                pinResult = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_MUTABLE);
            } else {
                // pinResult tries to launch a service which launches a background activity.
                pinResult = PendingIntent.getService(this, 0,
                    new Intent(this, BalService.class),
                    PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_MUTABLE);
            }
            AppWidgetManager appWidgetManager = this.getSystemService(AppWidgetManager.class);
            android.content.ComponentName firstWidgetProvider =
                    new android.content.ComponentName(this, BalAppWidgetProvider.class);
            appWidgetManager.requestPinAppWidget(firstWidgetProvider, null, pinResult);
            Log.i(TAG, "requested pin App widget");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to request app widget.", e);
            return false;
        }
    }
}
