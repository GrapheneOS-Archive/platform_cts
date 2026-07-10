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

import android.content.ComponentName;
import android.net.Uri;
import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.ConnectionService;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;

/**
 * ConnectionService implementation for the CTS automated tests to handle self-managed VoIP calls.
 */
public class VoipConnectionService extends ConnectionService {

    private static final String TAG = "CAR.VoipConnectionService";
    public static final String PACKAGE_NAME = "android.car.cts.voiptestapp";

    public static final PhoneAccountHandle ACCOUNT_1 =
            new PhoneAccountHandle(
                    new ComponentName(PACKAGE_NAME, VoipConnectionService.class.getName()),
                    "ACCOUNT_1",
                    android.os.Process.myUserHandle());

    public static final PhoneAccountHandle ACCOUNT_2 =
            new PhoneAccountHandle(
                    new ComponentName(PACKAGE_NAME, VoipConnectionService2.class.getName()),
                    "ACCOUNT_2",
                    android.os.Process.myUserHandle());

    public static final Uri DEFAULT_ADDRESS = Uri.fromParts("tel", "1234567890", null);

    private static final List<VoipConnection> sConnections = new ArrayList<>();

    public static void disconnectAll() {
        List<VoipConnection> connectionsCopy;
        synchronized (sConnections) {
            connectionsCopy = new ArrayList<>(sConnections);
        }
        for (VoipConnection connection : connectionsCopy) {
            connection.onDisconnect();
        }
    }

    public static void removeConnection(VoipConnection connection) {
        synchronized (sConnections) {
            sConnections.remove(connection);
        }
    }

    @Override
    public Connection onCreateOutgoingConnection(
            PhoneAccountHandle connectionManagerPhoneAccount, ConnectionRequest request) {
        Log.i(TAG, "onCreateOutgoingConnection");
        VoipConnection connection = new VoipConnection(getApplicationContext());
        connection.setAddress(
                request.getAddress() == null ? DEFAULT_ADDRESS : request.getAddress(),
                TelecomManager.PRESENTATION_ALLOWED);
        connection.setActive();
        synchronized (sConnections) {
            sConnections.add(connection);
        }
        return connection;
    }

    @Override
    public Connection onCreateIncomingConnection(
            PhoneAccountHandle connectionManagerPhoneAccount, ConnectionRequest request) {
        Log.i(TAG, "onCreateIncomingConnection");
        VoipConnection connection = new VoipConnection(getApplicationContext());
        connection.setAddress(
                request.getAddress() == null ? DEFAULT_ADDRESS : request.getAddress(),
                TelecomManager.PRESENTATION_ALLOWED);
        connection.setRinging();
        synchronized (sConnections) {
            sConnections.add(connection);
        }
        return connection;
    }
}
