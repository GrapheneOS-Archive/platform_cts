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

package android.ondeviceintelligence.cts;

import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.os.PersistableBundle;
import android.service.ondeviceintelligence.OnDeviceIntelligenceGatewayService;
import android.util.Log;

/**
 * A test implementation of {@link OnDeviceIntelligenceGatewayService} for CTS tests.
 *
 * <p>This service is used to test the {@link OnDeviceIntelligenceManager} APIs for creating and
 * managing gateway sessions.
 */
public class CtsGatewayService extends OnDeviceIntelligenceGatewayService {
    private static final String TAG = "CtsGatewayService";
    private final IBinder mMockServiceBinder =
            new Binder() {
                @Override
                protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                        throws RemoteException {
                    if (code == IBinder.FIRST_CALL_TRANSACTION) {
                        Log.i(TAG, "Triggering crash of CtsGatewayService...");
                        Process.killProcess(Process.myPid());
                        return true;
                    }
                    return super.onTransact(code, data, reply, flags);
                }
            };

    @Override
    public IBinder onBindGateway() {
        Log.d(TAG, "onBindGateway() invoked");
        return mMockServiceBinder;
    }

    @Override
    public PersistableBundle onGetServiceMetadata() {
        Log.d(TAG, "onGetServiceMetadata() invoked");
        PersistableBundle metadata = new PersistableBundle();
        metadata.putLong(KEY_SERVICE_VERSION, 1L);
        return metadata;
    }
}
