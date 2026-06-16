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

package android.net.wifi.p2p.cts;

import static android.Manifest.permission.LOG_COMPAT_CHANGE;
import static android.Manifest.permission.READ_COMPAT_CHANGE_CONFIG;
import static android.app.compat.CompatChanges.isChangeEnabled;
import static android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET;
import static android.net.NetworkCapabilities.NET_CAPABILITY_LOCAL_NETWORK;
import static android.net.NetworkCapabilities.TRANSPORT_WIFI;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;
import static com.android.testutils.TestableNetworkCallback.Event.LINK_PROPERTIES_CHANGED;
import static com.android.testutils.TestableNetworkCallback.Event.NETWORK_CAPS_UPDATED;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.net.NetworkRequest;
import android.net.wifi.WifiManager;
import android.net.wifi.cts.WifiFeature;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pGroup;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;
import android.os.Looper;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;
import com.android.net.module.util.TestableCallback;
import com.android.testutils.AutoReleaseNetworkCallbackRule;
import com.android.testutils.TestableNetworkCallback;
import com.android.testutils.TestableNetworkCallback.Event.CapabilitiesChanged;
import com.android.testutils.TestableNetworkCallback.Event.LinkPropertiesChanged;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.net.Inet4Address;
import java.net.InetAddress;

@SmallTest
@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.CINNAMON_BUN)
// To manually enable this flag for testing, run:
// adb shell cmd device_config put com_android_tethering tethering_and_p2p_go_local_agent true
@RequiresFlagsEnabled(
        com.android.tethering.mainline.beta.Flags.FLAG_TETHERING_AND_P2P_GO_LOCAL_AGENT)
@ApiTest(apis = {"android.net.wifi.p2p.WifiP2pManager#setGroupExternalGateway"})
public class WifiP2pExternalGatewayTest {

    private static final long NETWORK_CALLBACK_TIMEOUT_MS = 30_000L;
    private static final long ACTION_LISTENER_TIMEOUT_MS = 5_000L;

    // Copied from
    // android.net.connectivity.ConnectivityCompatChanges.ENABLE_MATCH_NON_THREAD_LOCAL_NETWORKS
    private static final long ENABLE_MATCH_NON_THREAD_LOCAL_NETWORKS = 349487600L;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final AutoReleaseNetworkCallbackRule mNetworkCallbackRule =
            new AutoReleaseNetworkCallbackRule();

    private Context mContext;
    private WifiP2pManager mWifiP2pManager;
    private WifiP2pManager.Channel mWifiP2pChannel;
    private final TestActionListener mActionListener = new TestActionListener();

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        assumeTrue(WifiFeature.isWifiSupported(mContext));

        final WifiManager wifiManager = mContext.getSystemService(WifiManager.class);
        assumeTrue(wifiManager != null);
        if (!wifiManager.isWifiEnabled()) {
            SystemUtil.runShellCommand("cmd wifi set-wifi-enabled enabled");
            PollingCheck.check("Wifi not enabled", 10000, () -> wifiManager.isWifiEnabled());
        }

