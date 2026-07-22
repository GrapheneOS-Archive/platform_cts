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
#ifndef CTS_MEDIA_TEST_AAUDIO_UTILS_H
#define CTS_MEDIA_TEST_AAUDIO_UTILS_H

#include <aaudio/AAudio.h>
#include <android-base/thread_annotations.h>
#include <android/binder_auto_utils.h>
#include <android/binder_ibinder.h>
#include <dlfcn.h>
#include <gtest/gtest.h>
#include <sys/system_properties.h>

#include <atomic>
#include <map>
#include <mutex>
#include <set>
#include <unordered_set>

#include "test_aaudio.h" // NANOS_PER_MILLISECOND
int64_t getNanoseconds(clockid_t clockId = CLOCK_MONOTONIC);
const char* performanceModeToString(aaudio_performance_mode_t mode);
const char* sharingModeToString(aaudio_sharing_mode_t mode);
const char* directionToString(aaudio_direction_t direction);
const char* formatToString(aaudio_format_t format);
const char* usageToString(aaudio_usage_t usage);
const char* contentTypeToString(aaudio_content_type_t type);
const char* channelMaskToString(aaudio_channel_mask_t mask);
const char* acnChannelMaskToString(AAudio_ChannelAcnMask mask);
const char* inputPresetToString(aaudio_input_preset_t inputPreset);

static constexpr const char* FEATURE_PLAYBACK = "android.hardware.audio.output";
static constexpr const char* FEATURE_RECORDING = "android.hardware.microphone";
static constexpr const char* FEATURE_LOW_LATENCY = "android.hardware.audio.low_latency";
bool deviceSupportsFeature(const char* feature);
int getOutChannelCountMax();

const static std::set<aaudio_policy_t> ALL_VALID_POLICIES = {AAUDIO_POLICY_NEVER,
                                                             AAUDIO_POLICY_AUTO,
                                                             AAUDIO_POLICY_ALWAYS};
const static std::set<AAudio_DeviceType> ALL_VALID_OUTPUT_DEVICES = {
        AAUDIO_DEVICE_BUILTIN_EARPIECE,
        AAUDIO_DEVICE_BUILTIN_SPEAKER,
        AAUDIO_DEVICE_WIRED_HEADSET,
        AAUDIO_DEVICE_WIRED_HEADPHONES,
        AAUDIO_DEVICE_LINE_ANALOG,
        AAUDIO_DEVICE_LINE_DIGITAL,
        AAUDIO_DEVICE_BLUETOOTH_SCO,
        AAUDIO_DEVICE_BLUETOOTH_A2DP,
        AAUDIO_DEVICE_HDMI,
        AAUDIO_DEVICE_HDMI_ARC,
        AAUDIO_DEVICE_HDMI_EARC,
        AAUDIO_DEVICE_USB_DEVICE,
        AAUDIO_DEVICE_USB_HEADSET,
        AAUDIO_DEVICE_USB_ACCESSORY,
        AAUDIO_DEVICE_DOCK,
        AAUDIO_DEVICE_DOCK_ANALOG,
        AAUDIO_DEVICE_FM,
        AAUDIO_DEVICE_TELEPHONY,
        AAUDIO_DEVICE_AUX_LINE,
        AAUDIO_DEVICE_IP,
        AAUDIO_DEVICE_BUS,
        AAUDIO_DEVICE_HEARING_AID,
        AAUDIO_DEVICE_BUILTIN_SPEAKER_SAFE,
        AAUDIO_DEVICE_REMOTE_SUBMIX,
        AAUDIO_DEVICE_BLE_HEADSET,
        AAUDIO_DEVICE_BLE_SPEAKER,
        AAUDIO_DEVICE_BLE_BROADCAST,
        AAUDIO_DEVICE_BLE_HEARING_AID,
        AAUDIO_DEVICE_BLE_CENTRAL,
};
const static std::set<AAudio_DeviceType> ALL_VALID_INPUT_DEVICES = {
        AAUDIO_DEVICE_BUILTIN_MIC,
        AAUDIO_DEVICE_BLUETOOTH_SCO,
        AAUDIO_DEVICE_WIRED_HEADSET,
        AAUDIO_DEVICE_HDMI,
        AAUDIO_DEVICE_TELEPHONY,
        AAUDIO_DEVICE_DOCK,
        AAUDIO_DEVICE_DOCK_ANALOG,
        AAUDIO_DEVICE_USB_ACCESSORY,
        AAUDIO_DEVICE_USB_DEVICE,
        AAUDIO_DEVICE_USB_HEADSET,
        AAUDIO_DEVICE_FM_TUNER,
        AAUDIO_DEVICE_TV_TUNER,
        AAUDIO_DEVICE_LINE_ANALOG,
        AAUDIO_DEVICE_LINE_DIGITAL,
        AAUDIO_DEVICE_BLUETOOTH_A2DP,
        AAUDIO_DEVICE_IP,
        AAUDIO_DEVICE_BUS,
        AAUDIO_DEVICE_REMOTE_SUBMIX,
        AAUDIO_DEVICE_BLE_HEADSET,
        AAUDIO_DEVICE_HDMI_ARC,
        AAUDIO_DEVICE_HDMI_EARC,
        AAUDIO_DEVICE_BLE_HEARING_AID,
        AAUDIO_DEVICE_BLE_CENTRAL,
        AAUDIO_DEVICE_BLE_CENTRAL_BROADCAST,
};

