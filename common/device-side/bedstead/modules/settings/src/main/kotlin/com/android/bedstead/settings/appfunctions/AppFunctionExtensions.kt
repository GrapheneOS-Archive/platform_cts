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

import android.app.appsearch.GenericDocument
import com.android.bedstead.settings.appfunctions.PerScreenDeviceStates.Companion.extraPackageName

/**
 * Extracts [DeviceStateItem] from device state item result.
 */
fun GenericDocument.asDeviceStateItemResult(): DeviceStateItem {
    return getPropertyDocument(
        "androidAppfunctionsReturnValue.deviceStateItem"
    )!!.asDeviceStateItem()
}

/**
 * Extracts [SetDeviceStateItemResponse] from set device state item result.
 */
fun GenericDocument.asSetDeviceStateItemResult(): SetDeviceStateItemResponse {
    return getPropertyDocument(
        "androidAppfunctionsReturnValue"
    )!!.asSetDeviceStateItemResponse()
}

internal fun GenericDocument.asDeviceStateMetadataResult(): List<PerScreenMetadata> =
    getPropertyDocumentArray(
        "androidAppfunctionsReturnValue.perScreenMetadata"
    )!!.map {
        it.asPerScreenMetadata()
    }

internal fun GenericDocument.asDeviceStateResult(): List<PerScreenDeviceStates> =
    getPropertyDocumentArray(
        "androidAppfunctionsReturnValue.perScreenDeviceStates"
    )!!.map {
        it.asPerScreenDeviceStates()
    }

private fun GenericDocument.asPerScreenDeviceStates(): PerScreenDeviceStates {
    val description = getPropertyString("description")!!
    val closingBracketIndex = description.indexOf(']')
    return PerScreenDeviceStates(
        key = description.takeIf {
            it.startsWith(KEY_PREFIX)
        }?.substring(KEY_PREFIX.length, closingBracketIndex),
        intentUri = getPropertyString("intentUri"),
        deviceStateItems = getPropertyDocumentArray("deviceStateItems")?.map {
            it.asDeviceStateItem(itemizationKey = extraPackageName(description))
        } ?: emptyList(),
        description = description.substring(closingBracketIndex + 1)
    )
}

private fun GenericDocument.asDeviceStateItem(itemizationKey: String = ""): DeviceStateItem {
    val key = getPropertyString("key")!!
    return DeviceStateItem(
        key = key,
        jsonValue = getPropertyString("jsonValue"),
        name = getPropertyDocument("name")?.asLocalizedString(),
        purpose = getPropertyString("purpose"),
        metadata = AppFunctionsComponent.findItemMetadata(key),
        itemizationKey = itemizationKey,
    )
}

private fun GenericDocument.asLocalizedString() = LocalizedString(
    english = getPropertyString("english")!!,
    localized = getPropertyString("localized")!!,
)

private fun GenericDocument.asPerScreenMetadata() = PerScreenMetadata(
    description = getPropertyString("description")!!,
    intentUri = getPropertyString("intentUri"),
    deviceStateItemsMetadata = getPropertyDocumentArray("deviceStateItemsMetadata")?.map {
        it.asDeviceStateItemMetadata()
    } ?: listOf(),
    itemizationTypes = getPropertyStringArray("itemizationTypes")?.toList()?.getOrNull(0)?.let {
        AppFunctionsComponent.findItemizationTypeByKey(it)
    }

)

private fun GenericDocument.asDeviceStateItemMetadata(): DeviceStateItemMetadata {
    val possibleValues = getPropertyString("possibleValues")
    return DeviceStateItemMetadata(
        key = getPropertyString("key")!!,
        name = getPropertyDocument("name")?.asLocalizedString(),
        possibleValues = possibleValues,
        purpose = getPropertyString("purpose"),
        writable = getPropertyBoolean("writable"),
        itemizationType = AppFunctionsComponent.findItemizationType(possibleValues)
    )
}

private fun GenericDocument.asSetDeviceStateItemResponse() = SetDeviceStateItemResponse(
    currentValue = getPropertyString("currentValue")!!,
    failureReason = getPropertyString("failureReason"),
    isSuccessful = getPropertyBoolean("isSuccessful")
)

internal fun GenericDocument.asItemizationType() = ItemizationType(
    hintText = getPropertyString("hintText")!!,
    key = getPropertyString("key")!!,
    values = getPropertyDocumentArray("values")!!.map {
        it.asItemizationDetail()
    }
)

private fun GenericDocument.asItemizationDetail() = ItemizationDetail(
    key = getPropertyString("key")!!,
    value = getPropertyString("value")!!
)

private const val KEY_PREFIX = "[key="
