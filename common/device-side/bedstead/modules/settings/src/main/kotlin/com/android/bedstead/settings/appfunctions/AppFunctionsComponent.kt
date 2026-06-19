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

import com.android.bedstead.harrier.DeviceStateComponent
import com.android.bedstead.harrier.FrameworkMethodWithParameter
import com.android.bedstead.nene.types.OptionalBoolean
import org.junit.runners.model.FrameworkMethod

/**
 * Contains logic to handle AppFunctions annotations.
 */
class AppFunctionsComponent : DeviceStateComponent {

    private val repositories: MutableMap<String, AppFunctionsRepository> = mutableMapOf()

    internal fun getRepository(packageName: String): AppFunctionsRepository {
        return repositories.getOrPut(packageName) {
            AppFunctionsRepository(packageName)
        }
    }

    override fun teardownNonShareableState() {
        repositories.values.forEach { repository ->
            repository.restoreOriginalValues()
        }
    }

    /**
     * Contains logic to handle [PerScreenDeviceStatesParameter].
     */
    internal fun handlePerScreenDeviceStatesParameter(
        annotation: PerScreenDeviceStatesParameter,
        frameworkMethod: FrameworkMethod
    ): List<FrameworkMethod> {
        return getRepository(annotation.packageName).allPerScreenDeviceStates(
            annotation.functionIdentifiers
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
        return getRepository(annotation.packageName).allPerScreenDeviceStates(
            annotation.functionIdentifiers
        ).flatMap { it.deviceStateItems }
            .applyKeysFilter(annotation.keys)
            .applyIsWritableFilterForDeviceStateItemList(annotation.isWritable)
            .map {
                FrameworkMethodWithParameter(frameworkMethod, it)
            }
    }

    internal fun handleDeviceStateItemMetadataParameter(
        annotation: DeviceStateItemMetadataParameter,
        frameworkMethod: FrameworkMethod
    ): List<FrameworkMethod> {
        return getRepository(annotation.packageName).getDeviceStateMetadata()
            .flatMap { it.deviceStateItemsMetadata }
            .applyIsWritableFilter(annotation.isWritable)
            .applyMetadataKeysFilter(annotation.keys)
            .map {
                FrameworkMethodWithParameter(frameworkMethod, it, it.key)
            }
    }
    internal fun handleDeviceStateMetadataParameter(
        annotation: DeviceStateMetadataParameter,
        frameworkMethod: FrameworkMethod
    ): List<FrameworkMethod> {
        return getRepository(annotation.packageName).getDeviceStateMetadata()
            .applyItemizationFilter(annotation.itemization).map {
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

    private fun List<DeviceStateItemMetadata>.applyMetadataKeysFilter(
        keys: Array<String>
    ): List<DeviceStateItemMetadata> = if (keys.isEmpty()) {
        this
    } else {
        filter { keys.contains(it.key) }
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
                it.metadata?.writable == isWritable.toBoolean()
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
}
