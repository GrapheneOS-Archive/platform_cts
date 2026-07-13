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

package android.app.appsearch.testutil;

import static android.app.appsearch.testutil.AppsIndexerTestUtils.TEST_APP_A_PKG;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.collectAllResults;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.installPackage;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.retryAssert;
import static android.app.appsearch.testutil.AppsIndexerTestUtils.searchMobileApplicationWithId;
import static android.app.appsearch.testutil.FrameworkFlagUtils.isFlagEnabled;
import static android.app.appfunctions.flags.Flags.FLAG_ENABLE_RESTRICTING_FUNCTION_CALLERS;

import static com.google.common.truth.Truth.assertThat;

import android.Manifest;
import android.app.appsearch.GenericDocument;
import android.app.appsearch.GlobalSearchSessionShim;
import android.app.appsearch.SearchResultsShim;
import android.app.appsearch.SearchSpec;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.util.ArrayMap;

import androidx.annotation.NonNull;
import androidx.test.platform.app.InstrumentationRegistry;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/** Utility class providing constants and helper methods for AppFunction tests. */
public final class AppFunctionTestUtils {
    private static final String INDEXER_PACKAGE_NAME =
            AppSearchTestEnvironmentFactory.getEnvironmentInstance().getIndexerPackageName();
    private static final String TEST_APP_ROOT_FOLDER =
            AppSearchTestEnvironmentFactory.getEnvironmentInstance().getTestAppRootFolder();
    private static final String NAMESPACE_APP_FUNCTIONS = "app_functions";

    public static final String TEST_APP_A_V3_PATH =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppAV3.apk";
    public static final String TEST_APP_B_V1_PATH =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppBV1.apk";
    public static final String TEST_APP_A_DYNAMIC_SCHEMA_PATH =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppADynamicSchema.apk";
    public static final String TEST_APP_A_REQUIRED_ACCESS_LEVEL_PATH =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppARequiredAccessLevel.apk";
    public static final String TEST_APP_A_DYNAMIC_SCHEMA_PATH_APP_LEVEL =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppADynamicSchemaAppLevel.apk";
    public static final String TEST_APP_A_DYNAMIC_SCHEMA_PATH_APP_LEVEL_FUNCTIONS_ONLY =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppAAppLevelFunctionsOnly.apk";
    public static final String TEST_APP_A_BOTH_APP_AND_SERVICE_FUNCTIONS =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppAServiceAndAppLevelFunctions.apk";
    public static final String TEST_APP_A_DYNAMIC_SCHEMA_FEWER_TYPES_PATH =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppADynamicSchemaFewerTypes.apk";
    public static final String TEST_APP_A_DYNAMIC_SCHEMA_MULTIPLE_ROOT_SCHEMAS_PATH =
            TEST_APP_ROOT_FOLDER
                    + "CtsAppSearchIndexerTestAppADynamicSchemaMultipleRootSchemas.apk";
    public static final String TEST_APP_B_DYNAMIC_SCHEMA_PATH =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppBDynamicSchema.apk";
    public static final String TEST_APP_A_APP_FUNCTION_SERVICE_DISABLED =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppAAppFunctionServiceDisabled.apk";
    public static final String TEST_APP_A_MULTI_SERVICE_PATH =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppAMultiService.apk";
    public static final String TEST_APP_B_MULTIPLE_APP_LEVEL_XML_PATH =
            TEST_APP_ROOT_FOLDER + "CtsAppSearchIndexerTestAppBMultipleAppLevelXml.apk";

    public static final String TEST_APP_B_PKG = "com.android.cts.appsearch.indexertestapp.b";

    public static final String TEST_APP_FUNCTIONS_SERVICE =
            "com.android.cts.appsearch.helper.AppFunctionService";

    public static final String PROPERTY_FUNCTION_ID = "functionId";
    public static final String PROPERTY_PACKAGE_NAME = "packageName";
    public static final String PROPERTY_SCHEMA_NAME = "schemaName";
    public static final String PROPERTY_SCHEMA_VERSION = "schemaVersion";
    public static final String PROPERTY_SCHEMA_CATEGORY = "schemaCategory";
    public static final String PROPERTY_SERVICE_NAME = "serviceName";
    public static final String PROPERTY_PACKAGE_NAME_HASH = "packageNameHash";
    public static final String PROPERTY_DISPLAY_NAME_STRING_RES = "displayNameStringRes";
    public static final String PROPERTY_ENABLED_BY_DEFAULT = "enabledByDefault";
    public static final String PROPERTY_RESTRICT_CALLERS_WITH_EXECUTE_APP_FUNCTIONS =
            "restrictCallersWithExecuteAppFunctions";
    public static final String PROPERTY_SCOPE = "scope";

