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

#pragma once

#include <utility>
#include <vector>

#include "vulkan_renderer.h"

enum class Mode {
    CALIBRATE_CPU,
    CALIBRATE_GPU,
    CPU_HIGH_USAGE_MAIN_THREAD,
    GPU_HIGH_USAGE,
    IDLE,
};

class Workload {
public:
    Workload(VulkanRenderer& renderer, bool cpuWorkloadsEnabled, bool gpuWorkloadsEnabled,
             int workloadDurationMs);

    void runScenario(const std::vector<std::pair<Mode, int>>& scenario);

private:
    void burnCpu(int iterations, const char* name);
    void executeMode(Mode mode);

    VulkanRenderer& mRenderer;
    bool mCpuWorkloadsEnabled;
    bool mGpuWorkloadsEnabled;
    int mWorkloadDurationMs;
    int mCpuWorkItemSize = 1;
    int mTrianglesCount = 1;
    int mTopLevelAtraceId = 0;
};
