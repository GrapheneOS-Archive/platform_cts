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
package com.android.bedstead.enterprise.annotations

import com.android.bedstead.harrier.annotations.meta.BedsteadTest
import com.android.bedstead.harrier.annotations.meta.RequiresBedsteadJUnit4
import com.google.auto.value.AutoAnnotation
import java.lang.annotation.Inherited
import kotlin.reflect.KClass

// Default value used for scopes that are not supported.
@EnterprisePolicy(dpc = [], permissions = []) public final class UnsupportedScope

/**
 * Mark a test class as testing the given {@code EnterprisePolicy}.
 *
 * This annotation is used when the test annotations use the `scope` parameter.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@RequiresBedsteadJUnit4
@BedsteadTest
@Inherited
annotation class UsesEnterprisePolicies(
    /**
     * The {@link EnterprisePolicy} used when the test annotations use scope {@code
     * POLICY_SCOPE_USER}.
     *
     * Not setting this value indicates the policy can not be set by any admin with scope {@code
     * POLICY_SCOPE_USER}.
     */
    val scopeUser: KClass<*> = UnsupportedScope::class,
    /**
     * The {@link EnterprisePolicy} used when the test annotations use scope {@code
     * POLICY_SCOPE_DEVICE}.
     *
     * Not setting this value indicates the policy can not be set by any admin with scope {@code
     * POLICY_SCOPE_DEVICE}.
     */
    val scopeDevice: KClass<*> = UnsupportedScope::class,
    /**
     * The {@link EnterprisePolicy} used when the test annotations use scope {@code
     * POLICY_SCOPE_PARENT_USER}.
     *
     * Not setting this value indicates the policy can not be set by any admin with scope {@code
     * POLICY_SCOPE_PARENT_USER}.
     */
    val scopeParentUser: KClass<*> = UnsupportedScope::class,
    /**
     * The {@link EnterprisePolicy} used when the test annotations use scope {@code
     * POLICY_SCOPE_LOGIN_SCREEN}.
     *
     * Not setting this value indicates the policy can not be set by any admin with scope {@code
     * POLICY_SCOPE_LOGIN_SCREEN}.
     */
    val scopeLoginScreen: KClass<*> = UnsupportedScope::class,
)

@AutoAnnotation
fun usesEnterprisePolicies(
    scopeUser: Class<*>,
    scopeDevice: Class<*>,
    scopeParentUser: Class<*>,
    scopeLoginScreen: Class<*>,
): UsesEnterprisePolicies {
    return AutoAnnotation_UsesEnterprisePoliciesKt_usesEnterprisePolicies(
        scopeUser,
        scopeDevice,
        scopeParentUser,
        scopeLoginScreen,
    )
}
