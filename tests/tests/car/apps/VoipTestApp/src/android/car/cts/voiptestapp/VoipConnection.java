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

import android.content.Context;
import android.telecom.CallAudioState;
import android.telecom.Connection;
import android.telecom.DisconnectCause;
import android.telecom.TelecomManager;
import android.util.Log;

/** Connection with extensions for VOIP call functionality, without hold support. */
public class VoipConnection extends Connection {

    private static final String TAG = "CAR.VoipConnection";

    public VoipConnection(Context context) {
        setConnectionProperties(PROPERTY_SELF_MANAGED);
        setCallerDisplayName("Caller", TelecomManager.PRESENTATION_ALLOWED);
        // Do NOT set CAPABILITY_HOLD or CAPABILITY_SUPPORT_HOLD
        setConnectionCapabilities(CAPABILITY_MUTE);
    }

    @Override
    public void onShowIncomingCallUi() {
        Log.i(TAG, "onShowIncomingCallUi");
    }

    @Override
    public void onCallAudioStateChanged(CallAudioState state) {
        Log.i(TAG, "onCallAudioStateChanged");
    }

    @Override
    public void onAnswer() {
        Log.i(TAG, "onAnswer");
        setActive();
    }

    @Override
    public void onReject() {
        Log.i(TAG, "onReject");
        onDisconnect();
    }

    @Override
    public void onAbort() {
        Log.i(TAG, "onAbort");
        destroy();
        VoipConnectionService.removeConnection(this);
    }

    @Override
    public void onDisconnect() {
        Log.i(TAG, "onDisconnect");
        setDisconnected(new DisconnectCause(DisconnectCause.LOCAL));
        destroy();
        VoipConnectionService.removeConnection(this);
    }
}
