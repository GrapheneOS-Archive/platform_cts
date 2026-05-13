/*
 * Copyright (C) 2021 The Android Open Source Project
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

package android.mediav2.cts;

import static android.media.audio.Flags.iamfDefinitionsApi;
import static android.media.codec.Flags.apvSupport;
import static android.media.codec.Flags.vvcSupport;
import static android.mediav2.common.cts.CodecTestBase.SupportClass.CODEC_ALL;
import static android.mediav2.common.cts.CodecTestBase.SupportClass.CODEC_OPTIONAL;
import static android.mediav2.cts.DolbyVisionDecoderParamPreparer.getDvTestParams;

import static com.android.media.extractor.flags.Flags.extractorMp4EnableApv;
import static com.android.media.extractor.flags.Flags.extractorMp4EnableIamf;
import static com.android.media.extractor.flags.Flags.extractorMp4EnableVvc;

import static org.junit.Assert.fail;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.mediav2.common.cts.CodecDecoderTestBase;
import android.mediav2.common.cts.OutputManager;

import androidx.test.filters.LargeTest;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.MediaUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * Test decoders response during playback pause. The pause is emulated by stalling the
 * enqueueInput() call for a short duration during running state.
 */
@RunWith(Parameterized.class)
public class CodecDecoderPauseTest extends CodecDecoderTestBase {
    private static final String LOG_TAG = CodecDecoderPauseTest.class.getSimpleName();
    private static final long PAUSE_TIME_MS = 10000;
    private static final int NUM_FRAMES = 8;
    private static final String MEDIA_DIR = WorkDir.getMediaDirString();

    private final SupportClass mSupportRequirements;

    public CodecDecoderPauseTest(String decoder, String mediaType, String srcFile,
            SupportClass supportRequirements, String allTestParams) {
        super(decoder, mediaType, MEDIA_DIR + srcFile, allTestParams);
        mSupportRequirements = supportRequirements;
    }

    /**
     * Parameter Map:
     * 0: decoder
     * 1: mediaType
     */
    @Parameterized.Parameters(name = "{0}_{1}")
    public static Collection<Object[]> input() {
        final boolean isEncoder = false;
        final boolean needAudio = true;
        final boolean needVideo = true;
        // mediaType, test file, SupportClass
        final List<Object[]> exhaustiveArgsList = new ArrayList<>(Arrays.asList(new Object[][]{
                {MediaFormat.MIMETYPE_AUDIO_AAC, "bbb_2ch_48kHz_he_aac.mp4", CODEC_ALL},
                {MediaFormat.MIMETYPE_VIDEO_AVC, "bbb_cif_avc_delay16.mp4", CODEC_ALL},
                {MediaFormat.MIMETYPE_VIDEO_H263, "bbb_176x144_128kbps_15fps_h263.3gp", CODEC_ALL},
                {MediaFormat.MIMETYPE_VIDEO_HEVC, "bbb_cif_hevc_delay15.mp4", CODEC_ALL},
                {MediaFormat.MIMETYPE_VIDEO_MPEG2, "bbb_640x360_512kbps_30fps_mpeg2_2b.mp4",
                        CODEC_ALL},
                {MediaFormat.MIMETYPE_VIDEO_MPEG4, "bbb_176x144_192kbps_15fps_mpeg4.mp4",
                        CODEC_ALL},
                {MediaFormat.MIMETYPE_VIDEO_VP8, "bbb_640x360_512kbps_30fps_vp8.webm", CODEC_ALL},
                {MediaFormat.MIMETYPE_VIDEO_VP9, "bbb_cif_768kbps_30fps_vp9.mkv", CODEC_ALL},
                {MediaFormat.MIMETYPE_VIDEO_AV1, "cosmat_520x390_24fps_768kbps_av1_10bit.mkv",
                        CODEC_ALL},
        }));
        if (BOARD_SDK_IS_AT_LEAST_202604) {
            exhaustiveArgsList.addAll(Arrays.asList(new Object[][]{
                {MediaFormat.MIMETYPE_AUDIO_AC3, "audio/ac3_510_48kHz_256.mp4", CODEC_OPTIONAL},
                {MediaFormat.MIMETYPE_AUDIO_AC4, "audio/ac4_510_48kHz_256.mp4", CODEC_OPTIONAL},
                {MediaFormat.MIMETYPE_AUDIO_EAC3, "audio/eac3_510_48kHz_256.mp4", CODEC_OPTIONAL},
            }));
        }
        if (IS_AT_LEAST_B) {
            if (apvSupport() && extractorMp4EnableApv()) {
                exhaustiveArgsList.addAll(Arrays.asList(new Object[][] {
                    {MediaFormat.MIMETYPE_VIDEO_APV, "pattern_640x480_30fps_16mbps_apv_10bit.mp4",
                            CODEC_OPTIONAL},
                }));
            }
        }
        if (IS_AFTER_B) {
            if (vvcSupport() && extractorMp4EnableVvc()) {
                exhaustiveArgsList.addAll(Arrays.asList(new Object[][] {
                    {MediaFormat.MIMETYPE_VIDEO_VVC, "bbb_640x360_600kbps_24fps_vvc.mp4",
                            CODEC_OPTIONAL},
                }));
            }
        }

        // iamf
        if (IS_AT_LEAST_C) {
            boolean isRequired = MediaUtils.isIamfRequired();
            exhaustiveArgsList.add(new Object[] {MediaFormat.MIMETYPE_AUDIO_IAMF,
                    "audio/7_1_4_Opus_no_video.mp4",
                    isRequired ? CODEC_ALL : CODEC_OPTIONAL});
        } else if (IS_B) {
            if (iamfDefinitionsApi() && extractorMp4EnableIamf()) {
                exhaustiveArgsList.add(new Object[] {MediaFormat.MIMETYPE_AUDIO_IAMF,
                        "audio/7_1_4_Opus_no_video.mp4",
                        CODEC_OPTIONAL});
            }
        }

        exhaustiveArgsList.addAll(getDvTestParams(CodecDecoderPauseTest.class));
        return prepareParamList(exhaustiveArgsList, isEncoder, needAudio, needVideo, false);
    }

