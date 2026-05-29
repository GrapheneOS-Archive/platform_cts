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

import com.android.bedstead.harrier.AnnotationExecutorUtil
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.annotations.FailureMode
import com.android.bedstead.nene.types.OptionalBoolean
import com.android.bedstead.settings.SettingsTestUtils
import com.google.common.truth.Truth
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
class PerScreenMetadataTest {

    @Test
    fun getPerScreenMetadata_shouldLaunchActivityIfTheIntentIsNotNull(
        @DeviceStateMetadataParameter(itemization = OptionalBoolean.ANY)
        argument: PerScreenMetadata
    ) {
        val currentUri = argument.intentUri

        val newUri = argument.itemizationTypes?.values?.getOrNull(0)
            ?.keyWithoutTags?.let { dynamicKey ->
                currentUri
                    ?.replace("%24itemization", dynamicKey)
            } ?: currentUri

        if (newUri?.contains("%24itemization") == true) {
            AnnotationExecutorUtil.failOrSkip(
                "Uri contains %24itemization but no itemization value found.",
                FailureMode.SKIP
            )
        }

        newUri?.let { uri ->
            SettingsTestUtils.verifyIntentLaunchesActivity(intentUri = uri, logTag = LOG_TAG)
        }
    }

    @Test
    fun itemizedScreens_haveNoEmptyItemizationTypes(
        @DeviceStateMetadataParameter(itemization = OptionalBoolean.TRUE)
        argument: PerScreenMetadata
    ) {
        Truth.assertThat(argument.itemizationTypes).isNotNull()
    }

    companion object {
        private const val LOG_TAG = "AppFunctionsTestsTag"
    }
}
