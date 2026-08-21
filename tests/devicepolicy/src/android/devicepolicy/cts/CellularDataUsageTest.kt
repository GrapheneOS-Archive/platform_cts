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
import android.app.admin.PolicyIdentifier
import android.app.admin.flags.Flags
import android.app.admin.policy.DeviceConnectivityManagement.MobileNetworks
import android.telephony.TelephonyManager
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.Postsubmit
import com.android.bedstead.nene.TestApis
import com.android.bedstead.nene.utils.Poll
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.Test
import org.junit.ClassRule
import org.junit.Rule
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(
    Flags.FLAG_POLICY_STREAMLINING,
    Flags.FLAG_POLICY_STREAMLINING_CELLULAR_DATA_USAGE,
)
class CellularDataUsageTest {

    private val policyIdentifier = MobileNetworks.CELLULAR_DATA_USAGE
    private val telephonyManager =
        TestApis.context().instrumentedContext().getSystemService(TelephonyManager::class.java)

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [CellularDataUsagePolicyScopeDevice::class], singleTestOnly = true)
    fun scopeDevice_setPolicy_disabled_shouldDisableCellularData() {
        if (telephonyManager == null || !telephonyManager.isDataCapable) {
            return
        }

        try {
            dpm()
                .setPolicy_integer(
                    policyIdentifier,
                    POLICY_SCOPE_DEVICE,
                    MobileNetworks.CELLULAR_DATA_USAGE_DISABLED,
                )

            Poll.forValue("isDataEnabledForReason DATA_ENABLED_REASON_DEVICE_POLICY") {
                    TestApis.permissions()
                        .withPermission(android.Manifest.permission.READ_PHONE_STATE)
                        .use {
                            telephonyManager.isDataEnabledForReason(
                                TelephonyManager.DATA_ENABLED_REASON_DEVICE_POLICY
                            )
                        }
                }
                .errorOnFail()
                .toBeEqualTo(false)

            TestApis.permissions()
                .withPermission(android.Manifest.permission.READ_PHONE_STATE)
                .use { assertThat(telephonyManager.isDataConnectionAllowed()).isFalse() }
        } finally {
            resetPolicy(policyIdentifier, POLICY_SCOPE_DEVICE)
        }
    }

    @Test
    @ApiTest(apis = ["android.app.admin.DevicePolicyManager#setPolicy"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [CellularDataUsagePolicyScopeDevice::class], singleTestOnly = true)
    fun scopeDevice_setPolicy_userChoice_dataEnabledForDevicePolicyReason() {
        if (telephonyManager == null || !telephonyManager.isDataCapable) {
            return
        }

        try {
            dpm()
                .setPolicy_integer(
                    policyIdentifier,
                    POLICY_SCOPE_DEVICE,
                    MobileNetworks.CELLULAR_DATA_USAGE_USER_CHOICE,
                )

            Poll.forValue("isDataEnabledForReason DATA_ENABLED_REASON_DEVICE_POLICY") {
                    TestApis.permissions()
                        .withPermission(android.Manifest.permission.READ_PHONE_STATE)
                        .use {
                            telephonyManager.isDataEnabledForReason(
                                TelephonyManager.DATA_ENABLED_REASON_DEVICE_POLICY
                            )
                        }
                }
                .errorOnFail()
                .toBeEqualTo(true)
        } finally {
            resetPolicy(policyIdentifier, POLICY_SCOPE_DEVICE)
        }
    }

    companion object {
        @Rule @ClassRule @JvmField val deviceState: DeviceState = DeviceState()
    }

    private fun dpm() = deviceState.dpc().devicePolicyManager()

    private fun resetPolicy(policy: PolicyIdentifier<Int>, scope: Int) {
        dpm().setPolicy_integer(policy, scope, null)
    }
}
