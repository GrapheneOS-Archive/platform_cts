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

import android.content.IntentSender
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.android.compatibility.common.util.FeatureUtil
import com.android.extensions.computercontrol.ComputerControlSession
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(
    android.companion.virtualdevice.flags.Flags.FLAG_COMPUTER_CONTROL_CONSENT_MIGRATION,
    android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED,
)
class ComputerControlConsentTest {

    @get:Rule
    val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @get:Rule
    val computerControlRule = ComputerControlRule(autoGrantConsent = false)

    private val context = getInstrumentation().context
    private val uiDevice = UiDevice.getInstance(getInstrumentation())

    @org.junit.Before
    fun setUp() {
        assumeFalse(
            "App Interaction UI is not supported on Automotive",
            FeatureUtil.isAutomotive()
        )
        assumeFalse(
            "App Interaction UI is not supported on TV",
            FeatureUtil.isTV()
        )
        assumeFalse(
            "App Interaction UI is not supported on Watch",
            FeatureUtil.isWatch()
        )
        computerControlRule.waitAndAssertActivityResumed(
            android.content.ComponentName(context, ComputerControlAgentActivity::class.java)
        )
    }

    @After
    fun tearDown() {
        computerControlRule.resetConsent(TEST_APP_PACKAGE_NAMES)
    }

    @Test
    fun testSession_alreadyAllowed_startsSessionWithoutConsentDialog() {
        computerControlRule.grantConsent(TEST_APP_PACKAGE_NAMES)
        uiDevice.waitForIdle()

        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(TEST_APP_PACKAGE_NAMES)
                .build()

        val callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            params,
            Executors.newSingleThreadExecutor(),
            callback
        )

        val session = callback.awaitSession()
        assertThat(session).isNotNull()
        assertThat(callback.onSessionPendingCalled).isFalse()

