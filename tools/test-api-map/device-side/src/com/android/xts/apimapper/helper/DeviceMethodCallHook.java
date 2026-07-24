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

import android.os.IInterface;
import android.util.Log;

import java.util.List;
import java.util.Objects;

/**
 * Hook for recording potential API calls.
 */
public final class DeviceMethodCallHook {

    private static final DeviceApiMapperHelperRule sHelpRule =
            new DeviceApiMapperHelperRule(true);

    private static OnBeforeCallListener sListener = null;
    private static final String TAG = "ApiMapperHelperRule";
    private static final ThreadLocal<Boolean> sInHook =
            new ThreadLocal<Boolean>() {
                @Override
                protected Boolean initialValue() {
                    return false;
                }
            };

    /** Add the given listener when the test starts. */
    public static void addOnBeforeCallListener(OnBeforeCallListener listener) {
        sListener = Objects.requireNonNull(listener);
    }

    /** Clear the given listener when the test ends. */
    public static void removeOnBeforeCallListener() {
        sListener = null;
    }

    /** Called by ASM-generated code (via bridge methods). */
    public static void onBeforeCall(
            String callerClass,
            String callerMethod,
            int opcode,
            String methodOwner,
            String methodName,
            String descriptor,
            Object receiverObject,
            boolean isAidl) {
        if (sInHook.get()) {
            return;
        }
        sInHook.set(true);
        try {
            boolean shouldLog = true;
            if (isAidl) {
                shouldLog = (receiverObject instanceof IInterface);
            }

            if (shouldLog) {
                if (sListener == null) {
                    sHelpRule.logMethodCall(
                            callerClass,
                            callerMethod,
                            opcode,
                            methodOwner,
                            methodName,
                            descriptor,
                            receiverObject,
                            isAidl);
                } else {
                    sListener.onBeforeCall(
                            callerClass,
                            callerMethod,
                            opcode,
                            methodOwner,
                            methodName,
                            descriptor,
                            receiverObject,
                            isAidl);
                }
            }
        } finally {
            sInHook.set(false);
        }
    }

    /** Called by ASM-generated code (inline hook). */
    public static void logProcessBuilderStart(ProcessBuilder pb) {
        if (sInHook.get()) {
            return;
        }
        sInHook.set(true);
        try {
            List<String> command = pb.command();
            String commandStr = String.join(" ", command);
            logShellCommand(commandStr, "java.lang.ProcessBuilder", "start");
        } finally {
            sInHook.set(false);
        }
    }

    /** Called by ASM-generated code (inline hook) or helper. */
    public static void logShellCommand(String command, String owner, String name) {
        if (sInHook.get()) {
            return;
        }
        sInHook.set(true);
        try {
            StackTraceElement caller = getCaller();
            String callerClass = caller.getClassName();
            String callerMethod = caller.getMethodName();

            // Log with a specific prefix for shell commands
            Log.i(
                    TAG,
                    String.format(
                            "%s %s:%s:%s:%s -> %s",
                            "#shell:", callerClass, callerMethod, owner, name, command));
        } finally {
            sInHook.set(false);
        }
    }

    private static StackTraceElement getCaller() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        // Skip helper frames to find the actual test method caller
        for (int i = 3; i < stack.length; i++) {
            String cn = stack[i].getClassName();
            if (!cn.equals(DeviceMethodCallHook.class.getName())
                    && !cn.equals(Thread.class.getName())) {
                return stack[i];
            }
        }
        return new StackTraceElement("Unknown", "Unknown", "Unknown", 0);
    }
}
