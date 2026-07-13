/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.app.appsearch.cts.appsindexer;

import static android.app.appfunctions.flags.Flags.FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES_2;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_DYNAMIC_SCHEMA_FEWER_TYPES_PRINT_APP_FUNCTION;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_DYNAMIC_SCHEMA_MULTIPLE_ROOT_SCHEMAS_COMMON_SCHEMA_METADATA;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_DYNAMIC_SCHEMA_MULTIPLE_ROOT_SCHEMAS_PRINT_APP_FUNCTION;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_SYSTEM_ACCESS;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_A_V2_PRINT_APP_FUNCTION;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_B_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION;
import static android.app.appsearch.testutil.AppFunctionTestUtils.APP_B_PRINT_APP_FUNCTION;
import static android.app.appsearch.testutil.AppFunctionTestUtils.PROPERTY_DISPLAY_NAME_STRING_RES;
import static android.app.appsearch.testutil.AppFunctionTestUtils.PROPERTY_ENABLED_BY_DEFAULT;
import static android.app.appsearch.testutil.AppFunctionTestUtils.PROPERTY_FUNCTION_ID;
import static android.app.appsearch.testutil.AppFunctionTestUtils.PROPERTY_PACKAGE_NAME;
import static android.app.appsearch.testutil.AppFunctionTestUtils.PROPERTY_RESTRICT_CALLERS_WITH_EXECUTE_APP_FUNCTIONS;
import static android.app.appsearch.testutil.AppFunctionTestUtils.PROPERTY_SCHEMA_CATEGORY;
import static android.app.appsearch.testutil.AppFunctionTestUtils.PROPERTY_SCHEMA_NAME;
import static android.app.appsearch.testutil.AppFunctionTestUtils.PROPERTY_SCHEMA_VERSION;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_APP_FUNCTION_SERVICE_DISABLED;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_BOTH_APP_AND_SERVICE_FUNCTIONS;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_MULTI_SERVICE_PATH;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_DYNAMIC_SCHEMA_FEWER_TYPES_PATH;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_DYNAMIC_SCHEMA_MULTIPLE_ROOT_SCHEMAS_PATH;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_DYNAMIC_SCHEMA_PATH;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_REQUIRED_ACCESS_LEVEL_PATH;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_DYNAMIC_SCHEMA_PATH_APP_LEVEL;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_DYNAMIC_SCHEMA_PATH_APP_LEVEL_FUNCTIONS_ONLY;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_A_V3_PATH;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_B_DYNAMIC_SCHEMA_PATH;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_B_PKG;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_B_V1_PATH;
import static android.app.appsearch.testutil.AppFunctionTestUtils.TEST_APP_B_MULTIPLE_APP_LEVEL_XML_PATH;
import static android.app.appsearch.testutil.AppFunctionTestUtils.assertContainsAppFunctionDocument;
import static android.app.appsearch.testutil.AppFunctionTestUtils.clearTimestampsAndParentTypesInDocument;
import static android.app.appsearch.testutil.AppFunctionTestUtils.installAppAndGetAppFunctions;
import static android.app.appsearch.testutil.AppFunctionTestUtils.searchAppFunctionDocumentsIntoMap;
import static android.app.appsearch.testutil.AppFunctionTestUtils.searchAppFunctionsWithPackageName;
import static android.app.appsearch.testutil.AppFunctionTestUtils.updateAppFunctionServiceEnabledState;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.TEST_APP_A_PKG;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.TEST_APP_A_V1_PATH;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.TEST_APP_A_V2_PATH;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.installPackage;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.retryAssert;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.searchMobileApplicationWithId;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.uninstallPackage;
import static android.app.appsearch.testutil.FrameworkFlagUtils.isFlagEnabled;
import static android.app.appsearch.testutil.FrameworkFlagUtils.assumeFlagIsEnabled;
import static android.app.appsearch.testutil.FrameworkFlagUtils.assumeFlagIsDisabled;

import static com.google.common.truth.Truth.assertThat;

import android.app.appsearch.GenericDocument;
import android.app.appsearch.testutil.AppSearchTestUtils;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.filters.SdkSuppress;

import com.android.appsearch.flags.Flags;

import com.google.common.collect.Iterables;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RequiresFlagsEnabled(Flags.FLAG_APPS_INDEXER_ENABLED)
public class AppFunctionCtsTest {

    @Rule public final RuleChain mRuleChain = AppSearchTestUtils.createCommonTestRules();

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Before
    @After
    public void uninstallTestApks() throws Throwable {
        uninstallPackage(TEST_APP_A_PKG);
        uninstallPackage(TEST_APP_B_PKG);

        retryAssert(
                () -> {
                    assertThat(searchMobileApplicationWithId(TEST_APP_A_PKG)).isNull();
                    assertThat(searchMobileApplicationWithId(TEST_APP_B_PKG)).isNull();
                });
    }

