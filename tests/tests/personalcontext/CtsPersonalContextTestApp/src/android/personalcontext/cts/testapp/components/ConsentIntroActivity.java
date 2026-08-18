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
import android.app.personalcontext.understander.RegistrationRequest;
import android.app.personalcontext.understander.RegistrationResponse;
import android.os.Bundle;
import android.os.RemoteException;
import android.personalcontext.cts.testapp.TestAppEvents;
import android.personalcontext.cts.testapp.UnderstanderTestServiceClient;
import android.service.personalcontext.PersonalContextManager;
import android.util.Log;

/**
 * Custom consent introduction activity that automatically handles the registration request and
 * responds back to the system using the preset code.
 */
public class ConsentIntroActivity extends Activity {
    private static final String TAG = "ConsentIntroActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Get the registration request from the launch intent extras
        final RegistrationRequest request =
                getIntent()
                        .getParcelableExtra(
                                PersonalContextManager
                                        .EXTRA_PERSONAL_CONTEXT_UNDERSTANDER_CONSENT_INTRO_REQUEST,
                                RegistrationRequest.class);

        if (request == null) {
            finish();
            return;
        }

        UnderstanderTestServiceClient.runWithService(
                this,
                service -> {
                    try {
                        service.publishEvent(TestAppEvents.EVENT_CONSENT_INTRO_LAUNCHED);
                        final int responseCode = service.getRegistrationResponseCode();
                        final PersonalContextManager manager =
                                getSystemService(PersonalContextManager.class);
                        if (manager != null) {
                            manager.respondToUnderstanderRegistrationRequest(
                                    new RegistrationResponse(request, responseCode));
                        }
                    } catch (RemoteException e) {
                        Log.e(TAG, "Failed to query registration response code", e);
                    } finally {
                        finish();
                    }
                });
    }
}
