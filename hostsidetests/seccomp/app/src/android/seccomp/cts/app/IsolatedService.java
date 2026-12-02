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
package android.seccomp.cts.app;

import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.os.UserHandle;
import android.system.Os;
import android.util.Log;

public class IsolatedService extends Service {
    static final String TAG = "IsolatedService";

    static final int MSG_GET_SECCOMP_RESULT = 1;

    static final int MSG_SECCOMP_RESULT = 2;

    static final int MSG_GET_SECCOMP_RESULT_SAFESETID = 3;

    final Messenger mMessenger = new Messenger(new ServiceHandler());

    @Override
    public IBinder onBind(Intent intent) {
        return mMessenger.getBinder();
    }

    static class ServiceHandler extends Handler {
        @Override
        public void handleMessage(Message msg) {
            switch (msg.what) {
                case (MSG_GET_SECCOMP_RESULT):
                    int result = ZygotePreload.getSeccomptestResult() ? 1 : 0;
                    if (result != 0) {
                        if (Os.getenv("IS_EXEC_SPAWNED_APP_PROCESS") != null) {
                            int appId = UserHandle.getAppId(Process.myUid());
                            if (appId < Process.FIRST_ISOLATED_UID || appId > Process.LAST_ISOLATED_UID) {
                                Log.e(TAG, "Isolated UID " + Process.myUid()
                                        + " doesn't match allowed isolated range");
                                result = 0;
                            }
                        } else {
                            // Verify that my UID falls within the verified isolated range
                            int rangeBegin = ZygotePreload.getStartOfIsolatedRange();
                            int rangeEnd = ZygotePreload.getStartOfIsolatedRange()
                                + Process.NUM_UIDS_PER_APP_ZYGOTE - 1;
                            if (Process.myUid() < rangeBegin || Process.myUid() > rangeEnd) {
                                Log.e(TAG, "Isolated UID " + Process.myUid()
                                        + " doesn't match allowed isolated range of app zygote: ["
                                        + rangeBegin + "," + rangeEnd + "]");
                                result = 0;
                            }
                        }
                    }
                    try {
                        msg.replyTo.send(Message.obtain(null, MSG_SECCOMP_RESULT, result, 0));
                    } catch (RemoteException e) {
                        Log.e(TAG, "Failed to send seccomp test result", e);
                    }
                    break;
                case (MSG_GET_SECCOMP_RESULT_SAFESETID):
                    result = ZygotePreload.getSeccomptestResultSafesetid() ? 1 : 0;
                    if (result != 0 && Os.getenv("IS_EXEC_SPAWNED_APP_PROCESS") != null) {
                        int appId = UserHandle.getAppId(Process.myUid());
                        if (appId < Process.FIRST_ISOLATED_UID || appId > Process.LAST_ISOLATED_UID) {
                            Log.e(TAG, "Isolated UID " + Process.myUid()
                                    + " doesn't match allowed isolated range");
                            result = 0;
                        }
                    } else if (result != 0) {
                        // Verify that my UID falls within the global isolated range
                        int rangeBegin =
                                UserHandle.getUid(
                                        UserHandle.myUserId(),
                                        Process.FIRST_APP_ZYGOTE_ISOLATED_UID);
                        int rangeEnd =
                                UserHandle.getUid(
                                        UserHandle.myUserId(),
                                        Process.LAST_APP_ZYGOTE_ISOLATED_UID);
                        if (Process.myUid() < rangeBegin || Process.myUid() > rangeEnd) {
                            Log.e(
                                    TAG,
                                    "Isolated UID "
                                            + Process.myUid()
                                            + " is outside the global range of app-zygote isolated"
                                            + " UIDs");
                            result = 0;
                        }
                    }
                    try {
                        msg.replyTo.send(Message.obtain(null, MSG_SECCOMP_RESULT, result, 0));
                    } catch (RemoteException e) {
                        Log.e(TAG, "Failed to send seccomp test result", e);
                    }

                    break;
                default:
                    super.handleMessage(msg);
            }
        }
    }
}
