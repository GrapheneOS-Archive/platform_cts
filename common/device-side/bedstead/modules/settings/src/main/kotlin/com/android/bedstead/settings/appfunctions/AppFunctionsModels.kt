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
         */
        fun extraPackageName(description: String) = description.substringAfter(
            delimiter = "[extra_package_name=",
            missingDelimiterValue = ""
        ).substringBefore("]")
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
        if (jsonValue?.startsWith(START_TAG) == true) {
            jsonValue.substring(
                START_TAG.length,
                jsonValue.length - END_TAG.length
            )
        } else {
            jsonValue
        }
    }

    override fun toString(): String {
        return if (itemizationKey.isEmpty()) {
            key
        } else {
            "$key$$itemizationKey"
        }
    }

    companion object {
        const val START_TAG = "<external_data>"
        const val END_TAG = "</external_data>"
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
    val itemizationTypes: List<String> = listOf()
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
    val itemizationType: ItemizationType? = null
) {

    fun arbitraryValue(currentValue: String): String {
        if (possibleValues!! == "BOOL") {
            return when (currentValue) {
                "true" -> "false"
                "false" -> "true"
                else -> throw IllegalArgumentException(
                    "currentValue=$currentValue, but true or false expected"
                )
            }
        } else if (possibleValues.startsWith("INTEGER")) {
            val constraint = IntegerConstraint.fromString(possibleValues)
            return constraint.arbitraryValue(currentValue.toInt()).toString()
        } else if (possibleValues == "itemization:AnyString") {
            return "$currentValue randomString"
        } else if (possibleValues.startsWith(AppFunctionsComponent.ITEMIZATION_PREFIX)) {
            val itemizationDetailKeyList = itemizationType?.values?.map {
                it.key
            } ?: throw AssertionError(
                "possibleValues starts with itemization: but itemizationType is null"
            )

            if (!itemizationDetailKeyList.contains(currentValue)) {
                throw AssertionError(
                    "itemizationDetailKeyList doesn't contain the current value, " +
                            "itemizationDetailKeyList=$itemizationDetailKeyList, " +
                            "currentValue=$currentValue"
                )
            }

            if (itemizationDetailKeyList.size < 2) {
                throw AssertionError(
                    "itemizationDetailKeyList is lower than 2, cannot provide an arbitrary value"
                )
            }

            return itemizationDetailKeyList.find { it != currentValue }!!
        } else {
            // CSV
            val possibleValuesList = possibleValues.split(',').map {
                val index = it.indexOf(" (")
                if (index != -1) {
                    it.substring(0, index).trim()
                } else {
                    it
                }
            }
            if (possibleValuesList.contains(currentValue) && possibleValuesList.size > 1) {
                return possibleValuesList.find { it != currentValue }!!
            }
            throw IllegalStateException(
                "possibleValues=$possibleValues, it's not supported by arbitraryValue()"
            )
        }
    }
}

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
)

private data class IntegerConstraint(
    val min: Int,
    val max: Int,
    val step: Int = 1
) {
    fun arbitraryValue(currentValue: Int): Int {
        return if (min == currentValue) {
            max
        } else {
            min
        }
    }

    companion object {
        fun fromString(input: String): IntegerConstraint {
            // Extract content: "INTEGER(min=0)" -> "min=0" | "INTEGER" -> ""
            val content = input
                .substringAfter(delimiter = "(", missingDelimiterValue = "")
                .substringBefore(delimiter = ")", missingDelimiterValue = "")

            // Regex handles optional whitespace and negative numbers
            val pattern = """(\w+)\s*=\s*(-?\d+)""".toRegex()
            val params = pattern.findAll(content).associate {
                it.groupValues[1] to it.groupValues[2].toInt()
            }

            return IntegerConstraint(
                min = params["min"] ?: Int.MIN_VALUE,
                max = params["max"] ?: Int.MAX_VALUE,
                step = params["step"] ?: 1
            )
        }
    }
}
