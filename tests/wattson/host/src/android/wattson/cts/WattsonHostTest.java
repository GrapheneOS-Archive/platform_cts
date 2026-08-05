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
package android.wattson.cts;

import com.android.compatibility.common.tradefed.build.CompatibilityBuildHelper;
import com.android.tradefed.config.Option;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.log.LogUtil.CLog;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner.TestMetrics;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.CommandResult;
import com.android.tradefed.util.CommandStatus;
import com.android.tradefed.util.RunUtil;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RunWith(DeviceJUnit4ClassRunner.class)
public class WattsonHostTest extends BaseHostJUnit4Test {
    protected static final int MAX_MARKER_POLLING_TIME_S = 2;
    protected static final int STOP_MARKER_WAIT_TIME_MS= 500;
    protected static final int TRACE_PROCESSOR_TIMEOUT_MS = 1000 * 120;
    protected static final int MAX_MARKERS_TIME_DELTA_NS = (int) 0.5e9;
    protected static final String WATTSON_PERFETTO_CFG_FILE = "wattson.cfg";
    protected static final String PERF_EVENT_TEMPLATE_FILE = "perf_event.template";
    protected static final String TRACE_PROCESSOR_NAME = "trace_processor_shell";

    protected static final String REMOTE_TRACE_DIR = "/data/misc/perfetto-traces";
    protected static final String REMOTE_TRACE_PATH = REMOTE_TRACE_DIR + "/trace";
    protected static final String DYNAMIC_CONFIG_DIR = "/data/misc/perfetto-configs";
    protected static final String DYNAMIC_CONFIG_PATH = DYNAMIC_CONFIG_DIR + "/wattson_dynamic.cfg";

    protected static final List<String> DSU_EVENTS = Arrays.asList("l3d_cache", "bus_access");

    protected String mTraceProcessorPath;
    protected String mBaseConfig;
    protected String mPerfTemplate;
    protected ITestDevice mDevice;

    @Option(name = "iterations", description = "Number of iterations to run the workload.")
    private int mIterations = 3;

    @Option(name = "test-time", description = "Time in seconds to run the workload per iteration.")
    private int mTestTimeS = 3;

    @Option(name = "start-delay", description = "Time in seconds to delay the start of the Wattson markers. Useful if need to wait for device to settle")
    private int mStartDelayS = 0;

    @Rule public TestMetrics mMetrics = new TestMetrics();

    @Before
    public void setUp() throws Exception {
        mDevice = getDevice();

        mTraceProcessorPath = findTestFile(TRACE_PROCESSOR_NAME).getAbsolutePath();

        // Load templates once
        mBaseConfig = new String(Files.readAllBytes(findTestFile(WATTSON_PERFETTO_CFG_FILE).toPath()));
        mPerfTemplate = new String(Files.readAllBytes(findTestFile(PERF_EVENT_TEMPLATE_FILE).toPath()));

        // setup to get device out of setup stage and to homescreen
        mDevice.executeShellV2Command("input keyevent KEYCODE_WAKEUP && input keyevent KEYCODE_MENU");

        // clear caches and disable memory compaction
        mDevice.executeShellV2Command(
                "echo 3 > /proc/sys/vm/drop_caches && " +
                "echo 1 > /proc/sys/vm/compact_memory && " +
                "echo 0 > /proc/sys/vm/compaction_proactiveness"
        );

        // setup tracing
        mDevice.executeShellV2Command("killall -w perfetto >/dev/null 2>&1");
    }

    @After
    public void tearDown() throws Exception {
        mDevice.executeShellV2Command("echo 0 >/sys/kernel/tracing/tracing_on");
        mDevice.executeShellV2Command("rm -f " + DYNAMIC_CONFIG_PATH);
    }

    protected void errorCheck(CommandResult res, String message) throws Exception {
        Assert.assertTrue(message + "\nStatus: " + res.getStatus()
                                  + "\nStdout: " + res.getStdout()
                                  + "\nStderr: " + res.getStderr(),
                res.getStatus() == CommandStatus.SUCCESS);
    }

