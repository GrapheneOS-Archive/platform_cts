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

package com.android.cts.verifier.audio.calibration;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;

import org.hyphonate.megaaudio.common.BuilderBase;
import org.hyphonate.megaaudio.duplex.DuplexAudioManager;
import org.hyphonate.megaaudio.player.AudioSourceProvider;
import org.hyphonate.megaaudio.player.sources.SparseChannelAudioSourceProvider;
import org.hyphonate.megaaudio.recorder.AudioSinkProvider;
import org.hyphonate.megaaudio.recorder.sinks.AppCallback;
import org.hyphonate.megaaudio.recorder.sinks.AppCallbackAudioSinkProvider;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class AudioCalibrationManager implements AppCallback {
    public static final String TAG = AudioCalibrationManager.class.getSimpleName();

    private static final int VOLUME_CHANGE_DELAY_MS = 100;

    private AudioManager mAudioManager;
    private DuplexAudioManager mDuplexAudioManager;
    private AudioSinkProvider mAudioSinkProvider;

    private boolean mPlaying;
    private int mActiveChannelIndex = -1;
    private int mInputChannels = 2;
    private int mOutputChannels = 2;
    private int mOutputChannelMask = 0;
    private int mSampleRate = 48000;
    private int mEncoding = BuilderBase.ENCODING_PCM_FLOAT;
    private int mAudioApi = BuilderBase.TYPE_OBOE;
    private int mStreamType = AudioManager.STREAM_MUSIC;
    private int mPlayDurationMs = 1000;
    private float mClippingThreshold = 0.8f;

    private AudioDeviceInfo mSelectedInputDevice;
    private AudioDeviceInfo mSelectedOutputDevice;

    private Handler mAutoCalHandler;
    private HandlerThread mHandlerThread;
    private volatile boolean mIsTrackingClipping = false;
    private volatile boolean mIsAutoCalibrating = false;
    private volatile boolean mIsManualCalibrating = false;
    private volatile boolean mIsClipping = false;

    private int mAutoCalChannelIndex = 0;
    private int mOriginalVolume;
    private int mMinVolume;
    private int mMaxVolume;
    private int mSearchMinVol;
    private int mSearchMaxVol;
    private int mCalibratedVol = -1;

    private List<Integer> mChannelIndices;

    // Holds event listeners along with the Handler of the thread that registered them.
    private static class ListenerWrapper {
        final CalibrationListener listener;
        final Handler handler;

        ListenerWrapper(CalibrationListener listener, Handler handler) {
            this.listener = listener;
            this.handler = handler;
        }
    }

    private final List<ListenerWrapper> mListeners = new CopyOnWriteArrayList<>();

    // Dynamic reflection proxy that intrinsically implements the CalibrationListener interface.
    // Every method invoked on this proxy is automatically dispatched to all subscribed listeners.
    // To prevent calling UI tasks from the background thread, if a listener was registered on a
    // thread with a Looper, callbacks are posted to that Looper.
    private final CalibrationListener mEventDispatcher =
            (CalibrationListener)
                    java.lang.reflect.Proxy.newProxyInstance(
                            CalibrationListener.class.getClassLoader(),
                            new Class<?>[] {CalibrationListener.class},
                            (proxy, method, args) -> {
                                for (ListenerWrapper w : mListeners) {
                                    if (w.handler != null) {
                                        w.handler.post(
                                                () -> {
                                                    try {
                                                        method.invoke(w.listener, args);
                                                    } catch (Exception e) {
                                                        Log.e(
                                                                TAG,
                                                                "Failed to dispatch event to"
                                                                    + " looper",
                                                                e);
                                                    }
                                                });
                                    } else {
                                        try {
                                            method.invoke(w.listener, args);
                                        } catch (Exception e) {
                                            Log.e(TAG, "Failed to dispatch event directly", e);
                                        }
                                    }
                                }
                                return null;
                            });

    public interface CalibrationListener {
        /**
         * Called when audio streams are starting up.
         */
        default void onAudioPlaybackStarting() {}

        /**
         * Called when audio streams are successfully playing.
         */
        default void onAudioPlaybackPlaying() {}

        /**
         * Called when audio streams are stopping.
         */
        default void onAudioPlaybackStopping() {}

        /**
         * Called when audio streams have successfully stopped.
         */
        default void onAudioPlaybackStopped() {}

        /**
         * Called when an error occurs in the audio loopback.
         */
        default void onAudioPlaybackError(String error) {}

        /**
         * Called when audio data is ready for processing or display.
         */
        default void onDataReady(float[] audioData, int numFrames) {}

        /**
         * Called when any calibration process starts (manual or auto).
         */
        default void onCalibrationStart() {}

        /**
         * Called when any calibration process ends (manual or auto).
         */
        default void onCalibrationEnd() {}

        /**
         * Called when manual calibration has started.
         */
        default void onManualCalibrationStart() {}

        /**
         * Called when manual calibration has stopped/ended.
         */
        default void onManualCalibrationEnd() {}

        /**
         * Called when the auto calibration process has started.
         */
        default void onAutoCalibrationStart() {}

        /**
         * Called when the auto calibration process has finished or was cancelled.
         */
        default void onAutoCalibrationEnd(boolean success, String message, int calibratedVolume) {}

        /**
         * Called when an auto calibration step starts to test a specific volume on a channel.
         */
        default void onAutoCalibrationStepStart(int testVol, int channel) {}

        /**
         * Called when an auto calibration step finishes.
         */
        default void onAutoCalibrationStepEnd() {}
    }

    public AudioCalibrationManager(Context context) {
        this(context, new DuplexAudioManager(null, null));
    }

    /**
     * Constructor for using a custom DuplexAudioManager instance.
     *
     * @param context The application context.
     * @param duplexAudioManager The DuplexAudioManager instance to manage audio playback and
     *     recording.
     */
    public AudioCalibrationManager(
            Context context, DuplexAudioManager duplexAudioManager) {
        mAudioManager = context.getSystemService(AudioManager.class);
        mAudioSinkProvider = new AppCallbackAudioSinkProvider(this);
        mDuplexAudioManager = duplexAudioManager;
        mHandlerThread = new HandlerThread("AudioAutoCalThread");
        mHandlerThread.start();
        mAutoCalHandler = new Handler(mHandlerThread.getLooper());
        generateDefaultChannelIndices();
    }

    /**
     * Adds a listener to the calibration service. Automatically captures the target thread's
     * Looper to post subsequent callbacks safely.
     *
     * @param listener The CalibrationListener to add.
     */
    public void addListener(CalibrationListener listener) {
        if (listener != null) {
            Looper looper = Looper.myLooper();
            Handler handler = (looper != null) ? new Handler(looper) : null;
            mListeners.add(new ListenerWrapper(listener, handler));
        }
    }

    /**
     * Removes a listener from the calibration service.
     *
     * @param listener The CalibrationListener to remove.
     */
    public void removeListener(CalibrationListener listener) {
        if (listener != null) {
            mListeners.removeIf(wrapper -> wrapper.listener == listener);
        }
    }

    /**
     * Removes all listeners from the calibration service.
     */
    public void clearListeners() {
        mListeners.clear();
    }

    /**
     * Sets the number of input (recording) channels.
     * This ensures the audio engine opens the hardware input stream with the correct configuration.
     *
     * @param inputChannels The number of input channels (e.g., 2 for stereo).
     */
    public void setInputChannels(int inputChannels) {
        mInputChannels = inputChannels;
    }

    /**
     * Sets the number of output (playback) channels.
     * This clears any previously set output channel mask to avoid conflicts,
     * and automatically generates default channel indices for auto calibration.
     *
     * @param outputChannels The number of output channels.
     */
    public void setOutputChannels(int outputChannels) {
        mOutputChannels = outputChannels;
        mOutputChannelMask = 0;
        generateDefaultChannelIndices();
    }

    /**
     * Optionally sets a specific list of channel indices to be used for auto calibration.
     * If not called, the service will use the default indices automatically generated
     * by setOutputChannels or setOutputChannelMask.
     *
     * @param channelIndices The list of channel indices to set.
     */
    public void setChannelIndices(List<Integer> channelIndices) {
        if (channelIndices != null && !channelIndices.isEmpty()) {
            mChannelIndices = channelIndices;
        }
    }

    /**
     * Sets the output channel mask for the audio player.
     * Automatically calculates the output channel count based on the set bits,
     * and automatically generates default channel indices for auto calibration.
     *
     * @param mask The audio channel mask (e.g., AudioFormat.CHANNEL_OUT_STEREO).
     */
    public void setOutputChannelMask(int mask) {
        mOutputChannelMask = mask;
        mOutputChannels = Integer.bitCount(mask);
        generateDefaultChannelIndices();
    }

    /**
     * Generates a default list of channel indices [0, 1, ..., mOutputChannels - 1].
     */
    private void generateDefaultChannelIndices() {
        mChannelIndices = new java.util.ArrayList<>();
        for (int i = 0; i < mOutputChannels; i++) {
            mChannelIndices.add(i);
        }
    }

    /**
     * Sets the audio format configuration for both playback and recording.
     * Defaults to 48000 Hz and ENCODING_PCM_FLOAT if not explicitly set.
     *
     * @param sampleRate The sample rate in Hz (e.g., 48000).
     * @param encoding The audio encoding format (e.g., BuilderBase.ENCODING_PCM_FLOAT).
     */
    public void setConfig(int sampleRate, int encoding) {
        mSampleRate = sampleRate;
        mEncoding = encoding;
    }

    /**
     * Sets the audio API to be used for playback and recording.
     * Defaults to BuilderBase.TYPE_OBOE.
     *
     * @param audioApi The audio API (e.g., BuilderBase.TYPE_OBOE or BuilderBase.TYPE_JAVA).
     */
    public void setAudioApi(int audioApi) {
        mAudioApi = audioApi;
    }

    /**
     * Sets the stream type to be used for volume calibration.
     * Defaults to AudioManager.STREAM_MUSIC.
     *
     * @param streamType The stream type (e.g., AudioManager.STREAM_MUSIC).
     */
    public void setStreamType(int streamType) {
        mStreamType = streamType;
    }

    /**
     * Sets the play duration for each auto-calibration step.
     * Defaults to 1000 ms.
     *
     * @param playDurationMs The play duration in milliseconds.
     */
    public void setPlayDurationMs(int playDurationMs) {
        mPlayDurationMs = playDurationMs;
    }

    /**
     * Sets the clipping threshold used during auto-calibration.
     * Defaults to 0.8f.
     *
     * @param clippingThreshold The clipping threshold (e.g., 0.8f).
     */
    public void setClippingThreshold(float clippingThreshold) {
        mClippingThreshold = clippingThreshold;
    }

    /**
     * Sets the specific hardware devices to route audio recording and playback.
     * Passing null allows the system to route to the default devices.
     *
     * @param inputDevice The AudioDeviceInfo representing the microphone/input.
     * @param outputDevice The AudioDeviceInfo representing the speaker/output.
     */
    public void setDevices(AudioDeviceInfo inputDevice, AudioDeviceInfo outputDevice) {
        mSelectedInputDevice = inputDevice;
        mSelectedOutputDevice = outputDevice;
    }

    public boolean isPlaying() {
        return mPlaying;
    }

    public boolean isAutoCalibrating() {
        return mIsAutoCalibrating;
    }

    public boolean isManualCalibrating() {
        return mIsManualCalibrating;
    }

    public int getActiveChannelIndex() {
        return mActiveChannelIndex;
    }

    /**
     * Tears down the calibration service, stopping any active calibration, unwinding audio
     * resources, and killing the background thread permanently.
     * <p>
     * <b>IMPORTANT:</b> This method represents the final destruction phase. Once called, this
     * instance cannot be reused. Do not call this between consecutive test iterations;
     * only call it when the manager is no longer needed.
     */
    public void teardown() {
        stopCalibration();
        mDuplexAudioManager.unwind();
        mAutoCalHandler.removeCallbacksAndMessages(null);
        mHandlerThread.quitSafely();
    }

    private void onAudioPlaybackReady() {
        mPlaying = true;
        mEventDispatcher.onAudioPlaybackPlaying();
    }

    private void onAudioPlaybackError(String message) {
        Log.e(TAG, "Audio playback error: " + message);
        mPlaying = false;
        mEventDispatcher.onAudioPlaybackError(message);
    }

    private boolean startAudio(int channelIndex) {
        stopAudio();

        mActiveChannelIndex = channelIndex;
        mEventDispatcher.onAudioPlaybackStarting();

        // Ensure any previous audio is completely torn down before starting new initialization
        // because we might change devices/channels.
        mDuplexAudioManager.unwind();

        int mask = 1 << channelIndex;
        AudioSourceProvider sourceProvider = new SparseChannelAudioSourceProvider(mask);

        mDuplexAudioManager.setSources(sourceProvider, mAudioSinkProvider);
        mDuplexAudioManager.setPlayerRouteDevice(mSelectedOutputDevice);
        mDuplexAudioManager.setPlayerSampleRate(mSampleRate);
        if (mOutputChannelMask != 0) {
            mDuplexAudioManager.setPlayerChannelMask(mOutputChannelMask);
        } else {
            mDuplexAudioManager.setNumPlayerChannels(mOutputChannels);
        }

        mDuplexAudioManager.setRecorderRouteDevice(mSelectedInputDevice);
        mDuplexAudioManager.setRecorderSampleRate(mSampleRate);
        mDuplexAudioManager.setNumRecorderChannels(mInputChannels);
        mDuplexAudioManager.setEncoding(mEncoding);

        int buildStatus = mDuplexAudioManager.buildStreams(mAudioApi, mAudioApi);

        if (buildStatus != DuplexAudioManager.DUPLEX_SUCCESS) {
            Log.e(TAG, "Bad Duplex Build. buildStatus:0x" + Integer.toHexString(buildStatus));
            mActiveChannelIndex = -1;
            onAudioPlaybackError("Failed to build audio streams.");
        } else {
            int startStatus = mDuplexAudioManager.start();
            if (startStatus != DuplexAudioManager.DUPLEX_SUCCESS) {
                Log.e(TAG, "Bad Duplex Start. startStatus:0x" + Integer.toHexString(startStatus));
                mDuplexAudioManager.unwind();
                mActiveChannelIndex = -1;
                onAudioPlaybackError("Failed to start audio streams.");
            } else {
                onAudioPlaybackReady();
            }
        }
        return mPlaying;
    }

    private void stopAudio() {
        if (!mPlaying) {
            return;
        }

        mEventDispatcher.onAudioPlaybackStopping();

        mDuplexAudioManager.stopWithoutUnwind();
        mPlaying = false;
        mActiveChannelIndex = -1;

        mEventDispatcher.onAudioPlaybackStopped();
    }

    /**
     * Stops any ongoing calibration, whether automatic or manual.
     * This is a general-purpose method to halt all calibration activities.
     */
    public void stopCalibration() {
        stopAutoCalibration();
        stopManualCalibration();
    }

    /**
     * Starts the manual calibration process for a specific channel.
     * This stops any ongoing calibration and starts audio playback on the selected channel,
     * allowing the user to manually adjust settings.
     *
     * @param channelIndex The audio channel to start calibration on.
     */
    public void startManualCalibration(int channelIndex) {
        stopCalibration();
        if (!startAudio(channelIndex)) {
            String message = "Failed to start audio streams for channel: " + channelIndex;
            Log.e(TAG, message);
            mEventDispatcher.onAudioPlaybackError(message);
        } else {
            mIsManualCalibrating = true;
            mEventDispatcher.onCalibrationStart();
            mEventDispatcher.onManualCalibrationStart();
        }
    }

    /**
     * Stops the manual calibration process.
     * This simply stops any audio playback that was started for manual calibration.
     */
    public void stopManualCalibration() {
        if (mIsManualCalibrating) {
            stopAudio();
            mIsManualCalibrating = false;
            mEventDispatcher.onManualCalibrationEnd();
            mEventDispatcher.onCalibrationEnd();
        }
    }

    /**
     * Starts the automatic volume calibration process. This process uses a binary search algorithm
     * to find the highest volume level that does not cause audio clipping. It starts by calibrating
     * the lowest channel index, then uses the result as an upper bound to calibrate the next
     * channel and so on.
     */
    public void startAutoCalibration() {
        if (mIsAutoCalibrating) {
            return;
        }
        Log.i(TAG, "Starting Automatic Volume Calibration...");
        stopCalibration();

        mIsAutoCalibrating = true;
        mEventDispatcher.onCalibrationStart();
        mEventDispatcher.onAutoCalibrationStart();
        mAutoCalChannelIndex = 0;
        mOriginalVolume = mAudioManager.getStreamVolume(mStreamType);
        mMaxVolume = mAudioManager.getStreamMaxVolume(mStreamType);
        mMinVolume = mAudioManager.getStreamMinVolume(mStreamType);

        if (mMinVolume >= mMaxVolume || mChannelIndices == null || mChannelIndices.isEmpty()) {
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
        if (mSearchMinVol > mSearchMaxVol) {
            mCalibratedVol = Math.max(mSearchMaxVol, mMinVolume);
            mAutoCalChannelIndex++;
            if (mAutoCalChannelIndex < mChannelIndices.size()) {
                mSearchMinVol = mMinVolume;
                mSearchMaxVol = mCalibratedVol;
                mAutoCalHandler.post(this::autoCalibrateStep);
            } else {
                finishAutoCalibration(true, null);
            }
            return;
        }

        final int volume =
                Math.max(mSearchMinVol + (mSearchMaxVol - mSearchMinVol) / 2, mMinVolume);
        final int channel = mChannelIndices.get(mAutoCalChannelIndex);

        Runnable nextStep = () -> {
            mIsTrackingClipping = false;
            if (mIsClipping) {
                Log.i(TAG, "Clipping detected at volume " + volume + " for channel " + channel);
                mSearchMaxVol = volume - 1;
            } else {
                Log.i(TAG, "No clipping detected at volume " + volume + " for channel " + channel);
                mSearchMinVol = volume + 1;
            }
            mAutoCalHandler.post(this::autoCalibrateStep);
            mEventDispatcher.onAutoCalibrationStepEnd();
        };

        evaluateVolumeLevel(channel, volume, mPlayDurationMs, nextStep);
    }

    /**
     * Evaluates a specific volume level on the given channel index. It temporarily mutes the audio
     * stream to prevent old samples from triggering false clipping and to avoid sudden UI flickers,
     * sets the new volume, actively tracks clipping for the specified duration, and then executes
     * the completion callback.
     *
     * @param channelIndex The audio channel being tested.
     * @param volume The target stream volume to evaluate.
     * @param durationMs The duration to monitor clipping in milliseconds.
     * @param onCompleteCallback The callback executed when the duration expires.
     */
    private void evaluateVolumeLevel(
            int channelIndex, int volume, int durationMs, Runnable onCompleteCallback) {
        if (durationMs <= 0) {
            Log.e(TAG, "Duration is not positive: " + durationMs);
            finishAutoCalibration(false, "Invalid play duration.");
            return;
        }

        // Temporarily mute the stream to flush any lingering frames from the previous volume step.
        // This prevents false clipping detection and avoids confusing UI volume flickers.
        mAudioManager.setStreamVolume(mStreamType, 0, 0);

        mAutoCalHandler.postDelayed(
                () -> {
                    Log.i(TAG, "Trying volume " + volume + " for channel " + channelIndex
                                    + " minSearchVol: " + mSearchMinVol
                                    + " maxSearchVol: " + mSearchMaxVol);

                    mEventDispatcher.onAutoCalibrationStepStart(volume, channelIndex);

                    // Start or restart audio only if the target channel has changed or if it's not
                    // playing.
                    if (mActiveChannelIndex != channelIndex || !isPlaying()) {
                        if (!startAudio(channelIndex)) {
                            finishAutoCalibration(
                                    false,
                                    "Failed to start audio streams for channel: " + channelIndex);
                            return;
                        }
                    }

                    mAudioManager.setStreamVolume(mStreamType, volume, 0);
                    mIsClipping = false;
                    mIsTrackingClipping = true;

                    mAutoCalHandler.postDelayed(onCompleteCallback, durationMs);
                },
                VOLUME_CHANGE_DELAY_MS);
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
     * resets the state, and restores the original volume or sets the new calibrated volume.
     *
     * @param success true if the calibration completed successfully.
     * @param endMessage A message indicating the result.
     */
    private void finishAutoCalibration(boolean success, String endMessage) {
        if (!mIsAutoCalibrating) {
            return;
        }
        mAutoCalHandler.removeCallbacksAndMessages(null);
        stopAudio();
        mDuplexAudioManager.unwind();

        mIsTrackingClipping = false;
        mIsClipping = false;
        mIsAutoCalibrating = false;

        String message;
        boolean findGoodVolume = success && (mCalibratedVol >= mMinVolume);
        if (findGoodVolume) {
            mAudioManager.setStreamVolume(mStreamType, mCalibratedVol, 0);
            message = "Auto calibration succeeded. Volume set to " + mCalibratedVol;
            Log.i(TAG, message);
        } else {
            mAudioManager.setStreamVolume(mStreamType, mOriginalVolume, 0);
            if (success) {
                message = "Auto calibration couldn't find a good volume. Restoring original.";
                Log.i(TAG, message);
            } else {
                message = (endMessage != null) ? endMessage : "Auto calibration failed.";
                Log.e(TAG, message);
            }
        }

        mEventDispatcher.onAutoCalibrationEnd(findGoodVolume, message, mCalibratedVol);
        mEventDispatcher.onCalibrationEnd();
    }

    @Override
    public void onDataReady(float[] audioData, int numFrames) {
        if(mIsTrackingClipping) {
            for (float sample : audioData) {
                if (Math.abs(sample) > mClippingThreshold) {
                    mIsClipping = true;
                    break;
                }
            }
        }
        mEventDispatcher.onDataReady(audioData, numFrames);
    }
}
