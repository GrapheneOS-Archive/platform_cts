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

import android.processor.devicepolicy.protos.PolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.EnumPolicyMetadata
import android.processor.devicepolicy.protos.TypeSpecificPolicyMetadata.StringPolicyMetadata
import com.google.common.truth.Truth.assertThat
import kotlin.test.Test

class TestFileGeneratorTest : TestFileGeneratorTestBase() {

    @Test
    fun integerPolicy_generatesTestClass() {
        val metadata = integerPolicyMetadata("MY_POLICY_NAME")

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyPolicyNameGeneratedTest : CommonPolicyTests<Int>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_POLICY_NAME }

                    override val validValues by lazy {
                        listOf(
                            -2147483648,
                            2147483647,
                            0,
                        ) }

                    override val invalidValueTestCases by lazy { listOf() }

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
    fun longPolicy_generatesTestClass() {
        val metadata = longPolicyMetadata("MY_LONG_POLICY")

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyLongPolicyGeneratedTest : CommonPolicyTests<Long>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_LONG_POLICY }

                    override val validValues by lazy {
                        listOf(
                            -1L,
                            0L,
                            1L,
                            12345L,
                        ) }

                    override val invalidValueTestCases by lazy { listOf() }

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
    fun packagePolicy_generatesTestClass() {
        val metadata = packagePolicyMetadata("MY_PACKAGE_POLICY")

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyPackagePolicyGeneratedTest : CommonPolicyTests<PackageIdentifier>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_PACKAGE_POLICY }

                    override val validValues by lazy {
                        listOf(
                            PackageIdentifier("com.example.app"),
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(PackageIdentifier(""), expectedError="Package name is empty"),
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
    fun enumPolicy_generatesTestClass() {
        val metadata =
            enumPolicyMetadata(
                "MY_ENUM_POLICY",
                EnumPolicyMetadata.newBuilder()
                    .addValue(fullyQualifiedFieldName("ENUM_VALUE_1"), 1)
                    .addValue(fullyQualifiedFieldName("ENUM_VALUE_5"), 5)
                    .addValue(
                        fullyQualifiedFieldName(
                            "ENUM_VALUE_10",
                            className = "TheClass",
                            packageName = "com.package",
                        ),
                        10,
                    ),
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyEnumPolicyGeneratedTest : CommonPolicyTests<Int>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_ENUM_POLICY }

                    override val validValues by lazy {
                        listOf(
                            PolicyIdentifier.ENUM_VALUE_1,
                            PolicyIdentifier.ENUM_VALUE_5,
                            com.package.TheClass.ENUM_VALUE_10,
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(0), // Lower than lowest value
                            InvalidValueTestCase(11), // Higher than highest value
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
    fun booleanPolicy_generatesTestClass() {
        val metadata = booleanPolicyMetadata("MY_BOOLEAN_POLICY")

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyBooleanPolicyGeneratedTest : CommonPolicyTests<Boolean>() {

                    override val policyIdentifier by lazy { PolicyIdentifier.MY_BOOLEAN_POLICY }

                    override val validValues by lazy {
                        listOf(
                            true,
                            false,
                        ) }

                    override val invalidValueTestCases by lazy { listOf() }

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
    fun supportsUnflaggedPolicies() {
        val metadata = integerPolicyMetadata("MY_UNFLAGGED_POLICY", featureFlag = null)

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file)
            .contains(
                """
                @RequireFlagsEnabled(
                    Flags.FLAG_POLICY_STREAMLINING,
                )
                """
                    .trimIndent()
            )
    }

    @Test
    fun supportsFlaggedPolicies() {
        val metadata =
            integerPolicyMetadata(
                "MY_FLAGGED_POLICY",
                featureFlag = "the.namespace.of.the_flag_name",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file)
            .contains(
                """
                @RequireFlagsEnabled(
                    Flags.FLAG_POLICY_STREAMLINING,
                    the.namespace.of.Flags.FLAG_THE_FLAG_NAME,
                )
                """
                    .trimIndent()
            )
    }

    @Test
    fun stripsNamespaceOfAppAdminFlags() {
        val metadata =
            integerPolicyMetadata(
                "MY_FLAGGED_POLICY",
                featureFlag = "android.app.admin.flags.the_flag_name",
            )

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file)
            .contains(
                """
                @RequireFlagsEnabled(
                    Flags.FLAG_POLICY_STREAMLINING,
                    Flags.FLAG_THE_FLAG_NAME,
                )
                """
                    .trimIndent()
            )
    }

    @Test
    fun shouldHandlePolicyIdentifierInDifferentPackage() {
        val metadata =
            PolicyMetadata.newBuilder()
                .setIdentifier(
                    fullyQualifiedFieldName(
                        "MY_POLICY",
                        className = "MyPolicyIdentifier",
                        packageName = "com.test.package",
                    )
                )
                .setType(stringType)
                .setTypeSpecificMetadata(
                    TypeSpecificPolicyMetadata.newBuilder()
                        .setStringMetadata(StringPolicyMetadata.newBuilder())
                )
                .build()

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file).contains("import com.test.package.MyPolicyIdentifier")

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyPolicyGeneratedTest : CommonPolicyTests<String>() {

                    override val policyIdentifier by lazy { MyPolicyIdentifier.MY_POLICY }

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
    fun shouldHandlePolicyIdentifierInNestedClass() {
        val metadata =
            PolicyMetadata.newBuilder()
                .setIdentifier(
                    fullyQualifiedFieldName(
                        "MY_ENUM_POLICY",
                        className = "MyPolicyIdentifier.NestedPolicyIdentifier",
                        packageName = "com.test.package",
                    )
                )
                .setType(integerType)
                .setTypeSpecificMetadata(
                    TypeSpecificPolicyMetadata.newBuilder()
                        .setEnumMetadata(
                            EnumPolicyMetadata.newBuilder()
                                .addValue(
                                    fullyQualifiedFieldName(
                                        "ENUM_VALUE_1",
                                        className = "MyPolicyIdentifier.NestedPolicyIdentifier",
                                        packageName = "com.test.package",
                                    ),
                                    1,
                                )
                                .addValue(
                                    fullyQualifiedFieldName(
                                        "ENUM_VALUE_2",
                                        className = "TheClass",
                                        packageName = "com.package",
                                    ),
                                    2,
                                )
                        )
                )
                .build()

        val output_file = TestFileGenerator(metadata).generate()

        assertThat(output_file)
            .contains("import com.test.package.MyPolicyIdentifier.NestedPolicyIdentifier")

        assertThat(output_file.getTestClass())
            .isEqualTo(
                """
                class MyEnumPolicyGeneratedTest : CommonPolicyTests<Int>() {

                    override val policyIdentifier by lazy { NestedPolicyIdentifier.MY_ENUM_POLICY }

                    override val validValues by lazy {
                        listOf(
                            NestedPolicyIdentifier.ENUM_VALUE_1,
                            com.package.TheClass.ENUM_VALUE_2,
                        ) }

                    override val invalidValueTestCases by lazy {
                        listOf(
                            InvalidValueTestCase(0), // Lower than lowest value
                            InvalidValueTestCase(3), // Higher than highest value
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
