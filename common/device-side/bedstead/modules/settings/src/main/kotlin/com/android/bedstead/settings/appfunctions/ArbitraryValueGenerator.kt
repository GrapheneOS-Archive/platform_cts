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

import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Generator class responsible for providing arbitrary values based on item constraints.
 */
class ArbitraryValueGenerator(
    private val metadata: DeviceStateItemMetadata,
    private val currentValue: String
) {

    fun generate(): String {
        val possibleValues = metadata.possibleValues ?: throw IllegalArgumentException(
            "possibleValues cannot be null to generate an arbitrary value"
        )

        return when (possibleValues) {
            "BOOL" -> generateBool()
            "itemization:AnyString", "STRING" -> generateString()
            "itemization:TimeDuration" -> generateTimeDuration()
            "itemization:Year" -> generateYear()
            "itemization:Date" -> generateDate()
            "itemization:TimeOfDay" -> generateTimeOfDay()
            else -> when {
                possibleValues.startsWith("INTEGER") -> generateInteger(possibleValues)
                possibleValues.startsWith("itemization:IntInRange") ->
                    generateIntInRange(possibleValues)

                possibleValues.startsWith(ITEMIZATION_PREFIX) ->
                    generateItemization()

                else -> generateCsv(possibleValues)
            }
        }
    }

    private fun generateDate(): String = if (currentValue == "2026-10-25") {
        "2026-06-13"
    } else {
        "2026-10-25"
    }

    private fun generateBool(): String = when (currentValue) {
        "true" -> "false"
        "false" -> "true"
        else -> throw IllegalArgumentException(
            "currentValue=$currentValue, but true or false expected"
        )
    }

    private fun generateInteger(possibleValues: String): String {
        val constraint = IntegerConstraint.fromString(possibleValues)
        return constraint.arbitraryValue(currentValue.toInt()).toString()
    }

    private fun generateIntInRange(possibleValues: String) = parseIntRange(possibleValues).find {
        it.toString() != currentValue
    }.toString()

    private fun generateString(): String = "$currentValue randomString"

    private fun generateTimeDuration(): String = if (currentValue == "4") "3" else "4"

    private fun generateYear(): String = if (currentValue == "2026") "1994" else "2026"

    private fun generateItemization(): String {
        val itemizationDetailKeyList = metadata.itemizationType?.values?.map {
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
    }

    private fun generateTimeOfDay(): String {
        return try {
            val formatter = DateTimeFormatter.ofPattern("HH:mm")
            val time = LocalTime.parse(currentValue, formatter)
            val newTime = time.plusHours(1)
            newTime.format(formatter)
        } catch (e: Exception) {
            if (currentValue == "12:00") "13:00" else "12:00"
        }
    }

    private fun generateCsv(possibleValues: String): String {
        val possibleValuesList = possibleValues.split(',').map {
            it.substringBefore(" (").trim()
        }

        if (possibleValuesList.isEmpty()) {
            throw IllegalStateException(
                "possibleValues=$possibleValues is empty, cannot generate arbitrary value"
            )
        }

        if (possibleValuesList.contains(currentValue) && possibleValuesList.size > 1) {
            return possibleValuesList.find { it != currentValue }!!
        }

        return possibleValuesList.first()
    }

    private fun parseIntRange(input: String): List<Int> {
        val regex = Regex("""itemization:IntInRange:(-?\d+):(-?\d+):(\d+)""")
        val match = regex.find(input)
            ?: throw IllegalArgumentException("Input string does not match the expected format.")

        val (minStr, maxStr, stepStr) = match.destructured
        val min = minStr.toInt()
        val max = maxStr.toInt()
        val step = stepStr.toInt()

        require(step > 0) { "Step must be greater than 0" }

        return if (min <= max) {
            (min..max step step).toList()
        } else {
            (min downTo max step step).toList()
        }
    }
}

private data class IntegerConstraint(
    val min: Int,
    val max: Int,
    val step: Int = 1
) {
    fun arbitraryValue(currentValue: Int): Int = if (min == currentValue) max else min

    companion object {
        fun fromString(input: String): IntegerConstraint {
            val content = input
                .substringAfter(delimiter = "(", missingDelimiterValue = "")
                .substringBefore(delimiter = ")", missingDelimiterValue = "")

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
