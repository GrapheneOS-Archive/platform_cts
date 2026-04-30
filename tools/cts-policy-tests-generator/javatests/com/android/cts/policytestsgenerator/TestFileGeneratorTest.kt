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

package com.android.cts.policytestsgenerator

import android.processor.devicepolicy.protos.FullyQualifiedClassName
import android.processor.devicepolicy.protos.FullyQualifiedFieldName
import android.processor.devicepolicy.protos.PolicyMetadata
import android.processor.devicepolicy.protos.PolicyMetadata.DpcType
import android.processor.devicepolicy.protos.PolicyMetadata.PolicyScope
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.BooleanPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.EnumPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.ListPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.LongPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.PackagePolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.StringPolicyMetadata
import com.google.common.truth.Truth.assertThat
import junitparams.JUnitParamsRunner
import junitparams.Parameters
import kotlin.test.Test
import org.junit.runner.RunWith

@RunWith(JUnitParamsRunner::class)
class TestFileGeneratorTest {

    val anyCrossUserPermission =
        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_SECURITY_CRITICAL"

    val integerType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("Integer")
            .setPackageName("java.lang")
            .build()

    val stringType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("String")
            .setPackageName("java.lang")
            .build()

    val booleanType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("Boolean")
            .setPackageName("java.lang")
            .build()

    val longType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("Long")
            .setPackageName("java.lang")
            .build()

    val stringListType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("List<java.lang.String>")
            .setPackageName("java.util")
            .build()

    val integerListType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("List<java.lang.Integer>")
            .setPackageName("java.util")
            .build()

    val packageType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("PackageIdentifier")
            .setPackageName("android.app.admin")
            .build()

    val packageListType =
        FullyQualifiedClassName.newBuilder()
            .setClassName("List<android.app.admin.PackageIdentifier>")
            .setPackageName("java.util")
            .build()

    val allDpcTypes =
        DpcType.values().filter { it != DpcType.DPC_TYPE_UNSPECIFIED && it != DpcType.UNRECOGNIZED }

