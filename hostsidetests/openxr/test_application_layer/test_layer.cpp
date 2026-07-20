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
#include <openxr/openxr.h>
#include <openxr/openxr_loader_negotiation.h>
#include <string.h>

#define LOG_TAG "OpenXR-TestLayer"
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {
bool g_layer_initialized = false;

XRAPI_ATTR bool XRAPI_CALL testLayer_xrLayerLoadedANDROIDCTS() {
    return g_layer_initialized;
}
} // namespace

extern "C" {

XRAPI_ATTR XrResult XRAPI_CALL
testLayer_xrCreateApiLayerInstance(const XrInstanceCreateInfo* info,
                                   const XrApiLayerCreateInfo* layerInfo, XrInstance* instance);
XRAPI_ATTR XrResult XRAPI_CALL testLayer_xrGetInstanceProcAddr(XrInstance instance,
                                                               const char* name,
                                                               PFN_xrVoidFunction* function);

PFN_xrGetInstanceProcAddr next_getInstanceProcAddr = nullptr;

XRAPI_ATTR XrResult XRAPI_CALL
testLayer_xrCreateApiLayerInstance(const XrInstanceCreateInfo* info,
                                   const XrApiLayerCreateInfo* layerInfo, XrInstance* instance) {
    ALOGI("testLayer_xrCreateApiLayerInstance called");

    if (layerInfo == nullptr || layerInfo->nextInfo == nullptr) {
        return XR_ERROR_INITIALIZATION_FAILED;
    }

    next_getInstanceProcAddr = layerInfo->nextInfo->nextGetInstanceProcAddr;

    PFN_xrCreateApiLayerInstance next_create_instance =
            layerInfo->nextInfo->nextCreateApiLayerInstance;

    XrApiLayerCreateInfo nextLayerInfo = *layerInfo;
    nextLayerInfo.nextInfo = layerInfo->nextInfo->next;

    XrResult result = next_create_instance(info, &nextLayerInfo, instance);

    if (result == XR_SUCCESS) {
        g_layer_initialized = true;
    }

    ALOGI("testLayer_xrCreateApiLayerInstance returned %d", result);
    return result;
}

XRAPI_ATTR XrResult XRAPI_CALL testLayer_xrGetInstanceProcAddr(XrInstance instance,
                                                               const char* name,
                                                               PFN_xrVoidFunction* function) {
    if (strcmp(name, "xrGetInstanceProcAddr") == 0) {
        *function = reinterpret_cast<PFN_xrVoidFunction>(testLayer_xrGetInstanceProcAddr);
        return XR_SUCCESS;
    } else if (strcmp(name, "xrCreateApiLayerInstance") == 0) {
        *function = reinterpret_cast<PFN_xrVoidFunction>(testLayer_xrCreateApiLayerInstance);
        return XR_SUCCESS;
    } else if (strcmp(name, "testLayer_xrLayerLoadedANDROIDCTS") == 0) {
        *function = reinterpret_cast<PFN_xrVoidFunction>(testLayer_xrLayerLoadedANDROIDCTS);
        return XR_SUCCESS;
    }

    if (next_getInstanceProcAddr != nullptr) {
        return next_getInstanceProcAddr(instance, name, function);
    }

    return XR_ERROR_FUNCTION_UNSUPPORTED;
}

XRAPI_ATTR XrResult XRAPI_CALL xrNegotiateLoaderApiLayerInterface(
        const XrNegotiateLoaderInfo* /*loaderInfo*/, const char* layerName,
        XrNegotiateApiLayerRequest* apiLayerRequest) {
    ALOGI("xrNegotiateLoaderApiLayerInterface called for layer: %s", layerName);

    if (strcmp(layerName, "XR_APILAYER_CTS_test_layer") != 0) {
        return XR_ERROR_INITIALIZATION_FAILED;
    }

    apiLayerRequest->layerInterfaceVersion = XR_CURRENT_LOADER_API_LAYER_VERSION;
    apiLayerRequest->layerApiVersion = XR_API_VERSION_1_0;
    apiLayerRequest->getInstanceProcAddr = testLayer_xrGetInstanceProcAddr;
    apiLayerRequest->createApiLayerInstance = testLayer_xrCreateApiLayerInstance;

    return XR_SUCCESS;
}

} // extern "C"
