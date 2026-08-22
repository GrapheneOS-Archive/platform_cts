/*
 **
 ** Copyright 2018, The Android Open Source Project
 **
 ** Licensed under the Apache License, Version 2.0 (the "License");
 ** you may not use this file except in compliance with the License.
 ** You may obtain a copy of the License at
 **
 **     http://www.apache.org/licenses/LICENSE-2.0
 **
 ** Unless required by applicable law or agreed to in writing, software
 ** distributed under the License is distributed on an "AS IS" BASIS,
 ** WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 ** See the License for the specific language governing permissions and
 ** limitations under the License.
 */

package android.media.audio.cts;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.hamcrest.Matchers.is;
import static org.junit.Assume.assumeThat;

import android.annotation.Nullable;
import android.annotation.RawRes;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.media.audio.Flags;
import android.media.cts.AudioHelper;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.FrameworkSpecificTest;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import javax.annotation.concurrent.GuardedBy;

@FrameworkSpecificTest
@RunWith(AndroidJUnit4.class)
public class AudioTrackOffloadTest {
    private static final String TAG = "AudioTrackOffloadTest";


    private static final int BUFFER_SIZE_SEC = 3;
    private static final long DATA_REQUEST_TIMEOUT_MS = 6 * 1000; // 6s
    private static final long PRESENTATION_END_TIMEOUT_MS = 8 * 1000; // 8s
    /** Minimum duration of a gap in gapless playback that can be mesured. */
    private static final int PRESENTATION_END_PRECISION_MS = 1000; // 1s
    private static final int AUDIOTRACK_DEFAULT_SAMPLE_RATE = 44100;
    private static final int AUDIOTRACK_DEFAULT_CHANNEL_MASK = AudioFormat.CHANNEL_OUT_STEREO;
    private static final int MAX_CONTINUOUS_ZERO_BYTES_WRITTEN = 5;
    private static final int TIME_WAIT_FOR_AVAILABILITY_MS = 100;

    private static final AudioAttributes DEFAULT_ATTR = new AudioAttributes.Builder().build();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule public EffectBeforeAfterRule mBeforeAfterRule = new EffectBeforeAfterRule();

    // flag to indicate if AAC related tests need to be run or not.
    private boolean mTestAacSupport = false;

    @Before
    public void setUp() throws Exception {
        boolean isWatch = getContext().getPackageManager()
                            .hasSystemFeature(PackageManager.FEATURE_WATCH);
        if (isWatch) {
            mTestAacSupport = true;
        }
    }

    @Test
    public void testIsOffloadSupportedNullFormat() throws Exception {
        try {
            final boolean offloadableFormat = AudioManager.isOffloadedPlaybackSupported(null,
                    DEFAULT_ATTR);
            fail("Shouldn't be able to use null AudioFormat in isOffloadedPlaybackSupported()");
        } catch (NullPointerException e) {
            // ok, NPE is expected here
        }
    }

    @Test
    public void testIsOffloadSupportedNullAttributes() throws Exception {
        try {
            final boolean offloadableFormat = AudioManager.isOffloadedPlaybackSupported(
                    getAudioFormatWithEncoding(AudioFormat.ENCODING_MP3), null);
            fail("Shouldn't be able to use null AudioAttributes in isOffloadedPlaybackSupported()");
        } catch (NullPointerException e) {
            // ok, NPE is expected here
        }
    }

    @Test
    public void testExerciseIsOffloadSupported() throws Exception {
        final boolean offloadableFormat = AudioManager.isOffloadedPlaybackSupported(
                getAudioFormatWithEncoding(AudioFormat.ENCODING_MP3), DEFAULT_ATTR);
    }

    @Test
    public void testGetPlaybackOffloadSupportNullFormat() throws Exception {
        try {
            final int offloadMode = AudioManager.getPlaybackOffloadSupport(null,
                    DEFAULT_ATTR);
            fail("Shouldn't be able to use null AudioFormat in getPlaybackOffloadSupport()");
        } catch (NullPointerException e) {
            // ok, NPE is expected here
        }
    }

    @Test
    public void testGetPlaybackOffloadSupportNullAttributes() throws Exception {
        try {
            final int offloadMode = AudioManager.getPlaybackOffloadSupport(
                    getAudioFormatWithEncoding(AudioFormat.ENCODING_MP3), null);
            fail("Shouldn't be able to use null AudioAttributes in getPlaybackOffloadSupport()");
        } catch (NullPointerException e) {
            // ok, NPE is expected here
        }
    }

