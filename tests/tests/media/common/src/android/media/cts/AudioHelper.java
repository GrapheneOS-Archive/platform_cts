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

package android.media.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.util.Log;

import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.DeviceReportLog;
import com.android.compatibility.common.util.FeatureUtil;
import com.android.compatibility.common.util.MediaUtils;
import com.android.compatibility.common.util.ResultType;
import com.android.compatibility.common.util.ResultUnit;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.Objects;
import java.util.function.Supplier;

// Used for statistics and loopers in listener tests.
// See AudioRecordTest.java and AudioTrack_ListenerTest.java.
public class AudioHelper {
    private static final String TAG = "AudioHelper";
    private static final boolean mIsRelaxedTimingDevice;

    static {
        boolean isRelaxedTimingDevice = false;
        try {
            isRelaxedTimingDevice = Build.IS_EMULATOR || MediaUtils.onFrankenDevice();
        } catch (Exception e) {
            Log.w(TAG, "Cannot determine if device is RelaxedTimingDevice type. " + e);
        }
        mIsRelaxedTimingDevice = isRelaxedTimingDevice;
    }

    /**
     * Check if running on a relaxed timing device, such as Cuttlefish, GSI, or Emulator.
     *
     * <p>Such a device is not an actual shipping configuration, but one where functional
     * compatibility is being tested instead of performance.
     *
     * @return true if a relaxed timing device.
     */
    public static boolean isRelaxedTimingDevice() {
        return mIsRelaxedTimingDevice;
    }

    // asserts key equals expected in the metrics bundle.
    public static void assertMetricsKeyEquals(
            PersistableBundle metrics, String key, Object expected) {
        Object actual = metrics.get(key);
        assertEquals("metric " + key + " actual " + actual + " != " + " expected " + expected,
                expected, actual);
    }

    // asserts key exists in the metrics bundle.
    public static void assertMetricsKey(PersistableBundle metrics, String key) {
        Object actual = metrics.get(key);
        assertNotNull("metric " + key + " does not exist", actual);
    }

    // create sine waves or chirps for data arrays
    public static byte[] createSoundDataInByteArray(int bufferSamples, final int sampleRate,
            final double frequency, double sweep) {
        final double rad = 2 * Math.PI * frequency / sampleRate;
        byte[] vai = new byte[bufferSamples];
        sweep = Math.PI * sweep / ((double)sampleRate * vai.length);
        for (int j = 0; j < vai.length; j++) {
            int unsigned =  (int)(Math.sin(j * (rad + j * sweep)) * Byte.MAX_VALUE)
                    + Byte.MAX_VALUE & 0xFF;
            vai[j] = (byte) unsigned;
        }
        return vai;
    }

    public static short[] createSoundDataInShortArray(int bufferSamples, final int sampleRate,
            final double frequency, double sweep) {
        final double rad = 2 * Math.PI * frequency / sampleRate;
        short[] vai = new short[bufferSamples];
        sweep = Math.PI * sweep / ((double)sampleRate * vai.length);
        for (int j = 0; j < vai.length; j++) {
            vai[j] = (short)(Math.sin(j * (rad + j * sweep)) * Short.MAX_VALUE);
        }
        return vai;
    }

    public static float[] createSoundDataInFloatArray(int bufferSamples, final int sampleRate,
            final double frequency, double sweep) {
        final double rad = 2 * Math.PI * frequency / sampleRate;
        float[] vaf = new float[bufferSamples];
        sweep = Math.PI * sweep / ((double)sampleRate * vaf.length);
        for (int j = 0; j < vaf.length; j++) {
            vaf[j] = (float)(Math.sin(j * (rad + j * sweep)));
        }
        return vaf;
    }

