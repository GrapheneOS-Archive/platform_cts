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
#include <jni.h>
#include <openxr/openxr.h>
#include <openxr/openxr_loader_negotiation.h>
#include <openxr/openxr_platform.h>
#include <openxr/openxr_reflection.h>
#include <string.h>

#define LOG_TAG "OpenXR-TestRuntime"
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define ALOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
int instance = 42;

bool g_loaded_remote_class = false;

XRAPI_ATTR bool XRAPI_CALL xrGetRemoteClassSuccessANDROIDTS() {
    return g_loaded_remote_class;
}
}

extern "C" {


XRAPI_ATTR XrResult XRAPI_CALL xrNegotiateLoaderRuntimeInterface(
        const XrNegotiateLoaderInfo* loader_info, XrNegotiateRuntimeRequest* runtime_request);
XRAPI_ATTR XrResult XRAPI_CALL xrEnumerateInstanceExtensionProperties(
        const char*, uint32_t, uint32_t* property_count_output, XrExtensionProperties*);
XRAPI_ATTR XrResult XRAPI_CALL xrCreateInstance(const XrInstanceCreateInfo* create_info,
                                                XrInstance* instance);
XRAPI_ATTR XrResult XRAPI_CALL xrGetInstanceProcAddr(XrInstance instance, const char* name,
                                                     PFN_xrVoidFunction* function);

XRAPI_ATTR XrResult XRAPI_CALL xrNegotiateLoaderRuntimeInterface(const XrNegotiateLoaderInfo* loader_info,
                                           XrNegotiateRuntimeRequest* runtime_request) {
    if (loader_info->structType != XR_LOADER_INTERFACE_STRUCT_LOADER_INFO ||
        loader_info->structVersion != XR_LOADER_INFO_STRUCT_VERSION ||
        loader_info->structSize != sizeof(XrNegotiateLoaderInfo)) {
        return XR_ERROR_INITIALIZATION_FAILED;
    }

    if (runtime_request->structType != XR_LOADER_INTERFACE_STRUCT_RUNTIME_REQUEST ||
        runtime_request->structVersion != XR_RUNTIME_INFO_STRUCT_VERSION ||
        runtime_request->structSize != sizeof(XrNegotiateRuntimeRequest)) {
        return XR_ERROR_INITIALIZATION_FAILED;
    }

    const uint32_t supported_interface_version = XR_CURRENT_LOADER_RUNTIME_VERSION;
    if (supported_interface_version > loader_info->maxInterfaceVersion ||
        supported_interface_version < loader_info->minInterfaceVersion) {
        return XR_ERROR_INITIALIZATION_FAILED;
    }

    const uint64_t supported_runtime = XR_API_VERSION_1_1;
    const uint32_t supported_runtime_major = XR_VERSION_MAJOR(supported_runtime);

    uint32_t requested_min_runtime_major = XR_VERSION_MAJOR(loader_info->minApiVersion);
    uint32_t requested_max_runtime_major = XR_VERSION_MAJOR(loader_info->maxApiVersion);

    if (supported_runtime_major > requested_max_runtime_major ||
        supported_runtime_major < requested_min_runtime_major) {
        return XR_ERROR_INITIALIZATION_FAILED;
    }

    runtime_request->getInstanceProcAddr = xrGetInstanceProcAddr;
    runtime_request->runtimeInterfaceVersion = supported_interface_version;
    runtime_request->runtimeApiVersion = supported_runtime;

    return XR_SUCCESS;
}

XRAPI_ATTR XrResult XRAPI_CALL xrEnumerateInstanceExtensionProperties(const char*, uint32_t,
                                                uint32_t* property_count_output,
                                                XrExtensionProperties*) {
    if (property_count_output) {
        *property_count_output = 0;
    }
    return XR_SUCCESS;
}

XRAPI_ATTR XrResult XRAPI_CALL xrCreateInstance(const XrInstanceCreateInfo* create_info, XrInstance* instance) {
    if (!create_info || !instance) {
        return XR_ERROR_VALIDATION_FAILURE;
    }
    *instance = reinterpret_cast<XrInstance>(reinterpret_cast<void*>(&instance));

    const void* next = create_info->next;
    const XrInstanceCreateInfoAndroidKHR* instance_android_info = nullptr;
    while (next != nullptr) {
        const XrBaseInStructure* base = reinterpret_cast<const XrBaseInStructure*>(next);
        if (base->type == XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR) {
            instance_android_info = reinterpret_cast<const XrInstanceCreateInfoAndroidKHR*>(next);
            break;
        }
        next = base->next;
    }

    if (instance_android_info == nullptr) {
        return XR_SUCCESS;
    }

    JavaVM* vm = static_cast<JavaVM*>(instance_android_info->applicationVM);
    jobject context = static_cast<jobject>(instance_android_info->applicationActivity);

    if (vm == nullptr || context == nullptr) {
        ALOGI("JNI_TEST: FAILED: VM or Context is null");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        ALOGI("JNI_TEST: FAILED: Failed to get JNIEnv");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    // When XrInstanceCreateInfoAndroidKHR is available, we support remote class loading via
    // the following mechanism:

    // 1. createPackageContext
    jclass contextClass = env->GetObjectClass(context);
    jmethodID createPackageContextMethod =
            env->GetMethodID(contextClass, "createPackageContext",
                             "(Ljava/lang/String;I)Landroid/content/Context;");

    if (createPackageContextMethod == nullptr) {
        ALOGI("JNI_TEST: FAILED: Failed to find createPackageContext method");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    jstring packageName = env->NewStringUTF(RUNTIME_PACKAGE_NAME);
    // CONTEXT_INCLUDE_CODE = 1, CONTEXT_IGNORE_SECURITY = 2
    jobject runtimeContext =
            env->CallObjectMethod(context, createPackageContextMethod, packageName, 3);
    if (env->ExceptionCheck() || runtimeContext == nullptr) {
        env->ExceptionClear();
        ALOGI("JNI_TEST: FAILED: Failed to create package context");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    // 2. getClassLoader
    jclass runtimeContextClass = env->GetObjectClass(runtimeContext);
    jmethodID getClassLoaderMethod =
            env->GetMethodID(runtimeContextClass, "getClassLoader", "()Ljava/lang/ClassLoader;");
    if (getClassLoaderMethod == nullptr) {
        ALOGI("JNI_TEST: FAILED: Failed to find getClassLoader method");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    jobject classLoader = env->CallObjectMethod(runtimeContext, getClassLoaderMethod);
    if (env->ExceptionCheck() || classLoader == nullptr) {
        env->ExceptionClear();
        ALOGI("JNI_TEST: FAILED: Failed to get class loader");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    // 3. loadClass
    jclass classLoaderClass = env->GetObjectClass(classLoader);
    jmethodID loadClassMethod = env->GetMethodID(classLoaderClass, "loadClass",
                                                 "(Ljava/lang/String;)Ljava/lang/Class;");
    if (loadClassMethod == nullptr) {
        ALOGI("JNI_TEST: FAILED: Failed to find loadClass method");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    jstring className = env->NewStringUTF("android.openxr.cts.test_runtime.RuntimeClass");
    jclass runtimeClass = (jclass)env->CallObjectMethod(classLoader, loadClassMethod, className);
    if (env->ExceptionCheck() || runtimeClass == nullptr) {
        env->ExceptionClear();
        ALOGI("JNI_TEST: FAILED: Failed to load class");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    // 4. call loaded methods
    jmethodID getValueMethod = env->GetStaticMethodID(runtimeClass, "getValue", "()I");
    if (getValueMethod == nullptr) {
        ALOGI("JNI_TEST: FAILED: Failed to find getValue method");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    jint value = env->CallStaticIntMethod(runtimeClass, getValueMethod);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        ALOGI("JNI_TEST: FAILED: Failed to call getValue");
        return XR_ERROR_RUNTIME_FAILURE;
    }

    if (value == 42) {
        g_loaded_remote_class = true;
    }

    return XR_SUCCESS;
}

XRAPI_ATTR XrResult XRAPI_CALL xrDestroyInstance(XrInstance) {
    return XR_SUCCESS;
}

XRAPI_ATTR XrResult XRAPI_CALL xrGetInstanceProcAddr(XrInstance, const char* name, PFN_xrVoidFunction* function) {
    if (!name || !function) {
        return XR_ERROR_VALIDATION_FAILURE;
    }
    if (strcmp(name, "xrGetInstanceProcAddr") == 0) {
        *function = reinterpret_cast<PFN_xrVoidFunction>(xrGetInstanceProcAddr);
        return XR_SUCCESS;
    } else if (strcmp(name, "xrEnumerateInstanceExtensionProperties") == 0) {
        *function = reinterpret_cast<PFN_xrVoidFunction>(xrEnumerateInstanceExtensionProperties);
        return XR_SUCCESS;
    } else if (strcmp(name, "xrCreateInstance") == 0) {
        *function = reinterpret_cast<PFN_xrVoidFunction>(xrCreateInstance);
        return XR_SUCCESS;
    } else if (strcmp(name, "xrDestroyInstance") == 0) {
        *function = reinterpret_cast<PFN_xrVoidFunction>(xrDestroyInstance);
        return XR_SUCCESS;
    } else if (strcmp(name, "xrGetRemoteClassSuccessANDROIDTS") == 0) {
        *function = reinterpret_cast<PFN_xrVoidFunction>(xrGetRemoteClassSuccessANDROIDTS);
        return XR_SUCCESS;
    }

    return XR_ERROR_FUNCTION_UNSUPPORTED;
}
}
