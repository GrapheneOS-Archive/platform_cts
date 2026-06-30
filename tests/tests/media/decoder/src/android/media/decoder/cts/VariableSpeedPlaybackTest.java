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

package android.media.decoder.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.PlaybackParams;
import android.media.cts.MediaHeavyPresubmitTest;
import android.media.cts.MediaTestBase;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.platform.test.annotations.AppModeFull;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.FrameworkSpecificTest;
import com.android.compatibility.common.util.Preconditions;

import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

@MediaHeavyPresubmitTest
@AppModeFull(reason = "There should be no instant apps specific behavior related to decoders")
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@RunWith(AndroidJUnit4.class)
@ApiTest(apis = {"android.media.AudioTrack#setPlaybackParams",
            "android.media.PlaybackParams#setSpeed",
            "android.media.MediaFormat#KEY_OPERATING_RATE",
            "android.media.MediaFormat#KEY_PRIORITY"})
@FrameworkSpecificTest
public class VariableSpeedPlaybackTest extends MediaTestBase {
    public static final boolean WAS_LAUNCHED_ON_U_OR_LATER =
            SystemProperties.getInt("ro.product.first_api_level",
                                    Build.VERSION_CODES.CUR_DEVELOPMENT)
                    >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE;

    private static final String MEDIA_DIR_STRING = WorkDir.getMediaDirString();

    private static final String HEVC_VIDEO_720P_25FPS =
            "video_1280x720_mkv_h265_500kbps_25fps_aac_stereo_128kbps_44100hz.mkv";
    private static final String AVC_VIDEO_360P_25FPS =
            "video_480x360_mp4_h264_1000kbps_25fps_aac_stereo_128kbps_44100hz.mp4";
    private static final String VP9_VIDEO_360P_30FPS =
            "bbb_s1_640x360_webm_vp9_0p21_1600kbps_30fps_vorbis_stereo_128kbps_48000hz.webm";

    private static final String MIME_VIDEO_PREFIX = "video/";
    private static final String MIME_AUDIO_PREFIX = "audio/";
    private static final long EOS_TIMESTAMP_TUNNEL_MODE = Long.MAX_VALUE;
    private static final float UNSUPPORTED_SPEED = 30.0f;

    static {
        System.loadLibrary("ctsmediadecodertest_jni");
    }

    @Before
    @Override
    public void setUp() throws Throwable {
        super.setUp();
    }

    @After
    @Override
    public void tearDown() {
        super.tearDown();
    }