    /**
     * Creates a {@link ByteBuffer} containing short values defining a sine wave or chirp sound.
     *
     * @param bufferSamples number of short samples in the buffer
     * @param sampleRate of the output signal
     * @param frequency the base frequency of the sine wave
     * @param sweep if 0 will generate a sine wave with the given frequency otherwise a chirp sound
     * @return a newly allocated {@link ByteBuffer} containing the described audio signal
     */
    public static ByteBuffer createSoundDataInShortByteBuffer(int bufferSamples,
            final int sampleRate, final double frequency, double sweep) {
        final double rad = 2.0f * (float) Math.PI * frequency / (float) sampleRate;
        ByteBuffer audioBuffer = ByteBuffer.allocate(bufferSamples * Short.BYTES);
        ShortBuffer samples = audioBuffer.order(ByteOrder.nativeOrder()).asShortBuffer();
        sweep = Math.PI * sweep / ((double) sampleRate * bufferSamples);
        for (int j = 0; j < bufferSamples; ++j) {
            short vai = (short) (Math.sin(j * (rad + j * sweep)) * Short.MAX_VALUE);
            samples.put(vai);
        }

        audioBuffer.rewind();
        return audioBuffer;
    }

    /**
     * Returns a consecutive bit mask starting from the 0th bit indicating which channels
     * are active, used for maskArray below.
     *
     * @param channelMask the channel mask for audio data.
     * @param validMask the valid channels to permit (should be a subset of channelMask) but
     *                  not checked.
     * @return an integer whose consecutive bits are set for the channels that are permitted.
     */
    private static int packMask(int channelMask, int validMask) {
        final int channels = Integer.bitCount(channelMask);
        if (channels == 0) {
            throw new IllegalArgumentException("invalid channel mask " + channelMask);
        }
        int packMask = 0;
        for (int i = 0; i < channels; ++i) {
            final int lowbit = channelMask & -channelMask;
            packMask |= (validMask & lowbit) != 0 ? (1 << i) : 0;
            channelMask -= lowbit;
        }
        return packMask;
    }

    /**
     * Zeroes out channels in an array of audio data for testing.
     *
     * @param array of audio data.
     * @param channelMask representation for the audio data.
     * @param validMask which channels are valid (other channels will be zeroed out).  A subset
     *                  of channelMask.
     */
    public static void maskArray(byte[] array, int channelMask, int validMask) {
        final int packMask = packMask(channelMask, validMask);
        final int channels = Integer.bitCount(channelMask);
        int j = 0;
        for (int i = 0; i < array.length; ++i) {
            if ((packMask & (1 << j)) == 0) {
                array[i] = 0;
            }
            if (++j >= channels) {
                j = 0;
            }
        }
    }

    public static void maskArray(short[] array, int channelMask, int validMask) {
        final int packMask = packMask(channelMask, validMask);
        final int channels = Integer.bitCount(channelMask);
        int j = 0;
        for (int i = 0; i < array.length; ++i) {
            if ((packMask & (1 << j)) == 0) {
                array[i] = 0;
            }
            if (++j >= channels) {
                j = 0;
            }
        }
    }

    public static void maskArray(float[] array, int channelMask, int validMask) {
        final int packMask = packMask(channelMask, validMask);
        final int channels = Integer.bitCount(channelMask);
        int j = 0;
        for (int i = 0; i < array.length; ++i) {
            if ((packMask & (1 << j)) == 0) {
                array[i] = 0;
            }
            if (++j >= channels) {
                j = 0;
            }
        }
    }

    /**
     * Create and fill a short array with complete sine waves so we can
     * hear buffer underruns more easily.
     */
    public static short[] createSineWavesShort(int numFrames, int samplesPerFrame,
            int numCycles, double amplitude) {
        final short[] data = new short[numFrames * samplesPerFrame];
        final double rad = numCycles * 2.0 * Math.PI / numFrames;
        for (int j = 0; j < data.length;) {
            short sample = (short)(amplitude * Math.sin(j * rad) * Short.MAX_VALUE);
            for (int sampleIndex = 0; sampleIndex < samplesPerFrame; sampleIndex++) {
                data[j++] = sample;
            }
        }
        return data;
    }

    public static int frameSizeFromFormat(AudioFormat format) {
        return format.getChannelCount()
                * format.getBytesPerSample(format.getEncoding());
    }

    public static int frameCountFromMsec(int ms, AudioFormat format) {
        return ms * format.getSampleRate() / 1000;
    }

    public static boolean isDesktopDevice() {
        return "desktop".equals(SystemProperties.get("ro.build.characteristics"));
    }

    public static class Statistics {
        public void add(double value) {
            final double absValue = Math.abs(value);
            mSum += value;
            mSumAbs += absValue;
            mMaxAbs = Math.max(mMaxAbs, absValue);
            ++mCount;
        }

