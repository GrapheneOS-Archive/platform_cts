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

package android.bluetooth.cts

import android.app.PendingIntent
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Test cases for Bluetooth LE scans.
 *
 * <p>To run the test, the device must be placed in an environment that has at least 3 beacons, all
 * placed less than 5 meters away from the DUT.
 */
@RunWith(AndroidJUnit4::class)
class BluetoothLeScanTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.context
    private val uiAutomation = instrumentation.uiAutomation

    private var flushBatchScanLatch: CountDownLatch? = null
    private lateinit var scanner: BluetoothLeScanner

    // Whether location is on before running the tests.
    private var locationOn = false

    @Before
    fun setUp() {
        Assume.assumeTrue(TestUtils.isBleSupported(context))
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        scanner =
            requireNotNull(BlockingBluetoothAdapter.adapter.bluetoothLeScanner) {
                "BluetoothLeScanner is null"
            }

        locationOn = TestUtils.isLocationOn(context)
        if (!locationOn) {
            TestUtils.enableLocation(context)
        }

        uiAutomation.grantRuntimePermission(
            "android.bluetooth.cts",
            android.Manifest.permission.ACCESS_FINE_LOCATION,
        )
    }

    @After
    fun tearDown() {
        if (!locationOn) {
            TestUtils.disableLocation(context)
        }
        uiAutomation.dropShellPermissionIdentity()
    }

    /** Basic test case for BLE scans. Checks BLE scan timestamp is within correct range. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun basicBleScan() {
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val scanStartMillis = SystemClock.elapsedRealtime()
        val scanResults = scan()
        val scanEndMillis = SystemClock.elapsedRealtime()
        Log.d(TAG, "scan result size: ${scanResults.size}")

        assertThat(scanResults).isNotEmpty()
        verifyTimestamp(scanResults, scanStartMillis, scanEndMillis)
    }

    /**
     * Test of scan filters. Ensures only beacons matching certain type of scan filters were
     * reported.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun scanFilter() {
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val filters = scanToCreateFiltersForTopStrongestNearbyBeacons()
        if (filters.isEmpty()) {
            Log.d(TAG, "No appropriate filter can be set")
            return
        }

        val filterLeScanCallback = BleScanCallback()
        val settings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        scanner.startScan(filters, settings, filterLeScanCallback)
        TestUtils.sleep(SCAN_DURATION_MILLIS)

        scanner.stopScan(filterLeScanCallback)
        TestUtils.sleep(SCAN_STOP_TIMEOUT)

        val scanResults = filterLeScanCallback.getScanResults()
        scanResults.forEach { result ->
            val matchesAnyFilter = filters.any { it.matches(result) }
            assertThat(matchesAnyFilter).isTrue()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun scanFromSourceWithoutFilters() {
        uiAutomation.adoptShellPermissionIdentity(
            android.Manifest.permission.BLUETOOTH_PRIVILEGED,
            android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.UPDATE_DEVICE_STATS,
        )

        val filterLeScanCallback = BleScanCallback()
        scanner.startScanFromSource(null, filterLeScanCallback)
        TestUtils.sleep(SCAN_DURATION_MILLIS)

        scanner.stopScan(filterLeScanCallback)
        TestUtils.sleep(SCAN_STOP_TIMEOUT)
        assertThat(filterLeScanCallback.getScanResults()).isNotEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun scanFromSourceWithFilters() {
        uiAutomation.adoptShellPermissionIdentity(
            android.Manifest.permission.BLUETOOTH_PRIVILEGED,
            android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.UPDATE_DEVICE_STATS,
        )

        val filterLeScanCallback = BleScanCallback()
        val settings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        scanner.startScanFromSource(null, settings, null, filterLeScanCallback)
        TestUtils.sleep(SCAN_DURATION_MILLIS)

        scanner.stopScan(filterLeScanCallback)
        TestUtils.sleep(SCAN_STOP_TIMEOUT)

        assertThat(filterLeScanCallback.getScanResults()).isNotEmpty()
    }

    /** Test of opportunistic BLE scans. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    @Ignore("b/70865144 - Test fails because it obtains results from GmsCore explicit scan.")
    fun opportunisticScan() {
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val opportunisticScanSettings = createScanSettings(ScanSettings.SCAN_MODE_OPPORTUNISTIC)
        val emptyScanCallback = BleScanCallback()
        assertThat(emptyScanCallback.getScanResults()).isEmpty()

        // No scans are really started with opportunistic scans only.
        scanner.startScan(emptyList(), opportunisticScanSettings, emptyScanCallback)
        TestUtils.sleep(SCAN_DURATION_MILLIS)
        assertThat(emptyScanCallback.getScanResults()).isEmpty()

        val regularScanCallback = BleScanCallback()
        val regularScanSettings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        val filters = scanToCreateFiltersForTopStrongestNearbyBeacons()
        if (filters.isEmpty()) {
            Log.d(TAG, "No appropriate filter can be set")
        }

        scanner.startScan(filters, regularScanSettings, regularScanCallback)
        TestUtils.sleep(SCAN_DURATION_MILLIS)

        // With normal BLE scan client, opportunistic scan client will get scan results.
        assertThat(emptyScanCallback.getScanResults()).isNotEmpty()

        // No more scan results for opportunistic scan clients once the normal BLE scan clients
        // stops.
        scanner.stopScan(regularScanCallback)

        // In case we got scan results before scan was completely stopped.
        TestUtils.sleep(SCAN_STOP_TIMEOUT)

        emptyScanCallback.clear()
        TestUtils.sleep(SCAN_DURATION_MILLIS)

        assertThat(emptyScanCallback.getScanResults()).isEmpty()
    }

    /** Test case for BLE Batch scan. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun batchScan() {
        Assume.assumeTrue(isBleBatchScanSupported())
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val batchScanSettings =
            createScanSettings(
                ScanSettings.SCAN_MODE_LOW_LATENCY,
                BATCH_SCAN_REPORT_DELAY_MILLIS.toLong(),
            )
        val batchScanCallback = BleScanCallback()
        scanner.startScan(emptyList(), batchScanSettings, batchScanCallback)
        TestUtils.sleep(SCAN_DURATION_MILLIS)

        scanner.flushPendingScanResults(batchScanCallback)
        flushBatchScanLatch = CountDownLatch(1)

        try {
            flushBatchScanLatch?.await(5, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            Log.e(TAG, "interrupted!", e)
        }

        val results = batchScanCallback.getBatchScanResults()
        assertThat(results).isNotEmpty()

        val scanEndMillis = SystemClock.elapsedRealtime()
        scanner.stopScan(batchScanCallback)
        verifyTimestamp(results, 0L, scanEndMillis)
    }

    /** Test case for starting a scan with a PendingIntent. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    @Throws(Exception::class)
    fun startScanPendingIntent_nullnull() {
        Assume.assumeTrue(isBleBatchScanSupported())
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val broadcastIntent =
            Intent().apply { setClass(context, BluetoothScanReceiver::class.java) }
        val pi =
            PendingIntent.getBroadcast(context, 1, broadcastIntent, PendingIntent.FLAG_IMMUTABLE)
        val latch = BluetoothScanReceiver.createCountDownLatch()
        scanner.startScan(null, null, pi)
        val gotResults = latch.await(20, TimeUnit.SECONDS)

        scanner.stopScan(pi)
        assertThat(gotResults).isTrue()
    }

    /** Test case for starting a scan with a PendingIntent. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    @Throws(Exception::class)
    fun startScanPendingIntent() {
        Assume.assumeTrue(isBleBatchScanSupported())
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val batchScanSettings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY, 0)
        val filters = scanToCreateFiltersForTopStrongestNearbyBeacons()
        if (filters.isEmpty()) {
            Log.d(TAG, "No appropriate filter can be set")
        }

        val broadcastIntent =
            Intent().apply { setClass(context, BluetoothScanReceiver::class.java) }
        val pi =
            PendingIntent.getBroadcast(context, 1, broadcastIntent, PendingIntent.FLAG_IMMUTABLE)
        val latch = BluetoothScanReceiver.createCountDownLatch()
        scanner.startScan(filters, batchScanSettings, pi)
        val gotResults = latch.await(20, TimeUnit.SECONDS)

        scanner.stopScan(pi)
        assertThat(gotResults).isTrue()
    }

    // Perform a BLE scan to get results of nearby BLE devices.
    private fun scan(): Set<ScanResult> {
        val regularLeScanCallback = BleScanCallback()
        scanner.startScan(regularLeScanCallback)
        TestUtils.sleep(SCAN_DURATION_MILLIS)

        scanner.stopScan(regularLeScanCallback)
        TestUtils.sleep(SCAN_STOP_TIMEOUT)

        return regularLeScanCallback.getScanResults()
    }

    // Verify timestamp of all scan results are within [scanStartMillis, scanEndMillis].
    private fun verifyTimestamp(
        results: Collection<ScanResult>,
        scanStartMillis: Long,
        scanEndMillis: Long,
    ) {
        results.forEach { result ->
            val timestampMillis = TimeUnit.NANOSECONDS.toMillis(result.timestampNanos)
            assertThat(timestampMillis).isAtLeast(scanStartMillis)
            assertThat(timestampMillis).isAtMost(scanEndMillis)
        }
    }

    // Merged overloaded function via default parameter
    private fun createScanSettings(scanMode: Int, reportDelay: Long = 0L): ScanSettings {
        return ScanSettings.Builder().setScanMode(scanMode).setReportDelay(reportDelay).build()
    }

    // Create a list of scan filters for up to 10 nearby beacons with highest signal strength.
    private fun scanToCreateFiltersForTopStrongestNearbyBeacons(): List<ScanFilter> {
        val scanResults = scan().toMutableList()
        assertThat(scanResults).isNotEmpty()

        // Idiomatic way to sort
        scanResults.sortByDescending { it.rssi }

        // Take top 10 and map them directly to filters, dropping any that return null
        return scanResults.take(10).mapNotNull { result ->
            val record = result.scanRecord ?: return@mapNotNull null

            val serviceData = record.serviceData
            if (!serviceData.isNullOrEmpty()) {
                val uuid = serviceData.keys.first()
                return@mapNotNull ScanFilter.Builder()
                    .setServiceData(uuid, byteArrayOf(0), byteArrayOf(0))
                    .build()
            }

            val manufacturerSpecificData = record.manufacturerSpecificData
            if (manufacturerSpecificData != null && manufacturerSpecificData.size() > 0) {
                return@mapNotNull ScanFilter.Builder()
                    .setManufacturerData(
                        manufacturerSpecificData.keyAt(0),
                        byteArrayOf(0),
                        byteArrayOf(0),
                    )
                    .build()
            }

            val serviceUuids = record.serviceUuids
            if (!serviceUuids.isNullOrEmpty()) {
                return@mapNotNull ScanFilter.Builder().setServiceUuid(serviceUuids.first()).build()
            }

            null // Return null if no conditions matched to exclude from the final list
        }
    }

    private fun isBleBatchScanSupported() =
        BlockingBluetoothAdapter.adapter.isOffloadedScanBatchingSupported

    // Helper class for BLE scan callback.
    private inner class BleScanCallback : ScanCallback() {
        // Use thread-safe collections instead of relying on @Synchronized getters
        private val results = ConcurrentHashMap.newKeySet<ScanResult>()
        private val batchScanResults = ConcurrentLinkedQueue<ScanResult>()

        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (callbackType == ScanSettings.CALLBACK_TYPE_ALL_MATCHES) {
                results.add(result)
            }
        }

        override fun onBatchScanResults(results: List<ScanResult>) {
            // In case onBatchScanResults are called due to buffer full, we want to collect all
            // scan results.
            batchScanResults.addAll(results)
            flushBatchScanLatch?.countDown()
        }

        // Clear regular and batch scan results.
        fun clear() {
            results.clear()
            batchScanResults.clear()
        }

        // Return regular BLE scan results accumulated so far.
        fun getScanResults(): Set<ScanResult> = results.toSet()

        // Return batch scan results.
        fun getBatchScanResults(): Collection<ScanResult> = batchScanResults.toList()
    }

    companion object {
        private val TAG = BluetoothLeScanTest::class.java.simpleName

        private const val SCAN_DURATION_MILLIS = 10000
        private const val BATCH_SCAN_REPORT_DELAY_MILLIS = 20000
        private const val SCAN_STOP_TIMEOUT = 2000
    }
}
