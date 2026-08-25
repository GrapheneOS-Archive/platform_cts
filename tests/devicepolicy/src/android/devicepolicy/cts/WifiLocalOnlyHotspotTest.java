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
import static android.app.admin.policy.DeviceConnectivityManagement.Wifi.WIFI_LOCAL_ONLY_HOTSPOT;
import static android.app.admin.policy.DeviceConnectivityManagement.Wifi.WIFI_LOCAL_ONLY_HOTSPOT_DISABLED;
import static android.net.wifi.WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;

import static com.google.common.truth.Truth.assertThat;

import android.Manifest;
import android.app.admin.flags.Flags;
import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.HandlerThread;

import com.android.bedstead.enterprise.annotations.PolicyAppliesTest;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.EnsureWifiEnabled;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.PollingCheck;

import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(BedsteadJUnit4.class)
public final class WifiLocalOnlyHotspotTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final Context sContext = TestApis.context().instrumentedContext();
    private static final WifiManager sWifiManager = sContext.getSystemService(WifiManager.class);
    private static final int CALLBACK_TIMEOUT_MS = 10000;

    @Test
    @PolicyAppliesTest(policy = WifiLocalOnlyHotspotPolicyScopeDevice.class)
    @Postsubmit(reason = "new test")
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setPolicy",
                "android.net.wifi.WifiManager#startLocalOnlyHotspot"
            })
    @EnsureWifiEnabled
    @EnsureHasPermission({
        Manifest.permission.NEARBY_WIFI_DEVICES,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.CHANGE_WIFI_STATE,
    })
    @RequireFlagsEnabled({
        Flags.FLAG_POLICY_STREAMLINING_WIFI_LOCAL_ONLY_HOTSPOT,
        Flags.FLAG_POLICY_STREAMLINING_SUBSCRIPTIONS,
    })
    public void startLocalOnlyHotspot_disallowedByPolicy_failsWithError() throws Exception {
        Integer originalPolicy =
                dpc(sDeviceState)
                        .devicePolicyManager()
                        .getPolicy_integer(WIFI_LOCAL_ONLY_HOTSPOT, POLICY_SCOPE_DEVICE);

        try {
            // 1. Set policy to DISALLOWED
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setPolicy_integer(
                            WIFI_LOCAL_ONLY_HOTSPOT,
                            POLICY_SCOPE_DEVICE,
                            WIFI_LOCAL_ONLY_HOTSPOT_DISABLED);

            PollingCheck.waitFor(
                    5000,
                    () ->
                            Integer.valueOf(WIFI_LOCAL_ONLY_HOTSPOT_DISABLED)
                                    .equals(
                                            dpc(sDeviceState)
                                                    .devicePolicyManager()
                                                    .getPolicy_integer(
                                                            WIFI_LOCAL_ONLY_HOTSPOT,
                                                            POLICY_SCOPE_DEVICE)));

            AtomicInteger failureReason = new AtomicInteger(-1);
            AtomicReference<WifiManager.LocalOnlyHotspotReservation> reservationRef =
                    new AtomicReference<>(null);

            HandlerThread handlerThread = new HandlerThread("LohsCallbackThread");
            handlerThread.start();
            Handler handler = new Handler(handlerThread.getLooper());

            try {
                CountDownLatch latch = new CountDownLatch(1);

                sWifiManager.startLocalOnlyHotspot(
                        new WifiManager.LocalOnlyHotspotCallback() {
                            @Override
                            public void onStarted(WifiManager.LocalOnlyHotspotReservation r) {
                                reservationRef.set(r);
                                latch.countDown();
                            }

                            @Override
                            public void onStopped() {
                                latch.countDown();
                            }

                            @Override
                            public void onFailed(int reason) {
                                failureReason.set(reason);
                                latch.countDown();
                            }
                        },
                        handler);

                assertThat(latch.await(CALLBACK_TIMEOUT_MS, TimeUnit.MILLISECONDS)).isTrue();
                assertThat(failureReason.get()).isEqualTo(ERROR_TETHERING_DISALLOWED);
            } finally {
                WifiManager.LocalOnlyHotspotReservation reservation =
                        reservationRef.getAndSet(null);
                if (reservation != null) {
                    reservation.close();
                }
                handlerThread.quitSafely();
            }
        } finally {
            // Cleanup: Restore original policy
            dpc(sDeviceState)
                    .devicePolicyManager()
                    .setPolicy_integer(
                            WIFI_LOCAL_ONLY_HOTSPOT, POLICY_SCOPE_DEVICE, originalPolicy);
        }
    }
}
