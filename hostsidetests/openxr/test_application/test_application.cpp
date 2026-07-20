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

#define LOG_TAG "CtsOpenXrTestActivity"
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define JNI_METHOD(name) Java_android_openxr_cts_test_1application_CtsOpenXrDeviceTest_##name

namespace {

/**
 * Validate libopenxr backwards compatibility functionality.
 */
const char* test_runtime_interface(void* vm, void* context, bool initializeLoader) {
    const char* const soname = "libopenxr.so";
    void* const so = dlopen(soname, RTLD_LAZY | RTLD_LOCAL);
    if (so == nullptr) {
        ALOGI("dlopen libopenxr.so must return a valid pointer");
        return "ERROR";
    }

    XrResult result = XR_ERROR_RUNTIME_FAILURE;
    if (initializeLoader) {
        const auto initialize =
                reinterpret_cast<PFN_xrInitializeLoaderKHR>(dlsym(so, "xrInitializeLoaderKHR"));
        if (initialize == nullptr) {
            ALOGI("Must define xrInitializeLoaderKHR");
            return "ERROR";
        }
        const XrLoaderInitInfoAndroidKHR loader_android_info{
                .type = XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR,
                .applicationVM = vm,
                .applicationContext = context,
        };
        result = initialize(
                reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&loader_android_info));
        if (result != XR_SUCCESS) {
            ALOGI("xrInitializeLoaderKHR failed");
            return "ERROR";
        }
    }

    const auto negotiate = reinterpret_cast<PFN_xrNegotiateLoaderRuntimeInterface>(
            dlsym(so, "xrNegotiateLoaderRuntimeInterface"));
    if (negotiate == nullptr) {
        ALOGI("xrNegotiateLoaderRuntimeInterface must be defined");
        return "ERROR";
    }

    const XrNegotiateLoaderInfo
            negotiate_loader_info{.structType = XR_LOADER_INTERFACE_STRUCT_LOADER_INFO,
                                  .structVersion = XR_LOADER_INFO_STRUCT_VERSION,
                                  .structSize = sizeof(XrNegotiateLoaderInfo),
                                  .minInterfaceVersion = 1,
                                  .maxInterfaceVersion = XR_CURRENT_LOADER_RUNTIME_VERSION,
                                  .minApiVersion = XR_MAKE_VERSION(1, 0, 0),
                                  .maxApiVersion = XR_MAKE_VERSION(1, 0x3ff, 0xfff)};
    XrNegotiateRuntimeRequest
            negotiate_runtime_request{.structType = XR_LOADER_INTERFACE_STRUCT_RUNTIME_REQUEST,
                                      .structVersion = XR_RUNTIME_INFO_STRUCT_VERSION,
                                      .structSize = sizeof(XrNegotiateRuntimeRequest)};

    result = negotiate(&negotiate_loader_info, &negotiate_runtime_request);
    switch (result) {
        case XR_ERROR_INITIALIZATION_FAILED:
            return "XR_ERROR_INITIALIZATION_FAILED";
        case XR_SUCCESS:
            return "XR_SUCCESS";
        default:
            ALOGI("xrNegotiateLoaderRuntimeInterface MUST return XR_ERROR_INITIALIZATION_FAILED or "
                  "XR_SUCCESS");
            return "ERROR";
    }
}

/**
 * Validate libopenxr loader functionality.
 */
