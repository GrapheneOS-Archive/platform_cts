/*
 * Copyright 2026 The Android Open Source Project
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

package android.contentcaptureservice.cts.refinerapp;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import android.service.personalcontext.hint.ContextHint;
import android.service.personalcontext.hint.ContextHintWrapper;
import android.util.Log;

public class TestRefinerHelperService extends Service {
    private static final String TAG = "TestRefinerHelperService";

    // Use RemoteCallbackList to handle dead recipients automatically
    private static final RemoteCallbackList<ITestRefinerCallback> sCallbacks =
            new RemoteCallbackList<>();

    /**
     * Notifies all registered callbacks that a hint has been received.
     *
     * @param hint The received ContextHint.
     */
    public static void notifyHintReceived(ContextHint hint) {
        Log.d(TAG, "notifyHintReceived: " + hint);
        int n = sCallbacks.beginBroadcast();
        for (int i = 0; i < n; i++) {
            try {
                sCallbacks.getBroadcastItem(i).onHintReceived(new ContextHintWrapper(hint));
            } catch (RemoteException e) {
                Log.e(TAG, "Error calling callback", e);
            }
        }
        sCallbacks.finishBroadcast();
    }

    private final ITestRefinerHelper.Stub mBinder =
            new ITestRefinerHelper.Stub() {
                @Override
                public void registerCallback(ITestRefinerCallback callback) {
                    if (callback != null) {
                        sCallbacks.register(callback);
                        Log.d(TAG, "Callback registered");
                    }
                }

                @Override
                public void unregisterCallback(ITestRefinerCallback callback) {
                    if (callback != null) {
                        sCallbacks.unregister(callback);
                        Log.d(TAG, "Callback unregistered");
                    }
                }
            };

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }
}
