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

import com.google.protobuf.TextFormat
import java.io.InputStreamReader
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsString
import org.junit.Test
import perfetto.protos.PerfettoConfig.GpuCounterDescriptor.GpuCounterGroup
import perfetto.protos.PerfettoConfig.GpuCounterDescriptor.GpuCounterSpec
import perfetto.protos.PerfettoTrace.CpuFrequencyFtraceEvent
import perfetto.protos.PerfettoTrace.FtraceEvent
import perfetto.protos.PerfettoTrace.FtraceEventBundle
import perfetto.protos.PerfettoTrace.GpuFrequencyFtraceEvent
import perfetto.protos.PerfettoTrace.Trace
import perfetto.protos.PerfettoTrace.TracePacket

class TraceValidatorTest {
    @Test
    fun testValidateGpuFrequency_success() {
        val (errorCollector, validator) = setupValidator()
        val parsedTrace = loadTrace("sample_gpuFrequency_renderStages.textproto")

        validator.validateGpuFrequency(parsedTrace)

        errorCollector.assertSuccess()
    }

    @Test
    fun testValidateGpuFrequency_missing_reportsError() {
        val parsedTrace =
            TraceParser.ParsedTrace(
                hasRayTracingSupport = false,
                gpuUsageTimeline = emptyList(),
                gpuCounters = GpuCounters(Trace.newBuilder().build()),
                renderStagesData = RenderStagesData(Trace.newBuilder().build()),
                containsGpuFrequencyEvent = false, // ERROR trigger
                socFrequencyData = SocFrequencyData(Trace.newBuilder().build()),
                workItemData = WorkItemData(Trace.newBuilder().build()),
            )
        val (errorCollector, validator) = setupValidator()

        validator.validateGpuFrequency(parsedTrace)

        assertThat(errorCollector.getErrors().size, org.hamcrest.Matchers.`is`(1))
        assertThat(
            errorCollector.getErrors()[0].message,
            allOf(containsString("Trace does not contain valid GPU frequency.")),
        )
    }

    @Test
    fun testValidateRenderStages_success() {
        val (errorCollector, validator) = setupValidator()
        val parsedTrace = loadTrace("sample_gpuFrequency_renderStages.textproto")

        validator.validateRenderStages(parsedTrace)

        errorCollector.assertSuccess()
    }

    @Test
    fun testValidateQueueSubmits_success() {
        val (errorCollector, validator) = setupValidator()
        val parsedTrace = loadTrace("sample_gpuFrequency_renderStages.textproto")

        validator.validateQueueSubmits(parsedTrace)

        errorCollector.assertSuccess()
    }

    // Regression test for b/491213145.
    @Test
    fun testValidateGpuUtilisationCounter_success() {
        val (errorCollector, validator) = setupValidator()
        val parsedTrace = loadTrace("b-491213145.textproto")

        validator.validateGpuUtilisationCounter(parsedTrace)

        errorCollector.assertSuccess()
    }

    // Regression test for b/519218404.
    @Test
    fun testValidateQueueSubmits_vkEventsAfterFtraceCutoff_success() {
        val (errorCollector, validator) = setupValidator()
        val parsedTrace = loadTrace("b-519218404.textproto")

        validator.validateQueueSubmits(parsedTrace)
        validator.validateRenderStages(parsedTrace)

        errorCollector.assertSuccess()
    }

    @Test
    fun testValidateRequiredGroupsPresent_hasRayTracingSupportNull_reportsError() {
        // Create a trace with hasRayTracingSupport = null
        val parsedTrace =
            TraceParser.ParsedTrace(
                hasRayTracingSupport = null,
                gpuUsageTimeline = emptyList(),
                gpuCounters = GpuCounters(Trace.newBuilder().build()),
                renderStagesData = RenderStagesData(Trace.newBuilder().build()),
                containsGpuFrequencyEvent = true,
                socFrequencyData = SocFrequencyData(Trace.newBuilder().build()),
                workItemData = WorkItemData(Trace.newBuilder().build()),
            )
        val (errorCollector, validator) = setupValidator()

        val validSpecs =
            listOf(
                GpuCounterSpec.newBuilder()
                    .addGroups(GpuCounterGroup.COMPUTE)
                    .addGroups(GpuCounterGroup.FRAGMENTS)
                    .addGroups(GpuCounterGroup.MEMORY)
                    .addGroups(GpuCounterGroup.PRIMITIVES)
                    .addGroups(GpuCounterGroup.VERTICES)
                    .build()
            )

        validator.validateRequiredGroupsPresent(parsedTrace, validSpecs)

        assertThat(errorCollector.getErrors().size, org.hamcrest.Matchers.`is`(1))
        assertThat(
            errorCollector.getErrors()[0].message,
            allOf(containsString("Ray tracing support information is missing from the trace.")),
        )
    }

    @Test
    fun testValidateGpuFrequencyRange_success() {
        val (errorCollector, validator) = setupValidator()
        val parsedTrace =
            createParsedTraceWithFrequencies(gpuFrequencies = mapOf(0L to listOf(500L, 510L)))

        validator.validateGpuFrequencyRange(parsedTrace, 5.0)

        errorCollector.assertSuccess()
    }

