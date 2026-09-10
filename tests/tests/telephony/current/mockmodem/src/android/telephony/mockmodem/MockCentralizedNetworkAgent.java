/*
 * Copyright (C) 2023 The Android Open Source Project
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

package android.telephony.mockmodem;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.telephony.PreciseDataConnectionState;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.telephony.data.ApnSetting;
import android.util.Log;
import android.util.Pair;

import androidx.annotation.NonNull;

import android.app.UiAutomation;
import androidx.test.platform.app.InstrumentationRegistry;

import java.util.Set;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

@SuppressLint("NewApi")
public class MockCentralizedNetworkAgent {
    private static final String TAG = "MCNA";

    // The Preferred data phone: slot0 = 0, slot1 = 1.
    private static int sPreferredDataPhone = -1;

    private static IRadioDataImpl[] sIRadioDataImpls;

    private static class BridgeInfo {
        int mCid;
        LinkProperties mLinkProperties;
        NetworkCapabilities mNetworkCapabilities;

        BridgeInfo(int cid, LinkProperties lp, NetworkCapabilities nc) {
            this.mCid = cid;
            this.mLinkProperties = lp;
            this.mNetworkCapabilities = nc;
        }
    }

    private static Map<Integer, BridgeInfo> sImsBridgeInfo = new HashMap<>();
    private static BridgeInfo sInternetBridgeInfo;

    public static int getPreferredDataPhone() {
        Log.e(TAG, "getPreferredDataPhone(): enter");
        return sPreferredDataPhone;
    }

    public static void setPreferredDataPhone(int phoneId) {
        Log.e(TAG, "setPreferredDataPhone(): enter");
        Log.d(TAG, "setPreferredDataPhone: " + phoneId);
        sPreferredDataPhone = phoneId;
        resetCapability();
        setInternetToPreferredDataPhone();
    }

    private static class PreciseDataConnectionStateListener extends TelephonyCallback
            implements TelephonyCallback.PreciseDataConnectionStateListener {
        private final int mSubId;
        private final LinkedBlockingQueue<Pair<Integer, PreciseDataConnectionState>> mQueue;
        private final CountDownLatch mLatch;
        private boolean mReceived = false;

        PreciseDataConnectionStateListener(
                int subId,
                LinkedBlockingQueue<Pair<Integer, PreciseDataConnectionState>> queue,
                CountDownLatch latch) {
            mSubId = subId;
            mQueue = queue;
            mLatch = latch;
        }

        @Override
        public void onPreciseDataConnectionStateChanged(@NonNull PreciseDataConnectionState state) {
            Log.d(TAG, "onPreciseDataConnectionStateChanged: subId=" + mSubId + ", state=" + state);
            mQueue.offer(new Pair<>(mSubId, state));
            ApnSetting apnSetting = state.getApnSetting();
            boolean isDefaultConnected =
                    state.getState() == TelephonyManager.DATA_CONNECTED
                            && apnSetting != null
                            && (apnSetting.getApnTypeBitmask() & ApnSetting.TYPE_DEFAULT) != 0;
            synchronized (this) {
                if (isDefaultConnected && !mReceived) {
                    mReceived = true;
                    mLatch.countDown();
                }
            }
        }
    }

    private static class NetworkInfoHelper {
        LinkProperties mLp;
        NetworkCapabilities mNc;

        NetworkInfoHelper(LinkProperties lp, NetworkCapabilities nc) {
            this.mLp = lp;
            this.mNc = nc;
        }
    }

    private static interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private static interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static <T> T invokeWithShellPermissions(ThrowingSupplier<T> supplier) {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        Set<String> adopted = uiAutomation.getAdoptedShellPermissions();
        try {
            uiAutomation.adoptShellPermissionIdentity();
            return supplier.get();
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            if (adopted == UiAutomation.ALL_PERMISSIONS) {
                uiAutomation.adoptShellPermissionIdentity();
            } else if (adopted != null && !adopted.isEmpty()) {
                uiAutomation.adoptShellPermissionIdentity(adopted.toArray(new String[0]));
            } else {
                uiAutomation.dropShellPermissionIdentity();
            }
        }
    }

    private static void invokeWithShellPermissionsNoReturn(ThrowingRunnable runnable) {
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        Set<String> adopted = uiAutomation.getAdoptedShellPermissions();
        try {
            uiAutomation.adoptShellPermissionIdentity();
            runnable.run();
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            if (adopted == UiAutomation.ALL_PERMISSIONS) {
                uiAutomation.adoptShellPermissionIdentity();
            } else if (adopted != null && !adopted.isEmpty()) {
                uiAutomation.adoptShellPermissionIdentity(adopted.toArray(new String[0]));
            } else {
                uiAutomation.dropShellPermissionIdentity();
            }
        }
    }

    public static void setNetworkAgentInfo(
            Context context, IRadioDataImpl[] iRadioDataImpls, int numOfPhone) throws Exception {
        Log.e(TAG, "setNetworkAgentInfo(): enter");
        sIRadioDataImpls = iRadioDataImpls;

        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        SubscriptionManager sm = context.getSystemService(SubscriptionManager.class);
        TelephonyManager tm = context.getSystemService(TelephonyManager.class);

        if (cm == null || sm == null || tm == null) {
            Log.e(TAG, "Required services are null");
            return;
        }

        // 1. Get active cellular networks from ConnectivityManager
        Network[] networks = cm.getAllNetworks();
        List<NetworkInfoHelper> activeCellularNetworks = new ArrayList<>();
        for (Network network : networks) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(network);
            LinkProperties lp = cm.getLinkProperties(network);
            if (nc != null
                    && lp != null
                    && nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                activeCellularNetworks.add(new NetworkInfoHelper(lp, nc));
            }
        }

        // 2. Collect PreciseDataConnectionStates from TelephonyManager callbacks
        List<Pair<Integer, PreciseDataConnectionState>> connectionStates = new ArrayList<>();
        List<SubscriptionInfo> subInfos =
                invokeWithShellPermissions(() -> sm.getActiveSubscriptionInfoList());
        if (subInfos != null && !subInfos.isEmpty()) {
            LinkedBlockingQueue<Pair<Integer, PreciseDataConnectionState>> queue =
                    new LinkedBlockingQueue<>();
            List<PreciseDataConnectionStateListener> listeners = new ArrayList<>();
            ExecutorService callbackExecutor = Executors.newSingleThreadExecutor();

            CountDownLatch latch = new CountDownLatch(subInfos.size());
            for (SubscriptionInfo subInfo : subInfos) {
                int subId = subInfo.getSubscriptionId();
                TelephonyManager subTm = tm.createForSubscriptionId(subId);
                PreciseDataConnectionStateListener listener =
                        new PreciseDataConnectionStateListener(subId, queue, latch);
                listeners.add(listener);
                invokeWithShellPermissionsNoReturn(
                        () -> subTm.registerTelephonyCallback(callbackExecutor, listener));
            }

            // Wait for callbacks.
            try {
                latch.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                Log.e(TAG, "Interrupted while waiting for callbacks");
            }

            // Unregister
            for (int i = 0; i < listeners.size(); i++) {
                int subId = subInfos.get(i).getSubscriptionId();
                TelephonyManager subTm = tm.createForSubscriptionId(subId);
                final PreciseDataConnectionStateListener listener = listeners.get(i);
                invokeWithShellPermissionsNoReturn(
                        () -> subTm.unregisterTelephonyCallback(listener));
            }

            callbackExecutor.shutdown();
            queue.drainTo(connectionStates);
        }

        Log.d(TAG, "connectionStates size: " + connectionStates.size());
        for (Pair<Integer, PreciseDataConnectionState> pair : connectionStates) {
            Log.d(TAG, "Available state: subId=" + pair.first + ", state=" + pair.second);
        }

        // Collect the latest state for each (subId, cid)
        Map<Pair<Integer, Integer>, PreciseDataConnectionState> latestStates = new HashMap<>();
        for (Pair<Integer, PreciseDataConnectionState> pair : connectionStates) {
            int subId = pair.first;
            PreciseDataConnectionState pdcs = pair.second;
            latestStates.put(new Pair<>(subId, pdcs.getId()), pdcs);
        }

        // 3. Match and bridge
        for (NetworkInfoHelper nih : activeCellularNetworks) {
            String ifname = nih.mLp.getInterfaceName();
            if (ifname == null) continue;

            Pair<Integer, PreciseDataConnectionState> matchedPair = null;
            for (Map.Entry<Pair<Integer, Integer>, PreciseDataConnectionState> entry :
                    latestStates.entrySet()) {
                int subId = entry.getKey().first;
                PreciseDataConnectionState pdcs = entry.getValue();
                if (pdcs.getState() == TelephonyManager.DATA_CONNECTED
                        && pdcs.getLinkProperties() != null
                        && ifname.equals(pdcs.getLinkProperties().getInterfaceName())) {
                    matchedPair = new Pair<>(subId, pdcs);
                    break;
                }
            }

            if (matchedPair != null) {
                int cid = matchedPair.second.getId();
                int subId = matchedPair.first;
                int phoneId = sm.getSlotIndex(subId);
                if (phoneId == SubscriptionManager.INVALID_SIM_SLOT_INDEX) continue;

                // Determine APN type
                int apnType = -1;
                if (nih.mNc.hasCapability(NetworkCapabilities.NET_CAPABILITY_IMS)) {
                    apnType = MockDataService.APN_TYPE_IMS;
                } else if (nih.mNc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    apnType = MockDataService.APN_TYPE_DEFAULT;
                }

                if (apnType != -1) {
                    Log.d(
                            TAG,
                            "Bridging network: phoneId="
                                    + phoneId
                                    + ", apnType="
                                    + apnType
                                    + ", cid="
                                    + cid);
                    iRadioDataImpls[phoneId]
                            .getMockDataServiceInstance()
                            .setBridgeTheDataConnection(cid, nih.mLp, nih.mNc, apnType);

                    if (apnType == MockDataService.APN_TYPE_IMS) {
                        sImsBridgeInfo.put(phoneId, new BridgeInfo(cid, nih.mLp, nih.mNc));
                    } else if (apnType == MockDataService.APN_TYPE_DEFAULT) {
                        sInternetBridgeInfo = new BridgeInfo(cid, nih.mLp, nih.mNc);
                    }
                }
            } else {
                Log.w(TAG, "No matching PreciseDataConnectionState for interface " + ifname);
            }
        }

        // Single SIM case
        if (numOfPhone == 1) {
            sPreferredDataPhone = 0; // assume slot 0
            resetCapability();
            setInternetToPreferredDataPhone();
        }
    }

    private static void resetCapability() {
        Log.e(TAG, "resetCapability(): enter");
        for (IRadioDataImpl iRadioData : sIRadioDataImpls) {
            iRadioData.getMockDataServiceInstance().resetCapability();
        }
    }

    private static void setInternetToPreferredDataPhone() {
        Log.e(TAG, "setInternetToPreferredDataPhone(): enter");
        // ims
        for (int i = 0; i < sIRadioDataImpls.length; i++) {
            BridgeInfo imsInfo = sImsBridgeInfo.get(i);
            if (imsInfo != null) {
                sIRadioDataImpls[i]
                        .getMockDataServiceInstance()
                        .setBridgeTheDataConnection(
                                imsInfo.mCid,
                                imsInfo.mLinkProperties,
                                imsInfo.mNetworkCapabilities,
                                MockDataService.APN_TYPE_IMS);
            }
        }
        // internet
        if (sInternetBridgeInfo != null && sPreferredDataPhone != -1) {
            sIRadioDataImpls[sPreferredDataPhone]
                    .getMockDataServiceInstance()
                    .setBridgeTheDataConnection(
                            sInternetBridgeInfo.mCid,
                            sInternetBridgeInfo.mLinkProperties,
                            sInternetBridgeInfo.mNetworkCapabilities,
                            MockDataService.APN_TYPE_DEFAULT);
        }
    }
}
