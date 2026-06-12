/*
 * Copyright (C) 2025 The Android Open Source Project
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

import androidx.annotation.VisibleForTesting
import org.junit.Assert.fail
import org.junit.AssumptionViolatedException
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * TestRule for running Media Performance Class tests.
 *
 * Tests, including setup and teardown, are only executed if the precondition is met.
 *
 * If preconditions are met a [PerformanceClassEvaluator] is created. After each test is run the
 * results checked and submitted by [PerformanceClassEvaluator.submitAndCheck].
 */
class PerformanceClassTestRule
private constructor(
    private val initialPrecondition: Precondition,
    private val hasDeclaredPc: Boolean = Utils.isPerfClass(),
    private val declaredPc: Int = Utils.getPerfClass(),
) : TestRule {
    /**
     * The [PerformanceClassEvaluator] for this test.
     *
     * This is only available during test execution if the preconditions are met.
     */
    lateinit var performanceClassEvaluator: PerformanceClassEvaluator

    private lateinit var activePrecondition: Precondition

    override fun apply(base: Statement, description: Description): Statement {
        val annotatedPreconditions = mutableListOf<Precondition>()

        val requires =
            description.getAnnotation(Requires::class.java)
                ?: description.testClass?.getAnnotation(Requires::class.java)
        if (requires != null) {
            annotatedPreconditions.add(requires.value.precondition)
        }

        val container =
            description.getAnnotation(Requires.Container::class.java)
                ?: description.testClass?.getAnnotation(Requires.Container::class.java)
        if (container != null) {
            for (req in container.value) {
                annotatedPreconditions.add(req.value.precondition)
            }
        }

        activePrecondition =
            if (annotatedPreconditions.isNotEmpty()) {
                Precondition.inOrder(annotatedPreconditions + initialPrecondition)
            } else {
                initialPrecondition
            }

        if (!activePrecondition.meetsPrecondition) {
            return object : Statement() {
                override fun evaluate() = evaluateDoesMeet()
            }
        }
        performanceClassEvaluator = PerformanceClassEvaluator(description.methodName)
        return object : Statement() {
            @Throws(Throwable::class) override fun evaluate() = evaluateMeets(base)
        }
    }

    private fun evaluateDoesMeet() {
        if (hasDeclaredPc && activePrecondition.failurePerformanceClassLevel <= declaredPc) {
            fail(
                "Media Performance Class  >= ${activePrecondition.minPerformanceClassLevel} " +
                    "precondition failed: ${activePrecondition.failureMessage}"
            )
        }
        throw AssumptionViolatedException(
            "Skipping the test, failed to meet precondition: ${activePrecondition.failureMessage}"
        )
    }

    private fun evaluateMeets(base: Statement) {
        try {
            base.evaluate()
            performanceClassEvaluator.submitAndCheck()
            // Don't explicitly catch non AssumptionViolatedException so that we detect and fix
            // both test errors and API failures.
        } finally {
            if (hasDeclaredPc) {
                // if there is a requirement left something went wrong before submitting
                // So submit and verify to upload and log best we can with out new
                // exceptions.
                performanceClassEvaluator.submitAndVerify()
            }
        }
    }

    companion object {
        /** Creates a [PerformanceClassTestRule] with the [BASELINE] precondition. */
        @JvmStatic
        fun withBaselinePreconditions(): PerformanceClassTestRule {
            return with(BASELINE)
        }

        /** Creates a [PerformanceClassTestRule] with no precondition. */
        @JvmStatic
        fun withNoPreconditions(): PerformanceClassTestRule {
            return with(EMPTY)
        }

        /** Creates a [PerformanceClassTestRule] with the given precondition. */
        @JvmStatic
        fun with(vararg preconditions: Precondition) =
            PerformanceClassTestRule(Precondition.inOrder(*preconditions))

        /** Creates a [PerformanceClassTestRule] for testing with mock PC values. */
        @VisibleForTesting
        @JvmStatic
        fun createForTesting(
            precondition: Precondition,
            hasDeclaredPc: Boolean,
            declaredPc: Int,
        ): PerformanceClassTestRule {
            return PerformanceClassTestRule(precondition, hasDeclaredPc, declaredPc)
        }
    }
}