const char* test_loader_interface(void* vm, void* context, bool initializeLoader) {
    XrResult result = XR_ERROR_RUNTIME_FAILURE;

    if (initializeLoader) {
        PFN_xrInitializeLoaderKHR initialize = nullptr;
        result = xrGetInstanceProcAddr(XR_NULL_HANDLE, "xrInitializeLoaderKHR",
                                       reinterpret_cast<PFN_xrVoidFunction*>(&initialize));
        if (result != XR_SUCCESS) {
            ALOGI("xrGetInstanceProcAddr MUST return valid xrInitializeLoaderKHR pointer");
            return "ERROR";
        }

        const XrLoaderInitInfoAndroidKHR loader_android_info{
                .type = XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR,
                .applicationVM = vm,
                .applicationContext = context,
        };
        result = initialize(
                reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&loader_android_info));
        if (result != XR_SUCCESS) {
            ALOGI("xrInitializeLoaderKHR failed");
            return "ERROR";
        }
    }

    const XrInstanceCreateInfo
            create_instance_info{.type = XR_TYPE_INSTANCE_CREATE_INFO,
                                 .applicationInfo = {.applicationName = "CtsOpenXrTestActivity",
                                                     .applicationVersion = 1,
                                                     .engineName = "CtsOpenXrTestActivity",
                                                     .engineVersion = 1,
                                                     .apiVersion = XR_CURRENT_API_VERSION}};
    XrInstance instance = XR_NULL_HANDLE;
    result = xrCreateInstance(&create_instance_info, &instance);
    switch (result) {
        case XR_ERROR_RUNTIME_UNAVAILABLE:
            return "XR_ERROR_RUNTIME_UNAVAILABLE";
        case XR_ERROR_API_VERSION_UNSUPPORTED:
            return "XR_ERROR_API_VERSION_UNSUPPORTED";
        case XR_SUCCESS:
            if (xrDestroyInstance(instance) != XR_SUCCESS) {
                ALOGI("xrDestroyInstance failed");
                return "ERROR";
            }
            return "XR_SUCCESS";
        default:
            ALOGI("Create instance MUST return a valid instance OR report "
                  "XR_ERROR_RUNTIME_UNAVAILABLE or XR_ERROR_API_VERSION_UNSUPPORTED");
            return "ERROR";
    }
}

} // namespace

const char* test_runtime_jni_interface(void* vm, void* context) {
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

    PFN_xrCreateInstance create_instance = nullptr;
    XrResult result = get_proc_addr(XR_NULL_HANDLE, "xrCreateInstance",
                                    reinterpret_cast<PFN_xrVoidFunction*>(&create_instance));
    if (result != XR_SUCCESS || create_instance == nullptr) {
        ALOGI("xrGetInstanceProcAddr MUST return valid xrCreateInstance pointer");
        return "ERROR";
    }

    PFN_xrInitializeLoaderKHR initialize = nullptr;
    result = get_proc_addr(XR_NULL_HANDLE, "xrInitializeLoaderKHR",
                           reinterpret_cast<PFN_xrVoidFunction*>(&initialize));
    if (result != XR_SUCCESS || initialize == nullptr) {
        ALOGI("xrGetInstanceProcAddr MUST return valid xrInitializeLoaderKHR pointer");
        return "ERROR";
    }

    const XrLoaderInitInfoAndroidKHR loader_android_info =
            {.type = XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR,
             .next = nullptr,
             .applicationVM = vm,
             .applicationContext = context};
    const XrInstanceCreateInfoAndroidKHR instance_android_info =
            {.type = XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR,
             .next = nullptr,
             .applicationVM = vm,
             .applicationActivity = context};

    result = initialize(
            reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&loader_android_info));
    if (result != XR_SUCCESS) {
        ALOGI("xrInitializeLoaderKHR failed");
        return "ERROR";
    }

    const XrInstanceCreateInfo
            create_instance_info{.type = XR_TYPE_INSTANCE_CREATE_INFO,
                                 .next = &instance_android_info,
                                 .applicationInfo = {.applicationName = "CtsOpenXrTestActivity",
                                                     .applicationVersion = 1,
                                                     .engineName = "CtsOpenXrTestActivity",
                                                     .engineVersion = 1,
                                                     .apiVersion = XR_CURRENT_API_VERSION}};

    XrInstance instance = XR_NULL_HANDLE;
    result = create_instance(&create_instance_info, &instance);

    switch (result) {
        case XR_SUCCESS: {
            bool (XRAPI_PTR *xrGetRemoteClassSuccessANDROIDTS)() = nullptr;
            get_proc_addr(instance, "xrGetRemoteClassSuccessANDROIDTS",
                          reinterpret_cast<PFN_xrVoidFunction*>(&xrGetRemoteClassSuccessANDROIDTS));
            if (!xrGetRemoteClassSuccessANDROIDTS()) {
                return "ERROR";
            }

            PFN_xrDestroyInstance destroy_instance = nullptr;
            get_proc_addr(instance, "xrDestroyInstance",
                          reinterpret_cast<PFN_xrVoidFunction*>(&destroy_instance));
            if (destroy_instance != nullptr) {
                destroy_instance(instance);
            }
            return "XR_SUCCESS";
        }
        default: {
            ALOGI("Create instance failed with %d", result);
            return "ERROR";
        }
    }
}

