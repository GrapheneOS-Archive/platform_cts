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
import com.android.bedstead.nene.types.OptionalBoolean
import com.google.common.truth.Truth
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
class HappyPathTest {

    @Test
    fun getWritableDeviceStateItemKey_changingValueOfThePreferenceIsSuccessful(
        @DeviceStateItemsParameter(
            isWritable = OptionalBoolean.TRUE,
        )
        deviceStateItem: DeviceStateItem
    ) {
        checkFailOrSkip(
            deviceStateItem.value,
            deviceStateItem.value != "Error: Not allowed to read value",
            FailureMode.SKIP
        )
        assertThat(deviceStateItem.metadata!!.possibleValues).isNotNull()

        val newValue = deviceStateItem.metadata!!.arbitraryValue(deviceStateItem.value!!)
        val setResponse = client.setDeviceStateItem(
            key = deviceStateItem.key,
            value = newValue,
            itemizationKey = deviceStateItem.itemizationKey
        )
        val deviceStateItemResponse = setResponse!!.resultDocument.asSetDeviceStateItemResult()

        Truth.assertWithMessage(
            "failureReason=${deviceStateItemResponse.failureReason}, " +
                "possibleValues=${deviceStateItem.metadata!!.possibleValues}, " +
                "newValue=$newValue, " +
                "currentValue=${deviceStateItem.value}"
        ).that(deviceStateItemResponse.failureReason).isNull()
        assertThat(deviceStateItemResponse.isSuccessful).isEqualTo(true)
        assertThat(deviceStateItemResponse.currentValue).isEqualTo(newValue)

        // restore original state
        val secondSetResponse = client.setDeviceStateItem(
            key = deviceStateItem.key,
            value = deviceStateItem.value!!,
            itemizationKey = deviceStateItem.itemizationKey
        )
        assertThat(
            secondSetResponse?.resultDocument?.asSetDeviceStateItemResult()?.isSuccessful
        ).isTrue()
    }

    companion object {
        val client = AppFunctionsBlockingClient()
    }
}
