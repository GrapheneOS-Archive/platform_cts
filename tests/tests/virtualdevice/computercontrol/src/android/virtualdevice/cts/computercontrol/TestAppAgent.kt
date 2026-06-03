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
import android.os.SystemProperties
import android.util.Log
import android.util.Size
import android.view.accessibility.AccessibilityWindowInfo
import android.virtualdevice.cts.computercontrol.ComputerControlRule.Companion.getWithMessage
import androidx.test.platform.app.InstrumentationRegistry
import com.android.extensions.computercontrol.ComputerControlSession
import java.lang.reflect.Proxy
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class TestAppAgent(
    private val session: ComputerControlSession,
    lifecycleCb: ComputerControlSession.LifecycleCallback? = null,
) : AutoCloseable {
    private val sessionCloseFuture = CompletableFuture<Void>()

    /** Lifecycle callback that can be installed on the test agent. */
    var lifecycleCallback: AtomicReference<ComputerControlSession.LifecycleCallback?> =
        AtomicReference(lifecycleCb)

    init {
        val proxyLifecycleCallback = polledDelegate { lifecycleCallback.get() }
        session.setLifecycleCallback(
            Executors.newSingleThreadExecutor(),
            object : ComputerControlSession.LifecycleCallback by proxyLifecycleCallback {
                override fun onClosed(reason: Int) {
                    proxyLifecycleCallback.onClosed(reason)
                    sessionCloseFuture.complete(null)
                }
            },
        )
        Log.d("TestAppAgent", "TestAppAgent initialized")
    }

    override fun close() {
        session.close()
        // Wait for the onClosed() callback to be invoked.
        sessionCloseFuture.getWithMessage(
            SESSION_CLOSE_TIMEOUT_SECONDS,
            TimeUnit.SECONDS,
            "session to close"
        )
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

    fun handOverApplications() {
        session.handOverApplications()
    }

    // When session is closed, tap is no op, and no need to wait for stability.
    fun noOpTap() {
        session.tap(0, 0)
    }

    fun tap(x: Int, y: Int) {
        actAndWaitForStable { session.tap(x, y) }
    }

    fun longPress(x: Int, y: Int) {
        actAndWaitForStable { session.longPress(x, y) }
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int) {
        actAndWaitForStable { session.swipe(x1, y1, x2, y2) }
    }

    fun performAction(actionCode: Int) {
        actAndWaitForStable { session.performAction(actionCode) }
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
        if (waitForStable) {
            actAndWaitForStable { session.insertText(text, replaceExisting, commitText) }
        } else {
            session.insertText(text, replaceExisting, commitText)
        }
    }

    fun getDisplaySize(): Size {
        return session.getDisplaySize()
    }

    fun getScreenshot(): Image? {
        return session.getScreenshot()
    }

    fun getAccessibilityWindows(): List<AccessibilityWindowInfo> {
        return session.getAccessibilityWindows()
    }

    fun actAndWaitForStable(action: () -> Unit) {
        val future = CompletableFuture<Void>()
        Log.d("TestAppAgent", "Setting stability listener")
        session.setStabilityListener(
            Executors.newSingleThreadExecutor(),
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
            future.getWithMessage(5, TimeUnit.SECONDS, "session to be stable")
            Log.d("TestAppAgent", "Session is stable")
        } finally {
            session.clearStabilityListener()
        }
    }

    companion object {
        private val HW_TIMEOUT_MULTIPLIER = SystemProperties.getInt("ro.hw_timeout_multiplier", 1)

        val SESSION_CREATION_TIMEOUT_SECONDS = 5L * HW_TIMEOUT_MULTIPLIER

        val SESSION_CLOSE_TIMEOUT_SECONDS = 5L * HW_TIMEOUT_MULTIPLIER

        /**
         * Creates a proxy object of type T that polls the [provider] every time on each method
         * invocation.
         */
        private inline fun <reified T : Any> polledDelegate(crossinline provider: () -> T?): T {
            return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) {
                _,
                method,
                args ->
                // Poll the provider on each invocation.
                provider()?.let { method.invoke(it, *(args ?: arrayOf())) }
            } as T
        }
    }
}
