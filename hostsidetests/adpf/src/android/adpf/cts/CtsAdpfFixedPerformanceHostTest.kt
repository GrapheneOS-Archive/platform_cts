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

package android.adpf.cts

import com.android.cts.profiling.utils.BaseHostPerfettoJUnit4Test
import com.android.cts.profiling.utils.TraceParser
import com.android.cts.profiling.utils.TraceValidator
import com.android.cts.profiling.utils.buildConfig
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner
import java.time.Duration
import org.hamcrest.CoreMatchers.`is`
import org.junit.After
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(DeviceJUnit4ClassRunner::class)
class CtsAdpfFixedPerformanceHostTest : BaseHostPerfettoJUnit4Test(APP, ACTIVITY) {

    @After
    fun cleanup() {
        device.executeShellV2Command("cmd power set-fixed-performance-mode-enabled false")
    }

    @Test
    @Ignore("b/514311630 - Test currently in development")
    fun testFixedPerformanceModeEnabled_lowWorkloadVariance() {
        val result =
            device.executeShellV2Command("cmd power set-fixed-performance-mode-enabled true")
        errorCollector.checkThat(
            "Failed to set Fixed Performance mode: ${result.getStderr()}",
            result.getExitCode(),
            `is`(0),
        )

        val parsedTrace =
            TraceParser.parse(
                captureTrace(
                    buildConfig(
                        app = APP,
                        traceDuration = TRACE_DURATION,
                        withGpuFrequency = true,
                        withCpuFrequency = true,
                        withCpuScheduling = true
                    ),
                    "cts-trace-cpu-gpu-frequency",
                )
            )

        TraceValidator(errorCollector).validateCpuWorkItemsVariance(parsedTrace, 5.00)
        TraceValidator(errorCollector).validateGpuWorkItemsVariance(parsedTrace, 5.00)
    }

    companion object {
        const val TAG = "CtsAdpfFixedPerformanceHostTest"
        private const val APP = "android.adpf.fixedperf.app"
        private const val APK = "CtsAdpfFixedPerformanceDeviceApp.apk"
        private const val ACTIVITY = "$APP/.FixedPerformanceNativeActivity"
        private val TRACE_DURATION: Duration = Duration.ofSeconds(60)
    }
}
