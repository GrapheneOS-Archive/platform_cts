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
import android.app.AppInteractionSession
import android.app.appfunctions.AppFunctionException
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.appfunctions.ExecuteAppFunctionResponse
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.CtsApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.LegacySchemaHelperApp
import android.app.appfunctions.testutils.AppFunctionUtils.TestAllowlistPackage
import android.app.appfunctions.testutils.AppFunctionUtils.runWithInteractionAllowlisted
import android.app.appfunctions.testutils.SetTemporaryCallerRule
import android.app.appsearch.GenericDocument
import android.content.Context
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.core.os.asOutcomeReceiver
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.google.common.truth.Truth.assertThat
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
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

    @Before
    fun setup() {
        manager = checkNotNull(context.getSystemService(AppFunctionManager::class.java))
    }

    @Test
    @EnsureDoesNotHavePermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_withoutPermission_throwsException() = doBlocking {
        createSession(listOf(LegacySchemaHelperApp.PACKAGE_NAME)).use { session ->
            val parameters =
                GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                    .setPropertyLong("a", 1)
                    .setPropertyLong("b", 2)
                    .build()
            val request =
                ExecuteAppFunctionRequest.Builder(
                        LegacySchemaHelperApp.PACKAGE_NAME,
                        LegacySchemaHelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                    )
                    .setParameters(parameters)
                    .build()

            val response = manager.executeAppFunction(session, request)

            assertThat(response.isSuccess).isFalse()
            assertThat(response.appFunctionException().errorCode)
                .isEqualTo(AppFunctionException.ERROR_DENIED)
        }
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_notAllowlisted_throwsException() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(TestAllowlistPackage("other.package")),
        ) {
            createSession(listOf(LegacySchemaHelperApp.PACKAGE_NAME)).use { session ->
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 1)
                        .setPropertyLong("b", 2)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                            LegacySchemaHelperApp.PACKAGE_NAME,
                            LegacySchemaHelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                        )
                        .setParameters(parameters)
                        .build()

                val response = manager.executeAppFunction(session, request)

                assertThat(response.isSuccess).isFalse()
                assertThat(response.appFunctionException().errorCode)
                    .isEqualTo(AppFunctionException.ERROR_DENIED)
            }
        }
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_allowlisted_success() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(LegacySchemaHelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
            createSession(listOf(LegacySchemaHelperApp.PACKAGE_NAME)).use { session ->
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 1)
                        .setPropertyLong("b", 2)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                            LegacySchemaHelperApp.PACKAGE_NAME,
                            LegacySchemaHelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                        )
                        .setParameters(parameters)
                        .build()

                val response = manager.executeAppFunction(session, request)

                assertThat(response.isSuccess).isTrue()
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

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS_SYSTEM)
    fun executeAppFunction_systemPermissionWithoutAllowlist_success() = doBlocking {
        runWithInteractionAllowlisted(
            agentPackage = CtsApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(TestAllowlistPackage("other.package")),
        ) {
            createSession(listOf(LegacySchemaHelperApp.PACKAGE_NAME)).use { session ->
                val parameters =
                    GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                        .setPropertyLong("a", 1)
                        .setPropertyLong("b", 2)
                        .build()
                val request =
                    ExecuteAppFunctionRequest.Builder(
                            LegacySchemaHelperApp.PACKAGE_NAME,
                            LegacySchemaHelperApp.FunctionNames.ADD_ASYNC.functionIdentifier,
                        )
                        .setParameters(parameters)
                        .build()

                val response = manager.executeAppFunction(session, request)

                  assertThat(response.isSuccess).isTrue()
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

    private suspend fun createSession(targetPackages: List<String>): AppInteractionSession {
        val appInteractionManager =
            checkNotNull(context.getSystemService(AppInteractionManager::class.java))
        val params =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback({ it.run() }, {})
                .setTargetPackages(targetPackages)
                .build()
        return suspendCancellableCoroutine { continuation ->
            appInteractionManager.createSession(
                params,
                Runnable::run,
                continuation.asOutcomeReceiver(),
            )
        }
    }

    private fun <T> Result<T>.appFunctionException(): AppFunctionException =
        exceptionOrNull() as AppFunctionException

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)

    private companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()
    }
}
