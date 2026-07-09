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

#include <android/log.h>
#include <android/memory_budget_manager.h>
#include <errno.h>
#include <gtest/gtest.h>
#include <inttypes.h>
#include <jni.h>
#include <nativehelper/scoped_local_ref.h>
#include <nativetesthelper_jni/utils.h>
#include <unistd.h>

#include <algorithm>
#include <condition_variable>
#include <cstdint>
#include <mutex>
#include <string>
#include <thread>

#define LOG_TAG "NativeMemoryBudgetManagerTest"
#define ALOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

struct WatcherTestContext {
    std::mutex mutex;
    std::condition_variable cv;
    bool callback_called = false;
    int callback_count = 0;
    AMemoryBudgetEvent last_events = {};
    int32_t last_event_mask = 0;

    ALooper* looper = nullptr;
    AMemoryBudgetWatcher* watcher = nullptr;
    std::thread looper_thread;
    std::atomic<bool> stop_requested = false;
    void* allocated_ptr = nullptr;
    size_t allocated_size = 0;
    uint32_t debounce_ms = 0;
    int32_t input_mask;
};

static WatcherTestContext gContext;

/**
 * This is the callback we supply to AMemoryBudgetWatcher_create(). It will record
 * whether the callback was called and the number of times it was called.
 */
static void testWatcherCallback(int32_t event_mask, const AMemoryBudgetEvent* events,
                                void* userdata) {
    WatcherTestContext* ctx = static_cast<WatcherTestContext*>(userdata);
    std::unique_lock<std::mutex> lock(ctx->mutex);
    ctx->callback_called = true;
    ctx->callback_count++;
    ctx->last_event_mask = event_mask;
    if (events) {
        ctx->last_events = *events;
    }
    ctx->cv.notify_all();
}

/**
 * Run from startWatcherTest, this is responsible for preparing a looper, attaching memory.events
 * fds to it via AMemoryBudgetWatcher_create() then running the looper until
 * testWatcherCallback() sees an event. Upon test completion we tear down the watcher context.
 */
static void looperThreadFunc(WatcherTestContext* ctx) {
    ctx->looper = ALooper_prepare(ALOOPER_PREPARE_ALLOW_NON_CALLBACKS);
    if (!ctx->looper) {
        ALOGE("ALooper_prepare failed");
        return;
    }

    ctx->watcher = AMemoryBudgetWatcher_create(ctx->looper, ctx->input_mask, ctx->debounce_ms,
                                               testWatcherCallback, ctx);

    if (!ctx->watcher) {
        ALOGE("AMemoryBudgetWatcher_create failed");
        return;
    }

    while (!ctx->stop_requested) {
        ALooper_pollOnce(100, nullptr, nullptr, nullptr);
    }

    AMemoryBudgetWatcher_destroy(ctx->watcher);
    ctx->watcher = nullptr;
}

/**
 * Sets up our global context then starts a looper thread.
 */
static void startWatcherTest(uint32_t debounceMs, int32_t input_mask) {
    std::unique_lock<std::mutex> lock(gContext.mutex);
    gContext.callback_called = false;
    gContext.callback_count = 0;
    gContext.stop_requested = false;
    gContext.last_event_mask = 0;
    gContext.last_events = {};
    gContext.debounce_ms = debounceMs;
    gContext.input_mask = input_mask;
    gContext.looper_thread = std::thread(looperThreadFunc, &gContext);
}

/**
 * Waits for the AMemoryBudgetWatcherCallback to fire then
 * exits so the main test function can continue.
 */
static bool waitCallback(int64_t timeoutMs) {
    std::unique_lock<std::mutex> lock(gContext.mutex);
    if (gContext.callback_called) {
        return true;
    }
    gContext.cv.wait_for(lock, std::chrono::milliseconds(timeoutMs),
                         [] { return gContext.callback_called; });
    return gContext.callback_called;
}

