/*
 * Copyright 2017 The Android Open Source Project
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

#define LOG_TAG "AAudioTest"

#include "utils.h"

#include <android/binder_ibinder_jni.h>
#include <android/binder_status.h>
#include <android/log.h>
#include <gtest/gtest.h>
#include <nativetesthelper_jni/utils.h>
#include <stdio.h>
#include <sys/types.h>
#include <unistd.h>

#include <algorithm>
#include <any>
#include <string>

#include "test_aaudio.h"

using ::ndk::SpAIBinder;
using ::ndk::ScopedAIBinder_DeathRecipient;

int64_t getNanoseconds(clockid_t clockId) {
    struct timespec time;
    int result = clock_gettime(clockId, &time);
    if (result < 0) {
        return -errno;
    }
    return (time.tv_sec * NANOS_PER_SECOND) + time.tv_nsec;
}

const char* performanceModeToString(aaudio_performance_mode_t mode) {
    switch (mode) {
        case AAUDIO_PERFORMANCE_MODE_NONE: return "DEFAULT";
        case AAUDIO_PERFORMANCE_MODE_POWER_SAVING: return "POWER_SAVING";
        case AAUDIO_PERFORMANCE_MODE_LOW_LATENCY: return "LOW_LATENCY";
        case AAUDIO_PERFORMANCE_MODE_POWER_SAVING_OFFLOADED:
            return "POWER_SAVING_OFFLOAD";
    }
    return "PERF_UNKNOWN";
}

const char* sharingModeToString(aaudio_sharing_mode_t mode) {
    switch (mode) {
        case AAUDIO_SHARING_MODE_SHARED: return "SHARED";
        case AAUDIO_SHARING_MODE_EXCLUSIVE: return "EXCLUSIVE";
    }
    return "SHAR_UNKNOWN";
}

const char* directionToString(aaudio_direction_t direction) {
    switch (direction) {
        case AAUDIO_DIRECTION_OUTPUT:
            return "OUTPUT";
        case AAUDIO_DIRECTION_INPUT:
            return "INPUT";
    }
    return "DIR_UNKNOWN";
}

const char* formatToString(aaudio_format_t format) {
    switch (format) {
        case AAUDIO_FORMAT_INVALID:
            return "INVALID";
        case AAUDIO_FORMAT_UNSPECIFIED:
            return "UNSPECIFIED";
        case AAUDIO_FORMAT_PCM_I16:
            return "PCM_I16";
        case AAUDIO_FORMAT_PCM_FLOAT:
            return "PCM_FLOAT";
        case AAUDIO_FORMAT_PCM_I24_PACKED:
            return "PCM_I24P";
        case AAUDIO_FORMAT_PCM_I32:
            return "PCM_I32";
        case AAUDIO_FORMAT_IEC61937:
            return "IEC61937";
        case AAUDIO_FORMAT_MP3:
            return "MP3";
        case AAUDIO_FORMAT_AAC_LC:
            return "AAC_LC";
        case AAUDIO_FORMAT_AAC_HE_V1:
            return "AAC_HE_V1";
        case AAUDIO_FORMAT_AAC_HE_V2:
            return "AAC_HE_V2";
        case AAUDIO_FORMAT_AAC_ELD:
            return "AAC_ELD";
        case AAUDIO_FORMAT_AAC_XHE:
            return "AAC_XHE";
        case AAUDIO_FORMAT_OPUS:
            return "OPUS";
    }
    return "FMT_UNKNOWN";
}

const char* usageToString(aaudio_usage_t usage) {
    switch (usage) {
        case AAUDIO_UNSPECIFIED:
            return "UNSPECIFIED";
        case AAUDIO_USAGE_MEDIA:
            return "MEDIA";
        case AAUDIO_USAGE_VOICE_COMMUNICATION:
            return "VOICE_COMMUNICATION";
        case AAUDIO_USAGE_VOICE_COMMUNICATION_SIGNALLING:
            return "VOICE_COMMUNICATION_SIGNALLING";
        case AAUDIO_USAGE_ALARM:
            return "ALARM";
        case AAUDIO_USAGE_NOTIFICATION:
            return "NOTIFICATION";
        case AAUDIO_USAGE_NOTIFICATION_RINGTONE:
            return "NOTIFICATION_RINGTONE";
        case AAUDIO_USAGE_NOTIFICATION_EVENT:
            return "NOTIFICATION_EVENT";
        case AAUDIO_USAGE_ASSISTANCE_ACCESSIBILITY:
            return "ASSISTANCE_ACCESSIBILITY";
        case AAUDIO_USAGE_ASSISTANCE_NAVIGATION_GUIDANCE:
            return "ASSISTANCE_NAVIGATION_GUIDANCE";
        case AAUDIO_USAGE_ASSISTANCE_SONIFICATION:
            return "ASSISTANCE_SONIFICATION";
        case AAUDIO_USAGE_GAME:
            return "GAME";
        case AAUDIO_USAGE_ASSISTANT:
            return "ASSISTANT";
        case AAUDIO_SYSTEM_USAGE_EMERGENCY:
            return "SYSTEM_USAGE_EMERGENCY";
        case AAUDIO_SYSTEM_USAGE_SAFETY:
            return "SYSTEM_USAGE_SAFETY:";
        case AAUDIO_SYSTEM_USAGE_VEHICLE_STATUS:
            return "SYSTEM_USAGE_VEHICLE_STATUS";
        case AAUDIO_SYSTEM_USAGE_ANNOUNCEMENT:
            return "SYSTEM_USAGE_ANNOUNCEMENT";
    }
    return "USAGE_UNKNOWN";
}

const char* contentTypeToString(aaudio_content_type_t type) {
    switch (type) {
        case AAUDIO_UNSPECIFIED:
            return "UNSPECIFIED";
        case AAUDIO_CONTENT_TYPE_SPEECH:
            return "SPEECH";
        case AAUDIO_CONTENT_TYPE_MUSIC:
            return "MUSIC";
        case AAUDIO_CONTENT_TYPE_MOVIE:
            return "MOVIE";
        case AAUDIO_CONTENT_TYPE_SONIFICATION:
            return "SONIFICATION";
    }
    return "CT_UNKNOWN";
}

const char* channelMaskToString(aaudio_channel_mask_t mask) {
    switch (mask) {
        case AAUDIO_UNSPECIFIED:
            return "UNSPECIFIED";
        case AAUDIO_CHANNEL_MONO:
            return "MONO";
        case AAUDIO_CHANNEL_STEREO:
            return "STEREO";
        case AAUDIO_CHANNEL_FRONT_BACK:
            return "FRONT_BACK";
        case AAUDIO_CHANNEL_2POINT1:
            return "2POINT1";
        case AAUDIO_CHANNEL_TRI:
            return "TRI";
        case AAUDIO_CHANNEL_TRI_BACK:
            return "TRI_BACK";
        case AAUDIO_CHANNEL_3POINT1:
            return "3POINT1";
        case AAUDIO_CHANNEL_2POINT0POINT2:
            return "2POINT0POINT2";
        case AAUDIO_CHANNEL_2POINT1POINT2:
            return "2POINT1POINT2";
        case AAUDIO_CHANNEL_3POINT0POINT2:
            return "3POINT0POINT2";
        case AAUDIO_CHANNEL_3POINT1POINT2:
            return "3POINT1POINT2";
        case AAUDIO_CHANNEL_QUAD:
            return "QUAD";
        case AAUDIO_CHANNEL_QUAD_SIDE:
            return "QUAD_SIDE";
        case AAUDIO_CHANNEL_SURROUND:
            return "SURROUND";
        case AAUDIO_CHANNEL_PENTA:
            return "PENTA";
        case AAUDIO_CHANNEL_5POINT1:
            return "5POINT1";
        case AAUDIO_CHANNEL_5POINT1_SIDE:
            return "5POINT1_SIDE";
        case AAUDIO_CHANNEL_5POINT1POINT2:
            return "5POINT1POINT2";
        case AAUDIO_CHANNEL_5POINT1POINT4:
            return "5POINT1POINT4";
        case AAUDIO_CHANNEL_6POINT1:
            return "6POINT1";
        case AAUDIO_CHANNEL_7POINT1:
            return "7POINT1";
        case AAUDIO_CHANNEL_7POINT1POINT2:
            return "7POINT1POINT2";
        case AAUDIO_CHANNEL_7POINT1POINT4:
            return "7POINT1POINT4";
        case AAUDIO_CHANNEL_9POINT1POINT4:
            return "9POINT1POINT4";
        case AAUDIO_CHANNEL_9POINT1POINT6:
            return "9POINT1POINT6";
    }
    return "CM_UNKNOWN";
}

const char* acnChannelMaskToString(AAudio_ChannelAcnMask mask) {
    switch (mask) {
        case AAUDIO_CHANNEL_ACN_ORDER_0:
            return "ACN_ORDER_0";
        case AAUDIO_CHANNEL_ACN_ORDER_1:
            return "ACN_ORDER_1";
        case AAUDIO_CHANNEL_ACN_ORDER_2:
            return "ACN_ORDER_2";
        case AAUDIO_CHANNEL_ACN_ORDER_3:
            return "ACN_ORDER_3";
        case AAUDIO_CHANNEL_ACN_ORDER_4:
            return "ACN_ORDER_4";
        case AAUDIO_CHANNEL_ACN_ORDER_5:
            return "ACN_ORDER_5";
        case AAUDIO_CHANNEL_ACN_ORDER_6:
            return "ACN_ORDER_6";
        case AAUDIO_CHANNEL_ACN_ORDER_7:
            return "ACN_ORDER_7";
        case AAUDIO_CHANNEL_ACN_ORDER_8:
            return "ACN_ORDER_8";
        case AAUDIO_CHANNEL_ACN_ORDER_9:
            return "ACN_ORDER_9";
        case AAUDIO_CHANNEL_ACN_ORDER_10:
            return "ACN_ORDER_10";
        case AAUDIO_CHANNEL_ACN_ORDER_11:
            return "ACN_ORDER_11";
        case AAUDIO_CHANNEL_ACN_ORDER_12:
            return "ACN_ORDER_12";
        case AAUDIO_CHANNEL_ACN_ORDER_13:
            return "ACN_ORDER_13";
        case AAUDIO_CHANNEL_ACN_ORDER_14:
            return "ACN_ORDER_14";
        case AAUDIO_CHANNEL_ACN_ORDER_0_HRZ:
            return "ACN_ORDER_0_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_1_HRZ:
            return "ACN_ORDER_1_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_2_HRZ:
            return "ACN_ORDER_2_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_3_HRZ:
            return "ACN_ORDER_3_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_4_HRZ:
            return "ACN_ORDER_4_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_5_HRZ:
            return "ACN_ORDER_5_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_6_HRZ:
            return "ACN_ORDER_6_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_7_HRZ:
            return "ACN_ORDER_7_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_8_HRZ:
            return "ACN_ORDER_8_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_9_HRZ:
            return "ACN_ORDER_9_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_10_HRZ:
            return "ACN_ORDER_10_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_11_HRZ:
            return "ACN_ORDER_11_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_12_HRZ:
            return "ACN_ORDER_12_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_13_HRZ:
            return "ACN_ORDER_13_HRZ";
        case AAUDIO_CHANNEL_ACN_ORDER_14_HRZ:
            return "ACN_ORDER_14_HRZ";
        case AAUDIO_CHANNEL_ACN_HORIZONTAL:
            return "ACN_HORIZONTAL_NOT_A_VALID_MASK";
        case AAUDIO_CHANNEL_ACN_COUNT_MASK:
            return "ACN_COUNT_MASK_NOT_A_VALID_MASK";
    }
    return "ACN_CM_UNKNOWN";
}

const char* inputPresetToString(aaudio_input_preset_t inputPreset) {
    switch (inputPreset) {
        case AAUDIO_UNSPECIFIED:
            return "UNSPECIFIED";
        case AAUDIO_INPUT_PRESET_GENERIC:
            return "GENERIC";
        case AAUDIO_INPUT_PRESET_CAMCORDER:
            return "CAMCORDER";
        case AAUDIO_INPUT_PRESET_VOICE_RECOGNITION:
            return "VOICE_RECOGNITION";
        case AAUDIO_INPUT_PRESET_VOICE_COMMUNICATION:
            return "VOICE_COMMUNICATION";
        case AAUDIO_INPUT_PRESET_UNPROCESSED:
            return "UNPROCESSED";
        case AAUDIO_INPUT_PRESET_VOICE_PERFORMANCE:
            return "VOICE_PERFORMANCE";
        case AAUDIO_INPUT_PRESET_SYSTEM_ECHO_REFERENCE:
            return "SYSTEM_ECHO_REFERENCE";
        case AAUDIO_INPUT_PRESET_SYSTEM_HOTWORD:
            return "SYSTEM_HOTWORD";
    }
    return "PRESET_UNKNOWN";
}

// Runs "pm list features" and attempts to find the specified feature in its output.
bool deviceSupportsFeature(const char* feature) {
    bool hasFeature = false;
    FILE *p = popen("/system/bin/pm list features", "re");
    if (p) {
      char* line = NULL;
      size_t len = 0;
      while (getline(&line, &len, p) > 0) {
          if (strstr(line, feature)) {
              hasFeature = true;
              break;
          }
      }
      pclose(p);
    } else {
        __android_log_print(ANDROID_LOG_FATAL, LOG_TAG, "popen failed: %d", errno);
        _exit(EXIT_FAILURE);
    }
    __android_log_print(ANDROID_LOG_INFO, LOG_TAG, "Feature %s: %ssupported",
            feature, hasFeature ? "" : "not ");
    return hasFeature;
}

// These periods are quite generous. They are not designed to put
// any restrictions on the implementation, but only to ensure sanity.
// Use int64_t because 96000 * 30000 is close to int32_t limits.
const std::map<aaudio_performance_mode_t, int64_t> StreamBuilderHelper::sMaxFramesPerBurstMs =
{ { AAUDIO_PERFORMANCE_MODE_NONE, 128 },
  { AAUDIO_PERFORMANCE_MODE_POWER_SAVING, 30 * 1000 },
  { AAUDIO_PERFORMANCE_MODE_LOW_LATENCY, 40 } };

const std::unordered_set<aaudio_format_t> StreamBuilderHelper::sValidStreamFormats =
        {AAUDIO_FORMAT_PCM_I16, AAUDIO_FORMAT_PCM_FLOAT, AAUDIO_FORMAT_PCM_I24_PACKED,
         AAUDIO_FORMAT_PCM_I32, AAUDIO_FORMAT_IEC61937};

StreamBuilderHelper::StreamBuilderHelper(
        aaudio_direction_t direction, int32_t sampleRate,
        int32_t channelCount, aaudio_format_t dataFormat,
        aaudio_sharing_mode_t sharingMode, aaudio_performance_mode_t perfMode)
        : mDirection{direction},
          mRequested{sampleRate, channelCount, dataFormat, sharingMode, perfMode},
          mActual{0, 0, AAUDIO_FORMAT_INVALID, -1, -1}, mFramesPerBurst{-1},
          mBuilder{nullptr}, mStream{nullptr} {}

StreamBuilderHelper::~StreamBuilderHelper() {
    close();
}

void StreamBuilderHelper::initBuilder() {
    ASSERT_EQ(1U, sMaxFramesPerBurstMs.count(mRequested.perfMode));

    // Use an AAudioStreamBuilder to define the stream.
    aaudio_result_t result = AAudio_createStreamBuilder(&mBuilder);
    ASSERT_EQ(AAUDIO_OK, result);
    ASSERT_TRUE(mBuilder != nullptr);

    // Request stream properties.
    AAudioStreamBuilder_setDeviceId(mBuilder, AAUDIO_UNSPECIFIED);
    AAudioStreamBuilder_setDirection(mBuilder, mDirection);
    AAudioStreamBuilder_setSampleRate(mBuilder, mRequested.sampleRate);
    AAudioStreamBuilder_setChannelCount(mBuilder, mRequested.channelCount);
    AAudioStreamBuilder_setFormat(mBuilder, mRequested.dataFormat);
    AAudioStreamBuilder_setSharingMode(mBuilder, mRequested.sharingMode);
    AAudioStreamBuilder_setPerformanceMode(mBuilder, mRequested.perfMode);
}

// Needs to be a 'void' function due to ASSERT requirements.
void StreamBuilderHelper::createAndVerifyStream(bool *success) {
    *success = false;

    aaudio_result_t result = AAudioStreamBuilder_openStream(mBuilder, &mStream);
    if (mRequested.sharingMode == AAUDIO_SHARING_MODE_EXCLUSIVE && result != AAUDIO_OK) {
        __android_log_write(ANDROID_LOG_WARN, LOG_TAG, "Could not open a stream in EXCLUSIVE mode");
        return;
    }
    ASSERT_EQ(AAUDIO_OK, result);
    ASSERT_TRUE(mStream != nullptr);
    ASSERT_EQ(AAUDIO_STREAM_STATE_OPEN, AAudioStream_getState(mStream));
    ASSERT_EQ(mDirection, AAudioStream_getDirection(mStream));

    mActual.sharingMode = AAudioStream_getSharingMode(mStream);
    if (mActual.sharingMode != mRequested.sharingMode) {
        // Since we are covering all possible values, the "actual" mode
        // will also be tested, so no need to run the same test twice.
        __android_log_print(ANDROID_LOG_WARN, LOG_TAG, "Sharing mode %s is not available",
                sharingModeToString(mRequested.sharingMode));
        return;
    }

    // Check to see what kind of stream we actually got.
    mActual.sampleRate = AAudioStream_getSampleRate(mStream);
    ASSERT_GE(mActual.sampleRate, kMinValidSampleRate);
    ASSERT_LE(mActual.sampleRate, kMaxValidSampleRate);

    ASSERT_GE(AAudioStream_getHardwareSampleRate(mStream), kMinValidSampleRate);
    ASSERT_LE(AAudioStream_getHardwareSampleRate(mStream), kMaxValidSampleRate);

    mActual.channelCount = AAudioStream_getChannelCount(mStream);
    ASSERT_GE(mActual.channelCount, kMinValidChannelCount);
    ASSERT_LE(mActual.channelCount, kMaxValidChannelCount);

    ASSERT_GE(AAudioStream_getHardwareChannelCount(mStream), kMinValidChannelCount);
    ASSERT_LE(AAudioStream_getHardwareChannelCount(mStream), kMaxValidChannelCount);

    mActual.dataFormat = AAudioStream_getFormat(mStream);
    if (mRequested.dataFormat != AAUDIO_FORMAT_UNSPECIFIED) {
        ASSERT_EQ(mRequested.dataFormat, mActual.dataFormat);
    }

    ASSERT_NE(AAudioStream_getHardwareFormat(mStream), AAUDIO_FORMAT_UNSPECIFIED);
    ASSERT_NE(AAudioStream_getHardwareFormat(mStream), AAUDIO_FORMAT_INVALID);
    ASSERT_TRUE(sValidStreamFormats.find(AAudioStream_getHardwareFormat(mStream)) !=
            sValidStreamFormats.end());

    mActual.perfMode = AAudioStream_getPerformanceMode(mStream);
    if (mRequested.perfMode != AAUDIO_PERFORMANCE_MODE_NONE
            && mRequested.perfMode != mActual.perfMode) {
        // Since we are covering all possible values, the "actual" mode
        // will also be tested, so no need to run the same test twice.
        __android_log_print(ANDROID_LOG_WARN, LOG_TAG, "Performance mode %s is not available",
                performanceModeToString(mRequested.sharingMode));
        return;
    }

    mFramesPerBurst = AAudioStream_getFramesPerBurst(mStream);
    ASSERT_GE(mFramesPerBurst, 16);
    const int32_t maxFramesPerBurst =
            mActual.sampleRate * sMaxFramesPerBurstMs.at(mActual.perfMode) / MILLIS_PER_SECOND;
    ASSERT_LE(mFramesPerBurst, maxFramesPerBurst);

    int32_t actualBufferSize = AAudioStream_getBufferSizeInFrames(mStream);
    ASSERT_GT(actualBufferSize, 0);
    ASSERT_GT(AAudioStream_setBufferSizeInFrames(mStream, actualBufferSize), 0);

    *success = true;
}

void StreamBuilderHelper::close() {
    if (mBuilder != nullptr) {
        ASSERT_EQ(AAUDIO_OK, AAudioStreamBuilder_delete(mBuilder));
    }
    if (mStream != nullptr) {
        ASSERT_EQ(AAUDIO_OK, AAudioStream_close(mStream));
    }
}

void StreamBuilderHelper::streamCommand(
        StreamCommand cmd, aaudio_stream_state_t fromState, aaudio_stream_state_t toState) {
    ASSERT_EQ(AAUDIO_OK, cmd(mStream));
    aaudio_stream_state_t state = AAUDIO_STREAM_STATE_UNINITIALIZED;
    ASSERT_EQ(AAUDIO_OK,
            AAudioStream_waitForStateChange(mStream, fromState, &state, DEFAULT_STATE_TIMEOUT));
    ASSERT_EQ(toState, state);
}

InputStreamBuilderHelper::InputStreamBuilderHelper(
        aaudio_sharing_mode_t requestedSharingMode,
        aaudio_performance_mode_t requestedPerfMode,
        aaudio_format_t requestedFormat,
        int32_t requestedSampleRate)
        : StreamBuilderHelper{AAUDIO_DIRECTION_INPUT,
            requestedSampleRate, 1, requestedFormat, requestedSharingMode, requestedPerfMode} {}


OutputStreamBuilderHelper::OutputStreamBuilderHelper(
        aaudio_sharing_mode_t requestedSharingMode,
        aaudio_performance_mode_t requestedPerfMode,
        aaudio_format_t requestedFormat,
        int32_t requestedSampleRate)
        : StreamBuilderHelper{AAUDIO_DIRECTION_OUTPUT,
            requestedSampleRate, 2, requestedFormat, requestedSharingMode, requestedPerfMode} {}

void OutputStreamBuilderHelper::initBuilder() {
    StreamBuilderHelper::initBuilder();
    AAudioStreamBuilder_setBufferCapacityInFrames(mBuilder, kBufferCapacityFrames);
}

AAudioExtensions::AAudioExtensions() {
    mMMapSupported =
            std::any_of(ALL_VALID_OUTPUT_DEVICES.begin(), ALL_VALID_OUTPUT_DEVICES.end(),
                        [this](AAudio_DeviceType deviceType) {
                            return isPolicyEnabled(
                                    getPlatformMMapPolicy(deviceType, AAUDIO_DIRECTION_OUTPUT));
                        }) ||
            std::any_of(ALL_VALID_INPUT_DEVICES.begin(), ALL_VALID_INPUT_DEVICES.end(),
                        [this](AAudio_DeviceType deviceType) {
                            return isPolicyEnabled(
                                    getPlatformMMapPolicy(deviceType, AAUDIO_DIRECTION_INPUT));
                        });

    mMMapExclusiveSupported =
            std::any_of(ALL_VALID_OUTPUT_DEVICES.begin(), ALL_VALID_OUTPUT_DEVICES.end(),
                        [this](AAudio_DeviceType deviceType) {
                            return isPolicyEnabled(
                                    getPlatformMMapExclusivePolicy(deviceType,
                                                                   AAUDIO_DIRECTION_OUTPUT));
                        }) ||
            std::any_of(ALL_VALID_INPUT_DEVICES.begin(), ALL_VALID_INPUT_DEVICES.end(),
                        [this](AAudio_DeviceType deviceType) {
                            return isPolicyEnabled(
                                    getPlatformMMapExclusivePolicy(deviceType,
                                                                   AAUDIO_DIRECTION_INPUT));
                        });
}

int AAudioExtensions::getIntegerProperty(const char *name, int defaultValue) {
    int result = defaultValue;
    char valueText[PROP_VALUE_MAX] = {0};
    if (__system_property_get(name, valueText) != 0) {
        result = atoi(valueText);
    }
    return result;
}

static std::atomic_int sAudioServerCrashCount = 0;
static int sLastAudioServerCrashCount = 0;

void onBinderDied(void* /*cookie*/) {
    sAudioServerCrashCount += 1;
    AudioServerCrashMonitor::getInstance().onAudioServerCrash();
}

