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

package com.android.xts.apimapper.helper;

import static org.junit.Assert.assertEquals;

import android.os.IBinder;
import android.os.IInterface;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.util.ArrayList;
import java.util.List;

@RunWith(JUnit4.class)
public class DeviceMethodCallHookTest {

    private static class TestListener implements OnBeforeCallListener {
        final List<String> mCalls = new ArrayList<>();
        boolean mCallHookInside = false;

        @Override
        public void onBeforeCall(
                String callerClass,
                String callerMethod,
                int opcode,
                String methodOwner,
                String methodName,
                String descriptor,
                Object receiverObject,
                boolean isAidl) {
            mCalls.add(methodName);
            if (mCallHookInside) {
                mCallHookInside = false; // prevent infinite loop if safety fails
                DeviceMethodCallHook.onBeforeCall(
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
    }

    private TestListener mListener;

    @Before
    public void setUp() {
        mListener = new TestListener();
        DeviceMethodCallHook.addOnBeforeCallListener(mListener);
    }

    @After
    public void tearDown() {
        DeviceMethodCallHook.removeOnBeforeCallListener();
    }

    @Test
    public void testAddOnBeforeCallListener() {
        DeviceMethodCallHook.onBeforeCall(
                "CallerClass", "callerMethod", 1, "Owner", "targetMethod", "()V", null, false);
        assertEquals(1, mListener.mCalls.size());
        assertEquals("targetMethod", mListener.mCalls.get(0));
    }

    @Test
    public void testRemoveOnBeforeCallListener() {
        DeviceMethodCallHook.removeOnBeforeCallListener();
        // This might log to logcat, which is fine on device.
        DeviceMethodCallHook.onBeforeCall(
                "CallerClass", "callerMethod", 1, "Owner", "targetMethod", "()V", null, false);
        assertEquals(0, mListener.mCalls.size());
    }

    @Test
    public void testReentrancyPrevention() {
        mListener.mCallHookInside = true;
        DeviceMethodCallHook.onBeforeCall(
                "CallerClass", "callerMethod", 1, "Owner", "targetMethod", "()V", null, false);
        // If reentrancy prevention works, the listener should only be called once.
        assertEquals(1, mListener.mCalls.size());
    }

    @Test
    public void testIsPotentialAidlInterface_NonAidl() {
        DeviceMethodCallHook.onBeforeCall(
                "CallerClass",
                "callerMethod",
                1,
                "java/lang/String",
                "equals",
                "(Ljava/lang/Object;)Z",
                null,
                false);
        assertEquals(1, mListener.mCalls.size());
    }

    @Test
    public void testIsPotentialAidlInterface_Aidl_WithIInterface() {
        IInterface mockInterface =
                new IInterface() {
                    @Override
                    public IBinder asBinder() {
                        return null;
                    }
                };
        DeviceMethodCallHook.onBeforeCall(
                "CallerClass",
                "callerMethod",
                1,
                "android/foo/ISomeService",
                "doSomething",
                "()V",
                mockInterface,
                true);
        assertEquals(1, mListener.mCalls.size());
    }

    @Test
    public void testIsPotentialAidlInterface_Aidl_WithoutIInterface() {
        Object nonInterface = new Object();
        DeviceMethodCallHook.onBeforeCall(
                "CallerClass",
                "callerMethod",
                1,
                "android/foo/ISomeService",
                "doSomething",
                "()V",
                nonInterface,
                true);
        // Should not log/call listener because it is potential AIDL but receiver is not IInterface
        assertEquals(0, mListener.mCalls.size());
    }
}
