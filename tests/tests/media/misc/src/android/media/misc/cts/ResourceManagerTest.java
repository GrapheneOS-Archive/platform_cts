/*
 * Copyright 2015 The Android Open Source Project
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

package android.media.misc.cts;

import static android.media.codec.Flags.FLAG_RECLAIM_RESOURCES_ON_PROCESS_FROZEN;

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.content.Intent;
import android.media.MediaFormat;
import android.os.Build;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresDevice;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.rule.ActivityTestRule;

import com.android.compatibility.common.util.ApiLevelUtil;
import com.android.compatibility.common.util.FrameworkSpecificTest;
import com.android.compatibility.common.util.UserHelper;
import com.android.media.codec.flags.Flags;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Verification of ResourceManagerService functionality.
 *
 * This tests codec reclaim by launching 2 activities:
 * - Activity1: A background activity (that runs in its own process) that creates,
 *   configures and starts an allowable number of codecs.
 * - Activity2: A foreground activity (that runs in its own process) that creates,
 *   configures and starts codecs, which would reclaim codecs from the Activity1.
 *
 * The Activity2 is started 5 seconds after Activity1 to give enough time for
 * Activity1 to use all the codecs available.
 *
 * Once started, Activity1 waits for (at most) 15 seconds for a possible exception.
 * If the expected exception (MediaCodec.CodecException#ERROR_RECLAIMED) was caught,
 * it will finish/complete the Activity with SUCCESS or FAILED otherwise.
 *
 * Once started, Activity2 is expected to successfully create, configure and start the
 * codecs (possibly by reclaiming a codec from Activity1). This activity ends with SUCCESS
 * upon successful codec operation or FAILED otherwise.
 *
 * The test waits on both the Activities to complete with SUCCESS for the test to PASS.
 *
 * Since Activity1 starts vendor supported maximum concurrent codecs, on some devices
 * this may cause the device to run out of memory before codec reclaimation is signaled.
 * When the device runs out of memory, lmkd kills the applications (including the test Activities).
 * Upon lmkd killing test Activities, the test FAILs.
 * To avoid that, the test reduces the maximum (concurrent) codec instances on low ram devices
 * to 8 (from 32).
 * This may result in test not verifying reclaimation.
 */
