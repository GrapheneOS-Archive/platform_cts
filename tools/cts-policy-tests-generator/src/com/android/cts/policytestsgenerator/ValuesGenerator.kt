/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.cts.policytestsgenerator

import android.processor.devicepolicy.protos.FullyQualifiedFieldName
import android.processor.devicepolicy.protos.PolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.BooleanPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.EnumPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.IntegerPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.ListPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.ListPolicyMetadata.ListElementMetadataCase
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.LongPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.PackagePolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.StringPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.TypeMetadataCase

// Generates valid and invalid values for a given policy.
object ValuesGenerator {
    fun generateValidValues(metadata: PolicyMetadata): List<String> {
        val type = metadata.typeSpecificMetadata
        when (type.typeMetadataCase) {
            TypeMetadataCase.STRING_METADATA -> return generateValidStrings(type.stringMetadata)
            TypeMetadataCase.INTEGER_METADATA -> return generateValidIntegers(type.integerMetadata)
            TypeMetadataCase.LONG_METADATA -> return generateValidLongs(type.longMetadata)
            TypeMetadataCase.BOOLEAN_METADATA -> return generateValidBooleans(type.booleanMetadata)
            TypeMetadataCase.ENUM_METADATA ->
                return generateValidEnums(type.enumMetadata).map { it ->
                    removeParentClassPrefix(it, metadata.identifier)
                }
            TypeMetadataCase.PACKAGE_METADATA -> return generateValidPackages(type.packageMetadata)
            TypeMetadataCase.LIST_METADATA ->
                return generateValidLists(type.listMetadata).map { it ->
                    removeParentClassPrefix(it, metadata.identifier)
                }
            else -> throw IllegalArgumentException("Unsupported type ${type.typeMetadataCase}")
        }
    }

    // The test file already imports the parent class, so we can
    // safely strip the namespace from the enum values if they are defined
    // in this same class.
    private fun removeParentClassPrefix(
        qualifiedName: String,
        identifier: FullyQualifiedFieldName,
    ): String = qualifiedName.replace(identifier.fullQualifiedClass(), identifier.simpleClassName())

    fun generateInvalidValues(metadata: PolicyMetadata): List<InvalidValueTestCase> {
        val type = metadata.typeSpecificMetadata
        when (type.typeMetadataCase) {
            TypeMetadataCase.STRING_METADATA -> return generateInvalidStrings(type.stringMetadata)
            TypeMetadataCase.INTEGER_METADATA ->
                return generateInvalidIntegers(type.integerMetadata)
            TypeMetadataCase.LONG_METADATA -> return generateInvalidLongs(type.longMetadata)
            TypeMetadataCase.BOOLEAN_METADATA ->
                return generateInvalidBooleans(type.booleanMetadata)
            TypeMetadataCase.ENUM_METADATA -> return generateInvalidEnums(type.enumMetadata)
            TypeMetadataCase.PACKAGE_METADATA ->
                return generateInvalidPackages(type.packageMetadata)
            TypeMetadataCase.LIST_METADATA -> return generateInvalidLists(type.listMetadata)
            else -> throw IllegalArgumentException("Unsupported type")
        }
    }

    /** Generates a list of valid string values based on the provided [metadata]. */
    private fun generateValidStrings(metadata: StringPolicyMetadata): List<String> =
        buildList {
                // emptyStringAllowed: An empty string.
                if (metadata.emptyStringAllowed) {
                    add("".quote())
                }
                // hasMaxLength: A string with the maximum allowed length.
                if (metadata.hasMaxLength()) {
                    add("\"a\".repeat(${metadata.maxLength})")
                } else {
                    add("a-value".quote())
                }
                // pureWhitespaceAllowed: A string with pure whitespace.
                if (metadata.pureWhitespaceAllowed) {
                    add("   ".quote())
                }
                // unprintableCharactersAllowed: A string with unprintable characters.
                if (metadata.unprintableCharactersAllowed) {
                    add("value \\n value".quote())
                }
                // unstrippedStringAllowed: A string with leading/trailing whitespace.
                if (metadata.unstrippedStringAllowed) {
                    add(" an unstripped string ".quote())
                }
                // pureWhitespaceAllowed and unprintableCharactersAllowed
                if (metadata.pureWhitespaceAllowed && metadata.unprintableCharactersAllowed) {
                    add("\\r\\n\\t".quote())
                }
            }
            .distinct()

    private fun generateInvalidStrings(metadata: StringPolicyMetadata): List<InvalidValueTestCase> =
        buildList {
            // emptyStringAllowed
            if (!metadata.emptyStringAllowed) {
                add(InvalidValueTestCase("".quote(), "Empty string is not allowed"))
            }
            // hasMaxLength
            if (metadata.hasMaxLength()) {
                add(
                    InvalidValueTestCase(
                        "\"a\".repeat(${metadata.maxLength + 1})",
                        "longer than the maximum length",
                    )
                )
            }
            // pureWhitespaceAllowed
            if (!metadata.pureWhitespaceAllowed) {
                add(InvalidValueTestCase("   ".quote(), "Pure whitespace is not allowed"))
            }
            // unprintableCharactersAllowed
            if (!metadata.unprintableCharactersAllowed) {
                add(
                    InvalidValueTestCase(
                        "value \\n value".quote(),
                        "Unprintable characters are not allowed",
                    )
                )
                add(
                    InvalidValueTestCase(
                        "\\r\\n\\t".quote(),
                        "Unprintable characters are not allowed",
                    )
                )
            } else if (!metadata.pureWhitespaceAllowed) {
                add(InvalidValueTestCase("\\r\\n\\t".quote(), "Pure whitespace is not allowed"))
            }
            // unstrippedStringAllowed
            if (!metadata.unstrippedStringAllowed) {
                add(
                    InvalidValueTestCase(
                        " an unstripped string ".quote(),
                        "Unstripped string is not allowed",
                    )
                )
            }
        }

