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
package android.app.appfunctions.cts.noqueryallpackages

import android.Manifest
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.AppFunctionMetadata
import android.app.appfunctions.AppFunctionSearchSpec
import android.app.appfunctions.flags.Flags
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.CtsNoQueryAllApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp
import android.app.appfunctions.testutils.AppFunctionUtils.installPackage
import android.app.appfunctions.testutils.AppFunctionUtils.searchAppFunctions
import android.app.appfunctions.testutils.AppFunctionUtils.uninstallPackage
import android.app.appfunctions.testutils.CtsTestUtil.runWithShellPermission
import android.content.Context
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.enterprise.annotations.EnsureHasNoDeviceOwner
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnPrimaryUser
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnSecondaryUser
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RequiresFlagsEnabled(Flags.FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS)
@RunWith(BedsteadJUnit4::class)
class SearchAppFunctionsNoQueryAllPackagesTest {
    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var manager: AppFunctionManager

    @Before
    fun setup() = doBlocking {
        val manager = context.getSystemService(AppFunctionManager::class.java)
        assumeNotNull(manager)
        this@SearchAppFunctionsNoQueryAllPackagesTest.manager = manager

        installPackage(
            DynamicSchemaHelperApp.ApkPaths.BASE_APP,
            DynamicSchemaHelperApp.PACKAGE_NAME,
            context,
            checkIndexation = true,
        )
    }

    @After
    fun cleanUp() = doBlocking {
        uninstallPackage(DynamicSchemaHelperApp.PACKAGE_NAME, context, checkIndexation = false)
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_searchAllWithExecuteAppFunctionPermission_shouldNotSeeInvisiblePackages() =
        doBlocking {
            val searchSpec = AppFunctionSearchSpec.Builder().build()

            val results: List<AppFunctionMetadata> = manager.searchAppFunctions(searchSpec)
            val functionsGroupByPackage = results.associateBy { it.packageMetadata.packageName }

            // Instead of asserting that package that is visible, we check
            // the one we know that is definitely not visible to prevent
            // the test fail due to other package being implicitly visible
            // such as system apps.
            assertThat(functionsGroupByPackage.keys)
                .doesNotContain(DynamicSchemaHelperApp.PACKAGE_NAME)
        }

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)

    private companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()
    }
}
