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

package android.virtualdevice.cts.computercontrol

import android.content.Context
import android.content.IntentSender
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.AdoptShellPermissionsRule
import com.android.extensions.computercontrol.ComputerControlExtensions
import com.android.extensions.computercontrol.ComputerControlSession
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestName
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class ComputerControlRule(vararg extraPermissions: String) : TestRule {
    val context: Context = InstrumentationRegistry.getInstrumentation().context
    val extension: ComputerControlExtensions by lazy {
        ComputerControlExtensions.getInstance(context)!!
    }

    private val permissions =
        arrayOf(
            "android.permission.ACCESS_COMPUTER_CONTROL",
            "android.permission.POST_NOTIFICATIONS",
            *extraPermissions,
        )

    private val sessions = mutableSetOf<ComputerControlSession>()

    private val testNameRule = TestName()

    // Public to prevent lint errors
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    private val trackingRule =
        object : ExternalResource() {
            override fun after() {
                sessions.toList().forEach { session ->
                    session.clearLifecycleCallback()
                    awaitSessionToBeClosed(session)
                }

                assertWithMessage(
                        "Leftover ComputerControlSession. Test has not closed all sessions?"
                    )
                    .that(sessions)
                    .isEmpty()
            }
        }

    val testName: String
        get() = testNameRule.methodName

    override fun apply(base: Statement, description: Description): Statement {
        assumeComputerControlIsAvailable()
        return RuleChain.outerRule(checkFlagsRule)
            .around(
                AdoptShellPermissionsRule(
                    InstrumentationRegistry.getInstrumentation().uiAutomation,
                    *permissions,
                )
            )
            .around(trackingRule)
            .around(testNameRule)
            .apply(base, description)
    }

    private fun assumeComputerControlIsAvailable() {
        val packageManager = context.packageManager
        val hasFeature = packageManager.hasSystemFeature("com.android.extensions.computercontrol")
        assumeTrue("Device does not support computer control", hasFeature)
    }

    /**
     * Request a [ComputerControlSession] for the given params.
     *
     * To use the [ComputerControlSession] use the block callback.
     *
     * Session is automatically closed when the block finishes.
     */
    fun requestSession(
        params: ComputerControlSession.Params,
        extension: ComputerControlExtensions = this.extension,
        block: (ComputerControlSession) -> Unit = {},
    ) {
        val callback = ComputerControlSessionCallbackImpl()
        extension.requestSession(params, Executors.newSingleThreadExecutor(), callback)
        val session = callback.awaitSession()
        session.use { block.invoke(it) }
        awaitSessionToBeClosed(session)
    }

    private fun awaitSessionToBeClosed(session: ComputerControlSession) {
        val future = CompletableFuture<Void>()
        session.setLifecycleCallback(
            Executors.newSingleThreadExecutor(),
            object : ComputerControlSession.LifecycleCallback {
                override fun onActive() {}

                override fun onBlocked(reason: Int, blockingPackage: String?) {}

                override fun onClosed(reason: Int) {
                    sessions.remove(session)
                    future.complete(null)
                }
            },
        )
        future.getWithMessage(SESSION_CLOSE_TIMEOUT_SECONDS, TimeUnit.SECONDS, "session to close")
    }

    /** Request a [ComputerControlSession] for the given params and await an error. */
    fun requestSessionAndAwaitError(
        params: ComputerControlSession.Params,
        extension: ComputerControlExtensions = this.extension,
    ): Int {
        val callback = ComputerControlSessionCallbackImpl()
        extension.requestSession(params, Executors.newSingleThreadExecutor(), callback)
        return callback.awaitSessionCreationError()
    }

    /**
     * Launch a [TestAppAgent] that uses a [ComputerControlSession]
     *
     * Caller needs to close the [TestAppAgent] which internally closes the [ComputerControlSession]
     */
    fun launchTestAppAgent(
        packageNames: List<String>,
        extension: ComputerControlExtensions = this.extension,
        lifecycleCallback: ComputerControlSession.LifecycleCallback? = null,
    ): TestAppAgent {
        val params =
            ComputerControlSession.Params.Builder(context)
                .setName(testName)
                .setTargetPackageNames(packageNames)
                .build()
        val callback = ComputerControlSessionCallbackImpl()
        extension.requestSession(params, Executors.newSingleThreadExecutor(), callback)
        val session = callback.awaitSession()
        return TestAppAgent(context, session, lifecycleCallback)
    }

    private inner class ComputerControlSessionCallbackImpl : ComputerControlSession.Callback {
        private val sessionFuture = CompletableFuture<ComputerControlSession?>()
        private var currentSession: ComputerControlSession? = null
        private var errorCode: Int? = null

        fun awaitSession(): ComputerControlSession {
            val session = sessionFuture.getWithMessage(
                SESSION_CREATION_TIMEOUT_SECONDS,
                TimeUnit.SECONDS,
                "session creation"
            )
            assertWithMessage("Session should not be null").that(session).isNotNull()
            return session!!
        }

        fun awaitSessionCreationError(): Int {
            val session = sessionFuture.getWithMessage(
                SESSION_CREATION_TIMEOUT_SECONDS,
                TimeUnit.SECONDS,
                "session creation error"
            )
            session?.close()
            assertWithMessage("Session should be null on failure").that(session).isNull()
            assertWithMessage("Error code should be set").that(errorCode).isNotNull()
            return errorCode!!
        }

        override fun onSessionPending(intentSender: IntentSender) {
            sessionFuture.complete(null)
        }

        override fun onSessionCreated(session: ComputerControlSession) {
            currentSession = session
            sessions.add(session)
            sessionFuture.complete(session)
        }

        override fun onSessionCreationFailed(errorCode: Int) {
            this.errorCode = errorCode
            sessionFuture.complete(null)
        }

        @Deprecated("Use LifecycleCallback instead")
        override fun onSessionClosed() {
        }
    }

    companion object {
        private val HW_TIMEOUT_MULTIPLIER =
            android.os.SystemProperties.getInt("ro.hw_timeout_multiplier", 1)
        private val SESSION_CREATION_TIMEOUT_SECONDS = 5L * HW_TIMEOUT_MULTIPLIER
        private val SESSION_CLOSE_TIMEOUT_SECONDS = 5L * HW_TIMEOUT_MULTIPLIER

        /**
         * Gets the result of this future with a timeout, wrapping TimeoutException with a
         * specific message.
         */
        fun <T> CompletableFuture<T>.getWithMessage(
            timeout: Long,
            unit: TimeUnit,
            waitingFor: String
        ): T {
            try {
                return get(timeout, unit)
            } catch (e: TimeoutException) {
                throw AssertionError("Timed out waiting for $waitingFor", e)
            }
        }
    }
}
