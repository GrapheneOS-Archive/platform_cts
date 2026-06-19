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

import android.content.Intent
import com.android.bedstead.settings.removeExternalDataTags
import java.net.URISyntaxException

/**
 * A human-readable representation of AppFunction's PerScreenDeviceStates.
 */
data class PerScreenDeviceStates(
    val key: String?,
    val intentUri: String?,
    val deviceStateItems: List<DeviceStateItem>,
    val description: String
) {

    /**
     * @return [Intent] object created from [intentUri].
     */
    @Throws(URISyntaxException::class)
    fun intent(): Intent? {
        return intentUri?.let {
            Intent.parseUri(intentUri, Intent.URI_INTENT_SCHEME)
        }
    }

    override fun toString(): String = key ?: "description=$description"

    companion object {
        /**
         * Extracts package name from description, to be used for itemizationKey.
         * @return package name or empty string when not available.
         */
        fun extraPackageName(description: String): String {
            packageDelimiters.forEach {
                val delimiterIndex = description.indexOf(it)
                if (delimiterIndex != -1) {
                    val startIndex = delimiterIndex + it.length
                    return description.substring(
                        startIndex,
                        description.indexOf("]", startIndex)
                    )
                }
            }
            return ""
        }

        private val packageDelimiters = listOf(
            "[extra_package_name=",
            "[package="
        )
    }
}

/**
 * A human-readable representation of AppFunction's DeviceStateItem.
 */
data class DeviceStateItem(
    val key: String,
    val jsonValue: String?,
    val name: LocalizedString?,
    val purpose: String?,
    val metadata: DeviceStateItemMetadata? = null,
    val itemizationKey: String = "",
) {
    val value: String? by lazy {
        jsonValue.removeExternalDataTags()
    }

    override fun toString(): String {
        return if (itemizationKey.isEmpty()) {
            key
        } else {
            "$key$$itemizationKey"
        }
    }
}

/**
 * A human-readable representation of AppFunction's LocalizedString.
 */
data class LocalizedString(
    val english: String,
    val localized: String
)

/**
 * A human-readable representation of AppFunction's PerScreenMetadata.
 */
data class PerScreenMetadata(
    val key: String? = null,
    val description: String,
    val intentUri: String? = null,
    val deviceStateItemsMetadata: List<DeviceStateItemMetadata> = listOf(),
    val itemizationTypes: ItemizationType? = null,
) {

    override fun toString(): String = key ?: "description=$description"
}

/**
 * A human-readable representation of AppFunction's DeviceStateItemMetadata.
 */
data class DeviceStateItemMetadata(
    val key: String,
    val name: LocalizedString?,
    val possibleValues: String?,
    val purpose: String?,
    val writable: Boolean,
    val sensitivity: String?,
    val itemizationType: ItemizationType? = null
)

/**
 * A human-readable representation of AppFunction's SetDeviceStateItemResponse.
 */
data class SetDeviceStateItemResponse(
    val currentValue: String,
    val failureReason: String?,
    val isSuccessful: Boolean
)

/**
 * A human-readable representation of AppFunction's ItemizationType.
 */
data class ItemizationType(
    val hintText: String,
    val key: String,
    val values: List<ItemizationDetail> = listOf()
)

/**
 * A human-readable representation of AppFunction's ItemizationDetail.
 */
data class ItemizationDetail(
    val key: String,
    val value: String
) {
    val keyWithoutTags: String by lazy {
        key.removeExternalDataTags() ?: ""
    }
}
