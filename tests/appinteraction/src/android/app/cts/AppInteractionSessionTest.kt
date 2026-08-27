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

package android.app.cts

import android.Manifest
import android.app.AppInteractionDeniedException
import android.app.AppInteractionException
import android.app.AppInteractionManager
import android.app.AppInteractionManager.ACCESS_FLAG_MASK_ALL
import android.app.AppInteractionManager.ACCESS_FLAG_UNREQUESTABLE
import android.app.AppInteractionManager.ACCESS_FLAG_USER_GRANTED
import android.app.AppInteractionSession
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper
import android.app.appfunctions.testutils.AppFunctionUtils
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.OutcomeReceiver
import android.os.allowlist.AllowlistManager
import android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED
import androidx.core.os.asOutcomeReceiver
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.annotations.RequireNotAutomotive
import com.android.bedstead.harrier.annotations.RequireNotTv
import com.android.bedstead.harrier.annotations.RequireNotWatch
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.SystemUtil
import com.android.compatibility.common.util.UiAutomatorUtils2
import com.google.common.truth.Truth.assertThat
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@EnsureHasPermission(Manifest.permission.MANAGE_APP_INTERACTION_ACCESS)
@RequireFlagsEnabled(FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppInteractionSessionTest {
    private lateinit var context: Context
    private lateinit var manager: AppInteractionManager

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().context
        manager = context.getSystemService(AppInteractionManager::class.java)!!
        AppFunctionUtils.setInteractionAllowlistWithAgentMetadata(
            AppFunctionMetadataTestHelper.AppInteractionCtsTestApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED to true,
            listOf(
                AppFunctionMetadataTestHelper.HelperApp.TEST_ALLOWLIST_PACKAGE,
                AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.TEST_ALLOWLIST_PACKAGE,
            ),
        )
        manager.setAppInteractionFlags(
            ACCESS_FLAG_USER_GRANTED,
            context.packageName,
            TARGET_PKG_NAME,
        )
    }

    @After
    fun tearDown() {
        manager.setAppInteractionFlags(0, context.packageName, TARGET_PKG_NAME)
        manager.setAppInteractionFlags(0, context.packageName, ADDITIONAL_TARGET_PKG_NAME)
        AppFunctionUtils.clearInteractionAllowlist()
    }

    @Test
    fun buildCreateParams_missingOnStartIntentSenderCallback_throwsException() {
        val builder = AppInteractionSession.CreateParams.Builder()

        val exception = assertFailsWith<IllegalStateException> { builder.build() }
    }

    @Test
    fun buildCreateParams_missingTargetPackages_throwsException() {
        val builder =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback({ it.run() }, {})

        val exception = assertFailsWith<IllegalStateException> { builder.build() }
    }

    @Test
    fun buildCreateParams_emptyTargetPackages_throwsException() {
        val builder =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback({ it.run() }, {})
                .setTargetPackages(emptyList())

        val exception = assertFailsWith<IllegalStateException> { builder.build() }
    }

    @Test
    fun buildCreateParams_withExtras_setsExtras() {
        val createParams =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback({ it.run() }, {})
                .setTargetPackages(listOf("com.example.test"))
                .setExtras(Bundle().apply { putString("test_key", "test_value") })
                .build()

        assertThat(createParams.extras.getString("test_key")).isEqualTo("test_value")
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @ApiTest(apis = ["android.app.AppInteractionSession#addLifecycleListener"])
    fun createSession_manualClose_shouldCallSessionClosed() = doBlocking {
        manager
            .createSession(
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback({ it.run() }, {})
                    .setTargetPackages(listOf(TARGET_PKG_NAME))
                    .build()
            )
            .use { session ->
                val closeLatch = CountDownLatch(1)
                var capturedReason = -1
                session.addLifecycleListener(
                    context.mainExecutor,
                    object : AppInteractionSession.LifecycleListener {
                        override fun onAppInteractionSessionClosed(
                            session: AppInteractionSession,
                            reason: Int,
                        ) {
                            capturedReason = reason
                            closeLatch.countDown()
                        }
                    },
                )
                session.close()

                val closed = closeLatch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
                assertThat(closed).isTrue()
                assertThat(capturedReason)
                    .isEqualTo(AppInteractionSession.CLOSE_REASON_CALLER_INITIATED)
            }
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @ApiTest(
        apis =
            [
                "android.app.AppInteractionSession#addLifecycleListener",
                "android.app.AppInteractionSession#removeLifecycleListener",
            ]
    )
    fun removeLifecycleListener_sessionClosed_listenerNotInvoked() = doBlocking {
        manager
            .createSession(
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback({ it.run() }, {})
                    .setTargetPackages(listOf(TARGET_PKG_NAME))
                    .build()
            )
            .use { session ->
                val closeLatch = CountDownLatch(1)
                val listener =
                    object : AppInteractionSession.LifecycleListener {
                        override fun onAppInteractionSessionClosed(
                            session: AppInteractionSession,
                            reason: Int,
                        ) {
                            closeLatch.countDown()
                        }
                    }

                session.addLifecycleListener(context.mainExecutor, listener)
                session.removeLifecycleListener(listener)
                session.close()

                val closed = closeLatch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
                assertThat(closed).isFalse()
            }
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @ApiTest(apis = ["android.app.AppInteractionSession#addLifecycleListener"])
    fun addLifecycleListener_multipleListeners_allInvoked() = doBlocking {
        manager
            .createSession(
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback({ it.run() }, {})
                    .setTargetPackages(listOf(TARGET_PKG_NAME))
                    .build()
            )
            .use { session ->
                val closeLatch1 = CountDownLatch(1)
                val closeLatch2 = CountDownLatch(1)

                var capturedReason1 = -1
                session.addLifecycleListener(
                    context.mainExecutor,
                    object : AppInteractionSession.LifecycleListener {
                        override fun onAppInteractionSessionClosed(
                            session: AppInteractionSession,
                            reason: Int,
                        ) {
                            capturedReason1 = reason
                            closeLatch1.countDown()
                        }
                    },
                )
                var capturedReason2 = -1
                session.addLifecycleListener(
                    context.mainExecutor,
                    object : AppInteractionSession.LifecycleListener {
                        override fun onAppInteractionSessionClosed(
                            session: AppInteractionSession,
                            reason: Int,
                        ) {
                            capturedReason2 = reason
                            closeLatch2.countDown()
                        }
                    },
                )
                session.close()

                assertThat(closeLatch1.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)).isTrue()
                assertThat(closeLatch2.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)).isTrue()
                assertThat(capturedReason1)
                    .isEqualTo(AppInteractionSession.CLOSE_REASON_CALLER_INITIATED)
                assertThat(capturedReason2)
                    .isEqualTo(AppInteractionSession.CLOSE_REASON_CALLER_INITIATED)
            }
    }

    @Test
    @ApiTest(apis = ["android.app.AppInteractionSession#addLifecycleListener"])
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun addLifecycleListener_alreadyClosed_invokedImmediately() = doBlocking {
        val session =
            manager.createSession(
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback({ it.run() }, {})
                    .setTargetPackages(listOf(TARGET_PKG_NAME))
                    .build()
            )
        session.close()

        val closeLatch = CountDownLatch(1)
        var capturedReason = -1
        session.addLifecycleListener(
            context.mainExecutor,
            object : AppInteractionSession.LifecycleListener {
                override fun onAppInteractionSessionClosed(
                    session: AppInteractionSession,
                    reason: Int,
                ) {
                    capturedReason = reason
                    closeLatch.countDown()
                }
            },
        )

        val closed = closeLatch.await(SHORT_TIMEOUT_SECOND, TimeUnit.SECONDS)
        assertThat(closed).isTrue()
        assertThat(capturedReason).isEqualTo(AppInteractionSession.CLOSE_REASON_CALLER_INITIATED)
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @ApiTest(
        apis =
            [
                "android.app.AppInteractionSession#addLifecycleListener",
                "android.app.AppInteractionSession#removeLifecycleListener",
            ]
    )
    fun removeLifecycleListener_removeListener_doesNotThrow() = doBlocking {
        val session =
            manager.createSession(
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback({ it.run() }, {})
                    .setTargetPackages(listOf(TARGET_PKG_NAME))
                    .build()
            )
        val listener =
            object : AppInteractionSession.LifecycleListener {
                override fun onAppInteractionSessionClosed(
                    session: AppInteractionSession,
                    reason: Int,
                ) {}
            }
        // Attempt to remove a listener that was never registered
        session.removeLifecycleListener(listener)

        // Add and remove twice
        session.addLifecycleListener(context.mainExecutor, listener)
        session.removeLifecycleListener(listener)
        session.removeLifecycleListener(listener)
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @ApiTest(apis = ["android.app.AppInteractionManager#createSession"])
    fun createSession_timeout_sessionClosed() = doBlocking {
        try {
            val output =
                SystemUtil.runShellCommand(
                    "cmd app_interaction set-test-session-timeout --timeout 1000"
                )
            assertThat(output).contains("Set test session timeout to 1000")

            val closeLatch = CountDownLatch(1)
            val session =
                manager.createSession(
                    AppInteractionSession.CreateParams.Builder()
                        .setOnStartIntentSenderCallback({ it.run() }, {})
                        .setTargetPackages(listOf(TARGET_PKG_NAME))
                        .build()
                )
            var capturedReason = -1
            session.addLifecycleListener(
                context.mainExecutor,
                object : AppInteractionSession.LifecycleListener {
                    override fun onAppInteractionSessionClosed(
                        session: AppInteractionSession,
                        reason: Int,
                    ) {
                        capturedReason = reason
                        closeLatch.countDown()
                    }
                },
            )

            val closed = closeLatch.await(LONG_TIMEOUT_SECOND, TimeUnit.SECONDS)
            assertThat(closed).isTrue()
            assertThat(capturedReason).isEqualTo(AppInteractionSession.CLOSE_REASON_TIMEOUT)
        } finally {
            SystemUtil.runShellCommand("cmd app_interaction reset-test-session-timeout")
        }
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun updateSession_onUnsupportedFormFactory_success() = doBlocking {
        assumeTrue(AppInteractionTestUtils.isUnsupportedFormFactorForConsentUi(context))
        manager
            .createSession(
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback({ it.run() }, {})
                    .setTargetPackages(listOf(TARGET_PKG_NAME))
                    .build()
            )
            .use { session ->
                val updateParams =
                    AppInteractionSession.UpdateParams.Builder()
                        .setOnStartIntentSenderCallback({ it.run() }, {})
                        .setAdditionalTargetPackages(listOf(ADDITIONAL_TARGET_PKG_NAME))
                        .build()

                val result = session.update(updateParams)

                assertThat(result.exceptionOrNull()).isNull()
            }
    }

    @Test
    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @ApiTest(apis = ["android.app.AppInteractionSession#update"])
    fun updateSession_additionalTargetPackagesAlreadyAllowed_success() = doBlocking {
        manager.setAppInteractionFlags(
            ACCESS_FLAG_USER_GRANTED,
            context.packageName,
            ADDITIONAL_TARGET_PKG_NAME,
        )
        try {
            manager
                .createSession(
                    AppInteractionSession.CreateParams.Builder()
                        .setOnStartIntentSenderCallback({ it.run() }, {})
                        .setTargetPackages(listOf(TARGET_PKG_NAME))
                        .build()
                )
                .use { session ->
                    val updateParams =
                        AppInteractionSession.UpdateParams.Builder()
                            .setOnStartIntentSenderCallback({ it.run() }, {})
                            .setAdditionalTargetPackages(listOf(ADDITIONAL_TARGET_PKG_NAME))
                            .build()

                    val result = session.update(updateParams)

                    assertThat(result.exceptionOrNull()).isNull()
                }
        } finally {
            manager.setAppInteractionFlags(0, context.packageName, ADDITIONAL_TARGET_PKG_NAME)
        }
    }

    @Test
    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @ApiTest(apis = ["android.app.AppInteractionSession#update"])
    fun updateSession_additionalTargetPackagesIsSelf_success() = doBlocking {
        manager
            .createSession(
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback({ it.run() }, {})
                    .setTargetPackages(listOf(TARGET_PKG_NAME))
                    .build()
            )
            .use { session ->
                val updateParams =
                    AppInteractionSession.UpdateParams.Builder()
                        .setOnStartIntentSenderCallback({ it.run() }, {})
                        .setAdditionalTargetPackages(listOf(context.packageName))
                        .build()

                val result = session.update(updateParams)

                assertThat(result.exceptionOrNull()).isNull()
            }
    }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun updateSession_additionalTargetPackagesRequestable_receivesIntentSender() = doBlocking {
        manager
            .createSession(
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback({ it.run() }, {})
                    .setTargetPackages(listOf(TARGET_PKG_NAME))
                    .build()
            )
            .use { session ->
                val intentSenderLatch = CountDownLatch(1)
                var intentSender: IntentSender? = null
                val updateParams =
                    AppInteractionSession.UpdateParams.Builder()
                        .setOnStartIntentSenderCallback(
                            { it.run() },
                            { sender ->
                                intentSender = sender
                                intentSenderLatch.countDown()
                            },
                        )
                        .setAdditionalTargetPackages(listOf(ADDITIONAL_TARGET_PKG_NAME))
                        .build()

                session.update(
                    updateParams,
                    Runnable::run,
                    object : OutcomeReceiver<Void, AppInteractionException> {
                        override fun onResult(result: Void) {}

                        override fun onError(exception: AppInteractionException) {}
                    },
                )

                val intentSenderReceived =
                    intentSenderLatch.await(LONG_TIMEOUT_SECOND, TimeUnit.SECONDS)
                assertThat(intentSenderReceived).isTrue()
                assertThat(intentSender).isNotNull()
            }
    }

    @Test
    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @ApiTest(apis = ["android.app.AppInteractionSession#update"])
    fun updateSession_additionalTargetPackagesNotRequestable_returnsException() = doBlocking {
        manager.setAppInteractionFlags(
            ACCESS_FLAG_UNREQUESTABLE,
            context.packageName,
            ADDITIONAL_TARGET_PKG_NAME,
        )
        try {
            manager
                .createSession(
                    AppInteractionSession.CreateParams.Builder()
                        .setOnStartIntentSenderCallback({ it.run() }, {})
                        .setTargetPackages(listOf(TARGET_PKG_NAME))
                        .build()
                )
                .use { session ->
                    val updateParams =
                        AppInteractionSession.UpdateParams.Builder()
                            .setOnStartIntentSenderCallback({ it.run() }, {})
                            .setAdditionalTargetPackages(listOf(ADDITIONAL_TARGET_PKG_NAME))
                            .build()

                    val result = session.update(updateParams)

                    val error = result.exceptionOrNull()
                    assertThat(error).isInstanceOf(AppInteractionDeniedException::class.java)
                    assertThat((error as AppInteractionDeniedException).reason)
                        .isEqualTo(AppInteractionDeniedException.REASON_AUTO_DENIED)
                }
        } finally {
            manager.setAppInteractionFlags(0, context.packageName, ADDITIONAL_TARGET_PKG_NAME)
        }
    }

    @Test
    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @ApiTest(apis = ["android.app.AppInteractionSession#update"])
    fun updateSession_alreadyClosed_throwsException() = doBlocking {
        manager
            .createSession(
                AppInteractionSession.CreateParams.Builder()
                    .setOnStartIntentSenderCallback({ it.run() }, {})
                    .setTargetPackages(listOf(TARGET_PKG_NAME))
                    .build()
            )
            .use { session ->
                session.close()
                val updateParams =
                    AppInteractionSession.UpdateParams.Builder()
                        .setOnStartIntentSenderCallback({ it.run() }, {})
                        .setAdditionalTargetPackages(listOf(TARGET_PKG_NAME))
                        .build()

                val result = session.update(updateParams)

                assertThat(result.exceptionOrNull())
                    .isInstanceOf(AppInteractionException::class.java)
            }
    }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun createSession_allowThisTime_updatesWithoutDialogOnSecondRequest() = doBlocking {
        val intentSenderDeferred = CompletableDeferred<IntentSender>()

        val createParams =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback(
                    { it.run() },
                    { sender -> intentSenderDeferred.complete(sender) },
                )
                .setTargetPackages(listOf(ADDITIONAL_TARGET_PKG_NAME))
                .build()

        val sessionDeferred = async { manager.createSession(createParams) }

        val intentSender = withTimeout(LONG_TIMEOUT_SECOND * 1000) { intentSenderDeferred.await() }
        assertThat(intentSender).isNotNull()
        context.startIntentSender(
            intentSender,
            android.content.Intent().apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
            },
            0,
            0,
            0,
            null,
        )
        val allowThisTimeButton =
            UiAutomatorUtils2.waitFindObject(
                By.res("com.android.permissioncontroller:id/only_this_time_button"),
                UI_TIMEOUT_MS,
            )
        assertThat(allowThisTimeButton).isNotNull()
        allowThisTimeButton.click()
        val session = withTimeout(LONG_TIMEOUT_SECOND * 1000) { sessionDeferred.await() }

        session.use {
            val updateParams =
                AppInteractionSession.UpdateParams.Builder()
                    .setOnStartIntentSenderCallback(
                        { it.run() },
                        {
                            fail(
                                "Intent sender should not be triggered on" +
                                    " second request when allow this time is" +
                                    " selected"
                            )
                        },
                    )
                    .setAdditionalTargetPackages(listOf(ADDITIONAL_TARGET_PKG_NAME))
                    .build()

            val result = session.update(updateParams)
            assertThat(result.exceptionOrNull()).isNull()
        }
    }

    private suspend fun AppInteractionManager.createSession(
        params: AppInteractionSession.CreateParams
    ): AppInteractionSession {
        return suspendCancellableCoroutine { continuation ->
            createSession(params, context.mainExecutor, continuation.asOutcomeReceiver())
        }
    }

    private suspend fun AppInteractionSession.update(
        params: AppInteractionSession.UpdateParams
    ): Result<Unit> {
        return suspendCancellableCoroutine { continuation ->
            update(
                params,
                context.mainExecutor,
                object : OutcomeReceiver<Void?, AppInteractionException> {
                    override fun onResult(result: Void?) {
                        continuation.resume(Result.success(Unit))
                    }

                    override fun onError(exception: AppInteractionException) {
                        continuation.resume(Result.failure(exception))
                    }
                },
            )
        }
    }

    private fun AppInteractionManager.setAppInteractionFlags(
        flags: Int,
        agentPackageName: String,
        targetPackageName: String,
    ) {
        updateAccessFlags(agentPackageName, targetPackageName, ACCESS_FLAG_MASK_ALL, flags)
    }

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)

    private fun getCertificateDigest(context: Context, packageName: String): String {
        val packageInfo =
            context.packageManager.getPackageInfo(
                packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        val certificates =
            packageInfo.signingInfo?.signingCertificateHistory
                ?: throw IllegalStateException("Failed to get signing certificate history")
        val digest = MessageDigest.getInstance("SHA-256").digest(certificates.first().toByteArray())
        return HexFormat.of().withUpperCase().formatHex(digest)
    }

    private companion object {
        const val TARGET_PKG_NAME = "android.app.appfunctions.cts.helper"
        const val ADDITIONAL_TARGET_PKG_NAME = "android.app.appfunctions.cts.dynamic.schema"

        const val SHORT_TIMEOUT_SECOND = 2L
        const val LONG_TIMEOUT_SECOND = 5L
        const val UI_TIMEOUT_MS = 10000L
    }
}
