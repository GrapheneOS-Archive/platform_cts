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
import static android.app.admin.policy.DataLeakPrevention.UNIVERSAL_CLIPBOARD;
import static android.app.admin.policy.DataLeakPrevention.UNIVERSAL_CLIPBOARD_ALLOWED;
import static android.app.admin.policy.DataLeakPrevention.UNIVERSAL_CLIPBOARD_DISALLOWED;
import static android.app.admin.policy.DateTime.AUTO_TIME;
import static android.app.admin.policy.DateTime.AUTO_TIME_DISABLED;
import static android.app.admin.policy.DateTime.AUTO_TIME_ENABLED;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;

import static com.google.common.truth.Truth.assertThat;

import android.app.admin.ResolvedDeviceWidePolicyCallback;
import android.app.admin.ResolvedPerUserPolicyCallback;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import com.android.bedstead.enterprise.annotations.EnsureHasDeviceOwner;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.nene.TestApis;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(BedsteadJUnit4.class)
public final class PolicySubscriptionStreamingTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedDeviceWidePolicyCallback_doesNotNotifyInitialValue() throws Exception {
        var dpcDpm = dpc(sDeviceState).devicePolicyManager();
        AtomicInteger callbackInvocations = new AtomicInteger(0);

        ResolvedDeviceWidePolicyCallback<Integer> callback =
                (id, newValue, oldValue) -> callbackInvocations.incrementAndGet();

        dpcDpm.addResolvedDeviceWidePolicyCallback_integer(
                AUTO_TIME, TestApis.context().instrumentedContext().getMainExecutor(), callback);

