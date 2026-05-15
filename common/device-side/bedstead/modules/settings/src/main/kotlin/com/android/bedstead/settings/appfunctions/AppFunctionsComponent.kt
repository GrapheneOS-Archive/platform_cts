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
import com.android.bedstead.harrier.FrameworkMethodWithParameter
import com.android.bedstead.nene.types.OptionalBoolean
import com.android.bedstead.settings.LOG_TAG
import org.junit.runners.model.FrameworkMethod

/**
 * Contains logic to handle AppFunctions annotations.
 */
object AppFunctionsComponent {

    private val deviceStateItemsMetadataMap by lazy {
        AppFunctionsBlockingClient()
            .getDeviceStateMetadata()
            .flatMap { it.deviceStateItemsMetadata }
            .associateBy { it.key }
    }

    private val itemization: Map<String, ItemizationType> by lazy {
        AppFunctionsBlockingClient()
            .getDeviceStateMetadataItemization()
            .associateBy { it.key }
    }

    private val cachedDeviceStateItems: Map<String, DeviceStateItem> by lazy {
        val annotation = DeviceStateItemsParameter()
        allPerScreenDeviceStates(annotation.functionIdentifiers, annotation.packageName).flatMap {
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

    /**
     * Contains logic to handle [PerScreenDeviceStatesParameter].
     */
    internal fun handlePerScreenDeviceStatesParameter(
        annotation: PerScreenDeviceStatesParameter,
        frameworkMethod: FrameworkMethod
    ): List<FrameworkMethod> {
        return allPerScreenDeviceStates(
            annotation.functionIdentifiers,
            annotation.packageName
        ).map {
            FrameworkMethodWithParameter(frameworkMethod, it)
        }
    }

    /**
     * Contains logic to handle [DeviceStateItemsParameter].
     */
    internal fun handleDeviceStateItemsParameter(
        annotation: DeviceStateItemsParameter,
        frameworkMethod: FrameworkMethod
    ): List<FrameworkMethod> {
        return allPerScreenDeviceStates(
            annotation.functionIdentifiers,
            annotation.packageName
        ).flatMap { it.deviceStateItems }
            .applyKeysFilter(annotation.keys)
            .applyIsWritableFilterForDeviceStateItemList(annotation.isWritable)
            .map {
                FrameworkMethodWithParameter(frameworkMethod, it)
            }
    }

    private fun allPerScreenDeviceStates(
        functionIdentifiers: Array<String>,
        packageName: String
    ): List<PerScreenDeviceStates> {
        val client = AppFunctionsBlockingClient(packageName)
        return functionIdentifiers.flatMap {
            client.getDeviceState(functionIdentifier = it)
        }
    }

    internal fun handleDeviceStateItemMetadataParameter(
        annotation: DeviceStateItemMetadataParameter,
        frameworkMethod: FrameworkMethod
    ): List<FrameworkMethod> {
        val client = AppFunctionsBlockingClient(annotation.packageName)
        return client.getDeviceStateMetadata().flatMap {
            it.deviceStateItemsMetadata
        }.applyIsWritableFilter(annotation.isWritable).map {
            FrameworkMethodWithParameter(frameworkMethod, it, it.key)
        }
    }

    internal fun handleDeviceStateMetadataParameter(
        annotation: DeviceStateMetadataParameter,
        frameworkMethod: FrameworkMethod
    ): List<FrameworkMethod> {
        val client = AppFunctionsBlockingClient(annotation.packageName)
        return client.getDeviceStateMetadata().applyItemizationFilter(annotation.itemization).map {
            FrameworkMethodWithParameter(frameworkMethod, it)
        }
    }

    private fun List<DeviceStateItemMetadata>.applyIsWritableFilter(
        isWritable: OptionalBoolean
    ): List<DeviceStateItemMetadata> {
        return if (isWritable == OptionalBoolean.ANY) {
            this
        } else {
            filter {
                it.writable == isWritable.toBoolean()
            }
        }
    }

    private fun List<DeviceStateItem>.applyKeysFilter(
        keys: Array<String>
    ): List<DeviceStateItem> = if (keys.isEmpty()) {
        this
    } else {
        filter { keys.contains(it.toString()) }
    }

    private fun List<DeviceStateItem>.applyIsWritableFilterForDeviceStateItemList(
        isWritable: OptionalBoolean
    ): List<DeviceStateItem> {
        return if (isWritable == OptionalBoolean.ANY) {
            this
        } else {
            filter {
                deviceStateItemsMetadataMap[it.key]?.writable == isWritable.toBoolean()
            }
        }
    }

    private fun List<PerScreenMetadata>.applyItemizationFilter(
        itemization: OptionalBoolean
    ): List<PerScreenMetadata> {
        return if (itemization == OptionalBoolean.ANY) {
            this
        } else {
            filter {
                val hasItemization = it.intentUri?.contains("S.itemization=%24itemization") == true
                hasItemization == itemization.toBoolean()
            }
        }
    }

    const val ITEMIZATION_PREFIX = "itemization:"
}