    /** Print app function generic document as defined in the appfunctions.xml of App A V2. */
    public static final GenericDocument APP_A_V2_PRINT_APP_FUNCTION =
            createAppAV2PrintAppFunction();

    /** Print app function generic document as defined in the appfunctions.xml of App B. */
    public static final GenericDocument APP_B_PRINT_APP_FUNCTION = createAppBPrintFunction();

    /**
     * Print app function generic document as defined in the appfunctions_v2.xml of dynamic schema
     * test app A.
     */
    public static final GenericDocument APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION =
            buildAppFunctionDocument(
                    TEST_APP_A_PKG, "print1", TEST_APP_FUNCTIONS_SERVICE, "global");

    public static final GenericDocument
            APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES =
                    buildAppFunctionDocument(
                            TEST_APP_A_PKG,
                            "print1",
                            TEST_APP_FUNCTIONS_SERVICE,
                            "global",
                            /* addAppLevelProperties= */ true);

    public static final GenericDocument APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION_SYSTEM_ACCESS =
            buildAppFunctionDocument(
                    TEST_APP_A_PKG,
                    "print2",
                    TEST_APP_FUNCTIONS_SERVICE,
                    "global",
                    "system");

    /**
     * Print app function generic document as defined in the app_appfunctions_v2.xml of dynamic
     * schema test app A.
     */
    public static final GenericDocument APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION =
            buildAppFunctionDocument(TEST_APP_A_PKG, "appPrint1", "@null", "activity");

    public static final GenericDocument
            APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES =
                    buildAppFunctionDocument(
                            TEST_APP_A_PKG,
                            "appPrint1",
                            "@null",
                            "activity",
                            /* addAppLevelProperties= */ true);

    public static final GenericDocument
            APP_A_DYNAMIC_SCHEMA_APP_LEVEL_PRINT_APP_FUNCTION_WITH_APP_LEVEL_PROPERTIES_2 =
                    buildAppFunctionDocument(
                            TEST_APP_A_PKG,
                            "appPrint2",
                            "@null",
                            "activity",
                            /* addAppLevelProperties= */ true);

    /**
     * Print app function generic document as defined in the appfunctions_v2.xml of dynamic schema
     * with fewer types test app A.
     */
    public static final GenericDocument APP_A_DYNAMIC_SCHEMA_FEWER_TYPES_PRINT_APP_FUNCTION =
            new GenericDocument.Builder<>(APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION)
                    .clearProperty("parameters")
                    .clearProperty("response")
                    .clearProperty("components")
                    .build();

    /**
     * Print app function generic document as defined in the appfunctions_v2.xml of dynamic schema
     * with multiple root schemas A.
     */
    public static final GenericDocument
            APP_A_DYNAMIC_SCHEMA_MULTIPLE_ROOT_SCHEMAS_PRINT_APP_FUNCTION =
                    new GenericDocument.Builder<>(APP_A_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION)
                            .clearProperty("parameters")
                            .clearProperty("response")
                            .clearProperty("components")
                            .clearProperty("schemaMetadata")
                            .build();

    /**
     * Common schema metadata generic document as defined in the appfunctions_v2.xml at top level of
     * dynamic schema with multiple root schemas A.
     */
    public static final GenericDocument
            APP_A_DYNAMIC_SCHEMA_MULTIPLE_ROOT_SCHEMAS_COMMON_SCHEMA_METADATA =
                    new GenericDocument.Builder<>(
                                    NAMESPACE_APP_FUNCTIONS,
                                    TEST_APP_A_PKG + "/topLevelSchemaMetadata#commonSchema",
                                    "SchemaMetadata-" + TEST_APP_A_PKG)
                            .setCreationTimestampMillis(0)
                            .setPropertyString("packageName", TEST_APP_A_PKG)
                            .setPropertyString(
                                    "mobileApplicationQualifiedId",
                                    "android$apps-db/apps#" + TEST_APP_A_PKG)
                            .setPropertyString("schemaCategory", "common")
                            .setPropertyString("schemaName", "commonSchema")
                            .setPropertyLong("schemaVersion", 1)
                            .build();

