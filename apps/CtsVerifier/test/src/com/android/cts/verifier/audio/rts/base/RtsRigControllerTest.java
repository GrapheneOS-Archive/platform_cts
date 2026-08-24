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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.cts.audiorts.proto.PlaySoundRequest;
import com.android.cts.audiorts.proto.ResetRigRequest;
import com.android.cts.audiorts.proto.RigCapability;
import com.android.cts.audiorts.proto.RigControlResponse;
import com.android.cts.audiorts.proto.RigControlServiceGrpc;
import com.android.cts.audiorts.proto.SetPeripheralConnectionRequest;
import com.android.cts.audiorts.proto.SoundType;
import com.android.cts.audiorts.proto.StopSoundRequest;

import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Ravenwood unit tests verifying {@link RtsRigController} gRPC communication, configurable backoff
 * retry policies, and {@link FakeRtsRigControllerBridge} behavior using in-process gRPC server.
 */
@RunWith(AndroidJUnit4.class)
public class RtsRigControllerTest {

    private Server mInProcessServer;
    private ManagedChannel mInProcessChannel;
    private TestRigControlServiceImpl mFakeService;

    private RtsRigController mRigController;
    private FakeRtsRigControllerBridge mFakeRigController;

    private static class TestRigControlServiceImpl
            extends RigControlServiceGrpc.RigControlServiceImplBase {
        final AtomicInteger setPeripheralAttempts = new AtomicInteger(0);
        final AtomicInteger resetRigAttempts = new AtomicInteger(0);
        final AtomicInteger playSoundAttempts = new AtomicInteger(0);
        final AtomicInteger stopSoundAttempts = new AtomicInteger(0);
        final AtomicBoolean lastRequestedConnected = new AtomicBoolean(false);
        final AtomicReference<SoundType> lastRequestedSoundType = new AtomicReference<>();

        int failuresBeforeSuccess = 0;
        boolean permanentFailure = false;
        boolean hostSuccessFlag = true;
        String hostErrorMessage = "";

        @Override
        public void setPeripheralConnection(
                SetPeripheralConnectionRequest request,
                StreamObserver<RigControlResponse> responseObserver) {
            int attempt = setPeripheralAttempts.incrementAndGet();
            lastRequestedConnected.set(request.getConnected());

            if (permanentFailure || attempt <= failuresBeforeSuccess) {
                responseObserver.onError(
                        Status.UNAVAILABLE
                                .withDescription("Simulated transient error")
                                .asRuntimeException());
                return;
            }

            RigControlResponse response =
                    RigControlResponse.newBuilder()
                            .setSuccess(hostSuccessFlag)
                            .setErrorMessage(hostErrorMessage)
                            .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        }

        @Override
        public void resetRig(
                ResetRigRequest request, StreamObserver<RigControlResponse> responseObserver) {
            int attempt = resetRigAttempts.incrementAndGet();
            if (permanentFailure || attempt <= failuresBeforeSuccess) {
                responseObserver.onError(
                        Status.UNAVAILABLE
                                .withDescription("Simulated transient error")
                                .asRuntimeException());
                return;
            }

            RigControlResponse response =
                    RigControlResponse.newBuilder()
                            .setSuccess(hostSuccessFlag)
                            .setErrorMessage(hostErrorMessage)
                            .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        }

        @Override
        public void playSound(
                PlaySoundRequest request, StreamObserver<RigControlResponse> responseObserver) {
            int attempt = playSoundAttempts.incrementAndGet();
            lastRequestedSoundType.set(request.getSoundType());

            if (permanentFailure || attempt <= failuresBeforeSuccess) {
                responseObserver.onError(
                        Status.UNAVAILABLE
                                .withDescription("Simulated transient error")
                                .asRuntimeException());
                return;
            }

            RigControlResponse response =
                    RigControlResponse.newBuilder()
                            .setSuccess(hostSuccessFlag)
                            .setErrorMessage(hostErrorMessage)
                            .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        }

        @Override
        public void stopSound(
                StopSoundRequest request, StreamObserver<RigControlResponse> responseObserver) {
            int attempt = stopSoundAttempts.incrementAndGet();
            if (permanentFailure || attempt <= failuresBeforeSuccess) {
                responseObserver.onError(
                        Status.UNAVAILABLE
                                .withDescription("Simulated transient error")
                                .asRuntimeException());
                return;
            }

            RigControlResponse response =
                    RigControlResponse.newBuilder()
                            .setSuccess(hostSuccessFlag)
                            .setErrorMessage(hostErrorMessage)
                            .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        }
    }

