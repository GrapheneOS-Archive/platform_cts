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

package com.android.cts.verifier.audio.rts.base;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.NonNull;

import com.android.cts.audiorts.proto.EndTestRequest;
import com.android.cts.audiorts.proto.PullTestResultsRequest;
import com.android.cts.audiorts.proto.PullTestResultsResponse;
import com.android.cts.audiorts.proto.RegisterRtsTestsRequest;
import com.android.cts.audiorts.proto.RegisterRtsTestsResponse;
import com.android.cts.audiorts.proto.ReportResultSyncStatusRequest;
import com.android.cts.audiorts.proto.ReportResultSyncStatusResponse;
import com.android.cts.audiorts.proto.RigControlServiceGrpc;
import com.android.cts.audiorts.proto.RtsTestEntry;
import com.android.cts.audiorts.proto.RtsTestResult;
import com.android.cts.audiorts.proto.StartTestRequest;
import com.android.cts.audiorts.proto.TestSyncServiceGrpc;
import com.android.cts.verifier.audio.rts.services.RtsHostBridgeService;
import com.android.cts.verifier.audio.rts.utils.RtsTestUtils;

import java.util.List;
import java.util.Objects;

/**
 * Android-style connection proxy class that orchestrates bindings to the remote bridge service,
 * passing dynamic intent endpoints parameters continuously between distinct runs.
 */
public class RtsHostConnection implements HostConnectionBridge {
    private static final String TAG = "RtsHostConnection";

    private RtsHostBridgeService mHostBridgeService;
    private boolean mIsBound = false;
    private final Context mContext;
    private volatile HostConnectionBridge.Listener mListener;

    private String mTargetHost;
    private int mTargetPort = -1;

    public RtsHostConnection(Context context) {
        this(context, null);
    }

    public RtsHostConnection(Context context, HostConnectionBridge.Listener listener) {
        mContext = context.getApplicationContext();
        mListener = listener;
    }

    @Override
    public void setListener(HostConnectionBridge.Listener listener) {
        mListener = listener;
    }

    @Override
    public synchronized boolean bind(String host, int port) {
        mTargetHost = host;
        mTargetPort = port;

        if (mIsBound) {
            Log.d(
                    TAG,
                    "Already bound to RtsHostBridgeService. Triggering direct connection"
                            + " re-initialization.");
            if (mHostBridgeService != null) {
                mHostBridgeService.initializeChannel(mTargetHost, mTargetPort);
            }
            if (mListener != null) {
                mListener.onServiceConnected();
            }
            return true;
        }

        Log.d(
                TAG,
                "Binding active connection tether to RtsHostBridgeService: " + host + ":" + port);
        Intent intent = new Intent(mContext, RtsHostBridgeService.class);
        return mContext.bindService(intent, mConnection, Context.BIND_AUTO_CREATE);
    }

    @Override
    public synchronized void unbind() {
        if (mIsBound) {
            mContext.unbindService(mConnection);
            mIsBound = false;
        }
        mHostBridgeService = null;
        mTargetHost = null;
        mTargetPort = -1;
    }

    @Override
    public boolean isBound() {
        return mIsBound;
    }

    public synchronized TestSyncServiceGrpc.TestSyncServiceBlockingStub getTestSyncStub() {
        return (mHostBridgeService != null) ? mHostBridgeService.getTestSyncStub() : null;
    }

    public synchronized RigControlServiceGrpc.RigControlServiceBlockingStub getRigControlStub() {
        return (mHostBridgeService != null) ? mHostBridgeService.getRigControlStub() : null;
    }

    @Override
    public boolean registerRtsTestTargets(List<RtsTestEntry> entries, @NonNull String displayMode) {
        Objects.requireNonNull(displayMode, "displayMode must not be null");
        TestSyncServiceGrpc.TestSyncServiceBlockingStub stub = getTestSyncStub();
        if (stub != null && entries != null) {
            RegisterRtsTestsRequest request =
                    RegisterRtsTestsRequest.newBuilder()
                            .addAllRtsTestEntries(entries)
                            .setDisplayMode(displayMode)
                            .setBuildFingerprint(Build.FINGERPRINT)
                            .setCtsvMetadata(RtsTestUtils.getCtsvMetadata(mContext))
                            .build();
            RegisterRtsTestsResponse response = stub.registerRtsTests(request);
            return response != null && response.getAcknowledged();
        }
        return false;
    }

    @Override
    public void reportTestResult(RtsTestResult result) {
        TestSyncServiceGrpc.TestSyncServiceBlockingStub stub = getTestSyncStub();
        if (stub != null) {
            EndTestRequest request = EndTestRequest.newBuilder().setResult(result).build();
            stub.endTest(request);
        }
    }

    @Override
    public void startTest(String testFqcn) {
        TestSyncServiceGrpc.TestSyncServiceBlockingStub stub = getTestSyncStub();
        if (stub != null) {
            StartTestRequest request = StartTestRequest.newBuilder().setTestFqcn(testFqcn).build();
            stub.startTest(request);
        }
    }

    @Override
    public PullTestResultsResponse pullTestResults() {
        TestSyncServiceGrpc.TestSyncServiceBlockingStub stub = getTestSyncStub();
        if (stub != null) {
            return stub.pullTestResults(PullTestResultsRequest.newBuilder().build());
        }
        return null;
    }

    @Override
    public boolean reportResultSyncStatus(boolean success, int syncedCount, String errorMessage) {
        TestSyncServiceGrpc.TestSyncServiceBlockingStub stub = getTestSyncStub();
        if (stub != null) {
            ReportResultSyncStatusRequest.Builder builder =
                    ReportResultSyncStatusRequest.newBuilder()
                            .setSuccess(success)
                            .setSyncedCount(syncedCount);
            if (errorMessage != null) {
                builder.setErrorMessage(errorMessage);
            }
            ReportResultSyncStatusResponse response = stub.reportResultSyncStatus(builder.build());
            return response != null && response.getAcknowledged();
        }
        return false;
    }

    private final ServiceConnection mConnection =
            new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName className, IBinder service) {
                    Log.d(
                            TAG,
                            "onServiceConnected: Binder connection confirmed. Dynamic configuring"
                                    + " target channels...");
                    RtsHostBridgeService.LocalBinder binder =
                            (RtsHostBridgeService.LocalBinder) service;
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