    @Test
    public void testExerciseGetPlaybackOffloadSupport() throws Exception {
        final int offloadMode = AudioManager.getPlaybackOffloadSupport(
                getAudioFormatWithEncoding(AudioFormat.ENCODING_MP3), DEFAULT_ATTR);
        assertWithMessage("getPlaybackOffloadSupport returned invalid mode: " + offloadMode)
            .that(offloadMode == AudioManager.PLAYBACK_OFFLOAD_NOT_SUPPORTED
                || offloadMode == AudioManager.PLAYBACK_OFFLOAD_SUPPORTED
                || offloadMode == AudioManager.PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED)
            .isTrue();
    }

    @CddTest(requirements = {"5.5.4/C-SR-2"})
    @Test
    public void testMP3AudioTrackOffload() throws Exception {
        testAudioTrackOffload(R.raw.sine1khzs40dblong,
                /* bitRateInkbps= */ 192,
                getAudioFormatWithEncoding(AudioFormat.ENCODING_MP3));
    }

    @Test
    public void testMultipleAudioTrackOffloadPreemption() throws Exception {
        final int bitRateInkbps = 192;
        final var audioFormat = getAudioFormatWithEncoding(AudioFormat.ENCODING_MP3);

        final AudioTrack trackOne = getOffloadAudioTrack(bitRateInkbps,
                    audioFormat, /* testName= */"testMultipleAudioTrackOffloadPreemption");

        if (trackOne == null) {
            // Offload not supported on this device, nothing to do.
            return;
        }

        AudioTrack trackTwo = null;
        final AtomicBoolean keepWriting = new AtomicBoolean(true);
        Thread writerThread = null;

        try (AssetFileDescriptor audioToOffload = getContext().getResources()
                .openRawResourceFd(R.raw.sine1khzs40dblong);
             InputStream audioInputStream = audioToOffload.createInputStream()) {

            int bufferSizeInBytes3sec = bitRateInkbps * 1000 * BUFFER_SIZE_SEC / 8;
            final byte[] data = new byte[bufferSizeInBytes3sec];
            final int read = audioInputStream.read(data);
            assertWithMessage("Could not read enough audio from the resource file")
                    .that(read)
                    .isEqualTo(bufferSizeInBytes3sec);

            trackOne.play();
            writerThread = new Thread(() -> {
                try {
                    int written = 0;
                    int continuousZeroByteWritten = 0;
                    while (keepWriting.get() && written < data.length) {
                        int wrote = trackOne.write(data, written, data.length - written,
                                AudioTrack.WRITE_BLOCKING);
                        if (wrote < 0) {
                            Log.w(TAG, "First audiotrack write ended by: " + wrote);
                            break;
                        } else if (wrote == 0) {
                            if (++continuousZeroByteWritten > MAX_CONTINUOUS_ZERO_BYTES_WRITTEN) {
                                Log.e(TAG, "First audiotrack tried " + continuousZeroByteWritten
                                        + " times, wrote 0 bytes, total: " + written);
                                break;
                            }
                            SystemClock.sleep(TIME_WAIT_FOR_AVAILABILITY_MS);
                        } else {
                            continuousZeroByteWritten = 0;
                        }
                        written += wrote;
                        Log.i(TAG, String.format("wrote %d bytes (%d out of %d)",
                                wrote, written, data.length));
                    }
                } catch (IllegalStateException e) {
                    Log.i(TAG, "First audiotrack write aborted: track released", e);
                }
            }, "AudioTrackOffloadTest-writer");
            writerThread.start();

            // 0.3s, ensure trackOne starts first
            SystemClock.sleep(300);

            trackTwo = getOffloadAudioTrack(
                    bitRateInkbps, audioFormat, "testMultipleAudioTrackOffloadPreemption");

            trackTwo.registerStreamEventCallback(mExec, mCallback);

            trackTwo.play();
            writeAllBlocking(trackTwo, data, "testMultipleAudioTrackOffloadPreemption");

            // Verify that trackTwo started and completed (preempting trackOne)
            final long elapsed = checkDataRequest(DATA_REQUEST_TIMEOUT_MS);
            synchronized (mPresEndLock) {
                trackTwo.setOffloadEndOfStream();
                trackTwo.stop();
                mPresEndLock.waitFor(PRESENTATION_END_TIMEOUT_MS - elapsed,
                        () -> !mCallback.mPresentationEndedTimes.isEmpty());
            }

            synchronized (mPresEndLock) {
                // We are at most PRESENTATION_END_TIMEOUT_MS + 1s after about 3s of data was
                // supplied, presentation should have ended
                assertWithMessage("onPresentationEnded not called one time")
                    .that(mCallback.mPresentationEndedTimes.size())
                    .isEqualTo(1);
            }
        } finally {
            keepWriting.set(false);
            if (writerThread != null) {
                writerThread.interrupt();
            }
            trackOne.pause();
            trackOne.release();
            if (writerThread != null) {
                try {
                    writerThread.join(1000);
                } catch (InterruptedException ignored) {
                }
            }
            if (trackTwo != null) {
                trackTwo.pause();
                trackTwo.unregisterStreamEventCallback(mCallback);
                trackTwo.release();
            }
        }
    }