    @Test
    public void indexAppFunctions_packageChanges() throws Throwable {
        {
            // Install A V1 which does not have app functions.
            installPackage(mContext, TEST_APP_A_V1_PATH);

            retryAssert(
                    () -> {
                        List<GenericDocument> appFunctions =
                                searchAppFunctionsWithPackageName(TEST_APP_A_PKG);
                        assertThat(appFunctions).isEmpty();
                    });
        }

        {
            // Update to v2 which has one app function
            installPackage(mContext, TEST_APP_A_V2_PATH);
            retryAssert(
                    () -> {
                        GenericDocument appFunction =
                                Iterables.getOnlyElement(
                                        searchAppFunctionsWithPackageName(TEST_APP_A_PKG));
                        assertThat(appFunction.getId())
                                .isEqualTo(TEST_APP_A_PKG + "/com.example.utils#print1");
                    });
        }

        {
            // Update to v3 which no longer has print1 but has print2 and print3.
            installPackage(mContext, TEST_APP_A_V3_PATH);
            retryAssert(
                    () -> {
                        List<GenericDocument> appFunctions =
                                searchAppFunctionsWithPackageName(TEST_APP_A_PKG);
                        List<String> functionIds = new ArrayList<>();
                        for (int i = 0; i < appFunctions.size(); i++) {
                            functionIds.add(appFunctions.get(i).getId());
                        }
                        assertThat(functionIds)
                                .containsExactly(
                                        TEST_APP_A_PKG + "/com.example.utils#print2",
                                        TEST_APP_A_PKG + "/com.example.utils#print3");
                    });
        }

        {
            // Uninstall package A
            uninstallPackage(TEST_APP_A_PKG);
            retryAssert(
                    () -> {
                        List<GenericDocument> appFunctions =
                                searchAppFunctionsWithPackageName(TEST_APP_A_PKG);
                        List<String> functionIds = new ArrayList<>();
                        for (int i = 0; i < appFunctions.size(); i++) {
                            functionIds.add(
                                    appFunctions.get(i).getPropertyString(PROPERTY_FUNCTION_ID));
                        }
                        assertThat(functionIds).isEmpty();
                    });
        }
    }

    @Test
    public void indexAppFunctions_fullXml() throws Throwable {
        // The XML in A v2 has the full XML which specifies all the properties. Here we verify
        // all the properties are being indexed properly.
        installPackage(mContext, TEST_APP_A_V2_PATH);
        retryAssert(
                () -> {
                    List<GenericDocument> appFunctions =
                            searchAppFunctionsWithPackageName(TEST_APP_A_PKG);
                    assertThat(appFunctions).hasSize(1);
                    GenericDocument appFunction = appFunctions.get(0);
                    assertThat(appFunction.getPropertyString(PROPERTY_PACKAGE_NAME))
                            .isEqualTo(TEST_APP_A_PKG);
                    assertThat(appFunction.getPropertyBoolean(PROPERTY_ENABLED_BY_DEFAULT))
                            .isEqualTo(false);
                    assertThat(appFunction.getPropertyString(PROPERTY_SCHEMA_NAME))
                            .isEqualTo("print");
                    assertThat(appFunction.getPropertyString(PROPERTY_SCHEMA_CATEGORY))
                            .isEqualTo("utils");
                    assertThat(appFunction.getPropertyLong(PROPERTY_SCHEMA_VERSION)).isEqualTo(1);
                    assertThat(
                                    appFunction.getPropertyBoolean(
                                            PROPERTY_RESTRICT_CALLERS_WITH_EXECUTE_APP_FUNCTIONS))
                            .isEqualTo(true);
                    assertThat(appFunction.getPropertyLong(PROPERTY_DISPLAY_NAME_STRING_RES))
                            .isEqualTo(10);

                    assertAppFunctionIdInGenericDocument(
                            appFunction, TEST_APP_A_PKG, "com.example.utils#print1");
                });
    }

    @Test
    public void indexAppFunctions_defaultValue() throws Throwable {
        // The XML in B V1 only have functionId, schema_name, schema_version and schema_category.
        // Here, we check the default value of the optional properties are set properly.
        installPackage(mContext, TEST_APP_B_V1_PATH);
        retryAssert(
                () -> {
                    List<GenericDocument> appFunctions =
                            searchAppFunctionsWithPackageName(TEST_APP_B_PKG);
                    assertThat(appFunctions).hasSize(1);
                    GenericDocument appFunction = appFunctions.get(0);
                    assertThat(appFunction.getPropertyBoolean(PROPERTY_ENABLED_BY_DEFAULT))
                            .isEqualTo(true);
                    assertAppFunctionIdInGenericDocument(
                            appFunction, TEST_APP_B_PKG, "com.example.utils#print5");
                });
    }

