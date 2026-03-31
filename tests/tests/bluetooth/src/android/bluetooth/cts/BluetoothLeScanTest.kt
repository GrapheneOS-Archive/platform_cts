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
import android.app.PendingIntent.FLAG_IMMUTABLE
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.core.util.isNotEmpty
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assume.assumeTrue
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

    private var flushBatchScanDeferred: CompletableDeferred<Unit>? = null
    private lateinit var scanner: BluetoothLeScanner

    // Whether location is on before running the tests.
    private var locationOn = false

    @Before
    fun setUp() {
        assumeTrue(TestUtils.isBleSupported(context))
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
    fun basicBleScan() = runBlocking {
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val scanStartNanos = SystemClock.elapsedRealtimeNanos()
        val scanResults = scan()
        val scanEndNanos = SystemClock.elapsedRealtimeNanos()
        Log.d(TAG, "scan result size: ${scanResults.size}")

        assertThat(scanResults).isNotEmpty()
        verifyTimestamp(scanResults, scanStartNanos, scanEndNanos)
    }

    /**
     * Test of scan filters. Ensures only beacons matching certain type of scan filters were
     * reported.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun scanFilter() = runBlocking {
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val filters = scanToCreateFiltersForTopStrongestNearbyBeacons()
        assumeTrue(filters.isNotEmpty())

        val filterLeScanCallback = BleScanCallback()
        val settings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        scanner.startScan(filters, settings, filterLeScanCallback)
        delay(SCAN_DURATION)

        scanner.stopScan(filterLeScanCallback)
        delay(SCAN_STOP_TIMEOUT)

        val scanResults = filterLeScanCallback.getScanResults()
        scanResults.forEach { result ->
            val matchesAnyFilter = filters.any { it.matches(result) }
            assertThat(matchesAnyFilter).isTrue()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun scanFromSourceWithoutFilters() = runBlocking {
        uiAutomation.adoptShellPermissionIdentity(
            android.Manifest.permission.BLUETOOTH_PRIVILEGED,
            android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.UPDATE_DEVICE_STATS,
        )

        val filterLeScanCallback = BleScanCallback()
        scanner.startScanFromSource(null, filterLeScanCallback)
        delay(SCAN_DURATION)

        scanner.stopScan(filterLeScanCallback)
        delay(SCAN_STOP_TIMEOUT)
        assertThat(filterLeScanCallback.getScanResults()).isNotEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun scanFromSourceWithFilters() = runBlocking {
        uiAutomation.adoptShellPermissionIdentity(
            android.Manifest.permission.BLUETOOTH_PRIVILEGED,
            android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.UPDATE_DEVICE_STATS,
        )

        val filterLeScanCallback = BleScanCallback()
        val settings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        scanner.startScanFromSource(null, settings, null, filterLeScanCallback)
        delay(SCAN_DURATION)

        scanner.stopScan(filterLeScanCallback)
        delay(SCAN_STOP_TIMEOUT)

        assertThat(filterLeScanCallback.getScanResults()).isNotEmpty()
    }

    /** Test of opportunistic BLE scans. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    @Ignore("b/70865144 - Test fails because it obtains results from GmsCore explicit scan.")
    fun opportunisticScan() = runBlocking {
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val opportunisticScanSettings = createScanSettings(ScanSettings.SCAN_MODE_OPPORTUNISTIC)
        val emptyScanCallback = BleScanCallback()
        assertThat(emptyScanCallback.getScanResults()).isEmpty()

        // No scans are really started with opportunistic scans only.
        scanner.startScan(emptyList(), opportunisticScanSettings, emptyScanCallback)
        delay(SCAN_DURATION)
        assertThat(emptyScanCallback.getScanResults()).isEmpty()

        val regularScanCallback = BleScanCallback()
        val regularScanSettings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        val filters = scanToCreateFiltersForTopStrongestNearbyBeacons()
        if (filters.isEmpty()) {
            Log.d(TAG, "No appropriate filter can be set")
        }

        scanner.startScan(filters, regularScanSettings, regularScanCallback)
        delay(SCAN_DURATION)

        // With normal BLE scan client, opportunistic scan client will get scan results.
        assertThat(emptyScanCallback.getScanResults()).isNotEmpty()

        // No more scan results for opportunistic scan clients once the normal BLE scan clients
        // stops.
        scanner.stopScan(regularScanCallback)

        // In case we got scan results before scan was completely stopped.
        delay(SCAN_STOP_TIMEOUT)

        emptyScanCallback.clear()
        delay(SCAN_DURATION)

        assertThat(emptyScanCallback.getScanResults()).isEmpty()
    }

    /** Test case for BLE Batch scan. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun batchScan() = runBlocking {
        assumeTrue(isBleBatchScanSupported())
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val batchScanSettings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY, 20.seconds)
        val batchScanCallback = BleScanCallback()
        scanner.startScan(emptyList(), batchScanSettings, batchScanCallback)
        delay(SCAN_DURATION)

        flushBatchScanDeferred = CompletableDeferred()
        scanner.flushPendingScanResults(batchScanCallback)

        withTimeout(5.seconds) { flushBatchScanDeferred?.await() }

        val results = batchScanCallback.getBatchScanResults()
        assertThat(results).isNotEmpty()

        val scanEndNanos = SystemClock.elapsedRealtimeNanos()
        scanner.stopScan(batchScanCallback)
        verifyTimestamp(results, 0, scanEndNanos)
    }

    /** Test case for starting a scan with a PendingIntent. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    @Throws(Exception::class)
    fun startScanPendingIntent_nullnull() = runBlocking {
        assumeTrue(isBleBatchScanSupported())
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val broadcastIntent = Intent(context, BluetoothScanReceiver::class.java)
        val pi = PendingIntent.getBroadcast(context, 1, broadcastIntent, FLAG_IMMUTABLE)
        val deferred = BluetoothScanReceiver.createDeferred()
        scanner.startScan(null, null, pi)
        val gotResults = withTimeoutOrNull(20.seconds) { deferred.await() } != null

        scanner.stopScan(pi)
        assertThat(gotResults).isTrue()
    }

    /** Test case for starting a scan with a PendingIntent. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    @Throws(Exception::class)
    fun startScanPendingIntent() = runBlocking {
        assumeTrue(isBleBatchScanSupported())
        uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.BLUETOOTH_SCAN)

        val batchScanSettings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        val filters = scanToCreateFiltersForTopStrongestNearbyBeacons()
        if (filters.isEmpty()) {
            Log.d(TAG, "No appropriate filter can be set")
        }

        val broadcastIntent = Intent(context, BluetoothScanReceiver::class.java)
        val pi = PendingIntent.getBroadcast(context, 1, broadcastIntent, FLAG_IMMUTABLE)
        val deferred = BluetoothScanReceiver.createDeferred()
        scanner.startScan(filters, batchScanSettings, pi)
        val gotResults = withTimeoutOrNull(20.seconds) { deferred.await() } != null

        scanner.stopScan(pi)
        assertThat(gotResults).isTrue()
    }

    // Perform a BLE scan to get results of nearby BLE devices.
    private suspend fun scan(): Set<ScanResult> {
        val regularLeScanCallback = BleScanCallback()
        scanner.startScan(regularLeScanCallback)
        delay(SCAN_DURATION)

        scanner.stopScan(regularLeScanCallback)
        delay(SCAN_STOP_TIMEOUT)

        return regularLeScanCallback.getScanResults()
    }

    // Verify timestamp of all scan results are within [scanStartMillis, scanEndMillis].
    private fun verifyTimestamp(results: Collection<ScanResult>, startNanos: Long, endNanos: Long) {
        results.forEach { result ->
            assertThat(result.timestampNanos).isAtLeast(startNanos)
            assertThat(result.timestampNanos).isAtMost(endNanos)
        }
    }

    // Merged overloaded function via default parameter
    private fun createScanSettings(scanMode: Int, reportDelay: Duration = Duration.ZERO) =
        ScanSettings.Builder()
            .setScanMode(scanMode)
            .setReportDelay(reportDelay.inWholeMilliseconds)
            .build()

    // Create a list of scan filters for up to 10 nearby beacons with highest signal strength.
    private suspend fun scanToCreateFiltersForTopStrongestNearbyBeacons(): List<ScanFilter> {
        return scan()
            .also { assertThat(it).isNotEmpty() }
            .sortedByDescending { it.rssi }
            .take(10)
            .mapNotNull { result ->
                val record = result.scanRecord ?: return@mapNotNull null

                val serviceData = record.serviceData
                val manufacturerSpecificData = record.manufacturerSpecificData
                val serviceUuids = record.serviceUuids

                when {
                    !serviceData.isNullOrEmpty() -> {
                        ScanFilter.Builder()
                            .setServiceData(
                                serviceData.keys.first(),
                                byteArrayOf(0),
                                byteArrayOf(0),
                            )
                            .build()
                    }
                    manufacturerSpecificData?.isNotEmpty() == true -> {
                        ScanFilter.Builder()
                            .setManufacturerData(
                                manufacturerSpecificData.keyAt(0),
                                byteArrayOf(0),
                                byteArrayOf(0),
                            )
                            .build()
                    }
                    !serviceUuids.isNullOrEmpty() -> {
                        ScanFilter.Builder().setServiceUuid(serviceUuids.first()).build()
                    }
                    else -> null // If none match, return null to exclude from the final list
                }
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
            flushBatchScanDeferred?.complete(Unit)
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
        private val TAG = BluetoothLeScanTest::class.simpleName

        private val SCAN_DURATION = 10.seconds
        private val SCAN_STOP_TIMEOUT = 2.seconds
    }
}
