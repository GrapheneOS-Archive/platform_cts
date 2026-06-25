/*
 * Copyright (C) 2014 The Android Open Source Project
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
package android.telephony.cts;

import static android.telephony.NetworkRegistrationInfo.NR_STATE_CONNECTED;

import static androidx.test.InstrumentationRegistry.getContext;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.AccessNetworkConstants;
import android.telephony.CellSignalStrength;
import android.telephony.CellSignalStrengthGsm;
import android.telephony.CellSignalStrengthLte;
import android.telephony.CellSignalStrengthNr;
import android.telephony.CellSignalStrengthTdscdma;
import android.telephony.CellSignalStrengthWcdma;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.util.Log;

import com.android.compatibility.common.util.PollingCheck;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Test SignalStrength to ensure that valid data is being reported and that invalid data is
 * not reported.
 */
public class SignalStrengthTest {
    private static final String TAG = "SignalStrengthTest";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final long WAIT_UPDATE_TIMEOUT_MS = 5000;

    private TelephonyManager mTm;
    private PackageManager mPm;
    private WifiManager mWm;

    // Check that the device is camped on a cellular cell */
    private boolean isCamped() {
        ServiceState ss = mTm.getServiceState();
        if (ss == null) return false;
        if (ss.getState() == ServiceState.STATE_EMERGENCY_ONLY) return true;
        List<NetworkRegistrationInfo> nris = ss.getNetworkRegistrationInfoList();
        for (NetworkRegistrationInfo nri : nris) {
            if (nri.getTransportType() != AccessNetworkConstants.TRANSPORT_TYPE_WWAN) continue;
            if (nri.isRegistered()) return true;
        }
        return false;
    }

    @Before
    public void setUp() throws Exception {
        mTm = (TelephonyManager) getContext().getSystemService(Context.TELEPHONY_SERVICE);
        mPm = getContext().getPackageManager();
        mWm = (WifiManager) getContext().getSystemService(Context.WIFI_SERVICE);
    }

