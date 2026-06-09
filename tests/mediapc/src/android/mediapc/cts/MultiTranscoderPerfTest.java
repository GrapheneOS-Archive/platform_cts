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

import static android.mediav2.common.cts.CodecTestBase.codecFilter;
import static android.mediav2.common.cts.CodecTestBase.codecPrefix;
import static android.mediav2.common.cts.CodecTestBase.mediaTypePrefix;

import static org.junit.Assert.assertTrue;

import android.media.MediaFormat;
import android.mediapc.cts.common.AutoConstants;
import android.mediapc.cts.common.CodecMetrics;
import android.mediapc.cts.common.PerformanceClassEvaluator;
import android.mediapc.cts.common.PerformanceClassTestRule;
import android.mediapc.cts.common.Preconditions;
import android.mediapc.cts.common.Requirements;
import android.mediapc.cts.common.Requirements.ConcurrentHDRTranscodingSessionsRequirement;
import android.mediapc.cts.common.Requirements.ConcurrentVideoTranscodingSessionsRequirement;
import android.mediapc.cts.common.Requirements.VideoTranscodingInstancesRequirement;
import android.mediapc.cts.common.Utils;
import android.mediav2.common.cts.CodecTestBase;
import android.util.Pair;
import android.view.Surface;

import androidx.test.filters.LargeTest;
import androidx.test.rule.ActivityTestRule;

import com.android.compatibility.common.util.CddTest;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * The following test class validates the maximum number of concurrent Transcode sessions that
 * it can support by the (mediaType, decoder - mediaType, encoder) pair calculated via the
 * CodecCapabilities.getMaxSupportedInstances() and
 * VideoCapabilities.getSupportedPerformancePoints() methods. If maximum instances is odd, create
 * one additional decoder which decodes to surface and render. Also ensures that all the supported
 * sessions succeed in transcoding/decoding with meeting the expected frame rate.
 */
@RunWith(Parameterized.class)
public class MultiTranscoderPerfTest extends MultiCodecPerfTestBase {
    private static final String LOG_TAG = MultiTranscoderPerfTest.class.getSimpleName();

    private final Pair<String, String> mDecoderPair;
    private final Pair<String, String> mEncoderPair;

    @Rule(order = 1)
    public final PerformanceClassTestRule pcRule =
            PerformanceClassTestRule.with(Preconditions.BASELINE);

    @Rule(order = 2)
    public ActivityTestRule<TestActivity> mActivityRule =
            new ActivityTestRule<>(TestActivity.class);

    public MultiTranscoderPerfTest(Pair<String, String> decoderPair,
            Pair<String, String> encoderPair, boolean isAsync) {
        super(null, null, isAsync);
        mDecoderPair = decoderPair;
        mEncoderPair = encoderPair;
    }

    // Parameters {0}_{1}_{2} -- Pair(MediaType DecoderName)_Pair(MediaType EncoderName)_isAsync
    @Parameterized.Parameters(name = "{index}_{0}_{1}_{2}")
    public static Collection<Object[]> inputParams() {
        // Prepares the params list with the supported Hardware decoders/encoders in the device
        final List<Object[]> argsList = new ArrayList<>();
        ArrayList<Pair<String, String>> mediaTypeTypeDecoderPairs = new ArrayList<>();
        ArrayList<Pair<String, String>> mediaTypeTypeEncoderPairs = new ArrayList<>();
        for (String mediaType : mMediaTypeList) {
            if (mediaTypePrefix != null && !mediaType.startsWith(mediaTypePrefix)) {
                continue;
            }
            ArrayList<String> listOfDecoders = getHardwareCodecsForMediaTypes(mediaType, false);
            for (String decoder : listOfDecoders) {
                mediaTypeTypeDecoderPairs.add(MediaTypeCodecPair.create(mediaType, decoder));
            }
            ArrayList<String> listOfEncoders = getHardwareCodecsForMediaTypes(mediaType, true);
            for (String encoder : listOfEncoders) {
                if ((codecPrefix != null && !encoder.startsWith(codecPrefix))
                        || (codecFilter != null && !codecFilter.matcher(encoder).matches())) {
                    continue;
                }
                mediaTypeTypeEncoderPairs.add(MediaTypeCodecPair.create(mediaType, encoder));
            }
        }
        for (Pair<String, String> mediaTypeDecoderPair : mediaTypeTypeDecoderPairs) {
            for (Pair<String, String> mediaTypeEncoderPair : mediaTypeTypeEncoderPairs) {
                for (boolean isAsync : boolStates) {
                    argsList.add(new Object[]{mediaTypeDecoderPair, mediaTypeEncoderPair, isAsync});
                }
            }
        }
        return argsList;
    }