    @Test
    fun testValidateGpuFrequencyRange_failure() {
        val (errorCollector, validator) = setupValidator()
        val parsedTrace =
            createParsedTraceWithFrequencies(gpuFrequencies = mapOf(0L to listOf(500L, 600L)))

        validator.validateGpuFrequencyRange(parsedTrace, 5.0)

        assertThat(errorCollector.getErrors().size, org.hamcrest.Matchers.`is`(1))
        assertThat(
            errorCollector.getErrors()[0].message,
            containsString("GPU 0 frequency range exceeded allowed percent"),
        )
    }

    @Test
    fun testValidateCpuFrequencyRange_success() {
        val (errorCollector, validator) = setupValidator()
        val parsedTrace =
            createParsedTraceWithFrequencies(cpuFrequencies = mapOf(1L to listOf(1000L, 1010L)))

        validator.validateCpuFrequencyRange(parsedTrace, 5.0)

        errorCollector.assertSuccess()
    }

    @Test
    fun testValidateCpuFrequencyRange_failure() {
        val (errorCollector, validator) = setupValidator()
        val parsedTrace =
            createParsedTraceWithFrequencies(cpuFrequencies = mapOf(1L to listOf(1000L, 2000L)))

        validator.validateCpuFrequencyRange(parsedTrace, 5.0)

        assertThat(errorCollector.getErrors().size, org.hamcrest.Matchers.`is`(1))
        assertThat(
            errorCollector.getErrors()[0].message,
            containsString("CPU 1 frequency range exceeded allowed percent"),
        )
    }

