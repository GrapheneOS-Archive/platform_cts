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
package android.mediapc.cts.common

import org.junit.Assert.assertThrows
import org.junit.AssumptionViolatedException
import org.junit.Test
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Tests for [PerformanceClassTestRule]. */
class PerformanceClassTestRuleTest {

    private fun createRule(
        precondition: Precondition,
        hasDeclaredPc: Boolean,
        declaredPc: Int,
    ): PerformanceClassTestRule {
        return PerformanceClassTestRule.createForTesting(precondition, hasDeclaredPc, declaredPc)
    }

    private val baseStatement =
        object : Statement() {
            override fun evaluate() {}
        }

    private val testDescription = Description.createTestDescription("TestClass", "testMethod")

    @Test
    fun rule_preconditionPasses_runsTest() {
        val precondition = Precondition.create("Passes", true, 30)
        val rule = createRule(precondition, hasDeclaredPc = true, declaredPc = 30)

        val statement = rule.apply(baseStatement, testDescription)
        statement.evaluate() // Should not throw
    }

    @Test
    fun rule_preconditionFails_noDeclaredPC_skipsTest() {
        val precondition = Precondition.create("Fails", false, 30)
        val rule = createRule(precondition, hasDeclaredPc = false, declaredPc = 0)

        val statement = rule.apply(baseStatement, testDescription)
        assertThrows(AssumptionViolatedException::class.java) { statement.evaluate() }
    }

    @Test
    fun rule_preconditionFails_declaredPCLessThanRequired_skipsTest() {
        // Required: 34, Declared: 33 -> Should skip
        val precondition = Precondition.create("Fails 34", false, 34)
        val rule = createRule(precondition, hasDeclaredPc = true, declaredPc = 33)

        val statement = rule.apply(baseStatement, testDescription)
        assertThrows(AssumptionViolatedException::class.java) { statement.evaluate() }
    }

    @Test
    fun rule_preconditionFails_declaredPCEqualsRequired_failsTest() {
        // Required: 34, Declared: 34 -> Should fail
        val precondition = Precondition.create("Fails 34", false, 34)
        val rule = createRule(precondition, hasDeclaredPc = true, declaredPc = 34)

        val statement = rule.apply(baseStatement, testDescription)
        assertThrows(AssertionError::class.java) { statement.evaluate() }
    }

    @Test
    fun rule_preconditionFails_declaredPCGreaterThanRequired_failsTest() {
        // Required: 34, Declared: 35 -> Should fail
        val precondition = Precondition.create("Fails 34", false, 34)
        val rule = createRule(precondition, hasDeclaredPc = true, declaredPc = 35)

        val statement = rule.apply(baseStatement, testDescription)
        assertThrows(AssertionError::class.java) { statement.evaluate() }
    }
}