static bool waitCallbackCount(int expectedCount, int64_t timeoutMs) {
    std::unique_lock<std::mutex> lock(gContext.mutex);
    if (gContext.callback_count >= expectedCount) {
        return true;
    }
    gContext.cv.wait_for(lock, std::chrono::milliseconds(timeoutMs),
                         [expectedCount] { return gContext.callback_count >= expectedCount; });
    return gContext.callback_count >= expectedCount;
}

static void stopWatcherTest() {
    {
        std::unique_lock<std::mutex> lock(gContext.mutex);
        gContext.stop_requested = true;
    }
    if (gContext.looper_thread.joinable()) {
        gContext.looper_thread.join();
    }
}

class StartWatcherTestWrapper {
public:
    StartWatcherTestWrapper(uint32_t debounceMs, int32_t input_mask) {
        startWatcherTest(debounceMs, input_mask);
    }

    ~StartWatcherTestWrapper() { stopWatcherTest(); }
};

static int getCallbackCount() {
    std::unique_lock<std::mutex> lock(gContext.mutex);
    return gContext.callback_count;
}

static void allocateMemory(int mb) {
    std::unique_lock<std::mutex> lock(gContext.mutex);
    if (gContext.allocated_ptr) {
        free(gContext.allocated_ptr);
        gContext.allocated_ptr = nullptr;
    }
    size_t bytes = static_cast<size_t>(mb) * 1024 * 1024;
    void* ptr = malloc(bytes);
    ASSERT_NE(ptr, nullptr) << "allocateMemory malloc of " << mb << " MB failed";
    memset(ptr, 1, bytes);
    gContext.allocated_ptr = ptr;
    gContext.allocated_size = bytes;
}

static void freeMemory() {
    std::unique_lock<std::mutex> lock(gContext.mutex);
    if (gContext.allocated_ptr) {
        free(gContext.allocated_ptr);
        gContext.allocated_ptr = nullptr;
        gContext.allocated_size = 0;
    }
}

class AllocatedMemoryWrapper {
public:
    AllocatedMemoryWrapper() = default;

    explicit AllocatedMemoryWrapper(int mb) { allocate(mb); }

    ~AllocatedMemoryWrapper() { freeMemory(); }

    void allocate(int mb) { allocateMemory(mb); }
};

static JNIEnv* getJniEnv() {
    JavaVM* vm = GetJavaVM();
    if (!vm) {
        return nullptr;
    }
    JNIEnv* env = nullptr;
    jint result = vm->GetEnv((void**)&env, JNI_VERSION_1_6);
    if (result == JNI_EDETACHED) {
        if (vm->AttachCurrentThread(&env, nullptr) != 0) {
            return nullptr;
        }
    }
    return env;
}

