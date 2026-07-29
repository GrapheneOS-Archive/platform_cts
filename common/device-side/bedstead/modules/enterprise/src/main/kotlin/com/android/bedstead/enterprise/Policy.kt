/*
 * Copyright (C) 2023 The Android Open Source Project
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

import android.app.role.RoleManager
import android.cts.testapisreflection.clearOverridePermissionStates
import com.android.bedstead.enterprise.annotations.EnsureHasDelegate
import com.android.bedstead.enterprise.annotations.EnsureHasNoDelegate
import com.android.bedstead.enterprise.annotations.EnterprisePolicy
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_AFFILIATED_FULL_USER_PROFILE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_FINANCED_DEVICE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_PARENT_INSTANCE_OF_NON_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_PARENT_INSTANCE_OF_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_PROFILE_OWNER_ON_USER0
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_SINGLE_DEVICE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_SYSTEM_DEVICE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_UNAFFILIATED_FULL_USER_PROFILE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIES_TO_AFFILIATED_OTHER_USERS
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIES_TO_OWN_USER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIES_TO_PARENT
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIES_TO_UNAFFILIATED_OTHER_USERS
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.INHERITABLE
import com.android.bedstead.enterprise.annotations.ensureHasSystemSupervisionRoleHolder
import com.android.bedstead.enterprise.annotations.ensureTestAppInstalledAsPrimaryDPC
import com.android.bedstead.enterprise.annotations.parameterized.IncludeRunOnSystemDeviceOwnerUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnAffiliatedDeviceOwnerSecondaryUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnAffiliatedProfileOwnerAdditionalUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnCloneProfileAlongsideManagedProfile
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnCloneProfileAlongsideManagedProfileUsingParentInstance
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnCloneProfileAlongsideOrganizationOwnedProfile
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnCloneProfileAlongsideOrganizationOwnedProfileUsingParentInstance
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnFinancedDeviceOwnerUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnOrganizationOwnedProfileOwner
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnParentOfOrganizationOwnedProfileOwner
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnParentOfOrganizationOwnedProfileOwnerUsingParentInstance
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnParentOfProfileOwnerUsingParentInstance
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnParentOfProfileOwnerWithNoDeviceOwner
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnPrivateProfileAlongsideManagedProfile
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnPrivateProfileAlongsideManagedProfileUsingParentInstance
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnPrivateProfileAlongsideOrganizationOwnedProfile
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnPrivateProfileAlongsideOrganizationOwnedProfileUsingParentInstance
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnProfileOwnerAdditionalUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnProfileOwnerPrimaryUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnProfileOwnerProfileWithNoDeviceOwner
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnSecondaryUserInDifferentProfileGroupToOrganizationOwnedProfileOwnerProfileUsingParentInstance
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnSecondaryUserInDifferentProfileGroupToProfileOwnerProfile
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnSingleDeviceOwnerUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnSystemDeviceOwnerUser
import com.android.bedstead.enterprise.annotations.parameterized.includeRunOnUnaffiliatedDeviceOwnerSecondaryUser
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DynamicParameterizedAnnotation
import com.android.bedstead.harrier.UserType
import com.android.bedstead.harrier.annotations.FailureMode
import com.android.bedstead.nene.TestApis.roles
import com.android.bedstead.nene.devicepolicy.CommonDevicePolicy
import com.android.bedstead.nene.utils.ShellCommandUtils
import com.android.bedstead.permissions.CommonPermissions
import com.android.bedstead.testapp.TestAppQueryBuilder
import com.android.bedstead.testapps.TestAppsComponent
import com.android.bedstead.testapps.annotations.EnsureTestAppDoesNotHavePermission
import com.android.bedstead.testapps.annotations.EnsureTestAppHasAppOp
import com.android.bedstead.testapps.annotations.EnsureTestAppHasPermission
import com.android.xts.root.annotations.requireRootInstrumentation
import com.google.auto.value.AutoAnnotation
import kotlin.collections.map

/** Utility class for enterprise policy tests. */
object Policy {
    private const val DELEGATE_PACKAGE_NAME = "com.android.Delegate"