        closeAndAwaitSession(session)
    }

    @Test
    fun testConsentDialog_allow_grantsPersistentConsent() {
        computerControlRule.resetConsent(TEST_APP_PACKAGE_NAMES)

        val firstParams =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(TEST_APP_PACKAGE_NAMES)
                .build()

        var callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            firstParams,
            Executors.newSingleThreadExecutor(),
            callback
        )

        val intentSender = callback.awaitPendingIntentSender()
        assertThat(intentSender).isNotNull()

        // Launch consent dialog
        intentSender.sendIntent(context, 0, null, null, null)

        val allowButton = uiDevice.wait(
            Until.findObject(By.res(PERMISSION_CONTROLLER_PACKAGE, "allow_button")),
            UI_TIMEOUT_MS
        )
        assertThat(allowButton).isNotNull()
        allowButton.click()

        // Verify first session creation succeeds
        val session = callback.awaitSession()
        assertThat(session).isNotNull()
        closeAndAwaitSession(session)

        uiDevice.waitForIdle()

        // Re-check: Subsequent session should start without consent dialog
        val secondParams =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(TEST_APP_PACKAGE_NAMES)
                .build()

        callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            secondParams,
            Executors.newSingleThreadExecutor(),
            callback
        )
        val secondSession = callback.awaitSession()
        assertThat(secondSession).isNotNull()
        assertThat(callback.onSessionPendingCalled).isFalse()
        closeAndAwaitSession(secondSession)
    }

    @Test
    fun testConsentDialog_onlyThisTime_grantsOneTimeConsent() {
        computerControlRule.resetConsent(TEST_APP_PACKAGE_NAMES)

        val firstParams =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(TEST_APP_PACKAGE_NAMES)
                .build()

        var callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            firstParams,
            Executors.newSingleThreadExecutor(),
            callback
        )

        val intentSender = callback.awaitPendingIntentSender()
        assertThat(intentSender).isNotNull()

        // Launch consent dialog
        intentSender.sendIntent(context, 0, null, null, null)

        // Click "Only this time" button
        val onlyThisTimeButton = uiDevice.wait(
            Until.findObject(By.res(PERMISSION_CONTROLLER_PACKAGE, "only_this_time_button")),
            UI_TIMEOUT_MS
        )
        assertThat(onlyThisTimeButton).isNotNull()
        onlyThisTimeButton.click()

        // Verify session creation succeeds
        val session = callback.awaitSession()
        assertThat(session).isNotNull()
        closeAndAwaitSession(session)

        // Re-check: Subsequent session SHOULD prompt consent dialog again
        val secondParams =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(TEST_APP_PACKAGE_NAMES)
                .build()

        callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            secondParams,
            Executors.newSingleThreadExecutor(),
            callback
        )
        val secondIntentSender = callback.awaitPendingIntentSender()
        assertThat(secondIntentSender).isNotNull()
        assertThat(callback.onSessionPendingCalled).isTrue()
    }

    @Test
    fun testConsentDialog_dontAllow_deniesConsent() {
        computerControlRule.resetConsent(TEST_APP_PACKAGE_NAMES)

        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(TEST_APP_PACKAGE_NAMES)
                .build()

        val callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            params,
            Executors.newSingleThreadExecutor(),
            callback
        )

        val intentSender = callback.awaitPendingIntentSender()
        assertThat(intentSender).isNotNull()

        // Launch consent dialog
        intentSender.sendIntent(context, 0, null, null, null)

        // Click "Don't allow" button
        val dontAllowButton = uiDevice.wait(
            Until.findObject(By.res(PERMISSION_CONTROLLER_PACKAGE, "dont_allow_button")),
            UI_TIMEOUT_MS
        )
        assertThat(dontAllowButton).isNotNull()
        dontAllowButton.click()

        // Session creation should fail with error
        val errorCode = callback.awaitSessionCreationError()
        assertThat(errorCode).isNotNull()
    }

    private fun closeAndAwaitSession(session: ComputerControlSession) {
        val closedFuture = CompletableFuture<Void>()
        session.setLifecycleCallback(
            Executors.newSingleThreadExecutor(),
            object : ComputerControlSession.LifecycleCallback {
                override fun onActive() {}
                override fun onBlocked(reason: Int, blockingPackage: String?) {}
                override fun onClosed(reason: Int) {
                    closedFuture.complete(null)
                }
            }
        )
        session.close()
        closedFuture.get(SESSION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private inner class ConsentSessionCallback : ComputerControlSession.Callback {
        private val sessionFuture = CompletableFuture<ComputerControlSession?>()
        private val pendingIntentFuture = CompletableFuture<IntentSender>()
        private var errorCode: Int? = null
        var onSessionPendingCalled = false
            private set

        fun awaitSession(): ComputerControlSession {
            val session = sessionFuture.get(SESSION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            assertWithMessage("Session (errorCode=$errorCode)").that(session).isNotNull()
            return session!!
        }

        fun awaitPendingIntentSender(): IntentSender {
            return pendingIntentFuture.get(SESSION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }

        fun awaitSessionCreationError(): Int {
            sessionFuture.get(SESSION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            assertThat(errorCode).isNotNull()
            return errorCode!!
        }

        override fun onSessionPending(intentSender: IntentSender) {
            onSessionPendingCalled = true
            pendingIntentFuture.complete(intentSender)
        }

        override fun onSessionCreated(session: ComputerControlSession) {
            sessionFuture.complete(session)
        }

        override fun onSessionCreationFailed(errorCode: Int) {
            this.errorCode = errorCode
            sessionFuture.complete(null)
        }

        override fun onSessionClosed() {}
    }

    companion object {
        private const val PERMISSION_CONTROLLER_PACKAGE = "com.android.permissioncontroller"
        private const val TEST_APP_PACKAGE_NAME = "android.computercontrol.testapp"
        private val TEST_APP_PACKAGE_NAMES = listOf(TEST_APP_PACKAGE_NAME)
        private const val UI_TIMEOUT_MS = 10000L
        private const val SESSION_TIMEOUT_SECONDS = 20L
    }
}