static std::string runShellCommand(const std::string& cmd) {
    JNIEnv* env = getJniEnv();
    if (!env) {
        return "Failed to get JNIEnv";
    }

    ScopedLocalRef<jclass>
            registryClass(env,
                          env->FindClass("androidx/test/platform/app/InstrumentationRegistry"));
    if (registryClass == nullptr) {
        env->ExceptionClear();
        registryClass.reset(env->FindClass("android/support/test/InstrumentationRegistry"));
    }
    if (registryClass == nullptr) {
        return "Failed to find InstrumentationRegistry class";
    }

    jmethodID getInstrumentationMethod =
            env->GetStaticMethodID(registryClass.get(), "getInstrumentation",
                                   "()Landroid/app/Instrumentation;");
    if (!getInstrumentationMethod) {
        return "Failed to find getInstrumentation method";
    }

    ScopedLocalRef<jobject> instrumentation(env,
                                            env->CallStaticObjectMethod(registryClass.get(),
                                                                        getInstrumentationMethod));
    if (instrumentation == nullptr) {
        return "Failed to get Instrumentation instance";
    }

    ScopedLocalRef<jclass> instrumentationClass(env, env->GetObjectClass(instrumentation.get()));
    jmethodID getUiAutomationMethod =
            env->GetMethodID(instrumentationClass.get(), "getUiAutomation",
                             "()Landroid/app/UiAutomation;");
    if (!getUiAutomationMethod) {
        return "Failed to find getUiAutomation method";
    }

    ScopedLocalRef<jobject> uiAutomation(env,
                                         env->CallObjectMethod(instrumentation.get(),
                                                               getUiAutomationMethod));
    if (uiAutomation == nullptr) {
        return "Failed to get UiAutomation instance";
    }

    ScopedLocalRef<jclass> uiAutomationClass(env, env->GetObjectClass(uiAutomation.get()));
    jmethodID executeShellCommandMethod =
            env->GetMethodID(uiAutomationClass.get(), "executeShellCommand",
                             "(Ljava/lang/String;)Landroid/os/ParcelFileDescriptor;");
    if (!executeShellCommandMethod) {
        return "Failed to find executeShellCommand method";
    }

    ScopedLocalRef<jstring> jCmd(env, env->NewStringUTF(cmd.c_str()));
    ScopedLocalRef<jobject> pfd(env,
                                env->CallObjectMethod(uiAutomation.get(), executeShellCommandMethod,
                                                      jCmd.get()));
    if (pfd == nullptr) {
        return "Failed to execute shell command (null PFD)";
    }

    ScopedLocalRef<jclass> pfdClass(env, env->GetObjectClass(pfd.get()));
    jmethodID getFdMethod = env->GetMethodID(pfdClass.get(), "getFd", "()I");
    if (!getFdMethod) {
        return "Failed to find getFd method";
    }

    int fd = env->CallIntMethod(pfd.get(), getFdMethod);
    if (fd < 0) {
        return "Invalid fd from PFD";
    }

    char buf[4096];
    std::string result = "";
    while (true) {
        ssize_t bytesRead = read(fd, buf, sizeof(buf));
        if (bytesRead <= 0) {
            break;
        }
        result.append(buf, bytesRead);
    }

    jmethodID closeMethod = env->GetMethodID(pfdClass.get(), "close", "()V");
    if (closeMethod) {
        env->CallVoidMethod(pfd.get(), closeMethod);
    }

    return result;
}

class SetMemoryBudgetWrapper {
private:
    pid_t pid;
    char cmd[128];

public:
    SetMemoryBudgetWrapper(void) { pid = getpid(); }

    void setMemoryBudget(int32_t limitMb) {
        snprintf(cmd, sizeof(cmd), "am memory-limiter manual %d %d", pid, limitMb);
        runShellCommand(cmd);
    }

    ~SetMemoryBudgetWrapper() {
        snprintf(cmd, sizeof(cmd), "am memory-limiter manual %d none", pid);
        runShellCommand(cmd);
    }
};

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

class NativeMemoryBudgetManagerTest : public ::testing::Test {
protected:
    void SetUp() override {
        long bytes = AMemoryBudgetManager_getProcessCurrentUsageBytes();
        if (bytes == -ENOTSUP) {
            GTEST_SKIP() << "Memory budget manager not supported on this device";
        }
    }
};