    @CddTest(requirements = {"5.5.4/C-SR-2"})
    @Test
    public void testPcmAudioTrackOffload() throws Exception {
        final int sampleRate = 44100;
        final AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build();
        // Average kbps for 44.1kHz 16b stereo = 1378 kbps
        final int bitRateInKbps = sampleRate * format.getFrameSizeInBytes() * 8 / 1024;
        testAudioTrackOffload(R.raw.sinesweepraw,  // 6 seconds stereo
                bitRateInKbps, format);
    }

    @RequiresFlagsEnabled(Flags.FLAG_PARTIAL_FLUSH_FOR_PCM_OFFLOAD)
    @Test
    public void testFlushWrittenFramesFromPosition() throws Exception {
        final int sampleRate = 44100;
        final AudioFormat format =
                new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build();
        assumeThat(
                "Skipping testFlushWrittenFramesFromPosition as it is not supported",
                AudioTrack.getFlushWrittenFramesFromPositionSupport(format, DEFAULT_ATTR)
                        & AudioTrack.FLUSH_WRITTEN_FRAMES_SUPPORTED,
                is(AudioTrack.FLUSH_WRITTEN_FRAMES_SUPPORTED));
        // Average kbps for 44.1kHz 16b stereo = 1378 kbps
        final int bitRateInKbps = sampleRate * format.getFrameSizeInBytes() * 8 / 1024;
        AudioTrack track = getOffloadAudioTrack(
                bitRateInKbps, format, /* testName= */ "testFlushWrittenFramesFromPosition");
        if (track == null) {
            Log.i(TAG, "testFlushWrittenFramesFromPosition skipped due to "
                    + "PCM offload not supported");
            return;
        }

        // Set up callback detection.
        // We use a local callback instead of mCallback as we manually feed data.
        final AtomicBoolean eos = new AtomicBoolean(false); // currently not read.
        AudioTrack.StreamEventCallback localCallback =
                new AudioTrack.StreamEventCallback() {
                    @Override
                    public void onPresentationEnded(AudioTrack track) {
                        eos.set(true);
                    }
                };
        track.registerStreamEventCallback(mExec, localCallback);

        try {
            // Initialize a block of sine data.
            // We use a sample rate an exact multiple of kBlockFrames
            // so that repeating this audioBlock is seamless.  When used,
            // this block is (~ trackSampleRate / 64) - will be doubled if stereo.
            final int channelCount = format.getChannelCount();
            final int kBlockFrames = 1024;
            final short[] audioBlock =
                    AudioHelper.createSoundDataInShortArray(
                            kBlockFrames * channelCount,
                            kBlockFrames * 64 /* sampleRate */,
                            kBlockFrames /* frequency */,
                            0 /* sweep */);

            // Write small number of frames of audio data before playing
            final int kSmallFrameWriteCount = 3;
            int wrote =
                    track.write(
                            audioBlock,
                            0,
                            kSmallFrameWriteCount * channelCount,
                            AudioTrack.WRITE_BLOCKING);
            assertWithMessage("Could not write " + kSmallFrameWriteCount + " frames of audio data")
                    .that(wrote)
                    .isEqualTo(kSmallFrameWriteCount * channelCount);

            // Flush kSmallFrameWriteCount - 1 frames of audio data before playing
            // We want to keep 1 frame, so we flush from position 1.
            final long positionInFrames = 1;
            long totalFramesWritten =
                    track.flushWrittenFramesFromPosition(
                            positionInFrames, AudioTrack.FLUSH_FROM_ACCURACY_EXACT);
            assertWithMessage("Flushed position should be " + positionInFrames)
                    .that(totalFramesWritten)
                    .isEqualTo(positionInFrames);
            assertWithMessage("getWrittenFramesCount() should be " + positionInFrames)
                    .that(track.getWrittenFramesCount())
                    .isEqualTo(totalFramesWritten);

            track.play();

            final int maxRetry = 3;
            int zeroWritten = 0;
            // Write audio until the buffer is filled.
            while (true) {
                final int offsetInFrames = (int) (totalFramesWritten % kBlockFrames);
                final int framesToWrite = kBlockFrames - offsetInFrames;
                final int wroteAudio =
                        track.write(
                                audioBlock,
                                offsetInFrames * channelCount,
                                framesToWrite * channelCount,
                                AudioTrack.WRITE_NON_BLOCKING);
                if (wroteAudio < 0) {
                    fail("testFlushWrittenFramesFromPosition: unable to write audio data, error="
                            + wroteAudio);
                } else if (wroteAudio == 0 && zeroWritten < maxRetry) {
                    // At the beginning of the playback, it may not be able to write any data
                    // if it is using mmap pcm offload as backend. The reason is that mmap pcm
                    // offload will require a valid timestamp from the HAL to allow writing. This
                    // is typically completed within a couple milliseconds.
                    zeroWritten++;
                    SystemClock.sleep(50);
                    continue;
                }
                final int framesWritten = wroteAudio / channelCount;
                totalFramesWritten += framesWritten;
                if (framesWritten < framesToWrite) {
                    break;
                }
            }
            assertWithMessage(
                            "getWrittenFramesCount() should match "
                                    + "totalFramesWritten after write")
                    .that(track.getWrittenFramesCount())
                    .isEqualTo(totalFramesWritten);
            Log.d(
                    TAG,
                    "testFlushWrittenFramesFromPosition filled with "
                            + totalFramesWritten
                            + " frames at start");

            // Playback should start after buffer is filled.

            // Using negative requested position triggers IllegalArgumentException.
            try {
                track.flushWrittenFramesFromPosition(
                        -1 /*positionInFrames*/, AudioTrack.FLUSH_FROM_ACCURACY_EXACT);
                fail("Must not be able to flush from -1");
            } catch (IllegalArgumentException e) {
                // expected, cannot flush from -1 as it is an invalid request.
            }
            try {
                track.flushWrittenFramesFromPosition(
                        -1 /*positionInFrames*/, AudioTrack.FLUSH_FROM_ACCURACY_BEST_EFFORT);
                fail("Must not be able to flush from -1");
            } catch (IllegalArgumentException e) {
                // expected, cannot flush from -1 as it is an invalid request.
            }

            // See if we can flush the last 4 frames from the end of the written count.
            long targetPosition = totalFramesWritten - 4;
            totalFramesWritten =
                    track.flushWrittenFramesFromPosition(
                            targetPosition, AudioTrack.FLUSH_FROM_ACCURACY_EXACT);
            assertWithMessage("Flushed position should be " + targetPosition)
                    .that(totalFramesWritten)
                    .isEqualTo(targetPosition);
            assertWithMessage("getWrittenFramesCount() should match totalFramesWritten " +
                    "after flush")
                    .that(track.getWrittenFramesCount())
                    .isEqualTo(totalFramesWritten);

            // Ensure we drain everything out.
            track.setOffloadEndOfStream();

            // Wait until the timestamp has a non-zero frame count.
            AudioTimestamp timestamp = new AudioTimestamp();
            boolean success = false;
            for (int i = 0; i < 50; i++) {
                if (track.getTimestamp(timestamp) && timestamp.framePosition > 0) {
                    success = true;
                    break;
                }
                SystemClock.sleep(100);
            }
            assertWithMessage("Timestamp should have non-zero frame count after play")
                    .that(success)
                    .isTrue();

            // We can't flush data that has already been played, so a target position
            // from 0 up to the last timestamp frame position cannot be flushed.

            // case 1:
            targetPosition = 0;
            try {
                track.flushWrittenFramesFromPosition(
                        targetPosition, AudioTrack.FLUSH_FROM_ACCURACY_EXACT);
                fail("Must not be able to flush from 0 exactly after playing");
            } catch (IllegalStateException e) {
                // expected, cannot flush from 0 exactly as it is already played.
            }
            totalFramesWritten =
                    track.flushWrittenFramesFromPosition(
                            targetPosition, AudioTrack.FLUSH_FROM_ACCURACY_BEST_EFFORT);
            assertThat(totalFramesWritten).isGreaterThan(0);

            assertWithMessage(
                            "getWrittenFramesCount() equals "
                                    + "successful return from flushWrittenFramesFromPosition()")
                    .that(track.getWrittenFramesCount())
                    .isEqualTo(totalFramesWritten);

            // case 2:
            targetPosition = timestamp.framePosition - 1;
            try {
                track.flushWrittenFramesFromPosition(
                        targetPosition, AudioTrack.FLUSH_FROM_ACCURACY_EXACT);
                fail(
                        "Must not be able to flush from "
                                + targetPosition
                                + " exactly after playing to "
                                + timestamp.framePosition);
            } catch (IllegalStateException e) {
                // expected, cannot flush exactly from a position that is already played.
            }
            totalFramesWritten =
                    track.flushWrittenFramesFromPosition(
                            targetPosition, AudioTrack.FLUSH_FROM_ACCURACY_BEST_EFFORT);
            assertThat(totalFramesWritten).isAtLeast(timestamp.framePosition);

            assertWithMessage(
                            "getWrittenFramesCount() equals "
                                    + "successful return from flushWrittenFramesFromPosition()")
                    .that(track.getWrittenFramesCount())
                    .isEqualTo(totalFramesWritten);

            // case 3: (position greater than total frames written).
            targetPosition = totalFramesWritten + 1;
            try {
                track.flushWrittenFramesFromPosition(
                        targetPosition, AudioTrack.FLUSH_FROM_ACCURACY_EXACT);
                fail(
                        "Must not be able to flush from "
                                + targetPosition
                                + " exactly after playing only "
                                + totalFramesWritten);
            } catch (IllegalStateException e) {
                // expected, cannot flush exactly from a position that is never sent.
            }
            assertThat(
                            track.flushWrittenFramesFromPosition(
                                    targetPosition, AudioTrack.FLUSH_FROM_ACCURACY_BEST_EFFORT))
                    .isEqualTo(totalFramesWritten);

            assertWithMessage(
                            "getWrittenFramesCount() equals "
                                    + "successful return from flushWrittenFramesFromPosition()")
                    .that(track.getWrittenFramesCount())
                    .isEqualTo(totalFramesWritten);
        } finally {
            track.pause();
            track.unregisterStreamEventCallback(localCallback);
            track.release();
        }
    }

