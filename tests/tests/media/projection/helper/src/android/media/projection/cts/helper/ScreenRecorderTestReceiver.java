/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.media.projection.cts.helper;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.media.projection.ScreenRecordingConfig;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.util.Log;

public class ScreenRecorderTestReceiver extends BroadcastReceiver {
    private static final String TAG = "ScreenRecorderTestReceiver";
    public static final String ACTION_START_SCREEN_RECORDER =
            "android.media.projection.cts.helper.ACTION_START_SCREEN_RECORDER";
    public static final String EXTRA_RESULT_RECEIVER = "result_receiver";

    public static final int RESULT_SUCCESS = 0;
    public static final int RESULT_SECURITY_EXCEPTION = 1;
    public static final int RESULT_OTHER_EXCEPTION = 2;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_START_SCREEN_RECORDER.equals(intent.getAction())) {
            ResultReceiver resultReceiver =
                    intent.getParcelableExtra(EXTRA_RESULT_RECEIVER, ResultReceiver.class);
            if (resultReceiver == null) {
                Log.e(TAG, "No result receiver provided");
                return;
            }

            MediaProjectionManager mpm = context.getSystemService(MediaProjectionManager.class);
            try {
                ScreenRecordingConfig config = new ScreenRecordingConfig.Builder().build();
                mpm.startScreenRecorder(config);
                resultReceiver.send(RESULT_SUCCESS, null);
            } catch (SecurityException e) {
                Log.i(TAG, "Caught expected SecurityException: " + e.getMessage());
                Bundle bundle = new Bundle();
                bundle.putString("message", e.getMessage());
                resultReceiver.send(RESULT_SECURITY_EXCEPTION, bundle);
            } catch (Exception e) {
                Log.e(TAG, "Caught unexpected exception: " + e.getMessage());
                Bundle bundle = new Bundle();
                bundle.putString("message", e.getMessage());
                resultReceiver.send(RESULT_OTHER_EXCEPTION, bundle);
            }
        }
    }
}