AudioServerCrashMonitor::AudioServerCrashMonitor()
        : mDeathRecipient{ScopedAIBinder_DeathRecipient(
                AIBinder_DeathRecipient_new(onBinderDied))} {
    linkToDeath();
}

bool AudioServerCrashMonitor::isDeathRecipientLinked() {
    std::lock_guard<std::mutex> guard(mMutex);
    return mDeathRecipientLinked;
}

void AudioServerCrashMonitor::linkToDeath() {
    std::lock_guard<std::mutex> guard(mMutex);
    if (getAudioFlinger_l().get() == nullptr) {
        __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "Failed to get audio flinger");
    } else {
        auto ret = AIBinder_linkToDeath(mAudioFlinger.get(), mDeathRecipient.get(),
                                        nullptr /* cookie */);
        if (ret != STATUS_OK) {
            __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "Failed to link to death, err=%d", ret);
        } else {
            mDeathRecipientLinked = true;
        }
    }
}

void AudioServerCrashMonitor::onAudioServerCrash() {
    std::lock_guard<std::mutex> guard(mMutex);
    mDeathRecipientLinked = false;
    mAudioFlinger.set(nullptr);
}

namespace {

JNIEnv* getJNIEnv() {
    JavaVM* vm = GetJavaVM();
    EXPECT_NE(nullptr, vm);
    JNIEnv* env = nullptr;
    jint attach = vm->AttachCurrentThread(&env, nullptr);
    EXPECT_EQ(JNI_OK, attach);
    EXPECT_NE(nullptr, env);
    return env;
}

#define CALL_JAVA_STATIC_METHOD(_jtype, _jname)                                                 \
    _jtype callJavaStatic##_jname##Function(JNIEnv* env, const char* className,                 \
                                            const char* funcName, const char* signature, ...) { \
        _jtype result;                                                                          \
        if (env == nullptr) {                                                                   \
            env = getJNIEnv();                                                                  \
        }                                                                                       \
        jclass cl = env->FindClass(className);                                                  \
        EXPECT_NE(nullptr, cl);                                                                 \
        jmethodID mid = env->GetStaticMethodID(cl, funcName, signature);                        \
        EXPECT_NE(nullptr, mid);                                                                \
        va_list args;                                                                           \
        va_start(args, signature);                                                              \
        result = env->CallStatic##_jname##MethodV(cl, mid, args);                               \
        va_end(args);                                                                           \
        return result;                                                                          \
    }

