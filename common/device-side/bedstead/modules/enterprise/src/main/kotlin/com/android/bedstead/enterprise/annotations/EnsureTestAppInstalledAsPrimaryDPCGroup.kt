/*
 * Copyright (C) 2024 The Android Open Source Project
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

import com.android.bedstead.enterprise.annotations.EnsureTestAppInstalledAsPrimaryDPC.Companion.ENSURE_TEST_APP_INSTALLED_AS_PRIMARY_DPC_PRIORITY
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import com.android.bedstead.harrier.annotations.meta.RepeatingAnnotation

@Target(
    AnnotationTarget.FUNCTION,
    AnnotationTarget.CLASS
)
@Retention(AnnotationRetention.RUNTIME)
@AnnotationPriority(ENSURE_TEST_APP_INSTALLED_AS_PRIMARY_DPC_PRIORITY)
@RepeatingAnnotation
annotation class EnsureTestAppInstalledAsPrimaryDPCGroup(
    vararg val value: EnsureTestAppInstalledAsPrimaryDPC,
)