        public double getAvg() {
            if (mCount == 0) {
                return 0;
            }
            return mSum / mCount;
        }

        public double getAvgAbs() {
            if (mCount == 0) {
                return 0;
            }
            return mSumAbs / mCount;
        }

        public double getMaxAbs() {
            return mMaxAbs;
        }

        private int mCount = 0;
        private double mSum = 0;
        private double mSumAbs = 0;
        private double mMaxAbs = 0;
    }

    // for listener tests
    // lightweight java.util.concurrent.Future*
    public static class FutureLatch<T>
    {
        private T mValue;
        private boolean mSet;
        public void set(T value)
        {
            synchronized (this) {
                assert !mSet;
                mValue = value;
                mSet = true;
                notify();
            }
        }
        public T get()
        {
            T value;
            synchronized (this) {
                while (!mSet) {
                    try {
                        wait();
                    } catch (InterruptedException e) {
                        ;
                    }
                }
                value = mValue;
            }
            return value;
        }
    }

    // for listener tests
    // represents a factory for T
    public interface MakesSomething<T>
    {
        T makeSomething();
    }

    // for listener tests
    // used to construct an object in the context of an asynchronous thread with looper
    public static class MakeSomethingAsynchronouslyAndLoop<T>
    {
        private Thread mThread;
        volatile private Looper mLooper;
        private final MakesSomething<T> mWhatToMake;

        public MakeSomethingAsynchronouslyAndLoop(MakesSomething<T> whatToMake)
        {
            assert whatToMake != null;
            mWhatToMake = whatToMake;
        }

        public T make()
        {
            final FutureLatch<T> futureLatch = new FutureLatch<T>();
            mThread = new Thread()
            {
                @Override
                public void run()
                {
                    Looper.prepare();
                    mLooper = Looper.myLooper();
                    T something = mWhatToMake.makeSomething();
                    futureLatch.set(something);
                    Looper.loop();
                }
            };
            mThread.start();
            return futureLatch.get();
        }
        public void join()
        {
            mLooper.quit();
            try {
                mThread.join();
            } catch (InterruptedException e) {
                ;
            }
            // avoid dangling references
            mLooper = null;
            mThread = null;
        }
    }

    public static int outChannelMaskFromInChannelMask(int channelMask) {
        switch (channelMask) {
            case AudioFormat.CHANNEL_IN_MONO:
                return AudioFormat.CHANNEL_OUT_MONO;
            case AudioFormat.CHANNEL_IN_STEREO:
                return AudioFormat.CHANNEL_OUT_STEREO;
            default:
                return AudioFormat.CHANNEL_INVALID;
        }
    }

    @CddTest(requirement="5.10/C-1-6,C-1-7")
    public static class TimestampVerifier {

        // CDD 5.6 1ms timestamp accuracy
        // a validity check
        private final double TEST_MAX_JITTER_MS_ALLOWED;
        // flaky tolerance 3x
        private final double TEST_STD_JITTER_MS_ALLOWED;
        // CDD requirement warning
        private final double TEST_STD_JITTER_MS_WARN;

        // CDD 5.6 100ms track startup latency
        private final double TEST_STARTUP_TIME_MS_ALLOWED; // error
        private final double TEST_STARTUP_TIME_MS_WARN; // warning
        private final double TEST_STARTUP_TIME_MS_INFO; // informational

        private static final int MILLIS_PER_SECOND = 1000;
        private static final long NANOS_PER_MILLISECOND = 1000000;
        private static final long NANOS_PER_SECOND = NANOS_PER_MILLISECOND * MILLIS_PER_SECOND;
        private static final String REPORT_LOG_NAME = "CtsMediaTestCases";

        private final String mTag;
        private final int mSampleRate;
        private final long mStartFrames; // initial timestamp condition for verification.

        // Running statistics
        private int mCount = 0;
        private long mLastFrames = 0;
        private long mLastTimeNs = 0;
        private int mJitterCount = 0;
        private double mMeanJitterMs = 0.;
        private double mSecondMomentJitterMs = 0.;
        private double mMaxAbsJitterMs = 0.;
        private int mWarmupCount = 0;

