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
import android.app.appfunctions.AppFunctionException
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.appfunctions.ExecuteAppFunctionResponse
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.CtsUserControlApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.HelperApp
import android.app.appfunctions.testutils.AppFunctionUtils.executeAppFunction
import android.app.appfunctions.testutils.AppFunctionUtils.runWithInteractionAllowlisted
import android.app.appfunctions.testutils.CtsTestUtil
import android.app.appsearch.GenericDocument
import android.content.Context
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.annotations.RequireNotAutomotive
import com.android.bedstead.harrier.annotations.RequireNotTv
import com.android.bedstead.harrier.annotations.RequireNotWatch
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequiresFlagsEnabled(android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class ExecuteAppFunctionWithUserControlTest {
    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var manager: AppFunctionManager

    @Before
    fun setup() {
        manager = checkNotNull(context.getSystemService(AppFunctionManager::class.java))
    }

    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_onUnsupportedFormFactor_shouldIgnoreUserConsentControl() = doBlocking {
        assumeTrue(CtsTestUtil.isUnsupportedFormFactorForConsentUi(context))
        runWithInteractionAllowlisted(
            agentPackage = CtsUserControlApp.TEST_ALLOWLIST_PACKAGE,
            appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
        ) {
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

            val response = manager.executeAppFunction(request)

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
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun executeAppFunction_withExecuteAppFunctionsPermission_shouldRespectUserControl() =
        doBlocking {
            runWithInteractionAllowlisted(
                agentPackage = CtsUserControlApp.TEST_ALLOWLIST_PACKAGE,
                appPackages = listOf(HelperApp.TEST_ALLOWLIST_PACKAGE),
            ) {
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

                val response = manager.executeAppFunction(request)

                assertThat(response.isSuccess).isFalse()
                assertThat(response.appFunctionException().errorCode)
                    .isEqualTo(AppFunctionException.ERROR_DENIED)
            }
        }

    @RequireNotAutomotive(reason = "User consent UI is not supported on Automotive")
    @RequireNotTv(reason = "User consent UI is not supported on TV")
    @RequireNotWatch(reason = "User consent UI is not supported on Watch")
    @Test
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS_SYSTEM)
    fun executeAppFunction_withSystemPermission_shouldIgnoreUserControlAndAllowlist() = doBlocking {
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

        val response = manager.executeAppFunction(request)

        assertThat(response.exceptionOrNull()).isNull()
        assertThat(
                response
                    .getOrNull()!!
                    .resultDocument
                    .getPropertyLong(ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE)
            )
            .isEqualTo(3)
    }

    private fun <T> Result<T>.appFunctionException(): AppFunctionException =
        exceptionOrNull() as AppFunctionException

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)
}
