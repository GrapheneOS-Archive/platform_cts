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

package android.agenticon.cts.interactive.utils

import android.agenticon.AgentTaskOutcome
import android.os.OutcomeReceiver
import java.util.concurrent.CountDownLatch
import org.junit.Assert.fail

/**
 * Latched [OutcomeReceiver] to use with [StatusBarManager.setAgentTask].
 *
 * The [latch] will count down when [onResult] or [onError] is called. However, if [expectError] is
 * `false`, then the test will fail immediately [onError].
 */
class AgentTaskReceiver(
    private val latch: CountDownLatch,
    private val expectError: Boolean = false,
) : OutcomeReceiver<AgentTaskOutcome, Throwable> {
    /**
     * Contains the value of the [onError] call or `null` if the call has not happened.
     */
    var error: Throwable? = null

    /**
     * Contains the value of the [onResult] call or `null` if the call has not happened.
     */
    var result: AgentTaskOutcome? = null

    override fun onResult(result: AgentTaskOutcome) {
        this.result = result
        latch.countDown()
    }

    override fun onError(error: Throwable) {
        if (!expectError) {
            fail("Error on setAgentTask")
        }
        this.error = error
        latch.countDown()
    }

    companion object {
        fun createLatchAndReceiver(
            expectError: Boolean = false
        ): Pair<CountDownLatch, AgentTaskReceiver> {
            val latch = CountDownLatch(1)
            val receiver = AgentTaskReceiver(latch, expectError)
            return latch to receiver
        }
    }
}
