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

/**
 * Allows easy interaction with App Functions with a mechanism of restoring the original values.
 */
class AppFunctionsRepository(packageName: String) {
    private val originalPreferencesValues: MutableMap<String, DeviceStateItem> = mutableMapOf()
    private val blockingClient = AppFunctionsBlockingClient(packageName)
    private val appFunctionsCache = AppFunctionsCache(this)

    /**
     * Executes setDeviceStateItem app function and returns the [SetDeviceStateItemResponse].
     */
    fun setDeviceStateItem(
        deviceStateItem: DeviceStateItem,
        newValue: String,
    ): SetDeviceStateItemResponse {
        return blockingClient.setDeviceStateItem(
            key = deviceStateItem.key,
            value = newValue,
            itemizationKey = deviceStateItem.itemizationKey
        ).asSetDeviceStateItemResult().also {
            if (it.isSuccessful) {
                cachePreferenceStateIfNew(deviceStateItem, it.currentValue)
            }
        }
    }

    /**
     * Executes getDeviceStateItem app function and returns the item.
     */
    fun getDeviceStateItem(key: String): DeviceStateItem {
        return blockingClient.getDeviceStateItem(key).asDeviceStateItemResult(appFunctionsCache)
    }

    /**
     * Get all the [PerScreenDeviceStates] for [functionIdentifiers] documents.
     */
    fun allPerScreenDeviceStates(
        functionIdentifiers: Array<String>
    ): List<PerScreenDeviceStates> {
        return functionIdentifiers.flatMap {
            blockingClient.getResultDocument(functionIdentifier = it).asDeviceStateResult(
                appFunctionsCache
            )
        }
    }

    /**
     * Returns getDeviceStateMetadata as list of [PerScreenMetadata].
     */
    fun getDeviceStateMetadata(): List<PerScreenMetadata> = blockingClient
        .getDeviceStateMetadata()
        .asDeviceStateMetadataResult(appFunctionsCache)

    internal fun getDeviceStateMetadataItemization(): List<ItemizationType> {
        return blockingClient.getDeviceStateMetadataItemization().map {
            it.asItemizationType()
        }
    }

    private fun cachePreferenceStateIfNew(deviceStateItem: DeviceStateItem, newValue: String) {
        val value = deviceStateItem.value
        if (value != newValue &&
            value != null &&
            !originalPreferencesValues.containsKey(deviceStateItem.toString())
        ) {
            originalPreferencesValues[deviceStateItem.toString()] = deviceStateItem
        }
    }

    /**
     * Restores the original state of all preferences modified through this repository.
     */
    fun restoreOriginalValues() {
        originalPreferencesValues.values.forEach {
            val result = setDeviceStateItem(it, it.value!!)
            if (!result.isSuccessful) {
                Log.e(
                    LOG_TAG,
                    "Restoring preference $it to the old state was unsuccessful. " +
                            "failureReason: ${result.failureReason}"
                )
            }
        }
        originalPreferencesValues.clear()
    }
}
