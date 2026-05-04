/*
 * Copyright (C) 2023 The Android Open Source Project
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

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.webkit.WebView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.android.cts.verifier.R;
import com.android.cts.verifier.audio.audiolib.AudioDeviceUtils;
import com.android.cts.verifier.audio.audiolib.AudioSystemFlags;
import com.android.cts.verifier.audio.audiolib.WaveScopeView;

import org.hyphonate.megaaudio.common.BuilderBase;
import org.hyphonate.megaaudio.duplex.DuplexAudioManager;
import org.hyphonate.megaaudio.player.AudioSourceProvider;
import org.hyphonate.megaaudio.player.sources.SparseChannelAudioSourceProvider;
import org.hyphonate.megaaudio.recorder.AudioSinkProvider;
import org.hyphonate.megaaudio.recorder.sinks.AppCallback;
import org.hyphonate.megaaudio.recorder.sinks.AppCallbackAudioSinkProvider;

import java.util.ArrayList;
import java.util.List;

class AudioLoopbackCalibrationDialog extends Dialog
        implements OnClickListener, AppCallback, AdapterView.OnItemSelectedListener {
    public static final String TAG = "AudioLoopbackCalibrationDialog";

    private static final int PLAY_DURATION_MS = 1000;

    private Context mContext;
    private AudioManager mAudioManager;

    private AudioDeviceConnectionCallback mConnectionListener;

    private DuplexAudioManager mDuplexAudioManager;

    private AudioSinkProvider mAudioSinkProvider;
    private AppCallback mAudioCallbackHandler;

    private boolean mPlaying;
    private int mActiveChannelIndex = -1;
    private int mInputChannels = 2;
    private int mOutputChannels = 2;
    private int mOutputChannelMask = 0;
    private int mSampleRate = 48000;
    private int mEncoding = BuilderBase.ENCODING_PCM_FLOAT;
    private int mNumDisplayChannels;
    private WaveScopeView mWaveView = null;

    // for auto calibration
    private Handler mAutoCalHandler;
    private volatile boolean mIsAutoCalibrating = false;

    private int mAutoCalChannelIndex = 0;

    private int mOriginalVolume;
    private int mMinVolume;
    private int mMaxVolume;
    // The current search range for the volume binary search.
    private int mSearchMinVol;
    private int mSearchMaxVol;
    private int mTestVol;
    private int mCalibratedVol = -1;

    private static final float CLIPPING_THRESHOLD = 0.8f;
    private volatile boolean mClipping;
    private TextView mStatusText;

    public void setOutputChannelMask(int mask) {
        mOutputChannelMask = mask;
        mOutputChannels = Integer.bitCount(mask);
    }

    public void setConfig(int sampleRate, int encoding) {
        mSampleRate = sampleRate;
        mEncoding = encoding;
    }

    Spinner mInputsSpinner;
    Spinner mOutputsSpinner;

    Spinner mChannelSpinner;
    Button mStartButton;
    private List<Integer> mChannelIndices = new ArrayList<>();

    AudioDeviceInfo[] mInputDevices;
    AudioDeviceInfo[] mOutputDevices;

    AudioDeviceInfo mSelectedInputDevice;
    AudioDeviceInfo mSelectedOutputDevice;

    private AudioDeviceInfo mPreselectedInputDevice;
    private AudioDeviceInfo mPreselectedOutputDevice;

    public void setInputDevice(AudioDeviceInfo device) {
        mPreselectedInputDevice = device;
    }

    public void setOutputDevice(AudioDeviceInfo device) {
        mPreselectedOutputDevice = device;
    }

    AudioLoopbackCalibrationDialog(Context context) {
        this(context, 2, 2);
    }

    AudioLoopbackCalibrationDialog(Context context, int inputChannels, int outputChannels) {
        super(context);

        mContext = context;
        mInputChannels = inputChannels;
        mOutputChannels = outputChannels;

        mAudioManager = context.getSystemService(AudioManager.class);

        mAudioCallbackHandler = this;

        mAudioSinkProvider = new AppCallbackAudioSinkProvider(mAudioCallbackHandler);

        mDuplexAudioManager = new DuplexAudioManager(null, null);

        mAutoCalHandler = new Handler(Looper.getMainLooper());
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setTitle(mContext.getString(R.string.audio_datapaths_calibratetitle));

        setContentView(R.layout.audio_loopback_calibration_dialog);
        getWindow().setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        mWaveView = (WaveScopeView) findViewById(R.id.uap_recordWaveView);
        mWaveView.setBackgroundColor(Color.DKGRAY);
        mWaveView.setTraceColor(Color.WHITE);
        mWaveView.setDisplayMaxMagnitudes(true);
        mWaveView.setDisplayLimits(true);
        mWaveView.setDisplayZero(true);

        mStatusText = (TextView) findViewById(R.id.audio_calibration_status);

        mChannelSpinner = (Spinner) findViewById(R.id.audio_calibration_channel_spinner);
        mChannelSpinner.setOnItemSelectedListener(this);
        mStartButton = (Button) findViewById(R.id.audio_calibration_start);
        mStartButton.setOnClickListener(this);

        ArrayAdapter<String> channelAdapter =
                new ArrayAdapter<>(mContext, android.R.layout.simple_spinner_item);
        channelAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);

        mChannelIndices.clear();
        if (mOutputChannelMask != 0) {
            int[] orderedMaskBits = AudioLoopbackUtilitiesHandler.getOrderedMaskBits();
            for (int maskBit : orderedMaskBits) {
                if ((mOutputChannelMask & maskBit) != 0) {
                    channelAdapter.add(AudioLoopbackUtilitiesHandler.getLabelForMaskBit(maskBit));
                    mChannelIndices.add(Integer.bitCount(mOutputChannelMask & (maskBit - 1)));
                }
            }
        } else {
            for (int i = 0; i < mOutputChannels; i++) {
                String label;
                if (mOutputChannels == 1) {
                    label = "Mono";
                } else if (mOutputChannels == 2) {
                    label =
                            i == 0
                                    ? mContext.getString(R.string.audio_general_left)
                                    : mContext.getString(R.string.audio_general_right);
                } else {
                    label = "Channel" + (i + 1);
                }
                channelAdapter.add(label);
                mChannelIndices.add(i);
            }
        }
        mChannelSpinner.setAdapter(channelAdapter);

        findViewById(R.id.audio_calibration_stop).setOnClickListener(this);
        findViewById(R.id.audio_calibration_auto).setOnClickListener(this);
        findViewById(R.id.audio_calibration_done).setOnClickListener(this);

        // Setup the Devices spinners
        mInputsSpinner = (Spinner) findViewById(R.id.input_devices_spinner);
        mInputsSpinner.setOnItemSelectedListener(this);

        mOutputsSpinner = (Spinner) findViewById(R.id.output_devices_spinner);
        mOutputsSpinner.setOnItemSelectedListener(this);


        boolean hasWebView = AudioSystemFlags.supportsWebView(mContext);
        View instructionsView = hasWebView ? new WebView(mContext) : new TextView(mContext);

        LinearLayout instructionsFrame = findViewById(R.id.audio_calibration_info);
        instructionsFrame.addView(instructionsView,
                new LayoutParams(LayoutParams.FILL_PARENT, LayoutParams.WRAP_CONTENT));

        if (AudioSystemFlags.isWatch(mContext)) {
            ((LinearLayout) findViewById(R.id.audio_calibration_process))
                    .setOrientation(LinearLayout.VERTICAL);
        }

        mConnectionListener = new AudioDeviceConnectionCallback();

        if (hasWebView) {
            ((WebView) instructionsView)
                    .loadUrl("file:///android_asset/html/AudioCalibrationInfo.html");
        } else {
            ((TextView) instructionsView)
                    .setText(R.string.audio_calibration_info);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        mAudioManager.registerAudioDeviceCallback(mConnectionListener, null);
    }

    @Override
    public void onStop() {
        stopCalibration();
        mDuplexAudioManager.unwind();
        mAudioManager.unregisterAudioDeviceCallback(mConnectionListener);
        super.onStop();
    }

    ArrayAdapter fillAdapter(AudioDeviceInfo[] deviceInfos) {
        ArrayAdapter arrayAdapter =
                new ArrayAdapter(mContext, android.R.layout.simple_spinner_item);
        arrayAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        arrayAdapter.add(mContext.getString(R.string.audio_loopback_calibrate_default));
        if (deviceInfos != null) {
            for (AudioDeviceInfo devInfo : deviceInfos) {
                String devTypeString = AudioDeviceUtils.getDeviceTypeName(devInfo.getType());
                String devNameString = devInfo.getAddress();
                StringBuilder sb = new StringBuilder();
                sb.append(devTypeString);
                // We won't filter out "meaningless" address strings
                // like "0" and "card=1;device=0".
                if (devNameString.length() != 0) {
                    sb.append(" (").append(devNameString).append(")");
                }
                arrayAdapter.add(sb.toString());
            }
        }
        return arrayAdapter;
    }

    private void updateComponentStatus(View component, boolean enabled) {
        component.setEnabled(enabled);
        component.setAlpha(enabled ? 1.0f : 0.5f);
    }

    private void updateButtons() {
        mStartButton.setEnabled(!mPlaying);
        findViewById(R.id.audio_calibration_stop).setEnabled(mPlaying);
        updateComponentStatus(mInputsSpinner, !mPlaying);
        updateComponentStatus(mOutputsSpinner, !mPlaying);
    }

    private void onAudioLoopbackReady() {
        mPlaying = true;
        mStatusText.setText(R.string.audio_loopback_playing);
    }

    private void onAudioLoopbackError(String message) {
        mPlaying = false;
        mStatusText.setText(message);
    }

    boolean startAudio(int channelIndex) {
        stopAudio();

        mActiveChannelIndex = channelIndex;
        mStatusText.setText(R.string.audio_loopback_starting);

        // Ensure any previous audio is completely torn down before starting new initialization
        // because we might change devices/channels.
        mDuplexAudioManager.unwind();

        int mask = 1 << channelIndex;
        AudioSourceProvider sourceProvider = new SparseChannelAudioSourceProvider(mask);

        // Pre-calculate display channels
        mNumDisplayChannels = mInputChannels;
        if (mSelectedInputDevice != null && AudioDeviceUtils.isMicDevice(mSelectedInputDevice)
                && mInputChannels <= 2) {
            mNumDisplayChannels = 1;
        }

        // Player
        mDuplexAudioManager.setSources(sourceProvider, mAudioSinkProvider);
        mDuplexAudioManager.setPlayerRouteDevice(mSelectedOutputDevice);
        mDuplexAudioManager.setPlayerSampleRate(mSampleRate);
        if (mOutputChannelMask != 0) {
            mDuplexAudioManager.setPlayerChannelMask(mOutputChannelMask);
        } else {
            mDuplexAudioManager.setNumPlayerChannels(mOutputChannels);
        }

        // Recorder
        mDuplexAudioManager.setRecorderRouteDevice(mSelectedInputDevice);
        mDuplexAudioManager.setRecorderSampleRate(mSampleRate);

        // Important: Set these BEFORE buildStreams
        mDuplexAudioManager.setNumRecorderChannels(mNumDisplayChannels);
        mDuplexAudioManager.setEncoding(mEncoding);

        // Open the streams.
        int buildStatus =
                mDuplexAudioManager.buildStreams(BuilderBase.TYPE_OBOE, BuilderBase.TYPE_OBOE);

        mWaveView.setNumChannels(mNumDisplayChannels);

        if (buildStatus != DuplexAudioManager.DUPLEX_SUCCESS) {
            Log.e(TAG, "Bad Duplex Build. buildStatus:0x" + Integer.toHexString(buildStatus));
            onAudioLoopbackError("Failed to build audio streams.");
        } else {
            int startStatus = mDuplexAudioManager.start();

            if (startStatus != DuplexAudioManager.DUPLEX_SUCCESS) {
                Log.e(TAG, "Bad Duplex Start. startStatus:0x" + Integer.toHexString(startStatus));
                mDuplexAudioManager.unwind();
                onAudioLoopbackError("Failed to start audio streams.");
            } else {
                onAudioLoopbackReady();
            }
        }
        return mPlaying;
    }

    void stopAudio() {
        if (!mPlaying) {
            return;
        }

        mStatusText.setText(R.string.audio_loopback_stopping);

        // Use stopWithoutUnwind() instead of unwind() for faster silence.
        mDuplexAudioManager.stopWithoutUnwind();
        mPlaying = false;
        mActiveChannelIndex = -1;

        mStatusText.setText("");
    }

    //
    // OnClickListener
    //
    public void onClick(View v) {
        if (v.getId() == R.id.audio_calibration_start) {
            int position = mChannelSpinner.getSelectedItemPosition();
            if (position != AdapterView.INVALID_POSITION) {
                startManualCalibration(mChannelIndices.get(position));
            }
        } else if (v.getId() == R.id.audio_calibration_stop) {
            stopCalibration();
        } else if (v.getId() == R.id.audio_calibration_auto) {
            startAutoCalibration();
        } else if (v.getId() == R.id.audio_calibration_done) {
            dismiss();
        }
    }

    //
    // MegaAudio AppCallback overrides
    //
    @Override
    public void onDataReady(float[] audioData, int numFrames) {
        if(mIsAutoCalibrating) {
            for (float sample : audioData) {
                if (Math.abs(sample) > CLIPPING_THRESHOLD) {
                    mClipping = true;
                    break;
                }
            }
        }
        mWaveView.setPCMFloatBuff(audioData, mNumDisplayChannels, numFrames);
    }

    //
    // AudioDeviceCallback overrides
    //
    private class AudioDeviceConnectionCallback extends AudioDeviceCallback {
        private void setDeviceSelection(Spinner spinner, AudioDeviceInfo[] devices,
                                        AudioDeviceInfo preselectedDevice) {
            if (preselectedDevice != null) {
                for (int i = 0; i < devices.length; i++) {
                    if (devices[i].getId() == preselectedDevice.getId()) {
                        spinner.setSelection(i + 1);
                        break;
                    }
                }
            }
        }

        void stateChangeHandler() {
            stopCalibration();

            mInputDevices = mAudioManager.getDevices(AudioManager.GET_DEVICES_INPUTS);
            mInputsSpinner.setAdapter(fillAdapter(mInputDevices));
            setDeviceSelection(mInputsSpinner, mInputDevices, mPreselectedInputDevice);

            mOutputDevices = mAudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            mOutputsSpinner.setAdapter(fillAdapter(mOutputDevices));
            setDeviceSelection(mOutputsSpinner, mOutputDevices, mPreselectedOutputDevice);
        }

        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
            stateChangeHandler();
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
            stateChangeHandler();
        }
    }

    //
    // AdapterView.OnItemSelectedListener overrides
    //
    @Override
    public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
        if (parent.getId() == R.id.audio_calibration_channel_spinner) {
            int newChannelIndex = mChannelIndices.get(position);
            if (mPlaying && newChannelIndex != mActiveChannelIndex) {
                mChannelSpinner.setEnabled(false);
                startManualCalibration(newChannelIndex);
            }
            return;
        }

        stopCalibration();
        if (parent.getId() == R.id.input_devices_spinner) {
            mSelectedInputDevice = (position == 0) ? null : mInputDevices[position - 1];
        } else {
            mSelectedOutputDevice = (position == 0) ? null : mOutputDevices[position - 1];
        }
    }

    @Override
    public void onNothingSelected(AdapterView<?> parent) {
        // NOP
    }

    /**
     * Stops any ongoing calibration, whether automatic or manual.
     * This is a general-purpose method to halt all calibration activities.
     */
    private void stopCalibration() {
        stopAutoCalibration();
        stopManualCalibration();
    }

    /**
     * Starts the manual calibration process for a specific channel.
     * This stops any ongoing calibration and starts audio playback on the selected channel,
     * allowing the user to manually adjust settings.
     *
     * @param channelIndex The audio channel to start calibration on. It is expected that
     *     mChannelIndices.get(position) is a valid channel index.
     */
    private void startManualCalibration(int channelIndex) {
        stopCalibration();
        if (!startAudio(channelIndex)) {
            String message = "Failed to start audio streams for channel: " + channelIndex;
            Log.e(TAG, message);
            Toast.makeText(mContext, message, Toast.LENGTH_SHORT).show();
        }
        updateComponentStatus(mChannelSpinner, true);
        updateButtons();
    }

    /**
     * Stops the manual calibration process.
     * This simply stops any audio playback that was started for manual calibration.
     */
    private void stopManualCalibration() {
        stopAudio();
        updateComponentStatus(mChannelSpinner, true);
        updateButtons();
    }

    /**
     * Starts the automatic volume calibration process. This process uses a binary search algorithm
     * to find the highest volume level that does not cause audio clipping. It starts by calibrating
     * the lowest channel index, then uses the result as an upper bound to calibrate the next
     * channel and so on.
     */
    private void startAutoCalibration() {
        if (mIsAutoCalibrating) {
            return;
        }
        Log.i(TAG, "Starting Automatic Volume Calibration...");
        stopCalibration();
        updateComponentStatus(mChannelSpinner, false);
        updateComponentStatus(mInputsSpinner, false);
        updateComponentStatus(mOutputsSpinner, false);
        findViewById(R.id.audio_calibration_stop).setEnabled(true);
        mStartButton.setEnabled(false);
        Toast.makeText(mContext, "Starting Automatic Volume Calibration...", Toast.LENGTH_SHORT)
                .show();
        mIsAutoCalibrating = true;
        mAutoCalChannelIndex = 0;
        mOriginalVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        mMaxVolume = mAudioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        mMinVolume = mAudioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC);
        if (mMinVolume >= mMaxVolume || mChannelIndices.isEmpty()) {
            finishAutoCalibration(false, "Invalid volume range or no channels.");
            return;
        }
        mSearchMinVol = mMinVolume;
        mSearchMaxVol = mMaxVolume;
        mCalibratedVol = -1;
        mAutoCalHandler.post(this::autoCalibrateStep);
    }

    /**
     * Performs a single step of the auto-calibration binary search.
     * It sets a test volume, plays a sine wave, and checks for clipping. Based on the result, it
     * adjusts the search range and schedules the next step. When the current channel search is
     * complete, it begins the next channel search.
     */
    private void autoCalibrateStep() {
        if (!mIsAutoCalibrating) {
            return;
        }
        // When the search range is empty, we have found the volume that doesn't clip.
        if (mSearchMinVol > mSearchMaxVol) {
            mCalibratedVol = Math.max(mSearchMaxVol, mMinVolume);
            mAutoCalChannelIndex++;
            if (mAutoCalChannelIndex < mChannelIndices.size()) {
                // Continue searching for the next channel
                mSearchMinVol = mMinVolume;
                mSearchMaxVol = mCalibratedVol;
                mAutoCalHandler.post(this::autoCalibrateStep);
            } else {
                finishAutoCalibration(true, null);
            }
            return;
        }

        mTestVol = mSearchMinVol + (mSearchMaxVol - mSearchMinVol) / 2;
        mTestVol = Math.max(mTestVol, mMinVolume);
        int channel = mChannelIndices.get(mAutoCalChannelIndex);
        mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, mTestVol, 0);
        mClipping = false;
        Runnable nextStep =
                () -> {
                    // If we are clipping, the max search volume is the test volume - 1.
                    // Otherwise, the min search volume is the test volume + 1.
                    if (mClipping) {
                        mSearchMaxVol = mTestVol - 1;
                    } else {
                        mSearchMinVol = mTestVol + 1;
                    }
                    // Search for the next volume step.
                    mAutoCalHandler.post(this::autoCalibrateStep);
                };
        Log.i(TAG, "Trying volume " + mTestVol + " for channel " + channel
                + " minSearchVol: " + mSearchMinVol + " maxSearchVol: " + mSearchMaxVol);
        if (!startAudioForDuration(channel, PLAY_DURATION_MS, nextStep)) {
            finishAutoCalibration(false, "Failed to start audio streams for channel: " + channel);
        }
    }

    /**
     * Starts audio playback on a specific channel for a set duration. After the duration expires,
     * the onCompleteCallback is executed.
     *
     * @param channelIndex The audio channel to play on.
     * @param durationMs The duration to wait before executing the callback in milliseconds.
     * @param onCompleteCallback The Runnable to execute after the duration expires.
     * @return true if audio is successfully playing.
     */
    private boolean startAudioForDuration(
            int channelIndex, int durationMs, Runnable onCompleteCallback) {
        if (durationMs <= 0) {
            Log.e(TAG, "Duration is not positive: " + durationMs);
            return false;
        }

        if (!startAudio(channelIndex)) {
            Log.e(TAG, "Failed to start audio streams for channel: " + channelIndex);
            return false;
        }

        mAutoCalHandler.postDelayed(
                () -> {
                    stopAudio();
                    if (onCompleteCallback != null) {
                        onCompleteCallback.run();
                    }
                },
                durationMs);
        return true;
    }

    /**
     * Stops the automatic calibration process if it is currently running.
     */
    private void stopAutoCalibration() {
        if (mIsAutoCalibrating) {
            finishAutoCalibration(false, "Auto calibration canceled.");
        }
    }

    /**
     * Finishes the auto-calibration process.
     * This can be called upon success, failure, or cancellation. It stops all pending callbacks,
     * resets the state, and restores the original volume or sets the new calibrated volume. A toast
     * message is shown to the user indicating the result.
     *
     * @param success true if the calibration completed successfully.
     * @param endMessage A message to display to the user.
     */
    private void finishAutoCalibration(boolean success, String endMessage) {
        if (!mIsAutoCalibrating) {
            return;
        }
        mAutoCalHandler.removeCallbacksAndMessages(null);
        stopAudio();
        mDuplexAudioManager.unwind();
        updateComponentStatus(mChannelSpinner, true);
        updateButtons();
        mIsAutoCalibrating = false;

        String message;
        boolean findGoodVolume = success && (mCalibratedVol >= mMinVolume);
        if (findGoodVolume) {
            mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, mCalibratedVol, 0);
            message = "Auto calibration succeeded. Volume set to " + mCalibratedVol;
            Log.i(TAG, message);
        } else {
            mAudioManager.setStreamVolume(AudioManager.STREAM_MUSIC, mOriginalVolume, 0);
            if (success) {
                message = "Auto calibration couldn't find a good volume. Restoring original.";
                Log.i(TAG, message);
            } else {
                message = (endMessage != null) ? endMessage : "Auto calibration failed.";
                Log.e(TAG, message);
            }
        }
        Toast.makeText(mContext, message, Toast.LENGTH_LONG).show();
    }
}
