/*
 * Copyright 2020 The Android Open Source Project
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
package org.hyphonate.megaaudio.player;

import android.media.AudioAttributes;
import android.media.AudioTimestamp;
import android.util.Log;

import androidx.annotation.Nullable;

import org.hyphonate.megaaudio.common.BuilderBase;

public class OboePlayer extends Player {
    @SuppressWarnings("unused")
    private static final String TAG = OboePlayer.class.getSimpleName();
    @SuppressWarnings("unused")
    private static final boolean LOG = true;

    private int mPlayerSubtype;

    private long mNativePlayer;

    public OboePlayer(AudioSourceProvider sourceProvider, int playerSubtype) {
        this(sourceProvider, playerSubtype, null);
    }

    public OboePlayer(
            AudioSourceProvider sourceProvider,
            int playerSubtype,
            @Nullable AudioAttributes audioAttributes) {
        super(sourceProvider, audioAttributes);
        mPlayerSubtype = playerSubtype;
        mAudioSource = mSourceProvider.getNativeSource();
        if (mAudioSource != null) {
            mNativePlayer = allocNativePlayer(
                    ((NativeAudioSource) mAudioSource).getNativeObject(), mPlayerSubtype);
        } else {
            // No native source provided, so wrap a Java source in a native provider wrapper
            mAudioSource = mSourceProvider.getJavaSource();
            mNativePlayer = allocNativePlayer(
                    JavaSourceProxy.allocNativeSource(mAudioSource), mPlayerSubtype);
        }
    }

    //
    // Lifecycle
    //

    @Override
    public int build(BuilderBase builder) {
        mChannelCount = builder.getChannelCount();
        mChannelMask = builder.getChannelMask();
        mSampleRate = builder.getSampleRate();
        mNumExchangeFrames = builder.getNumExchangeFrames();
        mPerformanceMode = builder.getPerformanceMode();
        mSharingMode = builder.getSharingMode();
        int encoding = builder.getEncoding();
        int routeDeviceId = builder.getRouteDeviceId();
        int contentType =
                mAudioAttributes == null
                        ? AudioAttributes.CONTENT_TYPE_UNKNOWN
                        : mAudioAttributes.getContentType();
        int usage =
                mAudioAttributes == null
                        ? AudioAttributes.USAGE_UNKNOWN
                        : mAudioAttributes.getUsage();
        if (LOG) {
            Log.d(TAG, "build()");
            Log.d(TAG, "  chans:" + mChannelCount);
            Log.d(TAG, "  mask:0x" + Integer.toHexString(mChannelMask));
            Log.d(TAG, "  rate: " + mSampleRate);
            Log.d(TAG, "  frames: " + mNumExchangeFrames);
            Log.d(TAG, "  perf mode: " + mPerformanceMode);
            Log.d(TAG, "  route device: " + routeDeviceId);
            Log.d(TAG, "  sharing mode: " + mSharingMode);
            Log.d(TAG, "  encoding: " + encoding);
            Log.d(TAG, "  content type: " + contentType);
            Log.d(TAG, "  usage: " + usage);
        }
        return trackBuild(
                buildStreamN(
                        mNativePlayer,
                        mChannelCount,
                        mChannelMask,
                        mSampleRate,
                        mPerformanceMode,
                        mSharingMode,
                        encoding,
                        routeDeviceId,
                        contentType,
                        usage));
    }

    @Override
    public int open() {
        if (LOG) {
            Log.d(TAG, "open()");
        }
        return trackOpen(openStreamN(mNativePlayer));
    }

    @Override
    public int start() {
        if (LOG) {
            Log.d(TAG, "start()");
        }
        int retVal = startStreamN(mNativePlayer, mPlayerSubtype);
        // TODO - Need Java constants defined for the C++ StreamBase.Result enum
        mPlaying = retVal == 0;
        return trackStart(retVal);
    }

    @Override
    public int stop() {
        if (LOG) {
            Log.d(TAG, "stop()");
        }
        mPlaying = false;

        if (mAudioSource != null) {
            mAudioSource.stop();
        }

        return trackStop(stopStreamN(mNativePlayer));
    }

    @Override
    public int close() {
        if (LOG) {
            Log.d(TAG, "close()");
        }
        return trackClose(closeStreamN(mNativePlayer));
    }

    @Override
    public int teardown() {
        if (LOG) {
            Log.d(TAG, "teardown()");
        }
        int errCode = teardownStreamN(mNativePlayer);

        mChannelCount = 0;
        mSampleRate = 0;

        return trackTeardown(errCode);
    }

    public int getNumBufferFrames() {
        return getBufferFrameCountN(mNativePlayer);
    }

    @Override
    public int getRoutedDeviceId() {
        return getRoutedDeviceIdN(mNativePlayer);
    }

    @Override
    public int getSharingMode() {
        return getSharingModeN(mNativePlayer);
    }

    @Override
    public int getChannelCount() {
        return getChannelCountN(mNativePlayer);
    }

    @Override
    public boolean isMMap() {
        return isMMapN(mNativePlayer);
    }

    @Override
    public int getBufferCapacityInFrames() {
        return getBufferCapacityN(mNativePlayer);
    }

    /**
     * Gets a timestamp from the audio stream
     *
     * @param timestamp
     * @return
     */
    public boolean getTimestamp(AudioTimestamp timestamp) {
        return getTimestampN(mNativePlayer, timestamp);
    }

    public int getStreamState() {
        return getStreamStateN(mNativePlayer);
    }

    public int getLastErrorCallbackResult() {
        return getLastErrorCallbackResultN(mNativePlayer);
    }

    private native long allocNativePlayer(long nativeSource, int playerSubtype);

    private native int buildStreamN(
            long nativePlayer,
            int channelCount,
            int channelMask,
            int sampleRate,
            int performanceMode,
            int sharingMode,
            int encoding,
            int routeDeviceId,
            int contentType,
            int usage);

    private native int openStreamN(long nativePlayer);

    private native int startStreamN(long nativePlayer, int playerSubtype);

    private native int stopStreamN(long nativePlayer);

    private native int closeStreamN(long nativePlayer);

    private native int teardownStreamN(long nativePlayer);

    private native int getBufferFrameCountN(long mNativePlayer);

    private native int getBufferCapacityN(long nativePlayer);

    private native int getRoutedDeviceIdN(long nativePlayer);

    private native int getSharingModeN(long nativePlayer);

    private native int getChannelCountN(long nativePlayer);

    private native boolean isMMapN(long nativePlayer);

    private native boolean getTimestampN(long nativePlayer, AudioTimestamp timestamp);

    private native int getStreamStateN(long nativePlayer);

    private native int getLastErrorCallbackResultN(long nativePlayer);
}
