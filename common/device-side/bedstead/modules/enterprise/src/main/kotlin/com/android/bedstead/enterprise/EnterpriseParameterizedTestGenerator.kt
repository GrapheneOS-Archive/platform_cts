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
package com.android.bedstead.enterprise

import android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_LOGIN_SCREEN
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_PARENT_USER
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest
import com.android.bedstead.enterprise.annotations.EnterprisePolicy
import com.android.bedstead.enterprise.annotations.PolicyAppliesTest
import com.android.bedstead.enterprise.annotations.PolicyDoesNotApplyTest
import com.android.bedstead.enterprise.annotations.UsesEnterprisePolicies
import com.android.bedstead.harrier.DynamicParameterizedAnnotation
import com.android.bedstead.harrier.ParameterizedTestGenerator
import com.android.bedstead.harrier.annotations.parameterized.includeNone

/** [ParameterizedTestGenerator] for Enterprise */
@Suppress("unused")
class EnterpriseParameterizedTestGenerator : ParameterizedTestGenerator {

    override fun generateReplacementAnnotations(
        annotation: Annotation,
        classAnnotations: List<Annotation>,
    ): List<Annotation> =
        when (annotation) {
            is PolicyAppliesTest ->
                Policy.policyAppliesStates(EnterprisePolicyWrapper.unionPolicies(annotation.policy))
                    .filterShadowing()
            is PolicyDoesNotApplyTest ->
                Policy.policyDoesNotApplyStates(
                        EnterprisePolicyWrapper.unionPolicies(annotation.policy)
                    )
                    .filterShadowed()

            is CannotSetPolicyTest -> annotation.logic(classAnnotations)
            is CanSetPolicyTest -> annotation.logic(classAnnotations)
            else -> emptyList()
        }.returnIncludeNoneIfEmpty()

    private fun CannotSetPolicyTest.logic(classAnnotations: List<Annotation>): List<Annotation> {
        validate()

        val enterprisePolicy =
            if (policy.isNotEmpty()) {
                EnterprisePolicyWrapper.unionPolicies(policy)
            } else {
                check(scope != 0) { "validate() should have rejected this annotation" }
                getPolicyWithScope(classAnnotations, scope)
            }

        return Policy.cannotSetPolicyStates(
                enterprisePolicy,
                includeDeviceAdminStates,
                includeNonDeviceAdminStates,
            )
            .filterShadowed()
    }

    private fun CannotSetPolicyTest.validate() {
        var numberOfUniquePolicySet = 0
        if (policy.isNotEmpty()) numberOfUniquePolicySet++
        if (scope != 0) numberOfUniquePolicySet++
        check(numberOfUniquePolicySet == 1) { "Exactly 1 of policy/scope must be set" }
    }

    private fun CanSetPolicyTest.logic(classAnnotations: List<Annotation>): List<Annotation> {
        validate()

        val enterprisePolicy =
            if (policy.isNotEmpty()) {
                EnterprisePolicyWrapper.unionPolicies(policy)
            } else {
                check(scope != 0) { "validate() should have rejected this annotation" }
                getPolicyWithScope(classAnnotations, scope)
            }

        return Policy.canSetPolicyStates(enterprisePolicy)
            .filterShadowing()
            .applySingleTestOnly(singleTestOnly)
    }

    private fun CanSetPolicyTest.validate() {
        var numberOfUniquePolicySet = 0
        if (policy.isNotEmpty()) numberOfUniquePolicySet++
        if (scope != 0) numberOfUniquePolicySet++
        check(numberOfUniquePolicySet == 1) {
            "Exactly 1 of policy/scope must be set"
        }
    }

    private fun List<Annotation>.applySingleTestOnly(singleTestOnly: Boolean): List<Annotation> {
        if (!singleTestOnly || isEmpty()) return this

        val sorted =
            sortedWith(
                compareBy(
                    // Prefer DPC tests over permission / app ops / delegation tests
                    { if (it is DynamicParameterizedAnnotation) 1 else 0 },
                    {
                        if (it is DynamicParameterizedAnnotation) it.name()
                        else it.annotationClass.java.name
                    },
                )
            )
        return listOf(sorted.first())
    }

    private fun List<Annotation>.returnIncludeNoneIfEmpty(): List<Annotation> {
        return ifEmpty { listOf(includeNone()) }
    }

    /**
     * Finds the [UsesEnterprisePolicies] annotation from the parent class's annotations, and
     * returns the [EnterprisePolicy] for the given [scope].
     */
    private fun getPolicyWithScope(
        classAnnotations: List<Annotation>,
        scope: Int,
    ): EnterprisePolicyWrapper {
        val policyUnderTest =
            classAnnotations.find { it is UsesEnterprisePolicies } as? UsesEnterprisePolicies?
        if (policyUnderTest == null) {
            throw IllegalStateException(
                "UsesEnterprisePolicies annotation must be present on the parent class if scope is used"
            )
        }
        val policyClass =
            when (scope) {
                POLICY_SCOPE_USER -> policyUnderTest.scopeUser
                POLICY_SCOPE_DEVICE -> policyUnderTest.scopeDevice
                POLICY_SCOPE_PARENT_USER -> policyUnderTest.scopeParentUser
                POLICY_SCOPE_LOGIN_SCREEN -> policyUnderTest.scopeLoginScreen
                else ->
                    throw IllegalStateException(
                        "Invalid scope $scope. Must be one of POLICY_SCOPE_USER, " +
                            "POLICY_SCOPE_DEVICE, POLICY_SCOPE_PARENT_USER, " +
                            "POLICY_SCOPE_LOGIN_SCREEN"
                    )
            }
        return EnterprisePolicyWrapper.fromPolicyClass(policyClass.java)
    }
}
