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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Bundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.audio.reportlog.AudioTestInfoManager;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

@RunWith(AndroidJUnit4.class)
public class RtsBaseTestTest {

    @Rule public TemporaryFolder mTemporaryFolder = new TemporaryFolder();

    private Context mContext;

    /** Dummy concrete implementation of RtsBaseTest for testing base logic. */
    private static class DummyRtsTest extends RtsBaseTest {
        private final File mCustomArtifactDir;
        private boolean mLogicExecuted = false;
        private boolean mCleanupExecuted = false;

        DummyRtsTest(Context context) {
            this(context, null);
        }

        DummyRtsTest(Context context, File customArtifactDir) {
            super(context);
            mCustomArtifactDir = customArtifactDir;
        }

        @Override
        public boolean hasRun() {
            return mLogicExecuted
                    || (getTestInfoManager() != null
                            && getTestInfo().getTestStatus() != TestStatus.TEST_STATUS_UNSPECIFIED);
        }

        @Override
        protected void runTestLogic() {
            mLogicExecuted = true;
        }

        @Override
        protected void onTestCleanup() {
            mCleanupExecuted = true;
        }

        @Override
        public AudioMetricsRecord.MetricsRecordCase getMetricRecordType() {
            return AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST;
        }

        @Override
        public void recordAudioMetrics(AudioMetricsRecord.Builder recordBuilder) {
            recordBuilder.setAudioWorkloadTest(
                    com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases
                            .AudioWorkloadTest.getDefaultInstance());
        }

        @Override
        public File getArtifactsRootDir() {
            if (mCustomArtifactDir != null) {
                return mCustomArtifactDir;
            }
            return super.getArtifactsRootDir();
        }

        boolean isCleanupExecuted() {
            return mCleanupExecuted;
        }
    }

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Test
    public void testConstructorAndContextGetters() {
        DummyRtsTest test = new DummyRtsTest(mContext);
        assertNotNull(test.getContext());
        assertEquals(mContext.getApplicationContext(), test.getContext());
        assertEquals(mContext.getApplicationContext(), test.getReporterContext());

        assertThrows(NullPointerException.class, () -> new DummyRtsTest(null));
    }

    @Test
    public void testConfigGetters_nullConfig_returnsDefaults() {
        DummyRtsTest test = new DummyRtsTest(mContext);
        assertNull(test.getConfig());

        assertEquals("default_val", test.getConfigString("missing_key", "default_val"));
        assertEquals(42, test.getConfigInt("missing_key", 42));
        assertTrue(test.getConfigBoolean("missing_key", true));
        assertFalse(test.getConfigBoolean("missing_key", false));
    }

    @Test
    public void testConfigGetters_missingKeys_returnsDefaults() {
        DummyRtsTest test = new DummyRtsTest(mContext);
        Bundle bundle = new Bundle();
        bundle.putString("other_key", "value");
        test.setTestConfig(bundle);

        assertEquals(bundle, test.getConfig());
        assertEquals("default_val", test.getConfigString("missing_key", "default_val"));
        assertEquals(99, test.getConfigInt("missing_key", 99));
        assertTrue(test.getConfigBoolean("missing_key", true));
    }

    @Test
    public void testConfigGetters_validKeys_returnsConfiguredValues() {
        DummyRtsTest test = new DummyRtsTest(mContext);
        Bundle bundle = new Bundle();
        bundle.putString("string_key", "hello_rts");
        bundle.putInt("int_key", 1234);
        bundle.putBoolean("bool_key", true);
        test.setTestConfig(bundle);

        assertEquals("hello_rts", test.getConfigString("string_key", "fallback"));
        assertEquals(1234, test.getConfigInt("int_key", 0));
        assertTrue(test.getConfigBoolean("bool_key", false));
    }

    @Test
    public void testSetAndGetTestInfoManager() {
        DummyRtsTest test = new DummyRtsTest(mContext);
        assertNull(test.getTestInfoManager());

        AudioTestInfoManager manager =
                new AudioTestInfoManager("dummy_test", "unfolded", AudioTestHarness.UNSPECIFIED);
        test.setTestInfoManager(manager);

        assertEquals(manager, test.getTestInfoManager());
    }

    @Test
    public void testSetAndGetReportLog() {
        DummyRtsTest test = new DummyRtsTest(mContext);
        assertNull(test.getReportLog());

        CtsVerifierReportLog reportLog = org.mockito.Mockito.mock(CtsVerifierReportLog.class);
        test.setReportLog(reportLog);

        assertEquals(reportLog, test.getReportLog());
    }

    @Test
    public void testMapRigNameToHarness_nullOrEmpty_returnsUnspecified() {
        assertEquals(AudioTestHarness.UNSPECIFIED, RtsBaseTest.mapRigNameToHarness(null));
        assertEquals(AudioTestHarness.UNSPECIFIED, RtsBaseTest.mapRigNameToHarness(""));
        assertEquals(AudioTestHarness.UNSPECIFIED, RtsBaseTest.mapRigNameToHarness("   "));
    }

    @Test
    public void testMapRigNameToHarness_validName_caseInsensitive() {
        assertEquals(
                AudioTestHarness.AUDIO_RTS_RIG_V1,
                RtsBaseTest.mapRigNameToHarness("AUDIO_RTS_RIG_V1"));
        assertEquals(
                AudioTestHarness.AUDIO_RTS_RIG_V1,
                RtsBaseTest.mapRigNameToHarness("audio_rts_rig_v1"));
        assertEquals(
                AudioTestHarness.AUDIO_RTS_RIG_V1,
                RtsBaseTest.mapRigNameToHarness("AuDiO_rTs_RiG_v1"));
        assertEquals(AudioTestHarness.MANUAL, RtsBaseTest.mapRigNameToHarness("manual"));
        assertEquals(AudioTestHarness.UNSPECIFIED, RtsBaseTest.mapRigNameToHarness("unspecified"));
    }

