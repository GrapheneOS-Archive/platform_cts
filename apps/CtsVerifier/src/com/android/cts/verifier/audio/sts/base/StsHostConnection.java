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

package com.android.cts.verifier.audio.sts.base;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.util.Log;

import com.android.cts.audiosts.proto.EndTestRequest;
import com.android.cts.audiosts.proto.StartTestRequest;
import com.android.cts.audiosts.proto.StsTestResult;
import com.android.cts.audiosts.proto.TestSyncServiceGrpc;
import com.android.cts.verifier.audio.sts.services.StsHostBridgeService;

/**
 * Android-style connection proxy class that orchestrates bindings to the remote bridge service,
 * passing dynamic intent endpoints parameters continuously between distinct runs.
 */
public class StsHostConnection {
    private static final String TAG = "StsHostConnection";

    private StsHostBridgeService mHostBridgeService;
    private boolean mIsBound = false;
    private final Context mContext;
    private final Listener mListener;

    private String mTargetHost;
    private int mTargetPort = -1;

    public interface Listener {
        void onServiceConnected();

        void onServiceDisconnected();
    }

    public StsHostConnection(Context context, Listener listener) {
        mContext = context.getApplicationContext();
        mListener = listener;
    }

    public synchronized void bind(String host, int port) {
        mTargetHost = host;
        mTargetPort = port;

        if (mIsBound) {
            Log.d(
                    TAG,
                    "Already bound to StsHostBridgeService. Triggering direct connection"
                        + " re-initialization.");
            if (mHostBridgeService != null) {
                mHostBridgeService.initializeChannel(mTargetHost, mTargetPort);
            }
            if (mListener != null) {
                mListener.onServiceConnected();
            }
            return;
        }

        Log.d(
                TAG,
                "Binding active connection tether to StsHostBridgeService: " + host + ":" + port);
        Intent intent = new Intent(mContext, StsHostBridgeService.class);
        mContext.bindService(intent, mConnection, Context.BIND_AUTO_CREATE);
    }

    public synchronized void unbind() {
        if (mIsBound) {
            mContext.unbindService(mConnection);
            mIsBound = false;
        }
        mHostBridgeService = null;
        mTargetHost = null;
        mTargetPort = -1;
    }

    public boolean isBound() {
        return mIsBound;
    }

    public synchronized TestSyncServiceGrpc.TestSyncServiceBlockingStub getTestSyncStub() {
        return (mHostBridgeService != null) ? mHostBridgeService.getTestSyncStub() : null;
    }

    public void reportTestResult(String testId, StsTestResult result) {
        TestSyncServiceGrpc.TestSyncServiceBlockingStub stub = getTestSyncStub();
        if (stub != null) {
            EndTestRequest request =
                    EndTestRequest.newBuilder().setTestName(testId).setResult(result).build();
            stub.endTest(request);
        }
    }

    public void startTest(String testId) {
        TestSyncServiceGrpc.TestSyncServiceBlockingStub stub = getTestSyncStub();
        if (stub != null) {
            StartTestRequest request = StartTestRequest.newBuilder().setTestName(testId).build();
            stub.startTest(request);
        }
    }

    private final ServiceConnection mConnection =
            new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName className, IBinder service) {
                    Log.d(
                            TAG,
                            "onServiceConnected: Binder connection confirmed. Dynamic configuring"
                                + " target channels...");
                    StsHostBridgeService.LocalBinder binder =
                            (StsHostBridgeService.LocalBinder) service;
                    mHostBridgeService = binder.getService();
                    mIsBound = true;

                    // Safely configure or hot-swap the active channel endpoint target on the fly!
                    if (mHostBridgeService != null) {
                        mHostBridgeService.initializeChannel(mTargetHost, mTargetPort);
                    }

                    if (mListener != null) {
                        mListener.onServiceConnected();
                    }
                }

                @Override
                public void onServiceDisconnected(ComponentName arg0) {
                    Log.w(TAG, "onServiceDisconnected: Bound session torn down unexpectedly.");
                    mIsBound = false;
                    mHostBridgeService = null;
                    if (mListener != null) {
                        mListener.onServiceDisconnected();
                    }
                }
            };
}
