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

package android.devicepolicy.cts.generated

import android.Manifest.permission.MANAGE_DEVICE_POLICY_APPS_CONTROL
import android.Manifest.permission.MANAGE_DEVICE_POLICY_ASSIST_CONTENT
import android.Manifest.permission.MANAGE_DEVICE_POLICY_BLUETOOTH
import android.Manifest.permission.MANAGE_DEVICE_POLICY_CELLULAR_DATA_USAGE
import android.Manifest.permission.MANAGE_DEVICE_POLICY_CONTENT_PROTECTION
import android.Manifest.permission.MANAGE_DEVICE_POLICY_CONTENT_SAFETY_APPS
import android.Manifest.permission.MANAGE_DEVICE_POLICY_DEVELOPER_OPTIONS
import android.Manifest.permission.MANAGE_DEVICE_POLICY_DEVICE_SECURITY_LOGGING
import android.Manifest.permission.MANAGE_DEVICE_POLICY_FACTORY_RESET
import android.Manifest.permission.MANAGE_DEVICE_POLICY_FUN
import android.Manifest.permission.MANAGE_DEVICE_POLICY_INSTALL_UNKNOWN_SOURCES
import android.Manifest.permission.MANAGE_DEVICE_POLICY_LOCK_SCREEN_MESSAGE
import android.Manifest.permission.MANAGE_DEVICE_POLICY_MANAGED_SUBSCRIPTIONS
import android.Manifest.permission.MANAGE_DEVICE_POLICY_MOBILE_NETWORK
import android.Manifest.permission.MANAGE_DEVICE_POLICY_MTE
import android.Manifest.permission.MANAGE_DEVICE_POLICY_NETWORK_LOGGING
import android.Manifest.permission.MANAGE_DEVICE_POLICY_PHYSICAL_MEDIA
import android.Manifest.permission.MANAGE_DEVICE_POLICY_PHYSICAL_SIM
import android.Manifest.permission.MANAGE_DEVICE_POLICY_SAFE_BOOT
import android.Manifest.permission.MANAGE_DEVICE_POLICY_SCREEN_CAPTURE
import android.Manifest.permission.MANAGE_DEVICE_POLICY_SCREEN_CONTENT
import android.Manifest.permission.MANAGE_DEVICE_POLICY_SUPPORT_MESSAGE
import android.Manifest.permission.MANAGE_DEVICE_POLICY_TASK_CONTINUITY_HANDOFF
import android.Manifest.permission.MANAGE_DEVICE_POLICY_UNIVERSAL_CLIPBOARD
import android.Manifest.permission.MANAGE_DEVICE_POLICY_USB_DATA_SIGNALLING
import android.Manifest.permission.MANAGE_DEVICE_POLICY_USB_FILE_TRANSFER
import android.Manifest.permission.MANAGE_DEVICE_POLICY_USER_SECURITY_LOGGING
import android.Manifest.permission.MANAGE_DEVICE_POLICY_VPN
import android.Manifest.permission.MANAGE_DEVICE_POLICY_WIFI
import android.Manifest.permission.SET_TIME
import android.Manifest.permission.SET_TIME_ZONE
import android.app.admin.flags.Flags
import android.content.pm.PackageManager.PERMISSION_GRANTED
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

/**
 * Generated test to verify that the Device Controller role holds all required permissions as
 * specified in the policy metadata.
 */
