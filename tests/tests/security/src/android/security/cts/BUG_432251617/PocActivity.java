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

package android.security.cts.BUG_432251617;

import static android.os.UserManager.createUserCreationIntent;

import android.app.Activity;
import android.content.Intent;
import android.os.PersistableBundle;

public class PocActivity extends Activity {

    @Override
    public void onResume() {
        try {
            super.onResume();

            // Let the HelperActivity (App B) launch the malicious intent and forward result.
            final Intent helperIntent = new Intent();
            helperIntent.setComponent(new android.content.ComponentName("android.security.cts.bug432251617.helper", "android.security.cts.bug432251617.helper.HelperActivity"));

            // Let the test runner know we are expecting ConfirmUserCreationActivity to launch (or get blocked)
            final String activityName = "android/com.android.internal.app.ConfirmUserCreationActivity";

            sendBroadcast(
                    new Intent("BUG_432251617_action")
                            .setPackage(getPackageName())
                            .putExtra("activityName", activityName));

            try {
                // We MUST use startActivityForResult here so that WE become the callingPackage for the HelperActivity,
                // and then HelperActivity forwards that result target (us) to ConfirmUserCreationActivity!
                startActivityForResult(helperIntent, 1 /* requestCode */);
            } catch (Exception e) {
                // Ignore
            }
        } catch (Exception ignore) {
            // Ignore exceptions here, handle in tester
        }
    }
}