    // Delegate scopes to be used for a "CannotSet" state. All delegate scopes except the ones which
    // should allow use of the API will be granted
    private val ALL_DELEGATE_SCOPES =
        setOf(
            CommonDevicePolicy.DELEGATION_CERT_INSTALL,
            CommonDevicePolicy.DELEGATION_APP_RESTRICTIONS,
            CommonDevicePolicy.DELEGATION_BLOCK_UNINSTALL,
            CommonDevicePolicy.DELEGATION_PERMISSION_GRANT,
            CommonDevicePolicy.DELEGATION_PACKAGE_ACCESS,
            CommonDevicePolicy.DELEGATION_ENABLE_SYSTEM_APP,
            CommonDevicePolicy.DELEGATION_INSTALL_EXISTING_PACKAGE,
            CommonDevicePolicy.DELEGATION_KEEP_UNINSTALLED_PACKAGES,
            CommonDevicePolicy.DELEGATION_NETWORK_LOGGING,
            CommonDevicePolicy.DELEGATION_CERT_SELECTION,
            CommonDevicePolicy.DELEGATION_SECURITY_LOGGING,
        )

    // APPLIED_BY_ states that can generate delegate test cases
    private val DELEGATABLE_APPLIED_BY_STATES: Int
        get() =
            (APPLIED_BY_SINGLE_DEVICE_OWNER or
                APPLIED_BY_SYSTEM_DEVICE_OWNER or
                APPLIED_BY_AFFILIATED_FULL_USER_PROFILE_OWNER or
                APPLIED_BY_UNAFFILIATED_FULL_USER_PROFILE_OWNER or
                APPLIED_BY_PROFILE_OWNER_ON_USER0 or
                APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE or
                APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE)

