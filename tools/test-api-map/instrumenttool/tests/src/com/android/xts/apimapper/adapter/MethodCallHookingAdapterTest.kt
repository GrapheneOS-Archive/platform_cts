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

package com.android.xts.apimapper.adapter

import com.android.xts.apimapper.asm.ClassNodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode

class MethodCallHookingAdapterTest {

    private class TestHookSettings(val shouldHook: Boolean) : HookSettings {
        override fun shouldInjectHook(
            classNodes: ClassNodes,
            callerClass: String,
            opcode: Int,
            apiClass: String,
            apiMethod: String,
            apiDesc: String
        ): Boolean {
            return shouldHook
        }
    }

    private fun transformClass(classBytes: ByteArray, settings: HookSettings): ByteArray {
        val cr = ClassReader(classBytes)
        val cw = ClassWriter(ClassWriter.COMPUTE_FRAMES or ClassWriter.COMPUTE_MAXS)
        val classNodes = ClassNodes("dummy.jar")
        val adapter = MethodCallHookingAdapter(cw, settings, classNodes)
        cr.accept(adapter, 0)
        return cw.toByteArray()
    }

    private fun generateTestClass(
        owner: String,
        targetMethodOwner: String,
        targetMethodName: String,
        targetMethodDesc: String,
        opcode: Int = Opcodes.INVOKEVIRTUAL,
        isInterface: Boolean = false
    ): ByteArray {
        val cw = ClassWriter(0)
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, owner, null, "java/lang/Object", null)