        public TimestampVerifier(@Nullable String tag, @IntRange(from=4000) int sampleRate,
                                 long startFrames, boolean isProAudioDevice) {
            mTag = tag;  // Log accepts null
            mSampleRate = sampleRate;
            mStartFrames = startFrames;

            // Adjust all of the hard assert limits by toleranceScale.
            final int toleranceScale = isRelaxedTimingDevice() ? 8 : 1;
            TEST_MAX_JITTER_MS_ALLOWED = (isWatch() ? 23. : isXr() ? 8.5 : 6.) * toleranceScale;
            TEST_STD_JITTER_MS_ALLOWED = (isWatch() ? 7. : isXr() ? 6.2 : 3.) * toleranceScale;
            TEST_STD_JITTER_MS_WARN = 1.;

            TEST_STARTUP_TIME_MS_ALLOWED = 500. * toleranceScale;
            // Warning if higher than MUST value for pro audio.  Zero means ignore.
            TEST_STARTUP_TIME_MS_WARN = isProAudioDevice ? 200. : 0.;
            TEST_STARTUP_TIME_MS_INFO = 100.;
        }

        public int getJitterCount() { return mJitterCount; }
        public double getMeanJitterMs() { return mMeanJitterMs; }
        public double getStdJitterMs() { return Math.sqrt(mSecondMomentJitterMs / mJitterCount); }
        public double getMaxAbsJitterMs() { return mMaxAbsJitterMs; }
        public double getStartTimeNs() {
            return mLastTimeNs - ((mLastFrames - mStartFrames) * NANOS_PER_SECOND / mSampleRate);
        }

        public void add(@NonNull AudioTimestamp ts) {
            final long frames = ts.framePosition;
            final long timeNs = ts.nanoTime;

            assertTrue(mTag + " timestamps must have causal time", System.nanoTime() >= timeNs);

            if (mCount > 0) { // need delta info from previous iteration (skipping first)
                final long deltaFrames = frames - mLastFrames;
                final long deltaTimeNs = timeNs - mLastTimeNs;

                if (deltaFrames == 0 && deltaTimeNs == 0) return;

                final double deltaFramesNs = (double)deltaFrames * NANOS_PER_SECOND / mSampleRate;
                final double jitterMs = (deltaTimeNs - deltaFramesNs)  // actual - expected
                        * (1. / NANOS_PER_MILLISECOND);

                Log.d(mTag, "frames(" + frames
                        + ") timeNs(" + timeNs
                        + ") lastframes(" + mLastFrames
                        + ") lastTimeNs(" + mLastTimeNs
                        + ") deltaFrames(" + deltaFrames
                        + ") deltaTimeNs(" + deltaTimeNs
                        + ") jitterMs(" + jitterMs + ")");
                assertTrue(mTag + " timestamp time should be increasing", deltaTimeNs >= 0);
                assertTrue(mTag + " timestamp frames should be increasing", deltaFrames >= 0);

                if (mLastFrames != 0) {
                    if (mWarmupCount++ > 1) { // ensure device is warmed up
                        // Welford's algorithm
                        // https://en.wikipedia.org/wiki/Algorithms_for_calculating_variance
                        ++mJitterCount;
                        final double delta = jitterMs - mMeanJitterMs;
                        mMeanJitterMs += delta / mJitterCount;
                        final double delta2 = jitterMs - mMeanJitterMs;
                        mSecondMomentJitterMs += delta * delta2;

                        // jitterMs is signed, so max uses abs() here.
                        final double absJitterMs = Math.abs(jitterMs);
                        if (absJitterMs > mMaxAbsJitterMs) {
                            mMaxAbsJitterMs = absJitterMs;
                        }
                    }
                }
            }
            ++mCount;
            mLastFrames = frames;
            mLastTimeNs = timeNs;
        }