    @Test
    fun integerPolicy_generatesTestClass() {
        val metadata = integerPolicyMetadata("MY_POLICY_NAME")

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyPolicyNameGeneratedTest : CommonPolicyTests<Int>() {

                    override val policyIdentifier = PolicyIdentifier.MY_POLICY_NAME

                    override val validValues =
                        listOf(
                            -2147483648,
                            2147483647,
                            0,
                        )

                    override val invalidValueTestCases = listOf()

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun longPolicy_generatesTestClass() {
        val metadata = longPolicyMetadata("MY_LONG_POLICY")

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyLongPolicyGeneratedTest : CommonPolicyTests<Long>() {

                    override val policyIdentifier = PolicyIdentifier.MY_LONG_POLICY

                    override val validValues =
                        listOf(
                            -1L,
                            0L,
                            1L,
                            12345L,
                        )

                    override val invalidValueTestCases = listOf()

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun packagePolicy_generatesTestClass() {
        val metadata = packagePolicyMetadata("MY_PACKAGE_POLICY")

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyPackagePolicyGeneratedTest : CommonPolicyTests<PackageIdentifier>() {

                    override val policyIdentifier = PolicyIdentifier.MY_PACKAGE_POLICY

                    override val validValues =
                        listOf(
                            PackageIdentifier("com.example.app"),
                            PackageIdentifier("com.example.app2"),
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase(PackageIdentifier("")), // Package name is empty
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeUser_notAllowed_generatesEmptyEnterprisePolicy() {
        val metadata =
            policyMetadata(
                "MY_POLICY_NAME",
                allowedScopes =
                    listOf(PolicyScope.POLICY_SCOPE_DEVICE, PolicyScope.POLICY_SCOPE_PARENT_USER),
                allowedDpcTypes = listOf(DpcType.DPC_TYPE_DEVICE_OWNER),
                permission = "thePermission",
                crossUserPermission = anyCrossUserPermission,
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_USER))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc = [],
                    permissions = [],
                )
                public final class MyPolicyNamePolicyScopeUser
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeParentUser_notAllowed_generatesEmptyEnterprisePolicy() {
        val metadata =
            policyMetadata(
                "MY_POLICY_NAME",
                allowedScopes =
                    listOf(PolicyScope.POLICY_SCOPE_DEVICE, PolicyScope.POLICY_SCOPE_USER),
                allowedDpcTypes = listOf(DpcType.DPC_TYPE_DEVICE_OWNER),
                permission = "thePermission",
                crossUserPermission = anyCrossUserPermission,
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_PARENT_USER))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc = [],
                    permissions = [],
                )
                public final class MyPolicyNamePolicyScopeParentUser
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeDevice_notAllowed_generatesEmptyEnterprisePolicy() {
        val metadata =
            policyMetadata(
                "MY_POLICY_NAME",
                allowedScopes =
                    listOf(PolicyScope.POLICY_SCOPE_USER, PolicyScope.POLICY_SCOPE_PARENT_USER),
                allowedDpcTypes = listOf(DpcType.DPC_TYPE_DEVICE_OWNER),
                permission = "thePermission",
                crossUserPermission = anyCrossUserPermission,
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_DEVICE))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc = [],
                    permissions = [],
                )
                public final class MyPolicyNamePolicyScopeDevice
                """
                    .trimIndent()
            )
    }

    @Test
    @Parameters(
        "DPC_TYPE_DEVICE_OWNER, APPLIED_BY_DEVICE_OWNER",
        "DPC_TYPE_FINANCED_DEVICE_OWNER, APPLIED_BY_FINANCED_DEVICE_OWNER",
        "DPC_TYPE_MANAGED_PROFILE_OWNER_OF_ORGANIZATION_OWNED_DEVICE, APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE",
        "DPC_TYPE_PROFILE_OWNER_ON_USER0, APPLIED_BY_PROFILE_OWNER_USER_WITH_NO_DO",
        "DPC_TYPE_MANAGED_PROFILE_OWNER_OF_PERSONAL_OWNED_DEVICE, APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE",
        "DPC_TYPE_UNAFFILIATED_FULL_USER_PROFILE_OWNER, APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_USER_WITH_DO",
        "DPC_TYPE_AFFILIATED_FULL_USER_PROFILE_OWNER, APPLIED_BY_AFFILIATED_PROFILE_OWNER_USER",
    )
    fun scopeUser_allowedDpcTypes_generatesCorrespondingAppliedByStatement(
        dpcType: DpcType,
        applied_by: String,
    ) {
        val metadata =
            policyMetadata(
                "MY_POLICY_NAME",
                allowedScopes = listOf(PolicyScope.POLICY_SCOPE_USER),
                allowedDpcTypes = listOf(dpcType),
                permission = "thePermission",
                crossUserPermission = anyCrossUserPermission,
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_USER))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc =
                        [
                            ${applied_by} or APPLIES_TO_OWN_USER,
                        ],
                    permissions =
                        [
                            Permission(
                                appliedWith =
                                    [
                                        "thePermission",
                                    ],
                                appliesTo = APPLIES_TO_OWN_USER,
                            ),
                        ],
                )
                public final class MyPolicyNamePolicyScopeUser
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeDevice_allowedDpcTypes_manageDevicePolicyAcrossUsers_generatesFilteredDpcList() {
        val metadata =
            policyMetadata(
                "TESTING_DEVICE_SCOPE",
                allowedScopes = listOf(PolicyScope.POLICY_SCOPE_DEVICE),
                allowedDpcTypes = allDpcTypes,
                permission = "theNormalPermission",
                crossUserPermission = "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_DEVICE))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc =
                        [
                            APPLIED_BY_DEVICE_OWNER or APPLIES_GLOBALLY,
                            APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_GLOBALLY,
                            APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_GLOBALLY,
                        ],
                    permissions =
                        [
                            Permission(
                                appliedWith =
                                    [
                                        "theNormalPermission",
                                        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS",
                                    ],
                                appliesTo = APPLIES_GLOBALLY,
                            ),
                        ],
                )
                public final class TestingDeviceScopePolicyScopeDevice
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeDevice_allowedDpcTypes_manageDevicePolicyAcrossUsersFull_generatesFilteredDpcList() {
        val metadata =
            policyMetadata(
                "TESTING_DEVICE_SCOPE",
                allowedScopes = listOf(PolicyScope.POLICY_SCOPE_DEVICE),
                allowedDpcTypes = allDpcTypes,
                permission = "theNormalPermission",
                crossUserPermission = "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_FULL",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_DEVICE))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc =
                        [
                            APPLIED_BY_DEVICE_OWNER or APPLIES_GLOBALLY,
                            APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_GLOBALLY,
                        ],
                    permissions =
                        [
                            Permission(
                                appliedWith =
                                    [
                                        "theNormalPermission",
                                        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_FULL",
                                    ],
                                appliesTo = APPLIES_GLOBALLY,
                            ),
                        ],
                )
                public final class TestingDeviceScopePolicyScopeDevice
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeDevice_allowedDpcTypes_manageDevicePolicyAcrossUsersSecurityCritical_generatesFilteredDpcList() {
        val metadata =
            policyMetadata(
                "TESTING_DEVICE_SCOPE",
                allowedScopes = listOf(PolicyScope.POLICY_SCOPE_DEVICE),
                allowedDpcTypes = allDpcTypes,
                permission = "theNormalPermission",
                crossUserPermission =
                    "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_SECURITY_CRITICAL",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_DEVICE))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc =
                        [
                            APPLIED_BY_AFFILIATED_PROFILE_OWNER_USER or APPLIES_GLOBALLY,
                            APPLIED_BY_DEVICE_OWNER or APPLIES_GLOBALLY,
                            APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_GLOBALLY,
                            APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_GLOBALLY,
                            APPLIED_BY_PROFILE_OWNER_USER_WITH_NO_DO or APPLIES_GLOBALLY,
                            APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE or APPLIES_GLOBALLY,
                            APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_USER_WITH_DO or APPLIES_GLOBALLY,
                        ],
                    permissions =
                        [
                            Permission(
                                appliedWith =
                                    [
                                        "theNormalPermission",
                                        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_SECURITY_CRITICAL",
                                    ],
                                appliesTo = APPLIES_GLOBALLY,
                            ),
                        ],
                )
                public final class TestingDeviceScopePolicyScopeDevice
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeParentUser_allowedDpcTypes_manageDevicePolicyAcrossUsersFull_generatesFilteredDpcList() {
        val metadata =
            policyMetadata(
                "TESTING_PARENT_USER_SCOPE",
                allowedScopes = listOf(PolicyScope.POLICY_SCOPE_PARENT_USER),
                allowedDpcTypes = allDpcTypes,
                permission = "theNormalPermission",
                crossUserPermission = "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_FULL",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_PARENT_USER))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc =
                        [
                            APPLIED_BY_DEVICE_OWNER or APPLIES_TO_PARENT,
                            APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_TO_PARENT,
                        ],
                    permissions =
                        [
                            Permission(
                                appliedWith =
                                    [
                                        "theNormalPermission",
                                        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_FULL",
                                    ],
                                appliesTo = APPLIES_TO_PARENT,
                            ),
                        ],
                )
                public final class TestingParentUserScopePolicyScopeParentUser
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_pureWhitespaceAllowed_addsWhitespaceStringsToValidValues() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder()
                    .setEmptyStringAllowed(true)
                    .setPureWhitespaceAllowed(true),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier = PolicyIdentifier.MY_STRING_POLICY_NAME

                    override val validValues =
                        listOf(
                            "",
                            "a-value",
                            "   ",
                        )

                    override val invalidValueTestCases = listOf()

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_pureWhitespaceNotAllowed_addsWhitespaceStringsToInvalidValues() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder()
                    .setEmptyStringAllowed(true)
                    .setPureWhitespaceAllowed(false),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier = PolicyIdentifier.MY_STRING_POLICY_NAME

                    override val validValues =
                        listOf(
                            "",
                            "a-value",
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_emptyStringAllowed_generatesTestClass() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder().setEmptyStringAllowed(true),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier = PolicyIdentifier.MY_STRING_POLICY_NAME

                    override val validValues =
                        listOf(
                            "",
                            "a-value",
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_emptyStringNotAllowed_generatesTestClass() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder().setEmptyStringAllowed(false),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier = PolicyIdentifier.MY_STRING_POLICY_NAME

                    override val validValues =
                        listOf(
                            "a-value",
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase("", expectedError="Empty string is not allowed"),
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_maxLength_generatesTestClass() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_WITH_MAX_LENGTH",
                StringPolicyMetadata.newBuilder().setEmptyStringAllowed(true).setMaxLength(5),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyWithMaxLengthGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier = PolicyIdentifier.MY_STRING_POLICY_WITH_MAX_LENGTH

                    override val validValues =
                        listOf(
                            "",
                            "aaaaa",
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase("aaaaaa", expectedError="String length exceeds max length"),
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun enumPolicy_generatesTestClass() {
        val metadata =
            enumPolicyMetadata(
                "MY_ENUM_POLICY",
                EnumPolicyMetadata.newBuilder()
                    .addValue(fullyQualifiedFieldName("ENUM_VALUE_1"), 1)
                    .addValue(fullyQualifiedFieldName("ENUM_VALUE_5"), 5)
                    .addValue(
                        fullyQualifiedFieldName(
                            "ENUM_VALUE_10",
                            className = "TheClass",
                            packageName = "com.package",
                        ),
                        10,
                    ),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyEnumPolicyGeneratedTest : CommonPolicyTests<Int>() {

                    override val policyIdentifier = PolicyIdentifier.MY_ENUM_POLICY

                    override val validValues =
                        listOf(
                            PolicyIdentifier.ENUM_VALUE_1,
                            PolicyIdentifier.ENUM_VALUE_5,
                            com.package.TheClass.ENUM_VALUE_10,
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase(0), // Lower than lowest value
                            InvalidValueTestCase(11), // Higher than highest value
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun booleanPolicy_generatesTestClass() {
        val metadata = booleanPolicyMetadata("MY_BOOLEAN_POLICY")

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyBooleanPolicyGeneratedTest : CommonPolicyTests<Boolean>() {

                    override val policyIdentifier = PolicyIdentifier.MY_BOOLEAN_POLICY

                    override val validValues =
                        listOf(
                            true,
                            false,
                        )

                    override val invalidValueTestCases = listOf()

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun listOfStringPolicy_emptyListAllowed_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                stringListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(true)
                    .setStringMetadata(
                        StringPolicyMetadata.newBuilder().setEmptyStringAllowed(false)
                    ),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<String>>() {

                    override val policyIdentifier = PolicyIdentifier.MY_LIST_POLICY

                    override val validValues =
                        listOf(
                            listOf(),
                            listOf("a-value"),
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase(listOf(""), expectedError="Empty string is not allowed"),
                            InvalidValueTestCase(listOf("   "), expectedError="Pure whitespace is not allowed"),
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun listOfStringPolicy_emptyListNotAllowed_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                stringListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(false)
                    .setStringMetadata(
                        StringPolicyMetadata.newBuilder().setEmptyStringAllowed(true)
                    ),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<String>>() {

                    override val policyIdentifier = PolicyIdentifier.MY_LIST_POLICY

                    override val validValues =
                        listOf(
                            listOf("", "a-value"),
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase(listOf("   "), expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase(listOf(), expectedError="Empty list is not allowed"),
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun listOfEnumPolicy_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                integerListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(true)
                    .setEnumMetadata(
                        EnumPolicyMetadata.newBuilder()
                            .addValue(fullyQualifiedFieldName("ENUM_VALUE_4"), 4)
                            .addValue(fullyQualifiedFieldName("ENUM_VALUE_7"), 7)
                    ),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<Int>>() {

                    override val policyIdentifier = PolicyIdentifier.MY_LIST_POLICY

                    override val validValues =
                        listOf(
                            listOf(),
                            listOf(PolicyIdentifier.ENUM_VALUE_4, PolicyIdentifier.ENUM_VALUE_7),
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase(listOf(3)), // Lower than lowest value
                            InvalidValueTestCase(listOf(8)), // Higher than highest value
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun listOfPackagePolicy_emptyListAllowed_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                packageListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(true)
                    .setPackageMetadata(PackagePolicyMetadata.newBuilder()),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<PackageIdentifier>>() {

                    override val policyIdentifier = PolicyIdentifier.MY_LIST_POLICY

                    override val validValues =
                        listOf(
                            listOf(),
                            listOf(PackageIdentifier("com.example.app"), PackageIdentifier("com.example.app2")),
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase(listOf(PackageIdentifier(""))), // Package name is empty
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun listOfPackagePolicy_emptyListDisallowed_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                packageListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(false)
                    .setPackageMetadata(PackagePolicyMetadata.newBuilder()),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<PackageIdentifier>>() {

                    override val policyIdentifier = PolicyIdentifier.MY_LIST_POLICY

                    override val validValues =
                        listOf(
                            listOf(PackageIdentifier("com.example.app"), PackageIdentifier("com.example.app2")),
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase(listOf(PackageIdentifier(""))), // Package name is empty
                            InvalidValueTestCase(listOf(), expectedError="Empty list is not allowed"),
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun supportsUnflaggedPolicies() {
        val metadata = integerPolicyMetadata("MY_UNFLAGGED_POLICY", flag = null)

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file)
            .contains(
                """
                @RequireFlagsEnabled(
                    Flags.FLAG_POLICY_STREAMLINING,
                )
                """
                    .trimIndent()
            )
    }

    @Test
    fun supportsFlaggedPolicies() {
        val metadata =
            integerPolicyMetadata("MY_FLAGGED_POLICY", flag = "the.namespace.of.the_flag_name")

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file)
            .contains(
                """
                @RequireFlagsEnabled(
                    Flags.FLAG_POLICY_STREAMLINING,
                    the.namespace.of.Flags.FLAG_THE_FLAG_NAME,
                )
                """
                    .trimIndent()
            )
    }

    @Test
    fun stripsNamespaceOfAppAdminFlags() {
        val metadata =
            integerPolicyMetadata(
                "MY_FLAGGED_POLICY",
                flag = "android.app.admin.flags.the_flag_name",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file)
            .contains(
                """
                @RequireFlagsEnabled(
                    Flags.FLAG_POLICY_STREAMLINING,
                    Flags.FLAG_THE_FLAG_NAME,
                )
                """
                    .trimIndent()
            )
    }

    @Test
    fun shouldHandlePolicyIdentifierInDifferentPackage() {
        val metadata =
            PolicyMetadata.newBuilder()
                .setIdentifier(
                    fullyQualifiedFieldName(
                        "MY_POLICY",
                        className = "MyPolicyIdentifier",
                        packageName = "com.test.package",
                    )
                )
                .setType(stringType)
                .setTypeSpecificMetadata(
                    TypeSpecificPolicyMetadata.newBuilder()
                        .setStringMetadata(StringPolicyMetadata.newBuilder())
                )
                .build()

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file).contains("import com.test.package.MyPolicyIdentifier")

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyPolicyGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier = MyPolicyIdentifier.MY_POLICY

                    override val validValues =
                        listOf(
                            "a-value",
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase("", expectedError="Empty string is not allowed"),
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun shouldHandlePolicyIdentifierInNestedClass() {
        val metadata =
            PolicyMetadata.newBuilder()
                .setIdentifier(
                    fullyQualifiedFieldName(
                        "MY_ENUM_POLICY",
                        className = "MyPolicyIdentifier.NestedPolicyIdentifier",
                        packageName = "com.test.package",
                    )
                )
                .setType(integerType)
                .setTypeSpecificMetadata(
                    TypeSpecificPolicyMetadata.newBuilder()
                        .setEnumMetadata(
                            EnumPolicyMetadata.newBuilder()
                                .addValue(
                                    fullyQualifiedFieldName(
                                        "ENUM_VALUE_1",
                                        className = "MyPolicyIdentifier.NestedPolicyIdentifier",
                                        packageName = "com.test.package",
                                    ),
                                    1,
                                )
                                .addValue(
                                    fullyQualifiedFieldName(
                                        "ENUM_VALUE_2",
                                        className = "TheClass",
                                        packageName = "com.package",
                                    ),
                                    2,
                                )
                        )
                )
                .build()

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file)
            .contains("import com.test.package.MyPolicyIdentifier.NestedPolicyIdentifier")

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyEnumPolicyGeneratedTest : CommonPolicyTests<Int>() {

                    override val policyIdentifier = NestedPolicyIdentifier.MY_ENUM_POLICY

                    override val validValues =
                        listOf(
                            NestedPolicyIdentifier.ENUM_VALUE_1,
                            com.package.TheClass.ENUM_VALUE_2,
                        )

                    override val invalidValueTestCases =
                        listOf(
                            InvalidValueTestCase(0), // Lower than lowest value
                            InvalidValueTestCase(3), // Higher than highest value
                        )

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    // Find the test class in the output file.
    private fun String.getTestClass() =
        // Strip everything before the `class XYZ : ... {` line
        this.trimBefore("\nclass ").trim()

    // Find the EnterprisePolicy in the output file.
    private fun String.getEnterprisePolicy(scope: PolicyScope): String {
        val scopeString =
            when (scope) {
                PolicyScope.POLICY_SCOPE_USER -> "User"
                PolicyScope.POLICY_SCOPE_DEVICE -> "Device"
                PolicyScope.POLICY_SCOPE_PARENT_USER -> "ParentUser"
                else -> throw IllegalArgumentException("Invalid policy scope $scope")
            }
        val regex =
            ("// Policy definition that runs with ${scope}" + // first line
                    ".*?" + // body
                    "public final class [^\n]*PolicyScope${scopeString}" // last line
                )
                .toRegex(RegexOption.DOT_MATCHES_ALL)

        return regex
            .find(this)
            ?.value
            // Remove the comments before the @EnterprisePolicy
            ?.trimBefore("@EnterprisePolicy")
            ?: """
             EnterprisePolicy NOT FOUND in:
             -----------------------------
             $this
            """
                .trimIndent()
    }

    private fun EnumPolicyMetadata.Builder.addValue(name: FullyQualifiedFieldName, value: Int) =
        this.addValues(
            EnumPolicyMetadata.EnumValue.newBuilder().setFieldName(name).setIntValue(value)
        )

    private fun String.trimBefore(delimiter: String) =
        this.replaceBefore(delimiter, replacement = "")

    private fun fullyQualifiedFieldName(
        name: String,
        className: String = "PolicyIdentifier",
        packageName: String = "android.app.admin",
    ) =
        FullyQualifiedFieldName.newBuilder()
            .setFieldName(name)
            .setClassName(className)
            .setPackageName(packageName)
            .build()

    private fun policyMetadata(
        identifier: String,
        allowedScopes: List<PolicyScope>,
        allowedDpcTypes: List<DpcType>,
        permission: String,
        crossUserPermission: String,
    ) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(stringType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder()
                    .setStringMetadata(StringPolicyMetadata.newBuilder())
            )
            .addAllAllowedScopes(allowedScopes)
            .addAllAllowedDpcTypes(allowedDpcTypes)
            .setRequiredPermission(permission)
            .setRequiredCrossUserPermission(crossUserPermission)
            .build()

    private fun stringPolicyMetadata(
        identifier: String,
        typeSpecificMetadata: StringPolicyMetadata.Builder,
    ) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(stringType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder().setStringMetadata(typeSpecificMetadata)
            )
            .build()

    private fun enumPolicyMetadata(
        identifier: String,
        typeSpecificMetadata: EnumPolicyMetadata.Builder,
    ) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(integerType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder().setEnumMetadata(typeSpecificMetadata)
            )
            .build()

    private fun booleanPolicyMetadata(identifier: String) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(booleanType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder()
                    .setBooleanMetadata(BooleanPolicyMetadata.newBuilder())
            )
            .build()

    private fun longPolicyMetadata(identifier: String) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(longType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder()
                    .setLongMetadata(TypeSpecificPolicyMetadata.LongPolicyMetadata.newBuilder())
            )
            .build()

    private fun integerPolicyMetadata(identifier: String, flag: String? = null): PolicyMetadata {
        val builder =
            PolicyMetadata.newBuilder()
                .setIdentifier(fullyQualifiedFieldName(identifier))
                .setType(integerType)
                .setTypeSpecificMetadata(
                    TypeSpecificPolicyMetadata.newBuilder()
                        .setIntegerMetadata(
                            TypeSpecificPolicyMetadata.IntegerPolicyMetadata.newBuilder()
                        )
                )

        if (flag != null) builder.setFlag(flag)
        return builder.build()
    }

    private fun packagePolicyMetadata(identifier: String) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(packageType)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder()
                    .setPackageMetadata(PackagePolicyMetadata.newBuilder())
            )
            .build()

    private fun listPolicyMetadata(
        identifier: String,
        type: FullyQualifiedClassName,
        typeSpecificMetadata: ListPolicyMetadata.Builder,
    ) =
        PolicyMetadata.newBuilder()
            .setIdentifier(fullyQualifiedFieldName(identifier))
            .setType(type)
            .setTypeSpecificMetadata(
                TypeSpecificPolicyMetadata.newBuilder().setListMetadata(typeSpecificMetadata)
            )
            .build()
}
