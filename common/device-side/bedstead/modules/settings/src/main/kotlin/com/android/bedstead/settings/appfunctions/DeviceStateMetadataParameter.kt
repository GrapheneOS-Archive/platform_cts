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
package com.android.bedstead.settings.appfunctions

import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.annotations.meta.UsesParameterizedTestWithArgumentGenerator
import com.android.bedstead.nene.types.OptionalBoolean
import com.android.bedstead.settings.SETTINGS_PACKAGE_NAME
import com.android.bedstead.settings.SettingsParameterizedTestWithArgumentGenerator

/**
 * Mark a [DeviceStateMetadataParameter] parameter as being parameterized with all preference screens.
 *
 * You must be using the [BedsteadJUnit4] test runner to use this annotation.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME)
@UsesParameterizedTestWithArgumentGenerator(
    SettingsParameterizedTestWithArgumentGenerator::class
)
annotation class DeviceStateMetadataParameter(
    /**
     * Package name of the application for which tests will be generated.
     */
    val packageName: String = SETTINGS_PACKAGE_NAME,

    /**
     * Filters the generated test parameters based on the presence of itemization in the intentUri.
     *
     ** [OptionalBoolean.TRUE] - Generates parameters ONLY for [PerScreenMetadata] WITH itemization.
     ** [OptionalBoolean.FALSE] - Generates parameters ONLY for [PerScreenMetadata] WITHOUT itemization.
     ** [OptionalBoolean.ANY] - Generates parameters for all [PerScreenMetadata] (no filtering).
     */
    val itemization: OptionalBoolean = OptionalBoolean.ANY
)