@RequiresDevice
@AppModeFull(reason = "TODO: evaluate and port to instant")
@FrameworkSpecificTest
@RunWith(AndroidJUnit4.class)
public class ResourceManagerTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    public static final boolean FIRST_SDK_IS_AT_LEAST_U =
            ApiLevelUtil.isFirstApiAfter(Build.VERSION_CODES.TIRAMISU);
    public static final boolean SDK_IS_AT_LEAST_U =
            ApiLevelUtil.isAfter(Build.VERSION_CODES.TIRAMISU);

    @Rule
    public final ActivityTestRule<ResourceManagerStubActivity> mActivityRule =
            new ActivityTestRule<>(ResourceManagerStubActivity.class, false, false);

    private UserHelper mUserHelper;

    @Before
    public void setUp() {
        mUserHelper = new UserHelper();
    }

    private void doTestReclaimResource(int type1, int type2,
            boolean highResolutionForActivity1,
            boolean highResolutionForActivity2) throws Exception {
        boolean highResolution = highResolutionForActivity1 || highResolutionForActivity2;
        // Run high resolution test case only when the devices shipped on U.
        if (SDK_IS_AT_LEAST_U || !highResolution) {
            ResourceManagerStubActivity activity = mActivityRule.launchActivity(new Intent());
            activity.testReclaimResource(type1, type2, highResolutionForActivity1,
                    highResolutionForActivity2);
            activity.finish();
        } else {
            assumeTrue("The Device should be on at least SDK U", false);
        }
    }

    private void doTestVideoCodecReclaim(boolean highResolution, String mimeType)
            throws Exception {
        assumeFalse("Camera is not support for visible background users",
                mUserHelper.isVisibleBackgroundUser());
        // Run high resolution test case only when the devices shipped on U.
        if (SDK_IS_AT_LEAST_U || !highResolution) {
            ResourceManagerStubActivity activity = mActivityRule.launchActivity(new Intent());
            activity.testVideoCodecReclaim(highResolution, mimeType);
            activity.finish();
        } else {
            assumeTrue("The Device should be on at least SDK U", false);
        }
    }

    private void doTestCodecImportanceReclaim(boolean highResolution, String mimeType,
            boolean changeImportanceAtConfig) throws Exception {
        // Run high resolution test case only when the devices shipped on U.
        if (SDK_IS_AT_LEAST_U || !highResolution) {
            ResourceManagerStubActivity activity = mActivityRule.launchActivity(new Intent());
            // Let the test pick the codec name, width, height.
            String codecName = "none";
            int width = 0;
            int height = 0;
            activity.doTestCodecImportanceReclaimResource(
                    codecName, mimeType, width, height, highResolution, changeImportanceAtConfig);
            activity.finish();
        } else {
            assumeTrue("The Device should be on at least SDK U", false);
        }
    }

    // Following 6 test cases verify the below usecase:
    // Activity1 creates allowable number of secure and/or unsecure decoders at
    // lowest resolution supported in the background.
    // Activity2 creates 1 secure or unsecure decoder at the lowest supported resolution.
    @Test
    public void testReclaimResourceNonsecureVsNonsecure() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, false, false);
    }

    @Test
    public void testReclaimResourceNonsecureVsSecure() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_SECURE, false, false);
    }

    @Test
    public void testReclaimResourceSecureVsNonsecure() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_SECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, false, false);
    }

    @Test
    public void testReclaimResourceSecureVsSecure() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_SECURE,
                ResourceManagerTestActivityBase.TYPE_SECURE, false, false);
    }

    @Test
    public void testReclaimResourceMixVsNonsecure() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_MIX,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, false, false);
    }

    @Test
    public void testReclaimResourceMixVsSecure() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_MIX,
                ResourceManagerTestActivityBase.TYPE_SECURE, false, false);
    }

    // Following 6 test cases verify the below usecase:
    // Activity1 creates allowable number of secure and/or unsecure decoders at
    // highest resolution supported in the background.
    // Activity2 creates 1 secure or unsecure decoder at the highest supported resolution.
    @Test
    public void testReclaimResourceNonsecureVsNonsecureHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, true, true);
    }

    @Test
    public void testReclaimResourceNonsecureVsSecureHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_SECURE, true, true);
    }

    @Test
    public void testReclaimResourceSecureVsNonsecureHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_SECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, true, true);
    }

    @Test
    public void testReclaimResourceSecureVsSecureHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_SECURE,
                ResourceManagerTestActivityBase.TYPE_SECURE, true, true);
    }

    @Test
    public void testReclaimResourceMixVsNonsecureHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_MIX,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, true, true);
    }

    @Test
    public void testReclaimResourceMixVsSecureHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_MIX,
                ResourceManagerTestActivityBase.TYPE_SECURE, true, true);
    }

    // Following 6 test cases verify the below usecase:
    // Activity1 creates allowable number of secure and/or unsecure decoders at
    // lowest resolution supported in the background.
    // Activity2 creates 1 secure or unsecure decoder at the highest supported resolution.
    @Test
    public void testReclaimResourceNonsecureVsNonsecureLowHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, false, true);
    }

    @Test
    public void testReclaimResourceNonsecureVsSecureLowHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_SECURE, false, true);
    }

    @Test
    public void testReclaimResourceSecureVsNonsecureLowHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_SECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, false, true);
    }

    @Test
    public void testReclaimResourceSecureVsSecureLowHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_SECURE,
                ResourceManagerTestActivityBase.TYPE_SECURE, false, true);
    }

    @Test
    public void testReclaimResourceMixVsNonsecureLowHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_MIX,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, false, true);
    }

    @Test
    public void testReclaimResourceMixVsSecureLowHighResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_MIX,
                ResourceManagerTestActivityBase.TYPE_SECURE, false, true);
    }

    // Following 6 test cases verify the below usecase:
    // Activity1 creates allowable number of secure and/or unsecure decoders at
    // highest resolution supported in the background.
    // Activity2 creates 1 secure or unsecure decoder at the lowest supported resolution.
    @Test
    public void testReclaimResourceNonsecureVsNonsecureHighLowResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, true, false);
    }

    @Test
    public void testReclaimResourceNonsecureVsSecureHighLowResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_SECURE, true, false);
    }

    @Test
    public void testReclaimResourceSecureVsNonsecureHighLowResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_SECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, true, false);
    }

    @Test
    public void testReclaimResourceSecureVsSecureHighLowResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_SECURE,
                ResourceManagerTestActivityBase.TYPE_SECURE, true, false);
    }

    @Test
    public void testReclaimResourceMixVsNonsecureHighLowResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_MIX,
                ResourceManagerTestActivityBase.TYPE_NONSECURE, true, false);
    }

    @Test
    public void testReclaimResourceMixVsSecureHighLowResolution() throws Exception {
        doTestReclaimResource(ResourceManagerTestActivityBase.TYPE_MIX,
                ResourceManagerTestActivityBase.TYPE_SECURE, true, false);
    }

    // Activity1 creates allowable number of AVC decoders and encoders at
    // lowest resolution supported in the background.
    // Activity2 starts MediaRecorder using camera and AVC encoder at
    // the lowest supported resolution.
    @Test
    public void testAVCVideoCodecReclaimLowResolution() throws Exception {
        doTestVideoCodecReclaim(false, MediaFormat.MIMETYPE_VIDEO_AVC);
    }

    // Activity1 creates allowable number of AVC decoders and encoders at
    // highest resolution supported in the background.
    // Activity2 starts MediaRecorder using camera and AVC encoder at
    // the highest supported resolution.
    @Test
    public void testAVCVideoCodecReclaimHighResolution() throws Exception {
        doTestVideoCodecReclaim(true, MediaFormat.MIMETYPE_VIDEO_AVC);
    }

    // Activity1 creates allowable number of HEVC decoders and encoders at
    // lowest resolution supported in the background.
    // Activity2 starts MediaRecorder using camera and HEVC encoder at
    // the lowest supported resolution.
    @Test
    public void testHEVCVideoCodecReclaimLowResolution() throws Exception {
        doTestVideoCodecReclaim(false, MediaFormat.MIMETYPE_VIDEO_HEVC);
    }

    // Activity1 creates allowable number of HEVC decoders and encoders at
    // highest resolution supported in the background.
    // Activity2 starts MediaRecorder using camera and HEVC encoder at
    // the highest supported resolution.
    @Test
    public void testHEVCVideoCodecReclaimHighResolution() throws Exception {
        doTestVideoCodecReclaim(true, MediaFormat.MIMETYPE_VIDEO_HEVC);
    }

    // Activity creates allowable number of AVC decoders at
    // lowest resolution supported.
    // The first codec is configured at lower importance so that the test verifies
    // that the first codec is reclaimed while starting a more important codec
    // at the later stage (when all codec resources run out).
    // Once the first (lower importance) is reclaimed, the test attempts to configure
    // another lower importance codec, which it expects to fail.
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CODEC_IMPORTANCE)
    public void testAVCVideoCodecImportanceReclaimLowResolution() throws Exception {
        doTestCodecImportanceReclaim(false, /*low resolution*/
                                     MediaFormat.MIMETYPE_VIDEO_AVC, /*use avc codec*/
                                     true /*change importance during codec configuration*/);
    }

    // Activity creates allowable number of AVC decoders at
    // highest resolution supported.
    // The first codec is configured at lower importance so that the test verifies
    // that the first codec is reclaimed while starting a more important codec
    // at the later stage (when all codec resources run out).
    // Once the first (lower importance) is reclaimed, the test attempts to configure
    // another lower importance codec, which it expects to fail.
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CODEC_IMPORTANCE)
    public void testAVCVideoCodecImportanceReclaimHighResolution() throws Exception {
        doTestCodecImportanceReclaim(true, /*high resolution */
                                     MediaFormat.MIMETYPE_VIDEO_AVC, /*use avc codec*/
                                     true /*change importance during codec configuration*/);
    }

    // Activity creates allowable number of HEVC decoders at
    // lowest resolution supported.
    // The first codec is configured at lower importance so that the test verifies
    // that the first codec is reclaimed while starting a more important codec
    // at the later stage (when all codec resources run out).
    // Once the first (lower importance) is reclaimed, the test attempts to configure
    // another lower importance codec, which it expects to fail.
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CODEC_IMPORTANCE)
    public void testHEVCVideoCodecImportanceReclaimLowResolution() throws Exception {
        doTestCodecImportanceReclaim(false, /*low resolution*/
                                     MediaFormat.MIMETYPE_VIDEO_HEVC, /*use hevc codec*/
                                     true /*change importance during codec configuration*/);
    }

    // Activity creates allowable number of HEVC decoders at
    // highest resolution supported.
    // The first codec is configured at lower importance so that the test verifies
    // that the first codec is reclaimed while starting a more important codec
    // at the later stage (when all codec resources run out).
    // Once the first (lower importance) is reclaimed, the test attempts to configure
    // another lower importance codec, which it expects to fail.
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CODEC_IMPORTANCE)
    public void testHEVCVideoCodecImportanceReclaimHighResolution() throws Exception {
        doTestCodecImportanceReclaim(true, /*high resolution */
                                     MediaFormat.MIMETYPE_VIDEO_HEVC, /*use hevc codec*/
                                     true /*change importance during codec configuration*/);
    }

    // Activity creates allowable number of AVC decoders at
    // lowest resolution supported.
    // All the codecs are configured with the default importance (highest)
    // But, when we get a INSUFFICIENT_RESOURCE, we lower the importance of the
    // first codec so that we can create/start one more codec by reclaiming the
    // first codec (that has lower importance now)
    // Once the first (lower importance) is reclaimed, the test attempts to configure
    // another lower importance codec, which it expects to fail.
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CODEC_IMPORTANCE)
    public void testAVCVideoCodecImportanceReclaimWithSetParamLowResolution() throws Exception {
        doTestCodecImportanceReclaim(false, /*low resolution*/
                                     MediaFormat.MIMETYPE_VIDEO_AVC, /*use avc codec*/
                                     false /*change importance after codec config with setParam*/);
    }

    // Activity creates allowable number of AVC decoders at
    // highest resolution supported.
    // All the codecs are configured with the default importance (highest)
    // But, when we get a INSUFFICIENT_RESOURCE, we lower the importance of the
    // first codec so that we can create/start one more codec by reclaiming the
    // first codec (that has lower importance now)
    // Once the first (lower importance) is reclaimed, the test attempts to configure
    // another lower importance codec, which it expects to fail.
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CODEC_IMPORTANCE)
    public void testAVCVideoCodecImportanceReclaimWithSetParamHighResolution() throws Exception {
        doTestCodecImportanceReclaim(true, /*high resolution*/
                                     MediaFormat.MIMETYPE_VIDEO_AVC, /*use avc codec*/
                                     false /*change importance after codec config with setParam*/);
    }

    // Activity creates allowable number of HEVC decoders at
    // lowest resolution supported.
    // All the codecs are configured with the default importance (highest)
    // But, when we get a INSUFFICIENT_RESOURCE, we lower the importance of the
    // first codec so that we can create/start one more codec by reclaiming the
    // first codec (that has lower importance now)
    // Once the first (lower importance) is reclaimed, the test attempts to configure
    // another lower importance codec, which it expects to fail.
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CODEC_IMPORTANCE)
    public void testHEVCVideoCodecImportanceReclaimWithSetParamLowResolution() throws Exception {
        doTestCodecImportanceReclaim(false, /*low resolution*/
                                     MediaFormat.MIMETYPE_VIDEO_HEVC, /*use hevc codec*/
                                     false /*change importance after codec config with setParam*/);
    }

    // Activity creates allowable number of HEVC decoders at
    // highest resolution supported.
    // All the codecs are configured with the default importance (highest)
    // But, when we get a INSUFFICIENT_RESOURCE, we lower the importance of the
    // first codec so that we can create/start one more codec by reclaiming the
    // first codec (that has lower importance now)
    // Once the first (lower importance) is reclaimed, the test attempts to configure
    // another lower importance codec, which it expects to fail.
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_CODEC_IMPORTANCE)
    public void testHEVCVideoCodecImportanceReclaimWithSetParamHighResolution() throws Exception {
        doTestCodecImportanceReclaim(true, /*high resolution */
                                     MediaFormat.MIMETYPE_VIDEO_HEVC, /*use hevc codec*/
                                     false /*change importance after codec config with setParam*/);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_RECLAIM_RESOURCES_ON_PROCESS_FROZEN)
    public void testForFrozenForegroundApp() throws Exception {
        ResourceManagerStubActivity activity = mActivityRule.launchActivity(new Intent());
        activity.testReclaimResourceForFrozenForegroundApp(
                ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE);
        activity.finish();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_RECLAIM_RESOURCES_ON_PROCESS_FROZEN)
    public void testForFrozenBackgroundApp() throws Exception {
        ResourceManagerStubActivity activity = mActivityRule.launchActivity(new Intent());
        activity.testReclaimResourceForFrozenBackgroundApp(
                ResourceManagerTestActivityBase.TYPE_NONSECURE,
                ResourceManagerTestActivityBase.TYPE_NONSECURE);
        activity.finish();
    }
}