    @CddTest(requirements = {"5.5.4/C-SR-2"})
    @Test
    public void testOpusAudioTrackOffload() throws Exception {
        testAudioTrackOffload(R.raw.testopus,
                /* bitRateInkbps= */ 118, // Average
                getAudioFormatWithEncoding(AudioFormat.ENCODING_OPUS));
    }

    @CddTest(requirements = {"5.5.4/C-SR-2"})
    @Test
    public void testAacLCAudioTrackOffload() throws Exception {
        if (!mTestAacSupport) {
            return;
        }
        testAudioTrackOffload(R.raw.sine40dblong_44k_128kbps_LC,
                /* bitRateInkbps= */ 128,
                getAudioFormatWithEncoding(AudioFormat.ENCODING_AAC_LC));
    }

    @CddTest(requirements = {"5.5.4/C-SR-1"})
    @Test
    public void testGaplessMP3AudioTrackOffload() throws Exception {
        // sine882hz3s has a gapless delay of 576 and padding of 756.
        // To speed up the test, trim additionally 1000 samples each (20 periods at 882hz, 22ms).
        testGaplessAudioTrackOffload(R.raw.sine882hz3s,
                /* bitRateInkbps= */ 192,
                getAudioFormatWithEncoding(AudioFormat.ENCODING_MP3),
                /* delay= */ 576 + 1000,
                /* padding= */ 756 + 1000,
                /* durationUs= */ 3000 - 44);
    }

