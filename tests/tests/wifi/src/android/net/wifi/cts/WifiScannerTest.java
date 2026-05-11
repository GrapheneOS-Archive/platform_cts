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

package android.net.wifi.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.app.UiAutomation;
import android.content.Context;
import android.location.LocationManager;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiScanner;
import android.net.wifi.WifiScanner.ScanData;
import android.net.wifi.WifiSsid;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerExecutor;
import android.os.HandlerThread;
import android.os.Parcel;
import android.os.Process;
import android.os.SystemClock;
import android.os.WorkSource;
import android.platform.test.annotations.AppModeFull;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiLevelUtil;
import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.ShellIdentityUtils;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

@RunWith(AndroidJUnit4.class)
@AppModeFull(reason = "Cannot get WifiManager in instant app mode")
public class WifiScannerTest extends WifiJUnit4TestBase {

    public static String TAG = "WifiScannerTest";
    private static Context sContext;
    private static WifiScanner sWifiScanner;
    private static final String DUMMY_SSID = "blahblah";
    private static final long TEST_WAIT_DURATION_MS = 5000;
    private static final int POLL_WAIT_MSEC = 60;
    private static final String TEST_SSID = "TEST_SSID";
    public static final String TEST_BSSID = "04:ac:fe:45:34:10";
    public static final String TEST_CAPS = "CCMP";
    public static final int TEST_LEVEL = -56;
    public static final int TEST_FREQUENCY = 2412;
    public static final long TEST_TIMESTAMP = 4660L;
    private static final int BATCH_SCAN_PERIOD_MILLIS = 10 * 1000;
    private static final int BATCH_SCAN_PERIOD_DELTA_MILLIS = 5 * 1000;
    private static final int BATCH_SCAN_POOL_TIME_MILLIS = 60 * 1000;
    private static final int BATCH_SCAN_EXPONENTIAL_MAX_PERIOD_MILLIS = 50 * 1000;
    private static final int BATCH_SCAN_EXPONENTIAL_POOL_TIME_MILLIS = 180 * 1000;
    private static final int ENABLE_WIFI_TIMEOUT_MILLIS = 10 * 1000;
    private static final int ONE_SHOT_SCAN_MAX_CACHE_TIME_MILLIS = 5 * 1000;
    // Allows a larger timeout as new scans may need to wait until current wifi scan finishes.
    private static final int ONE_SHOT_SCAN_TIMEOUT_TIME_MILLIS = 10 * 1000;
    // Retry a couple of times for one shot scan.
    private static final int ONE_SHOT_SCAN_RETRY_TIMES = 3;

    private final Object mLock = new Object();
    private boolean mCachedScanDataReturned = false;
    private WifiManager mWifiManager;
    private WifiScanner.ScanSettings mScanSettings;
    private LocationManager mLocationManager;
    private final HandlerThread mHandlerThread = new HandlerThread("WifiScannerTest");
    protected final Executor mExecutor;
    {
        mHandlerThread.start();
        mExecutor = new HandlerExecutor(new Handler(mHandlerThread.getLooper()));
    }

    @Before
    public void setUp() throws Exception {
        sContext = InstrumentationRegistry.getInstrumentation().getContext();
        sWifiScanner =  sContext.getSystemService(WifiScanner.class);
        if (ApiLevelUtil.isAtLeast(Build.VERSION_CODES.VANILLA_ICE_CREAM)) {
            Assert.assertNotNull("WifiScanner should not be null", sWifiScanner);
        }
        mWifiManager = sContext.getSystemService(WifiManager.class);
        Assert.assertNotNull("WifiManager should not be null", mWifiManager);
        mScanSettings = new WifiScanner.ScanSettings();
        mScanSettings.band =
                ApiLevelUtil.isAtLeast(Build.VERSION_CODES.R)
                        ? WifiScanner.WIFI_BAND_24_5_WITH_DFS_6_GHZ
                        : WifiScanner.WIFI_BAND_BOTH_WITH_DFS;

        // Enable location since WifiScanner requires it to be on.
        mLocationManager = sContext.getSystemService(LocationManager.class);
        Assert.assertNotNull("LocationManager should not be null", mLocationManager);
        if (!mLocationManager.isLocationEnabled()) {
            setLocationModeEnabled(mLocationManager, true);
        }
        // Enable scan always available since WifiScanner requires it to be on
        if (!mWifiManager.isScanAlwaysAvailable()) {
            setWifiScanningEnabled(mWifiManager, true);
        }
        // Disable wifi since WifiScanner only needs the device to be scan only mode.
        // Keeping wifi on, will result in connection events messing with scans.
        if (mWifiManager.isWifiEnabled()) {
            assertTrue("Wifi should be disabled", setWifiEnabled(mWifiManager, false));
        }
    }

    @After
    public void tearDown() throws Exception {}

    // Enable/Disable WiFi. Wait for WiFi state becoming expected before returning.
    private static boolean setWifiEnabled(WifiManager wifiManager, boolean enable) {
        ShellIdentityUtils.invokeWithShellPermissions(() -> wifiManager.setWifiEnabled(enable));
        try {
            PollingCheck.check(
                    "Wifi state not change",
                    ENABLE_WIFI_TIMEOUT_MILLIS,
                    () -> wifiManager.isWifiEnabled() == enable);
        } catch (Exception e) {
        }
        // Returns whether the current wifi state is expected.
        return wifiManager.isWifiEnabled() == enable;
    }

