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

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.util.Log;

import java.io.InputStream;
import java.io.OutputStream;

public class InstallReceiver extends BroadcastReceiver {
    private static final String TAG = "RegisteredAppStoreInstallReceiver";

    public static final String ACTION_INSTALL_PACKAGE =
            "android.packageinstaller.cts.cuj.registeredappstore.action.INSTALL_PACKAGE";
    public static final String ACTION_INSTALL_RESULT =
            "android.packageinstaller.cts.cuj.registeredappstore.action.INSTALL_RESULT";
    public static final String ACTION_REQUEST_UNARCHIVE =
            "android.packageinstaller.cts.cuj.registeredappstore.action.REQUEST_UNARCHIVE";

    public static final String EXTRA_PACKAGE_NAME = "extra_package_name";
    public static final String EXTRA_REQUEST_UPDATE_OWNERSHIP = "extra_request_update_ownership";
    public static final String EXTRA_CALLBACK_ACTION = "extra_callback_action";
    public static final String EXTRA_USE_INTENT_INSTALL = "extra_use_intent_install";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_REQUEST_UNARCHIVE.equals(intent.getAction())) {
            final String packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME);
            final String callbackAction = intent.getStringExtra(EXTRA_CALLBACK_ACTION);
            try {
                PackageInstaller packageInstaller =
                        context.getPackageManager().getPackageInstaller();
                Intent statusIntent = new Intent(context, InstallStatusReceiver.class);
                if (callbackAction != null) {
                    statusIntent.putExtra(EXTRA_CALLBACK_ACTION, callbackAction);
                }
                PendingIntent pendingIntent =
                        PendingIntent.getBroadcast(
                                context,
                                0,
                                statusIntent,
                                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
                packageInstaller.requestUnarchive(packageName, pendingIntent.getIntentSender());
            } catch (Exception e) {
                Log.e(TAG, "Failed to request unarchive", e);
                if (callbackAction != null) {
                    Intent errorIntent = new Intent(callbackAction);
                    errorIntent.putExtra(
                            PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_INVALID);
                    errorIntent.putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, e.getMessage());
                    errorIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
                    context.sendBroadcast(errorIntent);
                }
            }
            return;
        }

        if (!ACTION_INSTALL_PACKAGE.equals(intent.getAction())) {
            return;
        }

        final Uri apkUri = intent.getData();
        if (apkUri == null) {
            Log.e(TAG, "No APK URI provided");
            return;
        }
        final String packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME);
        final boolean requestUpdateOwnership =
                intent.getBooleanExtra(EXTRA_REQUEST_UPDATE_OWNERSHIP, false);
        final String callbackAction = intent.getStringExtra(EXTRA_CALLBACK_ACTION);
        final boolean useIntentInstall = intent.getBooleanExtra(EXTRA_USE_INTENT_INSTALL, false);

        if (useIntentInstall) {
            try {
                Intent installIntent = new Intent(Intent.ACTION_INSTALL_PACKAGE);
                installIntent.setData(apkUri);
                installIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                // Cannot use TestApis.activities().startActivity() here because this helper app
                // runs in an uninstrumented target process simulating a 3P registered app store.
                context.startActivity(installIntent);
            } catch (Exception e) {
                Log.e(TAG, "Failed to start install activity", e);
                if (callbackAction != null) {
                    Intent errorIntent = new Intent(callbackAction);
                    errorIntent.putExtra(
                            PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                    errorIntent.putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, e.getMessage());
                    errorIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
                    context.sendBroadcast(errorIntent);
                }
            }
            return;
        }

        final PendingResult pendingResult = goAsync();
        new Thread(
                        () -> {
                            try {
                                PackageInstaller packageInstaller =
                                        context.getPackageManager().getPackageInstaller();
                                PackageInstaller.SessionParams params =
                                        new PackageInstaller.SessionParams(
                                                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                                if (packageName != null) {
                                    params.setAppPackageName(packageName);
                                }
                                if (requestUpdateOwnership) {
                                    params.setRequestUpdateOwnership(true);
                                }
                                int sessionId = packageInstaller.createSession(params);
                                PackageInstaller.Session session =
                                        packageInstaller.openSession(sessionId);

                                try (InputStream is =
                                                context.getContentResolver()
                                                        .openInputStream(apkUri);
                                        OutputStream os = session.openWrite("base.apk", 0, -1)) {
                                    byte[] buffer = new byte[65536];
                                    int len;
                                    while ((len = is.read(buffer)) > 0) {
                                        os.write(buffer, 0, len);
                                    }
                                    session.fsync(os);
                                }

                                Intent statusIntent =
                                        new Intent(context, InstallStatusReceiver.class);
                                if (callbackAction != null) {
                                    statusIntent.putExtra(EXTRA_CALLBACK_ACTION, callbackAction);
                                }
                                PendingIntent pendingIntent =
                                        PendingIntent.getBroadcast(
                                                context,
                                                sessionId,
                                                statusIntent,
                                                PendingIntent.FLAG_UPDATE_CURRENT
                                                        | PendingIntent.FLAG_MUTABLE);

                                session.commit(pendingIntent.getIntentSender());
                                session.close();
                            } catch (Exception e) {
                                Log.e(TAG, "Failed to install package", e);
                                if (callbackAction != null) {
                                    Intent errorIntent = new Intent(callbackAction);
                                    errorIntent.putExtra(
                                            PackageInstaller.EXTRA_STATUS,
                                            PackageInstaller.STATUS_FAILURE_INVALID);
                                    errorIntent.putExtra(
                                            PackageInstaller.EXTRA_STATUS_MESSAGE, e.getMessage());
                                    errorIntent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
                                    context.sendBroadcast(errorIntent);
                                }
                            } finally {
                                pendingResult.finish();
                            }
                        })
                .start();
    }
}
