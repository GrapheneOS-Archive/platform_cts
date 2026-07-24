/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.xts.apimapper.helper;

/**
 * Interface for operations before a method call.
 */
public interface OnBeforeCallListener {

    /**
     * Actions taken before a method call.
     *
     * @param callerClass the class name of the caller
     * @param callerMethod the method name of the caller
     * @param opcode the opcode of the call
     * @param methodOwner the class name of the called method
     * @param methodName the method name of the callee
     * @param descriptor the parameter description of the callee
     * @param callerEntity the entity object of the caller, null for non-virtual/interface calls
     * @param isAidl whether the call is pontentially an AIDL call
     */
    void onBeforeCall(
            String callerClass,
            String callerMethod,
            int opcode,
            String methodOwner,
            String methodName,
            String descriptor,
            Object callerEntity,
            boolean isAidl);
}
