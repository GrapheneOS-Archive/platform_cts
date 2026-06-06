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

package com.android.cts.profiling.utils

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import perfetto.protos.PerfettoTrace.PrintFtraceEvent
import perfetto.protos.PerfettoTrace.Trace
import perfetto.protos.PerfettoTrace.TracePacket

class WorkItemDataTest {

    @Test
    fun extractsCpuWorkItemDurations() {
        val trace =
            Trace.newBuilder()
                .apply {
                    // CPU 2
                    addPacket(buildSchedSwitchPacket(500L, 2, "prev", 10, "fixedperf", 123))
                    var ts = 1000L
                    for (i in 0 until 3) {
                        addPacket(buildPrintPacket(ts, "S|123|CPU_work_item_MT|$i"))
                        addPacket(buildPrintPacket(ts + 1500L, "F|123|CPU_work_item_MT|$i"))
                        ts += 2000L
                    }
                    addPacket(buildSchedSwitchPacket(ts + 500L, 2, "fixedperf", 123, "next", 20))

                    // CPU 3
                    ts += 1000L
                    addPacket(buildSchedSwitchPacket(ts - 500L, 3, "prev", 10, "fixedperf", 123))
                    for (i in 3 until 5) {
                        addPacket(buildPrintPacket(ts, "S|123|CPU_work_item_MT|$i"))
                        addPacket(buildPrintPacket(ts + 1200L, "F|123|CPU_work_item_MT|$i"))
                        ts += 2000L
                    }
                    addPacket(buildSchedSwitchPacket(ts + 500L, 3, "fixedperf", 123, "next", 20))
                }
                .build()

        val data = WorkItemData(trace)
        assertThat(data.cpuWorkItemDurations)
            .containsExactly(2, listOf(1500L, 1500L, 1500L), 3, listOf(1200L, 1200L))
        assertThat(data.gpuWorkItemDurations).isEmpty()
    }

    @Test
    fun extractsGpuWorkItemDurations() {
        val trace =
            Trace.newBuilder()
                .apply {
                    var ts = 1000L
                    for (i in 0 until 3) {
                        addPacket(buildPrintPacket(ts, "S|123|CtsTestQueueSubmitGpu|$i"))
                        addPacket(buildPrintPacket(ts + 1500L, "F|123|CtsTestQueueSubmitGpu|$i"))
                        ts += 2000L
                    }
                }
                .build()

        val data = WorkItemData(trace)
        assertThat(data.gpuWorkItemDurations).containsExactly(1500L, 1500L, 1500L)
        assertThat(data.cpuWorkItemDurations).isEmpty()
    }

    @Test
    fun filtersOutWorkItemsBeforeCalibrationEnds() {
        val trace =
            Trace.newBuilder()
                .apply {
                    addPacket(buildSchedSwitchPacket(400L, 2, "prev", 10, "fixedperf", 123))
                    addPacket(buildPrintPacket(500L, "S|123|CALIBRATION|10"))
                    addPacket(buildPrintPacket(1000L, "S|123|CPU_work_item_MT|1"))
                    addPacket(buildPrintPacket(2000L, "F|123|CPU_work_item_MT|1"))

                    addPacket(buildPrintPacket(3000L, "F|123|CALIBRATION|10"))

                    addPacket(buildPrintPacket(3500L, "S|123|CPU_work_item_MT|2"))
                    addPacket(buildPrintPacket(4500L, "F|123|CPU_work_item_MT|2"))
                    addPacket(buildSchedSwitchPacket(5000L, 2, "fixedperf", 123, "next", 20))
                }
                .build()

        val data = WorkItemData(trace)
        assertThat(data.cpuWorkItemDurations).containsExactly(2, listOf(1000L))
    }

    @Test
    fun ignoresWorkItemsJumpingCpus() {
        val trace =
            Trace.newBuilder()
                .apply {
                    addPacket(buildSchedSwitchPacket(500L, 2, "prev", 10, "fixedperf", 123))
                    addPacket(buildPrintPacket(1000L, "S|123|CPU_work_item_MT|1"))
                    // Jumps to CPU 3 during the work item
                    addPacket(buildSchedSwitchPacket(1500L, 2, "fixedperf", 123, "next", 20))
                    addPacket(buildSchedSwitchPacket(1500L, 3, "fixedperf", 123, "next", 20))
                    addPacket(buildSchedSwitchPacket(1600L, 3, "prev", 10, "fixedperf", 123))
                    addPacket(buildPrintPacket(2000L, "F|123|CPU_work_item_MT|1"))
                    addPacket(buildSchedSwitchPacket(2500L, 3, "fixedperf", 123, "next", 20))
                }
                .build()

        val data = WorkItemData(trace)
        assertThat(data.cpuWorkItemDurations).isEmpty()
    }

    private fun buildPrintPacket(timestamp: Long, buf: String): TracePacket {
        return TracePacket.newBuilder()
            .apply {
                setFtraceEvents(
                    perfetto.protos.PerfettoTrace.FtraceEventBundle.newBuilder().apply {
                        addEvent(
                            perfetto.protos.PerfettoTrace.FtraceEvent.newBuilder().apply {
                                this.timestamp = timestamp
                                setPrint(PrintFtraceEvent.newBuilder().setBuf(buf))
                            }
                        )
                    }
                )
            }
            .build()
    }

    private fun buildSchedSwitchPacket(
        timestamp: Long,
        cpu: Int,
        prevComm: String,
        prevPid: Int,
        nextComm: String,
        nextPid: Int,
    ): TracePacket {
        return TracePacket.newBuilder()
            .apply {
                setFtraceEvents(
                    perfetto.protos.PerfettoTrace.FtraceEventBundle.newBuilder().apply {
                        setCpu(cpu)
                        addEvent(
                            perfetto.protos.PerfettoTrace.FtraceEvent.newBuilder().apply {
                                this.timestamp = timestamp
                                setSchedSwitch(
                                    perfetto.protos.PerfettoTrace.SchedSwitchFtraceEvent
                                        .newBuilder()
                                        .setPrevComm(prevComm)
                                        .setPrevPid(prevPid)
                                        .setNextComm(nextComm)
                                        .setNextPid(nextPid)
                                )
                            }
                        )
                    }
                )
            }
            .build()
    }
}