/**
 * Test basic usage of AMemoryBudgetManager_getPackageCurrentUsageBytes
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetPackageCurrentUsageBytes) {
    long bytes = AMemoryBudgetManager_getPackageCurrentUsageBytes();
    EXPECT_GT(bytes, 0);
}

/**
 * Test basic usage of AMemoryBudgetManager_getProcessCurrentUsageBytes
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetProcessCurrentUsageBytes) {
    long bytes = AMemoryBudgetManager_getProcessCurrentUsageBytes();
    EXPECT_GT(bytes, 0);
}

/**
 * Test that we can get the package memory.events fd and read it into a string.
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetPackageMemoryPressureFdContent) {
    int fd = AMemoryBudgetManager_getPackageMemoryEventsFd();
    ASSERT_GE(fd, 0);
    std::string content = readMemEventsAndCloseFd(fd);
    EXPECT_FALSE(content.empty());
}

/**
 * Test that we can get the process memory.events and fd read it into a string.
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetProcessMemoryPressureFdContent) {
    int fd = AMemoryBudgetManager_getProcessMemoryEventsFd();
    ASSERT_GE(fd, 0);
    std::string content = readMemEventsAndCloseFd(fd);
    EXPECT_FALSE(content.empty());
}

static int nativeTestParseEvents(int fd) {
    if (fd < 0) {
        ALOGE("nativeTestParseEvents: got invalid fd: %d", fd);
        return -1;
    }
    AMemoryBudgetEvent events;
    int ret = AMemoryBudgetEvent_parseEvents(fd, &events);
    close(fd);
    if (ret != 0) {
        ALOGE("AMemoryBudgetEvent_parseEvents failed with: %d", ret);
        return ret;
    }
    if (events.low < 0 || events.high < 0 || events.max < 0 || events.oom < 0 ||
        events.oom_kill < 0) {
        ALOGE("Parsed events have negative values: low=%" PRId64 " high=%" PRId64 " max=%" PRId64
              " oom=%" PRId64 " oom_kill=%" PRId64,
              events.low, events.high, events.max, events.oom, events.oom_kill);
        return -2;
    }
    ALOGI("Parsed events: low=%" PRId64 " high=%" PRId64 " max=%" PRId64 " oom=%" PRId64
          " oom_kill=%" PRId64,
          events.low, events.high, events.max, events.oom, events.oom_kill);
    return 0;
}

/**
 * Test AMemoryBudgetEvent_parseEvents() directly by feeding
 * it the package memory.events fd and ensuring the resulting AMemoryBudgetEvent
 * struct has values which make sense.
 */
TEST_F(NativeMemoryBudgetManagerTest, testParsePackageEvents) {
    int fd = AMemoryBudgetManager_getPackageMemoryEventsFd();
    EXPECT_EQ(nativeTestParseEvents(fd), 0);
}

/**
 * Test AMemoryBudgetEvent_parseEvents() directly by feeding
 * it the process memory.events fd and ensuring the resulting AMemoryBudgetEvent
 * struct has values which make sense.
 */
TEST_F(NativeMemoryBudgetManagerTest, testParseProcessEvents) {
    int fd = AMemoryBudgetManager_getProcessMemoryEventsFd();
    EXPECT_EQ(nativeTestParseEvents(fd), 0);
}

constexpr int kWatcherWaitCallbackTimeoutMs = 7000;
constexpr int kWatcherNoDebounceMs = 0;

/**
 * AMemoryBudgetWatcher_create() has a Looper callback which is repsonsbile for delivering
 * user notification of budget breach by firing a user supplied callback. This test verifies that
 * AMemoryBudgetWatcher is correctly firing that callback on budget breach.
 *
 * We first take our baseline memory usage, then set a budget that's 10Mb larger. Then we start
 * the looper thread. Afterwards the budget is intentionally breached and we wait to see our
 * callback fired. Once the callback is fired we end the test and re-set our budget.
 */
static void testWatcherCallbackOnBudgetBreach(long baselineBytes, int32_t input_mask) {
    ASSERT_GT(baselineBytes, 0);
    int baselineMb = static_cast<int>(baselineBytes / (1024 * 1024));

    int limitMb = std::max(40, baselineMb + 10);
    SetMemoryBudgetWrapper memoryBudgetWrapper;
    memoryBudgetWrapper.setMemoryBudget(limitMb);

    StartWatcherTestWrapper watcherTestWrapper(kWatcherNoDebounceMs, input_mask);

    int allocMb = limitMb + 30;
    AllocatedMemoryWrapper memoryWrapper(allocMb);

    bool triggered = waitCallback(kWatcherWaitCallbackTimeoutMs);
    EXPECT_TRUE(triggered) << "Watcher callback was not triggered on budget breach";
}

/**
 * Test that the users AMemoryBudgetWatcher_onEventsCallback is fired when we breach
 * our package budget. See testWatcherCallbackOnBudgetBreach() for more details.
 */
