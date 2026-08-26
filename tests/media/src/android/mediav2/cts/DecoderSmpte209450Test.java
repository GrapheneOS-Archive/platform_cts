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

package android.mediav2.cts;

import android.media.MediaFormat;
import android.media.codec.Flags;
import android.mediav2.common.cts.HDRDecoderTestBase;
import android.os.Build;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.filters.SmallTest;

import com.android.compatibility.common.util.CddTest;

import org.junit.Assume;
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
import java.util.Map;

/**
 * Test for dynamic HDR info support in video decoder components. The dynamic HDR info is set to the
 * MediaFormat, configured to the codec via setParameters() while running, and checked for existence
 * in the output format. It does not exist in the video bitstream.
 */
@RunWith(Parameterized.class)
@RequiresFlagsEnabled(Flags.FLAG_AGTM_METADATA)
public class DecoderSmpte209450Test extends HDRDecoderTestBase {
    private static final String LOG_TAG = DecoderSmpte209450Test.class.getSimpleName();
    private static final String MEDIA_DIR = WorkDir.getMediaDirString();

    public static final HashMap<Long, String> HDR_ST2094_50_INFO_24FPS = new HashMap<>();
    public static final HashMap<Long, String> HDR_ST2094_50_INFO_30FPS = new HashMap<>();

    static {
        HDR_ST2094_50_INFO_24FPS.put(0L, HDR_ST2094_50_INFO_SCENE_A);
        HDR_ST2094_50_INFO_24FPS.put(333333L, HDR_ST2094_50_INFO_SCENE_B);
        HDR_ST2094_50_INFO_24FPS.put(833333L, HDR_ST2094_50_INFO_SCENE_C);
        HDR_ST2094_50_INFO_24FPS.put(1250000L, HDR_ST2094_50_INFO_SCENE_D);

        HDR_ST2094_50_INFO_30FPS.put(0L, HDR_ST2094_50_INFO_SCENE_A);
        HDR_ST2094_50_INFO_30FPS.put(500000L, HDR_ST2094_50_INFO_SCENE_B);
        HDR_ST2094_50_INFO_30FPS.put(1000000L, HDR_ST2094_50_INFO_SCENE_C);
        HDR_ST2094_50_INFO_30FPS.put(1500000L, HDR_ST2094_50_INFO_SCENE_D);
    }

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    private final Map<Long, String> mHDRDynamicInfoContainer;
    private final String mHDRDynamicInfoKey;

    @BeforeClass
    public static void setUpClass() {
        // Build.VERSION.SDK_INT_FULL is only available on SDK 36+.
        boolean isAtLeastCinnamonBun2 = Build.VERSION.SDK_INT >= 36
                && (Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2);
        Assume.assumeTrue(
                "Skipping: Test requires Android 17 minor release 2", isAtLeastCinnamonBun2);
    }

    public DecoderSmpte209450Test(
            String codecName,
            String mediaType,
            String testFile,
            Map<Long, String> hdrDynamicInfoContainer,
            String hdrDynamicInfoKey,
            String allTestParams) {
        super(codecName, mediaType, MEDIA_DIR + testFile, allTestParams);
        mHDRDynamicInfoContainer = hdrDynamicInfoContainer;
        mHDRDynamicInfoKey = hdrDynamicInfoKey;
    }

    @Parameterized.Parameters(name = "{index}_{0}_{1}_{4}")
    public static Collection<Object[]> input() {
        final boolean isEncoder = false;
        final boolean needAudio = false;
        final boolean needVideo = true;
        final List<Object[]> exhaustiveArgsList =
                new ArrayList<>(
                        Arrays.asList(
                                new Object[][] {
                                    {
                                        MediaFormat.MIMETYPE_VIDEO_HEVC,
                                        "cosmat_640x360_24fps_crf22_hevc_10bit_nob.mkv",
                                        HDR_ST2094_50_INFO_24FPS,
                                        MediaFormat.KEY_HDR_ST2094_50_INFO
                                    },
                                    {
                                        MediaFormat.MIMETYPE_VIDEO_AV1,
                                        "cosmat_640x360_24fps_512kbps_av1_10bit.mkv",
                                        HDR_ST2094_50_INFO_24FPS,
                                        MediaFormat.KEY_HDR_ST2094_50_INFO
                                    },
                                    {
                                        MediaFormat.MIMETYPE_VIDEO_VP9,
                                        "cosmat_640x360_24fps_crf22_vp9_10bit.mkv",
                                        HDR_ST2094_50_INFO_24FPS,
                                        MediaFormat.KEY_HDR_ST2094_50_INFO
                                    },
                                    // Test case with B-frames to verify metadata association
                                    // when input (decode) order differs from output (presentation)
                                    // order.
                                    {
                                        MediaFormat.MIMETYPE_VIDEO_HEVC,
                                        "cosmat_640x360_24fps_crf22_hevc_10bit_2b.mkv",
                                        HDR_ST2094_50_INFO_24FPS,
                                        MediaFormat.KEY_HDR_ST2094_50_INFO
                                    },
                                    // SDR video case to verify that dynamic HDR metadata is still
                                    // propagated
                                    // correctly (handled locally) even if the stream/codec is SDR.
                                    {
                                        MediaFormat.MIMETYPE_VIDEO_AVC,
                                        "bbb_800x640_768kbps_30fps_avc_nob.mp4",
                                        HDR_ST2094_50_INFO_30FPS,
                                        MediaFormat.KEY_HDR_ST2094_50_INFO
                                    },
                                    {
                                        MediaFormat.MIMETYPE_VIDEO_HEVC,
                                        "bbb_800x640_768kbps_30fps_hevc_nob.mp4",
                                        HDR_ST2094_50_INFO_30FPS,
                                        MediaFormat.KEY_HDR_ST2094_50_INFO
                                    },
                                    {
                                        MediaFormat.MIMETYPE_VIDEO_AV1,
                                        "bbb_800x640_768kbps_30fps_av1.webm",
                                        HDR_ST2094_50_INFO_30FPS,
                                        MediaFormat.KEY_HDR_ST2094_50_INFO
                                    },
                                    {
                                        MediaFormat.MIMETYPE_VIDEO_VP9,
                                        "bbb_800x640_768kbps_30fps_vp9.webm",
                                        HDR_ST2094_50_INFO_30FPS,
                                        MediaFormat.KEY_HDR_ST2094_50_INFO
                                    },
                                }));
        return prepareParamList(exhaustiveArgsList, isEncoder, needAudio, needVideo, false);
    }

    @SmallTest
    @Test(timeout = PER_TEST_TIMEOUT_SMALL_TEST_MS)
    @CddTest(requirements = {"5.3.5/C-3-1", "5.3.7/C-4-1", "5.3.9/C-3-1"})
    public void testHDRInfo() throws IOException, InterruptedException {
        setDynamicInfoKey(mHDRDynamicInfoKey);
        validateHDRInfo(null, null, mHDRDynamicInfoContainer, mHDRDynamicInfoContainer);
    }

}
