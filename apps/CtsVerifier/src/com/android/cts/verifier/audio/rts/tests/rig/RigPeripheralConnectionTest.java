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

package com.android.cts.verifier.audio.rts.tests.rig;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.util.Log;

import com.android.cts.audiorts.proto.RigCapability;
import com.android.cts.verifier.audio.rts.base.AudioRTS;
import com.android.cts.verifier.audio.rts.base.RtsBaseTest;
import com.android.cts.verifier.audio.rts.utils.RtsRigControlHelper;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;

/** Verification test for hardware rig connectivity switching and audio device detection. */
@AudioRTS(
        enabled = false,
        requiredRigCapabilities = {
            RigCapability.RIG_CAPABILITY_USB_LOOPBACK,
            RigCapability.RIG_CAPABILITY_USB_REFERENCE_MIC,
            RigCapability.RIG_CAPABILITY_HDMI,
            RigCapability.RIG_CAPABILITY_USB_HEADSET,
            RigCapability.RIG_CAPABILITY_USB_AUX,
        })
public class RigPeripheralConnectionTest extends RtsBaseTest {
    private RtsRigControlHelper mRigControlHelper;
    private boolean mHasRun = false;

    public RigPeripheralConnectionTest(Context context) {
        super(context);
    }

    @Override
    protected void onTestSetup() {
        super.onTestSetup();
        Log.i(TAG, "onTestSetup: Resetting Audio Rig state...");
        mRigControlHelper = new RtsRigControlHelper(getContext(), getRigController());
        mRigControlHelper.resetRig();
    }

    @Override
    protected void onTestCleanup() {
        super.onTestCleanup();
        Log.i(TAG, "onTestCleanup: Resetting Audio Rig state...");
        if (mRigControlHelper != null) {
            mRigControlHelper.resetRig();
        }
    }

    @Override
    protected void runTestLogic() {
        Log.i(TAG, "Starting RigPeripheralConnectionTest test logic...");
        mHasRun = true;

        AudioRTS annotation = getClass().getAnnotation(AudioRTS.class);
        RigCapability[] capabilities =
                (annotation != null) ? annotation.requiredRigCapabilities() : new RigCapability[0];

        if (capabilities.length == 0) {
            markAsFailed("No requiredRigCapabilities defined on @AudioRTS annotation");
            return;
        }

        for (RigCapability capability : capabilities) {
            if (!verifyCapabilitySwitchingCycle(capability)) {
                markAsFailed("Failed capability switching cycle for " + capability.name());
                return;
            }
        }

        Log.i(TAG, "RigPeripheralConnectionTest completed successfully!");
        markAsPassed("All rig peripheral switching cycles passed");
    }

    private boolean verifyCapabilitySwitchingCycle(RigCapability capability) {
        AudioDeviceInfo deviceInfo = mRigControlHelper.connectAndVerify(capability);
        if (deviceInfo == null) {
            Log.e(TAG, capability.name() + " not detected on DUT after switching ON");
            return false;
        }

        boolean disconnected =
                mRigControlHelper.disconnectAndVerify(capability, deviceInfo.getId());
        if (!disconnected) {
            Log.e(
                    TAG,
                    capability.name()
                            + " (Port ID: "
                            + deviceInfo.getId()
                            + ") still detected on DUT after switching OFF");
            return false;
        }

        return true;
    }

    @Override
    public String getTestName() {
        return "rig_peripheral_connection_test";
    }

    @Override
    public boolean hasRun() {
        return mHasRun;
    }

    @Override
    public AudioMetricsRecord.MetricsRecordCase getMetricRecordType() {
        return AudioMetricsRecord.MetricsRecordCase.METRICSRECORD_NOT_SET;
    }

    @Override
    public void recordAudioMetrics(AudioMetricsRecord.Builder recordBuilder) {
        // No custom metric record payload for rig peripheral connection checks.
    }
}