class StreamBuilderHelper {
  public:
    struct Parameters {
        int32_t sampleRate;
        int32_t channelCount;
        aaudio_format_t dataFormat;
        aaudio_sharing_mode_t sharingMode;
        aaudio_performance_mode_t perfMode;
    };

    void initBuilder();
    void createAndVerifyStream(bool *success);
    void close();

    void startStream() {
        streamCommand(&AAudioStream_requestStart,
                AAUDIO_STREAM_STATE_STARTING, AAUDIO_STREAM_STATE_STARTED);
    }
    void pauseStream() {
        streamCommand(&AAudioStream_requestPause,
                AAUDIO_STREAM_STATE_PAUSING, AAUDIO_STREAM_STATE_PAUSED);
    }
    void stopStream() {
        streamCommand(&AAudioStream_requestStop,
                AAUDIO_STREAM_STATE_STOPPING, AAUDIO_STREAM_STATE_STOPPED);
    }

    void waitForState(aaudio_stream_state_t targetState) {
        aaudio_stream_state_t state = AAUDIO_STREAM_STATE_UNKNOWN;
        const int kNumTries = 4; // max number of states we expect to transition through
        for (int i = 0; ((i < kNumTries) && (state != targetState)); i++) {
            EXPECT_EQ(AAUDIO_OK, AAudioStream_waitForStateChange(stream(),
                                                                 state,
                                                                 &state,
                                                                 DEFAULT_STATE_TIMEOUT));
        }
    }

    void flushStream() {
        streamCommand(&AAudioStream_requestFlush,
                AAUDIO_STREAM_STATE_FLUSHING, AAUDIO_STREAM_STATE_FLUSHED);
    }

    AAudioStreamBuilder* builder() const { return mBuilder; }
    AAudioStream* stream() const { return mStream; }
    const Parameters& actual() const { return mActual; }
    int32_t framesPerBurst() const { return mFramesPerBurst; }

  protected:
    StreamBuilderHelper(aaudio_direction_t direction, int32_t sampleRate,
            int32_t channelCount, aaudio_format_t dataFormat,
            aaudio_sharing_mode_t sharingMode, aaudio_performance_mode_t perfMode);
    ~StreamBuilderHelper();

    typedef aaudio_result_t (StreamCommand)(AAudioStream*);
    void streamCommand(
            StreamCommand cmd, aaudio_stream_state_t fromState, aaudio_stream_state_t toState);

    static const std::map<aaudio_performance_mode_t, int64_t> sMaxFramesPerBurstMs;
    static const std::unordered_set<aaudio_format_t> sValidStreamFormats;
    const aaudio_direction_t mDirection;
    const Parameters mRequested;
    Parameters mActual;
    int32_t mFramesPerBurst;
    AAudioStreamBuilder *mBuilder;
    AAudioStream *mStream;

  private:
    const int32_t kMinValidSampleRate = 8000; // 8 kHz
    const int32_t kMaxValidSampleRate = 2000000; // 2 MHz
    const int32_t kMinValidChannelCount = 1;
    const int32_t kMaxValidChannelCount = getOutChannelCountMax();
};

class InputStreamBuilderHelper : public StreamBuilderHelper {
  public:
    InputStreamBuilderHelper(
            aaudio_sharing_mode_t requestedSharingMode,
            aaudio_performance_mode_t requestedPerfMode,
            aaudio_format_t requestedFormat = AAUDIO_FORMAT_PCM_FLOAT,
            int32_t requestedSampleRate = 48000);
};

