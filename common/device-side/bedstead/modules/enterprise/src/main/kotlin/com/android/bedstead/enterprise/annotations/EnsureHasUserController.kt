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

import com.android.bedstead.harrier.UserType
import com.android.bedstead.harrier.UserType.INSTRUMENTED_USER
import com.android.bedstead.harrier.annotations.RequireFeature
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority.Companion.DO_PO_PRIORITY
import com.android.bedstead.harrier.annotations.meta.UsesAnnotationExecutor
import com.android.bedstead.multiuser.annotations.RequireHeadlessSystemUserMode
import com.android.bedstead.nene.packages.CommonPackages.FEATURE_DEVICE_ADMIN
import com.android.queryable.annotations.Query
import java.lang.annotation.Repeatable

/**
 * Mark that a test requires that a user controller is set.
 *
 * @param onUser Which user type the user controller should be installed on.
 *  This can only be [UserType.SECONDARY_USER], [UserType.INSTRUMENTED_USER],
 *  [UserType.INITIAL_USER] or [UserType.ADDITIONAL_USER].
 * @param key The key used to identify this DPC.
 *  This can be used with [AdditionalQueryParameters] to modify the requirements for
 *  the DPC.
 * @param dpc Requirements for the DPC. Defaults to the default version of RemoteDPC.
 * @param isPrimary Whether this DPC should be returned by calls to [Devicestate#dpc()].
 *  Only one policy manager per test should be marked as primary.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.TYPE, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@AnnotationPriority(DO_PO_PRIORITY)
@RequireFeature(FEATURE_DEVICE_ADMIN)
// TODO(b/461439459): Require feature flag when the API lands.
@RequireHeadlessSystemUserMode(reason = "Multi-User Management assumes HSUM")
@UsesAnnotationExecutor(UsesAnnotationExecutor.ENTERPRISE)
@Repeatable(EnsureHasUserControllerGroup::class)
annotation class EnsureHasUserController(
    val onUser: UserType = INSTRUMENTED_USER,
    val key: String = DEFAULT_KEY,
    val dpc: Query = Query(),
    val isPrimary: Boolean = false,
) {
    companion object {
        private const val DEFAULT_KEY = "userController"
    }
}
