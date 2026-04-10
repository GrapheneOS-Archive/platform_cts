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

package android.graphics.cts;

import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.Trace;
import android.util.Log;

import java.lang.reflect.Method;

public class BitmapService extends Service {
    private static final String TAG = "BitmapService";

    @Override
    public void onCreate() {
        super.onCreate();
        // Manually register with Perfetto using reflection because it's @hide.
        try {
            Method method = Trace.class.getMethod("registerWithPerfetto");
            method.invoke(null);
        } catch (Exception e) {
            Log.e(TAG, "Failed to register with Perfetto: " + e.getMessage());
        }
    }

    private final IBitmapService.Stub mBinder = new IBitmapService.Stub() {
        @Override
        public boolean sendBitmap(Bitmap bitmap) throws RemoteException {
            if (bitmap != null) {
                Log.i(TAG, "Received bitmap: " + bitmap.getWidth() + "x" + bitmap.getHeight()
                        + " size: " + bitmap.getAllocationByteCount());
                return true;
            } else {
                Log.i(TAG, "Received null bitmap");
                return false;
            }
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }
}
