/*
 * Copyright (C) 2018 The Android Open Source Project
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
package android.carrierapi.cts;

import static android.Manifest.permission.ACCESS_BACKGROUND_LOCATION;
import static android.Manifest.permission.ACCESS_FINE_LOCATION;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.fail;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.AsyncTask;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.os.Parcel;
import android.os.Process;
import android.os.UserHandle;
import android.telephony.AccessNetworkConstants;
import android.telephony.CellIdentityLte;
import android.telephony.CellInfo;
import android.telephony.CellInfoGsm;
import android.telephony.CellInfoLte;
import android.telephony.CellInfoWcdma;
import android.telephony.NetworkScan;
import android.telephony.NetworkScanRequest;
import android.telephony.RadioAccessSpecifier;
import android.telephony.TelephonyManager;
import android.telephony.TelephonyScanManager;
import android.util.Log;

import androidx.test.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Unit tests for {@link TelephonyManager}'s network scan APIs.
 *
 * <p>Test using `atest CtsCarrierApiTestCases:NetworkScanApiTest` or `make cts -j64 && cts-tradefed
 * run cts -m CtsCarrierApiTestCases --test android.carrierapi.cts.NetworkScanApiTest`
 */
@RunWith(AndroidJUnit4.class)
public class NetworkScanApiTest extends BaseCarrierApiTest {
    private static final String TAG = "NetworkScanApiTest";

    private TelephonyManager mTelephonyManager;
    private int mNetworkScanStatus;
    private static final int EVENT_NETWORK_SCAN_START = 100;
    private static final int EVENT_NETWORK_SCAN_RENOUNCE_START = 101;
    private static final int EVENT_NETWORK_SCAN_RESULTS = 200;
    private static final int EVENT_NETWORK_SCAN_RESTRICTED_RESULTS = 201;
    private static final int EVENT_NETWORK_SCAN_ERROR = 300;
    private static final int EVENT_NETWORK_SCAN_COMPLETED = 400;
    private static final int EVENT_SCAN_DENIED = 500;
    private List<CellInfo> mScanResults = null;
    private HandlerThread mTestHandlerThread;
    private Handler mHandler;
    private NetworkScan mNetworkScan;
    private NetworkScanRequest mNetworkScanRequest;
    private NetworkScanCallbackImpl mNetworkScanCallback;
    private static final int LOCATION_SETTING_CHANGE_WAIT_MS = 3000; // 3 seconds
    private static final int MAX_CELLINFO_WAIT_MILLIS = 5000; // 5 seconds
    private static final int SCAN_SEARCH_TIME_SECONDS = 60;
    // Wait one second longer than the max scan search time to give the test time to receive the
    // results.
    private static final int MAX_INIT_WAIT_MS = (SCAN_SEARCH_TIME_SECONDS + 1) * 1000;
    private Object mLock = new Object();
    private boolean mReady;
    private int mErrorCode;
    /* All the following constants are used to construct NetworkScanRequest*/
    private static final int SCAN_TYPE = NetworkScanRequest.SCAN_TYPE_ONE_SHOT;
    private static final boolean INCREMENTAL_RESULTS = true;
    private static final int SEARCH_PERIODICITY_SEC = 5;
    private static final int MAX_SEARCH_TIME_SEC = 300;
    private static final int INCREMENTAL_RESULTS_PERIODICITY_SEC = 3;
    private static final ArrayList<String> MCC_MNC = new ArrayList<>();
    private static final RadioAccessSpecifier[] RADIO_ACCESS_SPECIFIERS = {
        new RadioAccessSpecifier(
                AccessNetworkConstants.AccessNetworkType.GERAN,
                null /* bands */,
                null /* channels */),
        new RadioAccessSpecifier(
                AccessNetworkConstants.AccessNetworkType.EUTRAN,
                null /* bands */,
                null /* channels */),
        new RadioAccessSpecifier(
                AccessNetworkConstants.AccessNetworkType.UTRAN,
                null /* bands */,
                null /* channels */)
    };

    // Needed because NETWORK_SCAN_PERMISSION is a systemapi
    public static final String NETWORK_SCAN_PERMISSION = "android.permission.NETWORK_SCAN";