        public void verifyAndLog(long trackStartTimeNs, @Nullable String logName) {
            // enough timestamps?
            assertTrue(mTag + " need at least 2 jitter measurements", mJitterCount >= 2);

            // Compute startup time and std jitter.
            final int startupTimeMs =
                    (int) ((getStartTimeNs() - trackStartTimeNs) / NANOS_PER_MILLISECOND);
            final double stdJitterMs = getStdJitterMs();

            // Check startup time
            assertTrue(mTag + " expect startupTimeMs " + startupTimeMs
                            + " <= " + TEST_STARTUP_TIME_MS_ALLOWED,
                    startupTimeMs <= TEST_STARTUP_TIME_MS_ALLOWED);
            if (TEST_STARTUP_TIME_MS_WARN > 0 && startupTimeMs > TEST_STARTUP_TIME_MS_WARN) {
                Log.w(mTag, "CDD warning: startup time " + startupTimeMs
                        + " > " + TEST_STARTUP_TIME_MS_WARN);
            } else if (startupTimeMs > TEST_STARTUP_TIME_MS_INFO) {
                Log.i(mTag, "CDD informational: startup time " + startupTimeMs
                        + " > " + TEST_STARTUP_TIME_MS_INFO);
            }

            // Check maximum jitter
            assertTrue(mTag + " expect maxAbsJitterMs(" + mMaxAbsJitterMs + ") < "
                            + TEST_MAX_JITTER_MS_ALLOWED,
                    mMaxAbsJitterMs < TEST_MAX_JITTER_MS_ALLOWED);

            // Check std jitter
            if (stdJitterMs > TEST_STD_JITTER_MS_WARN) {
                Log.w(mTag, "CDD warning: std timestamp jitter " + stdJitterMs
                        + " > " + TEST_STD_JITTER_MS_WARN);
            }
            assertTrue(mTag + " expect stdJitterMs " + stdJitterMs +
                            " < " + TEST_STD_JITTER_MS_ALLOWED,
                    stdJitterMs < TEST_STD_JITTER_MS_ALLOWED);

            Log.d(mTag, "startupTimeMs(" + startupTimeMs
                    + ") meanJitterMs(" + mMeanJitterMs
                    + ") maxAbsJitterMs(" + mMaxAbsJitterMs
                    + ") stdJitterMs(" + stdJitterMs
                    + ")");

            // Log results if logName is provided
            if (logName != null) {
                DeviceReportLog log = new DeviceReportLog(REPORT_LOG_NAME, logName);
                // ReportLog needs at least one Value and Summary.
                log.addValue("startup_time_ms", startupTimeMs,
                        ResultType.LOWER_BETTER, ResultUnit.MS);
                log.addValue("maximum_abs_jitter_ms", mMaxAbsJitterMs,
                        ResultType.LOWER_BETTER, ResultUnit.MS);
                log.addValue("mean_jitter_ms", mMeanJitterMs,
                        ResultType.LOWER_BETTER, ResultUnit.MS);
                log.setSummary("std_jitter_ms", stdJitterMs,
                        ResultType.LOWER_BETTER, ResultUnit.MS);
                log.submit(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation());
            }
        }

        private static Context getContext() {
            return androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                   .getTargetContext();
        }

        private static boolean isWatch() {
            return getContext().getPackageManager().hasSystemFeature(PackageManager.FEATURE_WATCH);
        }

        private static boolean isXr() {
            return FeatureUtil.isXrHeadset();
        }
    }

    /* AudioRecordAudit extends AudioRecord to allow concurrent playback
     * of read content to an AudioTrack.  This is for testing only.
     * For general applications, it is NOT recommended to extend AudioRecord.
     * This affects AudioRecord timing.
     */
    public static class AudioRecordAudit extends AudioRecord {
        public AudioRecordAudit(int audioSource, int sampleRate, int channelMask,
                int format, int bufferSize, boolean isChannelIndex) {
            this(audioSource, sampleRate, channelMask, format, bufferSize, isChannelIndex,
                    AudioManager.STREAM_MUSIC, 500 /*delayMs*/);
        }

