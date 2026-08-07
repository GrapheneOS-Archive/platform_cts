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

package com.android.cts.verifier.audio.rts.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.cts.audiorts.proto.CtsvMetadata;
import com.android.cts.audiorts.proto.RigCapability;
import com.android.cts.verifier.audio.rts.base.AudioRTS;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class RtsTestUtilsTest {

    private Context mContext;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    private AudioRTS mockAudioRts(AudioRTS.DisplayMode mode, String[] required, String[] excluded) {
        AudioRTS mock = mock(AudioRTS.class);
        when(mock.displayMode()).thenReturn(mode);
        when(mock.requiredFeatures()).thenReturn(required != null ? required : new String[0]);
        when(mock.excludedFeatures()).thenReturn(excluded != null ? excluded : new String[0]);
        when(mock.enabled()).thenReturn(true);
        when(mock.requiredRigCapabilities()).thenReturn(new RigCapability[0]);
        return mock;
    }

    @Test
    public void testIsTestSupported_nullAnnotation_returnsTrue() {
        assertTrue(RtsTestUtils.isTestSupported(mContext, null, "unfolded"));
    }

    @Test
    public void testIsTestSupported_singleDisplayMode_matchesUnfolded() {
        AudioRTS annotation = mockAudioRts(AudioRTS.DisplayMode.SINGLE_DISPLAY_MODE, null, null);
        assertTrue(RtsTestUtils.isTestSupported(mContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_singleDisplayMode_mismatchesFolded() {
        AudioRTS annotation = mockAudioRts(AudioRTS.DisplayMode.SINGLE_DISPLAY_MODE, null, null);
        assertFalse(RtsTestUtils.isTestSupported(mContext, annotation, "folded"));
    }

    @Test
    public void testIsTestSupported_foldedDisplayMode_matchesFolded() {
        AudioRTS annotation = mockAudioRts(AudioRTS.DisplayMode.FOLDED_DISPLAY_MODE, null, null);
        assertTrue(RtsTestUtils.isTestSupported(mContext, annotation, "folded"));
    }

    @Test
    public void testIsTestSupported_foldedDisplayMode_mismatchesUnfolded() {
        AudioRTS annotation = mockAudioRts(AudioRTS.DisplayMode.FOLDED_DISPLAY_MODE, null, null);
        assertFalse(RtsTestUtils.isTestSupported(mContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_multipleDisplayMode_matchesAny() {
        AudioRTS annotation = mockAudioRts(AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE, null, null);
        assertTrue(RtsTestUtils.isTestSupported(mContext, annotation, "unfolded"));
        assertTrue(RtsTestUtils.isTestSupported(mContext, annotation, "folded"));
    }

    @Test
    public void testIsTestSupported_requiredFeaturePresent_returnsTrue() {
        AudioRTS annotation =
                mockAudioRts(
                        AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE,
                        new String[] {"required.feature.present"},
                        null);
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.hasSystemFeature("required.feature.present")).thenReturn(true);

        assertTrue(RtsTestUtils.isTestSupported(mockContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_requiredFeatureMissing_returnsFalse() {
        AudioRTS annotation =
                mockAudioRts(
                        AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE,
                        new String[] {"required.feature.missing"},
                        null);
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.hasSystemFeature("required.feature.missing")).thenReturn(false);

        assertFalse(RtsTestUtils.isTestSupported(mockContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_excludedFeaturePresent_returnsFalse() {
        AudioRTS annotation =
                mockAudioRts(
                        AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE,
                        null,
                        new String[] {"excluded.feature.present"});
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.hasSystemFeature("excluded.feature.present")).thenReturn(true);

        assertFalse(RtsTestUtils.isTestSupported(mockContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_excludedFeatureMissing_returnsTrue() {
        AudioRTS annotation =
                mockAudioRts(
                        AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE,
                        null,
                        new String[] {"excluded.feature.missing"});
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.hasSystemFeature("excluded.feature.missing")).thenReturn(false);

        assertTrue(RtsTestUtils.isTestSupported(mockContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_multipleRequiredFeatures_allPresent_returnsTrue() {
        AudioRTS annotation =
                mockAudioRts(
                        AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE,
                        new String[] {"feature.A", "feature.B"},
                        null);
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.hasSystemFeature("feature.A")).thenReturn(true);
        when(pm.hasSystemFeature("feature.B")).thenReturn(true);

        assertTrue(RtsTestUtils.isTestSupported(mockContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_multipleRequiredFeatures_oneMissing_returnsFalse() {
        AudioRTS annotation =
                mockAudioRts(
                        AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE,
                        new String[] {"feature.A", "feature.B"},
                        null);
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.hasSystemFeature("feature.A")).thenReturn(true);
        when(pm.hasSystemFeature("feature.B")).thenReturn(false);

        assertFalse(RtsTestUtils.isTestSupported(mockContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_multipleExcludedFeatures_allMissing_returnsTrue() {
        AudioRTS annotation =
                mockAudioRts(
                        AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE,
                        null,
                        new String[] {"feature.A", "feature.B"});
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.hasSystemFeature("feature.A")).thenReturn(false);
        when(pm.hasSystemFeature("feature.B")).thenReturn(false);

        assertTrue(RtsTestUtils.isTestSupported(mockContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_multipleExcludedFeatures_onePresent_returnsFalse() {
        AudioRTS annotation =
                mockAudioRts(
                        AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE,
                        null,
                        new String[] {"feature.A", "feature.B"});
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.hasSystemFeature("feature.A")).thenReturn(false);
        when(pm.hasSystemFeature("feature.B")).thenReturn(true);

        assertFalse(RtsTestUtils.isTestSupported(mockContext, annotation, "unfolded"));
    }

    @Test
    public void testIsTestSupported_displayModeCaseInsensitive() {
        AudioRTS annotationSingle =
                mockAudioRts(AudioRTS.DisplayMode.SINGLE_DISPLAY_MODE, null, null);
        AudioRTS annotationFolded =
                mockAudioRts(AudioRTS.DisplayMode.FOLDED_DISPLAY_MODE, null, null);

        assertTrue(RtsTestUtils.isTestSupported(mContext, annotationSingle, "UnFoLdEd"));
        assertTrue(RtsTestUtils.isTestSupported(mContext, annotationFolded, "FoLdEd"));
    }

    @Test
    public void testIsTestSupported_unknownDisplayMode_rejectsSingleAndFolded() {
        AudioRTS annotationSingle =
                mockAudioRts(AudioRTS.DisplayMode.SINGLE_DISPLAY_MODE, null, null);
        AudioRTS annotationFolded =
                mockAudioRts(AudioRTS.DisplayMode.FOLDED_DISPLAY_MODE, null, null);
        AudioRTS annotationMultiple =
                mockAudioRts(AudioRTS.DisplayMode.MULTIPLE_DISPLAY_MODE, null, null);

        assertFalse(RtsTestUtils.isTestSupported(mContext, annotationSingle, "unknown"));
        assertFalse(RtsTestUtils.isTestSupported(mContext, annotationFolded, "unknown"));
        assertTrue(RtsTestUtils.isTestSupported(mContext, annotationMultiple, "unknown"));
    }

    @Test
    public void testGetCtsvMetadata_success() throws Exception {
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        PackageInfo pi = new PackageInfo();
        pi.versionName = "14.0_r1";
        pi.versionCode = 12345;

        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.getPackageInfo(eq("com.android.cts.verifier"), anyInt())).thenReturn(pi);

        CtsvMetadata metadata = RtsTestUtils.getCtsvMetadata(mockContext);
        assertNotNull(metadata);
        assertEquals("14.0_r1", metadata.getVersionName());
        assertEquals(12345L, metadata.getVersionCode());
    }

    @Test
    public void testGetCtsvMetadata_nameNotFound_returnsUnknownDefaults() throws Exception {
        Context mockContext = mock(Context.class);
        PackageManager pm = mock(PackageManager.class);
        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");
        when(mockContext.getPackageManager()).thenReturn(pm);
        when(pm.getPackageInfo(eq("com.android.cts.verifier"), anyInt()))
                .thenThrow(new PackageManager.NameNotFoundException());

        CtsvMetadata metadata = RtsTestUtils.getCtsvMetadata(mockContext);
        assertNotNull(metadata);
        assertEquals("unknown", metadata.getVersionName());
        assertEquals(0L, metadata.getVersionCode());
    }

    @Test(expected = NullPointerException.class)
    public void testGetCtsvMetadata_nullContext_throwsNullPointerException() {
        RtsTestUtils.getCtsvMetadata(null);
    }
}