    // This is a map containing all Include* annotations and the flags which lead to them
    // This is not validated - every state must have a single APPLIED_BY annotation
    private val STATE_ANNOTATIONS: Map<Int, List<Annotation>> =
        mapOf(
            ((APPLIED_BY_SYSTEM_DEVICE_OWNER or APPLIES_TO_OWN_USER) to
                listOf(includeRunOnSystemDeviceOwnerUser())),
            ((APPLIED_BY_SYSTEM_DEVICE_OWNER or APPLIES_TO_UNAFFILIATED_OTHER_USERS) to
                listOf(includeRunOnUnaffiliatedDeviceOwnerSecondaryUser())),
            ((APPLIED_BY_SYSTEM_DEVICE_OWNER or APPLIES_TO_AFFILIATED_OTHER_USERS) to
                listOf(includeRunOnAffiliatedDeviceOwnerSecondaryUser())),
            ((APPLIED_BY_SINGLE_DEVICE_OWNER or APPLIES_TO_OWN_USER) to
                listOf(includeRunOnSingleDeviceOwnerUser())),
            ((APPLIED_BY_AFFILIATED_FULL_USER_PROFILE_OWNER or APPLIES_TO_OWN_USER) to
                listOf(includeRunOnAffiliatedProfileOwnerAdditionalUser())),
            ((APPLIED_BY_UNAFFILIATED_FULL_USER_PROFILE_OWNER or APPLIES_TO_OWN_USER) to
                listOf(includeRunOnProfileOwnerAdditionalUser())),
            ((APPLIED_BY_PROFILE_OWNER_ON_USER0 or APPLIES_TO_OWN_USER) to
                listOf(includeRunOnProfileOwnerPrimaryUser())),
            ((APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE or APPLIES_TO_OWN_USER) to
                listOf(includeRunOnProfileOwnerProfileWithNoDeviceOwner())),
            ((APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_TO_OWN_USER) to
                listOf(includeRunOnOrganizationOwnedProfileOwner())),
            ((APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE or APPLIES_TO_PARENT) to
                listOf(includeRunOnParentOfProfileOwnerWithNoDeviceOwner())),
            ((APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_TO_PARENT) to
                listOf(includeRunOnParentOfOrganizationOwnedProfileOwner())),
            ((APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE or
                APPLIES_TO_UNAFFILIATED_OTHER_USERS) to
                listOf(includeRunOnSecondaryUserInDifferentProfileGroupToProfileOwnerProfile())),
            ((APPLIED_BY_PARENT_INSTANCE_OF_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE or
                APPLIES_TO_UNAFFILIATED_OTHER_USERS) to
                listOf(
                    includeRunOnSecondaryUserInDifferentProfileGroupToOrganizationOwnedProfileOwnerProfileUsingParentInstance()
                )),

            // The model here is that APPLIED_BY_PARENT + APPLIES_TO_OWN_USER means
            // it applies to the parent of the DPC - I'm not sure this is the best
            // model (APPLIES_TO_PARENT would also be reasonable)
            ((APPLIED_BY_PARENT_INSTANCE_OF_NON_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE or
                APPLIES_TO_OWN_USER) to
                listOf(includeRunOnParentOfProfileOwnerUsingParentInstance())),
            ((APPLIED_BY_PARENT_INSTANCE_OF_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE or
                APPLIES_TO_OWN_USER) to
                listOf(includeRunOnParentOfOrganizationOwnedProfileOwnerUsingParentInstance())),
            ((APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_TO_OWN_USER) to
                listOf(includeRunOnFinancedDeviceOwnerUser())),
            ((APPLIED_BY_PARENT_INSTANCE_OF_NON_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE or
                APPLIES_TO_OWN_USER or
                INHERITABLE) to
                listOf(
                    includeRunOnCloneProfileAlongsideManagedProfileUsingParentInstance(),
                    includeRunOnPrivateProfileAlongsideManagedProfileUsingParentInstance(),
                )),
            ((APPLIED_BY_PARENT_INSTANCE_OF_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE or
                APPLIES_TO_OWN_USER or
                INHERITABLE) to
                listOf(
                    includeRunOnCloneProfileAlongsideOrganizationOwnedProfileUsingParentInstance(),
                    includeRunOnPrivateProfileAlongsideOrganizationOwnedProfileUsingParentInstance(),
                )),
            ((APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or
                APPLIES_TO_PARENT or
                INHERITABLE) to
                listOf(
                    includeRunOnCloneProfileAlongsideOrganizationOwnedProfile(),
                    includeRunOnPrivateProfileAlongsideOrganizationOwnedProfile(),
                )),
            ((APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE or APPLIES_TO_PARENT or INHERITABLE) to
                listOf(
                    includeRunOnCloneProfileAlongsideManagedProfile(),
                    includeRunOnPrivateProfileAlongsideManagedProfile(),
                )),
        )

    // This must contain one key for every APPLIED_BY that is being used, and maps to the
    // "default" for testing that DPC type
    // in general this will be a state which runs on the same user as the dpc.
    // The key is the APPLIED_BY annotation and the value is a function which takes the policy and
    // a boolean indicating if this is the "can set" state (if it is false - it must be the
    // "cannot set" state). It should return a set of annotations to use.
    private val DPC_STATE_ANNOTATIONS: Map<Int, Annotation> =
        mapOf(
            (APPLIED_BY_SYSTEM_DEVICE_OWNER to includeRunOnSystemDeviceOwnerUser()),
            (APPLIED_BY_SINGLE_DEVICE_OWNER to includeRunOnSingleDeviceOwnerUser()),
            (APPLIED_BY_AFFILIATED_FULL_USER_PROFILE_OWNER to
                includeRunOnAffiliatedProfileOwnerAdditionalUser()),
            (APPLIED_BY_UNAFFILIATED_FULL_USER_PROFILE_OWNER to
                includeRunOnProfileOwnerAdditionalUser()),
            (APPLIED_BY_PROFILE_OWNER_ON_USER0 to includeRunOnProfileOwnerPrimaryUser()),
            (APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE to
                includeRunOnOrganizationOwnedProfileOwner()),
            (APPLIED_BY_UNAFFILIATED_PROFILE_OWNER_PROFILE to
                includeRunOnProfileOwnerProfileWithNoDeviceOwner()),
            (APPLIED_BY_FINANCED_DEVICE_OWNER to includeRunOnFinancedDeviceOwnerUser()),
            (APPLIED_BY_PARENT_INSTANCE_OF_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE to
                includeRunOnParentOfOrganizationOwnedProfileOwnerUsingParentInstance()),
            (APPLIED_BY_PARENT_INSTANCE_OF_NON_ORGANIZATIONAL_OWNED_PROFILE_OWNER_PROFILE to
                includeRunOnParentOfProfileOwnerUsingParentInstance()),
        )

