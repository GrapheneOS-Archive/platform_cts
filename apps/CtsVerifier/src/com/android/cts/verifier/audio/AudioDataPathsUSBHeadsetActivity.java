/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.cts.verifier.audio;

import android.media.AudioDeviceInfo;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.audiolib.AudioDeviceUtils;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.SkipReason;

import org.hyphonate.megaaudio.player.AudioSourceProvider;
import org.hyphonate.megaaudio.player.sources.SparseChannelAudioSourceProvider;
import org.hyphonate.megaaudio.recorder.AudioSinkProvider;
import org.hyphonate.megaaudio.recorder.sinks.AppCallbackAudioSinkProvider;

public class AudioDataPathsUSBHeadsetActivity extends AudioDataPathsBaseActivity {
    private static final String TAG = "AudioDataPathsUSBActivity";

    // ReportLog Schema
    private int mUsbHeadsetSupport;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setContentView(R.layout.audio_datapaths_usb);

        mUsbHeadsetSupport  = AudioDeviceUtils.supportsUsbHeadset(this);

        super.onCreate(savedInstanceState);
        setInfoResources(
                R.string.audio_datapaths_USB_headset_test,
                R.string.audio_datapaths_USB_headset_info, -1);

        enableTestButtons(mUsbHeadsetSupport != AudioDeviceUtils.SUPPORTSDEVICE_NO);

        ((TextView) findViewById(R.id.audio_datapaths_deviceprompt))
                .setText(getString(R.string.audio_datapaths_usb_headset_nodevices));

        showSkipDialogAndAutoPassMessage();
    }

    @Override
    protected boolean showSkipDialogAndAutoPassMessage() {
        if (super.showSkipDialogAndAutoPassMessage()) {
            return true;
        }
        if (mUsbHeadsetSupport == AudioDeviceUtils.SUPPORTSDEVICE_NO) {
            showSkipDialog(R.string.skip_reason_lacks_support_template, "USB headset");
            return true;
        }
        showSkipDialog(R.string.skip_reason_non_mandatory_test);
        return true;
    }

    @Override
    public AudioMetricsRecord.MetricsRecordCase getMetricRecordType() {
        return AudioMetricsRecord.MetricsRecordCase.DATA_PATHS_USB_HEADSET;
    }

    @Override
    protected String getTestCategory() {
        return getString(R.string.audio_datapaths_USB_headset_test);
    }

    @Override
    void gatherTestModules(TestManager testManager) {
        AudioSourceProvider leftSineSourceProvider = new SparseChannelAudioSourceProvider(
                SparseChannelAudioSourceProvider.CHANNELMASK_LEFT);
        AudioSourceProvider rightSineSourceProvider = new SparseChannelAudioSourceProvider(
                SparseChannelAudioSourceProvider.CHANNELMASK_RIGHT);

        AudioSinkProvider analysisSinkProvider =
                new AppCallbackAudioSinkProvider(mAnalysisCallbackHandler);

        TestModule testModule;

        testModule = new TestModule(
                AudioDeviceInfo.TYPE_USB_HEADSET, 48000, 2,
                AudioDeviceInfo.TYPE_USB_HEADSET, 48000, 2);
        testModule.setSectionTitle("USB Headset");
        testModule.setSources(leftSineSourceProvider, analysisSinkProvider);
        testModule.setDescription("Headset:2:L Headset:2");
        testModule.setAnalysisChannel(0);
        testManager.addTestModule(testModule);
        testModule = new TestModule(
                AudioDeviceInfo.TYPE_USB_HEADSET, 48000, 2,
                AudioDeviceInfo.TYPE_USB_HEADSET, 48000, 2);
        testModule.setSources(rightSineSourceProvider, analysisSinkProvider);
        testModule.setDescription("Headset:2:R Headset:2");
        testModule.setAnalysisChannel(1);
        testManager.addTestModule(testModule);
    }

    @Override
    void postValidateTestDevices(int numValidTestModules) {
        TextView promptView = (TextView) findViewById(R.id.audio_datapaths_deviceprompt);
        if (mIsHandheld) {
            if (mIsEmulator) {
                promptView.setText(
                        getResources().getString(R.string.audio_datapaths_emulator_autopass));
            } else if (mUsbHeadsetSupport == AudioDeviceUtils.SUPPORTSDEVICE_YES) {
                if (mTestManager.calculatePass()) {
                    promptView.setVisibility(View.GONE);
                } else {
                    promptView.setVisibility(numValidTestModules == 0 ? View.VISIBLE : View.GONE);
                }
            } else if (mUsbHeadsetSupport == AudioDeviceUtils.SUPPORTSDEVICE_NO) {
                promptView.setText(
                        getResources().getString(R.string.audio_datapaths_usb_nosupport));
            } else {
                // AudioDeviceUtils.SUPPORTSDEVICE_UNDETERMINED
                promptView.setText(getResources().getString(
                        R.string.audio_datapaths_usb_undetermined));
            }
        } else {
            promptView.setText(getResources()
                    .getString(R.string.audio_datapaths_nonhandheld_autopass));
        }

        enableTestButtons(numValidTestModules != 0);
    }



    @Override
    String getRouteDescription() {
        return "usb_headset";
    }

    @Override
    protected void updateTestState() {
        if (!mIsHandheld) {
            markAsSkipped(SkipReason.DEVICE_NOT_HANDHELD);
            return;
        }
        if (mIsEmulator) {
            markAsSkipped(SkipReason.DEVICE_IS_EMULATOR);
            return;
        }
        if (mUsbHeadsetSupport == AudioDeviceUtils.SUPPORTSDEVICE_NO) {
            markAsSkipped(SkipReason.USB_HEADSET_UNSUPPORTED);
            return;
        }

        if (!hasRun()) {
            resetTestStatus();
            return;
        }

        if (calculatePass()) {
            markAsPassed(null);
        } else {
            markAsFailedButNotMandated("Failed but is not mandatory for now.");
        }
    }
}
