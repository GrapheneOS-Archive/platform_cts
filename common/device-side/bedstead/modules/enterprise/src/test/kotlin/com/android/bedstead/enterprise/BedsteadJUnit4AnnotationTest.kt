/*
 * Copyright 2024 The Android Open Source Project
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

package com.android.bedstead.enterprise

import android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_LOGIN_SCREEN
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_PARENT_USER
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_DEVICE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_FINANCED_DEVICE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_PROFILE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_SYSTEM_DEVICE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIES_TO_OWN_USER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.CAN_BE_DELEGATED
import com.android.bedstead.enterprise.annotations.UnsupportedScope
import com.android.bedstead.enterprise.annotations.canSetPolicyTest
import com.android.bedstead.enterprise.annotations.cannotSetPolicyTest
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnAffiliatedDeviceOwnerSecondaryUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnAffiliatedProfileOwnerAdditionalUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnCloneProfileAlongsideOrganizationOwnedProfile
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnFinancedDeviceOwnerUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnOrganizationOwnedProfileOwner
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnParentOfOrganizationOwnedProfileOwner
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnParentOfOrganizationOwnedProfileOwnerUsingParentInstance
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnPrivateProfileAlongsideOrganizationOwnedProfile
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnProfileOwnerAdditionalUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnProfileOwnerPrimaryUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnProfileOwnerProfileWithNoDeviceOwner
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnSingleDeviceOwnerUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnSystemDeviceOwnerUser
import com.android.bedstead.enterprise.annotations.policyAppliesTest
import com.android.bedstead.enterprise.annotations.policyDoesNotApplyTest
import com.android.bedstead.enterprise.annotations.usesEnterprisePolicies
import com.android.bedstead.harrier.BedsteadAnnotationGenerator
import com.android.bedstead.harrier.DynamicParameterizedAnnotation
import com.android.bedstead.harrier.annotations.parameterized.includeNone
import com.android.bedstead.nene.devicepolicy.CommonDevicePolicy.DELEGATION_CERT_INSTALL
import com.android.bedstead.nene.utils.Assert.assertThrows
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@EnterprisePolicy(dpc = [APPLIED_BY_SYSTEM_DEVICE_OWNER or APPLIES_TO_OWN_USER])
class AppliedBySystemDeviceOwner

@EnterprisePolicy(dpc = [APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_TO_OWN_USER])
class AppliedByFinancedDeviceOwner

@EnterprisePolicy(
    dpc = [APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_TO_OWN_USER]
)
class AppliedByOrganizationOwnedProfileOwnerProfile

@EnterprisePolicy(dpc = [APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE or APPLIES_TO_OWN_USER])
class AppliedByUnaffiliatedProfileOwnerProfile

@EnterprisePolicy(
    dpc = [APPLIED_BY_DEVICE_OWNER or APPLIES_TO_OWN_USER],
    delegatedScopes = ["Scope 1"],
)
class DeviceOwnerWithDelegatedScope1

@EnterprisePolicy(
    dpc = [APPLIED_BY_PROFILE_OWNER or APPLIES_TO_OWN_USER],
    delegatedScopes = ["Scope 1"],
)
class ProfileOwnerWithDelegatedScope1

@EnterprisePolicy(
    dpc = [APPLIED_BY_DEVICE_OWNER or APPLIES_TO_OWN_USER],
    delegatedScopes = ["Scope 2"],
)
class DeviceOwnerWithDelegatedScope2

@EnterprisePolicy(
    dpc = [APPLIED_BY_DEVICE_OWNER or APPLIES_TO_OWN_USER or CAN_BE_DELEGATED],
    delegatedScopes = [DELEGATION_CERT_INSTALL],
)
class DelegationCertInstallPolicy

@EnterprisePolicy(
    // Only one of the states can be delegated
    dpc =
        [
            APPLIED_BY_DEVICE_OWNER or APPLIES_TO_OWN_USER or CAN_BE_DELEGATED,
            APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_TO_OWN_USER,
        ],
    delegatedScopes = [DELEGATION_CERT_INSTALL],
)
class MixedDelegationPolicy

@EnterprisePolicy(
    dpc = [APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_TO_OWN_USER or CAN_BE_DELEGATED],
    delegatedScopes = [DELEGATION_CERT_INSTALL],
)
class FinancedDeviceOwnerWithDelegationPolicy

@EnterprisePolicy(
    permissions =
        [
            EnterprisePolicy.Permission(
                appliedWith =
                    ["android.permission.SOME_PERMISSION", "android.permission.OTHER_PERMISSION"],
                appliesTo = APPLIES_TO_OWN_USER,
            )
        ]
)
class PermissionOnlyPolicy

@EnterprisePolicy(
    appOps =
        [
            EnterprisePolicy.AppOp(
                appliedWith = "SOME_APP_OP",
                appliesTo = APPLIES_TO_OWN_USER,
            )
        ]
)
class AppOpPolicy

@RunWith(JUnit4::class)
class BedsteadJUnit4AnnotationTest {
    val annotationGenerator = BedsteadAnnotationGenerator(isHeadlessSystemUserMode = false)

    @Test
    fun canSetPolicyTest_policy_returnsUnionParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    canSetPolicyTest(
                        policy =
                            arrayOf(
                                AppliedByDeviceOwnerOrProfileOwnerAppliesToOwnUserPolicy::class
                                    .java,
                                AppliedByDeviceOwnerAppliesToOwnUserPolicy::class.java,
                            )
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations)
            .containsExactly(
                includeRunOnSystemDeviceOwnerUser(),
                includeRunOnSingleDeviceOwnerUser(),
                includeRunOnAffiliatedProfileOwnerAdditionalUser(),
                includeRunOnProfileOwnerPrimaryUser(),
                includeRunOnProfileOwnerProfileWithNoDeviceOwner(),
                includeRunOnProfileOwnerAdditionalUser(),
            )
    }

    @Test
    fun canSetPolicyTest_missingUsesEnterprisePoliciesAnnotationOnParentClass_throws() {
        val error =
            assertThrows(IllegalStateException::class.java) {
                annotationGenerator.getParameterizedAnnotations(
                    arrayOf(canSetPolicyTest(scope = POLICY_SCOPE_USER)),
                    classAnnotations = listOf(),
                )
            }

        assertThat(error)
            .hasMessageThat()
            .contains(
                "UsesEnterprisePolicies annotation must be present on the parent class if scope is used"
            )
    }

    @Test
    fun canSetPolicyTest_scopeUser_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(canSetPolicyTest(scope = POLICY_SCOPE_USER)),
                classAnnotations =
                    listOf(
                        usesEnterprisePolicies(
                            scopeUser = AppliedBySystemDeviceOwner::class.java,
                            scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                            scopeParentUser =
                                AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                            scopeLoginScreen = AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                        )
                    ),
            )
        assertThat(parameterizedAnnotations).containsExactly(includeRunOnSystemDeviceOwnerUser())
    }

    @Test
    fun canSetPolicyTest_scopeDevice_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(canSetPolicyTest(scope = POLICY_SCOPE_DEVICE)),
                classAnnotations =
                    listOf(
                        usesEnterprisePolicies(
                            scopeUser = AppliedBySystemDeviceOwner::class.java,
                            scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                            scopeParentUser =
                                AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                            scopeLoginScreen = AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                        )
                    ),
            )
        assertThat(parameterizedAnnotations).containsExactly(includeRunOnFinancedDeviceOwnerUser())
    }

    @Test
    fun canSetPolicyTest_scopeParentUser_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(canSetPolicyTest(scope = POLICY_SCOPE_PARENT_USER)),
                classAnnotations =
                    listOf(
                        usesEnterprisePolicies(
                            scopeUser = AppliedBySystemDeviceOwner::class.java,
                            scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                            scopeParentUser =
                                AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                            scopeLoginScreen = AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                        )
                    ),
            )
        assertThat(parameterizedAnnotations)
            .containsExactly(includeRunOnOrganizationOwnedProfileOwner())
    }

    @Test
    fun canSetPolicyTest_scopeLoginScreen_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(canSetPolicyTest(scope = POLICY_SCOPE_LOGIN_SCREEN)),
                classAnnotations =
                    listOf(
                        usesEnterprisePolicies(
                            scopeUser = AppliedByFinancedDeviceOwner::class.java,
                            scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                            scopeParentUser =
                                AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                            scopeLoginScreen = AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                        )
                    ),
            )
        assertThat(parameterizedAnnotations)
            .containsExactly(includeRunOnProfileOwnerProfileWithNoDeviceOwner())
    }

    @Test
    fun canSetPolicyTest_invalidScope_throws() {
        val error =
            assertThrows(IllegalStateException::class.java) {
                annotationGenerator.getParameterizedAnnotations(
                    arrayOf(canSetPolicyTest(scope = 123)),
                    classAnnotations =
                        listOf(
                            usesEnterprisePolicies(
                                scopeUser = AppliedBySystemDeviceOwner::class.java,
                                scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                                scopeParentUser =
                                    AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                                scopeLoginScreen =
                                    AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                            )
                        ),
                )
            }

        assertThat(error).hasMessageThat().contains("Invalid scope 123")
    }

    @Test
    fun canSetPolicyTest_noPolicy_throws() {
        assertThrows(IllegalStateException::class.java) {
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(canSetPolicyTest()),
                classAnnotations = listOf(),
            )
        }
    }

    @Test
    fun canSetPolicyTest_multiplePolicy_throws() {
        val policyUnionPolicies =
            arrayOf(
                AppliedByDeviceOwnerOrProfileOwnerAppliesToOwnUserPolicy::class.java,
                AppliedByDeviceOwnerAppliesToOwnUserPolicy::class.java,
            )

        assertThrows(IllegalStateException::class.java) {
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    canSetPolicyTest(
                        policy = policyUnionPolicies,
                        scope = POLICY_SCOPE_DEVICE,
                    )
                ),
                classAnnotations = listOf(),
            )
        }
    }

    @Test
    fun canSetPolicyTest_scopeAndPolicy_throws() {
        val policy = AppliedByDeviceOwnerOrProfileOwnerAppliesToOwnUserPolicy::class.java

        val exception =
            assertThrows(IllegalStateException::class.java) {
                annotationGenerator.getParameterizedAnnotations(
                    arrayOf(canSetPolicyTest(policy = arrayOf(policy), scope = POLICY_SCOPE_USER)),
                    classAnnotations = listOf(),
                )
            }

        assertThat(exception).hasMessageThat().contains("Exactly 1 of policy/scope must be set")
    }

    @Test
    fun canSetPolicyTest_unionWorksWithMatchingDelegationScopes() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    canSetPolicyTest(
                        policy =
                            arrayOf(
                                DeviceOwnerWithDelegatedScope1::class.java,
                                ProfileOwnerWithDelegatedScope1::class.java,
                            )
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations)
            .containsExactly(
                includeRunOnSystemDeviceOwnerUser(),
                includeRunOnSingleDeviceOwnerUser(),
                includeRunOnAffiliatedProfileOwnerAdditionalUser(),
                includeRunOnProfileOwnerPrimaryUser(),
                includeRunOnProfileOwnerProfileWithNoDeviceOwner(),
                includeRunOnProfileOwnerAdditionalUser(),
            )
    }

    @Test
    fun canSetPolicyTest_unionThrowsIfDelegationScopesDoNotMatch() {
        val exception =
            assertThrows(IllegalStateException::class.java) {
                annotationGenerator.getParameterizedAnnotations(
                    arrayOf(
                        canSetPolicyTest(
                            policy =
                                arrayOf(
                                    DeviceOwnerWithDelegatedScope1::class.java,
                                    DeviceOwnerWithDelegatedScope2::class.java,
                                )
                        )
                    ),
                    classAnnotations = listOf(),
                )
            }

        assertThat(exception)
            .hasMessageThat()
            .contains("Cannot merge multiple policies which define different delegated scopes")
    }

    @Test
    fun canSetPolicyTest_singleTestOnly_returnsSingleAnnotation() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    canSetPolicyTest(
                        policy =
                            arrayOf(
                                AppliedByDeviceOwnerOrProfileOwnerAppliesToOwnUserPolicy::class.java
                            ),
                        singleTestOnly = true,
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations)
            .containsExactly(includeRunOnAffiliatedProfileOwnerAdditionalUser())
    }

    @Test
    fun canSetPolicyTest_singleTestOnly_delegatePolicy_returnsNonDelegateTest() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    canSetPolicyTest(
                        policy = arrayOf(DelegationCertInstallPolicy::class.java),
                        singleTestOnly = true,
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations).containsExactly(includeRunOnSingleDeviceOwnerUser())
    }

    @Test
    fun canSetPolicyTest_singleTestOnly_permissionOnlyPolicy_returnsSinglePermissionAnnotation() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    canSetPolicyTest(
                        policy = arrayOf(PermissionOnlyPolicy::class.java),
                        singleTestOnly = true,
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations).hasSize(1)
        assertThat(parameterizedAnnotations.filterIsInstance<DynamicParameterizedAnnotation>())
            .hasSize(1)
    }

    @Test
    fun canSetPolicyTest_permissionOnlyPolicy_returnsPermissionTest() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(canSetPolicyTest(policy = arrayOf(PermissionOnlyPolicy::class.java))),
                classAnnotations = listOf(),
            )

        parameterizedAnnotations.assertContainsExactlyAnnotations(
            dynamicNames = listOf("Permission_SOME_PERMISSION,Permission_OTHER_PERMISSION")
        )
    }

    @Test
    fun canSetPolicyTest_appOpOnlyPolicy_returnsAppOpTest() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(canSetPolicyTest(policy = arrayOf(AppOpPolicy::class.java))),
                classAnnotations = listOf(),
            )

        parameterizedAnnotations.assertContainsExactlyAnnotations(
            dynamicNames = listOf("AppOp_SOME_APP_OP")
        )
    }

    @Test
    fun policyAppliesTest_hasPolicy_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    policyAppliesTest(
                        policy =
                            arrayOf(
                                AppliedByDeviceOwnerOrProfileOwnerAppliesToOwnUserPolicy::class
                                    .java,
                                AppliedByDeviceOwnerAppliesToOwnUserPolicy::class.java,
                            )
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations)
            .containsExactly(
                includeRunOnSystemDeviceOwnerUser(),
                includeRunOnSingleDeviceOwnerUser(),
                includeRunOnAffiliatedProfileOwnerAdditionalUser(),
                includeRunOnProfileOwnerPrimaryUser(),
                includeRunOnProfileOwnerProfileWithNoDeviceOwner(),
                includeRunOnProfileOwnerAdditionalUser(),
            )
    }

    @Test
    fun policyAppliesTest_withDelegation() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    policyAppliesTest(policy = arrayOf(DelegationCertInstallPolicy::class.java))
                ),
                classAnnotations = listOf(),
            )

        parameterizedAnnotations.assertContainsExactlyAnnotations(
            staticAnnotations =
                listOf(
                    includeRunOnSystemDeviceOwnerUser(),
                    includeRunOnSingleDeviceOwnerUser(),
                ),
            dynamicNames =
                listOf(
                    delegateTestCaseName(
                        includeRunOnSystemDeviceOwnerUser(),
                        DELEGATION_CERT_INSTALL,
                    ),
                    delegateTestCaseName(
                        includeRunOnSingleDeviceOwnerUser(),
                        DELEGATION_CERT_INSTALL,
                    ),
                ),
        )
    }

    @Test
    fun policyAppliesTest_withMixedDelegation() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(policyAppliesTest(policy = arrayOf(MixedDelegationPolicy::class.java))),
                classAnnotations = listOf(),
            )

        parameterizedAnnotations.assertContainsExactlyAnnotations(
            staticAnnotations =
                listOf(
                    includeRunOnSystemDeviceOwnerUser(),
                    includeRunOnSingleDeviceOwnerUser(),
                    includeRunOnOrganizationOwnedProfileOwner(),
                ),
            dynamicNames =
                listOf(
                    delegateTestCaseName(
                        includeRunOnSystemDeviceOwnerUser(),
                        DELEGATION_CERT_INSTALL,
                    ),
                    delegateTestCaseName(
                        includeRunOnSingleDeviceOwnerUser(),
                        DELEGATION_CERT_INSTALL,
                    ),
                ),
        )
    }

    @Test
    fun policyAppliesTest_hasNoPolicy_returnsNoAnnotations() {
        assertThrows(IllegalStateException::class.java) {
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(policyAppliesTest(policy = arrayOf())),
                classAnnotations = listOf(),
            )
        }
    }

    @Test
    fun policyDoesNotApplyTest_hasPolicy_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    policyDoesNotApplyTest(
                        policy =
                            arrayOf(
                                AppliedByDeviceOwnerOrProfileOwnerAppliesToOwnUserPolicy::class
                                    .java,
                                AppliedByDeviceOwnerAppliesToOwnUserPolicy::class.java,
                            )
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations)
            .containsExactly(
                includeRunOnAffiliatedDeviceOwnerSecondaryUser(),
                includeRunOnCloneProfileAlongsideOrganizationOwnedProfile(),
                includeRunOnPrivateProfileAlongsideOrganizationOwnedProfile(),
                includeRunOnParentOfOrganizationOwnedProfileOwner(),
            )
    }

    @Test
    fun policyDoesNotApplyTest_hasNoPolicy_throws() {
        assertThrows(IllegalStateException::class.java) {
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(policyDoesNotApplyTest(policy = arrayOf())),
                classAnnotations = listOf(),
            )
        }
    }

    @Test
    fun policyDoesNotApplyTest_doesNotGenerateDelegationCases() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    policyDoesNotApplyTest(
                        policy = arrayOf(DelegationCertInstallPolicy::class.java)
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations.filterIsInstance<DynamicParameterizedAnnotation>())
            .isEmpty()
    }

    @Test
    fun cannotSetPolicyTest_hasPolicy_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    cannotSetPolicyTest(
                        policy =
                            arrayOf(
                                AppliedByDeviceOwnerOrProfileOwnerAppliesToOwnUserPolicy::class
                                    .java,
                                AppliedByDeviceOwnerAppliesToOwnUserPolicy::class.java,
                            )
                    )
                ),
                classAnnotations = listOf(),
            )

        parameterizedAnnotations.assertContainsExactlyAnnotations(
            staticAnnotations =
                listOf(
                    includeRunOnParentOfOrganizationOwnedProfileOwnerUsingParentInstance(),
                    includeRunOnFinancedDeviceOwnerUser(),
                ),
            dynamicNames = listOf("DelegateWithoutValidScope"),
        )
    }

    @Test
    fun cannotSetPolicyTest_hasNoPolicy_throws() {
        assertThrows(IllegalStateException::class.java) {
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(cannotSetPolicyTest(policy = arrayOf())),
                classAnnotations = listOf(),
            )
        }
    }

    @Test
    fun cannotSetPolicyTest_missingUsesEnterprisePoliciesAnnotationOnParentClass_throws() {
        val error =
            assertThrows(IllegalStateException::class.java) {
                annotationGenerator.getParameterizedAnnotations(
                    arrayOf(cannotSetPolicyTest(scope = POLICY_SCOPE_USER)),
                    classAnnotations = listOf(),
                )
            }

        assertThat(error)
            .hasMessageThat()
            .contains(
                "UsesEnterprisePolicies annotation must be present on the parent class if scope is used"
            )
    }

    @Test
    fun cannotSetPolicyTest_scopeUser_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(cannotSetPolicyTest(scope = POLICY_SCOPE_USER)),
                classAnnotations =
                    listOf(
                        usesEnterprisePolicies(
                            scopeUser = AppliedBySystemDeviceOwner::class.java,
                            scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                            scopeParentUser =
                                AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                            scopeLoginScreen = AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                        )
                    ),
            )

        // It would be unmaintainable to check for all possible test cases here, so we check that
        // there are some annotations and that the one of the scope is not there.
        assertThat(parameterizedAnnotations).isNotEmpty()
        assertThat(parameterizedAnnotations).doesNotContain(includeRunOnSystemDeviceOwnerUser())
    }

    @Test
    fun cannotSetPolicyTest_scopeDevice_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(cannotSetPolicyTest(scope = POLICY_SCOPE_DEVICE)),
                classAnnotations =
                    listOf(
                        usesEnterprisePolicies(
                            scopeUser = AppliedBySystemDeviceOwner::class.java,
                            scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                            scopeParentUser =
                                AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                            scopeLoginScreen = AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                        )
                    ),
            )

        // It would be unmaintainable to check for all possible test cases here, so we check that
        // there are some annotations and that the one of the scope is not there.
        assertThat(parameterizedAnnotations).isNotEmpty()
        assertThat(parameterizedAnnotations).doesNotContain(includeRunOnFinancedDeviceOwnerUser())
    }

    @Test
    fun cannotSetPolicyTest_scopeParentUser_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(cannotSetPolicyTest(scope = POLICY_SCOPE_PARENT_USER)),
                classAnnotations =
                    listOf(
                        usesEnterprisePolicies(
                            scopeUser = AppliedBySystemDeviceOwner::class.java,
                            scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                            scopeParentUser =
                                AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                            scopeLoginScreen = AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                        )
                    ),
            )

        // It would be unmaintainable to check for all possible test cases here, so we check that
        // there are some annotations and that the one of the scope is not there.
        assertThat(parameterizedAnnotations).isNotEmpty()
        assertThat(parameterizedAnnotations)
            .doesNotContain(includeRunOnOrganizationOwnedProfileOwner())
    }

    @Test
    fun cannotSetPolicyTest_scopeLoginScreen_returnsParameterizedAnnotations() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(cannotSetPolicyTest(scope = POLICY_SCOPE_LOGIN_SCREEN)),
                classAnnotations =
                    listOf(
                        usesEnterprisePolicies(
                            scopeUser = AppliedBySystemDeviceOwner::class.java,
                            scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                            scopeParentUser =
                                AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                            scopeLoginScreen = AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                        )
                    ),
            )

        // It would be unmaintainable to check for all possible test cases here, so we check that
        // there are some annotations and that the one of the scope is not there.
        assertThat(parameterizedAnnotations).isNotEmpty()
        assertThat(parameterizedAnnotations)
            .doesNotContain(includeRunOnProfileOwnerProfileWithNoDeviceOwner())
    }

    @Test
    fun cannotSetPolicyTest_invalidScope_throws() {
        val error =
            assertThrows(IllegalStateException::class.java) {
                annotationGenerator.getParameterizedAnnotations(
                    arrayOf(cannotSetPolicyTest(scope = 123)),
                    classAnnotations =
                        listOf(
                            usesEnterprisePolicies(
                                scopeUser = AppliedBySystemDeviceOwner::class.java,
                                scopeDevice = AppliedByFinancedDeviceOwner::class.java,
                                scopeParentUser =
                                    AppliedByOrganizationOwnedProfileOwnerProfile::class.java,
                                scopeLoginScreen =
                                    AppliedByUnaffiliatedProfileOwnerProfile::class.java,
                            )
                        ),
                )
            }

        assertThat(error).hasMessageThat().contains("Invalid scope 123")
    }

    @Test
    fun cannotSetPolicyTest_scopeAndPolicy_throws() {
        val policy = AppliedByDeviceOwnerOrProfileOwnerAppliesToOwnUserPolicy::class.java

        val exception =
            assertThrows(IllegalStateException::class.java) {
                annotationGenerator.getParameterizedAnnotations(
                    arrayOf(
                        cannotSetPolicyTest(policy = arrayOf(policy), scope = POLICY_SCOPE_USER)
                    ),
                    classAnnotations = listOf(),
                )
            }

        assertThat(exception).hasMessageThat().contains("Exactly 1 of policy/scope must be set")
    }

    @Test
    fun canSetPolicyTest_withDelegation() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    canSetPolicyTest(policy = arrayOf(DelegationCertInstallPolicy::class.java))
                ),
                classAnnotations = listOf(),
            )

        parameterizedAnnotations.assertContainsExactlyAnnotations(
            staticAnnotations =
                listOf(
                    includeRunOnSystemDeviceOwnerUser(),
                    includeRunOnSingleDeviceOwnerUser(),
                ),
            dynamicNames =
                listOf(
                    delegateTestCaseName(
                        includeRunOnSystemDeviceOwnerUser(),
                        DELEGATION_CERT_INSTALL,
                    ),
                    delegateTestCaseName(
                        includeRunOnSingleDeviceOwnerUser(),
                        DELEGATION_CERT_INSTALL,
                    ),
                ),
        )
    }

    @Test
    fun canSetPolicyTest_withMixedDelegation() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(canSetPolicyTest(policy = arrayOf(MixedDelegationPolicy::class.java))),
                classAnnotations = listOf(),
            )

        parameterizedAnnotations.assertContainsExactlyAnnotations(
            staticAnnotations =
                listOf(
                    includeRunOnSystemDeviceOwnerUser(),
                    includeRunOnSingleDeviceOwnerUser(),
                    includeRunOnOrganizationOwnedProfileOwner(),
                ),
            dynamicNames =
                listOf(
                    delegateTestCaseName(
                        includeRunOnSystemDeviceOwnerUser(),
                        DELEGATION_CERT_INSTALL,
                    ),
                    delegateTestCaseName(
                        includeRunOnSingleDeviceOwnerUser(),
                        DELEGATION_CERT_INSTALL,
                    ),
                ),
        )
    }

    @Test
    fun cannotSetPolicyTest_withDelegation_onlyAdminStates() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    cannotSetPolicyTest(
                        policy = arrayOf(DelegationCertInstallPolicy::class.java),
                        includeDeviceAdminStates = true,
                        includeNonDeviceAdminStates = false,
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations)
            .containsExactly(
                includeRunOnAffiliatedProfileOwnerAdditionalUser(),
                includeRunOnProfileOwnerAdditionalUser(),
                includeRunOnProfileOwnerPrimaryUser(),
                includeRunOnOrganizationOwnedProfileOwner(),
                includeRunOnFinancedDeviceOwnerUser(),
                includeRunOnParentOfOrganizationOwnedProfileOwnerUsingParentInstance(),
            )
    }

    @Test
    fun cannotSetPolicyTest_withDelegation_nonAdminStates() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    cannotSetPolicyTest(
                        policy = arrayOf(DelegationCertInstallPolicy::class.java),
                        includeDeviceAdminStates = false,
                        includeNonDeviceAdminStates = true,
                    )
                ),
                classAnnotations = listOf(),
            )

        parameterizedAnnotations.assertContainsExactlyAnnotations(
            dynamicNames = listOf("DelegateWithoutValidScope")
        )
    }

    @Test
    fun policyAppliesTest_nonDelegatableStateWithDelegationFlag_doesNotGenerateDelegateAnnotation() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(
                    policyAppliesTest(
                        policy = arrayOf(FinancedDeviceOwnerWithDelegationPolicy::class.java)
                    )
                ),
                classAnnotations = listOf(),
            )

        assertThat(parameterizedAnnotations).containsExactly(includeRunOnFinancedDeviceOwnerUser())
    }

    @Test
    fun canSetPolicyTest_withUnsupportedScope_returnIncludeNone() {
        val parameterizedAnnotations =
            annotationGenerator.getParameterizedAnnotations(
                arrayOf(canSetPolicyTest(scope = POLICY_SCOPE_USER)),
                classAnnotations =
                    listOf(
                        usesEnterprisePolicies(
                            UnsupportedScope::class.java,
                            UnsupportedScope::class.java,
                            UnsupportedScope::class.java,
                            UnsupportedScope::class.java,
                        )
                    ),
            )

        assertThat(parameterizedAnnotations).containsExactly(includeNone())
    }

    fun Set<Annotation>.assertContainsExactlyAnnotations(
        staticAnnotations: List<Any> = emptyList(),
        dynamicNames: List<String> = emptyList(),
    ) {
        val dynamicActual =
            this.filterIsInstance<DynamicParameterizedAnnotation>().map { it.name() }
        val staticActual = this.filter { it !is DynamicParameterizedAnnotation }

        // Assert on dynamic names
        assertWithMessage("dynamicAnnotations()")
            .that(dynamicActual)
            .containsExactlyElementsIn(dynamicNames)

        // Assert on static annotations
        assertWithMessage("staticAnnotations()")
            .that(staticActual)
            .containsExactlyElementsIn(staticAnnotations)
    }

    companion object {
        fun delegateTestCaseName(testCase: Annotation, scope: String) =
            testCase.annotationClass.simpleName + "Delegate_" + scope
    }
}