    @Before
    public void setUp() throws Exception {
        String serverName = InProcessServerBuilder.generateName();
        mFakeService = new TestRigControlServiceImpl();

        mInProcessServer =
                InProcessServerBuilder.forName(serverName)
                        .directExecutor()
                        .addService(mFakeService)
                        .build()
                        .start();

        mInProcessChannel = InProcessChannelBuilder.forName(serverName).directExecutor().build();

        RigControlServiceGrpc.RigControlServiceBlockingStub stub =
                RigControlServiceGrpc.newBlockingStub(mInProcessChannel);

        mRigController = new RtsRigController(stub);
        mFakeRigController = new FakeRtsRigControllerBridge();
    }

    @After
    public void tearDown() throws Exception {
        if (mInProcessChannel != null) {
            mInProcessChannel.shutdownNow();
        }
        if (mInProcessServer != null) {
            mInProcessServer.shutdownNow();
        }
    }

    @Test
    public void testSetPeripheralConnection_success() {
        boolean result =
                mRigController.setPeripheralConnection(
                        RigCapability.RIG_CAPABILITY_USB_HEADSET, true);

        assertTrue("Expected setPeripheralConnection to succeed", result);
        assertEquals(1, mFakeService.setPeripheralAttempts.get());
        assertTrue(mFakeService.lastRequestedConnected.get());
    }

    @Test
    public void testSetPeripheralConnection_disconnect_success() {
        boolean result =
                mRigController.setPeripheralConnection(
                        RigCapability.RIG_CAPABILITY_USB_HEADSET, false);

        assertTrue("Expected setPeripheralConnection disconnect to succeed", result);
        assertEquals(1, mFakeService.setPeripheralAttempts.get());
        assertFalse(mFakeService.lastRequestedConnected.get());
    }

    @Test
    public void testSetPeripheralConnection_transientFailureRetriesAndSucceeds() {
        // Fail first 2 attempts with UNAVAILABLE, 3rd attempt succeeds
        mFakeService.failuresBeforeSuccess = 2;

        boolean result =
                mRigController.setPeripheralConnection(RigCapability.RIG_CAPABILITY_HDMI, true);

        assertTrue("Expected setPeripheralConnection to succeed after retries", result);
        assertEquals(3, mFakeService.setPeripheralAttempts.get());
    }

    @Test
    public void testSetPeripheralConnection_persistentFailureReturnsFalse() {
        mFakeService.permanentFailure = true;

        boolean result =
                mRigController.setPeripheralConnection(
                        RigCapability.RIG_CAPABILITY_USB_REFERENCE_MIC, true);

        assertFalse(
                "Expected setPeripheralConnection to return false after exhausting retries",
                result);
        assertEquals(3, mFakeService.setPeripheralAttempts.get());
    }

    @Test
    public void testSetPeripheralConnection_hostReturnsSuccessFalse_returnsFalse() {
        mFakeService.hostSuccessFlag = false;
        mFakeService.hostErrorMessage = "Physical USB switch error";

        boolean result =
                mRigController.setPeripheralConnection(
                        RigCapability.RIG_CAPABILITY_USB_HEADSET, true);

        assertFalse("Expected failure when host returns success=false", result);
        assertEquals(3, mFakeService.setPeripheralAttempts.get());
    }

    @Test
    public void testSetPeripheralConnection_unspecifiedCapability_returnsFalse() {
        boolean result =
                mRigController.setPeripheralConnection(
                        RigCapability.RIG_CAPABILITY_UNSPECIFIED, true);

        assertFalse("Expected setPeripheralConnection to reject UNSPECIFIED capability", result);
        assertEquals(0, mFakeService.setPeripheralAttempts.get());
    }

    @Test
    public void testCustomConstructor_customMaxAttemptsAndFastBackoff() {
        RigControlServiceGrpc.RigControlServiceBlockingStub stub =
                RigControlServiceGrpc.newBlockingStub(mInProcessChannel);
        // Custom controller with maxAttempts = 1, initialBackoff = 10ms, timeout = 2s
        RtsRigController customController = new RtsRigController(stub, 1, 10L, 2L);

        mFakeService.permanentFailure = true;

        boolean result =
                customController.setPeripheralConnection(RigCapability.RIG_CAPABILITY_HDMI, true);

        assertFalse("Expected failure after single attempt", result);
        assertEquals(1, mFakeService.setPeripheralAttempts.get());
    }

    @Test
    public void testResetRigState_success() {
        boolean result = mRigController.resetRigState();

        assertTrue("Expected resetRigState to succeed", result);
        assertEquals(1, mFakeService.resetRigAttempts.get());
    }

    @Test
    public void testResetRigState_persistentFailure_returnsFalse() {
        mFakeService.permanentFailure = true;

        boolean result = mRigController.resetRigState();

        assertFalse("Expected resetRigState to return false after retries", result);
        assertEquals(3, mFakeService.resetRigAttempts.get());
    }

