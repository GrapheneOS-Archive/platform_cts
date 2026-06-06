/*
 * Copyright (C) 2025 The Android Open Source Project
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
import java.time.Duration
import org.junit.Assert.assertThrows
import org.junit.Test
import perfetto.protos.PerfettoTrace.BuiltinClock
import perfetto.protos.PerfettoTrace.ClockSnapshot
import perfetto.protos.PerfettoTrace.FtraceEvent
import perfetto.protos.PerfettoTrace.FtraceEventBundle
import perfetto.protos.PerfettoTrace.GpuCounterDescriptor
import perfetto.protos.PerfettoTrace.GpuCounterDescriptor.GpuCounterSpec
import perfetto.protos.PerfettoTrace.GpuCounterDescriptor.MeasureUnit.PERCENT
import perfetto.protos.PerfettoTrace.GpuCounterEvent
import perfetto.protos.PerfettoTrace.PrintFtraceEvent
import perfetto.protos.PerfettoTrace.Trace
import perfetto.protos.PerfettoTrace.TracePacket

private const val RAYTRACING_SUPPORT_EVENT = "CtsTestDeviceRayTracingSupport"
private const val GPU_USAGE_MODE_EVENT = "CtsTestGpuUsageMode"

class ProfilingDataUtilsTest {

    companion object {
        private const val APP = "android.graphics.test.app"
        private val TRACE_DURATION: Duration = Duration.ofSeconds(20)
    }

    @Test
    fun doubleValue_returnsDoubleWhenSet() {
        val counterProto =
            GpuCounterEvent.GpuCounter.newBuilder().apply { setDoubleValue(123.45) }.build()
        assertThat(counterProto.doubleValue()).isEqualTo(123.45)
    }

    @Test
    fun doubleValue_returnsIntAsDoubleWhenSet() {
        val counterProto =
            GpuCounterEvent.GpuCounter.newBuilder().apply { setIntValue(678) }.build()
        assertThat(counterProto.doubleValue()).isEqualTo(678.0)
    }

    @Test
    fun deviceSupportsRayTracing_eventPresentAndTrue_returnsTrue() {
        val trace = buildTraceWithFtraceEvent(RAYTRACING_SUPPORT_EVENT, "1")
        assertThat(trace.deviceSupportsRayTracing()).isTrue()
    }

    @Test
    fun deviceSupportsRayTracing_eventPresentAndFalse_returnsFalse() {
        val trace = buildTraceWithFtraceEvent(RAYTRACING_SUPPORT_EVENT, "0")
        assertThat(trace.deviceSupportsRayTracing()).isFalse()
    }

    @Test
    fun deviceSupportsRayTracing_eventNotPresent_returnsNull() {
        val trace = Trace.newBuilder().build()
        assertThat(trace.deviceSupportsRayTracing()).isNull()
    }

    @Test
    fun deviceSupportsRayTracing_eventMalformed_throws() {
        val trace = buildTraceWithFtraceEvent(RAYTRACING_SUPPORT_EVENT, "123")
        assertThrows(IllegalArgumentException::class.java) { trace.deviceSupportsRayTracing() }
    }

    @Test
    fun deviceSupportsRayTracing_ignoresWhitespace() {
        val trace = buildTraceWithFtraceEvent(RAYTRACING_SUPPORT_EVENT, "1 \n")
        assertThat(trace.deviceSupportsRayTracing()).isTrue()
    }

    @Test
    fun containsThreeConsecutiveZeroes_emptyList_returnsFalse() {
        val list = emptyList<GpuCounterValue>()
        assertThat(list.containsThreeConsecutiveZeroes()).isFalse()
    }

    @Test
    fun containsThreeConsecutiveZeroes_lessThanThreeElements_returnsFalse() {
        val list = listOf(GpuCounterValue(1, 0.0), GpuCounterValue(2, 0.0))
        assertThat(list.containsThreeConsecutiveZeroes()).isFalse()
    }

    @Test
    fun containsThreeConsecutiveZeroes_noConsecutiveZeroes_returnsFalse() {
        val list =
            listOf(
                GpuCounterValue(1, 0.0),
                GpuCounterValue(2, 1.0),
                GpuCounterValue(3, 0.0),
                GpuCounterValue(4, 0.0),
                GpuCounterValue(5, 2.0),
            )
        assertThat(list.containsThreeConsecutiveZeroes()).isFalse()
    }

    @Test
    fun containsThreeConsecutiveZeroes_hasThreeConsecutiveZeroes_returnsTrue() {
        val list =
            listOf(
                GpuCounterValue(1, 1.0),
                GpuCounterValue(2, 0.0),
                GpuCounterValue(3, 0.0),
                GpuCounterValue(4, 0.0),
                GpuCounterValue(5, 2.0),
            )
        assertThat(list.containsThreeConsecutiveZeroes()).isTrue()
    }

    @Test
    fun containsThreeConsecutiveZeroes_moreThanThreeConsecutiveZeroes_returnsTrue() {
        val list =
            listOf(
                GpuCounterValue(1, 0.0),
                GpuCounterValue(2, 0.0),
                GpuCounterValue(3, 0.0),
                GpuCounterValue(4, 0.0),
            )
        assertThat(list.containsThreeConsecutiveZeroes()).isTrue()
    }

    @Test
    fun getGpuUsageTimeline_emptyTrace_throws() {
        val trace = Trace.newBuilder().build()
        val e = assertThrows(IllegalArgumentException::class.java) { trace.getGpuUsageTimeline() }
        assertThat(e).hasMessageThat().contains("No GPU usage timeline")
    }

    @Test
    fun getGpuUsageTimeline_noMatchingEvents_throws() {
        val trace = buildTraceWithFtraceEvent("SomeOtherEvent", "1")
        val e = assertThrows(IllegalArgumentException::class.java) { trace.getGpuUsageTimeline() }
        assertThat(e).hasMessageThat().contains("No GPU usage timeline")
    }

    @Test
    fun getGpuUsageTimeline_extractsEvents() {
        val trace =
            Trace.newBuilder()
                .apply {
                    addPacket(buildFtracePacket(100L, GPU_USAGE_MODE_EVENT, "0")) // LOW
                    addPacket(buildFtracePacket(200L, GPU_USAGE_MODE_EVENT, "1")) // HIGH
                }
                .build()
        assertThat(trace.getGpuUsageTimeline())
            .containsExactly(
                GpuUsageEvent(100L, Mode.LOW_GPU_USAGE),
                GpuUsageEvent(200L, Mode.HIGH_GPU_USAGE),
            )
            .inOrder()
    }

    @Test
    fun getGpuUsageTimeline_malformedEvent_throws() {
        val trace = buildTraceWithFtraceEvent(GPU_USAGE_MODE_EVENT, "invalid")
        assertThrows(IllegalArgumentException::class.java) { trace.getGpuUsageTimeline() }
    }

    @Test
    fun counterMatchesGpuUtilisation_emptyTimeline_returnsFalse() {
        val counterSpec = GpuCounterSpec.newBuilder().addNumeratorUnits(PERCENT).buildPartial()
        val counterValues = listOf(GpuCounterValue(100L, 10.0))
        val gpuUsageTimeline = emptyList<GpuUsageEvent>()
        assertThat(counterMatchesGpuUtilisation(counterSpec, counterValues, gpuUsageTimeline))
            .isFalse()
    }

    @Test
    fun counterMatchesGpuUtilisation_emptyCounters_returnsFalse() {
        val counterSpec = GpuCounterSpec.newBuilder().addNumeratorUnits(PERCENT).buildPartial()
        val counterValues = emptyList<GpuCounterValue>()
        val gpuUsageTimeline =
            listOf(
                GpuUsageEvent(100L, Mode.LOW_GPU_USAGE),
                GpuUsageEvent(200L, Mode.HIGH_GPU_USAGE),
            )
        assertThat(counterMatchesGpuUtilisation(counterSpec, counterValues, gpuUsageTimeline))
            .isFalse()
    }

    @Test
    fun counterMatchesGpuUtilisation_notEnoughValues_returnsFalse() {
        val counterSpec = GpuCounterSpec.newBuilder().addNumeratorUnits(PERCENT).buildPartial()
        val counterValues = listOf(GpuCounterValue(150L, 10.0))
        val gpuUsageTimeline =
            listOf(
                GpuUsageEvent(100L, Mode.LOW_GPU_USAGE),
                GpuUsageEvent(200L, Mode.HIGH_GPU_USAGE),
            )
        assertThat(counterMatchesGpuUtilisation(counterSpec, counterValues, gpuUsageTimeline))
            .isFalse()
    }

    @Test
    fun counterMatchesGpuUtilisation_highIsGreater_returnsTrue() {
        val counterSpec = GpuCounterSpec.newBuilder().addNumeratorUnits(PERCENT).buildPartial()
        val counterValues =
            listOf(
                GpuCounterValue(1L, 0.0), // LOW
                GpuCounterValue(99L, 0.0), // LOW
                GpuCounterValue(150L, 100.0), // HIGH
            )
        val gpuUsageTimeline =
            listOf(GpuUsageEvent(0L, Mode.LOW_GPU_USAGE), GpuUsageEvent(100L, Mode.HIGH_GPU_USAGE))

        assertThat(counterMatchesGpuUtilisation(counterSpec, counterValues, gpuUsageTimeline))
            .isTrue()
    }

    @Test
    fun counterMatchesGpuUtilisation_lowIsGreater_returnsFalse() {
        val counterSpec = GpuCounterSpec.newBuilder().addNumeratorUnits(PERCENT).buildPartial()
        val counterValues =
            listOf(
                GpuCounterValue(100L, 100.0), // LOW
                GpuCounterValue(150L, 0.0), // HIGH
            )
        val gpuUsageTimeline =
            listOf(GpuUsageEvent(0L, Mode.LOW_GPU_USAGE), GpuUsageEvent(100L, Mode.HIGH_GPU_USAGE))

        assertThat(counterMatchesGpuUtilisation(counterSpec, counterValues, gpuUsageTimeline))
            .isFalse()
    }

    @Test
    fun counterMatchesGpuUtilisation_averagesAreEqual_returnsFalse() {
        val counterSpec = GpuCounterSpec.newBuilder().addNumeratorUnits(PERCENT).buildPartial()
        val counterValues =
            listOf(
                GpuCounterValue(50L, 10.0),
                GpuCounterValue(150L, 10.0),
                GpuCounterValue(250L, 10.0),
            )
        val gpuUsageTimeline =
            listOf(
                GpuUsageEvent(0L, Mode.LOW_GPU_USAGE),
                GpuUsageEvent(100L, Mode.HIGH_GPU_USAGE),
                GpuUsageEvent(200L, Mode.LOW_GPU_USAGE),
            )

        assertThat(counterMatchesGpuUtilisation(counterSpec, counterValues, gpuUsageTimeline))
            .isFalse()
    }

    @Test
    fun counterMatchesGpuUtilisation_timeWeighted() {
        val counterSpec = GpuCounterSpec.newBuilder().addNumeratorUnits(PERCENT).buildPartial()
        // With simple averaging, low usage avg = 50 and high usage average is 50 => check fails.
        // With time-weighted averaging, low usage average is ((100*10)+(0*20)+(10*70))/100 = 17.
        // High usage average is ((10*10)+(90*90))/100 = 82 => check passes.
        val counterValues =
            listOf(
                GpuCounterValue(10L, 100.0),
                GpuCounterValue(30L, 0.0),
                GpuCounterValue(110L, 10.0),
                GpuCounterValue(200L, 90.0),
            )
        val gpuUsageTimeline =
            listOf(GpuUsageEvent(0L, Mode.LOW_GPU_USAGE), GpuUsageEvent(100L, Mode.HIGH_GPU_USAGE))
        assertThat(counterMatchesGpuUtilisation(counterSpec, counterValues, gpuUsageTimeline))
            .isTrue()
    }

    @Test
    fun buildConfig_withCountersOnly() {
        val counterIds = setOf(1, 2, 3)
        val period = Duration.ofMillis(5)
        val config =
            buildConfig(
                app = APP,
                traceDuration = TRACE_DURATION,
                counterIds = counterIds,
                counterPeriod = period,
                withRenderStages = false,
                withGpuFrequency = false,
                withCpuFrequency = false,
            )

        assertThat(config.durationMs).isEqualTo(TRACE_DURATION.toMillis().toInt())
        assertThat(config.buffersList[0].sizeKb).isEqualTo(TRACE_BUFFER_SIZE_KB)
        assertThat(config.producersList[0].shmSizeKb).isEqualTo(APP_BUFFER_SIZE_KB)
        assertThat(config.producersList[0].pageSizeKb).isEqualTo(APP_PAGE_SIZE_KB)
        assertThat(config.producersList[0].producerName).isEqualTo(APP)
        assertThat(config.dataSourcesList.map { it.config.name })
            .containsExactly(COUNTERS_SOURCE_NAME, FTRACE_SOURCE_NAME)

        val countersSource = config.dataSourcesList.find { it.config.name == COUNTERS_SOURCE_NAME }
        assertThat(countersSource!!.config.name).isEqualTo(COUNTERS_SOURCE_NAME)
        assertThat(countersSource.config.gpuCounterConfig.counterPeriodNs)
            .isEqualTo(period.toNanos())
        assertThat(countersSource.config.gpuCounterConfig.counterIdsList)
            .containsExactlyElementsIn(counterIds)

        val ftraceSource = config.dataSourcesList.find { it.config.name == FTRACE_SOURCE_NAME }
        assertThat(ftraceSource!!.config.ftraceConfig.ftraceEventsList)
            .doesNotContain(GPU_FREQ_FTRACE)
        assertThat(ftraceSource.config.ftraceConfig.atraceAppsList).contains(APP)
    }

    @Test
    fun buildConfig_withGpuFrequencyAndRenderStages() {
        val counterIds = emptySet<Int>()
        val period = Duration.ofMillis(5)
        val config =
            buildConfig(
                app = APP,
                traceDuration = TRACE_DURATION,
                counterIds = counterIds,
                counterPeriod = period,
                withRenderStages = true,
                withGpuFrequency = true,
                withCpuFrequency = false,
            )

        assertThat(config.dataSourcesList.map { it.config.name })
            .containsExactly(FTRACE_SOURCE_NAME, STAGES_SOURCE_NAME)

        val ftraceSource = config.dataSourcesList.find { it.config.name == FTRACE_SOURCE_NAME }
        assertThat(ftraceSource!!.config.ftraceConfig.ftraceEventsList).contains(GPU_FREQ_FTRACE)
        assertThat(ftraceSource.config.ftraceConfig.atraceAppsList).contains(APP)

        val stagesSource = config.dataSourcesList.find { it.config.name == STAGES_SOURCE_NAME }
        assertThat(stagesSource).isNotNull()
    }

    @Test
    fun buildConfig_withGpuAndCpuFrequencies() {
        val counterIds = emptySet<Int>()
        val period = Duration.ofMillis(5)
        val config =
            buildConfig(
                app = APP,
                traceDuration = TRACE_DURATION,
                counterIds = counterIds,
                counterPeriod = period,
                withRenderStages = false,
                withGpuFrequency = true,
                withCpuFrequency = true,
            )
        val ftraceSource = config.dataSourcesList.find { it.config.name == FTRACE_SOURCE_NAME }
        assertThat(ftraceSource!!.config.ftraceConfig.ftraceEventsList).contains(GPU_FREQ_FTRACE)
        assertThat(ftraceSource!!.config.ftraceConfig.ftraceEventsList).contains(CPU_FREQ_FTRACE)
    }

    @Test
    fun buildConfig_withCpuScheduling() {
        val config =
            buildConfig(app = APP, traceDuration = TRACE_DURATION, withCpuScheduling = true)
        val ftraceSource = config.dataSourcesList.find { it.config.name == FTRACE_SOURCE_NAME }
        assertThat(ftraceSource!!.config.ftraceConfig.ftraceEventsList).contains(CPU_SCHED_FTRACE)
    }

    @Test
    fun buildConfig_withAllOptions() {
        val counterIds = setOf(1)
        val period = Duration.ofMillis(5)
        val config =
            buildConfig(
                app = APP,
                traceDuration = TRACE_DURATION,
                counterIds = counterIds,
                counterPeriod = period,
                withRenderStages = true,
                withGpuFrequency = true,
                withCpuFrequency = true,
                withCpuScheduling = true,
            )

        assertThat(config.dataSourcesList.map { it.config.name })
            .containsExactly(COUNTERS_SOURCE_NAME, FTRACE_SOURCE_NAME, STAGES_SOURCE_NAME)
        val ftraceSource = config.dataSourcesList.find { it.config.name == FTRACE_SOURCE_NAME }
        assertThat(ftraceSource!!.config.ftraceConfig.ftraceEventsList).contains(CPU_SCHED_FTRACE)
    }

    @Test
    fun calculateMostCommonIntervalNs_emptyList_throws() {
        val list = emptyList<Long>()
        assertThrows(IllegalArgumentException::class.java) {
            calculateMostCommonIntervalNs(list, 10)
        }
    }

    @Test
    fun calculateMostCommonIntervalNs_singleElement_throws() {
        val list = listOf(100L)
        assertThrows(IllegalArgumentException::class.java) {
            calculateMostCommonIntervalNs(list, 10)
        }
    }

    @Test
    fun calculateMostCommonIntervalNs_zeroBucketSize_throws() {
        val list = listOf(100L, 200L)
        assertThrows(IllegalArgumentException::class.java) {
            calculateMostCommonIntervalNs(list, 0)
        }
    }

    @Test
    fun calculateMostCommonIntervalNs_returnsMostFrequentBucket() {
        val list = listOf(0L, 10L, 20L, 40L)
        assertThat(calculateMostCommonIntervalNs(list, 10)).isEqualTo(10L)
    }

    @Test
    fun calculateMostCommonIntervalNs_handlesJitter() {
        val list = listOf(0L, 11L, 20L, 30L, 55L)
        assertThat(calculateMostCommonIntervalNs(list, 10)).isEqualTo(10L)
    }

    private fun buildTraceWithFtraceEvent(eventName: String, value: String): Trace {
        return Trace.newBuilder()
            .apply { addPacket(buildFtracePacket(1L, eventName, value)) }
            .build()
    }

    private fun buildFtracePacket(timestamp: Long, eventName: String, value: String): TracePacket {
        return TracePacket.newBuilder()
            .apply {
                setFtraceEvents(
                    FtraceEventBundle.newBuilder().apply {
                        addEvent(
                            FtraceEvent.newBuilder().apply {
                                setTimestamp(timestamp)
                                setPrint(PrintFtraceEvent.newBuilder().setBuf("$eventName|$value"))
                            }
                        )
                    }
                )
            }
            .build()
    }
}

class GpuCountersTest {
    @Test
    fun constructor_emptyTrace_initializesEmpty() {
        val trace = Trace.newBuilder().build()

        val gpuCounters = GpuCounters(trace)

        assertThat(gpuCounters.counterSpecs).isEmpty()
        assertThat(gpuCounters.counterValues).isEmpty()
        assertThat(gpuCounters.counterDescriptorError).isEmpty()
    }

    @Test
    fun constructor_noGpuCounterEvents_initializesEmpty() {
        val trace =
            Trace.newBuilder()
                .apply {
                    addPacket(TracePacket.newBuilder().setTimestamp(1)) // Some other packet
                }
                .build()

        val gpuCounters = GpuCounters(trace)

        assertThat(gpuCounters.counterSpecs).isEmpty()
        assertThat(gpuCounters.counterValues).isEmpty()
        assertThat(gpuCounters.counterDescriptorError).isEmpty()
    }

    @Test
    fun constructor_extractsNamesAndValues() {
        val trace =
            Trace.newBuilder()
                .apply {
                    addPacket(
                        TracePacket.newBuilder().apply {
                            setGpuCounterEvent(
                                GpuCounterEvent.newBuilder().apply {
                                    setCounterDescriptor(
                                        GpuCounterDescriptor.newBuilder().apply {
                                            addSpecs(
                                                GpuCounterSpec.newBuilder()
                                                    .setCounterId(10)
                                                    .setName("CounterA")
                                            )
                                            addSpecs(
                                                GpuCounterSpec.newBuilder()
                                                    .setCounterId(20)
                                                    .setName("CounterB")
                                            )
                                        }
                                    )
                                }
                            )
                        }
                    )
                    // Note the packets are out of order
                    addPacket(buildCounterPacket(200L, 20, 22.0))
                    addPacket(buildCounterPacket(100L, 10, 11.0))
                    addPacket(buildCounterPacket(400L, 10, 12.0))
                }
                .build()

        val gpuCounters = GpuCounters(trace)

        assertThat(gpuCounters.counterDescriptorError).isEmpty()
        assertThat(gpuCounters.counterSpecs)
            .containsExactly(
                10,
                GpuCounterSpec.newBuilder().setCounterId(10).setName("CounterA").build(),
                20,
                GpuCounterSpec.newBuilder().setCounterId(20).setName("CounterB").build(),
            )
        assertThat(gpuCounters.counterValues.keys).containsExactly(10, 20)
        assertThat(gpuCounters.counterValues[10])
            .containsExactly(GpuCounterValue(100L, 11.0), GpuCounterValue(400L, 12.0))
            .inOrder()
        assertThat(gpuCounters.counterValues[20])
            .containsExactly(GpuCounterValue(200L, 22.0))
            .inOrder()
        assertThat(gpuCounters.eventTimestampsNs).containsExactly(100L, 200L, 400L).inOrder()
    }

    @Test
    fun constructor_descriptorErrors_noDescriptor() {
        val trace =
            Trace.newBuilder()
                .apply {
                    addPacket(buildCounterPacket(100L, 10, 11.0))
                    addPacket(
                        TracePacket.newBuilder().setGpuCounterEvent(GpuCounterEvent.newBuilder())
                    )
                }
                .build()

        val gpuCounters = GpuCounters(trace)

        assertThat(gpuCounters.counterDescriptorError)
            .isEqualTo("first counter event must contain a descriptor")
    }

    @Test
    fun constructor_descriptorErrors_noSpecs() {
        val trace =
            Trace.newBuilder()
                .apply {
                    addPacket(
                        TracePacket.newBuilder().apply {
                            setGpuCounterEvent(
                                GpuCounterEvent.newBuilder()
                                    .setCounterDescriptor(GpuCounterDescriptor.newBuilder())
                            )
                        }
                    )
                }
                .build()

        val gpuCounters = GpuCounters(trace)

        assertThat(gpuCounters.counterDescriptorError).isEqualTo("descriptor contains no specs")
    }

    @Test
    fun constructor_descriptorErrors_specMissingName() {
        val trace =
            Trace.newBuilder()
                .apply {
                    addPacket(
                        TracePacket.newBuilder().apply {
                            setGpuCounterEvent(
                                GpuCounterEvent.newBuilder().apply {
                                    setCounterDescriptor(
                                        GpuCounterDescriptor.newBuilder().apply {
                                            addSpecs(GpuCounterSpec.newBuilder().setCounterId(10))
                                        }
                                    )
                                }
                            )
                        }
                    )
                }
                .build()
        val gpuCounters = GpuCounters(trace)
        assertThat(gpuCounters.counterDescriptorError)
            .isEqualTo("missing or empty name for counter id 10")
    }

    @Test
    fun constructor_handlesClockSync() {
        val trace =
            Trace.newBuilder()
                .apply {
                    addPacket(
                        TracePacket.newBuilder().apply {
                            setClockSnapshot(
                                ClockSnapshot.newBuilder().apply {
                                    addClocks(
                                        ClockSnapshot.Clock.newBuilder()
                                            .setClockId(BuiltinClock.BUILTIN_CLOCK_BOOTTIME.number)
                                            .setTimestamp(10L)
                                    )
                                    addClocks(
                                        ClockSnapshot.Clock.newBuilder()
                                            .setClockId(BuiltinClock.BUILTIN_CLOCK_UNKNOWN.number)
                                            .setTimestamp(100L)
                                    )
                                }
                            )
                        }
                    )
                    addPacket(
                        TracePacket.newBuilder().apply {
                            setClockSnapshot(
                                ClockSnapshot.newBuilder().apply {
                                    addClocks(
                                        ClockSnapshot.Clock.newBuilder()
                                            .setClockId(BuiltinClock.BUILTIN_CLOCK_BOOTTIME.number)
                                            .setTimestamp(20L)
                                    )
                                    addClocks(
                                        ClockSnapshot.Clock.newBuilder()
                                            .setClockId(BuiltinClock.BUILTIN_CLOCK_UNKNOWN.number)
                                            .setTimestamp(200L)
                                    )
                                }
                            )
                        }
                    )
                    // Counter packet with a secondary clock id
                    addPacket(
                        TracePacket.newBuilder().apply {
                            setTimestamp(150L)
                            setTimestampClockId(BuiltinClock.BUILTIN_CLOCK_UNKNOWN.number)
                            setGpuCounterEvent(
                                GpuCounterEvent.newBuilder().apply {
                                    addCounters(
                                        GpuCounterEvent.GpuCounter.newBuilder()
                                            .setCounterId(10)
                                            .setIntValue(123)
                                    )
                                }
                            )
                        }
                    )
                }
                .build()

        val gpuCounters = GpuCounters(trace)

        assertThat(gpuCounters.counterValues[10]).containsExactly(GpuCounterValue(60L, 123.0))
    }

    private fun buildCounterPacket(timestamp: Long, counterId: Int, value: Double): TracePacket {
        return TracePacket.newBuilder()
            .apply {
                setTimestamp(timestamp)
                setGpuCounterEvent(
                    GpuCounterEvent.newBuilder().apply {
                        addCounters(
                            GpuCounterEvent.GpuCounter.newBuilder().apply {
                                setCounterId(counterId)
                                setDoubleValue(value)
                            }
                        )
                    }
                )
            }
            .build()
    }
}
