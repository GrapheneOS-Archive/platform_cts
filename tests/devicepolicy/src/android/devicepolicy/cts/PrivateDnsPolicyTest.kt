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
package android.devicepolicy.cts

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.os.Build
import android.os.UserManager
import android.app.admin.flags.Flags
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.annotations.RequiresFlagsDisabled
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import org.junit.ClassRule
import org.junit.Rule
import com.android.bedstead.harrier.annotations.EnsureHasNoSecondaryUser
import com.android.bedstead.multiuser.annotations.EnsureHasAdditionalUser
import com.android.bedstead.enterprise.annotations.PolicyAppliesTest
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.annotations.EnterprisePolicy
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_DEVICE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIES_GLOBALLY
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.settings.GlobalSettings
import com.android.bedstead.enterprise.policies.GlobalPrivateDnsByDeviceOwner
import com.android.bedstead.enterprise.policies.GlobalPrivateDnsByCopeProfileOwner
import com.android.bedstead.enterprise.dpc
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
class PrivateDnsPolicyTest {

    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    // *** Device Owner Tests ***
    @CanSetPolicyTest(policy = [GlobalPrivateDnsByDeviceOwner::class])
    @EnsureHasNoSecondaryUser
    fun setOpportunistic_deviceOwner_success() {
        val admin = dpc().componentName()
        dpc().devicePolicyManager().setAffiliationIds(admin,
            setOf("affiliation_id"))
        val result = dpc().devicePolicyManager()
            .setGlobalPrivateDnsModeOpportunistic(admin)
        assertThat(result).isEqualTo(DevicePolicyManager.
            PRIVATE_DNS_SET_NO_ERROR)
        assertThat(dpc().devicePolicyManager().getGlobalPrivateDnsMode(admin))
            .isEqualTo(DevicePolicyManager.PRIVATE_DNS_MODE_OPPORTUNISTIC)
        assertThat(dpc().devicePolicyManager().getGlobalPrivateDnsHost(admin))
            .isNull()
    }

    @CanSetPolicyTest(policy = [GlobalPrivateDnsByDeviceOwner::class])
    @EnsureHasAdditionalUser
    fun setOpportunistic_deviceOwner_withUnaffiliatedUser_throwsException() {
        val admin = dpc().componentName()
        assertFailsWith<SecurityException> {
            dpc().devicePolicyManager()
                .setGlobalPrivateDnsModeOpportunistic(admin)
        }
    }

    @CanSetPolicyTest(policy = [GlobalPrivateDnsByDeviceOwner::class])
    @EnsureHasNoSecondaryUser
    fun setSpecificHost_deviceOwner_success() {
        val admin = dpc().componentName()
        dpc().devicePolicyManager().setAffiliationIds(admin,
            setOf("affiliation_id"))
        val result = dpc().devicePolicyManager()
            .setGlobalPrivateDnsModeSpecifiedHost(admin, VALID_HOSTNAME)

        assertThat(result).isEqualTo(DevicePolicyManager.
            PRIVATE_DNS_SET_NO_ERROR)
        assertThat(dpc().devicePolicyManager().getGlobalPrivateDnsMode(admin))
            .isEqualTo(DevicePolicyManager.PRIVATE_DNS_MODE_PROVIDER_HOSTNAME)
        assertThat(dpc().devicePolicyManager().getGlobalPrivateDnsHost(admin))
            .isEqualTo(VALID_HOSTNAME)
    }

    // *** COPE Profile Owner Tests ***
    @PolicyAppliesTest(policy = [GlobalPrivateDnsByCopeProfileOwner::class])
    @RequiresFlagsEnabled(Flags.FLAG_GLOBAL_PRIVATE_DNS_PROFILE_OWNER)
    fun setOpportunistic_cope_success() {
        val admin = dpc().componentName()
        val result = dpc().devicePolicyManager()
            .setGlobalPrivateDnsModeOpportunistic(admin)
        assertThat(result).isEqualTo(DevicePolicyManager.
            PRIVATE_DNS_SET_NO_ERROR)
    }