CALL_JAVA_STATIC_METHOD(jobject, Object)
CALL_JAVA_STATIC_METHOD(jboolean, Boolean)
CALL_JAVA_STATIC_METHOD(jint, Int)

void callJavaStaticVoidFunction(
        JNIEnv* env, const char* className,
        const char* funcName, const char* signature, ...) {
    if (env == nullptr) {
        env = getJNIEnv();
    }
    jclass cl = env->FindClass(className);
    EXPECT_NE(nullptr, cl);
    jmethodID mid = env->GetStaticMethodID(cl, funcName, signature);
    EXPECT_NE(nullptr, mid);
    va_list args;
    va_start(args, signature);
    env->CallStaticVoidMethod(cl, mid, args);
    va_end(args);
}

} // namespace

SpAIBinder AudioServerCrashMonitor::getAudioFlinger_l() {
    if (mAudioFlinger.get() != nullptr) {
        return mAudioFlinger;
    }

    JNIEnv *env = getJNIEnv();
    jobject object = callJavaStaticObjectFunction(
            env, "android/nativemedia/aaudio/AAudioTests",
            "getAudioFlinger", "()Landroid/os/IBinder;");
    EXPECT_NE(nullptr, object);

    mAudioFlinger = SpAIBinder(AIBinder_fromJavaBinder(env, object));
    return mAudioFlinger;
}

