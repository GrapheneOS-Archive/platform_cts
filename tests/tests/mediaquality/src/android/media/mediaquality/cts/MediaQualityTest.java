/*
 * Copyright 2024 The Android Open Source Project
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

package android.media.mediaquality.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.media.quality.ActiveProcessingPicture;
import android.media.quality.AmbientBacklightEvent;
import android.media.quality.AmbientBacklightMetadata;
import android.media.quality.AmbientBacklightSettings;
import android.media.quality.DolbyAudioProcessingCapabilities;
import android.media.quality.DolbyAudioProcessingSettings;
import android.media.quality.DtsVirtualXCapabilities;
import android.media.quality.DtsVirtualXSettings;
import android.media.quality.EqualizerBand;
import android.media.quality.EqualizerCapabilities;
import android.media.quality.EqualizerSettings;
import android.media.quality.MediaQualityContract;
import android.media.quality.MediaQualityContract.PictureQuality;
import android.media.quality.MediaQualityContract.SoundQuality;
import android.media.quality.MediaQualityManager;
import android.media.quality.ParameterCapability;
import android.media.quality.PictureProfile;
import android.media.quality.PictureProfileHandle;
import android.media.quality.SoundProfile;
import android.media.quality.SoundProfileHandle;
import android.media.tv.flags.Flags;
import android.os.PersistableBundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

@RunWith(AndroidJUnit4.class)
@SmallTest
public class MediaQualityTest {
    private static final String USER_ISOLATION_TEST_PROFILE_NAME = "user_isolation_test_profile";
    private static final String FAKE_HANDLE_ID = "fake_handle_id";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private MediaQualityManager mManager;
    private static final String PACKAGE_NAME = "android.media.mediaquality.cts";
    private static final String OTHER_PACKAGE = "com.android.providers.settings";
    private AmbientBacklightSettings mAmbientBacklightSettings;
    private static final int POLLING_TIMEOUT_MS = 5000; // 5 seconds max wait
    private static final int POLLING_INTERVAL_MS = 100; // Check every 0.1 seconds
    private static final String TAG = "MediaQualityTest";

    @Before
    public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity();

        mManager = context.getSystemService(MediaQualityManager.class);
        mAmbientBacklightSettings = createAmbientBacklightSettings();

        // Ensure the manager exists before proceeding
        assumeTrue(mManager != null);

        assumeTrue(isSupported());
    }

    private boolean isSupported() {
        return mManager.isSupported();
    }

    @After
    public void tearDown() throws InterruptedException {
        if (mManager != null) {
            // Remove all picture profiles created by this package
            List<PictureProfile> pictureProfiles =
                    mManager.getPictureProfilesByPackage(PACKAGE_NAME, includeParams(false));
            for (PictureProfile profile : pictureProfiles) {
                mManager.removePictureProfile(profile.getProfileId());
            }

            // Remove all sound profiles created by this package
            List<SoundProfile> soundProfiles =
                    mManager.getSoundProfilesByPackage(PACKAGE_NAME, includeParams(false));
            for (SoundProfile profile : soundProfiles) {
                mManager.removeSoundProfile(profile.getProfileId());
            }

            // Wait for cleanup to finish to prevent interference with subsequent tests
            waitForCondition(
                    () ->
                            mManager.getPictureProfilesByPackage(PACKAGE_NAME, includeParams(false))
                                            .isEmpty()
                                    && mManager.getSoundProfilesByPackage(
                                                    PACKAGE_NAME, includeParams(false))
                                            .isEmpty());
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testCreatePictureProfile() throws InterruptedException {
        String testName = "testCreateProfile";
        PersistableBundle params = getPictureTestParams(75, 60, 80);
        PictureProfile toCreate =
                new PictureProfile.Builder(testName)
                        .setProfileType(PictureProfile.TYPE_APPLICATION)
                        .setPackageName(PACKAGE_NAME)
                        .setParameters(params)
                        .build();

        String createdProfileId = null;
        try {
            mManager.createPictureProfile(toCreate);

            boolean created =
                    waitForCondition(
                            () -> {
                                PictureProfile p =
                                        mManager.getPictureProfile(
                                                PictureProfile.TYPE_APPLICATION,
                                                testName,
                                                includeParams(true));
                                return p != null;
                            });
            Assert.assertTrue("Profile should be created within the timeout.", created);

            PictureProfile fetched =
                    mManager.getPictureProfile(
                            PictureProfile.TYPE_APPLICATION, testName, includeParams(true));
            Assert.assertNotNull(fetched);
            createdProfileId = fetched.getProfileId();

            Assert.assertEquals("Name mismatch", testName, fetched.getName());
            PersistableBundle fetchedParams = fetched.getParameters();
            Assert.assertEquals(
                    "Brightness value mismatch",
                    75.0,
                    fetchedParams.getDouble(PictureQuality.PARAMETER_BRIGHTNESS),
                    0.001);
            Assert.assertEquals(
                    "Saturation value mismatch",
                    60,
                    fetchedParams.getInt(PictureQuality.PARAMETER_SATURATION));
            Assert.assertEquals(
                    "Contrast value mismatch",
                    80,
                    fetchedParams.getInt(PictureQuality.PARAMETER_CONTRAST));

        } finally {
            if (createdProfileId != null) {
                try {
                    waitForCondition(
                            () ->
                                    mManager.getPictureProfile(
                                                    PictureProfile.TYPE_APPLICATION,
                                                    testName,
                                                    includeParams(false))
                                            == null);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testUpdatePictureProfile() throws InterruptedException {
        PictureProfile toCreate = getTestPictureProfile("updatePictureProfile");
        mManager.createPictureProfile(toCreate);
        boolean created =
                waitForCondition(
                        () -> {
                            return mManager.getPictureProfile(
                                            toCreate.getProfileType(),
                                            toCreate.getName(),
                                            includeParams(true))
                                    != null;
                        });
        Assert.assertTrue("Profile was not created within the timeout.", created);

        PictureProfile profile =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(true));
        Assert.assertNotNull(profile);
        PersistableBundle expected = toCreate.getParameters();
        PersistableBundle actual = profile.getParameters();
        Assert.assertEquals(
                actual.getDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.0),
                expected.getDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.0),
                0.001);

        PersistableBundle newParams = new PersistableBundle();
        newParams.putDouble(
                PictureQuality.PARAMETER_BRIGHTNESS,
                expected.getDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.0) + 0.01);
        newParams.putInt(
                PictureQuality.PARAMETER_SATURATION,
                expected.getInt(PictureQuality.PARAMETER_SATURATION) + 1);
        newParams.putInt(
                PictureQuality.PARAMETER_CONTRAST,
                expected.getInt(PictureQuality.PARAMETER_CONTRAST) + 1);

        PictureProfile toUpdate =
                new PictureProfile.Builder(profile).setParameters(newParams).build();
        mManager.updatePictureProfile(profile.getProfileId(), toUpdate);
        final double newBrightness = newParams.getDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.0);
        boolean updated =
                waitForCondition(
                        () -> {
                            PictureProfile p =
                                    mManager.getPictureProfile(
                                            toUpdate.getProfileType(),
                                            toUpdate.getName(),
                                            includeParams(true));
                            return p != null
                                    && Math.abs(
                                            p.getParameters().getDouble(
                                                    PictureQuality.PARAMETER_BRIGHTNESS)
                                            - newBrightness) < 0.001;
                        });
        Assert.assertTrue("Profile was not updated within the timeout.", updated);

        PictureProfile profile2 =
            mManager.getPictureProfile(
                    toUpdate.getProfileType(), toUpdate.getName(), includeParams(true));
        Assert.assertNotNull(profile2);
        PersistableBundle createdParams = toCreate.getParameters();
        PersistableBundle updatedParams = profile2.getParameters();
        Assert.assertNotEquals(
                createdParams.getDouble(PictureQuality.PARAMETER_BRIGHTNESS),
                updatedParams.getDouble(PictureQuality.PARAMETER_BRIGHTNESS),
                0.001);
        Assert.assertNotEquals(
                createdParams.getInt(PictureQuality.PARAMETER_SATURATION),
                updatedParams.getInt(PictureQuality.PARAMETER_SATURATION));
        Assert.assertNotEquals(
                createdParams.getInt(PictureQuality.PARAMETER_CONTRAST),
                updatedParams.getInt(PictureQuality.PARAMETER_CONTRAST));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_D)
    @Test
    public void testUpdatePictureProfileVariantForDefaultProfile() throws InterruptedException {
        PictureProfile originalDefault = mManager.getDefaultPictureProfile();
        String originalDefaultId = originalDefault != null ? originalDefault.getProfileId() : null;

        String profileName = "testUpdateVariantDefault";
        PictureProfile toCreate = getTestPictureProfile(profileName);
        mManager.createPictureProfile(toCreate);

        boolean created =
                waitForCondition(
                        () ->
                                mManager.getPictureProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(true))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);

        PictureProfile profile =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(true));
        Assert.assertNotNull(profile);

        try {
            mManager.setDefaultPictureProfile(profile.getProfileId());
            boolean defaultSet =
                    waitForCondition(
                            () -> {
                                PictureProfile defaultProfile = mManager.getDefaultPictureProfile();
                                return defaultProfile != null
                                        && toCreate.getName().equals(defaultProfile.getName());
                            });
            Assert.assertTrue(
                    "Default picture profile was not set within the timeout.", defaultSet);

            // Update the variant while it is the default profile
            // This triggers the mHalNotifier.notifyHalOnPictureProfileVariantChange code path
            PersistableBundle variantParams = new PersistableBundle();
            variantParams.putDouble(PictureQuality.PARAMETER_BRIGHTNESS, 1.0);
            String streamStatus = PictureProfile.STATUS_HDR10;

            mManager.updatePictureProfileVariant(
                    profile.getProfileId(), streamStatus, variantParams);

            boolean updated =
                    waitForCondition(
                            () -> {
                                PictureProfile p =
                                        mManager.getPictureProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(true));
                                if (p == null) return false;
                                java.util.Map<String, PersistableBundle> variants =
                                        p.getStreamStatusVariants();
                                if (variants == null || !variants.containsKey(streamStatus)) {
                                    return false;
                                }
                                return Math.abs(variants.get(streamStatus).getDouble(
                                        PictureQuality.PARAMETER_BRIGHTNESS) - 1.0) < 0.001;
                            });
            Assert.assertTrue("Variant was not updated within the timeout.", updated);

        } finally {
            mManager.setDefaultPictureProfile(originalDefaultId);
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testRemovePictureProfile() throws InterruptedException {
        PictureProfile toCreate = getTestPictureProfile("removePictureProfile");

        mManager.createPictureProfile(toCreate);

        // Verification: Wait until the profile actually exists
        boolean created =
                waitForCondition(
                        () -> {
                            return mManager.getPictureProfile(
                                            toCreate.getProfileType(),
                                            toCreate.getName(),
                                            includeParams(false))
                                    != null;
                        });
        Assert.assertTrue("Profile was not created within the timeout.", created);

        PictureProfile profile =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(false));
        Assert.assertNotNull(profile);

        mManager.removePictureProfile(profile.getProfileId());
        // Verification: Wait until the profile is actually gone
        boolean removed =
                waitForCondition(
                        () ->
                                mManager.getPictureProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(false))
                                        == null);
        Assert.assertTrue("Profile was not removed within the timeout.", removed);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetPictureProfile() throws InterruptedException {
        PictureProfile toCreate = getTestPictureProfile("getPictureProfile");

        mManager.createPictureProfile(toCreate);
        boolean created =
                waitForCondition(
                        () ->
                                mManager.getPictureProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(true))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);

        PictureProfile profile =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(true));
        Assert.assertNotNull(profile);
        Assert.assertEquals(profile.getProfileType(), toCreate.getProfileType());
        Assert.assertEquals(profile.getName(), toCreate.getName());
        Assert.assertEquals(profile.getPackageName(), toCreate.getPackageName());
        PersistableBundle expected = toCreate.getParameters();
        PersistableBundle actual = profile.getParameters();
        Assert.assertEquals(
                actual.getDouble(PictureQuality.PARAMETER_BRIGHTNESS),
                expected.getDouble(PictureQuality.PARAMETER_BRIGHTNESS),
                0.001);
        Assert.assertEquals(
                actual.getString(PictureQuality.PARAMETER_SATURATION),
                expected.getString(PictureQuality.PARAMETER_SATURATION));
        Assert.assertEquals(
                actual.getString(PictureQuality.PARAMETER_CONTRAST),
                expected.getString(PictureQuality.PARAMETER_CONTRAST));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetPictureProfilesByPackage() {
        PictureProfile toCreate = getTestPictureProfile("getPictureProfilesByPackage");

        mManager.createPictureProfile(toCreate);
        List<PictureProfile> profiles =
                mManager.getPictureProfilesByPackage(
                        toCreate.getPackageName(), includeParams(false));
        Assert.assertNotNull(profiles);
        for (PictureProfile profile : profiles) {
            Assert.assertEquals(profile.getPackageName(), toCreate.getPackageName());
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetPictureProfilePackageNames() {
        PictureProfile toCreate = getTestPictureProfile("testGetPictureProfilePackageNames");
        mManager.createPictureProfile(toCreate);

        List<String> packageNames = mManager.getPictureProfilePackageNames();
        Assert.assertNotNull(packageNames);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetAvailablePictureProfiles() throws Exception {
        mManager.getAvailablePictureProfiles(null);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testCreateSoundProfile() {
        Exception exception = null;
        try {
            SoundProfile toCreate = getTestSoundProfile("createSoundProfile");

            mManager.createSoundProfile(toCreate);
        } catch (Exception e) {
            exception = e;
        }
        Assert.assertNull("No exceptions caught", exception);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testUpdateSoundProfile() throws InterruptedException {
        SoundProfile toCreate = getTestSoundProfile("updateSoundProfile");
        mManager.createSoundProfile(toCreate);

        boolean createdCheck =
                waitForCondition(
                        () ->
                                mManager.getSoundProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(true))
                                        != null);

        Assert.assertTrue("Profile was not created within the timeout.", createdCheck);

        SoundProfile profile =
                mManager.getSoundProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(true));
        Assert.assertNotNull(profile);
        PersistableBundle expected = toCreate.getParameters();
        PersistableBundle actual = profile.getParameters();
        Assert.assertEquals(
                actual.getInt(SoundQuality.PARAMETER_BALANCE),
                expected.getInt(SoundQuality.PARAMETER_BALANCE));

        PersistableBundle newParams = new PersistableBundle();
        newParams.putInt(
                SoundQuality.PARAMETER_BALANCE,
                expected.getInt(SoundQuality.PARAMETER_BALANCE) + 1);
        newParams.putInt(
                SoundQuality.PARAMETER_BASS, expected.getInt(SoundQuality.PARAMETER_BASS) + 1);
        newParams.putInt(
                SoundQuality.PARAMETER_TREBLE, expected.getInt(SoundQuality.PARAMETER_TREBLE) + 1);

        SoundProfile toUpdate = new SoundProfile.Builder(profile).setParameters(newParams).build();

        mManager.updateSoundProfile(profile.getProfileId(), toUpdate);

        boolean updatedCheck =
                waitForCondition(
                        () -> {
                            SoundProfile p =
                                    mManager.getSoundProfile(
                                            toUpdate.getProfileType(),
                                            toUpdate.getName(),
                                            includeParams(true));
                            return p != null
                                    && p.getParameters().getInt(SoundQuality.PARAMETER_BALANCE)
                                            == 13;
                        });
        Assert.assertTrue("Profile was not updated within the timeout.", updatedCheck);

        SoundProfile profile2 =
                mManager.getSoundProfile(
                        toUpdate.getProfileType(), toUpdate.getName(), includeParams(true));
        Assert.assertNotNull(profile2);
        PersistableBundle created = toCreate.getParameters();
        PersistableBundle updated = profile2.getParameters();
        Assert.assertNotEquals(
                created.getInt(SoundQuality.PARAMETER_BALANCE),
                updated.getInt(SoundQuality.PARAMETER_BALANCE));
        Assert.assertNotEquals(
                created.getInt(SoundQuality.PARAMETER_BASS),
                updated.getInt(SoundQuality.PARAMETER_BASS));
        Assert.assertNotEquals(
                created.getInt(SoundQuality.PARAMETER_TREBLE),
                updated.getInt(SoundQuality.PARAMETER_TREBLE));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testRemoveSoundProfile() throws InterruptedException {
        SoundProfile toCreate = getTestSoundProfile("removeSoundProfile");

        mManager.createSoundProfile(toCreate);
        boolean created =
                waitForCondition(
                        () ->
                                mManager.getSoundProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(false))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);

        SoundProfile profile =
                mManager.getSoundProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(false));
        Assert.assertNotNull(profile);

        mManager.removeSoundProfile(profile.getProfileId());
        boolean removed =
                waitForCondition(
                        () ->
                                mManager.getSoundProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(false))
                                        == null);
        Assert.assertTrue("Profile was not removed within the timeout.", removed);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetSoundProfile() throws InterruptedException {
        SoundProfile toCreate = getTestSoundProfile("getSoundProfile");

        mManager.createSoundProfile(toCreate);
        boolean created =
                waitForCondition(
                        () ->
                                mManager.getSoundProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(true))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);

        SoundProfile profile =
                mManager.getSoundProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(true));
        Assert.assertNotNull(profile);
        Assert.assertEquals(profile.getProfileType(), toCreate.getProfileType());
        Assert.assertEquals(profile.getName(), toCreate.getName());
        Assert.assertEquals(profile.getPackageName(), toCreate.getPackageName());
        PersistableBundle expected = toCreate.getParameters();
        PersistableBundle actual = profile.getParameters();
        Assert.assertEquals(
                actual.getInt(SoundQuality.PARAMETER_BALANCE),
                expected.getInt(SoundQuality.PARAMETER_BALANCE));
        Assert.assertEquals(
                actual.getInt(SoundQuality.PARAMETER_BASS),
                expected.getInt(SoundQuality.PARAMETER_BASS));
        Assert.assertEquals(
                actual.getInt(SoundQuality.PARAMETER_TREBLE),
                expected.getInt(SoundQuality.PARAMETER_TREBLE));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetSoundProfilesByPackage() {
        SoundProfile toCreate = getTestSoundProfile("getSoundProfilesByPackage");

        mManager.createSoundProfile(toCreate);
        List<SoundProfile> profiles =
                mManager.getSoundProfilesByPackage(toCreate.getPackageName(), includeParams(false));
        Assert.assertNotNull(profiles);
        for (SoundProfile profile : profiles) {
            Assert.assertEquals(profile.getPackageName(), toCreate.getPackageName());
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetSoundProfilePackageNames() {
        SoundProfile toCreate = getTestSoundProfile("testGetSoundProfilePackageNames");
        mManager.createSoundProfile(toCreate);

        List<String> packageNames = mManager.getSoundProfilePackageNames();
        Assert.assertNotNull(packageNames);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetAvailableSoundProfiles() throws Exception {
        mManager.getAvailableSoundProfiles(null);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testSetPictureProfileAllowlist() {
        Exception exception = null;
        try {
            List<String> allow = Arrays.asList("Profile1", "Profile2", "Profile3");
            mManager.setPictureProfileAllowList(allow);
        } catch (Exception e) {
            exception = e;
        }
        Assert.assertNull("No exceptions caught", exception);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetPictureProfileAllowlist() throws InterruptedException {
        List<String> allow = Arrays.asList("Profile4", "Profile5", "Profile6");
        mManager.setPictureProfileAllowList(allow);

        boolean updated =
                waitForCondition(
                        () -> {
                            List<String> queries = mManager.getPictureProfileAllowList();
                            return queries != null
                                    && queries.containsAll(allow)
                                    && queries.size() == allow.size();
                        });
        Assert.assertTrue("Allow list not updated within timeout", updated);

        List<String> queries = mManager.getPictureProfileAllowList();
        Assert.assertNotNull(queries);
        Assert.assertEquals(queries.size(), 3);
        for (String a : allow) {
            Assert.assertTrue(queries.contains(a));
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testSetSoundProfileAllowlist() {
        Exception exception = null;
        try {
            List<String> allow = Arrays.asList("Profile1", "Profile2", "Profile3");
            mManager.setSoundProfileAllowList(allow);
        } catch (Exception e) {
            exception = e;
        }
        Assert.assertNull("No exceptions caught", exception);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetSoundProfileAllowlist() throws InterruptedException {
        List<String> allow = Arrays.asList("Profile4", "Profile5", "Profile6");
        mManager.setSoundProfileAllowList(allow);

        boolean updated =
                waitForCondition(
                        () -> {
                            List<String> queries = mManager.getSoundProfileAllowList();
                            return queries != null
                                    && queries.containsAll(allow)
                                    && queries.size() == allow.size();
                        });
        Assert.assertTrue("Allow list not updated within timeout", updated);

        List<String> queries = mManager.getSoundProfileAllowList();
        Assert.assertNotNull(queries);
        Assert.assertEquals(3, queries.size());
        for (String a : allow) {
            Assert.assertTrue(queries.contains(a));
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetPictureProfileHandle() throws InterruptedException {
        PictureProfile profile = getTestPictureProfile("testGetPictureProfileHandle");

        mManager.createPictureProfile(profile);
        boolean created =
                waitForCondition(
                        () ->
                                mManager.getPictureProfile(
                                                profile.getProfileType(),
                                                profile.getName(),
                                                includeParams(false))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout for handle test.", created);
        PictureProfile createdProfile =
                mManager.getPictureProfile(
                        profile.getProfileType(), profile.getName(), includeParams(false));
        Assert.assertNotNull(createdProfile);
        String[] ids = {createdProfile.getProfileId()};
        List<PictureProfileHandle> ppHandle = new ArrayList<>();
        boolean handleRetrieved =
                waitForCondition(
                        () -> {
                            List<PictureProfileHandle> handles =
                                    mManager.getPictureProfileHandle(ids);
                            if (handles != null && !handles.isEmpty()) {
                                ppHandle.clear();
                                ppHandle.addAll(handles);
                                return true;
                            }
                            return false;
                        });
        Assert.assertTrue(
                "PictureProfileHandle was not retrieved within the timeout.", handleRetrieved);

        Assert.assertNotNull(ppHandle);
        Assert.assertEquals(1, ppHandle.size());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testGetPictureProfileHandles() throws InterruptedException {
        PictureProfile profile = getTestPictureProfile("testGetPictureProfileHandles");

        mManager.createPictureProfile(profile);
        boolean created =
                waitForCondition(
                        () ->
                                mManager.getPictureProfile(
                                                profile.getProfileType(),
                                                profile.getName(),
                                                includeParams(false))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout for handle test.", created);
        PictureProfile createdProfile =
                mManager.getPictureProfile(
                        profile.getProfileType(), profile.getName(), includeParams(false));
        Assert.assertNotNull(createdProfile);
        String[] ids = {createdProfile.getProfileId()};
        List<PictureProfileHandle> ppHandle = new ArrayList<>();
        boolean handleRetrieved =
                waitForCondition(
                        () -> {
                            List<PictureProfileHandle> handles =
                                    mManager.getPictureProfileHandles(ids);
                            if (handles != null && !handles.isEmpty()) {
                                ppHandle.clear();
                                ppHandle.addAll(handles);
                                return true;
                            }
                            return false;
                        });
        Assert.assertTrue(
                "PictureProfileHandle was not retrieved within the timeout.", handleRetrieved);

        Assert.assertNotNull(ppHandle);
        Assert.assertEquals(1, ppHandle.size());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testPictureProfileBuilder_addStreamStatusVariant() throws InterruptedException {
        String profileName = "testVariantProfile";
        PersistableBundle variantParams = new PersistableBundle();
        variantParams.putDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.8);
        String status = PictureProfile.STATUS_HDR10;

        PictureProfile profile =
                new PictureProfile.Builder(profileName)
                        .setProfileType(PictureProfile.TYPE_APPLICATION)
                        .setPackageName(PACKAGE_NAME)
                        .addStreamStatusVariant(status, variantParams)
                        .build();

        Assert.assertNotNull("Profile should not be null", profile);

        java.util.Map<String, PersistableBundle> variants = profile.getStreamStatusVariants();
        Assert.assertNotNull("Variants map should not be null", variants);
        Assert.assertTrue("Variants should contain the added status", variants.containsKey(status));

        PersistableBundle retrievedParams = variants.get(status);
        Assert.assertEquals(
                0.8, retrievedParams.getDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.0), 0.001);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testPictureProfileStreamStatusVariantsPersistence() throws InterruptedException {
        String profileName = "testVariantPersistence";
        PersistableBundle baseParams = getPictureTestParams(50, 50, 50);
        PersistableBundle variantParams = new PersistableBundle();
        variantParams.putDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.8);
        String status = PictureProfile.STATUS_HDR10;

        PictureProfile toCreate =
                new PictureProfile.Builder(profileName)
                        .setProfileType(PictureProfile.TYPE_APPLICATION)
                        .setPackageName(PACKAGE_NAME)
                        .setParameters(baseParams)
                        .addStreamStatusVariant(status, variantParams)
                        .build();

        mManager.createPictureProfile(toCreate);

        boolean created =
                waitForCondition(
                        () -> {
                            PictureProfile p =
                                    mManager.getPictureProfile(
                                            toCreate.getProfileType(),
                                            toCreate.getName(),
                                            includeParams(true));
                            return p != null;
                        });
        Assert.assertTrue("Profile should be created within the timeout.", created);

        PictureProfile fetched =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(true));
        Assert.assertNotNull("Fetched profile should not be null", fetched);

        java.util.Map<String, PersistableBundle> fetchedVariants =
                fetched.getStreamStatusVariants();
        Assert.assertNotNull("Fetched variants map should not be null", fetchedVariants);
        Assert.assertTrue(
                "Fetched variants should contain the added status",
                fetchedVariants.containsKey(status));

        PersistableBundle fetchedVariantParams = fetchedVariants.get(status);
        Assert.assertEquals(
                "Brightness value in variant mismatch",
                0.8,
                fetchedVariantParams.getDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.0),
                0.001);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testUpdatePictureProfileImmediateReadBack() throws InterruptedException {
        String profileName = "ImmediateReadBack";
        PictureProfile toCreate = getTestPictureProfile(profileName);
        mManager.createPictureProfile(toCreate);
        boolean created =
                waitForCondition(
                        () ->
                                mManager.getPictureProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(true))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);

        PictureProfile profile =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(true));
        Assert.assertNotNull(profile);

        // Update 1: Modify Contrast
        PersistableBundle params1 = new PersistableBundle(profile.getParameters());
        params1.putInt(PictureQuality.PARAMETER_CONTRAST, 10);
        PictureProfile toUpdate1 =
                new PictureProfile.Builder(profile).setParameters(params1).build();
        mManager.updatePictureProfile(profile.getProfileId(), toUpdate1);

        // Update 2: Fetch and modify Brightness
        PictureProfile profileAfterUpdate1 =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(true));
        Assert.assertNotNull(profileAfterUpdate1);

        PersistableBundle params2 = new PersistableBundle(profileAfterUpdate1.getParameters());
        params2.putDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.2);
        PictureProfile toUpdate2 =
                new PictureProfile.Builder(profileAfterUpdate1).setParameters(params2).build();
        mManager.updatePictureProfile(profileAfterUpdate1.getProfileId(), toUpdate2);

        // Immediately read back
        PictureProfile immediateProfile =
                mManager.getPictureProfile(
                        toUpdate2.getProfileType(), toUpdate2.getName(), includeParams(true));

        Assert.assertNotNull("Immediate profile should not be null", immediateProfile);
        Assert.assertEquals(
                "Immediate read-back should retain the previous contrast change",
                10,
                immediateProfile.getParameters().getInt(PictureQuality.PARAMETER_CONTRAST));
        Assert.assertEquals(
                0.2,
                immediateProfile.getParameters().getDouble(PictureQuality.PARAMETER_BRIGHTNESS),
                0.001);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testDeletePictureProfileClearsPendingUpdate() throws InterruptedException {
        String profileName = "DeleteClearsUpdate";
        PictureProfile toCreate = getTestPictureProfile(profileName);
        mManager.createPictureProfile(toCreate);

        boolean created =
                waitForCondition(
                        () ->
                                mManager.getPictureProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(false))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);

        PictureProfile profile =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(false));
        Assert.assertNotNull(profile);

        // Update the profile to trigger the 1000ms debounce task
        PersistableBundle newParams = new PersistableBundle();
        newParams.putDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.88);
        PictureProfile toUpdate =
                new PictureProfile.Builder(profile).setParameters(newParams).build();
        mManager.updatePictureProfile(profile.getProfileId(), toUpdate);

        // Immediately delete the profile before the debounce task executes
        mManager.removePictureProfile(profile.getProfileId());

        // Wait longer than the debounce delay (1000ms) to ensure the task would have run
        android.os.SystemClock.sleep(1500);

        // Verify the profile is still null (not resurrected)
        PictureProfile afterDelay =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(false));
        Assert.assertNull(
                "Profile should be null and not resurrected by pending update.", afterDelay);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetSoundProfileHandles() throws InterruptedException {
        SoundProfile profile = getTestSoundProfile("testGetSoundProfileHandles");

        mManager.createSoundProfile(profile);
        boolean created =
                waitForCondition(
                        () ->
                                mManager.getSoundProfile(
                                                profile.getProfileType(),
                                                profile.getName(),
                                                includeParams(false))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);

        SoundProfile createdProfile =
                mManager.getSoundProfile(
                        profile.getProfileType(), profile.getName(), includeParams(false));
        assertNotNull(createdProfile);

        String[] ids = {createdProfile.getProfileId()};
        List<SoundProfileHandle> spHandle = new ArrayList<>();
        boolean handleRetrieved =
                waitForCondition(
                        () -> {
                            List<SoundProfileHandle> handles = mManager.getSoundProfileHandles(ids);
                            if (handles != null && !handles.isEmpty()) {
                                spHandle.clear();
                                spHandle.addAll(handles);
                                return true;
                            }
                            return false;
                        });
        Assert.assertTrue(
                "SoundProfileHandle was not retrieved within the timeout.", handleRetrieved);
        assertNotNull(spHandle);
        long soundProfileHandleId = spHandle.getFirst().getId();
        assertNotEquals(-1L, soundProfileHandleId);
        assertEquals(1, spHandle.size());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testSetAndGetDefaultPictureProfile() throws InterruptedException {
        PictureProfile originalDefault = mManager.getDefaultPictureProfile();
        String originalDefaultId = originalDefault != null ? originalDefault.getProfileId() : null;

        PictureProfile toCreate = getTestPictureProfile("testSetAndGetDefaultPictureProfile");
        mManager.createPictureProfile(toCreate);

        boolean created =
                waitForCondition(
                        () ->
                                mManager.getPictureProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(false))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);
        PictureProfile profile =
                mManager.getPictureProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(false));

        try {
            mManager.setDefaultPictureProfile(profile.getProfileId());
            boolean defaultSet =
                    waitForCondition(
                            () -> {
                                PictureProfile defaultProfile = mManager.getDefaultPictureProfile();
                                return defaultProfile != null
                                        && toCreate.getName().equals(defaultProfile.getName());
                            });
            Assert.assertTrue(
                    "Default picture profile was not set within the timeout.", defaultSet);
            PictureProfile defaultProfile = mManager.getDefaultPictureProfile();
            assertNotNull(defaultProfile);
            assertEquals(toCreate.getName(), defaultProfile.getName());
        } finally {
            mManager.setDefaultPictureProfile(originalDefaultId);
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testSetAndGetDefaultSoundProfile() throws InterruptedException {
        SoundProfile originalDefault = mManager.getDefaultSoundProfile();
        String originalDefaultId = originalDefault != null ? originalDefault.getProfileId() : null;

        SoundProfile toCreate = getTestSoundProfile("testSetAndGetDefaultSoundProfile");
        mManager.createSoundProfile(toCreate);

        boolean created =
                waitForCondition(
                        () ->
                                mManager.getSoundProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(false))
                                        != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);
        SoundProfile profile =
                mManager.getSoundProfile(
                        toCreate.getProfileType(), toCreate.getName(), includeParams(false));

        try {
            mManager.setDefaultSoundProfile(profile.getProfileId());
            boolean defaultSet =
                    waitForCondition(
                            () -> {
                                SoundProfile defaultProfile = mManager.getDefaultSoundProfile();
                                return defaultProfile != null
                                        && toCreate.getName().equals(defaultProfile.getName());
                            });
            Assert.assertTrue("Default sound profile was not set within the timeout.", defaultSet);
            SoundProfile defaultSoundProfile = mManager.getDefaultSoundProfile();
            assertNotNull(defaultSoundProfile);
            assertEquals(toCreate.getName(), defaultSoundProfile.getName());
        } finally {
            mManager.setDefaultSoundProfile(originalDefaultId);
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testSetAndGetAutoPictureQualityEnabled() throws InterruptedException {
        boolean originalState = mManager.isAutoPictureQualityEnabled();

        // Attempt to toggle to the opposite state
        mManager.setAutoPictureQualityEnabled(!originalState);

        // Check if the state actually changed
        // Wait for the state to actually change (framework uses mHandler.post()
        // which defers the HAL call asynchronously).
        boolean changed =
                waitForCondition(() -> mManager.isAutoPictureQualityEnabled() != originalState);

        if (!changed) {
            // The state did NOT change. This indicates the HAL does not support
            // Auto Picture Quality, or the feature is currently unavailable.
            // We treat this as a PASS (or effectively a skip) because we cannot
            // force hardware support.
            return;
        }

        try {
            mManager.setAutoPictureQualityEnabled(originalState);
            // Wait for the deferred mHandler.post to complete before verifying.
            Assert.assertTrue(
                    "Feature is supported but failed to restore original state",
                    waitForCondition(
                            () -> mManager.isAutoPictureQualityEnabled() == originalState));
        } finally {
            // Restore even if assertion fails
            mManager.setAutoPictureQualityEnabled(originalState);
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testSetMutedColor() {
        mManager.setMutedColor(Color.GREEN);
        mManager.setMutedColor(Color.BLACK);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testSetColorMuteEnabled() {
        mManager.setColorMuteEnabled(true);
        mManager.setColorMuteEnabled(false);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testSetAndGetSuperResolutionEnabled() throws InterruptedException {
        boolean originalState = mManager.isSuperResolutionEnabled();

        // Attempt to toggle to the opposite state
        mManager.setSuperResolutionEnabled(!originalState);

        // Check if the state actually changed
        // Wait for the state to actually change (framework uses mHandler.post()
        // which defers the HAL call asynchronously).
        boolean changed =
                waitForCondition(() -> mManager.isSuperResolutionEnabled() != originalState);

        if (!changed) {
            // The state did NOT change. This indicates the HAL does not support
            // Super resolution, or the feature is currently unavailable.
            // We treat this as a PASS (or effectively a skip) because we cannot
            // force hardware support.
            return;
        }

        try {
            mManager.setSuperResolutionEnabled(originalState);
            // Wait for the deferred mHandler.post to complete before verifying.
            Assert.assertTrue(
                    "Feature is supported but failed to restore original state",
                    waitForCondition(() -> mManager.isSuperResolutionEnabled() == originalState));
        } finally {
            mManager.setSuperResolutionEnabled(originalState);
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testSetAndGetAutoSoundQualityEnabled() throws InterruptedException {
        boolean originalState = mManager.isAutoSoundQualityEnabled();

        // Attempt to toggle to the opposite state
        mManager.setAutoSoundQualityEnabled(!originalState);

        // Check if the state actually changed
        // Wait for the state to actually change (framework uses mHandler.post()
        // which defers the HAL call asynchronously).
        boolean changed =
                waitForCondition(() -> mManager.isAutoSoundQualityEnabled() != originalState);

        if (!changed) {
            // The state did NOT change. This indicates the HAL does not support
            // Auto Sound Quality, or the feature is currently unavailable.
            // We treat this as a PASS (or effectively a skip) because we cannot
            // force hardware support.
            return;
        }

        try {
            mManager.setAutoSoundQualityEnabled(originalState);
            // Wait for the deferred mHandler.post to complete before verifying.
            Assert.assertTrue(
                    "Feature is supported but failed to restore original state",
                    waitForCondition(() -> mManager.isAutoSoundQualityEnabled() == originalState));
        } finally {
            mManager.setAutoSoundQualityEnabled(originalState);
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testGetCurrentPictureProfileHandleForTvInput() {
        // TODO: add more test cases
        String dummyInputId = "com.example.tvinput/HDMI_DOES_NOT_EXIST";
        PictureProfileHandle handle =
                mManager.getCurrentPictureProfileHandleForTvInput(dummyInputId);

        Assert.assertEquals(
                "Should return PictureProfileHandle.NONE for invalid input",
                PictureProfileHandle.NONE.getId(),
                handle.getId());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testGetAllPictureProfilesForTvInput() {
        // TODO: add more test cases
        String dummyInputId = "com.example.tvinput/HDMI1";

        List<PictureProfile> profiles = mManager.getAllPictureProfilesForTvInput(dummyInputId);
        Assert.assertNotNull("Resulting list should not be null", profiles);
        Assert.assertTrue("List should be empty for dummy input", profiles.isEmpty());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testGetCurrentPictureProfileForTvInput() {
        String dummyInputId = "com.example.tvinput/HDMI1";

        PictureProfile profile = mManager.getCurrentPictureProfileForTvInput(dummyInputId);

        Assert.assertNull("Should be null for dummy input", profile);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testUpdatePictureProfileForTvInputImmediateReadBack() throws InterruptedException {
        String dummyInputId = "com.example.tvinput/HDMI_TEST_UPDATE";
        PersistableBundle baseParams = getPictureTestParams(50, 50, 50);

        PictureProfile toCreate =
                new PictureProfile.Builder(PictureProfile.NAME_DEFAULT)
                        .setProfileType(PictureProfile.TYPE_SYSTEM)
                        .setPackageName(PACKAGE_NAME)
                        .setInputId(dummyInputId)
                        .setParameters(baseParams)
                        .build();

        mManager.createPictureProfile(toCreate);

        boolean created =
                waitForCondition(
                        () -> mManager.getCurrentPictureProfileForTvInput(dummyInputId) != null);
        Assert.assertTrue("Profile was not created within the timeout.", created);

        PictureProfile profile = mManager.getCurrentPictureProfileForTvInput(dummyInputId);
        Assert.assertNotNull(profile);

        // Update 1: Modify Contrast
        PersistableBundle params1 = new PersistableBundle(profile.getParameters());
        params1.putInt(PictureQuality.PARAMETER_CONTRAST, 10);
        PictureProfile toUpdate1 =
                new PictureProfile.Builder(profile).setParameters(params1).build();
        mManager.updatePictureProfile(profile.getProfileId(), toUpdate1);

        // Update 2: Fetch and modify Brightness
        PictureProfile profileAfterUpdate1 =
                mManager.getCurrentPictureProfileForTvInput(dummyInputId);
        Assert.assertNotNull(profileAfterUpdate1);

        PersistableBundle params2 = new PersistableBundle(profileAfterUpdate1.getParameters());
        params2.putDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.2);
        PictureProfile toUpdate2 =
                new PictureProfile.Builder(profileAfterUpdate1).setParameters(params2).build();
        mManager.updatePictureProfile(profileAfterUpdate1.getProfileId(), toUpdate2);

        // Immediately read back
        PictureProfile immediateProfile = mManager.getCurrentPictureProfileForTvInput(dummyInputId);

        Assert.assertNotNull("Immediate profile should not be null", immediateProfile);
        Assert.assertEquals(
                "Immediate read-back should retain the previous contrast change",
                10,
                immediateProfile.getParameters().getInt(PictureQuality.PARAMETER_CONTRAST));
        Assert.assertEquals(
                0.2,
                immediateProfile.getParameters().getDouble(PictureQuality.PARAMETER_BRIGHTNESS),
                0.001);

        // Cleanup
        mManager.removePictureProfile(profile.getProfileId());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testSetAmbientBacklightEnabled() {
        mManager.setAmbientBacklightEnabled(true);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testIsAmbientBacklightEnabled() {
        mManager.isAmbientBacklightEnabled();
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testRegisterPictureProfileCallback() {
        mManager.registerPictureProfileCallback(
                Executors.newSingleThreadExecutor(),
                Mockito.mock(MediaQualityManager.PictureProfileCallback.class));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testUnregisterPictureProfileCallback() {
        mManager.unregisterPictureProfileCallback(
                Mockito.mock(MediaQualityManager.PictureProfileCallback.class));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testRegisterSoundProfileCallback() {
        mManager.registerSoundProfileCallback(
                Executors.newSingleThreadExecutor(),
                Mockito.mock(MediaQualityManager.SoundProfileCallback.class));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testUnregisterSoundProfileCallback() {
        mManager.unregisterSoundProfileCallback(
                Mockito.mock(MediaQualityManager.SoundProfileCallback.class));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testRegisterAmbientBacklightCallback() {
        mManager.registerAmbientBacklightCallback(
                Executors.newSingleThreadExecutor(), new MockAmbientBacklightCallback());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testUnregisterAmbientBacklightCallback() {
        mManager.unregisterAmbientBacklightCallback(new MockAmbientBacklightCallback());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testOnAmbientBacklightEvent() {
        MockAmbientBacklightCallback callback = new MockAmbientBacklightCallback();
        AmbientBacklightMetadata metadata = createAmbientBacklightMetadata();

        AmbientBacklightEvent event = new AmbientBacklightEvent(
                MediaQualityManager.AMBIENT_BACKLIGHT_EVENT_METADATA, metadata);

        callback.onAmbientBacklightEvent(event);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testSetAmbientBacklightSettings() {
        mManager.setAmbientBacklightSettings(mAmbientBacklightSettings);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testAreParametersIncluded() {
        MediaQualityManager.ProfileQueryParams params =
                new MediaQualityManager.ProfileQueryParams.Builder()
                        .setParametersIncluded(true)
                        .build();

        assumeTrue(params.areParametersIncluded());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testAddActiveProcessingPictureListener() {
        mManager.addActiveProcessingPictureListener(
                Executors.newSingleThreadExecutor(), Mockito.mock(Consumer.class));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testRemoveActiveProcessingPictureListener() {
        mManager.removeActiveProcessingPictureListener(Mockito.mock(Consumer.class));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testAddGlobalActiveProcessingPictureListener() {
        mManager.addGlobalActiveProcessingPictureListener(
                Executors.newSingleThreadExecutor(), Mockito.mock(Consumer.class));
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testActiveProcessingPicture() {
        int id = 12;
        String profileId = "profileId";
        ActiveProcessingPicture app = new ActiveProcessingPicture(id, profileId);
        Assert.assertEquals(id, app.getId());
        Assert.assertEquals(profileId, app.getProfileId());
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW)
    @Test
    public void testGetParameterCapabilities() {
        List<String> names = new ArrayList<>();
        names.add(PictureQuality.PARAMETER_BRIGHTNESS);
        mManager.getParameterCapabilities(names);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testUsesDisplayTechnology() {
        mManager.usesDisplayTechnology(MediaQualityContract.PANEL_TECHNOLOGY_OLED);
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testGetEqualizerCapabilities() {
        EqualizerCapabilities caps = mManager.getEqualizerCapabilities();

        // If the device supports Equalizer, caps should not be null.
        // If it doesn't support it, it might return null or empty caps.
        if (caps != null) {
            Assert.assertNotNull(caps.getSupportedFrequenciesHz());
            Assert.assertTrue(caps.getMinLevelDb() <= caps.getMaxLevelDb());
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testGetAndSetEqualizerSettings() {
        // Get real current settings
        EqualizerSettings currentSettings = mManager.getEqualizerSettings();

        // If EQ is not supported/active, this will be null
        if (currentSettings == null) {
            return;
        }

        Assert.assertNotNull(currentSettings.getBands());

        // Set the settings back.
        // (Modifying them is risky without knowing the capabilities,
        // so we verify the round-trip of valid settings works).
        try {
            mManager.setEqualizerSettings(currentSettings);

            // Verify we can fetch them again
            EqualizerSettings newSettings = mManager.getEqualizerSettings();
            Assert.assertNotNull(newSettings);
            Assert.assertEquals(currentSettings.getBands().size(), newSettings.getBands().size());
        } catch (Exception e) {
            Assert.fail("Failed to set valid equalizer settings: " + e.getMessage());
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_C)
    @Test
    public void testEqualizerSettingsBuilderAndIntegration() {
        // Save original settings to restore later
        EqualizerSettings originalSettings = mManager.getEqualizerSettings();

        // Fetch capabilities to construct VALID bands for this specific device
        EqualizerCapabilities caps = mManager.getEqualizerCapabilities();

        // If the device reports no EQ capabilities, we fallback to a standalone
        // unit test of the Builder to ensure code coverage of addBands/build.
        if (caps == null || caps.getSupportedFrequenciesHz().isEmpty()) {
            verifyBuilderStandalone();
            return;
        }

        try {
            // Create valid bands for ALL supported frequencies
            List<EqualizerBand> bandsToAdd = new ArrayList<>();
            int validGain = caps.getMinLevelDb();
            for (int freq : caps.getSupportedFrequenciesHz()) {
                bandsToAdd.add(new EqualizerBand(freq, validGain, 1.0f));
            }

            // Test Builder, addBands, and build()
            EqualizerSettings.Builder builder = new EqualizerSettings.Builder();

            // COVERAGE: Explicitly calling addBands
            builder.addBands(bandsToAdd);

            // COVERAGE: Explicitly calling build
            EqualizerSettings newSettings = builder.build();

            // Verify the object was constructed correctly before sending to service
            Assert.assertNotNull("Built settings should not be null", newSettings);
            Assert.assertFalse("Bands should not be empty", newSettings.getBands().isEmpty());
            Assert.assertEquals(
                    "Frequency mismatch in built object",
                    caps.getSupportedFrequenciesHz().getFirst().intValue(),
                    newSettings.getBands().getFirst().getFrequencyHz());

            mManager.setEqualizerSettings(newSettings);

            EqualizerSettings retrievedSettings = mManager.getEqualizerSettings();
            Assert.assertNotNull("Retrieved settings should not be null", retrievedSettings);

            // Find the band we modified (device might have multiple bands)
            boolean bandFound = false;
            for (EqualizerBand b : retrievedSettings.getBands()) {
                if (b.getFrequencyHz() == caps.getSupportedFrequenciesHz().getFirst().intValue()) {
                    Assert.assertEquals(
                            "Gain was not updated in service", validGain, b.getGainDb());
                    bandFound = true;
                    break;
                }
            }
            Assert.assertTrue(
                    "The band set via Builder was not found in retrieved settings", bandFound);

        } finally {
            // Restore original settings
            if (originalSettings != null) {
                try {
                    mManager.setEqualizerSettings(originalSettings);
                } catch (Exception e) {
                    Log.e(TAG, "setEqualizerSettings failed");
                }
            }
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_D)
    @Test
    public void testDolbyAudioProcessing_Capabilities() throws Exception {

        DolbyAudioProcessingSettings original = mManager.getDolbyAudioProcessingSettings();
        assumeTrue("Hardware does not return Dolby settings (not supported?)", original != null);

        DolbyAudioProcessingCapabilities caps = mManager.getDolbyAudioProcessingCapabilities();
        assumeTrue("Dolby capabilities are not available", caps != null);

        try {
            DolbyAudioProcessingSettings testSettings = new DolbyAudioProcessingSettings();

            testSettings.isVolumeLevelerEnabled =
                    caps.isVolumeLevelerSupported
                            ? !original.isVolumeLevelerEnabled
                            : original.isVolumeLevelerEnabled;
            testSettings.isSurroundVirtualizerEnabled =
                    caps.isSurroundVirtualizerSupported
                            ? !original.isSurroundVirtualizerEnabled
                            : original.isSurroundVirtualizerEnabled;
            testSettings.isAtmosEnabled =
                    caps.isAtmosSupported ? !original.isAtmosEnabled : original.isAtmosEnabled;

            testSettings.soundMode = original.soundMode;

            mManager.setDolbyAudioProcessingSettings(testSettings);

            boolean updated =
                    waitForCondition(
                            () -> {
                                DolbyAudioProcessingSettings current =
                                        mManager.getDolbyAudioProcessingSettings();
                                return current != null
                                        && current.isVolumeLevelerEnabled
                                                == testSettings.isVolumeLevelerEnabled
                                        && current.isSurroundVirtualizerEnabled
                                                == testSettings.isSurroundVirtualizerEnabled
                                        && current.isAtmosEnabled == testSettings.isAtmosEnabled;
                            });

            Assert.assertTrue("Dolby settings were not updated within the timeout.", updated);

            DolbyAudioProcessingSettings retrieved = mManager.getDolbyAudioProcessingSettings();
            assertNotNull(retrieved);
            assertEquals(
                    "isVolumeLevelerEnabled mismatch",
                    testSettings.isVolumeLevelerEnabled,
                    retrieved.isVolumeLevelerEnabled);
            assertEquals(
                    "isSurroundVirtualizerEnabled mismatch",
                    testSettings.isSurroundVirtualizerEnabled,
                    retrieved.isSurroundVirtualizerEnabled);
            assertEquals(
                    "isDolbyAtmosEnabled mismatch",
                    testSettings.isAtmosEnabled,
                    retrieved.isAtmosEnabled);

        } finally {
            mManager.setDolbyAudioProcessingSettings(original);
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_D)
    @Test
    public void testDtsVirtualX_Capabilities() throws Exception {
        DtsVirtualXSettings original = mManager.getDtsVirtualXSettings();
        assumeTrue(
                "Hardware does not return DTS Virtual:X settings (not supported?)",
                original != null);

        DtsVirtualXCapabilities caps = mManager.getDtsVirtualXCapabilities();
        assumeTrue("DTS Virtual:X capabilities are not available", caps != null);

        try {
            DtsVirtualXSettings testSettings = new DtsVirtualXSettings();

            testSettings.tbHdx = caps.isTbHdxSupported ? !original.tbHdx : original.tbHdx;
            testSettings.limiter = caps.isLimiterSupported ? !original.limiter : original.limiter;
            testSettings.truSurroundX =
                    caps.isTruSurroundXSupported ? !original.truSurroundX : original.truSurroundX;
            testSettings.truVolumeHd =
                    caps.isTruVolumeHdSupported ? !original.truVolumeHd : original.truVolumeHd;
            testSettings.dialogClarity =
                    caps.isDialogClaritySupported
                            ? !original.dialogClarity
                            : original.dialogClarity;
            testSettings.definition =
                    caps.isDefinitionSupported ? !original.definition : original.definition;
            testSettings.height = caps.isHeightSupported ? !original.height : original.height;

            mManager.setDtsVirtualXSettings(testSettings);

            boolean updated =
                    waitForCondition(
                            () -> {
                                DtsVirtualXSettings current = mManager.getDtsVirtualXSettings();
                                return current != null
                                        && current.tbHdx == testSettings.tbHdx
                                        && current.limiter == testSettings.limiter
                                        && current.truSurroundX == testSettings.truSurroundX
                                        && current.truVolumeHd == testSettings.truVolumeHd
                                        && current.dialogClarity == testSettings.dialogClarity
                                        && current.definition == testSettings.definition
                                        && current.height == testSettings.height;
                            });

            Assert.assertTrue(
                    "DTS Virtual:X settings were not updated within the timeout.", updated);

            DtsVirtualXSettings retrieved = mManager.getDtsVirtualXSettings();
            assertNotNull(retrieved);
            assertEquals("tbHdx mismatch", testSettings.tbHdx, retrieved.tbHdx);
            assertEquals("limiter mismatch", testSettings.limiter, retrieved.limiter);
            assertEquals(
                    "truSurroundX mismatch", testSettings.truSurroundX, retrieved.truSurroundX);
            assertEquals("truVolumeHd mismatch", testSettings.truVolumeHd, retrieved.truVolumeHd);
            assertEquals(
                    "dialogClarity mismatch", testSettings.dialogClarity, retrieved.dialogClarity);
            assertEquals("definition mismatch", testSettings.definition, retrieved.definition);
            assertEquals("height mismatch", testSettings.height, retrieved.height);

        } finally {
            mManager.setDtsVirtualXSettings(original);
        }
    }

    @Test
    public void testNotifyPictureProfileHandleSelection_requiresPermission() throws Exception {
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        int[] receivedError = new int[] {-1};

        MediaQualityManager.PictureProfileCallback callback =
                new MediaQualityManager.PictureProfileCallback() {
                    @Override
                    public void onError(String profileId, int err) {
                        if (err == PictureProfile.ERROR_NO_PERMISSION) {
                            receivedError[0] = err;
                            latch.countDown();
                        }
                    }
                };

        mManager.registerPictureProfileCallback(Executors.newSingleThreadExecutor(), callback);

        // Use reflection to get the IMediaQualityManager service
        java.lang.reflect.Field serviceField =
                MediaQualityManager.class.getDeclaredField("mService");
        serviceField.setAccessible(true);
        Object iMediaQualityManager = serviceField.get(mManager);

        java.lang.reflect.Method notifyMethod =
                iMediaQualityManager
                        .getClass()
                        .getMethod("notifyPictureProfileHandleSelection", long.class, int.class);

        // Use Bedstead API to drop the permission for the security boundary test
        try (com.android.bedstead.permissions.PermissionContext p =
                com.android.bedstead.nene.TestApis.permissions()
                        .withoutPermission(
                                android.Manifest.permission
                                        .MANAGE_GLOBAL_PICTURE_QUALITY_SERVICE)) {

            notifyMethod.invoke(iMediaQualityManager, 12345L, 0);

            // Wait for the callback
            boolean received =
                    latch.await(POLLING_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            Assert.assertTrue("Did not receive ERROR_NO_PERMISSION callback", received);
            Assert.assertEquals(PictureProfile.ERROR_NO_PERMISSION, receivedError[0]);
        } finally {
            mManager.unregisterPictureProfileCallback(callback);
        }
    }

    /** Helper to verify Builder logic even if device hardware doesn't support EQ. */
    private void verifyBuilderStandalone() {
        EqualizerBand dummyBand = new EqualizerBand(1000, 0, 1.0f);
        List<EqualizerBand> bands = new ArrayList<>();
        bands.add(dummyBand);

        EqualizerSettings.Builder builder = new EqualizerSettings.Builder();
        builder.addBands(bands);
        EqualizerSettings settings = builder.build();

        Assert.assertNotNull(settings);
        Assert.assertEquals(1, settings.getBands().size());
        Assert.assertEquals(1000, settings.getBands().getFirst().getFrequencyHz());
    }

    private PictureProfile getTestPictureProfile(String methodName) {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putDouble(PictureQuality.PARAMETER_BRIGHTNESS, 0.56);
        bundle.putInt(PictureQuality.PARAMETER_SATURATION, 23);
        bundle.putInt(PictureQuality.PARAMETER_CONTRAST, 87);

        return new PictureProfile.Builder("testName" + methodName)
                .setProfileType(PictureProfile.TYPE_APPLICATION)
                .setPackageName(PACKAGE_NAME)
                .setParameters(bundle)
                .build();
    }

    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_QUALITY_FW_D)
    @Test
    public void testPanelMute() throws InterruptedException {
        boolean originalState = mManager.isPanelMuted();
        boolean targetState = !originalState;

        try {
            boolean callSuccess = mManager.setPanelMute(targetState);

            boolean stateUpdated =
                    waitForCondition(
                            () -> targetState ? mManager.isPanelMuted() : !mManager.isPanelMuted());

            if (!callSuccess && mManager.isPanelMuted() == originalState) {
                return;
            }

            Assert.assertTrue(
                    "The panel mute state should be updated within the timeout.", stateUpdated);

            Assert.assertEquals(
                    "The retrieved panel mute status does not match the requested value.",
                    targetState,
                    mManager.isPanelMuted());
        } finally {
            mManager.setPanelMute(originalState);
            try {
                waitForCondition(
                        () -> originalState ? mManager.isPanelMuted() : !mManager.isPanelMuted());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Test
    public void testGetPictureProfileHandles_withoutPermission_returnsEmpty() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();
        try {
            List<PictureProfileHandle> handles =
                    mManager.getPictureProfileHandles(new String[] {"test_id"});
            Assert.assertTrue(
                    "Expected empty list without MANAGE_GLOBAL_PICTURE_QUALITY_SERVICE permission",
                    handles.isEmpty());
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
        }
    }

    @Test
    public void testGetSoundProfileHandles_withoutPermission_returnsEmpty() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();
        try {
            List<SoundProfileHandle> handles =
                    mManager.getSoundProfileHandles(new String[] {"test_id"});
            Assert.assertTrue(
                    "Expected empty list without MANAGE_GLOBAL_SOUND_QUALITY_SERVICE permission",
                    handles.isEmpty());
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
        }
    }

    @Test
    public void testGetCurrentPictureProfileHandleForTvInput_withoutPermission_returnsNone() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();
        try {
            PictureProfileHandle handle =
                    mManager.getCurrentPictureProfileHandleForTvInput("test_input");
            Assert.assertNotNull("Handle should not be null", handle);
            Assert.assertEquals(
                    "Expected NONE handle ID without permission",
                    PictureProfileHandle.NONE.getId(),
                    handle.getId());
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
        }
    }

    @Test
    public void testApplicationProfileSecurity_doesNotLeakUnownedProfile()
            throws InterruptedException {
        PictureProfile toCreate = getTestPictureProfile("SecurityTestProfile");
        mManager.createPictureProfile(toCreate);

        boolean created =
                waitForCondition(
                        () ->
                                mManager.getPictureProfile(
                                                toCreate.getProfileType(),
                                                toCreate.getName(),
                                                includeParams(true))
                                        != null);
        Assert.assertTrue("Profile should be created.", created);

        List<PictureProfile> otherPkgProfiles =
                mManager.getPictureProfilesByPackage(
                        "com.unauthorized.fake.package", includeParams(false));
        Assert.assertTrue(
                "Queries for unauthorized packages must return empty list",
                otherPkgProfiles.isEmpty());
    }

    private SoundProfile getTestSoundProfile(String methodName) {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt(SoundQuality.PARAMETER_BALANCE, 12);
        bundle.putInt(SoundQuality.PARAMETER_BASS, 24);
        bundle.putInt(SoundQuality.PARAMETER_TREBLE, 36);

        return new SoundProfile.Builder("testName" + methodName)
                .setProfileType(SoundProfile.TYPE_APPLICATION)
                .setPackageName(PACKAGE_NAME)
                .setParameters(bundle)
                .build();
    }

    private MediaQualityManager.ProfileQueryParams includeParams(boolean include) {
        return new MediaQualityManager.ProfileQueryParams.Builder()
                .setParametersIncluded(include)
                .build();
    }

    private AmbientBacklightSettings createAmbientBacklightSettings() {
        AmbientBacklightSettings settings =
                new AmbientBacklightSettings(
                        AmbientBacklightSettings.SOURCE_VIDEO, // Example source
                        30, // Example max FPS
                        PixelFormat.RGBA_8888, // Example color format
                        10, // Example horizontal zones
                        8, // Example vertical zones
                        true, // Example letterbox omitted
                        5 // Example threshold
                        );
        return settings;
    }

    private AmbientBacklightMetadata createAmbientBacklightMetadata() {
        int[] zoneColors = {0xFF0000, 0x00FF00, 0x0000FF};
        AmbientBacklightMetadata metadata =
                new AmbientBacklightMetadata(
                        "com.example.test", // Example package name
                        1, // Example compression algorithm
                        1, // Example source
                        1, // Example color format
                        1, // Example horizontalZonesNumber
                        1, // Example verticalZonesNumber
                        zoneColors // Example zoneColors
                        );
        return metadata;
    }

    public static class MockAmbientBacklightCallback
            implements MediaQualityManager.AmbientBacklightCallback {
        public MockAmbientBacklightCallback() {
            super();
        }

        @Override
        public void onAmbientBacklightEvent(AmbientBacklightEvent event) {
            assertNotNull("Ambient backlight event is null", event);
            if (event.getEventType() == MediaQualityManager.AMBIENT_BACKLIGHT_EVENT_METADATA) {
                AmbientBacklightMetadata metadata = event.getMetadata();
                int compressionAlgorithm = metadata.getCompressionAlgorithm();
                int source = metadata.getSource();
                int colorFormat = metadata.getColorFormat();
                int horizontalZonesCount = metadata.getHorizontalZonesCount();
                int verticalZonesCount = metadata.getVerticalZonesCount();
                assertNotNull("Ambient Backlight Metadata is null", metadata);
                assertNotNull("Ambient Backlight package name is null", metadata.getPackageName());
                assertNotNull(
                        "Ambient Backlight Metadata zone color is null", metadata.getZoneColors());
            }
        }
    }

    public static class MockPictureProfileCallback
            extends MediaQualityManager.PictureProfileCallback {

        @Override
        public void onPictureProfileAdded(String profileId, PictureProfile profile) {
            super.onPictureProfileAdded(profileId, profile);
        }

        @Override
        public void onPictureProfileUpdated(String profileId, PictureProfile profile) {
            super.onPictureProfileUpdated(profileId, profile);
        }

        @Override
        public void onPictureProfileRemoved(String profileId, PictureProfile profile) {
            super.onPictureProfileRemoved(profileId, profile);
        }

        @Override
        public void onError(String profileId, int errorCode) {
            super.onError(profileId, errorCode);
        }

        @Override
        public void onParameterCapabilitiesChanged(
                String profileId, List<ParameterCapability> updatedCaps) {
            boolean isSupported, isMutable;
            int paramType;
            for (ParameterCapability paramCap : updatedCaps) {
                assertNotNull("param cap name is null", paramCap.getParameterName());
                assertNotNull("param cap is null", paramCap.getCapabilities());
                isSupported = paramCap.isSupported();
                isMutable = paramCap.isMutable();
                paramType = paramCap.getParameterType();
            }
            super.onParameterCapabilitiesChanged(profileId, updatedCaps);
        }
    }

    public static class MockSoundProfileCallback extends MediaQualityManager.SoundProfileCallback {
        @Override
        public void onSoundProfileAdded(String profileId, SoundProfile profile) {
            super.onSoundProfileAdded(profileId, profile);
        }

        @Override
        public void onSoundProfileUpdated(String profileId, SoundProfile profile) {
            super.onSoundProfileUpdated(profileId, profile);
        }

        @Override
        public void onSoundProfileRemoved(String profileId, SoundProfile profile) {
            super.onSoundProfileRemoved(profileId, profile);
        }

        @Override
        public void onError(String profileId, int errorCode) {
            super.onError(profileId, errorCode);
        }

        @Override
        public void onParameterCapabilitiesChanged(
                String profileId, List<ParameterCapability> updatedCaps) {
            boolean isSupported, isMutable;
            int paramType;
            for (ParameterCapability paramCap : updatedCaps) {
                assertNotNull("param cap name is null", paramCap.getParameterName());
                assertNotNull("param cap is null", paramCap.getCapabilities());
                isSupported = paramCap.isSupported();
                isMutable = paramCap.isMutable();
                paramType = paramCap.getParameterType();
            }
            super.onParameterCapabilitiesChanged(profileId, updatedCaps);
        }
    }

    @Test
    public void testCreateSystemPictureProfile_withoutPermission_fails() throws Exception {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();

        try {
            PictureProfile systemProfile =
                    new PictureProfile.Builder("unprivileged_system_profile")
                            .setProfileType(PictureProfile.TYPE_SYSTEM)
                            .setPackageName(PACKAGE_NAME)
                            .setParameters(getPictureTestParams(50, 50, 50))
                            .build();

            mManager.createPictureProfile(systemProfile);

            PictureProfile fetched =
                    mManager.getPictureProfile(
                            PictureProfile.TYPE_SYSTEM,
                            "unprivileged_system_profile",
                            includeParams(false));
            Assert.assertNull("Unprivileged app must not create TYPE_SYSTEM profile", fetched);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
        }
    }

    @Test
    public void testCreateNullInputIdPictureProfile_withoutPermission_fails() throws Exception {
        // Drop shell permissions to ensure a truly unprivileged environment
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();

        try {
            PictureProfile nullInputIdProfile =
                    new PictureProfile.Builder("unprivileged_null_input_id_profile")
                            .setProfileType(PictureProfile.TYPE_APPLICATION)
                            // A null inputId makes this a panel-wide profile applicable across all
                            // inputs,
                            // which requires the MODIFY_TV_MEDIA_QUALITY permission.
                            .setInputId(null)
                            .setPackageName(PACKAGE_NAME)
                            .setParameters(getPictureTestParams(50, 50, 50))
                            .build();

            CountDownLatch errorLatch = new CountDownLatch(1);
            MediaQualityManager.PictureProfileCallback callback =
                    new MediaQualityManager.PictureProfileCallback() {
                        @Override
                        public void onError(@NonNull String profileId, int err) {
                            if (err == PictureProfile.ERROR_NO_PERMISSION) {
                                errorLatch.countDown();
                            }
                        }
                    };
            mManager.registerPictureProfileCallback(Executors.newSingleThreadExecutor(), callback);

            mManager.createPictureProfile(nullInputIdProfile);

            boolean receivedError =
                    errorLatch.await(
                            POLLING_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            mManager.unregisterPictureProfileCallback(callback);

            Assert.assertTrue(
                    "Unprivileged app must receive ERROR_NO_PERMISSION via callback",
                    receivedError);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
        }
    }

    @Test
    public void testSetDefaultPictureProfile_withoutPermission_fails() throws Exception {
        PictureProfile originalProfile = mManager.getDefaultPictureProfile();
        String originalDefaultProfileHandle =
                originalProfile != null ? originalProfile.getProfileId() : null;

        // Drop shell permissions to ensure a truly unprivileged environment
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();

        try {
            boolean success = mManager.setDefaultPictureProfile(FAKE_HANDLE_ID);
            Assert.assertFalse(
                    "Unprivileged app must fail setting default picture profile", success);
        } catch (SecurityException | IllegalArgumentException expected) {
            // Expected security rejection
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
            if (originalDefaultProfileHandle != null
                    && !originalDefaultProfileHandle.equals(
                            mManager.getDefaultPictureProfile() != null
                                    ? mManager.getDefaultPictureProfile().getProfileId()
                                    : null)) {
                mManager.setDefaultPictureProfile(originalDefaultProfileHandle);
            }
        }
    }

    @Test
    public void testPictureProfileCallback_receivesOwnPackageEvents() throws Exception {
        String myPackage =
                InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName();

        PictureProfile myProfile =
                new PictureProfile.Builder(USER_ISOLATION_TEST_PROFILE_NAME + "_my")
                        .setProfileType(PictureProfile.TYPE_APPLICATION)
                        .setPackageName(myPackage)
                        .setParameters(getPictureTestParams(50, 50, 50))
                        .build();
        mManager.createPictureProfile(myProfile);

        final PictureProfile[] fetchedMyHolder = new PictureProfile[1];
        boolean myFound =
                waitForCondition(
                        () -> {
                            List<PictureProfile> profiles =
                                    mManager.getPictureProfilesByPackage(
                                            myPackage, includeParams(false));
                            for (PictureProfile p : profiles) {
                                if (p.getName().equals(USER_ISOLATION_TEST_PROFILE_NAME + "_my")
                                        && p.getProfileType() == PictureProfile.TYPE_APPLICATION) {
                                    fetchedMyHolder[0] = p;
                                    return true;
                                }
                            }
                            return false;
                        });
        Assert.assertTrue("Failed to create baseline for our own profile", myFound);
        String myProfileId = fetchedMyHolder[0].getProfileId();

        CountDownLatch myPackageLatch = new CountDownLatch(1);

        MediaQualityManager.PictureProfileCallback callback =
                new MediaQualityManager.PictureProfileCallback() {
                    @Override
                    public void onPictureProfileUpdated(
                            @NonNull String profileId, @NonNull PictureProfile profile) {
                        if (profile.getPackageName().equals(myPackage)) {
                            myPackageLatch.countDown();
                        }
                    }
                };

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();

            mManager.registerPictureProfileCallback(Executors.newSingleThreadExecutor(), callback);

            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();

            PictureProfile myUpdatedProfile =
                    new PictureProfile.Builder(myProfile)
                            .setParameters(getPictureTestParams(60, 60, 60))
                            .build();
            mManager.updatePictureProfile(myProfileId, myUpdatedProfile);

            boolean myTriggered =
                    myPackageLatch.await(
                            POLLING_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            Assert.assertTrue("Failed to receive callback for our own package", myTriggered);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
            mManager.unregisterPictureProfileCallback(callback);
            mManager.removePictureProfile(myProfileId);
        }
    }

    @Test
    public void testPictureProfileCallback_isolatedFromOtherPackageEvents() throws Exception {
        PictureProfile otherProfile =
                new PictureProfile.Builder(USER_ISOLATION_TEST_PROFILE_NAME)
                        .setProfileType(PictureProfile.TYPE_APPLICATION)
                        .setPackageName(OTHER_PACKAGE)
                        .setParameters(getPictureTestParams(50, 50, 50))
                        .build();
        mManager.createPictureProfile(otherProfile);

        final PictureProfile[] fetchedOtherHolder = new PictureProfile[1];
        boolean found =
                waitForCondition(
                        () -> {
                            List<PictureProfile> profiles =
                                    mManager.getPictureProfilesByPackage(
                                            OTHER_PACKAGE, includeParams(false));
                            for (PictureProfile p : profiles) {
                                if (p.getName().equals(USER_ISOLATION_TEST_PROFILE_NAME)
                                        && p.getProfileType() == PictureProfile.TYPE_APPLICATION) {
                                    fetchedOtherHolder[0] = p;
                                    return true;
                                }
                            }
                            return false;
                        });
        Assert.assertTrue("Failed to create baseline other profile", found);
        String otherProfileId = fetchedOtherHolder[0].getProfileId();

        java.util.concurrent.atomic.AtomicBoolean otherPackageTriggered =
                new java.util.concurrent.atomic.AtomicBoolean(false);

        MediaQualityManager.PictureProfileCallback callback =
                new MediaQualityManager.PictureProfileCallback() {
                    @Override
                    public void onPictureProfileUpdated(
                            @NonNull String profileId, @NonNull PictureProfile profile) {
                        if (profile.getPackageName().equals(OTHER_PACKAGE)) {
                            otherPackageTriggered.set(true);
                        }
                    }
                };

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();

            mManager.registerPictureProfileCallback(Executors.newSingleThreadExecutor(), callback);

            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();

            PictureProfile updatedProfile =
                    new PictureProfile.Builder(otherProfile)
                            .setParameters(getPictureTestParams(60, 60, 60))
                            .build();
            mManager.updatePictureProfile(otherProfileId, updatedProfile);

            boolean updateProcessed =
                    waitForCondition(
                            () -> {
                                List<PictureProfile> profiles =
                                        mManager.getPictureProfilesByPackage(
                                                OTHER_PACKAGE, includeParams(true));
                                for (PictureProfile p : profiles) {
                                    if (p.getProfileId().equals(otherProfileId)
                                            && p.getParameters() != null
                                            && p.getParameters()
                                                            .getDouble(
                                                                    PictureQuality
                                                                            .PARAMETER_BRIGHTNESS)
                                                    == 60) {
                                        return true;
                                    }
                                }
                                return false;
                            });
            Assert.assertTrue("Failed to update profile on server", updateProcessed);

            Assert.assertFalse(
                    "Callback received unauthorized cross-package events",
                    otherPackageTriggered.get());
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
            mManager.unregisterPictureProfileCallback(callback);
            mManager.removePictureProfile(otherProfileId);
        }
    }

    @Test
    public void testCreateSystemSoundProfile_withoutPermission_fails() throws Exception {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();

        try {
            SoundProfile systemProfile =
                    new SoundProfile.Builder("unprivileged_system_sound_profile")
                            .setProfileType(SoundProfile.TYPE_SYSTEM)
                            .setPackageName(PACKAGE_NAME)
                            .setParameters(getSoundTestParams())
                            .build();
            mManager.createSoundProfile(systemProfile);

            SoundProfile fetched =
                    mManager.getSoundProfile(
                            SoundProfile.TYPE_SYSTEM,
                            "unprivileged_system_sound_profile",
                            includeParams(false));
            Assert.assertNull(
                    "Unprivileged app must not create TYPE_SYSTEM sound profile", fetched);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
        }
    }

    @Test
    public void testCreateNullInputIdSoundProfile_withoutPermission_fails() throws Exception {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();

        try {
            SoundProfile nullInputIdProfile =
                    new SoundProfile.Builder("unprivileged_null_input_id_sound_profile")
                            .setProfileType(SoundProfile.TYPE_APPLICATION)
                            // A null inputId makes this a panel-wide profile applicable across all
                            // inputs,
                            // which requires the MODIFY_TV_MEDIA_QUALITY permission.
                            .setInputId(null)
                            .setPackageName(PACKAGE_NAME)
                            .setParameters(getSoundTestParams())
                            .build();

            CountDownLatch errorLatch = new CountDownLatch(1);
            MediaQualityManager.SoundProfileCallback callback =
                    new MediaQualityManager.SoundProfileCallback() {
                        @Override
                        public void onError(@NonNull String profileId, int err) {
                            if (err == SoundProfile.ERROR_NO_PERMISSION) {
                                errorLatch.countDown();
                            }
                        }
                    };
            mManager.registerSoundProfileCallback(Executors.newSingleThreadExecutor(), callback);

            mManager.createSoundProfile(nullInputIdProfile);

            boolean receivedError =
                    errorLatch.await(
                            POLLING_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            mManager.unregisterSoundProfileCallback(callback);

            Assert.assertTrue(
                    "Unprivileged app must receive ERROR_NO_PERMISSION via callback",
                    receivedError);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
        }
    }

    @Test
    public void testSetDefaultSoundProfile_withoutPermission_fails() throws Exception {
        SoundProfile originalProfile = mManager.getDefaultSoundProfile();
        String originalDefaultProfileHandle =
                originalProfile != null ? originalProfile.getProfileId() : null;

        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();

        try {
            boolean success = mManager.setDefaultSoundProfile(FAKE_HANDLE_ID);
            Assert.assertFalse("Unprivileged app must fail setting default sound profile", success);
        } catch (SecurityException | IllegalArgumentException expected) {
            // Expected security rejection
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
            if (originalDefaultProfileHandle != null) {
                mManager.setDefaultSoundProfile(originalDefaultProfileHandle);
            }
        }
    }

    @Test
    public void testSoundProfileCallback_receivesOwnPackageEvents() throws Exception {
        String myPackage =
                InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName();

        SoundProfile myProfile =
                new SoundProfile.Builder("user_isolation_test_sound_profile_my")
                        .setProfileType(SoundProfile.TYPE_APPLICATION)
                        .setPackageName(myPackage)
                        .setParameters(getSoundTestParams())
                        .build();
        mManager.createSoundProfile(myProfile);

        final SoundProfile[] fetchedMyHolder = new SoundProfile[1];
        boolean myFound =
                waitForCondition(
                        () -> {
                            List<SoundProfile> profiles =
                                    mManager.getSoundProfilesByPackage(
                                            myPackage, includeParams(false));
                            for (SoundProfile p : profiles) {
                                if (p.getName().equals("user_isolation_test_sound_profile_my")
                                        && p.getProfileType() == SoundProfile.TYPE_APPLICATION) {
                                    fetchedMyHolder[0] = p;
                                    return true;
                                }
                            }
                            return false;
                        });
        Assert.assertTrue("Failed to create baseline for our own sound profile", myFound);
        String myProfileId = fetchedMyHolder[0].getProfileId();

        CountDownLatch myPackageLatch = new CountDownLatch(1);

        MediaQualityManager.SoundProfileCallback callback =
                new MediaQualityManager.SoundProfileCallback() {
                    @Override
                    public void onSoundProfileUpdated(
                            @NonNull String profileId, @NonNull SoundProfile profile) {
                        if (profile.getPackageName().equals(myPackage)) {
                            myPackageLatch.countDown();
                        }
                    }
                };

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();

            mManager.registerSoundProfileCallback(Executors.newSingleThreadExecutor(), callback);

            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();

            SoundProfile myUpdatedProfile =
                    new SoundProfile.Builder(myProfile).setParameters(getSoundTestParams()).build();
            mManager.updateSoundProfile(myProfileId, myUpdatedProfile);

            boolean myTriggered =
                    myPackageLatch.await(
                            POLLING_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
            Assert.assertTrue("Failed to receive callback for our own package", myTriggered);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
            mManager.unregisterSoundProfileCallback(callback);
            mManager.removeSoundProfile(myProfileId);
        }
    }

    @Test
    public void testSoundProfileCallback_isolatedFromOtherPackageEvents() throws Exception {
        SoundProfile otherProfile =
                new SoundProfile.Builder("user_isolation_test_sound_profile")
                        .setProfileType(SoundProfile.TYPE_APPLICATION)
                        .setPackageName(OTHER_PACKAGE)
                        .setParameters(getSoundTestParams())
                        .build();
        mManager.createSoundProfile(otherProfile);

        final SoundProfile[] fetchedOtherHolder = new SoundProfile[1];
        boolean found =
                waitForCondition(
                        () -> {
                            List<SoundProfile> profiles =
                                    mManager.getSoundProfilesByPackage(
                                            OTHER_PACKAGE, includeParams(false));
                            for (SoundProfile p : profiles) {
                                if (p.getName().equals("user_isolation_test_sound_profile")
                                        && p.getProfileType() == SoundProfile.TYPE_APPLICATION) {
                                    fetchedOtherHolder[0] = p;
                                    return true;
                                }
                            }
                            return false;
                        });
        Assert.assertTrue("Failed to create baseline other sound profile", found);
        String otherProfileId = fetchedOtherHolder[0].getProfileId();

        java.util.concurrent.atomic.AtomicBoolean otherPackageTriggered =
                new java.util.concurrent.atomic.AtomicBoolean(false);

        MediaQualityManager.SoundProfileCallback callback =
                new MediaQualityManager.SoundProfileCallback() {
                    @Override
                    public void onSoundProfileUpdated(
                            @NonNull String profileId, @NonNull SoundProfile profile) {
                        if (profile.getPackageName().equals(OTHER_PACKAGE)) {
                            otherPackageTriggered.set(true);
                        }
                    }
                };

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();

            mManager.registerSoundProfileCallback(Executors.newSingleThreadExecutor(), callback);

            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();

            mManager.updateSoundProfile(otherProfileId, otherProfile);

            boolean updateProcessed =
                    waitForCondition(
                            () -> {
                                List<SoundProfile> profiles =
                                        mManager.getSoundProfilesByPackage(
                                                OTHER_PACKAGE, includeParams(true));
                                for (SoundProfile p : profiles) {
                                    if (p.getProfileId().equals(otherProfileId)
                                            && p.getParameters() != null
                                            && p.getParameters()
                                                            .getInt(SoundQuality.PARAMETER_BALANCE)
                                                    == 12) {
                                        return true;
                                    }
                                }
                                return false;
                            });
            Assert.assertTrue("Failed to update profile on server", updateProcessed);

            Assert.assertFalse(
                    "Sound callback received unauthorized cross-package events",
                    otherPackageTriggered.get());
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
            mManager.unregisterSoundProfileCallback(callback);
            mManager.removeSoundProfile(otherProfileId);
        }
    }

    /**
     * Waits for a condition to become true, polling at a regular interval.
     *
     * @param condition A supplier that returns true when the condition is met.
     * @return true if the condition was met within the timeout, false otherwise.
     */
    private boolean waitForCondition(Supplier<Boolean> condition) throws InterruptedException {
        long startTime = System.currentTimeMillis();
        while (System.currentTimeMillis() - startTime < POLLING_TIMEOUT_MS) {
            if (condition.get()) {
                return true; // Condition met, exit immediately
            }
            Thread.sleep(POLLING_INTERVAL_MS); // Wait a short interval before next check
        }
        return false; // Condition was not met within the timeout
    }

    /**
     * @param b Brightness
     * @param s Saturation
     * @param c Contrast
     */
    private PersistableBundle getPictureTestParams(int b, int s, int c) {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putDouble(PictureQuality.PARAMETER_BRIGHTNESS, b);
        bundle.putInt(PictureQuality.PARAMETER_SATURATION, s);
        bundle.putInt(PictureQuality.PARAMETER_CONTRAST, c);
        return bundle;
    }

    private PersistableBundle getSoundTestParams() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt(SoundQuality.PARAMETER_BALANCE, 12);
        bundle.putInt(SoundQuality.PARAMETER_BASS, 24);
        bundle.putInt(SoundQuality.PARAMETER_TREBLE, 36);
        return bundle;
    }
}
