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

import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.android.cts.audiorts.proto.PlaySoundRequest;
import com.android.cts.audiorts.proto.ResetRigRequest;
import com.android.cts.audiorts.proto.RigCapability;
import com.android.cts.audiorts.proto.RigControlResponse;
import com.android.cts.audiorts.proto.RigControlServiceGrpc;
import com.android.cts.audiorts.proto.SetPeripheralConnectionRequest;
import com.android.cts.audiorts.proto.SoundType;
import com.android.cts.audiorts.proto.StopSoundRequest;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Production implementation of {@link RtsRigControllerBridge} wrapping gRPC {@link
 * RigControlServiceGrpc.RigControlServiceBlockingStub}. Includes a configurable exponential backoff
 * retry policy for both transient gRPC network errors and application-level host failure responses.
 */
public class RtsRigController implements RtsRigControllerBridge {
    private static final String TAG = "RtsRigController";

    public static final int DEFAULT_MAX_ATTEMPTS = 3;
    public static final long DEFAULT_INITIAL_BACKOFF_MS = 500L;
    public static final double BACKOFF_MULTIPLIER = 2.0;
    public static final long DEFAULT_RPC_TIMEOUT_SECONDS = 5L;

    private final RigControlServiceGrpc.RigControlServiceBlockingStub mStub;
    private final int mMaxAttempts;
    private final long mInitialBackoffMs;
    private final long mRpcTimeoutSeconds;

    @FunctionalInterface
    private interface RpcCallable<T> {
        T call(RigControlServiceGrpc.RigControlServiceBlockingStub stub)
                throws StatusRuntimeException;
    }

    public RtsRigController(@NonNull RigControlServiceGrpc.RigControlServiceBlockingStub stub) {
        this(stub, DEFAULT_MAX_ATTEMPTS, DEFAULT_INITIAL_BACKOFF_MS, DEFAULT_RPC_TIMEOUT_SECONDS);
    }

    public RtsRigController(
            @NonNull RigControlServiceGrpc.RigControlServiceBlockingStub stub,
            int maxAttempts,
            long initialBackoffMs,
            long rpcTimeoutSeconds) {
        mStub = Objects.requireNonNull(stub, "RigControlServiceBlockingStub must not be null");
        mMaxAttempts = maxAttempts;
        mInitialBackoffMs = initialBackoffMs;
        mRpcTimeoutSeconds = rpcTimeoutSeconds;
    }

    @WorkerThread
    @Override
    public boolean setPeripheralConnection(RigCapability capability, boolean connected) {
        if (capability == null || capability == RigCapability.RIG_CAPABILITY_UNSPECIFIED) {
            Log.e(TAG, "Cannot set peripheral connection for UNSPECIFIED capability.");
            return false;
        }

        SetPeripheralConnectionRequest request =
                SetPeripheralConnectionRequest.newBuilder()
                        .setCapability(capability)
                        .setConnected(connected)
                        .build();

        return executeWithRetry(
                "SetPeripheralConnection(" + capability.name() + " -> " + connected + ")",
                stub -> stub.setPeripheralConnection(request));
    }

    @WorkerThread
    @Override
    public boolean resetRigState() {
        ResetRigRequest request = ResetRigRequest.newBuilder().build();
        return executeWithRetry("ResetRigState", stub -> stub.resetRig(request));
    }

    @WorkerThread
    @Override
    public boolean playSound(SoundType soundType) {
        if (soundType == null || soundType == SoundType.SOUND_TYPE_UNSPECIFIED) {
            Log.e(TAG, "Cannot play sound for UNSPECIFIED sound type.");
            return false;
        }

        PlaySoundRequest request = PlaySoundRequest.newBuilder().setSoundType(soundType).build();

        return executeWithRetry(
                "PlaySound(" + soundType.name() + ")", stub -> stub.playSound(request));
    }

    @WorkerThread
    @Override
    public boolean stopSound() {
        StopSoundRequest request = StopSoundRequest.newBuilder().build();
        return executeWithRetry("StopSound", stub -> stub.stopSound(request));
    }

    private boolean executeWithRetry(
            String actionName, RpcCallable<RigControlResponse> rpcCallable) {
        long backoffMs = mInitialBackoffMs;
        for (int attempt = 1; attempt <= mMaxAttempts; attempt++) {
            try {
                Log.d(TAG, actionName + " (Attempt " + attempt + "/" + mMaxAttempts + ")");

                RigControlResponse response =
                        rpcCallable.call(
                                mStub.withDeadlineAfter(mRpcTimeoutSeconds, TimeUnit.SECONDS));

                if (response.getSuccess()) {
                    Log.i(TAG, "Successfully executed: " + actionName);
                    return true;
                }

                Log.w(
                        TAG,
                        "Host returned error for "
                                + actionName
                                + ": "
                                + response.getErrorMessage()
                                + " (Attempt "
                                + attempt
                                + "/"
                                + mMaxAttempts
                                + ")");
            } catch (StatusRuntimeException e) {
                Status.Code code = e.getStatus().getCode();
                Log.w(
                        TAG,
                        "gRPC error ("
                                + code
                                + ") for "
                                + actionName
                                + " (Attempt "
                                + attempt
                                + "/"
                                + mMaxAttempts
                                + "): "
                                + e.getStatus(),
                        e);

                if (code != Status.Code.UNAVAILABLE && code != Status.Code.DEADLINE_EXCEEDED) {
                    Log.e(
                            TAG,
                            "Non-retryable gRPC status "
                                    + code
                                    + " for "
                                    + actionName
                                    + ". Aborting retries.");
                    return false;
                }
            }

            if (attempt < mMaxAttempts) {
                SystemClock.sleep(backoffMs);
                backoffMs = (long) (backoffMs * BACKOFF_MULTIPLIER);
            }
        }

        Log.e(TAG, "Failed " + actionName + " after " + mMaxAttempts + " attempts.");
        return false;
    }
}