extern "C" JNIEXPORT jstring JNICALL JNI_METHOD(testRuntimeJniNative)(JNIEnv* env, jobject /*thiz*/,
                                                                      jobject context) {
    ALOGI("JNI_METHOD(testRuntimeJniNative)");
    JavaVM* vm = nullptr;
    env->GetJavaVM(&vm);
    const char* result = test_runtime_jni_interface(vm, context);
    return env->NewStringUTF(result);
}

extern "C" JNIEXPORT jstring JNICALL JNI_METHOD(testRuntimeInterfaceNative)(
        JNIEnv* env, jobject /*thiz*/, jobject context, jboolean initializeLoader) {
    ALOGI("JNI_METHOD(testRuntimeInterfaceNative)");
    JavaVM* vm = nullptr;
    env->GetJavaVM(&vm);
    const char* result = test_runtime_interface(vm, context, initializeLoader);
    return env->NewStringUTF(result);
}

extern "C" JNIEXPORT jstring JNICALL JNI_METHOD(testLoaderInterfaceNative)(
        JNIEnv* env, jobject /*thiz*/, jobject context, jboolean initializeLoader) {
    ALOGI("JNI_METHOD(testLoaderInterfaceNative)");
    JavaVM* vm = nullptr;
    env->GetJavaVM(&vm);
    const char* result = test_loader_interface(vm, context, initializeLoader);
    return env->NewStringUTF(result);
}

extern "C" JNIEXPORT jstring JNICALL JNI_METHOD(testRuntimeInterfaceUnsupportedVersionNative)(
        JNIEnv* env, jobject /*thiz*/, jobject /*context*/) {
    ALOGI("JNI_METHOD(testRuntimeInterfaceUnsupportedVersionNative)");
    const char* const soname = "libopenxr.so";
    void* const so = dlopen(soname, RTLD_LAZY | RTLD_LOCAL);
    if (so == nullptr) {
        ALOGI("dlopen libopenxr.so must return a valid pointer");
        return env->NewStringUTF("ERROR");
    }

    const auto get_proc_addr =
            reinterpret_cast<PFN_xrGetInstanceProcAddr>(dlsym(so, "xrGetInstanceProcAddr"));
    if (get_proc_addr == nullptr) {
        ALOGI("xrGetInstanceProcAddr must be defined");
        dlclose(so);
        return env->NewStringUTF("ERROR");
    }

    PFN_xrCreateInstance create_instance = nullptr;
    XrResult result = get_proc_addr(XR_NULL_HANDLE, "xrCreateInstance",
                                    reinterpret_cast<PFN_xrVoidFunction*>(&create_instance));
    if (result != XR_SUCCESS || create_instance == nullptr) {
        ALOGI("xrGetInstanceProcAddr MUST return valid xrCreateInstance pointer");
        dlclose(so);
        return env->NewStringUTF("ERROR");
    }

    const XrInstanceCreateInfo
            create_instance_info{.type = XR_TYPE_INSTANCE_CREATE_INFO,
                                 .next = nullptr,
                                 .applicationInfo =
                                         {.applicationName = "CtsOpenXrTestActivity",
                                          .applicationVersion = 1,
                                          .engineName = "CtsOpenXrTestActivity",
                                          .engineVersion = 1,
                                          .apiVersion =
                                                  XR_MAKE_VERSION(2, 0, 0)}}; // Request OpenXR 2.0

    XrInstance instance = XR_NULL_HANDLE;
    result = create_instance(&create_instance_info, &instance);
    dlclose(so);

    switch (result) {
        case XR_ERROR_API_VERSION_UNSUPPORTED:
            return env->NewStringUTF("XR_ERROR_API_VERSION_UNSUPPORTED");
        case XR_SUCCESS:
            ALOGI("Create instance with version 2.0 succeeded but should not have.");
            {
                PFN_xrDestroyInstance destroy_instance = nullptr;
                get_proc_addr(instance, "xrDestroyInstance",
                              reinterpret_cast<PFN_xrVoidFunction*>(&destroy_instance));
                if (destroy_instance != nullptr) {
                    destroy_instance(instance);
                }
            }
            return env->NewStringUTF("ERROR");
        default:
            ALOGI("Create instance failed with unexpected error: %d", result);
            return env->NewStringUTF("ERROR");
    }
}
