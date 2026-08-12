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
import static org.mockito.Mockito.mock;

import android.content.Context;
import android.os.Bundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.cts.audiorts.proto.RtsTestResult;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoManager;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;

@RunWith(AndroidJUnit4.class)
public class RtsTestRunnerTest {

    private Context mContext;
    private FakeHostConnectionBridge mFakeHostConnection;
    private FakeRtsRigControllerBridge mFakeRigController;
    private RtsTestRunner mRunner;
    private CtsVerifierReportLog mMockReportLog;

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mFakeHostConnection = new FakeHostConnectionBridge();
        mFakeRigController = new FakeRtsRigControllerBridge();
        mMockReportLog = mock(CtsVerifierReportLog.class);

        mRunner = new RtsTestRunner(mFakeHostConnection, () -> mFakeRigController, mMockReportLog);
    }

    private static class TestBaseDummy extends RtsBaseTest {
        private volatile boolean mSetupExecuted = false;
        private volatile boolean mLogicExecuted = false;
        private final AudioMetricsRecord.MetricsRecordCase mRecordCase;
        private Exception mExceptionToThrow = null;
        private boolean mShouldMarkStatusInLogic = true;
        private TestStatus mStatusToMark = TestStatus.TEST_STATUS_PASSED;

        TestBaseDummy(Context context, AudioMetricsRecord.MetricsRecordCase recordCase) {
            super(context);
            mRecordCase = recordCase;
        }

        @Override
        public void onTestSetup() {
            mSetupExecuted = true;
        }

        boolean isSetupExecuted() {
            return mSetupExecuted;
        }

        @Override
        public java.io.File getArtifactDir(AudioTestInfo testInfo) {
            java.io.File tempDir =
                    new java.io.File(System.getProperty("java.io.tmpdir"), "rts_test_artifacts");
            if (!tempDir.exists()) {
                tempDir.mkdirs();
            }
            return tempDir;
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
                } else {
                    markAsFailed("failure");
                }
            }
        }

        @Override
        public boolean hasRun() {
            return mLogicExecuted;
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

    private static TestStatus getStatus(RtsTestResult result) {
        return (result != null
                        && result.hasAudioMetricsRecord()
                        && result.getAudioMetricsRecord().hasTestInfo())
                ? result.getAudioMetricsRecord().getTestInfo().getTestStatus()
                : TestStatus.TEST_STATUS_UNSPECIFIED;
    }

    private static String getMessage(RtsTestResult result) {
        return (result != null
                        && result.hasAudioMetricsRecord()
                        && result.getAudioMetricsRecord().hasTestInfo())
                ? result.getAudioMetricsRecord().getTestInfo().getTestDetail()
                : "";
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

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertTrue(dummyTest.isLogicExecuted());
        assertEquals(TestStatus.TEST_STATUS_PASSED, getStatus(result));
        assertEquals("success", getMessage(result));
        assertEquals("audio_workload_test", mFakeHostConnection.getStartedTestFqcn());
        assertTrue(mFakeHostConnection.wasUnbound());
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

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertTrue(dummyTest.isLogicExecuted());
        assertEquals(TestStatus.TEST_STATUS_FAILED, getStatus(result));
        assertTrue(
                getMessage(result)
                        .contains("Runtime Exception: java.lang.RuntimeException: Test Exception"));
        assertTrue(mFakeHostConnection.wasUnbound());
    }

    @Test
    public void testRunTestBlocking_firstWriteWinsSafety() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void runTestLogic() {
                        super.runTestLogic();
                        markAsPassed("first_success");
                        markAsFailed("second_failure_should_be_ignored");
                    }
                };
        dummyTest.setShouldMarkStatusInLogic(false);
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
        assertTrue(mFakeHostConnection.wasUnbound());
    }

    @Test
    public void testRunTestBlocking_asyncExecution_success() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void runTestLogic() {
                        super.runTestLogic();
                        new Thread(() -> markAsPassed("async_success")).start();
                    }
                };
        dummyTest.setShouldMarkStatusInLogic(false);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertTrue(dummyTest.isLogicExecuted());
        assertEquals(TestStatus.TEST_STATUS_PASSED, getStatus(result));
        assertEquals("async_success", getMessage(result));
        assertTrue(mFakeHostConnection.wasUnbound());
    }

    @Test(expected = InterruptedException.class)
    public void testRunTestBlocking_hostDisconnected() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void runTestLogic() {
                        super.runTestLogic();
                        mFakeHostConnection.simulateDisconnected();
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
            assertTrue(mFakeHostConnection.wasUnbound());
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

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_FAILED, getStatus(result));
        assertTrue(getMessage(result).contains("Invalid rig configuration"));
        assertTrue(mFakeHostConnection.wasUnbound());
    }

    @Test
    public void testRunTestBlocking_bindingFailure() throws Exception {
        mFakeHostConnection.setShouldBindSucceed(false);

        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_FAILED, getStatus(result));
        assertTrue(getMessage(result).contains("Failed to bind to RtsHostBridgeService"));
        assertTrue(mFakeHostConnection.wasUnbound());
    }

    @Test
    public void testRunTestBlocking_connectionTimeout() throws Exception {
        mFakeHostConnection.setAutoConnectOnBind(false);

        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_FAILED, getStatus(result));
        assertTrue(getMessage(result).contains("Timed out waiting for host connection bridge"));
        assertTrue(mFakeHostConnection.wasUnbound());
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

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_FAILED, getStatus(result));
        assertTrue(getMessage(result).contains("Framework execution timeout"));
        assertTrue(mFakeHostConnection.wasUnbound());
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

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_PASSED, getStatus(result));
        RtsTestResult reportedResult = mFakeHostConnection.getReportedResult();
        assertNotNull(reportedResult);
        assertFalse(reportedResult.getArtifactDir().isEmpty());
        java.io.File expectedDir = dummyTest.getArtifactDir(dummyTest.getTestInfo());
        assertEquals(expectedDir.getAbsolutePath(), reportedResult.getArtifactDir());
        assertTrue(mFakeHostConnection.wasUnbound());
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

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertEquals(TestStatus.TEST_STATUS_PASSED, getStatus(result));
        assertTrue(mFakeHostConnection.wasUnbound());
    }

    @Test
    public void testRunTestBlocking_interrupted() throws Exception {
        CountDownLatch startedLatch = new CountDownLatch(1);
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void runTestLogic() {
                        startedLatch.countDown();
                        // Block until interrupted
                        try {
                            new CountDownLatch(1).await();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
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
        assertTrue(startedLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));
        testThread.interrupt();
        testThread.join(2000);

        assertNotNull(caughtException.get());
        assertTrue(caughtException.get() instanceof InterruptedException);
        assertEquals(TestStatus.TEST_STATUS_FAILED, dummyTest.getTestInfo().getTestStatus());
        assertTrue(mFakeHostConnection.wasUnbound());
    }

    @Test
    public void testRunTestBlocking_onTestSetupExecuted() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertTrue(dummyTest.isSetupExecuted());
        assertTrue(dummyTest.isLogicExecuted());
        assertEquals(TestStatus.TEST_STATUS_PASSED, getStatus(result));
        assertTrue(mFakeHostConnection.wasUnbound());
    }

    @Test
    public void testRunTestBlocking_onTestSetupFailureSkipsLogic() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void onTestSetup() {
                        super.onTestSetup();
                        markAsFailed("Setup failed due to missing device");
                    }
                };
        dummyTest.setShouldMarkStatusInLogic(false);
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertTrue(dummyTest.isSetupExecuted());
        assertFalse(dummyTest.isLogicExecuted());
        assertEquals(TestStatus.TEST_STATUS_FAILED, getStatus(result));
        assertEquals("Setup failed due to missing device", getMessage(result));
        assertTrue(mFakeHostConnection.wasUnbound());
    }

    @Test
    public void testRunTestBlocking_injectsRigControllerBeforeOnTestSetup() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public void onTestSetup() {
                        super.onTestSetup();
                        RtsRigControllerBridge rig = getRigController();
                        if (rig != null) {
                            rig.setPeripheralConnection(
                                    com.android.cts.audiorts.proto.RigCapability
                                            .RIG_CAPABILITY_USB_HEADSET,
                                    true);
                        }
                    }
                };

        mRunner.runTestBlocking(dummyTest);

        assertTrue(
                mFakeRigController.isConnected(
                        com.android.cts.audiorts.proto.RigCapability.RIG_CAPABILITY_USB_HEADSET));
        assertEquals(1, mFakeRigController.getSetPeripheralCallCount());
    }

    @Test
    public void testRunTestBlocking_submitsPerformanceClassEvaluatorWhenPresent() throws Exception {
        TestBaseDummy dummyTest =
                new TestBaseDummy(
                        mContext, AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    @Override
                    public android.mediapc.cts.common.PerformanceClassEvaluator
                            compilePerformanceClassEvaluator() {
                        android.mediapc.cts.common.PerformanceClassEvaluator pce =
                                new android.mediapc.cts.common.PerformanceClassEvaluator(
                                        getTestName());
                        android.mediapc.cts.common.Requirements.addR5_6__H_1_1().to(pce);
                        return pce;
                    }
                };
        dummyTest.setTestInfoManager(
                new AudioTestInfoManager(
                        "audio_workload_test",
                        "unfolded",
                        AudioTestInfo.AudioTestHarness.UNSPECIFIED));

        RtsTestResult result = mRunner.runTestBlocking(dummyTest);

        assertNotNull(result);
        assertTrue(dummyTest.isLogicExecuted());
        assertTrue(mFakeHostConnection.wasUnbound());
    }
}
