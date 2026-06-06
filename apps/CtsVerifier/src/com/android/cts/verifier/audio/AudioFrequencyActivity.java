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
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.android.compatibility.common.util.ResultType;
import com.android.compatibility.common.util.ResultUnit;
import com.android.cts.verifier.audio.wavelib.DspBufferComplex;
import com.android.cts.verifier.audio.wavelib.DspWindow;
import com.android.cts.verifier.PassFailButtons;
import com.android.cts.verifier.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Audio Frequency Test base activity
 */
public class AudioFrequencyActivity extends PassFailButtons.Activity {
    private static final String TAG = "AudioFrequencyActivity";
    private static final boolean DEBUG = true;

    protected Context mContext;
    protected AudioManager mAudioManager;

    private ConnectListener mConnectListener;

    // Store AudioDeviceInfo objects for the different types of devices.
    protected Map<Integer, List<AudioDeviceInfo>> mSourceDeviceInfos = new HashMap<>();
    protected Map<Integer, List<AudioDeviceInfo>> mSinkDeviceInfos = new HashMap<>();

    public int mMaxLevel = 0;

    //
    // TODO - These should be refactored into a RefMicActivity class
    // i.e. AudioFrequencyActivity <- RefMicActivity
    private OnBtnClickListener mBtnClickListener = new OnBtnClickListener();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mContext = this;

