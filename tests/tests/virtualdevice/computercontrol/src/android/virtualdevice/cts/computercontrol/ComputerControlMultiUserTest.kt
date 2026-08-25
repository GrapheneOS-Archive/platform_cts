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
import com.android.bedstead.enterprise.annotations.EnsureHasDeviceOwner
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
            return computerControlRule
                .createParamsBuilder(computerControlRule.context)
                .setTargetPackageNames(listOf(TEST_APP_PACKAGE_NAME))
                .build()
        }

    @Test
    @RequireRunOnPrimaryUser
    fun requestSession_primaryUser_succeeds() {
        computerControlRule.requestSession(params)
    }

    @Test
    @EnsureHasSecondaryUser
    @RequireRunOnSecondaryUser
    fun requestSession_secondaryUser_succeeds() {
        computerControlRule.requestSession(params)
    }

    @Test
    @RequireRunOnSystemUser
    fun requestSession_systemUser_succeeds() {
        computerControlRule.requestSession(params)
    }

    @Test
    @EnsureHasCloneProfile
    @RequireRunOnCloneProfile
    fun testRequestSession_cloneUser_succeeds() {
        assertThrows(SecurityException::class.java) { computerControlRule.requestSession(params) }
    }

    @Test
    @EnsureHasPrivateProfile
    @RequireRunOnPrivateProfile
    fun requestSession_privateUser_succeeds() {
        assertThrows(SecurityException::class.java) { computerControlRule.requestSession(params) }
    }

    @Test
    @EnsureHasWorkProfile
    @RequireRunOnWorkProfile
    fun requestSession_managedUser_notOrgOwned_throws() {
        assertThrows(SecurityException::class.java) { computerControlRule.requestSession(params) }
    }

    @Test
    @EnsureHasWorkProfile(isOrganizationOwned = true)
    @RequireRunOnWorkProfile
    @PolicyAppliesTest(policy = [SetNearbyAppStreamingPolicy::class])
    fun requestSession_managedUser_orgOwned_throws() {
        val dpm = deviceState.dpc().devicePolicyManager()
        val original = dpm.nearbyAppStreamingPolicy

        try {
            dpm.nearbyAppStreamingPolicy = DevicePolicyManager.NEARBY_STREAMING_ENABLED
            assertThrows(SecurityException::class.java) {
                computerControlRule.requestSession(params)
            }
        } finally {
            dpm.nearbyAppStreamingPolicy = original
        }
    }

    @Test
    @EnsureHasDeviceOwner
    @EnsureHasWorkProfile
    @RequireRunOnWorkProfile
    @PolicyAppliesTest(policy = [SetNearbyAppStreamingPolicy::class])
    fun requestSession_managedUser_withDeviceOwner_appStreamingDisabled_throws() {
        val dpm = deviceState.dpc().devicePolicyManager()
        val original = dpm.nearbyAppStreamingPolicy

        try {
            dpm.nearbyAppStreamingPolicy = DevicePolicyManager.NEARBY_STREAMING_DISABLED
            assertThrows(SecurityException::class.java) {
                computerControlRule.requestSession(params)
            }
        } finally {
            dpm.nearbyAppStreamingPolicy = original
        }
    }
}