    private @Nullable AudioTrack getOffloadAudioTrack(int bitRateInkbps, AudioFormat audioFormat,
            String testName) {
        if (!AudioManager.isOffloadedPlaybackSupported(audioFormat, DEFAULT_ATTR)) {
            Log.i(TAG, "skipping " + testName + " as offload encoding "
                    + audioFormat.getEncoding() + " is not currently possible");
            // cannot test if offloading is not supported
            return null;
        }

        int bufferSizeInBytes = bitRateInkbps * 1000 * BUFFER_SIZE_SEC / 8;

        // ensure always a multiple of the framesize for linear PCM
        bufferSizeInBytes -= bufferSizeInBytes % audioFormat.getFrameSizeInBytes();

        // format is offloadable, test playback head is progressing
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(DEFAULT_ATTR)
                .setAudioFormat(audioFormat)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(bufferSizeInBytes)
                .setOffloadedPlayback(true)
                .build();

        assertThat(track)
                .isNotNull();

        assertWithMessage("Unexpected track sample rate")
            .that(track.getSampleRate())
            .isEqualTo(AUDIOTRACK_DEFAULT_SAMPLE_RATE);

        assertWithMessage("Unexpected track channel mask")
            .that(track.getChannelConfiguration())
            .isEqualTo(AUDIOTRACK_DEFAULT_CHANNEL_MASK);

        return track;
    }

