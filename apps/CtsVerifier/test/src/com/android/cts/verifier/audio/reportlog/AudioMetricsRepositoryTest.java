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

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.cts.verifier.CtsVerifierReportLog;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioFrequencyUnprocessed;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioLoopbackLatencyActivity;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMixdownTestPhase;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMultiChannelMixdown;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.SkipReason;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioWorkloadTest;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.DataPath;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.DataPathList;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.FrequencyBand;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.FrequencyPath;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TapToToneLatency;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.TestStatus;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class AudioMetricsRepositoryTest {

    @Test
    public void testAudioMetricsRecordSerialization_flawlessOneofUnwrap() throws Exception {
        AudioTestInfo testInfo =
                AudioTestInfo.newBuilder()
                        .setTestName("audio_workload_test")
                        .setDisplayMode("unfolded")
                        .setTestHarness(AudioTestHarness.MANUAL)
                        .setTestStatus(TestStatus.TEST_STATUS_FAILED_NOT_YET_MANDATED)
                        .setSkipReason(SkipReason.BELOW_REQUIRED_MPC)
                        .setTestDetail("Max voices reached: 55")
                        .build();

        AudioWorkloadTest workloadTest =
                AudioWorkloadTest.newBuilder()
                        .setTargetDurationMs(3000)
                        .setNumBursts(2)
                        .setNumVoices(1)
                        .setMediaPerformanceClass(33)
                        .setAlternateNumVoices(55)
                        .setFinalXrunCount(4)
                        .setTestDurationMs(3001)
                        .build();

        AudioMetricsRecord record =
                AudioMetricsRecord.newBuilder()
                        .setTestInfo(testInfo)
                        .setAudioWorkloadTest(workloadTest)
                        .build();

        JSONObject json = AudioMetricsRepository.protoToJsonObject(record);

        assertNotNull(json);

        // 1. Verify TestInfo block
        JSONObject infoJson = json.getJSONObject("test_info");
        assertEquals("audio_workload_test", infoJson.getString("test_name"));
        assertEquals("unfolded", infoJson.getString("display_mode"));
        assertEquals("MANUAL", infoJson.getString("test_harness"));
        assertEquals("TEST_STATUS_FAILED_NOT_YET_MANDATED", infoJson.getString("test_status"));
        assertEquals("BELOW_REQUIRED_MPC", infoJson.getString("skip_reason"));
        assertEquals("Max voices reached: 55", infoJson.getString("test_detail"));

        // 2. Verify Oneof Workload block
        JSONObject workloadJson = json.getJSONObject("audio_workload_test");
        assertEquals(3000, workloadJson.getInt("target_duration_ms"));
        assertEquals(2, workloadJson.getInt("num_bursts"));
        assertEquals(1, workloadJson.getInt("num_voices"));
        assertEquals(33, workloadJson.getInt("media_performance_class"));
        assertEquals(55, workloadJson.getInt("alternate_num_voices"));
        assertEquals(4, workloadJson.getInt("final_xrun_count"));
        assertEquals(3001, workloadJson.getInt("test_duration_ms"));
    }

    @Test
    public void testAudioMetricsRecordSerialization_subclassEnumAndExtremeTypes() throws Exception {
        AudioTestInfo testInfo =
                AudioTestInfo.newBuilder()
                        .setTestName("tap_to_tone_latency")
                        .setDisplayMode("folded")
                        .setTestHarness(AudioTestHarness.AUDIO_RTS_RIG_V1)
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .build();

        TapToToneLatency tapToTone =
                TapToToneLatency.newBuilder()
                        .setLatencyMin0(12.5f)
                        .setLatencyMax0(45.2f)
                        .setLatencyAve0(22.1f)
                        .setLatencyNumMeasurements0(500)
                        .setStatus(TestStatus.TEST_STATUS_PASSED) // <-- ENUM INSIDE SUBCLASS PROTO!
                        .build();

        AudioMetricsRecord record =
                AudioMetricsRecord.newBuilder()
                        .setTestInfo(testInfo)
                        .setTapToToneLatency(tapToTone)
                        .build();

        JSONObject json = AudioMetricsRepository.protoToJsonObject(record);
        assertNotNull(json);

        JSONObject infoJson = json.getJSONObject("test_info");
        assertEquals("tap_to_tone_latency", infoJson.getString("test_name"));
        assertEquals("folded", infoJson.getString("display_mode"));
        assertEquals("AUDIO_RTS_RIG_V1", infoJson.getString("test_harness"));
        assertEquals("TEST_STATUS_PASSED", infoJson.getString("test_status"));

        JSONObject tapJson = json.getJSONObject("tap_to_tone_latency");
        assertEquals(12.5, tapJson.getDouble("latency_min_0"), 0.001);
        assertEquals(45.2, tapJson.getDouble("latency_max_0"), 0.001);
        assertEquals(22.1, tapJson.getDouble("latency_ave_0"), 0.001);
        assertEquals(500, tapJson.getInt("latency_num_measurements_0"));
        assertEquals("TEST_STATUS_PASSED", tapJson.getString("status")); // <-- PERFECT STRING ENUM!
    }

    @Test
    public void testAudioMetricsRecordSerialization_loopbackPrimitivesAndStrings()
            throws Exception {
        AudioTestInfo testInfo =
                AudioTestInfo.newBuilder()
                        .setTestName("audio_loopback_latency")
                        .setDisplayMode("unfolded")
                        .setTestHarness(AudioTestHarness.MANUAL)
                        .setTestStatus(TestStatus.TEST_STATUS_FAILED)
                        .build();

        AudioLoopbackLatencyActivity loopback =
                AudioLoopbackLatencyActivity.newBuilder()
                        .setLatency(18.4f)
                        .setConfidence(0.92f)
                        .setSampleRate(48000)
                        .setIsLowLatency(true)
                        .setIsProAudio(false)
                        .setInputPeripheral("USB Microphone")
                        .setOutputPeripheral("USB Headset")
                        .build();

        AudioMetricsRecord record =
                AudioMetricsRecord.newBuilder()
                        .setTestInfo(testInfo)
                        .setAudioLoopbackLatencyActivity(loopback)
                        .build();

        JSONObject json = AudioMetricsRepository.protoToJsonObject(record);
        assertNotNull(json);

        JSONObject loopJson = json.getJSONObject("audio_loopback_latency_activity");
        assertEquals(18.4, loopJson.getDouble("latency"), 0.001);
        assertEquals(0.92, loopJson.getDouble("confidence"), 0.001);
        assertEquals(48000, loopJson.getInt("sample_rate"));
        assertTrue(loopJson.getBoolean("is_low_latency"));
        assertEquals(false, loopJson.getBoolean("is_pro_audio"));
        assertEquals("USB Microphone", loopJson.getString("input_peripheral"));
        assertEquals("USB Headset", loopJson.getString("output_peripheral"));
    }

    @Test
    public void testAudioMetricsRecordSerialization_emptyRecord() throws Exception {
        AudioMetricsRecord record = AudioMetricsRecord.newBuilder().build();
        JSONObject json = AudioMetricsRepository.protoToJsonObject(record);
        assertNotNull(json);
        assertTrue(json.length() == 0 || json.has("test_info"));
    }

    @Test
    public void testAudioMetricsRecordSerialization_repeatedDataPathsWithEnumsAndFloats()
            throws Exception {
        AudioTestInfo testInfo =
                AudioTestInfo.newBuilder()
                        .setTestName("audio_datapaths_usb_interface")
                        .setDisplayMode("unfolded")
                        .setTestHarness(AudioTestHarness.MANUAL)
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .build();

        DataPath path1 =
                DataPath.newBuilder()
                        .setTestApi(0)
                        .setTestStep(1)
                        .setTestDescription("(0) Dev:2:L Dev:2-Legacy:None")
                        .setOutDeviceName("USB_DEVICE")
                        .setOutDeviceType(11)
                        .setOutDeviceRate(48000)
                        .setOutDeviceChans(2)
                        .setInDeviceName("USB_DEVICE")
                        .setInDeviceType(11)
                        .setInDeviceRate(48000)
                        .setInDeviceChans(2)
                        .setInPreset(0)
                        .setMagnitude(0.55869704f)
                        .setMaxMagnitude(0.5587834f)
                        .setPhase(-1.2173495f)
                        .setPhaseJitter(0.0059454385f)
                        .setCriteriaMagnitude(0.005f)
                        .setCriteriaJitter(0.1f)
                        .build();

        DataPath path2 =
                DataPath.newBuilder()
                        .setTestApi(1)
                        .setTestStep(2)
                        .setTestDescription("Extreme edge case path")
                        .setMagnitude(-0.0001f)
                        .setMaxMagnitude(999.999f)
                        .setPhase(3.14159f)
                        .build();

        DataPathList dataPathList =
                DataPathList.newBuilder()
                        .setStatus(TestStatus.TEST_STATUS_PASSED)
                        .addDataPaths(path1)
                        .addDataPaths(path2)
                        .build();

        AudioMetricsRecord record =
                AudioMetricsRecord.newBuilder()
                        .setTestInfo(testInfo)
                        .setDataPathsUsbInterface(dataPathList)
                        .build();

        JSONObject json = AudioMetricsRepository.protoToJsonObject(record);
        assertNotNull(json);

        JSONObject listJson = json.getJSONObject("data_paths_usb_interface");
        assertEquals("TEST_STATUS_PASSED", listJson.getString("status"));

        org.json.JSONArray pathsObj = listJson.getJSONArray("data_paths");
        assertEquals(2, pathsObj.length());

        JSONObject p1 = pathsObj.getJSONObject(0);
        assertEquals(0, p1.getInt("test_api"));
        assertEquals("(0) Dev:2:L Dev:2-Legacy:None", p1.getString("test_description"));
        assertEquals(0.55869704, p1.getDouble("magnitude"), 0.000001);
        assertEquals(-1.2173495, p1.getDouble("phase"), 0.000001);
        assertEquals(0.005, p1.getDouble("criteria_magnitude"), 0.000001);

        JSONObject p2 = pathsObj.getJSONObject(1);
        assertEquals(1, p2.getInt("test_api"));
        assertEquals(-0.0001, p2.getDouble("magnitude"), 0.000001);
        assertEquals(999.999, p2.getDouble("max_magnitude"), 0.001);
    }

    @Test
    public void testAudioMetricsRecordSerialization_repeatedMixdownPhasesWithBooleans()
            throws Exception {
        AudioTestInfo testInfo =
                AudioTestInfo.newBuilder()
                        .setTestName("audio_multi_channel_mixdown")
                        .setDisplayMode("folded")
                        .setTestHarness(AudioTestHarness.MANUAL)
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .build();

        AudioMixdownTestPhase phase1 =
                AudioMixdownTestPhase.newBuilder()
                        .setPhaseIndex(0)
                        .setDescription("FL Mixdown")
                        .setOutputMask(1)
                        .setOutputChannel(1)
                        .setPassTest(true)
                        .setLeftMagnitude(0.992f)
                        .setRightMagnitude(0.001f)
                        .setLeftJitter(0.002f)
                        .setRightJitter(0.045f)
                        .build();

        AudioMixdownTestPhase phase2 =
                AudioMixdownTestPhase.newBuilder()
                        .setPhaseIndex(1)
                        .setDescription("FC Mixdown")
                        .setOutputMask(4)
                        .setOutputChannel(3)
                        .setPassTest(false)
                        .setLeftMagnitude(0.512f)
                        .setRightMagnitude(0.511f)
                        .setLeftJitter(0.102f)
                        .setRightJitter(0.105f)
                        .build();

        AudioMultiChannelMixdown mixdown =
                AudioMultiChannelMixdown.newBuilder()
                        .setSpeakermicRun(true)
                        .setAnalogjackRun(false)
                        .setUsbinterfaceRun(true)
                        .setUsbheadsetRun(false)
                        .addTestPhases(phase1)
                        .addTestPhases(phase2)
                        .build();

        AudioMetricsRecord record =
                AudioMetricsRecord.newBuilder()
                        .setTestInfo(testInfo)
                        .setAudioMultiChannelMixdown(mixdown)
                        .build();

        JSONObject json = AudioMetricsRepository.protoToJsonObject(record);
        assertNotNull(json);

        JSONObject mixJson = json.getJSONObject("audio_multi_channel_mixdown");
        assertTrue(mixJson.getBoolean("speakermic_run"));
        assertEquals(false, mixJson.getBoolean("analogjack_run"));
        assertTrue(mixJson.getBoolean("usbinterface_run"));
        assertEquals(false, mixJson.getBoolean("usbheadset_run"));

        org.json.JSONArray phases = mixJson.getJSONArray("test_phases");
        assertEquals(2, phases.length());

        JSONObject ph1 = phases.getJSONObject(0);
        assertEquals("FL Mixdown", ph1.getString("description"));
        assertTrue(ph1.getBoolean("pass_test"));
        assertEquals(0.992, ph1.getDouble("left_magnitude"), 0.001);

        JSONObject ph2 = phases.getJSONObject(1);
        assertEquals("FC Mixdown", ph2.getString("description"));
        assertEquals(false, ph2.getBoolean("pass_test"));
        assertEquals(0.511, ph2.getDouble("right_magnitude"), 0.001);
    }

    @Test
    public void testAudioMetricsRecordSerialization_deeplyNestedFrequencyBandsAndFloatArrays()
            throws Exception {
        AudioTestInfo testInfo =
                AudioTestInfo.newBuilder()
                        .setTestName("audio_frequency_unprocessed")
                        .setDisplayMode("unfolded")
                        .setTestHarness(AudioTestHarness.MANUAL)
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .build();

        FrequencyBand band1 =
                FrequencyBand.newBuilder()
                        .setLevel(-12.5f)
                        .setPointsInBound(45)
                        .setPointsTotal(50)
                        .build();
        FrequencyBand band2 =
                FrequencyBand.newBuilder()
                        .setLevel(-6.2f)
                        .setPointsInBound(49)
                        .setPointsTotal(50)
                        .build();

        FrequencyPath tonePath =
                FrequencyPath.newBuilder()
                        .addBands(band1)
                        .addBands(band2)
                        .addMagnitudeSpectrumLog(-45.1f)
                        .addMagnitudeSpectrumLog(-30.2f)
                        .addMagnitudeSpectrumLog(-15.3f)
                        .build();

        AudioFrequencyUnprocessed unprocessed =
                AudioFrequencyUnprocessed.newBuilder()
                        .setUserReportedRefMic(true)
                        .setSupportsUnprocessed(true)
                        .setToneResponse(tonePath)
                        .build();

        AudioMetricsRecord record =
                AudioMetricsRecord.newBuilder()
                        .setTestInfo(testInfo)
                        .setAudioFrequencyUnprocessed(unprocessed)
                        .build();

        JSONObject json = AudioMetricsRepository.protoToJsonObject(record);
        assertNotNull(json);

        JSONObject unpJson = json.getJSONObject("audio_frequency_unprocessed");
        assertTrue(unpJson.getBoolean("user_reported_ref_mic"));
        assertTrue(unpJson.getBoolean("supports_unprocessed"));

        JSONObject toneJson = unpJson.getJSONObject("tone_response");

        org.json.JSONArray bandsArr = toneJson.getJSONArray("bands");
        assertEquals(2, bandsArr.length());
        assertEquals(-12.5, bandsArr.getJSONObject(0).getDouble("level"), 0.001);
        assertEquals(45, bandsArr.getJSONObject(0).getInt("points_in_bound"));

        org.json.JSONArray magArr = toneJson.getJSONArray("magnitude_spectrum_log");
        assertEquals(3, magArr.length());
        assertEquals(-45.1, magArr.getDouble(0), 0.001);
        assertEquals(-30.2, magArr.getDouble(1), 0.001);
        assertEquals(-15.3, magArr.getDouble(2), 0.001);
    }

    @Test
    public void testAudioMetricsRecordSerialization_testInfoOnlyWithRecordNotSet()
            throws Exception {
        AudioTestInfo testInfo =
                AudioTestInfo.newBuilder()
                        .setTestName("audio_data_paths_usb_multichannel")
                        .setDisplayMode("folded")
                        .setTestHarness(AudioTestHarness.UNSPECIFIED)
                        .setTestStatus(TestStatus.TEST_STATUS_NOT_RUN)
                        .setSkipReason(SkipReason.MULTICHANNEL_UNSUPPORTED)
                        .setTestDetail("Test not run: USB multichannel device unavailable.")
                        .build();

        AudioMetricsRecord record =
                AudioMetricsRecord.newBuilder()
                        .setTestInfo(testInfo)
                        // WE PURPOSEFULLY DO NOT SET ANY ONEOF FIELD!
                        .build();

        assertEquals(
                AudioMetricsRecord.MetricsRecordCase.METRICSRECORD_NOT_SET,
                record.getMetricsRecordCase());

        JSONObject json = AudioMetricsRepository.protoToJsonObject(record);
        assertNotNull(json);
        assertEquals(1, json.length()); // Exactly 1 top-level key: test_info!
        assertTrue(json.has("test_info"));

        JSONObject infoJson = json.getJSONObject("test_info");
        assertEquals("audio_data_paths_usb_multichannel", infoJson.getString("test_name"));
        assertEquals("folded", infoJson.getString("display_mode"));
        assertEquals("UNSPECIFIED", infoJson.getString("test_harness"));
        assertEquals("TEST_STATUS_NOT_RUN", infoJson.getString("test_status"));
        assertEquals("MULTICHANNEL_UNSUPPORTED", infoJson.getString("skip_reason"));
        assertEquals(
                "Test not run: USB multichannel device unavailable.",
                infoJson.getString("test_detail"));
    }

    private static class FakeReportLog extends CtsVerifierReportLog {
        JSONArray lastSubmittedValues = null;
        boolean submitCalled = false;
        JSONObject existingStreamJson = null;

        FakeReportLog() {
            super("fake_manifest", "fake_stream");
        }

        FakeReportLog(JSONObject existingStream) {
            super("fake_manifest", "fake_stream");
            this.existingStreamJson = existingStream;
        }

        @Override
        public JSONObject getReportLogForStream() {
            if (existingStreamJson != null) {
                return existingStreamJson;
            }
            return super.getReportLogForStream();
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
        }
    }

    @Test
    public void testSingleSubmit_delegatesToBatchSubmit() throws Exception {
        AudioTestInfo info =
                AudioTestInfo.newBuilder()
                        .setTestName("single_test")
                        .setDisplayMode("unfolded")
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .build();
        AudioMetricsRecord record = AudioMetricsRecord.newBuilder().setTestInfo(info).build();

        FakeReportLog reportLog = new FakeReportLog();
        AudioMetricsRepository.submit(reportLog, record);

        assertTrue(reportLog.submitCalled);
        assertNotNull(reportLog.lastSubmittedValues);
        assertEquals(1, reportLog.lastSubmittedValues.length());
        JSONObject obj = reportLog.lastSubmittedValues.getJSONObject(0);
        assertEquals("single_test", obj.getJSONObject("test_info").getString("test_name"));
    }

    @Test
    public void testSubmit_deduplicatesSameTestNameDisplayModeHarness() throws Exception {
        AudioTestInfo infoInitial =
                AudioTestInfo.newBuilder()
                        .setTestName("dedup_test")
                        .setDisplayMode("unfolded")
                        .setTestHarness(AudioTestHarness.MANUAL)
                        .setTestStatus(TestStatus.TEST_STATUS_FAILED)
                        .build();
        AudioMetricsRecord recordInitial =
                AudioMetricsRecord.newBuilder().setTestInfo(infoInitial).build();

        AudioTestInfo infoUpdated =
                AudioTestInfo.newBuilder()
                        .setTestName("dedup_test")
                        .setDisplayMode("unfolded")
                        .setTestHarness(AudioTestHarness.MANUAL)
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .build();
        AudioMetricsRecord recordUpdated =
                AudioMetricsRecord.newBuilder().setTestInfo(infoUpdated).build();

        FakeReportLog reportLog = new FakeReportLog();
        AudioMetricsRepository.submit(reportLog, List.of(recordInitial, recordUpdated));

        assertTrue(reportLog.submitCalled);
        assertNotNull(reportLog.lastSubmittedValues);
        assertEquals(1, reportLog.lastSubmittedValues.length());

        JSONObject infoObj =
                reportLog.lastSubmittedValues.getJSONObject(0).getJSONObject("test_info");
        assertEquals("dedup_test", infoObj.getString("test_name"));
        assertEquals("TEST_STATUS_PASSED", infoObj.getString("test_status"));
    }

    @Test
    public void testSubmit_mergesWithExistingMetricsFromReportLog() throws Exception {
        JSONObject existingInfo = new JSONObject();
        existingInfo.put("test_name", "existing_test");
        existingInfo.put("display_mode", "unfolded");
        existingInfo.put("test_harness", "UNSPECIFIED");

        JSONObject existingMetric = new JSONObject();
        existingMetric.put("test_info", existingInfo);

        JSONArray existingArray = new JSONArray();
        existingArray.put(existingMetric);

        JSONObject existingStream = new JSONObject();
        existingStream.put("audio_metrics_records", existingArray);

        FakeReportLog reportLog = new FakeReportLog(existingStream);

        AudioTestInfo infoNew =
                AudioTestInfo.newBuilder()
                        .setTestName("new_test")
                        .setDisplayMode("folded")
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .build();
        AudioMetricsRecord recordNew =
                AudioMetricsRecord.newBuilder().setTestInfo(infoNew).build();

        AudioMetricsRepository.submit(reportLog, recordNew);

        assertTrue(reportLog.submitCalled);
        assertNotNull(reportLog.lastSubmittedValues);
        assertEquals(2, reportLog.lastSubmittedValues.length());

        boolean foundExisting = false;
        boolean foundNew = false;
        for (int i = 0; i < reportLog.lastSubmittedValues.length(); i++) {
            String name =
                    reportLog
                            .lastSubmittedValues
                            .getJSONObject(i)
                            .getJSONObject("test_info")
                            .getString("test_name");
            if ("existing_test".equals(name)) {
                foundExisting = true;
            } else if ("new_test".equals(name)) {
                foundNew = true;
            }
        }
        assertTrue(foundExisting);
        assertTrue(foundNew);
    }

    @Test
    public void testBatchSubmit_multipleRecords_submitsAllRecords() throws Exception {
        AudioTestInfo info1 =
                AudioTestInfo.newBuilder()
                        .setTestName("test_one")
                        .setDisplayMode("unfolded")
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .build();
        AudioMetricsRecord record1 = AudioMetricsRecord.newBuilder().setTestInfo(info1).build();

        AudioTestInfo info2 =
                AudioTestInfo.newBuilder()
                        .setTestName("test_two")
                        .setDisplayMode("folded")
                        .setTestStatus(TestStatus.TEST_STATUS_FAILED)
                        .build();
        AudioMetricsRecord record2 = AudioMetricsRecord.newBuilder().setTestInfo(info2).build();

        FakeReportLog reportLog = new FakeReportLog();
        AudioMetricsRepository.submit(reportLog, List.of(record1, record2));

        assertTrue(reportLog.submitCalled);
        assertNotNull(reportLog.lastSubmittedValues);
        assertEquals(2, reportLog.lastSubmittedValues.length());

        boolean foundTestOne = false;
        boolean foundTestTwo = false;
        for (int i = 0; i < reportLog.lastSubmittedValues.length(); i++) {
            JSONObject info = reportLog.lastSubmittedValues.getJSONObject(i).getJSONObject("test_info");
            String testName = info.getString("test_name");
            if ("test_one".equals(testName)) {
                foundTestOne = true;
            } else if ("test_two".equals(testName)) {
                foundTestTwo = true;
            }
        }
        assertTrue(foundTestOne);
        assertTrue(foundTestTwo);
    }

    @Test
    public void testSingleSubmit_nullRecord_throwsNullPointerException() {
        FakeReportLog reportLog = new FakeReportLog();
        assertThrows(
                NullPointerException.class,
                () -> AudioMetricsRepository.submit(reportLog, (AudioMetricsRecord) null));
    }

    @Test
    public void testBatchSubmit_nullRecords_throwsNullPointerException() {
        FakeReportLog reportLog = new FakeReportLog();
        assertThrows(
                NullPointerException.class,
                () -> AudioMetricsRepository.submit(reportLog, (List<AudioMetricsRecord>) null));
    }

    @Test
    public void testBatchSubmit_listWithNullElements_safelySkipsNullElements() throws Exception {
        AudioTestInfo info =
                AudioTestInfo.newBuilder()
                        .setTestName("valid_test")
                        .setDisplayMode("unfolded")
                        .setTestStatus(TestStatus.TEST_STATUS_PASSED)
                        .build();
        AudioMetricsRecord record = AudioMetricsRecord.newBuilder().setTestInfo(info).build();

        List<AudioMetricsRecord> recordsWithNull = new ArrayList<>();
        recordsWithNull.add(null);
        recordsWithNull.add(record);
        recordsWithNull.add(null);

        FakeReportLog reportLog = new FakeReportLog();
        AudioMetricsRepository.submit(reportLog, recordsWithNull);

        assertTrue(reportLog.submitCalled);
        assertNotNull(reportLog.lastSubmittedValues);
        assertEquals(1, reportLog.lastSubmittedValues.length());
        JSONObject obj = reportLog.lastSubmittedValues.getJSONObject(0);
        assertEquals("valid_test", obj.getJSONObject("test_info").getString("test_name"));
    }

    @Test
    public void testBatchSubmit_emptyList_doesNothing() {
        FakeReportLog reportLog = new FakeReportLog();
        AudioMetricsRepository.submit(reportLog, List.of());
        assertFalse(reportLog.submitCalled);
    }
}
