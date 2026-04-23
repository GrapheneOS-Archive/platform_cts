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

package com.android.cts.devicecontrollerpermissionstestgenerator

import android.processor.devicepolicy.protos.FullyQualifiedFieldName
import android.processor.devicepolicy.protos.PolicyMetadata
import android.processor.devicepolicy.protos.PolicyMetadataList
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class GeneratorTest {

    @Test
    fun generate_includesPolicyWithPermission() {
        val allPolicies =
            policyMetadataList(
                policy(
                    "MY_POLICY",
                    requiredPermission = "android.permission.MY_PERMISSION",
                    allowedRoles = listOf(PolicyMetadata.Role.ROLE_DEVICE_CONTROLLER),
                )
            )
        val generator = Generator(allPolicies)

        val output = generator.generate()

        assertThat(output.getTestBody())
            .isEqualTo(
                """
                val packageName = RemoteDeviceControllerRoleHolder.sTestApp.packageName()
                assertPermissionIsGranted(packageName, MY_PERMISSION, "MY_POLICY")
                """
                    .trimIndent()
                    .trim()
            )
    }

    @Test
    fun generate_includesMultiplePolicies() {
        val allPolicies =
            policyMetadataList(
                policy(
                    "POLICY_1",
                    requiredPermission = "android.permission.PERMISSION_1",
                    allowedRoles = listOf(PolicyMetadata.Role.ROLE_DEVICE_CONTROLLER),
                ),
                policy(
                    "POLICY_2",
                    requiredPermission = "android.permission.PERMISSION_2",
                    allowedRoles = listOf(PolicyMetadata.Role.ROLE_DEVICE_CONTROLLER),
                ),
            )
        val generator = Generator(allPolicies)

        val output = generator.generate()

        assertThat(output.getTestBody())
            .isEqualTo(
                """
                val packageName = RemoteDeviceControllerRoleHolder.sTestApp.packageName()
                assertPermissionIsGranted(packageName, PERMISSION_1, "POLICY_1")
                assertPermissionIsGranted(packageName, PERMISSION_2, "POLICY_2")
                """
                    .trimIndent()
                    .trim()
            )
    }

    @Test
    fun generate_includesInvertedAssumptionsForNonDcPolicies() {
        val allPolicies =
            policyMetadataList(
                policy(
                    "DC_POLICY",
                    requiredPermission = "android.permission.DC_PERMISSION",
                    allowedRoles = listOf(PolicyMetadata.Role.ROLE_DEVICE_CONTROLLER),
                ),
                policy("NO_DC_POLICY", requiredPermission = "android.permission.NO_DC_PERMISSION"),
            )
        val generator = Generator(allPolicies)

        val output = generator.generate()

        assertThat(output.getTestBody())
            .isEqualTo(
                """
                val packageName = RemoteDeviceControllerRoleHolder.sTestApp.packageName()
                assertPermissionIsGranted(packageName, DC_PERMISSION, "DC_POLICY")
                assertPermissionIsNotGranted(packageName, NO_DC_PERMISSION, "NO_DC_POLICY")
                """
                    .trimIndent()
                    .trim()
            )
    }

    @Test
    fun generate_handlesNonAndroidPermissions() {
        val allPolicies =
            policyMetadataList(
                policy(
                    "CUSTOM_POLICY",
                    requiredPermission = "com.custom.PERMISSION",
                    allowedRoles = listOf(PolicyMetadata.Role.ROLE_DEVICE_CONTROLLER),
                )
            )
        val generator = Generator(allPolicies)

        val output = generator.generate()

        assertThat(output.getTestBody())
            .isEqualTo(
                """
                val packageName = RemoteDeviceControllerRoleHolder.sTestApp.packageName()
                assertPermissionIsGranted(packageName, "com.custom.PERMISSION", "CUSTOM_POLICY")
                """
                    .trimIndent()
                    .trim()
            )
    }

    private fun policy(
        fieldName: String,
        requiredPermission: String? = null,
        allowedRoles: List<PolicyMetadata.Role> = listOf(),
    ): PolicyMetadata {
        val builder =
            PolicyMetadata.newBuilder()
                .setIdentifier(FullyQualifiedFieldName.newBuilder().setFieldName(fieldName))

        requiredPermission?.let { builder.setRequiredPermission(it) }
        builder.addAllAllowedRoles(allowedRoles)

        return builder.build()
    }

    private fun policyMetadataList(vararg policies: PolicyMetadata): PolicyMetadataList {
        return PolicyMetadataList.newBuilder().addAllPolicyMetadata(policies.toList()).build()
    }

    private fun String.getTestBody(): String {
        return Regex("fun deviceController_holdsAllRequiredPermissions\\(\\) \\{([^}]*)\\}")
            .find(this)
            ?.groupValues
            ?.get(1)
            ?.lines()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.joinToString("\n") ?: ""
    }
}
