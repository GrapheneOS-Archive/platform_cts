/*
 * Copyright (C) 2023 The Android Open Source Project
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
package android.telecom.cts.apps.connectionservicevoipappmain;

import android.content.Intent;
import android.os.Bundle;
import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.ConnectionService;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telecom.cts.apps.AttributesUtil;
import android.telecom.cts.apps.VoipConnection;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

public class VoipConnectionServiceMain extends ConnectionService {
    private static final String TAG = VoipConnectionServiceMain.class.getSimpleName();
    public static VoipConnectionServiceMain sConnectionService;
    public static VoipConnection sLastConnection = null;
    public static ConnectionRequest sLastFailedRequest = null;
    public static CountDownLatch sCreateOutgoingConnectionLatch = new CountDownLatch(1);
    public static final List<VoipConnection> sOngoingConnections = new ArrayList<>();

    @Override
    public void onBindClient(Intent intent) {
        Log.i(TAG, String.format("onBindClient: intent=[%s]", intent));
        sConnectionService = this;
        sLastConnection = null;
        sOngoingConnections.clear();
        // sLastFailedRequest needs to be cleaned up by the control interface for verification after
        // unbind in some cases.
        sCreateOutgoingConnectionLatch = new CountDownLatch(1);
    }

    @Override
    public boolean onUnbind(Intent intent) {
        Log.i(TAG, String.format("onUnbind: intent=[%s]", intent));
        if (!intent.getBooleanExtra("android.telecom.extra.IS_BAL_BINDING", false)) {
            sConnectionService = null;
            sLastConnection = null;
            sOngoingConnections.clear();
            // sLastFailedRequest needs to be cleaned up by the control interface for verification
            // after unbind in some cases.
            sCreateOutgoingConnectionLatch = new CountDownLatch(1);
        }
        return super.onUnbind(intent);
    }

    @Override
    public Connection onCreateOutgoingConnection(PhoneAccountHandle connectionManagerPhoneAccount,
            ConnectionRequest request) {
        Log.i(TAG, String.format("onCreateOutgoingConnection: account=[%s], request=[%s]",
                connectionManagerPhoneAccount, request));
        return createConnection(request, true);
    }

    @Override
    public void onCreateOutgoingConnectionFailed(PhoneAccountHandle connectionManagerPhoneAccount,
            ConnectionRequest request) {
        Log.i(TAG, String.format("onCreateOutgoingConnectionFailed: account=[%s], request=[%s]",
                connectionManagerPhoneAccount, request));
        sLastFailedRequest = request;
        super.onCreateOutgoingConnectionFailed(connectionManagerPhoneAccount, request);
    }

    @Override
    public Connection onCreateIncomingConnection(PhoneAccountHandle connectionManagerPhoneAccount,
            ConnectionRequest request) {
        Log.i(TAG, String.format("onCreateIncomingConnection: account=[%s], request=[%s]",
                connectionManagerPhoneAccount, request));
        return createConnection(request, false);
    }

    @Override
    public void onCreateIncomingConnectionFailed(PhoneAccountHandle connectionManagerPhoneAccount,
            ConnectionRequest request) {
        Log.i(TAG, String.format("onCreateIncomingConnectionFailed: account=[%s], request=[%s]",
                connectionManagerPhoneAccount, request));
        sLastFailedRequest = request;
        super.onCreateIncomingConnectionFailed(connectionManagerPhoneAccount, request);
    }

    private Connection createConnection(ConnectionRequest request, boolean isOutgoing) {
        java.util.Iterator<VoipConnection> it = sOngoingConnections.iterator();
        while (it.hasNext()) {
            if (it.next().getState() == Connection.STATE_DISCONNECTED) {
                it.remove();
            }
        }

        VoipConnection connection = new VoipConnection(getApplicationContext(), isOutgoing);
        connection.setOngoingConnections(sOngoingConnections);
        for (VoipConnection c : sOngoingConnections) {
            c.attachOngoingConnection(connection);
        }
        sOngoingConnections.add(connection);
        sLastConnection = connection;
        if (isOutgoing) {
            connection.setDialing();
        } else {
            connection.setRinging();
        }
        setHoldCapabilitiesIfPresent(request, connection);
        connection.setAddress(request.getAddress(), TelecomManager.PRESENTATION_ALLOWED);
        connection.setAudioModeIsVoip(true);
        return connection;
    }

    private void setHoldCapabilitiesIfPresent(ConnectionRequest request, Connection connection) {
        Bundle e = request.getExtras();

        if (e == null) {
            Log.w(TAG, "createConnection: request extras are NULL");
        } else {
            if (request.getExtras().containsKey(TelecomManager.EXTRA_CALL_SUBJECT)
                    && request.getExtras()
                            .getString(TelecomManager.EXTRA_CALL_SUBJECT, "")
                            .contains(AttributesUtil.SUPPORTS_HOLD_CALL_SUBJECT_VALUE)) {
                connection.setConnectionCapabilities(
                        Connection.CAPABILITY_HOLD | Connection.CAPABILITY_SUPPORT_HOLD);
            }
        }
    }
}