void AAudioCtsBase::SetUp() {
    checkIfAudioServerCrash();
}

void AAudioCtsBase::TearDown() {
    checkIfAudioServerCrash();
}

void AAudioCtsBase::checkIfAudioServerCrash() {
    EXPECT_EQ(sLastAudioServerCrashCount, sAudioServerCrashCount);
    sLastAudioServerCrashCount = sAudioServerCrashCount;
    EXPECT_TRUE(AudioServerCrashMonitor::getInstance().isDeathRecipientLinked());
    if (!AudioServerCrashMonitor::getInstance().isDeathRecipientLinked()) {
        AudioServerCrashMonitor::getInstance().linkToDeath();
    }
}

bool isIEC61937Supported() {
    return (bool) callJavaStaticBooleanFunction(
            nullptr, "android/nativemedia/aaudio/AAudioTests", "isIEC61937Supported", "()Z");
}

bool isEchoReferenceSupported() {
    return (bool) callJavaStaticBooleanFunction(
            nullptr, "android/nativemedia/aaudio/AAudioTests", "isEchoReferenceSupported", "()Z");
}

void enableAudioOutputPermission() {
    callJavaStaticVoidFunction(
            nullptr, "android/nativemedia/aaudio/AAudioTests", "enableAudioOutputPermission",
            "()V");
}