    /**
     * Test the speed of the HEVC video at 0.25x.
     */
    @Test
    public void testTunneled0_25xSpeedForHevc720p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(HEVC_VIDEO_720P_25FPS, 0.25f, 25);
    }

    /**
     * Test the speed of the VP9 video at 0.25x.
     */
    @Test
    public void testTunneled0_25xSpeedForVp9360p30fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(VP9_VIDEO_360P_30FPS, 0.25f, 30);
    }

    /**
     * Test the speed of the AVC video at 0.25x.
     */
    @Test
    public void testTunneled0_25xSpeedForAvc360p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(AVC_VIDEO_360P_25FPS, 0.25f, 25);
    }

    /**
     * Test the speed of the HEVC video at 0.5x.
     */
    @Test
    public void testTunneled0_5xSpeedForHevc720p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(HEVC_VIDEO_720P_25FPS, 0.5f, 25);
    }

    /**
     * Test the speed of the VP9 video at 0.5x.
     */
    @Test
    public void testTunneled0_5xSpeedForVp9360p30fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(VP9_VIDEO_360P_30FPS, 0.5f, 30);
    }

    /**
     * Test the speed of the AVC video at 0.5x.
     */
    @Test
    public void testTunneled0_5xSpeedForAvc360p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(AVC_VIDEO_360P_25FPS, 0.5f, 25);
    }

    /**
     * Test the speed of the HEVC video at 0.75x.
     */
    @Test
    public void testTunneled0_75xSpeedForHevc720p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(HEVC_VIDEO_720P_25FPS, 0.75f, 25);
    }

    /**
     * Test the speed of the VP9 video at 0.75x.
     */
    @Test
    public void testTunneled0_75xSpeedForVp9360p30fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(VP9_VIDEO_360P_30FPS, 0.75f, 30);
    }

    /**
     * Test the speed of the AVC video at 0.75x.
     */
    @Test
    public void testTunneled0_75xSpeedForAvc360p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(AVC_VIDEO_360P_25FPS, 0.75f, 25);
    }

    /**
     * Test the speed of the HEVC video at 1x.
     */
    @Test
    public void testTunneled1_0xSpeedForHevc720p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(HEVC_VIDEO_720P_25FPS, 1.00f, 25);
    }

    /**
     * Test the speed of the VP9 video at 1x.
     */
    @Test
    public void testTunneled1_0xSpeedForVp9360p30fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(VP9_VIDEO_360P_30FPS, 1.00f, 30);
    }

    /**
     * Test the speed of the AVC video at 1x.
     */
    @Test
    public void testTunneled1_0xSpeedForAvc360p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(AVC_VIDEO_360P_25FPS, 1.00f, 25);
    }

    /**
     * Test the speed of the HEVC video at 1.25x.
     */
    @Test
    public void testTunneled1_25xSpeedForHevc720p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(HEVC_VIDEO_720P_25FPS, 1.25f, 25);
    }

    /**
     * Test the speed of the VP9 video at 1.25x.
     */
    @Test
    public void testTunneled1_25xSpeedForVp9360p30fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(VP9_VIDEO_360P_30FPS, 1.25f, 30);
    }

    /**
     * Test the speed of the AVC video at 1.25x.
     */
    @Test
    public void testTunneled1_25xSpeedForAvc360p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(AVC_VIDEO_360P_25FPS, 1.25f, 25);
    }

    /**
     * Test the speed of the HEVC video at 1.5x.
     */
    @Test
    public void testTunneled1_5xSpeedForHevc720p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(HEVC_VIDEO_720P_25FPS, 1.50f, 25);
    }

    /**
     * Test the speed of the VP9 video at 1.5x.
     */
    @Test
    public void testTunneled1_5xSpeedForVp9360p30fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(VP9_VIDEO_360P_30FPS, 1.50f, 30);
    }

    /**
     * Test the speed of the AVC video at 1.5x.
     */
    @Test
    public void testTunneled1_5xSpeedForAvc360p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(AVC_VIDEO_360P_25FPS, 1.50f, 25);
    }

    /**
     * Test the speed of the HEVC video at 1.75x.
     */
    @Test
    public void testTunneled1_75xSpeedForHevc720p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(HEVC_VIDEO_720P_25FPS, 1.75f, 25);
    }

    /**
     * Test the speed of the VP9 video at 1.75x.
     */
    @Test
    public void testTunneled1_75xSpeedForVp9360p30fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(VP9_VIDEO_360P_30FPS, 1.75f, 30);
    }

    /**
     * Test the speed of the AVC video at 1.75x.
     */
    @Test
    public void testTunneled1_75xSpeedForAvc360p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(AVC_VIDEO_360P_25FPS, 1.75f, 25);
    }

    /**
     * Test the speed of the HEVC video at 2x.
     */
    @Test
    public void testTunneled2_0xSpeedForHevc720p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(HEVC_VIDEO_720P_25FPS, 2.00f, 25);
    }

    /**
     * Test the speed of the VP9 video at 2x.
     */
    @Test
    public void testTunneled2_0xSpeedForVp9360p30fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(VP9_VIDEO_360P_30FPS, 2.00f, 30);
    }

    /**
     * Test the speed of the AVC video at 2x.
     */
    @Test
    public void testTunneled2_0xSpeedForAvc360p25fps() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testVariableSpeedPlayback(AVC_VIDEO_360P_25FPS, 2.00f, 25);
    }

    /**
     * Test attempting to set an unsupported speed after a successful speed change for HEVC.
     */
    @Test
    public void testUnsupportedSpeedAfterSuccessfulSpeedChangeHevc() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testUnsupportedSpeedAfterSuccessfulSpeedChange(HEVC_VIDEO_720P_25FPS, 1.50f, 25);
    }

    /**
     * Test attempting to set an unsupported speed after a successful speed change for AVC.
     */
    @Test
    public void testUnsupportedSpeedAfterSuccessfulSpeedChangeAvc() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testUnsupportedSpeedAfterSuccessfulSpeedChange(AVC_VIDEO_360P_25FPS, 1.50f, 25);
    }

    /**
     * Test attempting to set an unsupported speed after a successful speed change for VP9.
     */
    @Test
    public void testUnsupportedSpeedAfterSuccessfulSpeedChangeVp9() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testUnsupportedSpeedAfterSuccessfulSpeedChange(VP9_VIDEO_360P_30FPS, 1.50f, 30);
    }

    /**
     * Test speed settings persist after seeking for HEVC.
     */
    @Test
    public void testSpeedPersistsAfterSeekHevc() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testSpeedPersistsAfterSeek(HEVC_VIDEO_720P_25FPS, 25);
    }

    /**
     * Test speed settings persist after seeking for AVC.
     */
    @Test
    public void testSpeedPersistsAfterSeekAvc() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testSpeedPersistsAfterSeek(AVC_VIDEO_360P_25FPS, 25);
    }

    /**
     * Test speed settings persist after seeking for VP9.
     */
    @Test
    public void testSpeedPersistsAfterSeekVp9() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testSpeedPersistsAfterSeek(VP9_VIDEO_360P_30FPS, 30);
    }

    /**
     * Test speed settings persist after pause/resume for HEVC.
     */
    @Test
    public void testSpeedPersistsAfterPauseResumeHevc() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testSpeedPersistsAfterPauseResume(HEVC_VIDEO_720P_25FPS, 1.50f, 25);
    }

    /**
     * Test speed settings persist after pause/resume for AVC.
     */
    @Test
    public void testSpeedPersistsAfterPauseResumeAvc() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testSpeedPersistsAfterPauseResume(AVC_VIDEO_360P_25FPS, 1.50f, 25);
    }

    /**
     * Test speed settings persist after pause/resume for VP9.
     */
    @Test
    public void testSpeedPersistsAfterPauseResumeVp9() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testSpeedPersistsAfterPauseResume(VP9_VIDEO_360P_30FPS, 1.50f, 30);
    }

    /**
     * Test rapidly setting various supported speeds for HEVC.
     */
    @Test
    public void testRapidSpeedChangesHevc() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testRapidSpeedChanges(HEVC_VIDEO_720P_25FPS, 25);
    }

    /**
     * Test rapidly setting various supported speeds for AVC.
     */
    @Test
    public void testRapidSpeedChangesAvc() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testRapidSpeedChanges(AVC_VIDEO_360P_25FPS, 25);
    }

    /**
     * Test rapidly setting various supported speeds for VP9.
     */
    @Test
    public void testRapidSpeedChangesVp9() throws Exception {
        Assume.assumeTrue("First API level is not Android 14 or later.",
                WAS_LAUNCHED_ON_U_OR_LATER);
        testRapidSpeedChanges(VP9_VIDEO_360P_30FPS, 30);
    }

    private void testUnsupportedSpeedAfterSuccessfulSpeedChange(String fileName,
            final float validSpeed, final int frameRatePerSecond) throws Exception {
        Preconditions.assertTestFileExists(MEDIA_DIR_STRING + fileName);

        MediaExtractor videoExtractor = null;
        MediaCodec videoCodec = null;
        MediaExtractor audioExtractor = null;
        MediaCodec audioCodec = null;
        AudioTrack audioTrack = null;
        HandlerThread audioThread = null;

        try {
            // Generate the audio session id needed for tunnel mode playback
            AudioManager audioManager = mContext.getSystemService(AudioManager.class);
            int audioSessionId = audioManager.generateAudioSessionId();

            // Create the video extractor
            videoExtractor = createMediaExtractor(fileName);
            // Choose the first track that has the prefix "video/" and select it
            int videoTrackIndex = getFirstTrackWithMimePrefix(MIME_VIDEO_PREFIX, videoExtractor);
            videoExtractor.selectTrack(videoTrackIndex);

            // Create the video codec for tunneled play
            MediaFormat videoFormat = videoExtractor.getTrackFormat(videoTrackIndex);
            videoFormat.setFeatureEnabled(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback,
                    true);
            MediaCodecList mcl = new MediaCodecList(MediaCodecList.ALL_CODECS);
            String codecName = mcl.findDecoderForFormat(videoFormat);
            Assume.assumeTrue("Codec is not supported on this device",
                    codecName != null);
            videoFormat.setInteger(MediaFormat.KEY_AUDIO_SESSION_ID, audioSessionId);
            videoCodec = MediaCodec.createByCodecName(codecName);

            // Create the audio extractor
            audioExtractor = createMediaExtractor(fileName);
            // Choose the first track that has the prefix "audio/" and select it
            int audioTrackIndex = getFirstTrackWithMimePrefix(MIME_AUDIO_PREFIX, audioExtractor);
            audioExtractor.selectTrack(audioTrackIndex);

            // Create the audio codec
            MediaFormat audioFormat = audioExtractor.getTrackFormat(audioTrackIndex);
            String mime = audioFormat.getString(MediaFormat.KEY_MIME);
            audioCodec = MediaCodec.createDecoderByType(mime);

            // Audio track used by audio codec
            audioTrack = createAudioTrack(audioFormat, audioSessionId);
            List<Long> originalPresentationTimes = new ArrayList<>();

            VideoCallback videoCallback = new VideoCallback(
                videoExtractor, videoCodec, originalPresentationTimes);
            videoCodec.setCallback(videoCallback);
            videoCodec.configure(
                videoFormat, getActivity().getSurfaceHolder().getSurface(), null,0);

            audioThread = new HandlerThread("audioThread");
            audioThread.start();
            AudioCallback audioCallback = new AudioCallback(audioCodec, audioExtractor, audioTrack);
            audioCodec.setCallback(audioCallback, new Handler(audioThread.getLooper()));
            audioCodec.configure(audioFormat, null, null, 0);

            List<Long> renderedPresentationTimes = new ArrayList<>();
            List<Long> nanoPresentationTimes = new ArrayList<>();
            CountDownLatch hasRenderedEos = new CountDownLatch(1);
            videoCodec.setOnFrameRenderedListener(
                    (codec, presentationTimeUs, nanoTime) -> {
                        if (presentationTimeUs == EOS_TIMESTAMP_TUNNEL_MODE) {
                            hasRenderedEos.countDown();
                        } else {
                            renderedPresentationTimes.add(presentationTimeUs);
                            nanoPresentationTimes.add(nanoTime);
                        }
                    },
                    new Handler(Looper.getMainLooper()));

            videoCallback.setShouldProcessBuffers(false);
            videoCodec.start();
            audioCodec.start();
            videoCallback.setShouldProcessBuffers(true);

            audioTrack.setPlaybackParams(
                new PlaybackParams().setSpeed(validSpeed)
            );

            boolean isLeanback = mContext.getPackageManager()
                    .hasSystemFeature(PackageManager.FEATURE_LEANBACK);
            if (isLeanback) {
                Bundle params = new Bundle();
                params.putFloat(MediaFormat.KEY_OPERATING_RATE, validSpeed * frameRatePerSecond);
                params.putInt(MediaFormat.KEY_PRIORITY, 0);
                videoCodec.setParameters(params);
            }

            SystemClock.sleep(1000);

            audioTrack.play();

            // Wait for half a second to play under successful speed change
            SystemClock.sleep(500);

            // Attempt to set an unsupported speed (e.g., 30.0f)
            // which should result in a failure (IllegalArgumentException)
            final AudioTrack finalAudioTrack = audioTrack;
            Assert.assertThrows(IllegalArgumentException.class, () -> {
                finalAudioTrack.setPlaybackParams(new PlaybackParams().setSpeed(UNSUPPORTED_SPEED));
            });

            hasRenderedEos.await();

            assertFalse(originalPresentationTimes.isEmpty());
            assertPlaybackSpeed(validSpeed, renderedPresentationTimes, nanoPresentationTimes);

            double maxSupportedFrameRate = videoCodec.getCodecInfo()
                .getCapabilitiesForType(videoFormat.getString(MediaFormat.KEY_MIME))
                .getVideoCapabilities()
                .getSupportedFrameRatesFor(
                        videoFormat.getInteger(MediaFormat.KEY_WIDTH),
                        videoFormat.getInteger(MediaFormat.KEY_HEIGHT))
                .getUpper();

            boolean leanbackSupportsRequiredFrameRate = isLeanback
                && (maxSupportedFrameRate >= frameRatePerSecond * validSpeed);

            if (leanbackSupportsRequiredFrameRate || validSpeed <= 1.0) {
                assertTrue(renderedPresentationTimes.size() >=
                        (originalPresentationTimes.size() * 0.98));
            } else {
                assertTrue(renderedPresentationTimes.size() >=
                        (originalPresentationTimes.size() / validSpeed) * 0.98);
            }

            videoCallback.setShouldProcessBuffers(false);
            audioCallback.setShouldProcessBuffers(false);

            audioTrack.flush();
            videoCodec.flush();
            audioCodec.flush();

            videoCallback.clearBufferQueue();
        } finally {
            if (audioTrack != null) {
                audioTrack.stop();
                audioTrack.release();
            }
            if (videoCodec != null) {
                videoCodec.stop();
                videoCodec.release();
            }
            if (audioCodec != null) {
                audioCodec.stop();
                audioCodec.release();
            }
            if (videoExtractor != null) {
                videoExtractor.release();
            }
            if (audioExtractor != null) {
                audioExtractor.release();
            }
            if (audioThread != null) {
                audioThread.quitSafely();
            }
        }
    }

    private void testSpeedPersistsAfterPauseResume(String fileName,
            final float speed, final int frameRatePerSecond) throws Exception {
        Preconditions.assertTestFileExists(MEDIA_DIR_STRING + fileName);

        MediaExtractor videoExtractor = null;
        MediaCodec videoCodec = null;
        MediaExtractor audioExtractor = null;
        MediaCodec audioCodec = null;
        AudioTrack audioTrack = null;
        HandlerThread audioThread = null;

        try {
            AudioManager audioManager = mContext.getSystemService(AudioManager.class);
            int audioSessionId = audioManager.generateAudioSessionId();

            videoExtractor = createMediaExtractor(fileName);
            int videoTrackIndex = getFirstTrackWithMimePrefix(MIME_VIDEO_PREFIX, videoExtractor);
            videoExtractor.selectTrack(videoTrackIndex);

            MediaFormat videoFormat = videoExtractor.getTrackFormat(videoTrackIndex);
            videoFormat.setFeatureEnabled(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback,
                    true);
            MediaCodecList mcl = new MediaCodecList(MediaCodecList.ALL_CODECS);
            String codecName = mcl.findDecoderForFormat(videoFormat);
            Assume.assumeTrue("Codec is not supported on this device",
                    codecName != null);
            videoFormat.setInteger(MediaFormat.KEY_AUDIO_SESSION_ID, audioSessionId);
            videoCodec = MediaCodec.createByCodecName(codecName);

            audioExtractor = createMediaExtractor(fileName);
            int audioTrackIndex = getFirstTrackWithMimePrefix(MIME_AUDIO_PREFIX, audioExtractor);
            audioExtractor.selectTrack(audioTrackIndex);

            MediaFormat audioFormat = audioExtractor.getTrackFormat(audioTrackIndex);
            String mime = audioFormat.getString(MediaFormat.KEY_MIME);
            audioCodec = MediaCodec.createDecoderByType(mime);

            audioTrack = createAudioTrack(audioFormat, audioSessionId);
            List<Long> originalPresentationTimes = new ArrayList<>();

            VideoCallback videoCallback = new VideoCallback(
                    videoExtractor, videoCodec, originalPresentationTimes);
            videoCodec.setCallback(videoCallback);
            videoCodec.configure(
                    videoFormat, getActivity().getSurfaceHolder().getSurface(), null, 0);

            audioThread = new HandlerThread("audioThread");
            audioThread.start();
            AudioCallback audioCallback = new AudioCallback(audioCodec, audioExtractor, audioTrack);
            audioCodec.setCallback(audioCallback, new Handler(audioThread.getLooper()));
            audioCodec.configure(audioFormat, null, null, 0);

            List<Long> renderedPresentationTimes = new ArrayList<>();
            List<Long> nanoPresentationTimes = new ArrayList<>();
            CountDownLatch hasRenderedEos = new CountDownLatch(1);
            videoCodec.setOnFrameRenderedListener(
                    (codec, presentationTimeUs, nanoTime) -> {
                        if (presentationTimeUs == EOS_TIMESTAMP_TUNNEL_MODE) {
                            hasRenderedEos.countDown();
                        } else {
                            renderedPresentationTimes.add(presentationTimeUs);
                            nanoPresentationTimes.add(nanoTime);
                        }
                    },
                    new Handler(Looper.getMainLooper()));

            videoCallback.setShouldProcessBuffers(false);
            videoCodec.start();
            audioCodec.start();
            videoCallback.setShouldProcessBuffers(true);

            audioTrack.setPlaybackParams(
                new PlaybackParams().setSpeed(speed)
            );

            boolean isLeanback = mContext.getPackageManager()
                    .hasSystemFeature(PackageManager.FEATURE_LEANBACK);
            if (isLeanback) {
                Bundle params = new Bundle();
                params.putFloat(MediaFormat.KEY_OPERATING_RATE, speed * frameRatePerSecond);
                params.putInt(MediaFormat.KEY_PRIORITY, 0);
                videoCodec.setParameters(params);
            }

            SystemClock.sleep(1000);

            audioTrack.play();

            // Play under successful speed change for 1.0s
            SystemClock.sleep(1000);

            // Pause playback
            audioTrack.pause();

            // Simulate a paused state for 500ms
            SystemClock.sleep(500);

            int prePauseRenderCount = renderedPresentationTimes.size();
            renderedPresentationTimes.clear();
            nanoPresentationTimes.clear();

            // Resume playback
            audioTrack.play();

            hasRenderedEos.await();

            double maxSupportedFrameRate = videoCodec.getCodecInfo()
                .getCapabilitiesForType(videoFormat.getString(MediaFormat.KEY_MIME))
                .getVideoCapabilities()
                .getSupportedFrameRatesFor(
                        videoFormat.getInteger(MediaFormat.KEY_WIDTH),
                        videoFormat.getInteger(MediaFormat.KEY_HEIGHT))
                .getUpper();

            boolean leanbackSupportsRequiredFrameRate = isLeanback
                && (maxSupportedFrameRate >= frameRatePerSecond * speed);

            assertFalse(originalPresentationTimes.isEmpty());

            int totalRenderCount = prePauseRenderCount + renderedPresentationTimes.size();
            if (leanbackSupportsRequiredFrameRate || speed <= 1.0) {
                assertTrue(totalRenderCount >= (originalPresentationTimes.size() * 0.98));
            } else {
                assertTrue(totalRenderCount >= (originalPresentationTimes.size() / speed) * 0.98);
            }

            assertPlaybackSpeed(speed, renderedPresentationTimes, nanoPresentationTimes);

            videoCallback.setShouldProcessBuffers(false);
            audioCallback.setShouldProcessBuffers(false);

            audioTrack.flush();
            videoCodec.flush();
            audioCodec.flush();

            videoCallback.clearBufferQueue();
        } finally {
            if (audioTrack != null) {
                audioTrack.stop();
                audioTrack.release();
            }
            if (videoCodec != null) {
                videoCodec.stop();
                videoCodec.release();
            }
            if (audioCodec != null) {
                audioCodec.stop();
                audioCodec.release();
            }
            if (videoExtractor != null) {
                videoExtractor.release();
            }
            if (audioExtractor != null) {
                audioExtractor.release();
            }
            if (audioThread != null) {
                audioThread.quitSafely();
            }
        }
    }

    private void testRapidSpeedChanges(String fileName,
            final int frameRatePerSecond) throws Exception {
        final float finalSpeed = 1.50f;
        Preconditions.assertTestFileExists(MEDIA_DIR_STRING + fileName);

        MediaExtractor videoExtractor = null;
        MediaCodec videoCodec = null;
        MediaExtractor audioExtractor = null;
        MediaCodec audioCodec = null;
        AudioTrack audioTrack = null;
        HandlerThread audioThread = null;

        try {
            AudioManager audioManager = mContext.getSystemService(AudioManager.class);
            int audioSessionId = audioManager.generateAudioSessionId();

            videoExtractor = createMediaExtractor(fileName);
            int videoTrackIndex = getFirstTrackWithMimePrefix(MIME_VIDEO_PREFIX, videoExtractor);
            videoExtractor.selectTrack(videoTrackIndex);

            MediaFormat videoFormat = videoExtractor.getTrackFormat(videoTrackIndex);
            videoFormat.setFeatureEnabled(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback,
                    true);
            MediaCodecList mcl = new MediaCodecList(MediaCodecList.ALL_CODECS);
            String codecName = mcl.findDecoderForFormat(videoFormat);
            Assume.assumeTrue("Codec is not supported on this device",
                    codecName != null);
            videoFormat.setInteger(MediaFormat.KEY_AUDIO_SESSION_ID, audioSessionId);
            videoCodec = MediaCodec.createByCodecName(codecName);

            audioExtractor = createMediaExtractor(fileName);
            int audioTrackIndex = getFirstTrackWithMimePrefix(MIME_AUDIO_PREFIX, audioExtractor);
            audioExtractor.selectTrack(audioTrackIndex);

            MediaFormat audioFormat = audioExtractor.getTrackFormat(audioTrackIndex);
            String mime = audioFormat.getString(MediaFormat.KEY_MIME);
            audioCodec = MediaCodec.createDecoderByType(mime);

            audioTrack = createAudioTrack(audioFormat, audioSessionId);
            List<Long> originalPresentationTimes = new ArrayList<>();

            VideoCallback videoCallback = new VideoCallback(
                    videoExtractor, videoCodec, originalPresentationTimes);
            videoCodec.setCallback(videoCallback);
            videoCodec.configure(
                    videoFormat, getActivity().getSurfaceHolder().getSurface(), null, 0);

            audioThread = new HandlerThread("audioThread");
            audioThread.start();
            AudioCallback audioCallback = new AudioCallback(audioCodec, audioExtractor, audioTrack);
            audioCodec.setCallback(audioCallback, new Handler(audioThread.getLooper()));
            audioCodec.configure(audioFormat, null, null, 0);

            List<Long> renderedPresentationTimes = new ArrayList<>();
            List<Long> nanoPresentationTimes = new ArrayList<>();
            CountDownLatch hasRenderedEos = new CountDownLatch(1);
            videoCodec.setOnFrameRenderedListener(
                    (codec, presentationTimeUs, nanoTime) -> {
                        if (presentationTimeUs == EOS_TIMESTAMP_TUNNEL_MODE) {
                            hasRenderedEos.countDown();
                        } else {
                            renderedPresentationTimes.add(presentationTimeUs);
                            nanoPresentationTimes.add(nanoTime);
                        }
                    },
                    new Handler(Looper.getMainLooper()));

            videoCallback.setShouldProcessBuffers(false);
            videoCodec.start();
            audioCodec.start();
            videoCallback.setShouldProcessBuffers(true);

            SystemClock.sleep(1000);

            audioTrack.play();

            boolean isLeanback = mContext.getPackageManager()
                    .hasSystemFeature(PackageManager.FEATURE_LEANBACK);

            // Play at initial speed for 1.0s
            SystemClock.sleep(1000);

            // Rapidly set various speeds
            float[] rapidSpeeds = {0.5f, 1.25f, 0.75f, 2.0f, 1.50f};
            for (float s : rapidSpeeds) {
                audioTrack.setPlaybackParams(
                    new PlaybackParams().setSpeed(s)
                );
                if (isLeanback) {
                    Bundle params = new Bundle();
                    params.putFloat(MediaFormat.KEY_OPERATING_RATE, s * frameRatePerSecond);
                    videoCodec.setParameters(params);
                }
                SystemClock.sleep(200);
            }

            // Wait for 500ms to allow the final speed to settle
            SystemClock.sleep(500);

            int preSettleRenderCount = renderedPresentationTimes.size();
            // Clear the lists to only measure the playback speed during the final speed period.
            renderedPresentationTimes.clear();
            nanoPresentationTimes.clear();

            hasRenderedEos.await();

            assertFalse(originalPresentationTimes.isEmpty());

            int totalRenderCount = preSettleRenderCount + renderedPresentationTimes.size();
            if (finalSpeed <= 1.0) {
                assertTrue(totalRenderCount >= (originalPresentationTimes.size() * 0.98));
            } else {
                assertTrue(totalRenderCount >=
                        (originalPresentationTimes.size() / finalSpeed) * 0.98);
            }
            assertPlaybackSpeed(finalSpeed, renderedPresentationTimes, nanoPresentationTimes);

            videoCallback.setShouldProcessBuffers(false);
            audioCallback.setShouldProcessBuffers(false);

            audioTrack.flush();
            videoCodec.flush();
            audioCodec.flush();

            videoCallback.clearBufferQueue();
        } finally {
            if (audioTrack != null) {
                audioTrack.stop();
                audioTrack.release();
            }
            if (videoCodec != null) {
                videoCodec.stop();
                videoCodec.release();
            }
            if (audioCodec != null) {
                audioCodec.stop();
                audioCodec.release();
            }
            if (videoExtractor != null) {
                videoExtractor.release();
            }
            if (audioExtractor != null) {
                audioExtractor.release();
            }
            if (audioThread != null) {
                audioThread.quitSafely();
            }
        }
    }

    private void testSpeedPersistsAfterSeek(String fileName,
            final int frameRatePerSecond) throws Exception {
        Preconditions.assertTestFileExists(MEDIA_DIR_STRING + fileName);

        MediaExtractor videoExtractor = null;
        MediaCodec videoCodec = null;
        MediaExtractor audioExtractor = null;
        MediaCodec audioCodec = null;
        AudioTrack audioTrack = null;
        HandlerThread audioThread = null;

        try {
            AudioManager audioManager = mContext.getSystemService(AudioManager.class);
            int audioSessionId = audioManager.generateAudioSessionId();

            videoExtractor = createMediaExtractor(fileName);
            int videoTrackIndex = getFirstTrackWithMimePrefix(MIME_VIDEO_PREFIX, videoExtractor);
            videoExtractor.selectTrack(videoTrackIndex);

            MediaFormat videoFormat = videoExtractor.getTrackFormat(videoTrackIndex);
            videoFormat.setFeatureEnabled(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback,
                    true);
            MediaCodecList mcl = new MediaCodecList(MediaCodecList.ALL_CODECS);
            String codecName = mcl.findDecoderForFormat(videoFormat);
            Assume.assumeTrue("Codec is not supported on this device",
                    codecName != null);
            videoFormat.setInteger(MediaFormat.KEY_AUDIO_SESSION_ID, audioSessionId);
            videoCodec = MediaCodec.createByCodecName(codecName);

            audioExtractor = createMediaExtractor(fileName);
            int audioTrackIndex = getFirstTrackWithMimePrefix(MIME_AUDIO_PREFIX, audioExtractor);
            audioExtractor.selectTrack(audioTrackIndex);

            MediaFormat audioFormat = audioExtractor.getTrackFormat(audioTrackIndex);
            String mime = audioFormat.getString(MediaFormat.KEY_MIME);
            audioCodec = MediaCodec.createDecoderByType(mime);

            audioTrack = createAudioTrack(audioFormat, audioSessionId);
            List<Long> originalPresentationTimes = new ArrayList<>();

            VideoCallback videoCallback = new VideoCallback(
                    videoExtractor, videoCodec, originalPresentationTimes);
            videoCodec.setCallback(videoCallback);
            videoCodec.configure(
                    videoFormat, getActivity().getSurfaceHolder().getSurface(), null, 0);

            audioThread = new HandlerThread("audioThread");
            audioThread.start();
            AudioCallback audioCallback = new AudioCallback(audioCodec, audioExtractor, audioTrack);
            audioCodec.setCallback(audioCallback, new Handler(audioThread.getLooper()));
            audioCodec.configure(audioFormat, null, null, 0);

            List<Long> renderedPresentationTimes = new ArrayList<>();
            List<Long> nanoPresentationTimes = new ArrayList<>();
            CountDownLatch hasRenderedEos = new CountDownLatch(1);
            videoCodec.setOnFrameRenderedListener(
                    (codec, presentationTimeUs, nanoTime) -> {
                        if (presentationTimeUs == EOS_TIMESTAMP_TUNNEL_MODE) {
                            hasRenderedEos.countDown();
                        } else {
                            renderedPresentationTimes.add(presentationTimeUs);
                            nanoPresentationTimes.add(nanoTime);
                        }
                    },
                    new Handler(Looper.getMainLooper()));

            videoCallback.setShouldProcessBuffers(false);
            videoCodec.start();
            audioCodec.start();
            videoCallback.setShouldProcessBuffers(true);

            // Speed is hardcoded to 1.50f for all seek persistence tests to ensure consistency.
            final float speed = 1.50f;
            audioTrack.setPlaybackParams(
                new PlaybackParams().setSpeed(speed)
            );

            boolean isLeanback = mContext.getPackageManager()
                    .hasSystemFeature(PackageManager.FEATURE_LEANBACK);
            if (isLeanback) {
                Bundle params = new Bundle();
                params.putFloat(MediaFormat.KEY_OPERATING_RATE, speed * frameRatePerSecond);
                params.putInt(MediaFormat.KEY_PRIORITY, 0);
                videoCodec.setParameters(params);
            }

            // Wait for 1 second to give decoder time to start and let the device reach a
            // stable state for speed and key operating rate to avoid racing conditions.
            SystemClock.sleep(1000);

            audioTrack.play();

            // Play under successful speed change for 1.0s
            SystemClock.sleep(1000);

            // Pause playback
            audioTrack.pause();

            videoCallback.setShouldProcessBuffers(false);
            audioCallback.setShouldProcessBuffers(false);

            // Simulate a paused state for 500ms
            SystemClock.sleep(500);

            audioTrack.flush();
            videoCodec.flush();
            audioCodec.flush();

            videoCallback.clearBufferQueue();

            // Verify that the pre-seek playback is played at the target speed.
            assertPlaybackSpeed(speed, renderedPresentationTimes, nanoPresentationTimes);

            // Seek to 5 seconds
            long seekTimeUs = 5000 * 1000;
            videoExtractor.seekTo(seekTimeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            audioExtractor.seekTo(videoExtractor.getSampleTime(),
                    MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

            originalPresentationTimes.clear();
            renderedPresentationTimes.clear();
            nanoPresentationTimes.clear();
            videoCodec.start();
            audioCodec.start();
            audioCallback.setShouldProcessBuffers(true);
            videoCallback.setShouldProcessBuffers(true);

            audioTrack.play();
            hasRenderedEos.await();

            assertPlaybackSpeed(speed, renderedPresentationTimes, nanoPresentationTimes);

            double maxSupportedFrameRate = videoCodec.getCodecInfo()
                .getCapabilitiesForType(videoFormat.getString(MediaFormat.KEY_MIME))
                .getVideoCapabilities()
                .getSupportedFrameRatesFor(
                        videoFormat.getInteger(MediaFormat.KEY_WIDTH),
                        videoFormat.getInteger(MediaFormat.KEY_HEIGHT))
                .getUpper();

            boolean leanbackSupportsRequiredFrameRate = isLeanback
                && (maxSupportedFrameRate >= frameRatePerSecond * speed);

            if (leanbackSupportsRequiredFrameRate || speed <= 1.0) {
                assertTrue(renderedPresentationTimes.size() >=
                        (originalPresentationTimes.size() * 0.98));
            } else {
                assertTrue(renderedPresentationTimes.size() >=
                        (originalPresentationTimes.size() / speed) * 0.98);
            }

            videoCallback.setShouldProcessBuffers(false);
            audioCallback.setShouldProcessBuffers(false);

            audioTrack.flush();
            videoCodec.flush();
            audioCodec.flush();

            videoCallback.clearBufferQueue();
        } finally {
            if (audioTrack != null) {
                audioTrack.stop();
                audioTrack.release();
            }
            if (videoCodec != null) {
                videoCodec.stop();
                videoCodec.release();
            }
            if (audioCodec != null) {
                audioCodec.stop();
                audioCodec.release();
            }
            if (videoExtractor != null) {
                videoExtractor.release();
            }
            if (audioExtractor != null) {
                audioExtractor.release();
            }
            if (audioThread != null) {
                audioThread.quitSafely();
            }
        }
    }

    private void assertPlaybackSpeed(
            float speed,
            List<Long> presentationTimes,
            List<Long> nanoPresentationTimes) {

        assertFalse(presentationTimes.isEmpty());
        assertFalse(nanoPresentationTimes.isEmpty());

        Collections.sort(presentationTimes);
        Collections.sort(nanoPresentationTimes);

        long presentationDuration =
                presentationTimes.getLast() - presentationTimes.getFirst();
        long spedUpDuration =
                (nanoPresentationTimes.getLast() - nanoPresentationTimes.getFirst()) / 1000;

        // Check that the playback speed is close to requested speed with a tolerance of 10%.
        assertEquals(speed, (float) presentationDuration / spedUpDuration, speed * 0.1f);
    }

    private void testVariableSpeedPlayback(String fileName,
            final float speed, final int frameRatePerSecond) throws Exception {
        Preconditions.assertTestFileExists(MEDIA_DIR_STRING + fileName);

        MediaExtractor videoExtractor = null;
        MediaCodec videoCodec = null;
        MediaExtractor audioExtractor = null;
        MediaCodec audioCodec = null;
        AudioTrack audioTrack = null;
        HandlerThread audioThread = null;

        try {
            // Generate the audio session id needed for tunnel mode playback
            AudioManager audioManager = mContext.getSystemService(AudioManager.class);
            int audioSessionId = audioManager.generateAudioSessionId();

            // Create the video extractor
            videoExtractor = createMediaExtractor(fileName);
            // Choose the first track that has the prefix "video/" and select it
            int videoTrackIndex = getFirstTrackWithMimePrefix(MIME_VIDEO_PREFIX, videoExtractor);
            videoExtractor.selectTrack(videoTrackIndex);

            // Create the video codec for tunneled play
            MediaFormat videoFormat = videoExtractor.getTrackFormat(videoTrackIndex);
            videoFormat.setFeatureEnabled(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback,
                    true);
            MediaCodecList mcl = new MediaCodecList(MediaCodecList.ALL_CODECS);
            String codecName = mcl.findDecoderForFormat(videoFormat);
            Assume.assumeTrue("Codec is not supported on this device",
                    codecName != null);
            videoFormat.setInteger(MediaFormat.KEY_AUDIO_SESSION_ID, audioSessionId);
            videoCodec = MediaCodec.createByCodecName(codecName);

            // Create the audio extractor
            audioExtractor = createMediaExtractor(fileName);
            // Choose the first track that has the prefix "audio/" and select it
            int audioTrackIndex = getFirstTrackWithMimePrefix(MIME_AUDIO_PREFIX, audioExtractor);
            audioExtractor.selectTrack(audioTrackIndex);

            // Create the audio codec
            MediaFormat audioFormat = audioExtractor.getTrackFormat(audioTrackIndex);
            String mime = audioFormat.getString(MediaFormat.KEY_MIME);
            audioCodec = MediaCodec.createDecoderByType(mime);

            // Audio track used by audio codec
            audioTrack = createAudioTrack(audioFormat, audioSessionId);
            List<Long> originalPresentationTimes = new ArrayList<>();
            VideoCallback videoCallback = new VideoCallback(
                videoExtractor, videoCodec, originalPresentationTimes);
            videoCodec.setCallback(videoCallback);
            videoCodec.configure(
                videoFormat, getActivity().getSurfaceHolder().getSurface(), null, 0);
            // Since data is written to AudioTrack in a blocking manner,
            // run it in a separate thread to not block other operations.
            audioThread = new HandlerThread("audioThread");
            audioThread.start();
            AudioCallback audioCallback = new AudioCallback(audioCodec, audioExtractor, audioTrack);
            audioCodec.setCallback(audioCallback, new Handler(audioThread.getLooper()));
            audioCodec.configure(audioFormat, null, null, 0);

            List<Long> renderedPresentationTimes = new ArrayList<>();
            List<Long> nanoPresentationTimes = new ArrayList<>();
            CountDownLatch hasRenderedEos = new CountDownLatch(1);
            videoCodec.setOnFrameRenderedListener(
                    (codec, presentationTimeUs, nanoTime) -> {
                        if (presentationTimeUs == EOS_TIMESTAMP_TUNNEL_MODE) {
                            hasRenderedEos.countDown();
                        } else {
                            renderedPresentationTimes.add(presentationTimeUs);
                            nanoPresentationTimes.add(nanoTime);
                        }
                    },
                    new Handler(Looper.getMainLooper()));

            // Peek needs to be called after start, but before processing buffers
            videoCallback.setShouldProcessBuffers(false);
            videoCodec.start();
            audioCodec.start();
            videoCallback.setShouldProcessBuffers(true);

            audioTrack.setPlaybackParams(
                new PlaybackParams().setSpeed(speed)
            );

            // Set key operating rate on Leanback devices.
            boolean isLeanback = mContext.getPackageManager()
                    .hasSystemFeature(PackageManager.FEATURE_LEANBACK);
            if (isLeanback) {
                Bundle params = new Bundle();
                params.putFloat(MediaFormat.KEY_OPERATING_RATE, speed * frameRatePerSecond);
                params.putInt(MediaFormat.KEY_PRIORITY, 0);
                videoCodec.setParameters(params);
            }

            // Wait for 1 second to give decoder time to start and let device to have
            // stable state for speed and key operating rate to avoid racing conditions
            SystemClock.sleep(1000);

            audioTrack.play();
            hasRenderedEos.await();

            assertFalse(originalPresentationTimes.isEmpty());
            assertPlaybackSpeed(speed, renderedPresentationTimes, nanoPresentationTimes);

            double maxSupportedFrameRate = videoCodec.getCodecInfo()
                .getCapabilitiesForType(videoFormat.getString(MediaFormat.KEY_MIME))
                .getVideoCapabilities()
                .getSupportedFrameRatesFor(
                        videoFormat.getInteger(MediaFormat.KEY_WIDTH),
                        videoFormat.getInteger(MediaFormat.KEY_HEIGHT))
                .getUpper();

            boolean leanbackSupportsRequiredFrameRate = isLeanback
                && (maxSupportedFrameRate >= frameRatePerSecond * speed);

            // For leanback devices that support the required frame rate and when speed <= 1.0,
            // the number of frame drops must be less than 2%. Specifically, the number of rendered
            // frames should be at least 98% of the original number of frames. For non-leanback
            // devices and when speed > 1.0, it is acceptable for number of rendered frames to be a
            // factor of the speed, with an error of 2%. For example, when speed is 2x and original
            // video had 100 frames, then number of rendered frames should be at least 49.
            if (leanbackSupportsRequiredFrameRate || speed <= 1.0) {
                assertTrue(renderedPresentationTimes.size() >=
                        (originalPresentationTimes.size() * 0.98));
            } else {
                assertTrue(renderedPresentationTimes.size() >=
                        (originalPresentationTimes.size() / speed) * 0.98);
            }

            // TODO(b/291959069): Remove once MediaCodec stops sending stale callbacks when flushed.
            videoCallback.setShouldProcessBuffers(false);
            // TODO(b/291959069): Remove once MediaCodec stops sending stale callbacks when flushed.
            audioCallback.setShouldProcessBuffers(false);

            audioTrack.flush();
            videoCodec.flush();
            audioCodec.flush();

            // Clear all buffers from callbacks that occurred prior to the flush
            videoCallback.clearBufferQueue();
        } finally {
            if (audioTrack != null) {
                audioTrack.stop();
                audioTrack.release();
            }
            if (videoCodec != null) {
                videoCodec.stop();
                videoCodec.release();
            }
            if (audioCodec != null) {
                audioCodec.stop();
                audioCodec.release();
            }
            if (videoExtractor != null) {
                videoExtractor.release();
            }
            if (audioExtractor != null) {
                audioExtractor.release();
            }
            if (audioThread != null) {
                audioThread.quitSafely();
            }
        }
    }

    private AudioTrack createAudioTrack(MediaFormat audioFormat, int audioSessionId) {
        int sampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        int channelCount = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        int channelConfig;

        channelConfig = switch (channelCount) {
            case 1 -> AudioFormat.CHANNEL_OUT_MONO;
            case 2 -> AudioFormat.CHANNEL_OUT_STEREO;
            case 6 -> AudioFormat.CHANNEL_OUT_5POINT1;
            default -> throw new IllegalArgumentException();
        };

        int minBufferSize =
                AudioTrack.getMinBufferSize(
                        sampleRate,
                        channelConfig,
                        AudioFormat.ENCODING_PCM_16BIT);
        AudioAttributes audioAttributes = (new AudioAttributes.Builder())
                .setLegacyStreamType(AudioManager.STREAM_MUSIC)
                .setFlags(AudioAttributes.FLAG_HW_AV_SYNC)
                .build();
        AudioFormat af = (new AudioFormat.Builder())
                .setChannelMask(channelConfig)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .build();
        return new AudioTrack(audioAttributes, af, 2 * minBufferSize,
                AudioTrack.MODE_STREAM, audioSessionId);
    }

    private int getFirstTrackWithMimePrefix(String prefix, MediaExtractor extractor) {
        int trackIndex = -1;
        for (int i = 0; i < extractor.getTrackCount(); ++i) {
            MediaFormat format = extractor.getTrackFormat(i);
            if (format.getString(MediaFormat.KEY_MIME).startsWith(prefix)) {
                trackIndex = i;
                break;
            }
        }
        assertTrue("Track with prefix " + prefix + " was not found.", trackIndex >= 0);
        return trackIndex;
    }

    private MediaExtractor createMediaExtractor(String fileName) throws IOException {
        MediaExtractor mediaExtractor = new MediaExtractor();
        mediaExtractor.setDataSource(MEDIA_DIR_STRING + fileName);
        return mediaExtractor;
    }

    private static class AudioCallback extends MediaCodec.Callback {
        private final MediaCodec mAudioCodec;
        private final MediaExtractor mAudioExtractor;
        private final AudioTrack mAudioTrack;
        boolean mHasQueuedEos = false;
        // TODO(b/291959069): Remove after MediaCodec stops sending stale callbacks
        private final AtomicBoolean mShouldProcessBuffers = new AtomicBoolean(true);

        AudioCallback(MediaCodec audioCodec, MediaExtractor audioExtractor, AudioTrack audioTrack) {
            this.mAudioCodec = audioCodec;
            this.mAudioExtractor = audioExtractor;
            this.mAudioTrack = audioTrack;
        }

        // TODO(b/291959069): Remove after MediaCodec stops sending stale callbacks
        void setShouldProcessBuffers(boolean shouldProcessBuffers) {
            mShouldProcessBuffers.set(shouldProcessBuffers);
        }

        @Override
        public void onInputBufferAvailable(MediaCodec codec, int index) {
            if (mHasQueuedEos) {
                    return;
            }

            // TODO(b/291959069): Remove after MediaCodec stops sending stale callbacks
            if (!mShouldProcessBuffers.get()) {
                return;
            }
            ByteBuffer audioInputBuffer = mAudioCodec.getInputBuffer(index);
            int audioSampleSize = mAudioExtractor.readSampleData(audioInputBuffer, 0);
            long presentationTime = mAudioExtractor.getSampleTime();
            int flags = 0;
            if (audioSampleSize < 0) {
                flags = MediaCodec.BUFFER_FLAG_END_OF_STREAM;
                audioSampleSize = 0;
                presentationTime = 0;
                mHasQueuedEos = true;
            }
            mAudioCodec.queueInputBuffer(index, 0, audioSampleSize, presentationTime, flags);
            mAudioExtractor.advance();
        }

        @Override
        public void onOutputBufferAvailable(MediaCodec codec, int index,
                MediaCodec.BufferInfo info) {
            // TODO(b/291959069): Remove after MediaCodec stops sending stale callbacks
            if (!mShouldProcessBuffers.get()) {
                return;
            }
            ByteBuffer outputBuffer = mAudioCodec.getOutputBuffer(index);
            byte[] copyOfAudioData = new byte[info.size];
            outputBuffer.get(copyOfAudioData);
            outputBuffer.clear();
            mAudioCodec.releaseOutputBuffer(index, false);
            ByteBuffer copyOfOutputBuffer = ByteBuffer.wrap(copyOfAudioData);
            while (copyOfOutputBuffer.remaining() > 0 && mShouldProcessBuffers.get()) {
                int written =
                        mAudioTrack.write(
                                copyOfOutputBuffer,
                                copyOfOutputBuffer.remaining(),
                                AudioTrack.WRITE_BLOCKING,
                                info.presentationTimeUs * 1000);
                if (written == 0) {
                    // When audio track is not in playing state, the write operation does not
                    // block in WRITE_BLOCKING mode. Sleep to avoid busy looping.
                    SystemClock.sleep(50);
                } else if (written < 0) {
                    Assert.fail("AudioTrack write failure.");
                }
            }
        }

        @Override
        public void onError(MediaCodec codec, MediaCodec.CodecException e) {

        }

        @Override
        public void onOutputFormatChanged(MediaCodec codec, MediaFormat format) {
        }
    }

    private static class VideoCallback extends MediaCodec.Callback {
        private final Queue<Integer> mAvailableInputIndices = new ArrayDeque<>();
        private final Lock mLock = new ReentrantLock();
        boolean mHasQueuedEos = false;
        boolean mShouldProcessBuffers = true;
        private final MediaExtractor mVideoExtractor;
        private final MediaCodec mVideoCodec;
        private final List<Long> mOriginalPresentationTimes;

        VideoCallback(MediaExtractor videoExtractor, MediaCodec videoCodec,
                List<Long> originalPresentationTimes) {
            mVideoExtractor = videoExtractor;
            mVideoCodec = videoCodec;
            mOriginalPresentationTimes = originalPresentationTimes;
        }

        private void queueInput(MediaCodec codec, int index) {
            if (mHasQueuedEos) {
                return;
            }

            ByteBuffer inputBuffer = codec.getInputBuffer(index);
            int sampleSize = mVideoExtractor.readSampleData(inputBuffer, 0);
            long presentationTime = mVideoExtractor.getSampleTime();
            int flags = 0;
            if (sampleSize < 0) {
                flags = MediaCodec.BUFFER_FLAG_END_OF_STREAM;
                sampleSize = 0;
                mHasQueuedEos = true;
            } else {
                mOriginalPresentationTimes.add(presentationTime);
            }

            codec.queueInputBuffer(index, 0, sampleSize, presentationTime, flags);
            mVideoExtractor.advance();
        }

        @Override
        public void onInputBufferAvailable(MediaCodec codec, int index) {
            mLock.lock();
            try {
                if (mShouldProcessBuffers) {
                    queueInput(codec, index);
                } else {
                    mAvailableInputIndices.offer(index);
                }
            } finally {
                mLock.unlock();
            }
        }

        void setShouldProcessBuffers(boolean shouldProcessBuffers) {
            mLock.lock();
            try {
                mShouldProcessBuffers = shouldProcessBuffers;
                if (shouldProcessBuffers) {
                    while (!mAvailableInputIndices.isEmpty()) {
                        queueInput(mVideoCodec, mAvailableInputIndices.poll());
                    }
                }
            } finally {
                mLock.unlock();
            }
        }

        void clearBufferQueue() {
            mLock.lock();
            try {
                mAvailableInputIndices.clear();
                mHasQueuedEos = false;
            } finally {
                mLock.unlock();
            }
        }

        @Override
        public void onOutputBufferAvailable(MediaCodec codec, int index,
                MediaCodec.BufferInfo info) {
            Assert.fail("onOutputBufferAvailable should not be called in tunnel mode.");
        }

        @Override
        public void onError(MediaCodec codec, MediaCodec.CodecException e) {
            Assert.fail("Encountered unexpected error while decoding video: " + e.getMessage());
        }

        @Override
        public void onOutputFormatChanged(MediaCodec codec, MediaFormat format) {
        }
    }

}