    @Before
    public void setUp() throws Exception {
        mTelephonyManager =
                getContext()
                        .getSystemService(TelephonyManager.class)
                        .createForSubscriptionId(getActiveCarrierPrivSubId());
        String selfPackageName = getContext().getPackageName();
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .grantRuntimePermission(selfPackageName, ACCESS_FINE_LOCATION);
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .grantRuntimePermission(selfPackageName, ACCESS_BACKGROUND_LOCATION);
        mTestHandlerThread = new HandlerThread(TAG);
        mTestHandlerThread.start();
        /* create a custom handler for the Handler Thread */
        mHandler =
                new Handler(mTestHandlerThread.getLooper()) {
                    @Override
                    public void handleMessage(Message msg) {
                        switch (msg.what) {
                            case EVENT_NETWORK_SCAN_START: {
                                Log.d(TAG, "request network scan");
                                boolean useShellIdentity = (Boolean) msg.obj;
                                if (useShellIdentity) {
                                    InstrumentationRegistry.getInstrumentation()
                                            .getUiAutomation()
                                            .adoptShellPermissionIdentity();
                                }
                                try {
                                    mNetworkScan =
                                            mTelephonyManager.requestNetworkScan(
                                                    mNetworkScanRequest,
                                                    AsyncTask.SERIAL_EXECUTOR,
                                                    mNetworkScanCallback);
                                    if (mNetworkScan == null) {
                                        mNetworkScanStatus = EVENT_SCAN_DENIED;
                                        setReady(true);
                                    }
                                } catch (SecurityException e) {
                                    mNetworkScanStatus = EVENT_SCAN_DENIED;
                                    setReady(true);
                                } finally {
                                    if (useShellIdentity) {
                                        InstrumentationRegistry.getInstrumentation()
                                                .getUiAutomation()
                                                .dropShellPermissionIdentity();
                                    }
                                }
                                break;
                            }
                            case EVENT_NETWORK_SCAN_RENOUNCE_START: {
                                Log.d(TAG, "request network scan with renounce");
                                boolean useShellIdentity = (Boolean) msg.obj;
                                if (useShellIdentity) {
                                    InstrumentationRegistry.getInstrumentation()
                                            .getUiAutomation()
                                            .adoptShellPermissionIdentity();
                                }
                                try {
                                    mNetworkScan = mTelephonyManager.requestNetworkScan(
                                            TelephonyManager.INCLUDE_LOCATION_DATA_NONE,
                                            mNetworkScanRequest,
                                            AsyncTask.SERIAL_EXECUTOR,
                                            mNetworkScanCallback);
                                    if (mNetworkScan == null) {
                                        mNetworkScanStatus = EVENT_SCAN_DENIED;
                                        setReady(true);
                                    }
                                } catch (SecurityException e) {
                                    mNetworkScanStatus = EVENT_SCAN_DENIED;
                                    setReady(true);
                                } finally {
                                    if (useShellIdentity) {
                                        InstrumentationRegistry.getInstrumentation()
                                                .getUiAutomation()
                                                .dropShellPermissionIdentity();
                                    }
                                }
                                break;
                            }
                            default:
                                Log.d(TAG, "Unknown Event " + msg.what);
                        }
                    }
                };
    }

    @After
    public void tearDown() throws Exception {
        if (!werePreconditionsSatisfied()) return;

        // Revoking runtime permissions makes ActivityManager kill our process, so we don't do it,
        // as the test harness will eventually uninstall this APK after testing completes anyway, so
        // we aren't really leaking anything long-term.
        mTestHandlerThread.quit();
    }

    private void waitUntilReady() {
        synchronized (mLock) {
            try {
                mLock.wait(MAX_INIT_WAIT_MS);
            } catch (InterruptedException ie) {
            }

            assertWithMessage("NetworkScanApiTest failed to initialize").that(mReady).isTrue();
        }
    }

    private void setReady(boolean ready) {
        synchronized (mLock) {
            mReady = ready;
            mLock.notifyAll();
        }
    }

    private class NetworkScanCallbackImpl extends TelephonyScanManager.NetworkScanCallback {
        @Override
        public void onResults(List<CellInfo> results) {
            Log.d(TAG, "onResults: " + results.toString());
            mNetworkScanStatus = EVENT_NETWORK_SCAN_RESULTS;
            mScanResults = results;
        }

        @Override
        public void onComplete() {
            Log.d(TAG, "onComplete");
            mNetworkScanStatus = EVENT_NETWORK_SCAN_COMPLETED;
            setReady(true);
        }

        @Override
        public void onError(int error) {
            Log.d(TAG, "onError: " + String.valueOf(error));
            mNetworkScanStatus = EVENT_NETWORK_SCAN_ERROR;
            mErrorCode = error;
            setReady(true);
        }
    }

    private class CellInfoResultsCallback extends TelephonyManager.CellInfoCallback {
        public List<CellInfo> cellInfo;

        @Override
        public synchronized void onCellInfo(List<CellInfo> cellInfo) {
            this.cellInfo = cellInfo;
            notifyAll();
        }

        public synchronized void wait(int millis) throws InterruptedException {
            if (cellInfo == null) {
                super.wait(millis);
            }
        }
    }