    /**
     * Test offload of an audio resource that MUST be at least 3sec long.
     */
    private void testAudioTrackOffload(@RawRes int audioRes, int bitRateInkbps,
                                       AudioFormat audioFormat) throws Exception {
        AudioTrack track = null;
        try (AssetFileDescriptor audioToOffload = getContext().getResources()
                .openRawResourceFd(audioRes);
             InputStream audioInputStream = audioToOffload.createInputStream()) {

            track = getOffloadAudioTrack(
                    bitRateInkbps, audioFormat, /* testName= */"testAudioTrackOffload");
            if (track == null) {
                Log.d(TAG, "testAudioTrackOffload cannot create AudioTrack");
                return;
            }

            try {
                track.registerStreamEventCallback(mExec, null);
                fail("Shouldn't be able to register null StreamEventCallback");
            } catch (Exception e) {
            }
            track.registerStreamEventCallback(mExec, mCallback);

            int bufferSizeInBytes3sec = bitRateInkbps * 1000 * BUFFER_SIZE_SEC / 8;
            bufferSizeInBytes3sec -= bufferSizeInBytes3sec % audioFormat.getFrameSizeInBytes();
            final byte[] data = new byte[bufferSizeInBytes3sec];
            final int read = audioInputStream.read(data);
            assertWithMessage("Could not read enough audio from the resource file")
                .that(read)
                .isEqualTo(bufferSizeInBytes3sec);

            track.play();
            writeAllBlocking(track, data, "testAudioTrackOffload");

            try {
                final long elapsed = checkDataRequest(DATA_REQUEST_TIMEOUT_MS);
                synchronized (mPresEndLock) {
                    track.setOffloadEndOfStream();

                    track.stop();
                    mPresEndLock.waitFor(PRESENTATION_END_TIMEOUT_MS - elapsed,
                            () -> !mCallback.mPresentationEndedTimes.isEmpty());
                }
            } catch (InterruptedException e) {
                fail("Error while sleeping");
            }
            synchronized (mPresEndLock) {
                // We are at most PRESENTATION_END_TIMEOUT_MS + 1s after about 3s of data was
                // supplied, presentation should have ended
                assertWithMessage("onPresentationEnded not called one time")
                        .that(mCallback.mPresentationEndedTimes.size())
                        .isEqualTo(1);
            }
        } finally {
            if (track != null) {
                Log.i(TAG, "pause");
                track.pause();
                track.unregisterStreamEventCallback(mCallback);
                track.release();
            }
        };
    }

    private void writeAllBlocking(AudioTrack track, byte[] data, String caller) {
        int written = 0;
        int continuousZeroByteWriteAttempts = 0;
        while (written < data.length) {
            int wrote = track.write(data, written, data.length - written,
                    AudioTrack.WRITE_BLOCKING);
            if (wrote < 0) {
                fail(caller + ": unable to write all read data, wrote " + written + " bytes, "
                        + " error=" + wrote);
            } else if (wrote == 0) {
                continuousZeroByteWriteAttempts++;
                if (continuousZeroByteWriteAttempts > MAX_CONTINUOUS_ZERO_BYTES_WRITTEN) {
                    fail(caller + ": tried " + continuousZeroByteWriteAttempts +
                            " times, but still wrote 0 bytes, total written bytes=" + written);
                }
                // There may not be any availability to write, sleep a bit.
                SystemClock.sleep(TIME_WAIT_FOR_AVAILABILITY_MS);
            } else {
                continuousZeroByteWriteAttempts = 0;
            }
            written += wrote;
            Log.i(TAG, String.format("%s wrote %d bytes (%d out of %d)",
                    caller, wrote, written, data.length));
        }
    }

    private long checkDataRequest(long timeoutMs) throws Exception {
        long checkStart = SystemClock.uptimeMillis();
        synchronized (mEventCallbackLock) {
            mEventCallbackLock.waitFor(timeoutMs, () -> mCallback.mDataRequestCount > 0);
            assertWithMessage("onDataRequest not called")
                .that(mCallback.mDataRequestCount)
                .isGreaterThan(0);
        }
        return (SystemClock.uptimeMillis() - checkStart);
    }

