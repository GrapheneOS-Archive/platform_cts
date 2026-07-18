/*
 * Copyright (C) 2019 The Android Open Source Project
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

package android.mediav2.common.cts;

import static android.media.MediaCodecInfo.CodecCapabilities.FEATURE_HdrEditing;
import static android.media.MediaCodecInfo.CodecCapabilities.FEATURE_HlgEditing;
import static android.media.MediaCodecInfo.CodecProfileLevel.*;
import static android.media.codec.Flags.hlgEditing;
import static android.media.codec.Flags.vvcSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.ActivityManager;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.params.DynamicRangeProfiles;
import android.hardware.display.DisplayManager;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecInfo.CodecCapabilities;
import android.media.MediaCodecInfo.CodecProfileLevel;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.media.cts.TestUtils;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.util.Log;
import android.util.Pair;
import android.view.Display;
import android.view.Surface;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiLevelUtil;
import com.android.compatibility.common.util.MediaUtils;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.rules.TestName;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * This class comprises of routines that are generic to media codec component trying and testing.
 * <p>
 * A media codec component essentially processes input data to generate output data. The
 * component uses a set of input and output buffers. At a simplistic level, the client requests
 * (or receive) an empty input buffer, fills it up with data and sends it to the codec for
 * processing. The codec uses up the data and transforms it into one of its empty output
 * buffers. Finally, the client asks (or receive) a filled output buffer, consume its contents and
 * release it back to the codec.
 * <p>
 * The type of data that a component receives and sends is dependent on the component. For
 * instance video encoders expect raw yuv/rgb data and send compressed data. A video decoder
 * receives compressed access-unit and sends reconstructed yuv. But the processes surrounding
 * this enqueue and dequeue remain common to all components. Operations like configure, requesting
 * the component for an empty input buffer, feeding the component a filled input buffer,
 * requesting the component for an output buffer, releasing the processed output buffer, Sending
 * state transition commands, waiting on component to send all outputs, closing the component and
 * releasing the resources, ... remain more or less identical to all components. The routines
 * that manage these generic processes are maintained by this class. Not only the methods that
 * are responsible for component trying but also methods that test its functionality are covered
 * here. A video component is expected to give same number of outputs as inputs. The output
 * buffer timestamps of an audio component or a decoder component is expected to be strictly
 * increasing. The routines that enforce these generic rules of all components at all times are
 * part of this class. Besides these, mediaType specific constants, helper utilities to test
 * specific components or mediaTypes are covered here.
 * <p>
 * enqueueInput and dequeueOutput are routines responsible for filling the input buffer and
 * handing the received output buffer respectively. These shall be component specific, hence they
 * are abstract methods. Any client intending to use this class shall implement these methods
 * basing on the component under test.
 * <p>
 * In simple terms, the CodecTestBase is a wrapper class comprising generic routines for
 * component trying and testing.
 */
public abstract class CodecTestBase {
    public static final boolean IS_Q = ApiLevelUtil.getApiLevel() == Build.VERSION_CODES.Q;
    public static final boolean IS_AT_LEAST_R = ApiLevelUtil.isAtLeast(Build.VERSION_CODES.R);
    public static final boolean IS_AT_LEAST_S = ApiLevelUtil.isAtLeast(Build.VERSION_CODES.S);
    public static final boolean IS_AT_LEAST_T =
            ApiLevelUtil.isAtLeast(Build.VERSION_CODES.TIRAMISU);
    public static final boolean IS_AT_LEAST_U =
            ApiLevelUtil.isAtLeast(Build.VERSION_CODES.UPSIDE_DOWN_CAKE);
    public static final boolean IS_BEFORE_U = !IS_AT_LEAST_U;
    public static final boolean IS_AT_LEAST_V =
            ApiLevelUtil.isAtLeast(Build.VERSION_CODES.VANILLA_ICE_CREAM);
    public static final boolean IS_B = ApiLevelUtil.getApiLevel() == Build.VERSION_CODES.BAKLAVA;
    public static final boolean IS_AT_LEAST_B = ApiLevelUtil.isAtLeast(Build.VERSION_CODES.BAKLAVA);
    public static final boolean IS_AFTER_B = ApiLevelUtil.isAfter(Build.VERSION_CODES.BAKLAVA);
    public static final boolean IS_AT_LEAST_C =
            ApiLevelUtil.isAtLeast(Build.VERSION_CODES.CINNAMON_BUN);
    public static final boolean FIRST_SDK_IS_AT_LEAST_T =
            ApiLevelUtil.isFirstApiAtLeast(Build.VERSION_CODES.TIRAMISU);
    public static final boolean FIRST_SDK_IS_AT_LEAST_V =
            ApiLevelUtil.isFirstApiAtLeast(Build.VERSION_CODES.VANILLA_ICE_CREAM);
    public static final int BOARD_API_LEVEL =
            SystemProperties.getInt("ro.board.api_level", Build.VERSION_CODES.CUR_DEVELOPMENT);
    public static final int VNDK_VERSION =
            SystemProperties.getInt("ro.vndk.version", BOARD_API_LEVEL);
    public static final int VENDOR_API_LEVEL = SystemProperties.getInt("ro.vendor.api_level", 0);
    public static final boolean VNDK_IS_AT_LEAST_T = VNDK_VERSION >= Build.VERSION_CODES.TIRAMISU;
    public static final boolean VNDK_IS_AT_LEAST_U =
            VNDK_VERSION >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE;
    public static final boolean VNDK_IS_BEFORE_U =
            VNDK_VERSION < Build.VERSION_CODES.UPSIDE_DOWN_CAKE;
    public static final boolean VNDK_IS_AT_MOST_U =
            VNDK_VERSION <= Build.VERSION_CODES.UPSIDE_DOWN_CAKE;
    public static final boolean BOARD_SDK_IS_AT_LEAST_T =
            BOARD_API_LEVEL >= Build.VERSION_CODES.TIRAMISU;
    public static final boolean BOARD_SDK_IS_BEFORE_U =
            BOARD_API_LEVEL < Build.VERSION_CODES.UPSIDE_DOWN_CAKE;
    public static final int ANDROID_VENDOR_API_202404 = 202404;
    public static final int ANDROID_VENDOR_API_202504 = 202504;
    public static final int ANDROID_VENDOR_API_202604 = 202604;
    public static final boolean BOARD_SDK_IS_AT_LEAST_202504 =
            BOARD_API_LEVEL >= ANDROID_VENDOR_API_202504;
    public static final boolean BOARD_SDK_IS_AFTER_202504 =
            BOARD_API_LEVEL > ANDROID_VENDOR_API_202504;
    public static final boolean BOARD_SDK_IS_AT_LEAST_202604 =
            BOARD_API_LEVEL >= ANDROID_VENDOR_API_202604;
    // ro.vendor.api_level is guaranteed to be set on devices running in Android T and above,
    // so using a default of 0 when not defined is safe to detect devices launching with 202404.
    // These tests run on older versions where ro.vendor.api_level is not defined. So this
    // needs to use default of 0 to ensure that this does't get treated as >= 202404 on those
    // builds.
    public static final boolean BOARD_FIRST_SDK_IS_AT_LEAST_202404 =
            VENDOR_API_LEVEL >= ANDROID_VENDOR_API_202404;
    public static final boolean BOARD_FIRST_SDK_IS_AT_LEAST_202504 =
            VENDOR_API_LEVEL >= ANDROID_VENDOR_API_202504;
    public static final boolean BOARD_FIRST_SDK_IS_AT_LEAST_202604 =
            VENDOR_API_LEVEL >= ANDROID_VENDOR_API_202604;
    public static final boolean IS_HDR_EDITING_SUPPORTED;
    public static final boolean IS_HLG_EDITING_SUPPORTED;
    public static final boolean IS_HDR_CAPTURE_SUPPORTED;
    private static final String LOG_TAG = CodecTestBase.class.getSimpleName();
    // Reduce the max concurrent codec instances on Low Ram devices to 8 to avoid getting into
    // low memory issues.
    private static final int LOW_RAM_DEVICE_MAX_INSTANCES = 8;