        // Constructor
        var mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null)
        mv.visitCode()
        mv.visitVarInsn(Opcodes.ALOAD, 0)
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false)
        mv.visitInsn(Opcodes.RETURN)
        mv.visitMaxs(1, 1)
        mv.visitEnd()

        // testMethod
        mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "testMethod", "()V", null, null)
        mv.visitCode()
        if (opcode != Opcodes.INVOKESTATIC) {
            mv.visitInsn(Opcodes.ACONST_NULL)
        }
        mv.visitMethodInsn(
            opcode,
            targetMethodOwner,
            targetMethodName,
            targetMethodDesc,
            isInterface
        )
        mv.visitInsn(Opcodes.RETURN)
        mv.visitMaxs(2, 1)
        mv.visitEnd()

        cw.visitEnd()
        return cw.toByteArray()
    }

    @Test
    fun testNoHookingIfSettingsSayNo() {
        val bytes = generateTestClass("TestClass", "SomeClass", "someMethod", "()V")
        val transformed = transformClass(bytes, TestHookSettings(false))

        val reader = ClassReader(transformed)
        val cn = ClassNode()
        reader.accept(cn, 0)

        // Should only have testMethod (and <init> which we ignore)
        val methods = cn.methods.filter { it.name != "<init>" }
        assertEquals(1, methods.size)
        assertEquals("testMethod", methods[0].name)
        assertFalse(methods.any { it.name.startsWith("_apimapper_bridge") })
    }

    @Test
    fun testHookingVirtualCall_detailed() {
        val bytes =
            generateTestClass("TestClass", "SomeClass", "someMethod", "()V", Opcodes.INVOKEVIRTUAL)
        val transformed = transformClass(bytes, TestHookSettings(true))

        val cr = ClassReader(transformed)
        val cn = ClassNode()
        cr.accept(cn, 0)

        val testMethod = cn.methods.find { it.name == "testMethod" }!!

        // It should call the bridge method.
        val invokestatic = testMethod.instructions.toArray()
            .filterIsInstance<MethodInsnNode>()
            .firstOrNull {
                it.opcode == Opcodes.INVOKESTATIC &&
                it.owner == "TestClass" &&
                it.name.startsWith("_apimapper_bridge")
            }
        assertNotNull("Should call bridge method", invokestatic)

        // Find the bridge method
        val bridgeMethodName = invokestatic!!.name
        val bridgeMethod = cn.methods.find { it.name == bridgeMethodName }!!

        val instructions = bridgeMethod.instructions.toArray()
        val callsInBridge = instructions.filterIsInstance<MethodInsnNode>()

        // First call should be onBeforeCall
        val firstCall = callsInBridge.getOrNull(0)
        assertNotNull(firstCall)
        assertEquals(Opcodes.INVOKESTATIC, firstCall!!.opcode)
        assertEquals("com/android/xts/apimapper/helper/DeviceMethodCallHook", firstCall.owner)
        assertEquals("onBeforeCall", firstCall.name)
        assertEquals(HOOK_METHOD_DESC, firstCall.desc)

        // Verify that it pushed ICONST_0 (false) for isAidl
        val callIndex = instructions.indexOf(firstCall)
        val prevInsn = instructions[callIndex - 1]
        assertEquals(Opcodes.ICONST_0, prevInsn.opcode)

        // Second call should be the original method
        val secondCall = callsInBridge.getOrNull(1)
        assertNotNull(secondCall)
        assertEquals(Opcodes.INVOKEVIRTUAL, secondCall!!.opcode)
        assertEquals("SomeClass", secondCall.owner)
        assertEquals("someMethod", secondCall.name)
    }

    @Test
    fun testHookingStaticCall() {
        val bytes =
            generateTestClass(
                "TestClass",
                "SomeClass",
                "someStaticMethod",
                "()V",
                Opcodes.INVOKESTATIC
            )
        val transformed = transformClass(bytes, TestHookSettings(true))

        val cr = ClassReader(transformed)
        val cn = ClassNode()
        cr.accept(cn, 0)

        val testMethod = cn.methods.find { it.name == "testMethod" }!!

        assertNull(
            "Should not have bridge methods",
            cn.methods.find { it.name.startsWith("_apimapper_bridge") }
        )

        val instructions = testMethod.instructions.toArray()
        val calls = instructions.filterIsInstance<MethodInsnNode>()

        // We expect 3 calls: entry log, hooked call log, real method
        assertEquals(3, calls.size)

        assertEquals("onBeforeCall", calls[0].name)
        assertEquals("com/android/xts/apimapper/helper/DeviceMethodCallHook", calls[0].owner)
        assertEquals(HOOK_METHOD_DESC, calls[0].desc)
        // entry log should have isAidl = false
        val call0Index = instructions.indexOf(calls[0])
        assertEquals(Opcodes.ICONST_0, instructions[call0Index - 1].opcode)

        assertEquals("onBeforeCall", calls[1].name)
        assertEquals("com/android/xts/apimapper/helper/DeviceMethodCallHook", calls[1].owner)
        assertEquals(HOOK_METHOD_DESC, calls[1].desc)
        // hooked call log should have isAidl = false
        val call1Index = instructions.indexOf(calls[1])
        assertEquals(Opcodes.ICONST_0, instructions[call1Index - 1].opcode)

        assertEquals("someStaticMethod", calls[2].name)
        assertEquals("SomeClass", calls[2].owner)
        assertEquals(Opcodes.INVOKESTATIC, calls[2].opcode)
    }

    @Test
    fun testHookingProcessBuilderStart() {
        val bytes = generateTestClass(
            "TestClass",
            "java/lang/ProcessBuilder",
            "start",
            "()Ljava/lang/Process;",
            Opcodes.INVOKEVIRTUAL
        )
        val transformed = transformClass(
            bytes,
            TestHookSettings(false)
        ) // Should hook anyway because it is shell API

        val cr = ClassReader(transformed)
        val cn = ClassNode()
        cr.accept(cn, 0)

        val testMethod = cn.methods.find { it.name == "testMethod" }!!
        val invokestatic = testMethod.instructions.toArray()
            .filterIsInstance<MethodInsnNode>()
            .first {
                it.opcode == Opcodes.INVOKESTATIC &&
                it.owner == "TestClass" &&
                it.name.startsWith("_apimapper_bridge")
            }

        val bridgeMethod = cn.methods.find { it.name == invokestatic.name }!!
        val callsInBridge = bridgeMethod.instructions.toArray().filterIsInstance<MethodInsnNode>()

        val firstCall = callsInBridge[0]
        assertEquals("com/android/xts/apimapper/helper/DeviceMethodCallHook", firstCall.owner)
        assertEquals("logProcessBuilderStart", firstCall.name)
        assertEquals("(Ljava/lang/ProcessBuilder;)V", firstCall.desc)
    }

    @Test
    fun testHookingAidlCall() {
        val bytes =
            generateTestClass(
                "TestClass",
                "android/foo/ISomeService",
                "doSomething",
                "()V",
                Opcodes.INVOKEINTERFACE,
                isInterface = true
            )
        val transformed = transformClass(bytes, TestHookSettings(true))

        val cr = ClassReader(transformed)
        val cn = ClassNode()
        cr.accept(cn, 0)

        val testMethod = cn.methods.find { it.name == "testMethod" }!!

        val invokestatic = testMethod.instructions.toArray()
            .filterIsInstance<MethodInsnNode>()
            .firstOrNull {
                it.opcode == Opcodes.INVOKESTATIC &&
                it.owner == "TestClass" &&
                it.name.startsWith("_apimapper_bridge")
            }
        assertNotNull("Should call bridge method", invokestatic)

        val bridgeMethodName = invokestatic!!.name
        val bridgeMethod = cn.methods.find { it.name == bridgeMethodName }!!

        val instructions = bridgeMethod.instructions.toArray()
        val callsInBridge = instructions.filterIsInstance<MethodInsnNode>()

        val firstCall = callsInBridge.getOrNull(0)
        assertNotNull(firstCall)
        assertEquals("onBeforeCall", firstCall!!.name)
        assertEquals(HOOK_METHOD_DESC, firstCall.desc)

        // Verify that it pushed ICONST_1 (true) for isAidl
        val callIndex = instructions.indexOf(firstCall)
        val prevInsn = instructions[callIndex - 1]
        assertEquals(Opcodes.ICONST_1, prevInsn.opcode)
    }
}