    /**
     * Test gapless offload playback by measuring the duration of the playback.
     *
     * The audio resource is played multiple time in a loop with the beginning and end trimmed.
     * This is tested by measuring the duration of each playback as reported by
     * {@link AudioTrack.StreamEventCallback#onPresentationEnded}, the average should be within 10%
     * of the expected duration of the playback.
     *
     * @param audioRes The audio resource to play.
     * @param bitRateInkbps The average bitrate of the resource.
     * @param audioFormat The format of the resource.
     * @param delay The delay in frames to pass to {@link AudioTrack#setOffloadDelayPadding}.
     * @param padding The padding in frames to pass to {@link AudioTrack#setOffloadDelayPadding}.
     * @param durationMs The duration of the resource (excluding the delay and padding).
     */
    private void testGaplessAudioTrackOffload(@RawRes int audioRes, int bitRateInkbps,
            AudioFormat audioFormat, int delay, int padding, int durationMs) throws Exception {
        if (!isGaplessOffloadPlaybackSupported(audioFormat)) {
            Log.i(TAG, "skipping testGaplessAudioTrackOffload as gapless offload playback of "
                    + audioFormat.getEncoding() + " is not supported");
            // Skip test if gapless is not supported
            return;
        }

        AudioTrack offloadTrack =
                getOffloadAudioTrack(bitRateInkbps, audioFormat,
                                     /* testName= */"testGaplessAudioTrackOffload");
        if (offloadTrack == null) {
            // Even through gapless offload is supported by the device, it may not be available
            // at this moment. Skip the test when offload is not currently possible.
            return;
        }
        offloadTrack.registerStreamEventCallback(mExec, mCallback);

        try {
            byte[] audioInput = readResource(audioRes);
            int significantSampleNumber =
                    (PRESENTATION_END_PRECISION_MS * audioFormat.getSampleRate()) / 1000;
            // How many times to loop the track so that the sum of gapless delay and padding from
            // the first presentation end to the last is at least PRESENTATION_END_PRECISION_MS.
            final int playbackNumber =
                    (int) Math.ceil(significantSampleNumber / ((float) delay + padding)) + 1;

            offloadTrack.play();
            for (int i = 0; i <= playbackNumber; i++) {
                offloadTrack.setOffloadDelayPadding(delay, padding);
                writeAllBlocking(offloadTrack, audioInput, "testGaplessAudioTrackOffload");
                offloadTrack.setOffloadEndOfStream();
            }
            offloadTrack.stop();

            synchronized (mPresEndLock) {
                ArrayList<Long> presentationEndedTimes = mCallback.mPresentationEndedTimes;
                mPresEndLock.waitFor(PRESENTATION_END_TIMEOUT_MS,
                        () -> presentationEndedTimes.size() >= playbackNumber);

                assertWithMessage("Unexpected onPresentationEnded call number")
                        .that(presentationEndedTimes).hasSize(playbackNumber);


                long[] playbackDurationsMs = IntStream.range(0, playbackNumber - 1)
                        .mapToLong(i -> presentationEndedTimes.get(i + 1)
                                - presentationEndedTimes.get(i)).toArray();
                double averageDuration = Arrays.stream(playbackDurationsMs).average().orElse(0);
                String playbackDurationsMsString = Arrays.stream(playbackDurationsMs)
                        .mapToObj(Long::toString)
                        .collect(Collectors.joining(", "));

                if (averageDuration < durationMs - PRESENTATION_END_PRECISION_MS * 0.1
                        || averageDuration > durationMs + PRESENTATION_END_PRECISION_MS * 0.1) {
                    Log.w(TAG, "Unexpected playback durations average"
                            + ", measured playback durations (ms): ["
                            + playbackDurationsMsString + "]");
                } else {
                    Log.i(TAG, "Compliant playback durations average: " + averageDuration);
                }
            }
        } finally {
            offloadTrack.pause();
            offloadTrack.unregisterStreamEventCallback(mCallback);
            offloadTrack.release();
        }
    }

    private boolean isGaplessOffloadPlaybackSupported(AudioFormat audioFormat) {
        int directSupport = AudioManager.getDirectPlaybackSupport(audioFormat, DEFAULT_ATTR);
        return (directSupport & AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED)
                == AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED;
    }


    private byte[] readResource(@RawRes int audioRes) throws IOException {
        try (AssetFileDescriptor audioToOffload = getContext().getResources()
                .openRawResourceFd(audioRes);
            InputStream inputStream = audioToOffload.createInputStream()) {

            long resourceLength = audioToOffload.getLength();
            byte[] resourceContent = new byte[(int) resourceLength];
            int read = inputStream.read(resourceContent);
            assertThat(read).isEqualTo(resourceLength);
            return resourceContent;
        }
    }

