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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.Description;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@RunWith(JUnit4.class)
public final class DeviceApiMapperHelperRuleTest {

    private static final String TEST_METHOD = "testMethod";
    private static final String CALLER_CLASS = "com/example/Caller";
    private static final String CALLER_METHOD = "callerMethod";
    private static final String METHOD_OWNER = "com/example/Target";
    private static final String METHOD_NAME = "targetMethod";
    private static final String DESCRIPTOR = "()V";

    private Description mDescription;

    @Before
    public void setUp() {
        mDescription =
                Description.createTestDescription(DeviceApiMapperHelperRuleTest.class, TEST_METHOD);
    }

    @After
    public void tearDown() {
        // Ensure we clean up the hook listener after each test
        DeviceMethodCallHook.removeOnBeforeCallListener();
    }

    @Test
    public void testDefaultConstructor() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule();
        assertFalse(rule.isLogCalls());
    }

    @Test
    public void testConstructorWithLogCalls() {
        DeviceApiMapperHelperRule ruleTrue = new DeviceApiMapperHelperRule(true);
        assertTrue(ruleTrue.isLogCalls());

        DeviceApiMapperHelperRule ruleFalse = new DeviceApiMapperHelperRule(false);
        assertFalse(ruleFalse.isLogCalls());
    }

    @Test
    public void testListener_nonAidlCall() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();

        listener.onBeforeCall(
                CALLER_CLASS, CALLER_METHOD, 1, METHOD_OWNER, METHOD_NAME, DESCRIPTOR, null, false);

        // Verify recorded in mStats
        assertEquals(1, rule.getStats().getCallCount(METHOD_OWNER, METHOD_NAME, DESCRIPTOR));
        // Verify NOT recorded in mAidlStats
        assertEquals(0, rule.getAidlStats().getCallCount(METHOD_OWNER, METHOD_NAME, DESCRIPTOR));
        // Verify logged (signature added to mLogs)
        // package name is formatted: com/example/Target -> com.example.Target -> com.example:Target
        // getPackageClass("com/example/Target") -> "com.example:Target"
        String expectedSignature = "com.example:Target:" + METHOD_NAME + ":" + DESCRIPTOR;
        assertTrue(rule.getLogs().contains(expectedSignature));
    }

    @Test
    public void testListener_aidlCall() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();

        listener.onBeforeCall(
                CALLER_CLASS, CALLER_METHOD, 1, METHOD_OWNER, METHOD_NAME, DESCRIPTOR, null, true);

        // Verify recorded in mAidlStats
        assertEquals(1, rule.getAidlStats().getCallCount(METHOD_OWNER, METHOD_NAME, DESCRIPTOR));
        // Verify NOT recorded in mStats
        assertEquals(0, rule.getStats().getCallCount(METHOD_OWNER, METHOD_NAME, DESCRIPTOR));
        // Verify logged
        String expectedSignature = "com.example:Target:" + METHOD_NAME + ":" + DESCRIPTOR;
        assertTrue(rule.getLogs().contains(expectedSignature));
    }

    @Test
    public void testListener_noLogCalls() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(false);
        OnBeforeCallListener listener = rule.getListener();

        listener.onBeforeCall(
                CALLER_CLASS, CALLER_METHOD, 1, METHOD_OWNER, METHOD_NAME, DESCRIPTOR, null, false);

        // Verify recorded in mStats
        assertEquals(1, rule.getStats().getCallCount(METHOD_OWNER, METHOD_NAME, DESCRIPTOR));
        // Verify NOT logged (mLogs should be empty)
        assertTrue(rule.getLogs().isEmpty());
    }

    @Test
    public void testListener_duplicateCall() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();

        // Call 1
        listener.onBeforeCall(
                CALLER_CLASS, CALLER_METHOD, 1, METHOD_OWNER, METHOD_NAME, DESCRIPTOR, null, false);
        // Call 2
        listener.onBeforeCall(
                CALLER_CLASS, CALLER_METHOD, 1, METHOD_OWNER, METHOD_NAME, DESCRIPTOR, null, false);

        // Verify count is 2
        assertEquals(2, rule.getStats().getCallCount(METHOD_OWNER, METHOD_NAME, DESCRIPTOR));
        // Verify mLogs only has 1 entry
        assertEquals(1, rule.getLogs().size());
    }

    @Test
    public void testListener_withCallerEntity() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();
        Object callerEntity = new String("test"); // Use a known class

        listener.onBeforeCall(
                CALLER_CLASS,
                CALLER_METHOD,
                1,
                METHOD_OWNER,
                METHOD_NAME,
                DESCRIPTOR,
                callerEntity,
                false);

        String expectedClass = callerEntity.getClass().getName(); // java.lang.String
        // Verify recorded with callerEntity class name
        assertEquals(1, rule.getStats().getCallCount(expectedClass, METHOD_NAME, DESCRIPTOR));
        // Verify NOT recorded with methodOwner
        assertEquals(0, rule.getStats().getCallCount(METHOD_OWNER, METHOD_NAME, DESCRIPTOR));
    }

    private interface TestInterface {
        void targetMethod();
    }

    private interface SubTestInterface extends TestInterface {}

    private static class BaseSuperClass {
        public void baseMethod() {}
    }

    private static class DerivedSuperClass extends BaseSuperClass {
        public void overloadedMethod(int x) {}
    }

    private static class TestSuperClass {
        public void targetMethod() {}
    }

    @Test
    public void testListener_withAnonymousInterfaceEntity() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();
        Object callerEntity =
                new TestInterface() {
                    @Override
                    public void targetMethod() {}
                };

        listener.onBeforeCall(
                CALLER_CLASS,
                CALLER_METHOD,
                1,
                METHOD_OWNER,
                METHOD_NAME,
                DESCRIPTOR,
                callerEntity,
                false);

        String expectedClass = TestInterface.class.getName();
        assertEquals(1, rule.getStats().getCallCount(expectedClass, METHOD_NAME, DESCRIPTOR));
        assertEquals(
                0,
                rule.getStats()
                        .getCallCount(callerEntity.getClass().getName(), METHOD_NAME, DESCRIPTOR));
        String expectedSignature =
                DeviceMethodCallStats.getPackageClass(expectedClass)
                        + ":"
                        + METHOD_NAME
                        + ":"
                        + DESCRIPTOR;
        assertTrue(rule.getLogs().contains(expectedSignature));
    }

    @Test
    public void testListener_withAnonymousSuperClassEntity() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();
        Object callerEntity = new TestSuperClass() {};

        listener.onBeforeCall(
                CALLER_CLASS,
                CALLER_METHOD,
                1,
                METHOD_OWNER,
                METHOD_NAME,
                DESCRIPTOR,
                callerEntity,
                false);

        String expectedClass = TestSuperClass.class.getName();
        assertEquals(1, rule.getStats().getCallCount(expectedClass, METHOD_NAME, DESCRIPTOR));
        assertEquals(
                0,
                rule.getStats()
                        .getCallCount(callerEntity.getClass().getName(), METHOD_NAME, DESCRIPTOR));
        String expectedSignature =
                DeviceMethodCallStats.getPackageClass(expectedClass)
                        + ":"
                        + METHOD_NAME
                        + ":"
                        + DESCRIPTOR;
        assertTrue(rule.getLogs().contains(expectedSignature));
    }

    @Test
    public void testListener_withAnonymousEntity_methodNotInInterfaceOrSuperclass() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();
        Object callerEntity = new TestSuperClass() {};

        String nonExistentMethod = "otherMethodName";
        listener.onBeforeCall(
                CALLER_CLASS,
                CALLER_METHOD,
                1,
                METHOD_OWNER,
                nonExistentMethod,
                DESCRIPTOR,
                callerEntity,
                false);

        // Since TestSuperClass does not have otherMethodName()V, it should NOT map to
        // TestSuperClass
        assertEquals(
                0,
                rule.getStats()
                        .getCallCount(
                                TestSuperClass.class.getName(), nonExistentMethod, DESCRIPTOR));
        // Instead, it falls back to the anonymous class name
        assertEquals(
                1,
                rule.getStats()
                        .getCallCount(
                                callerEntity.getClass().getName(), nonExistentMethod, DESCRIPTOR));
    }

    @Test
    public void testListener_withAnonymousEntity_inheritedInterfaceMethod() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();
        Object callerEntity =
                new SubTestInterface() {
                    @Override
                    public void targetMethod() {}
                };

        listener.onBeforeCall(
                CALLER_CLASS,
                CALLER_METHOD,
                1,
                METHOD_OWNER,
                METHOD_NAME,
                DESCRIPTOR,
                callerEntity,
                false);

        String expectedClass = SubTestInterface.class.getName();
        assertEquals(1, rule.getStats().getCallCount(expectedClass, METHOD_NAME, DESCRIPTOR));
        assertEquals(
                0,
                rule.getStats()
                        .getCallCount(callerEntity.getClass().getName(), METHOD_NAME, DESCRIPTOR));
    }

    @Test
    public void testListener_withAnonymousEntity_inheritedSuperclassMethod() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();
        Object callerEntity = new DerivedSuperClass() {};

        listener.onBeforeCall(
                CALLER_CLASS,
                CALLER_METHOD,
                1,
                METHOD_OWNER,
                "baseMethod",
                "()V",
                callerEntity,
                false);

        String expectedClass = DerivedSuperClass.class.getName();
        assertEquals(1, rule.getStats().getCallCount(expectedClass, "baseMethod", "()V"));
        assertEquals(
                0,
                rule.getStats()
                        .getCallCount(callerEntity.getClass().getName(), "baseMethod", "()V"));
    }

    @Test
    public void testListener_withAnonymousEntity_overloadedMethodSignatureMatching() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);
        OnBeforeCallListener listener = rule.getListener();
        Object callerEntity = new DerivedSuperClass() {};

        // Call overloadedMethod(int) which exists on DerivedSuperClass -> maps to DerivedSuperClass
        listener.onBeforeCall(
                CALLER_CLASS,
                CALLER_METHOD,
                1,
                METHOD_OWNER,
                "overloadedMethod",
                "(I)V",
                callerEntity,
                false);
        assertEquals(
                1,
                rule.getStats()
                        .getCallCount(
                                DerivedSuperClass.class.getName(), "overloadedMethod", "(I)V"));

        // Call overloadedMethod(String) which does NOT exist on DerivedSuperClass -> falls back to
        // anonymous class
        listener.onBeforeCall(
                CALLER_CLASS,
                CALLER_METHOD,
                1,
                METHOD_OWNER,
                "overloadedMethod",
                "(Ljava/lang/String;)V",
                callerEntity,
                false);
        assertEquals(
                0,
                rule.getStats()
                        .getCallCount(
                                DerivedSuperClass.class.getName(),
                                "overloadedMethod",
                                "(Ljava/lang/String;)V"));
        assertEquals(
                1,
                rule.getStats()
                        .getCallCount(
                                callerEntity.getClass().getName(),
                                "overloadedMethod",
                                "(Ljava/lang/String;)V"));
    }

    @Test
    public void testRuleLifecycle() {
        DeviceApiMapperHelperRule rule = new DeviceApiMapperHelperRule(true);

        // 1. Before starting, hook should not record to this rule
        DeviceMethodCallHook.onBeforeCall(
                CALLER_CLASS, CALLER_METHOD, 1, METHOD_OWNER, METHOD_NAME, DESCRIPTOR, null, false);
        assertEquals(0, rule.getStats().getCallCount(METHOD_OWNER, METHOD_NAME, DESCRIPTOR));

        // 2. Start the rule
        rule.starting(mDescription);

        // 3. Hook should now record to this rule
        DeviceMethodCallHook.onBeforeCall(
                CALLER_CLASS, CALLER_METHOD, 1, METHOD_OWNER, METHOD_NAME, DESCRIPTOR, null, false);
        assertEquals(1, rule.getStats().getCallCount(METHOD_OWNER, METHOD_NAME, DESCRIPTOR));

        // 4. Finish the rule
        rule.finished(mDescription);

        // 5. Hook should no longer record to this rule (calls after finish are ignored by this rule
        // instance)
        // We call with a different method name to distinguish
        String otherMethod = "otherMethod";
        DeviceMethodCallHook.onBeforeCall(
                CALLER_CLASS, CALLER_METHOD, 1, METHOD_OWNER, otherMethod, DESCRIPTOR, null, false);
        assertEquals(0, rule.getStats().getCallCount(METHOD_OWNER, otherMethod, DESCRIPTOR));
    }
}
