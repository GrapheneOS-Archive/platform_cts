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
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import androidx.test.uiautomator.UiDevice
import com.android.extensions.computercontrol.ComputerControlSession
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import junitparams.JUnitParamsRunner
import junitparams.Parameters
import junitparams.naming.TestCaseName
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(JUnitParamsRunner::class)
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

    data class ConsentTestData(
        val testName: String,
        val flags: Int,
        val expectedBehavior: ExpectedBehavior,
    ) {
        override fun toString(): String = testName
    }

    enum class ExpectedBehavior {
        STARTS_WITHOUT_DIALOG,
        PROMPTS_DIALOG,
        FAILS_WITHOUT_DIALOG,
    }

    private fun getRequestSessionTestData(): Array<ConsentTestData> = arrayOf(
        ConsentTestData(
            testName = "user_granted",
            flags = AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
            expectedBehavior = ExpectedBehavior.STARTS_WITHOUT_DIALOG,
        ),
        ConsentTestData(
            testName = "other_granted",
            flags = AppInteractionManager.ACCESS_FLAG_OTHER_GRANTED,
            expectedBehavior = ExpectedBehavior.STARTS_WITHOUT_DIALOG,
        ),
        ConsentTestData(
            testName = "upgrade_granted",
            flags = AppInteractionManager.ACCESS_FLAG_UPGRADE_GRANTED,
            expectedBehavior = ExpectedBehavior.STARTS_WITHOUT_DIALOG,
        ),
        ConsentTestData(
            testName = "compat_granted",
            flags = AppInteractionManager.ACCESS_FLAG_COMPAT_GRANTED,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
        ConsentTestData(
            testName = "user_revoked",
            flags = AppInteractionManager.ACCESS_FLAG_USER_REVOKED,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
        ConsentTestData(
            testName = "other_revoked_overrides_user_granted",
            flags = AppInteractionManager.ACCESS_FLAG_OTHER_REVOKED or
                AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
        ConsentTestData(
            testName = "user_revoked_unrequestable",
            flags = AppInteractionManager.ACCESS_FLAG_USER_REVOKED or
                AppInteractionManager.ACCESS_FLAG_UNREQUESTABLE,
            expectedBehavior = ExpectedBehavior.FAILS_WITHOUT_DIALOG,
        ),
        ConsentTestData(
            testName = "other_revoked_unrequestable",
            flags = AppInteractionManager.ACCESS_FLAG_OTHER_REVOKED or
                AppInteractionManager.ACCESS_FLAG_UNREQUESTABLE,
            expectedBehavior = ExpectedBehavior.FAILS_WITHOUT_DIALOG,
        ),
        ConsentTestData(
            testName = "no_flags_default",
            flags = 0,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
    )

    @Test
    @Parameters(method = "getRequestSessionTestData")
    @TestCaseName("{method}_{0}")
    fun testSession_requestsConsent(testData: ConsentTestData) {
        computerControlRule.setConsent(
            listOf(TEST_APP_PACKAGE_NAME),
            testData.flags,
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
            callback,
        )

        when (testData.expectedBehavior) {
            ExpectedBehavior.STARTS_WITHOUT_DIALOG -> {
                val session = callback.awaitSession()
                try {
                    assertThat(session).isNotNull()
                    assertThat(callback.onSessionPendingCalled).isFalse()
                } finally {
                    closeAndAwaitSession(session)
                }
            }
            ExpectedBehavior.PROMPTS_DIALOG -> {
                val intentSender = callback.awaitPendingIntentSender()
                assertThat(intentSender).isNotNull()
                assertThat(callback.onSessionPendingCalled).isTrue()

                computerControlRule.acceptConsentPrompt(intentSender)
                val session = callback.awaitSession()
                try {
                    assertThat(session).isNotNull()
                } finally {
                    closeAndAwaitSession(session)
                }
            }
            ExpectedBehavior.FAILS_WITHOUT_DIALOG -> {
                val errorCode = callback.awaitSessionCreationError()
                assertThat(errorCode).isEqualTo(ComputerControlSession.ERROR_PERMISSION_DENIED)
                assertThat(callback.onSessionPendingCalled).isFalse()
            }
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

    private fun getMidSessionTestData(): Array<ConsentTestData> = arrayOf(
        ConsentTestData(
            testName = "user_granted",
            flags = AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
        ConsentTestData(
            testName = "other_granted",
            flags = AppInteractionManager.ACCESS_FLAG_OTHER_GRANTED,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
        ConsentTestData(
            testName = "upgrade_granted",
            flags = AppInteractionManager.ACCESS_FLAG_UPGRADE_GRANTED,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
        ConsentTestData(
            testName = "compat_granted",
            flags = AppInteractionManager.ACCESS_FLAG_COMPAT_GRANTED,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
        ConsentTestData(
            testName = "user_revoked",
            flags = AppInteractionManager.ACCESS_FLAG_USER_REVOKED,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
        ConsentTestData(
            testName = "other_revoked_overrides_user_granted",
            flags = AppInteractionManager.ACCESS_FLAG_OTHER_REVOKED or
                    AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
        ConsentTestData(
            testName = "user_revoked_unrequestable",
            flags = AppInteractionManager.ACCESS_FLAG_USER_REVOKED or
                    AppInteractionManager.ACCESS_FLAG_UNREQUESTABLE,
            expectedBehavior = ExpectedBehavior.FAILS_WITHOUT_DIALOG,
        ),
        ConsentTestData(
            testName = "other_revoked_unrequestable",
            flags = AppInteractionManager.ACCESS_FLAG_OTHER_REVOKED or
                    AppInteractionManager.ACCESS_FLAG_UNREQUESTABLE,
            expectedBehavior = ExpectedBehavior.FAILS_WITHOUT_DIALOG,
        ),
        ConsentTestData(
            testName = "no_flags_default",
            flags = 0,
            expectedBehavior = ExpectedBehavior.PROMPTS_DIALOG,
        ),
    )

    @Test
    @Parameters(method = "getMidSessionTestData")
    @TestCaseName("{method}_{0}")
    fun testAddPackagesForAutomation_requestsConsent(testData: ConsentTestData) {
        computerControlRule.setConsent(
            listOf(TEST_APP_PACKAGE_NAME),
            AppInteractionManager.ACCESS_FLAG_USER_GRANTED,
        )
        computerControlRule.setConsent(
            listOf(TEST_APP_2_PACKAGE_NAME),
            testData.flags,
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

            when (testData.expectedBehavior) {
                ExpectedBehavior.PROMPTS_DIALOG -> {
                    val intentSender = callback.awaitPendingIntentSender()
                    assertThat(intentSender).isNotNull()

                    computerControlRule.acceptConsentPrompt(intentSender)
                    callback.awaitSuccess()
                }
                ExpectedBehavior.FAILS_WITHOUT_DIALOG -> {
                    val errorCode = callback.awaitError()
                    assertThat(errorCode).isEqualTo(ComputerControlSession.ERROR_PERMISSION_DENIED)
                }
                ExpectedBehavior.STARTS_WITHOUT_DIALOG -> {
                    callback.awaitSuccess()
                }
            }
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
        private const val SESSION_TIMEOUT_SECONDS = 20L
    }
}
