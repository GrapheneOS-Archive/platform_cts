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

package android.app.appfunctions.testutils

import android.os.CancellationSignal
import android.os.OutcomeReceiver
import com.android.extensions.safetyevaluator.SafetyEvaluationResult
import com.android.extensions.safetyevaluator.SafetyEvaluatorException
import com.android.extensions.safetyevaluator.SafetyEvaluatorScope
import com.android.extensions.safetyevaluator.SafetyEvaluatorService
import com.android.extensions.safetyevaluator.events.SafetyEvent
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Test implementation of [SafetyEvaluatorService] for verifying safety evaluations in CTS tests.
 */
class TestSafetyEvaluatorService : SafetyEvaluatorService() {

    override fun onOpenScope(): SafetyEvaluatorScope {
        return object : SafetyEvaluatorScope() {
            override fun onEvaluateEvent(
                event: SafetyEvent,
                cancellationSignal: CancellationSignal?,
                callback: OutcomeReceiver<SafetyEvaluationResult, SafetyEvaluatorException>
            ) {
                val expectation = expectations.poll()
                if (expectation == null) {
                    callback.onError(
                        SafetyEvaluatorException(
                            SafetyEvaluatorException.ERROR_INTERNAL,
                            "Unexpected safety event received with no expectation configured: "
                                + "$event. Make sure to call TestSafetyEvaluatorService"
                                + ".enqueueAllowedEvent or enqueueDeniedEvent before the"
                                + " test action."
                        )
                    )
                    return
                }

                if (!expectation.expectedClass.isInstance(event)) {
                    val expectedName = expectation.expectedClass.simpleName
                    val actualName = event::class.java.simpleName
                    callback.onError(
                        SafetyEvaluatorException(
                            SafetyEvaluatorException.ERROR_INTERNAL,
                            "Expected event of type $expectedName, but received $actualName"
                        )
                    )
                    return
                }

                expectation.handler(event, cancellationSignal, callback)
            }
        }
    }

    @PublishedApi
    internal class Expectation(
        val expectedClass: Class<out SafetyEvent>,
        val handler: (
            SafetyEvent,
            CancellationSignal?,
            OutcomeReceiver<SafetyEvaluationResult, SafetyEvaluatorException>
        ) -> Unit
    )

    companion object {
        @PublishedApi
        internal val expectations = ConcurrentLinkedQueue<Expectation>()

        /** Resets all registered expectations. */
        fun reset() {
            expectations.clear()
        }

        /** Asserts that all expectations have been consumed. */
        fun assertAllExpectationsConsumed() {
            if (expectations.isNotEmpty()) {
                throw AssertionError(
                    "Expected all safety events to be evaluated, but ${expectations.size} " +
                        "expectation(s) remained unconsumed."
                )
            }
        }

        /**
         * Scopes safety event expectations for a block of test code.
         *
         * Within [block], expectations can be enqueued. Upon completion of [block],
         * this method verifies that all enqueued expectations were consumed and resets the service.
         */
        inline fun <R> withExpectations(block: Companion.() -> R): R {
            reset()
            try {
                val result = block()
                assertAllExpectationsConsumed()
                return result
            } finally {
                reset()
            }
        }

        /** Enqueues custom handling for the next event of type [T]. */
        inline fun <reified T : SafetyEvent> enqueue(
            noinline handler: (
                event: T,
                cancellationSignal: CancellationSignal?,
                callback: OutcomeReceiver<SafetyEvaluationResult, SafetyEvaluatorException>
            ) -> Unit
        ) {
            expectations.add(
                Expectation(T::class.java) { event, signal, callback ->
                    @Suppress("UNCHECKED_CAST")
                    handler(event as T, signal, callback)
                }
            )
        }

        /** Enqueues an expectation that allows the next event of type [T]. */
        inline fun <reified T : SafetyEvent> enqueueAllowedEvent(
            noinline onEvent: ((T) -> Unit)? = null
        ) {
            enqueue<T> { event, _, callback ->
                onEvent?.invoke(event)
                callback.onResult(
                    SafetyEvaluationResult.Builder(
                        SafetyEvaluationResult.DECISION_ALLOW
                    ).build()
                )
            }
        }

        /** Enqueues an expectation that denies the next event of type [T]. */
        inline fun <reified T : SafetyEvent> enqueueDeniedEvent(
            noinline onEvent: ((T) -> Unit)? = null
        ) {
            enqueue<T> { event, _, callback ->
                onEvent?.invoke(event)
                callback.onResult(
                    SafetyEvaluationResult.Builder(
                        SafetyEvaluationResult.DECISION_DENY
                    ).build()
                )
            }
        }

        /** Enqueues an expectation that fails with an exception on the next event of type [T]. */
        inline fun <reified T : SafetyEvent> enqueueFailedEvent(
            errorCode: Int = SafetyEvaluatorException.ERROR_INTERNAL,
            errorMessage: String = "Simulated evaluation failure"
        ) {
            enqueue<T> { _, _, callback ->
                callback.onError(SafetyEvaluatorException(errorCode, errorMessage))
            }
        }
    }
}