    private List<RadioAccessSpecifier> getRadioAccessSpecifier(List<CellInfo> allCellInfo) {
        List<RadioAccessSpecifier> radioAccessSpecifier = new ArrayList<>();
        Map<Integer, Set<Integer>> wcdmaBandsAndChannels = new HashMap<>();
        Map<Integer, Set<Integer>> gsmBandsAndChannels = new HashMap<>();

        for (int i = 0; i < allCellInfo.size(); i++) {
            CellInfo cellInfo = allCellInfo.get(i);
            if (cellInfo instanceof CellInfoLte) {
                CellIdentityLte cellIdentity = ((CellInfoLte) cellInfo).getCellIdentity();
                if (cellIdentity.getBands().length > 0) {
                    Log.d(
                            TAG,
                            "lte channel:"
                                    + cellIdentity.getEarfcn()
                                    + " lte bands:"
                                    + Arrays.toString(cellIdentity.getBands()));
                    int ranLte = AccessNetworkConstants.AccessNetworkType.EUTRAN;
                    radioAccessSpecifier.add(
                            new RadioAccessSpecifier(
                                    ranLte,
                                    cellIdentity.getBands(),
                                    cellIdentity.getEarfcn() == CellInfo.UNAVAILABLE
                                            ? null
                                            : new int[] {cellIdentity.getEarfcn()}));
                }
            } else if (cellInfo instanceof CellInfoWcdma) {
                int uarfcn = ((CellInfoWcdma) cellInfo).getCellIdentity().getUarfcn();
                int band = getOperatingBandForUarfcn(uarfcn);
                if (band != INVALID_BAND) {
                    wcdmaBandsAndChannels.computeIfAbsent(
                            band, k -> new LinkedHashSet<>()).add(uarfcn);
                }
            } else if (cellInfo instanceof CellInfoGsm) {
                int arfcn = ((CellInfoGsm) cellInfo).getCellIdentity().getArfcn();
                int band = getOperatingBandForArfcn(arfcn);
                if (band != INVALID_BAND) {
                    gsmBandsAndChannels.computeIfAbsent(
                            band, k -> new LinkedHashSet<>()).add(arfcn);
                }
            }
        }

        for (Map.Entry<Integer, Set<Integer>> entry : wcdmaBandsAndChannels.entrySet()) {
            int band = entry.getKey();
            Set<Integer> channels = entry.getValue();
            Log.d(TAG, "wcdma band: " + band + " channels: " + channels);
            int ranWcdma = AccessNetworkConstants.AccessNetworkType.UTRAN;
            radioAccessSpecifier.add(
                    new RadioAccessSpecifier(
                            ranWcdma,
                            new int[] {band},
                            channels.stream().mapToInt(i -> i).toArray()));
        }

        for (Map.Entry<Integer, Set<Integer>> entry : gsmBandsAndChannels.entrySet()) {
            int band = entry.getKey();
            Set<Integer> channels = entry.getValue();
            Log.d(TAG, "gsm band: " + band + " channels: " + channels);
            int ranGsm = AccessNetworkConstants.AccessNetworkType.GERAN;
            radioAccessSpecifier.add(
                    new RadioAccessSpecifier(
                            ranGsm,
                            new int[] {band},
                            channels.stream().mapToInt(i -> i).toArray()));
        }

        return radioAccessSpecifier;
    }

    private static final int INVALID_BAND = -1;

    private static final int[] ADDL_BAND_2 = {
        412, 437, 462, 487, 512, 537, 562, 587, 612, 637, 662, 687
    };
    private static final int[] ADDL_BAND_4 = {
        1887, 1912, 1937, 1962, 1987, 2012, 2037, 2062, 2087
    };
    private static final int[] ADDL_BAND_5 = {
        1007, 1012, 1032, 1037, 1062, 1087
    };
    private static final int[] ADDL_BAND_6 = {
        1037, 1062
    };
    private static final int[] ADDL_BAND_7 = {
        2587, 2612, 2637, 2662, 2687, 2712, 2737, 2762, 2787, 2812, 2837, 2862, 2887, 2912
    };
    private static final int[] ADDL_BAND_10 = {
        3412, 3437, 3462, 3487, 3512, 3537, 3562, 3587, 3612, 3637, 3662, 3687
    };
    private static final int[] ADDL_BAND_12 = {
        3932, 3957, 3962, 3987, 3992
    };
    private static final int[] ADDL_BAND_13 = {
        4067, 4092
    };
    private static final int[] ADDL_BAND_14 = {
        4167, 4192
    };
    private static final int[] ADDL_BAND_19 = {
        787, 812, 837
    };
    private static final int[] ADDL_BAND_25 = {
        6292, 6317, 6342, 6367, 6392, 6417, 6442, 6467, 6492, 6517, 6542, 6567, 6592
    };
    private static final int[] ADDL_BAND_26 = {
        5937, 5962, 5987, 5992, 6012, 6017, 6037, 6042, 6062, 6067, 6087
    };

