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

package com.android.cts.verifier.audio.reportlog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.mediapc.cts.common.PerformanceClassEvaluator;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.cts.verifier.CtsVerifierReportLog;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.SkipReason;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioWorkloadTest;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class AudioTestInfoReporterTest {

    private static class FakeReportLog extends CtsVerifierReportLog {
        JSONArray lastSubmittedValues = null;
        boolean submitCalled = false;

        FakeReportLog() {
            super("fake_manifest", "fake_stream");
        }

        @Override
        public void addValues(String message, JSONArray values) {
            if ("audio_metrics_records".equals(message)) {
                lastSubmittedValues = values;
            }
            super.addValues(message, values);
        }

        @Override
        public void submit() {
            submitCalled = true;
            // Bypasses physical disk write during pure unit testing!
        }
    }

    private static class MockReporter implements AudioTestInfoReporter {
        private AudioTestInfoManager mManager;
        private final FakeReportLog mReportLog = new FakeReportLog();

        boolean hasRunVal = false;
        AudioMetricsRecord.MetricsRecordCase recordCase =
                AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST;
        boolean populateCorrectly = true;
        boolean mpcCalled = false;
        String testNameVal = null;

        MockReporter() {
            this(null);
        }

        MockReporter(String customName) {
            testNameVal = customName;
            String name = getTestName();
            if ("audio_workload_test".equals(name) && customName == null) {
                name = "mock_test"; // Preserves existing standard test assertions perfectly!
            }
            mManager = new AudioTestInfoManager(name, "unfolded", AudioTestHarness.MANUAL);
        }

        @Override
        public AudioTestInfoManager getTestInfoManager() {
            return mManager;
        }

        @Override
        public CtsVerifierReportLog getReportLog() {
            return mReportLog;
        }

        @Override
        public boolean hasRun() {
            return hasRunVal;
        }

        @Override
        public AudioMetricsRecord.MetricsRecordCase getMetricRecordType() {
            return recordCase;
        }

        @Override
        public String getTestName() {
            return testNameVal != null ? testNameVal : AudioTestInfoReporter.super.getTestName();
        }

        @Override
        public void recordAudioMetrics(AudioMetricsRecord.Builder recordBuilder) {
            if (populateCorrectly) {
                if (recordCase == AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST) {
                    recordBuilder.setAudioWorkloadTest(
                            AudioWorkloadTest.newBuilder().setNumVoices(10).build());
                }
            } else {
                // Purposefully populate incorrect union case to trigger safeguard!
                recordBuilder.setAudioDescriptorsActivity(
                        com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases
                                .AudioDescriptorsActivity.newBuilder()
                                .setClaimsHdmi(true)
                                .build());
            }
        }

        @Override
        public void recordPerformanceClassTestResults(PerformanceClassEvaluator pce) {
            mpcCalled = true;
        }

        FakeReportLog getFakeReportLog() {
            return mReportLog;
        }
    }

    private MockReporter mReporter;

    @Before
    public void setUp() {
        mReporter = new MockReporter();
    }

    @Test
    public void testMarkAsPassed() {
        mReporter.markAsPassed("Flawless pass");
        AudioTestInfo info = mReporter.getTestInfo();
        assertEquals(TestStatus.TEST_STATUS_PASSED, info.getTestStatus());
        assertEquals("Flawless pass", info.getTestDetail());
    }

    @Test
    public void testMarkAsFailed() {
        mReporter.markAsFailed("Extreme failure");
        AudioTestInfo info = mReporter.getTestInfo();
        assertEquals(TestStatus.TEST_STATUS_FAILED, info.getTestStatus());
        assertEquals("Extreme failure", info.getTestDetail());
    }

    @Test
    public void testMarkAsSkipped() {
        mReporter.markAsSkipped(SkipReason.BELOW_REQUIRED_MPC, "Skipped due to MPC");
        AudioTestInfo info = mReporter.getTestInfo();
        assertEquals(TestStatus.TEST_STATUS_SKIPPED, info.getTestStatus());
        assertEquals(SkipReason.BELOW_REQUIRED_MPC, info.getSkipReason());
        assertEquals("Skipped due to MPC", info.getTestDetail());
    }

    @Test
    public void testMarkAsFailedButNotMandated() {
        mReporter.markAsFailedButNotMandated("Soft fail audit trail");
        AudioTestInfo info = mReporter.getTestInfo();
        assertEquals(TestStatus.TEST_STATUS_FAILED_NOT_YET_MANDATED, info.getTestStatus());
        assertEquals("Soft fail audit trail", info.getTestDetail());
    }

    @Test
    public void testMarkAsMarginalPassed() {
        mReporter.markAsMarginalPassed("Marginal pass detail");
        AudioTestInfo info = mReporter.getTestInfo();
        assertEquals(TestStatus.TEST_STATUS_MARGINAL_PASSED, info.getTestStatus());
        assertEquals("Marginal pass detail", info.getTestDetail());
    }

    @Test
    public void testResetTestStatus() {
        mReporter.markAsPassed("Pass");
        mReporter.resetTestStatus();
        AudioTestInfo info = mReporter.getTestInfo();
        assertEquals(TestStatus.TEST_STATUS_UNSPECIFIED, info.getTestStatus());
        assertEquals(SkipReason.HDMI_UNSUPPORTED, info.getSkipReason()); // Default 0 enum value
        assertEquals("", info.getTestDetail());
    }

    @Test
    public void testReportTestMetrics_hasRunFalse() {
        mReporter.hasRunVal = false;
        mReporter.markAsPassed("Stateless pass");
        mReporter
                .reportTestMetrics(); // Bypasses metrics population and commits stateless info
                                      // perfectly!

        FakeReportLog fakeLog = mReporter.getFakeReportLog();
        assertTrue(fakeLog.submitCalled);
        assertNotNull(fakeLog.lastSubmittedValues);
        assertEquals(1, fakeLog.lastSubmittedValues.length());
    }

    @Test
    public void testReportTestMetrics_hasRunTrue_safeguardPasses() throws Exception {
        mReporter.hasRunVal = true;
        mReporter.populateCorrectly = true;
        mReporter.markAsPassed("Physical pass");
        mReporter.reportTestMetrics();

        FakeReportLog fakeLog = mReporter.getFakeReportLog();
        assertTrue(fakeLog.submitCalled);
        assertNotNull(fakeLog.lastSubmittedValues);
        assertEquals(1, fakeLog.lastSubmittedValues.length());

        JSONObject recordedMetric = fakeLog.lastSubmittedValues.getJSONObject(0);
        JSONObject testInfo = recordedMetric.getJSONObject("test_info");
        assertEquals("mock_test", testInfo.getString("test_name"));
        assertEquals("TEST_STATUS_PASSED", testInfo.getString("test_status"));

        JSONObject workloadJson = recordedMetric.getJSONObject("audio_workload_test");
        assertEquals(10, workloadJson.getInt("num_voices"));
    }

    @Test
    public void testReportTestMetrics_hasRunTrue_safeguardThrows() {
        mReporter.hasRunVal = true;
        mReporter.populateCorrectly = false; // Triggers incorrect union population!
        mReporter.markAsPassed("Physical pass");

        IllegalStateException ex =
                assertThrows(IllegalStateException.class, () -> mReporter.reportTestMetrics());
        assertTrue(ex.getMessage().contains("Subclass populated incorrect metric record type"));
    }

    @Test
    public void testReportTestMetrics_hasRunTrue_metricsRecordNotSet() {
        mReporter.hasRunVal = true;
        mReporter.recordCase = AudioMetricsRecord.MetricsRecordCase.METRICSRECORD_NOT_SET;
        mReporter.populateCorrectly =
                true; // Leaves record unset, matching METRICSRECORD_NOT_SET perfectly!
        mReporter.markAsPassed("Decoupled pass");
        mReporter.reportTestMetrics();
        assertEquals(TestStatus.TEST_STATUS_PASSED, mReporter.getTestInfo().getTestStatus());
        assertEquals("Decoupled pass", mReporter.getTestInfo().getTestDetail());

        FakeReportLog fakeLog = mReporter.getFakeReportLog();
        assertTrue(fakeLog.submitCalled);
        assertNotNull(fakeLog.lastSubmittedValues);
        assertEquals(1, fakeLog.lastSubmittedValues.length());
    }

    @Test
    public void testCompilePerformanceClassEvaluator() {
        mReporter.hasRunVal = true;
        PerformanceClassEvaluator pce = mReporter.compilePerformanceClassEvaluator();
        assertTrue(mReporter.mpcCalled);
        assertNotNull(pce);
    }

    @Test
    public void testTestInfoListenerCallback() {
        boolean[] listenerInvoked = new boolean[1];
        mReporter
                .getTestInfoManager()
                .addListener(
                        newInfo -> {
                            listenerInvoked[0] = true;
                            assertEquals(TestStatus.TEST_STATUS_PASSED, newInfo.getTestStatus());
                            assertEquals("Listener verified", newInfo.getTestDetail());
                        });

        mReporter.markAsPassed("Listener verified");
        assertTrue("TestInfoListener callback was not invoked!", listenerInvoked[0]);
    }

    @Test
    public void testAudioTestBaseActivity_overriddenTestNameDiffersFromUnionCase() {
        MockReporter reporter = new MockReporter("custom_decoupled_name");
        reporter.hasRunVal = true;
        reporter.recordCase = AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST;

        // 1. Verify getTestName() returns the custom decoupled name perfectly!
        assertEquals("custom_decoupled_name", reporter.getTestName());

        // 2. Verify reportTestMetrics() executes flawlessly!
        reporter.markAsPassed("Decoupled pass");
        reporter.reportTestMetrics();

        assertEquals("custom_decoupled_name", reporter.getTestInfo().getTestName());
        assertEquals(TestStatus.TEST_STATUS_PASSED, reporter.getTestInfo().getTestStatus());

        FakeReportLog fakeLog = reporter.getFakeReportLog();
        assertTrue(fakeLog.submitCalled);
        assertNotNull(fakeLog.lastSubmittedValues);
    }


    @Test
    public void testAudioTestBaseActivity_metricsRecordNotSetWithoutOverrideThrows() {
        mReporter.testNameVal = null; // Purposefully null!
        mReporter.recordCase = AudioMetricsRecord.MetricsRecordCase.METRICSRECORD_NOT_SET;

        // Verify getTestName() instantly throws UnsupportedOperationException!
        UnsupportedOperationException ex =
                assertThrows(UnsupportedOperationException.class, () -> mReporter.getTestName());
        assertTrue(ex.getMessage().contains("must override getTestName"));
    }
}
