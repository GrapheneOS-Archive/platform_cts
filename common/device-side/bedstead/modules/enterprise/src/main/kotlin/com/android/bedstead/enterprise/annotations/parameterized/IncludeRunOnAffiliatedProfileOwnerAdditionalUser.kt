/*
 * Copyright (C) 2021 The Android Open Source Project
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

package com.android.bedstead.enterprise.annotations.parameterized

import com.android.bedstead.enterprise.annotations.EnsureHasDeviceOwner
import com.android.bedstead.enterprise.annotations.EnsureHasNoDelegate
import com.android.bedstead.enterprise.annotations.EnsureHasProfileOwner
import com.android.bedstead.harrier.annotations.ParameterizedAnnotationScope.ENTERPRISE
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import com.android.bedstead.harrier.annotations.meta.ParameterizedAnnotation
import com.android.bedstead.multiuser.annotations.RequireRunOnAdditionalUser
import com.google.auto.value.AutoAnnotation

/**
 * Parameterize a test so that it runs on a affiliated secondary user on a device with a Device
 * Owner - with the profile owner set as primary.
 */
@Target(
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY_GETTER,
    AnnotationTarget.PROPERTY_SETTER,
    AnnotationTarget.CLASS,
)
@Retention(AnnotationRetention.RUNTIME)
@AnnotationPriority(AnnotationPriority.EARLY)
@ParameterizedAnnotation(
    shadows = [IncludeRunOnUnaffiliatedProfileOwnerAdditionalUser::class],
    scope = ENTERPRISE,
)
@RequireRunOnAdditionalUser
@EnsureHasDeviceOwner(affiliationIds = ["affiliated"], key = "dpc")
@EnsureHasProfileOwner(affiliationIds = ["affiliated"], isPrimary = true, key = "dpc")
@EnsureHasNoDelegate
annotation class IncludeRunOnAffiliatedProfileOwnerAdditionalUser

@AutoAnnotation
fun includeRunOnAffiliatedProfileOwnerAdditionalUser():
    IncludeRunOnAffiliatedProfileOwnerAdditionalUser {
    return AutoAnnotation_IncludeRunOnAffiliatedProfileOwnerAdditionalUserKt_includeRunOnAffiliatedProfileOwnerAdditionalUser()
}
