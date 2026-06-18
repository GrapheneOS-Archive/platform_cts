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

package android.devicepolicy.cts;

import static android.app.admin.DevicePolicyManager.POLICY_SCOPE_DEVICE;
import static android.app.admin.DevicePolicyManager.POLICY_SCOPE_USER;
import static android.app.admin.policy.DataLeakPrevention.UNIVERSAL_CLIPBOARD_ALLOWED;
import static android.app.admin.policy.DataLeakPrevention.UNIVERSAL_CLIPBOARD_DISALLOWED;
import static android.app.admin.policy.DateTime.AUTO_TIME_DISABLED;
import static android.app.admin.policy.DateTime.AUTO_TIME_ENABLED;
import static android.app.admin.policy.DateTime.AUTO_TIME_USER_CHOICE;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;

import static com.google.common.truth.Truth.assertThat;

import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import com.android.bedstead.enterprise.annotations.EnsureHasDeviceOwner;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.eventlib.EventLogs;
import com.android.eventlib.events.CustomEvent;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;

@RunWith(BedsteadJUnit4.class)
public final class PolicySubscriptionStreamingTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedDeviceWidePolicyCallback_doesNotNotifyInitialValue() {
        var dpcInstance = dpc(sDeviceState).testApp().instance(dpc(sDeviceState).user());

        EventLogs.resetLogs();

        dpcInstance.subscribeToAutoTimePolicy();

        EventLogs<CustomEvent> logs =
                CustomEvent.queryPackage(dpcInstance.packageName())
                        .whereTag()
                        .isEqualTo("PolicyInitial");

        var initialEvent = logs.poll(Duration.ofSeconds(5));
        assertThat(initialEvent).isNull();
    }

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedDeviceWidePolicyCallback_notifiesOnChanges() throws Exception {
        var dpcInstance = dpc(sDeviceState).testApp().instance(dpc(sDeviceState).user());

        try {
            EventLogs.resetLogs();

            EventLogs<CustomEvent> updateLogs =
                    CustomEvent.queryPackage(dpcInstance.packageName())
                            .whereTag()
                            .isEqualTo("PolicyUpdated")
                            .whereData()
                            .isEqualTo(AUTO_TIME_ENABLED);

            dpcInstance.setAutoTimePolicy(POLICY_SCOPE_DEVICE, AUTO_TIME_DISABLED);
            dpcInstance.subscribeToAutoTimePolicy();

            // Trigger change
            dpcInstance.setAutoTimePolicy(POLICY_SCOPE_DEVICE, AUTO_TIME_ENABLED);

            // Wait for update
            var updateEvent = updateLogs.poll(Duration.ofSeconds(30));
            assertThat(updateEvent).isNotNull();
            assertThat(updateEvent.data()).isEqualTo(AUTO_TIME_ENABLED);
        } finally {
            dpcInstance.setAutoTimePolicy(POLICY_SCOPE_DEVICE, AUTO_TIME_USER_CHOICE);
        }
    }

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedPerUserPolicyCallback_doesNotNotifyInitialValue() {
        var dpcInstance = dpc(sDeviceState).testApp().instance(dpc(sDeviceState).user());

        EventLogs.resetLogs();

        dpcInstance.subscribeToUniversalClipboardPolicy();

        EventLogs<CustomEvent> logs =
                CustomEvent.queryPackage(dpcInstance.packageName())
                        .whereTag()
                        .isEqualTo("PolicyInitial");

        var initialEvent = logs.poll(Duration.ofSeconds(5));
        assertThat(initialEvent).isNull();
    }

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedPerUserPolicyCallback_notifiesOnChanges() throws Exception {
        var dpcInstance = dpc(sDeviceState).testApp().instance(dpc(sDeviceState).user());

        try {
            EventLogs.resetLogs();

            EventLogs<CustomEvent> updateLogs =
                    CustomEvent.queryPackage(dpcInstance.packageName())
                            .whereTag()
                            .isEqualTo("PolicyUpdated")
                            .whereData()
                            .isEqualTo(UNIVERSAL_CLIPBOARD_DISALLOWED);

            dpcInstance.setUniversalClipboardPolicy(POLICY_SCOPE_USER, UNIVERSAL_CLIPBOARD_ALLOWED);
            dpcInstance.subscribeToUniversalClipboardPolicy();

            // Trigger change
            dpcInstance.setUniversalClipboardPolicy(
                    POLICY_SCOPE_USER, UNIVERSAL_CLIPBOARD_DISALLOWED);

            // Wait for update
            var updateEvent = updateLogs.poll(Duration.ofSeconds(30));
            assertThat(updateEvent).isNotNull();
            assertThat(updateEvent.data()).isEqualTo(UNIVERSAL_CLIPBOARD_DISALLOWED);
        } finally {
            dpcInstance.setUniversalClipboardPolicy(POLICY_SCOPE_USER, null);
        }
    }
}
