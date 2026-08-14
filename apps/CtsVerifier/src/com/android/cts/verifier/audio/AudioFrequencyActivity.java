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
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.audiolib.AudioDeviceUtils;
import com.android.cts.verifier.audio.audiolib.WaveFileWriter;
import com.android.cts.verifier.audio.base.AudioDataConsumer;
import com.android.cts.verifier.audio.base.AudioTestBaseActivity;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases;

import java.io.File;
import java.io.IOException;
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

    private static final int MENU_SAVE_WAVE = Menu.FIRST + 1;
    private volatile boolean mSaveWaveFile = false;
    protected final WaveWriter mWaveWriter = new WaveWriter();

    public boolean isSaveWaveFile() {
        return mSaveWaveFile;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuItem saveWaveItem = menu.add(Menu.NONE, MENU_SAVE_WAVE, Menu.NONE,
                R.string.audio_frequency_test_save_wave_file);
        saveWaveItem.setCheckable(true);
        saveWaveItem.setChecked(mSaveWaveFile);
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == MENU_SAVE_WAVE) {
            mSaveWaveFile = !item.isChecked();
            item.setChecked(mSaveWaveFile);
            Log.d(TAG, "Save Wave File set to: " + mSaveWaveFile);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /**
     * WaveWriter helper class to save PCM audio data to WAV file format on external storage.
     */
    public static class WaveWriter implements AudioDataConsumer {
        private static final int DEFAULT_SAMPLE_RATE = 48000;
        private static final int DEFAULT_CHANNEL = 1;
        private static final int DEFAULT_BITS_PER_SAMPLE = 16;
        private File mFile;
        private WaveFileWriter mWaveFileWriter;
        private final Object mLock = new Object();

        public WaveWriter() {}

        public boolean create(File baseDir, String subTestName, int sampleRate) {
            return create(baseDir, subTestName, sampleRate, DEFAULT_CHANNEL, DEFAULT_BITS_PER_SAMPLE);
        }

        public boolean create(File baseDir, String subTestName, int sampleRate, int channel, int bitsPerSample) {
            synchronized (mLock) {
                close();
                try {
                    if (!baseDir.exists()) {
                        baseDir.mkdirs();
                    }
                    String fileName = subTestName + ".wav";

                    mFile = new File(baseDir, fileName);
                    mWaveFileWriter = new WaveFileWriter(mFile);
                    if (sampleRate <= 0) {
                        sampleRate = DEFAULT_SAMPLE_RATE;
                        Log.d(TAG, "sample rate <= 0, set to " + sampleRate);
                    }
                    if (channel <= 0) {
                        channel = DEFAULT_CHANNEL;
                        Log.d(TAG, "channel <= 0, set to " + channel);
                    }
                    mWaveFileWriter.setFrameRate(sampleRate);
                    mWaveFileWriter.setSamplesPerFrame(channel);
                    mWaveFileWriter.setBitsPerSample(bitsPerSample);
                    Log.i(TAG, "Created wave file: " + mFile.getAbsolutePath());
                    return true;
                } catch (IOException e) {
                    Log.e(TAG, "Failed to create wave file", e);
                    close();
                    return false;
                }
            }
        }

        @Override
        public void onDataReady(double[] data) {
            synchronized (mLock) {
                if (mWaveFileWriter == null || data == null) {
                    return;
                }

                try {
                    for (double val : data) {
                        mWaveFileWriter.write((float) val);
                    }
                } catch (IOException e) {
                    Log.e(TAG, "Error writing audio data to wave file", e);
                }
            }
        }

        public void close() {
            synchronized (mLock) {
                if (mWaveFileWriter != null) {
                    try {
                        mWaveFileWriter.close();
                        Log.i(
                                TAG,
                                "Closed wave file: " + (mFile != null ? mFile.getAbsolutePath() : ""));
                    } catch (IOException e) {
                        Log.e(TAG, "Error closing wave file", e);
                    } finally {
                        mWaveFileWriter = null;
                        mFile = null;
                    }
                }
            }
        }
    }

    /**
     * Builder for creating and configuring a {@link SoundRecorderObject}
     * with automated pipe reading and normalization for {@link AudioDataConsumer} instances.
     */
    public static class SoundRecorderObjectBuilder {
        private static final double MAX_VAL = Math.pow(2, 15);

        private int mSamplingRate = 48000;
        private int mBlockSizeSamples = 4096;
        private int mSelectedRecordSource = MediaRecorder.AudioSource.UNPROCESSED;
        private final List<AudioDataConsumer> mConsumers = new ArrayList<>();
        private short[] mAudioShortArray;
        private double[] mDoubleData;
        private SoundRecorderObject mRecorderObject;

        public SoundRecorderObjectBuilder setSamplingRate(int samplingRate) {
            mSamplingRate = samplingRate;
            return this;
        }

        public SoundRecorderObjectBuilder setBlockSize(int blockSize) {
            mBlockSizeSamples = blockSize;
            return this;
        }

        public SoundRecorderObjectBuilder setSelectedRecordSource(int recordSource) {
            mSelectedRecordSource = recordSource;
            return this;
        }

        public SoundRecorderObjectBuilder registerConsumer(AudioDataConsumer consumer) {
            if (mRecorderObject != null) {
                throw new IllegalStateException(
                        "Cannot register consumer after SoundRecorderObject is built.");
            }
            if (consumer != null && !mConsumers.contains(consumer)) {
                mConsumers.add(consumer);
            }
            return this;
        }

        public SoundRecorderObject getSoundRecorderObject() {
            return mRecorderObject;
        }

        public SoundRecorderObject build() {
            if (mRecorderObject == null) {
                mAudioShortArray = new short[mBlockSizeSamples];
                mDoubleData = new double[mBlockSizeSamples];

                mRecorderObject = new SoundRecorderObject(mSamplingRate, mBlockSizeSamples, mSelectedRecordSource) {
                    @Override
                    public void periodicNotification(AudioRecord recorder) {
                        while (mPipe.availableToRead() >= mBlockSizeSamples) {
                            mPipe.read(mAudioShortArray, 0, mBlockSizeSamples);
                            for (int i = 0; i < mBlockSizeSamples; i++) {
                                mDoubleData[i] = mAudioShortArray[i] / MAX_VAL;
                            }
                            for (AudioDataConsumer consumer : mConsumers) {
                                if (consumer != null) {
                                    consumer.onDataReady(mDoubleData);
                                }
                            }
                        }
                    }
                };
            }
            return mRecorderObject;
        }
    }
}
