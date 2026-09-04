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
#include <malloc.h>
#include <nativehelper/scoped_local_ref.h>
#include <nativetesthelper_jni/utils.h>
#include <sys/mman.h>
#include <unistd.h>

#include <algorithm>
#include <condition_variable>
#include <cstdint>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#define LOG_TAG "NativeMemoryBudgetManagerTest"
#define ALOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

static bool isIsolatedProcess(void);
static int gUid = getuid();

struct WatcherTestContext {
    mutable std::mutex mutex;
    std::condition_variable cv;
    bool callback_called = false;
    int callback_count = 0;
    std::vector<int64_t> callback_times;
    AMemoryBudgetEvent last_events = {};
    int32_t last_event_mask = 0;

    ALooper* looper = nullptr;
    AMemoryBudgetWatcher* watcher = nullptr;
    std::thread looper_thread;
    std::atomic<bool> stop_requested = false;
    bool watcher_ready = false;
    void* allocated_ptr = nullptr;
    size_t allocated_size = 0;
    uint32_t debounce_ms = 0;
    int32_t input_mask;
    std::vector<std::pair<void*, size_t>> allocations;

    // Return the time from the first event to event N (zero-based).  Return -1 if there is no
    // first event or if there is no event N.  This takes the lock!
    int64_t timeToEventN(int n) const {
        std::unique_lock<std::mutex> lock(mutex);
        if (callback_times.empty() || callback_times.size() <= n) {
            return -1;
        }
        return callback_times[n] - callback_times[0];
    }
};

static WatcherTestContext gContext;

