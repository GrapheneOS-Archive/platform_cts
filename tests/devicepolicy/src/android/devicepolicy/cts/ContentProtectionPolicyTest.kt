/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.devicepolicy.cts

import android.app.admin.DevicePolicyManager.CONTENT_PROTECTION_DISABLED
import android.app.admin.DevicePolicyManager.CONTENT_PROTECTION_ENABLED
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER
import android.app.admin.flags.Flags as AdminFlags
import android.app.admin.policy.AdvancedSecurityOverrides.CONTENT_PROTECTION
import android.view.contentprotection.flags.Flags
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.annotations.CannotSetPolicyTest
import com.android.bedstead.enterprise.annotations.EnsureHasUserController
import com.android.bedstead.enterprise.annotations.PolicyAppliesTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.enterprise.policies.ContentProtectionPolicy
import com.android.bedstead.enterprise.userController
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.UserType.INSTRUMENTED_USER
import com.android.bedstead.harrier.annotations.Postsubmit
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeFalse
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.testng.Assert.assertThrows

/** CTS tests for content protection device policy management across DPCs, Scopes, and MUM. */
@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(Flags.FLAG_MANAGE_DEVICE_POLICY_ENABLED)
class ContentProtectionPolicyTest {

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#getContentProtectionPolicy"])
    @CanSetPolicyTest(policy = [ContentProtectionPolicy::class])
    @Postsubmit(reason = "new test")
    fun getContentProtectionPolicy_defaultValue() {
        val componentName = deviceState.dpc().componentName()
        val remoteDpm = deviceState.dpc().devicePolicyManager()

        val actualPolicy = remoteDpm.getContentProtectionPolicy(componentName)

        assertThat(actualPolicy).isEqualTo(CONTENT_PROTECTION_DISABLED)
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#getContentProtectionPolicy"])
    @CannotSetPolicyTest(policy = [ContentProtectionPolicy::class])
    @Postsubmit(reason = "new test")
    fun getContentProtectionPolicy_notAllowed_throwsException() {
        val componentName = deviceState.dpc().componentName()
        val remoteDpm = deviceState.dpc().devicePolicyManager()

        assertThrows(SecurityException::class.java) {
            remoteDpm.getContentProtectionPolicy(componentName)
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setContentProtectionPolicy",
            "android.app.admin.DevicePolicyManager#getContentProtectionPolicy",
        ],
    )
    @PolicyAppliesTest(policy = [ContentProtectionPolicy::class])
    @Postsubmit(reason = "new test")
    fun setContentProtectionPolicy_enabled_policySet() {
        val componentName = deviceState.dpc().componentName()
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        val originalPolicy = remoteDpm.getContentProtectionPolicy(componentName)

        try {
            remoteDpm.setContentProtectionPolicy(componentName, CONTENT_PROTECTION_ENABLED)

            val actualPolicy = remoteDpm.getContentProtectionPolicy(componentName)

            assertThat(actualPolicy).isEqualTo(CONTENT_PROTECTION_ENABLED)
        } finally {
            remoteDpm.setContentProtectionPolicy(componentName, originalPolicy)
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setContentProtectionPolicy",
            "android.app.admin.DevicePolicyManager#getContentProtectionPolicy",
        ],
    )
    @PolicyAppliesTest(policy = [ContentProtectionPolicy::class])
    @Postsubmit(reason = "new test")
    fun setContentProtectionPolicy_disabled_policySet() {
        val componentName = deviceState.dpc().componentName()
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        val originalPolicy = remoteDpm.getContentProtectionPolicy(componentName)

        try {
            remoteDpm.setContentProtectionPolicy(componentName, CONTENT_PROTECTION_DISABLED)

            val actualPolicy = remoteDpm.getContentProtectionPolicy(componentName)

            assertThat(actualPolicy).isEqualTo(CONTENT_PROTECTION_DISABLED)
        } finally {
            remoteDpm.setContentProtectionPolicy(componentName, originalPolicy)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setContentProtectionPolicy"])
    @CannotSetPolicyTest(policy = [ContentProtectionPolicy::class])
    @Postsubmit(reason = "new test")
    fun setContentProtectionPolicy_notAllowed_throwsException() {
        val componentName = deviceState.dpc().componentName()
        val remoteDpm = deviceState.dpc().devicePolicyManager()

        assertThrows(SecurityException::class.java) {
            remoteDpm.setContentProtectionPolicy(componentName, CONTENT_PROTECTION_ENABLED)
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setPolicy",
            "android.app.admin.DevicePolicyManager#getContentProtectionPolicy",
        ],
    )
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [ContentProtectionPolicyScopeDevice::class])
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setPolicy_deviceScope_enabled_getContentProtectionPolicyReturnsEnabled() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        val componentName = deviceState.dpc().componentName()
        try {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_DEVICE,
                CONTENT_PROTECTION_ENABLED,
            )

            assertThat(remoteDpm.getContentProtectionPolicy(componentName))
                .isEqualTo(CONTENT_PROTECTION_ENABLED)
        } finally {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_DEVICE,
                null,
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setPolicy",
            "android.app.admin.DevicePolicyManager#getContentProtectionPolicy",
        ],
    )
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [ContentProtectionPolicyScopeUser::class])
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setPolicy_userScope_enabled_getContentProtectionPolicyReturnsEnabled() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        val componentName = deviceState.dpc().componentName()
        try {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_USER,
                CONTENT_PROTECTION_ENABLED,
            )

            assertThat(remoteDpm.getContentProtectionPolicy(componentName))
                .isEqualTo(CONTENT_PROTECTION_ENABLED)
        } finally {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_USER,
                null,
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setContentProtectionPolicy",
            "android.app.admin.DevicePolicyManager#getPolicy",
        ],
    )
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [ContentProtectionPolicyScopeUser::class])
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setContentProtectionPolicy_userScope_enabled_getPolicyReturnsEnabled() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        val componentName = deviceState.dpc().componentName()
        val originalPolicy = remoteDpm.getContentProtectionPolicy(componentName)
        try {
            remoteDpm.setContentProtectionPolicy(componentName, CONTENT_PROTECTION_ENABLED)

            assertThat(remoteDpm.getPolicy_integer(CONTENT_PROTECTION, POLICY_SCOPE_USER))
                .isEqualTo(CONTENT_PROTECTION_ENABLED)
        } finally {
            remoteDpm.setContentProtectionPolicy(componentName, originalPolicy)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @CannotSetPolicyTest(
        policy = [ContentProtectionPolicyScopeUser::class],
        includeNonDeviceAdminStates = false,
    )
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setPolicy_userScope_notAllowed_throwsException() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        assertThrows(SecurityException::class.java) {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_USER,
                CONTENT_PROTECTION_ENABLED,
            )
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @CannotSetPolicyTest(
        policy = [ContentProtectionPolicyScopeDevice::class],
        includeNonDeviceAdminStates = false,
    )
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setPolicy_deviceScope_notAllowed_throwsException() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()

        // Unprivileged POs do not throw SecurityException in the backend when setting device scope.
        val packageName = deviceState.dpc().packageName()
        val isUnprivilegedPo = try {
            remoteDpm.isProfileOwnerApp(packageName) &&
                !remoteDpm.isOrganizationOwnedDeviceWithManagedProfile()
        } catch (e: SecurityException) {
            false
        }
        assumeFalse(isUnprivilegedPo)

        assertThrows(SecurityException::class.java) {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_DEVICE,
                CONTENT_PROTECTION_ENABLED,
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setPolicy",
            "android.app.admin.DevicePolicyManager#getContentProtectionPolicy",
        ],
    )
    @EnsureHasUserController
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setPolicy_userController_enabled_getContentProtectionPolicyReturnsEnabled() {
        val remoteDpm = deviceState.userController(INSTRUMENTED_USER).devicePolicyManager()
        val componentName = deviceState.userController(INSTRUMENTED_USER).componentName()
        try {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_USER,
                CONTENT_PROTECTION_ENABLED,
            )

            assertThat(remoteDpm.getContentProtectionPolicy(componentName))
                .isEqualTo(CONTENT_PROTECTION_ENABLED)
        } finally {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_USER,
                null,
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setContentProtectionPolicy",
            "android.app.admin.DevicePolicyManager#getPolicy",
        ],
    )
    @EnsureHasUserController
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setContentProtectionPolicy_userController_enabled_getPolicyReturnsEnabled() {
        val remoteDpm = deviceState.userController(INSTRUMENTED_USER).devicePolicyManager()
        val componentName = deviceState.userController(INSTRUMENTED_USER).componentName()
        val originalPolicy = remoteDpm.getContentProtectionPolicy(componentName)
        try {
            remoteDpm.setContentProtectionPolicy(componentName, CONTENT_PROTECTION_ENABLED)

            assertThat(remoteDpm.getPolicy_integer(CONTENT_PROTECTION, POLICY_SCOPE_USER))
                .isEqualTo(CONTENT_PROTECTION_ENABLED)
        } finally {
            remoteDpm.setContentProtectionPolicy(componentName, originalPolicy)
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setPolicy",
            "android.app.admin.DevicePolicyManager#getPolicy",
        ],
    )
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [ContentProtectionPolicyScopeDevice::class])
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setPolicy_deviceScope_enabled_getPolicyReturnsEnabled() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        try {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_DEVICE,
                CONTENT_PROTECTION_ENABLED,
            )

            assertThat(remoteDpm.getPolicy_integer(CONTENT_PROTECTION, POLICY_SCOPE_DEVICE))
                .isEqualTo(CONTENT_PROTECTION_ENABLED)
        } finally {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_DEVICE,
                null,
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setPolicy",
            "android.app.admin.DevicePolicyManager#getPolicy",
        ],
    )
    @Postsubmit(reason = "new test")
    @PolicyAppliesTest(policy = [ContentProtectionPolicyScopeUser::class])
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setPolicy_userScope_enabled_getPolicyReturnsEnabled() {
        val remoteDpm = deviceState.dpc().devicePolicyManager()
        try {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_USER,
                CONTENT_PROTECTION_ENABLED,
            )

            assertThat(remoteDpm.getPolicy_integer(CONTENT_PROTECTION, POLICY_SCOPE_USER))
                .isEqualTo(CONTENT_PROTECTION_ENABLED)
        } finally {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_USER,
                null,
            )
        }
    }

    @Test
    @ApiTest(
        apis = [
            "android.app.admin.DevicePolicyManager#setPolicy",
            "android.app.admin.DevicePolicyManager#getPolicy",
        ],
    )
    @EnsureHasUserController
    @Postsubmit(reason = "new test")
    @RequireFlagsEnabled(
        AdminFlags.FLAG_POLICY_STREAMLINING,
        AdminFlags.FLAG_POLICY_STREAMLINING_CONTENT_PROTECTION,
    )
    fun setPolicy_userController_enabled_getPolicyReturnsEnabled() {
        val remoteDpm = deviceState.userController(INSTRUMENTED_USER).devicePolicyManager()
        try {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_USER,
                CONTENT_PROTECTION_ENABLED,
            )

            assertThat(remoteDpm.getPolicy_integer(CONTENT_PROTECTION, POLICY_SCOPE_USER))
                .isEqualTo(CONTENT_PROTECTION_ENABLED)
        } finally {
            remoteDpm.setPolicy_integer(
                CONTENT_PROTECTION,
                POLICY_SCOPE_USER,
                null,
            )
        }
    }

    companion object {

        @Rule
        @ClassRule
        @JvmField
        val deviceState = DeviceState()
    }
}
