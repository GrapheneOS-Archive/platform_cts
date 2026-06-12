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

package android.mediapc.cts;

import android.media.MediaCodecInfo;
import android.mediapc.cts.common.AutoConstants;
import android.mediapc.cts.common.PerformanceClassEvaluator;
import android.mediapc.cts.common.PerformanceClassTestRule;
import android.mediapc.cts.common.PreconditionType;
import android.mediapc.cts.common.Preconditions;
import android.mediapc.cts.common.Requirements;
import android.mediapc.cts.common.Requirements.AdaptivePlaybackFrameDropRequirement;
import android.mediapc.cts.common.Requires;
import android.mediapc.cts.common.Utils;
import android.mediav2.common.cts.CodecTestBase;

import androidx.test.filters.LargeTest;

import com.android.compatibility.common.util.CddTest;

import com.google.testing.junit.testparameterinjector.TestParameter;
import com.google.testing.junit.testparameterinjector.TestParameterInjector;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The following test class validates the frame drops of AdaptivePlayback for the hardware decoders
 * under the load condition (Transcode + Audio Playback).
 */
@RunWith(TestParameterInjector.class)
public class AdaptivePlaybackFrameDropTest extends FrameDropTestBase {
    private static final String LOG_TAG = AdaptivePlaybackFrameDropTest.class.getSimpleName();

    @Rule(order = 1)
    public final PerformanceClassTestRule pcRule =
            PerformanceClassTestRule.with(
                    Preconditions.BASELINE, REQUIRES_AAC_DECODER, AVC_PRE_CONDITIONS);

    public AdaptivePlaybackFrameDropTest() {}

    public static class Params1080p30Provider extends DecoderConfigProvider {
        public Params1080p30Provider() {
            super(
                    1920,
                    1080,
                    30,
                    new String[] {MediaCodecInfo.CodecCapabilities.FEATURE_AdaptivePlayback});
        }
    }

    public static class Params1080p60Provider extends DecoderConfigProvider {
        public Params1080p60Provider() {
            super(
                    1920,
                    1080,
                    60,
                    new String[] {MediaCodecInfo.CodecCapabilities.FEATURE_AdaptivePlayback});
        }
    }

    public static class Params4k60Provider extends DecoderConfigProvider {
        public Params4k60Provider() {
            super(
                    3840,
                    2160,
                    60,
                    new String[] {MediaCodecInfo.CodecCapabilities.FEATURE_AdaptivePlayback});
        }
    }

    private int testAdaptivePlaybackFrameDrop(
            int frameRate, String[] testFiles, DecoderConfig config) throws Exception {
        PlaybackFrameDrop playbackFrameDrop =
                new PlaybackFrameDrop(
                        config.mediaType(),
                        config.decoderName(),
                        testFiles,
                        mSurface,
                        frameRate,
                        config.isAsync());

        return playbackFrameDrop.getFrameDropCount();
    }

