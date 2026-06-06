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

package android.supervision.cts

import android.Manifest.permission.BYPASS_ROLE_QUALIFICATION
import android.Manifest.permission.INTERACT_ACROSS_USERS
import android.Manifest.permission.INTERACT_ACROSS_USERS_FULL
import android.Manifest.permission.MANAGE_ROLE_HOLDERS
import android.Manifest.permission.OBSERVE_ROLE_HOLDERS
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.app.supervision.flags.Flags.FLAG_ENABLE_REMOVE_DEVICE_ADMIN_CHECKS_FOR_RESET_PASSWORD_TOKEN
import android.app.supervision.flags.Flags.FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS
import android.content.Context
import android.os.UserManager
import android.permission.flags.Flags.FLAG_ENABLE_SYSTEM_SUPERVISION_ROLE_BEHAVIOR
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.annotations.RequireFeature
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.packages.CommonPackages.FEATURE_SECURE_LOCK_SCREEN
import com.android.bedstead.nene.users.UserReference
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.bedstead.testapp.TestAppInstance
import com.android.bedstead.testapp.TestAppProvider
import com.android.compatibility.common.util.ApiTest
import com.android.compatibility.common.util.supervision.withSupervisionRoleHeld
import com.android.compatibility.common.util.supervision.withSystemSupervisionRoleHeldForUser
import com.android.eventlib.EventLogs
import com.google.common.truth.Truth.assertThat
import kotlin.use
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.testng.Assert.assertThrows

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(
    FLAG_ENABLE_REMOVE_DEVICE_ADMIN_CHECKS_FOR_RESET_PASSWORD_TOKEN,
    FLAG_ENABLE_SYSTEM_SUPERVISION_ROLE_BEHAVIOR,
    FLAG_ENABLE_SUPERVISION_MANAGER_POLICY_APIS,
)
@RequireFeature(FEATURE_SECURE_LOCK_SCREEN)
class SupervisionResetPasswordWithTokenTest : BaseSupervisionTest() {

    val devicePolicyManager by lazy { context.getSystemService(DevicePolicyManager::class.java)!! }