    protected File findTestFile(String name) {
        try {
            return (new CompatibilityBuildHelper(getBuild())).getTestFile(name);
        } catch (FileNotFoundException e) {
            throw new AssertionError("Missing test file: " + name, e);
        }
    }

    protected String getDsuDevicePath() throws Exception {
        CommandResult res = mDevice.executeShellV2Command("ls -d /sys/bus/event_source/devices/*dsu* 2>/dev/null");
        if (res.getStatus() != CommandStatus.SUCCESS || res.getStdout().trim().isEmpty()) {
            return null;
        }
        return res.getStdout().trim().split("\\s+")[0];
    }

    protected int parseFirstCpu(String cpumask) {
        Pattern pattern = Pattern.compile("^(\\d+)");
        Matcher matcher = pattern.matcher(cpumask.trim());
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }
        return 0;
    }

    protected int parseHex(String hexString) {
        Pattern pattern = Pattern.compile("0x([0-9a-fA-F]+)");
        Matcher matcher = pattern.matcher(hexString.trim());
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1), 16);
        }
        return Integer.parseInt(hexString.trim(), 16);
    }

    protected void startTrace() throws Exception {
        StringBuilder fullConfig = new StringBuilder(mBaseConfig);

        String dsuPath = getDsuDevicePath();
        if (dsuPath != null) {
            CLog.i("DSU device found at %s. Including DSU events in trace.", dsuPath);
            String dsuName = dsuPath.substring(dsuPath.lastIndexOf('/') + 1);
            int targetCpu = parseFirstCpu(mDevice.executeShellV2Command("cat " + dsuPath + "/cpumask").getStdout());
            String typeStr = mDevice.executeShellV2Command("cat " + dsuPath + "/type").getStdout().trim();

            if (!typeStr.isEmpty()) {
                try {
                    int typeDec = Integer.parseInt(typeStr);

                    for (String event : DSU_EVENTS) {
                        String eventVal = mDevice.executeShellV2Command("cat " + dsuPath + "/events/" + event).getStdout().trim();
                        if (eventVal.isEmpty()) {
                            continue;
                        }
                        try {
                            int configDec = parseHex(eventVal);
                            String eventName = dsuName + "-" + event;

                            fullConfig.append("\n");
                            fullConfig.append(String.format(mPerfTemplate, targetCpu, typeDec, configDec, eventName));
                        } catch (NumberFormatException e) {
                            CLog.w("Failed to parse DSU event config: %s", eventVal);
                        }
                    }
                } catch (NumberFormatException e) {
                    CLog.i("DSU type not a number: %s. Skipping DSU events.", typeStr);
                }
            } else {
                CLog.i("DSU type empty or not found. Skipping DSU events.");
            }
        } else {
            CLog.i("DSU device not found on this hardware. Skipping DSU events.");
        }

        mDevice.pushString(fullConfig.toString(), DYNAMIC_CONFIG_PATH);

        errorCheck(
                mDevice.executeShellV2Command(
                        "perfetto --txt -c " + DYNAMIC_CONFIG_PATH + " --background-wait"
                                + " -o " + REMOTE_TRACE_PATH + " > /dev/null"
                ),
                "Failed to start Perfetto log collection"
        );
    }

    protected String pullTrace(String testName, int iteration) throws Exception {
        mDevice.executeShellV2Command("killall -w perfetto");
        File traceHostFile = mDevice.pullFile(REMOTE_TRACE_PATH);
        Assert.assertNotNull("Unable to pull trace file from device", traceHostFile);

        // Rename to have an identifiable and unique filename
        String uniqueRemoteName = String.format("%s/%s_iter%d.perfetto-trace",
                REMOTE_TRACE_DIR, testName, iteration);
        mDevice.executeShellV2Command(String.format("mv %s %s", REMOTE_TRACE_PATH, uniqueRemoteName));

        // Add metric for PerfettoPullerMetricCollector to pick up
        mMetrics.addTestMetric("perfetto_file_path_" + iteration, uniqueRemoteName);

        return traceHostFile.getPath();
    }

    protected String runWattson(String traceHostPath) throws Exception {
        CommandResult res = new RunUtil().runTimedCmd(
                TRACE_PROCESSOR_TIMEOUT_MS,
                mTraceProcessorPath,
                traceHostPath,
                "--run-metrics",
                "wattson_markers_rails",
                "--metrics-output=json"
        );
        errorCheck(res, "Failure getting Wattson power per rail");

        return res.getStdout();
    }

    protected void logResults(List<JSONObject> outputs, String testNameId) {
        Map<String, Float> rawEnergyMap = new HashMap<>();
        List<String> policyKeys = new ArrayList<>();
        for (JSONObject output : outputs) {
            try {
                JSONObject cpuSubsystem = output.getJSONObject("wattson_markers_rails")
                        .getJSONArray("period_info").getJSONObject(0).getJSONObject("cpu_subsystem");

                rawEnergyMap.merge("total", (float) cpuSubsystem.getDouble("estimated_mws"), Float::sum);

                for (Iterator<String> it = cpuSubsystem.keys(); it.hasNext(); ) {
                    String key = it.next();
                    if (key.matches("(policy|dsu_scu).*")) {
                        float policyMws = (float) cpuSubsystem.getJSONObject(key).getDouble("estimated_mws");
                        rawEnergyMap.merge(key, policyMws, Float::sum);
                        if (key.matches("policy\\d+")) {
                            if (!policyKeys.contains(key)) {
                                policyKeys.add(key);
                            }
                        }
                    }
                }
            } catch (JSONException e) {
                throw new AssertionError("Unable to index JSON: " + e.getMessage() + output.toString());
            }
        }

        if (rawEnergyMap.getOrDefault("total", 0.0f) <= 0.0f) {
            CLog.i("Wattson not supported on this device. Power metrics will not be logged.");
            return;
        }

        // Sort policy keys numerically by CPU ID suffix (Little -> Mid -> Big)
        // Compare the numeric suffix of the policy keys (e.g. policy0 -> 0, policy4 -> 4)
        policyKeys.sort((p1, p2) -> Integer.compare(
                Integer.parseInt(p1.substring(6)),
                Integer.parseInt(p2.substring(6))
        ));

        // Map sorted policies to little, mid, big clusters
        float littleMws = 0.0f;
        float midMws = 0.0f;
        float bigMws = 0.0f;

        int n = policyKeys.size();
        if (n == 1) {
            littleMws = rawEnergyMap.getOrDefault(policyKeys.get(0), 0.0f);
        } else if (n >= 2) {
            littleMws = rawEnergyMap.getOrDefault(policyKeys.get(0), 0.0f);
            bigMws = rawEnergyMap.getOrDefault(policyKeys.get(n - 1), 0.0f);
            for (int i = 1; i < n - 1; i++) {
                midMws += rawEnergyMap.getOrDefault(policyKeys.get(i), 0.0f);
            }
        }

        // Build cluster metrics map (preserve total and dsu_scu, report little/mid/big based on n)
        Map<String, Float> clusterEnergyMap = new LinkedHashMap<>();
        clusterEnergyMap.put("Total", rawEnergyMap.getOrDefault("total", 0.0f));
        if (rawEnergyMap.containsKey("dsu_scu")) {
            clusterEnergyMap.put("DsuScu", rawEnergyMap.get("dsu_scu"));
        }
        if (n >= 1) {
            clusterEnergyMap.put("LittleCPU", littleMws);
        }
        if (n >= 3) {
            clusterEnergyMap.put("MidCPU", midMws);
        }
        if (n >= 2) {
            clusterEnergyMap.put("BigCPU", bigMws);
        }

        for (Map.Entry<String, Float> entry : clusterEnergyMap.entrySet()) {
            float avgEnergy = entry.getValue() / outputs.size();
            String metricName = "Wattson" + testNameId + entry.getKey() + "mWs";
            String metricValue = String.format("%.2f", avgEnergy);
            mMetrics.addTestMetric(metricName, metricValue);
        }
    }

    protected void setWattsonMarkers(int timeS) throws Exception {
        if (mStartDelayS > 0) {
            TimeUnit.SECONDS.sleep(mStartDelayS);
        }
        mDevice.executeShellV2Command("echo 'I|0|wattson_start' >/sys/kernel/tracing/trace_marker");
        TimeUnit.SECONDS.sleep(timeS);
        mDevice.executeShellV2Command("echo 'I|0|wattson_stop' >/sys/kernel/tracing/trace_marker");
        TimeUnit.MILLISECONDS.sleep(STOP_MARKER_WAIT_TIME_MS);
    }

    protected boolean isRunValid(Workload testObj, JSONObject output) throws Exception {
        String railsMetric = "wattson_markers_rails";
        long durNs = -1;
        try {
            durNs = Long.parseLong(
                    output.getJSONObject(railsMetric).getJSONArray("period_info")
                            .getJSONObject(0).getString("period_dur"));
        } catch (JSONException | NumberFormatException e) {
            return false;
        }

        return (Math.abs(testObj.timeS * 1e9 - durNs) <= MAX_MARKERS_TIME_DELTA_NS);
    }

    @Test
    public void testBouncyBallPower() throws Exception {
        runWorkload(new BouncyBallWorkload(mTestTimeS, mIterations));
    }

    protected void runWorkload(Workload testObj) throws Exception {
        List<JSONObject> outputs = new ArrayList<>();
        String testNameId = testObj.name + testObj.timeS + "s";

        testObj.prepare();
        try {
            for (int i = 0; i < testObj.maxIter; i++) {
                CLog.i("Starting iteration %d of %d for %s", i + 1, testObj.maxIter, testObj.name);
                startTrace();
                testObj.start();

                try {
                    setWattsonMarkers(testObj.timeS);
                    String tracePath = pullTrace(testObj.name, i + 1);
                    JSONObject result = new JSONObject(runWattson(tracePath));
                    if (isRunValid(testObj, result)) {
                        outputs.add(result);
                        CLog.i("Iteration %d valid", i + 1);
                    } else {
                        CLog.w("Iteration %d invalid (timing mismatch)", i + 1);
                    }
                } finally {
                    testObj.stop();
                }
            }
        } finally {
            testObj.cleanup();
        }

        if (outputs.isEmpty()) {
            Assert.fail("No valid runs for " + testObj.name);
        }
        logResults(outputs, testNameId);
    }

    protected abstract class Workload {
        String name;
        int timeS;
        int maxIter;

        Workload(String name, int timeS, int maxIter) {
            this.name = name;
            this.timeS = timeS;
            this.maxIter = maxIter;
        }

        abstract void prepare() throws Exception;

        abstract void start() throws Exception;

        abstract void stop() throws Exception;

        void cleanup() throws Exception {}
    }

    protected class BouncyBallWorkload extends Workload {
        BouncyBallWorkload(int timeS, int maxIter) {
            super("BouncyBall", timeS, maxIter);
        }

        @Override
        void prepare() throws Exception {
            mDevice.executeShellV2Command("am start -n com.prefabulated.touchlatency/.TouchLatencyActivity");
            TimeUnit.SECONDS.sleep(1);
            mDevice.executeShellV2Command("am force-stop com.prefabulated.touchlatency");
        }

        @Override
        void start() throws Exception {
            mDevice.executeShellV2Command(
                    "am start -n com.prefabulated.touchlatency/.TouchLatencyActivity " +
                    "--ei action_mode_on_create 1");
        }

        @Override
        void stop() throws Exception {
            mDevice.executeShellV2Command("am force-stop com.prefabulated.touchlatency");
        }
    }
}
