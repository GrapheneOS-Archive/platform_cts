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

import androidx.annotation.WorkerThread;

import com.android.cts.audiorts.proto.RigCapability;
import com.android.cts.audiorts.proto.SoundType;

/**
 * Controller bridge interface abstracting physical hardware rig control operations from Android.
 * Enables RtsTestRunner and client tests to control physical peripherals on both real devices and
 * mock test fakes.
 */
public interface RtsRigControllerBridge {

    /**
     * Requests the host to connect or disconnect a specific physical rig peripheral or instrument.
     *
     * @param capability The target physical capability (e.g. RIG_CAPABILITY_USB_HEADSET,
     *     RIG_CAPABILITY_HDMI, RIG_CAPABILITY_REFERENCE_MIC).
     * @param connected {@code true} to connect/route the peripheral to the DUT, {@code false} to
     *     disconnect.
     * @return {@code true} if the peripheral connection state was successfully set by the host rig.
     */
    @WorkerThread
    boolean setPeripheralConnection(RigCapability capability, boolean connected);

    /**
     * Resets all physical rig peripherals and instruments to their default disconnected state.
     *
     * @return {@code true} if the rig state reset was confirmed by the host.
     */
    @WorkerThread
    boolean resetRigState();

    /**
     * Starts acoustic sound playback on the physical rig's speaker for the given sound type.
     *
     * @param soundType The acoustic sound type (e.g. SINE_WAVE_1KHZ, HIFI_ULTRASOUND, WHITE_NOISE,
     *     PINK_NOISE).
     * @return {@code true} if the sound playback command was confirmed by the host rig.
     */
    @WorkerThread
    boolean playSound(SoundType soundType);

    /**
     * Stops any active acoustic sound playback on the physical rig's speaker (silence).
     *
     * @return {@code true} if the stop sound command was confirmed by the host rig.
     */
    @WorkerThread
    boolean stopSound();
}
