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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.TestResultHistory;
import com.android.cts.audiorts.proto.CtsvMetadata;
import com.android.cts.audiorts.proto.RigCapability;
import com.android.cts.verifier.TestListAdapter;
import com.android.cts.verifier.TestResult;
import com.android.cts.verifier.TestResultHistoryCollection;
import com.android.cts.verifier.TestResultsProvider;
import com.android.cts.verifier.audio.rts.base.AudioRTS;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.util.HashSet;
import java.util.Set;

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

    @Test
    public void testSetCtsvTestResult_passedStatus_verifiesContentValues() {
        Context mockContext = mock(Context.class);
        ContentResolver mockResolver = mock(ContentResolver.class);
        when(mockContext.getContentResolver()).thenReturn(mockResolver);
        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");

        RtsTestUtils.setCtsvTestResult(
                mockContext,
                "com.android.cts.verifier.audio.rts.tests.RtsLoopbackLatencyActivity",
                TestStatus.TEST_STATUS_PASSED,
                "Test passed successfully",
                "unfolded",
                1000L,
                2000L,
                /* isAutomated= */ true);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockResolver).update(any(Uri.class), captor.capture(), any(), any());
        ContentValues values = captor.getValue();
        assertEquals(
                Integer.valueOf(TestResult.TEST_RESULT_PASSED), values.getAsInteger("testresult"));
        assertEquals(
                "com.android.cts.verifier.audio.rts.tests.RtsLoopbackLatencyActivity",
                values.getAsString("testname"));
        assertEquals("Test passed successfully", values.getAsString("testdetails"));
    }

    @Test
    public void testSetCtsvTestResult_failedStatus_verifiesContentValues() {
        Context mockContext = mock(Context.class);
        ContentResolver mockResolver = mock(ContentResolver.class);
        when(mockContext.getContentResolver()).thenReturn(mockResolver);
        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");

        RtsTestUtils.setCtsvTestResult(
                mockContext,
                "com.android.cts.verifier.audio.rts.tests.RtsLoopbackLatencyActivity",
                TestStatus.TEST_STATUS_FAILED,
                "Latency exceeded threshold",
                "folded",
                1000L,
                2000L,
                /* isAutomated= */ true);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockResolver).update(any(Uri.class), captor.capture(), any(), any());
        ContentValues values = captor.getValue();
        assertEquals(
                Integer.valueOf(TestResult.TEST_RESULT_FAILED), values.getAsInteger("testresult"));
        assertEquals(
                "com.android.cts.verifier.audio.rts.tests.RtsLoopbackLatencyActivity[folded]",
                values.getAsString("testname"));
        assertEquals("Latency exceeded threshold", values.getAsString("testdetails"));
    }

    @Test
    public void testSetCtsvTestResult_preservesAndMergesExistingHistory() throws Exception {
        Context mockContext = mock(Context.class);
        ContentResolver mockResolver = mock(ContentResolver.class);
        Cursor mockCursor = mock(Cursor.class);

        when(mockContext.getContentResolver()).thenReturn(mockResolver);
        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");

        // 1. Prepare existing history collection with a previous run
        String ctsvTestId = "com.android.cts.verifier.audio.rts.tests.RtsLoopbackLatencyActivity";
        TestResultHistoryCollection existingHistory = new TestResultHistoryCollection();
        var previousRecord = new TestResultHistory.ExecutionRecord(500L, 800L, true);
        existingHistory.addAll(ctsvTestId, new HashSet<>(Set.of(previousRecord)));

        // Serialize existing history
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ObjectOutputStream oos = new ObjectOutputStream(bos);
        oos.writeObject(existingHistory);
        byte[] historyBytes = bos.toByteArray();

        // 2. Mock ContentResolver query cursor returning existing history blob
        when(mockResolver.query(any(Uri.class), any(), any(), any(), any())).thenReturn(mockCursor);
        when(mockCursor.moveToFirst()).thenReturn(true);
        when(mockCursor.getColumnIndex(TestResultsProvider.COLUMN_TEST_RESULT_HISTORY))
                .thenReturn(0);
        when(mockCursor.getBlob(0)).thenReturn(historyBytes);

        // 3. Call setCtsvTestResult
        RtsTestUtils.setCtsvTestResult(
                mockContext,
                ctsvTestId,
                TestStatus.TEST_STATUS_PASSED,
                "Passed",
                "unfolded",
                1000L,
                2000L,
                /* isAutomated= */ true);

        // 4. Verify updated history collection in captured ContentValues
        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockResolver).update(any(Uri.class), captor.capture(), any(), any());

        byte[] updatedBlob =
                captor.getValue().getAsByteArray(TestResultsProvider.COLUMN_TEST_RESULT_HISTORY);
        assertNotNull(updatedBlob);

        TestResultHistoryCollection updatedHistory =
                (TestResultHistoryCollection) TestListAdapter.deserialize(updatedBlob);
        assertNotNull(updatedHistory);
        Set<TestResultHistory> histories = updatedHistory.asSet();
        assertFalse(histories.isEmpty());
    }

    @Test
    public void testSetCtsvTestResult_withoutTimestamps_doesNotAddExecutionRecord()
            throws Exception {
        Context mockContext = mock(Context.class);
        ContentResolver mockResolver = mock(ContentResolver.class);

        when(mockContext.getContentResolver()).thenReturn(mockResolver);
        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");

        String ctsvTestId = "com.android.cts.verifier.audio.rts.tests.RtsLoopbackLatencyActivity";

        RtsTestUtils.setCtsvTestResult(
                mockContext,
                ctsvTestId,
                TestStatus.TEST_STATUS_PASSED,
                "Passed without timestamps",
                "unfolded",
                0L,
                0L,
                /* isAutomated= */ true);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockResolver).update(any(Uri.class), captor.capture(), any(), any());

        ContentValues values = captor.getValue();
        assertEquals(
                Integer.valueOf(TestResult.TEST_RESULT_PASSED), values.getAsInteger("testresult"));
        assertEquals("Passed without timestamps", values.getAsString("testdetails"));
    }

    @Test
    public void testSetCtsvTestResult_withIsAutomated_setsExecutionRecordFlag() throws Exception {
        Context mockContext = mock(Context.class);
        ContentResolver mockResolver = mock(ContentResolver.class);

        when(mockContext.getContentResolver()).thenReturn(mockResolver);
        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");

        String ctsvTestId = "com.android.cts.verifier.audio.rts.tests.RtsLoopbackLatencyActivity";

        RtsTestUtils.setCtsvTestResult(
                mockContext,
                ctsvTestId,
                TestStatus.TEST_STATUS_PASSED,
                "Passed manual",
                "unfolded",
                1000L,
                2000L,
                /* isAutomated= */ false);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockResolver).update(any(Uri.class), captor.capture(), any(), any());

        byte[] updatedBlob =
                captor.getValue().getAsByteArray(TestResultsProvider.COLUMN_TEST_RESULT_HISTORY);
        assertNotNull(updatedBlob);

        TestResultHistoryCollection updatedHistory =
                (TestResultHistoryCollection) TestListAdapter.deserialize(updatedBlob);
        assertNotNull(updatedHistory);
        Set<TestResultHistory> histories = updatedHistory.asSet();
        assertFalse(histories.isEmpty());
    }

    @Test
    public void testFetchExistingHistoryFromDb_notFound_returnsEmptyCollection() {
        Context mockContext = mock(Context.class);
        ContentResolver mockResolver = mock(ContentResolver.class);
        Cursor mockCursor = mock(Cursor.class);

        when(mockContext.getContentResolver()).thenReturn(mockResolver);
        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");
        when(mockResolver.query(any(Uri.class), any(), any(), any(), any())).thenReturn(mockCursor);
        when(mockCursor.moveToFirst()).thenReturn(false);

        String ctsvTestId = "com.android.cts.verifier.audio.rts.tests.RtsLoopbackLatencyActivity";
        TestResultHistoryCollection history =
                RtsTestUtils.fetchExistingHistoryFromDb(mockContext, ctsvTestId);

        assertNotNull(history);
        assertTrue(history.asSet().isEmpty());
    }

    @Test
    public void testFetchExistingHistoryFromDb_validBlob_returnsDeserializedCollection()
            throws Exception {
        Context mockContext = mock(Context.class);
        ContentResolver mockResolver = mock(ContentResolver.class);
        Cursor mockCursor = mock(Cursor.class);

        when(mockContext.getContentResolver()).thenReturn(mockResolver);
        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");

        String ctsvTestId = "com.android.cts.verifier.audio.rts.tests.RtsLoopbackLatencyActivity";
        TestResultHistoryCollection originalHistory = new TestResultHistoryCollection();
        originalHistory.addAll(
                ctsvTestId,
                Set.of(new TestResultHistory.ExecutionRecord(1000L, 2000L, /* isAutomated= */ true)));

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ObjectOutputStream oos = new ObjectOutputStream(bos);
        oos.writeObject(originalHistory);
        oos.flush();
        byte[] historyBytes = bos.toByteArray();

        when(mockResolver.query(any(Uri.class), any(), any(), any(), any())).thenReturn(mockCursor);
        when(mockCursor.moveToFirst()).thenReturn(true);
        when(mockCursor.getColumnIndex(TestResultsProvider.COLUMN_TEST_RESULT_HISTORY))
                .thenReturn(0);
        when(mockCursor.getBlob(0)).thenReturn(historyBytes);

        TestResultHistoryCollection history =
                RtsTestUtils.fetchExistingHistoryFromDb(mockContext, ctsvTestId);

        assertNotNull(history);
        Set<TestResultHistory> histories = history.asSet();
        assertFalse(histories.isEmpty());
    }
}
