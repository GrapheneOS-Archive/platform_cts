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

package com.android.cts.pcc.service.common;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;

public class TestBroadcastReceiver extends BroadcastReceiver {
    public static final String EXTRA_REPLY_BINDER = "extra_reply_binder";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        Bundle extras = intent.getExtras();
        if (extras != null) {
            IBinder binder = extras.getBinder(EXTRA_REPLY_BINDER);
            if (binder != null) {
                ITestBinder testBinder = ITestBinder.Stub.asInterface(binder);
                if (testBinder != null) {
                    try {
                        testBinder.onCallback();
                    } catch (RemoteException e) {
                        // Ignored
                    }
                }
            }
        }
    }
}