    // The following is a set of permissions grantable by the SystemSupervsion role.
    private val SYSTEM_SUPERVISION_ROLE_PERMISSIONS =
        setOf(
            CommonPermissions.ACCESS_INSTANT_APPS,
            CommonPermissions.KILL_UID,
            CommonPermissions.MANAGE_DEFAULT_APPLICATIONS,
            CommonPermissions.SUSPEND_APPS,
            CommonPermissions.SYSTEM_APPLICATION_OVERLAY,
            CommonPermissions.MANAGE_APP_OPS_MODES,
            CommonPermissions.MANAGE_DEVICE_POLICY_ACCOUNT_MANAGEMENT,
            CommonPermissions.MANAGE_DEVICE_POLICY_APP_RESTRICTIONS,
            CommonPermissions.MANAGE_DEVICE_POLICY_APPS_CONTROL,
            CommonPermissions.MANAGE_DEVICE_POLICY_DEBUGGING_FEATURES,
            CommonPermissions.MANAGE_DEVICE_POLICY_DISPLAY,
            CommonPermissions.MANAGE_DEVICE_POLICY_FACTORY_RESET,
            CommonPermissions.MANAGE_DEVICE_POLICY_FUN,
            CommonPermissions.MANAGE_DEVICE_POLICY_INSTALL_UNKNOWN_SOURCES,
            CommonPermissions.MANAGE_DEVICE_POLICY_KEYGUARD,
            CommonPermissions.MANAGE_DEVICE_POLICY_LOCATION,
            CommonPermissions.MANAGE_DEVICE_POLICY_LOCK,
            CommonPermissions.MANAGE_DEVICE_POLICY_LOCK_CREDENTIALS,
            CommonPermissions.MANAGE_DEVICE_POLICY_LOCK_TASK,
            CommonPermissions.MANAGE_DEVICE_POLICY_MODIFY_USERS,
            CommonPermissions.MANAGE_DEVICE_POLICY_PACKAGE_STATE,
            CommonPermissions.MANAGE_DEVICE_POLICY_RESET_PASSWORD,
            CommonPermissions.MANAGE_DEVICE_POLICY_RUNTIME_PERMISSIONS,
            CommonPermissions.MANAGE_DEVICE_POLICY_SAFE_BOOT,
            CommonPermissions.MANAGE_DEVICE_POLICY_TIME,
            CommonPermissions.MANAGE_PROFILE_AND_DEVICE_OWNERS,
            CommonPermissions.MANAGE_DEVICE_POLICY_CAMERA,
            CommonPermissions.MANAGE_DEVICE_POLICY_PROFILES,
        )

    @AutoAnnotation
    private fun ensureTestAppHasPermission(
        testAppKey: String,
        value: Array<String>,
        failureMode: FailureMode,
    ): EnsureTestAppHasPermission =
        AutoAnnotation_Policy_ensureTestAppHasPermission(testAppKey, value, failureMode)

    @AutoAnnotation
    private fun ensureTestAppDoesNotHavePermission(
        testAppKey: String,
        value: Array<String>,
        failureMode: FailureMode,
    ): EnsureTestAppDoesNotHavePermission =
        AutoAnnotation_Policy_ensureTestAppDoesNotHavePermission(
            testAppKey,
            value,
            failureMode,
        )