    private fun generateValidBooleans(metadata: BooleanPolicyMetadata): List<String> {
        return listOf("true", "false")
    }

    private fun generateInvalidBooleans(
        metadata: BooleanPolicyMetadata
    ): List<InvalidValueTestCase> {
        return listOf()
    }

    private fun generateValidIntegers(metadata: IntegerPolicyMetadata): List<String> {
        val min = if (metadata.hasMinValue()) metadata.minValue else Int.MIN_VALUE
        val max = if (metadata.hasMaxValue()) metadata.maxValue else Int.MAX_VALUE

        return listOf(
                min.toString(),
                max.toString(),
                ((min.toLong() + max.toLong()) / 2).toString(),
            )
            .distinct()
    }

    private fun generateInvalidIntegers(
        metadata: IntegerPolicyMetadata
    ): List<InvalidValueTestCase> = buildList {
        if (metadata.hasMinValue() && metadata.minValue > Int.MIN_VALUE) {
            add(
                InvalidValueTestCase(
                    (metadata.minValue - 1).toString(),
                    "Value is less than minimum allowed value",
                )
            )
        }
        if (metadata.hasMaxValue() && metadata.maxValue < Int.MAX_VALUE) {
            add(
                InvalidValueTestCase(
                    (metadata.maxValue + 1).toString(),
                    "Value is greater than maximum allowed value",
                )
            )
        }
    }

    private fun generateValidLongs(metadata: LongPolicyMetadata): List<String> {
        return listOf("-1L", "0L", "1L", "12345L")
    }

    private fun generateInvalidLongs(metadata: LongPolicyMetadata): List<InvalidValueTestCase> {
        return listOf()
    }

    private fun generateValidEnums(metadata: EnumPolicyMetadata): List<String> {
        return metadata.valuesList.map { it.fieldName.format() }
    }

    private fun generateInvalidEnums(metadata: EnumPolicyMetadata): List<InvalidValueTestCase> {
        val lowest = metadata.valuesList.minBy { it.intValue }.intValue
        val highest = metadata.valuesList.maxBy { it.intValue }.intValue
        return listOf(
            InvalidValueTestCase((lowest - 1).toString(), description = "Lower than lowest value"),
            InvalidValueTestCase(
                (highest + 1).toString(),
                description = "Higher than highest value",
            ),
        )
    }

    private fun generateValidPackages(metadata: PackagePolicyMetadata): List<String> {
        // This list is stored as a set, meaning the order of the returned values can/will be
        // different which fails the test.
        // As a workaround return a list with a single element.
        // TODO(b/514228385): Fix this
        return listOf("PackageIdentifier(\"com.example.app\")")
    }

    private fun generateInvalidPackages(
        metadata: PackagePolicyMetadata
    ): List<InvalidValueTestCase> {
        return listOf(InvalidValueTestCase("PackageIdentifier(\"\")", "Package name is empty"))
    }

    private fun generateValidLists(metadata: ListPolicyMetadata): List<String> {
        val validElementValues = generateValidListElementValues(metadata)
        val validListValue =
            if (metadata.hasMaxListLength()) {
                validElementValues.take(metadata.maxListLength)
            } else {
                validElementValues
            }

        if (metadata.emptyListAllowed) {
            return listOf("listOf()", "listOf(${validListValue.joinToString(", ")})")
        }
        return listOf("listOf(${validListValue.joinToString(", ")})")
    }

    private fun generateInvalidLists(metadata: ListPolicyMetadata): List<InvalidValueTestCase> =
        buildList {
            addAll(
                generateInvalidListElementValues(metadata).map {
                    it.copy(value = "listOf(${it.value})")
                }
            )

            if (!metadata.emptyListAllowed) {
                add(InvalidValueTestCase("listOf()", "Empty list is not allowed"))
            }

            if (metadata.hasMaxListLength()) {
                val elementValue = generateValidListElementValues(metadata).first()
                add(
                    InvalidValueTestCase(
                        "List(${metadata.maxListLength + 1}) { $elementValue }",
                        "larger than the maximum allowed list length",
                    )
                )
            }
        }

    fun generateInvalidListElementValues(metadata: ListPolicyMetadata): List<InvalidValueTestCase> {
        when (metadata.listElementMetadataCase) {
            ListElementMetadataCase.STRING_METADATA ->
                return generateInvalidStrings(metadata.stringMetadata)
            ListElementMetadataCase.INTEGER_METADATA ->
                return generateInvalidIntegers(metadata.integerMetadata)
            ListElementMetadataCase.ENUM_METADATA ->
                return generateInvalidEnums(metadata.enumMetadata)
            ListElementMetadataCase.PACKAGE_METADATA ->
                return generateInvalidPackages(metadata.packageMetadata)
            else ->
                throw IllegalArgumentException(
                    "Unsupported list type ${metadata.listElementMetadataCase}"
                )
        }
    }

    fun generateValidListElementValues(metadata: ListPolicyMetadata): List<String> {
        when (metadata.listElementMetadataCase) {
            ListElementMetadataCase.STRING_METADATA ->
                return generateValidStrings(metadata.stringMetadata)
            ListElementMetadataCase.INTEGER_METADATA ->
                return generateValidIntegers(metadata.integerMetadata)
            ListElementMetadataCase.ENUM_METADATA ->
                return generateValidEnums(metadata.enumMetadata)
            ListElementMetadataCase.PACKAGE_METADATA ->
                return generateValidPackages(metadata.packageMetadata)
            else ->
                throw IllegalArgumentException(
                    "Unsupported list type ${metadata.listElementMetadataCase}"
                )
        }
    }
}