TEST_F(NativeMemoryBudgetManagerTest, testWatcherCallbackOnProcessBudgetBreach) {
    testWatcherCallbackOnBudgetBreach(AMemoryBudgetManager_getProcessCurrentUsageBytes(),
                                      AMEMORY_BUDGET_MANAGER_EVENT_PROCESS);
}

/**
 * Test that the users AMemoryBudgetWatcher_onEventsCallback is fired when we breach
 * our process budget. See testWatcherCallbackOnBudgetBreach() for more details.
 */
TEST_F(NativeMemoryBudgetManagerTest, testWatcherCallbackOnPackageBudgetBreach) {
    testWatcherCallbackOnBudgetBreach(AMemoryBudgetManager_getPackageCurrentUsageBytes(),
                                      AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE);
}

/**
 * Test that the users AMemoryBudgetWatcher_onEventsCallback is fired when we breach
 * either of our package or process budget. See testWatcherCallbackOnBudgetBreach() for more
 * details.
 */
TEST_F(NativeMemoryBudgetManagerTest, testWatcherCallbackOnPackageAndProcessBudgetBreach) {
    testWatcherCallbackOnBudgetBreach(AMemoryBudgetManager_getPackageCurrentUsageBytes(),
                                      AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE |
                                              AMEMORY_BUDGET_MANAGER_EVENT_PROCESS);
}

constexpr int kWatcherDebounceMs = 3000;
constexpr int kDebounceInitialSleepMs = 1500;
constexpr int kDebounceBetweenChecksSleepMs = 2000;
constexpr int kDebouncePollIntervalSec = 1;
constexpr int kDebounceMaxPollIterations = 10;

/**
 * AMemoryBudgetWatcher_create() has a Looper callback which is repsonsbile for delivering
 * user notification of budget breach by firing a user supplied callback. The callback can
 * optionally be debounced. This test verifies that AMemoryBudgetWatcher is firing that
 * callback on budget breach but no more often than the debounce interval. We also verify that
 * the callback is correctly called when the debounce window has expired.
 *
 * We first take our baseline memory usage, then set a budget that's 10Mb larger. Then we start
 * the looper thread. Afterwards the budget is intentionally breached and we wait to see that
 * our callback is fired only once even after a 2nd budget breach.
 *
 * We then sleep until the debounce window is closed and breach the budget a third time, ensuring
 * that the callback was correctly called a 2nd time.
 */
static void testWatcherCallbackDebouncing(long baselineBytes, int32_t input_mask,
                                          int expectedInitialCount, int expectedFinalCount) {
    ASSERT_GT(baselineBytes, 0);
    int baselineMb = static_cast<int>(baselineBytes / (1024 * 1024));

    int limitMb = std::max(40, baselineMb + 10);
    SetMemoryBudgetWrapper memoryBudgetWrapper;
    memoryBudgetWrapper.setMemoryBudget(limitMb);

    StartWatcherTestWrapper watcherTestWrapper(kWatcherDebounceMs, input_mask);

    int allocMb = limitMb + 30;
    AllocatedMemoryWrapper memoryWrapper(allocMb);

    bool triggered = waitCallbackCount(expectedInitialCount, kWatcherWaitCallbackTimeoutMs);
    ASSERT_TRUE(triggered) << "First watcher callback was not triggered. Expected: "
                           << expectedInitialCount << ", Actual: " << getCallbackCount();
    EXPECT_EQ(getCallbackCount(), expectedInitialCount)
            << "Callback count should be " << expectedInitialCount << " after first breach";

    {
        std::unique_lock<std::mutex> lock(gContext.mutex);
        gContext.callback_called = false;
    }

    int secondAllocMb = allocMb + 10;
    memoryWrapper.allocate(secondAllocMb);

    std::this_thread::sleep_for(std::chrono::milliseconds(kDebounceInitialSleepMs));
    EXPECT_EQ(getCallbackCount(), expectedInitialCount)
            << "Callback count should STILL be " << expectedInitialCount
            << " (suppressed by debouncing)";

    std::this_thread::sleep_for(std::chrono::milliseconds(kDebounceBetweenChecksSleepMs));

    int thirdAllocMb = secondAllocMb + 10;
    memoryWrapper.allocate(thirdAllocMb);

    bool triggeredAgain =
            waitCallbackCount(expectedFinalCount,
                              kDebounceMaxPollIterations * kDebouncePollIntervalSec * 1000);
    EXPECT_TRUE(triggeredAgain)
            << "Callback was not triggered after debounce window expired. Expected: "
            << expectedFinalCount << ", Actual: " << getCallbackCount();
    EXPECT_EQ(getCallbackCount(), expectedFinalCount)
            << "Final callback count should be " << expectedFinalCount;
}

