/*
 * Copyright (C) 2022 The Android Open Source Project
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

import static android.media.MediaCodecInfo.CodecCapabilities.COLOR_Format32bitABGR2101010;
import static android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface;
import static android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible;
import static android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedPlanar;
import static android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedSemiPlanar;
import static android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar;
import static android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar;
import static android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010;
import static android.media.MediaCodecInfo.CodecCapabilities.FEATURE_DynamicColorAspects;
import static android.media.MediaCodecInfo.CodecCapabilities.FEATURE_HdrEditing;
import static android.media.MediaCodecInfo.CodecCapabilities.FEATURE_HlgEditing;
import static android.media.codec.Flags.FLAG_DYNAMIC_COLOR_ASPECTS;
import static android.media.codec.Flags.FLAG_IN_PROCESS_SW_AUDIO_CODEC;
import static android.media.codec.Flags.hlgEditing;
import static android.mediav2.common.cts.CodecTestBase.BOARD_FIRST_SDK_IS_AT_LEAST_202404;
import static android.mediav2.common.cts.CodecTestBase.BOARD_FIRST_SDK_IS_AT_LEAST_202604;
import static android.mediav2.common.cts.CodecTestBase.BOARD_SDK_IS_AFTER_202504;
import static android.mediav2.common.cts.CodecTestBase.BOARD_SDK_IS_AT_LEAST_T;
import static android.mediav2.common.cts.CodecTestBase.FIRST_SDK_IS_AT_LEAST_T;
import static android.mediav2.common.cts.CodecTestBase.IS_AFTER_B;
import static android.mediav2.common.cts.CodecTestBase.IS_AT_LEAST_V;
import static android.mediav2.common.cts.CodecTestBase.IS_HDR_CAPTURE_SUPPORTED;
import static android.mediav2.common.cts.CodecTestBase.PROFILE_MAP;
import static android.mediav2.common.cts.CodecTestBase.VNDK_IS_AT_LEAST_T;
import static android.mediav2.common.cts.CodecTestBase.canDisplaySupportHDRContent;
import static android.mediav2.common.cts.CodecTestBase.codecFilter;
import static android.mediav2.common.cts.CodecTestBase.codecPrefix;
import static android.mediav2.common.cts.CodecTestBase.compileRequestedMediaTypeList;
import static android.mediav2.common.cts.CodecTestBase.isFeatureSupported;
import static android.mediav2.common.cts.CodecTestBase.mediaTypePrefix;
import static android.mediav2.common.cts.CodecTestBase.mediaTypeSelKeys;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.media.MediaCodecInfo;
import android.media.MediaCodecInfo.CodecProfileLevel;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.cts.TestUtils;
import android.mediav2.common.cts.CodecTestBase;
import android.os.Build;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;
import android.util.Range;
import android.util.Size;

import androidx.test.filters.SdkSuppress;
import androidx.test.filters.SmallTest;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.MediaUtils;
import com.android.compatibility.common.util.VsrTest;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Check if information advertised by components are in accordance with its peripherals. The
 * scope of this test is to only check if the information advertised is ok. Their functionality
 * however is not verified here.
 */
@SmallTest
@RunWith(Parameterized.class)
public class CodecInfoTest {
    private static final String LOG_TAG = CodecInfoTest.class.getSimpleName();

    public String mMediaType;
    public String mCodecName;
    public MediaCodecInfo mCodecInfo;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    public CodecInfoTest(String mediaType, String codecName, MediaCodecInfo codecInfo) {
        mMediaType = mediaType;
        mCodecName = codecName;
        mCodecInfo = codecInfo;
    }

