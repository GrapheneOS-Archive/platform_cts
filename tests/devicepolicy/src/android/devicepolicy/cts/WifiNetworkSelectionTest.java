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

import static android.app.admin.policy.DeviceConnectivityManagement.Wifi.WIFI_NETWORK_SELECTION;
import static android.app.admin.policy.DeviceConnectivityManagement.Wifi.WIFI_NETWORK_SELECTION_MANAGED_ONLY;
import static android.app.admin.policy.DeviceConnectivityManagement.Wifi.WIFI_NETWORK_SELECTION_MANAGED_WHEN_AVAILABLE;
import static android.app.admin.policy.DeviceConnectivityManagement.Wifi.WIFI_NETWORK_SELECTION_NO_RESTRICTION;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.dpc;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assume.assumeTrue;

import android.app.admin.DevicePolicyManager;
import android.app.admin.RemoteDevicePolicyManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiNetworkSpecifier;

import com.android.bedstead.enterprise.annotations.PolicyAppliesTest;
import com.android.bedstead.enterprise.annotations.UsesEnterprisePolicies;
import com.android.bedstead.flags.annotations.RequireFlagsEnabled;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.IntTestParameter;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.ApiTest;

import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(BedsteadJUnit4.class)
@RequireFlagsEnabled({
    "android.app.admin.flags.policy_streamlining",
    "android.app.admin.flags.policy_streamlining_wifi_network_selection",
    "com.android.wifi.flags.managed_wifi_for_mum"
})
@EnsureHasPermission("android.permission.NETWORK_SETTINGS")
@UsesEnterprisePolicies(scopeDevice = WifiNetworkSelectionPolicyScopeDevice.class)
public final class WifiNetworkSelectionTest {

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private RemoteDevicePolicyManager mDevicePolicyManager;
    private WifiManager mWifiManager;
    private ConnectivityManager mConnectivityManager;

    private static final int MANAGED_ONLY = WIFI_NETWORK_SELECTION_MANAGED_ONLY;
    private static final int WHEN_AVAILABLE = WIFI_NETWORK_SELECTION_MANAGED_WHEN_AVAILABLE;

    private int mNetId = -1;
    private boolean mIsManagedNetwork = false;

    @Before
    public void setUp() {
        mDevicePolicyManager = dpc(sDeviceState).devicePolicyManager();
        mWifiManager = TestApis.context().instrumentedContext().getSystemService(WifiManager.class);
        mConnectivityManager =
                TestApis.context()
                        .instrumentedContext()
                        .getSystemService(ConnectivityManager.class);
        mNetId = -1;
        mIsManagedNetwork = false;

        // TODO(b/410797147): Remove this assume when DC supported from Wi-Fi framework side.
        assumeTrue(
                "Test only runs on DO and COPE (DPC-based)",
                mDevicePolicyManager.isDeviceOwnerApp(dpc(sDeviceState).packageName())
                        || mDevicePolicyManager.isProfileOwnerApp(dpc(sDeviceState).packageName()));
    }

    @After
    public void tearDown() {
        if (mNetId != -1) {
            if (mIsManagedNetwork) {
                try {
                    dpc(sDeviceState).wifiManager().removeNetwork(mNetId);
                } catch (Exception e) {
                    // Ignore cleanup failures
                }
            } else {
                try {
                    mWifiManager.removeNetwork(mNetId);
                } catch (Exception e) {
                    // Ignore cleanup failures
                }
            }
        }
        try {
            mDevicePolicyManager.setPolicy_integer(
                    WIFI_NETWORK_SELECTION,
                    DevicePolicyManager.POLICY_SCOPE_DEVICE,
                    null);
        } catch (Exception e) {
            // Ignore cleanup failures
        }
    }

    /** Tests that a device policy restricted user cannot connect to an unmanaged network. */
    @ApiTest(apis = {"android.app.admin.DevicePolicyManager#setPolicy"})
    @PolicyAppliesTest(policy = WifiNetworkSelectionPolicyScopeDevice.class)
    @Postsubmit(reason = "new test")
    public void wifiNetworkSelection_restricted_canNotConnectToUnmanagedNetwork(
            @IntTestParameter({MANAGED_ONLY, WHEN_AVAILABLE}) int policy) throws Exception {
        mDevicePolicyManager.setPolicy_integer(
                WIFI_NETWORK_SELECTION, DevicePolicyManager.POLICY_SCOPE_DEVICE, policy);

        // Add an unmanaged network configuration
        int netId = addWifiConfiguration("UnmanagedWifiNet", /* isManaged= */ false);
        assertThat(netId).isNotEqualTo(-1);

        // Verify connection is blocked by the policy
        BlockingActionListener listener = new BlockingActionListener();
        mWifiManager.connect(netId, listener);
        assertThat(listener.await()).isTrue();

        assertThat(listener.isSuccess()).isFalse();
        assertThat(listener.isFailure()).isTrue();
        assertThat(listener.getFailureReason())
                .isEqualTo(WifiManager.ActionListener.FAILURE_INTERNAL_ERROR);
    }

