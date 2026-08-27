/*
 * Copyright (C) 2024 The Android Open Source Project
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

import static android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface;
import static android.media.codec.Flags.FLAG_DYNAMIC_OPERATING_MODE_SWITCH;
import static android.mediav2.common.cts.CodecDecoderTestBase.APBTestInputData;
import static android.mediav2.common.cts.CodecDecoderTestBase.prepareInputList;
import static android.mediav2.cts.AdaptivePlaybackTest.getSupportedFiles;
import static android.mediav2.cts.CodecResourceUtils.CodecState;
import static android.mediav2.cts.CodecResourceUtils.LHS_RESOURCE_GE;
import static android.mediav2.cts.CodecResourceUtils.RESOURCE_EQ;
import static android.mediav2.cts.CodecResourceUtils.RHS_RESOURCE_GE;
import static android.mediav2.cts.CodecResourceUtils.compareResources;
import static android.mediav2.cts.CodecResourceUtils.computeConsumption;
import static android.mediav2.cts.CodecResourceUtils.getCodecRequiredResources;
import static android.mediav2.cts.CodecResourceUtils.getCurrentGlobalCodecResources;
import static android.mediav2.cts.CodecResourceUtils.validateGetCodecResources;
import static android.mediav2.cts.DolbyVisionDecoderParamPreparer.getDvTestParams;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecInfo.VideoCapabilities.PerformancePoint;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.mediav2.common.cts.CodecAsyncHandler;
import android.mediav2.common.cts.CodecDecoderTestBase;
import android.mediav2.common.cts.CodecDynamicTestActivity;
import android.mediav2.common.cts.CodecTestBase;
import android.mediav2.common.cts.OutputManager;
import android.os.Build;
import android.os.Bundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;
import android.util.Pair;
import android.util.Range;
import android.util.Size;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.filters.LargeTest;
import androidx.test.filters.SdkSuppress;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.VsrTest;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Helper class for running mediacodec in asynchronous mode with resource tracking enabled. All
 * mediacodec callback events are registered in this object so that the client can take
 * appropriate action as desired.
 */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
class CodecAsyncHandlerResource extends CodecAsyncHandler {
    private boolean mResourceChangeCbReceived;
    private int mResourceChangeCbCount;

    public CodecAsyncHandlerResource() {
        super();
        mResourceChangeCbReceived = false;
        mResourceChangeCbCount = 0;
    }

    @Override
    public void resetContext() {
        super.resetContext();
        mResourceChangeCbReceived = false;
        mResourceChangeCbCount = 0;
    }

    @Override
    public void onRequiredResourcesChanged(@NonNull MediaCodec codec) {
        mLock.lock();
        try {
            mResourceChangeCbReceived = true;
            mResourceChangeCbCount++;
            mCondition.signalAll();
        } finally {
            mLock.unlock();
        }
    }

    public boolean hasRequiredResourceChangeCbReceived() {
        return mResourceChangeCbReceived;
    }

    public int getResourceChangeCbCount() {
        return mResourceChangeCbCount;
    }

    public void waitOnResourceChange(int currResourceChangeCbCount) throws InterruptedException {
        long totalWaitNs = TimeUnit.MICROSECONDS.toNanos(
                CodecTestBase.Q_DEQ_TIMEOUT_US * CodecTestBase.RETRY_LIMIT);
        mLock.lock();
        try {
            long deadline = System.nanoTime() + totalWaitNs;
            while (!mSignalledError && mResourceChangeCbCount <= currResourceChangeCbCount) {
                long remainingNs = deadline - System.nanoTime();
                if (remainingNs <= 0) break;
                mCondition.awaitNanos(remainingNs);
            }
        } finally {
            mLock.unlock();
        }
    }

    public void waitForDetailedErrDiagnostic() throws InterruptedException {
        long totalWaitNs = TimeUnit.MICROSECONDS.toNanos(
                CodecTestBase.Q_DEQ_TIMEOUT_US * CodecTestBase.RETRY_LIMIT);
        mLock.lock();
        try {
            long deadline = System.nanoTime() + totalWaitNs;
            while (!mSignalledError) {
                long remainingNs = deadline - System.nanoTime();
                if (remainingNs <= 0) break;
                mCondition.awaitNanos(remainingNs);
            }
        } finally {
            mLock.unlock();
        }
    }
}

/**
 * This class comprises of tests that validate codec resource availability apis for video decoders
 */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
@RunWith(Parameterized.class)
public class VideoDecoderAvailabilityTest extends CodecDecoderTestBase {
    private static final String LOG_TAG = VideoDecoderAvailabilityTest.class.getSimpleName();
    private static final String MEDIA_DIR = WorkDir.getMediaDirString();
    // Minimum threshold for resource consumption of a codec for a given performance point.
    // The test expects the resource consumption to be at least this value.
    static final int MIN_UTILIZATION_THRESHOLD = 60;
    private static List<CodecResource> GLOBAL_AVBL_RESOURCES;
    private static final HashMap<String, List<String>> ASSETS = new HashMap<>();
    private static final HashMap<String, APBTestInputData> DECODABLE_BUNDLE_CACHE = new HashMap<>();

    static {
        ASSETS.put(MediaFormat.MIMETYPE_VIDEO_HEVC,
                List.of("bbb_7680x4320_30fps_crf32_2s_hevc.mp4",
                        "bbb_3840x2160_30fps_crf32_2s_hevc.mp4",
                        "bbb_1920x1080_30fps_crf32_2s_hevc.mp4",
                        "bbb_1280x720_30fps_crf32_2s_hevc.mp4",
                        "bbb_720x480_30fps_crf32_2s_hevc.mp4"));
        ASSETS.put(MediaFormat.MIMETYPE_VIDEO_AV1,
                List.of("bbb_7680x4320_30fps_crf38_2s_av1.mp4",
                        "bbb_3840x2160_30fps_crf38_2s_av1.mp4",
                        "bbb_1920x1080_30fps_crf38_2s_av1.mp4",
                        "bbb_1280x720_30fps_crf38_2s_av1.mp4",
                        "bbb_720x480_30fps_crf38_2s_av1.mp4"));
        ASSETS.put(MediaFormat.MIMETYPE_VIDEO_VP9,
                List.of("bbb_7680x4320_30fps_crf38_2s_vp9.mkv",
                        "bbb_3840x2160_30fps_crf38_2s_vp9.mkv",
                        "bbb_1920x1080_30fps_crf38_2s_vp9.mkv",
                        "bbb_1280x720_30fps_crf38_2s_vp9.mkv",
                        "bbb_720x480_30fps_crf38_2s_vp9.mkv"));
        ASSETS.put(MediaFormat.MIMETYPE_VIDEO_AVC,
                List.of("bbb_7680x4320_30fps_crf32_2s_avc.mp4",
                        "bbb_3840x2160_30fps_crf32_2s_avc.mp4",
                        "bbb_1920x1080_30fps_crf32_2s_avc.mp4",
                        "bbb_1280x720_30fps_crf32_2s_avc.mp4",
                        "bbb_720x480_30fps_crf32_2s_avc.mp4"));
        ASSETS.put(MediaFormat.MIMETYPE_VIDEO_VP8,
                List.of("bbb_7680x4320_30fps_crf32_2s_vp8.mkv",
                        "bbb_3840x2160_30fps_crf32_2s_vp8.mkv",
                        "bbb_1920x1080_30fps_crf32_2s_vp8.mkv",
                        "bbb_1280x720_30fps_crf32_2s_vp8.mkv",
                        "bbb_720x480_30fps_crf32_2s_vp8.mkv"));
    }

