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
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_PARENT_USER
import android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER
import android.app.admin.flags.Flags
import android.app.admin.policy.DataLeakPrevention.CONTENT_CAPTURE
import android.app.admin.policy.DataLeakPrevention.CONTENT_CAPTURE_ALLOWED
import android.app.admin.policy.DataLeakPrevention.CONTENT_CAPTURE_DISALLOWED
import android.os.UserManager
import com.android.bedstead.enterprise.annotations.CanSetPolicyTest
import com.android.bedstead.enterprise.dpc
import com.android.bedstead.enterprise.isUserRestrictionSet
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.harrier.annotations.Postsubmit
import com.android.bedstead.nene.TestApis
import com.android.compatibility.common.util.ApiTest
import com.google.common.truth.Truth.assertThat
import org.junit.ClassRule
import org.junit.Rule
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(Flags.FLAG_POLICY_STREAMLINING, Flags.FLAG_POLICY_STREAMLINING_CONTENT_CAPTURE)
class ContentCapturePolicyTest {

    private fun resetPolicy(scope: Int) {
        dpm().setPolicy_integer(CONTENT_CAPTURE, scope, null)
    }

    private fun setContentCapture_disallowed_setsRestriction(scope: Int) {
        try {
            dpm().setPolicy_integer(CONTENT_CAPTURE, scope, CONTENT_CAPTURE_DISALLOWED)

            assertThat(TestApis.isUserRestrictionSet(UserManager.DISALLOW_CONTENT_CAPTURE)).isTrue()
        } finally {
            resetPolicy(scope)
        }
    }

    private fun setContentCapture_allowed_clearsRestriction(scope: Int) {
        try {
            dpm().setPolicy_integer(CONTENT_CAPTURE, scope, CONTENT_CAPTURE_DISALLOWED)

            dpm().setPolicy_integer(CONTENT_CAPTURE, scope, CONTENT_CAPTURE_ALLOWED)

            assertThat(TestApis.isUserRestrictionSet(UserManager.DISALLOW_CONTENT_CAPTURE))
                .isFalse()
        } finally {
            resetPolicy(scope)
        }
    }

    private fun setContentCapture_cleared_clearsRestriction(scope: Int) {
        try {
            dpm().setPolicy_integer(CONTENT_CAPTURE, scope, CONTENT_CAPTURE_DISALLOWED)

            resetPolicy(scope)

            assertThat(TestApis.isUserRestrictionSet(UserManager.DISALLOW_CONTENT_CAPTURE))
                .isFalse()
        } finally {
            resetPolicy(scope)
        }
    }

    @ApiTest(apis = ["android.app.admin.policy.DataLeakPrevention#CONTENT_CAPTURE"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [ContentCapturePolicyScopeUser::class])
    fun setContentCapture_disallowed_setsRestriction_scopeUser() {
        setContentCapture_disallowed_setsRestriction(POLICY_SCOPE_USER)
    }

    @ApiTest(apis = ["android.app.admin.policy.DataLeakPrevention#CONTENT_CAPTURE"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [ContentCapturePolicyScopeUser::class])
    fun setContentCapture_allowed_clearsRestriction_scopeUser() {
        setContentCapture_allowed_clearsRestriction(POLICY_SCOPE_USER)
    }

    @ApiTest(apis = ["android.app.admin.policy.DataLeakPrevention#CONTENT_CAPTURE"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [ContentCapturePolicyScopeUser::class])
    fun setContentCapture_cleared_clearsRestriction_scopeUser() {
        setContentCapture_cleared_clearsRestriction(POLICY_SCOPE_USER)
    }

    @ApiTest(apis = ["android.app.admin.policy.DataLeakPrevention#CONTENT_CAPTURE"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [ContentCapturePolicyScopeDevice::class])
    fun setContentCapture_disallowed_setsRestriction_scopeDevice() {
        setContentCapture_disallowed_setsRestriction(POLICY_SCOPE_DEVICE)
    }

    @ApiTest(apis = ["android.app.admin.policy.DataLeakPrevention#CONTENT_CAPTURE"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [ContentCapturePolicyScopeDevice::class])
    fun setContentCapture_allowed_clearsRestriction_scopeDevice() {
        setContentCapture_allowed_clearsRestriction(POLICY_SCOPE_DEVICE)
    }

    @ApiTest(apis = ["android.app.admin.policy.DataLeakPrevention#CONTENT_CAPTURE"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [ContentCapturePolicyScopeDevice::class])
    fun setContentCapture_cleared_clearsRestriction_scopeDevice() {
        setContentCapture_cleared_clearsRestriction(POLICY_SCOPE_DEVICE)
    }

    @ApiTest(apis = ["android.app.admin.policy.DataLeakPrevention#CONTENT_CAPTURE"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [ContentCapturePolicyScopeParentUser::class])
    fun setContentCapture_disallowed_setsRestriction_scopeParentUser() {
        setContentCapture_disallowed_setsRestriction(POLICY_SCOPE_PARENT_USER)
    }

    @ApiTest(apis = ["android.app.admin.policy.DataLeakPrevention#CONTENT_CAPTURE"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [ContentCapturePolicyScopeParentUser::class])
    fun setContentCapture_allowed_clearsRestriction_scopeParentUser() {
        setContentCapture_allowed_clearsRestriction(POLICY_SCOPE_PARENT_USER)
    }

    @ApiTest(apis = ["android.app.admin.policy.DataLeakPrevention#CONTENT_CAPTURE"])
    @Postsubmit(reason = "new test")
    @CanSetPolicyTest(policy = [ContentCapturePolicyScopeParentUser::class])
    fun setContentCapture_cleared_clearsRestriction_scopeParentUser() {
        setContentCapture_cleared_clearsRestriction(POLICY_SCOPE_PARENT_USER)
    }

    companion object {
        @Rule @JvmField @ClassRule val deviceState = DeviceState()
    }

    private fun dpm() = deviceState.dpc().devicePolicyManager()
}
