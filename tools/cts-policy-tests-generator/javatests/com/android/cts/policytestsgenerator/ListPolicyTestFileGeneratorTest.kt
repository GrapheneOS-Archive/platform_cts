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

import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.EnumPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.ListPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.PackagePolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.StringPolicyMetadata
import com.google.common.truth.Truth.assertThat
import kotlin.test.Test

class ListPolicyTestFileGeneratorTest : TestFileGeneratorTestBase() {

    @Test
    fun listOfStringPolicy_emptyListAllowed_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                stringListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(true)
                    .setStringMetadata(
                        StringPolicyMetadata.newBuilder().setEmptyStringAllowed(false)
                    ),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<String>>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_LIST_POLICY }

                    override val validValues by lazy {
                        listOf(
                            listOf(),
                            listOf("a-value"),
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(listOf(""), expectedError="Empty string is not allowed"),
                            InvalidValueTestCase(listOf("   "), expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase(listOf("value \n value"), expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(listOf("\r\n\t"), expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(listOf(" an unstripped string "), expectedError="Unstripped string is not allowed"),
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
    fun listOfStringPolicy_emptyListNotAllowed_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                stringListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(false)
                    .setStringMetadata(
                        StringPolicyMetadata.newBuilder().setEmptyStringAllowed(true)
                    ),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<String>>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_LIST_POLICY }

                    override val validValues by lazy {
                        listOf(
                            listOf("", "a-value"),
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(listOf("   "), expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase(listOf("value \n value"), expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(listOf("\r\n\t"), expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(listOf(" an unstripped string "), expectedError="Unstripped string is not allowed"),
                            InvalidValueTestCase(listOf(), expectedError="Empty list is not allowed"),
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
    fun listOfStringPolicy_maxListLength_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY_WITH_MAX_LENGTH",
                stringListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(true)
                    .setMaxListLength(1)
                    .setStringMetadata(
                        StringPolicyMetadata.newBuilder().setEmptyStringAllowed(true)
                    ),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyWithMaxLengthGeneratedTest : CommonPolicyTests<List<String>>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_LIST_POLICY_WITH_MAX_LENGTH }

                    override val validValues by lazy {
                        listOf(
                            listOf(),
                            listOf(""),
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(listOf("   "), expectedError="Pure whitespace is not allowed"),
                            InvalidValueTestCase(listOf("value \n value"), expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(listOf("\r\n\t"), expectedError="Unprintable characters are not allowed"),
                            InvalidValueTestCase(listOf(" an unstripped string "), expectedError="Unstripped string is not allowed"),
                            InvalidValueTestCase(List(2) { "" }, expectedError="larger than the maximum allowed list length"),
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
    fun listOfEnumPolicy_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                integerListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(true)
                    .setEnumMetadata(
                        EnumPolicyMetadata.newBuilder()
                            .addValue(fullyQualifiedFieldName("ENUM_VALUE_4"), 4)
                            .addValue(fullyQualifiedFieldName("ENUM_VALUE_7"), 7)
                    ),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<Int>>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_LIST_POLICY }

                    override val validValues by lazy {
                        listOf(
                            listOf(),
                            listOf(PolicyIdentifier.ENUM_VALUE_4, PolicyIdentifier.ENUM_VALUE_7),
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(listOf(3)), // Lower than lowest value
                            InvalidValueTestCase(listOf(8)), // Higher than highest value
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
    fun listOfPackagePolicy_emptyListAllowed_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                packageListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(true)
                    .setPackageMetadata(PackagePolicyMetadata.newBuilder()),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<PackageIdentifier>>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_LIST_POLICY }

                    override val validValues by lazy {
                        listOf(
                            listOf(),
                            listOf(PackageIdentifier("com.example.app")),
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(listOf(PackageIdentifier("")), expectedError="Package name is empty"),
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
    fun listOfPackagePolicy_emptyListDisallowed_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY",
                packageListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(false)
                    .setPackageMetadata(PackagePolicyMetadata.newBuilder()),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyGeneratedTest : CommonPolicyTests<List<PackageIdentifier>>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_LIST_POLICY }

                    override val validValues by lazy {
                        listOf(
                            listOf(PackageIdentifier("com.example.app")),
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(listOf(PackageIdentifier("")), expectedError="Package name is empty"),
                            InvalidValueTestCase(listOf(), expectedError="Empty list is not allowed"),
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
    fun listOfPackagePolicy_maxListLength_generatesTestClass() {
        val metadata =
            listPolicyMetadata(
                "MY_LIST_POLICY_WITH_MAX_LENGTH",
                packageListType,
                ListPolicyMetadata.newBuilder()
                    .setEmptyListAllowed(true)
                    .setMaxListLength(15)
                    .setPackageMetadata(PackagePolicyMetadata.newBuilder()),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyListPolicyWithMaxLengthGeneratedTest : CommonPolicyTests<List<PackageIdentifier>>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_LIST_POLICY_WITH_MAX_LENGTH }

                    override val validValues by lazy {
                        listOf(
                            listOf(),
                            listOf(PackageIdentifier("com.example.app")),
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(listOf(PackageIdentifier("")), expectedError="Package name is empty"),
                            InvalidValueTestCase(List(16) { PackageIdentifier("com.example.app") }, expectedError="larger than the maximum allowed list length"),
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