    /**
     * Print app function generic document as defined in the appfunctions_v2.xml of dynamic schema
     * test app B.
     */
    public static final GenericDocument APP_B_DYNAMIC_SCHEMA_PRINT_APP_FUNCTION =
            buildAppFunctionDocument(
                    TEST_APP_B_PKG, "print1", TEST_APP_FUNCTIONS_SERVICE, "global");

    /** Updates the enabled state of the AppFunctionService for a given package. */
    public static void updateAppFunctionServiceEnabledState(
            Context context, String packageName, int newState) {
        updateAppFunctionServiceEnabledState(
                context, packageName, TEST_APP_FUNCTIONS_SERVICE, newState);
    }

    /** Updates the enabled state of the AppFunctionService for a given package. */
    public static void updateAppFunctionServiceEnabledState(
            Context context, String packageName, String serviceName, int newState) {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE);

        context.getPackageManager()
                .setComponentEnabledSetting(
                        new ComponentName(packageName, serviceName), newState, /* flags= */ 0);
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();
    }

    /** Recursively removes timestamps and parent types from a document. */
    public static GenericDocument clearTimestampsAndParentTypesInDocument(
            @NonNull GenericDocument document) {
        GenericDocument.Builder<?> builder =
                new GenericDocument.Builder<>(document)
                        .setCreationTimestampMillis(0)
                        // GenericDocument#PARENT_TYPES_SYNTHETIC_PROPERTY is hidden
                        .clearProperty("$$__AppSearch__parentTypes");

        for (String propertyName : document.getPropertyNames()) {
            Object property = document.getProperty(propertyName);
            if (property instanceof GenericDocument[] nestedDocuments) {
                GenericDocument[] clearedNestedDocuments =
                        new GenericDocument[nestedDocuments.length];

                for (int i = 0; i < nestedDocuments.length; i++) {
                    clearedNestedDocuments[i] =
                            clearTimestampsAndParentTypesInDocument(nestedDocuments[i]);
                }

                builder.setPropertyDocument(propertyName, clearedNestedDocuments);
            }
        }

        return builder.build();
    }

    /** Queries GlobalSearchSession for AppFunction documents by package name. */
    public static List<GenericDocument> searchAppFunctionsWithPackageName(String packageName)
            throws ExecutionException, InterruptedException {
        GlobalSearchSessionShim globalSearchSession =
                GlobalSearchSessionShimImpl.createGlobalSearchSessionAsync().get();

        SearchResultsShim searchResults =
                globalSearchSession.search(
                        String.format("packageName:\"%s\"", packageName),
                        new SearchSpec.Builder()
                                .addFilterNamespaces(NAMESPACE_APP_FUNCTIONS)
                                .addFilterPackageNames(INDEXER_PACKAGE_NAME)
                                .setVerbatimSearchEnabled(true)
                                .build());
        return collectAllResults(searchResults);
    }

    /** Returns a map of AppFunction documents for a package name keyed by the document ID. */
    public static Map<String, GenericDocument> searchAppFunctionDocumentsIntoMap(String packageName)
            throws ExecutionException, InterruptedException {
        Map<String, GenericDocument> appFns = new ArrayMap<>();
        for (GenericDocument document : searchAppFunctionsWithPackageName(packageName)) {
            appFns.put(document.getId(), document);
        }

        return appFns;
    }

    /** Installs an app and returns indexed App Functions */
    public static Map<String, GenericDocument> installAppAndGetAppFunctions(
            Context context, String appPath, String packageName) throws Throwable {
        installPackage(context, appPath);

        // Retry till the indexer has completed a run.
        retryAssert(
                () -> {
                    // A MobileApplication for it should be inserted.
                    GenericDocument mobileApplication =
                            searchMobileApplicationWithId(TEST_APP_A_PKG);
                    assertThat(mobileApplication).isNotNull();
                });
        return searchAppFunctionDocumentsIntoMap(packageName);
    }

    /** Asserts that mappings contains expected document, Strips timestamps and parent types. */
    public static void assertContainsAppFunctionDocument(
            Map<String, GenericDocument> appFnMap,
            String documentName,
            GenericDocument expectedDocument) {
        assertThat(clearTimestampsAndParentTypesInDocument(appFnMap.get(documentName)))
                .isEqualTo(expectedDocument);
    }

    private static GenericDocument createAppAV2PrintAppFunction() {
        return createAppAV2PrintAppFunction(
                isFlagEnabled(
                        android.app.appfunctions.flags.Flags.FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS));
    }

    private static GenericDocument createAppAV2PrintAppFunction(boolean addAppLevelProperties) {
        GenericDocument.Builder builder =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                TEST_APP_A_PKG + "/com.example.utils#print1",
                                "AppFunctionStaticMetadata-" + TEST_APP_A_PKG)
                        .setCreationTimestampMillis(0)
                        .setPropertyString("functionId", "com.example.utils#print1")
                        .setPropertyString("packageName", TEST_APP_A_PKG)
                        .setPropertyString("schemaName", "print")
                        .setPropertyString("schemaCategory", "utils")
                        .setPropertyLong("schemaVersion", 1L)
                        .setPropertyBoolean("enabledByDefault", false)
                        .setPropertyBoolean("restrictCallersWithExecuteAppFunctions", true)
                        .setPropertyLong("displayNameStringRes", 10)
                        .setPropertyString(
                                "mobileApplicationQualifiedId",
                                "android$apps-db/apps#" + TEST_APP_A_PKG);
        if (isFlagEnabled(FLAG_ENABLE_RESTRICTING_FUNCTION_CALLERS)) {
            builder.setPropertyString("accessLevel", "androidTrusted");
        }
        if (addAppLevelProperties) {
            builder.setPropertyString(
                    "serviceName", "com.android.cts.appsearch.indexertestapp.a.AppFunctionService");
            builder.setPropertyString("scope", "global");
            builder.setPropertyLong(PROPERTY_PACKAGE_NAME_HASH, TEST_APP_A_PKG.hashCode());
        } else {
            builder.setPropertyString("functionId", "com.example.utils#print1");
        }
        return builder.build();
    }

    private static GenericDocument createAppBPrintFunction() {
        return createAppBPrintFunction(
                isFlagEnabled(
                        android.app.appfunctions.flags.Flags.FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS));
    }

    private static GenericDocument createAppBPrintFunction(boolean addAppLevelProperties) {
        GenericDocument.Builder builder =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                TEST_APP_B_PKG + "/com.example.utils#print5",
                                "AppFunctionStaticMetadata-" + TEST_APP_B_PKG)
                        .setCreationTimestampMillis(0)
                        .setPropertyString("functionId", "com.example.utils#print5")
                        .setPropertyString("packageName", TEST_APP_B_PKG)
                        .setPropertyString("schemaName", "print")
                        .setPropertyString("schemaCategory", "utils")
                        .setPropertyLong("schemaVersion", 1L)
                        .setPropertyBoolean("enabledByDefault", true)
                        .setPropertyString(
                                "mobileApplicationQualifiedId",
                                "android$apps-db/apps#" + TEST_APP_B_PKG);
        if (isFlagEnabled(FLAG_ENABLE_RESTRICTING_FUNCTION_CALLERS)) {
            builder.setPropertyString("accessLevel", "androidTrusted");
        }

        if (addAppLevelProperties) {
            builder.setPropertyString("serviceName", TEST_APP_FUNCTIONS_SERVICE);
            builder.setPropertyString("scope", "global");
            builder.setPropertyLong(PROPERTY_PACKAGE_NAME_HASH, TEST_APP_B_PKG.hashCode());
        } else {
            builder.setPropertyString("functionId", "com.example.utils#print5");
        }

        return builder.build();
    }

    /**
     * Builds the generic document for print app function defined in app A with dynamic schema.
     *
     * <p>Document Fields:
     *
     * <p><b>AppFunctionStaticMetadata Document Fields:</b>
     *
     * <ul>
     *   <li>enabledByDefault (Boolean)
     *   <li>functionId (String)
     *   <li>packageName (String)
     *   <li>schemaName (String)
     *   <li>schemaCategory (String)
     *   <li>schemaVersion (Long)
     *   <li>restrictCallersWithExecuteAppFunctions (Boolean)
     *   <li>displayNameStringRes (Long)
     *   <li>mobileApplicationQualifiedId (String)
     *   <li>schemaMetadata (Document)
     *   <li>parameters (Array of Documents)
     *   <li>response (Document)
     *   <li>components (Document)
     * </ul>
     *
     * <p><b>Schema Metadata Document Fields:</b>
     *
     * <ul>
     *   <li>schemaCategory (String)
     *   <li>schemaName (String)
     *   <li>schemaVersion (Long)
     * </ul>
     *
     * <p><b>Parameter Document Fields:</b>
     *
     * <ul>
     *   <li>name (String)
     *   <li>required (Boolean)
     *   <li>schema (Document)
     * </ul>
     *
     * <p><b>Schema Document Fields for Parameters:</b>
     *
     * <ul>
     *   <li>dataType (Long)
     *   <li>documentSchemaType (String, optional)
     * </ul>
     *
     * <p><b>Response Document Fields:</b>
     *
     * <ul>
     *   <li>isNullable (Boolean)
     *   <li>schema (Document)
     * </ul>
     *
     * <p><b>Response Schema Document Fields:</b>
     *
     * <ul>
     *   <li>dataType (Long)
     *   <li>properties (Document)
     * </ul>
     *
     * <p><b>Component Document Fields:</b>
     *
     * <ul>
     *   <li>schemas (Document)
     * </ul>
     *
     * <p><b>Component Schema Document Fields:</b>
     *
     * <ul>
     *   <li>dataType (Long)
     *   <li>documentSchemaType (String)
     *   <li>properties (Document)
     * </ul>
     *
     * <p><b>Component Property Document Fields:</b>
     *
     * <ul>
     *   <li>name (String)
     *   <li>required (Boolean)
     *   <li>schema (Document)
     * </ul>
     */
    private static GenericDocument buildAppFunctionDocument(
            String packageName, String functionSuffix, String serviceName, String scope) {
        return buildAppFunctionDocument(
                packageName,
                functionSuffix,
                serviceName,
                scope,
                isFlagEnabled(
                        android.app.appfunctions.flags.Flags.FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS));
    }

    private static GenericDocument buildAppFunctionDocument(
            String packageName, String functionSuffix, String serviceName, String scope, String accessLevel) {
        return buildAppFunctionDocument(
                packageName,
                functionSuffix,
                serviceName,
                scope,
                isFlagEnabled(
                        android.app.appfunctions.flags.Flags.FLAG_ENABLE_DYNAMIC_APP_FUNCTIONS),
                accessLevel);
    }

    private static GenericDocument buildAppFunctionDocument(
            String packageName,
            String functionSuffix,
            String serviceName,
            String scope,
            boolean addAppLevelProperties) {
        return buildAppFunctionDocument(
                packageName,
                functionSuffix,
                serviceName,
                scope,
                addAppLevelProperties,
                "androidTrusted");
    }

    private static GenericDocument buildAppFunctionDocument(
            String packageName,
            String functionSuffix,
            String serviceName,
            String scope,
            boolean addAppLevelProperties,
            String accessLevel) {
        GenericDocument.Builder builder =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#" + functionSuffix,
                                "AppFunctionStaticMetadata-" + packageName)
                        .setCreationTimestampMillis(0);

        // Add properties from AppFunctionMetadata
        builder.setPropertyBoolean("enabledByDefault", true)
                .setPropertyString("functionId", "com.example.utils#" + functionSuffix)
                .setPropertyString("packageName", packageName)
                .setPropertyString("schemaName", "print")
                .setPropertyString("schemaCategory", "utils")
                .setPropertyLong("schemaVersion", 1L)
                .setPropertyBoolean("restrictCallersWithExecuteAppFunctions", false)
                .setPropertyLong("displayNameStringRes", 12)
                .setPropertyString(
                        "mobileApplicationQualifiedId", "android$apps-db/apps#" + packageName);

        if (addAppLevelProperties) {
            builder.setPropertyString(PROPERTY_SERVICE_NAME, serviceName);
            builder.setPropertyString(PROPERTY_SCOPE, scope);
            builder.setPropertyLong(PROPERTY_PACKAGE_NAME_HASH, packageName.hashCode());
            // App level functions are disabled by default.
            builder.setPropertyBoolean("enabledByDefault", !"@null".equals(serviceName));
        } else {
            builder.setPropertyString("functionId", "com.example.utils#" + functionSuffix);
        }

        if (isFlagEnabled(FLAG_ENABLE_RESTRICTING_FUNCTION_CALLERS)) {
            builder.setPropertyString("accessLevel", accessLevel);
        }

        GenericDocument schemaMetadata =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#print/schemaMetadata",
                                "SchemaMetadata-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyString("schemaCategory", "utils")
                        .setPropertyString("schemaName", "print")
                        .setPropertyLong("schemaVersion", 1)
                        .build();

        builder.setPropertyDocument("schemaMetadata", schemaMetadata);

        GenericDocument parameterSchema =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#print/parameter0/message/schema",
                                "AppFunctionSchema-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyLong("dataType", 8)
                        .setPropertyString("documentSchemaType", "string")
                        .setPropertyDocument(
                                "selfReference",
                                new GenericDocument.Builder<>(
                                                NAMESPACE_APP_FUNCTIONS,
                                                packageName
                                                        + "/com.example.utils#print/parameter0/"
                                                        + "message/schema/selfReference",
                                                "AppFunctionSchema-" + packageName)
                                        .setCreationTimestampMillis(0)
                                        .setPropertyLong("dataType", 8)
                                        .setPropertyString("documentSchemaType", "string")
                                        .build())
                        .build();
        GenericDocument parameter =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#print/parameter0/message",
                                "AppFunctionValueParameterMetadata-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyString("name", "message")
                        .setPropertyBoolean("required", true)
                        .setPropertyDocument("schema", parameterSchema)
                        .build();

        GenericDocument parameter1Schema =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#print/parameter1/message1/schema",
                                "AppFunctionSchema-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyLong("dataType", 8)
                        .setPropertyString("documentSchemaType", "string")
                        .build();
        GenericDocument parameter1 =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#print/parameter1/message1",
                                "AppFunctionValueParameterMetadata-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyString("name", "message1")
                        .setPropertyBoolean("required", true)
                        .setPropertyDocument("schema", parameter1Schema)
                        .build();

        builder.setPropertyDocument("parameters", parameter, parameter1);

        GenericDocument responsePropertySchema =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName
                                        + "/com.example.utils#print/response"
                                        + "/schema/properties0/schema",
                                "AppFunctionSchema-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyLong("dataType", 8)
                        .build();

        GenericDocument responseProperty =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName
                                        + "/com.example.utils#print/response/schema/properties0",
                                "AppFunctionValueParameterMetadata-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyString("name", "result")
                        .setPropertyBoolean("required", true)
                        .setPropertyDocument("schema", responsePropertySchema)
                        .build();

        GenericDocument responseSchema =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#print/response/schema",
                                "AppFunctionSchema-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyLong("dataType", 3)
                        .setPropertyDocument("properties", responseProperty)
                        .build();

        GenericDocument response =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#print/response",
                                "AppFunctionResponseMetadata-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyBoolean("isNullable", false)
                        .setPropertyDocument("schema", responseSchema)
                        .build();

        builder.setPropertyDocument("response", response);

        GenericDocument componentPropertySchema =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName
                                        + "/com.example.utils#print/components0"
                                        + "/schema/properties0/schema",
                                "AppFunctionSchema-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyLong("dataType", 8)
                        .build();

        GenericDocument componentProperty =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName
                                        + "/com.example.utils#print/components0/schema/properties0",
                                "AppFunctionValueParameterMetadata-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyString("name", "email")
                        .setPropertyBoolean("required", true)
                        .setPropertyDocument("schema", componentPropertySchema)
                        .build();

        GenericDocument componentSchema =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#print/components0/schema",
                                "AppFunctionSchema-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyLong("dataType", 3)
                        .setPropertyString("documentSchemaType", "object")
                        .setPropertyDocument("properties", componentProperty)
                        .build();

        GenericDocument components =
                new GenericDocument.Builder<>(
                                NAMESPACE_APP_FUNCTIONS,
                                packageName + "/com.example.utils#print/components0",
                                "AppFunctionComponentMetadata-" + packageName)
                        .setCreationTimestampMillis(0)
                        .setPropertyDocument("schemas", componentSchema)
                        .build();

        builder.setPropertyDocument("components", components);

        return builder.build();
    }

    private AppFunctionTestUtils() {}
}
