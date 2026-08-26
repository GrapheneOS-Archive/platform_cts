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

package android.app.appfunctions.cts

import android.Manifest
import android.app.AppInteractionException
import android.app.AppInteractionManager
import android.app.AppInteractionManager.ACCESS_FLAG_MASK_ALL
import android.app.AppInteractionManager.ACCESS_FLAG_UNREQUESTABLE
import android.app.AppInteractionManager.ACCESS_FLAG_USER_GRANTED
import android.app.AppInteractionSession
import android.app.appfunctions.AppFunctionException
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.appfunctions.ExecuteAppFunctionResponse
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.CtsUserControlApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.HelperApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.MultiServicesHelperApp
import android.app.appfunctions.testutils.AppFunctionUtils.executeAppFunction
import android.app.appfunctions.testutils.AppFunctionUtils.runWithInteractionAllowlisted
import android.app.appfunctions.testutils.CtsTestUtil
import android.app.appfunctions.testutils.SetTemporaryCallerRule
import android.app.appsearch.GenericDocument
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.core.os.asOutcomeReceiver
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.RequireNotAutomotive
import com.android.bedstead.harrier.annotations.RequireNotTv
import com.android.bedstead.harrier.annotations.RequireNotWatch
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.UiAutomatorUtils2
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppInteractionSessionExecutionTest {
    @get:Rule val setTemporaryCallerRule = SetTemporaryCallerRule()
    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var manager: AppFunctionManager
    private lateinit var appInteractionManager: AppInteractionManager

    @Before
    fun setup() {
        manager = checkNotNull(context.getSystemService(AppFunctionManager::class.java))
        appInteractionManager =
            checkNotNull(context.getSystemService(AppInteractionManager::class.java))
        appInteractionManager.setAppInteractionFlags(
            0,
            CtsUserControlApp.PACKAGE_NAME,
            HelperApp.PACKAGE_NAME,
        )
        appInteractionManager.setAppInteractionFlags(
            0,
            CtsUserControlApp.PACKAGE_NAME,
            DynamicSchemaHelperApp.PACKAGE_NAME,
        )
        appInteractionManager.setAppInteractionFlags(
            0,
            CtsUserControlApp.PACKAGE_NAME,
            MultiServicesHelperApp.PACKAGE_NAME,
        )
    }

    @Test
    @EnsureHasPermission(Manifest.permission.MANAGE_APP_INTERACTION_ACCESS)
    @EnsureDoesNotHavePermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeSelfAppFunctionWithSession_noConsentAndAllowlistRequired() = doBlocking {
        val parameters =
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                .setPropertyLong("a", 1)
                .setPropertyLong("b", 2)
                .build()
        val request =
            ExecuteAppFunctionRequest.Builder(
                    CtsUserControlApp.PACKAGE_NAME,
                    CtsUserControlApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                )
                .setParameters(parameters)
                .build()

        createSession(listOf(CtsUserControlApp.PACKAGE_NAME)).use { session ->
            val response = manager.executeAppFunction(session, request)

            assertThat(response.exceptionOrNull()).isNull()
            assertThat(
                    response
                        .getOrNull()!!
                        .resultDocument
                        .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                )
                .isEqualTo(3)
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_onUnsupportedFormFactory_shouldIgnoreUserConsentControl() = doBlocking {
        assumeTrue(CtsTestUtil.isUnsupportedFormFactorForConsentUi(context))
        createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
            val parameters =
                GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                    .setPropertyLong("a", 1)
                    .setPropertyLong("b", 2)
                    .build()
            val request =
                ExecuteAppFunctionRequest.Builder(
                        HelperApp.PACKAGE_NAME,
                        HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                    )
                    .setParameters(parameters)
                    .build()

            val response = manager.executeAppFunction(session, request)

            assertThat(response.exceptionOrNull()).isNull()
            assertThat(
                    response
                        .getOrNull()!!
                        .resultDocument
                        .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                )
                .isEqualTo(3)
        }
    }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_allowlistedAndUserConsent_success() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsUserControlApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsUserControlApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )
            try {
                createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                    val parameters =
                        GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                            .setPropertyLong("a", 1)
                            .setPropertyLong("b", 2)
                            .build()
                    val request =
                        ExecuteAppFunctionRequest.Builder(
                                HelperApp.PACKAGE_NAME,
                                HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                            )
                            .setParameters(parameters)
                            .build()

                    val response = manager.executeAppFunction(session, request)

                    assertThat(response.exceptionOrNull()).isNull()
                    assertThat(
                            response
                                .getOrNull()!!
                                .resultDocument
                                .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                        )
                        .isEqualTo(3)
                }
            } finally {
                appInteractionManager.setAppInteractionFlags(
                    0,
                    CtsUserControlApp.PACKAGE_NAME,
                    HelperApp.PACKAGE_NAME,
                )
            }
        }
    }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_allowlistedUserOriginallyAllowedAndThenDenied_fail() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsUserControlApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsUserControlApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )
            try {
                createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                    // After the session is created and got user consent, the user
                    // denied the access.
                    appInteractionManager.setAppInteractionFlags(
                        ACCESS_FLAG_UNREQUESTABLE,
                        CtsUserControlApp.PACKAGE_NAME,
                        HelperApp.PACKAGE_NAME,
                    )
                    val parameters =
                        GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                            .setPropertyLong("a", 1)
                            .setPropertyLong("b", 2)
                            .build()
                    val request =
                        ExecuteAppFunctionRequest.Builder(
                                HelperApp.PACKAGE_NAME,
                                HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                            )
                            .setParameters(parameters)
                            .build()

                    val response = manager.executeAppFunction(session, request)

                    assertThat(response.isSuccess).isFalse()
                    assertThat(response.appFunctionException().errorCode)
                        .isEqualTo(AppFunctionException.ERROR_DENIED)
                }
            } finally {
                appInteractionManager.setAppInteractionFlags(
                    0,
                    CtsUserControlApp.PACKAGE_NAME,
                    HelperApp.PACKAGE_NAME,
                )
            }
        }
    }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_allowThisTime_success() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsUserControlApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager
                .createSessionAndAllowThisTime(listOf(HelperApp.PACKAGE_NAME))
                .use { session ->
                    val parameters =
                        GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                            .setPropertyLong("a", 1)
                            .setPropertyLong("b", 2)
                            .build()
                    val request =
                        ExecuteAppFunctionRequest.Builder(
                                HelperApp.PACKAGE_NAME,
                                HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                            )
                            .setParameters(parameters)
                            .build()

                    val response = manager.executeAppFunction(session, request)

                    assertThat(response.exceptionOrNull()).isNull()
                    assertThat(
                            response
                                .getOrNull()!!
                                .resultDocument
                                .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                        )
                        .isEqualTo(3)
                }
        }
    }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_allowThisTimeOnlyApplyToCurrentSession() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsUserControlApp.TEST_ALLOWLIST_PACKAGE,
            appPackages =
                listOf(
                    HelperApp.TEST_ALLOWLIST_PACKAGE,
                    DynamicSchemaHelperApp.TEST_ALLOWLIST_PACKAGE,
                ),
        ) {
            val helperAppSession =
                appInteractionManager.createSessionAndAllowThisTime(listOf(HelperApp.PACKAGE_NAME))
            val dynamicSchemaHelperAppSession =
                appInteractionManager.createSessionAndAllowThisTime(
                    listOf(DynamicSchemaHelperApp.PACKAGE_NAME)
                )
            try {
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 1)
                        .setPropertyLong("b", 2)
                        .build()

                val request =
                    ExecuteAppFunctionRequest.Builder(
                            HelperApp.PACKAGE_NAME,
                            HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                        )
                        .setParameters(parameters)
                        .build()

                val response = manager.executeAppFunction(dynamicSchemaHelperAppSession, request)

                assertThat(response.exceptionOrNull()).isNotNull()
                assertThat(response.appFunctionException().errorCode)
                    .isEqualTo(AppFunctionException.ERROR_DENIED)
            } finally {
                helperAppSession.close()
                dynamicSchemaHelperAppSession.close()
            }
        }
    }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_updateSessionToAllowThisTime_success() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsUserControlApp.TEST_ALLOWLIST_PACKAGE,
            appPackages =
                listOf(
                    HelperApp.TEST_ALLOWLIST_PACKAGE,
                    DynamicSchemaHelperApp.TEST_ALLOWLIST_PACKAGE,
                ),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsUserControlApp.PACKAGE_NAME,
                DynamicSchemaHelperApp.PACKAGE_NAME,
            )
            try {
                createSession(listOf(DynamicSchemaHelperApp.PACKAGE_NAME)).use { session ->
                    session.updateSessionToAllowThisTime(listOf(HelperApp.PACKAGE_NAME))
                    val parameters =
                        GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                            .setPropertyLong("a", 1)
                            .setPropertyLong("b", 2)
                            .build()
                    val request =
                        ExecuteAppFunctionRequest.Builder(
                                HelperApp.PACKAGE_NAME,
                                HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                            )
                            .setParameters(parameters)
                            .build()

                    val response = manager.executeAppFunction(session, request)

                    assertThat(response.exceptionOrNull()).isNull()
                    assertThat(
                            response
                                .getOrNull()!!
                                .resultDocument
                                .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                        )
                        .isEqualTo(3)
                }
            } finally {
                appInteractionManager.setAppInteractionFlags(
                    0,
                    CtsUserControlApp.PACKAGE_NAME,
                    MultiServicesHelperApp.PACKAGE_NAME,
                )
            }
        }
    }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_updateSessionToAllowThisTimeOnlyApplyToCurrentSession() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsUserControlApp.TEST_ALLOWLIST_PACKAGE,
            appPackages =
                listOf(
                    HelperApp.TEST_ALLOWLIST_PACKAGE,
                    DynamicSchemaHelperApp.TEST_ALLOWLIST_PACKAGE,
                    MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE,
                ),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsUserControlApp.PACKAGE_NAME,
                DynamicSchemaHelperApp.PACKAGE_NAME,
            )
            val helperAppSession = createSession(listOf(DynamicSchemaHelperApp.PACKAGE_NAME))
            val multiServicesHelperAppSession =
                createSession(listOf(DynamicSchemaHelperApp.PACKAGE_NAME))
            try {
                helperAppSession.updateSessionToAllowThisTime(listOf(HelperApp.PACKAGE_NAME))
                multiServicesHelperAppSession.updateSessionToAllowThisTime(
                    listOf(MultiServicesHelperApp.PACKAGE_NAME)
                )
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 1)
                        .setPropertyLong("b", 2)
                        .build()

                val request =
                    ExecuteAppFunctionRequest.Builder(
                            HelperApp.PACKAGE_NAME,
                            HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                        )
                        .setParameters(parameters)
                        .build()

                val response = manager.executeAppFunction(multiServicesHelperAppSession, request)

                assertThat(response.exceptionOrNull()).isNotNull()
                assertThat(response.appFunctionException().errorCode)
                    .isEqualTo(AppFunctionException.ERROR_DENIED)
            } finally {
                appInteractionManager.setAppInteractionFlags(
                    0,
                    CtsUserControlApp.PACKAGE_NAME,
                    DynamicSchemaHelperApp.PACKAGE_NAME,
                )
                helperAppSession.close()
                multiServicesHelperAppSession.close()
            }
        }
    }

    private suspend fun AppInteractionManager.createSessionAndAllowThisTime(
        targetPackages: List<String>
    ): AppInteractionSession = coroutineScope {
        val intentSenderDeferred = CompletableDeferred<IntentSender>()
        val createParams =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback(
                    { it.run() },
                    { sender -> intentSenderDeferred.complete(sender) },
                )
                .setTargetPackages(targetPackages)
                .build()
        val sessionDeferred = async {
            this@createSessionAndAllowThisTime.createSession(createParams)
        }

        val intentSender = withTimeout(LONG_TIMEOUT_SECOND * 1000) { intentSenderDeferred.await() }
        assertThat(intentSender).isNotNull()
        context.startIntentSender(
            intentSender,
            Intent().apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK },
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
        withTimeout(LONG_TIMEOUT_SECOND * 1000) { sessionDeferred.await() }
    }

    private suspend fun AppInteractionSession.updateSessionToAllowThisTime(
        targetPackages: List<String>
    ) {
        val intentSenderDeferred = CompletableDeferred<IntentSender>()
        val updateParams =
            AppInteractionSession.UpdateParams.Builder()
                .setOnStartIntentSenderCallback(
                    { it.run() },
                    { sender -> intentSenderDeferred.complete(sender) },
                )
                .setAdditionalTargetPackages(targetPackages)
                .build()

        val updateLatch = CountDownLatch(1)
        update(
            updateParams,
            Runnable::run,
            object : OutcomeReceiver<Void?, AppInteractionException> {
                override fun onResult(result: Void?) {
                    updateLatch.countDown()
                }

                override fun onError(e: AppInteractionException) {}
            },
        )

        val intentSender = withTimeout(LONG_TIMEOUT_SECOND * 1000) { intentSenderDeferred.await() }
        assertThat(intentSender).isNotNull()
        context.startIntentSender(
            intentSender,
            Intent().apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK },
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
        updateLatch.await(LONG_TIMEOUT_SECOND, TimeUnit.SECONDS)
    }

    private suspend fun AppFunctionManager.executeAppFunction(
        appInteractionSession: AppInteractionSession,
        request: ExecuteAppFunctionRequest,
    ): Result<ExecuteAppFunctionResponse> {
        return suspendCancellableCoroutine { continuation ->
            val cancellationSignal = CancellationSignal()
            continuation.invokeOnCancellation { cancellationSignal.cancel() }
            executeAppFunction(
                appInteractionSession,
                request,
                Runnable::run,
                cancellationSignal,
                object : OutcomeReceiver<ExecuteAppFunctionResponse, AppFunctionException> {
                    override fun onResult(result: ExecuteAppFunctionResponse) {
                        continuation.resume(Result.success(result))
                    }

                    override fun onError(e: AppFunctionException) {
                        continuation.resume(Result.failure(e))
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

    private suspend fun AppInteractionManager.createSession(
        params: AppInteractionSession.CreateParams
    ): AppInteractionSession {
        return suspendCancellableCoroutine { continuation ->
            createSession(params, Runnable::run, continuation.asOutcomeReceiver())
        }
    }

    private suspend fun createSession(targetPackages: List<String>): AppInteractionSession {
        val appInteractionManager =
            checkNotNull(context.getSystemService(AppInteractionManager::class.java))
        val params =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback({ it.run() }, {})
                .setTargetPackages(targetPackages)
                .build()
        return appInteractionManager.createSession(params)
    }

    private fun <T> Result<T>.appFunctionException(): AppFunctionException =
        exceptionOrNull() as AppFunctionException

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)

    private companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()

        const val LONG_TIMEOUT_SECOND = 10L
        const val UI_TIMEOUT_MS = 5000L
    }
}