    public static final ArrayList<String> HDR_INFO_IN_BITSTREAM_CODECS = new ArrayList<>();
    public static final String HDR_STATIC_INFO =
            "00 d0 84 80 3e c2 33 c4 86 4c 1d b8 0b 13 3d 42 40 a0 0f 32 00 10 27 df 0d";
    public static final String HDR_STATIC_ALTERNATE_INFO =
            "00 d0 84 80 3e c2 33 c4 86 4c 1d b8 0b 13 3d 42 40 e8 03 32 00 00 00 00 00";
    public static final String HDR_STATIC_INCORRECT_INFO =
            "00 d0 84 80 3e c2 33 c4 86 10 27 d0 07 13 3d 42 40 a0 0f 32 00 10 27 df 0d";
    public static final String CODEC_PREFIX_KEY = "codec-prefix";
    public static final String CODEC_FILTER_KEY = "codec-filter";
    public static final String EXTRACTOR_TYPE_SEL_KEY = "extractor-type-sel";
    public static final String MEDIA_TYPE_PREFIX_KEY = "media-type-prefix";
    public static final String MEDIA_TYPE_SEL_KEY = "media-type-sel";
    public static final Map<String, String> CODEC_SEL_KEY_MEDIA_TYPE_MAP = new HashMap<>();
    public static final Map<String, String> DEFAULT_ENCODERS = new HashMap<>();
    public static final Map<String, String> DEFAULT_DECODERS = new HashMap<>();
    public static final HashMap<String, int[]> PROFILE_MAP = new HashMap<>();
    public static final HashMap<String, int[]> PROFILE_SDR_MAP = new HashMap<>();
    public static final HashMap<String, int[]> PROFILE_HLG_MAP = new HashMap<>();
    public static final HashMap<String, int[]> PROFILE_HDR10_MAP = new HashMap<>();
    public static final HashMap<String, int[]> PROFILE_HDR10_PLUS_MAP = new HashMap<>();
    public static final HashMap<String, int[]> PROFILE_DOLBY_HDR_MAP = new HashMap<>();
    public static final HashMap<String, int[]> PROFILE_HDR_MAP = new HashMap<>();
    public static final boolean ENABLE_LOGS = false;
    public static final int PER_TEST_TIMEOUT_LARGE_TEST_MS = 300000;
    public static final int PER_TEST_TIMEOUT_SMALL_TEST_MS = 90000;
    private static final long WALLPAPER_SETTLE_TIME_MS = 5000;
    public static final int UNSPECIFIED = 0;
    // Maintain Timeouts in sync with their counterpart in NativeMediaCommon.h
    // block at most 5ms while looking for io buffers
    public static final long Q_DEQ_TIMEOUT_US = 5000;
    // max poll counter before test aborts and returns error
    public static final int RETRY_LIMIT = 100;
    public static final String INVALID_CODEC = "unknown.codec_";
    // Arrays,
    // <MEDIATYPE>_PROFILES contains all profiles of that media type
    // <MEDIATYPE>_SDR_PROFILES contains all sdr profiles of that media type
    // <MEDIATYPE>_HLG_PROFILES contains all hlg profiles of that media type
    // <MEDIATYPE>_HDR10_PROFILES contains all hdr10 profiles of that media type
    // <MEDIATYPE>_HDR10_PLUS_PROFILES contains all hdr10+ profiles of that media type
    // <MEDIATYPE>_HDR_PROFILES = <MEDIATYPE>_[HLG + HDR10 + HDR10_PLUS]_PROFILES
    // <MEDIATYPE>_PROFILES = <MEDIATYPE>_[SDR + HDR]_PROFILES
    static final int[] MPEG2_PROFILES = new int[]{MPEG2ProfileSimple, MPEG2ProfileMain,
            MPEG2Profile422, MPEG2ProfileSNR, MPEG2ProfileSpatial, MPEG2ProfileHigh};
    static final int[] MPEG4_PROFILES = new int[]{MPEG4ProfileSimple, MPEG4ProfileSimpleScalable,
            MPEG4ProfileCore, MPEG4ProfileMain, MPEG4ProfileNbit, MPEG4ProfileScalableTexture,
            MPEG4ProfileSimpleFace, MPEG4ProfileSimpleFBA, MPEG4ProfileBasicAnimated,
            MPEG4ProfileHybrid, MPEG4ProfileAdvancedRealTime, MPEG4ProfileCoreScalable,
            MPEG4ProfileAdvancedCoding, MPEG4ProfileAdvancedCore, MPEG4ProfileAdvancedScalable,
            MPEG4ProfileAdvancedSimple};
    static final int[] H263_PROFILES = new int[]{H263ProfileBaseline, H263ProfileH320Coding,
            H263ProfileBackwardCompatible, H263ProfileISWV2, H263ProfileISWV3,
            H263ProfileHighCompression, H263ProfileInternet, H263ProfileInterlace,
            H263ProfileHighLatency};
    static final int[] VP8_PROFILES = new int[]{VP8ProfileMain};
    static final int[] AVC_SDR_PROFILES = new int[]{AVCProfileBaseline, AVCProfileMain,
            AVCProfileExtended, AVCProfileHigh, AVCProfileConstrainedBaseline,
            AVCProfileConstrainedHigh};
    static final int[] AVC_HLG_PROFILES = new int[]{AVCProfileHigh10};
    static final int[] AVC_HDR_PROFILES = AVC_HLG_PROFILES;
    static final int[] AVC_PROFILES = combine(AVC_SDR_PROFILES, AVC_HDR_PROFILES);
    static final int[] VP9_SDR_PROFILES = new int[]{VP9Profile0};
    static final int[] VP9_HLG_PROFILES = new int[]{VP9Profile2};
    static final int[] VP9_HDR10_PROFILES = new int[]{VP9Profile2HDR};
    static final int[] VP9_HDR10_PLUS_PROFILES = new int[]{VP9Profile2HDR10Plus};
    static final int[] VP9_HDR_PROFILES =
            combine(VP9_HLG_PROFILES, combine(VP9_HDR10_PROFILES, VP9_HDR10_PLUS_PROFILES));
    static final int[] VP9_PROFILES = combine(VP9_SDR_PROFILES, VP9_HDR_PROFILES);
    static final int[] HEVC_SDR_PROFILES = new int[]{HEVCProfileMain};
    static final int[] HEVC_HLG_PROFILES = new int[]{HEVCProfileMain10};
    static final int[] HEVC_HDR10_PROFILES = new int[]{HEVCProfileMain10HDR10};
    static final int[] HEVC_HDR10_PLUS_PROFILES = new int[]{HEVCProfileMain10HDR10Plus};
    static final int[] HEVC_HDR_PROFILES =
            combine(HEVC_HLG_PROFILES, combine(HEVC_HDR10_PROFILES, HEVC_HDR10_PLUS_PROFILES));
    static final int[] HEVC_PROFILES = combine(HEVC_SDR_PROFILES, HEVC_HDR_PROFILES);
    static final int[] AV1_SDR_PROFILES = new int[]{AV1ProfileMain8};
    static final int[] AV1_HLG_PROFILES = new int[]{AV1ProfileMain10};
    static final int[] APV_HLG_PROFILES = new int[]{APVProfile422_10};
    static final int[] AV1_HDR10_PROFILES = new int[]{AV1ProfileMain10HDR10};
    static final int[] APV_HDR10_PROFILES = new int[]{APVProfile422_10HDR10};
    static final int[] AV1_HDR10_PLUS_PROFILES = new int[]{AV1ProfileMain10HDR10Plus};
    static final int[] APV_HDR10_PLUS_PROFILES = new int[]{APVProfile422_10HDR10Plus};
    static final int[] AV1_HDR_PROFILES =
            combine(AV1_HLG_PROFILES, combine(AV1_HDR10_PROFILES, AV1_HDR10_PLUS_PROFILES));
    static final int[] APV_HDR_PROFILES =
            combine(APV_HLG_PROFILES, combine(APV_HDR10_PROFILES, APV_HDR10_PLUS_PROFILES));
    static final int[] AV1_PROFILES = combine(AV1_SDR_PROFILES, AV1_HDR_PROFILES);
    static final int[] DOLBY_VISION_HDR_PROFILES = new int[]{DolbyVisionProfileDvavPer,
            DolbyVisionProfileDvavPen, DolbyVisionProfileDvheDer, DolbyVisionProfileDvheDen,
            DolbyVisionProfileDvheDtr, DolbyVisionProfileDvheStn, DolbyVisionProfileDvheDth,
            DolbyVisionProfileDvheDtb, DolbyVisionProfileDvheSt, DolbyVisionProfileDvavSe,
            DolbyVisionProfileDvav110};
    static final int[] VVC_SDR_PROFILES = new int[]{VVCProfileMain8};
    static final int[] VVC_HLG_PROFILES = new int[]{VVCProfileMain10};
    static final int[] VVC_HDR10_PROFILES = new int[]{VVCProfileMain10HDR10};
    static final int[] VVC_HDR10_PLUS_PROFILES = new int[]{VVCProfileMain10HDR10Plus};
    static final int[] VVC_HDR_PROFILES =
            combine(VVC_HLG_PROFILES, combine(VVC_HDR10_PROFILES, VVC_HDR10_PLUS_PROFILES));
    static final int[] VVC_PROFILES = combine(VVC_SDR_PROFILES, VVC_HDR_PROFILES);
    static final int[] AAC_PROFILES = new int[]{AACObjectMain, AACObjectLC, AACObjectSSR,
            AACObjectLTP, AACObjectHE, AACObjectScalable, AACObjectERLC, AACObjectERScalable,
            AACObjectLD, AACObjectELD, AACObjectXHE};
    static final int[] AC4_PROFILES =
            new int[]{AC4Profile00, AC4Profile10, AC4Profile11, AC4Profile21, AC4Profile22};
    static final int[] IAMF_PROFILES =
            {IAMFProfileSimpleOpus, IAMFProfileSimpleAac, IAMFProfileSimpleFlac,
                    IAMFProfileSimplePcm, IAMFProfileBaseOpus, IAMFProfileBaseAac,
                    IAMFProfileBaseFlac, IAMFProfileBasePcm, IAMFProfileBaseEnhancedOpus,
                    IAMFProfileBaseEnhancedAac, IAMFProfileBaseEnhancedFlac,
                    IAMFProfileBaseEnhancedPcm};

    public static final int MAX_DISPLAY_HEIGHT_CURRENT =
            Arrays.stream(getContext().getSystemService(DisplayManager.class).getDisplays())
                    .map(Display::getSupportedModes)
                    .flatMap(Stream::of)
                    .max(Comparator.comparing(Display.Mode::getPhysicalHeight))
                    .orElseThrow(() -> new RuntimeException("Failed to determine max height"))
                    .getPhysicalHeight();
    public static final int MAX_DISPLAY_WIDTH_CURRENT =
            Arrays.stream(getContext().getSystemService(DisplayManager.class).getDisplays())
                    .map(Display::getSupportedModes)
                    .flatMap(Stream::of)
                    .max(Comparator.comparing(Display.Mode::getPhysicalHeight))
                    .orElseThrow(() -> new RuntimeException("Failed to determine max height"))
                    .getPhysicalWidth();
    public static final int MAX_DISPLAY_WIDTH_LAND =
            Math.max(MAX_DISPLAY_WIDTH_CURRENT, MAX_DISPLAY_HEIGHT_CURRENT);
    public static final int MAX_DISPLAY_HEIGHT_LAND =
            Math.min(MAX_DISPLAY_WIDTH_CURRENT, MAX_DISPLAY_HEIGHT_CURRENT);
    private static final WallpaperManager WM = WallpaperManager.getInstance(getContext());

    public static final String HDR10_INFO_SCENE_A =
            "b5 00 3c 00 01 04 00 40  00 0c 80 4e 20 27 10 00"
                    + "0a 00 00 24 08 00 00 28  00 00 50 00 28 c8 00 c9"
                    + "90 02 aa 58 05 ca d0 0c  0a f8 16 83 18 9c 18 00"
                    + "40 78 13 64 d5 7c 2e 2c  c3 59 de 79 6e c3 c2 00";
    public static final String HDR10_ALTERNATE_INFO_SCENE_A =
            "b5 00 3c 00 01 04 01 40  00 0c 80 00 00 03 00 00"
                    + "03 00 00 03 00 00 24 08  00 00 28 00 00 50 03 fc"
                    + "c8 00 01 90 00 02 58 00  02 d0 00 02 f8 00 03 18"
                    + "00 00 03 00 40 00 00 24  66 33 53 36 6a 00 99 ac"
                    + "dc cf 9a 00";
    public static final String HDR10_INFO_SCENE_B =
            "b5 00 3c 00 01 04 00 40  00 0c 80 4e 20 27 10 00"
                    + "0a 00 00 24 08 00 00 28  00 00 50 00 28 c8 00 c9"
                    + "90 02 aa 58 05 ca d0 0c  0a f8 16 83 18 9c 18 00"
                    + "40 78 13 64 d5 7c 2e 2c  c3 59 de 79 6e c3 c2 00";
    public static final String HDR10_ALTERNATE_INFO_SCENE_B =
            "b5 00 3c 00 01 04 01 40  00 0c 80 00 00 03 00 00"
                    + "03 00 00 03 00 00 24 08  00 00 28 00 00 50 90 00"
                    + "02 58 00 03 fc c8 00 01  02 d0 00 02 f8 00 03 18"
                    + "00 00 03 00 40 00 00 24  66 33 53 36 6a 00 99 ac"
                    + "dc cf 9a 00";
    public static final String HDR10_INFO_SCENE_C =
            "b5 00 3c 00 01 04 00 40  00 0c 80 4e 20 27 10 00"
                    + "0e 80 00 24 08 00 00 28  00 00 50 00 28 c8 00 c9"
                    + "90 02 aa 58 05 ca d0 0c  0a f8 16 83 18 9c 18 00"
                    + "40 78 13 64 d5 7c 2e 2c  c3 59 de 79 6e c3 c2 00";
    public static final String HDR10_ALTERNATE_INFO_SCENE_C =
            "b5 00 3c 00 01 04 01 40  00 0c 80 00 00 03 00 00"
                    + "00 24 08 00 00 03 00 00  03 00 28 00 00 50 90 00"
                    + "02 58 00 03 fc c8 00 01  02 d0 00 02 f8 00 03 18"
                    + "00 00 03 00 40 00 00 24  66 33 53 36 6a 00 99 ac"
                    + "dc cf 9a 00";
    public static final String HDR10_INFO_SCENE_D =
            "b5 00 3c 00 01 04 00 40  00 0c 80 4e 20 27 10 00"
                    + "0e 80 00 24 08 00 00 28  00 00 50 00 28 c8 00 c9"
                    + "90 02 aa 58 05 ca d0 0c  0a f8 16 83 18 9c 18 00"
                    + "40 78 13 64 d5 7c 2e 2c  c3 59 de 79 6e c3 c2 00";

    public static final String HDR10_INCORRECT_INFO_SCENE_A =
            "b5 00 3c 00 01 04 00 40  00 0c 80 4e 20 27 10 00"
                    + "0a 00 00 24 08 00 00 28  00 00 50 00 28 c8 00 c9"
                    + "90 02 aa 58 05 ca d0 0c  0a f8 16 83 18 9c 18 00"
                    + "40 78 13 64 d5 7c 2e 2c  c3 59 de 79 6e c3 c2 00";
    public static final String HDR10_INCORRECT_INFO_SCENE_B =
            "b5 00 3c 00 01 04 00 40  00 0c 80 4e 20 27 10 00"
                    + "0a 00 00 24 08 00 00 28  00 00 50 00 28 c8 00 c9"
                    + "90 02 aa 58 05 ca d0 0c  0a f8 16 83 18 9c 18 00"
                    + "40 78 13 64 d5 7c 2e 2c  c3 59 de 79 6e c3 c2 01";
    public static final String HDR10_INCORRECT_INFO_SCENE_C =
            "b5 00 3c 00 01 04 00 40  00 0c 80 4e 20 27 10 00"
                    + "0e 80 00 24 08 00 00 28  00 00 50 00 28 c8 00 c9"
                    + "90 02 aa 58 05 ca d0 0c  0a f8 16 83 18 9c 18 00"
                    + "40 78 13 64 d5 7c 2e 2c  c3 59 de 79 6e c3 c2 02";
    public static final String HDR10_INCORRECT_INFO_SCENE_D =
            "b5 00 3c 00 01 04 00 40  00 0c 80 4e 20 27 10 00"
                    + "0e 80 00 24 08 00 00 28  00 00 50 00 28 c8 00 c9"
                    + "90 02 aa 58 05 ca d0 0c  0a f8 16 83 18 9c 18 00"
                    + "40 78 13 64 d5 7c 2e 2c  c3 59 de 79 6e c3 c2 03";