    /**
     * Test decoder by stalling enqueueInput() call for short duration during running state. The
     * output during normal run and the output during paused run are expected to be same.
     */
    @ApiTest(apis = {"android.media.MediaCodec.Callback#onInputBufferAvailable",
            "android.media.MediaCodec#queueInputBuffer",
            "android.media.MediaCodec.Callback#onOutputBufferAvailable",
            "android.media.MediaCodec#dequeueOutputBuffer",
            "android.media.MediaCodec#releaseOutputBuffer"})
    @LargeTest
    @Test(timeout = PER_TEST_TIMEOUT_LARGE_TEST_MS)
    public void testPause() throws IOException, InterruptedException {
        ArrayList<MediaFormat> formats = new ArrayList<>();
        formats.add(setUpSource(mTestFile));
        mExtractor.release();
        checkFormatSupport(mCodecName, mMediaType, false, formats, null, mSupportRequirements);
        final boolean isAsync = true;
        MediaFormat format = setUpSource(mTestFile);
        {
            mCodec = MediaCodec.createByCodecName(mCodecName);
            mSaveToMem = true;
            boolean[] boolStates = {false, true};
            OutputManager ref = new OutputManager();
            OutputManager test = new OutputManager(ref.getSharedErrorLogs());
            for (boolean enablePause : boolStates) {
                mExtractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                configureCodec(format, isAsync, false, false);
                mOutputBuff = enablePause ? test : ref;
                mOutputBuff.reset();
                mCodec.start();
                if (enablePause) {
                    doWork(NUM_FRAMES);
                    Thread.sleep(PAUSE_TIME_MS);
                }
                doWork(Integer.MAX_VALUE);
                queueEOS();
                waitForAllOutputs();
                mCodec.reset();
                if (enablePause && !ref.equals(test)) {
                    fail("Output received in paused run does not match with output received in "
                            + "normal run \n" + mTestConfig + mTestEnv + test.getErrMsg());
                }
            }
            mCodec.release();
        }
        mExtractor.release();
    }
}
