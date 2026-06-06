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

package com.android.bedstead.enterprise.annotations.parameterized;

import static com.android.bedstead.harrier.annotations.meta.AnnotationPriority.EARLY;
import static com.android.bedstead.harrier.annotations.ParameterizedAnnotationScope.ENTERPRISE;

import com.android.bedstead.enterprise.annotations.EnsureHasWorkProfile;
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority;
import com.android.bedstead.multiuser.annotations.RequireRunOnAdditionalUser;
import com.android.bedstead.enterprise.annotations.EnsureHasNoDelegate;
import com.android.bedstead.harrier.annotations.meta.ParameterizedAnnotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Parameterize a test so that it runs on a device which has a primary and organization owned work
 * profile, but runs the test on a secondary user which is in a different profile group. The DPC
 * uses the parent instance.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@AnnotationPriority(EARLY)
@ParameterizedAnnotation(scope = ENTERPRISE)
@RequireRunOnAdditionalUser
@EnsureHasWorkProfile(dpcIsPrimary = true, isOrganizationOwned = true,
        useParentInstanceOfDpc = true, dpcKey = "dpc")
@EnsureHasNoDelegate
public @interface IncludeRunOnSecondaryUserInDifferentProfileGroupToOrganizationOwnedProfileOwnerProfileUsingParentInstance {
}