    private final String[] mSrcFiles;

    private CodecDynamicTestActivity mDynamicActivity;
    private final List<DecodeToSurfaceWrapper> mDecoderInstances = new ArrayList<>();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public ActivityScenarioRule<CodecDynamicTestActivity> mActivityRule =
            new ActivityScenarioRule<>(CodecDynamicTestActivity.class);

    @BeforeClass
    public static void setUpDeviceForTest() {
        setWallpaperToSolidColor();
    }

    @AfterClass
    public static void tearDownTestSettings() {
        setWallpaperToSystemDefault();
    }

    @Before
    public void setUp() {
        Assume.assumeTrue("Skipping! Requires devices with board_first_sdk >= 202504",
                BOARD_FIRST_SDK_IS_AT_LEAST_202504);
        GLOBAL_AVBL_RESOURCES = getCurrentGlobalCodecResources();
    }

    @After
    public void tearDown() {
        for (DecodeToSurfaceWrapper instance : mDecoderInstances) {
            instance.releaseInstance();
        }
        mDecoderInstances.clear();
        if (mDynamicActivity != null) {
            mDynamicActivity.clearSurfaces();
            mDynamicActivity.finish();
            mDynamicActivity = null;
        }
    }

    public VideoDecoderAvailabilityTest(String decoder, String mediaType, String[] srcFiles,
            String allTestParams) {
        super(decoder, mediaType, null, allTestParams);
        mSrcFiles = new String[srcFiles.length];
        for (int i = 0; i < srcFiles.length; i++) {
            mSrcFiles[i] = MEDIA_DIR + srcFiles[i];
        }
    }

    /**
     * Parameter Map:
     * 0: decoder
     * 1: mediaType
     */
    @Parameterized.Parameters(name = "{0}_{1}")
    public static Collection<Object[]> input() {
        final boolean isEncoder = false;
        final boolean needAudio = false;
        final boolean needVideo = true;
        // mediaType, testClip
        final List<Object[]> exhaustiveArgsList = new ArrayList<>(Arrays.asList(
                new Object[][]{
                        {MediaFormat.MIMETYPE_VIDEO_AVC, new String[]{
                                "bbb_800x640_768kbps_30fps_avc_2b.mp4",
                                "bbb_800x640_768kbps_30fps_avc_nob.mp4",
                                "bbb_1280x720_1mbps_30fps_avc_2b.mp4",
                                "bbb_640x360_512kbps_30fps_avc_nob.mp4",
                                "bbb_1280x720_1mbps_30fps_avc_nob.mp4",
                                "bbb_640x360_512kbps_30fps_avc_2b.mp4",
                                "bbb_1280x720_1mbps_30fps_avc_nob.mp4",
                                "bbb_640x360_512kbps_30fps_avc_nob.mp4",
                                "bbb_640x360_512kbps_30fps_avc_2b.mp4"}},
                        {MediaFormat.MIMETYPE_VIDEO_HEVC, new String[]{
                                "bbb_800x640_768kbps_30fps_hevc_2b.mp4",
                                "bbb_800x640_768kbps_30fps_hevc_nob.mp4",
                                "bbb_1280x720_1mbps_30fps_hevc_2b.mp4",
                                "bbb_640x360_512kbps_30fps_hevc_nob.mp4",
                                "bbb_1280x720_1mbps_30fps_hevc_nob.mp4",
                                "bbb_640x360_512kbps_30fps_hevc_2b.mp4",
                                "bbb_1280x720_1mbps_30fps_hevc_nob.mp4",
                                "bbb_640x360_512kbps_30fps_hevc_nob.mp4",
                                "bbb_640x360_512kbps_30fps_hevc_2b.mp4"}},
                        {MediaFormat.MIMETYPE_VIDEO_VP8, new String[]{
                                "bbb_800x640_768kbps_30fps_vp8.webm",
                                "bbb_1280x720_1mbps_30fps_vp8.webm",
                                "bbb_640x360_512kbps_30fps_vp8.webm"}},
                        {MediaFormat.MIMETYPE_VIDEO_VP9, new String[]{
                                "bbb_800x640_768kbps_30fps_vp9.webm",
                                "bbb_1280x720_1mbps_30fps_vp9.webm",
                                "bbb_640x360_512kbps_30fps_vp9.webm"}},
                        {MediaFormat.MIMETYPE_VIDEO_MPEG4, new String[]{
                                "bbb_128x96_64kbps_12fps_mpeg4.mp4",
                                "bbb_176x144_192kbps_15fps_mpeg4.mp4",
                                "bbb_128x96_64kbps_12fps_mpeg4.mp4"}},
                        {MediaFormat.MIMETYPE_VIDEO_AV1, new String[]{
                                "bbb_800x640_768kbps_30fps_av1.webm",
                                "bbb_1280x720_1mbps_30fps_av1.webm",
                                "bbb_640x360_512kbps_30fps_av1.webm"}},
                        {MediaFormat.MIMETYPE_VIDEO_MPEG2, new String[]{
                                "bbb_800x640_768kbps_30fps_mpeg2_2b.mp4",
                                "bbb_800x640_768kbps_30fps_mpeg2_nob.mp4",
                                "bbb_1280x720_1mbps_30fps_mpeg2_2b.mp4",
                                "bbb_640x360_512kbps_30fps_mpeg2_nob.mp4",
                                "bbb_1280x720_1mbps_30fps_mpeg2_nob.mp4",
                                "bbb_640x360_512kbps_30fps_mpeg2_2b.mp4",
                                "bbb_1280x720_1mbps_30fps_mpeg2_nob.mp4",
                                "bbb_640x360_512kbps_30fps_mpeg2_nob.mp4",
                                "bbb_640x360_512kbps_30fps_mpeg2_2b.mp4"}},
                }));
        exhaustiveArgsList.addAll(getDvTestParams(VideoDecoderAvailabilityTest.class));
        return prepareParamList(exhaustiveArgsList, isEncoder, needAudio, needVideo, false,
                ComponentClass.HARDWARE);
    }

