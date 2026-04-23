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

import perfetto.protos.PerfettoTrace.Trace

class SocFrequencyData(trace: Trace) {
    val cpuFrequencies: Map<Long, List<Long>>
    val gpuFrequencies: Map<Long, List<Long>>

    init {
        val mutableGpuFrequencies = mutableMapOf<Long, MutableList<Long>>()
        val mutableCpuFrequencies = mutableMapOf<Long, MutableList<Long>>()

        for (packet in trace.packetList) {
            if (!packet.hasFtraceEvents()) continue

            val eventBundle = packet.ftraceEvents
            for (event in eventBundle.eventList) {
                if (
                    event.hasGpuFrequency() &&
                        event.gpuFrequency.hasGpuId() &&
                        event.gpuFrequency.hasState()
                ) {
                    val gpuId = event.gpuFrequency.gpuId.toLong()
                    val state = event.gpuFrequency.state.toLong()
                    mutableGpuFrequencies.getOrPut(gpuId) { mutableListOf() }.add(state)
                }
                if (
                    event.hasCpuFrequency() &&
                        event.cpuFrequency.hasCpuId() &&
                        event.cpuFrequency.hasState()
                ) {
                    val cpuId = event.cpuFrequency.cpuId.toLong()
                    val state = event.cpuFrequency.state.toLong()
                    mutableCpuFrequencies.getOrPut(cpuId) { mutableListOf() }.add(state)
                }
            }
        }
        gpuFrequencies = mutableGpuFrequencies
        cpuFrequencies = mutableCpuFrequencies
    }
}