        public AudioRecordAudit(int audioSource, int sampleRate, int channelMask,
                int format, int bufferSize,
                boolean isChannelIndex, int auditStreamType, int delayMs) {
            // without channel index masks, one could call:
            // super(audioSource, sampleRate, channelMask, format, bufferSize);
            super(new AudioAttributes.Builder()
                            .setInternalCapturePreset(audioSource)
                            .build(),
                    (isChannelIndex
                            ? new AudioFormat.Builder().setChannelIndexMask(channelMask)
                                    : new AudioFormat.Builder().setChannelMask(channelMask))
                            .setEncoding(format)
                            .setSampleRate(sampleRate)
                            .build(),
                    bufferSize,
                    AudioManager.AUDIO_SESSION_ID_GENERATE);

            if (delayMs >= 0) { // create an AudioTrack
                final int channelOutMask = isChannelIndex ? channelMask :
                    outChannelMaskFromInChannelMask(channelMask);
                final int bufferOutFrames = sampleRate * delayMs / 1000;
                final int bufferOutSamples = bufferOutFrames
                        * AudioFormat.channelCountFromOutChannelMask(channelOutMask);
                final int bufferOutSize = bufferOutSamples
                        * AudioFormat.getBytesPerSample(format);

                // Caution: delayMs too large results in buffer sizes that cannot be created.
                mTrack = new AudioTrack.Builder()
                                .setAudioAttributes(new AudioAttributes.Builder()
                                        .setLegacyStreamType(auditStreamType)
                                        .build())
                                .setAudioFormat((isChannelIndex ?
                                  new AudioFormat.Builder().setChannelIndexMask(channelOutMask) :
                                  new AudioFormat.Builder().setChannelMask(channelOutMask))
                                        .setEncoding(format)
                                        .setSampleRate(sampleRate)
                                        .build())
                                .setBufferSizeInBytes(bufferOutSize)
                                .build();
                assertEquals(AudioTrack.STATE_INITIALIZED, mTrack.getState());
                mTrackPosition = 0;
                mFinishAtMs = 0;
            }
        }

        @Override
        public int read(byte[] audioData, int offsetInBytes, int sizeInBytes) {
            // for byte array access we verify format is 8 bit PCM (typical use)
            assertEquals(TAG + ": format mismatch",
                    AudioFormat.ENCODING_PCM_8BIT, getAudioFormat());
            int samples = super.read(audioData, offsetInBytes, sizeInBytes);
            if (mTrack != null) {
                final int result = mTrack.write(audioData, offsetInBytes, samples,
                        AudioTrack.WRITE_NON_BLOCKING);
                mTrackPosition += result / mTrack.getChannelCount();
            }
            return samples;
        }

        @Override
        public int read(byte[] audioData, int offsetInBytes, int sizeInBytes, int readMode) {
            // for byte array access we verify format is 8 bit PCM (typical use)
            assertEquals(TAG + ": format mismatch",
                    AudioFormat.ENCODING_PCM_8BIT, getAudioFormat());
            int samples = super.read(audioData, offsetInBytes, sizeInBytes, readMode);
            if (mTrack != null) {
                final int result = mTrack.write(audioData, offsetInBytes, samples,
                        AudioTrack.WRITE_NON_BLOCKING);
                mTrackPosition += result / mTrack.getChannelCount();
            }
            return samples;
        }

        @Override
        public int read(short[] audioData, int offsetInShorts, int sizeInShorts) {
            // for short array access we verify format is 16 bit PCM (typical use)
            assertEquals(TAG + ": format mismatch",
                    AudioFormat.ENCODING_PCM_16BIT, getAudioFormat());
            int samples = super.read(audioData, offsetInShorts, sizeInShorts);
            if (mTrack != null) {
                final int result = mTrack.write(audioData, offsetInShorts, samples,
                        AudioTrack.WRITE_NON_BLOCKING);
                mTrackPosition += result / mTrack.getChannelCount();
            }
            return samples;
        }

        @Override
        public int read(short[] audioData, int offsetInShorts, int sizeInShorts, int readMode) {
            // for short array access we verify format is 16 bit PCM (typical use)
            assertEquals(TAG + ": format mismatch",
                    AudioFormat.ENCODING_PCM_16BIT, getAudioFormat());
            int samples = super.read(audioData, offsetInShorts, sizeInShorts, readMode);
            if (mTrack != null) {
                final int result = mTrack.write(audioData, offsetInShorts, samples,
                        AudioTrack.WRITE_NON_BLOCKING);
                mTrackPosition += result / mTrack.getChannelCount();
            }
            return samples;
        }

        @Override
        public int read(float[] audioData, int offsetInFloats, int sizeInFloats, int readMode) {
            // for float array access we verify format is float PCM (typical use)
            assertEquals(TAG + ": format mismatch",
                    AudioFormat.ENCODING_PCM_FLOAT, getAudioFormat());
            int samples = super.read(audioData, offsetInFloats, sizeInFloats, readMode);
            if (mTrack != null) {
                final int result = mTrack.write(audioData, offsetInFloats, samples,
                        AudioTrack.WRITE_NON_BLOCKING);
                mTrackPosition += result / mTrack.getChannelCount();
            }
            return samples;
        }

