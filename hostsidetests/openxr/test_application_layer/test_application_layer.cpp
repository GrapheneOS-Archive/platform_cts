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
#include <dlfcn.h>
#include <jni.h>
#include <openxr/openxr.h>
#include <openxr/openxr_loader_negotiation.h>
#include <openxr/openxr_platform.h>
#include <string.h>

#define LOG_TAG "CtsOpenXrTestActivity"
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

const char* test_layer_loading(void* vm, void* context, bool requestLayer) {
    const char* const soname = "libopenxr.so";
    void* const so = dlopen(soname, RTLD_LAZY | RTLD_LOCAL);
    if (so == nullptr) {
        ALOGI("dlopen libopenxr.so must return a valid pointer");
        return "ERROR";
    }

    const auto get_proc_addr =
            reinterpret_cast<PFN_xrGetInstanceProcAddr>(dlsym(so, "xrGetInstanceProcAddr"));
    if (get_proc_addr == nullptr) {
        ALOGI("xrGetInstanceProcAddr must be defined");
        return "ERROR";
    }

    PFN_xrInitializeLoaderKHR initialize = nullptr;
    XrResult result = get_proc_addr(XR_NULL_HANDLE, "xrInitializeLoaderKHR",
                                    reinterpret_cast<PFN_xrVoidFunction*>(&initialize));
    if (result != XR_SUCCESS || initialize == nullptr) {
        ALOGI("xrGetInstanceProcAddr MUST return valid xrInitializeLoaderKHR pointer");
        return "ERROR";
    }

    const XrLoaderInitInfoAndroidKHR loader_android_info{
            .type = XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR,
            .next = nullptr,
            .applicationVM = vm,
            .applicationContext = context,
    };

    result = initialize(
            reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&loader_android_info));
    if (result != XR_SUCCESS) {
        ALOGI("xrInitializeLoaderKHR failed");
        return "ERROR";
    }

    PFN_xrCreateInstance create_instance = nullptr;
    get_proc_addr(XR_NULL_HANDLE, "xrCreateInstance",
                  reinterpret_cast<PFN_xrVoidFunction*>(&create_instance));

    const char* const layer_names[] = {"XR_APILAYER_CTS_test_layer"};

    const XrInstanceCreateInfo create_instance_info{
            .type = XR_TYPE_INSTANCE_CREATE_INFO,
            .next = nullptr,
            .applicationInfo = {.applicationName = "CtsOpenXrTestActivity",
                                .applicationVersion = 1,
                                .engineName = "CtsOpenXrTestActivity",
                                .engineVersion = 1,
                                .apiVersion = XR_CURRENT_API_VERSION},
            .enabledApiLayerCount = requestLayer ? 1u : 0u,
            .enabledApiLayerNames = requestLayer ? layer_names : nullptr,
    };

    XrInstance instance = XR_NULL_HANDLE;
    result = create_instance(&create_instance_info, &instance);

    switch (result) {
        case XR_SUCCESS: {
            bool(XRAPI_PTR * testLayer_xrLayerLoadedANDROIDCTS)() = nullptr;
            bool layerLoaded = false;
            if (get_proc_addr(instance, "testLayer_xrLayerLoadedANDROIDCTS",
                              reinterpret_cast<PFN_xrVoidFunction*>(
                                      &testLayer_xrLayerLoadedANDROIDCTS)) == XR_SUCCESS &&
                testLayer_xrLayerLoadedANDROIDCTS != nullptr) {
                layerLoaded = testLayer_xrLayerLoadedANDROIDCTS();
            }

            PFN_xrDestroyInstance destroy_instance = nullptr;
            get_proc_addr(instance, "xrDestroyInstance",
                          reinterpret_cast<PFN_xrVoidFunction*>(&destroy_instance));
            if (destroy_instance != nullptr) {
                destroy_instance(instance);
            }
            return layerLoaded ? "SUCCESS_LAYER_LOADED" : "SUCCESS_LAYER_NOT_LOADED";
        }
        default: {
            ALOGI("Create instance failed with %d", result);
            return "ERROR";
        }
    }
}

} // namespace

#define JNI_METHOD(name) \
    Java_android_openxr_cts_test_1application_1layer_CtsOpenXrLayerDeviceTest_##name

extern "C" JNIEXPORT jstring JNICALL JNI_METHOD(testLayerLoadingNative)(JNIEnv* env,
                                                                        jobject /*thiz*/,
                                                                        jobject context,
                                                                        jboolean requestLayer) {
    ALOGI("JNI_METHOD(testLayerLoadingNative)");
    JavaVM* vm = nullptr;
    env->GetJavaVM(&vm);
    const char* result = test_layer_loading(vm, context, requestLayer);
    return env->NewStringUTF(result);
}
