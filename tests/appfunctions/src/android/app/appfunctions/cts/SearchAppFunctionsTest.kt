/*
 * Copyright (C) 2025 The Android Open Source Project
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
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.AppFunctionMetadata
import android.app.appfunctions.AppFunctionName
import android.app.appfunctions.AppFunctionSchemaMetadata
import android.app.appfunctions.AppFunctionSearchSpec
import android.app.appfunctions.flags.Flags
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.CtsApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.DynamicSchemaHelperApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.LegacySchemaHelperApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.MultiServicesHelperApp
import android.app.appfunctions.testutils.AppFunctionMetadataTestHelper.UpdatableHelperApp
import android.app.appfunctions.testutils.AppFunctionUtils.assertAppFunctionMetadataEquals
import android.app.appfunctions.testutils.AppFunctionUtils.getAllRuntimeMetadataPackages
import android.app.appfunctions.testutils.AppFunctionUtils.getAllStaticMetadataPackages
import android.app.appfunctions.testutils.AppFunctionUtils.installExistingPackageAsUser
import android.app.appfunctions.testutils.AppFunctionUtils.installPackage
import android.app.appfunctions.testutils.AppFunctionUtils.searchAppFunctions
import android.app.appfunctions.testutils.AppFunctionUtils.uninstallPackage
import android.app.appfunctions.testutils.AppFunctionUtils.uninstallPackageAsUser
import android.app.appfunctions.testutils.CtsTestUtil.retryAssert
import android.app.appfunctions.testutils.CtsTestUtil.runWithShellPermission
import android.app.appfunctions.testutils.TestAppFunctionServiceLifecycleReceiver
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.flagging.AconfigPackage
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.ServiceTestRule
import com.android.bedstead.enterprise.annotations.EnsureHasNoDeviceOwner
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnPrimaryUser
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnSecondaryUser
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.multiuser.additionalUser
import com.android.bedstead.multiuser.annotations.EnsureHasAdditionalUser
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.utils.ShellCommand
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.ApiTest
import com.android.xts.root.annotations.RequireRootInstrumentation
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RequiresFlagsEnabled(Flags.FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS)
@RunWith(BedsteadJUnit4::class)
class SearchAppFunctionsTest {
    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @get:Rule val serviceTestRule = ServiceTestRule()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var manager: AppFunctionManager

    @Before
    fun setup() = doBlocking {
        setTestPageSize(2)

        uninstallPackage(UpdatableHelperApp.PACKAGE_NAME, context, checkIndexation = true)

        TestAppFunctionServiceLifecycleReceiver.reset()
        val manager = context.getSystemService(AppFunctionManager::class.java)
        assumeNotNull(manager)
        this@SearchAppFunctionsTest.manager = manager

        // Doing containsAtLeast instead of containsExactly here in case there are preloaded
        // apps having app functions.
        assertThat(getAllStaticMetadataPackages())
            .containsAtLeast(CtsApp.PACKAGE_NAME, DynamicSchemaHelperApp.PACKAGE_NAME)
        // required permission because runtime metadata is only visible to owner package
        runWithShellPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS) {
            assertThat(getAllRuntimeMetadataPackages())
                .containsAtLeast(CtsApp.PACKAGE_NAME, DynamicSchemaHelperApp.PACKAGE_NAME)
        }
    }

    @After
    fun reset() {
        resetTestPageSize()
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureDoesNotHavePermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.DISCOVER_APP_FUNCTIONS,
    )
    @RequireRootInstrumentation(
        "Require to remove QUERY_ALL_PACKAGES permission that is granted by default when" +
            "using Bedstead"
    )
    fun searchAppFunctions_withoutAnyPermission_shouldOnlySeeSelfFunctions() = doBlocking {
        installPackage(
            UpdatableHelperApp.ApkPaths.BASE_APP,
            UpdatableHelperApp.PACKAGE_NAME,
            context,
            checkIndexation = true,
        )
        try {
            val searchSpec = AppFunctionSearchSpec.Builder().build()

            val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
                manager.searchAppFunctions(searchSpec).associateBy { it.name }

            assertThat(resultAppFunctionsByName.keys)
                .containsExactlyElementsIn(CtsApp.FunctionNames.ALL_FUNCTIONS)
        } finally {
            uninstallPackage(UpdatableHelperApp.PACKAGE_NAME, context, checkIndexation = true)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureDoesNotHavePermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.DISCOVER_APP_FUNCTIONS,
    )
    @EnsureHasPermission(Manifest.permission.QUERY_ALL_PACKAGES)
    @RequireRootInstrumentation(
        "Require to remove QUERY_ALL_PACKAGES permission that is granted by default " +
            "when using Bedstead"
    )
    fun searchAppFunctions_withoutExecuteAppFunctionPermission_shouldOnlySeeSelfFunctions() =
        doBlocking {
            installPackage(
                UpdatableHelperApp.ApkPaths.BASE_APP,
                UpdatableHelperApp.PACKAGE_NAME,
                context,
                checkIndexation = true,
            )
            try {
                val searchSpec = AppFunctionSearchSpec.Builder().build()

                val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
                    manager.searchAppFunctions(searchSpec).associateBy { it.name }

                assertThat(resultAppFunctionsByName.keys)
                    .containsExactlyElementsIn(CtsApp.FunctionNames.ALL_FUNCTIONS)
            } finally {
                uninstallPackage(UpdatableHelperApp.PACKAGE_NAME, context, checkIndexation = true)
            }
        }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureDoesNotHavePermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.DISCOVER_APP_FUNCTIONS,
    )
    @RequireRootInstrumentation(
        "Require to remove QUERY_ALL_PACKAGES permission that is granted by default " +
            "when using Bedstead"
    )
    fun searchAppFunctions_noPermissions_shouldReturnEmpty_whenTargetOtherPackages() = doBlocking {
        installPackage(
            UpdatableHelperApp.ApkPaths.BASE_APP,
            UpdatableHelperApp.PACKAGE_NAME,
            context,
            checkIndexation = true,
        )
        try {
            val searchSpec =
                AppFunctionSearchSpec.Builder()
                    .setPackageNames(setOf(DynamicSchemaHelperApp.PACKAGE_NAME))
                    .build()

            val resultAppFunctions = manager.searchAppFunctions(searchSpec)

            assertThat(resultAppFunctions).isEmpty()
        } finally {
            uninstallPackage(UpdatableHelperApp.PACKAGE_NAME, context, checkIndexation = true)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureDoesNotHavePermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.DISCOVER_APP_FUNCTIONS,
    )
    @RequireRootInstrumentation(
        "Require to remove QUERY_ALL_PACKAGES permission that is granted by default " +
            "when using Bedstead"
    )
    fun searchAppFunctions_noPermissions_shouldReturnEmpty_whenTargetOtherPackagesFunctions() =
        doBlocking {
            installPackage(
                UpdatableHelperApp.ApkPaths.BASE_APP,
                UpdatableHelperApp.PACKAGE_NAME,
                context,
                checkIndexation = true,
            )
            try {
                val searchSpec =
                    AppFunctionSearchSpec.Builder()
                        .setFunctionNames(
                            setOf(DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT)
                        )
                        .build()

                val resultAppFunctions = manager.searchAppFunctions(searchSpec)

                assertThat(resultAppFunctions).isEmpty()
            } finally {
                uninstallPackage(UpdatableHelperApp.PACKAGE_NAME, context, checkIndexation = true)
            }
        }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @EnsureDoesNotHavePermission(Manifest.permission.QUERY_ALL_PACKAGES)
    @RequireRootInstrumentation(
        "Require to remove QUERY_ALL_PACKAGES permission that is granted by default " +
            "when using Bedstead"
    )
    fun searchAppFunctions_searchAllWithExecuteAppFunctionPermission_shouldSeeAllVisiblePackages() =
        doBlocking {
            installPackage(
                UpdatableHelperApp.ApkPaths.BASE_APP,
                UpdatableHelperApp.PACKAGE_NAME,
                context,
                checkIndexation = true,
            )
            try {
                val searchSpec = AppFunctionSearchSpec.Builder().build()

                val results: List<AppFunctionMetadata> = manager.searchAppFunctions(searchSpec)
                val functionsGroupByPackage = results.associateBy { it.packageMetadata.packageName }

                assertThat(functionsGroupByPackage.keys).containsAnyIn(getVisiblePackages())
            } finally {
                uninstallPackage(UpdatableHelperApp.PACKAGE_NAME, context, checkIndexation = true)
            }
        }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.QUERY_ALL_PACKAGES,
    )
    fun searchAppFunctions_searchAllWithAllPermission_shouldSeeAllPackages() = doBlocking {
        installPackage(
            UpdatableHelperApp.ApkPaths.BASE_APP,
            UpdatableHelperApp.PACKAGE_NAME,
            context,
            checkIndexation = true,
        )
        try {
            val searchSpec = AppFunctionSearchSpec.Builder().build()

            val results: List<AppFunctionMetadata> = manager.searchAppFunctions(searchSpec)
            val functionsGroupByPackage = results.groupBy { it.packageMetadata.packageName }

            assertThat(functionsGroupByPackage.keys).containsAnyIn(getVisiblePackages())
            assertThat(
                    functionsGroupByPackage[LegacySchemaHelperApp.PACKAGE_NAME]!!.map { it.name }
                )
                .containsExactlyElementsIn(LegacySchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
            assertThat(
                    functionsGroupByPackage[DynamicSchemaHelperApp.PACKAGE_NAME]!!.map { it.name }
                )
                .containsExactlyElementsIn(DynamicSchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
        } finally {
            uninstallPackage(UpdatableHelperApp.PACKAGE_NAME, context, checkIndexation = true)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.QUERY_ALL_PACKAGES,
    )
    fun searchAppFunctions_appLevelAppFunctionsWithV1Xml_shouldSeeAllPlatformFields() = doBlocking {
        installPackage(
            LegacySchemaHelperApp.APK_PATH,
            LegacySchemaHelperApp.PACKAGE_NAME,
            context,
            checkIndexation = true,
        )

        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setPackageNames(setOf(LegacySchemaHelperApp.PACKAGE_NAME))
                .build()
        val results: List<AppFunctionMetadata> = manager.searchAppFunctions(searchSpec)

        assertThat(results.map { it.name })
            .containsExactlyElementsIn(LegacySchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
        assertThat(
                results
                    .single {
                        it.name ==
                            LegacySchemaHelperApp.FunctionNames.CONTEXT_CONCAT_STRINGS_FUNCTION
                    }
                    .getScope()
            )
            .isEqualTo(AppFunctionMetadata.SCOPE_ACTIVITY)
        assertThat(
                results
                    .single {
                        it.name ==
                            LegacySchemaHelperApp.FunctionNames.CONTEXT_CONCAT_STRINGS_FUNCTION
                    }
                    .getMetadataDocument()
                    .getPropertyBoolean(AppFunctionMetadata.PROPERTY_ENABLED_BY_DEFAULT)
            )
            .isFalse()
    }

    @Test
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.QUERY_ALL_PACKAGES,
    )
    fun searchAppFunctions_searchByScopeWithSingleScope_seeFilteredResult() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setScopes(setOf(AppFunctionMetadata.SCOPE_GLOBAL))
                .build()

        val results: List<AppFunctionMetadata> = manager.searchAppFunctions(searchSpec)
        val functionsGroupByPackage = results.groupBy { it.packageMetadata.packageName }

        assertThat(functionsGroupByPackage[DynamicSchemaHelperApp.PACKAGE_NAME]!!.map { it.name })
            .containsExactlyElementsIn(DynamicSchemaHelperApp.FunctionNames.ALL_GLOBAL_FUNCTIONS)
    }

    @Test
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.QUERY_ALL_PACKAGES,
    )
    fun searchAppFunctions_searchByScopeWithTwoScopes_seeFilteredResult() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setScopes(
                    setOf(AppFunctionMetadata.SCOPE_GLOBAL, AppFunctionMetadata.SCOPE_ACTIVITY)
                )
                .build()

        val results: List<AppFunctionMetadata> = manager.searchAppFunctions(searchSpec)
        val functionsGroupByPackage = results.groupBy { it.packageMetadata.packageName }

        assertThat(functionsGroupByPackage[DynamicSchemaHelperApp.PACKAGE_NAME]!!.map { it.name })
            .containsExactlyElementsIn(DynamicSchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(
        Manifest.permission.DISCOVER_APP_FUNCTIONS,
        Manifest.permission.QUERY_ALL_PACKAGES,
    )
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTION_PERMISSION_V2)
    fun searchAppFunctions_hasQueryAllAndReadAppFunctionMetadataPermission_shouldSeeAllPackages() =
        doBlocking {
            installPackage(
                UpdatableHelperApp.ApkPaths.BASE_APP,
                UpdatableHelperApp.PACKAGE_NAME,
                context,
                checkIndexation = true,
            )
            try {
                val searchSpec = AppFunctionSearchSpec.Builder().build()

                val results: List<AppFunctionMetadata> = manager.searchAppFunctions(searchSpec)
                val functionsGroupByPackage = results.groupBy { it.packageMetadata.packageName }

                assertThat(functionsGroupByPackage.keys).containsAnyIn(getVisiblePackages())
                assertThat(
                        functionsGroupByPackage[LegacySchemaHelperApp.PACKAGE_NAME]!!.map {
                            it.name
                        }
                    )
                    .containsExactlyElementsIn(LegacySchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
                assertThat(
                        functionsGroupByPackage[DynamicSchemaHelperApp.PACKAGE_NAME]!!.map {
                            it.name
                        }
                    )
                    .containsExactlyElementsIn(DynamicSchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
            } finally {
                uninstallPackage(UpdatableHelperApp.PACKAGE_NAME, context, checkIndexation = true)
            }
        }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS_SYSTEM,
        Manifest.permission.QUERY_ALL_PACKAGES,
    )
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTION_PERMISSION_V2)
    fun searchAppFunctions_hasQueryAllAndExecuteSystemPermission_shouldSeeAllPackages() =
        doBlocking {
            installPackage(
                UpdatableHelperApp.ApkPaths.BASE_APP,
                UpdatableHelperApp.PACKAGE_NAME,
                context,
                checkIndexation = true,
            )
            try {
                val searchSpec = AppFunctionSearchSpec.Builder().build()

                val results: List<AppFunctionMetadata> = manager.searchAppFunctions(searchSpec)
                val functionsGroupByPackage = results.groupBy { it.packageMetadata.packageName }

                assertThat(functionsGroupByPackage.keys).containsAnyIn(getVisiblePackages())
                assertThat(
                        functionsGroupByPackage[LegacySchemaHelperApp.PACKAGE_NAME]?.map { it.name }
                    )
                    .containsExactlyElementsIn(LegacySchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
                assertThat(
                        functionsGroupByPackage[DynamicSchemaHelperApp.PACKAGE_NAME]?.map {
                            it.name
                        }
                    )
                    .containsExactlyElementsIn(DynamicSchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
            } finally {
                uninstallPackage(UpdatableHelperApp.PACKAGE_NAME, context, checkIndexation = true)
            }
        }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    fun searchAppFunctionsFromLegacySchema_shouldSucceedWithPermission() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setPackageNames(setOf(LegacySchemaHelperApp.PACKAGE_NAME))
                .build()

        val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
            manager.searchAppFunctions(searchSpec).associateBy { it.name }

        assertThat(resultAppFunctionsByName.keys)
            .containsExactlyElementsIn(LegacySchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
    )
    fun searchAppFunctionsFromLegacySchema_shouldReturnCorrectMetadata() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setPackageNames(setOf(LegacySchemaHelperApp.PACKAGE_NAME))
                .setFunctionNames(
                    setOf(
                        LegacySchemaHelperApp.FunctionNames.ADD_ENABLED_BY_DEFAULT,
                        LegacySchemaHelperApp.FunctionNames.ADD_DISABLED_BY_DEFAULT,
                    )
                )
                .build()

        val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
            manager.searchAppFunctions(searchSpec).associateBy { it.name }

        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[LegacySchemaHelperApp.FunctionNames.ADD_ENABLED_BY_DEFAULT]!!,
            LegacySchemaHelperApp.FunctionMetadata.ADD_ENABLED_BY_DEFAULT,
        )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[LegacySchemaHelperApp.FunctionNames.ADD_DISABLED_BY_DEFAULT]!!,
            LegacySchemaHelperApp.FunctionMetadata.ADD_DISABLED_BY_DEFAULT,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_withCustomProperties_setsAllProperties() = doBlocking {
        val schemaMetadata = AppFunctionSchemaMetadata("myUtils", "testSchema", 1)
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setPackageNames(setOf(DynamicSchemaHelperApp.PACKAGE_NAME))
                .setFunctionNames(setOf(DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT))
                .setSchemaCategory(schemaMetadata.category)
                .setSchemaName(schemaMetadata.name)
                .setMinSchemaVersion(schemaMetadata.version)
                .build()

        val resultList = manager.searchAppFunctions(searchSpec)

        assertThat(resultList).hasSize(1)
        val resultMetadata = resultList[0]
        assertAppFunctionMetadataEquals(
            resultMetadata,
            DynamicSchemaHelperApp.FunctionMetadata.ENABLED_BY_DEFAULT,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_functionNamesStricterThanPackages_noSchema_succeeds() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setPackageNames(setOf(CtsApp.PACKAGE_NAME, DynamicSchemaHelperApp.PACKAGE_NAME))
                .setFunctionNames(
                    setOf(
                        DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT,
                        DynamicSchemaHelperApp.FunctionNames.DISABLED_BY_DEFAULT,
                    )
                )
                .build()

        val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
            manager.searchAppFunctions(searchSpec).associateBy { it.name }

        assertThat(resultAppFunctionsByName.keys)
            .containsExactly(
                DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT,
                DynamicSchemaHelperApp.FunctionNames.DISABLED_BY_DEFAULT,
            )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.DISABLED_BY_DEFAULT]!!,
            DynamicSchemaHelperApp.FunctionMetadata.DISABLED_BY_DEFAULT_NO_SCHEMA,
        )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT]!!,
            DynamicSchemaHelperApp.FunctionMetadata.ENABLED_BY_DEFAULT,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_packagesStricterThanFunctionNames_noSchema_succeeds() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setPackageNames(setOf(CtsApp.PACKAGE_NAME))
                .setFunctionNames(
                    setOf(
                        CtsApp.FunctionNames.ADD,
                        DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT,
                    )
                )
                .build()

        val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
            manager.searchAppFunctions(searchSpec).associateBy { it.name }

        assertThat(resultAppFunctionsByName.keys).containsExactly(CtsApp.FunctionNames.ADD)
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[CtsApp.FunctionNames.ADD]!!,
            CtsApp.FunctionMetadata.ENABLED_BY_DEFAULT,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_disjointFunctionNamesAndPackageNames_noResult() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setPackageNames(setOf(CtsApp.PACKAGE_NAME))
                .setFunctionNames(
                    // Both functions belongs to a different package
                    setOf(
                        DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT,
                        DynamicSchemaHelperApp.FunctionNames.DISABLED_BY_DEFAULT,
                    )
                )
                .build()

        val result = manager.searchAppFunctions(searchSpec)

        assertThat(result).isEmpty()
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_schemaNameOnly_succeeds() = doBlocking {
        val searchSpec = AppFunctionSearchSpec.Builder().setSchemaName("testSchema").build()

        val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
            manager.searchAppFunctions(searchSpec).associateBy { it.name }

        assertThat(resultAppFunctionsByName.keys)
            .containsExactly(
                DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT,
                DynamicSchemaHelperApp.FunctionNames.HIGH_SCHEMA_VERSION,
            )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.HIGH_SCHEMA_VERSION]!!,
            DynamicSchemaHelperApp.FunctionMetadata.HIGH_SCHEMA_VERSION,
        )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT]!!,
            DynamicSchemaHelperApp.FunctionMetadata.ENABLED_BY_DEFAULT,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_schemaCategoryOnly_succeeds() = doBlocking {
        val searchSpec = AppFunctionSearchSpec.Builder().setSchemaCategory("myUtils").build()

        val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
            manager.searchAppFunctions(searchSpec).associateBy { it.name }

        assertThat(resultAppFunctionsByName.keys)
            .containsExactly(
                DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT,
                DynamicSchemaHelperApp.FunctionNames.HIGH_SCHEMA_VERSION,
            )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.HIGH_SCHEMA_VERSION]!!,
            DynamicSchemaHelperApp.FunctionMetadata.HIGH_SCHEMA_VERSION,
        )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT]!!,
            DynamicSchemaHelperApp.FunctionMetadata.ENABLED_BY_DEFAULT,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_highMinSchemaVersion_filtersLowerVersions() = doBlocking {
        val searchSpec = AppFunctionSearchSpec.Builder().setMinSchemaVersion(5).build()

        val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
            manager.searchAppFunctions(searchSpec).associateBy { it.name }

        assertThat(resultAppFunctionsByName.keys)
            .containsExactly(DynamicSchemaHelperApp.FunctionNames.HIGH_SCHEMA_VERSION)
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.HIGH_SCHEMA_VERSION]!!,
            DynamicSchemaHelperApp.FunctionMetadata.HIGH_SCHEMA_VERSION,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_packageNamesSpecified_noFunctionNames_succeeds() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setPackageNames(setOf(DynamicSchemaHelperApp.PACKAGE_NAME))
                .build()

        val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
            manager.searchAppFunctions(searchSpec).associateBy { it.name }

        assertThat(resultAppFunctionsByName.keys)
            .containsExactlyElementsIn(DynamicSchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.DISABLED_BY_DEFAULT]!!,
            DynamicSchemaHelperApp.FunctionMetadata.DISABLED_BY_DEFAULT_NO_SCHEMA,
        )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT]!!,
            DynamicSchemaHelperApp.FunctionMetadata.ENABLED_BY_DEFAULT,
        )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.HIGH_SCHEMA_VERSION]!!,
            DynamicSchemaHelperApp.FunctionMetadata.HIGH_SCHEMA_VERSION,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_functionNamesSpecified_noPackageNames_success() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setFunctionNames(
                    setOf(
                        DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT,
                        CtsApp.FunctionNames.ADD,
                    )
                )
                .build()

        val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
            manager.searchAppFunctions(searchSpec).associateBy { it.name }

        assertThat(resultAppFunctionsByName.keys)
            .containsExactly(
                DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT,
                CtsApp.FunctionNames.ADD,
            )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[CtsApp.FunctionNames.ADD]!!,
            CtsApp.FunctionMetadata.ENABLED_BY_DEFAULT,
        )
        assertAppFunctionMetadataEquals(
            resultAppFunctionsByName[DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT]!!,
            DynamicSchemaHelperApp.FunctionMetadata.ENABLED_BY_DEFAULT,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @IncludeRunOnSecondaryUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    fun searchAppFunctions_functionNotExist_returnsEmptyList() = doBlocking {
        val searchSpec =
            AppFunctionSearchSpec.Builder()
                .setPackageNames(setOf("fake.package"))
                .setFunctionNames(setOf(AppFunctionName("fake.package", "notExist")))
                .build()

        assertThat(manager.searchAppFunctions(searchSpec)).isEmpty()
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @EnsureHasAdditionalUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    @EnsureHasPermission(
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.INTERACT_ACROSS_USERS_FULL,
    )
    fun searchAppFunctions_crossUser_shouldOnlySeePackageInThatUser() = doBlocking {
        val secondaryUser = sDeviceState.additionalUser()
        assumeTrue(
            "Test requires an additional user different from the primary user.",
            secondaryUser != TestApis.users().instrumented(),
        )
        uninstallPackageAsUser(LegacySchemaHelperApp.PACKAGE_NAME, secondaryUser)
        installExistingPackageAsUser(CtsApp.PACKAGE_NAME, secondaryUser)
        installExistingPackageAsUser(DynamicSchemaHelperApp.PACKAGE_NAME, secondaryUser)
        retryAssert {
            assertThat(
                    context
                        .createContextAsUser(secondaryUser.userHandle(), 0)
                        .packageManager
                        .getInstalledPackages(0)
                        .map { it.packageName }
                )
                .doesNotContain(LegacySchemaHelperApp.PACKAGE_NAME)
            assertThat(
                    getAllStaticMetadataPackages(
                        context.createContextAsUser(secondaryUser.userHandle(), 0)
                    )
                )
                .contains(DynamicSchemaHelperApp.PACKAGE_NAME)
            assertThat(
                    getAllRuntimeMetadataPackages(
                        context.createContextAsUser(secondaryUser.userHandle(), 0)
                    )
                )
                .contains(DynamicSchemaHelperApp.PACKAGE_NAME)
        }
        manager =
            context
                .createContextAsUser(secondaryUser.userHandle(), 0)
                .getSystemService(AppFunctionManager::class.java)

        val result: Map<AppFunctionName, AppFunctionMetadata> =
            manager
                .searchAppFunctions(
                    AppFunctionSearchSpec.Builder()
                        .setPackageNames(
                            setOf(
                                LegacySchemaHelperApp.PACKAGE_NAME, // Not installed on second user
                                DynamicSchemaHelperApp.PACKAGE_NAME,
                            )
                        )
                        .build()
                )
                .associateBy { it.name }

        assertThat(result.keys)
            .containsExactlyElementsIn(DynamicSchemaHelperApp.FunctionNames.ALL_FUNCTIONS)
        assertAppFunctionMetadataEquals(
            result[DynamicSchemaHelperApp.FunctionNames.ENABLED_BY_DEFAULT]!!,
            DynamicSchemaHelperApp.FunctionMetadata.ENABLED_BY_DEFAULT,
        )
        assertAppFunctionMetadataEquals(
            result[DynamicSchemaHelperApp.FunctionNames.DISABLED_BY_DEFAULT]!!,
            DynamicSchemaHelperApp.FunctionMetadata.DISABLED_BY_DEFAULT_NO_SCHEMA,
        )
        assertAppFunctionMetadataEquals(
            result[DynamicSchemaHelperApp.FunctionNames.HIGH_SCHEMA_VERSION]!!,
            DynamicSchemaHelperApp.FunctionMetadata.HIGH_SCHEMA_VERSION,
        )
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @EnsureHasPermission(Manifest.permission.EXECUTE_APP_FUNCTIONS)
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MULTI_SERVICE_BUGFIX)
    fun searchAppFunctions_multiServiceApp_indexesBothServices() = doBlocking {
        assumeTrue(
            AconfigPackage.load("com.android.appsearch.flags").getBooleanFlagValue(
                "enable_handling_multiple_app_function_xml",
                false,
            )
        )
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            true,
        )

        try {
            val searchSpec =
                AppFunctionSearchSpec.Builder()
                    .setPackageNames(setOf(MultiServicesHelperApp.PACKAGE_NAME))
                    .build()
            retryAssert {
                val result = manager.searchAppFunctions(searchSpec)

                val resultAppFunctionsByName: Map<AppFunctionName, AppFunctionMetadata> =
                    result.associateBy {
                        it.name
                    }

                assertThat(resultAppFunctionsByName.keys)
                    .containsExactlyElementsIn(MultiServicesHelperApp.FunctionNames.ALL_FUNCTIONS)
                assertAppFunctionMetadataEquals(
                    resultAppFunctionsByName[MultiServicesHelperApp.Service1.FunctionNames.ADD]!!,
                    MultiServicesHelperApp.Service1.FunctionMetadata.ADD,
                )
                assertAppFunctionMetadataEquals(
                    resultAppFunctionsByName[MultiServicesHelperApp.Service2.FunctionNames.ECHO]!!,
                    MultiServicesHelperApp.Service2.FunctionMetadata.ECHO,
                )
            }
        } finally {
            uninstallPackage(MultiServicesHelperApp.PACKAGE_NAME, context)
        }
    }

    @Test
    @EnsureHasPermission(
        Manifest.permission.QUERY_ALL_PACKAGES,
        Manifest.permission.EXECUTE_APP_FUNCTIONS,
        Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE,
    )
    fun searchAppFunctions_multipleServices_cannotInvokeDisabledServiceFunction() = doBlocking {
        assumeTrue(
            AconfigPackage.load("com.android.appsearch.flags").getBooleanFlagValue(
                "enable_handling_multiple_app_function_xml",
                false,
            )
        )
        installPackage(
            MultiServicesHelperApp.APK_PATH,
            MultiServicesHelperApp.PACKAGE_NAME,
            context,
            checkIndexation = true,
        )

        try {
            context
                .getPackageManager()
                .setComponentEnabledSetting(
                    ComponentName(
                        MultiServicesHelperApp.PACKAGE_NAME,
                        MultiServicesHelperApp.Service2.TEST_SERVICE_NAME,
                    ),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    /* flags= */ 0,
                )

            retryAssert {
                // Retry till the AppFunction indexer has completed a run.
                val searchSpec =
                    AppFunctionSearchSpec.Builder()
                        .setPackageNames(setOf(MultiServicesHelperApp.PACKAGE_NAME))
                        .build()
                val result = manager.searchAppFunctions(searchSpec)
                assertThat(result.map { it.name })
                    .doesNotContain(MultiServicesHelperApp.Service2.FunctionNames.ECHO)
                assertThat(result.map { it.name })
                    .contains(MultiServicesHelperApp.Service1.FunctionNames.ADD)
            }
        } finally {
            uninstallPackage(MultiServicesHelperApp.PACKAGE_NAME, context)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @EnsureHasAdditionalUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    fun testSearchSpecBuilder_emptyPackageNames_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            AppFunctionSearchSpec.Builder().setPackageNames(emptySet())
        }
    }

    @Test
    @ApiTest(apis = ["android.app.appfunctions.AppFunctionManager#searchAppFunctions"])
    @EnsureHasAdditionalUser
    @IncludeRunOnPrimaryUser
    @EnsureHasNoDeviceOwner
    fun testSearchSpecBuilder_emptyFunctionNames_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            AppFunctionSearchSpec.Builder().setFunctionNames(emptySet())
        }
    }

    private fun getVisiblePackages(): List<String> {
        return context.packageManager.getInstalledPackages(0).map { it.packageName }
    }

    private fun doBlocking(block: suspend CoroutineScope.() -> Unit) = runBlocking(block = block)

    private fun setTestPageSize(pageSize: Int) {
        assertThat(
                ShellCommand.builder("cmd app_function set-test-page-size")
                    .addOption("--page-size", pageSize.toString())
                    .execute()
            )
            .isEqualTo("Set test page size to $pageSize\n")
    }

    private fun resetTestPageSize() {
        ShellCommand.builder("cmd app_function reset-test-page-size").execute()
    }

    private companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()
    }
}