        @Override
        public int read(ByteBuffer audioBuffer, int sizeInBytes) {
            int bytes = super.read(audioBuffer, sizeInBytes);
            if (mTrack != null) {
                // read does not affect position and limit of the audioBuffer.
                // we make a duplicate to change that for writing to the output AudioTrack
                // which does check position and limit.
                ByteBuffer copy = audioBuffer.duplicate();
                copy.position(0).limit(bytes);  // read places data at the start of the buffer.
                final int result =  mTrack.write(copy, bytes, AudioTrack.WRITE_NON_BLOCKING);
                mTrackPosition += result / (mTrack.getChannelCount()
                        * AudioFormat.getBytesPerSample(mTrack.getAudioFormat()));
            }
            return bytes;
        }

        @Override
        public int read(ByteBuffer audioBuffer, int sizeInBytes, int readMode) {
            int bytes = super.read(audioBuffer, sizeInBytes, readMode);
            if (mTrack != null) {
                // read does not affect position and limit of the audioBuffer.
                // we make a duplicate to change that for writing to the output AudioTrack
                // which does check position and limit.
                ByteBuffer copy = audioBuffer.duplicate();
                copy.position(0).limit(bytes);  // read places data at the start of the buffer.
                final int result = mTrack.write(copy, bytes, AudioTrack.WRITE_NON_BLOCKING);
                mTrackPosition += result / (mTrack.getChannelCount()
                        * AudioFormat.getBytesPerSample(mTrack.getAudioFormat()));
            }
            return bytes;
        }

        @Override
        public void startRecording() {
            super.startRecording();
            if (mTrack != null) {
                mTrack.play();
            }
        }

        @Override
        public void stop() {
            super.stop();
            if (mTrack != null) {
                if (mTrackPosition > 0) { // stop may be called multiple times.
                    final int remainingFrames = mTrackPosition - mTrack.getPlaybackHeadPosition();
                    mFinishAtMs = System.currentTimeMillis()
                            + remainingFrames * 1000 / mTrack.getSampleRate();
                    mTrackPosition = 0;
                }
                mTrack.stop(); // allows remaining data to play out
            }
        }

        @Override
        public void release() {
            super.release();
            if (mTrack != null) {
                final long remainingMs = mFinishAtMs - System.currentTimeMillis();
                if (remainingMs > 0) {
                    try {
                        Thread.sleep(remainingMs);
                    } catch (InterruptedException e) {
                        ;
                    }
                }
                mTrack.release();
                mTrack = null;
            }
        }

        public AudioTrack mTrack;
        private final static String TAG = "AudioRecordAudit";
        private int mTrackPosition;
        private long mFinishAtMs;
    }

    /**
     * Holds information about an Ambisonics-capable output device, including its supported
     * ACN channel masks, sample encoding, and sample rate.
     */
    public static class AmbisonicsDeviceInfo {
        public final AudioDeviceInfo device;
        public final int[] acnMasks;
        public final int encoding;
        public final int sampleRate;

        public AmbisonicsDeviceInfo(
                AudioDeviceInfo device, int[] acnMasks, int encoding, int sampleRate) {
            this.device = device;
            this.acnMasks = acnMasks;
            this.encoding = encoding;
            this.sampleRate = sampleRate;
        }
    }

    /**
     * Searches for an audio output device supporting Ambisonics channel masks.
     *
     * @param context the application or test context used to query {@link AudioManager}.
     * @return an {@link AmbisonicsDeviceInfo} containing the first Ambisonics-capable output device
     *     and its supported parameters, or {@code null} if no such device is found.
     */
    public static AmbisonicsDeviceInfo findAmbisonicsOutputDevice(Context context) {
        AudioManager audioManager = context.getSystemService(AudioManager.class);
        AudioDeviceInfo[] devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
        for (AudioDeviceInfo device : devices) {
            int[] acnMasks = device.getChannelAcnMasks();
            if (acnMasks.length > 0) {
                int targetFormat = AudioFormat.ENCODING_PCM_16BIT;
                int targetRate = 48000;
                int[] encodings = device.getEncodings();
                for (int encoding : encodings) {
                    if (encoding == AudioFormat.ENCODING_PCM_16BIT
                            || encoding == AudioFormat.ENCODING_PCM_FLOAT
                            || encoding == AudioFormat.ENCODING_PCM_8BIT) {
                        targetFormat = encoding;
                        break;
                    } else if (AudioFormat.isEncodingLinearPcm(encoding)) {
                        targetFormat = encoding;
                    }
                }
                int[] rates = device.getSampleRates();
                if (rates.length > 0) {
                    targetRate = rates[0];
                }
                return new AmbisonicsDeviceInfo(device, acnMasks, targetFormat, targetRate);
            }
        }
        return null;
    }