    @AutoAnnotation
    private fun ensureTestAppHasAppOp(
        testAppKey: String,
        value: Array<String>,
    ): EnsureTestAppHasAppOp = AutoAnnotation_Policy_ensureTestAppHasAppOp(testAppKey, value)

    @AutoAnnotation
    private fun ensureHasDelegate(
        admin: EnsureHasDelegate.AdminType,
        scopes: Array<String>,
        isPrimary: Boolean,
    ): EnsureHasDelegate = AutoAnnotation_Policy_ensureHasDelegate(admin, scopes, isPrimary)

    private fun generateDelegateAnnotation(
        annotation: Annotation,
        policy: EnterprisePolicyWrapper,
    ): List<Annotation> {
        val existingAnnotations =
            filterAnnotations(
                annotation.annotationType().annotations,
                EnsureHasNoDelegate::class.java,
            )
        return policy.delegatedScopes.map { scope ->
            val newAnnotations =
                existingAnnotations +
                    ensureHasDelegate(
                        EnsureHasDelegate.AdminType.PRIMARY,
                        arrayOf(scope),
                        isPrimary = true,
                    )
            DynamicParameterizedAnnotation(
                (annotation.annotationType().simpleName + "Delegate_" + scope),
                newAnnotations,
            )
        }
    }

    private fun maybeAddDelegationTestCases(
        stateFlags: Int,
        canBeDelegated: Boolean,
        enterprisePolicy: EnterprisePolicyWrapper,
        baseAnnotations: List<Annotation>,
    ): List<Annotation> {
        if (canBeDelegated && enterprisePolicy.canBeDelegated(stateFlags)) {
            return baseAnnotations +
                baseAnnotations.flatMap { annotation ->
                    generateDelegateAnnotation(
                        annotation,
                        enterprisePolicy,
                    )
                }
        }

        return baseAnnotations
    }

    private fun shouldGenerateDelegateTestsForState(appliedByFlags: Int): Boolean {
        return (appliedByFlags and DELEGATABLE_APPLIED_BY_STATES) != 0
    }

    private fun getDpcPolicyAppliesStates(
        enterprisePolicy: EnterprisePolicyWrapper
    ): List<Annotation> =
        STATE_ANNOTATIONS.entries
            .filter { enterprisePolicy.willApply(it.key) }
            .flatMap { entry ->
                maybeAddDelegationTestCases(
                    entry.key,
                    shouldGenerateDelegateTestsForState(entry.key),
                    enterprisePolicy,
                    entry.value,
                )
            }
            .toList()

    /**
     * Get parameterized test runs for the given policy.
     *
     * These are states which should be run where the policy is able to be applied.
     */
    fun policyAppliesStates(enterprisePolicy: EnterprisePolicyWrapper): List<Annotation> {
        val annotations = getDpcPolicyAppliesStates(enterprisePolicy).toMutableList()

        for (appOp in enterprisePolicy.appOps) {
            // TODO(b/219750042): Currently we only test that app ops apply to the current user
            val withAppOpAnnotations: Array<Annotation> =
                arrayOf(
                    ensureTestAppInstalledAsPrimaryDPC(
                        TestAppsComponent.DELEGATE_KEY,
                        TestAppQueryBuilder.queryBuilder()
                            .wherePackageName()
                            .isEqualTo(DELEGATE_PACKAGE_NAME)
                            .toAnnotation(),
                        UserType.INSTRUMENTED_USER,
                    ),
                    ensureTestAppHasAppOp(
                        TestAppsComponent.DELEGATE_KEY,
                        arrayOf(appOp.appliedWith),
                    ),
                )
            annotations.add(
                DynamicParameterizedAnnotation(
                    "AppOp_" + appOp.appliedWith,
                    withAppOpAnnotations,
                )
            )
        }

        for (permission in enterprisePolicy.permissions) {
            annotations.add(generateParameterizedPermissionAnnotation(permission))
        }

        return annotations
    }

    /**
     * Get parameterized test runs for the given policy.
     *
     * These are states which should be run where the policy is not able to be applied.
     */
    fun policyDoesNotApplyStates(enterprisePolicy: EnterprisePolicyWrapper): List<Annotation> {
        return STATE_ANNOTATIONS.entries
            .filter { enterprisePolicy.willNotApply(it.key) }
            .flatMap { it.value }
            .toList()
    }

