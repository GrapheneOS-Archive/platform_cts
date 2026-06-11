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

#include <android/memory_budget_manager.h>
#include <gtest/gtest.h>
#include <unistd.h>

#include <string>

static std::string readMemEventsAndCloseFd(int fd) {
    char buf[4096];
    ssize_t bytesRead = pread(fd, buf, sizeof(buf) - 1, 0);
    close(fd);
    if (bytesRead < 0) {
        return "";
    }
    buf[bytesRead] = '\0';
    return std::string(buf);
}

TEST(NativeMemoryBudgetManagerTest, testGetPackageCurrentUsageBytes) {
    long bytes = AMemoryBudgetManager_getPackageCurrentUsageBytes();
    EXPECT_GT(bytes, 0);
}

TEST(NativeMemoryBudgetManagerTest, testGetProcessCurrentUsageBytes) {
    long bytes = AMemoryBudgetManager_getProcessCurrentUsageBytes();
    EXPECT_GT(bytes, 0);
}

TEST(NativeMemoryBudgetManagerTest, testGetPackageMemoryPressureFdContent) {
    int fd = AMemoryBudgetManager_getPackageMemoryEventsFd();
    ASSERT_GE(fd, 0);
    std::string content = readMemEventsAndCloseFd(fd);
    EXPECT_FALSE(content.empty());
}

TEST(NativeMemoryBudgetManagerTest, testGetProcessMemoryPressureFdContent) {
    int fd = AMemoryBudgetManager_getProcessMemoryEventsFd();
    ASSERT_GE(fd, 0);
    std::string content = readMemEventsAndCloseFd(fd);
    EXPECT_FALSE(content.empty());
}
