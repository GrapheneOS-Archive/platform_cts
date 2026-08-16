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

package android.personalcontext.cts.testapp.components;

import android.app.Activity;
import android.os.RemoteException;
import android.personalcontext.cts.testapp.TestAppEvents;
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient;
import android.util.Log;

/** Empty activity used by tests to verify focus and resume lifecycle transitions. */
public class EmptyActivity extends Activity {
    private static final String TAG = "EmptyActivity";

    @Override
    protected void onResume() {
        super.onResume();
        UnderstanderTestServiceClient.runWithService(
                this,
                service -> {
                    try {
                        service.publishEvent(TestAppEvents.EVENT_EMPTY_ACTIVITY_RESUMED);
                    } catch (RemoteException e) {
                        Log.e(TAG, "Failed to publish empty activity resumed event", e);
                    }
                });
    }
}
