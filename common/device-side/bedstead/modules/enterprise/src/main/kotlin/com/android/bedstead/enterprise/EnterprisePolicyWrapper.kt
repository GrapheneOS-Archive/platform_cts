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
    private val policyClass: String,
    private val dpc: IntArray,
    private val permissions: Array<EnterprisePolicy.Permission>,
    private val appOps: Array<EnterprisePolicy.AppOp>,
    private val delegatedScopes: Array<String>,
) {
    constructor(
        policyClass: String,
        policy: EnterprisePolicy,
    ) : this(policyClass, policy.dpc, policy.permissions, policy.appOps, policy.delegatedScopes)

    fun policyClass(): String = policyClass

    fun dpc(): IntArray = dpc

    fun permissions(): Array<EnterprisePolicy.Permission> = permissions

    fun appOps(): Array<EnterprisePolicy.AppOp> = appOps

    fun delegatedScopes(): Array<String> = delegatedScopes

    companion object {
        /** Get [EnterprisePolicyWrapper] values along with the class it was annotated on */
        @JvmStatic
        fun getEnterprisePolicyWithCallingClass(
            policies: Array<Class<*>>
        ): List<EnterprisePolicyWrapper> {
            check(policies.isNotEmpty()) { "Cannot get EnterprisePolicy for zero policy classes" }

            return policies.map { policy ->
                val enterprisePolicy =
                    policy.getAnnotation(EnterprisePolicy::class.java)
                        ?: throw IllegalStateException(
                            "Policy class must be annotated with EnterprisePolicy"
                        )

                Policy.validateFlags(policy.name, enterprisePolicy.dpc)

                EnterprisePolicyWrapper(policy.name, enterprisePolicy)
            }
        }
    }
}
