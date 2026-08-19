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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.ContentInterface;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.cts.verifier.TestResult;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

@RunWith(AndroidJUnit4.class)
public class TestLinkManagerTest {

    @Before
    public void setUp() {
        TestLinkManager.clearLinks();
    }

    @After
    public void tearDown() {
        TestLinkManager.clearLinks();
    }

    private Context createMockContext(ContentInterface mockInterface) {
        Context mockContext = mock(Context.class);
        ContentResolver resolver = ContentResolver.wrap(mockInterface);
        when(mockContext.getContentResolver()).thenReturn(resolver);
        when(mockContext.getPackageName()).thenReturn("com.android.cts.verifier");
        try {
            when(mockInterface.update(any(), any(), any())).thenReturn(1);
        } catch (Exception e) {
            // ignore
        }
        return mockContext;
    }

    @Test
    public void testPrivateConstructor() throws Exception {
        Constructor<TestLinkManager> constructor = TestLinkManager.class.getDeclaredConstructor();
        assertTrue(Modifier.isPrivate(constructor.getModifiers()));
        constructor.setAccessible(true);
        TestLinkManager instance = constructor.newInstance();
        assertNotNull(instance);
    }

    @Test
    public void testLink_nullParameters_throwsException() {
        assertThrows(
                NullPointerException.class, () -> TestLinkManager.link((String) null, "AutoTest"));
        assertThrows(
                NullPointerException.class,
                () -> TestLinkManager.link("ManualTest", (String) null));
    }

    @Test
    public void testSyncResultManualToAuto_unmappedTest_isNoOp() throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        TestLinkManager.syncResultManualToAuto(
                mockContext,
                "unmapped_manual_test_id",
                true,
                "unfolded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        verify(mockInterface, never()).update(any(), any(), any());
    }

    @Test
    public void testSyncResultAutoToManual_unmappedTest_isNoOp() throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        TestLinkManager.syncResultAutoToManual(
                mockContext,
                "com.android.cts.verifier.audio.rts.tests.UnmappedRtsTest",
                TestStatus.TEST_STATUS_PASSED,
                "unfolded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        verify(mockInterface, never()).update(any(), any(), any());
    }

    @Test
    public void testSyncResultManualToAuto_mappedWorkloadTest_writesAutoResultToDb()
            throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        TestLinkManager.link(
                "com.android.cts.verifier.audio.AudioWorkloadTestActivity",
                "com.android.cts.verifier.audio.rts.tests.AudioWorkloadTest");

        TestLinkManager.syncResultManualToAuto(
                mockContext,
                "com.android.cts.verifier.audio.AudioWorkloadTestActivity",
                true,
                "unfolded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockInterface).update(any(), captor.capture(), any());
        ContentValues values = captor.getValue();
        assertEquals(
                "com.android.cts.verifier.audio.rts.tests.AudioWorkloadTest",
                values.getAsString("testname"));
        assertEquals(
                Integer.valueOf(TestResult.TEST_RESULT_PASSED), values.getAsInteger("testresult"));
    }

    @Test
    public void testSyncResultManualToAuto_failedStatus_writesFailedResultToDb() throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        TestLinkManager.link(
                "com.android.cts.verifier.audio.ManualTestFail",
                "com.android.cts.verifier.audio.rts.tests.AutoTestFail");

        TestLinkManager.syncResultManualToAuto(
                mockContext,
                "com.android.cts.verifier.audio.ManualTestFail",
                false,
                "unfolded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockInterface).update(any(), captor.capture(), any());
        ContentValues values = captor.getValue();
        assertEquals(
                "com.android.cts.verifier.audio.rts.tests.AutoTestFail",
                values.getAsString("testname"));
        assertEquals(
                Integer.valueOf(TestResult.TEST_RESULT_FAILED), values.getAsInteger("testresult"));
    }

