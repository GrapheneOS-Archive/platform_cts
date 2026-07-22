/*
 * Copyright 2024 The Android Open Source Project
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

package android.virtualdevice.cts.camera;

import static android.virtualdevice.cts.camera.util.VirtualCameraUtils.createHandler;

import static com.google.common.truth.Truth.assertThat;

import android.media.Image;
import android.media.ImageWriter;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;

import androidx.annotation.GuardedBy;
import androidx.annotation.NonNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A fake pair of video encoder/decoder writing mock data on a surface and incrementing
 * the provided timestamp for each decoded frame.
 */
public class SteadyTimestampCodec implements AutoCloseable {

    private static final int VIDEO_BITRATE = 4000000;
    private static final int I_FRAME_INTERVAL = 0;
    private static final String MIMETYPE = MediaFormat.MIMETYPE_VIDEO_AVC;
    private static final int COLOR_FORMAT =
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible;
    private static final int TIMEOUT_MILLIS = 1000;

    // Enable debug logging at runtime with "adb shell setprop log.tag.SteadyTimestampCodec DEBUG"
    private static final String TAG = "SteadyTimestampCodec";
    private static final boolean DEBUG = Log.isLoggable(TAG, Log.DEBUG);
    private final AtomicReference<MediaCodec> mDecoderRef;
    private final AtomicReference<MediaCodec> mEncoderRef;

    private final AtomicReference<Boolean> mCodecRunning = new AtomicReference<>(false);
    private static class BufferData {
        final byte[] data;
        final MediaCodec.BufferInfo info;
        BufferData(byte[] data, MediaCodec.BufferInfo bufferInfo) {
            this.data = data;
            this.info = new MediaCodec.BufferInfo();
            // Offset is 0 because we copied only the valid data segment.
            this.info.set(0, bufferInfo.size, bufferInfo.presentationTimeUs, bufferInfo.flags);
        }
    }

    private final LinkedBlockingDeque<BufferData> mBufferQueue = new LinkedBlockingDeque<>();
    private final int mWidth;
    private final int mHeight;
    private final int mFps;
    private final long mTimestampIncrementNs;
    // Start timeline at 10ms. In BufferQueue, a timestamp of 0 acts as an uninitialized
    // sentinel. This triggers a HAL system clock fallback for Frame 1 if we start timeline
    // from 0, causing non-monotonic jumps and buffer drops on Cuttlefish emulators.
    private long mRenderTimestampNs = 10_000_000L;
    private Handler mDecoderHandler;
    private Handler mEncoderHandler;
    private final byte[] mBlackFrameData;

    private final Object mLock = new Object();

    @GuardedBy("mLock")
    private long mLastWrittenTimestampNs = -1L;

    private abstract static class MediaCodecCallback extends MediaCodec.Callback {
        @Override
        public void onError(@NonNull MediaCodec mediaCodec,
                @NonNull MediaCodec.CodecException exception) {
            Log.e(TAG, "MediaCodecCallback onError Exception: " + exception);
            throw exception;
        }

        @Override
        public void onOutputFormatChanged(@NonNull MediaCodec mediaCodec,
                @NonNull MediaFormat mediaFormat) {
            // Do nothing;
        }
    }

    /**
     * Create a codec with presentation timestamp starting at 0.
     *
     * @param width             The width of the video to encode/decode
     * @param height            The height of the video to encode/decode
     * @param fps               The targeted frames per second
     */
    public SteadyTimestampCodec(int width, int height, int fps) {
        Log.i(TAG, "Create SteadyTimestampCodec with fps: " + fps + " and DEBUG logs enabled: "
                + DEBUG);
        MediaCodecInfo[] codecs = new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
        if (DEBUG) {
            Log.d(TAG, "Available Regular Codecs count: " + codecs.length);

            for (int i = 0; i < codecs.length; i++) {
                Log.d(TAG, "Codec[" + i + "] name: " + codecs[i].getName()
                        + " isEncoder: " + codecs[i].isEncoder());
            }
        }

        mWidth = width;
        mHeight = height;
        mFps = fps;
        // Intentionally bigger increment step so it can recover if a frame is skipped and
        // the framework duplicates a frame
        mTimestampIncrementNs = 2L * 1_000_000_000 / fps;
        mEncoderRef = new AtomicReference<>(createEncoder());
        mDecoderRef = new AtomicReference<>(null);
        // This can be a computation intensive operation, best is to generate and cache the data
        mBlackFrameData = generateBlackFrameData(mWidth, mHeight);
    }

