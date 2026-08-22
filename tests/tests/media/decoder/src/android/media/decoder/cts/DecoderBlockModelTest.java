/*
 * Copyright (C) 2025 The Android Open Source Project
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

import static android.media.codec.Flags.apvSupport;
import static android.mediav2.common.cts.CodecTestBase.BOARD_SDK_IS_AFTER_202504;
import static android.mediav2.common.cts.CodecTestBase.IS_AT_LEAST_B;
import static android.mediav2.common.cts.CodecTestBase.IS_AT_LEAST_V;

import static com.android.media.extractor.flags.Flags.extractorMp4EnableApv;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.cts.MediaCodecBlockModelHelper;
import android.media.cts.TestArgs;
import android.media.cts.TestUtils;
import android.os.Build;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.Presubmit;

import androidx.test.filters.SdkSuppress;
import androidx.test.filters.SmallTest;

import com.android.compatibility.common.util.ApiLevelUtil;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.MediaUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Decoder tests with CONFIGURE_FLAG_USE_BLOCK_MODEL.
 */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.R)
@AppModeFull(reason = "Instant apps cannot access the SD card")
@RunWith(Parameterized.class)
public class DecoderBlockModelTest {
    static final String mInpPrefix = WorkDir.getMediaDirString();
    private static final String TAG = "DecoderBlockModelTest";
    // Input buffers from this input video are queued till LAST_BUFFER_TIMESTAMP_US.
    private static final long LAST_BUFFER_TIMESTAMP_US = 1000000;
    private boolean mIsAtLeastR = ApiLevelUtil.isAtLeast(Build.VERSION_CODES.R);
    private String mCodecName;
    private String mTestFile;
    private String mMediaType;
    private boolean mObtainBlockForEachBuffer;
    private boolean mSendEosSeparately;

    private static List<Object[]> prepareParamList(List<Object[]> exhaustiveArgsList) {
        final List<Object[]> argsList = new ArrayList<>();
        boolean[] sendEosSeparately =
                Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2
                        ? new boolean[] {true, false}
                        : new boolean[] {false};
        for (Object[] arg : exhaustiveArgsList) {
            String mediaType = (String) arg[0];
            String testFile = (String) arg[1];
            String[] codecs = MediaUtils.getDecoderNamesForMime(mediaType);
            for (String codec : codecs) {
                if (TestArgs.shouldSkipCodec(codec)) {
                    continue;
                }
                for (boolean obtainBlock : new boolean[] {true, false}) {
                    for (boolean sendEosSep : sendEosSeparately) {
                        Object[] testArgs = new Object[5];
                        testArgs[0] = codec;
                        testArgs[1] = testFile;
                        testArgs[2] = mediaType;
                        testArgs[3] = obtainBlock;
                        testArgs[4] = sendEosSep;
                        argsList.add(testArgs);
                    }
                }
            }
        }
        return argsList;
    }

    /**
     * Parameter Map: 0: codecName 1: testFile 2: mediaType 3: obtainBlockForEachBuffer 4:
     * sendEosSeparately
     */
    @Parameterized.Parameters(name = "{0}_{1}_{2}_{3}_{4}")
    public static Collection<Object[]> input() {
        final List<Object[]> exhaustiveArgsList = new ArrayList<>(Arrays.asList(new Object[][]{
                {MediaFormat.MIMETYPE_AUDIO_RAW, "bbb_2ch_48kHz.wav"},
                {MediaFormat.MIMETYPE_AUDIO_FLAC, "sinesweepflacmp4.mp4"},
                {MediaFormat.MIMETYPE_AUDIO_G711_ALAW, "bbb_2ch_8kHz_alaw.wav"},
                {MediaFormat.MIMETYPE_AUDIO_G711_MLAW, "bbb_2ch_8kHz_mulaw.wav"},
                {MediaFormat.MIMETYPE_AUDIO_MSGSM, "bbb_1ch_8kHz_gsm.wav"},
                {MediaFormat.MIMETYPE_AUDIO_VORBIS,
                        "video_480x360_webm_vp8_333kbps_25fps_vorbis_stereo_128kbps_48000hz.webm"},
                {MediaFormat.MIMETYPE_AUDIO_OPUS,
                        "bbb_s1_320x180_webm_vp8_800kbps_30fps_opus_5ch_320kbps_48000hz.webm"},
                {MediaFormat.MIMETYPE_AUDIO_AAC,
                        "video_480x360_mp4_h264_1000kbps_25fps_aac_stereo_128kbps_44100hz.mp4"},
        }));
        // SkipCutBuffer handling for the following media types in case of block model mode had
        // issues prior to Android V (b/329767811). These issues were fixed in Android V and hence
        // the tests for these are limited to Android V and above.
        if (IS_AT_LEAST_V) {
            exhaustiveArgsList.addAll(Arrays.asList(new Object[][]{
                    {MediaFormat.MIMETYPE_AUDIO_MPEG, "sinesweepmp3smpb.mp3"},
                    {MediaFormat.MIMETYPE_AUDIO_AMR_WB, "bbb_mono_16kHz_23.85kbps_amrwb.3gp"},
                    {MediaFormat.MIMETYPE_AUDIO_AMR_NB, "bbb_mono_8kHz_4.75kbps_amrnb.3gp"},
            }));
        }
        if (!TestUtils.isCtsMode() || BOARD_SDK_IS_AFTER_202504) {
            exhaustiveArgsList.addAll(Arrays.asList(new Object[][]{
                    {MediaFormat.MIMETYPE_VIDEO_AVC,
                            "video_480x360_mp4_h264_1000kbps_25fps_aac_stereo_128kbps_44100hz"
                                    + ".mp4"},
            }));
        }
        // Due to offset alignment issues (b/445856828), some non-AVC h/w video codecs fail on
        // devices with board API level 202504 or earlier. Therefore, these tests are skipped
        // unless BOARD_SDK_IS_AFTER_202504 is true.
        if (BOARD_SDK_IS_AFTER_202504) {
            exhaustiveArgsList.addAll(Arrays.asList(new Object[][]{
                    {MediaFormat.MIMETYPE_VIDEO_HEVC,
                            "video_480x360_mp4_hevc_650kbps_30fps_aac_stereo_128kbps_48000hz.mp4"},
                    {MediaFormat.MIMETYPE_VIDEO_VP8,
                            "video_480x360_webm_vp8_333kbps_25fps_vorbis_stereo_128kbps_48000hz"
                                    + ".webm"},
                    {MediaFormat.MIMETYPE_VIDEO_VP9,
                            "video_480x360_webm_vp9_333kbps_25fps_vorbis_stereo_128kbps_48000hz"
                                    + ".webm"},
                    {MediaFormat.MIMETYPE_VIDEO_AV1,
                            "video_480x360_webm_av1_400kbps_30fps_vorbis_stereo_128kbps_48000hz"
                                    + ".webm"},
            }));
            if (IS_AT_LEAST_B && apvSupport() && extractorMp4EnableApv()) {
                exhaustiveArgsList.addAll(Arrays.asList(new Object[][]{
                        {MediaFormat.MIMETYPE_VIDEO_APV,
                                "pattern_640x480_30fps_16mbps_apv_10bit.mp4"},
                }));
            }
        }
        return prepareParamList(exhaustiveArgsList);
    }