    @Override
    protected void dequeueOutput(int bufferIndex, MediaCodec.BufferInfo info) {
        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
            mSawOutputEOS = true;
        }
        if (ENABLE_LOGS) {
            Log.v(LOG_TAG, "output: id: " + bufferIndex + " flags: " + info.flags + " size: " +
                    info.size + " timestamp: " + info.presentationTimeUs);
        }
        if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
            mOutputBuff.saveOutPTS(info.presentationTimeUs);
            mOutputCount++;
        }
        mCodec.releaseOutputBuffer(bufferIndex, mSurface != null);
    }

    /**
     * Briefly, this test verifies the functionality of media codec api getRequiredResources() at
     * various codec states.
     * <p>
     * getRequiredResources() is expected to return illegal state exception in uninitialized
     * state and resources required for current codec configuration in executing state. The test
     * tries this api at various codec states and expects,
     * <ul>
     *     <li>Illegal state exception or, </li>
     *     <li>Resources required for current instance </li>
     * </ul>
     * The test verifies if the globally available resources at any state is in agreement with
     * the codec operational consumption resources. In other words, at any given time, current
     * global available resources + current instance codec resources equals global available
     * resources at the start of the test.
     */
    @LargeTest
    @VsrTest(requirements = {"VSR-4.1-002"})
    @Test(timeout = PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @ApiTest(apis = {"android.media.MediaCodec#getGloballyAvailableResources",
            "android.media.MediaCodec#getRequiredResources"})
    public void testSimpleDecode() throws IOException, InterruptedException {
        CodecAsyncHandlerResource asyncHandleResource = new CodecAsyncHandlerResource();
        mAsyncHandle = asyncHandleResource;
        mCodec = MediaCodec.createByCodecName(mCodecName);
        validateGetCodecResources(List.of(Pair.create(mCodec, CodecState.UNINITIALIZED)),
                GLOBAL_AVBL_RESOURCES, String.format(Locale.getDefault(),
                        "getRequiredResources() succeeded in %s state \n", CodecState.UNINITIALIZED)
                        + mTestEnv + mTestConfig);
        MediaFormat format = setUpSource(mSrcFiles[0]);
        List<MediaFormat> formats = new ArrayList<>();
        formats.add(format);
        Assume.assumeTrue("Codec: " + mCodecName + " doesn't support format: " + format,
                areFormatsSupported(mCodecName, mMediaType, formats));
        mOutputBuff = new OutputManager();
        configureCodec(format, true, true, false);
        validateGetCodecResources(List.of(Pair.create(mCodec, CodecState.CONFIGURED)),
                GLOBAL_AVBL_RESOURCES, String.format(Locale.getDefault(),
                        "getRequiredResources() failed in %s state \n", CodecState.CONFIGURED)
                        + mTestEnv + mTestConfig);
        int currResourceChangeCbCount = asyncHandleResource.getResourceChangeCbCount();
        mCodec.start();
        asyncHandleResource.waitOnResourceChange(currResourceChangeCbCount);
        validateGetCodecResources(List.of(Pair.create(mCodec, CodecState.RUNNING)),
                GLOBAL_AVBL_RESOURCES, String.format(Locale.getDefault(),
                        "getRequiredResources() failed in %s state \n", CodecState.RUNNING)
                        + mTestEnv + mTestConfig);
        doWork(10);
        queueEOS();
        waitForAllOutputs();
        validateGetCodecResources(List.of(Pair.create(mCodec, CodecState.EOS)),
                GLOBAL_AVBL_RESOURCES, String.format(Locale.getDefault(),
                        "getRequiredResources() failed in %s state \n", CodecState.EOS)
                        + mTestEnv + mTestConfig);
        flushCodec();
        mOutputBuff.reset();
        validateGetCodecResources(List.of(Pair.create(mCodec, CodecState.FLUSHED)),
                GLOBAL_AVBL_RESOURCES, String.format(Locale.getDefault(),
                        "getRequiredResources() failed in %s state \n", CodecState.FLUSHED)
                        + mTestEnv + mTestConfig);
        mCodec.start();
        mExtractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        validateGetCodecResources(List.of(Pair.create(mCodec, CodecState.RUNNING)),
                GLOBAL_AVBL_RESOURCES, String.format(Locale.getDefault(),
                        "getRequiredResources() failed in %s state \n", CodecState.RUNNING)
                        + mTestEnv + mTestConfig);
        doWork(5);
        queueEOS();
        waitForAllOutputs();
        mCodec.stop();
        validateGetCodecResources(List.of(Pair.create(mCodec, CodecState.STOPPED)),
                GLOBAL_AVBL_RESOURCES, String.format(Locale.getDefault(),
                        "getRequiredResources() succeeded in %s state \n", CodecState.STOPPED)
                        + mTestEnv + mTestConfig);
        mCodec.reset();
        validateGetCodecResources(List.of(Pair.create(mCodec, CodecState.UNINITIALIZED)),
                GLOBAL_AVBL_RESOURCES, String.format(Locale.getDefault(),
                        "getRequiredResources() succeeded in %s state \n", CodecState.UNINITIALIZED)
                        + mTestEnv + mTestConfig);
        mCodec.release();
        validateGetCodecResources(List.of(Pair.create(mCodec, CodecState.RELEASED)),
                GLOBAL_AVBL_RESOURCES, String.format(Locale.getDefault(),
                        "getRequiredResources() succeeded in %s state \n", CodecState.RELEASED)
                        + mTestEnv + mTestConfig);
    }

    static Size estimateVideoSizeFromPerformancePoint(PerformancePoint pp) {
        String info = pp.toString();
        Scanner scanner = new Scanner(info);
        scanner.useDelimiter("[\\(x@]");
        scanner.next(); // skip "PerformancePoint(" part
        int width = scanner.nextInt();
        int height = scanner.nextInt();
        return new Size(width, height);
    }

    static class VideoConfig {
        int mWidth;
        int mHeight;
        int mMaxFrameRate;

        VideoConfig(int width, int height, int maxFrameRate) {
            mWidth = width;
            mHeight = height;
            mMaxFrameRate = maxFrameRate;
        }
    }

    private List<MediaFormat> getFormatsCoveringMaxFrameRate(String mediaType, int width,
            int height, int frameRate, int maxFrameRate) {
        List<MediaFormat> formats = new ArrayList<>();
        int frameRateOffset = 0;
        do {
            int currFrameRate = Math.min(frameRate, maxFrameRate - frameRateOffset);
            MediaFormat format = MediaFormat.createVideoFormat(mediaType, width, height);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, currFrameRate);
            format.setInteger(MediaFormat.KEY_PRIORITY, 0);
            frameRateOffset += currFrameRate;
            formats.add(format);
        } while (frameRateOffset < maxFrameRate);
        return formats;
    }

    public static <T> List<List<T>> getCodecTestFormatList(String codecName, String mediaType,
            BiFunction<Size, Integer, List<T>> formatGenerator) {
        MediaCodecInfo.CodecCapabilities caps = getCodecCapabilities(codecName, mediaType);
        Assert.assertNotNull("received null capabilities for codec : " + codecName, caps);
        MediaCodecInfo.VideoCapabilities vcaps = caps.getVideoCapabilities();
        Assert.assertNotNull("received null video capabilities for codec : " + codecName, vcaps);
        List<PerformancePoint> pps = vcaps.getSupportedPerformancePoints();
        if (pps == null || pps.isEmpty()) {
            Log.d(LOG_TAG, codecName + " did not advertise any performance points");
            return null;
        }
        List<List<T>> testableFormats = new ArrayList<>();
        for (PerformancePoint pp : pps) {
            Size videoSize = estimateVideoSizeFromPerformancePoint(pp);
            int maxFrameRate = pp.getMaxFrameRate();
            testableFormats.add(formatGenerator.apply(videoSize, maxFrameRate));
        }
        return testableFormats;
    }

    public static <T> List<List<T>> getCodecTestFormatListNoPerfPoints(String codecName,
            String mediaType, Function<VideoConfig, List<T>> formatGenerator) {
        MediaCodecInfo.CodecCapabilities caps = getCodecCapabilities(codecName, mediaType);
        Assert.assertNotNull("received null capabilities for codec : " + codecName, caps);
        MediaCodecInfo.VideoCapabilities vcaps = caps.getVideoCapabilities();
        Assert.assertNotNull("received null video capabilities for codec : " + codecName, vcaps);
        int width = vcaps.getSupportedWidths().getUpper();
        int height = vcaps.getSupportedHeightsFor(width).getUpper();
        Range<Double> frameRates = vcaps.getAchievableFrameRatesFor(width, height);
        if (frameRates == null) {
            Log.d(LOG_TAG, String.format(Locale.getDefault(),
                    "%s did not advertise any achievable frame rates for %dx%d", codecName, width,
                    height));
            return null;
        }
        List<List<T>> testableFormats = new ArrayList<>();
        int maxFrameRate = (int) Math.floor(frameRates.getUpper());
        testableFormats.add(formatGenerator.apply(new VideoConfig(width, height, maxFrameRate)));
        return testableFormats;
    }

    private List<List<MediaFormat>> getCodecTestFormatList(String codecName, String mediaType) {
        return getCodecTestFormatList(codecName, mediaType,
                (videoSize, maxFrameRate) -> getFormatsCoveringMaxFrameRate(mediaType,
                        videoSize.getWidth(), videoSize.getHeight(), 30, maxFrameRate));
    }

    private List<List<MediaFormat>> getCodecTestFormatListNoPerfPoints(String codecName,
            String mediaType) {
        return getCodecTestFormatListNoPerfPoints(codecName, mediaType,
                config -> getFormatsCoveringMaxFrameRate(mediaType, config.mWidth, config.mHeight,
                        30, config.mMaxFrameRate));
    }

    static class DecodeToSurfaceWrapper extends CodecDecoderTestBase {

        private final APBTestInputData mTestInput;

        public DecodeToSurfaceWrapper(String decoder, String mediaType, APBTestInputData testInput,
                Surface surface) {
            super(decoder, mediaType, null, "");
            mTestInput = testInput;
            mSurface = surface;
        }

        void configureCodec(MediaFormat format) {
            MediaFormat formatDec = format;
            if (mTestInput != null) {
                formatDec = new MediaFormat(mTestInput.mFormats.getFirst());
                formatDec.setInteger(MediaFormat.KEY_COLOR_FORMAT, COLOR_FormatSurface);
                formatDec.setInteger(MediaFormat.KEY_PRIORITY,
                        format.getInteger(MediaFormat.KEY_PRIORITY));
                formatDec.setInteger(MediaFormat.KEY_OPERATING_RATE,
                        format.getInteger(MediaFormat.KEY_OPERATING_RATE));
            }
            super.configureCodec(formatDec, true, false, false, 0);
        }

        @Override
        protected void dequeueOutput(int bufferIndex, MediaCodec.BufferInfo info) {
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                mSawOutputEOS = true;
            }
            if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                mOutputBuff.saveOutPTS(info.presentationTimeUs);
                mOutputCount++;
            }
            mCodec.releaseOutputBuffer(bufferIndex, mSurface != null);
        }

        public void launchInstance(MediaFormat format) throws IOException {
            CodecAsyncHandlerResource asyncHandleResource = new CodecAsyncHandlerResource();
            mAsyncHandle = asyncHandleResource;
            mCodec = MediaCodec.createByCodecName(mCodecName);
            mOutputBuff = new OutputManager();
            configureCodec(format);
            mCodec.start();
        }

        public void decode(int offset, int count) throws InterruptedException {
            if (mTestInput != null) {
                doWork(mTestInput.mByteBuffer, new ArrayList<>(
                        mTestInput.mInfoList.subList(offset, offset + count)));
            }
        }

        public void signalEndOfStream() throws InterruptedException {
            queueEOS();
        }

        public void waitForOutputEos() throws InterruptedException {
            waitForAllOutputs();
        }

        public void stopInstance() {
            mCodec.stop();
        }

        public void releaseInstance() {
            tearDownCodecDecoderTestBase();
            tearDownCodecTestBase();
        }

        public int getResourceChangeCbCount() {
            return ((CodecAsyncHandlerResource) mAsyncHandle).getResourceChangeCbCount();
        }

        public void waitOnResourceChange(int currResourceChangeCbCount)
                throws InterruptedException {
            ((CodecAsyncHandlerResource) mAsyncHandle).waitOnResourceChange(
                    currResourceChangeCbCount);
        }

        public void checkForCodecErrors() throws InterruptedException {
            ((CodecAsyncHandlerResource) mAsyncHandle).waitForDetailedErrDiagnostic();
            if (mAsyncHandle.hasSeenError()) {
                throw mAsyncHandle.getErrorException();
            }
        }

        public void updateOpMode(int priority, int operatingRate) {
            updateOperatingMode(mCodec, priority, operatingRate);
        }
    }

    private void stripAssetsToDecodableBundles(String mediaType) throws IOException {
        List<String> assets = ASSETS.getOrDefault(mediaType, null);
        if (assets != null) {
            for (String file : assets) {
                if (!DECODABLE_BUNDLE_CACHE.containsKey(file)) {
                    DECODABLE_BUNDLE_CACHE.put(file,
                            prepareInputList(List.of(MEDIA_DIR + file), mediaType));
                }
            }
        }
    }

    private APBTestInputData getDecodableBundleForFormat(MediaFormat format) {
        String mediaType = format.getString(MediaFormat.KEY_MIME);
        int width = getWidth(format);
        int height = getHeight(format);
        int rate = format.getInteger(MediaFormat.KEY_FRAME_RATE);
        for (APBTestInputData res : DECODABLE_BUNDLE_CACHE.values()) {
            MediaFormat resFormat = res.mFormats.getFirst();
            String resMediaType = resFormat.getString(MediaFormat.KEY_MIME);
            int resWidth = getWidth(resFormat);
            int resHeight = getHeight(resFormat);
            int resRate = resFormat.getInteger(MediaFormat.KEY_FRAME_RATE, 30);
            if (mediaType.equals(resMediaType) && rate == resRate) {
                // An 8k UHD can be 7680x4320 or 8192x4320. A 4k UHD can be 3840x2160 or
                // 4096x2160. A Full HD can be 1920x1080 or 1920x1088 or 2048x1080. Pick the
                // closest and use it.
                if ((resWidth == width && resHeight == height) || (resWidth < width
                        && resHeight == height) || (resWidth == width && resHeight < height)) {
                    return res;
                }
            }
        }
        return null;
    }

    private void validateMaxInstances(String codecName, String mediaType, boolean testRTMode,
            boolean testOperatingModeSwitch) throws IOException, InterruptedException {
        int frameCount = 25;
        // TODO:
        // if multiple instances are started in nrt mode until resource exhaustion, switching a
        // codec to rt mode may or may not succeed due to lack of resources. In this scenario,
        // - should an nrt resource be auto released so that it can make way for rt? or
        // - should there be an error and the session has to end? or
        // - should the codec be continuing to operate in nrt mode?
        if (testOperatingModeSwitch && !testRTMode) {
            Assert.fail("Update test to handle this scenario");
        }
        List<List<MediaFormat>> testableFormats =
                getCodecTestFormatList(codecName, mediaType);
        if (testableFormats == null) {
            testableFormats = getCodecTestFormatListNoPerfPoints(codecName, mediaType);
        }
        Assume.assumeNotNull("formats to configure codec unavailable", testableFormats);
        List<DecodeToSurfaceWrapper> codecs = new ArrayList<>();
        List<Pair<Integer, Surface>> surfaces = new ArrayList<>();
        DecodeToSurfaceWrapper codec = null;
        int numInstances;
        List<CodecResource> lastGlobalResources;
        List<CodecResource> currentGlobalResources;
        MediaFormat lastFormat = null;
        MediaFormat currentFormat = null;
        List<CodecResource> lastGlobalResourceForFormat = null;
        List<CodecResource> currentGlobalResourcesForFormat = null;
        APBTestInputData lastDecBundle = null;
        APBTestInputData currentDecBundle = null;
        StringBuilder testLogs = new StringBuilder();
        int maxInstances = getMaxCodecInstances(codecName, mediaType);
        stripAssetsToDecodableBundles(mediaType);
        for (List<MediaFormat> formats : testableFormats) {
            numInstances = 0;
            lastGlobalResources = getCurrentGlobalCodecResources();
            while (numInstances < maxInstances) {
                Pair<Integer, Surface> obj = null;
                try {
                    obj = mDynamicActivity.getSurface();
                    if (obj == null) {
                        int index = mDynamicActivity.addSurfaceView();
                        mDynamicActivity.waitTillSurfaceIsCreated(index);
                        obj = mDynamicActivity.getSurface();
                    }
                    MediaFormat configFormat =
                            numInstances < formats.size() ? formats.get(numInstances) :
                                    formats.get(0);
                    if (testRTMode) {
                        int rate = configFormat.getInteger(MediaFormat.KEY_FRAME_RATE);
                        configFormat.setInteger(MediaFormat.KEY_PRIORITY, 0);
                        configFormat.setInteger(MediaFormat.KEY_OPERATING_RATE, rate);
                    } else {
                        configFormat.setInteger(MediaFormat.KEY_PRIORITY, 1);
                        configFormat.setInteger(MediaFormat.KEY_OPERATING_RATE, 0);
                    }
                    APBTestInputData testInput = getDecodableBundleForFormat(configFormat);
                    codec = new DecodeToSurfaceWrapper(codecName, mediaType, testInput,
                            obj.second);
                    mDecoderInstances.add(codec);
                    codec.launchInstance(configFormat);
                    int offset = 0;
                    if (testInput != null) {
                        for (; offset < 2; offset++) {
                            codec.decode(offset, 1);
                            codec.checkForCodecErrors();
                        }
                        codec.decode(offset, frameCount - offset);
                    }
                    codecs.add(codec);
                    surfaces.add(obj);
                    numInstances++;
                    codec = null;
                    obj = null;
                    currentGlobalResources = getCurrentGlobalCodecResources();
                    int result = compareResources(lastGlobalResources, currentGlobalResources,
                            testLogs);
                    Assert.assertEquals("creating new instance did not reduce resources"
                                    + " available \n" + testLogs + mTestEnv + mTestConfig,
                            LHS_RESOURCE_GE, result);
                    lastGlobalResources = currentGlobalResources;
                    if (numInstances == 1) {
                        currentGlobalResourcesForFormat = currentGlobalResources;
                        currentFormat = configFormat;
                        currentDecBundle = testInput;
                    }
                } catch (InterruptedException e) {
                    Assert.fail("Got unexpected InterruptedException " + e.getMessage());
                } catch (IllegalArgumentException e) {
                    Assert.fail("Got unexpected IllegalArgumentException " + e.getMessage());
                } catch (IOException e) {
                    Assert.fail("Got unexpected IOException " + e.getMessage());
                } catch (MediaCodec.CodecException e) {
                    // ERROR_INSUFFICIENT_RESOURCE is expected as the test keep creating codecs.
                    // But other exception should be treated as failure.
                    if (e.getErrorCode() == MediaCodec.CodecException.ERROR_INSUFFICIENT_RESOURCE) {
                        Log.d(LOG_TAG, "Got CodecException with ERROR_INSUFFICIENT_RESOURCE.");
                        break;
                    } else {
                        Assert.fail("Unexpected CodecException " + e.getDiagnosticInfo());
                    }
                } finally {
                    if (codec != null) {
                        Log.d(LOG_TAG, "release codec");
                        codec.releaseInstance();
                        codec = null;
                    }
                    if (obj != null) {
                        mDynamicActivity.markSurface(obj.first, true);
                    }
                }
            }
            if (testOperatingModeSwitch) {
                for (int i = 0; i < codecs.size(); ++i) {
                    if (codecs.get(i).mTestInput == null) {
                        // we can test dynamic operating mode only if we can queue inputs
                        continue;
                    }
                    Log.d(LOG_TAG, "switching to non-real time, codec #" + i);
                    lastGlobalResources = getCurrentGlobalCodecResources();
                    int cbCount = codecs.get(i).getResourceChangeCbCount();
                    codecs.get(i).updateOpMode(1, 0); // switch to non-real time
                    codecs.get(i).decode(frameCount, frameCount);
                    codecs.get(i).waitOnResourceChange(cbCount);
                    Assert.assertEquals(
                            "taking too long to receive onRequiredResourcesChanged callback\n"
                                    + mTestEnv + mTestConfig,
                            codecs.get(i).getResourceChangeCbCount(), cbCount + 1);
                    List<CodecResource> currGlobalResources = getCurrentGlobalCodecResources();
                    int result =
                            compareResources(lastGlobalResources, currGlobalResources, testLogs);
                    Assert.assertEquals("switching a codec instance from rt to nrt did not increase"
                                    + " resources available \n" + testLogs + mTestEnv + mTestConfig,
                            RHS_RESOURCE_GE, result);
                }
            }
            for (int i = 0; i < codecs.size(); ++i) {
                Log.d(LOG_TAG, "release codec #" + i);
                lastGlobalResources = getCurrentGlobalCodecResources();
                codecs.get(i).signalEndOfStream();
                codecs.get(i).waitForOutputEos();
                codecs.get(i).stopInstance();
                codecs.get(i).releaseInstance();
                List<CodecResource> currGlobalResources = getCurrentGlobalCodecResources();
                int result = compareResources(lastGlobalResources, currGlobalResources, testLogs);
                Assert.assertEquals("releasing a codec instance did not increase resources"
                                + " available \n" + testLogs + mTestEnv + mTestConfig,
                        RHS_RESOURCE_GE, result);
            }
            for (int i = 0; i < surfaces.size(); ++i) {
                Log.d(LOG_TAG, "mark surface usable #" + i);
                mDynamicActivity.markSurface(surfaces.get(i).first, true);
            }
            surfaces.clear();
            codecs.clear();
            // Only in real-time, it is guaranteed that the more pixels are processed per sec, the
            // more is the resource usage.
            if (lastGlobalResourceForFormat != null && testRTMode && ((lastDecBundle == null) == (
                    currentDecBundle == null))) {
                int result = compareResources(lastGlobalResourceForFormat,
                        currentGlobalResourcesForFormat, testLogs);
                if (lastDecBundle == currentDecBundle && lastDecBundle != null) {
                    Assert.assertEquals("format : " + lastDecBundle.mFormats.get(0)
                                    + " is expected to consume same resources as format : "
                                    + currentDecBundle.mFormats.get(0) + testLogs + mTestEnv
                                    + mTestConfig,
                            RESOURCE_EQ, result);
                } else {
                    Assert.assertEquals("format : " + lastFormat
                                    + " is expected to consume more resources than format : "
                                    + currentFormat + testLogs + mTestEnv + mTestConfig,
                            RHS_RESOURCE_GE, result);
                }
            }
            lastGlobalResourceForFormat = currentGlobalResourcesForFormat;
            lastFormat = currentFormat;
            lastDecBundle = currentDecBundle;
        }
    }

    /**
     * For a given codec name and media type, the current test sequentially instantiates
     * component instances until the codec exception ERROR_INSUFFICIENT_RESOURCE is raised. Prior
     * to each instantiation, the test records the current global resources. After a successful
     * instantiation, the test again records the global resources and compares the new value with
     * the previous one. The expectation is that the current value MUST be less than or equal to
     * the previous value.
     * <p>
     * During the teardown phase, the test releases components one by one and expects the current
     * global resources to be greater than or equal to the last recorded reference value.
     */
    @LargeTest
    @VsrTest(requirements = {"VSR-4.1-002"})
    @Test(timeout = PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @ApiTest(apis = {"android.media.MediaCodec#getGloballyAvailableResources",
            "android.media.MediaCodec#getRequiredResources"})
    public void testConcurrentMaxInstances() throws IOException, InterruptedException {
        mActivityRule.getScenario().onActivity(activity -> mDynamicActivity = activity);
        validateMaxInstances(mCodecName, mMediaType, true, false);
        if (BOARD_FIRST_SDK_IS_AT_LEAST_202604) {
            validateMaxInstances(mCodecName, mMediaType, false, false);
        }
    }

    /**
     * During adaptive playback, as the resolution changes, the resources required/consumed will
     * be different. The test expects if the updated resource requirements are indicated to
     * client via callbacks.
     */
    @LargeTest
    @VsrTest(requirements = {"VSR-4.1-002"})
    @Test(timeout = PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @ApiTest(apis = {"android.media.MediaCodec#getGloballyAvailableResources",
            "android.media.MediaCodec#getRequiredResources",
            "android.media.MediaCodec.Callback#onRequiredResourcesChanged"})
    public void testAdaptivePlayback() throws IOException, InterruptedException {
        boolean hasSupport = isFeatureSupported(mCodecName, mMediaType,
                MediaCodecInfo.CodecCapabilities.FEATURE_AdaptivePlayback);
        Assume.assumeTrue("codec: " + mCodecName + " does not support FEATURE_AdaptivePlayback",
                hasSupport);
        List<String> resFiles = getSupportedFiles(mSrcFiles, mCodecName, mMediaType);
        Assume.assumeTrue("none of the given test clips are supported by the codec: "
                + mCodecName, !resFiles.isEmpty());
        mActivityRule.getScenario().onActivity(activity -> mDynamicActivity = activity);
        Pair<Integer, Surface> obj = mDynamicActivity.getSurface();
        if (obj == null) {
            int index = mDynamicActivity.addSurfaceView();
            mDynamicActivity.waitTillSurfaceIsCreated(index);
            obj = mDynamicActivity.getSurface();
            mSurface = obj.second;
        }
        CodecAsyncHandlerResource asyncHandleResource = new CodecAsyncHandlerResource();
        mAsyncHandle = asyncHandleResource;
        APBTestInputData testInput = prepareInputList(resFiles, mMediaType);
        List<MediaFormat> formats = testInput.mFormats;
        int expCbCount = 0;
        int prevWidth = getWidth(formats.get(0));
        int prevHeight = getHeight(formats.get(0));
        for (int i = 1; i < formats.size(); i++) {
            int currWidth = getWidth(formats.get(i));
            int currHeight = getHeight(formats.get(i));
            if (currWidth != prevWidth || currHeight != prevHeight) {
                expCbCount += 1;
                prevWidth = currWidth;
                prevHeight = currHeight;
            }
        }
        mOutputBuff = new OutputManager();
        mCodec = MediaCodec.createByCodecName(mCodecName);
        MediaFormat format = testInput.mFormats.get(0);
        mOutputBuff.reset();
        configureCodec(format, true, false, false);
        mCodec.start();
        doWork(testInput.mByteBuffer, (ArrayList<MediaCodec.BufferInfo>) testInput.mInfoList);
        queueEOS();
        waitForAllOutputs();
        mCodec.stop();
        mCodec.release();
        if (obj != null) {
            mDynamicActivity.markSurface(obj.first, true);
        }
        if (asyncHandleResource.getResourceChangeCbCount() < expCbCount) {
            Assert.fail(String.format(
                                "number of resource change callbacks received is less than number "
                                + "of resolution changes seen in apb test. exp >= %d, got %d \n",
                                expCbCount, asyncHandleResource.getResourceChangeCbCount())
                    + mTestEnv + mTestConfig);
        }
    }

    /**
     * This method returns the maximum number of pixels that can be processed per second by the
     * chipset under test across all components and media types.
     * NOTE: If the device under test has hardware accelerated components from multiple vendors,
     * the current does not differentiate between them. It combines results across all components
     * available although this is not what is desired.
     */
    public static double getMaxPixelsProcessedPerSec(boolean isEncoder, boolean isHardware) {
        double maxPixelsProcessedPerSec = 0;
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_REGULAR.getCodecInfos()) {
            if (codecInfo.isAlias()) continue;
            if (isEncoder && !codecInfo.isEncoder()) continue;
            if (isHardware && !codecInfo.isHardwareAccelerated()) continue;
            String[] types = codecInfo.getSupportedTypes();
            for (String type : types) {
                MediaCodecInfo.CodecCapabilities caps = codecInfo.getCapabilitiesForType(type);
                MediaCodecInfo.VideoCapabilities vcaps = caps.getVideoCapabilities();
                if (vcaps == null) continue;
                List<PerformancePoint> pps = vcaps.getSupportedPerformancePoints();
                if (pps == null || pps.isEmpty()) continue;
                // as performance points are sorted by decreasing number of pixels, then by
                // decreasing width, then by frame rate, the first point should indicate peak
                // processing power
                PerformancePoint pp = pps.get(0);
                Size videoSize = estimateVideoSizeFromPerformancePoint(pp);
                maxPixelsProcessedPerSec = Math.max(maxPixelsProcessedPerSec,
                        videoSize.getWidth() * videoSize.getHeight() * pp.getMaxFrameRate());
            }
        }
        Assert.assertTrue("failed to initialize maxPixelsProcessedPerSec",
                maxPixelsProcessedPerSec > 0);
        return maxPixelsProcessedPerSec;
    }

    /**
     * Tests the resource consumption of a codec for various advertised performance points.
     * This test iterates through the supported performance points of a given codec,
     * configures the codec with a video format corresponding to each performance point,
     * starts the codec, and measures the resource consumption. It checks if the consumption
     * meets a minimum threshold.
     */
    @LargeTest
    @VsrTest(requirements = {"VSR-4.1-002"})
    @Test(timeout = PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @ApiTest(apis = {"android.media.MediaCodec#getGloballyAvailableResources",
            "android.media.MediaCodec#getRequiredResources"})
    public void testResourceConsumptionForPerfPoints() throws IOException, InterruptedException {
        List<CodecResource> globalResources = getCurrentGlobalCodecResources();
        MediaCodecInfo.CodecCapabilities caps = getCodecCapabilities(mCodecName, mMediaType);
        Assert.assertNotNull("received null capabilities for codec : " + mCodecName, caps);
        MediaCodecInfo.VideoCapabilities vcaps = caps.getVideoCapabilities();
        Assert.assertNotNull("received null video capabilities for codec : " + mCodecName, vcaps);
        List<PerformancePoint> pps = vcaps.getSupportedPerformancePoints();
        Assume.assumeFalse(mCodecName + " did not advertise any performance points",
                pps == null || pps.isEmpty());
        mActivityRule.getScenario().onActivity(activity -> mDynamicActivity = activity);
        double maxPixelsProcessedPerSec =
                getMaxPixelsProcessedPerSec(false, isHardwareAcceleratedCodec(mCodecName));
        double pixelsProcessedPerSec;
        for (int i = 0; i < pps.size(); i++) {
            PerformancePoint pp = pps.get(i);
            Pair<Integer, Surface> obj = mDynamicActivity.getSurface();
            if (obj == null) {
                int index = mDynamicActivity.addSurfaceView();
                mDynamicActivity.waitTillSurfaceIsCreated(index);
                obj = mDynamicActivity.getSurface();
                mSurface = obj.second;
            }
            mCodec = MediaCodec.createByCodecName(mCodecName);
            Size videoSize = estimateVideoSizeFromPerformancePoint(pp);
            MediaFormat format = MediaFormat.createVideoFormat(mMediaType, videoSize.getWidth(),
                    videoSize.getHeight());
            format.setInteger(MediaFormat.KEY_FRAME_RATE, pp.getMaxFrameRate());
            format.setInteger(MediaFormat.KEY_PRIORITY, 0);
            pixelsProcessedPerSec =
                    videoSize.getWidth() * videoSize.getHeight() * pp.getMaxFrameRate();
            configureCodec(format, true, true, false);
            mCodec.start();
            List<CodecResource> usedResources = getCurrentGlobalCodecResources();
            double consumption = computeConsumption(globalResources, usedResources);
            mCodec.stop();
            mCodec.release();
            mDynamicActivity.markSurface(obj.first, true);
            double relativeThreshold =
                    pixelsProcessedPerSec * MIN_UTILIZATION_THRESHOLD / maxPixelsProcessedPerSec;
            if (consumption < relativeThreshold) {
                Assert.fail("For performance point " + pp + " and codec : " + mCodecName
                        + " max resources consumed is expected to be at least "
                        + relativeThreshold + "% but got " + consumption + "%");
            }
        }
    }

    static void updateOperatingMode(MediaCodec codec, int priority, int rate) {
        final Bundle operatingModeUpdate = new Bundle();
        final String PARAMETER_KEY_PRIORITY = MediaFormat.KEY_PRIORITY;
        operatingModeUpdate.putInt(PARAMETER_KEY_PRIORITY, priority);
        final String PARAMETER_KEY_OPERATING_RATE = MediaFormat.KEY_OPERATING_RATE;
        operatingModeUpdate.putInt(PARAMETER_KEY_OPERATING_RATE, rate);
        codec.setParameters(operatingModeUpdate);
    }

    /**
     * For a given media codec and media format, the current test verifies if the resources needed
     * by media codec to process media format in realtime is larger than the resources required for
     * non-realtime processing. The test also verifies, if the codec is switched from realtime to
     * non-realtime or vice versa in running state, the resources consumed is updated dynamically.
     */
    @LargeTest
    @VsrTest(requirements = {"VSR-4.1.2"}) // 4.1.2-001 through 4.1.2-004
    @Test(timeout = PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @RequiresFlagsEnabled(FLAG_DYNAMIC_OPERATING_MODE_SWITCH)
    @ApiTest(apis = {"android.media.MediaCodec#getGloballyAvailableResources",
             "android.media.MediaCodec#getRequiredResources",
             "android.media.MediaCodec.Callback#onRequiredResourcesChanged",
             "android.media.MediaFormat#KEY_PRIORITY"})
    public void testResourceConsumptionForOperatingMode() throws IOException, InterruptedException {
        Assume.assumeTrue("Skipping, intended for devices the board first sdk >= 202604",
                BOARD_FIRST_SDK_IS_AT_LEAST_202604);
        // TODO: add mpeg4 sequence of longer duration
        Assume.assumeTrue("mpeg4 test seq contains only 12 frames. Too small for this test?",
                !mMediaType.equals(MediaFormat.MIMETYPE_VIDEO_MPEG4));
        MediaFormat format = setUpSource(mSrcFiles[0]);
        int frameRate = 30;
        if (!format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
            format.setInteger(MediaFormat.KEY_FRAME_RATE, frameRate);
        } else {
            frameRate = format.getInteger(MediaFormat.KEY_FRAME_RATE);
        }
        List<MediaFormat> formats = new ArrayList<>();
        formats.add(format);
        Assume.assumeTrue("Codec: " + mCodecName + " doesn't support format: " + format,
                areFormatsSupported(mCodecName, mMediaType, formats));
        mCodec = MediaCodec.createByCodecName(mCodecName);
        CodecAsyncHandlerResource asyncHandleResource = new CodecAsyncHandlerResource();
        mAsyncHandle = asyncHandleResource;
        mOutputBuff = new OutputManager();
        // get real time resource requirements
        format.setInteger(MediaFormat.KEY_PRIORITY, 0);
        format.setInteger(MediaFormat.KEY_OPERATING_RATE, frameRate);
        mOutputBuff.reset();
        configureCodec(format, true, false, false);
        mCodec.start();
        mExtractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        doWork(5);
        queueEOS();
        waitForAllOutputs();
        List<CodecResource> rtResources = getCodecRequiredResources(mCodec);
        mCodec.reset();
        // get non real time resource requirements
        format.setInteger(MediaFormat.KEY_PRIORITY, 1);
        format.setInteger(MediaFormat.KEY_OPERATING_RATE, 0);
        mOutputBuff.reset();
        configureCodec(format, true, false, false);
        mCodec.start();
        mExtractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        doWork(5);
        queueEOS();
        waitForAllOutputs();
        List<CodecResource> nrtResources = getCodecRequiredResources(mCodec);
        mCodec.reset();
        StringBuilder testLogs = new StringBuilder();
        int result = compareResources(rtResources, nrtResources, testLogs);
        Assert.assertEquals("required resources for media codec to operate in real time must be "
                        + "greater than non-real time \n" + testLogs + mTestEnv + mTestConfig,
                LHS_RESOURCE_GE, result);

        // launch codec in nrt mode
        mOutputBuff.reset();
        configureCodec(format, true, false, false);
        mCodec.start();
        mExtractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        doWork(10);
        // parsing csd / frame header may generate resources required change callback if the
        // required resources is different from resources estimated based on settings of configure
        // format. so waiting for callback.
        int currResourceChangeCbCount = asyncHandleResource.getResourceChangeCbCount();
        asyncHandleResource.waitOnResourceChange(currResourceChangeCbCount);
        List<CodecResource> resources = getCodecRequiredResources(mCodec);
        result = compareResources(resources, nrtResources, testLogs);
        Assert.assertEquals(
                "current resources of media codec to is not matching non real-time resources \n"
                        + testLogs + mTestEnv + mTestConfig,
                RESOURCE_EQ, result);
        currResourceChangeCbCount = asyncHandleResource.getResourceChangeCbCount();
        updateOperatingMode(mCodec, 0, frameRate); // switch to real time
        doWork(5);
        asyncHandleResource.waitOnResourceChange(currResourceChangeCbCount);
        Assert.assertEquals("taking too long to receive onRequiredResourcesChanged callback\n"
                        + mTestEnv + mTestConfig,
                asyncHandleResource.getResourceChangeCbCount(), currResourceChangeCbCount + 1);
        resources = getCodecRequiredResources(mCodec);
        result = compareResources(resources, rtResources, testLogs);
        Assert.assertEquals(
                "current resources of media codec to is not matching real-time resources \n"
                        + testLogs + mTestEnv + mTestConfig,
                RESOURCE_EQ, result);
        doWork(10);
        currResourceChangeCbCount = asyncHandleResource.getResourceChangeCbCount();
        updateOperatingMode(mCodec, 0, frameRate); // switch to real time
        doWork(5);
        asyncHandleResource.waitOnResourceChange(currResourceChangeCbCount);
        Assert.assertEquals(
                "unexpected onRequiredResourcesChanged callback\n" + mTestEnv + mTestConfig,
                asyncHandleResource.getResourceChangeCbCount(), currResourceChangeCbCount);
        doWork(10);
        updateOperatingMode(mCodec, 1, 0); // switch to non-real time
        doWork(5);
        asyncHandleResource.waitOnResourceChange(currResourceChangeCbCount);
        Assert.assertEquals("taking too long to receive onRequiredResourcesChanged callback\n"
                        + mTestEnv + mTestConfig,
                asyncHandleResource.getResourceChangeCbCount(), currResourceChangeCbCount + 1);
        resources = getCodecRequiredResources(mCodec);
        result = compareResources(resources, nrtResources, testLogs);
        Assert.assertEquals(
                "current resources of media codec to is not matching non real-time resources \n"
                        + testLogs + mTestEnv + mTestConfig,
                RESOURCE_EQ, result);
        doWork(10);
        currResourceChangeCbCount = asyncHandleResource.getResourceChangeCbCount();
        updateOperatingMode(mCodec, 1, 0); // switch to non-real time
        doWork(5);
        asyncHandleResource.waitOnResourceChange(currResourceChangeCbCount);
        Assert.assertEquals(
                "unexpected onRequiredResourcesChanged callback\n" + mTestEnv + mTestConfig,
                asyncHandleResource.getResourceChangeCbCount(), currResourceChangeCbCount);
        queueEOS();
        waitForAllOutputs();
        mCodec.stop();
        mCodec.release();
    }

    /**
     * Test is similar to {@link #testConcurrentMaxInstances()}. Additionally, this test verifies
     * if the globally available resources are updated when the component operating mode is switched
     * from real time to non-real time.
     */
    @LargeTest
    @VsrTest(requirements = {"VSR-4.1.2"}) // 4.1.2-001 through 4.1.2-004
    @Test(timeout = PER_TEST_TIMEOUT_LARGE_TEST_MS)
    @RequiresFlagsEnabled({FLAG_DYNAMIC_OPERATING_MODE_SWITCH})
    @ApiTest(apis = {"android.media.MediaCodec#getGloballyAvailableResources",
            "android.media.MediaCodec#getRequiredResources"})
    public void testConcurrentMaxInstancesDynamic() throws IOException, InterruptedException {
        Assume.assumeTrue("Skipping, intended for devices the board first sdk >= 202604",
                BOARD_FIRST_SDK_IS_AT_LEAST_202604);
        mActivityRule.getScenario().onActivity(activity -> mDynamicActivity = activity);
        validateMaxInstances(mCodecName, mMediaType, true, true);
    }
}