    /**
     * Waits for a value from {@code valueProducer} to reach {@code expectedValue} within
     * {@code tolerance}.
     *
     * <p>Polls every max(50ms, timeout / 10) for the valueProducer() to return the value,
     * logging the current status, and will do so until timeout * 2.
     * If it reaches the expectedValue within timeout, the test passes and logs the time and value.
     * If it reaches it within timeout * 2, the test fails with the abort message of failure based
     * on time, with the value, target, tolerance, and time when the tolerance was reached.
     * Otherwise it fails, and the last value, target, tolerance, and time is placed in the abort message.
     *
     * @param tag Logging tag to use.
     * @param testName Optional test name prefix for log/failure messages.
     * @param valueProducer Supplier producing the current value.
     * @param expectedValue Expected target value.
     * @param tolerance Allowed tolerance around expectedValue.
     * @param timeoutMs Timeout in milliseconds.
     */
    public static <T extends Number> void waitForValue(
            @Nullable String tag,
            @Nullable String testName,
            @NonNull Supplier<T> valueProducer,
            @NonNull T expectedValue,
            @NonNull T tolerance,
            long timeoutMs) {
        Objects.requireNonNull(valueProducer, "valueProducer must not be null");
        Objects.requireNonNull(expectedValue, "expectedValue must not be null");
        Objects.requireNonNull(tolerance, "tolerance must not be null");

        final String logTag = (tag != null && !tag.isEmpty()) ? tag : TAG;
        final String prefix = (testName != null && !testName.isEmpty()) ? testName + ": " : "";
        final long pollIntervalMs = Math.max(50L, timeoutMs / 10L);
        final long maxTimeoutMs = timeoutMs * 2;
        final long startTimeMs = SystemClock.elapsedRealtime();
        final double expectedDouble = expectedValue.doubleValue();
        final double toleranceDouble = tolerance.doubleValue();
        T lastValue = null;

        while (true) {
            lastValue = valueProducer.get();
            final long elapsedMs = SystemClock.elapsedRealtime() - startTimeMs;

            final double currentDouble =
                    (lastValue != null) ? lastValue.doubleValue() : Double.NaN;
            final boolean reached = Math.abs(currentDouble - expectedDouble) <= toleranceDouble;

            Log.d(logTag, prefix + "waitForValue polling: current value = " + lastValue
                    + ", target = " + expectedValue
                    + ", tolerance = " + tolerance
                    + ", elapsed = " + elapsedMs + " ms"
                    + ", timeout = " + timeoutMs + " ms");

            if (reached) {
                if (elapsedMs <= timeoutMs) {
                    Log.d(logTag, prefix + "waitForValue passed in " + elapsedMs
                            + " ms with value " + lastValue + " (target: " + expectedValue
                            + ", tolerance: " + tolerance + ")");
                    return;
                } else {
                    fail(prefix + "Timing failure: value " + lastValue
                            + " reached target " + expectedValue
                            + " (tolerance: " + tolerance
                            + ") at time " + elapsedMs + " ms"
                            + ", exceeding timeout " + timeoutMs + " ms");
                }
            }

            if (elapsedMs >= maxTimeoutMs) {
                fail(prefix + "Timeout failure: failed to reach target " + expectedValue
                        + " (tolerance: " + tolerance
                        + ") within " + maxTimeoutMs + " ms"
                        + " (timeout: " + timeoutMs + " ms"
                        + ", last value: " + lastValue
                        + ", elapsed time: " + elapsedMs + " ms)");
            }

            final long sleepMs = Math.min(pollIntervalMs, maxTimeoutMs - elapsedMs);
            if (sleepMs > 0) {
                SystemClock.sleep(sleepMs);
            }
        }
    }
}