    private AudioTrack allocNonOffloadAudioTrack() {
        // Attrributes the AudioTrack are irrelevant in this case. We just need to provide
        // an AudioTrack that IS NOT offloaded so that we can demonstrate failure.
        AudioTrack track = new AudioTrack.Builder()
                .setBufferSizeInBytes(2048/*arbitrary*/)
                .build();

        assert(track != null);
        return track;
    }

     // Arbitrary values..
    private static final int TEST_DELAY = 50;
    private static final int TEST_PADDING = 100;

    @Test
    public void testOffloadPadding() {
        AudioTrack track =
                getOffloadAudioTrack(/* bitRateInkbps= */ 192,
                                     getAudioFormatWithEncoding(AudioFormat.ENCODING_MP3),
                                     /* testName= */ "testOffloadPadding");
        if (track == null) {
            return;
        }

        try {
            assertThat(track.getOffloadPadding() >= 0).isTrue();

            track.setOffloadDelayPadding(0 /*delayInFrames*/, 0 /*paddingInFrames*/);

            int offloadDelay;
            offloadDelay = track.getOffloadDelay();
            assertThat(offloadDelay).isEqualTo(0);

            int padding = track.getOffloadPadding();
            assertThat(padding).isEqualTo(0);

            track.setOffloadDelayPadding(
                    TEST_DELAY /*delayInFrames*/,
                    TEST_PADDING /*paddingInFrames*/);
            offloadDelay = track.getOffloadDelay();
            assertThat(offloadDelay).isEqualTo(TEST_DELAY);
            padding = track.getOffloadPadding();
            assertThat(padding).isEqualTo(TEST_PADDING);
        } finally {
            track.pause();
            track.release();
        }
    }

    @Test
    public void testIsOffloadedPlayback() {
        // non-offloaded case
        AudioTrack nonOffloadTrack = allocNonOffloadAudioTrack();
        assertThat(nonOffloadTrack.isOffloadedPlayback()).isFalse();

        // offloaded case
        AudioTrack offloadTrack =
                getOffloadAudioTrack(/* bitRateInkbps= */ 192,
                                     getAudioFormatWithEncoding(AudioFormat.ENCODING_MP3),
                                     /* testName= */ "testIsOffloadedPlayback");
        if (offloadTrack == null) {
            return;
        }
        assertThat(offloadTrack.isOffloadedPlayback()).isTrue();
    }

    @Test
    public void testSetOffloadEndOfStreamWithNonOffloadedTrack() {
        // Non-offload case
        AudioTrack nonOffloadTrack = allocNonOffloadAudioTrack();
        assertThat(nonOffloadTrack.isOffloadedPlayback()).isFalse();
        org.testng.Assert.assertThrows(IllegalStateException.class,
                nonOffloadTrack::setOffloadEndOfStream);
    }

    private static AudioFormat getAudioFormatWithEncoding(int encoding) {
       return new AudioFormat.Builder()
            .setEncoding(encoding)
            .setSampleRate(AUDIOTRACK_DEFAULT_SAMPLE_RATE)
            .setChannelMask(AUDIOTRACK_DEFAULT_CHANNEL_MASK)
            .build();
    }

    private Context getContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    private void fail(String msg) {
        throw new AssertionError(msg);
    }

    private final Executor mExec = Runnable::run;

    private final SafeWaitObject mEventCallbackLock = new SafeWaitObject();
    private final SafeWaitObject mPresEndLock = new SafeWaitObject();

    private final EventCallback mCallback = new EventCallback();

    private class EventCallback extends AudioTrack.StreamEventCallback {
        @GuardedBy("mEventCallbackLock")
        int mTearDownCount;
        @GuardedBy("mPresEndLock")
        ArrayList<Long> mPresentationEndedTimes = new ArrayList<>();
        @GuardedBy("mEventCallbackLock")
        int mDataRequestCount;

        @Override
        public void onTearDown(AudioTrack track) {
            synchronized (mEventCallbackLock) {
                Log.i(TAG, "onTearDown");
                mTearDownCount++;
            }
        }

        @Override
        public void onPresentationEnded(AudioTrack track) {
            long uptimeMillis = SystemClock.uptimeMillis();
            synchronized (mPresEndLock) {
                Log.i(TAG, "onPresentationEnded");
                mPresentationEndedTimes.add(uptimeMillis);
                mPresEndLock.notify();
            }
        }

        @Override
        public void onDataRequest(AudioTrack track, int size) {
            synchronized (mEventCallbackLock) {
                Log.i(TAG, "onDataRequest size:"+size);
                mDataRequestCount++;
                mEventCallbackLock.notify();
            }
        }
    }
}
