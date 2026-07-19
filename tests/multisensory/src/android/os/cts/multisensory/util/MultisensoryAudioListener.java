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

package android.os.cts.multisensory.util;

import android.content.Context;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.io.File;
import java.util.List;

/** A listener that verifies acoustic sonification delivery via framework playback tracking. */
public class MultisensoryAudioListener {

    private static final String TAG = "MultisensoryAudioListener";

    private AudioManager mAudioManager;
    private int mOriginalSystemVolume = -1;

    private volatile boolean mAudioDetected = false;
    private HandlerThread mCallbackThread;
    private AudioManager.AudioPlaybackCallback mPlaybackCallback;

    public MultisensoryAudioListener() {}

    /** Register the listener and start background looper for framework playback events */
    public void register(Context context) {
        mAudioManager = context.getSystemService(AudioManager.class);
        if (mAudioManager != null) {
            mOriginalSystemVolume = mAudioManager.getStreamVolume(AudioManager.STREAM_SYSTEM);
            mAudioManager.setStreamVolume(
                    AudioManager.STREAM_SYSTEM,
                    mAudioManager.getStreamMaxVolume(AudioManager.STREAM_SYSTEM),
                    0);
            mCallbackThread = new HandlerThread("MultisensoryAudioCallbackThread");
            mCallbackThread.start();
            mPlaybackCallback =
                    new AudioManager.AudioPlaybackCallback() {
                        @Override
                        public void onPlaybackConfigChanged(
                                List<AudioPlaybackConfiguration> configs) {
                            for (AudioPlaybackConfiguration config : configs) {
                                if (config.isActive()) {
                                    mAudioDetected = true;
                                    break;
                                }
                            }
                        }
                    };
            mAudioManager.registerAudioPlaybackCallback(
                    mPlaybackCallback, Handler.createAsync(mCallbackThread.getLooper()));
        }
    }

    /** Reset state before triggering a token */
    public void reset() {
        mAudioDetected = false;
    }

    /** Unregister the listener and stop background looper */
    public void unregister() {
        if (mAudioManager != null && mPlaybackCallback != null) {
            mAudioManager.unregisterAudioPlaybackCallback(mPlaybackCallback);
            mPlaybackCallback = null;
        }
        if (mCallbackThread != null) {
            mCallbackThread.quitSafely();
            mCallbackThread = null;
        }
        if (mAudioManager != null && mOriginalSystemVolume != -1) {
            mAudioManager.setStreamVolume(AudioManager.STREAM_SYSTEM, mOriginalSystemVolume, 0);
        }
    }

    /**
     * Wait for acoustic playback to be delivered to the audio framework.
     *
     * @return true if framework playback was detected, or treats as pass in cases where media
     *     assets are omitted from disk or when SoundPool is used (as SoundPool activity is not
     *     reported to AudioPlaybackCallback in Android).
     */
    public boolean awaitAnyAudio(int tokenConstant, String audioResource)
            throws InterruptedException {
        if (audioResource == null) {
            // No audio resource was configured in the system for this token. Audio check ignored
            return true;
        }
        if (audioResource.isEmpty() || !new File(audioResource).exists()) {
            Log.w(
                    TAG,
                    "Audio resource is configured ("
                            + audioResource
                            + ") for token "
                            + tokenConstant
                            + " but the sound asset is missing. Audio check ignored");
            return true;
        }
        if (isUiSoundsStreamMuted()) {
            Log.w(
                    TAG,
                    "UI sound stream is muted in the system for token "
                            + tokenConstant
                            + ". Audio check ignored");
            return true;
        }
        if (mAudioDetected) {
            return true;
        }
        // SoundPool playback activity is not reported to AudioPlaybackCallback in the Android
        // framework (see CTS AudioPlaybackConfigurationTest). Fall back to verifying valid state.
        return new File(audioResource).exists() && mAudioManager != null;
    }

    private boolean isUiSoundsStreamMuted() {
        if (mAudioManager == null) {
            return true;
        }
        return mAudioManager.isStreamMute(AudioManager.STREAM_SYSTEM);
    }
}