    /**
     * This test calculates and validates the number of concurrent 720p Transcode sessions that it
     * can support based on the Media Performance Class (e.g., 2 instances for MPC 10, 4 instances
     * for MPC 20 and 6 instances for MPC 30 and above). Creates maxInstances / 2 Transcode
     * sessions. If maximum instances is odd, creates one additional decoder which decodes to
     * surface and render. And ensures that all the supported sessions succeed in
     * transcoding/decoding with meeting the expected frame rate.
     */
    @LargeTest
    @Test(timeout = CodecTestBase.PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @CddTest(requirements = {"2.2.7.1/5.1/H-1-5", "2.2.7.1/5.1/H-1-6"})
    public void test720p() throws Exception {
        Utils.assumeMpcIfDeclaredIsAnyOf(
                AutoConstants.MPC_10,
                AutoConstants.MPC_20,
                AutoConstants.MPC_30,
                AutoConstants.MPC_31);

        boolean hasVP9 = mDecoderPair.first.equals(MediaFormat.MIMETYPE_VIDEO_VP9)
                || mEncoderPair.first.equals(MediaFormat.MIMETYPE_VIDEO_VP9);
        int requiredMinInstances = getRequiredMinConcurrentInstances720p(hasVP9);
        testCodec(m720pTestFiles, 720, 1280, requiredMinInstances, false);
    }

    /**
     * This test calculates the validates number of concurrent 1080p Transcode sessions that
     * it can support by the (mediaType, decoder - mediaType, encoder) pairs. Creates
     * maxInstances / 2 Transcode sessions. If maximum instances is odd, creates one additional
     * decoder which decodes to surface and render. And ensures that all the supported sessions
     * succeed in transcoding/decoding with meeting the expected frame rate.
     */
    @LargeTest
    @Test(timeout = CodecTestBase.PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @CddTest(requirements = {"2.2.7.1/5.1/H-1-5", "2.2.7.1/5.1/H-1-6"})
    public void test1080p() throws Exception {
        Utils.assumeMpcIfDeclaredIsAnyOf(AutoConstants.MPC_33);
        testCodec(m1080pTestFiles, 1080, 1920, REQUIRED_MIN_CONCURRENT_INSTANCES, false);
    }

    /**
     * This test calculates the validates number of concurrent 4k Transcode sessions that
     * it can support by the (mediaType, decoder - mediaType, encoder) pairs. Creates
     * maxInstances / 2 Transcode sessions. If maximum instances is odd, creates one additional
     * decoder which decodes to surface and render. And ensures that all the supported sessions
     * succeed in transcoding/decoding with meeting the expected frame rate.
     */
    @LargeTest
    @Test(timeout = CodecTestBase.PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @CddTest(requirements = {"2.2.7.1/5.1/H-1-5", "2.2.7.1/5.1/H-1-6"})
    public void test4k() throws Exception {
        Utils.assumeMpcIfDeclaredIsAtLeast(AutoConstants.MPC_34);
        testCodec(m2160pPc14TestFiles, 2160, 3840, REQUIRED_MIN_CONCURRENT_INSTANCES, false);
    }

    /**
     * This test calculates the validates number of concurrent 4k HBD Transcode sessions that
     * it can support by the (mediaType, decoder - mediaType, encoder) pairs. Creates
     * maxInstances / 2 Transcode sessions. If maximum instances is odd, creates one additional
     * decoder which decodes to surface and render. And ensures that all the supported sessions
     * succeed in transcoding/decoding with meeting the expected frame rate.
     */
    @LargeTest
    @Test(timeout = CodecTestBase.PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @CddTest(requirements = {"2.2.7.1/5.1/H-1-19"})
    public void test4kHbd() throws Exception {
        Utils.assumeMpcIfDeclaredIsAtLeast(AutoConstants.MPC_34);
        Assume.assumeFalse("Skip HBD tests for avc",
                mDecoderPair.first.equals(MediaFormat.MIMETYPE_VIDEO_AVC)
                        || mEncoderPair.first.equals(MediaFormat.MIMETYPE_VIDEO_AVC));
        testCodec(m2160pPc1410bitTestFiles, 2160, 3840, 3, true);
    }

    private void testCodec(Map<String, String> testFiles, int height, int width,
            int requiredMinInstances, boolean useHighBitDepth) throws Exception {
        mTestFiles = testFiles;
        ArrayList<Pair<String, String>> mediaTypeCodecPairs = new ArrayList<>();
        mediaTypeCodecPairs.add(mDecoderPair);
        mediaTypeCodecPairs.add(mEncoderPair);
        int maxInstances =
                checkAndGetMaxSupportedInstancesForCodecCombinations(height, width,
                        mediaTypeCodecPairs, false, requiredMinInstances);
        double achievedFrameRate = 0.0;
        double frameDropsPerSec = 0.0;
        if (false) {
            // if we had a reason not to even try running the tests, we would report 0s.
            achievedFrameRate = 0.0;
            maxInstances = 0;
        } else if (maxInstances >= requiredMinInstances) {
            List<Transcode> transcodeList = new ArrayList<>();
            boolean isTaskCancelled = false;
            if (height > 1080) {
                String testFiles1080p = m1080pTestFiles.get(mDecoderPair.first);
                for (int i = 0; i < (maxInstances / 2) - 1; i++) {
                    transcodeList.add(
                            new Transcode(mEncoderPair.first, testFiles1080p, mDecoderPair.second,
                                    mEncoderPair.second, mIsAsync, useHighBitDepth));
                }
                transcodeList.add(
                        new Transcode(mEncoderPair.first, mTestFiles.get(mDecoderPair.first),
                                mDecoderPair.second, mEncoderPair.second, mIsAsync,
                                useHighBitDepth));
            } else {
                for (int i = 0; i < maxInstances / 2; i++) {
                    transcodeList.add(
                            new Transcode(mEncoderPair.first, mTestFiles.get(mDecoderPair.first),
                                    mDecoderPair.second, mEncoderPair.second, mIsAsync,
                                    useHighBitDepth));
                }
            }
            List<Future<CodecMetrics>> decodeResultList = null;
            Collection<Callable<CodecMetrics>> allTasks = new ArrayList<>();
            if (maxInstances % 2 == 1) {
                List<Decode> decodeList = new ArrayList<>();
                mActivityRule.getActivity().waitTillSurfaceIsCreated();
                Surface surface = mActivityRule.getActivity().getSurface();
                assertTrue("Surface created is null.", surface != null);
                assertTrue("Surface created is invalid.", surface.isValid());
                mActivityRule.getActivity().setScreenParams(width, height, true);
                decodeList.add(new Decode(mDecoderPair.first,
                        mTestFiles.get(mDecoderPair.first), mDecoderPair.second, surface,
                        mIsAsync));
                allTasks.addAll(decodeList);
            }
            allTasks.addAll(transcodeList);
            List<Future<CodecMetrics>> combinedResultList = null;
            try (ExecutorService pool =
                    Executors.newFixedThreadPool((maxInstances + 1) / 2)) {
                combinedResultList = pool.invokeAll(allTasks, 60, TimeUnit.SECONDS);
                for (Future<CodecMetrics> result : combinedResultList) {
                    if (result.isCancelled()) {
                        isTaskCancelled = true;
                    }
                    Double fps = result.get().fps();
                    if (fps < 0) {
                        achievedFrameRate = -1;
                    } else if (achievedFrameRate >= 0) {
                        achievedFrameRate += fps;
                    }
                    frameDropsPerSec += result.get().fdps();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                isTaskCancelled = true;
            }
            if (isTaskCancelled) {
                achievedFrameRate = 0.0;
                frameDropsPerSec = 0.0;
            }
        }

        // map errors to '0 fps'
        if (achievedFrameRate < 0) {
            achievedFrameRate = 0;
        }

        PerformanceClassEvaluator pce = pcRule.getPerformanceClassEvaluator();
        VideoTranscodingInstancesRequirement r5_1__H_1_5;
        ConcurrentVideoTranscodingSessionsRequirement r5_1__H_1_6;
        ConcurrentHDRTranscodingSessionsRequirement r5_1__H_1_19;
        if (height > 1080) {
            if (useHighBitDepth) {
                r5_1__H_1_19 = Requirements.addR5_1__H_1_19().to(pce);
                r5_1__H_1_19.setConcurrentFps(achievedFrameRate);
                r5_1__H_1_19.setFrameDropsPerSec(frameDropsPerSec);
            } else {
                r5_1__H_1_5 = Requirements.addR5_1__H_1_5().withConfig4K().to(pce);
                r5_1__H_1_6 = Requirements.addR5_1__H_1_6().withConfig4K().to(pce);
                r5_1__H_1_5.setConcurrentSessions(maxInstances);
                r5_1__H_1_6.setConcurrentFps(achievedFrameRate);
                r5_1__H_1_6.setFrameDropsPerSec(frameDropsPerSec);
            }
        } else if (height == 1080) {
            r5_1__H_1_5 = Requirements.addR5_1__H_1_5().withConfig1080P().to(pce);
            r5_1__H_1_6 = Requirements.addR5_1__H_1_6().withConfig1080P().to(pce);
            r5_1__H_1_5.setConcurrentSessions(maxInstances);
            r5_1__H_1_6.setConcurrentFps(achievedFrameRate);
            r5_1__H_1_6.setFrameDropsPerSec(frameDropsPerSec);
        } else {

            if (isMPCCodec(mDecoderPair.first, mEncoderPair.first)) {
                if (isRCodec(mDecoderPair.first, mEncoderPair.first)) {
                    r5_1__H_1_5 = Requirements.addR5_1__H_1_5().withConfig720P().to(pce);
                    r5_1__H_1_6 = Requirements.addR5_1__H_1_6().withConfig720P().to(pce);
                } else if (isVP9Codec(mDecoderPair.first, mEncoderPair.first)) {
                    r5_1__H_1_5 = Requirements.addR5_1__H_1_5().withConfig720P()
                            .withVariantVP9().to(pce);
                    r5_1__H_1_6 = Requirements.addR5_1__H_1_6().withConfig720P()
                            .withVariantVP9().to(pce);
                } else {
                    r5_1__H_1_5 = Requirements.addR5_1__H_1_5().withConfig720P()
                            .withVariantAV1().to(pce);
                    r5_1__H_1_6 = Requirements.addR5_1__H_1_6().withConfig720P()
                            .withVariantAV1().to(pce);
                }
                r5_1__H_1_5.setConcurrentSessions(maxInstances);
                r5_1__H_1_6.setConcurrentFps(achievedFrameRate);
                r5_1__H_1_6.setFrameDropsPerSec(frameDropsPerSec);
            }
        }
    }
}
