/*
 * Copyright 2026 The Android Open Source Project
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
package android.car.cts.voiptestapp;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.telecom.PhoneAccount;
import android.telecom.TelecomManager;
import android.util.Log;

public class VoipBroadcastReceiver extends BroadcastReceiver {
    private static final String TAG = "CAR.VoipBroadcastReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        Log.i(TAG, "onReceive action: " + action);

        TelecomManager telecomManager = context.getSystemService(TelecomManager.class);

        if ("REGISTER_ACCOUNT".equals(action)) {
            PhoneAccount account1 =
                    PhoneAccount.builder(VoipConnectionService.ACCOUNT_1, "Account 1")
                            .addSupportedUriScheme("tel")
                            .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                            .build();

            PhoneAccount account2 =
                    PhoneAccount.builder(VoipConnectionService.ACCOUNT_2, "Account 2")
                            .addSupportedUriScheme("tel")
                            .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
                            .build();

            telecomManager.registerPhoneAccount(account1);
            telecomManager.registerPhoneAccount(account2);
            Log.i(TAG, "Registered accounts");
        } else if ("PLACE_CALL".equals(action)) {
            Bundle extras = new Bundle();
            extras.putParcelable(
                    TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, VoipConnectionService.ACCOUNT_1);
            telecomManager.placeCall(VoipConnectionService.DEFAULT_ADDRESS, extras);
            Log.i(TAG, "Placed outgoing call for ACCOUNT_1");
        } else if ("RECEIVE_CALL".equals(action)) {
            Bundle extras = new Bundle();
            extras.putParcelable(
                    TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, VoipConnectionService.ACCOUNT_2);
            Bundle clientExtras = new Bundle();
            clientExtras.putString("CallerName", "Caller 2");
            extras.putBundle(TelecomManager.EXTRA_INCOMING_CALL_EXTRAS, clientExtras);

            telecomManager.addNewIncomingCall(VoipConnectionService.ACCOUNT_2, extras);
            Log.i(TAG, "Added incoming call for ACCOUNT_2");
        } else if ("HANGUP_CALLS".equals(action)) {
            VoipConnectionService.disconnectAll();
            Log.i(TAG, "Disconnected all calls");
        } else if ("UNREGISTER_ACCOUNTS".equals(action)) {
            telecomManager.unregisterPhoneAccount(VoipConnectionService.ACCOUNT_1);
            telecomManager.unregisterPhoneAccount(VoipConnectionService.ACCOUNT_2);
            Log.i(TAG, "Unregistered accounts");
        }
    }
}