    private static void writeBlankFrame(@NonNull Surface surface) {
        if (DEBUG) {
            Log.d(TAG, "Writing blank frame to surface and initial timestamp.");
        }
        ImageWriter imageWriter = ImageWriter.newInstance(surface, 1);
        Image image = imageWriter.dequeueInputImage();
        image.setTimestamp(1);
        imageWriter.queueInputImage(image);
        imageWriter.close();
    }

    private MediaCodec createEncoder() {
        MediaCodec.Callback encoderCallback = new MediaCodecCallback() {
            @Override
            public void onInputBufferAvailable(@NonNull MediaCodec encoder, int i) {
                if (DEBUG) {
                    Log.d(TAG,
                            "Encoder onInputBufferAvailable() called with: codec = ["
                                    + encoder + "], i = [" + i + "] mCodecRunning = "
                                    + mCodecRunning.get());
                }
                if (!mCodecRunning.get()) {
                    Log.d(TAG, "Encoder onInputBufferAvailable, but no Codec running yet!");
                    return;
                }
                try {
                    if (i >= 0) {
                        ByteBuffer inputBuffer = encoder.getInputBuffer(i);
                        assertThat(inputBuffer).isNotNull();
                        inputBuffer.clear();
                        inputBuffer.put(mBlackFrameData);
                        encoder.queueInputBuffer(i, 0, mBlackFrameData.length, 0, 0); // Custom PTS
                        if (DEBUG) {
                            Log.d(TAG, "Encoder queueInputBuffer() called with i = [" + i + "]");
                        }
                    }
                } catch (IllegalStateException exception) {
                    Log.e(TAG, "Encoder onInputBufferAvailable Exception: " + exception);
                    mCodecRunning.set(false);
                }
            }

            @Override
            public void onOutputBufferAvailable(@NonNull MediaCodec mediaCodec, int i,
                    @NonNull MediaCodec.BufferInfo bufferInfo) {
                if (DEBUG) {
                    Log.d(TAG, "Encoder onOutputBufferAvailable() called with: codec = ["
                                    + mediaCodec + "], i = [" + i + "] mCodecRunning = "
                                    + mCodecRunning.get());
                }
                if (!mCodecRunning.get()) {
                    Log.d(TAG, "Encoder onOutputBufferAvailable, but no Codec running yet!");
                    return;
                }
                ByteBuffer outputBuffer = mediaCodec.getOutputBuffer(i);
                assertThat(outputBuffer).isNotNull();
                byte[] bytes = new byte[outputBuffer.remaining()];
                outputBuffer.get(bytes);
                mBufferQueue.offer(new BufferData(bytes, bufferInfo));
                mediaCodec.releaseOutputBuffer(i, false);
            }
        };

        MediaFormat format = MediaFormat.createVideoFormat(MIMETYPE, mWidth, mHeight);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, COLOR_FORMAT);
        format.setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, mFps);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL);

        MediaCodec encoder = createEncoderByType();
        if (encoder == null) {
            Log.e(TAG, "createEncoderByType failed, retrying by name.");
            encoder = createEncoderByName(format);
        }

        if (encoder != null) {
            if (DEBUG) {
                Log.d(TAG, "Encoder supported color formats: " + Arrays.toString(
                        encoder.getCodecInfo().getCapabilitiesForType(MIMETYPE).colorFormats)
                        + " requested: " +  COLOR_FORMAT);
            }
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            mEncoderHandler = createHandler("encoder-callback");
            encoder.setCallback(encoderCallback, mEncoderHandler);
            return encoder;
        }

        return null;
    }

    private MediaCodec createEncoderByType() {
        try {
            return MediaCodec.createEncoderByType(MIMETYPE);
        } catch (IOException e) {
            Log.e(TAG, "createEncoderByType " + MIMETYPE + " fails with Exception: " + e);
        }
        return null;
    }

    private MediaCodec createEncoderByName(MediaFormat format) {
        try {
            MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            String codecName = list.findEncoderForFormat(format);
            if (codecName == null) {
                Log.e(TAG, "createEncoderByName for " + MIMETYPE
                        + " can't find the codec in regular codecs list.");
                return null;
            }
            return MediaCodec.createByCodecName(codecName);
        } catch (IOException e) {
            Log.e(TAG, "createEncoderByName " + MIMETYPE + " fails with Exception: " + e);
        }

        return null;
    }

    private MediaCodec createDecoder(Surface surface) {
        MediaCodec.Callback decoderCallback =
                new MediaCodecCallback() {
                    @Override
                    public void onInputBufferAvailable(@NonNull MediaCodec mediaCodec, int i) {
                        if (DEBUG) {
                            Log.d(
                                    TAG,
                                    "Decoder onInputBufferAvailable() called with: codec = ["
                                            + mediaCodec
                                            + "], i = ["
                                            + i
                                            + "] mCodecRunning = "
                                            + mCodecRunning.get());
                        }
                        if (!mCodecRunning.get()) {
                            Log.d(TAG, "Decoder onInputBufferAvailable, but no Codec running yet!");
                            return;
                        }
                        try {
                            BufferData bufferData = mBufferQueue.poll(
                                    TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
                            if (!mCodecRunning.get()) {
                                return;
                            }
                            if (bufferData == null) {
                                Log.w(TAG, "Decoder: onInputBufferAvailable() no data queued");
                                return;
                            }
                            ByteBuffer inputBuffer = mediaCodec.getInputBuffer(i);
                            assertThat(inputBuffer).isNotNull();
                            inputBuffer.clear();
                            inputBuffer.put(bufferData.data);
                            mediaCodec.queueInputBuffer(
                                    i, 0, bufferData.info.size,
                                    bufferData.info.presentationTimeUs, bufferData.info.flags);
                        } catch (InterruptedException e) {
                            Log.e(
                                    TAG,
                                    "onInputBufferAvailable fails with interrupted Exception: "
                                            + e);
                            throw new RuntimeException("Timeout polling for encoded buffer", e);
                        } catch (IllegalStateException e) {
                            Log.e(TAG, "onInputBufferAvailable fails with Exception: " + e);
                            mCodecRunning.set(false);
                        }
                    }

                    @Override
                    public void onOutputBufferAvailable(
                            @NonNull MediaCodec mediaCodec,
                            int i,
                            @NonNull MediaCodec.BufferInfo bufferInfo) {
                        if (DEBUG) {
                            Log.d(
                                    TAG,
                                    "Decoder onOutputBufferAvailable() called with: codec = ["
                                            + mediaCodec
                                            + "], i = ["
                                            + i
                                            + "] mCodecRunning = "
                                            + mCodecRunning.get());
                        }
                        if (!mCodecRunning.get()) {
                            Log.d(
                                    TAG,
                                    "Decoder onOutputBufferAvailable, but no Codec running yet!");
                            return;
                        }
                        if (DEBUG) {
                            Log.d(
                                    TAG,
                                    "Decoder onOutputBufferAvailable() mRenderTimestampNs:"
                                            + mRenderTimestampNs);
                        }

                        try {
                            mediaCodec.releaseOutputBuffer(i, mRenderTimestampNs);
                        } catch (IllegalStateException e) {
                            Log.e(
                                    TAG,
                                    "Decoder onOutputBufferAvailable releaseOutputBuffer"
                                            + " fails with Exception: "
                                            + e);
                        }

                        synchronized (mLock) {
                            mLastWrittenTimestampNs = mRenderTimestampNs;
                            mRenderTimestampNs += mTimestampIncrementNs;
                            mLock.notifyAll();
                        }
                    }
                };

        MediaFormat format = MediaFormat.createVideoFormat(MIMETYPE, mWidth, mHeight);
        format.setInteger(MediaFormat.KEY_FRAME_RATE, mFps);

        MediaCodec decoder = createDecoderByType();
        if (decoder == null) {
            Log.e(TAG, "createDecoderByType failed, retrying by name.");
            decoder = createDecoderByName(format);
        }

        if (decoder != null) {
            decoder.configure(format, surface, null, 0);
            mDecoderHandler = createHandler("decoder-callback");
            decoder.setCallback(decoderCallback, mDecoderHandler);
            return decoder;
        }

        return null;
    }

    private MediaCodec createDecoderByType() {
        try {
            return MediaCodec.createDecoderByType(MIMETYPE);
        } catch (IOException e) {
            Log.e(TAG, "createDecoderByType " + MIMETYPE + " fails with Exception: " + e);
        }
        return null;
    }

    private MediaCodec createDecoderByName(MediaFormat format) {
        try {
            MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            String codecName = list.findDecoderForFormat(format);
            if (codecName == null) {
                Log.e(TAG, "createDecoderByName for " + MIMETYPE
                        + " can't find the codec in regular codecs list.");
                return null;
            }

            return MediaCodec.createByCodecName(codecName);
        } catch (IOException e) {
            Log.e(TAG, "createDecoderByName " + MIMETYPE + " fails with Exception: " + e);
        }

        return null;
    }

    private static byte[] generateBlackFrameData(int width, int height) {
        int ySize = width * height;
        int uvSize = ySize / 4;
        byte[] data = new byte[ySize + uvSize * 2];

        // Y plane (black)
        Arrays.fill(data, 0, ySize, (byte) 0);
        // U and V planes (neutral gray)
        Arrays.fill(data, ySize, ySize + uvSize * 2, (byte) 0xFF);
        return data;
    }

    public long getLastRenderTimestampNs() {
        synchronized (mLock) {
            return mLastWrittenTimestampNs;
        }
    }

    /**
     * Blocks until the codec has rendered a frame with a timestamp greater than the specified
     * lastTimestampNs, or until the timeout elapses.
     *
     * @param lastTimestampNs The timestamp of the last observed frame.
     * @param timeoutMillis The maximum time to wait in milliseconds.
     * @return The timestamp of the newly rendered frame, or the existing lastTimestampNs if the
     *     wait timed out.
     */
    public long waitForNextFrame(long lastTimestampNs, long timeoutMillis) {
        long startTimeMillis = SystemClock.uptimeMillis();
        synchronized (mLock) {
            while (mLastWrittenTimestampNs <= lastTimestampNs) {
                long elapsedMillis = SystemClock.uptimeMillis() - startTimeMillis;
                long remainingMillis = timeoutMillis - elapsedMillis;
                if (remainingMillis <= 0) {
                    Log.w(TAG, "Timed out waiting for next frame after " + timeoutMillis + "ms");
                    break;
                }
                try {
                    mLock.wait(remainingMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    Log.e(TAG, "Interrupted while waiting for next frame", e);
                    break;
                }
            }
            return mLastWrittenTimestampNs;
        }
    }

    /** Returns the name of the codec used by the encoder. */
    String getCodecName() {
        MediaCodec encoder = mEncoderRef.get();
        return encoder != null ? encoder.getName() : "unknown";
    }

    /**
     * Set the output surface onto which the decoded data should be written and start the codec.
     */
    public void setSurfaceAndStart(@NonNull Surface surface) {
        if (DEBUG) {
            Log.d(TAG, "Setting surface " + surface + " and start.");
        }
        writeBlankFrame(surface);
        MediaCodec decoder = createDecoder(surface);
        assertThat(decoder).isNotNull();
        mDecoderRef.set(decoder);
        mCodecRunning.set(true);
        mEncoderRef.get().start();
        decoder.start();
        if (DEBUG) {
            Log.d(TAG, "Set surface with decoder " + decoder + " and started.");
        }
    }

    /** Stops and release the codecs */
    @Override
    public void close() {
        if (DEBUG) {
            Log.d(TAG, "Starting close, before releasing codecs...");
        }
        mCodecRunning.set(false);
        mDecoderRef.get().stop();
        mEncoderRef.get().stop();
        mDecoderRef.get().release();
        mEncoderRef.get().release();
        mDecoderHandler.getLooper().quit();
        mEncoderHandler.getLooper().quit();
        if (DEBUG) {
            Log.d(TAG, "Close done, codecs are released.");
        }
    }
}