    public static final String HDR_ST2094_50_INFO_SCENE_A =
            "00 c0 03 f8 56 c4 38 00 00 fc 19 a8 42 36 05 ca "
                    + "61 a8 78 00 0a 00 0b 00 15 00 2f 00 62 00 b6 01 "
                    + "34 01 e3 02 cc 03 f7 05 6d 07 35 09 58 0b df 0e "
                    + "d1 12 37 01 f4 02 06 02 a6 04 1c 05 93 08 9c 0d "
                    + "31 13 8e 1b 32 23 0d 2a 8b 32 63 3b 18 44 00 4c "
                    + "ec 56 c4 19 da 1f 57 1c 6a 31 c7 25 d2 26 24 24 "
                    + "e9 24 69 2b 83 2d ad 32 1f 35 12 36 06 38 5d 39 "
                    + "1a 38 e2 1c ec fc 19 a8 42 36 05 ca 61 a8 78 00 "
                    + "0a 00 0b 00 15 00 2f 00 62 00 b6 01 34 01 e3 02 "
                    + "cc 03 f7 05 6d 07 35 09 58 0b df 0e d1 12 37 00 "
                    + "e8 00 f2 01 47 02 0f 02 5e 03 c1 06 3f 0a 25 0f "
                    + "19 14 50 19 6d 1f 05 25 61 2b ee 32 79 39 d8 28 "
                    + "0f 2d 79 2a 33 50 38 37 64 34 2e 30 39 2d e6 34 "
                    + "02 34 b8 37 ad 39 8f 3a 1d 3b e6 3c 9c 38 e2 39 "
                    + "d8 fc 19 a8 42 36 05 ca 61 a8 78 00 0a 00 0b 00 "
                    + "15 00 2f 00 62 00 b6 01 34 01 e3 02 cc 03 f7 05 "
                    + "6d 07 35 09 58 0b df 0e d1 12 37 00 3c 00 3f 00 "
                    + "62 00 b2 00 30 00 5b 01 36 03 0b 05 8d 08 21 0a "
                    + "98 0d 7c 10 fc 14 a5 18 4d 1c ec 38 c9 3b bb 39 "
                    + "56 62 71 48 36 42 28 3c 5b 38 de 3d df 3d 1e 3e "
                    + "b2 3f 72 3f 68 40 6f 40 c9 38 e2";

    public static final String HDR_ST2094_50_INFO_SCENE_B =
            "00 c0 03 d5 5b cb 38 00 00 fc 19 a8 42 36 05 ca "
                    + "61 a8 78 00 0a 00 0c 00 16 00 33 00 6a 00 c6 01 "
                    + "50 02 0f 03 0e 04 55 05 ee 07 e1 0a 37 0c fa 10 "
                    + "33 13 ea 02 2f 02 48 02 f8 04 c4 08 24 0c 24 11 "
                    + "e8 16 67 1b 57 22 e7 2c 2d 35 20 3d 7c 47 3e 51 "
                    + "49 5b cb 15 f3 1b 81 1a 5f 19 df 1b e2 21 d0 21 "
                    + "4d 42 96 2e ed 2d a8 30 6c 36 a6 36 38 38 15 39 "
                    + "6d 39 f8 1e 99 fc 19 a8 42 36 05 ca 61 a8 78 00 "
                    + "0a 00 0c 00 16 00 33 00 6a 00 c6 01 50 02 0f 03 "
                    + "0e 04 55 05 ee 07 e1 0a 37 0c fa 10 33 13 ea 01 "
                    + "02 01 0f 01 6a 02 71 04 71 06 83 09 ce 0b d9 0e "
                    + "77 13 7f 1a 11 20 8e 26 c5 2e 01 35 5c 3d 32 24 "
                    + "05 2a 2a 28 80 23 c2 28 44 2e e5 2c 2e 4c 20 36 "
                    + "e1 34 40 35 ff 3a 9a 3a 22 3b a5 3c d7 39 f8 3d "
                    + "32 fc 19 a8 42 36 05 ca 61 a8 78 00 0a 00 0c 00 "
                    + "16 00 33 00 6a 00 c6 01 50 02 0f 03 0e 04 55 05 "
                    + "ee 07 e1 0a 37 0c fa 10 33 13 ea 00 46 00 4a 00 "
                    + "6f 00 f3 02 02 02 b1 04 19 04 11 04 70 06 d8 0a "
                    + "76 0e 01 11 65 15 86 19 b4 1e 99 36 5a 3a 08 38 "
                    + "73 2e 1c 36 24 3c 8d 38 29 55 22 40 1e 3c 39 3c "
                    + "fe 40 12 3f 43 40 29 40 e5 39 f8";

    public static final String HDR_ST2094_50_INFO_SCENE_C =
            "00 40 4e 20 18 00 00 00 08 03 ab 03 e8 52 3a 00 "
                    + "00 46 50 46 50";

    public static final String HDR_ST2094_50_INFO_SCENE_D =
            "00 40 00 00 08";

    public static String mediaTypeSelKeys;
    public static String codecPrefix;
    public static String extractorTypeSel;
    public static String mediaTypePrefix;
    public static Pattern codecFilter;

    public enum SupportClass {
        CODEC_ALL, // All codecs must support
        CODEC_ANY, // At least one codec must support
        CODEC_DEFAULT, // Default codec must support
        CODEC_HW, // If the component is hardware, then it must support
        CODEC_SHOULD, // Codec support is optional, but recommended
        CODEC_HW_RECOMMENDED, // Codec support is optional, but strongly recommended if component
        // is hardware accelerated
        CODEC_OPTIONAL; // Codec support is optional

        public static String toString(SupportClass supportRequirements) {
            switch (supportRequirements) {
                case CODEC_ALL:
                    return "CODEC_ALL";
                case CODEC_ANY:
                    return "CODEC_ANY";
                case CODEC_DEFAULT:
                    return "CODEC_DEFAULT";
                case CODEC_HW:
                    return "CODEC_HW";
                case CODEC_SHOULD:
                    return "CODEC_SHOULD";
                case CODEC_HW_RECOMMENDED:
                    return "CODEC_HW_RECOMMENDED";
                case CODEC_OPTIONAL:
                    return "CODEC_OPTIONAL";
                default:
                    return "Unknown support class";
            }
        }
    }

    public enum ComponentClass {
        ALL,
        SOFTWARE,
        HARDWARE;

        public static String toString(ComponentClass selectSwitch) {
            switch (selectSwitch) {
                case ALL:
                    return "all";
                case SOFTWARE:
                    return "software only";
                case HARDWARE:
                    return "hardware accelerated";
                default:
                    return "Unknown select switch";
            }
        }
    }

    public CodecTestBase(String encoder, String mediaType, String allTestParams) {
        mCodecName = encoder;
        mMediaType = mediaType;
        mAllTestParams = allTestParams;
        mAsyncHandle = new CodecAsyncHandler();
        mIsAudio = mMediaType.startsWith("audio/");
        mIsVideo = mMediaType.startsWith("video/");
    }

    protected final String mCodecName;
    protected final String mMediaType;
    protected final String mAllTestParams;  // logging

    protected final boolean mIsAudio;
    protected final boolean mIsVideo;
    protected CodecAsyncHandler mAsyncHandle;
    protected boolean mIsCodecInAsyncMode;
    protected boolean mSawInputEOS;
    protected boolean mSawOutputEOS;
    protected boolean mSignalEOSWithLastFrame;
    protected int mInputCount;
    protected int mOutputCount;
    protected long mPrevOutputPts;
    protected boolean mSignalledOutFormatChanged;
    protected MediaFormat mOutFormat;

    protected StringBuilder mTestConfig = new StringBuilder();
    protected StringBuilder mTestEnv = new StringBuilder();

    protected boolean mSaveToMem;
    protected OutputManager mOutputBuff;

    protected MediaCodec mCodec;
    protected Surface mSurface;
    // NOTE: mSurface is a place holder of current Surface used by the CodecTestBase.
    // This doesn't own the handle. The ownership with instances that manage
    // SurfaceView or TextureView, ... They hold the responsibility of calling release().
    protected CodecTestActivity mActivity;
    protected ImageSurface mImageSurface;

    public static final MediaCodecList MEDIA_CODEC_LIST_ALL;
    public static final MediaCodecList MEDIA_CODEC_LIST_REGULAR;
    static {
        MEDIA_CODEC_LIST_ALL = new MediaCodecList(MediaCodecList.ALL_CODECS);
        MEDIA_CODEC_LIST_REGULAR = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        IS_HDR_CAPTURE_SUPPORTED = isHDRCaptureSupported();
        IS_HDR_EDITING_SUPPORTED = isEncoderFeatureSupported(FEATURE_HdrEditing);
        IS_HLG_EDITING_SUPPORTED = (IS_AT_LEAST_V && hlgEditing())
                ? isEncoderFeatureSupported(FEATURE_HlgEditing) : false;
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("vp8", MediaFormat.MIMETYPE_VIDEO_VP8);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("vp9", MediaFormat.MIMETYPE_VIDEO_VP9);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("av1", MediaFormat.MIMETYPE_VIDEO_AV1);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("apv", MediaFormat.MIMETYPE_VIDEO_APV);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("avc", MediaFormat.MIMETYPE_VIDEO_AVC);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("hevc", MediaFormat.MIMETYPE_VIDEO_HEVC);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("mpeg4", MediaFormat.MIMETYPE_VIDEO_MPEG4);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("h263", MediaFormat.MIMETYPE_VIDEO_H263);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("mpeg2", MediaFormat.MIMETYPE_VIDEO_MPEG2);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("dolbyvision", MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("vraw", MediaFormat.MIMETYPE_VIDEO_RAW);
        if (IS_AFTER_B && vvcSupport()) {
            CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("vvc", MediaFormat.MIMETYPE_VIDEO_VVC);
        }
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("amrnb", MediaFormat.MIMETYPE_AUDIO_AMR_NB);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("amrwb", MediaFormat.MIMETYPE_AUDIO_AMR_WB);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("mp3", MediaFormat.MIMETYPE_AUDIO_MPEG);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("aac", MediaFormat.MIMETYPE_AUDIO_AAC);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("vorbis", MediaFormat.MIMETYPE_AUDIO_VORBIS);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("opus", MediaFormat.MIMETYPE_AUDIO_OPUS);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("g711alaw", MediaFormat.MIMETYPE_AUDIO_G711_ALAW);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("g711mlaw", MediaFormat.MIMETYPE_AUDIO_G711_MLAW);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("araw", MediaFormat.MIMETYPE_AUDIO_RAW);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("flac", MediaFormat.MIMETYPE_AUDIO_FLAC);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("gsm", MediaFormat.MIMETYPE_AUDIO_MSGSM);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("ac3", MediaFormat.MIMETYPE_AUDIO_AC3);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("eac3", MediaFormat.MIMETYPE_AUDIO_EAC3);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("ac4", MediaFormat.MIMETYPE_AUDIO_AC4);
        CODEC_SEL_KEY_MEDIA_TYPE_MAP.put("iamf", MediaFormat.MIMETYPE_AUDIO_IAMF);

        android.os.Bundle args = InstrumentationRegistry.getArguments();
        mediaTypeSelKeys = args.getString(MEDIA_TYPE_SEL_KEY);
        extractorTypeSel = args.getString(EXTRACTOR_TYPE_SEL_KEY);
        codecPrefix = args.getString(CODEC_PREFIX_KEY);
        mediaTypePrefix = args.getString(MEDIA_TYPE_PREFIX_KEY);
        String codecFilterStr = args.getString(CODEC_FILTER_KEY);
        if (codecFilterStr != null) {
            codecFilter = Pattern.compile(codecFilterStr);
        }

        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_AVC, AVC_SDR_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_HEVC, HEVC_SDR_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_H263, H263_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_MPEG2, MPEG2_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_MPEG4, MPEG4_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_VP8, VP8_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_VP9, VP9_SDR_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_AV1, AV1_SDR_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_VVC, VVC_SDR_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_AUDIO_AAC, AAC_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_AUDIO_AC4, AC4_PROFILES);
        PROFILE_SDR_MAP.put(MediaFormat.MIMETYPE_AUDIO_IAMF, IAMF_PROFILES);

        PROFILE_HLG_MAP.put(MediaFormat.MIMETYPE_VIDEO_AVC, AVC_HLG_PROFILES);
        PROFILE_HLG_MAP.put(MediaFormat.MIMETYPE_VIDEO_HEVC, HEVC_HLG_PROFILES);
        PROFILE_HLG_MAP.put(MediaFormat.MIMETYPE_VIDEO_VP9, VP9_HLG_PROFILES);
        PROFILE_HLG_MAP.put(MediaFormat.MIMETYPE_VIDEO_AV1, AV1_HLG_PROFILES);
        PROFILE_HLG_MAP.put(MediaFormat.MIMETYPE_VIDEO_APV, APV_HLG_PROFILES);
        PROFILE_HLG_MAP.put(MediaFormat.MIMETYPE_VIDEO_VVC, VVC_HLG_PROFILES);

        PROFILE_HDR10_MAP.put(MediaFormat.MIMETYPE_VIDEO_HEVC, HEVC_HDR10_PROFILES);
        PROFILE_HDR10_MAP.put(MediaFormat.MIMETYPE_VIDEO_VP9, VP9_HDR10_PROFILES);
        PROFILE_HDR10_MAP.put(MediaFormat.MIMETYPE_VIDEO_AV1, AV1_HDR10_PROFILES);
        PROFILE_HDR10_MAP.put(MediaFormat.MIMETYPE_VIDEO_APV, APV_HDR10_PROFILES);
        PROFILE_HDR10_MAP.put(MediaFormat.MIMETYPE_VIDEO_VVC, VVC_HDR10_PROFILES);

        PROFILE_HDR10_PLUS_MAP.put(MediaFormat.MIMETYPE_VIDEO_HEVC, HEVC_HDR10_PLUS_PROFILES);
        PROFILE_HDR10_PLUS_MAP.put(MediaFormat.MIMETYPE_VIDEO_VP9, VP9_HDR10_PLUS_PROFILES);
        PROFILE_HDR10_PLUS_MAP.put(MediaFormat.MIMETYPE_VIDEO_AV1, AV1_HDR10_PLUS_PROFILES);
        PROFILE_HDR10_PLUS_MAP.put(MediaFormat.MIMETYPE_VIDEO_APV, APV_HDR10_PLUS_PROFILES);
        PROFILE_HDR10_PLUS_MAP.put(MediaFormat.MIMETYPE_VIDEO_VVC, VVC_HDR10_PLUS_PROFILES);

        PROFILE_DOLBY_HDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION,
                DOLBY_VISION_HDR_PROFILES);

