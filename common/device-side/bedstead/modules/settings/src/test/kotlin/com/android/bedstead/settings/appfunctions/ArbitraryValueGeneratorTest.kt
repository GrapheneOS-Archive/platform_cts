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

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class ArbitraryValueGeneratorTest {

    @Test
    fun generateWithNullPossibleValues_throwsIllegalArgumentException() {
        val metadata = createMetadata(possibleValues = null)
        val generator = ArbitraryValueGenerator(metadata, "any")

        val exception = assertThrows(IllegalArgumentException::class.java) {
            generator.generate()
        }
        assertThat(exception)
            .hasMessageThat()
            .isEqualTo("possibleValues cannot be null to generate an arbitrary value")
    }

    @Test
    fun generateWithBool_returnsFlippedValue() {
        val metadata = createMetadata(possibleValues = "BOOL")

        assertThat(ArbitraryValueGenerator(metadata, "true").generate()).isEqualTo("false")
        assertThat(ArbitraryValueGenerator(metadata, "false").generate()).isEqualTo("true")
    }

    @Test
    fun generateWithInvalidBool_throwsIllegalArgumentException() {
        val metadata = createMetadata(possibleValues = "BOOL")

        assertThrows(IllegalArgumentException::class.java) {
            ArbitraryValueGenerator(metadata, "invalid").generate()
        }
    }

    @Test
    fun generateWithStringOrAnyString_returnsValueWithAppendedRandomString() {
        val metadataString = createMetadata(possibleValues = "STRING")
        val metadataAnyString = createMetadata(possibleValues = "itemization:AnyString")

        assertThat(ArbitraryValueGenerator(metadataString, "hello").generate())
            .isEqualTo("hello randomString")
        assertThat(ArbitraryValueGenerator(metadataAnyString, "world").generate())
            .isEqualTo("world randomString")
    }

    @Test
    fun generateWithTimeDuration_returnsFlippedValue() {
        val metadata = createMetadata(possibleValues = "itemization:TimeDuration")

        assertThat(ArbitraryValueGenerator(metadata, "4").generate()).isEqualTo("3")
        // Anything else returns 4
        assertThat(ArbitraryValueGenerator(metadata, "10").generate()).isEqualTo("4")
    }

    @Test
    fun generateWithYear_returnsFlippedValue() {
        val metadata = createMetadata(possibleValues = "itemization:Year")

        assertThat(ArbitraryValueGenerator(metadata, "2026").generate()).isEqualTo("1994")
        // Anything else returns 2026
        assertThat(ArbitraryValueGenerator(metadata, "2000").generate()).isEqualTo("2026")
    }

    @Test
    fun generateWithDate_returnsFlippedValue() {
        val metadata = createMetadata(possibleValues = "itemization:Date")

        assertThat(
            ArbitraryValueGenerator(metadata, "2026-10-25").generate()
        ).isEqualTo("2026-06-13")
        assertThat(
            ArbitraryValueGenerator(metadata, "2023-01-01").generate()
        ).isEqualTo("2026-10-25")
    }

    @Test
    fun generateWithIntegerConstraint_flipsBetweenMinAndMax() {
        val metadata = createMetadata(possibleValues = "INTEGER(min=0, max=100)")

        assertThat(ArbitraryValueGenerator(metadata, "0").generate()).isEqualTo("100")
        assertThat(ArbitraryValueGenerator(metadata, "100").generate()).isEqualTo("0")
        // Defaults to min if current is neither min nor max
        assertThat(ArbitraryValueGenerator(metadata, "50").generate()).isEqualTo("0")
    }

    @Test
    fun generateWithIntInRange_returnsFirstDifferentValue() {
        val metadataAscending = createMetadata(possibleValues = "itemization:IntInRange:0:100:5")

        // If current is 0, the first different value is 5
        assertThat(ArbitraryValueGenerator(metadataAscending, "0").generate()).isEqualTo("5")
        // If current is 5, the first different value in the generated sequence [0, 5, 10...] is 0
        assertThat(ArbitraryValueGenerator(metadataAscending, "5").generate()).isEqualTo("0")

        val metadataDescending = createMetadata(possibleValues = "itemization:IntInRange:10:-10:2")
        assertThat(ArbitraryValueGenerator(metadataDescending, "10").generate()).isEqualTo("8")
    }

    @Test
    fun generateWithCustomItemization_returnsDifferentValueFromList() {
        val type = ItemizationType(
            hintText = "Select Mode",
            key = "mode_key",
            values = listOf(
                ItemizationDetail("MODE_A", "Mode A"),
                ItemizationDetail("MODE_B", "Mode B")
            )
        )
        val metadata = createMetadata(
            possibleValues = "${ITEMIZATION_PREFIX}customMode",
            itemizationType = type
        )

        assertThat(ArbitraryValueGenerator(metadata, "MODE_A").generate()).isEqualTo("MODE_B")
        assertThat(ArbitraryValueGenerator(metadata, "MODE_B").generate()).isEqualTo("MODE_A")
    }

    @Test
    fun generateWithMissingItemizationType_throwsAssertionError() {
        val metadata =
            createMetadata(possibleValues = "${ITEMIZATION_PREFIX}customMode")

        assertThrows(AssertionError::class.java) {
            ArbitraryValueGenerator(metadata, "MODE_A").generate()
        }
    }

    @Test
    fun generateWithMissingCurrentValueInItemization_throwsAssertionError() {
        val type = ItemizationType(
            hintText = "Select Mode",
            key = "mode_key",
            values = listOf(
                ItemizationDetail("MODE_A", "Mode A"),
                ItemizationDetail("MODE_B", "Mode B")
            )
        )
        val metadata = createMetadata(
            possibleValues = "${ITEMIZATION_PREFIX}customMode",
            itemizationType = type
        )

        assertThrows(AssertionError::class.java) {
            ArbitraryValueGenerator(metadata, "MODE_C").generate()
        }
    }

    @Test
    fun generateWithLessThanTwoItemsInItemization_throwsAssertionError() {
        val type = ItemizationType(
            hintText = "Select Mode",
            key = "mode_key",
            values = listOf(ItemizationDetail("MODE_A", "Mode A"))
        )
        val metadata = createMetadata(
            possibleValues = "${ITEMIZATION_PREFIX}customMode",
            itemizationType = type
        )

        assertThrows(AssertionError::class.java) {
            ArbitraryValueGenerator(metadata, "MODE_A").generate()
        }
    }

    @Test
    fun generateWithStandardCsv_returnsDifferentValue() {
        val metadata = createMetadata(possibleValues = "Apple, Banana, Orange")

        assertThat(ArbitraryValueGenerator(metadata, "Apple").generate()).isEqualTo("Banana")
        assertThat(ArbitraryValueGenerator(metadata, "Banana").generate()).isEqualTo("Apple")
    }

    @Test
    fun generateWithCsvContainingDescriptions_returnsTrimmedValue() {
        val metadata =
            createMetadata(possibleValues = "Apple (A red fruit), Banana (A yellow fruit)")

        // currentValue will be without the description
        assertThat(ArbitraryValueGenerator(metadata, "Apple").generate()).isEqualTo("Banana")
    }

    @Test
    fun generateWithSingleValueCsv_throwsIllegalStateException() {
        val metadata = createMetadata(possibleValues = "SingleValueOnly")

        assertThrows(IllegalStateException::class.java) {
            ArbitraryValueGenerator(metadata, "SingleValueOnly").generate()
        }
    }

    private fun createMetadata(
        possibleValues: String?,
        itemizationType: ItemizationType? = null
    ) = DeviceStateItemMetadata(
        key = "test_key",
        name = null,
        possibleValues = possibleValues,
        purpose = null,
        writable = true,
        sensitivity = null,
        itemizationType = itemizationType
    )
}