    /**
     * This test validates that the Adaptive Playback of 1920x1080 and 960x540 resolution assets of
     * 3 seconds duration each at 30 fps for MPC 10, 20, and 30, playing alternatively, for at least
     * 30 seconds worth of frames or for 31 seconds of elapsed time, must not drop more than 3
     * frames for MPC 10, 20 and 30.
     */
    @LargeTest
    @Test(timeout = CodecTestBase.PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @CddTest(requirements = {"2.2.7.1/5.3/H-1-2"})
    @Requires(PreconditionType.REQUIRES_1080P_30_DECODER)
    public void test30Fps(
            @TestParameter(valuesProvider = Params1080p30Provider.class) DecoderConfig config)
            throws Exception {
        if (config.isUnsupported()) {
            throw new IllegalStateException(
                    "Test run with UNSUPPORTED config but made it past preconditions.");
        }
        Utils.assumeMpcIfDeclaredIsAnyOf(
                AutoConstants.MPC_10, AutoConstants.MPC_20, AutoConstants.MPC_30);
        int frameRate = 30;

        PerformanceClassEvaluator pce = pcRule.getPerformanceClassEvaluator();
        AdaptivePlaybackFrameDropRequirement r5_3__H_1_2_R =
                Requirements.addR5_3__H_1_2().withConfig1080P30Fps().to(pce);

        String[] testFiles =
                new String[] {
                    m1080p30FpsTestFiles.get(config.mediaType()),
                    m540p30FpsTestFiles.get(config.mediaType())
                };
        int framesDropped = testAdaptivePlaybackFrameDrop(frameRate, testFiles, config);

        r5_3__H_1_2_R.setFrameDropsPer30Sec(framesDropped);
    }

    /**
     * This test validates that the Adaptive Playback of 1920x1080 and 960x540 resolution assets of
     * 3 seconds duration each at 60 fps for S or T perf class, playing alternatively, for at least
     * 30 seconds worth of frames or for 31 seconds of elapsed time, must not drop more than 6
     * frames for S perf class / 3 frames for T perf class .
     */
    @LargeTest
    @Test(timeout = CodecTestBase.PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @CddTest(requirements = {"2.2.7.1/5.3/H-1-2"})
    @Requires(PreconditionType.REQUIRES_1080P_60_DECODER)
    public void test60Fps(
            @TestParameter(valuesProvider = Params1080p60Provider.class) DecoderConfig config)
            throws Exception {
        if (config.isUnsupported()) {
            throw new IllegalStateException(
                    "Test run with UNSUPPORTED config but made it past preconditions.");
        }
        Utils.assumeMpcIfDeclaredIsAnyOf(AutoConstants.MPC_31, AutoConstants.MPC_33);
        int frameRate = 60;

        PerformanceClassEvaluator pce = pcRule.getPerformanceClassEvaluator();
        AdaptivePlaybackFrameDropRequirement r5_3__H_1_2_ST =
                Requirements.addR5_3__H_1_2().withConfig1080P60Fps().to(pce);

        String[] testFiles =
                new String[] {
                    m1080p60FpsTestFiles.get(config.mediaType()),
                    m540p60FpsTestFiles.get(config.mediaType())
                };
        int framesDropped = testAdaptivePlaybackFrameDrop(frameRate, testFiles, config);

        r5_3__H_1_2_ST.setFrameDropsPer30Sec(framesDropped);
    }

    /**
     * This test validates that the Adaptive Playback of 3840x2160 and 1920x1080 resolution assets
     * of 3 seconds duration each at 60 fps for U perf class, playing alternatively, for at least 30
     * seconds worth of frames or for 31 seconds of elapsed time, must not drop more than 3 frames
     * for U perf class .
     */
    @LargeTest
    @Test(timeout = CodecTestBase.PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @CddTest(requirements = {"2.2.7.1/5.3/H-1-2"})
    @Requires(PreconditionType.REQUIRES_4K_60_DECODER)
    public void test4k(
            @TestParameter(valuesProvider = Params4k60Provider.class) DecoderConfig config)
            throws Exception {
        if (config.isUnsupported()) {
            throw new IllegalStateException(
                    "Test run with UNSUPPORTED config but made it past preconditions.");
        }
        Utils.assumeMpcIfDeclaredIsAtLeast(AutoConstants.MPC_34);
        int frameRate = 60;

        PerformanceClassEvaluator pce = pcRule.getPerformanceClassEvaluator();
        AdaptivePlaybackFrameDropRequirement r5_3__H_1_2_U =
                Requirements.addR5_3__H_1_2().withConfig4K60Fps().to(pce);

        String[] testFiles =
                new String[] {
                    m2160p60FpsTestFiles.get(config.mediaType()),
                    m1080p60FpsTestFiles.get(config.mediaType())
                };
        int framesDropped = testAdaptivePlaybackFrameDrop(frameRate, testFiles, config);

        r5_3__H_1_2_U.setFrameDropsPer30Sec(framesDropped);
    }
}
