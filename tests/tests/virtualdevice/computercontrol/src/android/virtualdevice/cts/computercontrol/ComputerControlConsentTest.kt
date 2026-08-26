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

import android.app.AppInteractionManager
import android.content.IntentSender
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import androidx.test.uiautomator.UiDevice
import com.android.extensions.computercontrol.ComputerControlSession
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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
        computerControlRule.waitAndAssertActivityResumed(
            android.content.ComponentName(context, ComputerControlAgentActivity::class.java)
        )
    }

    @Test
    fun testSession_alreadyAllowed_startsSessionWithoutConsentDialog() {
        computerControlRule.setConsent(
            listOf(TEST_APP_PACKAGE_NAME),
            AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
        )
        uiDevice.waitForIdle()

        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        val callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            params,
            Executors.newSingleThreadExecutor(),
            callback
        )

        val session = callback.awaitSession()
        try {
            assertThat(session).isNotNull()
            assertThat(callback.onSessionPendingCalled).isFalse()
        } finally {
            closeAndAwaitSession(session)
        }
    }

    @Test
    fun testConsentDialog_allow_grantsPersistentConsent() {
        computerControlRule.resetConsent(listOf(TEST_APP_PACKAGE_NAME))

        val firstParams =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        var callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            firstParams,
            Executors.newSingleThreadExecutor(),
            callback
        )

        val intentSender = callback.awaitPendingIntentSender()
        assertThat(intentSender).isNotNull()

        computerControlRule.acceptConsentPrompt(intentSender)

        // Verify first session creation succeeds
        val session = callback.awaitSession()
        try {
            assertThat(session).isNotNull()
        } finally {
            closeAndAwaitSession(session)
        }

        uiDevice.waitForIdle()

        // Re-check: Subsequent session should start without consent dialog
        val secondParams =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            secondParams,
            Executors.newSingleThreadExecutor(),
            callback
        )
        val secondSession = callback.awaitSession()
        try {
            assertThat(secondSession).isNotNull()
            assertThat(callback.onSessionPendingCalled).isFalse()
        } finally {
            closeAndAwaitSession(secondSession)
        }
    }

    @Test
    fun testConsentDialog_onlyThisTime_grantsOneTimeConsent() {
        computerControlRule.resetConsent(listOf(TEST_APP_PACKAGE_NAME))

        val firstParams =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        var callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            firstParams,
            Executors.newSingleThreadExecutor(),
            callback
        )

        val intentSender = callback.awaitPendingIntentSender()
        assertThat(intentSender).isNotNull()

        computerControlRule.acceptConsentPromptOnce(intentSender)

        // Verify session creation succeeds
        val session = callback.awaitSession()
        try {
            assertThat(session).isNotNull()
        } finally {
            closeAndAwaitSession(session)
        }

        // Re-check: Subsequent session SHOULD prompt consent dialog again
        val secondParams =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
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
        computerControlRule.resetConsent(listOf(TEST_APP_PACKAGE_NAME))

        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        val callback = ConsentSessionCallback()
        computerControlRule.extension.requestSession(
            params,
            Executors.newSingleThreadExecutor(),
            callback
        )

        val intentSender = callback.awaitPendingIntentSender()
        assertThat(intentSender).isNotNull()

        computerControlRule.denyConsentPrompt(intentSender)

        // Session creation should fail with error
        val errorCode = callback.awaitSessionCreationError()
        assertThat(errorCode).isNotNull()
    }

    @Test
    fun testConsentDialog_addPackagesForAutomation_alreadyAllowed_showsConsentDialog() {
        computerControlRule.setConsent(
            listOf(TEST_APP_PACKAGE_NAME, TEST_APP_2_PACKAGE_NAME),
            AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
        )
        uiDevice.waitForIdle()

        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        computerControlRule.requestSession(params) { session ->
            val callback = ComputerControlRule.TargetPackagesAdditionCallbackHelper(
                timeoutSeconds = SESSION_TIMEOUT_SECONDS,
            )
            computerControlRule.addPackagesForAutomation(
                session,
                listOf(TEST_APP_2_PACKAGE_NAME),
                callback = callback,
            )

            val intentSender = callback.awaitPendingIntentSender()
            assertThat(intentSender).isNotNull()

            computerControlRule.acceptConsentPrompt(intentSender)
            callback.awaitSuccess()
        }
    }

    @Test
    fun testConsentDialog_addPackagesForAutomation_denied_failsWithoutDialog() {
        computerControlRule.setConsent(
            listOf(TEST_APP_PACKAGE_NAME),
            AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
        )
        computerControlRule.setConsent(
            listOf(TEST_APP_2_PACKAGE_NAME),
            AppInteractionManager.ACCESS_FLAG_USER_REVOKED or
                AppInteractionManager.ACCESS_FLAG_UNREQUESTABLE,
        )
        uiDevice.waitForIdle()

        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        computerControlRule.requestSession(params) { session ->
            val callback = ComputerControlRule.TargetPackagesAdditionCallbackHelper(
                timeoutSeconds = SESSION_TIMEOUT_SECONDS,
            )
            computerControlRule.addPackagesForAutomation(
                session,
                listOf(TEST_APP_2_PACKAGE_NAME),
                callback = callback,
            )

            val errorCode = callback.awaitError()
            assertThat(errorCode).isEqualTo(ComputerControlSession.ERROR_PERMISSION_DENIED)
        }
    }

    @Test
    fun testConsentDialog_addPackagesForAutomation_default_showsConsentDialog() {
        computerControlRule.setConsent(
            listOf(TEST_APP_PACKAGE_NAME),
            AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
        )
        computerControlRule.resetConsent(listOf(TEST_APP_2_PACKAGE_NAME))
        uiDevice.waitForIdle()

        val params =
            computerControlRule
                .createParamsBuilder(context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()

        computerControlRule.requestSession(params) { session ->
            val callback = ComputerControlRule.TargetPackagesAdditionCallbackHelper(
                timeoutSeconds = SESSION_TIMEOUT_SECONDS,
            )
            computerControlRule.addPackagesForAutomation(
                session,
                listOf(TEST_APP_2_PACKAGE_NAME),
                callback = callback,
            )

            val intentSender = callback.awaitPendingIntentSender()
            assertThat(intentSender).isNotNull()

            computerControlRule.acceptConsentPrompt(intentSender)
            callback.awaitSuccess()
        }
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
        private const val TEST_APP_PACKAGE_NAME = "android.computercontrol.testapp"
        private const val TEST_APP_2_PACKAGE_NAME = "android.computercontrol.testapp2"
        private const val UI_TIMEOUT_MS = 10000L
        private const val SESSION_TIMEOUT_SECONDS = 20L
    }
}
