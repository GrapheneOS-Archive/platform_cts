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

package android.memorybudgetmanager.cts;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;

/**
 * Service running in an isolated process that hosts the native AMemoryBudgetManager tests.
 *
 * <p>This service is bound by {@link IsolatedMemoryBudgetManagerTest}. It receives a message to
 * run the native GTest suite and calls {@link #nRunGTests()} to run the tests in the isolated
 * sandbox, reporting the results back via IPC.
 */
public class IsolatedTestService extends Service {
    private static final String TAG = "IsolatedTestService";

    public static final int MSG_RUN_TESTS = 1;
    public static final int MSG_TEST_RESULTS = 2;

    public static final String KEY_SUCCESS = "success";
    public static final String KEY_ERROR = "error";

    static {
        System.loadLibrary("cts_memorybudgetmanager_jni");
    }

    private static native String nRunGTests();

    private final Messenger mMessenger = new Messenger(new Handler(Looper.getMainLooper(), msg -> {
        if (msg.what == MSG_RUN_TESTS) {
            Messenger replyTo = msg.replyTo;
            if (replyTo != null) {
                new Thread(() -> {
                    String error = nRunGTests();
                    Message reply = Message.obtain(null, MSG_TEST_RESULTS);
                    Bundle data = new Bundle();
                    if (error == null) {
                        data.putBoolean(KEY_SUCCESS, true);
                    } else {
                        data.putBoolean(KEY_SUCCESS, false);
                        data.putString(KEY_ERROR, error);
                    }
                    reply.setData(data);
                    try {
                        replyTo.send(reply);
                    } catch (RemoteException e) {
                        Log.e(TAG, "Failed to send reply", e);
                    }
                }).start();
            }
            return true;
        }
        return false;
    }));

    @Override
    public IBinder onBind(Intent intent) {
        return mMessenger.getBinder();
    }
}