    @PolicyAppliesTest(policy = [GlobalPrivateDnsByCopeProfileOwner::class])
    @RequiresFlagsEnabled(Flags.FLAG_GLOBAL_PRIVATE_DNS_PROFILE_OWNER)
    fun setSpecificHost_cope_fails() {
        val admin = dpc().componentName()
        val result = dpc().devicePolicyManager()
            .setGlobalPrivateDnsModeSpecifiedHost(admin, "dns.example.com")
        assertThat(result).isIn(listOf(
            DevicePolicyManager.PRIVATE_DNS_SET_ERROR_FAILURE_SETTING,
            DevicePolicyManager.PRIVATE_DNS_SET_ERROR_HOST_NOT_SERVING
        ))
    }

    @PolicyAppliesTest(policy = [GlobalPrivateDnsByCopeProfileOwner::class])
    @RequiresFlagsDisabled(Flags.FLAG_GLOBAL_PRIVATE_DNS_PROFILE_OWNER)
    fun getHost_cope_fails() {
        val admin = dpc().componentName()
        assertFailsWith<SecurityException> {
            dpc().devicePolicyManager().getGlobalPrivateDnsHost(admin)
        }
    }
    @PolicyAppliesTest(policy = [GlobalPrivateDnsByCopeProfileOwner::class])
    @RequiresFlagsEnabled(Flags.FLAG_GLOBAL_PRIVATE_DNS_PROFILE_OWNER)
    fun getMode_cope_opportunistic_success() {
        val admin = dpc().componentName()
        runWithGlobalDnsSettings(PRIVATE_DNS_MODE_OPPORTUNISTIC, "") {
            val mode = dpc().devicePolicyManager().getGlobalPrivateDnsMode(admin)
            assertThat(mode).isEqualTo(DevicePolicyManager.PRIVATE_DNS_MODE_OPPORTUNISTIC)
        }
    }

    @PolicyAppliesTest(policy = [GlobalPrivateDnsByCopeProfileOwner::class,
        GlobalPrivateDnsByDeviceOwner::class])
    @RequiresFlagsEnabled(Flags.FLAG_GLOBAL_PRIVATE_DNS_PROFILE_OWNER)
    fun getMode_off_success() {
        val admin = dpc().componentName()
        runWithGlobalDnsSettings(PRIVATE_DNS_MODE_OFF, "") {
            val mode = dpc().devicePolicyManager().getGlobalPrivateDnsMode(admin)
            assertThat(mode).isEqualTo(DevicePolicyManager.PRIVATE_DNS_MODE_OFF)
        }
    }

    @PolicyAppliesTest(policy = [GlobalPrivateDnsByCopeProfileOwner::class])
    @RequiresFlagsEnabled(Flags.FLAG_GLOBAL_PRIVATE_DNS_PROFILE_OWNER)
    fun getMode_cope_withSpecificHost_success() {
        val admin = dpc().componentName()
        runWithGlobalDnsSettings(PRIVATE_DNS_MODE_HOSTNAME, "dns.example.com") {
            val mode = dpc().devicePolicyManager().getGlobalPrivateDnsMode(admin)
            assertThat(mode).isEqualTo(DevicePolicyManager.PRIVATE_DNS_MODE_PROVIDER_HOSTNAME)
        }
    }

    private fun runWithGlobalDnsSettings(mode: String, host: String?, block: () -> Unit) {
        val originalMode = mGlobalSettings.getString("private_dns_mode")
        val originalHost = mGlobalSettings.getString("private_dns_specifier")
        try {
            mGlobalSettings.putString("private_dns_mode", mode)
            mGlobalSettings.putString("private_dns_specifier", host)
            block()
        } finally {
            mGlobalSettings.putString("private_dns_mode", originalMode)
            mGlobalSettings.putString("private_dns_specifier", originalHost)
        }
    }

    companion object {
        @JvmField @ClassRule @Rule
        val sDeviceState: DeviceState = DeviceState()

        private const val VALID_HOSTNAME = "dns.google"
        private val mGlobalSettings: GlobalSettings = TestApis.settings()
            .global()

        private const val PRIVATE_DNS_MODE_OFF = "off"
        private const val PRIVATE_DNS_MODE_OPPORTUNISTIC = "opportunistic"
        private const val PRIVATE_DNS_MODE_HOSTNAME = "hostname"

        // Helper to get the DPC for the current state
        private fun dpc() = sDeviceState.dpc()
    }

}
