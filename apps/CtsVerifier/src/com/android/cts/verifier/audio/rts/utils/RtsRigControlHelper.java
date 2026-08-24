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

package com.android.cts.verifier.audio.rts.utils;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.cts.audiorts.proto.RigCapability;
import com.android.cts.audiorts.proto.SoundType;
import com.android.cts.verifier.audio.rts.base.RtsRigControllerBridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * High-level helper providing fail-safe hardware rig control, peripheral lifecycle management, and
 * audio device enumeration verification on the DUT.
 */
public class RtsRigControlHelper {
    private static final String TAG = "RtsRigControlHelper";
    private static final long STATE_POLL_TIMEOUT_MS = 8000L;
    private static final long STATE_POLL_INTERVAL_MS = 200L;

    private static final Set<String> IGNORED_HOST_CONTROLLERS = Set.of("teensy");

    private final Context mContext;
    private final RtsRigControllerBridge mRigController;

    public RtsRigControlHelper(
            Context context, @Nullable RtsRigControllerBridge rigControllerBridge) {
        Objects.requireNonNull(context, "context must not be null");
        Context appCtx = context.getApplicationContext();
        mContext = (appCtx != null) ? appCtx : context;
        mRigController = rigControllerBridge;
    }

    private static class AudioDeviceEndpoint {
        AudioDeviceInfo output;
        AudioDeviceInfo input;

        boolean isCompletePair() {
            return output != null && input != null;
        }
    }

    /**
     * Resets the hardware test rig relays to their default open/disconnected state.
     *
     * @return {@code true} if the rig state was reset successfully, {@code false} otherwise.
     */
    public boolean resetRig() {
        if (mRigController == null) {
            Log.w(TAG, "resetRig: RtsRigControllerBridge is null");
            return false;
        }
        Log.i(TAG, "[Reset Rig] Resetting Audio Rig state to default...");
        boolean success = mRigController.resetRigState();
        Log.i(TAG, "[Reset Rig] resetRigState result = " + success);
        return success;
    }

    /**
     * Starts acoustic sound playback on the physical rig's speaker for the given sound type.
     *
     * @param soundType The acoustic sound type (e.g. SINE_WAVE_1KHZ, HIFI_ULTRASOUND, WHITE_NOISE,
     *     PINK_NOISE).
     * @return {@code true} if sound playback was started and confirmed by the host rig.
     */
    public boolean playSound(SoundType soundType) {
        if (mRigController == null) {
            Log.e(TAG, "playSound: RtsRigControllerBridge is null");
            return false;
        }
        if (soundType == null || soundType == SoundType.SOUND_TYPE_UNSPECIFIED) {
            Log.e(TAG, "playSound: soundType must not be null or UNSPECIFIED");
            return false;
        }

        Log.i(TAG, "[Play Sound] Starting sound playback for " + soundType.name() + "...");

        boolean success = mRigController.playSound(soundType);
        Log.i(TAG, "[Play Sound] playSound result = " + success);

        return success;
    }

    /**
     * Stops any active acoustic sound playback on the physical rig's speaker (silence).
     *
     * @return {@code true} if stop sound was confirmed by the host rig.
     */
    public boolean stopSound() {
        if (mRigController == null) {
            Log.e(TAG, "stopSound: RtsRigControllerBridge is null");
            return false;
        }
        Log.i(TAG, "[Stop Sound] Stopping sound playback on rig speaker...");

        boolean success = mRigController.stopSound();
        Log.i(TAG, "[Stop Sound] stopSound result = " + success);

        return success;
    }

    /**
     * Connects a hardware capability via gRPC, verifies its enumeration on the DUT, and returns the
     * matched AudioDeviceInfo.
     */
    @Nullable
    public AudioDeviceInfo connectAndVerify(RigCapability capability) {
        if (mRigController == null) {
            Log.e(TAG, "connectAndVerify: RtsRigControllerBridge is null");
            return null;
        }

        // 1. Take baseline snapshot BEFORE turning ON relay
        Set<Integer> baselinePortIds = takeBaselinePortIds();

        // 2. Switch ON relay via gRPC
        Log.i(TAG, "[Switch ON] Enabling " + capability.name() + "...");
        if (!mRigController.setPeripheralConnection(capability, true)) {
            Log.e(TAG, "Host failed to switch ON " + capability.name());
            return null;
        }

        // 3. Poll for newly added AudioDeviceInfo matching capability
        Log.i(TAG, "[Verification] Checking " + capability.name() + " connection on DUT...");
        return pollForNewlyAddedDevice(baselinePortIds, capability);
    }

