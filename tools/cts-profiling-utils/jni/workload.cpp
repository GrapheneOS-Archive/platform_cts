/*
 * Copyright 2026 The Android Open Source Project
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

#include "workload.h"

#include <android/log.h>
#include <android/trace.h>
#include <unistd.h>

#include <chrono>
#include <cmath>
#include <cstdlib>

constexpr double kCalibrationDurationMs = 5000.0;

Workload::Workload(VulkanRenderer& renderer, bool cpuWorkloadsEnabled, bool gpuWorkloadsEnabled,
                   int frameDurationMs)
      : mRenderer(renderer),
        mCpuWorkloadsEnabled(cpuWorkloadsEnabled),
        mGpuWorkloadsEnabled(gpuWorkloadsEnabled),
        mFrameDurationMs(frameDurationMs) {
    ATrace_beginAsyncSection("CALIBRATION", mTopLevelAtraceId);
    if (mCpuWorkloadsEnabled) {
        executeMode(Mode::CALIBRATE_CPU);
    }
    if (mGpuWorkloadsEnabled) {
        executeMode(Mode::CALIBRATE_GPU);
    }
    ATrace_endAsyncSection("CALIBRATION", mTopLevelAtraceId);
}

// A function designed to waste CPU cycles without being optimized away.
void Workload::burnCpu(int iterations, const char* name) {
    int32_t cookie =
            std::chrono::high_resolution_clock::now().time_since_epoch().count() % 1000000000;
    ATrace_beginAsyncSection(name, cookie);
    volatile double result = 0.0; // 'volatile' prevents the compiler from skipping this.
    for (int i = 0; i < iterations; ++i) {
        // Heavy floating point math (expensive).
        result += std::sin(i) * std::cos(i) + std::sqrt(i + 1.0);
    }
    ATrace_endAsyncSection(name, cookie);
}

void Workload::executeMode(Mode mode) {
    switch (mode) {
        case Mode::CALIBRATE_CPU:
            // Calibrate work item size.
            mCpuWorkItemSize = 100;
            {
                auto cpuCalibrationStart = std::chrono::high_resolution_clock::now();
                while (true) {
                    auto start = std::chrono::high_resolution_clock::now();
                    burnCpu(mCpuWorkItemSize, "CPU_work_item_calibration");
                    auto end = std::chrono::high_resolution_clock::now();
                    double lastFrameDurationMs =
                            std::chrono::duration<double, std::milli>(end - start).count();

                    // Shift CPU work item size at most 20% at a time towards the desired frame
                    // duration.
                    mCpuWorkItemSize *= 0.8 + 0.2 * mFrameDurationMs / lastFrameDurationMs;

                    if (std::chrono::duration<double, std::milli>(end - cpuCalibrationStart)
                                .count() >= kCalibrationDurationMs) {
                        break;
                    }
                }
            }
            break;
        case Mode::CALIBRATE_GPU:
            // Calibrate triangle count.
            mTrianglesCount = 1;
            {
                auto gpuCalibrationStart = std::chrono::high_resolution_clock::now();
                while (true) {
                    auto start = std::chrono::high_resolution_clock::now();
                    mRenderer.render(mTrianglesCount);
                    auto end = std::chrono::high_resolution_clock::now();
                    double lastFrameDurationMs =
                            std::chrono::duration<double, std::milli>(end - start).count();

                    // Shift triangles count at most 20% at a time towards the desired frame
                    // duration.
                    mTrianglesCount *= 0.8 + 0.2 * mFrameDurationMs / lastFrameDurationMs;

                    if (std::chrono::duration<double, std::milli>(end - gpuCalibrationStart)
                                .count() >= kCalibrationDurationMs) {
                        break;
                    }
                }
            }
            break;
        case Mode::CPU_HIGH_USAGE_MAIN_THREAD:
            if (!mCpuWorkloadsEnabled) {
                __android_log_print(ANDROID_LOG_FATAL, "ProfilerWorkload",
                                    "CPU workloads are not enabled.");
                abort();
            }
            burnCpu(mCpuWorkItemSize, "CPU_work_item_MT");
            break;
        case Mode::GPU_HIGH_USAGE:
            if (!mGpuWorkloadsEnabled) {
                __android_log_print(ANDROID_LOG_FATAL, "ProfilerWorkload",
                                    "GPU workloads are not enabled.");
                abort();
            }
            mRenderer.render(mTrianglesCount);
            break;
        case Mode::IDLE:
            usleep(mFrameDurationMs * 1000);
            break;
    }
}

void Workload::runScenario(const std::vector<std::pair<Mode, int>>& scenario) {
    ATrace_beginAsyncSection("PERFORMANCE_SCENARIO_RUN", mTopLevelAtraceId);
    for (auto it = scenario.begin(); it != scenario.end(); ++it) {
        for (int i = 0; i < it->second; ++i) {
            executeMode(it->first);
        }
    }
    ATrace_endAsyncSection("PERFORMANCE_SCENARIO_RUN", mTopLevelAtraceId);
    mTopLevelAtraceId++;
}
