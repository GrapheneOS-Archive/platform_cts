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

package android.virtualdevice.cts.computercontrol

import android.content.Intent
import android.media.Image
import android.os.Bundle
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.os.SystemClock
import android.os.SystemProperties
import android.util.Log
import android.util.Size
import android.virtualdevice.cts.computercontrol.ComputerControlRule.Companion.getWithMessage
import androidx.annotation.GuardedBy
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.PollingCheck
import com.android.extensions.computercontrol.ComputerControlSession
import com.android.extensions.computercontrol.ComputerControlUiSnapshot
import com.android.extensions.computercontrol.view.MirrorView
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class TestAppAgent(
    private val session: ComputerControlSession,
) : AutoCloseable {
    private sealed interface LifecycleState {
        data object Initialized : LifecycleState
        data object Active : LifecycleState
        data class Blocked(val reason: Int, val blockingPackage: String?) : LifecycleState
        data class Closed(val reason: Int) : LifecycleState
    }

    private val lock = Object()
    @GuardedBy("lock")
    private var state: LifecycleState = LifecycleState.Initialized
    @GuardedBy("lock")
    private var callbackCount = 0
    private val executor = Executors.newSingleThreadExecutor()

    val closeReason: Int?
        get() = when (val s = synchronized(lock) { state }) {
            is LifecycleState.Closed -> s.reason
            else -> null
        }

    val blockReason: Int?
        get() = when (val s = synchronized(lock) { state }) {
            is LifecycleState.Blocked -> s.reason
            else -> null
        }

    val blockingPackage: String?
        get() = when (val s = synchronized(lock) { state }) {
            is LifecycleState.Blocked -> s.blockingPackage
            else -> null
        }

    init {
        session.setLifecycleCallback(
            executor,
            object : ComputerControlSession.LifecycleCallback {
                override fun onActive() {
                    Log.d("TestAppAgent", "onActive")
                    synchronized(lock) {
                        state = LifecycleState.Active
                        callbackCount++
                        lock.notifyAll()
                    }
                }

                override fun onBlocked(reason: Int, blockingPackage: String?) {
                    Log.d(
                        "TestAppAgent",
                        "onBlocked, reason: $reason, blockingPackage: $blockingPackage"
                    )
                    synchronized(lock) {
                        state = LifecycleState.Blocked(reason, blockingPackage)
                        callbackCount++
                        lock.notifyAll()
                    }
                }

                override fun onClosed(reason: Int) {
                    Log.d("TestAppAgent", "onClosed, reason: $reason")
                    synchronized(lock) {
                        state = LifecycleState.Closed(reason)
                        callbackCount++
                        lock.notifyAll()
                    }
                }
            },
        )
        Log.d("TestAppAgent", "TestAppAgent initialized")
    }

    private fun awaitState(
        timeoutSeconds: Long,
        predicate: (LifecycleState) -> Boolean
    ): LifecycleState {
        val limit = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(timeoutSeconds)
        synchronized(lock) {
            while (!predicate(state)) {
                val delay = limit - System.currentTimeMillis()
                if (delay <= 0) {
                    throw AssertionError(
                        "Timed out waiting for state transition. Current state: $state"
                    )
                }
                lock.wait(delay)
            }
            return state
        }
    }

    private fun awaitStateChange(
        timeoutSeconds: Long,
        block: () -> Unit,
        predicate: (LifecycleState) -> Boolean
    ): LifecycleState {
        val initialCount = synchronized(lock) { callbackCount }
        block()
        val limit = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(timeoutSeconds)
        synchronized(lock) {
            while (callbackCount <= initialCount || !predicate(state)) {
                val delay = limit - System.currentTimeMillis()
                if (delay <= 0) {
                    throw AssertionError(
                        "Timed out waiting for state transition. Current state: $state, " +
                        "initial callback count: $initialCount, current: $callbackCount"
                    )
                }
                lock.wait(delay)
            }
            return state
        }
    }

    fun awaitActive() {
        awaitState(INTERACTION_TIMEOUT_SECONDS) { it is LifecycleState.Active }
    }

    fun assertInvokeNone(block: () -> Unit) {
        Log.d("TestAppAgent", "assertInvokeNone")
        val initialCount = synchronized(lock) { callbackCount }
        block()
        SystemClock.sleep(INVOKE_NONE_WAIT_TIME_MS)
        val finalCount = synchronized(lock) { callbackCount }
        assertThat(finalCount).isEqualTo(initialCount)
    }

    fun assertInvokeOnActive(block: () -> Unit) {
        Log.d("TestAppAgent", "assertInvokeOnActive")
        awaitStateChange(INTERACTION_TIMEOUT_SECONDS, block) { it is LifecycleState.Active }
    }

    fun assertInvokeOnBlocked(block: () -> Unit) {
        Log.d("TestAppAgent", "assertInvokeOnBlocked")
        awaitStateChange(INTERACTION_TIMEOUT_SECONDS, block) { it is LifecycleState.Blocked }
    }

    fun assertInvokeOnClosed(block: () -> Unit) {
        Log.d("TestAppAgent", "assertInvokeOnClosed")
        awaitStateChange(INTERACTION_TIMEOUT_SECONDS, block) { it is LifecycleState.Closed }
    }

    override fun close() {
        try {
            session.close()
            // Wait for the onClosed() callback to be invoked.
            awaitState(SESSION_CLOSE_TIMEOUT_SECONDS) { it is LifecycleState.Closed }
        } finally {
            executor.shutdown()
        }
    }

    fun launchApplication(packageName: String, className: String? = null) {
        Log.d("TestAppAgent", "Launching application: $packageName")
        actAndWaitForStable {
            val context = InstrumentationRegistry.getInstrumentation().context
            val intent = if (className != null) {
                Intent().setClassName(packageName, className)
            } else {
                context.packageManager.getLaunchIntentForPackage(packageName)
                    ?: throw IllegalArgumentException(
                        "No launch intent found for package: $packageName"
                    )
            }
            session.startActivity(intent, null)
            Log.d("TestAppAgent", "Launched application: $packageName")
        }
    }

    fun startActivity(intent: Intent, options: Bundle? = null) {
        Log.d("TestAppAgent", "Started an activity with intent: $intent")
        actAndWaitForStable {
            session.startActivity(intent, options)
            Log.d("TestAppAgent", "Started an activity with intent: $intent")
        }
    }

    fun startShortcut(packageName: String, shortcutId: String, options: Bundle? = null) {
        Log.i("TestAppAgent", "Starting shortcut: $shortcutId for package: $packageName")
        actAndWaitForStable {
            session.startShortcut(packageName, shortcutId, options)
            Log.i("TestAppAgent", "Started shortcut: $shortcutId for package: $packageName")
        }
    }

    fun handOverApplications() {
        session.handOverApplications()
    }

    fun setSessionOn(mirrorView: MirrorView) {
        mirrorView.setComputerControlSession(session)
    }

    fun notifyBlocked() {
        session.notifyBlocked()
    }

    fun notifySuspend() {
        session.notifySuspend()
    }

    fun requestResume(): Boolean {
        return session.requestResume()
    }

    private fun executeInteraction(
        interaction: (
            CancellationSignal?,
            Executor,
            OutcomeReceiver<Void, ComputerControlSession.InteractionException>
        ) -> Unit
    ) {
        val future = CompletableFuture<Void>()
        interaction(
            null,
            executor,
            object :
                OutcomeReceiver<Void, ComputerControlSession.InteractionException> {
                override fun onResult(result: Void?) {
                    future.complete(null)
                }
                override fun onError(error: ComputerControlSession.InteractionException) {
                    future.completeExceptionally(error)
                }
            }
        )
        try {
            future.getWithMessage(
                INTERACTION_TIMEOUT_SECONDS,
                TimeUnit.SECONDS,
                "interaction execution"
            )
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    // When session is closed, tap is no op, and no need to wait for stability.
    fun noOpTap() {
        runCatching {
            executeInteraction { signal, exec, receiver ->
                session.tap(0, 0, signal, exec, receiver)
            }
        }
    }

    fun tap(x: Int, y: Int) {
        actAndWaitForStable {
            executeInteraction { signal, exec, receiver ->
                session.tap(x, y, signal, exec, receiver)
            }
        }
    }

    fun longPress(x: Int, y: Int) {
        actAndWaitForStable {
            executeInteraction { signal, exec, receiver ->
                session.longPress(x, y, signal, exec, receiver)
            }
        }
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int) {
        actAndWaitForStable {
            executeInteraction { signal, exec, receiver ->
                session.swipe(x1, y1, x2, y2, signal, exec, receiver)
            }
        }
    }

    fun performAction(actionCode: Int) {
        actAndWaitForStable {
            executeInteraction { signal, exec, receiver ->
                session.performAction(actionCode, signal, exec, receiver)
            }
        }
    }

    fun insertText(text: String) {
        insertText(text, replaceExisting = true, commitText = true)
    }

    fun insertText(
        text: String,
        replaceExisting: Boolean,
        commitText: Boolean,
        waitForStable: Boolean = true
    ) {
        val action = {
            executeInteraction { signal, exec, receiver ->
                session.insertText(text, replaceExisting, commitText, signal, exec, receiver)
            }
        }
        if (waitForStable) {
            actAndWaitForStable(action)
        } else {
            action()
        }
    }

    fun getDisplaySize(): Size {
        return session.getDisplaySize()
    }

    fun getScreenshot(): Image? {
        val future = CompletableFuture<Image>()
        session.requestScreenshot(
            executor,
            object : OutcomeReceiver<Image, ComputerControlSession.ScreenshotException> {
                override fun onResult(result: Image) {
                    future.complete(result)
                }
                override fun onError(error: ComputerControlSession.ScreenshotException) {
                    future.completeExceptionally(error)
                }
            },
            null
        )
        try {
            return future.getWithMessage(
                INTERACTION_TIMEOUT_SECONDS,
                TimeUnit.SECONDS,
                "get screenshot"
            )
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    fun getUiSnapshot(): ComputerControlUiSnapshot {
        val future = CompletableFuture<ComputerControlUiSnapshot>()
        session.requestUiSnapshot(
            executor,
            object :
                OutcomeReceiver<
                    ComputerControlUiSnapshot,
                    ComputerControlSession.ScreenshotException
                > {
                override fun onResult(result: ComputerControlUiSnapshot) {
                    future.complete(result)
                }
                override fun onError(error: ComputerControlSession.ScreenshotException) {
                    future.completeExceptionally(error)
                }
            },
            null
        )
        try {
            return future.getWithMessage(
                INTERACTION_TIMEOUT_SECONDS,
                TimeUnit.SECONDS,
                "get UI snapshot"
            )
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    fun assertScreenshotBlocked() {
        PollingCheck.waitFor(
            SCREENSHOT_BLOCKED_TIMEOUT_MS,
            {
                try {
                    val image = getScreenshot()
                    image?.close()
                    false
                } catch (e: ComputerControlSession.ScreenshotException) {
                    e.errorCode == ComputerControlSession.ScreenshotException.ERROR_PROHIBITED
                }
            },
            "Screenshot was not blocked"
        )
    }

    fun actAndWaitForStable(action: () -> Unit) {
        val future = CompletableFuture<Void>()
        Log.d("TestAppAgent", "Setting stability listener")
        session.setStabilityListener(
            executor,
            object : ComputerControlSession.StabilityListener {
                override fun onSessionStable() {
                    Log.d("TestAppAgent", "Session is stable")
                    future.complete(null)
                }
            },
        )
        try {
            action()
            Log.d("TestAppAgent", "Waiting for session to be stable")
            future.getWithMessage(
                SESSION_STABILITY_TIMEOUT_SECONDS,
                TimeUnit.SECONDS,
                "session to be stable"
            )
            Log.d("TestAppAgent", "Session is stable")
        } finally {
            session.clearStabilityListener()
        }
    }

    companion object {
        private val HW_TIMEOUT_MULTIPLIER = SystemProperties.getInt("ro.hw_timeout_multiplier", 1)

        val SESSION_CREATION_TIMEOUT_SECONDS = 5L * HW_TIMEOUT_MULTIPLIER
        val SESSION_CLOSE_TIMEOUT_SECONDS = 5L * HW_TIMEOUT_MULTIPLIER
        val SESSION_STABILITY_TIMEOUT_SECONDS = 5L * HW_TIMEOUT_MULTIPLIER
        val INTERACTION_TIMEOUT_SECONDS = 2L * HW_TIMEOUT_MULTIPLIER
        val INVOKE_NONE_WAIT_TIME_MS = 100L * HW_TIMEOUT_MULTIPLIER
        val SCREENSHOT_BLOCKED_TIMEOUT_MS = 10_000L * HW_TIMEOUT_MULTIPLIER
    }
}