    @Test
    @RequiresFlagsEnabled(com.android.internal.telephony.flags.Flags.FLAG_REQUEST_SIGNAL_STRENGTH)
    public void testRequestSignalStrengthUpdate() throws Exception {
        assumeTrue(mPm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertTrue("Device is not camped on cellular", isCamped());

        final int iterations = 3;

        final CountDownLatch latch = new CountDownLatch(iterations);
        List<SignalStrength> results = new ArrayList<>(iterations);

        runWithShellPermissionIdentity(
                () -> {
                    for (int i = 0; i < iterations; i++) {
                        mTm.requestSignalStrengthUpdate(
                                Runnable::run,
                                (r) -> {
                                    results.add(r);
                                    latch.countDown();
                                });
                    }
                },
                android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE);

        assertTrue("SignalStrength Request Timed Out", latch.await(5, TimeUnit.SECONDS));
        for (SignalStrength ss : results) {
            assertEquals(mTm.getSignalStrength(), ss);
        }
    }

    @Test
    public void testSignalStrength() {
        assumeTrue(mPm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertTrue("Device is not camped on cellular", isCamped());

        //Disable Wifi if it is on
        disableWifi();

        // Detect accidental connection to Wi-Fi for data, which fails the test,
        // due to IWLAN often being enabled.
        assertDeviceIsOnCellDataOrNoData();

        SignalStrength ss = mTm.getSignalStrength();
        assertNotNull("TelephonyManager.getSignalStrength() returned NULL!", ss);

        long curTime = SystemClock.elapsedRealtime();
        assertTrue("Invalid timestamp in SignalStrength: " + ss.getTimestampMillis(),
                ss.getTimestampMillis() > 0 && ss.getTimestampMillis() <= curTime);
        Log.d(TAG, "Timestamp of SignalStrength: " + ss.getTimestampMillis());

        SignalStrength copy = new SignalStrength(ss);
        assertEquals(ss, copy);

        List<CellSignalStrength> signalStrengths = ss.getCellSignalStrengths();

        assertTrue("No Signal Strength Information Reported!", !signalStrengths.isEmpty());

        Set<Class<? extends CellSignalStrength>> types =
                new HashSet<Class<? extends CellSignalStrength>>();

        Class<? extends CellSignalStrength> dataType = null;
        try {
            dataType = getSignalStrengthTypeForNetworkType(mTm.getDataNetworkType());
            if (dataType != null) types.add(dataType);
        } catch (UnsupportedOperationException uoe) {
            // ignored
        }

        Class<? extends CellSignalStrength> voiceType = null;
        try {
            voiceType = getSignalStrengthTypeForNetworkType(mTm.getVoiceNetworkType());
            // Check if camped for Voice-Only
            if (dataType == null && voiceType != null) {
                types.add(voiceType);
            }
        } catch (UnsupportedOperationException uoe) {
            // ignored
        }

        // Check for NR
        if (isUsingEnDc()) {
            types.add(CellSignalStrengthNr.class);
        }

        for (CellSignalStrength css : signalStrengths) {
            assertTrue("Invalid SignalStrength type detected:" + css.getClass()
                    + " - Allowed Types: " + types, types.contains(css.getClass()));
        }

        assertTrue("No valid signal strengths reported for the camped/registered network types",
                (dataType != null && !ss.getCellSignalStrengths(dataType).isEmpty())
                        || (voiceType != null && !ss.getCellSignalStrengths(voiceType).isEmpty()));
    }

    /** Check whether the device is LTE + NR dual connected */
    private boolean isUsingEnDc() {
        ServiceState ss = mTm.getServiceState();
        return ss != null && ss.getNrState() == NR_STATE_CONNECTED;
    }

    private void assertDeviceIsOnCellDataOrNoData() {
        ConnectivityManager cm = getContext().getSystemService(ConnectivityManager.class);
        Network activeNetwork = cm.getActiveNetwork();
        if (activeNetwork == null) return;
        assertTrue("Device is connected and using non-cellular data (likely Wi-Fi)",
                cm.getNetworkCapabilities(activeNetwork)
                        .hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR));
    }

    private void disableWifi() {
        if (mWm != null && mWm.isWifiEnabled()) {
            Log.d(TAG, "Disabling wifi");
            runWithShellPermissionIdentity(() -> mWm.setWifiEnabled(false));
            // Wait up to 5s for the state to change
            PollingCheck.waitFor(WAIT_UPDATE_TIMEOUT_MS, () -> !mWm.isWifiEnabled());

            try {
                TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
            } catch (InterruptedException e) {
                Log.e(TAG, "Interrupted while waiting for wifi transition", e);
            }
        }
    }

    /** Get the CellSignalStrength class type that should be returned when using a network type */
    private static Class<? extends CellSignalStrength>
            getSignalStrengthTypeForNetworkType(int networkType) {
        switch(networkType) {
            case TelephonyManager.NETWORK_TYPE_GPRS: /* fall through */
            case TelephonyManager.NETWORK_TYPE_EDGE: /* fall through */
            case TelephonyManager.NETWORK_TYPE_GSM:
                return CellSignalStrengthGsm.class;
            case TelephonyManager.NETWORK_TYPE_UMTS: /* fall through */
            case TelephonyManager.NETWORK_TYPE_HSDPA: /* fall through */
            case TelephonyManager.NETWORK_TYPE_HSUPA: /* fall through */
            case TelephonyManager.NETWORK_TYPE_HSPA: /* fall through */
            case TelephonyManager.NETWORK_TYPE_HSPAP:
                return CellSignalStrengthWcdma.class;
            case TelephonyManager.NETWORK_TYPE_TD_SCDMA:
                return CellSignalStrengthTdscdma.class;
            case TelephonyManager.NETWORK_TYPE_LTE: /* fall through */
            case TelephonyManager.NETWORK_TYPE_LTE_CA:
                return CellSignalStrengthLte.class;
            case TelephonyManager.NETWORK_TYPE_NR:
                return CellSignalStrengthNr.class;
            case TelephonyManager.NETWORK_TYPE_IWLAN: /* fall through */
            case TelephonyManager.NETWORK_TYPE_IDEN: /* fall through */
            default:
                return null;
        }
    }
}
