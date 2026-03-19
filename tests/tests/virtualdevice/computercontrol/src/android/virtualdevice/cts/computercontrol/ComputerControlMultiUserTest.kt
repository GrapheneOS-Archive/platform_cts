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

package android.virtualdevice.cts.computercontrol

import android.app.admin.DevicePolicyManager
import com.android.bedstead.enterprise.annotations.EnsureHasWorkProfile
import com.android.bedstead.enterprise.annotations.PolicyAppliesTest
import com.android.bedstead.enterprise.annotations.RequireRunOnWorkProfile
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.enterprise.policies.SetNearbyAppStreamingPolicy
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.multiuser.annotations.EnsureHasCloneProfile
import com.android.bedstead.multiuser.annotations.EnsureHasPrivateProfile
import com.android.bedstead.multiuser.annotations.EnsureHasSecondaryUser
import com.android.bedstead.multiuser.annotations.RequireRunOnCloneProfile
import com.android.bedstead.multiuser.annotations.RequireRunOnPrimaryUser
import com.android.bedstead.multiuser.annotations.RequireRunOnPrivateProfile
import com.android.bedstead.multiuser.annotations.RequireRunOnSecondaryUser
import com.android.bedstead.multiuser.annotations.RequireRunOnSystemUser
import com.android.extensions.computercontrol.ComputerControlSession
import org.junit.Assert.assertThrows
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
class ComputerControlMultiUserTest {
    companion object {
        private const val TEST_APP_PACKAGE_NAME = "android.computercontrol.testapp"

        @JvmField @ClassRule @Rule val deviceState = DeviceState()
    }

    @get:Rule val computerControlRule = ComputerControlRule()

    private val params: ComputerControlSession.Params
        get() {
            return ComputerControlSession.Params.Builder(computerControlRule.context)
                .setName(computerControlRule.testName)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()
        }

    @Test
    @RequireRunOnPrimaryUser
    fun testRequestSession_primaryUser_succeeds() {
        computerControlRule.requestSession(params)
    }

    @Test
    @EnsureHasSecondaryUser
    @RequireRunOnSecondaryUser
    fun testRequestSession_secondaryUser_succeeds() {
        computerControlRule.requestSession(params)
    }

    @Test
    @RequireRunOnSystemUser
    fun testRequestSession_systemUser_succeeds() {
        computerControlRule.requestSession(params)
    }

    @Test
    @EnsureHasCloneProfile
    @RequireRunOnCloneProfile
    fun testRequestSession_cloneUser_succeeds() {
        computerControlRule.requestSession(params)
    }

    @Test
    @EnsureHasPrivateProfile
    @RequireRunOnPrivateProfile
    fun testRequestSession_privateUser_succeeds() {
        computerControlRule.requestSession(params)
    }

    @Test
    @EnsureHasWorkProfile
    @RequireRunOnWorkProfile
    fun testRequestSession_managedUser_notOrgOwned_throws() {
        assertThrows(SecurityException::class.java) { computerControlRule.requestSession(params) }
    }

    @Test
    @EnsureHasWorkProfile(dpcIsPrimary = true, isOrganizationOwned = true)
    @RequireRunOnWorkProfile
    @PolicyAppliesTest(policy = [SetNearbyAppStreamingPolicy::class])
    fun testRequestSession_managedUser_orgOwned_appStreamingDisabled_throws() {
        val dpm = deviceState.dpc().devicePolicyManager()
        val original = dpm.getNearbyAppStreamingPolicy()

        try {
            dpm.setNearbyAppStreamingPolicy(DevicePolicyManager.NEARBY_STREAMING_DISABLED)
            assertThrows(SecurityException::class.java) {
                computerControlRule.requestSession(params)
            }
        } finally {
            dpm.setNearbyAppStreamingPolicy(original)
        }
    }

    @Test
    @EnsureHasWorkProfile(dpcIsPrimary = true, isOrganizationOwned = true)
    @RequireRunOnWorkProfile
    @PolicyAppliesTest(policy = [SetNearbyAppStreamingPolicy::class])
    fun testRequestSession_managedUser_orgOwned_appStreamingEnabled_succeeds() {
        val dpm = deviceState.dpc().devicePolicyManager()
        val original = dpm.getNearbyAppStreamingPolicy()

        try {
            dpm.setNearbyAppStreamingPolicy(DevicePolicyManager.NEARBY_STREAMING_ENABLED)
            computerControlRule.requestSession(params)
        } finally {
            dpm.setNearbyAppStreamingPolicy(original)
        }
    }

    @Test
    @EnsureHasWorkProfile(dpcIsPrimary = true, isOrganizationOwned = true)
    @RequireRunOnWorkProfile
    @PolicyAppliesTest(policy = [SetNearbyAppStreamingPolicy::class])
    fun testRequestSession_managedUser_orgOwned_appStreamingNotControlledByPolicy_succeeds() {
        val dpm = deviceState.dpc().devicePolicyManager()
        val original = dpm.getNearbyAppStreamingPolicy()

        try {
            dpm.setNearbyAppStreamingPolicy(
                DevicePolicyManager.NEARBY_STREAMING_NOT_CONTROLLED_BY_POLICY
            )
            computerControlRule.requestSession(params)
        } finally {
            dpm.setNearbyAppStreamingPolicy(original)
        }
    }

    @Test
    @EnsureHasWorkProfile(dpcIsPrimary = true, isOrganizationOwned = true)
    @RequireRunOnWorkProfile
    @PolicyAppliesTest(policy = [SetNearbyAppStreamingPolicy::class])
    fun testRequestSession_managedUser_orgOwned_appStreamingSameManagedAccountOnly_succeeds() {
        val dpm = deviceState.dpc().devicePolicyManager()
        val original = dpm.getNearbyAppStreamingPolicy()

        try {
            dpm.setNearbyAppStreamingPolicy(
                DevicePolicyManager.NEARBY_STREAMING_SAME_MANAGED_ACCOUNT_ONLY
            )
            computerControlRule.requestSession(params)
        } finally {
            dpm.setNearbyAppStreamingPolicy(original)
        }
    }
}
