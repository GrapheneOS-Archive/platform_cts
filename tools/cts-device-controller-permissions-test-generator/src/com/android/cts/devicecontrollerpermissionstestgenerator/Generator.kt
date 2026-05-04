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

import android.processor.devicepolicy.protos.PolicyMetadata
import android.processor.devicepolicy.protos.PolicyMetadataList

class Generator(val allPolicies: PolicyMetadataList) {

    private val policiesWithPermissions: List<PolicyMetadata> =
        allPolicies.policyMetadataList.filter { !it.requiredPermission.isNullOrEmpty() }

    fun generate(): String {
        val year = java.time.LocalDate.now().year
        val assertions =
            policiesWithPermissions
                .sortedBy { it.identifier.fieldName }
                .joinToString("\n") { generateAssertion(it) }

        val uniquePermissions =
            policiesWithPermissions.map { it.requiredPermission }.distinct().sorted()
        val permissionImports =
            uniquePermissions
                .filter { it.startsWith("android.permission.") }
                .map { it.substringAfterLast('.') }
                .joinToString("\n") { "import android.Manifest.permission.$it" }

        return """
/*
 * Copyright (C) $year The Android Open Source Project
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

package android.devicepolicy.cts.generated

import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.app.admin.flags.Flags
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.RequireResourcesBooleanValue
import com.android.bedstead.multiuser.annotations.RequireHeadlessSystemUserMode
import com.android.bedstead.multiuser.annotations.RequireRunOnSystemUser
import com.android.bedstead.nene.TestApis
import com.android.bedstead.remotedpc.RemoteDeviceControllerRoleHolder
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertWithMessage
import org.junit.After
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
$permissionImports

/**
 * Generated test to verify that the Device Controller role holds all required permissions
 * as specified in the policy metadata.
 */
@RunWith(BedsteadJUnit4::class)
@RequireRunOnSystemUser
@RequireFlagsEnabled(Flags.FLAG_MULTI_USER_MANAGEMENT_DEVICE_PROVISIONING)
@RequireHeadlessSystemUserMode(reason = "Device Controller requires HSUM")
@RequireResourcesBooleanValue(
    configName = "config_enableMultiuserManagement",
    requiredValue = true
)
class DeviceControllerPermissionsGeneratedTest {

    @Before
    fun setup() {
        val dpcApp = RemoteDeviceControllerRoleHolder.sTestApp

        // Ensure app is installed
        dpcApp.install()

        // Grant Device Policy Management role (required prerequisite for Device Controller)
        TestApis.devicePolicy().setDevicePolicyManagementRoleHolder(dpcApp.pkg())

        // Grant Device Controller role
        TestApis.devicePolicy().setDeviceController(dpcApp.pkg())

        // Strip the Device Policy Management role to ensure we are testing ONLY the
        // Device Controller role's permissions.
        TestApis.devicePolicy().unsetDevicePolicyManagementRoleHolder(dpcApp.pkg())
    }

    @After
    fun teardown() {
        val dpcApp = RemoteDeviceControllerRoleHolder.sTestApp

        TestApis.devicePolicy().unsetDeviceController(dpcApp.pkg())
        TestApis.devicePolicy().unsetDevicePolicyManagementRoleHolder(dpcApp.pkg())
    }

    @Test
    @ApiTest(apis = ["android.app.role.RoleManager#ROLE_DEVICE_CONTROLLER"])
    fun deviceController_holdsAllRequiredPermissions() {
        val packageName = RemoteDeviceControllerRoleHolder.sTestApp.packageName()

        $assertions
    }

    private fun assertPermissionIsGranted(packageName: String, permission: String, policyName: String) {
        val packageManager = TestApis.context().instrumentedContext().packageManager
        val result = packageManager.checkPermission(permission, packageName)

        assertWithMessage(
                "Device Controller should hold permission '${'$'}permission' for policy '${'$'}policyName', " +
                "since its PolicyDefinition.allowedRoles field contains 'deviceController'"
            )
            .that(result)
            .isEqualTo(PERMISSION_GRANTED)
    }

    private fun assertPermissionIsNotGranted(packageName: String, permission: String, policyName: String) {
        val packageManager = TestApis.context().instrumentedContext().packageManager
        val result = packageManager.checkPermission(permission, packageName)

        assertWithMessage(
                "Device Controller should NOT hold permission '${'$'}permission' for policy '${'$'}policyName', " +
                "since its PolicyDefinition.allowedRoles field does NOT contain 'deviceController'"
            )
            .that(result)
            .isNotEqualTo(PERMISSION_GRANTED)
    }

    companion object {
        @Rule
        @ClassRule
        @JvmField
        val deviceState = DeviceState()
    }
}
"""
            .trimIndent()
    }

    private fun generateAssertion(metadata: PolicyMetadata): String {
        val identifier = metadata.identifier.fieldName
        val permission = metadata.requiredPermission
        if (permission.isNullOrEmpty()) return ""

        val permissionValue =
            if (permission.startsWith("android.permission.")) {
                permission.substringAfterLast('.')
            } else {
                "\"$permission\""
            }

        val isGranted =
            metadata.allowedRolesList.contains(PolicyMetadata.Role.ROLE_DEVICE_CONTROLLER)
        val method = if (isGranted) "assertPermissionIsGranted" else "assertPermissionIsNotGranted"
        return "$method(packageName, $permissionValue, \"$identifier\")"
    }
}
