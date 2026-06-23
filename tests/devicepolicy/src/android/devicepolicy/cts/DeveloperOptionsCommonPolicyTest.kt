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

import android.app.admin.flags.Flags
import android.app.admin.policy.AdvancedSecurityOverrides
import com.android.bedstead.enterprise.annotations.EnterprisePolicy
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_DEVICE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_FINANCED_DEVICE_OWNER
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.APPLIES_GLOBALLY
import com.android.bedstead.enterprise.annotations.EnterprisePolicy.Permission
import com.android.bedstead.enterprise.annotations.UsesEnterprisePolicies
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.compatibility.common.util.ApiTest
import org.junit.ClassRule
import org.junit.Rule
import org.junit.runner.RunWith

// Policy definition that runs with POLICY_SCOPE_USER.
@EnterprisePolicy(dpc = [], permissions = []) public final class DeveloperOptionsPolicyScopeUser

// Policy definition that runs with POLICY_SCOPE_DEVICE.
@EnterprisePolicy(
    dpc =
        [
            APPLIED_BY_DEVICE_OWNER or APPLIES_GLOBALLY,
            APPLIED_BY_FINANCED_DEVICE_OWNER or APPLIES_GLOBALLY,
            APPLIED_BY_ORGANIZATION_OWNED_PROFILE_OWNER_PROFILE or APPLIES_GLOBALLY,
        ],
    permissions =
        [
            Permission(
                appliedWith =
                    [
                        "android.permission.MANAGE_DEVICE_POLICY_DEVELOPER_OPTIONS",
                        "android.permission.MANAGE_DEVICE_POLICY_ACROSS_USERS",
                    ],
                appliesTo = APPLIES_GLOBALLY,
            )
        ],
)
public final class DeveloperOptionsPolicyScopeDevice

// Policy definition that runs with POLICY_SCOPE_PARENT_USER.
@EnterprisePolicy(dpc = [], permissions = [])
public final class DeveloperOptionsPolicyScopeParentUser

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(
    Flags.FLAG_POLICY_STREAMLINING,
    Flags.FLAG_POLICY_STREAMLINING_DEVELOPER_OPTIONS,
)
@UsesEnterprisePolicies(
    scopeUser = DeveloperOptionsPolicyScopeUser::class,
    scopeDevice = DeveloperOptionsPolicyScopeDevice::class,
    scopeParentUser = DeveloperOptionsPolicyScopeParentUser::class,
)
@ApiTest(
    apis =
        [
            "android.app.admin.policy.AdvancedSecurityOverrides#DEVELOPER_OPTIONS",
            "android.app.admin.policy.AdvancedSecurityOverrides#DEVELOPER_OPTIONS_ALLOWED",
            "android.app.admin.policy.AdvancedSecurityOverrides#DEVELOPER_OPTIONS_DISALLOWED",
        ]
)
class DeveloperOptionsCommonPolicyTest : CommonPolicyTests<Int>() {

    override val policyIdentifier = AdvancedSecurityOverrides.DEVELOPER_OPTIONS

    // Cannot test disallowed value. Disabling developer options will stop ADB immediately, the test
    // will fail with DeviceRuntimeException. And the device will become unreachable and block later
    // tests.
    override val validValues = listOf(AdvancedSecurityOverrides.DEVELOPER_OPTIONS_ALLOWED)

    override val invalidValueTestCases =
        listOf(
            InvalidValueTestCase(0), // Lower than lowest value
            InvalidValueTestCase(3), // Higher than highest value
        )

    override fun getDeviceState() = deviceState

    companion object {
        @Rule @ClassRule @JvmField val deviceState = DeviceState()
    }
}
