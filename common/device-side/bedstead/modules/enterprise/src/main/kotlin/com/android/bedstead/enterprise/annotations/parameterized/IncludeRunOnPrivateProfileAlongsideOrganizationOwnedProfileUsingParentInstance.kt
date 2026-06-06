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

package com.android.bedstead.enterprise.annotations.parameterized

import com.android.bedstead.enterprise.annotations.EnsureHasNoDelegate
import com.android.bedstead.enterprise.annotations.EnsureHasWorkProfile
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority.Companion.EARLY
import com.android.bedstead.harrier.annotations.ParameterizedAnnotationScope.ENTERPRISE
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import com.android.bedstead.harrier.annotations.meta.ParameterizedAnnotation
import com.android.bedstead.multiuser.annotations.RequireRunOnPrivateProfile
import com.google.auto.value.AutoAnnotation

/**
 * Parameterize a test so that it runs on the private profile of a user which also has
 * an organization-owned work profile and .dpc() relates to the parent instance of the dpc in the profile.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@AnnotationPriority(EARLY)
@ParameterizedAnnotation(shadows = [IncludeRunOnPrivateProfileAlongsideManagedProfileUsingParentInstance::class], scope = ENTERPRISE)
@RequireRunOnPrivateProfile
@EnsureHasWorkProfile(dpcIsPrimary = true,
        useParentInstanceOfDpc = true,
        isOrganizationOwned = true,
        dpcKey = "dpc")
@EnsureHasNoDelegate
annotation class IncludeRunOnPrivateProfileAlongsideOrganizationOwnedProfileUsingParentInstance

@AutoAnnotation
fun includeRunOnPrivateProfileAlongsideOrganizationOwnedProfileUsingParentInstance(): IncludeRunOnPrivateProfileAlongsideOrganizationOwnedProfileUsingParentInstance {
    return AutoAnnotation_IncludeRunOnPrivateProfileAlongsideOrganizationOwnedProfileUsingParentInstanceKt_includeRunOnPrivateProfileAlongsideOrganizationOwnedProfileUsingParentInstance()
}