    /** Disconnects a hardware capability via gRPC and verifies the target port ID disappeared. */
    public boolean disconnectAndVerify(RigCapability capability, int targetPortId) {
        if (mRigController == null) {
            Log.e(TAG, "disconnectAndVerify: RtsRigControllerBridge is null");
            return false;
        }

        // 1. Switch OFF relay via gRPC
        Log.i(TAG, "[Switch OFF] Disabling " + capability.name() + "...");
        if (!mRigController.setPeripheralConnection(capability, false)) {
            Log.e(TAG, "Host failed to switch OFF " + capability.name());
            return false;
        }

        // 2. Poll for device disappearance
        Log.i(TAG, "[Verification] Checking " + capability.name() + " disconnection on DUT...");
        return pollForDeviceDisappearance(targetPortId);
    }

    /** Generic condition polling wrapper with standard timeout (8s) and sleep interval (200ms). */
    public boolean pollCondition(BooleanSupplier condition) {
        long startTime = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - startTime < STATE_POLL_TIMEOUT_MS) {
            if (condition.getAsBoolean()) {
                return true;
            }
            SystemClock.sleep(STATE_POLL_INTERVAL_MS);
        }
        return condition.getAsBoolean();
    }

    /** Takes a baseline snapshot of active Audio Port IDs before a relay state change. */
    public Set<Integer> takeBaselinePortIds() {
        Set<Integer> portIds = new HashSet<>();
        AudioManager am = mContext.getSystemService(AudioManager.class);
        if (am != null) {
            for (AudioDeviceInfo dev : am.getDevices(AudioManager.GET_DEVICES_ALL)) {
                portIds.add(dev.getId());
            }
        }
        return portIds;
    }

    /**
     * Polls for a newly added AudioDeviceInfo matching capability roles and CTS Verifier pairing
     * rules.
     */
    public AudioDeviceInfo pollForNewlyAddedDevice(
            Set<Integer> baselinePortIds, RigCapability capability) {
        AtomicReference<AudioDeviceInfo> result = new AtomicReference<>();
        boolean found =
                pollCondition(
                        () -> {
                            AudioDeviceInfo dev = findNewlyAddedDevice(baselinePortIds, capability);
                            if (dev != null) {
                                result.set(dev);
                                return true;
                            }
                            return false;
                        });
        return found ? result.get() : null;
    }

    /** Polls until the specific target port ID is no longer present in AudioManager. */
    public boolean pollForDeviceDisappearance(int targetPortId) {
        return pollCondition(() -> !isPortIdPresent(targetPortId));
    }

    /**
     * Finds newly added USB peripheral evaluating complete output+input pairs per card first,
     * falling back to primary role matches, matching CTS Verifier USBAudioPeripheralActivity rules.
     */
    private AudioDeviceInfo findNewlyAddedDevice(
            Set<Integer> baselinePortIds, RigCapability capability) {
        AudioManager am = mContext.getSystemService(AudioManager.class);
        if (am == null) return null;

        List<AudioDeviceInfo> newlyAddedDevices = new ArrayList<>();
        for (AudioDeviceInfo dev : am.getDevices(AudioManager.GET_DEVICES_ALL)) {
            if (!baselinePortIds.contains(dev.getId()) && !isIgnoredHostInterface(dev)) {
                if (Log.isLoggable(TAG, Log.DEBUG)) {
                    Log.d(
                            TAG,
                            String.format(
                                    "Candidate raw device (ID:%d) -> %s (Type: %s)",
                                    dev.getId(),
                                    dev.getProductName(),
                                    getDeviceTypeName(dev.getType())));
                }
                newlyAddedDevices.add(dev);
            }
        }

        if (newlyAddedDevices.isEmpty()) return null;

        // Group newly added devices by ALSA card / address string (matching
        // USBAudioPeripheralActivity)
        Map<String, AudioDeviceEndpoint> devicePairs = new HashMap<>();

        for (AudioDeviceInfo dev : newlyAddedDevices) {
            String cardKey = isUsbDevice(dev) ? getUsbCardNumber(dev) : null;
            if (cardKey == null || cardKey.isEmpty()) {
                cardKey =
                        dev.getAddress() != null && !dev.getAddress().isEmpty()
                                ? dev.getAddress()
                                : "device_" + dev.getId();
            }

            AudioDeviceEndpoint pair =
                    devicePairs.computeIfAbsent(cardKey, k -> new AudioDeviceEndpoint());
            if (dev.isSink() && pair.output == null) pair.output = dev;
            if (dev.isSource() && pair.input == null) pair.input = dev;
        }

        // Single-pass unified capability resolution
        for (AudioDeviceEndpoint pair : devicePairs.values()) {
            AudioDeviceInfo matched = matchDeviceToCapability(capability, pair);
            if (matched != null) {
                return matched;
            }
        }

        return null;
    }

    private static AudioDeviceInfo matchDeviceToCapability(
            RigCapability capability, AudioDeviceEndpoint pair) {
        boolean isUsb =
                (pair.output != null && isUsbDevice(pair.output))
                        || (pair.input != null && isUsbDevice(pair.input));

        return switch (capability) {
            case RIG_CAPABILITY_USB_HEADSET, RIG_CAPABILITY_USB_LOOPBACK -> {
                // Strictly requires full-duplex (both Speaker & Mic on the same card)
                if (isUsb && pair.isCompletePair()) {
                    logDeviceAuditDetails(capability.name() + " [Output/Sink]", pair.output);
                    logDeviceAuditDetails(capability.name() + " [Input/Source]", pair.input);
                    yield pair.output;
                }
                yield null;
            }

            case RIG_CAPABILITY_USB_REFERENCE_MIC -> {
                // Strictly requires capture/source endpoint
                if (isUsb && pair.input != null) {
                    logDeviceAuditDetails(capability.name() + " [Input/Source]", pair.input);
                    yield pair.input;
                }
                yield null;
            }

            case RIG_CAPABILITY_USB_AUX, RIG_CAPABILITY_HDMI -> {
                // TODO: fredjksung - Add HDMI specific detection logic when the rig is ready.
                // Accepts any USB audio peripheral (Sink, Source, or Pair)
                if (isUsb) {
                    if (pair.output != null) {
                        logDeviceAuditDetails(capability.name() + " [Output/Sink]", pair.output);
                    }
                    if (pair.input != null) {
                        logDeviceAuditDetails(capability.name() + " [Input/Source]", pair.input);
                    }
                    yield pair.output != null ? pair.output : pair.input;
                }
                yield null;
            }

            case RIG_CAPABILITY_BUILTIN_SPEAKER -> {
                if (pair.output != null
                        && pair.output.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                    logDeviceAuditDetails(capability.name(), pair.output);
                    yield pair.output;
                }
                yield null;
            }

            case RIG_CAPABILITY_BUILTIN_MIC -> {
                if (pair.input != null
                        && pair.input.getType() == AudioDeviceInfo.TYPE_BUILTIN_MIC) {
                    logDeviceAuditDetails(capability.name(), pair.input);
                    yield pair.input;
                }
                yield null;
            }

            default -> {
                Log.w(
                        TAG,
                        "matchDeviceToCapability: Unsupported or unhandled capability "
                                + capability.name());
                yield null;
            }
        };
    }

    private static String getUsbCardNumber(AudioDeviceInfo devInfo) {
        if (devInfo == null || devInfo.getAddress() == null) return null;
        String address = devInfo.getAddress();
        if (address.contains("card=")) {
            int start = address.indexOf("card=") + 5;
            int end = address.indexOf(";", start);
            return end != -1 ? address.substring(start, end) : address.substring(start);
        }
        return address;
    }

    private static boolean isUsbDevice(AudioDeviceInfo dev) {
        int type = dev.getType();
        return (type == AudioDeviceInfo.TYPE_USB_DEVICE
                || type == AudioDeviceInfo.TYPE_USB_HEADSET);
    }

    private boolean isPortIdPresent(int targetPortId) {
        AudioManager am = mContext.getSystemService(AudioManager.class);
        if (am == null) return false;
        return Arrays.stream(am.getDevices(AudioManager.GET_DEVICES_ALL))
                .anyMatch(dev -> dev.getId() == targetPortId);
    }

    private static boolean isIgnoredHostInterface(AudioDeviceInfo dev) {
        if (dev == null || dev.getProductName() == null) return false;
        String name = dev.getProductName().toString().toLowerCase(Locale.ROOT);
        return IGNORED_HOST_CONTROLLERS.stream().anyMatch(name::contains);
    }

    private static final android.util.SparseArray<String> DEVICE_TYPE_NAMES =
            new android.util.SparseArray<>();

    static {
        for (java.lang.reflect.Field field : AudioDeviceInfo.class.getDeclaredFields()) {
            if (field.getName().startsWith("TYPE_") && field.getType() == int.class) {
                try {
                    DEVICE_TYPE_NAMES.put(field.getInt(null), field.getName());
                } catch (IllegalAccessException | IllegalArgumentException e) {
                    Log.w(TAG, "Failed to reflect AudioDeviceInfo field: " + field.getName(), e);
                }
            }
        }
    }

    private static String getDeviceTypeName(int type) {
        return DEVICE_TYPE_NAMES.get(type, "UNKNOWN");
    }

    private static void logDeviceAuditDetails(String category, AudioDeviceInfo dev) {
        Log.i(
                TAG,
                String.format(
                        "[AUDIT-%s] NEW Audio Device (ID:%d) -> Name: '%s' | Addr: '%s' | Type: %s"
                                + " (%d) | Sink: %b | Source: %b",
                        category,
                        dev.getId(),
                        dev.getProductName(),
                        dev.getAddress(),
                        getDeviceTypeName(dev.getType()),
                        dev.getType(),
                        dev.isSink(),
                        dev.isSource()));
    }
}
