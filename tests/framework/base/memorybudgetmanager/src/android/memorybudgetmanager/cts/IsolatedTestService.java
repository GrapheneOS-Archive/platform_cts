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
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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
    public static final int MSG_EXECUTE_SHELL_COMMAND = 3;
    public static final int MSG_SHELL_COMMAND_RESULT = 4;

    public static final String KEY_SUCCESS = "success";
    public static final String KEY_ERROR = "error";
    public static final String KEY_COMMAND = "command";
    public static final String KEY_RESULT = "result";

    private static Messenger sHostMessenger = null;

    static {
        System.loadLibrary("cts_memorybudgetmanager_jni");
    }

    private static native String nRunGTests(int appUid);

    public static String executeShellCommand(String cmd) {
        if (sHostMessenger == null) {
            Log.e(TAG, "sHostMessenger is null, cannot execute shell command: " + cmd);
            return "";
        }
        CountDownLatch latch = new CountDownLatch(1);
        final String[] resultHolder = new String[1];

        HandlerThread thread = new HandlerThread("ShellCmdReplyThread");
        thread.start();
        Handler handler =
                new Handler(
                        thread.getLooper(),
                        msg -> {
                            if (msg.what == MSG_SHELL_COMMAND_RESULT) {
                                resultHolder[0] = msg.getData().getString(KEY_RESULT);
                                latch.countDown();
                                return true;
                            }
                            return false;
                        });
        Messenger replyMessenger = new Messenger(handler);

        Message msg = Message.obtain(null, MSG_EXECUTE_SHELL_COMMAND);
        msg.replyTo = replyMessenger;
        Bundle data = new Bundle();
        data.putString(KEY_COMMAND, cmd);
        msg.setData(data);

        try {
            sHostMessenger.send(msg);
            if (!latch.await(10, TimeUnit.SECONDS)) {
                Log.e(TAG, "Timed out waiting for shell command execution: " + cmd);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to send shell command to host", e);
        } finally {
            thread.quitSafely();
        }

        return resultHolder[0] != null ? resultHolder[0] : "";
    }

    private final Messenger mMessenger =
            new Messenger(
                    new Handler(
                            Looper.getMainLooper(),
                            msg -> {
                                if (msg.what == MSG_RUN_TESTS) {
                                    Messenger replyTo = msg.replyTo;
                                    if (replyTo != null) {
                                        sHostMessenger = replyTo;
                                        new Thread(
                                                        () -> {
                                                            String error = nRunGTests(msg.arg1);
                                                            Message reply =
                                                                    Message.obtain(
                                                                            null, MSG_TEST_RESULTS);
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
                                                                Log.e(
                                                                        TAG,
                                                                        "Failed to send reply",
                                                                        e);
                                                            }
                                                        })
                                                .start();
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
