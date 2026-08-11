/*
 * Copyright (C) 2015 The Android Open Source Project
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

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.audiolib.AudioDeviceUtils;
import com.android.cts.verifier.audio.base.AudioTestBaseActivity;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Audio Frequency Test base activity
 */
public abstract class AudioFrequencyActivity extends AudioTestBaseActivity {
    private static final String TAG = "AudioFrequencyActivity";
    private static final boolean DEBUG = true;

    protected Context mContext;
    protected AudioManager mAudioManager;

    private ConnectListener mConnectListener;

    // Store AudioDeviceInfo objects for the different types of devices.
    protected Map<Integer, List<AudioDeviceInfo>> mSourceDeviceInfos = new HashMap<>();
    protected Map<Integer, List<AudioDeviceInfo>> mSinkDeviceInfos = new HashMap<>();

    public int mMaxLevel = 0;
    protected boolean mSupportsUsbMic = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mContext = this;

        mAudioManager = (AudioManager)getSystemService(AUDIO_SERVICE);
        mConnectListener = new ConnectListener();
        scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));

        mSupportsUsbMic =
                AudioDeviceUtils.supportsUsbMic(this) == AudioDeviceUtils.SUPPORTSDEVICE_YES;
    }

    @Override
    public void onStart() {
        super.onStart();
        mAudioManager.registerAudioDeviceCallback(mConnectListener, null);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateConnectStatus();
    }

    @Override
    public void onStop() {
        mAudioManager.unregisterAudioDeviceCallback(mConnectListener);
        super.onStop();
    }

    protected static final String LOG_ERROR_STR = "Could not log metric.";

    protected List<CtsVerifierAudioTestCases.AudioBandSpecs> bandSpecsToProto(
            AudioBandSpecs[] specs) {
        List<CtsVerifierAudioTestCases.AudioBandSpecs> list = new ArrayList<>();
        if (specs != null) {
            for (AudioBandSpecs spec : specs) {
                if (spec != null) {
                    list.add(
                            CtsVerifierAudioTestCases.AudioBandSpecs.newBuilder()
                                    .setFreqStart((int) spec.mFreqStart)
                                    .setFreqStop((int) spec.mFreqStop)
                                    .setRippleStartTop((int) spec.mRippleStartTop)
                                    .setRippleStartBottom((int) spec.mRippleStartBottom)
                                    .setRippleStopTop((int) spec.mRippleStopTop)
                                    .setRippleStopBottom((int) spec.mRippleStopBottom)
                                    .setOffset((float) spec.mOffset)
                                    .build());
                }
            }
        }
        return list;
    }

    //
    // Overrides
    //
    void enableTestUI(boolean enable) {

    }


    void enableLayout(int layoutId, boolean enable) {
        ViewGroup group = (ViewGroup)findViewById(layoutId);
        for (int i = 0; i < group.getChildCount(); i++) {
            group.getChildAt(i).setEnabled(enable);
        }
    }

    public void setMaxLevel() {
        mMaxLevel = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (int)(mMaxLevel), 0);
    }

    public void setMinLevel() {
        mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
    }

    public void testMaxLevel() {
        int currentLevel = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        Log.i(TAG, String.format("Max level: %d curLevel: %d", mMaxLevel, currentLevel));
        if (currentLevel != mMaxLevel) {
            new AlertDialog.Builder(this)
                .setTitle(R.string.audio_general_warning)
                .setMessage(R.string.audio_general_level_not_max)
                .setPositiveButton(R.string.audio_general_ok, null)
                .show();
        }
    }

    public int getMaxLevelForStream(int streamType) {
        return mAudioManager.getStreamMaxVolume(streamType);
    }

    public void setLevelForStream(int streamType, int level) {
        try {
            mAudioManager.setStreamVolume(streamType, level, 0);
        } catch (Exception e) {
            Log.e(TAG, "Error setting stream volume: ", e);
        }
    }

    public int getLevelForStream(int streamType) {
        return mAudioManager.getStreamVolume(streamType);
    }

    public void enableUILayout(LinearLayout layout, boolean enable) {
        for (int i = 0; i < layout.getChildCount(); i++) {
            View view = layout.getChildAt(i);
            view.setEnabled(enable);
        }
    }

    protected AudioDeviceInfo getBuiltInMic() {
        List<AudioDeviceInfo> mics = mSourceDeviceInfos.get(AudioDeviceInfo.TYPE_BUILTIN_MIC);
        if (mics == null || mics.isEmpty()) {
            return null;
        }
        AudioDeviceInfo selectedMic = null;
        for (AudioDeviceInfo mic : mics) {
            if (selectedMic == null || mic.getAddress().equals("bottom")) {
                selectedMic = mic;
            }
        }
        return selectedMic;
    }

    protected AudioDeviceInfo getUsbMic() {
        return getUsbMic(null);
    }

    protected AudioDeviceInfo getUsbMic(AudioDeviceInfo excludedDevice) {
        List<AudioDeviceInfo> usbDevices = mSourceDeviceInfos.get(AudioDeviceInfo.TYPE_USB_DEVICE);
        if (usbDevices == null || usbDevices.isEmpty()) {
            return null;
        }
        for (AudioDeviceInfo device : usbDevices) {
            if (excludedDevice == null || device.getId() != excludedDevice.getId()) {
                return device;
            }
        }
        return null;
    }

    protected void showNoBuiltInMicDialog(DialogInterface.OnClickListener confirmListener) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.audio_frequency_test_no_builtin_mic_title)
                .setMessage(
                        R.string.audio_frequency_test_no_builtin_mic_msg)
                .setPositiveButton(
                        R.string.audio_frequency_test_confirm_btn,
                        confirmListener)
                .setNegativeButton(
                        R.string.audio_frequency_test_cancel_btn, null)
                .show();
    }

    protected void showNoPrimaryMicDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.audio_frequency_test_no_primary_mic_title)
                .setMessage(R.string.audio_frequency_test_no_primary_mic_msg)
                .setPositiveButton(R.string.audio_frequency_test_ok_btn, null)
                .show();
    }

    private void scanPeripheralList(AudioDeviceInfo[] devices) {
        mSourceDeviceInfos.clear();
        mSinkDeviceInfos.clear();

        Log.d(TAG, "scanPeripheralList() num: " + devices.length);
        // Any valid peripherals
        for(AudioDeviceInfo devInfo : devices) {
            int type = devInfo.getType();
            if (devInfo.isSource()) {
                if (!mSourceDeviceInfos.containsKey(type)) {
                    mSourceDeviceInfos.put(type, new ArrayList<>());
                }
                mSourceDeviceInfos.get(type).add(devInfo);
            }
            if (devInfo.isSink()) {
                if (!mSinkDeviceInfos.containsKey(type)) {
                    mSinkDeviceInfos.put(type, new ArrayList<>());
                }
                mSinkDeviceInfos.get(type).add(devInfo);
            }
            Log.d(TAG, "scanPeripheralList() devInfo: " + AudioDeviceUtils.formatDeviceName(devInfo)
                    + " isSource: " + devInfo.isSource()
                    + " isSink: " + devInfo.isSink());
        }
    }

    private class ConnectListener extends AudioDeviceCallback {
        /*package*/ ConnectListener() {}

        //
        // AudioDevicesManager.OnDeviceConnectionListener
        //
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            // Log.i(TAG, "onAudioDevicesAdded() num:" + addedDevices.length);

            scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));
            updateConnectStatus();
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            // Log.i(TAG, "onAudioDevicesRemoved() num:" + removedDevices.length);

            scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));
            updateConnectStatus();
        }
    }

    protected AudioDeviceInfo mLatestRoutedDevice;

    protected void updateConnectStatus() {}

    protected String getEndMessage() {
        return "Routed device: "
                + (mLatestRoutedDevice != null
                        ? AudioDeviceUtils.formatDeviceName(mLatestRoutedDevice)
                        : "null");
    }
}
