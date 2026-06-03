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

import perfetto.protos.PerfettoTrace.GpuRenderStageEvent
import perfetto.protos.PerfettoTrace.Trace

private const val APP_QUEUE_SUBMIT_EVENT = "CtsTestQueueSubmit"

data class RenderStageEvent(val timestamp: Long, val value: GpuRenderStageEvent)

data class QueueSubmitEvent(
    val timestamp: Long,
    val submissionId: Int,
    val pid: Int,
    val durationNs: Long,
)

data class AppQueueSubmitEvent(val timestampBefore: Long, val timestampAfter: Long)

class RenderStagesData(trace: Trace) {
    val renderStagesForApp: List<RenderStageEvent>
    val queueSubmitsWithAppPid: List<QueueSubmitEvent>
    val appQueueSubmits: List<AppQueueSubmitEvent>
    var appPid: Int? = null

    init {
        val clockSnapshots = ClockSnapshots(trace)
        val activeTraceRange = (trace.getAllDataSourcesStartedNs() + 1)..trace.getFtraceCutoffNs()

        val mutableRenderStages: MutableList<RenderStageEvent> = mutableListOf()
        val mutableQueueSubmits: MutableList<QueueSubmitEvent> = mutableListOf()
        val mutableAppQueueSubmitStarts: MutableMap<Int, Long> = mutableMapOf()
        val mutableAppQueueSubmitEnds: MutableMap<Int, Long> = mutableMapOf()
        // Each gpu_render_stage_event carries a 'context' iid that
        // identifies the producer-side graphics context (a VkDevice for
        // Vulkan). The producer also emits an InternedGraphicsContext{ iid,
        // pid, api } packet that maps that iid to the owning process. Build
        // the iid -> pid map here so render stages can later be filtered
        // down to the app's process, even when submission_id
        // values collide between processes (e.g. app vs SurfaceFlinger).
        val contextIidToPid: MutableMap<Long, Int> = mutableMapOf()

        for (packet in trace.packetList) {
            if (packet.hasInternedData()) {
                for (ctx in packet.internedData.graphicsContextsList) {
                    if (ctx.hasIid() && ctx.hasPid()) {
                        contextIidToPid[ctx.iid] = ctx.pid
                    }
                }
            }

            if (packet.hasGpuRenderStageEvent()) {
                packet
                    .getTimestampNs(clockSnapshots)
                    .takeIf { it in activeTraceRange }
                    ?.let { timestampNs ->
                        mutableRenderStages.add(
                            RenderStageEvent(timestampNs, packet.gpuRenderStageEvent)
                        )
                    }
            }

            if (packet.hasVulkanApiEvent() && packet.vulkanApiEvent.hasVkQueueSubmit()) {
                packet
                    .getTimestampNs(clockSnapshots)
                    .takeIf { it in activeTraceRange }
                    ?.let { timestampNs ->
                        mutableQueueSubmits.add(
                            QueueSubmitEvent(
                                timestampNs,
                                packet.vulkanApiEvent.vkQueueSubmit.submissionId,
                                packet.vulkanApiEvent.vkQueueSubmit.pid,
                                packet.vulkanApiEvent.vkQueueSubmit.durationNs,
                            )
                        )
                    }
            }

            if (packet.hasFtraceEvents()) {
                val eventBundle = packet.ftraceEvents
                for (event in eventBundle.eventList) {
                    if (!event.hasPrint()) continue
                    if (event.timestamp !in activeTraceRange) continue

                    val ftraceBufItems = event.print.buf.trim().split("|")
                    if (ftraceBufItems.contains(APP_QUEUE_SUBMIT_EVENT)) {
                        val appSubmitId = ftraceBufItems.last().toInt()
                        if (ftraceBufItems.first() == "S") {
                            mutableAppQueueSubmitStarts[appSubmitId] = event.timestamp
                        } else {
                            mutableAppQueueSubmitEnds[appSubmitId] = event.timestamp
                        }
                        if (appPid == null) {
                            appPid = ftraceBufItems[1].toInt()
                        }
                    }
                }
            }
        }
        queueSubmitsWithAppPid =
            mutableQueueSubmits.filter { it.pid == appPid }.sortedBy { it.timestamp }.toList()
        val appSubmissionIds = queueSubmitsWithAppPid.map { it.submissionId }.toSet()
        // submission_id is allocated per-VkDevice and can collide across processes.
        // Use the gpu_render_stage_event 'context' iid (mapped to its owning pid via
        // InternedGraphicsContext) to keep only render stages that belong
        // to the app. Fall back to filtering based on submission_id only when the
        // producer didn't populate the necessary fields.
        renderStagesForApp =
            mutableRenderStages
                .filter {
                    if (it.value.submissionId !in appSubmissionIds) return@filter false
                    if (!it.value.hasContext()) return@filter true
                    val pid = contextIidToPid[it.value.context] ?: return@filter true
                    pid == appPid
                }
                .sortedBy { it.timestamp }
                .toList()
        appQueueSubmits =
            mutableAppQueueSubmitStarts.keys
                .intersect(mutableAppQueueSubmitEnds.keys)
                .mapNotNull { id ->
                    val start = mutableAppQueueSubmitStarts[id]
                    val end = mutableAppQueueSubmitEnds[id]
                    if (start != null && end != null) {
                        AppQueueSubmitEvent(start, end)
                    } else {
                        null
                    }
                }
                .sortedBy { it.timestampBefore }
    }
}
