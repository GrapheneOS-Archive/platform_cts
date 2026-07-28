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
import android.app.appfunctions.ExecuteAppFunctionResponse.PROPERTY_RETURN_VALUE
import android.app.appfunctions.flags.Flags
import android.permission.flags.Flags as PermissionFlags
import android.os.allowlist.AllowlistManager
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.CtsApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.MultiServicesHelperApp
import android.app.appfunctions.testutils.AppFunctionUtils.clearTemporaryCaller
import android.app.appfunctions.testutils.AppFunctionUtils.setInteractionAllowlistWithAgentMetadata
import android.app.appfunctions.testutils.AppFunctionUtils.setTemporaryCaller
import com.android.bedstead.harrier.DeviceState
import org.junit.ClassRule
import android.app.appfunctions.testutils.AppFunctionUtils.clearInteractionAllowlist
import android.app.appfunctions.testutils.AppFunctionUtils.executeAppFunction
import android.app.appfunctions.testutils.AppFunctionUtils.installPackage
import android.app.appfunctions.testutils.AppFunctionUtils.setInteractionAllowlist
import android.app.appfunctions.testutils.AppFunctionUtils.uninstallPackage
import android.app.appfunctions.testutils.CtsTestUtil.retryAssert
import android.app.appsearch.GenericDocument
import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
class ExecuteAppFunctionAllowlistV2Test {
    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var manager: AppFunctionManager

    @Before
    fun setup() = doBlocking {
        val manager = context.getSystemService(AppFunctionManager::class.java)
        assumeNotNull(manager)
        this@ExecuteAppFunctionAllowlistV2Test.manager = manager
        // Clean state before each test
        clearInteractionAllowlist()
        clearTemporaryCaller()
    }

    @After
    fun teardown() = doBlocking {
        uninstallPackage(MultiServicesHelperApp.PACKAGE_NAME, context, true)
        clearInteractionAllowlist()
        clearTemporaryCaller()
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    @RequiresFlagsEnabled(PermissionFlags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun execute_downloadedTypeMetadata_succeeds() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        setInteractionAllowlistWithAgentMetadata(
            CtsApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED to true,
            listOf(MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE),
        )

        val response = executeAddFunction()
        assertThat(response.resultDocument.getPropertyLong(PROPERTY_RETURN_VALUE))
            .isEqualTo(3)
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    @RequiresFlagsEnabled(PermissionFlags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun execute_requiredPreinstalledCaller_failsWhenCallerIsNotPreinstalled() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        setInteractionAllowlistWithAgentMetadata(
            CtsApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_PREINSTALLED to true,
            listOf(MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE),
        )

        val exception = assertFailsWith<AppFunctionException> {
            executeAddFunction()
        }
        assertThat(exception.errorCode).isEqualTo(AppFunctionException.ERROR_DENIED)
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    @RequiresFlagsEnabled(PermissionFlags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun execute_requiredPreinstalledCaller_succeedsWhenCallerIsPreinstalled() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        setInteractionAllowlistWithAgentMetadata(
            CtsApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_PREINSTALLED to true,
            listOf(MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE),
        )
        setTemporaryCaller(context.packageName)

        val response = executeAddFunction()
        assertThat(response.resultDocument.getPropertyLong(PROPERTY_RETURN_VALUE))
            .isEqualTo(3)
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    @RequiresFlagsEnabled(PermissionFlags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun execute_missingMetadataFallback_fails() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        setInteractionAllowlist(
            CtsApp.TEST_ALLOWLIST_PACKAGE,
            listOf(MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE),
        )

        val exception = assertFailsWith<AppFunctionException> {
            executeAddFunction()
        }
        assertThat(exception.errorCode).isEqualTo(AppFunctionException.ERROR_DENIED)
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    @RequiresFlagsEnabled(PermissionFlags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun execute_missingMetadataFallback_succeedsWithPreinstalledCaller() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        setInteractionAllowlist(
            CtsApp.TEST_ALLOWLIST_PACKAGE,
            listOf(MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE),
        )
        setTemporaryCaller(context.packageName)

        val response = executeAddFunction()
        assertThat(response.resultDocument.getPropertyLong(PROPERTY_RETURN_VALUE))
            .isEqualTo(3)
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    @RequiresFlagsEnabled(PermissionFlags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun execute_dynamicAllowlistUpdate_succeedsAfterAdding() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        // 1. Initially NOT allowlisted
        clearInteractionAllowlist()

        assertFailsWith<AppFunctionException> {
            executeAddFunction()
        }

        // 2. Add to allowlist with DOWNLOADED metadata (so non-privileged CTS app can execute)
        setInteractionAllowlistWithAgentMetadata(
            CtsApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED to true,
            listOf(MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE),
        )

        // 3. Execute again, should succeed now
        val response = executeAddFunction()
        assertThat(response.resultDocument.getPropertyLong(PROPERTY_RETURN_VALUE))
            .isEqualTo(3)
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    @RequiresFlagsEnabled(PermissionFlags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun execute_dynamicAllowlistUpdate_failsAfterRemoving() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        // 1. Initially allowlisted with DOWNLOADED metadata
        setInteractionAllowlistWithAgentMetadata(
            CtsApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED to true,
            listOf(MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE),
        )

        val response = executeAddFunction()

        // 2. Clear allowlist (remove agent)
        clearInteractionAllowlist()

        // 3. Execute again, should fail now
        val exception = assertFailsWith<AppFunctionException> {
            executeAddFunction()
        }
        assertThat(exception.errorCode).isEqualTo(AppFunctionException.ERROR_DENIED)
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#executeAppFunction"])
    @RequiresFlagsEnabled(PermissionFlags.FLAG_ALLOWLIST_V2_CHANGES_ENABLED)
    fun execute_dynamicMetadataUpdate_failsAfterFlippedToPreinstalled() = doBlocking {
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )
        // 1. Set metadata to DOWNLOADED (succeeds)
        setInteractionAllowlistWithAgentMetadata(
            CtsApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_DOWNLOADED to true,
            listOf(MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE),
        )

        val response = executeAddFunction()

        // 2. Flip metadata to PREINSTALLED (fails for non-privileged)
        setInteractionAllowlistWithAgentMetadata(
            CtsApp.TEST_ALLOWLIST_PACKAGE,
            AllowlistManager.METADATA_KEY_APP_FUNCTION_TYPE_PREINSTALLED to true,
            listOf(MultiServicesHelperApp.TEST_ALLOWLIST_PACKAGE),
        )

        val exception = assertFailsWith<AppFunctionException> {
            executeAddFunction()
        }
        assertThat(exception.errorCode).isEqualTo(AppFunctionException.ERROR_DENIED)
    }

    private suspend fun executeAddFunction(): ExecuteAppFunctionResponse {
        val parameters: GenericDocument =
            GenericDocument.Builder<GenericDocument.Builder<*>>("", "", "")
                .setPropertyLong("a", 1)
                .setPropertyLong("b", 2)
                .build()
        val request =
            ExecuteAppFunctionRequest.Builder(
                MultiServicesHelperApp.PACKAGE_NAME,
                MultiServicesHelperApp.Service1.FunctionNames.ADD.functionIdentifier,
            )
                .setParameters(parameters)
                .build()
        return manager.executeAppFunction(request).getOrThrow()
    }

    companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()
        private fun doBlocking(block: suspend CoroutineScope.() -> Unit) =
            runBlocking(block = block)
    }
}
