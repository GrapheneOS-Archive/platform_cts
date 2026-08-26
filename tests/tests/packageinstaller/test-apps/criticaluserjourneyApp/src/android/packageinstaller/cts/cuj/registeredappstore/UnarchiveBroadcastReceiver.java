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

package android.packageinstaller.cts.cuj.registeredappstore;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

public class UnarchiveBroadcastReceiver extends BroadcastReceiver {
    public static final String ACTION_UNARCHIVE_RECEIVED =
            "android.packageinstaller.cts.cuj.registeredappstore.action.UNARCHIVE_RECEIVED";
    public static final String EXTRA_UNARCHIVE_ID = "extra_unarchive_id";
    public static final String EXTRA_UNARCHIVE_PACKAGE_NAME = "extra_unarchive_package_name";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_UNARCHIVE_PACKAGE.equals(intent.getAction())) {
            int unarchiveId = intent.getIntExtra(PackageInstaller.EXTRA_UNARCHIVE_ID, -1);
            String unarchivePackageName =
                    intent.getStringExtra(PackageInstaller.EXTRA_UNARCHIVE_PACKAGE_NAME);
            Intent resultIntent = new Intent(ACTION_UNARCHIVE_RECEIVED);
            resultIntent.putExtra(EXTRA_UNARCHIVE_ID, unarchiveId);
            resultIntent.putExtra(EXTRA_UNARCHIVE_PACKAGE_NAME, unarchivePackageName);
            resultIntent.addFlags(
                    Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            context.sendBroadcast(resultIntent);
        }
    }
}
