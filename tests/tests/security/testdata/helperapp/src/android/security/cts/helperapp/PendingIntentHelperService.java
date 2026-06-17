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

package android.security.cts.helperapp;

import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.IBinder;
import android.os.RemoteException;
import android.security.cts.IPendingIntentService;
import android.security.cts.IResultCallback;
import android.util.Log;

import java.io.OutputStream;

public class PendingIntentHelperService extends Service {
    private static final String TAG = "PendingIntentHelperService";
    private volatile IResultCallback mCallback;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "onStartCommand: " + (intent != null ? intent.toString() : "null"));
        if (intent != null
                && "android.security.cts.ACTION_PENDING_INTENT_TEST".equals(intent.getAction())) {
            Log.d(TAG, "onStartCommand: mCallback is " + mCallback);
            IResultCallback callback = mCallback;
            if (callback != null) {
                try {
                    Uri uri = intent.getData();
                    Log.d(TAG, "onStartCommand: attempting to write URI: " + uri);
                    if (uri != null) {
                        try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                            os.write("TEST_DATA".getBytes());
                        }
                        Log.d(TAG, "onStartCommand: successfully wrote URI!");
                        callback.onResult(true, "Successfully wrote private URI!");
                    } else {
                        callback.onResult(false, "No URI in intent");
                    }
                } catch (SecurityException e) {
                    Log.e(TAG, "SecurityException accessing URI: " + e.getMessage(), e);
                    try {
                        callback.onResult(false, "Blocked: " + e.getMessage());
                    } catch (RemoteException re) {
                        Log.e(TAG, "Callback failed", re);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Exception accessing URI: " + e.toString(), e);
                    try {
                        callback.onResult(false, "Error: " + e.toString());
                    } catch (RemoteException re) {
                        Log.e(TAG, "Callback failed", re);
                    }
                } finally {
                    mCallback = null;
                }
            }
        }
        return START_NOT_STICKY;
    }

    private final IPendingIntentService.Stub mBinder =
            new IPendingIntentService.Stub() {
                @Override
                public void checkPendingIntentImmutability(
                        PendingIntent pi, Uri uri, IResultCallback callback) {
                    Log.d(TAG, "checkPendingIntentImmutability: storing callback: " + callback);
                    mCallback = callback;

                    Intent fillIn = new Intent();
                    fillIn.setPackage(getPackageName());
                    fillIn.setDataAndType(uri, "application/octet-stream");
                    fillIn.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);

                    try {
                        pi.send(getApplicationContext(), 0, fillIn, null, null);
                    } catch (Exception e) {
                        Log.e(TAG, "Failed to send PendingIntent", e);
                        try {
                            callback.onResult(false, "Failed to send: " + e.getMessage());
                        } catch (RemoteException re) {
                            // Ignore
                        }
                    }
                }
            };

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }
}