    @Test
    public void testFakeRtsRigControllerBridge_stateTrackingAndFailureSimulation() {
        assertFalse(mFakeRigController.isConnected(RigCapability.RIG_CAPABILITY_USB_HEADSET));
        assertEquals(0, mFakeRigController.getSetPeripheralCallCount());

        boolean connectSuccess =
                mFakeRigController.setPeripheralConnection(
                        RigCapability.RIG_CAPABILITY_USB_HEADSET, true);
        assertTrue(connectSuccess);
        assertTrue(mFakeRigController.isConnected(RigCapability.RIG_CAPABILITY_USB_HEADSET));
        assertEquals(1, mFakeRigController.getSetPeripheralCallCount());
        assertEquals(
                RigCapability.RIG_CAPABILITY_USB_HEADSET,
                mFakeRigController.getLastSetCapability());
        assertTrue(mFakeRigController.getLastSetConnected());

        // Test failure simulation
        mFakeRigController.setShouldFail(true);
        boolean failSuccess =
                mFakeRigController.setPeripheralConnection(RigCapability.RIG_CAPABILITY_HDMI, true);
        assertFalse("Expected fake to fail when setShouldFail(true)", failSuccess);

        // Test reset
        mFakeRigController.setShouldFail(false);
        boolean resetSuccess = mFakeRigController.resetRigState();
        assertTrue(resetSuccess);
        assertEquals(1, mFakeRigController.getResetCallCount());
        assertFalse(mFakeRigController.isConnected(RigCapability.RIG_CAPABILITY_USB_HEADSET));
    }

    @Test
    public void testPlaySound_allSoundTypes_success() {
        Arrays.stream(SoundType.values())
                .filter(
                        type ->
                                type != SoundType.SOUND_TYPE_UNSPECIFIED
                                        && type != SoundType.UNRECOGNIZED)
                .forEach(
                        soundType -> {
                            mFakeService.playSoundAttempts.set(0);
                            boolean result = mRigController.playSound(soundType);

                            assertTrue(
                                    "Expected playSound to succeed for " + soundType.name(),
                                    result);
                            assertEquals(1, mFakeService.playSoundAttempts.get());
                            assertEquals(soundType, mFakeService.lastRequestedSoundType.get());
                        });
    }

    @Test
    public void testPlaySound_unspecified_returnsFalse() {
        boolean result = mRigController.playSound(SoundType.SOUND_TYPE_UNSPECIFIED);

        assertFalse("Expected playSound to reject UNSPECIFIED sound type", result);
        assertEquals(0, mFakeService.playSoundAttempts.get());
    }

    @Test
    public void testPlaySound_null_returnsFalse() {
        boolean result = mRigController.playSound(null);

        assertFalse("Expected playSound to reject null sound type", result);
        assertEquals(0, mFakeService.playSoundAttempts.get());
    }

    @Test
    public void testPlaySound_transientFailureRetriesAndSucceeds() {
        mFakeService.failuresBeforeSuccess = 2;

        boolean result = mRigController.playSound(SoundType.SOUND_TYPE_SINE_WAVE);

        assertTrue("Expected playSound to succeed after retries", result);
        assertEquals(3, mFakeService.playSoundAttempts.get());
    }

    @Test
    public void testPlaySound_persistentFailure_returnsFalse() {
        mFakeService.permanentFailure = true;

        boolean result = mRigController.playSound(SoundType.SOUND_TYPE_WHITE_NOISE);

        assertFalse("Expected playSound to return false after retries exhausted", result);
        assertEquals(3, mFakeService.playSoundAttempts.get());
    }

    @Test
    public void testStopSound_success() {
        boolean result = mRigController.stopSound();

        assertTrue("Expected stopSound to succeed", result);
        assertEquals(1, mFakeService.stopSoundAttempts.get());
    }

    @Test
    public void testStopSound_persistentFailure_returnsFalse() {
        mFakeService.permanentFailure = true;

        boolean result = mRigController.stopSound();

        assertFalse("Expected stopSound to return false after retries", result);
        assertEquals(3, mFakeService.stopSoundAttempts.get());
    }

    @Test
    public void testFakeRtsRigControllerBridge_playSoundAndStopSound() {
        assertEquals(SoundType.SOUND_TYPE_UNSPECIFIED, mFakeRigController.getActiveSoundType());
        assertEquals(0, mFakeRigController.getPlaySoundCallCount());
        assertEquals(0, mFakeRigController.getStopSoundCallCount());

        boolean playSuccess = mFakeRigController.playSound(SoundType.SOUND_TYPE_PINK_NOISE);
        assertTrue(playSuccess);
        assertEquals(SoundType.SOUND_TYPE_PINK_NOISE, mFakeRigController.getActiveSoundType());
        assertEquals(1, mFakeRigController.getPlaySoundCallCount());

        boolean stopSuccess = mFakeRigController.stopSound();
        assertTrue(stopSuccess);
        assertEquals(SoundType.SOUND_TYPE_UNSPECIFIED, mFakeRigController.getActiveSoundType());
        assertEquals(1, mFakeRigController.getStopSoundCallCount());
    }
}
