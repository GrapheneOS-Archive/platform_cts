/*
 * Copyright (C) 2025 The Android Open Source Project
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

package android.devicepolicy.cts;

import static android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.annotation.Nullable;
import android.app.admin.DevicePolicyManager;
import android.app.admin.flags.Flags;
import android.app.admin.policy.DeviceRadioState;

import com.android.bedstead.enterprise.annotations.CanSetPolicyTest;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission;
import com.android.compatibility.common.util.ApiTest;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * CTS tests for ManagedEsimOutgoingTransfer.
 *
 * <p>Note: Full E2E policy enforcement (i.e., verifying that
 * MANAGED_ESIM_OUTGOING_TRANSFER_DISALLOWED actually blocks outgoing transfers of managed eSIMs) is
 * not tested here. Mocking the system services required for subscription management is not possible
 * in device-side CTS tests, and setting up a managed eSIM in an E2E test is too complex and prone
 * to flakiness. See b/517047688 for details.
 */
@RunWith(BedsteadJUnit4.class)
@RequireFlagsEnabled({
    Flags.FLAG_POLICY_STREAMLINING,
    Flags.FLAG_MANAGED_ESIM_OUTGOING_TRANSFER_POLICY
})
public final class ManagedEsimOutgoingTransferTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    /**
     * Tests that setting the eSIM outgoing transfer policy to ALLOWED is correctly applied and
     * retrieved.
     */
    @Test
    @CanSetPolicyTest(policy = ManagedEsimOutgoingTransferPolicyScopeDevice.class)
    @Postsubmit(reason = "new test")
    public void setAndGetManagedEsimOutgoingTransfer_allowed_returnsAllowed() {
        try {
            setManagedEsimOutgoingTransferPolicy(
                    DeviceRadioState.MANAGED_ESIM_OUTGOING_TRANSFER_ALLOWED);

            int policy = getManagedEsimOutgoingTransferPolicy();
            assertThat(policy).isEqualTo(DeviceRadioState.MANAGED_ESIM_OUTGOING_TRANSFER_ALLOWED);
        } finally {
            setManagedEsimOutgoingTransferPolicy(null);
        }
    }

    /**
     * Tests that setting the eSIM outgoing transfer policy to DISALLOWED is correctly applied and
     * retrieved.
     */
    @Test
    @CanSetPolicyTest(policy = ManagedEsimOutgoingTransferPolicyScopeDevice.class)
    @Postsubmit(reason = "new test")
    public void setAndGetManagedEsimOutgoingTransfer_disallowed_returnsDisallowed() {
        try {
            setManagedEsimOutgoingTransferPolicy(
                    DeviceRadioState.MANAGED_ESIM_OUTGOING_TRANSFER_DISALLOWED);

            int policy = getManagedEsimOutgoingTransferPolicy();
            assertThat(policy)
                    .isEqualTo(DeviceRadioState.MANAGED_ESIM_OUTGOING_TRANSFER_DISALLOWED);
        } finally {
            setManagedEsimOutgoingTransferPolicy(null);
        }
    }

    @Test
    @CanSetPolicyTest(policy = ManagedEsimOutgoingTransferPolicyScopeDevice.class)
    @Postsubmit(reason = "new test")
    public void isOutgoingEsimTransferAllowed_unknownSubscription_throwsException() {
        try {
            setManagedEsimOutgoingTransferPolicy(
                    DeviceRadioState.MANAGED_ESIM_OUTGOING_TRANSFER_DISALLOWED);

            int unknownSubId = 12345; // Arbitrary unknown subscription ID.

            assertThrows(
                    IllegalArgumentException.class,
                    () ->
                            dpc(sDeviceState)
                                    .devicePolicyManager()
                                    .isOutgoingEsimTransferAllowed(unknownSubId));
        } finally {
            setManagedEsimOutgoingTransferPolicy(null);
        }
    }

    private void setManagedEsimOutgoingTransferPolicy(@Nullable Integer policyValue) {
        dpc(sDeviceState)
                .devicePolicyManager()
                .setPolicy_integer(
                        DeviceRadioState.MANAGED_ESIM_OUTGOING_TRANSFER,
                        POLICY_SCOPE_DEVICE,
                        policyValue);
    }

    private int getManagedEsimOutgoingTransferPolicy() {
        return dpc(sDeviceState)
                .devicePolicyManager()
                .getPolicy_integer(
                        DeviceRadioState.MANAGED_ESIM_OUTGOING_TRANSFER, POLICY_SCOPE_DEVICE);
    }

    @Test
    @ApiTest(apis = {"android.app.admin.DevicePolicyManager#isOutgoingEsimTransferAllowed"})
    @EnsureDoesNotHavePermission({
        android.Manifest.permission.WRITE_EMBEDDED_SUBSCRIPTIONS,
        android.Manifest.permission.MANAGE_DEVICE_POLICY_MANAGED_SUBSCRIPTIONS
    })
    @Postsubmit(reason = "new test")
    public void isOutgoingEsimTransferAllowed_noPermission_throwsSecurityException() {
        int unknownSubId = 12345;

        assertThrows(
                SecurityException.class,
                () ->
                        TestApis.context()
                                .instrumentedContext()
                                .getSystemService(DevicePolicyManager.class)
                                .isOutgoingEsimTransferAllowed(unknownSubId));
    }
}
