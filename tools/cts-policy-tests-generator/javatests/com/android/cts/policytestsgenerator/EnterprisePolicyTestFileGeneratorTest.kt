/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.android.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.cts.policytestsgenerator

import android.processor.devicepolicy.protos.PolicyMetadata.DpcType
import android.processor.devicepolicy.protos.PolicyMetadata.PolicyScope
import com.google.common.truth.Truth.assertThat
import junitparams.JUnitParamsRunner
import junitparams.Parameters
import kotlin.test.Test
import org.junit.runner.RunWith

@RunWith(JUnitParamsRunner::class)
class EnterprisePolicyTestFileGeneratorTest : TestFileGeneratorTestBase() {

    @Test
    fun scopeUser_notAllowed_doesNotGenerateEnterprisePolicy() {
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

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_USER)).isNull()
        assertThat(output_file.getUsesEnterprisePolicies())
            .isEqualTo(
                """
                @UsesEnterprisePolicies(

                    scopeDevice = MyPolicyNamePolicyScopeDevice::class,
                    scopeParentUser = MyPolicyNamePolicyScopeParentUser::class,

                )
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeParentUser_notAllowed_doesNotGenerateEnterprisePolicy() {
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

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_PARENT_USER)).isNull()
        assertThat(output_file.getUsesEnterprisePolicies())
            .isEqualTo(
                """
                @UsesEnterprisePolicies(
                    scopeUser = MyPolicyNamePolicyScopeUser::class,
                    scopeDevice = MyPolicyNamePolicyScopeDevice::class,


                )
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeLoginScreen_notAllowed_generatesEmptyEnterprisePolicy() {
        val metadata =
            policyMetadata(
                "MY_POLICY_NAME",
                allowedScopes =
                    listOf(
                        PolicyScope.POLICY_SCOPE_DEVICE,
                        PolicyScope.POLICY_SCOPE_USER,
                        PolicyScope.POLICY_SCOPE_PARENT_USER,
                    ),
                allowedDpcTypes = listOf(DpcType.DPC_TYPE_DEVICE_OWNER),
                permission = "thePermission",
                crossUserPermission = anyCrossUserPermission,
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_LOGIN_SCREEN)).isNull()
        assertThat(output_file.getUsesEnterprisePolicies())
            .isEqualTo(
                """
                @UsesEnterprisePolicies(
                    scopeUser = MyPolicyNamePolicyScopeUser::class,
                    scopeDevice = MyPolicyNamePolicyScopeDevice::class,
                    scopeParentUser = MyPolicyNamePolicyScopeParentUser::class,

                )
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeDevice_notAllowed_doesNotGenerateEnterprisePolicy() {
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

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_DEVICE)).isNull()
        assertThat(output_file.getUsesEnterprisePolicies())
            .isEqualTo(
                """
                @UsesEnterprisePolicies(
                    scopeUser = MyPolicyNamePolicyScopeUser::class,

                    scopeParentUser = MyPolicyNamePolicyScopeParentUser::class,

                )
                """
                    .trimIndent()
            )
    }

    @Test
    @Parameters(
        "DPC_TYPE_DEVICE_OWNER, APPLIED_BY_DEVICE_OWNER",
        "DPC_TYPE_FINANCED_DEVICE_OWNER, APPLIED_BY_FINANCED_DEVICE_OWNER",
        "DPC_TYPE_MANAGED_PROFILE_OWNER_OF_ORGANIZATION_OWNED_DEVICE, APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE",
        "DPC_TYPE_PROFILE_OWNER_ON_USER0, APPLIED_BY_PROFILE_OWNER_ON_USER0",
        "DPC_TYPE_MANAGED_PROFILE_OWNER_OF_PERSONAL_OWNED_DEVICE, APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE",
        "DPC_TYPE_UNAFFILIATED_FULL_USER_PROFILE_OWNER, APPLIED_BY_UNAFFILIATED_FULL_USER_PROFILE_OWNER",
        "DPC_TYPE_AFFILIATED_FULL_USER_PROFILE_OWNER, APPLIED_BY_AFFILIATED_FULL_USER_PROFILE_OWNER",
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
                            APPLIED_BY_AFFILIATED_FULL_USER_PROFILE_OWNER or APPLIES_GLOBALLY,
                            APPLIED_BY_DEVICE_OWNER or APPLIES_GLOBALLY,
                            APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_GLOBALLY,
                            APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_GLOBALLY,
                            APPLIED_BY_PROFILE_OWNER_ON_USER0 or APPLIES_GLOBALLY,
                            APPLIED_BY_UNAFFILIATED_FULL_USER_PROFILE_OWNER or APPLIES_GLOBALLY,
                            APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE or APPLIES_GLOBALLY,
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
    fun scopeLoginScreen_allowedDpcTypes_manageDevicePolicyAcrossUsersFull_generatesFilteredDpcList() {
        val metadata =
            policyMetadata(
                "TESTING_LOGIN_SCREEN_SCOPE",
                allowedScopes = listOf(PolicyScope.POLICY_SCOPE_LOGIN_SCREEN),
                allowedDpcTypes = allDpcTypes,
                permission = "theNormalPermission",
                crossUserPermission = "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_FULL",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_LOGIN_SCREEN))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc =
                        [
                            APPLIED_BY_DEVICE_OWNER or APPLIES_TO_LOGIN_SCREEN,
                            APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_TO_LOGIN_SCREEN,
                        ],
                    permissions =
                        [
                            Permission(
                                appliedWith =
                                    [
                                        "theNormalPermission",
                                        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_FULL",
                                    ],
                                appliesTo = APPLIES_TO_LOGIN_SCREEN,
                            ),
                        ],
                )
                public final class TestingLoginScreenScopePolicyScopeLoginScreen
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeLoginScreen_allowedDpcTypes_manageDevicePolicyAcrossUsers_generatesFilteredDpcList() {
        val metadata =
            policyMetadata(
                "TESTING_LOGIN_SCREEN_SCOPE",
                allowedScopes = listOf(PolicyScope.POLICY_SCOPE_LOGIN_SCREEN),
                allowedDpcTypes = allDpcTypes,
                permission = "theNormalPermission",
                crossUserPermission = "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_LOGIN_SCREEN))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc =
                        [
                            APPLIED_BY_DEVICE_OWNER or APPLIES_TO_LOGIN_SCREEN,
                            APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_TO_LOGIN_SCREEN,
                            APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_TO_LOGIN_SCREEN,
                        ],
                    permissions =
                        [
                            Permission(
                                appliedWith =
                                    [
                                        "theNormalPermission",
                                        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS",
                                    ],
                                appliesTo = APPLIES_TO_LOGIN_SCREEN,
                            ),
                        ],
                )
                public final class TestingLoginScreenScopePolicyScopeLoginScreen
                """
                    .trimIndent()
            )
    }

    @Test
    fun scopeLoginScreen_allowedDpcTypes_manageDevicePolicyAcrossUsersSecurityCritical_generatesFilteredDpcList() {
        val metadata =
            policyMetadata(
                "TESTING_LOGIN_SCREEN_SCOPE",
                allowedScopes = listOf(PolicyScope.POLICY_SCOPE_LOGIN_SCREEN),
                allowedDpcTypes = allDpcTypes,
                permission = "theNormalPermission",
                crossUserPermission =
                    "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_SECURITY_CRITICAL",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getEnterprisePolicy(PolicyScope.POLICY_SCOPE_LOGIN_SCREEN))
            .isEqualTo(
                """
                @EnterprisePolicy(
                    dpc =
                        [
                            APPLIED_BY_AFFILIATED_FULL_USER_PROFILE_OWNER or APPLIES_TO_LOGIN_SCREEN,
                            APPLIED_BY_DEVICE_OWNER or APPLIES_TO_LOGIN_SCREEN,
                            APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_TO_LOGIN_SCREEN,
                            APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_TO_LOGIN_SCREEN,
                            APPLIED_BY_PROFILE_OWNER_ON_USER0 or APPLIES_TO_LOGIN_SCREEN,
                            APPLIED_BY_UNAFFILIATED_FULL_USER_PROFILE_OWNER or APPLIES_TO_LOGIN_SCREEN,
                            APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE or APPLIES_TO_LOGIN_SCREEN,
                        ],
                    permissions =
                        [
                            Permission(
                                appliedWith =
                                    [
                                        "theNormalPermission",
                                        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS_SECURITY_CRITICAL",
                                    ],
                                appliesTo = APPLIES_TO_LOGIN_SCREEN,
                            ),
                        ],
                )
                public final class TestingLoginScreenScopePolicyScopeLoginScreen
                """
                    .trimIndent()
            )
    }
}
