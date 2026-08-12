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
import android.app.appfunctions.ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE
import android.app.appfunctions.flags.Flags
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.CtsApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.MultiServicesHelperApp
import android.app.appfunctions.testutils.AppFunctionUtils.clearInteractionAllowlist
import android.app.appfunctions.testutils.AppFunctionUtils.executeAppFunction
import android.app.appfunctions.testutils.AppFunctionUtils.installPackage
import android.app.appfunctions.testutils.AppFunctionUtils.setInteractionAllowlist
import android.app.appfunctions.testutils.AppFunctionUtils.uninstallPackage
import android.app.appfunctions.testutils.ITestAppFunctionRegistrationService
import android.app.appfunctions.testutils.SetTemporaryCallerRule
import android.app.appsearch.GenericDocument
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.platform.test.annotations.RequiresFlagsEnabled
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.ServiceTestRule
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
class ExecuteAppFunctionSystemAccessTest {
    @get:Rule val setTemporaryCallerRule = SetTemporaryCallerRule()
    @get:Rule val serviceTestRule = ServiceTestRule()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var manager: AppFunctionManager

    @Before
    fun setup() = doBlocking {
        val manager = context.getSystemService(AppFunctionManager::class.java)
        assumeNotNull(manager)
        this@ExecuteAppFunctionSystemAccessTest.manager = manager
        if (Flags.enableAppFunctionPermissionV2()) {
            setInteractionAllowlist(
                CtsApp.TEST_ALLOWLIST_PACKAGE,
                listOf(
                    MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE,
                    android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.TEST_ALLOWLIST_PACKAGE
                ),
            )
        }
    }

    @After
    fun teardown() = doBlocking {
        uninstallPackage(MultiServicesHelperApp.PACKAGE_NAME, context, true)
        if (Flags.enableAppFunctionPermissionV2()) {
            clearInteractionAllowlist()
        }
    }

    private fun bindToRegistrationService(
        packageName: String
    ): ITestAppFunctionRegistrationService {
        val serviceIntent = Intent().apply {
            component = ComponentName(
                packageName,
                "android.app.appfunctions.testutils.TestAppFunctionRegistrationService",
            )
        }
        val binder: IBinder = serviceTestRule.bindService(serviceIntent)
        return ITestAppFunctionRegistrationService.Stub.asInterface(binder)
    }

    companion object {
        private fun doBlocking(block: suspend CoroutineScope.() -> Unit) =
            runBlocking(block = block)
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @RequiresFlagsEnabled(android.app.appfunctions.flags.Flags.FLAG_ENABLE_RESTRICTING_FUNCTION_CALLERS)
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    fun executeAppFunction_requiresSystemAccess_failsForNormalCaller() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )

        val parameters: GenericDocument =
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                .setPropertyLong("a", 1)
                .setPropertyLong("b", 2)
                .build()
        val request =
            ExecuteAppFunctionRequest.Builder(
                    MultiServicesHelperApp.PACKAGE_NAME,
                    MultiServicesHelperApp.Service1.FunctionNames.ADD_SYSTEM.functionIdentifier,
                )
                .setParameters(parameters)
                .build()

        val result = manager.executeAppFunction(request)
        assertThat(result.isFailure).isTrue()
        val exception = result.exceptionOrNull() as AppFunctionException
        assertThat(exception.errorCode).isEqualTo(AppFunctionException.ERROR_DENIED)
        assertThat(exception.message).contains("permission")
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        "android.permission.EXECUTE_APP_FUNCTIONS_SYSTEM"
    )
    @RequiresFlagsEnabled(android.app.appfunctions.flags.Flags.FLAG_ENABLE_RESTRICTING_FUNCTION_CALLERS)
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    fun executeAppFunction_requiresSystemAccess_succeedsForSystemCaller() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )

        val parameters: GenericDocument =
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                .setPropertyLong("a", 1)
                .setPropertyLong("b", 2)
                .build()
        val request =
            ExecuteAppFunctionRequest.Builder(
                    MultiServicesHelperApp.PACKAGE_NAME,
                    MultiServicesHelperApp.Service1.FunctionNames.ADD_SYSTEM.functionIdentifier,
                )
                .setParameters(parameters)
                .build()

        val response = manager.executeAppFunction(request)

        assertThat(response.isSuccess).isTrue()
        assertThat(response.getOrNull()!!.resultDocument.getPropertyLong(PROPERTY_RETURN_VALUE))
            .isEqualTo(3)
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @RequiresFlagsEnabled(
        android.app.appfunctions.flags.Flags.FLAG_ENABLE_RESTRICTING_FUNCTION_CALLERS,
        android.app.appfunctions.flags.Flags.FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    fun executeAppFunction_requiresSystemAccess_failsForNormalCaller_dynamic() = doBlocking {
        installPackage(
            android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.ApkPaths.BASE_APP,
            android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        val service = bindToRegistrationService(android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.PACKAGE_NAME)
        service.registerAppFunction("dynamicAddSystem")

        val parameters: GenericDocument =
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                .setPropertyString("prefix", "hello")
                .setPropertyString("suffix", "world")
                .build()
        val request =
            ExecuteAppFunctionRequest.Builder(
                    android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.PACKAGE_NAME,
                    "dynamicAddSystem",
                )
                .setParameters(parameters)
                .build()

        val result = manager.executeAppFunction(request)
        assertThat(result.isFailure).isTrue()
        val exception = result.exceptionOrNull() as AppFunctionException
        assertThat(exception.errorCode).isEqualTo(AppFunctionException.ERROR_DENIED)
        assertThat(exception.message).contains("permission")
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        "android.permission.EXECUTE_APP_FUNCTIONS_SYSTEM"
    )
    @RequiresFlagsEnabled(
        android.app.appfunctions.flags.Flags.FLAG_ENABLE_RESTRICTING_FUNCTION_CALLERS,
        android.app.appfunctions.flags.Flags.FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    fun executeAppFunction_requiresSystemAccess_succeedsForSystemCaller_dynamic() = doBlocking {
        installPackage(
            android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.ApkPaths.BASE_APP,
            android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        val service = bindToRegistrationService(android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.PACKAGE_NAME)
        service.registerAppFunction("dynamicAddSystem")

        val parameters: GenericDocument =
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                .setPropertyString("prefix", "hello")
                .setPropertyString("suffix", "world")
                .build()
        val request =
            ExecuteAppFunctionRequest.Builder(
                    android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp.PACKAGE_NAME,
                    "dynamicAddSystem",
                )
                .setParameters(parameters)
                .build()

        val response = manager.executeAppFunction(request)

        assertThat(response.isSuccess).isTrue()
        assertThat(response.getOrNull()!!.resultDocument.getPropertyString(PROPERTY_RETURN_VALUE))
            .isEqualTo("helloworld")
    }
}