        flushCallbacksUsingPerUserPolicy();
        assertThat(callbackInvocations.get()).isEqualTo(0);
    }

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedDeviceWidePolicyCallback_sameValueAsBefore_doesNotInvokeCallback()
            throws Exception {
        var dpcDpm = dpc(sDeviceState).devicePolicyManager();
        AtomicInteger callbackInvocations = new AtomicInteger(0);

        try {
            // Set initial value before adding callback so it is considered the "old value" when the
            // same value is set again and the callback evaluates whether it changed.
            dpcDpm.setPolicy_integer(AUTO_TIME, POLICY_SCOPE_DEVICE, AUTO_TIME_ENABLED);
            dpcDpm.addResolvedDeviceWidePolicyCallback_integer(
                    AUTO_TIME,
                    TestApis.context().instrumentedContext().getMainExecutor(),
                    (id, newValue, oldValue) -> callbackInvocations.incrementAndGet());

            // Trigger change
            dpcDpm.setPolicy_integer(AUTO_TIME, POLICY_SCOPE_DEVICE, AUTO_TIME_ENABLED);

            flushCallbacksUsingPerUserPolicy();
            assertThat(callbackInvocations.get()).isEqualTo(0);
        } finally {
            dpcDpm.setPolicy_integer(AUTO_TIME, POLICY_SCOPE_DEVICE, null);
        }
    }

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedDeviceWidePolicyCallback_notifiesOnChanges() throws Exception {
        var dpcDpm = dpc(sDeviceState).devicePolicyManager();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Integer> receivedNewValue = new AtomicReference<>();
        AtomicReference<Integer> receivedOldValue = new AtomicReference<>();

        ResolvedDeviceWidePolicyCallback<Integer> callback =
                (id, newValue, oldValue) -> {
                    receivedNewValue.set(newValue);
                    receivedOldValue.set(oldValue);
                    latch.countDown();
                };

        try {
            // Set initial value before adding callback so we trigger a state change (and not just
            // establishing the initial value).
            dpcDpm.setPolicy_integer(AUTO_TIME, POLICY_SCOPE_DEVICE, AUTO_TIME_DISABLED);
            dpcDpm.addResolvedDeviceWidePolicyCallback_integer(
                    AUTO_TIME,
                    TestApis.context().instrumentedContext().getMainExecutor(),
                    callback);

            // Trigger change
            dpcDpm.setPolicy_integer(AUTO_TIME, POLICY_SCOPE_DEVICE, AUTO_TIME_ENABLED);

            // Wait for update callback
            assertThat(latch.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(receivedNewValue.get()).isEqualTo(AUTO_TIME_ENABLED);
            assertThat(receivedOldValue.get()).isEqualTo(AUTO_TIME_DISABLED);
        } finally {
            dpcDpm.setPolicy_integer(AUTO_TIME, POLICY_SCOPE_DEVICE, null);
        }
    }

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedPerUserPolicyCallback_doesNotNotifyInitialValue() throws Exception {
        var dpcDpm = dpc(sDeviceState).devicePolicyManager();
        AtomicInteger callbackInvocations = new AtomicInteger(0);

        ResolvedPerUserPolicyCallback<Integer> callback =
                (id, user, newValue, oldValue) -> callbackInvocations.incrementAndGet();

        dpcDpm.addResolvedPerUserPolicyCallback_integer(
                UNIVERSAL_CLIPBOARD,
                TestApis.context().instrumentedContext().getMainExecutor(),
                callback);

        flushCallbacksUsingDeviceWidePolicy();
        assertThat(callbackInvocations.get()).isEqualTo(0);
    }

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedPerUserPolicyCallback_sameValueAsBefore_doesNotInvokeCallback()
            throws Exception {
        var dpcDpm = dpc(sDeviceState).devicePolicyManager();
        AtomicInteger callbackInvocations = new AtomicInteger(0);

        try {
            // Set initial value before adding callback so it is considered the "old value" when the
            // same value is set again and the callback evaluates whether it changed.
            dpcDpm.setPolicy_integer(
                    UNIVERSAL_CLIPBOARD, POLICY_SCOPE_USER, UNIVERSAL_CLIPBOARD_ALLOWED);
            dpcDpm.addResolvedPerUserPolicyCallback_integer(
                    UNIVERSAL_CLIPBOARD,
                    TestApis.context().instrumentedContext().getMainExecutor(),
                    (id, user, newValue, oldValue) -> callbackInvocations.incrementAndGet());

            // Trigger change
            dpcDpm.setPolicy_integer(
                    UNIVERSAL_CLIPBOARD, POLICY_SCOPE_USER, UNIVERSAL_CLIPBOARD_ALLOWED);

            flushCallbacksUsingDeviceWidePolicy();
            assertThat(callbackInvocations.get()).isEqualTo(0);
        } finally {
            dpcDpm.setPolicy_integer(UNIVERSAL_CLIPBOARD, POLICY_SCOPE_USER, null);
        }
    }

    @Test
    @EnsureHasDeviceOwner(isPrimary = true)
    @RequiresFlagsEnabled(android.app.admin.flags.Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS)
    public void addResolvedPerUserPolicyCallback_notifiesOnChanges() throws Exception {
        var dpcDpm = dpc(sDeviceState).devicePolicyManager();
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Integer> receivedNewValue = new AtomicReference<>();
        AtomicReference<Integer> receivedOldValue = new AtomicReference<>();

        ResolvedPerUserPolicyCallback<Integer> callback =
                (id, user, newValue, oldValue) -> {
                    receivedNewValue.set(newValue);
                    receivedOldValue.set(oldValue);
                    latch.countDown();
                };

        try {
            // Set initial value before adding callback so we trigger a state change (and not just
            // establishing the initial value).
            dpcDpm.setPolicy_integer(
                    UNIVERSAL_CLIPBOARD, POLICY_SCOPE_USER, UNIVERSAL_CLIPBOARD_ALLOWED);
            dpcDpm.addResolvedPerUserPolicyCallback_integer(
                    UNIVERSAL_CLIPBOARD,
                    TestApis.context().instrumentedContext().getMainExecutor(),
                    callback);

            // Trigger change
            dpcDpm.setPolicy_integer(
                    UNIVERSAL_CLIPBOARD, POLICY_SCOPE_USER, UNIVERSAL_CLIPBOARD_DISALLOWED);

            // Wait for update callback
            assertThat(latch.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(receivedNewValue.get()).isEqualTo(UNIVERSAL_CLIPBOARD_DISALLOWED);
            assertThat(receivedOldValue.get()).isEqualTo(UNIVERSAL_CLIPBOARD_ALLOWED);
        } finally {
            dpcDpm.setPolicy_integer(UNIVERSAL_CLIPBOARD, POLICY_SCOPE_USER, null);
        }
    }

    /**
     * Since we know subscriptions are handled synchronously, we can reliably wait for a new
     * callback to be invoked. Once it is, we know any earlier callbacks were evaluated and not
     * invoked. This is the fastest and most reliable way to check a callback is not invoked.
     */
    private void flushCallbacksUsingDeviceWidePolicy() throws Exception {
        var dpcDpm = dpc(sDeviceState).devicePolicyManager();
        CountDownLatch latch = new CountDownLatch(1);
        try {
            dpcDpm.addResolvedDeviceWidePolicyCallback_integer(
                    AUTO_TIME,
                    TestApis.context().instrumentedContext().getMainExecutor(),
                    (id, newValue, oldValue) -> latch.countDown());
            dpcDpm.setPolicy_integer(AUTO_TIME, POLICY_SCOPE_DEVICE, AUTO_TIME_ENABLED);
            assertThat(latch.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            dpcDpm.setPolicy_integer(AUTO_TIME, POLICY_SCOPE_DEVICE, null);
        }
    }

    /**
     * Since we know subscriptions are handled synchronously, we can reliably wait for a new
     * callback to be invoked. Once it is, we know any earlier callbacks were evaluated and not
     * invoked. This is the fastest and most reliable way to check a callback is not invoked.
     */
    private void flushCallbacksUsingPerUserPolicy() throws Exception {
        var dpcDpm = dpc(sDeviceState).devicePolicyManager();
        CountDownLatch latch = new CountDownLatch(1);
        try {
            dpcDpm.addResolvedPerUserPolicyCallback_integer(
                    UNIVERSAL_CLIPBOARD,
                    TestApis.context().instrumentedContext().getMainExecutor(),
                    (id, user, newValue, oldValue) -> latch.countDown());
            dpcDpm.setPolicy_integer(
                    UNIVERSAL_CLIPBOARD, POLICY_SCOPE_USER, UNIVERSAL_CLIPBOARD_ALLOWED);
            assertThat(latch.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            dpcDpm.setPolicy_integer(UNIVERSAL_CLIPBOARD, POLICY_SCOPE_USER, null);
        }
    }
}
