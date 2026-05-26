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

import android.util.Log
import com.android.bedstead.settings.LOG_TAG

internal class AppFunctionsCache(
    private val repository: AppFunctionsRepository
) {

    private val deviceStateItemsMetadataMap by lazy {
        repository
            .getDeviceStateMetadata()
            .flatMap { it.deviceStateItemsMetadata }
            .associateBy { it.key }
    }

    private val itemization: Map<String, ItemizationType> by lazy {
        repository
            .getDeviceStateMetadataItemization()
            .associateBy { it.key }
    }

    private val cachedDeviceStateItems: Map<String, DeviceStateItem> by lazy {
        val annotation = DeviceStateItemsParameter()
        repository.allPerScreenDeviceStates(
            annotation.functionIdentifiers
        ).flatMap {
            it.deviceStateItems
        }.associateBy { it.key }
    }

    /**
     * Finds [ItemizationType] for [possibleValues] in getDeviceStateMetadata document.
     */
    fun findItemizationType(possibleValues: String?): ItemizationType? {
        return if (possibleValues?.startsWith(ITEMIZATION_PREFIX) == true) {
            val spaceIndex = possibleValues.indexOf(" ")
            val itemizationKey = if (spaceIndex == -1) {
                possibleValues.substring(ITEMIZATION_PREFIX.length)
            } else {
                possibleValues.substring(ITEMIZATION_PREFIX.length, spaceIndex)
            }
            val itemizationType = itemization[itemizationKey]
            if (itemizationType == null) {
                Log.e(
                    LOG_TAG,
                    "itemizationType is null but it shouldn't, possibleValues=$possibleValues"
                )
            }
            itemizationType
        } else {
            null
        }
    }

    /**
     * Finds [DeviceStateItemMetadata] for [key] in getDeviceStateMetadata document.
     */
    fun findItemMetadata(key: String): DeviceStateItemMetadata? {
        return deviceStateItemsMetadataMap[key]
    }

    /**
     * Finds [DeviceStateItem] for [key] in cached get*DeviceState documents.
     */
    fun findCachedDeviceStateItem(key: String): DeviceStateItem? {
        return cachedDeviceStateItems[key]
    }

    /**
     * Finds [ItemizationType] for [key] in getDeviceStateMetadata document.
     */
    fun findItemizationTypeByKey(key: String): ItemizationType? {
        return itemization[key]
    }
}

const val ITEMIZATION_PREFIX = "itemization:"