    private fun createParsedTraceWithFrequencies(
        cpuFrequencies: Map<Long, List<Long>> = emptyMap(),
        gpuFrequencies: Map<Long, List<Long>> = emptyMap(),
    ): TraceParser.ParsedTrace {
        val traceBuilder = Trace.newBuilder()
        cpuFrequencies.forEach { (cpuId, frequencies) ->
            frequencies.forEach { freq ->
                traceBuilder.addPacket(
                    TracePacket.newBuilder().apply {
                        setFtraceEvents(
                            FtraceEventBundle.newBuilder().apply {
                                addEvent(
                                    FtraceEvent.newBuilder().apply {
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
            }
        }
        gpuFrequencies.forEach { (gpuId, frequencies) ->
            frequencies.forEach { freq ->
                traceBuilder.addPacket(
                    TracePacket.newBuilder().apply {
                        setFtraceEvents(
                            FtraceEventBundle.newBuilder().apply {
                                addEvent(
                                    FtraceEvent.newBuilder().apply {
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
            }
        }
        val trace = traceBuilder.build()
        return TraceParser.ParsedTrace(
            hasRayTracingSupport = false,
            gpuUsageTimeline = emptyList(),
            gpuCounters = GpuCounters(trace),
            renderStagesData = RenderStagesData(trace),
            containsGpuFrequencyEvent = true,
            socFrequencyData = SocFrequencyData(trace),
            workItemData = WorkItemData(trace),
        )
    }

    @Test
    fun testValidateCpuWorkItemsVariance_success() {
        val (errorCollector, validator) = setupValidator()
        val cpuDurationsWithLowVariance =
            listOf(50L, 100L, 100L, 100L, 100L, 100L, 100L, 100L, 100L, 100L, 100L, 1000L)
        val parsedTrace =
            TraceParser.ParsedTrace(
                hasRayTracingSupport = false,
                gpuUsageTimeline = emptyList(),
                gpuCounters = GpuCounters(Trace.newBuilder().build()),
                renderStagesData = RenderStagesData(Trace.newBuilder().build()),
                containsGpuFrequencyEvent = true,
                socFrequencyData = SocFrequencyData(Trace.newBuilder().build()),
                workItemData =
                    WorkItemData(cpuWorkItemDurations = mapOf(0 to cpuDurationsWithLowVariance)),
            )
        validator.validateCpuWorkItemsVariance(parsedTrace, 5.0)
        errorCollector.assertSuccess()
    }

    @Test
    fun testValidateCpuWorkItemsVariance_failure() {
        val (errorCollector, validator) = setupValidator()
        val cpuDurationsWithHighVariance =
            listOf(50L, 100L, 100L, 100L, 100L, 100L, 200L, 200L, 200L, 200L, 200L, 1000L)
        val parsedTrace =
            TraceParser.ParsedTrace(
                hasRayTracingSupport = false,
                gpuUsageTimeline = emptyList(),
                gpuCounters = GpuCounters(Trace.newBuilder().build()),
                renderStagesData = RenderStagesData(Trace.newBuilder().build()),
                containsGpuFrequencyEvent = true,
                socFrequencyData = SocFrequencyData(Trace.newBuilder().build()),
                workItemData =
                    WorkItemData(cpuWorkItemDurations = mapOf(0 to cpuDurationsWithHighVariance)),
            )
        validator.validateCpuWorkItemsVariance(parsedTrace, 5.0)
        assertThat(errorCollector.getErrors().size, org.hamcrest.Matchers.`is`(1))
        assertThat(
            errorCollector.getErrors()[0].message,
            containsString("CPU 0 work items variance exceeded allowed percent"),
        )
    }

    @Test
    fun testValidateCpuWorkItemsVariance_tooFewItems_failsTest() {
        val (errorCollector, validator) = setupValidator()
        val cpuDurationsTooFew = List(10) { 100L }
        val parsedTrace =
            TraceParser.ParsedTrace(
                hasRayTracingSupport = false,
                gpuUsageTimeline = emptyList(),
                gpuCounters = GpuCounters(Trace.newBuilder().build()),
                renderStagesData = RenderStagesData(Trace.newBuilder().build()),
                containsGpuFrequencyEvent = true,
                socFrequencyData = SocFrequencyData(Trace.newBuilder().build()),
                workItemData = WorkItemData(cpuWorkItemDurations = mapOf(0 to cpuDurationsTooFew)),
            )
        validator.validateCpuWorkItemsVariance(parsedTrace, 5.0)
        assertThat(errorCollector.getErrors().size, org.hamcrest.Matchers.`is`(1))
        assertThat(
            errorCollector.getErrors()[0].message,
            containsString("No CPUs with more than 10 work items found in trace"),
        )
    }

    @Test
    fun testValidateGpuWorkItemsVariance_success() {
        val (errorCollector, validator) = setupValidator()
        val gpuDurationsWithLowVariance =
            listOf(50L, 500L, 500L, 500L, 500L, 500L, 500L, 500L, 500L, 500L, 500L, 5000L)
        val parsedTrace =
            TraceParser.ParsedTrace(
                hasRayTracingSupport = false,
                gpuUsageTimeline = emptyList(),
                gpuCounters = GpuCounters(Trace.newBuilder().build()),
                renderStagesData = RenderStagesData(Trace.newBuilder().build()),
                containsGpuFrequencyEvent = true,
                socFrequencyData = SocFrequencyData(Trace.newBuilder().build()),
                workItemData = WorkItemData(gpuWorkItemDurations = gpuDurationsWithLowVariance),
            )
        validator.validateGpuWorkItemsVariance(parsedTrace, 5.0)
        errorCollector.assertSuccess()
    }

    @Test
    fun testValidateGpuWorkItemsVariance_failure() {
        val (errorCollector, validator) = setupValidator()
        val gpuDurationsWithHighVariance =
            listOf(50L, 100L, 100L, 100L, 100L, 100L, 200L, 200L, 200L, 200L, 200L, 1000L)
        val parsedTrace =
            TraceParser.ParsedTrace(
                hasRayTracingSupport = false,
                gpuUsageTimeline = emptyList(),
                gpuCounters = GpuCounters(Trace.newBuilder().build()),
                renderStagesData = RenderStagesData(Trace.newBuilder().build()),
                containsGpuFrequencyEvent = true,
                socFrequencyData = SocFrequencyData(Trace.newBuilder().build()),
                workItemData = WorkItemData(gpuWorkItemDurations = gpuDurationsWithHighVariance),
            )
        validator.validateGpuWorkItemsVariance(parsedTrace, 5.0)
        assertThat(errorCollector.getErrors().size, org.hamcrest.Matchers.`is`(1))
        assertThat(
            errorCollector.getErrors()[0].message,
            containsString("GPU work items variance exceeded allowed percent"),
        )
    }

    @Test
    fun testValidateGpuWorkItemsVariance_tooFewItems_failsTest() {
        val (errorCollector, validator) = setupValidator()
        val gpuDurationsTooFew = List(10) { 500L }
        val parsedTrace =
            TraceParser.ParsedTrace(
                hasRayTracingSupport = false,
                gpuUsageTimeline = emptyList(),
                gpuCounters = GpuCounters(Trace.newBuilder().build()),
                renderStagesData = RenderStagesData(Trace.newBuilder().build()),
                containsGpuFrequencyEvent = true,
                socFrequencyData = SocFrequencyData(Trace.newBuilder().build()),
                workItemData = WorkItemData(gpuWorkItemDurations = gpuDurationsTooFew),
            )
        validator.validateGpuWorkItemsVariance(parsedTrace, 5.0)
        assertThat(errorCollector.getErrors().size, org.hamcrest.Matchers.`is`(1))
        assertThat(
            errorCollector.getErrors()[0].message,
            containsString("Less than 10 GPU work items found in trace"),
        )
    }

    private fun setupValidator(): Pair<FakeErrorCollector, TraceValidator> {
        val errorCollector = FakeErrorCollector()
        val validator = TraceValidator(errorCollector)
        return Pair(errorCollector, validator)
    }

    private fun loadTrace(filename: String): TraceParser.ParsedTrace {
        val stream =
            javaClass.getResourceAsStream("/test_res/traces/$filename")
                ?: throw IllegalArgumentException("Could not find /test_res/traces/$filename")
        val builder = Trace.newBuilder()
        TextFormat.getParser().merge(InputStreamReader(stream), builder)
        return TraceParser.parse(builder.build())
    }
}
