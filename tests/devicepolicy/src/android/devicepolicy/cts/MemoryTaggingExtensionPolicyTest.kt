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

import android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE
import android.app.admin.flags.Flags as AdminFlags
import android.app.admin.policy.AdvancedSecurityOverrides.MEMORY_TAGGING_EXTENSION
import android.app.admin.policy.AdvancedSecurityOverrides.MEMORY_TAGGING_EXTENSION_DISABLED
import android.app.admin.policy.AdvancedSecurityOverrides.MEMORY_TAGGING_EXTENSION_ENABLED
import android.app.admin.policy.AdvancedSecurityOverrides.MEMORY_TAGGING_EXTENSION_USER_CHOICE
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.Postsubmit
import com.android.bedstead.nene.TestApis
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.testng.Assert.assertThrows

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(
    AdminFlags.FLAG_POLICY_STREAMLINING,
    AdminFlags.FLAG_POLICY_STREAMLINING_MEMORY_TAGGING_EXTENSION,
)
class MemoryTaggingExtensionPolicyTest {

    private fun skipIfUnsupported() {
        assumeTrue(
            TestApis.systemProperties()
                .getBoolean(
                    "ro.arm64.memtag.bootctl_device_policy_manager",
                    TestApis.systemProperties()
                        .getBoolean("ro.arm64.memtag.bootctl_settings_toggle", false),
                )
        )
    }

    private fun dpm() = deviceState.dpc().devicePolicyManager()

    @After
    fun cleanupPolicy() {
        dpm().setPolicy_integer(MEMORY_TAGGING_EXTENSION, POLICY_SCOPE_DEVICE, null)
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @CanSetPolicyTest(
        policy = [MemoryTaggingExtensionPolicyScopeDevice::class],
        singleTestOnly = true,
    )
    @Postsubmit(reason = "new test")
    fun setPolicy_enabled_setsSystemProperty() {
        skipIfUnsupported()

        dpm()
            .setPolicy_integer(
                MEMORY_TAGGING_EXTENSION,
                POLICY_SCOPE_DEVICE,
                MEMORY_TAGGING_EXTENSION_ENABLED,
            )

        assertThat(TestApis.systemProperties().get("arm64.memtag.bootctl")).isEqualTo("memtag")
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @CanSetPolicyTest(
        policy = [MemoryTaggingExtensionPolicyScopeDevice::class],
        singleTestOnly = true,
    )
    @Postsubmit(reason = "new test")
    fun setPolicy_disabled_setsSystemProperty() {
        skipIfUnsupported()
        val isDeviceOwner = dpm().isDeviceOwnerApp(deviceState.dpc().packageName())

        if (!isDeviceOwner) {
            assertThrows(SecurityException::class.java) {
                dpm()
                    .setPolicy_integer(
                        MEMORY_TAGGING_EXTENSION,
                        POLICY_SCOPE_DEVICE,
                        MEMORY_TAGGING_EXTENSION_DISABLED,
                    )
            }
            return
        }

        dpm()
            .setPolicy_integer(
                MEMORY_TAGGING_EXTENSION,
                POLICY_SCOPE_DEVICE,
                MEMORY_TAGGING_EXTENSION_DISABLED,
            )

        assertThat(TestApis.systemProperties().get("arm64.memtag.bootctl")).isEqualTo("memtag-off")
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @CanSetPolicyTest(
        policy = [MemoryTaggingExtensionPolicyScopeDevice::class],
        singleTestOnly = true,
    )
    @Postsubmit(reason = "new test")
    fun setPolicy_userChoice_setsSystemPropertyToDefault() {
        skipIfUnsupported()

        dpm()
            .setPolicy_integer(
                MEMORY_TAGGING_EXTENSION,
                POLICY_SCOPE_DEVICE,
                MEMORY_TAGGING_EXTENSION_USER_CHOICE,
            )

        assertThat(TestApis.systemProperties().get("arm64.memtag.bootctl")).isEqualTo("default")
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @CanSetPolicyTest(
        policy = [MemoryTaggingExtensionPolicyScopeDevice::class],
        singleTestOnly = true,
    )
    @Postsubmit(reason = "new test")
    fun setPolicy_null_setsSystemPropertyToDefault() {
        skipIfUnsupported()

        dpm().setPolicy_integer(MEMORY_TAGGING_EXTENSION, POLICY_SCOPE_DEVICE, null)

        assertThat(TestApis.systemProperties().get("arm64.memtag.bootctl")).isEqualTo("default")
    }

    companion object {
        @Rule @ClassRule @JvmField val deviceState = DeviceState()
    }
}