    @Test
    public void testMapRigNameToHarness_invalidName_throwsException() {
        IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> RtsBaseTest.mapRigNameToHarness("NON_EXISTENT_RIG_NAME"));
        assertTrue(e.getMessage().contains("Unknown rigName: NON_EXISTENT_RIG_NAME"));
    }

    @Test
    public void testWriteArtifact_createsDirAndWritesFile() throws IOException {
        File tempDir = mTemporaryFolder.newFolder("rts_base_test_artifacts");

        DummyRtsTest test = new DummyRtsTest(mContext, tempDir);
        test.setTestInfoManager(
                new AudioTestInfoManager("dummy_test", "unfolded", AudioTestHarness.UNSPECIFIED));

        // Test writing byte array
        byte[] bytes = new byte[] {0x01, 0x02, 0x03, 0x04};
        test.writeArtifact("binary_data.bin", bytes);

        File binaryFile = new File(test.getArtifactDir(test.getTestInfo()), "binary_data.bin");
        assertTrue(binaryFile.exists());
        byte[] readBytes = Files.readAllBytes(binaryFile.toPath());
        assertEquals(4, readBytes.length);
        assertEquals(0x01, readBytes[0]);

        // Test writing String
        test.writeArtifact("text_data.txt", "hello_rts_artifact");
        File textFile = new File(test.getArtifactDir(test.getTestInfo()), "text_data.txt");
        assertTrue(textFile.exists());
        String readText = Files.readString(textFile.toPath());
        assertEquals("hello_rts_artifact", readText);
    }

    @Test
    public void testWriteArtifact_directoryCreationFailure_handlesError() {
        // Point to an invalid root dir path where mkdirs fails
        File invalidRootDir = new File("/proc/non_writable_dir_for_test");
        DummyRtsTest test = new DummyRtsTest(mContext, invalidRootDir);
        test.setTestInfoManager(
                new AudioTestInfoManager("dummy_test", "unfolded", AudioTestHarness.UNSPECIFIED));

        // Should log error without throwing exception
        test.writeArtifact("should_not_crash.txt", "content");
    }

    @Test
    public void testWriteArtifact_fileWriteFailure_handlesIOException() throws IOException {
        File tempDir = mTemporaryFolder.newFolder("rts_base_test_io_err");

        DummyRtsTest test = new DummyRtsTest(mContext, tempDir);
        test.setTestInfoManager(
                new AudioTestInfoManager("dummy_test", "unfolded", AudioTestHarness.UNSPECIFIED));

        // Pass an invalid filename (e.g. contains invalid dir path as filename)
        test.writeArtifact("invalid_sub_dir/non_existent/file.txt", "content");
    }

    @Test
    public void testStatusReporting_markAsPassedAndFailed() {
        DummyRtsTest test = new DummyRtsTest(mContext);
        AudioTestInfoManager manager =
                new AudioTestInfoManager("dummy_test", "unfolded", AudioTestHarness.UNSPECIFIED);
        test.setTestInfoManager(manager);

        assertEquals(TestStatus.TEST_STATUS_UNSPECIFIED, test.getTestInfo().getTestStatus());

        test.markAsPassed("test passed details");
        assertEquals(TestStatus.TEST_STATUS_PASSED, test.getTestInfo().getTestStatus());
        assertEquals("test passed details", test.getTestInfo().getTestDetail());

        DummyRtsTest failedTest = new DummyRtsTest(mContext);
        AudioTestInfoManager failedManager =
                new AudioTestInfoManager(
                        "dummy_test_failed", "unfolded", AudioTestHarness.UNSPECIFIED);
        failedTest.setTestInfoManager(failedManager);

        failedTest.markAsFailed("test failed details");
        assertEquals(TestStatus.TEST_STATUS_FAILED, failedTest.getTestInfo().getTestStatus());
        assertEquals("test failed details", failedTest.getTestInfo().getTestDetail());
    }

    @Test
    public void testCompileMetricsRecord_defaultImplementation() {
        DummyRtsTest test = new DummyRtsTest(mContext);
        AudioTestInfoManager manager =
                new AudioTestInfoManager("dummy_test", "unfolded", AudioTestHarness.UNSPECIFIED);
        test.setTestInfoManager(manager);

        // Before run, hasRun() is false so union case is not populated
        AudioMetricsRecord record = test.compileMetricsRecord();
        assertNotNull(record);
        assertEquals("dummy_test", record.getTestInfo().getTestName());

        // After markAsPassed, hasRun() is true
        test.markAsPassed("success");
        AudioMetricsRecord recordFinished = test.compileMetricsRecord();
        assertNotNull(recordFinished);
        assertEquals(
                AudioMetricsRecord.MetricsRecordCase.AUDIO_WORKLOAD_TEST,
                recordFinished.getMetricsRecordCase());
    }

    @Test
    public void testOnTestCleanup_defaultNoOp() {
        DummyRtsTest test = new DummyRtsTest(mContext);
        assertFalse(test.isCleanupExecuted());

        test.onTestCleanup();
        assertTrue(test.isCleanupExecuted());
    }
}