    /** Tests that a device policy restricted user can connect to a managed network. */
    @ApiTest(apis = {"android.app.admin.DevicePolicyManager#setPolicy"})
    @PolicyAppliesTest(policy = WifiNetworkSelectionPolicyScopeDevice.class)
    @Postsubmit(reason = "new test")
    public void wifiNetworkSelection_restricted_canConnectToManagedNetwork(
            @IntTestParameter({MANAGED_ONLY, WHEN_AVAILABLE}) int policy) throws Exception {
        mDevicePolicyManager.setPolicy_integer(
                WIFI_NETWORK_SELECTION, DevicePolicyManager.POLICY_SCOPE_DEVICE, policy);

        // Add a managed network configuration via DPC
        int netId = addWifiConfiguration("ManagedWifiNet", /* isManaged= */ true);
        assertThat(netId).isNotEqualTo(-1);

        // Verify we can connect to this managed network
        BlockingActionListener listener = new BlockingActionListener();
        mWifiManager.connect(netId, listener);
        assertThat(listener.await()).isTrue();
        assertThat(listener.isSuccess()).isTrue();
    }

    /** Tests that a device policy restricted user cannot request an unmanaged network specifier. */
    @ApiTest(apis = {"android.app.admin.DevicePolicyManager#setPolicy"})
    @PolicyAppliesTest(policy = WifiNetworkSelectionPolicyScopeDevice.class)
    @Postsubmit(reason = "new test")
    public void wifiNetworkSelection_restricted_cannotRequestUnmanagedNetwork(
            @IntTestParameter({MANAGED_ONLY, WHEN_AVAILABLE}) int policy) throws Exception {
        mDevicePolicyManager.setPolicy_integer(
                WIFI_NETWORK_SELECTION, DevicePolicyManager.POLICY_SCOPE_DEVICE, policy);

        NetworkRequest request =
                buildWifiNetworkRequest("UnmanagedWifiNetSpecifier");

        BlockingNetworkCallback callback = new BlockingNetworkCallback();

        try {
            mConnectivityManager.requestNetwork(request, callback);

            callback.await();
            assertThat(callback.isUnavailableCalled()).isTrue();
        } finally {
            mConnectivityManager.unregisterNetworkCallback(callback);
        }
    }

    private int addWifiConfiguration(String ssid, boolean isManaged) {
        WifiConfiguration config = new WifiConfiguration();
        config.SSID = "\"" + ssid + "\"";
        config.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);

        mIsManagedNetwork = isManaged;
        if (isManaged) {
            mNetId = dpc(sDeviceState).wifiManager().addNetwork(config);
        } else {
            mNetId = mWifiManager.addNetwork(config);
        }
        return mNetId;
    }

    private NetworkRequest buildWifiNetworkRequest(String ssid) {
        WifiNetworkSpecifier specifier = new WifiNetworkSpecifier.Builder().setSsid(ssid).build();
        return new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifier)
                .build();
    }

    private static class BlockingNetworkCallback extends ConnectivityManager.NetworkCallback {
        private final CountDownLatch mLatch = new CountDownLatch(1);
        private boolean mIsUnavailableCalled = false;

        @Override
        public void onUnavailable() {
            mIsUnavailableCalled = true;
            mLatch.countDown();
        }

        boolean await() throws InterruptedException {
            return mLatch.await(2, TimeUnit.SECONDS);
        }

        boolean isUnavailableCalled() {
            return mIsUnavailableCalled;
        }
    }

    private static class BlockingActionListener implements WifiManager.ActionListener {
        private final CountDownLatch mLatch = new CountDownLatch(1);
        private boolean mSuccess = false;
        private boolean mFailure = false;
        private Integer mFailureReason = null;

        @Override
        public void onSuccess() {
            mSuccess = true;
            mLatch.countDown();
        }

        @Override
        public void onFailure(int reason) {
            mFailure = true;
            mFailureReason = reason;
            mLatch.countDown();
        }

        boolean await() throws InterruptedException {
            return mLatch.await(5, TimeUnit.SECONDS);
        }

        boolean isSuccess() {
            return mSuccess;
        }

        boolean isFailure() {
            return mFailure;
        }

        Integer getFailureReason() {
            return mFailureReason;
        }
    }
}