    @Test
    public void indexAppFunctions_installAppWithNoAppFunction_retainIndexedFunctions()
            throws Throwable {
        // Install the test app B V1 which has one app function. That function should be indexed.
        {
            installPackage(mContext, TEST_APP_B_V1_PATH);
            retryAssert(
                    () -> {
                        List<GenericDocument> appFunctions =
                                searchAppFunctionsWithPackageName(TEST_APP_B_PKG);
                        assertThat(appFunctions).hasSize(1);
                        GenericDocument appFunction = appFunctions.get(0);
                        assertAppFunctionIdInGenericDocument(
                                appFunction, TEST_APP_B_PKG, "com.example.utils#print5");
                    });
        }

        // Install test app A v1 which does not have any app function. The functions from B
        // should be retained.
        {
            installPackage(mContext, TEST_APP_A_V1_PATH);
            retryAssert(
                    () -> {
                        // Ensure the app A is indexed before checking if the function is retained.
                        // This prevents a false positive result if the indexer hasn't finished
                        // running yet.
                        GenericDocument mobileApplication =
                                searchMobileApplicationWithId(TEST_APP_A_PKG);
                        assertThat(mobileApplication).isNotNull();

                        List<GenericDocument> appFunctions =
                                searchAppFunctionsWithPackageName(TEST_APP_B_PKG);
                        assertThat(appFunctions).hasSize(1);
                        GenericDocument appFunction = appFunctions.get(0);
                        assertAppFunctionIdInGenericDocument(
                                appFunction, TEST_APP_B_PKG, "com.example.utils#print5");
                    });
        }
    }

    @Test
    public void indexAppFunctionsFromTwoApps() throws Throwable {
        // Install the test app B V1 which has one app function. That function should be indexed.
        {
            installPackage(mContext, TEST_APP_B_V1_PATH);
            retryAssert(
                    () -> {
                        List<GenericDocument> appFunctions =
                                searchAppFunctionsWithPackageName(TEST_APP_B_PKG);
                        assertThat(appFunctions).hasSize(1);
                        GenericDocument appFunction = appFunctions.get(0);
                        assertAppFunctionIdInGenericDocument(
                                appFunction, TEST_APP_B_PKG, "com.example.utils#print5");
                    });
        }

        // Install test app A v2 which also has one app function. The function from B should be
        // retained and the new function from A should be indexed.
        {
            installPackage(mContext, TEST_APP_A_V2_PATH);
            retryAssert(
                    () -> {
                        List<GenericDocument> appFunctionsFromB =
                                searchAppFunctionsWithPackageName(TEST_APP_B_PKG);
                        assertThat(appFunctionsFromB).hasSize(1);
                        GenericDocument appFunctionFromB = appFunctionsFromB.get(0);
                        assertAppFunctionIdInGenericDocument(
                                appFunctionFromB, TEST_APP_B_PKG, "com.example.utils#print5");

                        List<GenericDocument> appFunctionsFromA =
                                searchAppFunctionsWithPackageName(TEST_APP_A_PKG);
                        assertThat(appFunctionsFromA).hasSize(1);
                        GenericDocument appFunctionFromA = appFunctionsFromA.get(0);
                        assertAppFunctionIdInGenericDocument(
                                appFunctionFromA, TEST_APP_A_PKG, "com.example.utils#print1");
                    });
        }
    }

