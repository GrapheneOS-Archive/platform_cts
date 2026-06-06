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
package com.android.xts.root.annotations

import com.android.bedstead.harrier.annotations.FailureMode
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import com.android.bedstead.harrier.annotations.meta.UsesAnnotationExecutor
import com.google.auto.value.AutoAnnotation

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
// This executes immediately after RequireAdbRoot
@AnnotationPriority(AnnotationPriority.FIRST + 1)
@UsesAnnotationExecutor(UsesAnnotationExecutor.ROOT)
@RequireAdbRoot(reason = "adb root is a prerequisite of root instrumentation")
annotation class RequireRootInstrumentation(
    val reason: String,

    val failureMode: FailureMode = FailureMode.SKIP,
)

@AutoAnnotation
fun requireRootInstrumentation(
    reason: String,
    failureMode: FailureMode
): RequireRootInstrumentation =
    AutoAnnotation_RequireRootInstrumentationKt_requireRootInstrumentation(reason, failureMode)
