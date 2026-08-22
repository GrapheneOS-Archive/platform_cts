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

package android.packageinstaller.cts.cuj.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.util.Log;

public class InstallStatusReceiver extends BroadcastReceiver {
    private static final String TAG = "RegisteredAppStoreInstallStatusReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        int status =
                intent.getIntExtra(
                        PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_INVALID);
        int legacyStatus = intent.getIntExtra("android.content.pm.extra.LEGACY_STATUS", 0);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        String callbackAction = intent.getStringExtra(InstallReceiver.EXTRA_CALLBACK_ACTION);

        Log.d(
                TAG,
                "Install status received: status="
                        + status
                        + ", legacyStatus="
                        + legacyStatus
                        + ", message="
                        + message
                        + ", extras="
                        + intent.getExtras());

        if (callbackAction != null) {
            Intent resultIntent = new Intent(callbackAction);
            resultIntent.putExtra(PackageInstaller.EXTRA_STATUS, status);
            resultIntent.putExtra(
                    PackageInstaller.EXTRA_STATUS_MESSAGE,
                    message != null ? message : ("legacyStatus=" + legacyStatus));
            resultIntent.addFlags(
                    Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            context.sendBroadcast(resultIntent);
        }
    }
}