        mWifiP2pManager = mContext.getSystemService(WifiP2pManager.class);
        assumeTrue(mWifiP2pManager != null);
        mWifiP2pChannel = mWifiP2pManager.initialize(mContext, Looper.getMainLooper(), null);
        assertNotNull(mWifiP2pChannel);
    }

    @After
    public void tearDown() {
        if (mWifiP2pManager != null && mWifiP2pChannel != null) {
            mWifiP2pChannel.close();
        }
    }

    private static class TestActionListener extends TestableCallback<Object>
            implements WifiP2pManager.ActionListener {

        @Override
        public void onSuccess() {
            getHistory().add(true);
        }

        @Override
        public void onFailure(final int reason) {
            getHistory().add(Integer.valueOf(reason));
        }

        void expectSuccess() {
            final Object result = getHistory().poll(ACTION_LISTENER_TIMEOUT_MS, c -> true);
            assertNotNull("Expected callback from service", result);
            assertEquals(true, result);
        }

        void expectFailure(final int expectedReason) {
            final Object result = getHistory().poll(ACTION_LISTENER_TIMEOUT_MS, c -> true);
            assertNotNull("Expected callback from service", result);
            assertEquals(Integer.valueOf(expectedReason), result);
        }
    }

    private static class TestWifiP2pListener extends TestableCallback<WifiP2pGroup>
            implements WifiP2pManager.WifiP2pListener {

        @Override
        public void onGroupCreated(final WifiP2pInfo p2pInfo, final WifiP2pGroup group) {
            getHistory().add(group);
        }

        void expectGroupCreated() {
            final WifiP2pGroup result = getHistory().poll(ACTION_LISTENER_TIMEOUT_MS, c -> true);
            assertNotNull("Expected onGroupCreated from service", result);
        }
    }

    private void verifySetExternalGatewayWithPermission(
            final Inet4Address gateway, final int expectedFailureReason) throws Exception {
        runWithShellPermissionIdentity(
                () -> {
                    mWifiP2pManager.setGroupExternalGateway(
                            mWifiP2pChannel, gateway, mActionListener);
                    mActionListener.expectFailure(expectedFailureReason);
                });
    }

    private void verifySetExternalGatewayWithoutPermission(
            final Inet4Address gateway, final int expectedFailureReason) throws Exception {
        mWifiP2pManager.setGroupExternalGateway(mWifiP2pChannel, gateway, mActionListener);
        mActionListener.expectFailure(expectedFailureReason);
    }

    private void eventuallyExpectCaps(
            final TestableNetworkCallback callback, final int wantedCap, final int unwantedCap) {
        callback.eventuallyExpect(
                NETWORK_CAPS_UPDATED,
                NETWORK_CALLBACK_TIMEOUT_MS,
                entry -> {
                    final boolean hasWanted =
                            ((CapabilitiesChanged) entry).getCaps().hasCapability(wantedCap);
                    final boolean hasUnwanted =
                            ((CapabilitiesChanged) entry).getCaps().hasCapability(unwantedCap);
                    return hasWanted && !hasUnwanted;
                });
    }

    private android.net.LinkProperties eventuallyExpectLinkPropertiesGateway(
            final TestableNetworkCallback callback, final Inet4Address expectedGateway) {
        final LinkPropertiesChanged result =
                (LinkPropertiesChanged)
                        callback.eventuallyExpect(
                                LINK_PROPERTIES_CHANGED,
                                NETWORK_CALLBACK_TIMEOUT_MS,
                                entry -> {
                                    final android.net.LinkProperties lp =
                                            ((LinkPropertiesChanged) entry).getLp();
                                    boolean hasDefaultRoute = false;
                                    for (android.net.RouteInfo route : lp.getRoutes()) {
                                        if (route.isDefaultRoute()) {
                                            hasDefaultRoute = true;
                                            if (java.util.Objects.equals(
                                                    route.getGateway(), expectedGateway)) {
                                                return true;
                                            }
                                        }
                                    }
                                    return expectedGateway == null && !hasDefaultRoute;
                                });
        assertNotNull("Expected LinkPropertiesChanged event", result);
        return result.getLp();
    }

    private Inet4Address deriveTestGatewayAddress(final android.net.LinkProperties lp)
            throws Exception {
        Inet4Address localAddr = null;
        for (android.net.LinkAddress linkAddr : lp.getLinkAddresses()) {
            if (linkAddr.getAddress() instanceof Inet4Address) {
                localAddr = (Inet4Address) linkAddr.getAddress();
                break;
            }
        }
        assertNotNull("Expected IPv4 address in LinkProperties", localAddr);
        final byte[] addrBytes = localAddr.getAddress();
        // Choose arbitrary address between 1~254, different from local IP.
        addrBytes[3] = (byte) (addrBytes[3] == 123 ? 79 : 123);
        return (Inet4Address) InetAddress.getByAddress(addrBytes);
    }

    private interface ExplodedRunnable {
        void run() throws Exception;
    }

    private void executeWithP2pGroupOwner(final ExplodedRunnable task) throws Exception {
        final TestWifiP2pListener p2pListener = new TestWifiP2pListener();
        runWithShellPermissionIdentity(
                () ->
                        mWifiP2pManager.registerWifiP2pListener(
                                mContext.getMainExecutor(), p2pListener));
        try {
            final WifiP2pConfig config =
                    new WifiP2pConfig.Builder()
                            .setNetworkName("DIRECT-xy-" + (System.currentTimeMillis() % 10000))
                            .setPassphrase("password")
                            .build();
            runWithShellPermissionIdentity(
                    () -> {
                        mWifiP2pManager.createGroup(mWifiP2pChannel, config, mActionListener);
                        mActionListener.expectSuccess();
                    });

            p2pListener.expectGroupCreated();

            task.run();
        } finally {
            runWithShellPermissionIdentity(
                    () -> mWifiP2pManager.unregisterWifiP2pListener(p2pListener));
            runWithShellPermissionIdentity(
                    () -> {
                        mWifiP2pManager.removeGroup(mWifiP2pChannel, mActionListener);
                        mActionListener.expectSuccess();
                    });
        }
    }

    // To manually enable this flag for testing, run:
    // adb shell su root aflags enable com.android.wifi.flags.p2p_gc_network_agent && adb reboot
    @RequiresFlagsEnabled(com.android.wifi.flags.Flags.FLAG_P2P_GC_NETWORK_AGENT)
    @Test
    public void testGoSetNetworkAgentExternalGatewayLifecycle() throws Exception {
        // To force enable this compat change for testing, run:
        // adb shell am compat enable 349487600 android.net.wifi.cts
        assumeTrue(
                "ENABLE_MATCH_NON_THREAD_LOCAL_NETWORKS is disabled",
                runWithShellPermissionIdentity(
                        () -> isChangeEnabled(ENABLE_MATCH_NON_THREAD_LOCAL_NETWORKS),
                        READ_COMPAT_CHANGE_CONFIG,
                        LOG_COMPAT_CHANGE));

        // Use separate requests since local network capability is restricted and
        // mutually exclusive with internet
        final NetworkRequest localRequest =
                new NetworkRequest.Builder()
                        .addCapability(NET_CAPABILITY_LOCAL_NETWORK)
                        .addTransportType(TRANSPORT_WIFI)
                        .build();
        final TestableNetworkCallback localNetworkCallback =
                mNetworkCallbackRule.registerNetworkCallback(localRequest);

        final NetworkRequest internetRequest =
                new NetworkRequest.Builder()
                        .addCapability(NET_CAPABILITY_INTERNET)
                        .addTransportType(TRANSPORT_WIFI)
                        .build();
        final TestableNetworkCallback internetNetworkCallback =
                mNetworkCallbackRule.registerNetworkCallback(internetRequest);

        executeWithP2pGroupOwner(
                () -> {
                    // 1. Verify initial local network capabilities prior to external gateway
                    // upgrade
                    eventuallyExpectCaps(
                            localNetworkCallback,
                            NET_CAPABILITY_LOCAL_NETWORK,
                            NET_CAPABILITY_INTERNET);
                    final android.net.LinkProperties lp =
                            eventuallyExpectLinkPropertiesGateway(localNetworkCallback, null);
                    final Inet4Address gateway = deriveTestGatewayAddress(lp);
                    final Inet4Address invalidSubnetGateway =
                            (Inet4Address) InetAddress.getByName("1.2.3.4");

                    // 2. Verify that unprivileged callers cannot manage external gateway (ERROR, 0)
                    verifySetExternalGatewayWithoutPermission(gateway, WifiP2pManager.ERROR);

                    // 3. Verify that out-of-subnet IP is correctly rejected by framework (ERROR, 0)
                    verifySetExternalGatewayWithPermission(
                            invalidSubnetGateway, WifiP2pManager.ERROR);

                    // 4. Upgrade the external gateway successfully with authorized permissions
                    runWithShellPermissionIdentity(
                            () -> {
                                mWifiP2pManager.setGroupExternalGateway(
                                        mWifiP2pChannel, gateway, mActionListener);
                                mActionListener.expectSuccess();
                            });

                    // 5. Verify network agent capability upgrades and routing table updates
                    eventuallyExpectCaps(
                            internetNetworkCallback,
                            NET_CAPABILITY_INTERNET,
                            NET_CAPABILITY_LOCAL_NETWORK);
                    eventuallyExpectLinkPropertiesGateway(internetNetworkCallback, gateway);

                    // 6. Clearing external gateway by passing null restores local capabilities
                    runWithShellPermissionIdentity(
                            () -> {
                                mWifiP2pManager.setGroupExternalGateway(
                                        mWifiP2pChannel, null, mActionListener);
                                mActionListener.expectSuccess();
                            });

                    eventuallyExpectCaps(
                            localNetworkCallback,
                            NET_CAPABILITY_LOCAL_NETWORK,
                            NET_CAPABILITY_INTERNET);
                    eventuallyExpectLinkPropertiesGateway(localNetworkCallback, null);
                });
    }

    @RequiresFlagsEnabled(com.android.wifi.flags.Flags.FLAG_P2P_GC_NETWORK_AGENT)
    @Test
    public void testSetGroupExternalGatewayNullChannel() throws Exception {
        final Inet4Address gateway = (Inet4Address) InetAddress.getByName("192.168.49.2");
        assertThrows(
                IllegalArgumentException.class,
                () -> mWifiP2pManager.setGroupExternalGateway(null, gateway, null));
    }

    @RequiresFlagsEnabled(com.android.wifi.flags.Flags.FLAG_P2P_GC_NETWORK_AGENT)
    @Test
    public void testSetGroupExternalGatewayIncorrectState() throws Exception {
        verifySetExternalGatewayWithPermission(
                (Inet4Address) InetAddress.getByName("192.168.49.5"), WifiP2pManager.BUSY);
    }

    @RequiresFlagsDisabled(com.android.wifi.flags.Flags.FLAG_P2P_GC_NETWORK_AGENT)
    @Test
    public void testGoSetGroupExternalGatewayUnsupportedWhenFlagDisabled() throws Exception {
        executeWithP2pGroupOwner(
                () -> {
                    // 1. Unprivileged callers hit permission violation prior to evaluating flag
                    // (ERROR, 0)
                    verifySetExternalGatewayWithoutPermission(
                            (Inet4Address) InetAddress.getByName("192.168.49.2"),
                            WifiP2pManager.ERROR);

                    // 2. Normal gateway address returns P2P_UNSUPPORTED (1)
                    verifySetExternalGatewayWithPermission(
                            (Inet4Address) InetAddress.getByName("192.168.49.2"),
                            WifiP2pManager.P2P_UNSUPPORTED);

                    // 3. Null address returns P2P_UNSUPPORTED (1)
                    verifySetExternalGatewayWithPermission(null, WifiP2pManager.P2P_UNSUPPORTED);

                    // 4. Invalid subnet returns P2P_UNSUPPORTED (1)
                    verifySetExternalGatewayWithPermission(
                            (Inet4Address) InetAddress.getByName("10.0.0.1"),
                            WifiP2pManager.P2P_UNSUPPORTED);
                });
    }
}