        mAudioManager = (AudioManager)getSystemService(AUDIO_SERVICE);
        mConnectListener = new ConnectListener();
        scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));
    }

    @Override
    public void onStart() {
        super.onStart();
        mAudioManager.registerAudioDeviceCallback(mConnectListener, null);
    }

    @Override
    public void onStop() {
        mAudioManager.unregisterAudioDeviceCallback(mConnectListener);
        super.onStop();
    }

    //
    // Common UI Handling
    protected void connectRefMicUI() {
        findViewById(R.id.refmic_tests_yes_btn).setOnClickListener(mBtnClickListener);
        findViewById(R.id.refmic_tests_no_btn).setOnClickListener(mBtnClickListener);
        findViewById(R.id.refmic_test_info_btn).setOnClickListener(mBtnClickListener);

        enableTestUI(false);
    }

    private void showRefMicInfoDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.ref_mic_dlg_caption)
                .setMessage(R.string.ref_mic_dlg_text)
                .setPositiveButton(R.string.audio_general_ok, null)
                .show();
    }

    private class OnBtnClickListener implements OnClickListener {
        @Override
        public void onClick(View v) {
            int id = v.getId();
            if (id == R.id.refmic_tests_yes_btn) {
                recordRefMicStatus(true);
                enableTestUI(true);
                // disable test button so that they will now run the test(s)
                getPassButton().setEnabled(false);
            } else if (id == R.id.refmic_tests_no_btn) {
                recordRefMicStatus(false);
                enableTestUI(false);
                // Allow the user to "pass" the test.
                getPassButton().setEnabled(true);
            } else if (id == R.id.refmic_test_info_btn) {
                showRefMicInfoDialog();
            }
        }
    }

    private static final String KEY_USER_REPORTED_REF_MIC = "user_reported_ref_mic";
    private static final String KEY_USER_REPORTED_HEADSET_PORT = "user_reported_headset_port";
    protected static final String KEY_LEVEL = "level";
    protected static final String KEY_POINTS_IN_BOUND = "points_in_bound";
    protected static final String KEY_POINTS_TOTAL = "points_total";
    protected static final String KEY_MAGNITUDE_SPECTRUM_LOG = "magnitude_spectrum_log";
    protected static final String KEY_BANDS = "bands";
    private static final String KEY_FREQ_START = "freq_start";
    private static final String KEY_FREQ_STOP = "freq_stop";
    private static final String KEY_RIPPLE_START_TOP = "ripple_start_top";
    private static final String KEY_RIPPLE_START_BOTTOM = "ripple_start_bottom";
    private static final String KEY_RIPPLE_STOP_TOP = "ripple_stop_top";
    private static final String KEY_RIPPLE_STOP_BOTTOM = "ripple_stop_bottom";
    private static final String KEY_OFFSET = "offset";

    protected static final String LOG_ERROR_STR = "Could not log metric.";
    private static final double SINE_CREST_FACTOR = Math.sqrt(2.0);
    private static final double WHITE_NOISE_CREST_FACTOR = 4.0;

    private void recordRefMicStatus(boolean has) {
        getReportLog().addValue(
                KEY_USER_REPORTED_REF_MIC,
                has,
                ResultType.NEUTRAL,
                ResultUnit.NONE);
    }

    protected void recordHeadsetPortFound(boolean found) {
        getReportLog().addValue(
                KEY_USER_REPORTED_HEADSET_PORT,
                found,
                ResultType.NEUTRAL,
                ResultUnit.NONE);
    }

    protected void recordBandSpecs(String label, AudioBandSpecs[] bandSpecs) {
        try {
            JSONArray bandsArray = new JSONArray();
            for (int b = 0; b < bandSpecs.length; b++) {
                JSONObject bandObject = new JSONObject();
                bandObject.put(KEY_FREQ_START, bandSpecs[b].mFreqStart);
                bandObject.put(KEY_FREQ_STOP, bandSpecs[b].mFreqStop);
                bandObject.put(KEY_RIPPLE_START_TOP, bandSpecs[b].mRippleStartTop);
                bandObject.put(KEY_RIPPLE_START_BOTTOM, bandSpecs[b].mRippleStartBottom);
                bandObject.put(KEY_RIPPLE_STOP_TOP, bandSpecs[b].mRippleStopTop);
                bandObject.put(KEY_RIPPLE_STOP_BOTTOM, bandSpecs[b].mRippleStopBottom);
                bandObject.put(KEY_OFFSET, bandSpecs[b].mOffset);
                bandsArray.put(bandObject);
            }
            getReportLog().addValues(label, bandsArray);
        } catch (Exception e) {
            Log.e(TAG, LOG_ERROR_STR, e);
        }
    }

    //
    // Overrides
    //
    void enableTestUI(boolean enable) {

    }

    @Override
    public boolean requiresReportLog() {
        return true;
    }

    @Override
    public String getReportFileName() {
        return PassFailButtons.AUDIO_TESTS_REPORT_LOG_NAME;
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

    protected double[] computeMagnitudeSpectrum(DspBufferComplex fftResult, DspWindow window) {
        int windowSize = window.mBuffer.getSize();
        double[] halfMagnitude = new double[windowSize / 2];
        for (int i = 0; i < windowSize / 2; i++) {
            halfMagnitude[i] =
                    Math.sqrt(
                            fftResult.mReal[i] * fftResult.mReal[i]
                                    + fftResult.mImag[i] * fftResult.mImag[i]);
        }
        return halfMagnitude;
    }

    protected double[] computeSineMagnitudeSpectrum(DspBufferComplex fftResult, DspWindow window) {
        int windowSize = window.mBuffer.getSize();
        double[] halfMagnitude = new double[windowSize / 2];
        // The `sqrt(2.0)` factor is used to convert the magnitude of the single-sided
        // spectrum (which represents half the total amplitude of a real sine wave)
        // The sum of window weights compensates for the amplitude reduction caused by
        // the window function.
        // For details on FFT scaling, see:
        // https://holometer.fnal.gov/GH_FFT.pdf
        double scale = Math.sqrt(2.0) / Arrays.stream(window.mBuffer.mData).sum();
        for (int i = 0; i < windowSize / 2; i++) {
            halfMagnitude[i] = scale * Math.sqrt(fftResult.mReal[i] * fftResult.mReal[i] +
                    fftResult.mImag[i] * fftResult.mImag[i]);
        }
        return halfMagnitude;
    }

    protected double[] computeSineAmplitudePeak(DspBufferComplex fftResult, DspWindow window) {
        double magnitudes[] = computeSineMagnitudeSpectrum(fftResult, window);
        for (int i = 0; i < magnitudes.length; i++) {
            magnitudes[i] = SINE_CREST_FACTOR * magnitudes[i];
        }
        return magnitudes;
    }

    protected double[] estimateWhiteNoiseRMS(DspBufferComplex complex, DspWindow window, int samplingRate) {
        int windowSize = window.mBuffer.mData.length;
        double[] result = new double[windowSize / 2];
        double incoherent = 0;

        for (int i = 0; i < windowSize; i++) {
             incoherent += window.mBuffer.mData[i] * window.mBuffer.mData[i];
        }
        for (int i = 0; i < windowSize / 2; i++) {
            result[i] = Math.sqrt(complex.mReal[i] * complex.mReal[i] +
                    complex.mImag[i] * complex.mImag[i]);
        }

        for (int i = 0; i < windowSize / 2; i++) {
            // Converts the magnitude spectrum to an estimate of the white noise RMS.
            // This involves two transformations:
            // 1. Magnitude spectrum to Power Spectral Density (PSD):
            //    PSD[i] = 2 * magnitudes[i]^2 / (incoherent * sampling rate)
            //    Ref: https://holometer.fnal.gov/GH_FFT.pdf
            // 2. PSD to White Noise RMS:
            //    White noise RMS = sqrt(PSD[i] * (sampling rate / 2))
            // Combining these yields: White noise RMS = magnitudes[i] / sqrt(incoherent)
            result[i] = result[i] / Math.sqrt(incoherent);
        }

        return result;
    }

    protected double[] estimateWhiteNoisePeak(DspBufferComplex complex, DspWindow window, int samplingRate) {
        double[] magnitudes = estimateWhiteNoiseRMS(complex, window, samplingRate);
        for (int i = 0; i < magnitudes.length; i++) {
            magnitudes[i] = WHITE_NOISE_CREST_FACTOR * magnitudes[i];
        }
        return magnitudes;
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
        List<AudioDeviceInfo> usbDevices = mSourceDeviceInfos.get(AudioDeviceInfo.TYPE_USB_DEVICE);
        if (usbDevices == null || usbDevices.isEmpty()) {
            return null;
        }
        return usbDevices.get(0);
    }


    private void scanPeripheralList(AudioDeviceInfo[] devices) {
        mSourceDeviceInfos.clear();
        mSinkDeviceInfos.clear();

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
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            // Log.i(TAG, "onAudioDevicesRemoved() num:" + removedDevices.length);

            scanPeripheralList(mAudioManager.getDevices(AudioManager.GET_DEVICES_ALL));
        }
    }

//    abstract public void updateConnectStatus();
}