void enableAudioHotwordPermission() {
    callJavaStaticVoidFunction(
            nullptr, "android/nativemedia/aaudio/AAudioTests", "enableAudioHotwordPermission",
            "()V");
}

void disablePermissions() {
    callJavaStaticVoidFunction(
            nullptr, "android/nativemedia/aaudio/AAudioTests", "disablePermissions", "()V");
}

bool isCompressedFormat(aaudio_format_t format) {
    switch (format) {
        case AAUDIO_FORMAT_PCM_I16:
        case AAUDIO_FORMAT_PCM_FLOAT:
        case AAUDIO_FORMAT_PCM_I24_PACKED:
        case AAUDIO_FORMAT_PCM_I32:
            return false;
        default:
            return true;
    }
}

int getDeviceTypeFromId(int32_t deviceId) {
    return callJavaStaticIntFunction(nullptr, "android/nativemedia/aaudio/AAudioTests",
                                     "getDeviceTypeFromId", "(I)I", (jint)deviceId);
}

int getOutChannelCountMax() {
    static int outChannelCountMax =
            (int)callJavaStaticIntFunction(nullptr, "android/nativemedia/aaudio/AAudioTests",
                                           "getOutChannelCountMax", "()I");
    return outChannelCountMax;
}

namespace {

// The encoding values defined below must match the values in AudioFormat.java
static constexpr int ENCODING_INVALID = 0;
static constexpr int ENCODING_PCM_16BIT = 2;
static constexpr int ENCODING_PCM_FLOAT = 4;
static constexpr int ENCODING_PCM_24BIT_PACKED = 21;
static constexpr int ENCODING_PCM_32BIT = 22;
static constexpr int ENCODING_IEC61937 = 13;
static constexpr int ENCODING_MP3 = 9;
static constexpr int ENCODING_AAC_LC = 10;
static constexpr int ENCODING_AAC_HE_V1 = 11;
static constexpr int ENCODING_AAC_HE_V2 = 12;
static constexpr int ENCODING_AAC_ELD = 15;
static constexpr int ENCODING_AAC_XHE = 16;
static constexpr int ENCODING_OPUS = 20;
int getJavaEncoding(aaudio_format_t format) {
    switch (format) {
        case AAUDIO_FORMAT_PCM_I16:
            return ENCODING_PCM_16BIT;
        case AAUDIO_FORMAT_PCM_FLOAT:
            return ENCODING_PCM_FLOAT;
        case AAUDIO_FORMAT_PCM_I24_PACKED:
            return ENCODING_PCM_24BIT_PACKED;
        case AAUDIO_FORMAT_PCM_I32:
            return ENCODING_PCM_32BIT;
        case AAUDIO_FORMAT_IEC61937:
            return ENCODING_IEC61937;
        case AAUDIO_FORMAT_MP3:
            return ENCODING_MP3;
        case AAUDIO_FORMAT_AAC_LC:
            return ENCODING_AAC_LC;
        case AAUDIO_FORMAT_AAC_HE_V1:
            return ENCODING_AAC_HE_V1;
        case AAUDIO_FORMAT_AAC_HE_V2:
            return ENCODING_AAC_HE_V2;
        case AAUDIO_FORMAT_AAC_ELD:
            return ENCODING_AAC_ELD;
        case AAUDIO_FORMAT_AAC_XHE:
            return ENCODING_AAC_XHE;
        case AAUDIO_FORMAT_OPUS:
            return ENCODING_OPUS;
        default:
            return ENCODING_INVALID;
    }
}

// The channel values defined below must match the values in AudioFormat.java
static constexpr int CHANNEL_INVALID = 0;
static constexpr int CHANNEL_IN_STEREO = (0x4 | 0x8);
static constexpr int CHANNEL_OUT_STEREO = (0x4 | 0x8);
// Currently, this function only support STEREO, add new channel mask mapping if needed.
// The returned value must match the value defined in JAVA AudioFormat.java
int getJavaChannelMask(aaudio_channel_mask_t channelMask, bool isInput = false) {
    switch (channelMask) {
        case AAUDIO_CHANNEL_STEREO:
            return isInput ? CHANNEL_IN_STEREO : CHANNEL_OUT_STEREO;
        default:
            return CHANNEL_INVALID;
    }
}

} // namespace

