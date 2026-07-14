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
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.settings.SETTINGS_PACKAGE_NAME
import com.android.bedstead.settings.appfunctions.PerScreenDeviceStates.Companion.extraPackageName

/**
 * Extracts [DeviceStateItem] from device state item result.
 */
internal fun GenericDocument.asDeviceStateItemResult(
    appFunctionsCache: AppFunctionsCache?
): DeviceStateItem {
    return getPropertyDocument(
        "androidAppfunctionsReturnValue.deviceStateItem"
    )!!.asDeviceStateItem(appFunctionsCache)
}

/**
 * Extracts [SetDeviceStateItemResponse] from set device state item result.
 */
fun GenericDocument.asSetDeviceStateItemResult(): SetDeviceStateItemResponse {
    return getPropertyDocument(
        "androidAppfunctionsReturnValue"
    )!!.asSetDeviceStateItemResponse()
}

internal fun GenericDocument.asDeviceStateMetadataResult(
    appFunctionsCache: AppFunctionsCache?
): List<PerScreenMetadata> =
    getPropertyDocumentArray(
        "androidAppfunctionsReturnValue.perScreenMetadata"
    )?.map {
        it.asPerScreenMetadata(appFunctionsCache)
    } ?: emptyList()

internal fun GenericDocument.asDeviceStateResult(
    appFunctionsCache: AppFunctionsCache?
): List<PerScreenDeviceStates> =
    getPropertyDocumentArray(
        "androidAppfunctionsReturnValue.perScreenDeviceStates"
    )?.map {
        it.asPerScreenDeviceStates(appFunctionsCache)
    } ?: emptyList()

private fun GenericDocument.asPerScreenDeviceStates(
    appFunctionsCache: AppFunctionsCache?
): PerScreenDeviceStates {
    val description = getPropertyString("description")!!
    val closingBracketIndex = description.indexOf(']')
    return PerScreenDeviceStates(
        key = description.takeIf {
            it.startsWith(KEY_PREFIX)
        }?.substring(KEY_PREFIX.length, closingBracketIndex),
        intentUri = getPropertyString("intentUri"),
        deviceStateItems = getPropertyDocumentArray("deviceStateItems")?.map {
            it.asDeviceStateItem(
                appFunctionsCache,
                itemizationKey = extraPackageName(description)
            )
        } ?: emptyList(),
        description = description.substring(closingBracketIndex + 1)
    )
}

private fun GenericDocument.asDeviceStateItem(
    appFunctionsCache: AppFunctionsCache?,
    itemizationKey: String = ""
): DeviceStateItem {
    val key = getPropertyString("key")!!
    return DeviceStateItem(
        key = key,
        jsonValue = getPropertyString("jsonValue"),
        name = getPropertyDocument("name")?.asLocalizedString(),
        purpose = getPropertyString("purpose"),
        metadata = appFunctionsCache?.findItemMetadata(key),
        itemizationKey = itemizationKey,
    )
}

private fun GenericDocument.asLocalizedString() = LocalizedString(
    english = getPropertyString("english")!!,
    localized = getPropertyString("localized")!!,
)

private fun GenericDocument.asPerScreenMetadata(
    appFunctionsCache: AppFunctionsCache?
) = PerScreenMetadata(
    description = getPropertyString("description")!!,
    intentUri = getPropertyString("intentUri"),
    deviceStateItemsMetadata = getPropertyDocumentArray("deviceStateItemsMetadata")?.map {
        it.asDeviceStateItemMetadata(appFunctionsCache)
    } ?: listOf(),
    itemizationTypes = getPropertyStringArray("itemizationTypes")?.toList()?.getOrNull(0)?.let {
        appFunctionsCache?.findItemizationTypeByKey(it)
    }

)

private fun GenericDocument.asDeviceStateItemMetadata(
    appFunctionsCache: AppFunctionsCache?
): DeviceStateItemMetadata {
    val possibleValues = getPropertyString("possibleValues")
    return DeviceStateItemMetadata(
        key = getPropertyString("key")!!,
        name = getPropertyDocument("name")?.asLocalizedString(),
        possibleValues = possibleValues,
        purpose = getPropertyString("purpose"),
        writable = getPropertyBoolean("writable"),
        sensitivity = getPropertyString("sensitivity"),
        itemizationType = appFunctionsCache?.findItemizationType(possibleValues)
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

/**
 * Generates an arbitrary value matching possibleValues but different from the current one.
 */
fun DeviceStateItemMetadata.arbitraryValue(currentValue: String): String {
    return ArbitraryValueGenerator(this, currentValue).generate()
}

/**
 * Gets an [AppFunctionsRepository] instance for [packageName].
 */
fun DeviceState.getAppFunctionsRepository(
    packageName: String = SETTINGS_PACKAGE_NAME
): AppFunctionsRepository {
    return getDependency(
        AppFunctionsComponent::class.java
    ).getRepository(packageName)
}

private const val KEY_PREFIX = "[key="
