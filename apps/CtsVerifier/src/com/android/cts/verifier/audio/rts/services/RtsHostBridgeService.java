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

package com.android.cts.verifier.audio.rts.services;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.util.Log;

import com.android.cts.audiorts.proto.RigControlServiceGrpc;
import com.android.cts.audiorts.proto.TestSyncServiceGrpc;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;

/**
 * Bound Service that establishes the network channel transport bridge connecting the Android DUT to
 * the host workstation gRPC server environment. Optimized to support safe mid-run dynamic port
 * hot-swaps and exposes raw stubs for TestSyncService and RigControlService.
 */
public class RtsHostBridgeService extends Service {
    private static final String TAG = "RtsHostBridgeService";

    private final IBinder mBinder = new LocalBinder();
    private ManagedChannel mChannel;
    private TestSyncServiceGrpc.TestSyncServiceBlockingStub mTestSyncStub;
    private RigControlServiceGrpc.RigControlServiceBlockingStub mRigControlStub;

    private String mActiveHost;
    private int mActivePort = -1;

    public class LocalBinder extends Binder {
        public RtsHostBridgeService getService() {
            return RtsHostBridgeService.this;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
    }

    @Override
    public void onDestroy() {
        shutdownActiveChannel();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        Log.d(TAG, "onBind client connection request registered.");
        return mBinder;
    }

    /**
     * Explicit interface configuration method allowing clients to dynamic-swap connection endpoints
     * on the fly between sequential test runs with zero parameters cache collisions.
     */
    public synchronized void initializeChannel(String host, int port) {
        if (mChannel != null && host.equals(mActiveHost) && port == mActivePort) {
            Log.d(
                    TAG,
                    "initializeChannel: Reusing active stable gRPC channel to "
                            + host
                            + ":"
                            + port);
            return;
        }

        if (mChannel != null) {
            Log.i(
                    TAG,
                    "initializeChannel: Target endpoint shifted from "
                            + mActiveHost
                            + ":"
                            + mActivePort
                            + " to "
                            + host
                            + ":"
                            + port
                            + ". Hot-swapping socket channel...");
            shutdownActiveChannel();
        }

        mActiveHost = host;
        mActivePort = port;
        Log.d(TAG, "Initializing fresh gRPC channel connection pointing to " + host + ":" + port);
        try {
            mChannel = ManagedChannelBuilder.forAddress(host, port).usePlaintext().build();
            mTestSyncStub = TestSyncServiceGrpc.newBlockingStub(mChannel);
            mRigControlStub = RigControlServiceGrpc.newBlockingStub(mChannel);
        } catch (Exception e) {
            Log.e(TAG, "Failed to construct new gRPC ManagedChannel client stubs: ", e);
            shutdownActiveChannel();
        }
    }

    private synchronized void shutdownActiveChannel() {
        if (mChannel != null) {
            Log.d(TAG, "Shutting down active connection sockets channel...");
            try {
                mChannel.shutdown();
            } catch (Exception e) {
                Log.e(TAG, "Error releasing channel transport resources: ", e);
            }
            mChannel = null;
        }
        mTestSyncStub = null;
        mRigControlStub = null;
        mActiveHost = null;
        mActivePort = -1;
    }

    public synchronized TestSyncServiceGrpc.TestSyncServiceBlockingStub getTestSyncStub() {
        return mTestSyncStub;
    }

    public synchronized RigControlServiceGrpc.RigControlServiceBlockingStub getRigControlStub() {
        return mRigControlStub;
    }
}
