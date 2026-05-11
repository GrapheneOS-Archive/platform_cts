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

import com.android.bedstead.enterprise.annotations.EnterprisePolicy
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_FLAGS

/**
 * A wrapper around an [EnterprisePolicy] annotation, along with the class name of the policy that
 * it is being used for.
 *
 * This wrapper serves two purposes:
 * 1. It is more efficient to use, because it removes the need for reflection calls that the
 *    annotation had.
 * 2. It allows us to add direct method calls to the wrapper that help keep calling code clean.
 */
class EnterprisePolicyWrapper(
    val policyClass: String,
    val dpc: IntArray,
    val permissions: Array<EnterprisePolicy.Permission>,
    val appOps: Array<EnterprisePolicy.AppOp>,
    val delegatedScopes: Array<String>,
) {
    fun willApply(annotationFlag: Int): Boolean {
        return hasDpcWithFlag(annotationFlag)
    }

    fun willNotApply(annotationFlag: Int): Boolean {
        if (
            isFlagSet(annotationFlag, EnterprisePolicy.DO_NOT_APPLY_TO_POLICY_DOES_NOT_APPLY_TESTS)
        ) {
            return false // We don't support using this annotation for PolicyDoesNotApply tests
        }

        val appliedByFlag = APPLIED_BY_FLAGS and annotationFlag
        val otherFlags = annotationFlag xor appliedByFlag // remove the appliedByFlag
        return dpc.any { isFlagSet(it, appliedByFlag) && !isFlagSet(it, otherFlags) }
    }

    fun hasDpcWithFlag(matchingFlag: Int): Boolean {
        return dpc.any { isFlagSet(it, matchingFlag) }
    }

    fun appliedByFlags(): Int {
        return dpc.fold(initial = 0) { acc, flag -> acc or flag }
    }

    fun allAppliedPermissions(): Array<String> {
        return permissions.flatMap { it.appliedWith.toList() }.toTypedArray()
    }

    private fun validate() {
        var usedAppliedByFlags = 0

        for (value in dpc) {
            val appliedByFlags = value and APPLIED_BY_FLAGS

            check(appliedByFlags != 0) {
                ("All entries in EnterprisePolicy.dpc must contain at least 1 APPLIED_BY flag." +
                    "Policy " +
                    policyClass +
                    " did not.")
            }

            val newUsedAppliedByFlags = usedAppliedByFlags or appliedByFlags
            check(newUsedAppliedByFlags != usedAppliedByFlags) {
                ("Cannot have more than one policy flag APPLIED by the same component. " +
                    "Error in policy " +
                    policyClass)
            }
            usedAppliedByFlags = newUsedAppliedByFlags
        }
    }

    companion object {
        /** Static factory method to create an EnterprisePolicyWrapper from a policy class. */
        fun fromPolicyClass(policy: Class<*>): EnterprisePolicyWrapper {
            val enterprisePolicy =
                policy.getAnnotation(EnterprisePolicy::class.java)
                    ?: throw IllegalStateException(
                        "Policy class must be annotated with EnterprisePolicy"
                    )

            val wrapper =
                EnterprisePolicyWrapper(
                    policy.name,
                    enterprisePolicy.dpc,
                    enterprisePolicy.permissions,
                    enterprisePolicy.appOps,
                    enterprisePolicy.delegatedScopes,
                )
            wrapper.validate()
            return wrapper
        }

        /**
         * Get a list of [EnterprisePolicyWrapper] objects, one for each of the classes in
         * [policies].
         */
        @JvmStatic
        fun fromPolicyClasses(policies: Array<Class<*>>): List<EnterprisePolicyWrapper> {
            check(policies.isNotEmpty()) { "Cannot get EnterprisePolicy for zero policy classes" }
            return policies.map { fromPolicyClass(it) }
        }

        @JvmStatic
        fun isFlagSet(value: Int, matchingFlag: Int): Boolean {
            return (value and matchingFlag) == matchingFlag
        }
    }
}