    private int getOperatingBandForArfcn(int arfcn) {
        if (arfcn >= 0 && arfcn <= 124) {
            return AccessNetworkConstants.GeranBand.BAND_E900;
        } else if (arfcn >= 128 && arfcn <= 251) {
            return AccessNetworkConstants.GeranBand.BAND_850;
        } else if (arfcn >= 259 && arfcn <= 293) {
            return AccessNetworkConstants.GeranBand.BAND_450;
        } else if (arfcn >= 306 && arfcn <= 340) {
            return AccessNetworkConstants.GeranBand.BAND_480;
        } else if (arfcn >= 438 && arfcn <= 511) {
            return AccessNetworkConstants.GeranBand.BAND_750;
        } else if (arfcn >= 512 && arfcn <= 885) {
            // ARFCN between 512 and 810 are also part of BAND_PCS1900.
            // If the country is US or Canada, map to PCS1900, otherwise DCS1800.
            if (arfcn <= 810) {
                String country = mTelephonyManager.getNetworkCountryIso();
                if ("us".equalsIgnoreCase(country) || "ca".equalsIgnoreCase(country)) {
                    return AccessNetworkConstants.GeranBand.BAND_PCS1900;
                }
            }
            return AccessNetworkConstants.GeranBand.BAND_DCS1800;
        } else if (arfcn >= 940 && arfcn <= 974) {
            return AccessNetworkConstants.GeranBand.BAND_ER900;
        } else if (arfcn >= 975 && arfcn <= 1023) {
            return AccessNetworkConstants.GeranBand.BAND_E900;
        }
        return INVALID_BAND;
    }

