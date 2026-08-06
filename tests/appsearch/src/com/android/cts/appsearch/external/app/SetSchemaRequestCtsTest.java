/*
 * Copyright 2021 The Android Open Source Project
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

package android.app.appsearch.cts.app;


import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.app.appsearch.AppSearchSchema;
import android.app.appsearch.GenericDocument;
import android.app.appsearch.Migrator;
import android.app.appsearch.PackageIdentifier;
import android.app.appsearch.PropertyPath;
import android.app.appsearch.SchemaVisibilityConfig;
import android.app.appsearch.SetSchemaRequest;
import android.app.appsearch.testutil.AppSearchEmail;
import android.app.appsearch.testutil.AppSearchTestUtils;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.util.ArrayMap;

import com.android.appsearch.flags.Flags;

import com.google.common.collect.ImmutableSet;

import org.jspecify.annotations.NonNull;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SetSchemaRequestCtsTest {
    @Rule public final RuleChain mRuleChain = AppSearchTestUtils.createCommonTestRules();

    @Test
    public void testBuildSetSchemaRequest() {
        AppSearchSchema.StringPropertyConfig prop1 =
                new AppSearchSchema.StringPropertyConfig.Builder("prop1")
                        .setCardinality(AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(
                                AppSearchSchema.StringPropertyConfig.INDEXING_TYPE_PREFIXES)
                        .setTokenizerType(AppSearchSchema.StringPropertyConfig.TOKENIZER_TYPE_PLAIN)
                        .build();
        AppSearchSchema schema1 = new AppSearchSchema.Builder("type1").addProperty(prop1).build();
        AppSearchSchema schema2 = new AppSearchSchema.Builder("type2").addProperty(prop1).build();
        AppSearchSchema schema3 = new AppSearchSchema.Builder("type3").addProperty(prop1).build();
        AppSearchSchema schema4 = new AppSearchSchema.Builder("type4").addProperty(prop1).build();

        PackageIdentifier packageIdentifier =
                new PackageIdentifier("com.package.foo", new byte[] {100});

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1, schema2)
                        .addSchemas(Arrays.asList(schema3, schema4))
                        .setSchemaTypeDisplayedBySystem("type2", /* displayed= */ false)
                        .setSchemaTypeVisibilityForPackage(
                                "type1", /* visible= */ true, packageIdentifier)
                        .setForceOverride(true)
                        .setVersion(142857)
                        .build();

        assertThat(request.getSchemas()).containsExactly(schema1, schema2, schema3, schema4);
        assertThat(request.getSchemasNotDisplayedBySystem()).containsExactly("type2");

        assertThat(request.getSchemasVisibleToPackages())
                .containsExactly("type1", Collections.singleton(packageIdentifier));
        assertThat(request.getVersion()).isEqualTo(142857);
        assertThat(request.isForceOverride()).isTrue();
    }

    @Test
    public void testSetSchema_privateComputeCoreUidAccess() {
        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(AppSearchEmail.SCHEMA)
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                AppSearchEmail.SCHEMA_TYPE,
                                ImmutableSet.of(SetSchemaRequest.PRIVATE_COMPUTE_CORE_UID_ACCESS))
                        .build();

        assertThat(request.getRequiredPermissionsForSchemaTypeVisibility())
                .containsEntry(
                        AppSearchEmail.SCHEMA_TYPE,
                        ImmutableSet.of(
                                ImmutableSet.of(SetSchemaRequest.PRIVATE_COMPUTE_CORE_UID_ACCESS)));
    }

    @Test
    public void testSetSchemaRequestTypeChanges() {
        AppSearchSchema.StringPropertyConfig requiredProp =
                new AppSearchSchema.StringPropertyConfig.Builder("prop1")
                        .setCardinality(AppSearchSchema.PropertyConfig.CARDINALITY_REQUIRED)
                        .setIndexingType(
                                AppSearchSchema.StringPropertyConfig.INDEXING_TYPE_PREFIXES)
                        .setTokenizerType(AppSearchSchema.StringPropertyConfig.TOKENIZER_TYPE_PLAIN)
                        .build();
        AppSearchSchema schema1 =
                new AppSearchSchema.Builder("type1").addProperty(requiredProp).build();
        AppSearchSchema schema2 =
                new AppSearchSchema.Builder("type2").addProperty(requiredProp).build();
        AppSearchSchema schema3 =
                new AppSearchSchema.Builder("type3").addProperty(requiredProp).build();

        Migrator expectedMigrator1 = new NoOpMigrator();
        Migrator expectedMigrator2 = new NoOpMigrator();
        Migrator expectedMigrator3 = new NoOpMigrator();
        Map<String, Migrator> migratorMap = new ArrayMap<>();
        migratorMap.put("type1", expectedMigrator1);
        migratorMap.put("type2", expectedMigrator2);

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1, schema2, schema3)
                        .setForceOverride(/* forceOverride= */ true)
                        .setMigrators(migratorMap)
                        .setMigrator("type3", expectedMigrator3)
                        .build();

        assertThat(request.isForceOverride()).isTrue();
        Map<String, Migrator> expectedMigratorMap = new ArrayMap<>();
        expectedMigratorMap.put("type1", expectedMigrator1);
        expectedMigratorMap.put("type2", expectedMigrator2);
        expectedMigratorMap.put("type3", expectedMigrator3);
        assertThat(request.getMigrators()).containsExactlyEntriesIn(expectedMigratorMap);
    }

    @Test
    public void testInvalidSchemaReferences_fromDisplayedBySystem() {
        IllegalArgumentException expected =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new SetSchemaRequest.Builder()
                                        .setSchemaTypeDisplayedBySystem("InvalidSchema", false)
                                        .build());
        assertThat(expected).hasMessageThat().contains("referenced, but were not added");
    }

    @Test
    public void testInvalidSchemaReferences_fromPackageVisibility() {
        IllegalArgumentException expected =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new SetSchemaRequest.Builder()
                                        .setSchemaTypeVisibilityForPackage(
                                                "InvalidSchema",
                                                /* visible= */ true,
                                                new PackageIdentifier(
                                                        "com.foo.package",
                                                        /* sha256Certificate= */ new byte[] {}))
                                        .build());
        assertThat(expected).hasMessageThat().contains("referenced, but were not added");
    }

    @Test
    public void testInvalidSchemaReferences_fromPubliclyVisible() {
        IllegalArgumentException expected =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new SetSchemaRequest.Builder()
                                        .setPubliclyVisibleSchema(
                                                "InvalidSchema",
                                                new PackageIdentifier(
                                                        "com.foo.package",
                                                        /* sha256Certificate= */ new byte[] {}))
                                        .build());
        assertThat(expected).hasMessageThat().contains("referenced, but were not added");
    }

    @Test
    public void testInvalidSchemaReferences_fromVisibleToConfigs() {
        byte[] sha256cert1 = new byte[32];
        PackageIdentifier packageIdentifier1 = new PackageIdentifier("Email", sha256cert1);
        SchemaVisibilityConfig config =
                new SchemaVisibilityConfig.Builder()
                        .addAllowedPackage(packageIdentifier1)
                        .addRequiredPermissions(
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA))
                        .build();

        IllegalArgumentException expected =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new SetSchemaRequest.Builder()
                                        .addSchemaTypeVisibleToConfig("InvalidSchema", config)
                                        .build());
        assertThat(expected).hasMessageThat().contains("referenced, but were not added");
    }

    @Test
    public void testSetSchemaTypeDisplayedBySystem_displayed() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        // By default, the schema is displayed.
        SetSchemaRequest request = new SetSchemaRequest.Builder().addSchemas(schema).build();
        assertThat(request.getSchemasNotDisplayedBySystem()).isEmpty();

        request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .setSchemaTypeDisplayedBySystem("Schema", true)
                        .build();
        assertThat(request.getSchemasNotDisplayedBySystem()).isEmpty();
    }

    @Test
    public void testSetSchemaTypeDisplayedBySystem_notDisplayed() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();
        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .setSchemaTypeDisplayedBySystem("Schema", false)
                        .build();
        assertThat(request.getSchemasNotDisplayedBySystem()).containsExactly("Schema");
    }

    @Test
    public void testSetSchemaTypeVisibleForPermissions() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        // By default, the schema is displayed.
        SetSchemaRequest request = new SetSchemaRequest.Builder().addSchemas(schema).build();
        assertThat(request.getRequiredPermissionsForSchemaTypeVisibility()).isEmpty();

        SetSchemaRequest.Builder setSchemaRequestBuilder =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Schema",
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_SMS, SetSchemaRequest.READ_CALENDAR))
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Schema",
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA));

        request = setSchemaRequestBuilder.build();

        assertThat(request.getRequiredPermissionsForSchemaTypeVisibility())
                .containsExactly(
                        "Schema",
                        ImmutableSet.of(
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_SMS, SetSchemaRequest.READ_CALENDAR),
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA)));
    }

    @Test
    public void testClearSchemaTypeVisibleForPermissions() {
        SetSchemaRequest.Builder setSchemaRequestBuilder =
                new SetSchemaRequest.Builder()
                        .addSchemas(
                                new AppSearchSchema.Builder("Schema1").build(),
                                new AppSearchSchema.Builder("Schema2").build())
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Schema1",
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_SMS, SetSchemaRequest.READ_CALENDAR))
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Schema1",
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA))
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Schema2", ImmutableSet.of(SetSchemaRequest.READ_EXTERNAL_STORAGE));

        SetSchemaRequest request = setSchemaRequestBuilder.build();

        assertThat(request.getRequiredPermissionsForSchemaTypeVisibility())
                .containsExactly(
                        "Schema1",
                                ImmutableSet.of(
                                        ImmutableSet.of(
                                                SetSchemaRequest.READ_SMS,
                                                SetSchemaRequest.READ_CALENDAR),
                                        ImmutableSet.of(
                                                SetSchemaRequest.READ_HOME_APP_SEARCH_DATA)),
                        "Schema2",
                                ImmutableSet.of(
                                        ImmutableSet.of(SetSchemaRequest.READ_EXTERNAL_STORAGE)));

        // Clear the permissions in the builder
        setSchemaRequestBuilder.clearRequiredPermissionsForSchemaTypeVisibility("Schema1");

        // New object should be updated
        assertThat(setSchemaRequestBuilder.build().getRequiredPermissionsForSchemaTypeVisibility())
                .containsExactly(
                        "Schema2",
                        ImmutableSet.of(ImmutableSet.of(SetSchemaRequest.READ_EXTERNAL_STORAGE)));

        // Old object should remain unchanged
        assertThat(request.getRequiredPermissionsForSchemaTypeVisibility())
                .containsExactly(
                        "Schema1",
                                ImmutableSet.of(
                                        ImmutableSet.of(
                                                SetSchemaRequest.READ_SMS,
                                                SetSchemaRequest.READ_CALENDAR),
                                        ImmutableSet.of(
                                                SetSchemaRequest.READ_HOME_APP_SEARCH_DATA)),
                        "Schema2",
                                ImmutableSet.of(
                                        ImmutableSet.of(SetSchemaRequest.READ_EXTERNAL_STORAGE)));
    }

    @Test
    public void testSchemaTypeVisibilityForPackage_visible() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        // By default, the schema is not visible.
        SetSchemaRequest request = new SetSchemaRequest.Builder().addSchemas(schema).build();
        assertThat(request.getSchemasVisibleToPackages()).isEmpty();

        PackageIdentifier packageIdentifier =
                new PackageIdentifier("com.package.foo", new byte[] {100});

        request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .setSchemaTypeVisibilityForPackage(
                                "Schema", /* visible= */ true, packageIdentifier)
                        .build();
        assertThat(request.getSchemasVisibleToPackages())
                .containsExactly("Schema", Collections.singleton(packageIdentifier));
    }

    @Test
    public void testSchemaTypeVisibilityForPackage_notVisible() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .setSchemaTypeVisibilityForPackage(
                                "Schema",
                                /* visible= */ false,
                                new PackageIdentifier(
                                        "com.package.foo", /* sha256Certificate= */ new byte[] {}))
                        .build();
        assertThat(request.getSchemasVisibleToPackages()).isEmpty();
    }

    @Test
    public void testSchemaTypeVisibilityForPackage_deduped() throws Exception {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        PackageIdentifier packageIdentifier =
                new PackageIdentifier("com.package.foo", new byte[] {100});

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        // Set it visible for "Schema"
                        .setSchemaTypeVisibilityForPackage(
                                "Schema", /* visible= */ true, packageIdentifier)
                        // Set it visible for "Schema" again, which should be a no-op
                        .setSchemaTypeVisibilityForPackage(
                                "Schema", /* visible= */ true, packageIdentifier)
                        .build();
        assertThat(request.getSchemasVisibleToPackages())
                .containsExactly("Schema", Collections.singleton(packageIdentifier));
    }

    @Test
    public void testSchemaTypeVisibilityForPackage_removed() throws Exception {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        // First set it as visible
                        .setSchemaTypeVisibilityForPackage(
                                "Schema",
                                /* visible= */ true,
                                new PackageIdentifier(
                                        "com.package.foo",
                                        /* sha256Certificate= */ new byte[] {100}))
                        // Then make it not visible
                        .setSchemaTypeVisibilityForPackage(
                                "Schema",
                                /* visible= */ false,
                                new PackageIdentifier(
                                        "com.package.foo",
                                        /* sha256Certificate= */ new byte[] {100}))
                        .build();

        // Nothing should be visible.
        assertThat(request.getSchemasVisibleToPackages()).isEmpty();
    }

    @Test
    public void testPubliclyVisibleSchemaType() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        PackageIdentifier packageIdentifier =
                new PackageIdentifier("com.package.foo", /* sha256Certificate= */ new byte[] {});
        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .setPubliclyVisibleSchema("Schema", packageIdentifier)
                        .build();
        assertThat(request.getPubliclyVisibleSchemas())
                .containsExactly("Schema", packageIdentifier);
    }

    @Test
    public void testPubliclyVisibleSchemaType_removal() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        PackageIdentifier packageIdentifier =
                new PackageIdentifier("com.package.foo", /* sha256Certificate= */ new byte[] {});
        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .setPubliclyVisibleSchema("Schema", packageIdentifier)
                        .build();
        assertThat(request.getPubliclyVisibleSchemas())
                .containsExactly("Schema", packageIdentifier);

        // Removed Schema
        request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .setPubliclyVisibleSchema("Schema", packageIdentifier)
                        .setPubliclyVisibleSchema("Schema", null)
                        .build();
        assertThat(request.getPubliclyVisibleSchemas()).isEmpty();
    }

    @Test
    public void testPubliclyVisibleSchemaType_deduped() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        PackageIdentifier packageIdentifier =
                new PackageIdentifier("com.package.foo", /* sha256Certificate= */ new byte[] {});
        PackageIdentifier packageIdentifier2 =
                new PackageIdentifier("com.package.bar", /* sha256Certificate= */ new byte[] {});
        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .setPubliclyVisibleSchema("Schema", packageIdentifier)
                        .build();
        assertThat(request.getPubliclyVisibleSchemas())
                .containsExactly("Schema", packageIdentifier);

        // Deduped schema
        request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .setPubliclyVisibleSchema("Schema", packageIdentifier2)
                        .setPubliclyVisibleSchema("Schema", packageIdentifier)
                        .build();
        assertThat(request.getPubliclyVisibleSchemas())
                .containsExactly("Schema", packageIdentifier);
    }

    @Test
    public void testSetSchemaTypeVisibleForConfigs() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        PackageIdentifier packageIdentifier1 =
                new PackageIdentifier("com.package.foo", new byte[] {100});
        PackageIdentifier packageIdentifier2 =
                new PackageIdentifier("com.package.bar", new byte[] {100});

        SchemaVisibilityConfig config1 =
                new SchemaVisibilityConfig.Builder()
                        .addAllowedPackage(packageIdentifier1)
                        .addRequiredPermissions(
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA))
                        .build();
        SchemaVisibilityConfig config2 =
                new SchemaVisibilityConfig.Builder()
                        .addAllowedPackage(packageIdentifier2)
                        .addRequiredPermissions(
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_HOME_APP_SEARCH_DATA,
                                        SetSchemaRequest.READ_CALENDAR))
                        .build();

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .addSchemaTypeVisibleToConfig("Schema", config1)
                        .addSchemaTypeVisibleToConfig("Schema", config2)
                        .build();

        assertThat(request.getSchemasVisibleToConfigs())
                .containsExactly("Schema", ImmutableSet.of(config1, config2));
    }

    @Test
    public void testClearSchemaTypeVisibleForConfigs() {
        AppSearchSchema schema = new AppSearchSchema.Builder("Schema").build();

        PackageIdentifier packageIdentifier1 =
                new PackageIdentifier("com.package.foo", new byte[] {100});
        PackageIdentifier packageIdentifier2 =
                new PackageIdentifier("com.package.bar", new byte[] {100});

        SchemaVisibilityConfig config1 =
                new SchemaVisibilityConfig.Builder()
                        .addAllowedPackage(packageIdentifier1)
                        .addRequiredPermissions(
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA))
                        .build();
        SchemaVisibilityConfig config2 =
                new SchemaVisibilityConfig.Builder()
                        .addAllowedPackage(packageIdentifier2)
                        .addRequiredPermissions(
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_HOME_APP_SEARCH_DATA,
                                        SetSchemaRequest.READ_CALENDAR))
                        .build();

        SetSchemaRequest.Builder builder =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema)
                        .addSchemaTypeVisibleToConfig("Schema", config1)
                        .addSchemaTypeVisibleToConfig("Schema", config2);

        SetSchemaRequest original = builder.build();
        assertThat(original.getSchemasVisibleToConfigs())
                .containsExactly("Schema", ImmutableSet.of(config1, config2));

        builder.clearSchemaTypeVisibleToConfigs("Schema");
        SetSchemaRequest rebuild = builder.build();

        // rebuild has empty visible to configs
        assertThat(rebuild.getSchemasVisibleToConfigs()).isEmpty();
        // original keep in the same state
        assertThat(original.getSchemasVisibleToConfigs())
                .containsExactly("Schema", ImmutableSet.of(config1, config2));
    }

    @Test
    public void testSetVersion() {
        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new SetSchemaRequest.Builder()
                                        .addSchemas(AppSearchEmail.SCHEMA)
                                        .setVersion(0)
                                        .build());
        assertThat(exception).hasMessageThat().contains("Version must be a positive number");
        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(AppSearchEmail.SCHEMA)
                        .setVersion(1)
                        .build();
        assertThat(request.getVersion()).isEqualTo(1);
    }

    @Test
    public void testSetVersion_emptyDb() {
        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> new SetSchemaRequest.Builder().setVersion(135).build());
        assertThat(exception)
                .hasMessageThat()
                .contains("Cannot set version to the request if schema is empty.");
    }

    @Test
    public void testRebuild() {
        byte[] sha256cert1 = new byte[32];
        byte[] sha256cert2 = new byte[32];
        Arrays.fill(sha256cert1, (byte) 1);
        Arrays.fill(sha256cert2, (byte) 2);
        PackageIdentifier packageIdentifier1 = new PackageIdentifier("Email", sha256cert1);
        PackageIdentifier packageIdentifier2 = new PackageIdentifier("Email", sha256cert2);
        AppSearchSchema schema1 =
                new AppSearchSchema.Builder("Email1")
                        .addProperty(
                                new AppSearchSchema.StringPropertyConfig.Builder("subject")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setIndexingType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .INDEXING_TYPE_PREFIXES)
                                        .setTokenizerType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .TOKENIZER_TYPE_PLAIN)
                                        .build())
                        .build();
        AppSearchSchema schema2 =
                new AppSearchSchema.Builder("Email2")
                        .addProperty(
                                new AppSearchSchema.StringPropertyConfig.Builder("subject")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setIndexingType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .INDEXING_TYPE_PREFIXES)
                                        .setTokenizerType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .TOKENIZER_TYPE_PLAIN)
                                        .build())
                        .build();

        SetSchemaRequest.Builder builder =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1)
                        .setVersion(37)
                        .setSchemaTypeDisplayedBySystem("Email1", /* displayed= */ false)
                        .setSchemaTypeVisibilityForPackage(
                                "Email1", /* visible= */ true, packageIdentifier1)
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Email1",
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_SMS, SetSchemaRequest.READ_CALENDAR))
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Email1",
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA));

        SetSchemaRequest original = builder.build();
        SetSchemaRequest rebuild =
                builder.addSchemas(schema2)
                        .setVersion(42)
                        .setSchemaTypeDisplayedBySystem("Email2", /* displayed= */ false)
                        .setSchemaTypeVisibilityForPackage(
                                "Email2", /* visible= */ true, packageIdentifier2)
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Email2",
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_CONTACTS,
                                        SetSchemaRequest.READ_EXTERNAL_STORAGE))
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Email2",
                                ImmutableSet.of(SetSchemaRequest.READ_ASSISTANT_APP_SEARCH_DATA))
                        .build();

        assertThat(original.getSchemas()).containsExactly(schema1);
        assertThat(original.getVersion()).isEqualTo(37);
        assertThat(original.getSchemasNotDisplayedBySystem()).containsExactly("Email1");
        assertThat(original.getSchemasVisibleToPackages())
                .containsExactly("Email1", ImmutableSet.of(packageIdentifier1));
        assertThat(original.getRequiredPermissionsForSchemaTypeVisibility())
                .containsExactly(
                        "Email1",
                        ImmutableSet.of(
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_SMS, SetSchemaRequest.READ_CALENDAR),
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA)));

        assertThat(rebuild.getSchemas()).containsExactly(schema1, schema2);
        assertThat(rebuild.getVersion()).isEqualTo(42);
        assertThat(rebuild.getSchemasNotDisplayedBySystem()).containsExactly("Email1", "Email2");
        assertThat(rebuild.getSchemasVisibleToPackages())
                .containsExactly(
                        "Email1", ImmutableSet.of(packageIdentifier1),
                        "Email2", ImmutableSet.of(packageIdentifier2));
        assertThat(rebuild.getRequiredPermissionsForSchemaTypeVisibility())
                .containsExactly(
                        "Email1",
                        ImmutableSet.of(
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_SMS, SetSchemaRequest.READ_CALENDAR),
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA)),
                        "Email2",
                        ImmutableSet.of(
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_CONTACTS,
                                        SetSchemaRequest.READ_EXTERNAL_STORAGE),
                                ImmutableSet.of(SetSchemaRequest.READ_ASSISTANT_APP_SEARCH_DATA)));
    }

    @Test
    public void testRebuild_visibleConfigs() {
        byte[] sha256cert1 = new byte[32];
        byte[] sha256cert2 = new byte[32];
        Arrays.fill(sha256cert1, (byte) 1);
        Arrays.fill(sha256cert2, (byte) 2);
        PackageIdentifier packageIdentifier1 = new PackageIdentifier("Email", sha256cert1);
        PackageIdentifier packageIdentifier2 = new PackageIdentifier("Email", sha256cert2);

        SchemaVisibilityConfig config1 =
                new SchemaVisibilityConfig.Builder()
                        .addAllowedPackage(packageIdentifier1)
                        .addRequiredPermissions(
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA))
                        .build();
        SchemaVisibilityConfig config2 =
                new SchemaVisibilityConfig.Builder()
                        .addAllowedPackage(packageIdentifier2)
                        .addRequiredPermissions(
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_HOME_APP_SEARCH_DATA,
                                        SetSchemaRequest.READ_CALENDAR))
                        .build();

        AppSearchSchema schema1 =
                new AppSearchSchema.Builder("Email1")
                        .addProperty(
                                new AppSearchSchema.StringPropertyConfig.Builder("subject")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setIndexingType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .INDEXING_TYPE_PREFIXES)
                                        .setTokenizerType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .TOKENIZER_TYPE_PLAIN)
                                        .build())
                        .build();
        AppSearchSchema schema2 =
                new AppSearchSchema.Builder("Email2")
                        .addProperty(
                                new AppSearchSchema.StringPropertyConfig.Builder("subject")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setIndexingType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .INDEXING_TYPE_PREFIXES)
                                        .setTokenizerType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .TOKENIZER_TYPE_PLAIN)
                                        .build())
                        .build();

        SetSchemaRequest.Builder builder =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1)
                        .addSchemaTypeVisibleToConfig("Email1", config1);

        SetSchemaRequest original = builder.build();
        SetSchemaRequest rebuild =
                builder.addSchemas(schema2).addSchemaTypeVisibleToConfig("Email2", config2).build();

        assertThat(original.getSchemas()).containsExactly(schema1);
        assertThat(original.getSchemasVisibleToConfigs())
                .containsExactly("Email1", ImmutableSet.of(config1));

        assertThat(rebuild.getSchemas()).containsExactly(schema1, schema2);
        assertThat(rebuild.getSchemasVisibleToConfigs())
                .containsExactly(
                        "Email1", ImmutableSet.of(config1),
                        "Email2", ImmutableSet.of(config2));
    }

    @Test
    public void testSetVisibility_publicVisibility_rebuild() {
        byte[] sha256cert1 = new byte[32];
        byte[] sha256cert2 = new byte[32];
        Arrays.fill(sha256cert1, (byte) 1);
        Arrays.fill(sha256cert2, (byte) 2);
        PackageIdentifier packageIdentifier1 = new PackageIdentifier("Email", sha256cert1);
        PackageIdentifier packageIdentifier2 = new PackageIdentifier("Email", sha256cert2);
        AppSearchSchema schema1 = new AppSearchSchema.Builder("Email1").build();
        AppSearchSchema schema2 = new AppSearchSchema.Builder("Email2").build();

        SetSchemaRequest.Builder builder =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1)
                        .setPubliclyVisibleSchema("Email1", packageIdentifier1);

        SetSchemaRequest original = builder.build();
        SetSchemaRequest rebuild =
                builder.addSchemas(schema2)
                        .setPubliclyVisibleSchema("Email2", packageIdentifier2)
                        .build();

        assertThat(original.getSchemas()).containsExactly(schema1);
        assertThat(original.getPubliclyVisibleSchemas())
                .containsExactly("Email1", packageIdentifier1);

        assertThat(rebuild.getSchemas()).containsExactly(schema1, schema2);
        assertThat(original.getPubliclyVisibleSchemas())
                .containsExactly("Email1", packageIdentifier1);
    }

    @Test
    public void getAndModify() {
        byte[] sha256cert1 = new byte[32];
        byte[] sha256cert2 = new byte[32];
        Arrays.fill(sha256cert1, (byte) 1);
        Arrays.fill(sha256cert2, (byte) 2);
        PackageIdentifier packageIdentifier1 = new PackageIdentifier("Email", sha256cert1);
        PackageIdentifier packageIdentifier2 = new PackageIdentifier("Email", sha256cert2);
        AppSearchSchema schema1 =
                new AppSearchSchema.Builder("Email1")
                        .addProperty(
                                new AppSearchSchema.StringPropertyConfig.Builder("subject")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setIndexingType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .INDEXING_TYPE_PREFIXES)
                                        .setTokenizerType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .TOKENIZER_TYPE_PLAIN)
                                        .build())
                        .build();

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1)
                        .setVersion(37)
                        .setSchemaTypeDisplayedBySystem("Email1", /* displayed= */ false)
                        .setSchemaTypeVisibilityForPackage(
                                "Email1", /* visible= */ true, packageIdentifier1)
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Email1",
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_SMS, SetSchemaRequest.READ_CALENDAR))
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "Email1",
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA))
                        .build();

        // get the visibility setting and modify the output object.
        // skip getSchemasNotDisplayedBySystem and getPubliclyVisibleSchemas since they return
        // unmodifiable objects.
        request.getSchemasVisibleToPackages().put("Email2", ImmutableSet.of(packageIdentifier2));
        request.getRequiredPermissionsForSchemaTypeVisibility()
                .put("Email2", ImmutableSet.of(ImmutableSet.of(SetSchemaRequest.READ_CALENDAR)));

        // verify we still get the original object.
        assertThat(request.getSchemasVisibleToPackages())
                .containsExactly("Email1", ImmutableSet.of(packageIdentifier1));
        assertThat(request.getRequiredPermissionsForSchemaTypeVisibility())
                .containsExactly(
                        "Email1",
                        ImmutableSet.of(
                                ImmutableSet.of(
                                        SetSchemaRequest.READ_SMS, SetSchemaRequest.READ_CALENDAR),
                                ImmutableSet.of(SetSchemaRequest.READ_HOME_APP_SEARCH_DATA)));
    }

    @Test
    public void testVerbatimTokenizerType() {
        AppSearchSchema.StringPropertyConfig prop1 =
                new AppSearchSchema.StringPropertyConfig.Builder("prop1")
                        .setCardinality(AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(
                                AppSearchSchema.StringPropertyConfig.INDEXING_TYPE_PREFIXES)
                        .setTokenizerType(
                                AppSearchSchema.StringPropertyConfig.TOKENIZER_TYPE_VERBATIM)
                        .build();
        AppSearchSchema schema1 = new AppSearchSchema.Builder("type1").addProperty(prop1).build();

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1)
                        .setForceOverride(true)
                        .setVersion(142857)
                        .build();
        AppSearchSchema[] schemas = request.getSchemas().toArray(new AppSearchSchema[0]);
        assertThat(schemas).hasLength(1);
        List<AppSearchSchema.PropertyConfig> properties = schemas[0].getProperties();
        assertThat(properties).hasSize(1);
        assertThat(((AppSearchSchema.StringPropertyConfig) properties.get(0)).getTokenizerType())
                .isEqualTo(AppSearchSchema.StringPropertyConfig.TOKENIZER_TYPE_VERBATIM);
    }

    @Test
    public void testRfc822TokenizerType() {
        AppSearchSchema.StringPropertyConfig prop1 =
                new AppSearchSchema.StringPropertyConfig.Builder("prop1")
                        .setCardinality(AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(
                                AppSearchSchema.StringPropertyConfig.INDEXING_TYPE_PREFIXES)
                        .setTokenizerType(
                                AppSearchSchema.StringPropertyConfig.TOKENIZER_TYPE_RFC822)
                        .build();
        AppSearchSchema schema1 = new AppSearchSchema.Builder("type1").addProperty(prop1).build();

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1)
                        .setForceOverride(true)
                        .setVersion(142857)
                        .build();
        AppSearchSchema[] schemas = request.getSchemas().toArray(new AppSearchSchema[0]);
        assertThat(schemas).hasLength(1);
        List<AppSearchSchema.PropertyConfig> properties = schemas[0].getProperties();
        assertThat(properties).hasSize(1);
        assertThat(((AppSearchSchema.StringPropertyConfig) properties.get(0)).getTokenizerType())
                .isEqualTo(AppSearchSchema.StringPropertyConfig.TOKENIZER_TYPE_RFC822);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_ADDITIONAL_BUILDER_COPY_CONSTRUCTORS)
    public void testSetSchemaRequestBuilder_copyConstructor() {
        AppSearchSchema.StringPropertyConfig prop1 =
                new AppSearchSchema.StringPropertyConfig.Builder("prop1")
                        .setCardinality(AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(
                                AppSearchSchema.StringPropertyConfig.INDEXING_TYPE_PREFIXES)
                        .setTokenizerType(AppSearchSchema.StringPropertyConfig.TOKENIZER_TYPE_PLAIN)
                        .build();
        AppSearchSchema schema1 = new AppSearchSchema.Builder("type1").addProperty(prop1).build();
        AppSearchSchema schema2 = new AppSearchSchema.Builder("type2").addProperty(prop1).build();
        AppSearchSchema schema3 = new AppSearchSchema.Builder("type3").addProperty(prop1).build();
        AppSearchSchema schema4 = new AppSearchSchema.Builder("type4").addProperty(prop1).build();

        PackageIdentifier packageIdentifier =
                new PackageIdentifier("com.package.foo", new byte[] {100});

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1, schema2)
                        .addSchemas(Arrays.asList(schema3, schema4))
                        .setSchemaTypeDisplayedBySystem("type2", /* displayed= */ false)
                        .setSchemaTypeVisibilityForPackage(
                                "type1", /* visible= */ true, packageIdentifier)
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "type3", Collections.singleton(SetSchemaRequest.READ_CONTACTS))
                        .setPubliclyVisibleSchema("type4", packageIdentifier)
                        .addSchemaTypeVisibleToConfig(
                                "type1", new SchemaVisibilityConfig.Builder().build())
                        .setMigrator("type2", new NoOpMigrator())
                        .setForceOverride(true)
                        .setVersion(142857)
                        .build();

        SetSchemaRequest requestCopy = new SetSchemaRequest.Builder(request).build();
        assertThat(requestCopy.getSchemas()).isEqualTo(request.getSchemas());
        assertThat(requestCopy.getSchemasNotDisplayedBySystem())
                .isEqualTo(request.getSchemasNotDisplayedBySystem());
        assertThat(requestCopy.getSchemasVisibleToPackages())
                .isEqualTo(request.getSchemasVisibleToPackages());
        assertThat(requestCopy.getRequiredPermissionsForSchemaTypeVisibility())
                .isEqualTo(request.getRequiredPermissionsForSchemaTypeVisibility());
        assertThat(requestCopy.getPubliclyVisibleSchemas())
                .isEqualTo(request.getPubliclyVisibleSchemas());
        assertThat(requestCopy.getSchemasVisibleToConfigs())
                .isEqualTo(request.getSchemasVisibleToConfigs());
        assertThat(requestCopy.getMigrators()).isEqualTo(request.getMigrators());
        assertThat(requestCopy.getVersion()).isEqualTo(request.getVersion());
        assertThat(requestCopy.isForceOverride()).isEqualTo(request.isForceOverride());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_ADDITIONAL_BUILDER_COPY_CONSTRUCTORS)
    public void testSetSchemaRequestBuilder_copyConstructor_usesDeepCopies() {
        // Previously, the copy constructor did not make deep copies of all fields, so modifying the
        // builder could affect the request that the builder was created from
        AppSearchSchema.StringPropertyConfig prop1 =
                new AppSearchSchema.StringPropertyConfig.Builder("prop1")
                        .setCardinality(AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                        .setIndexingType(
                                AppSearchSchema.StringPropertyConfig.INDEXING_TYPE_PREFIXES)
                        .setTokenizerType(AppSearchSchema.StringPropertyConfig.TOKENIZER_TYPE_PLAIN)
                        .build();
        AppSearchSchema schema1 = new AppSearchSchema.Builder("type1").addProperty(prop1).build();
        AppSearchSchema schema2 = new AppSearchSchema.Builder("type2").addProperty(prop1).build();
        AppSearchSchema schema3 = new AppSearchSchema.Builder("type3").addProperty(prop1).build();
        AppSearchSchema schema4 = new AppSearchSchema.Builder("type4").addProperty(prop1).build();

        PackageIdentifier packageIdentifier =
                new PackageIdentifier("com.package.foo", new byte[] {100});

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1, schema2, schema3, schema4)
                        .setSchemaTypeVisibilityForPackage(
                                "type1", /* visible= */ true, packageIdentifier)
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "type3", Collections.singleton(SetSchemaRequest.READ_CONTACTS))
                        .addSchemaTypeVisibleToConfig(
                                "type1", new SchemaVisibilityConfig.Builder().build())
                        .build();

        PackageIdentifier otherPackageIdentifier =
                new PackageIdentifier("com.package.bar", new byte[] {100});

        // Create a copy builder and modify the visibility settings
        SetSchemaRequest.Builder unused =
                new SetSchemaRequest.Builder(request)
                        .setSchemaTypeVisibilityForPackage(
                                "type1", /* visible= */ true, otherPackageIdentifier)
                        .addRequiredPermissionsForSchemaTypeVisibility(
                                "type3", Collections.singleton(SetSchemaRequest.READ_SMS))
                        .addSchemaTypeVisibleToConfig(
                                "type1",
                                new SchemaVisibilityConfig.Builder()
                                        .addAllowedPackage(otherPackageIdentifier)
                                        .build());

        // Validate that changing the copy builder did not affect the original request
        assertThat(request.getSchemasVisibleToPackages())
                .containsExactly("type1", Collections.singleton(packageIdentifier));
        assertThat(request.getRequiredPermissionsForSchemaTypeVisibility())
                .containsExactly(
                        "type3",
                        Collections.singleton(
                                Collections.singleton(SetSchemaRequest.READ_CONTACTS)));
        assertThat(request.getSchemasVisibleToConfigs())
                .containsExactly(
                        "type1",
                        Collections.singleton(new SchemaVisibilityConfig.Builder().build()));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_ADDITIONAL_BUILDER_COPY_CONSTRUCTORS)
    public void testSetSchemaRequestBuilder_clearSchemas() {
        AppSearchSchema schema1 = new AppSearchSchema.Builder("type1").build();
        AppSearchSchema schema2 = new AppSearchSchema.Builder("type2").build();
        SetSchemaRequest request =
                new SetSchemaRequest.Builder().addSchemas(schema1, schema2).clearSchemas().build();
        assertThat(request.getSchemas()).isEmpty();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_ADDITIONAL_BUILDER_COPY_CONSTRUCTORS)
    public void testSetSchemaRequestBuilder_clearMigrators() {
        AppSearchSchema schema1 = new AppSearchSchema.Builder("type1").build();
        AppSearchSchema schema2 = new AppSearchSchema.Builder("type2").build();
        Migrator migrator = new NoOpMigrator();
        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1, schema2)
                        .setMigrator("type1", migrator)
                        .setMigrator("type2", migrator)
                        .clearMigrators()
                        .build();
        assertThat(request.getMigrators()).isEmpty();
    }

    @Test
    public void testSetSchemaEquals() {
        AppSearchSchema schema1 = new AppSearchSchema.Builder("type1").build();
        Migrator migrator = new NoOpMigrator();
        SetSchemaRequest request1 =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1)
                        .setMigrator("type1", migrator)
                        .setForceOverride(true)
                        .setVersion(1)
                        .build();
        SetSchemaRequest request2 =
                new SetSchemaRequest.Builder()
                        .addSchemas(schema1)
                        .setMigrator("type1", migrator)
                        .setForceOverride(true)
                        .setVersion(1)
                        .build();
        SetSchemaRequest request3 =
                new SetSchemaRequest.Builder().setForceOverride(true).setVersion(1).build();
        // All parameters same.
        assertThat(request1).isEqualTo(request2);
        assertThat(request1.hashCode()).isEqualTo(request2.hashCode());
        // Migrator not set.
        assertThat(request1).isNotEqualTo(request3);
        assertThat(request1.hashCode()).isNotEqualTo(request3.hashCode());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_SCHEMAS_WIPEOUT_ACCOUNT_PROPERTY_PATHS)
    public void testSetAndGetWipeoutAccountProperty() {
        AppSearchSchema accountSchema = new AppSearchSchema.Builder("builtin:Account").build();
        AppSearchSchema schema =
                new AppSearchSchema.Builder("type1")
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "account1", "builtin:Account")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "account2", "builtin:Account")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .build();

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(accountSchema, schema)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type1",
                                ImmutableSet.of(new PropertyPath("account1")),
                                /* autoWipeout= */ true)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type1",
                                ImmutableSet.of(new PropertyPath("account2")),
                                /* autoWipeout= */ true)
                        .setForceOverride(true)
                        .setVersion(1)
                        .build();

        Map<String, Set<String>> accountPropertyPaths =
                request.getSchemasWipeoutAccountPropertyPaths();
        assertThat(accountPropertyPaths)
                .containsExactly("type1", ImmutableSet.of("account1", "account2"));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_SCHEMAS_WIPEOUT_ACCOUNT_PROPERTY_PATHS)
    public void testSetNestedWipeoutAccountProperty() {
        AppSearchSchema accountSchema = new AppSearchSchema.Builder("builtin:Account").build();
        AppSearchSchema schema1 =
                new AppSearchSchema.Builder("type1")
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "nested", "type2")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "account1", "builtin:Account")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .build();
        AppSearchSchema schema2 =
                new AppSearchSchema.Builder("type2")
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "account2", "builtin:Account")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .build();

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(accountSchema, schema1, schema2)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type1",
                                ImmutableSet.of(new PropertyPath("account1")),
                                /* autoWipeout= */ true)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type1",
                                ImmutableSet.of(new PropertyPath("nested.account2")),
                                /* autoWipeout= */ true)
                        .setForceOverride(true)
                        .setVersion(1)
                        .build();

        Map<String, Set<String>> accountPropertyPaths =
                request.getSchemasWipeoutAccountPropertyPaths();

        assertThat(accountPropertyPaths)
                .containsExactly("type1", ImmutableSet.of("account1", "nested.account2"));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_SCHEMAS_WIPEOUT_ACCOUNT_PROPERTY_PATHS)
    public void testRemoveSetWipeoutAccountProperty() {
        AppSearchSchema accountSchema = new AppSearchSchema.Builder("builtin:Account").build();
        AppSearchSchema schema = new AppSearchSchema.Builder("type1").build();

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(accountSchema, schema)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type",
                                ImmutableSet.of(new PropertyPath("account")),
                                /* autoWipeout= */ true)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type",
                                ImmutableSet.of(new PropertyPath("account")),
                                /* autoWipeout= */ false)
                        .setForceOverride(true)
                        .setVersion(1)
                        .build();
        Map<String, Set<String>> accountPropertyPaths =
                request.getSchemasWipeoutAccountPropertyPaths();

        assertThat(accountPropertyPaths).isEmpty();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_SCHEMAS_WIPEOUT_ACCOUNT_PROPERTY_PATHS)
    public void testRebuildSetWipeoutAccountProperty() {
        AppSearchSchema accountSchema = new AppSearchSchema.Builder("builtin:Account").build();
        AppSearchSchema schema =
                new AppSearchSchema.Builder("type1")
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "account1", "builtin:Account")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "account2", "builtin:Account")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .build();

        SetSchemaRequest.Builder builder =
                new SetSchemaRequest.Builder()
                        .addSchemas(accountSchema, schema)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type1",
                                ImmutableSet.of(new PropertyPath("account1")),
                                /* autoWipeout= */ true)
                        .setForceOverride(true)
                        .setVersion(1);

        SetSchemaRequest original = builder.build();

        SetSchemaRequest rebuild =
                builder.setSchemaTypeWipeoutAccountPropertyPaths(
                                "type1",
                                ImmutableSet.of(new PropertyPath("account1")),
                                /* autoWipeout= */ false)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type1",
                                ImmutableSet.of(new PropertyPath("account2")),
                                /* autoWipeout= */ true)
                        .build();

        assertThat(original.getSchemasWipeoutAccountPropertyPaths())
                .containsExactly("type1", ImmutableSet.of("account1"));
        assertThat(rebuild.getSchemasWipeoutAccountPropertyPaths())
                .containsExactly("type1", ImmutableSet.of("account2"));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_SCHEMAS_WIPEOUT_ACCOUNT_PROPERTY_PATHS)
    public void testSetWipeoutAccountProperty_propertyNotExist() {
        AppSearchSchema schema1 =
                new AppSearchSchema.Builder("type1")
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "nested", "type2")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "account", "type3")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .addProperty(
                                new AppSearchSchema.StringPropertyConfig.Builder("stringProp")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setIndexingType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .INDEXING_TYPE_PREFIXES)
                                        .setTokenizerType(
                                                AppSearchSchema.StringPropertyConfig
                                                        .TOKENIZER_TYPE_PLAIN)
                                        .build())
                        .build();
        AppSearchSchema schema2 = new AppSearchSchema.Builder("type2").build();

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new SetSchemaRequest.Builder()
                                        .addSchemas(schema1, schema2)
                                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                                "type1",
                                                ImmutableSet.of(new PropertyPath("account")),
                                                /* autoWipeout= */ true)
                                        .setForceOverride(true)
                                        .setVersion(1)
                                        .build());
        assertThat(exception)
                .hasMessageThat()
                .contains(
                        "The property path of: account is not the required property type:"
                            + " builtin:Account");

        exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new SetSchemaRequest.Builder()
                                        .addSchemas(schema1, schema2)
                                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                                "type1",
                                                ImmutableSet.of(new PropertyPath("nested")),
                                                /* autoWipeout= */ true)
                                        .setForceOverride(true)
                                        .setVersion(1)
                                        .build());
        assertThat(exception)
                .hasMessageThat()
                .contains(
                        "The property path of: nested is not the required property type:"
                            + " builtin:Account");

        exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                new SetSchemaRequest.Builder()
                                        .addSchemas(schema1, schema2)
                                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                                "type1",
                                                ImmutableSet.of(new PropertyPath("stringProp")),
                                                /* autoWipeout= */ true)
                                        .setForceOverride(true)
                                        .setVersion(1)
                                        .build());
        assertThat(exception)
                .hasMessageThat()
                .contains(
                        "The property path of: stringProp is not the required property type: "
                                + "builtin:Account");
    }

    @Test
    @RequiresFlagsEnabled({
        Flags.FLAG_ENABLE_ADDITIONAL_BUILDER_COPY_CONSTRUCTORS,
        Flags.FLAG_ENABLE_SCHEMAS_WIPEOUT_ACCOUNT_PROPERTY_PATHS
    })
    public void testSetSchemaRequestBuilder_copyConstructor_wipeoutProperty() {
        AppSearchSchema accountSchema = new AppSearchSchema.Builder("builtin:Account").build();
        AppSearchSchema schema =
                new AppSearchSchema.Builder("type1")
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "account1", "builtin:Account")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .addProperty(
                                new AppSearchSchema.DocumentPropertyConfig.Builder(
                                                "account2", "builtin:Account")
                                        .setCardinality(
                                                AppSearchSchema.PropertyConfig.CARDINALITY_OPTIONAL)
                                        .setShouldIndexNestedProperties(false)
                                        .build())
                        .build();

        SetSchemaRequest original =
                new SetSchemaRequest.Builder()
                        .addSchemas(accountSchema, schema)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type1",
                                ImmutableSet.of(new PropertyPath("account1")),
                                /* autoWipeout= */ true)
                        .setForceOverride(true)
                        .setVersion(1)
                        .build();

        SetSchemaRequest copy =
                new SetSchemaRequest.Builder(original)
                        .setSchemaTypeWipeoutAccountPropertyPaths(
                                "type1",
                                ImmutableSet.of(new PropertyPath("account2")),
                                /* autoWipeout= */ true)
                        .build();

        assertThat(original.getSchemasWipeoutAccountPropertyPaths())
                .containsExactly("type1", ImmutableSet.of("account1"));
        assertThat(copy.getSchemasWipeoutAccountPropertyPaths())
                .containsExactly("type1", ImmutableSet.of("account1", "account2"));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PACKAGE_IDENTIFIER_MULTI_CERT)
    public void testSetPubliclyVisibleSchema_multiCert() {
        byte[] cert1 = new byte[32];
        byte[] cert2 = new byte[32];
        Arrays.fill(cert1, (byte) 1);
        Arrays.fill(cert2, (byte) 2);

        PackageIdentifier multiCertPkg =
                new PackageIdentifier("com.package.foo", List.of(cert1, cert2));

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(new AppSearchSchema.Builder("type1").build())
                        .setPubliclyVisibleSchema("type1", multiCertPkg)
                        .build();

        assertThat(request.getPubliclyVisibleSchemas()).containsExactly("type1", multiCertPkg);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PACKAGE_IDENTIFIER_MULTI_CERT)
    public void testSetSchemaTypeVisibilityForPackage_multiCert() {
        byte[] cert1 = new byte[32];
        byte[] cert2 = new byte[32];
        Arrays.fill(cert1, (byte) 1);
        Arrays.fill(cert2, (byte) 2);

        PackageIdentifier multiCertPkg =
                new PackageIdentifier("com.package.foo", List.of(cert1, cert2));

        SetSchemaRequest request =
                new SetSchemaRequest.Builder()
                        .addSchemas(new AppSearchSchema.Builder("type1").build())
                        .setSchemaTypeVisibilityForPackage(
                                "type1", /* visible= */ true, multiCertPkg)
                        .build();

        assertThat(request.getSchemasVisibleToPackages())
                .containsExactly("type1", Set.of(multiCertPkg));
    }

    /** Migrator that does nothing. */
    private static class NoOpMigrator extends Migrator {
        @Override
        public boolean shouldMigrate(int currentVersion, int finalVersion) {
            return false;
        }

        @NonNull
        @Override
        public GenericDocument onUpgrade(
                int currentVersion, int finalVersion, @NonNull GenericDocument document) {
            return document;
        }

        @NonNull
        @Override
        public GenericDocument onDowngrade(
                int currentVersion, int finalVersion, @NonNull GenericDocument document) {
            return document;
        }
    }
}