    @Before
    fun setUp() {
        EventLogs.resetLogs()
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setResetPasswordToken",
                "android.app.admin.DevicePolicyManager#resetPasswordWithToken",
            ]
    )
    @EnsureHasPermission(
        BYPASS_ROLE_QUALIFICATION,
        MANAGE_ROLE_HOLDERS,
        OBSERVE_ROLE_HOLDERS,
        INTERACT_ACROSS_USERS,
        INTERACT_ACROSS_USERS_FULL,
    )
    fun resetPasswordWithToken_noPassword_deviceIsNotSecure() {
        assumeTrue("Device does not support multiple users", UserManager.supportsMultipleUsers())
        withTestAppForUser { user, app ->
            withSystemSupervisionRoleHeldForUser(user.userHandle(), app.packageName()) {
                assumeTrue(app.devicePolicyManager().setResetPasswordToken(null, TOKEN))
                assertThat(app.devicePolicyManager().resetPasswordWithToken(null, null, TOKEN, 0))
                    .isTrue()
                val keyguardManager = getKeyguardManagerForUser(user)
                assertThat(keyguardManager.isDeviceSecure()).isFalse()
            }
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setResetPasswordToken",
                "android.app.admin.DevicePolicyManager#resetPasswordWithToken",
            ]
    )
    @EnsureHasPermission(
        BYPASS_ROLE_QUALIFICATION,
        MANAGE_ROLE_HOLDERS,
        OBSERVE_ROLE_HOLDERS,
        INTERACT_ACROSS_USERS,
        INTERACT_ACROSS_USERS_FULL,
    )
    fun resetPasswordWithToken_validPassword_deviceIsSecure() {
        assumeTrue("Device does not support multiple users", UserManager.supportsMultipleUsers())
        withTestAppForUser { user, app ->
            withSystemSupervisionRoleHeldForUser(user.userHandle(), app.packageName()) {
                assumeTrue(app.devicePolicyManager().setResetPasswordToken(null, TOKEN))
                assertThat(
                        app.devicePolicyManager().resetPasswordWithToken(null, VALID_PIN, TOKEN, 0)
                    )
                    .isTrue()
                val keyguardManager = getKeyguardManagerForUser(user)
                assertThat(keyguardManager.isDeviceSecure()).isTrue()
            }
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setResetPasswordToken",
                "android.app.admin.DevicePolicyManager#resetPasswordWithToken",
            ]
    )
    @EnsureHasPermission(
        BYPASS_ROLE_QUALIFICATION,
        MANAGE_ROLE_HOLDERS,
        OBSERVE_ROLE_HOLDERS,
        INTERACT_ACROSS_USERS_FULL,
    )
    fun resetPasswordWithToken_badToken_failsToReset() {
        assumeTrue("Device does not support multiple users", UserManager.supportsMultipleUsers())
        withTestAppForUser { user, app ->
            withSystemSupervisionRoleHeldForUser(user.userHandle(), app.packageName()) {
                assumeTrue(app.devicePolicyManager().setResetPasswordToken(null, TOKEN))
                assertThat(
                        app.devicePolicyManager()
                            .resetPasswordWithToken(null, VALID_PIN, BAD_TOKEN, 0)
                    )
                    .isFalse()
            }
        }
    }

    @Test
    @ApiTest(
        apis =
            [
                "android.app.admin.DevicePolicyManager#setResetPasswordToken",
                "android.app.admin.DevicePolicyManager#clearResetPasswordToken",
                "android.app.admin.DevicePolicyManager#isResetPasswordTokenActive",
                "android.app.admin.DevicePolicyManager#resetPasswordWithToken",
            ]
    )
    @EnsureHasPermission(
        BYPASS_ROLE_QUALIFICATION,
        MANAGE_ROLE_HOLDERS,
        OBSERVE_ROLE_HOLDERS,
        INTERACT_ACROSS_USERS_FULL,
    )
    fun resetPasswordWithToken_withoutToken_failsToReset() {
        assumeTrue("Device does not support multiple users", UserManager.supportsMultipleUsers())
        withTestAppForUser { user, app ->
            withSystemSupervisionRoleHeldForUser(user.userHandle(), app.packageName()) {
                assertThat(app.devicePolicyManager().setResetPasswordToken(null, TOKEN)).isTrue()
                assertThat(app.devicePolicyManager().clearResetPasswordToken(null)).isTrue()
                assertThat(app.devicePolicyManager().isResetPasswordTokenActive(null)).isFalse()
                assertThat(
                        app.devicePolicyManager().resetPasswordWithToken(null, VALID_PIN, TOKEN, 0)
                    )
                    .isFalse()
            }
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setResetPasswordToken"])
    @EnsureHasPermission(BYPASS_ROLE_QUALIFICATION, MANAGE_ROLE_HOLDERS, OBSERVE_ROLE_HOLDERS)
    fun setResetPasswordToken_noPermission_throwsException() {
        withSupervisionRoleHeld {
            assertThrows(SecurityException::class.java) {
                devicePolicyManager.setResetPasswordToken(null, TOKEN)
            }
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setResetPasswordToken"])
    @EnsureHasPermission(BYPASS_ROLE_QUALIFICATION, MANAGE_ROLE_HOLDERS, OBSERVE_ROLE_HOLDERS)
    fun resetPasswordWithToken_noPermission_throwsException() {
        withSupervisionRoleHeld {
            assertThrows(SecurityException::class.java) {
                devicePolicyManager.resetPasswordWithToken(null, VALID_PIN, TOKEN, 0)
            }
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#isResetPasswordTokenActive"])
    @EnsureHasPermission(BYPASS_ROLE_QUALIFICATION, MANAGE_ROLE_HOLDERS, OBSERVE_ROLE_HOLDERS)
    fun isResetPasswordTokenActive_noPermission_throwsException() {
        withSupervisionRoleHeld {
            assertThrows(SecurityException::class.java) {
                devicePolicyManager.isResetPasswordTokenActive(null)
            }
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#clearResetPasswordToken"])
    @EnsureHasPermission(BYPASS_ROLE_QUALIFICATION, MANAGE_ROLE_HOLDERS, OBSERVE_ROLE_HOLDERS)
    fun clearResetPasswordToken_noPermission_throwsException() {
        withSupervisionRoleHeld {
            assertThrows(SecurityException::class.java) {
                devicePolicyManager.clearResetPasswordToken(null)
            }
        }
    }

    private fun getKeyguardManagerForUser(user: UserReference): KeyguardManager {
        val userContext: Context = TestApis.context().androidContextAsUser(user)
        return userContext.getSystemService(KeyguardManager::class.java)
    }

    private fun withTestAppForUser(action: (user: UserReference, app: TestAppInstance) -> Unit) {
        TestApis.users().createUser().forTesting(true).createAndStart().use { user ->
            try {
                TestAppProvider().any().install(user).use { app ->
                    callWithShellPermissionIdentity(MANAGE_ROLE_HOLDERS) { action(user, app) }
                }
            } finally {
                user.remove()
            }
        }
    }

    companion object {
        val TOKEN: ByteArray = "abcdefghijklmnopqrstuvwxyz0123456789".toByteArray()
        val BAD_TOKEN: ByteArray = "abcdefghijklmnopqrstuvwxyz012345678*".toByteArray()
        val VALID_PIN: String = "1234"
    }
}