static int64_t getMonotonicTimeMillis(void) {
    auto now = std::chrono::steady_clock::now();
    auto duration = now.time_since_epoch();

    return std::chrono::duration_cast<std::chrono::milliseconds>(duration).count();
}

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
    ctx->callback_times.push_back(getMonotonicTimeMillis());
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
        {
            std::unique_lock<std::mutex> lock(ctx->mutex);
            ctx->watcher_ready = true;
            ctx->cv.notify_all();
        }
        return;
    }

    ctx->watcher = AMemoryBudgetWatcher_create(ctx->looper, ctx->input_mask, ctx->debounce_ms,
                                               testWatcherCallback, ctx);

    if (!ctx->watcher) {
        ALOGE("AMemoryBudgetWatcher_create failed");
        {
            std::unique_lock<std::mutex> lock(ctx->mutex);
            ctx->watcher_ready = true;
            ctx->cv.notify_all();
        }
        return;
    }

    {
        std::unique_lock<std::mutex> lock(ctx->mutex);
        ctx->watcher_ready = true;
        ctx->cv.notify_all();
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
    gContext.callback_times.clear();
    gContext.stop_requested = false;
    gContext.watcher_ready = false;
    gContext.last_event_mask = 0;
    gContext.last_events = {};
    gContext.debounce_ms = debounceMs;
    gContext.input_mask = input_mask;
    gContext.looper_thread = std::thread(looperThreadFunc, &gContext);
    gContext.cv.wait(lock, [] { return gContext.watcher_ready; });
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

static void allocateMemoryAccumulate(int64_t bytes) {
    std::unique_lock<std::mutex> lock(gContext.mutex);
    void* ptr = mmap(nullptr, bytes, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    ASSERT_NE(ptr, MAP_FAILED) << "mmap failed";
    memset(ptr, 1, bytes);
    gContext.allocations.push_back({ptr, bytes});
}

static void freeAllMemory() {
    std::unique_lock<std::mutex> lock(gContext.mutex);
    for (auto& alloc : gContext.allocations) {
        munmap(alloc.first, alloc.second);
    }
    gContext.allocations.clear();
}

class AllocatedMemoryWrapper {
    int64_t mCurrentAllocated = 0;

public:
    AllocatedMemoryWrapper() = default;

    explicit AllocatedMemoryWrapper(int64_t bytes) { allocate(bytes); }

    ~AllocatedMemoryWrapper() { freeAllMemory(); }

    void allocate(int64_t bytes) {
        if (bytes > mCurrentAllocated) {
            allocateMemoryAccumulate(bytes - mCurrentAllocated);
            mCurrentAllocated = bytes;
        }
    }
};

static JavaVM* gJavaVM = nullptr;

static JNIEnv* getJniEnv() {
    JavaVM* vm = gJavaVM ? gJavaVM : GetJavaVM();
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

    if (isIsolatedProcess()) {
        ScopedLocalRef<jclass>
                serviceClass(env,
                             env->FindClass("android/memorybudgetmanager/cts/IsolatedTestService"));
        if (serviceClass != nullptr) {
            jmethodID execMethod = env->GetStaticMethodID(serviceClass.get(), "executeShellCommand",
                                                          "(Ljava/lang/String;)Ljava/lang/String;");
            if (execMethod != nullptr) {
                ScopedLocalRef<jstring> jCmd(env, env->NewStringUTF(cmd.c_str()));
                ScopedLocalRef<jstring> jRes(env,
                                             (jstring)
                                                     env->CallStaticObjectMethod(serviceClass.get(),
                                                                                 execMethod,
                                                                                 jCmd.get()));
                if (jRes != nullptr) {
                    const char* resStr = env->GetStringUTFChars(jRes.get(), nullptr);
                    std::string result(resStr ? resStr : "");
                    if (resStr) {
                        env->ReleaseStringUTFChars(jRes.get(), resStr);
                    }
                    return result;
                }
            }
        }
        env->ExceptionClear();
        return "Could not find TestService or executeShellCommand method";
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

/*
 * The two values contain the memory.high of the test process/test package at the start of the
 * test.
 */
static uint64_t baselineProcessLimits = -1;
static uint64_t baselinePackageLimits = -1;

#define STD_DELAY_MS 5000
#define SPIN_DELAY_MS 10
/*
 * Setting a budget is a fast but asynchronous operation. We use this
 * function to wait until the requested budget is set, or STD_DELAY_MS has elapsed.
 * Return true if we reach the budget, false on timeout.
 *
 * This is modeled after TestUtils.waitUntil() which is used in MemoryLimiter testing.
 */
static bool waitUntilBudgetReached(int64_t budgetBytes, bool packageBudget) {
    uint64_t bytes = 0;
    int64_t now = getMonotonicTimeMillis();

    while (1) {
        AMemoryBudgetResult result;
        if (packageBudget) {
            result = AMemoryBudgetManager_getPackageBudgetBytes(&bytes);
        } else {
            result = AMemoryBudgetManager_getProcessBudgetBytes(&bytes);
        }
        if ((result == AMEMORY_BUDGET_RESULT_SUCCESS && budgetBytes >= 0 &&
             bytes == static_cast<uint64_t>(budgetBytes)) ||
            (result == AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED && budgetBytes == -1)) {
            return true;
        }
        if (getMonotonicTimeMillis() - now >= STD_DELAY_MS) {
            break;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(SPIN_DELAY_MS));
    }
    ALOGE("waitUntilBudgetReached: timeout budgetBytes = %" PRId64 " bytes = %" PRId64, budgetBytes,
          bytes);
    return false;
}

static constexpr int RESET_PACKAGE = 0x1;
static constexpr int RESET_PROCESS = 0x2;
static constexpr int RESET_ALL = RESET_PACKAGE | RESET_PROCESS;

class SetMemoryBudgetWrapper {
private:
    pid_t pid;
    uid_t uid;
    bool resetPackage = false;
    bool resetProcess = false;
    char cmd[128];

public:
    explicit SetMemoryBudgetWrapper(int reset_mask) {
        pid = getpid();
        uid = gUid;
        if (reset_mask & RESET_PACKAGE) {
            resetPackage = true;
        }
        if (reset_mask & RESET_PROCESS) {
            resetProcess = true;
        }
    }

    void ignoreUid(void) {
        snprintf(cmd, sizeof(cmd), "am memory-limiter ignore %d", gUid);
        runShellCommand(cmd);
    }

    void unignoreUid(void) {
        snprintf(cmd, sizeof(cmd), "am memory-limiter ignore none");
        runShellCommand(cmd);
    }

    void forcePackageCeilingToMax(void) {
        snprintf(cmd, sizeof(cmd), "am memory-limiter write-cgroup-file MemHigh %d 0 max", gUid);
        runShellCommand(cmd);
        waitUntilBudgetReached(-1, true);
    }

    void forceProcessCeilingToMax(void) {
        snprintf(cmd, sizeof(cmd), "am memory-limiter write-cgroup-file MemHigh %d %d max", gUid,
                 pid);
        runShellCommand(cmd);
        waitUntilBudgetReached(-1, false);
    }

    void clearMemoryBudget(void) {
        if (resetPackage) {
            AMemoryBudgetManager_clearPackageBudget();

            waitUntilBudgetReached(baselinePackageLimits, true);
        }
        if (resetProcess) {
            AMemoryBudgetManager_clearProcessBudget();

            waitUntilBudgetReached(baselineProcessLimits, false);
        }
    }

    void setProcessCeiling(int64_t limitBytes) {
        AMemoryBudgetResult res = AMemoryBudgetManager_setProcessBudgetBytes(limitBytes);
        ASSERT_EQ(res, AMEMORY_BUDGET_RESULT_SUCCESS);
        waitUntilBudgetReached(limitBytes, false);
    }

    void setPackageCeiling(int64_t limitBytes) {
        AMemoryBudgetResult res = AMemoryBudgetManager_setPackageBudgetBytes(limitBytes);
        ASSERT_EQ(res, AMEMORY_BUDGET_RESULT_SUCCESS);
        waitUntilBudgetReached(limitBytes, true);
    }

    ~SetMemoryBudgetWrapper() {
        clearMemoryBudget();
        // This is safe to always run so we don't flag it.
        unignoreUid();
    }
};

/**
 * There is no helper available to tell if we are an isolated process so just
 * copy in what we need here.
 */
#define AID_ISOLATED_START 90000 /* start of uids for fully isolated sandboxed processes */
#define AID_ISOLATED_END 99999   /* end of uids for fully isolated sandboxed processes */
#define AID_USER_OFFSET 100000   /* offset for uid ranges for each user */
static bool isIsolatedProcess(void) {
    uid_t uid = getuid();

    // Extract the base App ID by stripping away the user ID offset
    uid_t app_id = uid % AID_USER_OFFSET;

    // Check if it falls in the regular isolated sandbox range
    if (app_id >= AID_ISOLATED_START && app_id <= AID_ISOLATED_END) {
        return true;
    }

    return false;
}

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
    // The GTEST_SKIP macro cannot be in the constructor, so it must be in the SetUp method.
    void SetUp() override {
        mallopt(M_DECAY_TIME, 0);
        int64_t bytes = AMemoryBudgetManager_getProcessCurrentUsageBytes();
        if (bytes == -ENOTSUP) {
            GTEST_SKIP() << "Memory budget manager not supported on this device";
        }
    }

    // Failures here do not cause the test to be abandoned.
    static void SetUpTestSuite() {
        AMemoryBudgetResult result;
        result = AMemoryBudgetManager_getProcessBudgetBytes(&baselineProcessLimits);
        if (result != AMEMORY_BUDGET_RESULT_SUCCESS &&
            result != AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED) {
            ALOGE("Unable to fetch baseline process limits");
        } else {
            ALOGI("Baseline process limit=%" PRIu64, baselineProcessLimits);
        }
        result = AMemoryBudgetManager_getPackageBudgetBytes(&baselinePackageLimits);
        if (result != AMEMORY_BUDGET_RESULT_SUCCESS &&
            result != AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED) {
            ALOGE("Unable to fetch baseline package limits");
        } else {
            ALOGI("Baseline package limit=%" PRIu64, baselinePackageLimits);
        }
    }
};

/**
 * Test basic usage of AMemoryBudgetManager_getPackageCurrentUsageBytes
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetPackageCurrentUsageBytes) {
    long bytes = AMemoryBudgetManager_getPackageCurrentUsageBytes();
    if (isIsolatedProcess()) {
        EXPECT_EQ(bytes, -EPERM);
    } else {
        EXPECT_GT(bytes, 0);
    }
}

/**
 * Test basic usage of AMemoryBudgetManager_getProcessCurrentUsageBytes
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetProcessCurrentUsageBytes) {
    int64_t bytes = AMemoryBudgetManager_getProcessCurrentUsageBytes();
    EXPECT_GT(bytes, 0);
}

/**
 * Test that we can get the package memory.events fd and read it into a string.
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetPackageMemoryPressureFdContent) {
    int fd = AMemoryBudgetManager_getPackageMemoryEventsFd();
    if (isIsolatedProcess()) {
        EXPECT_EQ(fd, -EPERM);
    } else {
        ASSERT_GE(fd, 0);
        std::string content = readMemEventsAndCloseFd(fd);
        EXPECT_FALSE(content.empty());
    }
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
    if (isIsolatedProcess()) {
        EXPECT_EQ(fd, -EPERM);
    } else {
        EXPECT_EQ(nativeTestParseEvents(fd), 0);
    }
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
static void testWatcherCallbackOnBudgetBreach(int64_t baselineBytes, int32_t input_mask) {
    ASSERT_GT(baselineBytes, 0);

    int64_t limitBytes = std::max<int64_t>(40 * 1024 * 1024, baselineBytes + 10 * 1024 * 1024);
    int reset_mask = 0;
    if (input_mask & AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE) {
        reset_mask |= RESET_PACKAGE;
    }
    if (input_mask & AMEMORY_BUDGET_MANAGER_EVENT_PROCESS) {
        reset_mask |= RESET_PROCESS;
    }
    SetMemoryBudgetWrapper memoryBudgetWrapper(reset_mask);
    if (input_mask & AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE) {
        memoryBudgetWrapper.setPackageCeiling(limitBytes);
    }
    if (input_mask & AMEMORY_BUDGET_MANAGER_EVENT_PROCESS) {
        memoryBudgetWrapper.setProcessCeiling(limitBytes);
    }

    StartWatcherTestWrapper watcherTestWrapper(kWatcherNoDebounceMs, input_mask);

    int64_t allocBytes = limitBytes + 30 * 1024 * 1024;
    AllocatedMemoryWrapper memoryWrapper(allocBytes);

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
    if (!isIsolatedProcess()) {
        testWatcherCallbackOnBudgetBreach(AMemoryBudgetManager_getPackageCurrentUsageBytes(),
                                          AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE);
    }
}

/**
 * Test that the users AMemoryBudgetWatcher_onEventsCallback is fired when we breach
 * either of our package or process budget. See testWatcherCallbackOnBudgetBreach() for more
 * details.
 */
TEST_F(NativeMemoryBudgetManagerTest, testWatcherCallbackOnPackageAndProcessBudgetBreach) {
    if (!isIsolatedProcess()) {
        testWatcherCallbackOnBudgetBreach(AMemoryBudgetManager_getPackageCurrentUsageBytes(),
                                          AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE |
                                                  AMEMORY_BUDGET_MANAGER_EVENT_PROCESS);
    }
}

constexpr int kWatcherDebounceMs = 1'000;
constexpr int kDebounceInitialSleepMs = 200;
constexpr int kDebounceBetweenChecksSleepMs = 1'000;
constexpr int kDebouncePollIntervalSec = 1;
constexpr int kDebounceMaxPollIterations = 5;

/**
 * AMemoryBudgetWatcher_create() has a Looper callback which is responsbile for delivering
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
static void testWatcherCallbackDebouncing(int64_t baselineBytes, int32_t input_mask,
                                          int expectedInitialCount, int expectedFinalCount) {
    ASSERT_GT(baselineBytes, 0);

    int64_t limitBytes = std::max<int64_t>(40 * 1024 * 1024, baselineBytes + 10 * 1024 * 1024);
    int reset_mask = 0;
    if (input_mask & AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE) {
        reset_mask |= RESET_PACKAGE;
    }
    if (input_mask & AMEMORY_BUDGET_MANAGER_EVENT_PROCESS) {
        reset_mask |= RESET_PROCESS;
    }

    SetMemoryBudgetWrapper memoryBudgetWrapper(reset_mask);
    if (input_mask & AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE) {
        memoryBudgetWrapper.setPackageCeiling(limitBytes);
    }
    if (input_mask & AMEMORY_BUDGET_MANAGER_EVENT_PROCESS) {
        memoryBudgetWrapper.setProcessCeiling(limitBytes);
    }

    StartWatcherTestWrapper watcherTestWrapper(kWatcherDebounceMs, input_mask);

    int64_t allocBytes = limitBytes + 30 * 1024 * 1024;
    AllocatedMemoryWrapper memoryWrapper(allocBytes);

    bool triggered = waitCallbackCount(expectedInitialCount, kWatcherWaitCallbackTimeoutMs);
    ASSERT_TRUE(triggered) << "First watcher callback was not triggered. Expected: "
                           << expectedInitialCount << ", Actual: " << getCallbackCount();
    EXPECT_EQ(getCallbackCount(), expectedInitialCount)
            << "Callback count should be " << expectedInitialCount << " after first breach";

    {
        std::unique_lock<std::mutex> lock(gContext.mutex);
        gContext.callback_called = false;
    }

    int64_t secondAllocBytes = allocBytes + 10 * 1024 * 1024;
    memoryWrapper.allocate(secondAllocBytes);

    std::this_thread::sleep_for(std::chrono::milliseconds(kDebounceInitialSleepMs));
    if (getCallbackCount() != expectedInitialCount) {
        ALOGI("Extra callbacks present: validating time interval");
        EXPECT_GE(gContext.timeToEventN(1), kWatcherDebounceMs)
                << "Callback count should STILL be " << expectedInitialCount
                << " (suppressed by debouncing)";
        expectedFinalCount += getCallbackCount() - expectedInitialCount;
    }

    std::this_thread::sleep_for(std::chrono::milliseconds(kDebounceBetweenChecksSleepMs));

    int64_t thirdAllocBytes = secondAllocBytes + 100 * 1024 * 1024;
    memoryWrapper.allocate(thirdAllocBytes);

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
    if (!isIsolatedProcess()) {
        testWatcherCallbackDebouncing(AMemoryBudgetManager_getPackageCurrentUsageBytes(),
                                      AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE, 1, 2);
    }
}

/**
 * Test that the users AMemoryBudgetWatcher_onEventsCallback is fired only once within
 * a given debounce period even if we repeatedly breach our process or package budgets.
 * See testWatcherCallbackDebouncing() for more details.
 */
TEST_F(NativeMemoryBudgetManagerTest, testWatcherCallbackDebouncingPackageAndProcess) {
    if (!isIsolatedProcess()) {
        testWatcherCallbackDebouncing(AMemoryBudgetManager_getPackageCurrentUsageBytes(),
                                      AMEMORY_BUDGET_MANAGER_EVENT_PACKAGE |
                                              AMEMORY_BUDGET_MANAGER_EVENT_PROCESS,
                                      2, 4);
    }
}

/**
 * Test that we correctly return AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED
 * from AMemoryBudgetManager_getPackageBudgetBytes() when budgets are not yet
 * set.
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetDisabledPackageBudget) {
    if (isIsolatedProcess()) {
        GTEST_SKIP() << "Isolated process are prohibied from getting package budget";
    }
    uint64_t bytes;

    SetMemoryBudgetWrapper memoryBudgetWrapper(RESET_PACKAGE);
    memoryBudgetWrapper.ignoreUid();
    memoryBudgetWrapper.forcePackageCeilingToMax();

    AMemoryBudgetResult result = AMemoryBudgetManager_getPackageBudgetBytes(&bytes);
    EXPECT_EQ(result, AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED);
}

/**
 * Test that we correctly return AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED
 * from AMemoryBudgetManager_getProcessBudgetBytes() when budgets are not yet
 * set.
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetDisabledProcessBudget) {
    uint64_t bytes;

    SetMemoryBudgetWrapper memoryBudgetWrapper(RESET_PROCESS);
    memoryBudgetWrapper.ignoreUid();
    memoryBudgetWrapper.forceProcessCeilingToMax();

    AMemoryBudgetResult result = AMemoryBudgetManager_getProcessBudgetBytes(&bytes);
    EXPECT_EQ(result, AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED);
}

/**
 * Test that isolated processes can read their budget.
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetIsolatedProcessBudget) {
    if (!isIsolatedProcess()) {
        GTEST_SKIP() << "Skipping isolated process test on non-isolated process";
    }
    uint64_t bytes = 0;

    AMemoryBudgetResult result = AMemoryBudgetManager_getProcessBudgetBytes(&bytes);
    EXPECT_TRUE(result == AMEMORY_BUDGET_RESULT_SUCCESS ||
                result == AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED);
    if (result == AMEMORY_BUDGET_RESULT_SUCCESS) {
        EXPECT_GT(bytes, 0);
    }
}

/**
 * Test that isolated processes cannot read their package budget.
 */
TEST_F(NativeMemoryBudgetManagerTest, testGetIsolatedPackageBudgetFails) {
    if (!isIsolatedProcess()) {
        GTEST_SKIP() << "Skipping isolated process test on non-isolated process";
    }
    uint64_t bytes = 0;

    AMemoryBudgetResult result = AMemoryBudgetManager_getPackageBudgetBytes(&bytes);
    EXPECT_EQ(result, AMEMORY_BUDGET_RESULT_ERROR_PERMISSION_DENIED);
}

/**
 * Test that we can set a package budget, and retrieve it.
 */
TEST_F(NativeMemoryBudgetManagerTest, testSetAndGetPackageBudget) {
    if (isIsolatedProcess()) {
        // Isolated process is not allowed to set package budget.
        // Just test that setting budget fails with PERMISSION_DENIED.
        AMemoryBudgetResult res = AMemoryBudgetManager_setPackageBudgetBytes(100 * 1024 * 1024);
        EXPECT_EQ(res, AMEMORY_BUDGET_RESULT_ERROR_PERMISSION_DENIED);
        return;
    }

    int64_t currentUsageBytes = AMemoryBudgetManager_getPackageCurrentUsageBytes();
    EXPECT_GT(currentUsageBytes, 0);

    /* This wrapper will reset the budget to defaults if the test fails before ending */
    SetMemoryBudgetWrapper memoryBudgetWrapper(RESET_PACKAGE);

    uint64_t newBudgetBytes = 100 * 1024 * 1024 + currentUsageBytes;
    AMemoryBudgetResult res = AMemoryBudgetManager_setPackageBudgetBytes(newBudgetBytes);
    EXPECT_EQ(res, AMEMORY_BUDGET_RESULT_SUCCESS);
    EXPECT_EQ(true, waitUntilBudgetReached(newBudgetBytes, true));

    uint64_t retrievedBudget;
    AMemoryBudgetResult result = AMemoryBudgetManager_getPackageBudgetBytes(&retrievedBudget);
    EXPECT_EQ(result, AMEMORY_BUDGET_RESULT_SUCCESS);
    EXPECT_EQ(newBudgetBytes, retrievedBudget);
}

/**
 * Test that we can set a process budget, and retrieve it.
 */
TEST_F(NativeMemoryBudgetManagerTest, testSetAndGetProcessBudget) {
    int64_t currentUsageBytes = AMemoryBudgetManager_getProcessCurrentUsageBytes();
    EXPECT_GT(currentUsageBytes, 0);

    /* This wrapper will reset the budget to defaults if the test fails before ending */
    SetMemoryBudgetWrapper memoryBudgetWrapper(RESET_PROCESS);

    uint64_t newBudgetBytes = 100 * 1024 * 1024 + currentUsageBytes;
    AMemoryBudgetResult res = AMemoryBudgetManager_setProcessBudgetBytes(newBudgetBytes);
    EXPECT_EQ(res, AMEMORY_BUDGET_RESULT_SUCCESS);

    EXPECT_EQ(true, waitUntilBudgetReached(newBudgetBytes, false));

    uint64_t retrievedBudget;
    AMemoryBudgetResult result = AMemoryBudgetManager_getProcessBudgetBytes(&retrievedBudget);
    EXPECT_EQ(result, AMEMORY_BUDGET_RESULT_SUCCESS);
    EXPECT_EQ(newBudgetBytes, retrievedBudget);
}

/**
 * Test that we can set a package budget, and clear it.
 */
TEST_F(NativeMemoryBudgetManagerTest, testSetAndClearPackageBudget) {
    if (isIsolatedProcess()) {
        return;
    }

    int64_t currentUsageBytes = AMemoryBudgetManager_getPackageCurrentUsageBytes();
    EXPECT_GT(currentUsageBytes, 0);

    uint64_t budgetBytesU64;
    int64_t budgetBytes = -1;
    AMemoryBudgetResult res;
    res = AMemoryBudgetManager_getPackageBudgetBytes(&budgetBytesU64);
    EXPECT_TRUE(res == AMEMORY_BUDGET_RESULT_SUCCESS ||
                res == AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED);
    if (res == AMEMORY_BUDGET_RESULT_SUCCESS) {
        budgetBytes = budgetBytesU64;
    }

    /* This wrapper will reset the budget to defaults if the test fails before ending */
    SetMemoryBudgetWrapper memoryBudgetWrapper(RESET_PACKAGE);

    uint64_t newBudgetBytes = 100 * 1024 * 1024 + currentUsageBytes;
    res = AMemoryBudgetManager_setPackageBudgetBytes(newBudgetBytes);
    EXPECT_EQ(res, AMEMORY_BUDGET_RESULT_SUCCESS);

    EXPECT_EQ(true, waitUntilBudgetReached(newBudgetBytes, true));

    res = AMemoryBudgetManager_clearPackageBudget();
    EXPECT_EQ(res, AMEMORY_BUDGET_RESULT_SUCCESS);

    EXPECT_EQ(true, waitUntilBudgetReached(budgetBytes, true));

    uint64_t retrievedBudgetU64 = 0;
    int64_t retrievedBudget = -1;
    AMemoryBudgetResult result = AMemoryBudgetManager_getPackageBudgetBytes(&retrievedBudgetU64);
    if (result == AMEMORY_BUDGET_RESULT_SUCCESS) {
        retrievedBudget = retrievedBudgetU64;
    }
    if ((budgetBytes == -1 && result != AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED) ||
        (budgetBytes != -1 && result != AMEMORY_BUDGET_RESULT_SUCCESS)) {
        ALOGE("UID=%d current usage=%" PRId64 " current budget=%" PRId64 " new budget=%" PRIu64
              " retrieved budget=%" PRId64 " result=%d",
              getuid(), currentUsageBytes, budgetBytes, newBudgetBytes, retrievedBudget, result);
    }
    if (budgetBytes == -1) {
        EXPECT_EQ(result, AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED);
    } else {
        EXPECT_EQ(result, AMEMORY_BUDGET_RESULT_SUCCESS);
        EXPECT_EQ(retrievedBudget, budgetBytes);
    }
}

/**
 * Test that we can set a process budget, and clear it.
 */
TEST_F(NativeMemoryBudgetManagerTest, testSetAndClearProcessBudget) {
    int64_t currentUsageBytes = AMemoryBudgetManager_getProcessCurrentUsageBytes();
    EXPECT_GT(currentUsageBytes, 0);

    uint64_t budgetBytesU64;
    int64_t budgetBytes = -1;
    AMemoryBudgetResult res;
    res = AMemoryBudgetManager_getProcessBudgetBytes(&budgetBytesU64);
    EXPECT_TRUE(res == AMEMORY_BUDGET_RESULT_SUCCESS ||
                res == AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED);
    if (res == AMEMORY_BUDGET_RESULT_SUCCESS) {
        budgetBytes = budgetBytesU64;
    }

    /* This wrapper will reset the budget to defaults if the test fails before ending */
    SetMemoryBudgetWrapper memoryBudgetWrapper(RESET_PROCESS);

    uint64_t newBudgetBytes = 100 * 1024 * 1024 + currentUsageBytes;
    res = AMemoryBudgetManager_setProcessBudgetBytes(newBudgetBytes);
    EXPECT_EQ(res, AMEMORY_BUDGET_RESULT_SUCCESS);

    EXPECT_EQ(true, waitUntilBudgetReached(newBudgetBytes, false));

    res = AMemoryBudgetManager_clearProcessBudget();
    EXPECT_EQ(res, AMEMORY_BUDGET_RESULT_SUCCESS);

    EXPECT_EQ(true, waitUntilBudgetReached(budgetBytes, false));

    uint64_t retrievedBudgetU64 = 0;
    int64_t retrievedBudget = -1;
    AMemoryBudgetResult result = AMemoryBudgetManager_getProcessBudgetBytes(&retrievedBudgetU64);
    if (result == AMEMORY_BUDGET_RESULT_SUCCESS) {
        retrievedBudget = retrievedBudgetU64;
    }
    if ((budgetBytes == -1 && result != AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED) ||
        (budgetBytes != -1 && result != AMEMORY_BUDGET_RESULT_SUCCESS)) {
        ALOGE("UID=%d PID=%d current usage=%" PRId64 " current budget=%" PRId64
              " new budget=%" PRIu64 " retrieved budget=%" PRId64 " result=%d",
              getuid(), getpid(), currentUsageBytes, budgetBytes, newBudgetBytes, retrievedBudget,
              result);
    }
    if (budgetBytes == -1) {
        EXPECT_EQ(result, AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED);
    } else {
        EXPECT_EQ(result, AMEMORY_BUDGET_RESULT_SUCCESS);
        EXPECT_EQ(retrievedBudget, budgetBytes);
    }
}

TEST_F(NativeMemoryBudgetManagerTest, testResultToString) {
    EXPECT_STREQ("Success", AMemoryBudgetManager_resultToString(AMEMORY_BUDGET_RESULT_SUCCESS));
    EXPECT_STREQ("Limit is disabled",
                 AMemoryBudgetManager_resultToString(AMEMORY_BUDGET_RESULT_LIMIT_IS_DISABLED));
    EXPECT_STREQ("Invalid argument",
                 AMemoryBudgetManager_resultToString(AMEMORY_BUDGET_RESULT_ERROR_INVALID_ARGUMENT));
    EXPECT_STREQ("Permission denied",
                 AMemoryBudgetManager_resultToString(
                         AMEMORY_BUDGET_RESULT_ERROR_PERMISSION_DENIED));
    EXPECT_STREQ("Exceeds manifest or system limit",
                 AMemoryBudgetManager_resultToString(AMEMORY_BUDGET_RESULT_ERROR_EXCEEDS_LIMIT));
    EXPECT_STREQ("Error reading the package or process budget",
                 AMemoryBudgetManager_resultToString(AMEMORY_BUDGET_RESULT_ERROR_READING_BUDGET));
    EXPECT_STREQ("Unknown AMemoryBudgetResult",
                 AMemoryBudgetManager_resultToString(static_cast<AMemoryBudgetResult>(100)));
    EXPECT_STREQ("Unknown AMemoryBudgetResult",
                 AMemoryBudgetManager_resultToString(static_cast<AMemoryBudgetResult>(-7)));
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
Java_android_memorybudgetmanager_cts_IsolatedTestService_nRunGTests(JNIEnv* env, jclass /* clazz */,
                                                                    jint appUid) {
    if (env != nullptr) {
        env->GetJavaVM(&gJavaVM);
    }
    gUid = (int)appUid;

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
