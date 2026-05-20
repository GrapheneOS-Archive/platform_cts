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

import kotlin.math.max
import kotlin.math.min
import perfetto.protos.PerfettoTrace.Trace

class WorkItemData {
    val cpuWorkItemDurations: Map<Int, List<Long>>
    val gpuWorkItemDurations: List<Long>

    private data class SchedEvent(val timestamp: Long, val threadName: String)

    private data class SchedSlice(val startNs: Long, val endNs: Long, val cpu: Int)

    constructor(
        cpuWorkItemDurations: Map<Int, List<Long>> = emptyMap(),
        gpuWorkItemDurations: List<Long> = emptyList(),
    ) {
        this.cpuWorkItemDurations = cpuWorkItemDurations
        this.gpuWorkItemDurations = gpuWorkItemDurations
    }

    constructor(trace: Trace) {
        var calibrationEndNs = 0L

        val cpuStarts = mutableMapOf<Int, Long>()
        val cpuEnds = mutableMapOf<Int, Long>()
        val gpuStarts = mutableMapOf<Int, Long>()
        val gpuEnds = mutableMapOf<Int, Long>()
        val schedEvents = mutableMapOf<Int, MutableList<SchedEvent>>()

        for (packet in trace.packetList) {
            if (!packet.hasFtraceEvents()) continue

            val eventBundle = packet.ftraceEvents
            val cpu = eventBundle.cpu
            for (event in eventBundle.eventList) {
                if (event.hasPrint()) {
                    val ftraceBufItems = event.print.buf.trim().split("|")
                    if (ftraceBufItems.contains("CALIBRATION")) {
                        if (ftraceBufItems.first() != "S") {
                            calibrationEndNs = max(calibrationEndNs, event.timestamp)
                        }
                    }

                    if (ftraceBufItems.any { it.equals("CPU_Work_Item_MT", ignoreCase = true) }) {
                        val id = ftraceBufItems.last().toInt()
                        if (ftraceBufItems.first() == "S") {
                            cpuStarts[id] = event.timestamp
                        } else {
                            cpuEnds[id] = event.timestamp
                        }
                    }

                    if (ftraceBufItems.contains("CtsTestQueueSubmitGpu")) {
                        val id = ftraceBufItems.last().toInt()
                        if (ftraceBufItems.first() == "S") {
                            gpuStarts[id] = event.timestamp
                        } else {
                            gpuEnds[id] = event.timestamp
                        }
                    }
                }

                if (event.hasSchedSwitch()) {
                    val sched = event.schedSwitch
                    schedEvents
                        .getOrPut(cpu) { mutableListOf() }
                        .add(SchedEvent(timestamp = event.timestamp, threadName = sched.nextComm))
                }
            }
        }

        val cpuResidency = mutableListOf<SchedSlice>()

        for ((cpuId, events) in schedEvents) {
            events.sortBy { it.timestamp }
            events.forEachIndexed { index, e ->
                if (
                    e.threadName.contains("fixedperf", ignoreCase = true) && index + 1 < events.size
                ) {
                    cpuResidency.add(
                        SchedSlice(
                            startNs = e.timestamp,
                            endNs = events[index + 1].timestamp,
                            cpu = cpuId,
                        )
                    )
                }
            }
        }

        val sortedCpuWorkItems =
            cpuStarts.keys
                .intersect(cpuEnds.keys)
                .mapNotNull { id ->
                    val start = cpuStarts[id]
                    val end = cpuEnds[id]
                    if (start != null && end != null && start > calibrationEndNs) {
                        Pair(start, end)
                    } else {
                        null
                    }
                }
                .sortedBy { it.first }

        val mutableCpuWorkItems = mutableMapOf<Int, MutableList<Long>>()

        for ((start, end) in sortedCpuWorkItems) {
            val overlappingCpus = mutableSetOf<Int>()
            for (res in cpuResidency) {
                val overlapStart = max(res.startNs, start)
                val overlapEnd = min(res.endNs, end)
                if (overlapStart < overlapEnd) {
                    overlappingCpus.add(res.cpu)
                }
            }

            if (overlappingCpus.size == 1) {
                val cpu = overlappingCpus.first()
                mutableCpuWorkItems.getOrPut(cpu) { mutableListOf() }.add(end - start)
            }
        }

        cpuWorkItemDurations = mutableCpuWorkItems

        gpuWorkItemDurations =
            gpuStarts.keys
                .intersect(gpuEnds.keys)
                .mapNotNull { id ->
                    val start = gpuStarts[id]
                    val end = gpuEnds[id]
                    if (start != null && end != null && start > calibrationEndNs) {
                        Pair(start, end - start)
                    } else {
                        null
                    }
                }
                .sortedBy { it.first }
                .map { it.second }
    }
}
