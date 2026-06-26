/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.android.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.cts.policytestsgenerator

import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.StringPolicyMetadata
import com.google.common.truth.Truth.assertThat
import kotlin.test.Test

class StringPolicyTestFileGeneratorTest : TestFileGeneratorTestBase() {

    @Test
    fun stringPolicy_pureWhitespaceAllowed_addsWhitespaceStringsToValidValues() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder()
                    .setEmptyStringAllowed(true)
                    .setPureWhitespaceAllowed(true),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_STRING_POLICY_NAME }

                    override val validValues by lazy {
                        listOf(
                            "",
                            "a-value",
                            "   ",
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase("value \n value", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase("\r\n\t", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(" an unstripped string ", expectedError="Unstripped string is not allowed"),
                        ) }

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_pureWhitespaceNotAllowed_addsWhitespaceStringsToInvalidValues() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder()
                    .setEmptyStringAllowed(true)
                    .setPureWhitespaceAllowed(false),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_STRING_POLICY_NAME }

                    override val validValues by lazy {
                        listOf(
                            "",
                            "a-value",
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase("value \n value", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase("\r\n\t", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(" an unstripped string ", expectedError="Unstripped string is not allowed"),
                        ) }

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_unprintableCharactersAllowed_addsUnprintableStringsToValidValues() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder()
                    .setEmptyStringAllowed(true)
                    .setUnprintableCharactersAllowed(true),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_STRING_POLICY_NAME }

                    override val validValues by lazy {
                        listOf(
                            "",
                            "a-value",
                            "value \n value",
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase("\r\n\t", expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase(" an unstripped string ", expectedError="Unstripped string is not allowed"),
                        ) }

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_unprintableCharactersNotAllowed_addsUnprintableStringsToInvalidValues() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder()
                    .setEmptyStringAllowed(true)
                    .setUnprintableCharactersAllowed(false),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_STRING_POLICY_NAME }

                    override val validValues by lazy {
                        listOf(
                            "",
                            "a-value",
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase("value \n value", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase("\r\n\t", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(" an unstripped string ", expectedError="Unstripped string is not allowed"),
                        ) }

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_emptyStringAllowed_generatesTestClass() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder().setEmptyStringAllowed(true),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_STRING_POLICY_NAME }

                    override val validValues by lazy {
                        listOf(
                            "",
                            "a-value",
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase("value \n value", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase("\r\n\t", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(" an unstripped string ", expectedError="Unstripped string is not allowed"),
                        ) }

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_emptyStringNotAllowed_generatesTestClass() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder().setEmptyStringAllowed(false),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_STRING_POLICY_NAME }

                    override val validValues by lazy {
                        listOf(
                            "a-value",
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase("", expectedError="Empty string is not allowed"),
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase("value \n value", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase("\r\n\t", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(" an unstripped string ", expectedError="Unstripped string is not allowed"),
                        ) }

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_maxLength_generatesTestClass() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_WITH_MAX_LENGTH",
                StringPolicyMetadata.newBuilder().setEmptyStringAllowed(true).setMaxLength(5),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyWithMaxLengthGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_STRING_POLICY_WITH_MAX_LENGTH }

                    override val validValues by lazy {
                        listOf(
                            "",
                            "a".repeat(5),
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase("a".repeat(6), expectedError="longer than the maximum length"),
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase("value \n value", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase("\r\n\t", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(" an unstripped string ", expectedError="Unstripped string is not allowed"),
                        ) }

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_unstrippedStringAllowed_addsUnstrippedStringsToValidValues() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder()
                    .setEmptyStringAllowed(true)
                    .setUnstrippedStringAllowed(true),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_STRING_POLICY_NAME }

                    override val validValues by lazy {
                        listOf(
                            "",
                            "a-value",
                            " an unstripped string ",
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase("value \n value", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase("\r\n\t", expectedError="Unprintable characters are not allowed"),
                        ) }

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }

    @Test
    fun stringPolicy_unstrippedStringNotAllowed_addsUnstrippedStringsToInvalidValues() {
        val metadata =
            stringPolicyMetadata(
                "MY_STRING_POLICY_NAME",
                StringPolicyMetadata.newBuilder()
                    .setEmptyStringAllowed(true)
                    .setUnstrippedStringAllowed(false),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyStringPolicyNameGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_STRING_POLICY_NAME }

                    override val validValues by lazy {
                        listOf(
                            "",
                            "a-value",
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase("   ", expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase("value \n value", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase("\r\n\t", expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(" an unstripped string ", expectedError="Unstripped string is not allowed"),
                        ) }

                    override fun getDeviceState() = deviceState

                    companion object {
                        @Rule @ClassRule @JvmField val deviceState = DeviceState()
                    }
                }
                """
                    .trimIndent()
            )
    }
}
