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

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@RunWith(JUnit4.class)
public class DeviceMethodCallStatsTest {

    private DeviceMethodCallStats mStats;

    @Before
    public void setUp() {
        mStats = new DeviceMethodCallStats();
    }

    @Test
    public void testOnMethodCalledAndGetCallCount() {
        String className = "com/example/MyClass";
        String methodName = "myMethod";
        String methodDesc = "(I)V";

        // Initial count should be 0
        assertEquals(0, mStats.getCallCount(className, methodName, methodDesc));

        // Call 1
        mStats.onMethodCalled(className, methodName, methodDesc);
        assertEquals(1, mStats.getCallCount(className, methodName, methodDesc));

        // Call 2
        mStats.onMethodCalled(className, methodName, methodDesc);
        assertEquals(2, mStats.getCallCount(className, methodName, methodDesc));

        // Different method
        mStats.onMethodCalled(className, "otherMethod", methodDesc);
        assertEquals(1, mStats.getCallCount(className, "otherMethod", methodDesc));
        assertEquals(2, mStats.getCallCount(className, methodName, methodDesc));
    }

    @Test
    public void testClear() {
        String className = "com/example/MyClass";
        String methodName = "myMethod";
        String methodDesc = "(I)V";

        mStats.onMethodCalled(className, methodName, methodDesc);
        assertEquals(1, mStats.getCallCount(className, methodName, methodDesc));

        mStats.clear();
        assertEquals(0, mStats.getCallCount(className, methodName, methodDesc));
    }

    @Test
    public void testGetPackageClass() {
        // Format from ASM: "a/b/ClassA$ClassB"
        assertEquals(
                "a.b:ClassA.ClassB", DeviceMethodCallStats.getPackageClass("a/b/ClassA$ClassB"));

        // Format from runtime: "a.b.ClassA$ClassB"
        assertEquals(
                "a.b:ClassA.ClassB", DeviceMethodCallStats.getPackageClass("a.b.ClassA$ClassB"));

        // No package, only class
        assertEquals(":MyClass", DeviceMethodCallStats.getPackageClass("MyClass"));

        // Nested class without package
        assertEquals(":ClassA.ClassB", DeviceMethodCallStats.getPackageClass("ClassA$ClassB"));

        // Single level package
        assertEquals("a:MyClass", DeviceMethodCallStats.getPackageClass("a/MyClass"));
        assertEquals("a:MyClass", DeviceMethodCallStats.getPackageClass("a.MyClass"));
    }

    @Test
    public void testDump_doesNotCrash() {
        mStats.onMethodCalled("com/example/MyClass", "myMethod", "(I)V");
        mStats.onMethodCalled("com/example/MyClass", "myMethod", "(I)V");
        mStats.onMethodCalled("com/example/OtherClass", "otherMethod", "()Z");

        // Verify dump runs without throwing exceptions
        mStats.dump("TestTag", "#prefix:", "MyTestClass", "myTestMethod");

        // Test with method parameters in name (parametrized tests)
        mStats.dump("TestTag", "#prefix:", "MyTestClass", "myTestMethod[parameter]");
    }
}