/**
 * Test that the users AMemoryBudgetWatcher_onEventsCallback is fired only once within
 * a given debounce period even if we repeatedly breach our process budget.
 * See testWatcherCallbackDebouncing() for more details.
 */
TEST_F(NativeMemoryBudgetManagerTest, testWatcherCallbackDebouncingProcess) {
    testWatcherCallbackDebouncing(AMemoryBudgetManager_getProcessCurrentUsageBytes(),
                                  AMEMORY_BUDGET_MANAGER_EVENT_PROCESS, 1, 2);
}

/**
 * Test that the users AMemoryBudgetWatcher_onEventsCallback is fired only once within
 * a given debounce period even if we repeatedly breach our package budget.
 * See testWatcherCallbackDebouncing() for more details.
 */
TEST_F(NativeMemoryBudgetManagerTest, testWatcherCallbackDebouncingPackage) {
    testWatcherCallbackDebouncing(AMemoryBudgetManager_getPackageCurrentUsageBytes(),
                                  AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE, 1, 2);
}

/**
 * Test that the users AMemoryBudgetWatcher_onEventsCallback is fired only once within
 * a given debounce period even if we repeatedly breach our process or package budgets.
 * See testWatcherCallbackDebouncing() for more details.
 */
TEST_F(NativeMemoryBudgetManagerTest, testWatcherCallbackDebouncingPackageAndProcess) {
    testWatcherCallbackDebouncing(AMemoryBudgetManager_getPackageCurrentUsageBytes(),
                                  AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE |
                                          AMEMORY_BUDGET_MANAGER_EVENT_PROCESS,
                                  2, 4);
}

class LogcatPrinter : public ::testing::EmptyTestEventListener {
    void OnTestPartResult(const ::testing::TestPartResult& result) override {
        if (result.failed()) {
            const char* file_name = result.file_name() ? result.file_name() : "unknown";
            ALOGE("FAILURE in %s:%d\n%s", file_name, result.line_number(), result.summary());
        }
    }
    void OnTestEnd(const ::testing::TestInfo& test_info) override {
        if (test_info.result()->Failed()) {
            ALOGE("TEST %s.%s FAILED", test_info.test_suite_name(), test_info.name());
        } else {
            ALOGI("TEST %s.%s PASSED", test_info.test_suite_name(), test_info.name());
        }
    }
};

extern "C" JNIEXPORT jstring JNICALL
Java_android_memorybudgetmanager_cts_IsolatedTestService_nRunGTests(JNIEnv* env, jclass /*clazz*/) {
    static bool gtest_initialized = false;
    if (!gtest_initialized) {
        int argc = 1;
        char* argv[] = {(char*)"isolated_test"};
        ::testing::InitGoogleTest(&argc, argv);

        // Add logcat printer
        ::testing::UnitTest::GetInstance()->listeners().Append(new LogcatPrinter);

        gtest_initialized = true;
    }

    int result = RUN_ALL_TESTS();
    if (result == 0) {
        return nullptr;
    } else {
        return env->NewStringUTF("GTest failed in isolated process. Check logcat for details.");
    }
}