    /**
     * Parameter Map:
     * 0: mediaType
     * 1: codecName
     */
    @Parameterized.Parameters(name = "{0}_{1}")
    public static Collection<Object[]> input() {
        final List<Object[]> argsList = new ArrayList<>();
        MediaCodecList codecList = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        ArrayList<String> testMediaTypes =
                mediaTypeSelKeys != null ? compileRequestedMediaTypeList() : null;
        for (MediaCodecInfo codecInfo : codecList.getCodecInfos()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && codecInfo.isAlias()) {
                continue;
            }
            String codecName = codecInfo.getName();
            if (!TestUtils.isTestableCodecInCurrentMode(codecName)) {
                Log.v(LOG_TAG, "codec " + codecName + " skipped in mode "
                                + TestUtils.currentTestModeName());
                continue;
            }
            if (codecPrefix != null && !codecName.startsWith(codecPrefix)
                    || (codecFilter != null && !codecFilter.matcher(codecName).matches())) {
                continue;
            }
            String[] types = codecInfo.getSupportedTypes();
            for (String type : types) {
                if ((mediaTypePrefix != null && !type.startsWith(mediaTypePrefix))
                        || (testMediaTypes != null && !testMediaTypes.contains(type))) {
                    continue;
                }
                argsList.add(new Object[]{type, codecName, codecInfo});
            }
        }
        return argsList;
    }

    /**
     * Checks if the video codecs available on the device advertise support for at least one
     * profile. The ability to encode / decode clips of that profile is beyond the scope of the
     * test. The test only checks if at least one profile is advertised.
     */
    // Some devices running versions older than Android V fail this test.
    // As this requirement was not enforced earlier, limit the test to Android V and above.
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @ApiTest(apis = "android.media.MediaCodecInfo.CodecCapabilities#profileLevels")
    @Test
    public void testCodecProfileSupport() {
        // AC4 profile mapping was done during Android B which makes some vendors unable to update
        // the image. Therefore, these tests are gated under BOARD_SDK_IS_AFTER_202504 for ac4
        // component. For details refer b/462484279
        if (mMediaType.equalsIgnoreCase(MediaFormat.MIMETYPE_AUDIO_AC4)) {
            Assume.assumeTrue("Test requires vendor partition to be > 202504 for ac4 component",
                    BOARD_SDK_IS_AFTER_202504);
        }
        if (mMediaType.equalsIgnoreCase(MediaFormat.MIMETYPE_AUDIO_IAMF)) {
            // TODO (b/440618955)
            // iamf incorrect profile mapping has been fixed in 25Q4 which is not part
            // of mainline module. hence limiting the test to run from build versions > BAKLAVA
            Assume.assumeTrue("Test requires build version greater than Baklava to run",
                    IS_AFTER_B);
        }
        MediaCodecInfo.CodecCapabilities caps = mCodecInfo.getCapabilitiesForType(mMediaType);
        assertNotNull(mCodecName + " did not provide capabilities \n", caps);
        Assume.assumeTrue("Test is not applicable for media types with no profile list",
                PROFILE_MAP.get(mMediaType) != null);
        assertTrue(mCodecName + " did not advertise any profile", caps.profileLevels.length > 0);
        int[] profileArray = PROFILE_MAP.get(mMediaType);
        boolean hasStandardProfile = false;
        for (CodecProfileLevel pl : caps.profileLevels) {
            if (IntStream.of(profileArray).anyMatch(x -> x == pl.profile)) {
                hasStandardProfile = true;
                break;
            }
        }
        assertTrue(mCodecName + " does not contain at least one standard profile",
                hasStandardProfile);
    }

    /**
     * Checks if the video codecs available on the device advertise support for mandatory color
     * formats. The test only checks if the decoder/encoder is advertising the required color
     * format. It doesn't verify if it actually supports by decoding/encoding.
     */
    @CddTest(requirements = {"5.1.7/C-1-2", "5.1.7/C-1-3", "5.12/C-6-5", "5.12/C-7-1",
            "5.12/C-7-3"})
    @VsrTest(requirements = {"VSR-4.4-011"})
    @Test
    public void testColorFormatSupport() {
        Assume.assumeTrue("Test is applicable for video codecs", mMediaType.startsWith("video/"));
        MediaCodecInfo.CodecCapabilities caps = mCodecInfo.getCapabilitiesForType(mMediaType);
        assertFalse(mCodecInfo.getName() + " does not support COLOR_FormatYUV420Flexible",
                IntStream.of(caps.colorFormats)
                        .noneMatch(x -> x == COLOR_FormatYUV420Flexible));

        assertFalse(mCodecInfo.getName()
                        + " does not support at least one of planar or semi planar yuv 420 888",
                IntStream.of(caps.colorFormats)
                        .noneMatch(x -> x == COLOR_FormatYUV420PackedPlanar)
                        && IntStream.of(caps.colorFormats)
                        .noneMatch(x -> x == COLOR_FormatYUV420Planar)
                        && IntStream.of(caps.colorFormats)
                        .noneMatch(x -> x == COLOR_FormatYUV420PackedSemiPlanar)
                        && IntStream.of(caps.colorFormats)
                        .noneMatch(x -> x == COLOR_FormatYUV420SemiPlanar));

        boolean canHandleHdr = CodecTestBase.doesCodecSupportHDRProfile(mCodecName, mMediaType);
        if (mCodecInfo.isEncoder()) {
            if (IS_HDR_CAPTURE_SUPPORTED && canHandleHdr) {
                assertFalse(mCodecInfo.getName()
                                + " supports HDR profile but does not support COLOR_FormatYUVP010",
                        IntStream.of(caps.colorFormats).noneMatch(x -> x == COLOR_FormatYUVP010));
            }

            // Encoders that support FEATURE_HdrEditing / FEATURE_HlgEditing, must support
            // ABGR2101010 color format and at least one HDR profile
            boolean hdrEditingSupported = caps.isFeatureSupported(FEATURE_HdrEditing);
            boolean hlgEditingSupported = (IS_AT_LEAST_V && hlgEditing())
                    ? caps.isFeatureSupported(FEATURE_HlgEditing) : false;
            if (hdrEditingSupported || hlgEditingSupported) {
                boolean abgr2101010Supported = IntStream.of(caps.colorFormats)
                        .anyMatch(x -> x == COLOR_Format32bitABGR2101010);
                assertTrue(mCodecName + " supports feature HdrEditing/HlgEditing, but does not"
                        + "  support COLOR_FormatABGR2101010 color formats.", abgr2101010Supported);
                assertTrue(mCodecName + " supports feature HdrEditing/HlgEditing, but does not"
                        + " support any HDR profiles.", canHandleHdr);
            }
        } else {
            if (((FIRST_SDK_IS_AT_LEAST_T && VNDK_IS_AT_LEAST_T && BOARD_SDK_IS_AT_LEAST_T)
                    || BOARD_FIRST_SDK_IS_AT_LEAST_202404) && canDisplaySupportHDRContent()
                    && canHandleHdr) {
                if (MediaUtils.isTv()) {
                    // Some TV devices support HDR10 display with VO instead of GPU. In this
                    // case, skip checking P010 on TV devices.
                    Assume.assumeFalse(mCodecInfo.getName()
                                    + " supports HDR profile but does not support "
                                    + "COLOR_FormatYUVP010. Skip checking on TV device",
                            IntStream.of(caps.colorFormats)
                                    .noneMatch(x -> x == COLOR_FormatYUVP010));
                } else {
                    assertFalse(mCodecInfo.getName()
                                    + " supports HDR profile but does not support "
                                    + "COLOR_FormatYUVP010",
                            IntStream.of(caps.colorFormats)
                                    .noneMatch(x -> x == COLOR_FormatYUVP010));
                }
            }
        }

        // COLOR_FormatSurface support is an existing requirement, but we did not
        // test for it before T.  We can not retroactively apply the higher standard to
        // devices that are already certified, so only test on devices luanching with T or later.
        if (FIRST_SDK_IS_AT_LEAST_T && VNDK_IS_AT_LEAST_T) {
            assertFalse(mCodecInfo.getName() + " does not support COLOR_FormatSurface",
                    IntStream.of(caps.colorFormats)
                            .noneMatch(x -> x == COLOR_FormatSurface));
        }
    }

    /**
     * For all the available regulard codecs on the device, the test checks
     * none of them are marked as suitable only for trusted content.
     */
    @Test
    @RequiresFlagsEnabled(FLAG_IN_PROCESS_SW_AUDIO_CODEC)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @ApiTest(apis = "android.media.MediaCodecInfo#getSecurityModel")
    public void testSecurityModel() {
        assertTrue("Codecs in REGULAR_CODECS list should have security model "
                 + "SANDBOXED or MEMORY_SAFE",
                List.of(MediaCodecInfo.SECURITY_MODEL_SANDBOXED,
                        MediaCodecInfo.SECURITY_MODEL_MEMORY_SAFE).contains(
                        mCodecInfo.getSecurityModel()));
    }

    /**
     * All decoders for compression technologies that were introduced since 2003 must support
     * dynamic color aspects feature on CHIPSETs that set ro.board.first_api_level to V or higher.
     */
    @RequiresFlagsEnabled(FLAG_DYNAMIC_COLOR_ASPECTS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @VsrTest(requirements = {"VSR-4.2-005.001"})
    @Test
    public void testDynamicColorAspectSupport() {
        Assume.assumeTrue("Test is applicable for video codecs", mMediaType.startsWith("video/"));
        Assume.assumeFalse("Test is applicable only for decoders", mCodecInfo.isEncoder());
        Assume.assumeTrue("Skipping, Only intended for coding technologies introduced since 2003.",
                CodecTestBase.isVideoCodingTechnology2003OrLater(mMediaType));
        Assume.assumeTrue("Skipping, Only intended for devices with board first_api_level >= V",
                BOARD_FIRST_SDK_IS_AT_LEAST_202404);
        assertTrue(mCodecName + " does not support FEATURE_DynamicColorAspects.",
                isFeatureSupported(mCodecName, mMediaType, FEATURE_DynamicColorAspects));
    }

    /**
     * Components advertising support for compression technologies that were introduced since 2003
     * must support a given resolution in both portrait and landscape mode.
     */
    @VsrTest(requirements = {"VSR-4.2-004.002"})
    @Test
    public void testResolutionSupport() {
        Assume.assumeTrue("Test is applicable for video codecs", mMediaType.startsWith("video/"));
        Assume.assumeTrue("Skipping, Only intended for coding technologies introduced since 2003.",
                CodecTestBase.isVideoCodingTechnology2003OrLater(mMediaType));
        Assume.assumeTrue("Skipping, Only intended for devices with SDK >= 202404",
                BOARD_FIRST_SDK_IS_AT_LEAST_202404);
        if (!isFeatureSupported(mCodecName, mMediaType, "can-swap-width-height")) {
            MediaCodecInfo.VideoCapabilities vCaps =
                    mCodecInfo.getCapabilitiesForType(mMediaType).getVideoCapabilities();
            Range<Integer> widths = vCaps.getSupportedWidths();
            Range<Integer> heights = vCaps.getSupportedHeights();
            assertEquals(mCodecName + " does not support identical size ranges. Width range "
                    + widths + " height range " + heights, widths, heights);
        }
    }

    /**
     * Components advertising support for compression technologies that were introduced since 2003
     * must support 1x1 alignment for vp8, av1 and 2x2 for avc, hevc and vp9.
     */
    @VsrTest(requirements = {"VSR-4.2-004.001"})
    @Test
    public void testAlignmentSupport() {
        Assume.assumeTrue("Test is applicable for video codecs", mMediaType.startsWith("video/"));
        Assume.assumeTrue("Skipping, Only intended for coding technologies introduced since 2003.",
                CodecTestBase.isVideoCodingTechnology2003OrLater(mMediaType));
        Assume.assumeTrue("Skipping, Only intended for devices with SDK >= 202404",
                BOARD_FIRST_SDK_IS_AT_LEAST_202404);
        MediaCodecInfo.VideoCapabilities vCaps =
                mCodecInfo.getCapabilitiesForType(mMediaType).getVideoCapabilities();
        int widthAlignment = vCaps.getWidthAlignment();
        int heightAlignment = vCaps.getHeightAlignment();
        switch (mMediaType) {
            case MediaFormat.MIMETYPE_VIDEO_AVC:
            case MediaFormat.MIMETYPE_VIDEO_HEVC:
            case MediaFormat.MIMETYPE_VIDEO_VP9:
                assertTrue(mCodecName + ", width alignment = " + widthAlignment
                        + " should be <= 2 ", widthAlignment <= 2);
                assertTrue(mCodecName + ", height alignment = " + heightAlignment
                        + " should be <= 2 ", heightAlignment <= 2);
                break;
            case MediaFormat.MIMETYPE_VIDEO_VP8:
            case MediaFormat.MIMETYPE_VIDEO_AV1:
                assertEquals(mCodecName + ", width alignment = " + widthAlignment
                        + "  should be equal to 1 ", 1, widthAlignment);
                assertEquals(mCodecName + ", height alignment = " + heightAlignment
                        + "  should be equal to 1 ", 1, heightAlignment);
                break;
        }
    }

    /**
     * Components advertising support for compression technologies that were introduced since 2003
     * must support a minimum resolution as indicated below:
     *
     * <p>Allowed minimum resolutions for decoders:
     *
     * <ul>
     *   <li>VP8: 128x96 or 96x128
     *   <li>AVC, HEVC, VP9, AV1, VVC: 160x144 or 144x160
     * </ul>
     *
     * <p>Allowed minimum resolutions for encoders:
     *
     * <ul>
     *   <li>AV1: 256x256
     *   <li>AVC, VP8, HEVC, VP9, VVC: 160x144 or 160x160
     * </ul>
     */
    @VsrTest(requirements = {"VSR-4.2.1-002"})
    @Test
    public void testMinimumVideoSize() {
        Assume.assumeTrue("Test is applicable for video codecs", mMediaType.startsWith("video/"));
        Assume.assumeTrue("Skipping, Only intended for coding technologies introduced since 2003.",
                CodecTestBase.isVideoCodingTechnology2003OrLater(mMediaType));
        Assume.assumeTrue("Skipping, Only intended for devices with board first SDK >= 202604",
                BOARD_FIRST_SDK_IS_AT_LEAST_202604);
        MediaCodecInfo.VideoCapabilities vCaps =
                mCodecInfo.getCapabilitiesForType(mMediaType).getVideoCapabilities();
        Size[] minVideoSize = null;
        if (mCodecInfo.isEncoder()) {
            if (mMediaType.equals(MediaFormat.MIMETYPE_VIDEO_AV1)) {
                minVideoSize = new Size[] {new Size(256, 256)};
            } else {
                minVideoSize = new Size[] {new Size(160, 144), new Size(160, 160)};
            }
        } else {
            if (mMediaType.equals(MediaFormat.MIMETYPE_VIDEO_VP8)) {
                minVideoSize = new Size[] {new Size(128, 96), new Size(96, 128)};
            } else {
                minVideoSize = new Size[] {new Size(160, 144), new Size(144, 160)};
            }
        }
        for (Size videoSize : minVideoSize) {
            assertTrue(String.format("%s does not support video size %s", mCodecName, videoSize),
                    vCaps.isSizeSupported(videoSize.getWidth(), videoSize.getHeight()));
        }
    }
}
