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

package android.security.cts.bug_477024345.forwarder;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class LaunchReceiver extends BroadcastReceiver {
    private static final String TAG = "Bug_477024345_Forwarder";

    @Override
    public void onReceive(Context context, Intent intent) {
        Log.d(TAG, "onReceive() called with intent: " + intent);

        // Send confirmation broadcast back to test driver
        Intent confirmIntent = new Intent("android.security.cts.bug_477024345.action.RECEIVER_B_RUN");
        context.sendBroadcast(confirmIntent);
        Log.d(TAG, "Confirmation broadcast sent from receiver B");

        String callingPackage = intent.getStringExtra("callingPackage");
        if (callingPackage == null) {
            Log.e(TAG, "callingPackage is null");
            return;
        }

        Log.d(TAG, "Forwarding intent to " + callingPackage);

        Intent launchIntent = context.getPackageManager().getLaunchIntentForPackage(callingPackage);
        if (launchIntent == null) {
            Log.e(TAG, "Failed to get launch intent for " + callingPackage);
            return;
        }

        launchIntent.putExtras(intent.getExtras());
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);

        try {
            context.startActivity(launchIntent);
            Log.d(TAG, "startActivity succeeded");
        } catch (Exception e) {
            Log.e(TAG, "startActivity failed", e);
        }
    }
}