    private static void setWifiScanningEnabled(WifiManager wifiManager, boolean enable) {
        ShellIdentityUtils.invokeWithShellPermissions(
                () -> wifiManager.setScanAlwaysAvailable(enable));
        try {
            PollingCheck.check(
                    "Wifi scanning did not change",
                    ENABLE_WIFI_TIMEOUT_MILLIS,
                    () -> wifiManager.isScanAlwaysAvailable() == enable);
        } catch (Exception e) {
        }
    }

    private static void setLocationModeEnabled(LocationManager locationManager, boolean enabled) {
        ShellIdentityUtils.invokeWithShellPermissions(
                () -> locationManager.setLocationEnabledForUser(enabled, Process.myUserHandle()));
        try {
            PollingCheck.check(
                    "Location did not change",
                    ENABLE_WIFI_TIMEOUT_MILLIS,
                    () -> locationManager.isLocationEnabled() == enabled);
        } catch (Exception e) {
        }
    }

    private static WifiScanner.ScanSettings createRequest(WifiScanner.ChannelSpec[] channels,
            int period, int batch, int bssidsPerScan, int reportEvents) {
        WifiScanner.ScanSettings request = new WifiScanner.ScanSettings();
        request.band = WifiScanner.WIFI_BAND_UNSPECIFIED;
        request.channels = channels;
        request.periodInMs = period;
        request.numBssidsPerScan = bssidsPerScan;
        request.maxScansToCache = batch;
        request.reportEvents = reportEvents;
        return request;
    }

    private static WifiScanner.ScanSettings createRequest(int type, int band, int period, int batch,
            int bssidsPerScan, int reportEvents) {
        return createRequest(WifiScanner.SCAN_TYPE_HIGH_ACCURACY, band, period, 0, 0,
                batch, bssidsPerScan, reportEvents);
    }

    private static WifiScanner.ScanSettings createRequest(int band, int period, int batch,
            int bssidsPerScan, int reportEvents) {
        return createRequest(WifiScanner.SCAN_TYPE_HIGH_ACCURACY, band, period, 0, 0, batch,
                bssidsPerScan, reportEvents);
    }

    private static WifiScanner.ScanSettings createRequest(int type, int band, int period,
            int maxPeriod, int stepCount, int batch, int bssidsPerScan, int reportEvents) {
        WifiScanner.ScanSettings request = new WifiScanner.ScanSettings();
        request.type = type;
        request.band = band;
        request.channels = null;
        request.periodInMs = period;
        request.maxPeriodInMs = maxPeriod;
        request.stepCount = stepCount;
        request.numBssidsPerScan = bssidsPerScan;
        request.maxScansToCache = batch;
        request.reportEvents = reportEvents;
        return request;
    }

