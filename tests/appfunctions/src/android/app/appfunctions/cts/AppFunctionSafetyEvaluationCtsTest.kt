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
import android.app.AppInteractionManager
import android.app.AppInteractionManager.ACCESS_FLAG_MASK_ALL
import android.app.AppInteractionManager.ACCESS_FLAG_USER_GRANTED
import android.app.AppInteractionSession
import android.app.appfunctions.AppFunctionException
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.appfunctions.ExecuteAppFunctionResponse
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.CtsApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.HelperApp
import android.app.appfunctions.testutils.AppFunctionUtils.executeAppFunction
import android.app.appfunctions.testutils.AppFunctionUtils.isSafetyEvaluatorEnabled
import android.app.appfunctions.testutils.AppFunctionUtils.resetTemporarySafetyEvaluatorService
import android.app.appfunctions.testutils.AppFunctionUtils.runWithInteractionAllowlisted
import android.app.appfunctions.testutils.AppFunctionUtils.setTemporarySafetyEvaluatorService
import android.app.appfunctions.testutils.DisabledSafetyEvaluatorService
import android.app.appfunctions.testutils.SetTemporaryCallerRule
import android.app.appfunctions.testutils.TestSafetyEvaluatorService
import android.app.appsearch.GenericDocument
import android.content.ComponentName
import android.content.Context
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.os.Process
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.core.os.asOutcomeReceiver
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.extensions.safetyevaluator.SafetyEvaluatorExtensions
import com.android.extensions.safetyevaluator.events.AppInteractionSessionCreateSafetyEvent
import com.android.extensions.safetyevaluator.events.ExecuteAppFunctionRequestSafetyEvent
import com.android.extensions.safetyevaluator.events.ExecuteAppFunctionResponseSafetyEvent
import com.google.common.truth.Truth.assertThat
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppFunctionSafetyEvaluationCtsTest {
    @get:Rule val setTemporaryCallerRule = SetTemporaryCallerRule()
    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var manager: AppFunctionManager
    private lateinit var appInteractionManager: AppInteractionManager
    private val userId: Int
        get() = Process.myUserHandle().identifier

    @Before
    fun setup() {
        assumeTrue(
            "SafetyEvaluator is not enabled on this device",
            isSafetyEvaluatorEnabled(context),
        )
        assumeTrue(
            "SafetyEvaluator version is not 1",
            SafetyEvaluatorExtensions.getVersion() == 1,
        )

        TestSafetyEvaluatorService.reset()
        manager = checkNotNull(context.getSystemService(AppFunctionManager::class.java))
        appInteractionManager =
            checkNotNull(context.getSystemService(AppInteractionManager::class.java))
        appInteractionManager.setAppInteractionFlags(
            0,
            CtsApp.PACKAGE_NAME,
            HelperApp.PACKAGE_NAME,
        )

        val componentName = ComponentName(
            context.packageName,
            TestSafetyEvaluatorService::class.java.name,
        ).flattenToString()

        setTemporarySafetyEvaluatorService(
            userId,
            componentName,
        )
    }

    @After
    fun tearDown() {
        if (!isSafetyEvaluatorEnabled(context) ||
            SafetyEvaluatorExtensions.getVersion() != 1
        ) {
            return
        }
        resetTemporarySafetyEvaluatorService(userId)
        appInteractionManager.setAppInteractionFlags(
            0,
            CtsApp.PACKAGE_NAME,
            HelperApp.PACKAGE_NAME,
        )
        TestSafetyEvaluatorService.reset()
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_allowedByEvaluator_succeeds() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )
            TestSafetyEvaluatorService.withExpectations {
                enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
                enqueueAllowedEvent<ExecuteAppFunctionRequestSafetyEvent>()
                enqueueAllowedEvent<ExecuteAppFunctionResponseSafetyEvent>()
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 1L)
                        .setPropertyLong("b", 2L)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                        HelperApp.PACKAGE_NAME,
                        HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                    )
                        .setParameters(parameters)
                        .build()

                createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                    val response = manager.executeAppFunction(request, session)

                    assertThat(response.exceptionOrNull()).isNull()
                    assertThat(
                        response
                            .getOrNull()!!
                            .resultDocument
                            .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                    ).isEqualTo(3L)
                }
            }
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_safetyEvents_containExpectedProperties() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )
            TestSafetyEvaluatorService.withExpectations {
                enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
                enqueueAllowedEvent<ExecuteAppFunctionRequestSafetyEvent> { event ->
                    assertThat(event.callingPackageName).isEqualTo(CtsApp.PACKAGE_NAME)
                    assertThat(event.executeAppFunctionRequest.targetPackageName)
                        .isEqualTo(HelperApp.PACKAGE_NAME)
                    assertThat(event.executeAppFunctionRequest.functionIdentifier)
                        .isEqualTo(HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier)
                }
                enqueueAllowedEvent<ExecuteAppFunctionResponseSafetyEvent> { event ->
                    assertThat(event.callingPackageName).isEqualTo(CtsApp.PACKAGE_NAME)
                    assertThat(event.targetPackageName).isEqualTo(HelperApp.PACKAGE_NAME)
                    assertThat(event.executeAppFunctionResponse.resultDocument).isNotNull()
                }
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 10L)
                        .setPropertyLong("b", 20L)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                        HelperApp.PACKAGE_NAME,
                        HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                    )
                        .setParameters(parameters)
                        .build()

                createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                    val response = manager.executeAppFunction(request, session)
                    assertThat(response.exceptionOrNull()).isNull()
                }
            }
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_requestDeniedByEvaluator_throwsDeniedException() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )
            TestSafetyEvaluatorService.withExpectations {
                enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
                enqueueDeniedEvent<ExecuteAppFunctionRequestSafetyEvent>()
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 1L)
                        .setPropertyLong("b", 1L)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                        HelperApp.PACKAGE_NAME,
                        HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                    )
                        .setParameters(parameters)
                        .build()

                createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                    val response = manager.executeAppFunction(request, session)

                    assertThat(response.exceptionOrNull()).isNotNull()
                    val exception = response.appFunctionException()
                    assertThat(exception.errorCode).isEqualTo(AppFunctionException.ERROR_DENIED)
                    assertThat(exception.errorCategory)
                        .isEqualTo(AppFunctionException.ERROR_CATEGORY_REQUEST_ERROR)
                }
            }
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_responseDeniedByEvaluator_throwsDeniedException() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )
            TestSafetyEvaluatorService.withExpectations {
                enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
                enqueueAllowedEvent<ExecuteAppFunctionRequestSafetyEvent>()
                enqueueDeniedEvent<ExecuteAppFunctionResponseSafetyEvent>()
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 1L)
                        .setPropertyLong("b", 2L)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                        HelperApp.PACKAGE_NAME,
                        HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                    )
                        .setParameters(parameters)
                        .build()

                createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                    val response = manager.executeAppFunction(request, session)

                    assertThat(response.exceptionOrNull()).isNotNull()
                    val exception = response.appFunctionException()
                    assertThat(exception.errorCode).isEqualTo(AppFunctionException.ERROR_DENIED)
                    assertThat(exception.errorCategory)
                        .isEqualTo(AppFunctionException.ERROR_CATEGORY_REQUEST_ERROR)
                }
            }
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_requestEvaluatorThrows_failsOpenAndSucceeds() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )
            TestSafetyEvaluatorService.withExpectations {
                enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
                enqueueFailedEvent<ExecuteAppFunctionRequestSafetyEvent>()
                enqueueAllowedEvent<ExecuteAppFunctionResponseSafetyEvent>()
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 10L)
                        .setPropertyLong("b", 20L)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                        HelperApp.PACKAGE_NAME,
                        HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                    )
                        .setParameters(parameters)
                        .build()

                createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                    val response = manager.executeAppFunction(request, session)

                    assertThat(response.exceptionOrNull()).isNull()
                    assertThat(
                        response
                            .getOrNull()!!
                            .resultDocument
                            .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                    ).isEqualTo(30L)
                }
            }
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_responseEvaluatorThrows_failsOpenAndSucceeds() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )
            TestSafetyEvaluatorService.withExpectations {
                enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
                enqueueAllowedEvent<ExecuteAppFunctionRequestSafetyEvent>()
                enqueueFailedEvent<ExecuteAppFunctionResponseSafetyEvent>()
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 10L)
                        .setPropertyLong("b", 20L)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                        HelperApp.PACKAGE_NAME,
                        HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                    )
                        .setParameters(parameters)
                        .build()

                createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                    val response = manager.executeAppFunction(request, session)

                    assertThat(response.exceptionOrNull()).isNull()
                    assertThat(
                        response
                            .getOrNull()!!
                            .resultDocument
                            .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                    ).isEqualTo(30L)
                }
            }
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_serviceMissing_failsOpenAndSucceeds() = doBlocking {
        val missingComponent = ComponentName(
            context.packageName,
            "${context.packageName}.NonExistentSafetyEvaluatorService",
        ).flattenToString()
        setTemporarySafetyEvaluatorService(userId, missingComponent)

        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )

            val parameters =
                GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                    .setPropertyLong("a", 10L)
                    .setPropertyLong("b", 20L)
                    .build()
            val request =
                ExecuteAppFunctionRequest.Builder(
                    HelperApp.PACKAGE_NAME,
                    HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                )
                    .setParameters(parameters)
                    .build()

            createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                val response = manager.executeAppFunction(request, session)

                assertThat(response.exceptionOrNull()).isNull()
                assertThat(
                    response
                        .getOrNull()!!
                        .resultDocument
                        .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                ).isEqualTo(30L)
            }
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_serviceDisabled_failsOpenAndSucceeds() = doBlocking {
        val disabledComponent = ComponentName(
            context.packageName,
            DisabledSafetyEvaluatorService::class.java.name,
        ).flattenToString()
        setTemporarySafetyEvaluatorService(userId, disabledComponent)

        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            appInteractionManager.setAppInteractionFlags(
                ACCESS_FLAG_USER_GRANTED,
                CtsApp.PACKAGE_NAME,
                HelperApp.PACKAGE_NAME,
            )

            val parameters =
                GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                    .setPropertyLong("a", 10L)
                    .setPropertyLong("b", 20L)
                    .build()
            val request =
                ExecuteAppFunctionRequest.Builder(
                    HelperApp.PACKAGE_NAME,
                    HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                )
                    .setParameters(parameters)
                    .build()

            createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                val response = manager.executeAppFunction(request, session)

                assertThat(response.exceptionOrNull()).isNull()
                assertThat(
                    response
                        .getOrNull()!!
                        .resultDocument
                        .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
                ).isEqualTo(30L)
            }
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_cancelledDuringRequestEvaluation_evaluatorReceivesCancellation() =
        doBlocking {
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
                appInteractionManager.setAppInteractionFlags(
                    ACCESS_FLAG_USER_GRANTED,
                    CtsApp.PACKAGE_NAME,
                    HelperApp.PACKAGE_NAME,
                )

                val evaluatorReached = CompletableDeferred<Unit>()
                val evaluatorCancelled = CompletableDeferred<Unit>()

                TestSafetyEvaluatorService.withExpectations {
                    enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
                    enqueue<ExecuteAppFunctionRequestSafetyEvent> { _, signal, _ ->
                        evaluatorReached.complete(Unit)
                        signal?.setOnCancelListener { evaluatorCancelled.complete(Unit) }
                    }

                    val request = createAddAsyncRequest()

                    createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                        val job = launch(Dispatchers.Default) {
                            manager.executeAppFunction(request, session)
                        }

                        // 1. Wait until the request has reached the evaluator
                        withTimeout(5000) {
                            evaluatorReached.await()
                        }

                        // 2. Cancel in-flight execution
                        job.cancel()

                        // 3. Immediately assert that the evaluator's CancellationSignal was notified
                        withTimeout(5000) {
                            evaluatorCancelled.await()
                        }
                    }
                }
            }
        }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.MANAGE_APP_INTERACTION_ACCESS,
    )
    fun executeAppFunction_cancelledDuringResponseEvaluation_evaluatorReceivesCancellation() =
        doBlocking {
            runWithInteractionAllowlisted(
                agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
                appInteractionManager.setAppInteractionFlags(
                    ACCESS_FLAG_USER_GRANTED,
                    CtsApp.PACKAGE_NAME,
                    HelperApp.PACKAGE_NAME,
                )

                val evaluatorReached = CompletableDeferred<Unit>()
                val evaluatorCancelled = CompletableDeferred<Unit>()

                TestSafetyEvaluatorService.withExpectations {
                    enqueueAllowedEvent<AppInteractionSessionCreateSafetyEvent>()
                    enqueueAllowedEvent<ExecuteAppFunctionRequestSafetyEvent>()
                    enqueue<ExecuteAppFunctionResponseSafetyEvent> { _, signal, _ ->
                        evaluatorReached.complete(Unit)
                        signal?.setOnCancelListener { evaluatorCancelled.complete(Unit) }
                    }

                    val request = createAddAsyncRequest()

                    createSession(listOf(HelperApp.PACKAGE_NAME)).use { session ->
                        val job = launch(Dispatchers.Default) {
                            manager.executeAppFunction(request, session)
                        }

                        // 1. Wait until response evaluation has reached the evaluator
                        withTimeout(5000) {
                            evaluatorReached.await()
                        }

                        // 2. Cancel in-flight execution during response evaluation
                        job.cancel()

                        // 3. Immediately assert that the evaluator's CancellationSignal was notified
                        withTimeout(5000) {
                            evaluatorCancelled.await()
                        }
                    }
                }
            }
        }

    private fun createAddAsyncRequest(a: Long = 10L, b: Long = 20L): ExecuteAppFunctionRequest {
        val parameters =
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                .setPropertyLong("a", a)
                .setPropertyLong("b", b)
                .build()
        return ExecuteAppFunctionRequest.Builder(
            HelperApp.PACKAGE_NAME,
            HelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
        )
            .setParameters(parameters)
            .build()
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
    }
}
