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

import static com.android.xts.apimapper.helper.DeviceMethodCallStats.getPackageClass;

import android.util.Log;

import com.google.errorprone.annotations.FormatMethod;
import com.google.errorprone.annotations.FormatString;

import org.junit.rules.TestWatcher;
import org.junit.runner.Description;
import org.objectweb.asm.Type;

import java.util.HashSet;
import java.util.Set;

/** A device-side junit rule used by the code generated via the apimapper tool. */
public final class DeviceApiMapperHelperRule extends TestWatcher {

    public static final String CALL_STATS_PREFIX = "#callstats:";
    public static final String CALL_LOG_PREFIX = "#call:";
    public static final String AIDL_CALL_STATS_PREFIX = "#aidlcallstats:";
    public static final String AIDL_CALL_LOG_PREFIX = "#aidlcall:";
    private static final String TAG = "ApiMapperHelperRule";

    private final Set<String> mLogs = new HashSet<>();
    private final boolean mLogCalls;
    private final DeviceMethodCallStats mStats = new DeviceMethodCallStats();
    private final DeviceMethodCallStats mAidlStats = new DeviceMethodCallStats();

    private final OnBeforeCallListener mListener =
            (callerClass,
                    callerMethod,
                    opcode,
                    methodOwner,
                    methodName,
                    descriptor,
                    callerEntity,
                    isAidl) -> {
                // Print out the method call.
                logMethodCall(
                        callerClass,
                        callerMethod,
                        opcode,
                        methodOwner,
                        methodName,
                        descriptor,
                        callerEntity,
                        isAidl);
                String className = getClassName(callerEntity, methodOwner, methodName, descriptor);
                // Record the method call.
                if (isAidl) {
                    mAidlStats.onMethodCalled(className, methodName, descriptor);
                } else {
                    mStats.onMethodCalled(className, methodName, descriptor);
                }
            };

    public DeviceApiMapperHelperRule() {
        this(false);
    }

    public DeviceApiMapperHelperRule(boolean logCalls) {
        mLogCalls = logCalls;
    }

    /** Log the test information before test starts. */
    public void onBeforeTest(String className, String methodName) {
        startCollectingApis();
    }

    /** Log the test information after test ends. */
    public void onAfterTest(String className, String methodName) {
        finishCollectingApis(className, methodName);
    }

    /** Print out the method call information to the logcat. */
    public void logMethodCall(
            String callerClass,
            String callerMethod,
            int opcode,
            String methodOwner,
            String methodName,
            String descriptor,
            Object callerEntity,
            boolean isAidl) {
        if (!mLogCalls) {
            return;
        }
        String realClass = getClassName(callerEntity, methodOwner, methodName, descriptor);
        String apiSignature =
                String.format("%s:%s:%s", getPackageClass(realClass), methodName, descriptor);
        if (mLogs.contains(apiSignature)) {
            return;
        }
        mLogs.add(apiSignature);
        String prefix = isAidl ? AIDL_CALL_LOG_PREFIX : CALL_LOG_PREFIX;
        log(
                "%s %s:%s:%s:%s:%s",
                prefix,
                callerClass,
                callerMethod,
                getPackageClass(realClass),
                methodName,
                descriptor);
    }

    @Override
    protected void starting(Description description) {
        if (description.isTest()) {
            onBeforeTest(description.getTestClass().getName(), description.getMethodName());
        }
    }

    @Override
    protected void finished(Description description) {
        if (description.isTest()) {
            onAfterTest(description.getTestClass().getName(), description.getMethodName());
        }
    }

    @FormatMethod
    private void log(@FormatString String format, Object... args) {
        Log.i(TAG, String.format(format, args));
    }

    private void startCollectingApis() {
        DeviceMethodCallHook.addOnBeforeCallListener(mListener);
        mStats.clear();
    }

    private void finishCollectingApis(String className, String methodName) {
        DeviceMethodCallHook.removeOnBeforeCallListener();
        mStats.dump(TAG, CALL_STATS_PREFIX, className, methodName);
        mAidlStats.dump(TAG, AIDL_CALL_STATS_PREFIX, className, methodName);
    }

    DeviceMethodCallStats getStats() {
        return mStats;
    }

    DeviceMethodCallStats getAidlStats() {
        return mAidlStats;
    }

    Set<String> getLogs() {
        return mLogs;
    }

    boolean isLogCalls() {
        return mLogCalls;
    }

    OnBeforeCallListener getListener() {
        return mListener;
    }

    private static String getClassName(
            Object callerEntity, String defaultClass, String methodName, String descriptor) {
        if (callerEntity == null) {
            return defaultClass;
        }
        Class<?> clazz = callerEntity.getClass();
        if (clazz.isAnonymousClass()) {
            for (Class<?> iface : clazz.getInterfaces()) {
                if (hasMethod(iface, methodName, descriptor)) {
                    return iface.getName();
                }
            }
            Class<?> superClass = clazz.getSuperclass();
            if (superClass != null && hasMethod(superClass, methodName, descriptor)) {
                return superClass.getName();
            }
        }
        return clazz.getName();
    }

    private static boolean hasMethod(Class<?> clazz, String methodName, String descriptor) {
        if (clazz == null || methodName == null || descriptor == null) {
            return false;
        }
        Class<?> current = clazz;
        while (current != null) {
            for (java.lang.reflect.Method m : current.getDeclaredMethods()) {
                if (m.getName().equals(methodName)
                        && Type.getMethodDescriptor(m).equals(descriptor)) {
                    return true;
                }
            }
            for (Class<?> iface : current.getInterfaces()) {
                if (hasMethod(iface, methodName, descriptor)) {
                    return true;
                }
            }
            current = current.getSuperclass();
        }
        return false;
    }
}
