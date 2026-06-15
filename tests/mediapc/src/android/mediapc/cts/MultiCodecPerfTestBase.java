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

import static android.media.MediaCodecInfo.CodecCapabilities.FEATURE_SecurePlayback;
import static android.mediapc.cts.CodecDecoderPerformanceClassTestBase.WIDEVINE_UUID;
import static android.mediapc.cts.common.CodecMetrics.getMetrics;
import static android.mediav2.common.cts.CodecTestBase.getCodecCapabilities;
import static android.mediav2.common.cts.CodecTestBase.selectHardwareCodecs;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecInfo.VideoCapabilities.PerformancePoint;
import android.media.MediaDrm;
import android.media.MediaFormat;
import android.media.UnsupportedSchemeException;
import android.mediapc.cts.common.AutoConstants;
import android.mediapc.cts.common.CodecMetrics;
import android.mediapc.cts.common.Utils;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.util.Log;
import android.util.Pair;

import org.junit.Assume;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public class MultiCodecPerfTestBase {
    private static final String LOG_TAG = MultiCodecPerfTestBase.class.getSimpleName();
    static final boolean[] boolStates = {true, false};
    static final int REQUIRED_MIN_CONCURRENT_INSTANCES = 6;
    static final int REQUIRED_MIN_CONCURRENT_INSTANCES_MPC_10 = 2;
    static final int REQUIRED_MIN_CONCURRENT_INSTANCES_MPC_20 = 4;
    static final int REQUIRED_MIN_CONCURRENT_INSTANCES_FOR_VP9 = 2;
    static final int REQUIRED_MIN_CONCURRENT_SECURE_INSTANCES = 2;
    static final int REQUIRED_MIN_CONCURRENT_4K_DECODER_INSTANCES = 3;
    static final int REQUIRED_MIN_CONCURRENT_4K_ENCODER_INSTANCES = 2;
    static final int REQUIRED_MIN_CONCURRENT_1080_DECODER_INSTANCES =
            REQUIRED_MIN_CONCURRENT_INSTANCES - REQUIRED_MIN_CONCURRENT_4K_DECODER_INSTANCES;
    static final int REQUIRED_MIN_CONCURRENT_1080_ENCODER_INSTANCES =
            REQUIRED_MIN_CONCURRENT_INSTANCES - REQUIRED_MIN_CONCURRENT_4K_ENCODER_INSTANCES;
    static final ArrayList<String> MEDIAPC_CONCURRENT_CODECS_R = new ArrayList<>(
            Arrays.asList(MediaFormat.MIMETYPE_VIDEO_AVC, MediaFormat.MIMETYPE_VIDEO_HEVC));
    static final ArrayList<String> MEDIAPC_CONCURRENT_CODECS = new ArrayList<>(
            Arrays.asList(MediaFormat.MIMETYPE_VIDEO_AVC, MediaFormat.MIMETYPE_VIDEO_HEVC,
                    MediaFormat.MIMETYPE_VIDEO_VP9, MediaFormat.MIMETYPE_VIDEO_AV1));

    static ArrayList<String> mMediaTypeList = new ArrayList<>();
    static Map<String, String> mTestFiles = new HashMap<>();
    static Map<String, String> m720pTestFiles = new HashMap<>();
    static Map<String, String> m1080pTestFiles = new HashMap<>();
    static Map<String, String> m2160pPc14TestFiles = new HashMap<>();
    static Map<String, String> m2160pPc1410bitTestFiles = new HashMap<>();
    static Map<String, String> m1080pWidevineTestFiles = new HashMap<>();
    static Map<String, String> m1080pWidevine10bitTestFiles = new HashMap<>();
    static Map<String, String> m2160pPc14WidevineTestFiles = new HashMap<>();
    static Map<String, String> m2160pPc1410bitWidevineTestFiles = new HashMap<>();

    static {
        mMediaTypeList.add(MediaFormat.MIMETYPE_VIDEO_AVC);
        mMediaTypeList.add(MediaFormat.MIMETYPE_VIDEO_HEVC);

        m720pTestFiles.put(MediaFormat.MIMETYPE_VIDEO_AVC, "bbb_1280x720_3mbps_30fps_avc.mp4");
        m720pTestFiles.put(MediaFormat.MIMETYPE_VIDEO_HEVC, "bbb_1280x720_3mbps_30fps_hevc.mp4");

        // Test VP9 and AV1 as well when performance class is other than Build.VERSION_CODES.R
        if (Utils.getPerfClass() != Build.VERSION_CODES.R) {
            mMediaTypeList.add(MediaFormat.MIMETYPE_VIDEO_VP9);
            mMediaTypeList.add(MediaFormat.MIMETYPE_VIDEO_AV1);

            m720pTestFiles.put(MediaFormat.MIMETYPE_VIDEO_VP9, "bbb_1280x720_3mbps_30fps_vp9.webm");
            m720pTestFiles.put(MediaFormat.MIMETYPE_VIDEO_AV1, "bbb_1280x720_3mbps_30fps_av1.mp4");
        }
        m1080pTestFiles.put(MediaFormat.MIMETYPE_VIDEO_AVC, "bbb_1920x1080_6mbps_30fps_avc.mp4");
        m1080pTestFiles.put(MediaFormat.MIMETYPE_VIDEO_HEVC, "bbb_1920x1080_4mbps_30fps_hevc.mp4");
        m1080pTestFiles.put(MediaFormat.MIMETYPE_VIDEO_VP9, "bbb_1920x1080_4mbps_30fps_vp9.webm");
        m1080pTestFiles.put(MediaFormat.MIMETYPE_VIDEO_AV1, "bbb_1920x1080_4mbps_30fps_av1.mp4");

        m2160pPc14TestFiles.put(MediaFormat.MIMETYPE_VIDEO_AVC,
                "bbb_3840x2160_18mbps_30fps_avc.mp4");
        m2160pPc14TestFiles.put(MediaFormat.MIMETYPE_VIDEO_HEVC,
                "bbb_3840x2160_12mbps_30fps_hevc.mp4");
        m2160pPc14TestFiles.put(MediaFormat.MIMETYPE_VIDEO_VP9,
                "bbb_3840x2160_12mbps_30fps_vp9.webm");
        // Limit AV1 4k tests to 1080p as per PC14 requirements
        m2160pPc14TestFiles.put(MediaFormat.MIMETYPE_VIDEO_AV1,
                "bbb_1920x1080_4mbps_30fps_av1.mp4");

        m2160pPc1410bitTestFiles.put(MediaFormat.MIMETYPE_VIDEO_HEVC,
                "bbb_3840x2160_12mbps_30fps_hevc_10bit.mp4");
        m2160pPc1410bitTestFiles.put(MediaFormat.MIMETYPE_VIDEO_VP9,
                "bbb_3840x2160_12mbps_30fps_vp9_10bit.webm");
        // Limit AV1 4k tests to 1080p as per PC14 requirements
        m2160pPc1410bitTestFiles.put(MediaFormat.MIMETYPE_VIDEO_AV1,
                "bbb_1920x1080_4mbps_30fps_av1_10bit.mp4");

        m1080pWidevineTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_AVC, "bbb_1920x1080_6mbps_30fps_avc_cenc.mp4");
        m1080pWidevineTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_HEVC, "bbb_1920x1080_4mbps_30fps_hevc_cenc.mp4");
        m1080pWidevineTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_VP9, "bbb_1920x1080_4mbps_30fps_vp9_cenc.webm");
        m1080pWidevineTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_AV1, "bbb_1920x1080_4mbps_30fps_av1_cenc.mp4");

        m1080pWidevine10bitTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_HEVC,
                        "bbb_1920x1080_4mbps_30fps_hevc_10bit_cenc.mp4");
        m1080pWidevine10bitTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_VP9,
                        "bbb_1920x1080_4mbps_30fps_vp9_10bit_cenc.webm");
        m1080pWidevine10bitTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_AV1,
                        "bbb_1920x1080_4mbps_30fps_av1_10bit_cenc.mp4");

        m2160pPc14WidevineTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_AVC, "bbb_3840x2160_18mbps_30fps_avc_cenc.mp4");
        m2160pPc14WidevineTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_HEVC, "bbb_3840x2160_12mbps_30fps_hevc_cenc.mp4");
        m2160pPc14WidevineTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_VP9, "bbb_3840x2160_12mbps_30fps_vp9_cenc.webm");
        // Limit AV1 4k tests to 1080p as per PC14 requirements
        m2160pPc14WidevineTestFiles
                .put(MediaFormat.MIMETYPE_VIDEO_AV1, "bbb_1920x1080_4mbps_30fps_av1_cenc.mp4");

        m2160pPc1410bitWidevineTestFiles.put(MediaFormat.MIMETYPE_VIDEO_HEVC,
                "bbb_3840x2160_12mbps_30fps_hevc_10bit_cenc.mp4");
        // Limit AV1 4k tests to 1080p as per PC14 requirements
        m2160pPc1410bitWidevineTestFiles.put(MediaFormat.MIMETYPE_VIDEO_AV1,
                "bbb_1920x1080_4mbps_30fps_av1_10bit_cenc.mp4");
    }

    String mMediaType;
    String mTestFile;
    final boolean mIsAsync;

    public MultiCodecPerfTestBase(String mediaType, String testFile, boolean isAsync) {
        mMediaType = mediaType;
        mTestFile = testFile;
        mIsAsync = isAsync;
    }

    // Returns the list of hardware codecs for given mediaType
    public static ArrayList<String> getHardwareCodecsForMediaTypes(String mediaType,
                                       boolean isEncoder) {
        return getHardwareCodecsForMediaTypes(mediaType, isEncoder, false);
    }

    public static ArrayList<String> getHardwareCodecsForMediaTypes(String mediaType,
            boolean isEncoder, boolean allCodecs) {
        // All the multi-instance tests are limited to codecs that support at least 1280x720 @ 30fps
        // This will exclude hevc constant quality encoders that are limited to max resolution of
        // 512x512
        MediaFormat fmt = MediaFormat.createVideoFormat(mediaType, 1280, 720);
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
        ArrayList<MediaFormat> formatsList = new ArrayList<>();
        formatsList.add(fmt);
        return selectHardwareCodecs(mediaType, formatsList, null, isEncoder, allCodecs);
    }

    static boolean isRCodec(String mediaType) {
        return isRCodec(mediaType, mediaType);
    }

    static boolean isRCodec(String mediaType1, String mediaType2) {
        return MEDIAPC_CONCURRENT_CODECS_R.contains(mediaType1)
                && MEDIAPC_CONCURRENT_CODECS_R.contains(mediaType2);
    }

    static boolean isMPCCodec(String mediaType) {
        return isMPCCodec(mediaType, mediaType);
    }

    static boolean isMPCCodec(String mediaType1, String mediaType2) {
        return MEDIAPC_CONCURRENT_CODECS.contains(mediaType1)
                && MEDIAPC_CONCURRENT_CODECS.contains(mediaType2);
    }

    static boolean isVP9Codec(String mediaType) {
        return isVP9Codec(mediaType, mediaType);
    }

    static boolean isVP9Codec(String mediaType1, String mediaType2) {
        return MediaFormat.MIMETYPE_VIDEO_VP9.equalsIgnoreCase(mediaType1)
                || MediaFormat.MIMETYPE_VIDEO_VP9.equalsIgnoreCase(mediaType2);
    }

    protected CodecMetrics invokeWithThread(int maxInstances, Collection<? extends
            Callable<CodecMetrics>> testList) throws ExecutionException, InterruptedException {
        double measuredParams = 0;
        double framesDroppedPerSecond = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(maxInstances)) {
            List<Future<CodecMetrics>> resultList = pool.invokeAll(testList, 60, TimeUnit.SECONDS);
            for (Future<CodecMetrics> result : resultList) {
                if (result.isCancelled()) {
                    return getMetrics(0.0, 0.0);
                }
                CodecMetrics metrics = result.get();
                measuredParams += metrics.fps();
                framesDroppedPerSecond += metrics.fdps();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return getMetrics(0.0, 0.0);
        }
        return getMetrics(measuredParams, framesDroppedPerSecond);
    }

    // Returns the max number of 30 fps instances that the given list of mediaTypeCodecPairs
    // supports. It also checks that the each codec supports a PerformancePoint that covers
    // required number of 30 fps instances.
    public int checkAndGetMaxSupportedInstancesForCodecCombinations(int height, int width,
            ArrayList<Pair<String, String>> mediaTypeCodecPairs, boolean isEncoder,
            int requiredMinInstances) throws IOException {
        int[] maxInstances = new int[mediaTypeCodecPairs.size()];
        int[] maxFrameRates = new int[mediaTypeCodecPairs.size()];
        int[] maxMacroBlockRates = new int[mediaTypeCodecPairs.size()];
        int[] maxFrameRates1080p = new int[mediaTypeCodecPairs.size()];
        int[] maxMacroBlockRates1080p = new int[mediaTypeCodecPairs.size()];
        int required4kInstances = isEncoder ? REQUIRED_MIN_CONCURRENT_4K_ENCODER_INSTANCES :
                REQUIRED_MIN_CONCURRENT_4K_DECODER_INSTANCES;
        // when testing secure codecs limit 4k to 2 instances
        if (requiredMinInstances < REQUIRED_MIN_CONCURRENT_INSTANCES) {
            required4kInstances = REQUIRED_MIN_CONCURRENT_SECURE_INSTANCES;
        }
        int required1080pInstances = requiredMinInstances - required4kInstances;
        int loopCount = 0;
        for (Pair<String, String> mediaTypeCodecPair : mediaTypeCodecPairs) {
            MediaCodecInfo.CodecCapabilities cap =
                    getCodecCapabilities(mediaTypeCodecPair.second, mediaTypeCodecPair.first);
            assertNotNull("did not receive capabilities for codec: " + mediaTypeCodecPair.second
                        + ", media type: " + mediaTypeCodecPair.first + "\n", cap);
            List<PerformancePoint> pps = cap.getVideoCapabilities().getSupportedPerformancePoints();
            assertTrue(pps.size() > 0);

            boolean hasAV1 = mediaTypeCodecPair.first.equals(MediaFormat.MIMETYPE_VIDEO_AV1);
            int requiredFrameRate =
                    height > 1080 ? required4kInstances * 30 : requiredMinInstances * 30;
            int requiredFrameRate1080p = required1080pInstances * 30;

            maxInstances[loopCount] = cap.getMaxSupportedInstances();
            PerformancePoint PPRes;
            if (hasAV1 && height > 1080) {
                // For 4k tests, if the codec is AV1 limit it to 1080p as per PC14 requirements
                PPRes = new PerformancePoint(1920, 1080, requiredFrameRate);
            } else {
                PPRes = new PerformancePoint(width, height, requiredFrameRate);
            }
            PerformancePoint PPRes1080p =
                    new PerformancePoint(1920, 1080, requiredFrameRate1080p + requiredFrameRate);

            maxMacroBlockRates[loopCount] = 0;
            boolean supportsResolutionPerformance = false;
            boolean supportsResolutionPerformance1080p = false;
            for (PerformancePoint pp : pps) {
                if (pp.covers(PPRes)) {
                    supportsResolutionPerformance = true;
                    if (pp.getMaxMacroBlockRate() > maxMacroBlockRates[loopCount]) {
                        maxMacroBlockRates[loopCount] = (int) pp.getMaxMacroBlockRate();
                        maxFrameRates[loopCount] = pp.getMaxFrameRate();
                    }
                }
                if (height > 1080 && pp.covers(PPRes1080p)) {
                    supportsResolutionPerformance1080p = true;
                    if (pp.getMaxMacroBlockRate() > maxMacroBlockRates1080p[loopCount]) {
                        maxMacroBlockRates1080p[loopCount] = (int) pp.getMaxMacroBlockRate();
                        maxFrameRates1080p[loopCount] = pp.getMaxFrameRate();
                    }
                }
            }
            if (!supportsResolutionPerformance) {
                Log.e(LOG_TAG,
                        "Codec " + mediaTypeCodecPair.second + " doesn't support " + height + "p/"
                                + requiredFrameRate + " performance point");
                return 0;
            }
            if (height > 1080 && !supportsResolutionPerformance1080p) {
                Log.e(LOG_TAG, "Codec " + mediaTypeCodecPair.second + " doesn't support 1080p/"
                        + requiredFrameRate1080p + " performance point");
                return 0;
            }
            loopCount++;
        }

        // Calculate how many 30fps max instances it can support from it's mMaxFrameRate
        // amd maxMacroBlockRate. (assuming 16x16 macroblocks)
        if (height > 1080) {
            int i = 0;
            for (Pair<String, String> mediaTypeCodecPair : mediaTypeCodecPairs) {
                boolean hasAV1 = mediaTypeCodecPair.first.equals(MediaFormat.MIMETYPE_VIDEO_AV1);

                // Limit AV1 4k to 1920x1080 as per PC14 requirements
                int blocksIn4k = hasAV1 ? (1920 / 16) * (1088 / 16) : (3840 / 16) * (2160 / 16);
                int blocksPerSecond4k = blocksIn4k * 30;
                int instances4k = Math.min((int) (maxFrameRates[i] / 30.0),
                        (int) (maxMacroBlockRates[i] / blocksPerSecond4k));
                instances4k = Math.min(instances4k, maxInstances[i]);
                if (instances4k < required4kInstances) {
                    Log.e(LOG_TAG, "Less than required 4k instances supported.");
                    return 0;
                }

                int blocksIn1080p = (1920 / 16) * (1088 / 16);
                int blocksPerSecond1080p = blocksIn1080p * 30;
                int instances1080p = Math.min((int) (maxFrameRates1080p[i] / 30.0),
                        (int) (maxMacroBlockRates1080p[i] / blocksPerSecond1080p));
                instances1080p = Math.min(instances1080p, maxInstances[i]);
                if (instances1080p < required1080pInstances) {
                    Log.e(LOG_TAG, "Less than required 1080p instances supported.");
                    return 0;
                }

                int totalBlockRates =
                        (blocksIn4k * required4kInstances + blocksIn1080p * required1080pInstances)
                                * 30;
                if (totalBlockRates > Math.max(maxMacroBlockRates[i], maxMacroBlockRates1080p[i])) {
                    return 0;
                }
                i++;
            }
            return required4kInstances + required1080pInstances;
        }

        Arrays.sort(maxInstances);
        Arrays.sort(maxFrameRates);
        Arrays.sort(maxMacroBlockRates);
        int minOfMaxInstances = maxInstances[0];
        int minOfMaxFrameRates = maxFrameRates[0];
        int minOfMaxMacroBlockRates = maxMacroBlockRates[0];

        return Math.min(minOfMaxInstances, Math.min((int) (minOfMaxFrameRates / 30.0),
                (int) (minOfMaxMacroBlockRates / (((width + 15) / 16) * ((height + 15) / 16))
                        / 30.0)));
    }

    public int getRequiredMinConcurrentInstances720p(boolean hasVP9) throws IOException {
        int perfClass = Utils.getPerfClass();

        if (perfClass == AutoConstants.MPC_10) {
            return REQUIRED_MIN_CONCURRENT_INSTANCES_MPC_10;
        } else if (perfClass == AutoConstants.MPC_20) {
            return REQUIRED_MIN_CONCURRENT_INSTANCES_MPC_20;
        }

        // Below T, VP9 requires 60 fps at 720p and minimum of 2 instances
        if (Utils.isBeforeTPerfClass() && hasVP9) {
            return REQUIRED_MIN_CONCURRENT_INSTANCES_FOR_VP9;
        }
        return REQUIRED_MIN_CONCURRENT_INSTANCES;
    }

    boolean isSecureSupportedCodec(String codecName, String mediaType) throws IOException {
        boolean isSecureSupported;
        MediaCodecInfo.CodecCapabilities codecCapabilities =
                        getCodecCapabilities(codecName, mediaType);
        assertNotNull("did not receive capabilities for codec: " + codecName
                        + ", media type: " + mediaType + "\n", codecCapabilities);
        isSecureSupported = codecCapabilities.isFeatureSupported(FEATURE_SecurePlayback);
        return isSecureSupported;
    }

    boolean isWidevineSupported() {
        return MediaDrm.isCryptoSchemeSupported(WIDEVINE_UUID);
    }

    boolean isWidevineL1Supported() throws UnsupportedSchemeException {
        boolean isL1Supported = false;
        if (isWidevineSupported()) {
            MediaDrm mediaDrm = new MediaDrm(WIDEVINE_UUID);
            isL1Supported = mediaDrm.getPropertyString("securityLevel").equals("L1");
            mediaDrm.close();
        }
        return isL1Supported;
    }

    boolean isInternetAvailable() {
        Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        NetworkCapabilities cap = cm.getNetworkCapabilities(cm.getActiveNetwork());
        if (cap == null) return false;
        return cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    boolean meetsSecureDecodePreconditions() throws UnsupportedSchemeException {
        Assume.assumeTrue("Skipping secure decoder performance tests as Widevine is not supported",
                isWidevineSupported());

        if (Utils.isTPerfClass()) {
            assertTrue("If Widevine is supported, L1 support is required for media performance " +
                            "class T devices",
                    isWidevineL1Supported());
            assertTrue("Test requires internet connection for validating secure decoder " +
                            "requirements for media performance class T devices",
                    isInternetAvailable());
            return true;
        }

        return isWidevineL1Supported() && isInternetAvailable();
    }

    /**
     * Helper subclass of {@link Pair} that formats the string representation of a pair using an
     * underscore instead of a space, preventing spaces in parameterized test names.
     */
    public static class MediaTypeCodecPair<F, S> extends Pair<F, S> {
        public MediaTypeCodecPair(F first, S second) {
            super(first, second);
        }

        /** Convenience method to create a new {@link MediaTypeCodecPair} instance. */
        public static <A, B> MediaTypeCodecPair<A, B> create(A a, B b) {
            return new MediaTypeCodecPair<>(a, b);
        }

        @Override
        public String toString() {
            return "Pair{" + first + "_" + second + "}";
        }
    }
}
