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

package com.android.cts.verifier.audio.rts.base;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.os.Bundle;
import com.android.cts.audiorts.proto.RtsTestResult;
import org.mockito.ArgumentCaptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoManager;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class RtsTestRunnerTest {

    private Context mContext;
    private RtsHostConnection mMockHostConnection;
    private RtsTestRunner mRunner;
    private CtsVerifierReportLog mMockReportLog;
    private RtsHostConnection.Listener mCapturedListener;

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mMockHostConnection = mock(RtsHostConnection.class);
        mMockReportLog = mock(CtsVerifierReportLog.class);

        // Mock RtsHostConnection setListener to capture it
        doAnswer(
                        invocation -> {
                            mCapturedListener = invocation.getArgument(0);
                            return null;
                        })
                .when(mMockHostConnection)
                .setListener(any());

        // Mock RtsHostConnection bind to immediately trigger onServiceConnected callback
        doAnswer(
                        invocation -> {
                            if (mCapturedListener != null) {
                                mCapturedListener.onServiceConnected();
                            }
                            return true;
                        })
                .when(mMockHostConnection)
                .bind(anyString(), anyInt());

        when(mMockHostConnection.isBound()).thenReturn(true);

        mRunner = new RtsTestRunner(mMockHostConnection, mMockReportLog);
    }

    private static class TestBaseDummy extends RtsBaseTest {
        private boolean mLogicExecuted = false;
        private final AudioMetricsRecord.MetricsRecordCase mRecordCase;
        private Exception mExceptionToThrow = null;
        private boolean mShouldMarkStatusInLogic = true;
        private TestStatus mStatusToMark = TestStatus.TEST_STATUS_PASSED;

        TestBaseDummy(Context context, AudioMetricsRecord.MetricsRecordCase recordCase) {
            super(context);
            mRecordCase = recordCase;
        }

        @Override
        public AudioMetricsRecord.MetricsRecordCase getMetricRecordType() {
            return mRecordCase;
        }

        @Override
        public void recordAudioMetrics(AudioMetricsRecord.Builder recordBuilder) {
            if (mRecordCase == AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                recordBuilder.setAudioWorkloadTest(
                        com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases
                                .AudioWorkloadTest.getDefaultInstance());
            }
        }

        @Override
        public boolean hasRun() {
            return true;
        }

        @Override
        public java.io.File getArtifactsRootDir() {
            return new java.io.File(System.getProperty("java.io.tmpdir"), "verifierWavesDummy");
        }

        @Override
        public void runTestLogic() {
            mLogicExecuted = true;
            if (mExceptionToThrow != null) {
                if (mExceptionToThrow instanceof RuntimeException) {
                    throw (RuntimeException) mExceptionToThrow;
                } else {
                    throw new RuntimeException(mExceptionToThrow);
                }
            }
            if (mShouldMarkStatusInLogic) {
                if (mStatusToMark == TestStatus.TEST_STATUS_PASSED) {
                    markAsPassed("success");
                } else if (mStatusToMark == TestStatus.TEST_STATUS_FAILED) {
                    markAsFailed("failure");
                }
            }
        }

        boolean isLogicExecuted() {
            return mLogicExecuted;
        }

        void setExceptionToThrow(Exception e) {
            mExceptionToThrow = e;
        }

        void setShouldMarkStatusInLogic(boolean shouldMark) {
            mShouldMarkStatusInLogic = shouldMark;
        }
    }

    @Test
    public void testRunTestBlocking_successFlow() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertTrue(dummyTest.isLogicExecuted());
        assertEquals(TestStatus.TEST_STATUS_PASSED, result.getStatus());
        assertEquals("success", result.getMessage());
        verify(mMockHostConnection).startTest("audio_workload_test");
        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_exceptionPropagation() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));
        dummyTest.setExceptionToThrow(new RuntimeException("Test Exception"));

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertTrue(dummyTest.isLogicExecuted());
        assertEquals(TestStatus.TEST_STATUS_FAILED, result.getStatus());
        assertTrue(
                result.getMessage()
                        .contains("Runtime Exception: java.lang.RuntimeException: Test Exception"));
        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_firstWriteWinsSafety() throws Exception {
        // Create a dummy test that simulates calling markAsPassed then markAsFailed
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void runTestLogic() {
                        super.runTestLogic(); // sets logic executed to true
                        markAsPassed("first_success");
                        markAsFailed("second_failure_should_be_ignored");
                    }
                };
        dummyTest.setShouldMarkStatusInLogic(false); // custom logic above
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        IllegalStateException e =
                assertThrows(IllegalStateException.class, () -> mRunner.runTestBlocking(dummyTest));
        assertTrue(e.getMessage().contains("Duplicate test status update"));
        assertTrue(e.getMessage().contains("Status already finalized to TEST_STATUS_PASSED"));
        assertTrue(e.getMessage().contains("Attempted update: TEST_STATUS_FAILED"));
        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_asyncExecution_success() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));
        dummyTest.setShouldMarkStatusInLogic(false); // logic won't mark status immediately

        // Spawn a background thread to mark the test as passed after 100ms
        new Thread(
                        () -> {
                            android.os.SystemClock.sleep(100);
                            dummyTest.markAsPassed("async_success");
                        })
                .start();

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertTrue(dummyTest.isLogicExecuted());
        assertEquals(TestStatus.TEST_STATUS_PASSED, result.getStatus());
        assertEquals("async_success", result.getMessage());
        verify(mMockHostConnection).unbind();
    }

    @Test(expected = InterruptedException.class)
    public void testRunTestBlocking_hostDisconnected() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void runTestLogic() {
                        super.runTestLogic();
                        if (mCapturedListener != null) {
                            mCapturedListener.onServiceDisconnected();
                        }
                    }
                };
        dummyTest.setShouldMarkStatusInLogic(false);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        try {
            mRunner.runTestBlocking(dummyTest);
        } finally {
            assertEquals(TestStatus.TEST_STATUS_FAILED, dummyTest.getTestInfo().getTestStatus());
            assertTrue(
                    dummyTest
                            .getTestInfo()
                            .getTestDetail()
                            .contains("Remote host connection dropped unexpectedly"));
            verify(mMockHostConnection).unbind();
        }
    }

    @Test
    public void testRunTestBlocking_invalidRigConfig() throws Exception {
        Bundle config = new Bundle();
        config.putString(RtsConstants.EXTRA_RIG_NAME, "invalid_rig_name");
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestConfig(config);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_FAILED, result.getStatus());
        assertTrue(result.getMessage().contains("Invalid rig configuration"));
        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_bindingFailure() throws Exception {
        // Mock bind to return false
        doAnswer(invocation -> false).when(mMockHostConnection).bind(anyString(), anyInt());

        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_FAILED, result.getStatus());
        assertTrue(result.getMessage().contains("Failed to bind to RtsHostBridgeService"));
        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_connectionTimeout() throws Exception {
        // Mock bind to return true but NOT trigger onServiceConnected
        doAnswer(invocation -> true).when(mMockHostConnection).bind(anyString(), anyInt());

        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_FAILED, result.getStatus());
        assertTrue(result.getMessage().contains("Timed out waiting for host connection bridge"));
        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_executionTimeout() throws Exception {
        Bundle config = new Bundle();
        config.putInt(RtsConstants.EXTRA_EXECUTION_TIMEOUT_SEC, 1); // 1 second timeout

        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestConfig(config);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));
        dummyTest.setShouldMarkStatusInLogic(false); // don't mark status

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_FAILED, result.getStatus());
        assertTrue(result.getMessage().contains("Framework execution timeout after 1 seconds."));
        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_defaultExecutionTimeout() throws Exception {
        // Verify default fallback when config is missing or has no execution_timeout_sec key
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_PASSED, result.getStatus());
        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_artifactReporting() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void runTestLogic() {
                        super.runTestLogic();
                        writeArtifact("dummy_plot.png", "dummy_content".getBytes());
                        markAsPassed("success_with_artifacts");
                    }
                };
        dummyTest.setShouldMarkStatusInLogic(false);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        ArgumentCaptor<RtsTestResult> resultCaptor = ArgumentCaptor.forClass(RtsTestResult.class);

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_PASSED, result.getStatus());
        verify(mMockHostConnection).reportTestResult(resultCaptor.capture());

        RtsTestResult reportedResult = resultCaptor.getValue();
        assertFalse(reportedResult.getArtifactDir().isEmpty());
        java.io.File expectedDir = dummyTest.getArtifactDir(dummyTest.getTestInfo());
        assertEquals(expectedDir.getAbsolutePath(), reportedResult.getArtifactDir());

        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_cleanupExceptionCalledUnbind() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public AudioMetricsRecord compileMetricsRecord() {
                        throw new RuntimeException("Metrics compilation failed");
                    }
                };
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestRunner.TestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_PASSED, result.getStatus());
        verify(mMockHostConnection).unbind();
    }

    @Test
    public void testRunTestBlocking_interrupted() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void runTestLogic() {
                        // Do not finish test, forcing runner thread to block on lifecycle latch
                    }
                };
        dummyTest.setShouldMarkStatusInLogic(false);

        java.util.concurrent.atomic.AtomicReference<Exception> caughtException =
                new java.util.concurrent.atomic.AtomicReference<>();
        Thread testThread =
                new Thread(
                        () -> {
                            try {
                                mRunner.runTestBlocking(dummyTest);
                            } catch (Exception e) {
                                caughtException.set(e);
                            }
                        });

        testThread.start();
        android.os.SystemClock.sleep(100);
        testThread.interrupt();
        testThread.join(2000);

        assertNotNull(caughtException.get());
        assertTrue(caughtException.get() instanceof InterruptedException);
        assertEquals(TestStatus.TEST_STATUS_FAILED, dummyTest.getTestInfo().getTestStatus());
        verify(mMockHostConnection).unbind();
    }
}