    /**
     * Verify WifiScanner ScanSettings setVendorIes() and getVendorIes() methods.
     * Test ScanSettings object being serialized and deserialized while vendorIes keeping the
     * values unchanged.
     */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    public void testVendorIesParcelable() throws Exception {
        WifiScanner.ScanSettings requestSettings = createRequest(
                WifiScanner.WIFI_BAND_BOTH_WITH_DFS, 0,
                0, 20, WifiScanner.REPORT_EVENT_AFTER_EACH_SCAN);
        List<ScanResult.InformationElement> vendorIesList = new ArrayList<>();
        ScanResult.InformationElement vendorIe1 = new ScanResult.InformationElement(221, 0,
                new byte[]{0x00, 0x50, (byte) 0xf2, 0x08, 0x11, 0x22, 0x33});
        ScanResult.InformationElement vendorIe2 = new ScanResult.InformationElement(221, 0,
                new byte[]{0x00, 0x50, (byte) 0xf2, 0x08, (byte) 0xaa, (byte) 0xbb, (byte) 0xcc});
        vendorIesList.add(vendorIe1);
        vendorIesList.add(vendorIe2);
        requestSettings.setVendorIes(vendorIesList);
        assertEquals(vendorIesList, requestSettings.getVendorIes());

        Parcel parcel = Parcel.obtain();
        requestSettings.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        assertThat(
                WifiScanner.ScanSettings.CREATOR.createFromParcel(parcel).getVendorIes()).isEqualTo(
                requestSettings.getVendorIes());
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    public void testPnoSettings() throws Exception {
        android.net.wifi.nl80211.PnoSettings pnoSettings =
                new android.net.wifi.nl80211.PnoSettings();
        pnoSettings.setScanIterations(3);
        pnoSettings.setScanIntervalMultiplier(4);
        assertEquals(3, pnoSettings.getScanIterations());
        assertEquals(4, pnoSettings.getScanIntervalMultiplier());
    }

    @Test
    public void testParcelableScanData() {
        ScanResult scanResult = new ScanResult();
        scanResult.SSID = TEST_SSID;
        scanResult.setWifiSsid(WifiSsid.fromBytes(TEST_SSID.getBytes(StandardCharsets.UTF_8)));
        scanResult.BSSID = TEST_BSSID;
        scanResult.capabilities = TEST_CAPS;
        scanResult.level = TEST_LEVEL;
        scanResult.frequency = TEST_FREQUENCY;
        scanResult.timestamp = TEST_TIMESTAMP;

        WifiScanner.ScanData scanData = new WifiScanner.ScanData(0, 0,
                new ScanResult[]{scanResult});
        WifiScanner.ParcelableScanData parcelableScanData = new WifiScanner
                .ParcelableScanData(new WifiScanner.ScanData[]{scanData});
        WifiScanner.ScanData[] result = parcelableScanData.getResults();
        assertThat(result.length).isEqualTo(1);
        ScanResult scanResult1 = result[0].getResults()[0];

        assertThat(scanResult1.SSID).isEqualTo(TEST_SSID);
        assertThat(scanResult1.getWifiSsid()).isEqualTo(scanResult.getWifiSsid());
        assertThat(scanResult1.BSSID).isEqualTo(TEST_BSSID);
        assertThat(scanResult1.capabilities).isEqualTo(TEST_CAPS);
        assertThat(scanResult1.level).isEqualTo(TEST_LEVEL);
        assertThat(scanResult1.frequency).isEqualTo(TEST_FREQUENCY);
        assertThat(scanResult1.timestamp).isEqualTo(TEST_TIMESTAMP);
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testGetCachedScanData() throws Exception {
        assumeTrue(WifiFeature.isWifiSupported(sContext));
        mCachedScanDataReturned = false;
        Consumer<ScanData> listener = new Consumer<ScanData>() {
            @Override
            public void accept(ScanData scanData) {
                synchronized (mLock) {
                    mCachedScanDataReturned = true;
                    mLock.notify();
                }
            }
        };
        assertThrows(SecurityException.class,
                () -> sWifiScanner.getCachedScanData(mExecutor, listener));
        // null executor
        assertThrows("null executor should trigger exception", NullPointerException.class,
                () -> sWifiScanner.getCachedScanData(null, listener));
        // null listener
        assertThrows("null listener should trigger exception", NullPointerException.class,
                () -> sWifiScanner.getCachedScanData(mExecutor, null));

        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();

        try {
            uiAutomation.adoptShellPermissionIdentity();
            sWifiScanner.getCachedScanData(mExecutor, listener);
            long timeout = System.currentTimeMillis() + TEST_WAIT_DURATION_MS;
            synchronized (mLock) {
                while (System.currentTimeMillis() < timeout && !mCachedScanDataReturned) {
                    mLock.wait(POLL_WAIT_MSEC);
                }
            }
            assertTrue(mCachedScanDataReturned);
        } catch (UnsupportedOperationException ex) {
            // Expected if the device does not support this API
        } catch (Exception e) {
            fail("getCachedScanData unexpected Exception " + e);
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Implementation of {@link WifiScanner.ScanListener} used for one-shot(none full results) or
     * batch scans.
     */
    public static class WifiScanListener implements WifiScanner.ScanListener {
        private CountDownLatch mCountDownLatch = new CountDownLatch(1);
        private ScanData[] mScanData;
        public boolean onFailureCalled = false;
        public boolean onSuccessCalled = false;

        @Override
        public void onSuccess() {
            Log.d(TAG, "onSuccess called");
            onSuccessCalled = true;
        }

        @Override
        public void onPeriodChanged(int periodInMs) {} // Ignore period change.

        @Override
        public void onFailure(int reason, String description) {
            Log.d(TAG, "onFailure called: " + reason + ", " + description);
            onFailureCalled = true;
        }

        @Override
        public void onResults(ScanData[] scanData) {
            Log.d(TAG, "onResults called");
            mScanData = scanData;
            mCountDownLatch.countDown();
        }

        @Override
        public void onFullResult(ScanResult fullScanResult) {} // Ignore full scan results.

        /**
         * Wait for scan results to come back. Returns {@code false} if scan results haven't been
         * received after {@code timeoutMillis}.
         */
        public boolean await(int timeoutMillis) {
            try {
                return mCountDownLatch.await(timeoutMillis, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Log.d(TAG, "interrupted in await", e);
                return false;
            }
        }

        /** Resets internal variables */
        public void reset() {
            onSuccessCalled = false;
            onFailureCalled = false;
            mCountDownLatch = new CountDownLatch(1);
        }

        public ScanData[] getScanData() {
            return mScanData;
        }
    }

    // Cause the thread to sleep. Don't throw Exceptions.
    private void sleep(int millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Log.d(TAG, "sleep interrupted");
        }
    }

    // Verify scan timestamps in results are within [scanStartMillis, scanEndMillis].
    private void verifyScanTimestamp(long startMicros, long stopMicros, ScanResult[] results) {
        if (results.length == 0) {
            return;
        }
        for (ScanResult result : results) {
            assertTrue(
                    "device observed time "
                            + result.timestamp
                            + " outside of ["
                            + startMicros
                            + ", "
                            + stopMicros
                            + "]",
                    result.timestamp >= startMicros && result.timestamp <= stopMicros);
        }
    }

    /**
     * Test batching scans. Ensure timestamps of each scan are in order and within
     * BATCH_SCAN_INTERVAL_PERIOD_MILLIS of the scan interval.
     */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testBatchScanTimestamp() {
        assumeTrue(WifiFeature.isWifiSupported(sContext));
        WifiScanner.ScanSettings requestSettings =
                createRequest(
                        WifiScanner.WIFI_BAND_BOTH_WITH_DFS,
                        BATCH_SCAN_PERIOD_MILLIS,
                        5,
                        20,
                        WifiScanner.REPORT_EVENT_AFTER_BUFFER_FULL);
        WifiScanListener scanListener = new WifiScanListener();

        long batchStartMicros = SystemClock.elapsedRealtime() * 1000;
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        try {
            uiAutomation.adoptShellPermissionIdentity();
            sWifiScanner.startBackgroundScan(requestSettings, scanListener);
            long timeout = System.currentTimeMillis() + 10000;
            synchronized (mLock) {
                try {
                    // Wait for either onSuccess or onFailure to get called
                    while (System.currentTimeMillis() < timeout
                            && !scanListener.onFailureCalled
                            && !scanListener.onSuccessCalled) {
                        mLock.wait(POLL_WAIT_MSEC);
                    }
                } catch (InterruptedException e) {
                    return;
                }
            }
            // Batched scan is optional, allow devices to skip the test if they don't support it.
            if (scanListener.onFailureCalled) {
                Log.w(TAG, "Batched scan failed, skipping test");
                return;
            }
            sleep(BATCH_SCAN_POOL_TIME_MILLIS);
            assertTrue(sWifiScanner.getScanResults());
            boolean isScanResultsReceived = scanListener.await(10000);
            if (!isScanResultsReceived) {
                Log.w(
                        TAG,
                        "Batched scan failed - Didn't receive scan results in "
                                + BATCH_SCAN_POOL_TIME_MILLIS
                                + "ms"
                                + " skipping test");
                return;
            }
            sWifiScanner.stopBackgroundScan(scanListener);

            long prevScanMaxTimestamp = 0;
            int i = 0;
            ScanData[] scanDataArray = scanListener.getScanData();
            for (ScanData scanData : scanDataArray) {
                // Verify order of scans.
                long currScanMaxTimestamp = 0;
                for (ScanResult result : scanData.getResults()) {
                    assertTrue(
                            "scan timestamp out of order", result.timestamp > prevScanMaxTimestamp);
                    if (result.timestamp > currScanMaxTimestamp) {
                        currScanMaxTimestamp = result.timestamp;
                    }
                }
                prevScanMaxTimestamp = currScanMaxTimestamp;

                // Verify scans are within delta.
                long scanStartMicros =
                        batchStartMicros + (BATCH_SCAN_PERIOD_MILLIS * 1000 * (long) i);
                long scanEndMicros = scanStartMicros + (BATCH_SCAN_PERIOD_DELTA_MILLIS * 1000);
                verifyScanTimestamp(scanStartMicros, scanEndMicros, scanData.getResults());
                i += 1;
            }
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Ensure timestamps of each batch scan are within BATCH_SCAN_PERIOD_DELTA_MILLIS of the
     * exponential scan period.
     */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testBatchScanTimestampExponential() {
        assumeTrue(WifiFeature.isWifiSupported(sContext));
        WifiScanner.ScanSettings requestSettings =
                createRequest(
                        WifiScanner.WIFI_BAND_BOTH_WITH_DFS,
                        BATCH_SCAN_EXPONENTIAL_MAX_PERIOD_MILLIS,
                        5,
                        20,
                        WifiScanner.REPORT_EVENT_AFTER_BUFFER_FULL);
        requestSettings.stepCount = 1;
        WifiScanListener scanListener = new WifiScanListener();

        long batchStartMicros = SystemClock.elapsedRealtime() * 1000;
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        try {
            uiAutomation.adoptShellPermissionIdentity();
            sWifiScanner.startBackgroundScan(requestSettings, scanListener);
            long timeout = System.currentTimeMillis() + 10000;
            synchronized (mLock) {
                try {
                    // Wait for either onSuccess or onFailure to get called
                    while (System.currentTimeMillis() < timeout
                            && !scanListener.onFailureCalled
                            && !scanListener.onSuccessCalled) {
                        mLock.wait(POLL_WAIT_MSEC);
                    }
                } catch (InterruptedException e) {
                    return;
                }
            }
            // Batched scan is optional, allow devices to skip the test if they don't support it.
            if (scanListener.onFailureCalled) {
                Log.w(TAG, "Batched scan failed, skipping test");
                return;
            }
            sleep(BATCH_SCAN_EXPONENTIAL_POOL_TIME_MILLIS);
            // Batched scan is optional, allow devices to skip the test if they don't support it.
            if (scanListener.onFailureCalled) {
                Log.w(TAG, "Batched scan failed, skipping test");
                return;
            }
            assertTrue(sWifiScanner.getScanResults());
            boolean isScanResultsReceived = scanListener.await(10000);
            if (!isScanResultsReceived) {
                Log.w(
                        TAG,
                        "Batched scan failed - Didn't receive scan results in "
                                + BATCH_SCAN_POOL_TIME_MILLIS
                                + "ms"
                                + " skipping test");
                return;
            }
            sWifiScanner.stopBackgroundScan(scanListener);

            long scanStartMicros = batchStartMicros;
            long scanPeriodMillis = BATCH_SCAN_PERIOD_MILLIS;
            ScanData[] scanDataArray = scanListener.getScanData();
            for (ScanData scanData : scanDataArray) {
                long scanEndMicros = scanStartMicros + (BATCH_SCAN_PERIOD_DELTA_MILLIS * 1000);
                verifyScanTimestamp(scanStartMicros, scanEndMicros, scanData.getResults());
                scanStartMicros += scanPeriodMillis * 1000;
                scanPeriodMillis *= 2;
                if (scanPeriodMillis > BATCH_SCAN_EXPONENTIAL_MAX_PERIOD_MILLIS) {
                    scanPeriodMillis = BATCH_SCAN_EXPONENTIAL_MAX_PERIOD_MILLIS;
                }
            }
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /** Ensure results for the correct band are returned when specified. */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testBatchScanCorrectBandResults() {
        assumeTrue(WifiFeature.isWifiSupported(sContext));
        WifiScanner.ScanSettings requestSettings =
                createRequest(
                        WifiScanner.WIFI_BAND_24_GHZ,
                        BATCH_SCAN_PERIOD_MILLIS,
                        5,
                        20,
                        WifiScanner.REPORT_EVENT_AFTER_BUFFER_FULL);
        WifiScanListener mScanListener24GHz = new WifiScanListener();
        WifiScanListener mScanListener5GHz = new WifiScanListener();
        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        try {
            uiAutomation.adoptShellPermissionIdentity();
            sWifiScanner.startBackgroundScan(requestSettings, mScanListener24GHz);
            long timeout = System.currentTimeMillis() + 10000;
            synchronized (mLock) {
                try {
                    // Wait for either onSuccess or onFailure to get called
                    while (System.currentTimeMillis() < timeout
                            && !mScanListener24GHz.onFailureCalled
                            && !mScanListener24GHz.onSuccessCalled) {
                        mLock.wait(POLL_WAIT_MSEC);
                    }
                } catch (InterruptedException e) {
                    return;
                }
            }
            // Batched scan is optional, allow devices to skip the test if they don't support it.
            if (mScanListener24GHz.onFailureCalled) {
                Log.w(TAG, "Batched scan failed, skipping test");
                return;
            }
            sleep(BATCH_SCAN_POOL_TIME_MILLIS);
            assertTrue(sWifiScanner.getScanResults());
            boolean isScanResultsReceived = mScanListener24GHz.await(10000);
            if (!isScanResultsReceived) {
                Log.w(
                        TAG,
                        "2.4GHz Batched scan failed - Didn't receive scan results in "
                                + BATCH_SCAN_POOL_TIME_MILLIS
                                + "ms"
                                + " skipping test");
                return;
            }
            sWifiScanner.stopBackgroundScan(mScanListener24GHz);
            ScanData[] scanDataArray24GHz = mScanListener24GHz.getScanData();

            for (ScanData scanData : scanDataArray24GHz) {
                for (ScanResult result : scanData.getResults()) {
                    assertTrue(
                            "Non 2.4GHz result returned to 2.4GHz listener",
                            result.frequency >= 2400 && result.frequency <= 2500);
                }
            }

            requestSettings.band = WifiScanner.WIFI_BAND_5_GHZ;
            sWifiScanner.startBackgroundScan(requestSettings, mScanListener5GHz);
            timeout = System.currentTimeMillis() + 10000;
            synchronized (mLock) {
                try {
                    // Wait for either onSuccess or onFailure to get called
                    while (System.currentTimeMillis() < timeout
                            && !mScanListener5GHz.onFailureCalled
                            && !mScanListener5GHz.onSuccessCalled) {
                        mLock.wait(POLL_WAIT_MSEC);
                    }
                } catch (InterruptedException e) {
                    return;
                }
            }
            // Batched scan is optional, allow devices to skip the test if they don't support it.
            if (mScanListener5GHz.onFailureCalled) {
                Log.w(TAG, "Batched scan failed, skipping test");
                return;
            }
            sleep(BATCH_SCAN_POOL_TIME_MILLIS);
            assertTrue(sWifiScanner.getScanResults());
            isScanResultsReceived = mScanListener5GHz.await(10000);
            if (!isScanResultsReceived) {
                Log.w(
                        TAG,
                        "5GHz Batched scan failed - Didn't receive scan results in "
                                + BATCH_SCAN_POOL_TIME_MILLIS
                                + "ms"
                                + " skipping test");
                return;
            }
            sWifiScanner.stopBackgroundScan(mScanListener5GHz);

            ScanData[] scanDataArray5GHz = mScanListener5GHz.getScanData();
            for (ScanData scanData : scanDataArray5GHz) {
                for (ScanResult result : scanData.getResults()) {
                    assertTrue(
                            "Non 5GHz result returned to 5GHz listener",
                            result.frequency >= 4900 && result.frequency <= 5900);
                }
            }
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Ensure that the correct band results are returned to a client scanning 2.4GHz and a different
     * client scanning 5GHz.
     */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testBatchScanMultipleClientsDifferentBand() {
        assumeTrue(WifiFeature.isWifiSupported(sContext));
        WifiScanner.ScanSettings requestSettings =
                createRequest(
                        WifiScanner.WIFI_BAND_BOTH_WITH_DFS,
                        BATCH_SCAN_PERIOD_MILLIS,
                        5,
                        20,
                        WifiScanner.REPORT_EVENT_AFTER_BUFFER_FULL);
        WifiScanListener mScanListener24GHz = new WifiScanListener();
        WifiScanListener mScanListener5GHz = new WifiScanListener();

        UiAutomation uiAutomation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        try {
            uiAutomation.adoptShellPermissionIdentity();
            requestSettings.band = WifiScanner.WIFI_BAND_24_GHZ;
            sWifiScanner.startBackgroundScan(requestSettings, mScanListener24GHz);
            requestSettings.band = WifiScanner.WIFI_BAND_5_GHZ;
            sWifiScanner.startBackgroundScan(requestSettings, mScanListener5GHz);
            long timeout = System.currentTimeMillis() + 10000;
            synchronized (mLock) {
                try {
                    // Wait for either onSuccess or onFailure to get called
                    while (System.currentTimeMillis() < timeout
                            && !mScanListener24GHz.onFailureCalled
                            && !mScanListener24GHz.onSuccessCalled) {
                        mLock.wait(POLL_WAIT_MSEC);
                    }
                } catch (InterruptedException e) {
                    return;
                }
            }
            // Batched scan is optional, allow devices to skip the test if they don't support it.
            // Batched scan is optional, allow devices to skip the test if they don't support it.
            if (mScanListener24GHz.onFailureCalled || mScanListener5GHz.onFailureCalled) {
                Log.w(TAG, "Batched scan failed, skipping test");
                return;
            }
            sleep(BATCH_SCAN_POOL_TIME_MILLIS);
            assertTrue(sWifiScanner.getScanResults());
            boolean isScanResultsReceived = mScanListener24GHz.await(10000);
            if (!isScanResultsReceived) {
                Log.w(
                        TAG,
                        "2.4GHz Batched scan failed - Didn't receive scan results in "
                                + BATCH_SCAN_POOL_TIME_MILLIS
                                + "ms"
                                + " skipping test");
                return;
            }
            sWifiScanner.stopBackgroundScan(mScanListener24GHz);
            isScanResultsReceived = mScanListener5GHz.await(10000);
            if (!isScanResultsReceived) {
                Log.w(
                        TAG,
                        "5GHz Batched scan failed - Didn't receive scan results in "
                                + BATCH_SCAN_POOL_TIME_MILLIS
                                + "ms"
                                + " skipping test");
                return;
            }
            sWifiScanner.stopBackgroundScan(mScanListener5GHz);

            ScanData[] scanDataArray24GHz = mScanListener24GHz.getScanData();
            for (ScanData scanData : scanDataArray24GHz) {
                for (ScanResult result : scanData.getResults()) {
                    assertTrue(
                            "Non 2.4GHz result returned to 2.4GHz listener",
                            result.frequency >= 2400 && result.frequency <= 2500);
                }
            }
            ScanData[] scanDataArray5GHz = mScanListener5GHz.getScanData();
            for (ScanData scanData : scanDataArray5GHz) {
                for (ScanResult result : scanData.getResults()) {
                    assertTrue(
                            "Non 5GHz result returned to 5GHz listener",
                            result.frequency >= 4900 && result.frequency <= 5900);
                }
            }
        } finally {
            uiAutomation.dropShellPermissionIdentity();
        }
    }

    /** Test one shot wifi scanner scans when 6Ghz Reduced Neighbor Report is enabled. */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void test6GhzRnrScan() {
        mScanSettings.setRnrSetting(WifiScanner.WIFI_RNR_ENABLED);
        assertEquals(
                "RnrSetting should equal WifiScanner.WIFI_RNR_ENABLED",
                WifiScanner.WIFI_RNR_ENABLED,
                mScanSettings.getRnrSetting());
        oneShotScanSuccess(new WifiScanListener());
    }

    /**
     * Test one shot wifi scanner scans when only 6Ghz Preferred Scanning Channels need to be
     * scanned.
     */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void test6GhzPscChannelsOnlyScan() {
        mScanSettings.set6GhzPscOnlyEnabled(true);
        assertTrue("6GhzPsc should be enabled", mScanSettings.is6GhzPscOnlyEnabled());
        mScanSettings.band = WifiScanner.WIFI_BAND_24_5_WITH_DFS_6_GHZ;
        oneShotScanSuccess(new WifiScanListener());
    }

    /** Test WifiScanning#isScanning can be called. */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testIsScanningCallable() {
        // Simply verify the API can be called. Since scanning can happen any time it's not
        // possible to test for an exact value.
        ShellIdentityUtils.invokeWithShellPermissions(() -> sWifiScanner.isScanning());
    }

    /**
     * Test one shot wifi scanner scans, using {@link WifiScanner.REPORT_EVENT_FULL_SCAN_RESULT}.
     * Verify scan results are sorted chronologically.
     */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testOneShotScanTimestamp() {
        mScanSettings.reportEvents = WifiScanner.REPORT_EVENT_FULL_SCAN_RESULT;
        WifiScanListener oneShotScanListener = new WifiScanListener();

        long scanStartMicros = SystemClock.elapsedRealtime() * 1000;
        oneShotScanSuccess(oneShotScanListener);
        long scanStopMicros = SystemClock.elapsedRealtime() * 1000;
        long earliestScanResultMicros =
                scanStartMicros - ONE_SHOT_SCAN_MAX_CACHE_TIME_MILLIS * 1000;

        ScanData[] scanData = oneShotScanListener.getScanData();
        assertEquals("should receive exactly one scan data for one shot scan", 1, scanData.length);
        verifyScanTimestamp(earliestScanResultMicros, scanStopMicros, scanData[0].getResults());
    }

    /**
     * Test one shot limited channel scans using {@link WifiScanner.REPORT_EVENT_FULL_SCAN_RESULT}.
     * Verify only selected channels are scanned.
     */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testOneShotScanChannels() {
        // Do a full channel scan to gather visible wifi information.
        mScanSettings.reportEvents = WifiScanner.REPORT_EVENT_FULL_SCAN_RESULT;
        WifiScanListener listener = new WifiScanListener();
        oneShotScanSuccess(listener);
        ScanResult[] results = listener.getScanData()[0].getResults();
        Set<Integer> frequencies = new HashSet<>();
        for (ScanResult result : results) {
            frequencies.add(result.frequency);
        }

        Arrays.sort(results, new RssiComparator());
        // Limit scan to one channel and make sure the selected channel scan finds some results.
        WifiScanner.ChannelSpec selectedChannel = new WifiScanner.ChannelSpec(results[0].frequency);
        mScanSettings.band = WifiScanner.WIFI_BAND_UNSPECIFIED;
        mScanSettings.channels = new WifiScanner.ChannelSpec[] {selectedChannel};

        // Reset the listener to avoid being polluted by previous scan data.
        listener = new WifiScanListener();
        oneShotScanSuccess(listener);
        ScanData data = listener.getScanData()[0];
        for (ScanResult result : data.getResults()) {
            // Ensure only selected channels are scanned.
            assertEquals(
                    "should only found Aps on selected channel",
                    selectedChannel.frequency,
                    result.frequency);
        }
        assertEquals(0, data.getFlags());
        assertEquals(0, data.getId());
    }

    /** Test one shot limited channel scans using a worksource to blame another app. */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testOneShotScanWithHiddenNetworks() {
        // Do a full channel scan to gather visible wifi information.
        mScanSettings.reportEvents = WifiScanner.REPORT_EVENT_FULL_SCAN_RESULT;
        mScanSettings.hiddenNetworks.add(new WifiScanner.ScanSettings.HiddenNetwork(DUMMY_SSID));
        WifiScanListener listener = new WifiScanListener();
        oneShotScanFailure(listener);
    }

    /** Test one shot limited channel scans using a worksource to blame another app. */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testOneShotScanWithWorkSource() {
        // Trigger a scan using the list of retrieved channels.
        mScanSettings.reportEvents = WifiScanner.REPORT_EVENT_FULL_SCAN_RESULT;
        mScanSettings.band = WifiScanner.WIFI_BAND_BOTH_WITH_DFS;
        WifiScanListener listener = new WifiScanListener();
        oneShotScanSuccess(listener, new WorkSource(Process.WIFI_UID));
    }

    /**
     * Test one shot scans with {@link WifiScanner.ScanSettings#ignoreLocationSettings} set when
     * wifi is completely off. This scan request should cause a wifi turn on to process the scan.
     */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void testScanWithIgnoreLocationSettingsScanLocationAndWifiIsOff() throws Exception {
        assertFalse(mWifiManager.isWifiEnabled());
        setWifiScanningEnabled(mWifiManager, false);
        setLocationModeEnabled(mLocationManager, false);

        try {
            // Add sleep to ensure Wifi service processed the location mode change
            Thread.sleep(2000);
        } catch (InterruptedException e) { }
        // Trigger a regular scan, should fail.
        WifiScanListener listener = new WifiScanListener();
        oneShotScanFailure(listener);

        // Now trigger a scan with ignoreLocationSettingsSet, should succeed.
        mScanSettings.ignoreLocationSettings = true;
        listener = new WifiScanListener();
        oneShotScanSuccess(listener);
    }

    private class RssiComparator implements Comparator<ScanResult> {
        @Override
        public int compare(ScanResult lhs, ScanResult rhs) {
            return rhs.level - lhs.level;
        }
    }

    // Start and stop one shot scan. Blocks until scan results are obtained.
    private void oneShotScanSuccess(WifiScanListener listener) {
        oneShotScanSuccess(listener, null);
    }

    // Start and stop one shot scan. Blocks until scan results are obtained.
    private void oneShotScanSuccess(WifiScanListener listener, WorkSource ws) {
        boolean onResultsCalled = false;
        boolean success = false;
        for (int i = 0; i < ONE_SHOT_SCAN_RETRY_TIMES && !success; ++i) {
            listener.reset(); // reset state for each scan retry.
            if (ws != null) {
                ShellIdentityUtils.invokeWithShellPermissions(
                        () -> sWifiScanner.startScan(mScanSettings, listener, ws));
            } else {
                ShellIdentityUtils.invokeWithShellPermissions(
                        () -> sWifiScanner.startScan(mScanSettings, listener));
            }
            boolean awaited = listener.await(ONE_SHOT_SCAN_TIMEOUT_TIME_MILLIS);
            if (awaited) {
                onResultsCalled = true;
                ScanData[] scanData = listener.getScanData();
                if (scanData != null && scanData.length > 0
                        && scanData[0].getResults().length > 0) {
                    success = true;
                }
            }
            ShellIdentityUtils.invokeWithShellPermissions(() -> sWifiScanner.stopScan(listener));
        }
        // Wait for the failure callback if any
        sleep(1000);
        assertTrue("WifiScanListener.onResults never called", onResultsCalled);
        assertTrue("WifiScanListener.onResults triggered but got empty list", success);
        assertFalse("wifi scanner scans failed", listener.onFailureCalled);
        assertTrue("wifi scanner scans failed", listener.onSuccessCalled);

        ScanData[] scanData = listener.getScanData();
        assertTrue("Should have at least one scanData", scanData.length > 0);
        ScanData data = scanData[0];
        ScanResult[] results = data.getResults();
        assertTrue("Should have at least one scanResult", results.length > 0);
        if (mScanSettings.band != WifiScanner.WIFI_BAND_UNSPECIFIED) {
            // bands scanned should at-least include the requested bands (can have more if other
            // bands are requested in a concurrent scan).
            int settingsBand = mScanSettings.band;
            if (!mWifiManager.is6GHzBandSupported() || mScanSettings.is6GhzPscOnlyEnabled()) {
                // 6GHz PSC only scans a limited set of 6Ghz channels, not the entire
                // WIFI_BAND_6_GHZ. Need to remove WIFI_BAND_6_GHZ from the expected full bands
                // scanned.
                settingsBand &= ~WifiScanner.WIFI_BAND_6_GHZ;
            }
            // Remove DFS from the expected bands since we don't know if the device actually
            // supports DFS.
            settingsBand &= ~WifiScanner.WIFI_BAND_5_GHZ_DFS_ONLY;
            assertEquals(settingsBand, data.getScannedBands() & settingsBand);
        }
    }

    // Start and stop one shot scan. Blocks until scan results are obtained.
    private void oneShotScanFailure(WifiScanListener listener) {
        ShellIdentityUtils.invokeWithShellPermissions(
                () -> sWifiScanner.startScan(mScanSettings, listener));
        boolean success = listener.await(ONE_SHOT_SCAN_TIMEOUT_TIME_MILLIS);
        ShellIdentityUtils.invokeWithShellPermissions(() -> sWifiScanner.stopScan(listener));
        assertFalse("WifiScanListener.onResults should not be called", success);
        assertTrue("wifi scanner scans succeeded", listener.onFailureCalled);
        assertFalse("wifi scanner scans succeeded", listener.onSuccessCalled);
    }

    /**
     * Ensure that the list of channels provided in {@link WifiScanner#getAvailableChannels(int)}
     * can be scanned for.
     */
    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public void testGetAvailableChannels() {
        List<Integer> channels =
                sWifiScanner.getAvailableChannels(WifiScanner.WIFI_BAND_BOTH_WITH_DFS);
        assertTrue(channels.size() > 0);

        // Trigger a scan using the list of retrieved channels.
        mScanSettings.reportEvents = WifiScanner.REPORT_EVENT_FULL_SCAN_RESULT;
        mScanSettings.band = WifiScanner.WIFI_BAND_UNSPECIFIED;
        mScanSettings.channels = new WifiScanner.ChannelSpec[channels.size()];
        int i = 0;
        for (Integer channel : channels) {
            mScanSettings.channels[i++] = new WifiScanner.ChannelSpec(channel);
        }
        WifiScanListener listener = new WifiScanListener();
        oneShotScanSuccess(listener);

        testParcelableScanResults(listener.getScanData()[0].getResults());
    }

    private void testParcelableScanResults(ScanResult[] scanResults) {
        assertTrue("Scan results must not be empty!", scanResults.length > 0);

        WifiScanner.ParcelableScanResults parcelableScanResults =
                new WifiScanner.ParcelableScanResults(scanResults);
        // we should test getResults() after parceling & unparceling ParcelableScanResults, but
        // unfortunately ParcelableScanResults.CREATOR is @hide.
        ScanResult[] unparceledScanResults = parcelableScanResults.getResults();

        assertEquals(scanResults.length, unparceledScanResults.length);
        for (int i = 0; i < scanResults.length; i++) {
            assertEquals(
                    "SSID mismatch at index: " + i,
                    scanResults[i].SSID,
                    unparceledScanResults[i].SSID);
            assertEquals(
                    "BSSID mismatch at index: " + i,
                    scanResults[i].BSSID,
                    unparceledScanResults[i].BSSID);
        }
    }
}