class OutputStreamBuilderHelper : public StreamBuilderHelper {
  public:
    OutputStreamBuilderHelper(
            aaudio_sharing_mode_t requestedSharingMode,
            aaudio_performance_mode_t requestedPerfMode,
            aaudio_format_t requestedFormat = AAUDIO_FORMAT_PCM_I16,
            int32_t requestSampleRate = 48000);
    void initBuilder();

  private:
    const int32_t kBufferCapacityFrames = 2000;
};

class AAudioExtensions {
public:
    AAudioExtensions();

    static bool isPolicyEnabled(int32_t policy) {
        return (policy == AAUDIO_POLICY_AUTO || policy == AAUDIO_POLICY_ALWAYS);
    }

    static AAudioExtensions &getInstance() {
        static AAudioExtensions instance;
        return instance;
    }

    static int getMMapPolicyProperty() {
        return getIntegerProperty("aaudio.mmap_policy", AAUDIO_UNSPECIFIED);
    }

    aaudio_policy_t getMMapPolicy() { return AAudio_getMMapPolicy(); }

    int32_t setMMapPolicy(aaudio_policy_t policy) { return AAudio_setMMapPolicy(policy); }

    bool isMMapUsed(AAudioStream* aaudioStream) { return AAudioStream_isMMapUsed(aaudioStream); }

    int32_t setMMapEnabled(bool enabled) {
        return setMMapPolicy(enabled ? AAUDIO_POLICY_AUTO : AAUDIO_POLICY_NEVER);
    }

    bool isMMapEnabled() { return isPolicyEnabled(AAudio_getMMapPolicy()); }

    bool isMMapSupported() const {
        return mMMapSupported;
    }

    bool isMMapExclusiveSupported() const {
        return mMMapExclusiveSupported;
    }

    aaudio_policy_t getPlatformMMapPolicy(AAudio_DeviceType device,
                                          aaudio_direction_t direction) const {
        return AAudio_getPlatformMMapPolicy(device, direction);
    }

    aaudio_policy_t getPlatformMMapExclusivePolicy(AAudio_DeviceType device,
                                                   aaudio_direction_t direction) const {
        return AAudio_getPlatformMMapExclusivePolicy(device, direction);
    }

    bool isMMapSupportedFor(AAudio_DeviceType deviceType, aaudio_direction_t direction) const {
        return isPolicyEnabled(getPlatformMMapPolicy(deviceType, direction));
    }

private:

    static int getIntegerProperty(const char *name, int defaultValue);

    bool mMMapSupported;
    bool mMMapExclusiveSupported;
};

class AudioServerCrashMonitor {
public:
    static AudioServerCrashMonitor& getInstance() {
        static AudioServerCrashMonitor instance;
        return instance;
    }

    void linkToDeath();

    bool isDeathRecipientLinked();
    void onAudioServerCrash();

private:
    AudioServerCrashMonitor();

    ::ndk::SpAIBinder getAudioFlinger_l() REQUIRES(mMutex);

    ::ndk::SpAIBinder mAudioFlinger GUARDED_BY(mMutex);
    ::ndk::ScopedAIBinder_DeathRecipient mDeathRecipient;
    bool mDeathRecipientLinked = false;

    std::mutex mMutex;
};

class AAudioCtsBase : public ::testing::Test {
protected:
    void SetUp() override;
    void TearDown() override;

private:
    void checkIfAudioServerCrash();
};

bool isIEC61937Supported();

bool isEchoReferenceSupported();

void enableAudioOutputPermission();

void enableAudioHotwordPermission();

void disablePermissions();

bool isCompressedFormat(aaudio_format_t format);

int getDeviceTypeFromId(int32_t deviceId);

bool isOffloadSupported(aaudio_format_t format, aaudio_channel_mask_t channelMask, int sampleRate);

bool isAcnChannelMask(AAudio_ChannelAcnMask channelMask);

int getSdkVersionFull();

int getVersionCodeFullBaklava();

int getMediaPerformanceClass();

int getSpeakerDeviceId();

void reportMmapSupportedToMediaPerfClass(bool hasSpeaker, bool mmapOnSpeakerPathSupported);

void permissionBarrier();

class AAudioTestEnvironment : public ::testing::Environment {
public:
    void SetUp() override { permissionBarrier(); }
};
// The test is run with GtestRunner, RUN_ALL_TESTS is called from there. In that case, use
// a global variable for global environment setup.
testing::Environment* const gAAudioTestEnv =
        testing::AddGlobalTestEnvironment(new AAudioTestEnvironment);

#endif  // CTS_MEDIA_TEST_AAUDIO_UTILS_H