    @Test
    public void indexMobileApplicationAndAppFunction_withoutLauncherIcon() throws Throwable {
        {
            // Install B V1 which does not have a launcher icon but have app functions.
            installPackage(mContext, TEST_APP_B_V1_PATH);

            retryAssert(
                    () -> {
                        // A MobileApplication for it should be inserted.
                        GenericDocument mobileApplication =
                                searchMobileApplicationWithId(TEST_APP_B_PKG);
                        assertThat(mobileApplication).isNotNull();
                        // Its app functions should be indexed.
                        GenericDocument appFunction =
                                Iterables.getOnlyElement(
                                        searchAppFunctionsWithPackageName(TEST_APP_B_PKG));
                        assertAppFunctionIdInGenericDocument(
                                appFunction, TEST_APP_B_PKG, "com.example.utils#print5");
                    });
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexAppWithDynamicSchema() throws Throwable {
        installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);

        // Retry till the indexer has completed a run.
        retryAssert(
                () -> {
                    // A MobileApplication for it should be inserted.
                    GenericDocument mobileApplication =
                            searchMobileApplicationWithId(TEST_APP_A_PKG);
                    assertThat(mobileApplication).isNotNull();
                });
        // Its app functions should be indexed.
        Map<String, GenericDocument> appFnMap = searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
        assertThat(appFnMap).hasSize(1);
        assertThat(
                        clearTimestampsAndParentTypesInDocument(
                                appFnMap.get(TEST_APP_A_PKG + "/com.example.utils#print1")))
                .isEqualTo(APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION);
    }

    @RequiresFlagsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexAppWithDynamicSchema_appLevelDefinition() throws Throwable {
        Map<String, GenericDocument> appFnMap =
                installAppAndGetAppFunctions(
                        mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH_APP_LEVEL, TEST_APP_A_PKG);

        assertThat(appFnMap).hasSize(1);
        assertContainsAppFunctionDocument(
                appFnMap,
                TEST_APP_A_PKG + "/com.example.utils#print1",
                APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
    }

    @RequiresFlagsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexAppWithDynamicSchema_noServiceAppLevelFunctionsOnly() throws Throwable {
        Map<String, GenericDocument> appFnMap =
                installAppAndGetAppFunctions(
                        mContext,
                        TEST_APP_A_DYNAMIC_SCHEMA_PATH_APP_LEVEL_FUNCTIONS_ONLY,
                        TEST_APP_A_PKG);

        assertThat(appFnMap).hasSize(2);
        assertContainsAppFunctionDocument(
                appFnMap,
                TEST_APP_A_PKG + "/com.example.utils#appPrint1",
                APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
        assertContainsAppFunctionDocument(
                appFnMap,
                TEST_APP_A_PKG + "/com.example.utils#appPrint2",
                APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES_2);
    }

    @RequiresFlagsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexAppWithDynamicSchema_appAndServiceLevelFunctions() throws Throwable {
        Map<String, GenericDocument> appFnMap =
                installAppAndGetAppFunctions(
                        mContext, TEST_APP_A_BOTH_APP_AND_SERVICE_FUNCTIONS, TEST_APP_A_PKG);

        assertThat(appFnMap).hasSize(3);
        assertContainsAppFunctionDocument(
                appFnMap,
                TEST_APP_A_PKG + "/com.example.utils#appPrint1",
                APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
        assertContainsAppFunctionDocument(
                appFnMap,
                TEST_APP_A_PKG + "/com.example.utils#appPrint2",
                APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES_2);
        assertContainsAppFunctionDocument(
                appFnMap,
                TEST_APP_A_PKG + "/com.example.utils#print1",
                APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER,
        android.app.appfunctions.flags.Flags.FLAG_ENABLE_RESTRICTING_FUNCTION_CALLERS
    })
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexApp_requiredAccessLevel() throws Throwable {
        installPackage(mContext, TEST_APP_A_REQUIRED_ACCESS_LEVEL_PATH);

        retryAssert(
                () -> {
                    assertThat(searchMobileApplicationWithId(TEST_APP_A_PKG)).isNotNull();
                });

        Map<String, GenericDocument> appFnMap = searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
        assertThat(appFnMap).hasSize(2);

        // print1 should have default access level (ANDROID_TRUSTED)
        GenericDocument print1 = appFnMap.get(TEST_APP_A_PKG + "/com.example.utils#print1");
        assertThat(print1.getPropertyString("accessLevel"))
                .isEqualTo("androidTrusted");

        // print2 should have custom access level (SYSTEM)
        GenericDocument print2 = appFnMap.get(TEST_APP_A_PKG + "/com.example.utils#print2");
        assertThat(print2.getPropertyString("accessLevel"))
                .isEqualTo("system");
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexAppWithDynamicSchema_multipleRootSchemas() throws Throwable {
        installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_MULTIPLE_ROOT_SCHEMAS_PATH);

        // Retry till the indexer has completed a run.
        retryAssert(
                () -> {
                    // A MobileApplication for it should be inserted.
                    GenericDocument mobileApplication =
                            searchMobileApplicationWithId(TEST_APP_A_PKG);
                    assertThat(mobileApplication).isNotNull();
                });
        // Its app functions should be indexed.
        Map<String, GenericDocument> appFnMap = searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
        assertThat(appFnMap).hasSize(2);
        assertThat(
                        clearTimestampsAndParentTypesInDocument(
                                appFnMap.get(TEST_APP_A_PKG + "/com.example.utils#print1")))
                .isEqualTo(APP_A_DYNAMIC_SCHEMA_MULTIPLE_ROOT_SCHEMAS_PRINT_APP_FUNCTION);
        assertThat(
                        clearTimestampsAndParentTypesInDocument(
                                appFnMap.get(
                                        TEST_APP_A_PKG + "/topLevelSchemaMetadata#commonSchema")))
                .isEqualTo(APP_A_DYNAMIC_SCHEMA_MULTIPLE_ROOT_SCHEMAS_COMMON_SCHEMA_METADATA);
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexMultipleAppsWithDynamicSchema() throws Throwable {

        installPackage(mContext, TEST_APP_B_DYNAMIC_SCHEMA_PATH);
        installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);

        retryAssert(
                () -> {
                    Map<String, GenericDocument> appFnMapAppB =
                            searchAppFunctionDocumentsIntoMap(TEST_APP_B_PKG);
                    assertThat(appFnMapAppB).hasSize(1);
                    assertThat(
                                    clearTimestampsAndParentTypesInDocument(
                                            appFnMapAppB.get(
                                                    TEST_APP_B_PKG + "/com.example.utils#print1")))
                            .isEqualTo(APP_B_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION);
                });

        retryAssert(
                () -> {
                    Map<String, GenericDocument> appFnMapAppA =
                            searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                    assertThat(appFnMapAppA).hasSize(1);
                    assertThat(
                                    clearTimestampsAndParentTypesInDocument(
                                            appFnMapAppA.get(
                                                    TEST_APP_A_PKG + "/com.example.utils#print1")))
                            .isEqualTo(APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION);
                });
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexAppsWithAndWithoutDynamicSchema() throws Throwable {
        installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);
        installPackage(mContext, TEST_APP_B_V1_PATH);

        // Retry till the indexer has completed a run.
        retryAssert(
                () -> {
                    // A MobileApplication for it should be inserted.
                    assertThat(searchMobileApplicationWithId(TEST_APP_A_PKG)).isNotNull();
                    assertThat(searchMobileApplicationWithId(TEST_APP_B_PKG)).isNotNull();
                });
        // Verify dynamic schema app function.
        Map<String, GenericDocument> appFnMap = searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
        assertThat(
                        clearTimestampsAndParentTypesInDocument(
                                appFnMap.get(TEST_APP_A_PKG + "/com.example.utils#print1")))
                .isEqualTo(APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION);
        // Verify app B app function.
        appFnMap = searchAppFunctionDocumentsIntoMap(TEST_APP_B_PKG);
        assertThat(appFnMap).hasSize(1);
        assertThat(
                        clearTimestampsAndParentTypesInDocument(
                                appFnMap.get(TEST_APP_B_PKG + "/com.example.utils#print5")))
                .isEqualTo(APP_B_PRINT_APP_FUNCTION);
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexApp_updateToDynamicSchema() throws Throwable {
        {
            installPackage(mContext, TEST_APP_A_V2_PATH);

            // Retry till the indexer has completed a run.
            retryAssert(
                    () -> {
                        // Its app functions should be indexed.
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        assertThat(appFnMap).hasSize(1);
                        assertThat(
                                        clearTimestampsAndParentTypesInDocument(
                                                appFnMap.get(
                                                        TEST_APP_A_PKG
                                                                + "/com.example.utils#print1")))
                                .isEqualTo(APP_A_V2_PRINT_APP_FUNCTION);
                    });
        }

        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);

            // Retry till the indexer has completed a run.
            retryAssert(
                    () -> {
                        // Its app functions should be indexed.
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        assertThat(appFnMap).hasSize(1);
                        assertThat(
                                        clearTimestampsAndParentTypesInDocument(
                                                appFnMap.get(
                                                        TEST_APP_A_PKG
                                                                + "/com.example.utils#print1")))
                                .isEqualTo(APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION);
                    });
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexApp_updateToWithoutDynamicSchema() throws Throwable {
        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);

            // Retry till the indexer has completed a run.
            retryAssert(
                    () -> {
                        // A MobileApplication for it should be inserted.
                        GenericDocument mobileApplication =
                                searchMobileApplicationWithId(TEST_APP_A_PKG);
                        assertThat(mobileApplication).isNotNull();
                    });
            // Its app functions should be indexed.
            Map<String, GenericDocument> appFnMap =
                    searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
            assertThat(appFnMap).hasSize(1);
            assertThat(
                            clearTimestampsAndParentTypesInDocument(
                                    appFnMap.get(TEST_APP_A_PKG + "/com.example.utils#print1")))
                    .isEqualTo(APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION);
        }

        {
            installPackage(mContext, TEST_APP_A_V2_PATH);

            // Retry till the indexer has completed another run.
            retryAssert(
                    () -> {
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        assertThat(appFnMap).hasSize(1);
                        assertThat(
                                        clearTimestampsAndParentTypesInDocument(
                                                appFnMap.get(
                                                        TEST_APP_A_PKG
                                                                + "/com.example.utils#print1")))
                                .isEqualTo(APP_A_V2_PRINT_APP_FUNCTION);
                    });
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexApp_updateToDynamicSchemaWithFewerTypes() throws Throwable {
        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);

            // Retry till the indexer has completed a run.
            retryAssert(
                    () -> {
                        // A MobileApplication for it should be inserted.
                        GenericDocument mobileApplication =
                                searchMobileApplicationWithId(TEST_APP_A_PKG);
                        assertThat(mobileApplication).isNotNull();
                    });
            // Its app functions should be indexed.
            Map<String, GenericDocument> appFnMap =
                    searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
            assertThat(appFnMap).hasSize(1);
            assertThat(
                            clearTimestampsAndParentTypesInDocument(
                                    appFnMap.get(TEST_APP_A_PKG + "/com.example.utils#print1")))
                    .isEqualTo(APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION);
        }

        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_FEWER_TYPES_PATH);

            // Retry till the indexer has completed another run.
            retryAssert(
                    () -> {
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        assertThat(appFnMap).hasSize(1);
                        assertThat(
                                        clearTimestampsAndParentTypesInDocument(
                                                appFnMap.get(
                                                        TEST_APP_A_PKG
                                                                + "/com.example.utils#print1")))
                                .isEqualTo(APP_A_DYNAMIC_SCHEMA_FEWER_TYPES_PRINT_APP_FUNCTION);
                    });
        }
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER,
        FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS
    })
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexApp_updateToAppWithAppLevelFunctions() throws Throwable {
        {
            Map<String, GenericDocument> appFnMap =
                    installAppAndGetAppFunctions(
                            mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH, TEST_APP_A_PKG);

            assertThat(appFnMap).hasSize(1);
            assertContainsAppFunctionDocument(
                    appFnMap,
                    TEST_APP_A_PKG + "/com.example.utils#print1",
                    APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
        }

        {
            installPackage(mContext, TEST_APP_A_BOTH_APP_AND_SERVICE_FUNCTIONS);

            // Retry till the indexer has completed another run.
            retryAssert(
                    () -> {
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        assertThat(appFnMap).hasSize(3);
                        assertContainsAppFunctionDocument(
                                appFnMap,
                                TEST_APP_A_PKG + "/com.example.utils#appPrint1",
                                APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
                        assertContainsAppFunctionDocument(
                                appFnMap,
                                TEST_APP_A_PKG + "/com.example.utils#appPrint2",
                                APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES_2);
                        assertContainsAppFunctionDocument(
                                appFnMap,
                                TEST_APP_A_PKG + "/com.example.utils#print1",
                                APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
                    });
        }
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER,
        FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS
    })
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexApp_withAppLevelFunctions_updateToAppWithoutAppLevelFunctions()
            throws Throwable {
        {
            Map<String, GenericDocument> appFnMap =
                    installAppAndGetAppFunctions(
                            mContext, TEST_APP_A_BOTH_APP_AND_SERVICE_FUNCTIONS, TEST_APP_A_PKG);

            assertThat(appFnMap).hasSize(3);
            assertContainsAppFunctionDocument(
                    appFnMap,
                    TEST_APP_A_PKG + "/com.example.utils#appPrint1",
                    APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
            assertContainsAppFunctionDocument(
                    appFnMap,
                    TEST_APP_A_PKG + "/com.example.utils#appPrint2",
                    APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES_2);
            assertContainsAppFunctionDocument(
                    appFnMap,
                    TEST_APP_A_PKG + "/com.example.utils#print1",
                    APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
        }

        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);
            // Retry till the indexer has completed another run.
            retryAssert(
                    () -> {
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);

                        assertThat(appFnMap).hasSize(1);
                        assertContainsAppFunctionDocument(
                                appFnMap,
                                TEST_APP_A_PKG + "/com.example.utils#print1",
                                APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES);
                    });
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexApp_updateToDynamicSchemaWithMoreTypesThanBefore() throws Throwable {
        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_FEWER_TYPES_PATH);

            // Retry till the indexer has completed a run.
            retryAssert(
                    () -> {
                        // A MobileApplication for it should be inserted.
                        GenericDocument mobileApplication =
                                searchMobileApplicationWithId(TEST_APP_A_PKG);
                        assertThat(mobileApplication).isNotNull();
                    });
            // Its app functions should be indexed.
            Map<String, GenericDocument> appFnMap =
                    searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
            assertThat(appFnMap).hasSize(1);
            assertThat(
                            clearTimestampsAndParentTypesInDocument(
                                    appFnMap.get(TEST_APP_A_PKG + "/com.example.utils#print1")))
                    .isEqualTo(APP_A_DYNAMIC_SCHEMA_FEWER_TYPES_PRINT_APP_FUNCTION);
        }

        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);

            // Retry till the indexer has completed another run.
            retryAssert(
                    () -> {
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        assertThat(appFnMap).hasSize(1);
                        assertThat(
                                        clearTimestampsAndParentTypesInDocument(
                                                appFnMap.get(
                                                        TEST_APP_A_PKG
                                                                + "/com.example.utils#print1")))
                                .isEqualTo(APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION);
                    });
        }
    }

    @RequiresFlagsDisabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexApp_appFunctionServiceEnabledInRuntime_functionsIndexed() throws Throwable {
        {
            installPackage(mContext, TEST_APP_A_APP_FUNCTION_SERVICE_DISABLED);
            installPackage(mContext, TEST_APP_B_V1_PATH);

            // Retry till the indexer has completed a run.
            retryAssert(
                    () -> {
                        // A MobileApplication for AppB should be inserted.
                        GenericDocument mobileApplication =
                                searchMobileApplicationWithId(TEST_APP_B_PKG);
                        assertThat(mobileApplication).isNotNull();
                    });
            // AppFunctions for App A should not be indexed.
            Map<String, GenericDocument> appFnMap =
                    searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
            assertThat(appFnMap).isEmpty();
        }

        {
            updateAppFunctionServiceEnabledState(
                    mContext, TEST_APP_A_PKG, PackageManager.COMPONENT_ENABLED_STATE_ENABLED);

            // Retry till the indexer has completed another run.
            retryAssert(
                    () -> {
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        // Make sure after enabling app is indexed.
                        assertThat(appFnMap).hasSize(1);
                    });
        }
    }

    @RequiresFlagsDisabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Test
    public void indexApp_appFunctionServiceDisabledInRuntime_functionsRemoved() throws Throwable {
        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);

            // Retry till the indexer has completed a run.
            retryAssert(
                    () -> {
                        // AppFunctions for App A should be indexed.
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        assertThat(appFnMap).hasSize(1);
                    });
        }

        {
            updateAppFunctionServiceEnabledState(
                    mContext, TEST_APP_A_PKG, PackageManager.COMPONENT_ENABLED_STATE_DISABLED);

            // Retry till the indexer has completed another run.
            retryAssert(
                    () -> {
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        // Functions removed.
                        assertThat(appFnMap).isEmpty();
                    });
        }
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_HANDLING_MULTIPLE_APP_FUNCTION_XML,
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER
    })
    public void indexApp_multipleAppLevelXml_functionsIndexed() throws Throwable {
        // Platform flag for app level app functions.
        assumeFlagIsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS);

        installPackage(mContext, TEST_APP_B_MULTIPLE_APP_LEVEL_XML_PATH);

        // Retry till the indexer has completed a run.
        retryAssert(
                () -> {
                    // AppFunctions for App B should be indexed.
                    Map<String, GenericDocument> appFnMap =
                            searchAppFunctionDocumentsIntoMap(TEST_APP_B_PKG);
                    assertThat(appFnMap.keySet())
                            .containsExactly(
                                    TEST_APP_B_PKG + "/com.example.utils#print1",
                                    TEST_APP_B_PKG + "/com.example.utils#print2");
                });
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_HANDLING_MULTIPLE_APP_FUNCTION_XML,
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER
    })
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexApp_multiService_functionsIndexedFromEnabledServices() throws Throwable {
        // Platform flag for app level app functions.
        assumeFlagIsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS);

        installAndAssertMultiServiceApk();
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_HANDLING_MULTIPLE_APP_FUNCTION_XML,
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER
    })
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexApp_multiService_serviceDisabledInRuntime_functionsRemoved() throws Throwable {
        // Platform flag for app level app functions.
        assumeFlagIsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS);
        // Install the multi service apk and assert that functions from enabled services are
        // indexed.
        installAndAssertMultiServiceApk();

        updateAppFunctionServiceEnabledState(
                mContext,
                TEST_APP_A_PKG,
                "com.android.cts.appsearch.helper.TestAppFunctionServiceA",
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED);

        retryAssert(
                () -> {
                    // Only functions from the enabled service B should be indexed.
                    Map<String, GenericDocument> appFnMap =
                            searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                    assertThat(appFnMap.keySet())
                            .containsExactly(
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceB",
                                    TEST_APP_A_PKG + "/topLevelSchemaMetadata#commonSchema");
                    assertThat(
                                    appFnMap.get(
                                                    TEST_APP_A_PKG
                                                            + "/com.example.utils#printServiceB")
                                            .getPropertyString("serviceName"))
                            .isEqualTo("com.android.cts.appsearch.helper.TestAppFunctionServiceB");
                });
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_HANDLING_MULTIPLE_APP_FUNCTION_XML,
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER
    })
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexApp_multiService_serviceEnabledInRuntime_functionsIndexed() throws Throwable {
        // Platform flag for app level app functions.
        assumeFlagIsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS);
        // Install the multi service apk and assert that functions from enabled services are
        // indexed.
        installAndAssertMultiServiceApk();

        updateAppFunctionServiceEnabledState(
                mContext,
                TEST_APP_A_PKG,
                "com.android.cts.appsearch.helper.TestAppFunctionServiceC",
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED);

        retryAssert(
                () -> {
                    // Only functions from the enabled service B should be indexed.
                    Map<String, GenericDocument> appFnMap =
                            searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                    assertThat(appFnMap.keySet())
                            .containsExactly(
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceA",
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceB",
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceC",
                                    TEST_APP_A_PKG + "/topLevelSchemaMetadata#commonSchema");
                    assertThat(
                                    appFnMap.get(
                                                    TEST_APP_A_PKG
                                                            + "/com.example.utils#printServiceC")
                                            .getPropertyString("serviceName"))
                            .isEqualTo("com.android.cts.appsearch.helper.TestAppFunctionServiceC");
                });
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_HANDLING_MULTIPLE_APP_FUNCTION_XML,
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER
    })
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexApp_multiService_serviceEnabledDisabledInRuntime_functionsIndexed()
            throws Throwable {
        // Platform flag for app level app functions.
        assumeFlagIsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS);
        // Install the multi service apk and assert that functions from enabled services (A and B)
        // are indexed and functions from disabled service C are not indexed.
        installAndAssertMultiServiceApk();

        // Disable service A and enable service C.
        updateAppFunctionServiceEnabledState(
                mContext,
                TEST_APP_A_PKG,
                "com.android.cts.appsearch.helper.TestAppFunctionServiceC",
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        updateAppFunctionServiceEnabledState(
                mContext,
                TEST_APP_A_PKG,
                "com.android.cts.appsearch.helper.TestAppFunctionServiceA",
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED);

        retryAssert(
                () -> {
                    // Only functions from the enabled services should be indexed.
                    Map<String, GenericDocument> appFnMap =
                            searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                    assertThat(appFnMap.keySet())
                            .containsExactly(
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceB",
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceC",
                                    TEST_APP_A_PKG + "/topLevelSchemaMetadata#commonSchema");
                    assertThat(
                                    appFnMap.get(
                                                    TEST_APP_A_PKG
                                                            + "/com.example.utils#printServiceC")
                                            .getPropertyString("serviceName"))
                            .isEqualTo("com.android.cts.appsearch.helper.TestAppFunctionServiceC");
                });
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_HANDLING_MULTIPLE_APP_FUNCTION_XML,
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER
    })
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexApp_updateToAppWithMultiService_functionsIndexed() throws Throwable {
        // Platform flag for app level app functions.
        assumeFlagIsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS);
        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);

            // Retry till the indexer has completed a run.
            retryAssert(
                    () -> {
                        // AppFunctions for App A should be indexed.
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        assertThat(appFnMap.keySet())
                                .contains(TEST_APP_A_PKG + "/com.example.utils#print1");
                    });
        }

        {
            installAndAssertMultiServiceApk();
        }
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_HANDLING_MULTIPLE_APP_FUNCTION_XML,
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER
    })
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    @Test
    public void indexApp_downgradeFromAppWithMultiService_functionsRemoved() throws Throwable {
        // Platform flag for app level app functions.
        assumeFlagIsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS);
        {
            installAndAssertMultiServiceApk();
        }

        {
            installPackage(mContext, TEST_APP_A_DYNAMIC_SCHEMA_PATH);

            // Retry till the indexer has completed a run.
            retryAssert(
                    () -> {
                        // AppFunctions for App A should be indexed.
                        Map<String, GenericDocument> appFnMap =
                                searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                        assertThat(appFnMap.keySet())
                                .contains(TEST_APP_A_PKG + "/com.example.utils#print1");
                    });
        }
    }

    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER,
        Flags.FLAG_ENABLE_HANDLING_MULTIPLE_APP_FUNCTION_XML
    })
    @Test
    public void
            indexApp_onlyDynamicAppFunctionsFlagDisabled_onlyIndexesLastEnabledServiceFunctions()
                    throws Throwable {
        // Ensure platform flag is disabled indicating below Android 37.
        assumeFlagIsDisabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS);
        installPackage(mContext, TEST_APP_A_MULTI_SERVICE_PATH);

        // Retry till the indexer has completed a run.
        retryAssert(
                () -> {
                    // AppFunctions of a service with the least priority and enabled status in App A
                    // should be indexed.
                    Map<String, GenericDocument> appFnMap =
                            searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                    assertThat(appFnMap.keySet())
                            .containsExactly(
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceB",
                                    TEST_APP_A_PKG + "/topLevelSchemaMetadata#commonSchema");
                });
    }

    @RequiresFlagsEnabled({Flags.FLAG_ENABLE_APP_FUNCTIONS_SCHEMA_PARSER})
    @RequiresFlagsDisabled(Flags.FLAG_ENABLE_HANDLING_MULTIPLE_APP_FUNCTION_XML)
    @Test
    public void
            indexApp_onlyHandlingMultipleAppFunctionXmlFlagDisabled_onlyIndexesLastServiceFunctions()
                    throws Throwable {
        assumeFlagIsEnabled(FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS);
        installPackage(mContext, TEST_APP_A_MULTI_SERVICE_PATH);

        // Retry till the indexer has completed a run.
        retryAssert(
                () -> {
                    // AppFunctions of a service with the least priority in App A should be
                    // indexed.
                    Map<String, GenericDocument> appFnMap =
                            searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                    assertThat(appFnMap.keySet())
                            .containsExactly(
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceB",
                                    TEST_APP_A_PKG + "/topLevelSchemaMetadata#commonSchema");
                    assertThat(
                                    appFnMap.get(
                                                    TEST_APP_A_PKG
                                                            + "/com.example.utils#printServiceB")
                                            .getPropertyString("serviceName"))
                            .isEqualTo("com.android.cts.appsearch.helper.TestAppFunctionServiceB");
                });
    }

    /**
     * Installs the multi service apk and asserts that functions from enabled services (A and B) are
     * indexed.
     *
     * <p>Functions from disabled service C are not indexed.
     */
    private void installAndAssertMultiServiceApk() throws Throwable {
        installPackage(mContext, TEST_APP_A_MULTI_SERVICE_PATH);

        // Retry till the indexer has completed a run.
        retryAssert(
                () -> {
                    // AppFunctions for App A should be indexed.
                    Map<String, GenericDocument> appFnMap =
                            searchAppFunctionDocumentsIntoMap(TEST_APP_A_PKG);
                    assertThat(appFnMap.keySet())
                            .containsExactly(
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceA",
                                    TEST_APP_A_PKG + "/com.example.utils#printServiceB",
                                    TEST_APP_A_PKG + "/topLevelSchemaMetadata#commonSchema");
                    assertThat(
                                    appFnMap.get(
                                                    TEST_APP_A_PKG
                                                            + "/com.example.utils#printServiceA")
                                            .getPropertyString("serviceName"))
                            .isEqualTo("com.android.cts.appsearch.helper.TestAppFunctionServiceA");
                    assertThat(
                                    appFnMap.get(
                                                    TEST_APP_A_PKG
                                                            + "/com.example.utils#printServiceB")
                                            .getPropertyString("serviceName"))
                            .isEqualTo("com.android.cts.appsearch.helper.TestAppFunctionServiceB");
                });
    }

    /**
     * Asserts that the app function ID is set correctly in the given {@link GenericDocument}.
     *
     * @param appFunction The {@link GenericDocument} representing the app function.
     * @param packageName The package name of the app.
     * @param functionId The ID of the app function.
     */
    private static void assertAppFunctionIdInGenericDocument(
            GenericDocument appFunction, String packageName, String functionId) {
        assertThat(appFunction.getId()).isEqualTo(packageName + "/" + functionId);
        assertThat(appFunction.getPropertyString(PROPERTY_FUNCTION_ID)).isEqualTo(functionId);
    }
}
