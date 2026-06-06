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

import com.android.bedstead.harrier.AnnotationExecutorUtil.checkFailOrSkip
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.annotations.FailureMode
import com.android.bedstead.settings.appfunctions.AppFunctionsComponent.ITEMIZATION_PREFIX
import com.google.common.truth.Truth
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
class MetadataItemsTest {

    @Test
    fun deviceStateItemMetadata_possibleValuesStartsWithItemizationPrefix(
        @DeviceStateItemMetadataParameter
        itemMetadata: DeviceStateItemMetadata
    ) {
        Truth.assertThat(itemMetadata.possibleValues).isNotNull()
        Truth.assertThat(itemMetadata.possibleValues).startsWith(ITEMIZATION_PREFIX)
    }

    @Test
    fun deviceStateItemMetadata_ItemizationIsPresentForEveryKey(
        @DeviceStateItemMetadataParameter
        itemMetadata: DeviceStateItemMetadata
    ) {
        checkFailOrSkip(
            "possibleValues doesn't start with itemization prefix",
            itemMetadata.possibleValues?.startsWith(ITEMIZATION_PREFIX) == true,
            FailureMode.SKIP
        )
        checkFailOrSkip(
            "itemizationType is null, possibleValues=${itemMetadata.possibleValues}",
            itemMetadata.itemizationType != null,
            FailureMode.FAIL
        )
    }
}