    @Test
    public void testSyncResultAutoToManual_mappedDummyTest_writesManualResultToDb()
            throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        TestLinkManager.link(
                "com.android.cts.verifier.audio.DummyTestPassActivity",
                "com.android.cts.verifier.audio.rts.tests.DummyTestPass");

        TestLinkManager.syncResultAutoToManual(
                mockContext,
                "com.android.cts.verifier.audio.rts.tests.DummyTestPass",
                TestStatus.TEST_STATUS_PASSED,
                "unfolded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockInterface).update(any(), captor.capture(), any());
        ContentValues values = captor.getValue();
        assertEquals(
                "com.android.cts.verifier.audio.DummyTestPassActivity",
                values.getAsString("testname"));
        assertEquals(
                Integer.valueOf(TestResult.TEST_RESULT_PASSED), values.getAsInteger("testresult"));
    }

    @Test
    public void testSyncResultAutoToManual_failedStatus_writesFailedResultToDb() throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        TestLinkManager.link(
                "com.android.cts.verifier.audio.DummyTestFailActivity",
                "com.android.cts.verifier.audio.rts.tests.DummyTestFail");

        TestLinkManager.syncResultAutoToManual(
                mockContext,
                "com.android.cts.verifier.audio.rts.tests.DummyTestFail",
                TestStatus.TEST_STATUS_FAILED,
                "unfolded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockInterface).update(any(), captor.capture(), any());
        ContentValues values = captor.getValue();
        assertEquals(
                "com.android.cts.verifier.audio.DummyTestFailActivity",
                values.getAsString("testname"));
        assertEquals(
                Integer.valueOf(TestResult.TEST_RESULT_FAILED), values.getAsInteger("testresult"));
    }

    @Test
    public void testLinkOverloads_classAndClass() throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        TestLinkManager.link(TestLinkManagerTest.class, TestLinkManagerTest.class);

        TestLinkManager.syncResultManualToAuto(
                mockContext,
                TestLinkManagerTest.class.getName(),
                true,
                "unfolded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockInterface).update(any(), captor.capture(), any());
        ContentValues values = captor.getValue();
        assertEquals(TestLinkManagerTest.class.getName(), values.getAsString("testname"));
    }

    @Test
    public void testLinkOverloads_classAndString() throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        String autoFqcn = "com.android.cts.verifier.audio.rts.tests.AutoClassString";
        TestLinkManager.link(TestLinkManagerTest.class, autoFqcn);

        TestLinkManager.syncResultManualToAuto(
                mockContext,
                TestLinkManagerTest.class.getName(),
                true,
                "unfolded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockInterface).update(any(), captor.capture(), any());
        ContentValues values = captor.getValue();
        assertEquals(autoFqcn, values.getAsString("testname"));
    }

    @Test
    public void testLinkOverloads_stringAndClass() throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        String manualId = "com.android.cts.verifier.audio.ManualStringClass";
        TestLinkManager.link(manualId, TestLinkManagerTest.class);

        TestLinkManager.syncResultManualToAuto(
                mockContext,
                manualId,
                true,
                "unfolded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockInterface).update(any(), captor.capture(), any());
        ContentValues values = captor.getValue();
        assertEquals(TestLinkManagerTest.class.getName(), values.getAsString("testname"));
    }

    @Test
    public void testLink_foldedVariantRegistered() throws Exception {
        ContentInterface mockInterface = mock(ContentInterface.class);
        Context mockContext = createMockContext(mockInterface);

        TestLinkManager.link("ManualFoldedTest", "AutoFoldedTest");

        TestLinkManager.syncResultManualToAuto(
                mockContext,
                "ManualFoldedTest[folded]",
                true,
                "folded",
                /* startTimeMs= */ 100L,
                /* endTimeMs= */ 200L);

        ArgumentCaptor<ContentValues> captor = ArgumentCaptor.forClass(ContentValues.class);
        verify(mockInterface).update(any(), captor.capture(), any());
        ContentValues values = captor.getValue();
        assertEquals("AutoFoldedTest[folded]", values.getAsString("testname"));
    }
}