        PROFILE_HDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_AVC, AVC_HDR_PROFILES);
        PROFILE_HDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_HEVC, HEVC_HDR_PROFILES);
        PROFILE_HDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_VP9, VP9_HDR_PROFILES);
        PROFILE_HDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_AV1, AV1_HDR_PROFILES);
        PROFILE_HDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_APV, APV_HDR_PROFILES);
        PROFILE_HDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION, DOLBY_VISION_HDR_PROFILES);
        PROFILE_HDR_MAP.put(MediaFormat.MIMETYPE_VIDEO_VVC, VVC_HDR_PROFILES);

        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_AVC, AVC_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_HEVC, HEVC_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_H263, H263_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_MPEG2, MPEG2_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_MPEG4, MPEG4_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_VP8, VP8_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_VP9, VP9_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_AV1, AV1_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_APV, APV_HDR_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION, DOLBY_VISION_HDR_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_VIDEO_VVC, VVC_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_AUDIO_AAC, AAC_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_AUDIO_AC4, AC4_PROFILES);
        PROFILE_MAP.put(MediaFormat.MIMETYPE_AUDIO_IAMF, IAMF_PROFILES);

        HDR_INFO_IN_BITSTREAM_CODECS.add(MediaFormat.MIMETYPE_VIDEO_AV1);
        HDR_INFO_IN_BITSTREAM_CODECS.add(MediaFormat.MIMETYPE_VIDEO_AVC);
        HDR_INFO_IN_BITSTREAM_CODECS.add(MediaFormat.MIMETYPE_VIDEO_HEVC);
    }

    static int[] combine(int[] first, int[] second) {
        int[] result = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    public static int[] combineUnique(int[] first, int[] second) {
        Stream<Integer> s1 = Arrays.stream(first).boxed();
        Stream<Integer> s2 = Arrays.stream(second).boxed();
        return Stream.concat(s1, s2).distinct().mapToInt(Integer::intValue).toArray();
    }

    public static Context getContext() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    public static boolean isMediaTypeLossless(String mediaType) {
        if (mediaType.equals(MediaFormat.MIMETYPE_AUDIO_FLAC)) return true;
        if (mediaType.equals(MediaFormat.MIMETYPE_AUDIO_RAW)) return true;
        return false;
    }

    // this list comprises of coding technologies that are part of android eco system
    public static boolean isVideoCodingTechnology2003OrLater(String mediaType) {
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_MPEG2)) return false;
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_MPEG4)) return false;
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_H263)) return false;
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_AVC)) return true;
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_VP8)) return true;
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_HEVC)) return true;
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_VP9)) return true;
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_AV1)) return true;
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_APV)) return true;
        if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION)) return true;
        if (IS_AFTER_B && vvcSupport()) {
            if (mediaType.equals(MediaFormat.MIMETYPE_VIDEO_VVC)) return true;
        }
        return false;
    }

    // some media types decode a pre-roll amount before playback. This would mean that decoding
    // after seeking may not return the exact same values as would be obtained by decoding the
    // stream straight through
    public static boolean isMediaTypeOutputUnAffectedBySeek(String mediaType) {
        if (mediaType.equals(MediaFormat.MIMETYPE_AUDIO_FLAC)) return true;
        if (mediaType.equals(MediaFormat.MIMETYPE_AUDIO_RAW)) return true;
        if (mediaType.startsWith("video/")) return true;
        return false;
    }

    public static boolean hasDecoder(String mediaType) {
        return CodecTestBase.selectCodecs(mediaType, null, null, false).size() != 0;
    }

    public static boolean hasEncoder(String mediaType) {
        return CodecTestBase.selectCodecs(mediaType, null, null, true).size() != 0;
    }

    public static void checkFormatSupport(String codecName, String mediaType, boolean isEncoder,
            ArrayList<MediaFormat> formats, String[] features, SupportClass supportRequirements)
            throws IOException {
        boolean hasSupport = true;
        if (formats != null) {
            hasSupport &= areFormatsSupported(codecName, mediaType, formats);
        }
        if (features != null) {
            for (String feature : features) {
                hasSupport &= isFeatureSupported(codecName, mediaType, feature);
            }
        }
        if (!hasSupport) {
            StringBuilder msg = new StringBuilder("Media Type : " + mediaType).append("\n");
            if (formats != null) {
                msg.append("Formats :").append("\n");
                for (MediaFormat format : formats) {
                    msg.append(format).append("\n");
                }
            }
            if (features != null) {
                msg.append("Features :").append("\n");
                for (String feature : features) {
                    msg.append(feature).append("\n");
                }
            }
            switch (supportRequirements) {
                case CODEC_ALL:
                    fail(msg + " not supported by codec : " + codecName);
                    break;
                case CODEC_ANY:
                    if (selectCodecs(mediaType, formats, features, isEncoder).isEmpty()) {
                        fail(msg + " not supported by any component on the device");
                    }
                    break;
                case CODEC_DEFAULT:
                    if (isDefaultCodec(codecName, mediaType, isEncoder)) {
                        fail(msg + " not supported by default codec : " + codecName);
                    }
                    break;
                case CODEC_HW:
                    if (isHardwareAcceleratedCodec(codecName)) {
                        fail(msg + " not supported by codec : " + codecName);
                    }
                    break;
                case CODEC_SHOULD:
                    Assume.assumeTrue(String.format("%s not supported by codec: %s. It is "
                            + "recommended to support it", msg, codecName), false);
                    break;
                case CODEC_HW_RECOMMENDED:
                    Assume.assumeTrue(String.format("%s not supported by codec: %s. It is %s"
                                    + "recommended to support it", msg, codecName,
                            isHardwareAcceleratedCodec(codecName) ? "strongly" : ""), false);
                    break;
                case CODEC_OPTIONAL:
                default:
                    // the later assumeTrue() ensures we skip the test for unsupported codecs
                    break;
            }
            Assume.assumeTrue(msg + " not supported by codec : " + codecName, false);
        }
    }

    public static boolean isFeatureSupported(String name, String mediaType, String feature) {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (name.equals(codecInfo.getName())) {
                return codecInfo.getCapabilitiesForType(mediaType).isFeatureSupported(feature);
            }
        }
        return false;
    }

    public static boolean isHDRCaptureSupported() {
        // If the device supports HDR, hlg support should always return true
        if (!MediaUtils.hasCamera()) return false;
        CameraManager cm = getContext().getSystemService(CameraManager.class);
        try {
            String[] cameraIds = cm.getCameraIdList();
            for (String id : cameraIds) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                int[] caps = ch.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
                if (IntStream.of(caps).anyMatch(x -> x
                        == CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT)) {
                    Set<Long> profiles =
                            ch.get(CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES)
                                    .getSupportedProfiles();
                    if (profiles.contains(DynamicRangeProfiles.HLG10)) return true;
                }
            }
        } catch (CameraAccessException e) {
            Log.e(LOG_TAG, "encountered " + e.getMessage()
                    + " marking hdr capture to be available to catch your attention");
            return true;
        }
        return false;
    }

    /**
     * Check if any encoder on the device supports the given feature
     */
    public static boolean isEncoderFeatureSupported(String feature) {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (!codecInfo.isEncoder()) {
                continue;
            }
            for (String mediaType : codecInfo.getSupportedTypes()) {
                CodecCapabilities caps = codecInfo.getCapabilitiesForType(mediaType);
                if (caps != null && caps.isFeatureSupported(feature)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean doesAnyFormatHaveHDRProfile(String mediaType,
            ArrayList<MediaFormat> formats) {
        int[] profileArray = PROFILE_HDR_MAP.get(mediaType);
        if (profileArray != null) {
            for (MediaFormat format : formats) {
                assertEquals(mediaType, format.getString(MediaFormat.KEY_MIME));
                int profile = format.getInteger(MediaFormat.KEY_PROFILE, -1);
                if (IntStream.of(profileArray).anyMatch(x -> x == profile)) return true;
            }
        }
        return false;
    }

    public static boolean isProfileHDR(String mediaType, int profile) {
        int[] hdrProfiles = PROFILE_HDR_MAP.get(mediaType);
        if (hdrProfiles == null) {
            return false;
        }
        return IntStream.of(hdrProfiles).anyMatch(x -> x == profile);
    }

    public static boolean doesCodecSupportHDRProfile(String codecName, String mediaType) {
        int[] hdrProfiles = PROFILE_HDR_MAP.get(mediaType);
        if (hdrProfiles == null) {
            return false;
        }
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (!codecName.equals(codecInfo.getName())) {
                continue;
            }
            CodecCapabilities caps = codecInfo.getCapabilitiesForType(mediaType);
            if (caps == null) {
                return false;
            }
            for (CodecProfileLevel pl : caps.profileLevels) {
                if (IntStream.of(hdrProfiles).anyMatch(x -> x == pl.profile)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean canDisplaySupportHDRContent() {
        DisplayManager displayManager = getContext().getSystemService(DisplayManager.class);
        return displayManager.getDisplay(Display.DEFAULT_DISPLAY).getHdrCapabilities()
                .getSupportedHdrTypes().length > 0;
    }

    public static boolean isFormatSupported(String name, String mediaType, MediaFormat format) {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (name.equals(codecInfo.getName())) {
                MediaCodecInfo.CodecCapabilities cap = codecInfo.getCapabilitiesForType(mediaType);
                boolean isSupported = true;
                if (format != null) {
                    isSupported = cap.isFormatSupported(format);
                }
                if (isSupported) return true;
            }
        }
        return false;
    }

    public static boolean areFormatsSupported(String name, String mediaType,
            List<MediaFormat> formats) throws IOException {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (name.equals(codecInfo.getName())) {
                MediaCodecInfo.CodecCapabilities cap = codecInfo.getCapabilitiesForType(mediaType);
                boolean isSupported = true;
                if (formats != null) {
                    for (int i = 0; i < formats.size() && isSupported; i++) {
                        isSupported = cap.isFormatSupported(formats.get(i));
                    }
                }
                if (isSupported) return true;
            }
        }
        return false;
    }

    public static boolean hasSupportForColorFormat(String name, String mediaType, int colorFormat) {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (name.equals(codecInfo.getName())) {
                MediaCodecInfo.CodecCapabilities cap = codecInfo.getCapabilitiesForType(mediaType);
                for (int c : cap.colorFormats) {
                    if (c == colorFormat) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean hasSupportForProfile(String name, String mediaType, int profile) {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (name.equals(codecInfo.getName())) {
                MediaCodecInfo.CodecCapabilities cap = codecInfo.getCapabilitiesForType(mediaType);
                for (CodecProfileLevel pl : cap.profileLevels) {
                    if (pl.profile == profile) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean isDefaultCodec(String codecName, String mediaType, boolean isEncoder)
            throws IOException {
        Map<String, String> mDefaultCodecs = isEncoder ? DEFAULT_ENCODERS : DEFAULT_DECODERS;
        if (mDefaultCodecs.containsKey(mediaType)) {
            return mDefaultCodecs.get(mediaType).equalsIgnoreCase(codecName);
        }
        MediaCodec codec = isEncoder ? MediaCodec.createEncoderByType(mediaType)
                : MediaCodec.createDecoderByType(mediaType);
        boolean isDefault = codec.getName().equalsIgnoreCase(codecName);
        mDefaultCodecs.put(mediaType, codec.getName());
        codec.release();
        return isDefault;
    }

    public static boolean isVendorCodec(String codecName) {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (codecName.equals(codecInfo.getName())) {
                return codecInfo.isVendor();
            }
        }
        return false;
    }

    public static boolean isSoftwareCodec(String codecName) {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (codecName.equals(codecInfo.getName())) {
                return codecInfo.isSoftwareOnly();
            }
        }
        return false;
    }

    public static boolean isHardwareAcceleratedCodec(String codecName) {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (codecName.equals(codecInfo.getName())) {
                return codecInfo.isHardwareAccelerated();
            }
        }
        return false;
    }

    public static boolean isFormatSimilar(MediaFormat inpFormat, MediaFormat outFormat) {
        if (inpFormat == null || outFormat == null) return false;
        String inpMediaType = inpFormat.getString(MediaFormat.KEY_MIME);
        String outMediaType = outFormat.getString(MediaFormat.KEY_MIME);
        // not comparing input and output mediaTypes because for a codec, mediaType is raw on one
        // side and encoded type on the other
        if (outMediaType.startsWith("audio/")) {
            return (inpFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT, -1)
                    == outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT, -2))
                    && (inpFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE, -1)
                    == outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE, -2))
                    && inpMediaType.startsWith("audio/");
        } else if (outMediaType.startsWith("video/")) {
            return getWidth(inpFormat) == getWidth(outFormat)
                    && getHeight(inpFormat) == getHeight(outFormat)
                    && inpMediaType.startsWith("video/");
        }
        return true;
    }

    public static boolean isCSDIdentical(MediaFormat refFormat, MediaFormat testFormat) {
        String mediaType = refFormat.getString(MediaFormat.KEY_MIME);
        for (int i = 0; ; i++) {
            String csdKey = "csd-" + i;
            boolean refHasCSD = refFormat.containsKey(csdKey);
            boolean testHasCSD = testFormat.containsKey(csdKey);
            if (refHasCSD != testHasCSD) {
                if (ENABLE_LOGS) {
                    Log.w(LOG_TAG, "error, ref fmt has CSD: " + refHasCSD + " test fmt has CSD: " +
                            testHasCSD);
                }
                return false;
            }
            if (refHasCSD) {
                Log.v(LOG_TAG, mediaType + " has " + csdKey);
                ByteBuffer r = refFormat.getByteBuffer(csdKey);
                ByteBuffer t = testFormat.getByteBuffer(csdKey);
                if (!r.equals(t)) {
                    if (ENABLE_LOGS) {
                        Log.w(LOG_TAG, "ref CSD and test CSD buffers are not identical");
                    }
                    return false;
                }
            } else break;
        }
        return true;
    }

    public static boolean isExtractorFormatSimilar(MediaFormat refFormat, MediaFormat testFormat) {
        String refMediaType = refFormat.getString(MediaFormat.KEY_MIME);
        String testMediaType = testFormat.getString(MediaFormat.KEY_MIME);

        if (!refMediaType.equals(testMediaType)) return false;
        if (refFormat.getLong(MediaFormat.KEY_DURATION) !=
                    testFormat.getLong(MediaFormat.KEY_DURATION)) {
            Log.w(LOG_TAG, "Duration mismatches ref / test = " +
                                   refFormat.getLong(MediaFormat.KEY_DURATION) + " / " +
                                   testFormat.getLong(MediaFormat.KEY_DURATION));
            // TODO (b/163477410)(b/163478168)
            // return false;
        }
        if (!isCSDIdentical(refFormat, testFormat)) return false;
        return isFormatSimilar(refFormat, testFormat);
    }

    public static MediaCodecInfo getCodecInfo(String codecName) {
        return Arrays.stream(MEDIA_CODEC_LIST_ALL.getCodecInfos())
                .filter(codecInfo -> codecName.equals(codecInfo.getName()))
                .findFirst()
                .orElse(null);
    }

    public static CodecCapabilities getCodecCapabilities(String codecName, String mediaType) {
        for (MediaCodecInfo codecInfo : MEDIA_CODEC_LIST_ALL.getCodecInfos()) {
            if (codecName.equals(codecInfo.getName())) {
                return codecInfo.getCapabilitiesForType(mediaType);
            }
        }
        return null;
    }

    public static int getMaxSupportedInstances(String codecName, String mediaType) {
        CodecCapabilities caps = getCodecCapabilities(codecName, mediaType);
        return caps != null ? caps.getMaxSupportedInstances() : 0;
    }

    public static int getMaxCodecInstances(String codecName, String mediaType) {
        int maxCodecLimit = 32;
        boolean isLowRamDevice =
                getContext().getSystemService(ActivityManager.class).isLowRamDevice();
        if (isLowRamDevice) {
            maxCodecLimit = LOW_RAM_DEVICE_MAX_INSTANCES;
        }
        return Math.min(getMaxSupportedInstances(codecName, mediaType), maxCodecLimit);
    }

    public static boolean isFeatureRequired(String codecName, String mediaType, String feature) {
        CodecCapabilities caps = getCodecCapabilities(codecName, mediaType);
        return caps != null && caps.isFeatureRequired(feature);
    }

    /**
     * Stop the current codec session and transfer component to uninitialized state.
     * <p>
     * Some legacy OMX components do not properly clear the internal state at stop().
     * Workaround the issue with resetting the component.
     */
    public static void endCodecSession(MediaCodec codec) {
        if (codec.getName().toUpperCase(Locale.getDefault()).startsWith("OMX")) {
            codec.reset();
        } else {
            codec.stop();
        }
    }

    // Device form factors where changing or clearing the wallpaper unbinds the active wallpaper
    // service and triggers UI transitions that bring the Home activity to the foreground,
    // destroying the test activity's rendering surface.
    private static final String[] EXCLUDED_DEVICE_FAMILIES = {
        PackageManager.FEATURE_WATCH,
    };

    private static boolean isExcludedDeviceFamily() {
        PackageManager pm = getContext().getPackageManager();
        for (String feature : EXCLUDED_DEVICE_FAMILIES) {
            if (pm.hasSystemFeature(feature)) {
                return true;
            }
        }
        return false;
    }

    public static void setWallpaperToSolidColor() {
        if (WM != null && WM.isWallpaperSupported() && !isExcludedDeviceFamily()) {
            int width = WM.getDesiredMinimumWidth();
            assertTrue("wallpaper support must be non-zero width", width > 0);
            int height = WM.getDesiredMinimumHeight();
            assertTrue("wallpaper support must be non-zero height", height > 0);
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            new Canvas(bitmap).drawColor(Color.BLACK);
            try {
                int flags = WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;
                WM.setBitmap(bitmap, null, true, flags);
                SystemClock.sleep(WALLPAPER_SETTLE_TIME_MS);
            } catch (IOException e) {
                Log.e(LOG_TAG, "Failed to set solid color", e);
            }
        }
    }

    public static void setWallpaperToSystemDefault() {
        if (WM != null && WM.isWallpaperSupported() && !isExcludedDeviceFamily()) {
            try {
                WM.clear(WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                SystemClock.sleep(WALLPAPER_SETTLE_TIME_MS);
            } catch (IOException e) {
                Log.e(LOG_TAG, "Failed to set wallpaper to system default ", e);
            }
        }
    }

    public static String paramToString(Object[] param) {
        StringBuilder paramStr = new StringBuilder("[  ");
        for (int j = 0; j < param.length - 1; j++) {
            Object o = param[j];
            if (o == null) {
                paramStr.append("null, ");
            } else if (o instanceof String[]) {
                int length = Math.min(((String[]) o).length, 3);
                paramStr.append("{");
                for (int i = 0; i < length; i++) {
                    paramStr.append(((String[]) o)[i]).append(", ");
                }
                paramStr.delete(paramStr.length() - 2, paramStr.length())
                        .append(length == ((String[]) o).length ? "}, " : ", ... }, ");
            } else if (o instanceof int[]) {
                paramStr.append("{");
                for (int i = 0; i < ((int[]) o).length; i++) {
                    paramStr.append(((int[]) o)[i]).append(", ");
                }
                paramStr.delete(paramStr.length() - 2, paramStr.length()).append("}, ");
            } else if (o instanceof Map) {
                int length = 0;
                paramStr.append("{ ");
                Map map = (Map) o;
                for (Object key : map.keySet()) {
                    paramStr.append(key).append(" = ").append(map.get(key)).append(", ");
                    length++;
                    if (length > 1) break;
                }
                paramStr.delete(paramStr.length() - 2, paramStr.length())
                        .append(length == map.size() ? "}, " : ", ... }, ");
            } else if (o instanceof EncoderConfigParams[]) {
                int length = Math.min(((EncoderConfigParams[]) o).length, 3);
                paramStr.append("{");
                for (int i = 0; i < ((EncoderConfigParams[]) o).length; i++) {
                    paramStr.append(((EncoderConfigParams[]) o)[i]).append(", ");
                }
                paramStr.delete(paramStr.length() - 2, paramStr.length())
                        .append(length == ((EncoderConfigParams[]) o).length ? "}, " : ", ... }, ");
            } else paramStr.append(o).append(", ");
        }
        paramStr.delete(paramStr.length() - 2, paramStr.length()).append("  ]");
        return paramStr.toString();
    }

    public static ArrayList<String> compileRequestedMediaTypeList() {
        Set<String> list = new HashSet<>();
        for (Map.Entry<String, String> entry : CODEC_SEL_KEY_MEDIA_TYPE_MAP.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (mediaTypeSelKeys.contains(key)) {
                list.add(value);
            }
        }
        return new ArrayList<>(list);
    }

    public static ArrayList<String> compileRequiredMediaTypeList(boolean isEncoder,
            boolean needAudio, boolean needVideo) {
        Set<String> list = new HashSet<>();
        if (!isEncoder) {
            if (MediaUtils.hasAudioOutput() && needAudio) {
                // sec 5.1.2
                list.add(MediaFormat.MIMETYPE_AUDIO_AAC);
                list.add(MediaFormat.MIMETYPE_AUDIO_FLAC);
                list.add(MediaFormat.MIMETYPE_AUDIO_MPEG);
                list.add(MediaFormat.MIMETYPE_AUDIO_VORBIS);
                list.add(MediaFormat.MIMETYPE_AUDIO_RAW);
                list.add(MediaFormat.MIMETYPE_AUDIO_OPUS);
                if (IS_AT_LEAST_C && MediaUtils.isIamfRequired()) {
                    list.add(MediaFormat.MIMETYPE_AUDIO_IAMF);
                }
            }
            if (MediaUtils.isHandheld() || MediaUtils.isTablet() || MediaUtils.isTv()
                    || MediaUtils.isAutomotive()) {
                // sec 2.2.2, 2.3.2, 2.5.2
                if (needAudio) {
                    list.add(MediaFormat.MIMETYPE_AUDIO_AAC);
                }
                if (needVideo) {
                    list.add(MediaFormat.MIMETYPE_VIDEO_AVC);
                    list.add(MediaFormat.MIMETYPE_VIDEO_MPEG4);
                    list.add(MediaFormat.MIMETYPE_VIDEO_VP8);
                    list.add(MediaFormat.MIMETYPE_VIDEO_VP9);
                }
            }
            if (MediaUtils.isHandheld() || MediaUtils.isTablet()) {
                // sec 2.2.2
                if (needAudio) {
                    list.add(MediaFormat.MIMETYPE_AUDIO_AMR_NB);
                    list.add(MediaFormat.MIMETYPE_AUDIO_AMR_WB);
                }
                if (needVideo) {
                    list.add(MediaFormat.MIMETYPE_VIDEO_HEVC);
                    if (IS_AT_LEAST_U) {
                        list.add(MediaFormat.MIMETYPE_VIDEO_AV1);
                    }
                }
            }
            if (MediaUtils.isTv() && needVideo) {
                // sec 2.3.2
                list.add(MediaFormat.MIMETYPE_VIDEO_HEVC);
                list.add(MediaFormat.MIMETYPE_VIDEO_MPEG2);
                if (IS_AT_LEAST_U) {
                    list.add(MediaFormat.MIMETYPE_VIDEO_AV1);
                }
            }
        } else {
            if (MediaUtils.hasMicrophone() && needAudio) {
                // sec 5.1.1
                // TODO(b/154423550)
                // list.add(MediaFormat.MIMETYPE_AUDIO_RAW);
                list.add(MediaFormat.MIMETYPE_AUDIO_FLAC);
                list.add(MediaFormat.MIMETYPE_AUDIO_OPUS);
            }
            if (MediaUtils.isHandheld() || MediaUtils.isTablet() || MediaUtils.isTv()
                    || MediaUtils.isAutomotive()) {
                // sec 2.2.2, 2.3.2, 2.5.2
                if (needAudio) {
                    list.add(MediaFormat.MIMETYPE_AUDIO_AAC);
                }
                if (needVideo) {
                    if ((MediaUtils.isHandheld() || MediaUtils.isTablet() || MediaUtils.isTv())
                            && IS_AT_LEAST_U) {
                        list.add(MediaFormat.MIMETYPE_VIDEO_AV1);
                    }
                    list.add(MediaFormat.MIMETYPE_VIDEO_AVC);
                    list.add(MediaFormat.MIMETYPE_VIDEO_VP8);
                }
            }
            if ((MediaUtils.isHandheld() || MediaUtils.isTablet()) && needAudio) {
                // sec 2.2.2
                list.add(MediaFormat.MIMETYPE_AUDIO_AMR_NB);
                list.add(MediaFormat.MIMETYPE_AUDIO_AMR_WB);
            }
        }
        return new ArrayList<>(list);
    }

    private static ArrayList<String> compileCompleteTestMediaTypesList(boolean isEncoder,
            boolean needAudio, boolean needVideo) {
        ArrayList<String> mediaTypes = new ArrayList<>();
        if (mediaTypeSelKeys == null) {
            ArrayList<String> cddRequiredMediaTypesList =
                    compileRequiredMediaTypeList(isEncoder, needAudio, needVideo);
            MediaCodecInfo[] codecInfos = MEDIA_CODEC_LIST_REGULAR.getCodecInfos();
            for (MediaCodecInfo codecInfo : codecInfos) {
                if (codecInfo.isEncoder() != isEncoder) continue;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && codecInfo.isAlias()) continue;
                String[] types = codecInfo.getSupportedTypes();
                for (String type : types) {
                    if (mediaTypePrefix != null && !type.startsWith(mediaTypePrefix)) {
                        continue;
                    }
                    if (!needAudio && type.startsWith("audio/")) continue;
                    if (!needVideo && type.startsWith("video/")) continue;
                    if (!mediaTypes.contains(type)) {
                        mediaTypes.add(type);
                    }
                }
            }
            if (mediaTypePrefix != null) {
                return mediaTypes;
            }
            // feature_video_output is not exposed to package manager. Testing for video output
            // ports, such as VGA, HDMI, DisplayPort, or a wireless port for display is also not
            // direct.
            /* sec 5.2: device implementations include an embedded screen display with the
            diagonal length of at least 2.5 inches or include a video output port or declare the
            support of a camera */
            if (isEncoder && needVideo
                    && (MediaUtils.hasCamera() || MediaUtils.getScreenSizeInInches() >= 2.5)
                    && !mediaTypes.contains(MediaFormat.MIMETYPE_VIDEO_AVC)
                    && !mediaTypes.contains(MediaFormat.MIMETYPE_VIDEO_VP8)) {
                // Add required cdd mediaTypes here so that respective codec tests fail.
                mediaTypes.add(MediaFormat.MIMETYPE_VIDEO_AVC);
                mediaTypes.add(MediaFormat.MIMETYPE_VIDEO_VP8);
                Log.e(LOG_TAG, "device must support at least one of VP8 or AVC video encoders");
            }
            for (String mediaType : cddRequiredMediaTypesList) {
                if (!mediaTypes.contains(mediaType)) {
                    // Add required cdd mediaTypes here so that respective codec tests fail.
                    mediaTypes.add(mediaType);
                    Log.e(LOG_TAG, "no codec found for mediaType " + mediaType
                            + " as required by cdd");
                }
            }
        } else {
            mediaTypes = compileRequestedMediaTypeList();
            mediaTypes.removeIf(
                    mediaType -> selectCodecs(mediaType, null, null, isEncoder).isEmpty());
        }
        return mediaTypes;
    }

    public static ArrayList<String> compileMediaTypesList(ComponentClass selectSwitch,
            boolean needAudio, boolean needVideo) {
        return Arrays.stream(MEDIA_CODEC_LIST_REGULAR.getCodecInfos())
                .filter(codecInfo -> {
                    boolean isHardware = codecInfo.isHardwareAccelerated();
                    boolean isSoftware = codecInfo.isSoftwareOnly();
                    return (selectSwitch == ComponentClass.HARDWARE && isHardware)
                            || (selectSwitch == ComponentClass.SOFTWARE && isSoftware)
                            || (selectSwitch == ComponentClass.ALL);
                })
                .flatMap(codecInfo -> Arrays.stream(codecInfo.getSupportedTypes()))
                .filter(type -> {
                    boolean isAudioType = type.startsWith("audio/");
                    boolean isVideoType = type.startsWith("video/");
                    return (needAudio && isAudioType) || (needVideo && isVideoType);
                })
                .distinct()
                .collect(Collectors.toCollection(ArrayList::new));
    }

    public static List<Object[]> prepareParamList(List<Object[]> exhaustiveArgsList,
            boolean isEncoder, boolean needAudio, boolean needVideo, boolean mustTestAllCodecs) {
        return prepareParamList(exhaustiveArgsList, isEncoder, needAudio, needVideo,
                mustTestAllCodecs, ComponentClass.ALL, null /* features */,
                false /*ignoreModeDuringSelection*/);
    }

    public static List<Object[]> prepareParamList(List<Object[]> exhaustiveArgsList,
            boolean isEncoder, boolean needAudio, boolean needVideo, boolean mustTestAllCodecs,
            boolean ignoreModeDuringSelection) {
        return prepareParamList(exhaustiveArgsList, isEncoder, needAudio, needVideo,
                mustTestAllCodecs, ComponentClass.ALL, null /* features */,
                ignoreModeDuringSelection);
    }

    public static List<Object[]> prepareParamList(List<Object[]> exhaustiveArgsList,
            boolean isEncoder, boolean needAudio, boolean needVideo, boolean mustTestAllCodecs,
            ComponentClass selectSwitch) {
        return prepareParamList(exhaustiveArgsList, isEncoder, needAudio, needVideo,
                mustTestAllCodecs, selectSwitch, null, false);
    }

    public static List<Object[]> prepareParamList(List<Object[]> exhaustiveArgsList,
            boolean isEncoder, boolean needAudio, boolean needVideo, boolean mustTestAllCodecs,
            ComponentClass selectSwitch, String[] features) {
        return prepareParamList(exhaustiveArgsList, isEncoder, needAudio, needVideo,
                mustTestAllCodecs, selectSwitch, features, false);
    }

    public static List<Object[]> prepareParamList(List<Object[]> exhaustiveArgsList,
            boolean isEncoder, boolean needAudio, boolean needVideo, boolean mustTestAllCodecs,
            ComponentClass selectSwitch, String[] features, boolean ignoreModeDuringSelection) {
        ArrayList<String> mediaTypes = compileCompleteTestMediaTypesList(isEncoder,
                needAudio, needVideo);
        ArrayList<String> cddRequiredMediaTypesList =
                compileRequiredMediaTypeList(isEncoder, needAudio, needVideo);
        final List<Object[]> argsList = new ArrayList<>();
        int argLength = exhaustiveArgsList.get(0).length;
        for (String mediaType : mediaTypes) {
            ArrayList<String> totalListOfCodecs =
                    selectCodecs(mediaType, null /* formats */, features, isEncoder, selectSwitch);
            ArrayList<String> listOfCodecs = new ArrayList<>();

            // when mustTestAllCodecs, verify that we start with a non-empty list of
            // codecs to test.  If there are no codecs, the system is broken. We will
            // usually trim that list (e.g. as part of CTS/MCTS partitioning) to get the
            // set of codecs that we will actually run in this mode.
            //
            if (mustTestAllCodecs && totalListOfCodecs.size() == 0) {
                listOfCodecs.add(INVALID_CODEC + mediaType);
            }

            for (String codec : totalListOfCodecs) {
                if (!ignoreModeDuringSelection) {
                    // general mode exclusions
                    if (!TestUtils.isTestableCodecInCurrentMode(codec)) {
                        Log.v(LOG_TAG, "codec " + codec + " skipped in mode "
                                        + TestUtils.currentTestModeName());
                        continue;
                    }
                }
                // and then prefix checking exclusions
                if (codecPrefix != null && !codec.startsWith(codecPrefix)) {
                    Log.v(LOG_TAG, "codec " + codec + " skipped, doesn't match prefix "
                                    + codecPrefix);
                    continue;
                }
                if (codecFilter != null && !codecFilter.matcher(codec).matches()) {
                    Log.v(LOG_TAG, "codec " + codec + " skipped, doesn't match pattern");
                    continue;
                }
                listOfCodecs.add(codec);
            }

            // we excluded eligible codecs all the way down to nothing.
            // So we don't need to mess with adding to argsList.
            // we trimmed the candidates down to an empty list; go look at the
            // next mediatype
            if (listOfCodecs.size() == 0) {
                continue;
            }

            boolean miss = true;
            for (Object[] arg : exhaustiveArgsList) {
                // The test param list SupportClass is generated based on cdd requirements indicated
                // in section 5.2, section 5.3 and section 2.3.2. There are a few exceptions for
                // watch and automotive devices. For instance, watch devices do not have any
                // multimedia requirements, automotive devices do not require to support av1 media
                // type. Amend the param list for these form factors.
                if (!cddRequiredMediaTypesList.contains(arg[0])) {
                    for (int i = 0; i < arg.length; i++) {
                        if (arg[i] instanceof SupportClass) {
                            if (arg[i] != SupportClass.CODEC_OPTIONAL) {
                                arg[i] = SupportClass.CODEC_OPTIONAL;
                            }
                        }
                    }
                }
                if (mediaType.equals(arg[0])) {
                    for (String codec : listOfCodecs) {
                        Object[] argUpdate = new Object[argLength + 2];
                        argUpdate[0] = codec;
                        System.arraycopy(arg, 0, argUpdate, 1, argLength);
                        argUpdate[argLength + 1] = paramToString(argUpdate);
                        argsList.add(argUpdate);
                    }
                    miss = false;
                }
            }

            // when we're testing exhaustively... see if we are looking at a media type
            // that has no test vectors.
            // This means
            // -- we're looking at an optional or new media type.
            // -- our test suite is broken, we *should* have an asset for this type.
            //
            if (miss && mustTestAllCodecs) {
                if (!cddRequiredMediaTypesList.contains(mediaType)) {
                    Log.w(LOG_TAG, "no test vectors available for optional mediaType type "
                            + mediaType);
                    continue;
                }

                // create a fake codec name that indicates the
                // brokenness of this particular test case
                // (since it's painful to fail within the parameterization calculation)
                //
                Object[] argUpdate = new Object[argLength + 2];
                argUpdate[0] = "No.Test.Assets.Exist.For." + mediaType;
                argUpdate[1] = mediaType;
                // skipping the initial 'mediatype' slot in the args list
                System.arraycopy(exhaustiveArgsList.get(0), 1, argUpdate, 2, argLength - 1);
                argUpdate[argLength + 1] = paramToString(argUpdate);
                argsList.add(argUpdate);
            }
        }
        return argsList;
    }

    public static ArrayList<String> selectCodecs(String mediaType, ArrayList<MediaFormat> formats,
            String[] features, boolean isEncoder) {
        return selectCodecs(mediaType, formats, features, isEncoder, ComponentClass.ALL);
    }

    public static ArrayList<String> selectCodecs(String mediaType, ArrayList<MediaFormat> formats,
            String[] features, boolean isEncoder, ComponentClass selectSwitch) {
        return selectCodecs(mediaType, formats, features, isEncoder, selectSwitch, false);
    }

    public static ArrayList<String> selectHardwareCodecs(String mediaType,
            ArrayList<MediaFormat> formats, String[] features, boolean isEncoder) {
        return selectCodecs(mediaType, formats, features, isEncoder, ComponentClass.HARDWARE,
                false);
    }

    public static ArrayList<String> selectHardwareCodecs(String mediaType,
            ArrayList<MediaFormat> formats, String[] features, boolean isEncoder,
            boolean allCodecs) {
        return selectCodecs(mediaType, formats, features, isEncoder, ComponentClass.HARDWARE,
                allCodecs);
    }

    /**
     * Get list of supported codecs for the criteria provided
     *
     * @param mediaType The media type component must support
     * @param formats Set of MediaFormat(s) the component must support. If there are no MediaFormat
     *     requirements, null may be provided.
     * @param features List of features(s) the component must support. If there are no feature
     *     requirements, null may be provided.
     * @param isEncoder Is component encoder or decoder
     * @param selectSwitch The component class to select (ALL, HARDWARE, SOFTWARE).
     * @param allCodecs True to search through all codecs, false to search through regular codecs.
     * @return An ArrayList of codec names that match the criteria.
     */
    public static ArrayList<String> selectCodecs(String mediaType, ArrayList<MediaFormat> formats,
            String[] features, boolean isEncoder, ComponentClass selectSwitch, boolean allCodecs) {
        MediaCodecInfo[] codecInfos = allCodecs ? MEDIA_CODEC_LIST_ALL.getCodecInfos()
                                                : MEDIA_CODEC_LIST_REGULAR.getCodecInfos();

        return Arrays.stream(codecInfos)
                .filter(codecInfo -> codecInfo.isEncoder() == isEncoder)
                .filter(codecInfo
                        -> Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !codecInfo.isAlias())
                .filter(codecInfo -> {
                    boolean isHardware = codecInfo.isHardwareAccelerated();
                    boolean isSoftware = codecInfo.isSoftwareOnly();
                    return (selectSwitch == ComponentClass.HARDWARE && isHardware)
                            || (selectSwitch == ComponentClass.SOFTWARE && isSoftware)
                            || (selectSwitch == ComponentClass.ALL);
                })
                .filter(codecInfo
                        -> Arrays.stream(codecInfo.getSupportedTypes())
                                .anyMatch(type -> type.equalsIgnoreCase(mediaType)))
                .filter(codecInfo -> {
                    try {
                        MediaCodecInfo.CodecCapabilities caps =
                                codecInfo.getCapabilitiesForType(mediaType);

                        boolean formatsSupported = formats == null
                                || formats.stream().allMatch(caps::isFormatSupported);

                        boolean featuresSupported = features == null
                                || Arrays.stream(features).allMatch(caps::isFeatureSupported);

                        return formatsSupported && featuresSupported;
                    } catch (IllegalArgumentException e) {
                        return false;
                    }
                })
                .map(MediaCodecInfo::getName)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    public static int getWidth(MediaFormat format) {
        int width = format.getInteger(MediaFormat.KEY_WIDTH, -1);
        if (format.containsKey("crop-left") && format.containsKey("crop-right")) {
            width = format.getInteger("crop-right") + 1 - format.getInteger("crop-left");
        }
        return width;
    }

    public static int getHeight(MediaFormat format) {
        int height = format.getInteger(MediaFormat.KEY_HEIGHT, -1);
        if (format.containsKey("crop-top") && format.containsKey("crop-bottom")) {
            height = format.getInteger("crop-bottom") + 1 - format.getInteger("crop-top");
        }
        return height;
    }

    public static byte[] loadByteArrayFromString(final String str) {
        if (str == null) {
            return null;
        }
        Pattern pattern = Pattern.compile("[0-9a-fA-F]{2}");
        Matcher matcher = pattern.matcher(str);
        // allocate a large enough byte array first
        byte[] tempArray = new byte[str.length() / 2];
        int i = 0;
        while (matcher.find()) {
            tempArray[i++] = (byte) Integer.parseInt(matcher.group(), 16);
        }
        return Arrays.copyOfRange(tempArray, 0, i);
    }

    public static String byteArrayToHexString(byte[] bytes) {
        final char[] hexArray =
                {'0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'};
        char[] hexChars = new char[bytes.length * 3];
        int v;
        for (int j = 0; j < bytes.length; j++) {
            v = bytes[j] & 0xFF;
            hexChars[j * 3] = hexArray[v >>> 4];
            hexChars[j * 3 + 1] = hexArray[v & 0x0F];
            hexChars[j * 3 + 2] = ' ';
        }
        return new String(hexChars);
    }

    protected abstract void enqueueInput(int bufferIndex) throws IOException;

    protected abstract void dequeueOutput(int bufferIndex, MediaCodec.BufferInfo info);

    @Rule
    public final TestName mTestName = new TestName();

    @Before
    public void setUpCodecTestBase() {
        mTestConfig.setLength(0);
        mTestConfig.append("\n##################       Test Details        ####################\n");
        mTestConfig.append("Test Name :- ").append(mTestName.getMethodName()).append("\n");
        mTestConfig.append("Test Parameters :- ").append(mAllTestParams).append("\n");
        if (mCodecName != null && mCodecName.startsWith(INVALID_CODEC)) {
            fail("no valid component available for current test \n" + mTestConfig);
        }
    }

    @After
    public void tearDownCodecTestBase() {
        mSurface = null;
        if (mActivity != null) {
            mActivity.finish();
            mActivity = null;
        }
        if (mImageSurface != null) {
            mImageSurface.release();
            mImageSurface = null;
        }
        if (mCodec != null) {
            mCodec.release();
            mCodec = null;
        }
    }

    // reusable portions of configureCodec(...) are handled here
    // As configureCodec is indicative of start of a fresh encoding / decoding operation,
    // initializations that were made for a different session MUST not be used. To ensure the
    // same, resetContext() is called here. This default initializes all the fields of the test
    // before configuring the component. If the test intends to use a value different from
    // default value then explicit initialization is required.
    protected final void configureCodecCommon(MediaFormat format, boolean isAsync,
            boolean signalEOSWithLastFrame, boolean isEncoder, int flags) {
        if (IS_AT_LEAST_R && ((flags & MediaCodec.CONFIGURE_FLAG_USE_BLOCK_MODEL) != 0)) {
            if (!isAsync) {
                throw new RuntimeException("Block model feature testing requires mode of operation"
                        + " to be asynchronous");
            }
        }
        if (IS_AT_LEAST_U && ((flags & MediaCodec.CONFIGURE_FLAG_USE_CRYPTO_ASYNC) != 0)) {
            if (!isAsync) {
                throw new RuntimeException("Crypto async flag testing requires mode of operation"
                        + " to be asynchronous");
            }
        }

        resetContext(isAsync, signalEOSWithLastFrame);
        mAsyncHandle.setCallBack(mCodec, isAsync);

        mTestEnv.setLength(0);
        mTestEnv.append("###################      Test Environment       #####################\n");
        mTestEnv.append(String.format("Component under test :- %s \n", mCodecName));
        mTestEnv.append("Format under test :- ").append(format).append("\n");
        mTestEnv.append(String.format("Component operating in :- %s mode \n",
                (isAsync ? "asynchronous" : "synchronous")));
        mTestEnv.append(String.format("Component received input eos :- %s \n",
                (signalEOSWithLastFrame ? "with full buffer" : "with empty buffer")));
        mTestEnv.append(String.format("Component is :- %s \n",
                (isEncoder ? "encoder" : "decoder")));
        mTestEnv.append("Component configure flags :- ").append(flags).append("\n");
    }

    protected final void configureCodec(MediaFormat format, boolean isAsync,
            boolean cryptoCallAndSignalEosWithLastFrame, boolean isEncoder) {
        configureCodec(format, isAsync, cryptoCallAndSignalEosWithLastFrame,
                isEncoder, 0 /* flags */);
    }

    protected void configureCodec(MediaFormat format, boolean isAsync,
            boolean cryptoCallAndSignalEosWithLastFrame, boolean isEncoder, int flags) {
        configureCodecCommon(format, isAsync, cryptoCallAndSignalEosWithLastFrame, isEncoder,
                flags);

        // signalEOS flag has nothing to do with configure. We are using this flag to try all
        // available configure apis
        if (cryptoCallAndSignalEosWithLastFrame) {
            mCodec.configure(format, mSurface, null /* crypto */,
                    (isEncoder ? MediaCodec.CONFIGURE_FLAG_ENCODE : 0) | flags);
        } else {
            mCodec.configure(format, mSurface,
                    (isEncoder ? MediaCodec.CONFIGURE_FLAG_ENCODE : 0) | flags,
                    null /* descrambler */);
        }
        if (ENABLE_LOGS) {
            Log.v(LOG_TAG, "codec configured");
        }
    }

    protected void configureCodecInDetachedMode(MediaFormat format, boolean isAsync,
            boolean cryptoCallAndSignalEosWithLastFrame) {
        configureCodecCommon(format, isAsync, cryptoCallAndSignalEosWithLastFrame,
                false /* isEncoder */, MediaCodec.CONFIGURE_FLAG_DETACHED_SURFACE);

        // signalEOS flag has nothing to do with configure. We are using this flag to try all
        // available configure apis
        if (cryptoCallAndSignalEosWithLastFrame) {
            mCodec.configure(format, null /* surface */, null /* crypto */,
                    MediaCodec.CONFIGURE_FLAG_DETACHED_SURFACE);
        } else {
            mCodec.configure(format, null /* surface */,
                    MediaCodec.CONFIGURE_FLAG_DETACHED_SURFACE, null /* descrambler */);
        }
        if (ENABLE_LOGS) {
            Log.v(LOG_TAG, "codec configured");
        }
    }

    public OutputManager getOutputManager() {
        return mOutputBuff;
    }

    public MediaFormat getOutputFormat() {
        return mIsCodecInAsyncMode ? mAsyncHandle.getOutputFormat() : mOutFormat;
    }

    public int getOutputCount() {
        return mOutputCount;
    }

    protected void flushCodec() {
        mCodec.flush();
        // TODO(b/147576107): is it ok to clearQueues right away or wait for some signal
        mAsyncHandle.clearQueues();
        mSawInputEOS = false;
        mSawOutputEOS = false;
        mInputCount = 0;
        mOutputCount = 0;
        mPrevOutputPts = Long.MIN_VALUE;
        if (ENABLE_LOGS) {
            Log.v(LOG_TAG, "codec flushed");
        }
    }

    protected void reConfigureCodec(MediaFormat format, boolean isAsync,
            boolean signalEOSWithLastFrame, boolean isEncoder) {
        /* TODO(b/147348711) */
        if (false) mCodec.stop();
        else mCodec.reset();
        configureCodec(format, isAsync, signalEOSWithLastFrame, isEncoder);
    }

    protected void resetContext(boolean isAsync, boolean signalEOSWithLastFrame) {
        mAsyncHandle.resetContext();
        mIsCodecInAsyncMode = isAsync;
        mSawInputEOS = false;
        mSawOutputEOS = false;
        mSignalEOSWithLastFrame = signalEOSWithLastFrame;
        mInputCount = 0;
        mOutputCount = 0;
        mPrevOutputPts = Long.MIN_VALUE;
        mSignalledOutFormatChanged = false;
    }

    protected void enqueueEOS(int bufferIndex) {
        if (!mSawInputEOS) {
            mCodec.queueInputBuffer(bufferIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            mSawInputEOS = true;
            if (ENABLE_LOGS) {
                Log.v(LOG_TAG, "Queued End of Stream");
            }
        }
    }

    protected void doWork(int frameLimit) throws InterruptedException, IOException {
        int frameCount = 0;
        if (mIsCodecInAsyncMode) {
            // dequeue output after inputEOS is expected to be done in waitForAllOutputs()
            while (!mAsyncHandle.hasSeenError() && !mSawInputEOS && frameCount < frameLimit) {
                Pair<Integer, MediaCodec.BufferInfo> element = mAsyncHandle.getWork();
                if (element != null) {
                    int bufferID = element.first;
                    MediaCodec.BufferInfo info = element.second;
                    if (info != null) {
                        // <id, info> corresponds to output callback. Handle it accordingly
                        dequeueOutput(bufferID, info);
                    } else {
                        // <id, null> corresponds to input callback. Handle it accordingly
                        enqueueInput(bufferID);
                        frameCount++;
                    }
                }
            }
        } else {
            MediaCodec.BufferInfo outInfo = new MediaCodec.BufferInfo();
            // dequeue output after inputEOS is expected to be done in waitForAllOutputs()
            while (!mSawInputEOS && frameCount < frameLimit) {
                int outputBufferId = mCodec.dequeueOutputBuffer(outInfo, Q_DEQ_TIMEOUT_US);
                if (outputBufferId >= 0) {
                    dequeueOutput(outputBufferId, outInfo);
                } else if (outputBufferId == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    mOutFormat = mCodec.getOutputFormat();
                    mSignalledOutFormatChanged = true;
                }
                int inputBufferId = mCodec.dequeueInputBuffer(Q_DEQ_TIMEOUT_US);
                if (inputBufferId != -1) {
                    enqueueInput(inputBufferId);
                    frameCount++;
                }
            }
        }
    }

    protected void queueEOS() throws InterruptedException {
        if (mIsCodecInAsyncMode) {
            while (!mAsyncHandle.hasSeenError() && !mSawInputEOS) {
                Pair<Integer, MediaCodec.BufferInfo> element = mAsyncHandle.getWork();
                if (element != null) {
                    int bufferID = element.first;
                    MediaCodec.BufferInfo info = element.second;
                    if (info != null) {
                        dequeueOutput(bufferID, info);
                    } else {
                        enqueueEOS(element.first);
                    }
                }
            }
        } else {
            MediaCodec.BufferInfo outInfo = new MediaCodec.BufferInfo();
            while (!mSawInputEOS) {
                int outputBufferId = mCodec.dequeueOutputBuffer(outInfo, Q_DEQ_TIMEOUT_US);
                if (outputBufferId >= 0) {
                    dequeueOutput(outputBufferId, outInfo);
                } else if (outputBufferId == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    mOutFormat = mCodec.getOutputFormat();
                    mSignalledOutFormatChanged = true;
                }
                int inputBufferId = mCodec.dequeueInputBuffer(Q_DEQ_TIMEOUT_US);
                if (inputBufferId != -1) {
                    enqueueEOS(inputBufferId);
                }
            }
        }
    }

    protected void waitForAllOutputs() throws InterruptedException {
        if (mIsCodecInAsyncMode) {
            while (!mAsyncHandle.hasSeenError() && !mSawOutputEOS) {
                Pair<Integer, MediaCodec.BufferInfo> element = mAsyncHandle.getOutput();
                if (element != null) {
                    dequeueOutput(element.first, element.second);
                }
            }
        } else {
            MediaCodec.BufferInfo outInfo = new MediaCodec.BufferInfo();
            while (!mSawOutputEOS) {
                int outputBufferId = mCodec.dequeueOutputBuffer(outInfo, Q_DEQ_TIMEOUT_US);
                if (outputBufferId >= 0) {
                    dequeueOutput(outputBufferId, outInfo);
                } else if (outputBufferId == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    mOutFormat = mCodec.getOutputFormat();
                    mSignalledOutFormatChanged = true;
                }
            }
        }
        validateTestState();
    }

    protected void validateTestState() {
        assertFalse("Encountered error in async mode. \n" + mTestConfig + mTestEnv
                + mAsyncHandle.getErrMsg(), mAsyncHandle.hasSeenError());
        if (mInputCount > 0) {
            assertTrue(String.format("fed %d input frames, received no output frames \n",
                    mInputCount) + mTestConfig + mTestEnv, mOutputCount > 0);
        }
        /*if (mInputCount == 0 && mInputCount != mOutputCount) {
            String msg = String.format("The number of output frames received is not same as number "
                            + "of input frames queued. Output count is %d, Input count is %d \n",
                    mOutputCount, mInputCount);
            // check the pts lists to see what frames are dropped, the below call is needed to
            // get useful error messages
            mOutputBuff.isOutPtsListIdenticalToInpPtsList(true);
            fail(msg + mTestConfig + mTestEnv + mOutputBuff.getErrMsg());
        }*/
    }

    protected void insertHdrDynamicInfo(String key, byte[] info) {
        final Bundle params = new Bundle();
        params.putByteArray(key, info);
        mCodec.setParameters(params);
    }

    protected PersistableBundle validateMetrics(String codec) {
        PersistableBundle metrics = mCodec.getMetrics();
        assertNotNull("error! MediaCodec.getMetrics() returns null \n" + mTestConfig + mTestEnv,
                metrics);
        assertEquals("error! metrics#MetricsConstants.CODEC is not as expected \n" + mTestConfig
                + mTestEnv, metrics.getString(MediaCodec.MetricsConstants.CODEC), codec);
        assertEquals("error! metrics#MetricsConstants.MODE is not as expected \n" + mTestConfig
                        + mTestEnv, mIsAudio ? MediaCodec.MetricsConstants.MODE_AUDIO :
                        MediaCodec.MetricsConstants.MODE_VIDEO,
                metrics.getString(MediaCodec.MetricsConstants.MODE));
        return metrics;
    }

    protected PersistableBundle validateMetrics(String codec, MediaFormat format) {
        PersistableBundle metrics = validateMetrics(codec);
        if (mIsVideo) {
            assertEquals("error! metrics#MetricsConstants.WIDTH is not as expected\n" + mTestConfig
                            + mTestEnv, metrics.getInt(MediaCodec.MetricsConstants.WIDTH),
                    getWidth(format));
            assertEquals("error! metrics#MetricsConstants.HEIGHT is not as expected\n" + mTestConfig
                            + mTestEnv, metrics.getInt(MediaCodec.MetricsConstants.HEIGHT),
                    getHeight(format));
        }
        assertEquals("error! metrics#MetricsConstants.SECURE is not as expected\n" + mTestConfig
                + mTestEnv, 0, metrics.getInt(MediaCodec.MetricsConstants.SECURE));
        return metrics;
    }

    public void validateColorAspects(MediaFormat fmt, int range, int standard, int transfer) {
        int colorRange = fmt.getInteger(MediaFormat.KEY_COLOR_RANGE, UNSPECIFIED);
        int colorStandard = fmt.getInteger(MediaFormat.KEY_COLOR_STANDARD, UNSPECIFIED);
        int colorTransfer = fmt.getInteger(MediaFormat.KEY_COLOR_TRANSFER, UNSPECIFIED);
        if (range > UNSPECIFIED) {
            assertEquals("error! color range mismatch \n" + mTestConfig + mTestEnv, range,
                    colorRange);
        }
        if (standard > UNSPECIFIED) {
            assertEquals("error! color standard mismatch \n" + mTestConfig + mTestEnv, standard,
                    colorStandard);
        }
        if (transfer > UNSPECIFIED) {
            assertEquals("error! color transfer mismatch \n" + mTestConfig + mTestEnv, transfer,
                    colorTransfer);
        }
    }

    protected void validateHDRInfo(String hdrInfoKey, ByteBuffer hdrInfoRef, ByteBuffer hdrInfoTest,
            Long framePts) {
        if (!hdrInfoRef.equals(hdrInfoTest)) {
            StringBuilder msg = new StringBuilder(
                    "###################       Error Details         #####################\n");
            byte[] ref = new byte[hdrInfoRef.capacity()];
            hdrInfoRef.get(ref);
            hdrInfoRef.rewind();
            byte[] test = new byte[hdrInfoTest.capacity()];
            hdrInfoTest.get(test);
            hdrInfoTest.rewind();
            msg.append("ref info :- \n");
            for (byte b : ref) {
                msg.append(String.format("%2x ", b));
            }
            msg.append("\ntest info :- \n");
            for (byte b : test) {
                msg.append(String.format("%2x ", b));
            }
            fail("Frame pts " + framePts + ": error! mismatch seen between ref and test info of "
                    + hdrInfoKey + "\n" + mTestConfig + mTestEnv + msg);
        }
        if (hdrInfoKey.equals(MediaFormat.KEY_HDR10_PLUS_INFO)) {
            // HDR10+ metadata has to start with the following bytes.
            final byte[] expectedHdr10PlusPayloadPrefix = {
                // itu_t_t35_country_code == 0xB5
                (byte) 0xB5,
                // itu_t_t35_terminal_provider_code == 0x003C
                (byte) 0x00,
                (byte) 0x3C,
                // itu_t_t35_terminal_provider_oriented_code == 0x0001
                (byte) 0x00,
                (byte) 0x01,
                // application_identifier == 0x04
                (byte) 0x04,
            };
            assertTrue(
                    "Not enough bytes in HDR10+ payload",
                    hdrInfoTest.remaining() >= expectedHdr10PlusPayloadPrefix.length);
            byte[] actualHdr10PlusPayloadPrefix = new byte[expectedHdr10PlusPayloadPrefix.length];
            hdrInfoTest.get(actualHdr10PlusPayloadPrefix);
            assertTrue(
                    "HDR10+ payload does contains invalid byte prefix",
                    Arrays.equals(expectedHdr10PlusPayloadPrefix, actualHdr10PlusPayloadPrefix));
        }
    }

    protected void validateHDRInfo(MediaFormat fmt, String hdrInfoKey, ByteBuffer hdrInfoRef,
            Long framePts) {
        ByteBuffer hdrInfo = fmt.getByteBuffer(hdrInfoKey, null);
        assertNotNull("error! no " + hdrInfoKey + " present in format : " + fmt + "\n "
                + mTestConfig + mTestEnv, hdrInfo);
        validateHDRInfo(hdrInfoKey, hdrInfoRef, hdrInfo, framePts);
    }

    protected void setUpSurface(CodecTestActivity activity) throws InterruptedException {
        activity.waitTillSurfaceIsCreated();
        mSurface = activity.getSurface();
        assertNotNull("Surface created is null \n" + mTestConfig + mTestEnv, mSurface);
        assertTrue("Surface created is invalid \n" + mTestConfig + mTestEnv, mSurface.isValid());
    }

    protected void setUpSurface(int width, int height, int format, int maxImages,
            int surfaceId, Function<ImageSurface.ImageAndAttributes, Boolean> predicate) {
        mImageSurface.createSurface(width, height, format, maxImages, surfaceId, predicate);
        mSurface = mImageSurface.getSurface();
        assertNotNull("Surface created is null \n" + mTestConfig + mTestEnv, mSurface);
        assertTrue("Surface created is invalid \n" + mTestConfig + mTestEnv, mSurface.isValid());
    }
}
