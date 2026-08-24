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

import com.android.cts.audiorts.proto.RigCapability;
import com.android.cts.audiorts.proto.SoundType;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * In-memory test fake implementation of {@link RtsRigControllerBridge} for Ravenwood host-side unit
 * testing. Tracks connected peripheral states and allows simulating hardware/RPC failures.
 */
public class FakeRtsRigControllerBridge implements RtsRigControllerBridge {

    private final Set<RigCapability> mConnectedCapabilities = EnumSet.noneOf(RigCapability.class);
    private SoundType mActiveSoundType = SoundType.SOUND_TYPE_UNSPECIFIED;

    private boolean mShouldFail = false;
    private int mSetPeripheralCallCount = 0;
    private int mResetCallCount = 0;
    private int mPlaySoundCallCount = 0;
    private int mStopSoundCallCount = 0;
    private RigCapability mLastSetCapability = null;
    private Boolean mLastSetConnected = null;

    public synchronized void setShouldFail(boolean shouldFail) {
        mShouldFail = shouldFail;
    }

    public synchronized SoundType getActiveSoundType() {
        return mActiveSoundType;
    }

    public synchronized int getPlaySoundCallCount() {
        return mPlaySoundCallCount;
    }

    public synchronized int getStopSoundCallCount() {
        return mStopSoundCallCount;
    }

    public synchronized Set<RigCapability> getConnectedCapabilities() {
        return Collections.unmodifiableSet(EnumSet.copyOf(mConnectedCapabilities));
    }

    public synchronized boolean isConnected(RigCapability capability) {
        return mConnectedCapabilities.contains(capability);
    }

    public synchronized int getSetPeripheralCallCount() {
        return mSetPeripheralCallCount;
    }

    public synchronized int getResetCallCount() {
        return mResetCallCount;
    }

    public synchronized RigCapability getLastSetCapability() {
        return mLastSetCapability;
    }

    public synchronized Boolean getLastSetConnected() {
        return mLastSetConnected;
    }

    public synchronized void clearHistory() {
        mSetPeripheralCallCount = 0;
        mResetCallCount = 0;
        mPlaySoundCallCount = 0;
        mStopSoundCallCount = 0;
        mLastSetCapability = null;
        mLastSetConnected = null;
    }

    @Override
    public synchronized boolean setPeripheralConnection(
            RigCapability capability, boolean connected) {
        mSetPeripheralCallCount++;
        mLastSetCapability = capability;
        mLastSetConnected = connected;

        if (mShouldFail) {
            return false;
        }

        if (capability != null && capability != RigCapability.RIG_CAPABILITY_UNSPECIFIED) {
            if (connected) {
                mConnectedCapabilities.add(capability);
            } else {
                mConnectedCapabilities.remove(capability);
            }
            return true;
        }
        return false;
    }

    @Override
    public synchronized boolean resetRigState() {
        mResetCallCount++;
        if (mShouldFail) {
            return false;
        }
        mConnectedCapabilities.clear();
        mActiveSoundType = SoundType.SOUND_TYPE_UNSPECIFIED;
        return true;
    }

    @Override
    public synchronized boolean playSound(SoundType soundType) {
        mPlaySoundCallCount++;
        if (mShouldFail) {
            return false;
        }
        if (soundType != null && soundType != SoundType.SOUND_TYPE_UNSPECIFIED) {
            mActiveSoundType = soundType;
            return true;
        }
        return false;
    }

    @Override
    public synchronized boolean stopSound() {
        mStopSoundCallCount++;
        if (mShouldFail) {
            return false;
        }
        mActiveSoundType = SoundType.SOUND_TYPE_UNSPECIFIED;
        return true;
    }
}
