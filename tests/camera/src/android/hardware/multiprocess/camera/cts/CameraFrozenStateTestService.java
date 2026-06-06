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

package android.hardware.multiprocess.camera.cts;

import android.app.Service;
import android.content.Intent;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Log;

public class CameraFrozenStateTestService extends Service {
    private static final String TAG = "CameraFrozenStateTestService";

    private CameraManager mCameraManager;
    private ErrorLoggingService.ErrorServiceConnection mErrorServiceConnection;
    private HandlerThread mCallbackThread;
    private Handler mHandler;

    private final CameraManager.AvailabilityCallback mAvailabilityCallback =
            new CameraManager.AvailabilityCallback() {
                @Override
                public void onCameraAvailable(String cameraId) {
                    logEvent(TestConstants.EVENT_CAMERA_AVAILABLE, cameraId);
                }

                @Override
                public void onCameraUnavailable(String cameraId) {
                    logEvent(TestConstants.EVENT_CAMERA_UNAVAILABLE, cameraId);
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "Service created in process: " + android.os.Process.myPid());
        try {
            mCameraManager = getSystemService(CameraManager.class);
            if (mCameraManager == null) {
                logError("CameraManager is null");
                return;
            }
            mErrorServiceConnection = new ErrorLoggingService.ErrorServiceConnection(this);
            mErrorServiceConnection.start();

            mCallbackThread = new HandlerThread("CallbackThread");
            mCallbackThread.start();
            mHandler = new Handler(mCallbackThread.getLooper());

            mCameraManager.registerAvailabilityCallback(mAvailabilityCallback, mHandler);
        } catch (Exception e) {
            logError("Exception in onCreate: " + e.toString());
        }
    }

    @Override
    public void onDestroy() {
        mCameraManager.unregisterAvailabilityCallback(mAvailabilityCallback);
        mCallbackThread.quitSafely();
        if (mErrorServiceConnection != null) {
            mErrorServiceConnection.stop();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void logEvent(int event, String cameraId) {
        Log.i(TAG, "Logging event: " + event + " for camera: " + cameraId);
        if (mErrorServiceConnection != null) {
            mErrorServiceConnection.logAsync(event, cameraId);
        }
    }

    private void logError(String errorMsg) {
        Log.e(TAG, errorMsg);
        if (mErrorServiceConnection != null) {
            mErrorServiceConnection.logAsync(TestConstants.EVENT_CAMERA_ERROR, errorMsg);
        }
    }
}