@RunWith(BedsteadJUnit4::class)
@RequireRunOnSystemUser
@RequireFlagsEnabled(Flags.FLAG_MULTI_USER_MANAGEMENT_DEVICE_PROVISIONING)
@RequireHeadlessSystemUserMode(reason = "Device Controller requires HSUM")
@RequireResourcesBooleanValue(configName = "config_enableMultiuserManagement", requiredValue = true)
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

        assertPermissionIsNotGranted(packageName, MANAGE_DEVICE_POLICY_APPS_CONTROL, "APP_INSTALL")
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_APPS_CONTROL,
            "APP_UNINSTALL",
        )
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_ASSIST_CONTENT,
            "ASSIST_CONTENT",
        )
        assertPermissionIsGranted(packageName, SET_TIME, "AUTO_TIME")
        assertPermissionIsGranted(packageName, SET_TIME_ZONE, "AUTO_TIME_ZONE")
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_BLUETOOTH,
            "BLUETOOTH_SHARING",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_CELLULAR_DATA_USAGE,
            "CELLULAR_DATA_USAGE",
        )
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_SCREEN_CONTENT,
            "CONTENT_CAPTURE",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_CONTENT_PROTECTION,
            "CONTENT_PROTECTION",
        )
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_CONTENT_SAFETY_APPS,
            "CONTENT_SAFETY_APPS",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_DEVELOPER_OPTIONS,
            "DEVELOPER_OPTIONS",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_DEVICE_SECURITY_LOGGING,
            "DEVICE_SECURITY_LOGGING",
        )
        assertPermissionIsNotGranted(packageName, MANAGE_DEVICE_POLICY_FUN, "EASTER_EGGS")
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_FACTORY_RESET,
            "FACTORY_RESET",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_LOCK_SCREEN_MESSAGE,
            "LOCK_SCREEN_MESSAGE",
        )
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_MANAGED_SUBSCRIPTIONS,
            "MANAGED_ESIM_OUTGOING_TRANSFER",
        )
        assertPermissionIsGranted(packageName, MANAGE_DEVICE_POLICY_MTE, "MEMORY_TAGGING_EXTENSION")
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_NETWORK_LOGGING,
            "NETWORK_LOGGING",
        )
        assertPermissionIsGranted(packageName, MANAGE_DEVICE_POLICY_MOBILE_NETWORK, "NETWORK_RESET")
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_PHYSICAL_MEDIA,
            "PHYSICAL_MEDIA_ACCESS",
        )
        assertPermissionIsGranted(packageName, MANAGE_DEVICE_POLICY_PHYSICAL_SIM, "PHYSICAL_SIM")
        assertPermissionIsGranted(packageName, MANAGE_DEVICE_POLICY_SAFE_BOOT, "SAFE_BOOT")
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_SCREEN_CAPTURE,
            "SCREEN_CAPTURE",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_SUPPORT_MESSAGE,
            "SHORT_SUPPORT_MESSAGE",
        )
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_TASK_CONTINUITY_HANDOFF,
            "TASK_CONTINUITY_HANDOFF",
        )
        assertPermissionIsNotGranted(
            packageName,
            MANAGE_DEVICE_POLICY_UNIVERSAL_CLIPBOARD,
            "UNIVERSAL_CLIPBOARD",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_INSTALL_UNKNOWN_SOURCES,
            "UNTRUSTED_APPS",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_USB_DATA_SIGNALLING,
            "USB_DATA_SIGNALING",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_USB_FILE_TRANSFER,
            "USB_FILE_TRANSFER",
        )
        assertPermissionIsGranted(packageName, MANAGE_DEVICE_POLICY_VPN, "USER_CONFIGURED_VPN")
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_USER_SECURITY_LOGGING,
            "USER_SECURITY_LOGGING",
        )
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_INSTALL_UNKNOWN_SOURCES,
            "VERIFY_APPS",
        )
        assertPermissionIsGranted(packageName, MANAGE_DEVICE_POLICY_WIFI, "WIFI_DIRECT")
        assertPermissionIsGranted(packageName, MANAGE_DEVICE_POLICY_WIFI, "WIFI_LOCAL_ONLY_HOTSPOT")
        assertPermissionIsGranted(packageName, MANAGE_DEVICE_POLICY_WIFI, "WIFI_NETWORK_SELECTION")
        assertPermissionIsGranted(
            packageName,
            MANAGE_DEVICE_POLICY_WIFI,
            "WIFI_TETHERING_MINIMUM_SECURITY_LEVEL",
        )
    }

    private fun assertPermissionIsGranted(
        packageName: String,
        permission: String,
        policyName: String,
    ) {
        val packageManager = TestApis.context().instrumentedContext().packageManager
        val result = packageManager.checkPermission(permission, packageName)

        assertWithMessage(
                "Device Controller should hold permission '$permission' " +
                    "for policy '$policyName', since its PolicyDefinition.allowedRoles field " +
                    "contains 'deviceController'"
            )
            .that(result)
            .isEqualTo(PERMISSION_GRANTED)
    }

    private fun assertPermissionIsNotGranted(
        packageName: String,
        permission: String,
        policyName: String,
    ) {
        val packageManager = TestApis.context().instrumentedContext().packageManager
        val result = packageManager.checkPermission(permission, packageName)

        assertWithMessage(
                "Device Controller should NOT hold permission '$permission' " +
                    "for policy '$policyName', since its PolicyDefinition.allowedRoles field " +
                    "does NOT contain 'deviceController'"
            )
            .that(result)
            .isNotEqualTo(PERMISSION_GRANTED)
    }

    companion object {
        @Rule @ClassRule @JvmField val deviceState = DeviceState()
    }
}