    public DecoderBlockModelTest(
            String codecName,
            String testFile,
            String mediaType,
            boolean obtainBlockForEachBuffer,
            boolean sendEosSeparately) {
        mCodecName = codecName;
        mTestFile = mInpPrefix + testFile;
        mMediaType = mediaType;
        mObtainBlockForEachBuffer = obtainBlockForEachBuffer;
        mSendEosSeparately = sendEosSeparately;
    }

    @Presubmit
    @SmallTest
    @ApiTest(apis = "MediaCodec#CONFIGURE_FLAG_USE_BLOCK_MODEL")
    @Test
    public void testDecoderBlockModel() throws InterruptedException {
        assumeTrue("Test needs Android 11", mIsAtLeastR);
        if (mMediaType.startsWith("video/")) {
            MediaCodecBlockModelHelper.runThread(() -> runDecodeShortVideo());
        } else if (mMediaType.startsWith("audio/")) {
            MediaCodecBlockModelHelper.runThread(() -> runDecodeShortAudio());
        } else {
            fail("unexpected track format: " + mMediaType);
        }
    }

    private MediaCodecBlockModelHelper.Result runDecodeShortVideo() {
        return MediaCodecBlockModelHelper.runDecodeShortVideo(
                mCodecName,
                MediaCodecBlockModelHelper.getMediaExtractorForMimeType(mTestFile, "video/"),
                LAST_BUFFER_TIMESTAMP_US,
                mObtainBlockForEachBuffer,
                null,
                null,
                null,
                mSendEosSeparately);
    }

    private MediaCodecBlockModelHelper.Result runDecodeShortAudio() {
        MediaExtractor mediaExtractor = null;
        MediaCodec mediaCodec = null;
        try {
            mediaExtractor =
                    MediaCodecBlockModelHelper.getMediaExtractorForMimeType(mTestFile, "audio/");
            MediaFormat mediaFormat =
                    mediaExtractor.getTrackFormat(mediaExtractor.getSampleTrackIndex());
            mediaCodec = MediaCodec.createByCodecName(mCodecName);

            List<Long> inputTimestampList = Collections.synchronizedList(new ArrayList<>());
            List<Long> outputTimestampList = Collections.synchronizedList(new ArrayList<>());
            MediaCodecBlockModelHelper.Result result =
                    MediaCodecBlockModelHelper.runComponentWithLinearInput(
                            mediaCodec,
                            null, // crypto
                            mediaFormat,
                            null, // surface
                            false, // encoder
                            new MediaCodecBlockModelHelper.ExtractorInputSlotListener.Builder()
                                    .setExtractor(mediaExtractor)
                                    .setLastBufferTimestampUs(LAST_BUFFER_TIMESTAMP_US)
                                    .setObtainBlockForEachBuffer(mObtainBlockForEachBuffer)
                                    .setTimestampQueue(inputTimestampList)
                                    .setSendEosSeparately(mSendEosSeparately)
                                    .build(),
                            new MediaCodecBlockModelHelper.DummyOutputSlotListener(
                                    false /* graphic */, outputTimestampList));
            if (result == MediaCodecBlockModelHelper.Result.SUCCESS) {
                StringBuilder msg = new StringBuilder();
                boolean isOk = TestUtils.isPtsStrictlyIncreasing(
                        new ArrayList<Long>(outputTimestampList), Long.MIN_VALUE, msg);
                assertTrue(msg.toString(), isOk);
            }
            return result;
        } catch (IOException e) {
            throw new RuntimeException("error reading input resource", e);
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            if (mediaCodec != null) {
                mediaCodec.stop();
                mediaCodec.release();
            }
            if (mediaExtractor != null) {
                mediaExtractor.release();
            }
        }
    }
}
