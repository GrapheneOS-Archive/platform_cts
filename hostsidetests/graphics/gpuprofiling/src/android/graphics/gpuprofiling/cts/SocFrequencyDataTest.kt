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

package android.graphics.gpuprofiling.cts

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import perfetto.protos.PerfettoTrace.CpuFrequencyFtraceEvent
import perfetto.protos.PerfettoTrace.FtraceEvent
import perfetto.protos.PerfettoTrace.FtraceEventBundle
import perfetto.protos.PerfettoTrace.GpuFrequencyFtraceEvent
import perfetto.protos.PerfettoTrace.Trace
import perfetto.protos.PerfettoTrace.TracePacket

class SocFrequencyDataTest {

    companion object {
        private val CPU_FREQUENCIES =
            mapOf(1L to listOf(100L, 200L, 300L), 2L to listOf(400L, 500L, 600L))
        private val GPU_FREQUENCIES =
            mapOf(0L to listOf(500L, 600L, 700L), 1L to listOf(800L, 900L))
    }

    @Test
    fun constructor_extractsCpuFrequencies() {
        val trace =
            Trace.newBuilder()
                .apply {
                    var ts = 100L
                    CPU_FREQUENCIES.forEach { (cpuId, frequencies) ->
                        frequencies.forEach { freq ->
                            addPacket(
                                TracePacket.newBuilder().apply {
                                    setFtraceEvents(
                                        FtraceEventBundle.newBuilder().apply {
                                            addEvent(
                                                FtraceEvent.newBuilder().apply {
                                                    timestamp = ts
                                                    setCpuFrequency(
                                                        CpuFrequencyFtraceEvent.newBuilder()
                                                            .setCpuId(cpuId.toInt())
                                                            .setState(freq.toInt())
                                                    )
                                                }
                                            )
                                        }
                                    )
                                }
                            )
                            ts += 100L
                        }
                    }
                }
                .build()

        val socFrequencyData = SocFrequencyData(trace)

        assertThat(socFrequencyData.cpuFrequencies).isEqualTo(CPU_FREQUENCIES)
    }

    @Test
    fun constructor_extractsGpuFrequencies() {
        val trace =
            Trace.newBuilder()
                .apply {
                    var ts = 100L
                    GPU_FREQUENCIES.forEach { (gpuId, frequencies) ->
                        frequencies.forEach { freq ->
                            addPacket(
                                TracePacket.newBuilder().apply {
                                    setFtraceEvents(
                                        FtraceEventBundle.newBuilder().apply {
                                            addEvent(
                                                FtraceEvent.newBuilder().apply {
                                                    timestamp = ts
                                                    setGpuFrequency(
                                                        GpuFrequencyFtraceEvent.newBuilder()
                                                            .setGpuId(gpuId.toInt())
                                                            .setState(freq.toInt())
                                                    )
                                                }
                                            )
                                        }
                                    )
                                }
                            )
                            ts += 100L
                        }
                    }
                }
                .build()

        val socFrequencyData = SocFrequencyData(trace)

        assertThat(socFrequencyData.gpuFrequencies).isEqualTo(GPU_FREQUENCIES)
    }
}