    /** Get parameterized test runs where the policy cannot be set for the given policy. */
    fun cannotSetPolicyStates(
        enterprisePolicy: EnterprisePolicyWrapper,
        includeDeviceAdminStates: Boolean,
        includeNonDeviceAdminStates: Boolean,
    ): List<Annotation> {
        val annotations = mutableListOf<Annotation>()
        if (includeDeviceAdminStates) {
            annotations.addAll(
                DPC_STATE_ANNOTATIONS.entries
                    .filter { !enterprisePolicy.willApply(it.key) }
                    .map { it.value }
            )
        }

        if (includeNonDeviceAdminStates) {
            val scopes =
                ALL_DELEGATE_SCOPES.filterNot { enterprisePolicy.delegatedScopes.contains(it) }
                    .toTypedArray()
            val existingAnnotations =
                filterAnnotations(
                    IncludeRunOnSystemDeviceOwnerUser::class.java.annotations,
                    EnsureHasNoDelegate::class.java,
                )

            val validPermissions: Array<String> = enterprisePolicy.allAppliedPermissions()

            if (BedsteadJUnit4.isDebug()) {
                // Add a non-DPC with no delegate scopes
                var newAnnotations =
                    existingAnnotations +
                        ensureHasDelegate(
                            EnsureHasDelegate.AdminType.PRIMARY,
                            emptyArray(),
                            isPrimary = true,
                        ) +
                        ensureTestAppDoesNotHavePermission(
                            TestAppsComponent.DELEGATE_KEY,
                            validPermissions,
                            FailureMode.SKIP,
                        )
                annotations.add(
                    DynamicParameterizedAnnotation("DelegateWithNoScopes", newAnnotations)
                )

                for (scope in scopes) {
                    newAnnotations =
                        existingAnnotations +
                            ensureHasDelegate(
                                EnsureHasDelegate.AdminType.PRIMARY,
                                arrayOf(scope),
                                isPrimary = true,
                            )
                    annotations.add(
                        DynamicParameterizedAnnotation(
                            "DelegateWithScope:" + scope,
                            newAnnotations,
                        )
                    )
                }
            } else {
                val newAnnotations =
                    existingAnnotations +
                        ensureHasDelegate(
                            EnsureHasDelegate.AdminType.PRIMARY,
                            scopes,
                            /* isPrimary= */ true,
                        ) +
                        // TODO: We should add @RequireRootInstrumentation if the permission is
                        // root-only
                        //  - but we need to be able to determine that from the host
                        ensureTestAppDoesNotHavePermission(
                            TestAppsComponent.DELEGATE_KEY,
                            validPermissions,
                            FailureMode.SKIP,
                        )
                annotations.add(
                    DynamicParameterizedAnnotation(
                        "DelegateWithoutValidScope",
                        newAnnotations,
                    )
                )
            }
        }

        return annotations
    }

    /** Return `annotations` excluding any which are of type `filteredAnnotationClass`. */
    private fun filterAnnotations(
        annotations: Array<Annotation>,
        filteredAnnotationClass: Class<out Annotation>,
    ): Array<Annotation> =
        annotations.filterNot { filteredAnnotationClass.isInstance(it) }.toTypedArray()