bool isOffloadSupported(aaudio_format_t format, aaudio_channel_mask_t channelMask, int sampleRate) {
    return (bool)callJavaStaticBooleanFunction(nullptr /*env*/,
                                               "android/nativemedia/aaudio/AAudioTests",
                                               "isOffloadSupported", "(III)Z",
                                               (jint)getJavaEncoding(format),
                                               (jint)getJavaChannelMask(channelMask),
                                               (jint)sampleRate);
}

namespace {

static constexpr int SDK = 0;
static constexpr int BAKLAVA = 36;

} // namespace

int getSdkVersionFull() {
    static int kSdkVersionFull =
            (int)callJavaStaticIntFunction(nullptr /*env*/,
                                           "android/nativemedia/aaudio/AAudioTests",
                                           "getVersionFull", "(I)I", SDK);
    return kSdkVersionFull;
}

int getVersionCodeFullBaklava() {
    static int kVersionCodeFullBaklava =
            (int)callJavaStaticIntFunction(nullptr /*env*/,
                                           "android/nativemedia/aaudio/AAudioTests",
                                           "getVersionFull", "(I)I", BAKLAVA);
    return kVersionCodeFullBaklava;
}

int getMediaPerformanceClass() {
    static int kMediaPerformanceClass =
            (int)callJavaStaticIntFunction(nullptr /*env*/,
                                           "android/nativemedia/aaudio/AAudioTests",
                                           "getMediaPerformanceClass", "()I");
    return kMediaPerformanceClass;
}

