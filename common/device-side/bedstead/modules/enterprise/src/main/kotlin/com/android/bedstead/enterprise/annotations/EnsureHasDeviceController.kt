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

import com.android.bedstead.harrier.annotations.meta.AnnotationPriority.Companion.DO_PO_PRIORITY
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import com.android.bedstead.harrier.annotations.meta.UsesAnnotationExecutor
import com.android.bedstead.multiuser.annotations.RequireHeadlessSystemUserMode

/**
 * Mark that a test requires that a device controller is set.
 *
 * @param isPrimary Whether this DPC should be returned by calls to [DeviceState#dpc()].
 *  Only one policy manager per test should be marked as primary.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.TYPE, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@AnnotationPriority(DO_PO_PRIORITY)
// TODO(b/461439459): Require feature flag when the API lands.
@RequireHeadlessSystemUserMode(reason = "Multi-User Management assumes HSUM")
@UsesAnnotationExecutor(UsesAnnotationExecutor.ENTERPRISE)
annotation class EnsureHasDeviceController(
    val isPrimary: Boolean = false,
)