    /** Get state annotations where the policy can be set for the given policy. */
    fun canSetPolicyStates(enterprisePolicy: EnterprisePolicyWrapper): List<Annotation> {
        val annotations =
            DPC_STATE_ANNOTATIONS.entries
                .filter { enterprisePolicy.willApply(it.key) }
                .flatMap { entry ->
                    maybeAddDelegationTestCases(
                        entry.key,
                        /* canBeDelegated= */ true,
                        enterprisePolicy,
                        listOf(entry.value),
                    )
                }
                .toMutableList()

        for (appOp in enterprisePolicy.appOps) {
            // TODO(b/219750042): Currently we only test that app ops can be set as the primary user
            val withAppOpAnnotations =
                arrayOf(
                    ensureTestAppInstalledAsPrimaryDPC(
                        TestAppsComponent.DELEGATE_KEY,
                        TestAppQueryBuilder.queryBuilder()
                            .wherePackageName()
                            .isEqualTo(DELEGATE_PACKAGE_NAME)
                            .toAnnotation(),
                        UserType.INSTRUMENTED_USER,
                    ),
                    ensureTestAppHasAppOp(
                        TestAppsComponent.DELEGATE_KEY,
                        arrayOf(appOp.appliedWith),
                    ),
                )
            annotations.add(
                DynamicParameterizedAnnotation(
                    "AppOp_" + appOp.appliedWith,
                    withAppOpAnnotations,
                )
            )
        }

        for (permission in enterprisePolicy.permissions) {
            annotations.add(generateParameterizedPermissionAnnotation(permission))
        }

        return annotations
    }

    private val isSystemSupervisionRoleHolderPresent: Boolean
        get() = roles().getRoleHolders(RoleManager.ROLE_SYSTEM_SUPERVISION).isNotEmpty()

    /**
     * Generate and return the annotations for parameterizing permission tests based on the passed
     * `permission`.
     */
    private fun generateParameterizedPermissionAnnotation(
        permission: EnterprisePolicy.Permission
    ): Annotation {
        // TODO(b/219750042): Currently we only test that permissions apply to the current user
        val replacementPermissionAnnotations =
            mutableListOf<Annotation>(
                ensureTestAppInstalledAsPrimaryDPC(
                    TestAppsComponent.DELEGATE_KEY,
                    TestAppQueryBuilder.queryBuilder()
                        .wherePackageName()
                        .isEqualTo(DELEGATE_PACKAGE_NAME)
                        .toAnnotation(),
                    UserType.INSTRUMENTED_USER,
                )
            )

        // Check if the set of permissions are grantable by the Supervision role and is not already
        // instrumented as root, otherwise attempt to use Root+Shell to grant the permissions.
        val isSystemSupervisionPermission =
            SYSTEM_SUPERVISION_ROLE_PERMISSIONS.containsAll(permission.appliedWith.toList())
        // Check if the Supervision role holder is already present, if so do not attempt to assign
        // the role to this test instance.
        if (
            isSystemSupervisionPermission &&
                !isSystemSupervisionRoleHolderPresent &&
                !isInstrumentedAsRoot
        ) {
            replacementPermissionAnnotations.add(
                ensureHasSystemSupervisionRoleHolder(UserType.INSTRUMENTED_USER, true)
            )
        } else {
            replacementPermissionAnnotations.addAll(
                listOf(
                    ensureTestAppHasPermission(
                        TestAppsComponent.DELEGATE_KEY,
                        permission.appliedWith,
                        FailureMode.SKIP,
                    ),
                    requireRootInstrumentation(
                        "Use of device policy permission",
                        FailureMode.SKIP,
                    ),
                )
            )
        }

        return DynamicParameterizedAnnotation(
            formatPermissionsForTestName(permission.appliedWith),
            replacementPermissionAnnotations.toTypedArray(),
        )
    }

    private fun formatPermissionsForTestName(permissions: Array<String>): String =
        permissions.joinToString(",") {
            val withoutPrefix = it.removePrefix("android.permission.")
            "Permission_$withoutPrefix"
        }

    // Typically we require @RequireRootInstrumentation to be added for tests that require root
    // instrumentation, but in this case the policy test generation occurs before the test
    // parameters processing. This allows us to preprocess root requirements to determine whether
    // root should be required.
    private val isInstrumentedAsRoot: Boolean
        get() {
            try {
                // Attempt to call on a root-required call, if no error found then root is
                // available.
                ShellCommandUtils.uiAutomation().clearOverridePermissionStates(-1)
                return true
            } catch (_: Throwable) {
                return false
            }
        }

    private fun Annotation.annotationType(): Class<out Annotation> = this.annotationClass.java
}
