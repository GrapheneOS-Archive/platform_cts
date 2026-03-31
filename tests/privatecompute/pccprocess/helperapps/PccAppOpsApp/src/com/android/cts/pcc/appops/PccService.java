/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.cts.pcc.appops;

import android.app.AppOpsManager;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

public class PccService extends Service {

    private final IBinder mBinder =
            new IPccAppOpsBinder.Stub() {
                @Override
                public int getPccUid() {
                    return android.os.Process.myUid();
                }

                @Override
                public int noteOp(String op) {
                    return getSystemService(AppOpsManager.class)
                            .noteOp(op, android.os.Process.myUid(), getPackageName());
                }

                @Override
                public int startOp(String op) {
                    return getSystemService(AppOpsManager.class)
                            .startOp(op, android.os.Process.myUid(), getPackageName(), null, null);
                }

                @Override
                public void finishOp(String op) {
                    getSystemService(AppOpsManager.class)
                            .finishOp(op, android.os.Process.myUid(), getPackageName(), null);
                }
            };

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }
}
