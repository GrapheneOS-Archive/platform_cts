/*
 * Copyright (C) 2026 The Android Open Source Project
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

import com.android.bedstead.harrier.annotations.RequireFeature
import com.android.bedstead.harrier.annotations.RequireResourcesBooleanValue
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import com.android.bedstead.nene.packages.CommonPackages.FEATURE_DEVICE_ADMIN

/**
 * Mark that a test requires single user device management modes. This will check that
 * config_disableSingleUserDeviceManagementModes is set to false. If this is not the case, the test
 * will end with ASSUMPTION_FAILED.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.TYPE, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@AnnotationPriority(AnnotationPriority.EARLY)
@RequireFeature(FEATURE_DEVICE_ADMIN)
@RequireResourcesBooleanValue(
    configName = "config_disableSingleUserDeviceManagementModes",
    requiredValue = false,
)
annotation class RequireSingleUserManagementModesEnabled()