int getSpeakerDeviceId() {
    static int kSpeakerDeviceId =
            (int)callJavaStaticIntFunction(nullptr /*env*/,
                                           "android/nativemedia/aaudio/AAudioTests",
                                           "getSpeakerDeviceId", "()I");
    return kSpeakerDeviceId;
}

void reportMmapSupportedToMediaPerfClass(bool hasSpeaker, bool mmapOnSpeakerPathSupported) {
    jboolean jHasSpeaker = hasSpeaker ? JNI_TRUE : JNI_FALSE;
    jboolean jMmapSupported = mmapOnSpeakerPathSupported ? JNI_TRUE : JNI_FALSE;
    callJavaStaticVoidFunction(nullptr,
                               "android/nativemedia/aaudio/AAudioTests",
                               "reportMmapSupportedToMediaPerfClass", "(ZZ)V",
                               jHasSpeaker, jMmapSupported);
}

void permissionBarrier() {
    __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, "%s start", __func__);
    callJavaStaticVoidFunction(nullptr /*env*/, "android/nativemedia/aaudio/AAudioTests",
                               "permissionBarrier", "()V");
    __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, "%s finish", __func__);
}

// Intentionally duplicates AAudio_isChannelAcnMask from AAudioUtilities as it is not a public API.
bool isAcnChannelMask(AAudio_ChannelAcnMask channelMask) {
    switch (channelMask) {
        case AAUDIO_CHANNEL_ACN_ORDER_0:
        case AAUDIO_CHANNEL_ACN_ORDER_1:
        case AAUDIO_CHANNEL_ACN_ORDER_2:
        case AAUDIO_CHANNEL_ACN_ORDER_3:
        case AAUDIO_CHANNEL_ACN_ORDER_4:
        case AAUDIO_CHANNEL_ACN_ORDER_5:
        case AAUDIO_CHANNEL_ACN_ORDER_6:
        case AAUDIO_CHANNEL_ACN_ORDER_7:
        case AAUDIO_CHANNEL_ACN_ORDER_8:
        case AAUDIO_CHANNEL_ACN_ORDER_9:
        case AAUDIO_CHANNEL_ACN_ORDER_10:
        case AAUDIO_CHANNEL_ACN_ORDER_11:
        case AAUDIO_CHANNEL_ACN_ORDER_12:
        case AAUDIO_CHANNEL_ACN_ORDER_13:
        case AAUDIO_CHANNEL_ACN_ORDER_14:
        case AAUDIO_CHANNEL_ACN_ORDER_0_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_1_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_2_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_3_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_4_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_5_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_6_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_7_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_8_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_9_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_10_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_11_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_12_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_13_HRZ:
        case AAUDIO_CHANNEL_ACN_ORDER_14_HRZ:
            return true;
        default:
            return false;
    }
}