    private int getOperatingBandForUarfcn(int uarfcn) {
        if (uarfcn >= 10562 && uarfcn <= 10838) {
            return AccessNetworkConstants.UtranBand.BAND_1;
        } else if ((uarfcn >= 9662 && uarfcn <= 9938)
                || Arrays.binarySearch(ADDL_BAND_2, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_2;
        } else if (uarfcn >= 1162 && uarfcn <= 1513) {
            return AccessNetworkConstants.UtranBand.BAND_3;
        } else if ((uarfcn >= 1537 && uarfcn <= 1738)
                || Arrays.binarySearch(ADDL_BAND_4, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_4;
        } else if (uarfcn >= 4387 && uarfcn <= 4413) {
            // Band 6 is a subset of band 5. Only Japan uses band 6 and Japan does not have band 5.
            String country = mTelephonyManager.getNetworkCountryIso();
            if ("jp".equalsIgnoreCase(country)) {
                return AccessNetworkConstants.UtranBand.BAND_6;
            } else {
                return AccessNetworkConstants.UtranBand.BAND_5;
            }
        } else if ((uarfcn >= 4357 && uarfcn <= 4458)
                || Arrays.binarySearch(ADDL_BAND_5, uarfcn) >= 0) {
            if (Arrays.binarySearch(ADDL_BAND_6, uarfcn) >= 0) {
                String country = mTelephonyManager.getNetworkCountryIso();
                if ("jp".equalsIgnoreCase(country)) {
                    return AccessNetworkConstants.UtranBand.BAND_6;
                }
            }
            return AccessNetworkConstants.UtranBand.BAND_5;
        } else if ((uarfcn >= 2237 && uarfcn <= 2563)
                || Arrays.binarySearch(ADDL_BAND_7, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_7;
        } else if (uarfcn >= 2937 && uarfcn <= 3088) {
            return AccessNetworkConstants.UtranBand.BAND_8;
        } else if (uarfcn >= 9237 && uarfcn <= 9387) {
            return AccessNetworkConstants.UtranBand.BAND_9;
        } else if ((uarfcn >= 3112 && uarfcn <= 3388)
                || Arrays.binarySearch(ADDL_BAND_10, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_10;
        } else if (uarfcn >= 3712 && uarfcn <= 3787) {
            return AccessNetworkConstants.UtranBand.BAND_11;
        } else if ((uarfcn >= 3842 && uarfcn <= 3903)
                || Arrays.binarySearch(ADDL_BAND_12, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_12;
        } else if ((uarfcn >= 4017 && uarfcn <= 4043)
                || Arrays.binarySearch(ADDL_BAND_13, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_13;
        } else if ((uarfcn >= 4117 && uarfcn <= 4143)
                || Arrays.binarySearch(ADDL_BAND_14, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_14;
        } else if ((uarfcn >= 712 && uarfcn <= 763)
                || Arrays.binarySearch(ADDL_BAND_19, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_19;
        } else if (uarfcn >= 4512 && uarfcn <= 4638) {
            return AccessNetworkConstants.UtranBand.BAND_20;
        } else if (uarfcn >= 862 && uarfcn <= 912) {
            return AccessNetworkConstants.UtranBand.BAND_21;
        } else if (uarfcn >= 4662 && uarfcn <= 5038) {
            return AccessNetworkConstants.UtranBand.BAND_22;
        } else if ((uarfcn >= 5112 && uarfcn <= 5413)
                || Arrays.binarySearch(ADDL_BAND_25, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_25;
        } else if ((uarfcn >= 5762 && uarfcn <= 5913)
                || Arrays.binarySearch(ADDL_BAND_26, uarfcn) >= 0) {
            return AccessNetworkConstants.UtranBand.BAND_26;
        }
        return INVALID_BAND;
    }

    /** Tests that the device properly requests a network scan. */
    @Test
    public void testRequestNetworkScan() {
        boolean isLocationSwitchOn = getAndSetLocationSwitch(true);
        try {
            mNetworkScanRequest = buildNetworkScanRequest(true);
            mNetworkScanCallback = new NetworkScanCallbackImpl();
            Message startNetworkScan = mHandler.obtainMessage(EVENT_NETWORK_SCAN_START, false);
            setReady(false);
            startNetworkScan.sendToTarget();
            waitUntilReady();

            Log.d(TAG, "mNetworkScanStatus: " + mNetworkScanStatus);
            assertWithMessage(
                            "The final scan status is "
                                    + mNetworkScanStatus
                                    + " with error code "
                                    + mErrorCode
                                    + ", not ScanCompleted"
                                    + " or ScanError with an error code ERROR_MODEM_UNAVAILABLE or"
                                    + " ERROR_UNSUPPORTED")
                    .that(isScanStatusValid())
                    .isTrue();
        } finally {
            getAndSetLocationSwitch(isLocationSwitchOn);
        }
    }

    /** Tests that the device properly requests a network scan. */
    @Test
    public void testRequestNetworkScanWithRenounce() {
        boolean isLocationSwitchOn = getAndSetLocationSwitch(true);
        try {
            mNetworkScanRequest = buildNetworkScanRequest(true);
            mNetworkScanCallback = new NetworkScanCallbackImpl();
            Message startNetworkScan = mHandler.obtainMessage(EVENT_NETWORK_SCAN_RENOUNCE_START,
                    false);
            setReady(false);
            startNetworkScan.sendToTarget();
            waitUntilReady();

            Log.d(TAG, "mNetworkScanStatus: " + mNetworkScanStatus);
            assertWithMessage(
                    "The final scan status is "
                            + mNetworkScanStatus
                            + " with error code "
                            + mErrorCode
                            + ", not ScanCompleted"
                            + " or ScanError with an error code ERROR_MODEM_UNAVAILABLE or"
                            + " ERROR_UNSUPPORTED")
                    .that(mNetworkScanStatus)
                    .isEqualTo(EVENT_SCAN_DENIED);
        } finally {
            getAndSetLocationSwitch(isLocationSwitchOn);
        }
    }

    @Test
    public void testRequestNetworkScanWithRenounceWithoutChannels() {
        boolean isLocationSwitchOn = getAndSetLocationSwitch(true);
        try {
            mNetworkScanRequest = buildNetworkScanRequest(/*includeBandsAndChannels=*/false);
            mNetworkScanCallback = new NetworkScanCallbackImpl();
            Message startNetworkScan = mHandler.obtainMessage(EVENT_NETWORK_SCAN_RENOUNCE_START,
                    false);
            setReady(false);
            startNetworkScan.sendToTarget();
            waitUntilReady();

            Log.d(TAG, "mNetworkScanStatus: " + mNetworkScanStatus);
            assertWithMessage(
                    "The final scan status is "
                            + mNetworkScanStatus
                            + " with error code "
                            + mErrorCode
                            + ", not ScanCompleted"
                            + " or ScanError with an error code ERROR_MODEM_UNAVAILABLE or"
                            + " ERROR_UNSUPPORTED")
                    .that(isScanStatusValid())
                    .isTrue();
        } finally {
            getAndSetLocationSwitch(isLocationSwitchOn);
        }
    }

    @Test
    public void testRequestNetworkScanLocationOffPass() {
        requestNetworkScanLocationOffHelper(false, true);
    }

    @Test
    public void testRequestNetworkScanLocationOffFail() {
        requestNetworkScanLocationOffHelper(true, true);
    }

    public void requestNetworkScanLocationOffHelper(
            boolean includeBandsAndChannels, boolean useSpecialScanPermission) {
        mNetworkScanRequest = buildNetworkScanRequest(includeBandsAndChannels);

        boolean isLocationSwitchOn = getAndSetLocationSwitch(false);
        try {
            mNetworkScanCallback = new NetworkScanCallbackImpl();
            Message startNetworkScan =
                    mHandler.obtainMessage(EVENT_NETWORK_SCAN_START, useSpecialScanPermission);
            setReady(false);
            startNetworkScan.sendToTarget();
            waitUntilReady();
            if (includeBandsAndChannels) {
                // If we included the bands when location is off, expect a security error and
                // nothing else.
                assertThat(mNetworkScanStatus).isEqualTo(EVENT_SCAN_DENIED);
                return;
            }

            Log.d(TAG, "mNetworkScanStatus: " + mNetworkScanStatus);
            assertWithMessage(
                            "The final scan status is "
                                    + mNetworkScanStatus
                                    + " with error code "
                                    + mErrorCode
                                    + ", not ScanCompleted"
                                    + " or ScanError with an error code ERROR_MODEM_UNAVAILABLE or"
                                    + " ERROR_UNSUPPORTED")
                    .that(isScanStatusValid())
                    .isTrue();
        } finally {
            getAndSetLocationSwitch(isLocationSwitchOn);
        }
    }

    private NetworkScanRequest buildNetworkScanRequest(boolean includeBandsAndChannels) {
        // Make sure that there should be at least one entry.
        List<CellInfo> allCellInfo = getCellInfo();
        List<RadioAccessSpecifier> radioAccessSpecifier = new ArrayList<>();

        if (allCellInfo != null && allCellInfo.size() != 0) {
            // Construct a NetworkScanRequest
            radioAccessSpecifier = getRadioAccessSpecifier(allCellInfo);
            if (!includeBandsAndChannels) {
                radioAccessSpecifier =
                        radioAccessSpecifier.stream()
                                .map(
                                        spec ->
                                                new RadioAccessSpecifier(
                                                        spec.getRadioAccessNetwork(), null, null))
                                .collect(Collectors.toList());
            }
        }

        Log.d(TAG, "number of radioAccessSpecifier: " + radioAccessSpecifier.size());
        if (radioAccessSpecifier.isEmpty()) {
            // Put in some arbitrary bands and channels so that we trip the location check if needed
            int[] fakeBands =
                    includeBandsAndChannels
                            ? new int[] {AccessNetworkConstants.EutranBand.BAND_5}
                            : null;
            int[] fakeChannels = includeBandsAndChannels ? new int[] {2400} : null;

            RadioAccessSpecifier gsm =
                    new RadioAccessSpecifier(
                            AccessNetworkConstants.AccessNetworkType.GERAN,
                            null /* bands */,
                            null /* channels */);
            RadioAccessSpecifier lte =
                    new RadioAccessSpecifier(
                            AccessNetworkConstants.AccessNetworkType.EUTRAN,
                            fakeBands /* bands */,
                            fakeChannels /* channels */);
            RadioAccessSpecifier wcdma =
                    new RadioAccessSpecifier(
                            AccessNetworkConstants.AccessNetworkType.UTRAN,
                            null /* bands */,
                            null /* channels */);
            radioAccessSpecifier.add(gsm);
            radioAccessSpecifier.add(lte);
            radioAccessSpecifier.add(wcdma);
        }
        RadioAccessSpecifier[] radioAccessSpecifierArray =
                new RadioAccessSpecifier[radioAccessSpecifier.size()];
        return new NetworkScanRequest(
                NetworkScanRequest.SCAN_TYPE_ONE_SHOT /* scan type */,
                radioAccessSpecifier.toArray(radioAccessSpecifierArray),
                5 /* search periodicity */,
                SCAN_SEARCH_TIME_SECONDS /* max search time */,
                true /*enable incremental results*/,
                5 /* incremental results periodicity */,
                null /* List of PLMN ids (MCC-MNC) */);
    }

    private List<CellInfo> getCellInfo() {
        CellInfoResultsCallback resultsCallback = new CellInfoResultsCallback();
        mTelephonyManager.requestCellInfoUpdate(r -> r.run(), resultsCallback);
        try {
            resultsCallback.wait(MAX_CELLINFO_WAIT_MILLIS);
        } catch (InterruptedException ex) {
            fail("CellInfoCallback was interrupted: " + ex);
        }
        return resultsCallback.cellInfo;
    }

    @Test
    public void testNetworkScanPermission() {
        PackageManager pm = getContext().getPackageManager();

        List<Integer> specialUids =
                Arrays.asList(Process.SYSTEM_UID, Process.PHONE_UID, Process.SHELL_UID);

        List<PackageInfo> holding =
                pm.getPackagesHoldingPermissions(
                        new String[] {NETWORK_SCAN_PERMISSION},
                        PackageManager.MATCH_DISABLED_COMPONENTS);

        List<Integer> nonSpecialPackages =
                holding.stream()
                        .map(
                                pi -> {
                                    try {
                                        return pm.getPackageUid(pi.packageName, 0);
                                    } catch (PackageManager.NameNotFoundException e) {
                                        return Process.INVALID_UID;
                                    }
                                })
                        .filter(uid -> !specialUids.contains(UserHandle.getAppId(uid)))
                        .collect(Collectors.toList());

        assertWithMessage(
                        "Only one app on the device is allowed to hold the NETWORK_SCAN"
                                + " permission.")
                .that(nonSpecialPackages.size())
                .isAtMost(1);
    }

    private boolean getAndSetLocationSwitch(boolean enabled) {
        CountDownLatch locationChangeLatch = new CountDownLatch(1);
        BroadcastReceiver locationModeChangeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (LocationManager.MODE_CHANGED_ACTION.equals(intent.getAction())
                        && intent.getBooleanExtra(LocationManager.EXTRA_LOCATION_ENABLED, !enabled)
                        == enabled) {
                    locationChangeLatch.countDown();
                }
            }
        };

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity();
        try {
            Context context = InstrumentationRegistry.getContext();
            LocationManager lm = context.getSystemService(
                    LocationManager.class);
            boolean oldLocationOn = lm.isLocationEnabledForUser(
                    UserHandle.of(UserHandle.myUserId()));

            if (enabled != oldLocationOn) {
                context.registerReceiver(locationModeChangeReceiver,
                        new IntentFilter(LocationManager.MODE_CHANGED_ACTION));
                lm.setLocationEnabledForUser(enabled, UserHandle.of(UserHandle.myUserId()));
                try {
                    assertThat(locationChangeLatch.await(LOCATION_SETTING_CHANGE_WAIT_MS,
                            TimeUnit.MILLISECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Log.w(NetworkScanApiTest.class.getSimpleName(),
                            "Interrupted while waiting for location settings change. Test results"
                                    + " may not be accurate.");
                } finally {
                    context.unregisterReceiver(locationModeChangeReceiver);
                }
            }
            return oldLocationOn;
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    private boolean isScanStatusValid() {
        // TODO(b/72162885): test the size of ScanResults is not zero after the blocking bug fixed.
        if ((mNetworkScanStatus == EVENT_NETWORK_SCAN_COMPLETED) && (mScanResults != null)) {
            // Scan complete.
            return true;
        }
        if ((mNetworkScanStatus == EVENT_NETWORK_SCAN_ERROR)
                && ((mErrorCode == NetworkScan.ERROR_MODEM_UNAVAILABLE)
                        || (mErrorCode == NetworkScan.ERROR_UNSUPPORTED))) {
            // Scan error but the error type is allowed.
            return true;
        }
        return false;
    }

    private ArrayList<String> getPlmns() {
        ArrayList<String> mccMncs = new ArrayList<>();
        mccMncs.add("310260");
        mccMncs.add("310120");
        return mccMncs;
    }

    /** To test its constructor and getters. */
    @Test
    public void testNetworkScanRequest_constructorAndGetters() {
        NetworkScanRequest networkScanRequest =
                new NetworkScanRequest(
                        SCAN_TYPE,
                        RADIO_ACCESS_SPECIFIERS,
                        SEARCH_PERIODICITY_SEC,
                        MAX_SEARCH_TIME_SEC,
                        INCREMENTAL_RESULTS,
                        INCREMENTAL_RESULTS_PERIODICITY_SEC,
                        getPlmns());

        assertWithMessage("getScanType() returns wrong value")
                .that(networkScanRequest.getScanType())
                .isEqualTo(SCAN_TYPE);
        assertWithMessage("getSpecifiers() returns wrong value")
                .that(networkScanRequest.getSpecifiers())
                .isEqualTo(RADIO_ACCESS_SPECIFIERS);
        assertWithMessage("getSearchPeriodicity() returns wrong value")
                .that(networkScanRequest.getSearchPeriodicity())
                .isEqualTo(SEARCH_PERIODICITY_SEC);
        assertWithMessage("getMaxSearchTime() returns wrong value")
                .that(networkScanRequest.getMaxSearchTime())
                .isEqualTo(MAX_SEARCH_TIME_SEC);
        assertWithMessage("getIncrementalResults() returns wrong value")
                .that(networkScanRequest.getIncrementalResults())
                .isEqualTo(INCREMENTAL_RESULTS);
        assertWithMessage("getIncrementalResultsPeriodicity() returns wrong value")
                .that(networkScanRequest.getIncrementalResultsPeriodicity())
                .isEqualTo(INCREMENTAL_RESULTS_PERIODICITY_SEC);
        assertWithMessage("getPlmns() returns wrong value")
                .that(networkScanRequest.getPlmns())
                .isEqualTo(getPlmns());
        assertWithMessage("describeContents() returns wrong value")
                .that(networkScanRequest.describeContents())
                .isEqualTo(0);
    }

    /** To test its hashCode method. */
    @Test
    public void testNetworkScanRequestParcel_hashCode() {
        NetworkScanRequest networkScanRequest1 =
                new NetworkScanRequest(
                        SCAN_TYPE,
                        RADIO_ACCESS_SPECIFIERS,
                        SEARCH_PERIODICITY_SEC,
                        MAX_SEARCH_TIME_SEC,
                        INCREMENTAL_RESULTS,
                        INCREMENTAL_RESULTS_PERIODICITY_SEC,
                        getPlmns());

        NetworkScanRequest networkScanRequest2 =
                new NetworkScanRequest(
                        SCAN_TYPE,
                        RADIO_ACCESS_SPECIFIERS,
                        SEARCH_PERIODICITY_SEC,
                        MAX_SEARCH_TIME_SEC,
                        INCREMENTAL_RESULTS,
                        INCREMENTAL_RESULTS_PERIODICITY_SEC,
                        getPlmns());

        NetworkScanRequest networkScanRequest3 =
                new NetworkScanRequest(
                        SCAN_TYPE,
                        null,
                        SEARCH_PERIODICITY_SEC,
                        MAX_SEARCH_TIME_SEC,
                        false,
                        0,
                        getPlmns());

        assertWithMessage("hashCode() returns different hash code for same objects")
                .that(networkScanRequest1.hashCode())
                .isEqualTo(networkScanRequest2.hashCode());
        assertWithMessage("hashCode() returns same hash code for different objects")
                .that(networkScanRequest1.hashCode())
                .isNotEqualTo(networkScanRequest3.hashCode());
    }

    /** To test its comparison method. */
    @Test
    public void testNetworkScanRequestParcel_equals() {
        NetworkScanRequest networkScanRequest1 =
                new NetworkScanRequest(
                        SCAN_TYPE,
                        RADIO_ACCESS_SPECIFIERS,
                        SEARCH_PERIODICITY_SEC,
                        MAX_SEARCH_TIME_SEC,
                        INCREMENTAL_RESULTS,
                        INCREMENTAL_RESULTS_PERIODICITY_SEC,
                        getPlmns());

        NetworkScanRequest networkScanRequest2 =
                new NetworkScanRequest(
                        SCAN_TYPE,
                        RADIO_ACCESS_SPECIFIERS,
                        SEARCH_PERIODICITY_SEC,
                        MAX_SEARCH_TIME_SEC,
                        INCREMENTAL_RESULTS,
                        INCREMENTAL_RESULTS_PERIODICITY_SEC,
                        getPlmns());

        assertThat(networkScanRequest1).isEqualTo(networkScanRequest2);

        networkScanRequest2 =
                new NetworkScanRequest(
                        SCAN_TYPE,
                        RADIO_ACCESS_SPECIFIERS,
                        SEARCH_PERIODICITY_SEC,
                        MAX_SEARCH_TIME_SEC,
                        INCREMENTAL_RESULTS,
                        INCREMENTAL_RESULTS_PERIODICITY_SEC,
                        null /* List of PLMN ids (MCC-MNC) */);
        assertThat(networkScanRequest1).isNotEqualTo(networkScanRequest2);
    }

    /** To test its writeToParcel and createFromParcel methods. */
    @Test
    public void testNetworkScanRequestParcel_parcel() {
        NetworkScanRequest networkScanRequest =
                new NetworkScanRequest(
                        SCAN_TYPE,
                        null /* Radio Access Specifier */,
                        SEARCH_PERIODICITY_SEC,
                        MAX_SEARCH_TIME_SEC,
                        INCREMENTAL_RESULTS,
                        INCREMENTAL_RESULTS_PERIODICITY_SEC,
                        getPlmns());

        Parcel p = Parcel.obtain();
        networkScanRequest.writeToParcel(p, 0);
        p.setDataPosition(0);
        NetworkScanRequest newnsr = NetworkScanRequest.CREATOR.createFromParcel(p);
        assertThat(networkScanRequest).isEqualTo(newnsr);
    }
}
