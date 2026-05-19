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

import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.Manifest.permission.BLUETOOTH_SCAN
import android.Manifest.permission.UPDATE_DEVICE_STATS
import android.app.PendingIntent
import android.app.PendingIntent.FLAG_IMMUTABLE
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.content.Intent
import android.os.SystemClock
import android.os.WorkSource
import android.platform.test.annotations.PlatinumTest
import android.util.Log
import androidx.core.util.isNotEmpty
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bedstead.harrier.DeviceState
import com.android.bedstead.permissions.annotations.EnsureHasPermission
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TAG = "BluetoothLeScanTest"

/**
 * Test cases for Bluetooth LE scans.
 *
 * <p>To run the test, the device must be placed in an environment that has at least 3 beacons, all
 * placed less than 5 meters away from the DUT.
 */
@RunWith(AndroidJUnit4::class)
@EnsureHasPermission(ACCESS_FINE_LOCATION, BLUETOOTH_SCAN)
@PlatinumTest(focusArea = "bluetooth")
class BluetoothLeScanTest {

    private val context = InstrumentationRegistry.getInstrumentation().context
    private val workSource = WorkSource()

    private var flushBatchScanDeferred: CompletableDeferred<Unit>? = null

    private lateinit var scanner: BluetoothLeScanner

    @Before
    fun setUp() {
        assumeTrue(context.isBleSupported())
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        scanner = BlockingBluetoothAdapter.adapter.bluetoothLeScanner!!
    }

    /** Basic test case for BLE scans. Checks BLE scan timestamp is within correct range. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun basicBleScan() = runBlocking {
        val scanStartNanos = SystemClock.elapsedRealtimeNanos()
        val results = scan()
        val scanEndNanos = SystemClock.elapsedRealtimeNanos()
        Log.d(TAG, "Scan result size=${results.size}")

        assertScanResultsNotEmpty(results)
        verifyTimestamp(results, scanStartNanos, scanEndNanos)
    }

    /**
     * Test of scan filters. Ensures only beacons matching certain type of scan filters were
     * reported.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun scanFilter() = runBlocking {
        val settings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        val filters = scanToCreateFiltersForNearbyBeacons()
        assumeTrue(filters.isNotEmpty())
        val results = scan(settings = settings, filters = filters)

        assertScanResultsNotEmpty(results)
        results.forEach { result ->
            val matchesAnyFilter = filters.any { it.matches(result) }
            assertScanResultsNotEmpty(matchesAnyFilter)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    @EnsureHasPermission(BLUETOOTH_PRIVILEGED, UPDATE_DEVICE_STATS)
    fun scanFromSourceWithoutFilters() = runBlocking {
        val results = scanFromSource()
        assertScanResultsNotEmpty(results)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    @EnsureHasPermission(BLUETOOTH_PRIVILEGED, UPDATE_DEVICE_STATS)
    fun scanFromSourceWithFilters() = runBlocking {
        val settings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        val filters = scanToCreateFiltersForNearbyBeacons()
        val results = scanFromSource(settings = settings, filters = filters)
        assertScanResultsNotEmpty(results)
    }

    /** Test of opportunistic BLE scans. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun opportunisticScan() = runBlocking {
        val opportunisticScanSettings = createScanSettings(ScanSettings.SCAN_MODE_OPPORTUNISTIC)
        val opportunisticScanCallback = BleScanCallback()

        // No scans are really started for an opportunistic client only.
        scanner.startScan(emptyList(), opportunisticScanSettings, opportunisticScanCallback)
        // (b/70865144) We expect no results to the opportunistic client. However, we are unable to
        // verify empty results due to other clients, such as GMSCore, potentially starting a scan.

        // Start a normal scan client
        val settings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        val filters = scanToCreateFiltersForNearbyBeacons()
        if (filters.isEmpty()) {
            Log.d(TAG, "No appropriate filter can be set")
        }
        scan(settings = settings, filters = filters)

        // With a normal scan, opportunistic client will also get the results.
        assertScanResultsNotEmpty(opportunisticScanCallback.getScanResults())

        // (b/70865144) Similarly, stopping the normal scan should stop results to the opportunistic
        // client, but we cannot ensure an empty scan result here due to other clients.

        scanner.stopScan(opportunisticScanCallback)
        delay(SCAN_STOP_TIMEOUT)
    }

    /** Test case for BLE Batch scan. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun batchScan() = runBlocking {
        assumeTrue(isBleBatchScanSupported())

        val batchScanSettings =
            createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY, BATCH_SCAN_REPORT_DELAY)
        val batchScanCallback = BleScanCallback()
        scanner.startScan(emptyList(), batchScanSettings, batchScanCallback)

        withTimeoutOrNull(MAX_SCAN_DURATION) {
            while (batchScanCallback.getBatchScanResults().isEmpty()) {
                delay(MIN_SCAN_DURATION)
                flushBatchScanDeferred = CompletableDeferred()
                scanner.flushPendingScanResults(batchScanCallback)
                withTimeoutOrNull(BATCH_SCAN_TIMEOUT) { flushBatchScanDeferred?.await() }
            }
        }

        val results = batchScanCallback.getBatchScanResults()
        assertScanResultsNotEmpty(results)

        val scanEndNanos = SystemClock.elapsedRealtimeNanos()
        scanner.stopScan(batchScanCallback)
        verifyTimestamp(results, 0, scanEndNanos)
    }

    /** Test case for starting a scan with a PendingIntent. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun startScanPendingIntent_nullnull() = runBlocking {
        assumeTrue(isBleBatchScanSupported())

        val broadcastIntent = Intent(context, BluetoothScanReceiver::class.java)
        val pi = PendingIntent.getBroadcast(context, 1, broadcastIntent, FLAG_IMMUTABLE)
        val deferred = BluetoothScanReceiver.createDeferred()
        scanner.startScan(null, null, pi)
        val gotResults =
            withTimeoutOrNull(PENDING_INTENT_SCAN_DURATION) { deferred.await() } != null

        scanner.stopScan(pi)
        assertScanResultsNotEmpty(gotResults)
    }

    /** Test case for starting a scan with a PendingIntent. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun startScanPendingIntent() = runBlocking {
        assumeTrue(isBleBatchScanSupported())

        val batchScanSettings = createScanSettings(ScanSettings.SCAN_MODE_LOW_LATENCY)
        val filters = scanToCreateFiltersForNearbyBeacons()
        if (filters.isEmpty()) {
            Log.d(TAG, "No appropriate filter can be set")
        }

        val broadcastIntent = Intent(context, BluetoothScanReceiver::class.java)
        val pi = PendingIntent.getBroadcast(context, 1, broadcastIntent, FLAG_IMMUTABLE)
        val deferred = BluetoothScanReceiver.createDeferred()
        scanner.startScan(filters, batchScanSettings, pi)
        val gotResults =
            withTimeoutOrNull(PENDING_INTENT_SCAN_DURATION) { deferred.await() } != null

        scanner.stopScan(pi)
        assertScanResultsNotEmpty(gotResults)
    }

    /**
     * Verifies that tracking scans utilizing FIRST_MATCH callbacks populate the remote hardware
     * address correctly rather than dropping into a zeroed-out address state.
     *
     * Note: This test is environment-dependent. It performs an initial baseline scan to detect
     * nearby active BLE peripherals broadcasting either valid GATT Service UUIDs or Proximity
     * Beacon signatures utilizing Manufacturer Specific Data). If no trackable devices are found in
     * the immediate vicinity, the test will gracefully halt execution via an assumption block
     * without marking a failure.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    @Ignore("b/513997334: Currently broken and awaiting fix")
    fun firstMatchFoundScan() = runBlocking {
        val baselineResults = scan()
        assertScanResultsNotEmpty(baselineResults)

        // Extract trackable Service UUIDs
        val targetUuids =
            baselineResults
                .mapNotNull { result -> result.scanRecord?.serviceUuids?.firstOrNull() }
                .distinct()
                .take(3)

        // Extract trackable Manufacturer IDs (e.g., 0x004C for Beacons)
        val targetManufacturerIds =
            baselineResults
                .mapNotNull { result ->
                    result.scanRecord?.manufacturerSpecificData?.takeIf { it.size() > 0 }?.keyAt(0)
                }
                .distinct()
                .take(3)

        assumeTrue(
            "No nearby beacons (GATT Services or Proximity Beacons) are trackable",
            targetUuids.isNotEmpty() || targetManufacturerIds.isNotEmpty(),
        )

        val trackingFilters = mutableListOf<ScanFilter>()

        targetUuids.forEach { uuid ->
            trackingFilters.add(ScanFilter.Builder().setServiceUuid(uuid).build())
        }

        targetManufacturerIds.forEach { manufacturerId ->
            trackingFilters.add(
                ScanFilter.Builder()
                    .setManufacturerData(manufacturerId, byteArrayOf(), byteArrayOf())
                    .build()
            )
        }

        val trackingSettings =
            ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setCallbackType(
                    ScanSettings.CALLBACK_TYPE_FIRST_MATCH or ScanSettings.CALLBACK_TYPE_MATCH_LOST
                )
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_ONE_ADVERTISEMENT)
                .build()

        val trackingCallback = TrackingScanCallback()

        Log.v(TAG, "Tracking scan for UUIDs: $targetUuids and MfgrIds: $targetManufacturerIds")
        scanner.startScan(trackingFilters, trackingSettings, trackingCallback)

        delay(MIN_SCAN_DURATION) // Required so we do not want to hit `isScanningTooFrequently`

        val firstMatchResult =
            withTimeoutOrNull(MAX_SCAN_DURATION) { trackingCallback.awaitFirstMatch() }

        scanner.stopScan(trackingCallback)

        delay(SCAN_STOP_TIMEOUT)

        assertWithMessage("Tracking scan timed out waiting for CALLBACK_TYPE_FIRST_MATCH")
            .that(firstMatchResult)
            .isNotNull()

        val deviceAddress = firstMatchResult!!.device.address
        Log.v(TAG, "Tracking scan matched device address identity: $deviceAddress")

        assertWithMessage("Stack returned a zeroed out fallback address (00:00:00:00:00:00)!")
            .that(deviceAddress)
            .isNotEqualTo("00:00:00:00:00:00")
    }

    private suspend fun scan(settings: ScanSettings? = null, filters: List<ScanFilter>? = null) =
        performScan { callback ->
            if (settings != null && filters != null) {
                scanner.startScan(filters, settings, callback)
            } else {
                scanner.startScan(callback)
            }
        }

    private suspend fun scanFromSource(
        settings: ScanSettings? = null,
        filters: List<ScanFilter>? = null,
    ) = performScan { callback ->
        if (settings != null && filters != null) {
            scanner.startScanFromSource(filters, settings, workSource, callback)
        } else {
            scanner.startScanFromSource(workSource, callback)
        }
    }

    // Start a BLE scan that stops early once reaching EXPECTED_NUMBER_OF_BEACONS results
    private suspend fun performScan(startScan: (BleScanCallback) -> Unit): Set<ScanResult> {
        val scanCallback = BleScanCallback()
        startScan(scanCallback)

        delay(MIN_SCAN_DURATION) // Required so we do not want to hit `isScanningTooFrequently`
        withTimeoutOrNull(MAX_SCAN_DURATION - MIN_SCAN_DURATION) {
            scanCallback.results.first { it.size >= EXPECTED_NUMBER_OF_BEACONS }
        }

        scanner.stopScan(scanCallback)
        delay(SCAN_STOP_TIMEOUT)

        return scanCallback.getScanResults()
    }

    private fun assertScanResultsNotEmpty(results: Any?, forFilters: Boolean = false) {
        val hasResults =
            when (results) {
                is Boolean -> results
                is Collection<*> -> results.isNotEmpty()
                else -> false
            }

        val baseMessage =
            if (forFilters) {
                "No BLE scan results found to create filters."
            } else {
                "No BLE scan results found."
            }

        val message = "$baseMessage Ensure there are beacons close to the DUT."
        assertWithMessage(message).that(hasResults).isTrue()
    }

    // Verify timestamp of all scan results are within [scanStartMillis, scanEndMillis].
    private fun verifyTimestamp(results: Collection<ScanResult>, startNanos: Long, endNanos: Long) =
        results.forEach { result ->
            assertThat(result.timestampNanos).isAtLeast(startNanos)
            assertThat(result.timestampNanos).isAtMost(endNanos)
        }

    private fun createScanSettings(scanMode: Int, reportDelay: Duration = Duration.ZERO) =
        ScanSettings.Builder()
            .setScanMode(scanMode)
            .setReportDelay(reportDelay.inWholeMilliseconds)
            .build()

    private suspend fun scanToCreateFiltersForNearbyBeacons() =
        scan()
            .also { assertScanResultsNotEmpty(it, forFilters = true) }
            .sortedByDescending { it.rssi }
            .take(5) // Sufficient number of results to verify filtered scan functionality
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

    private fun isBleBatchScanSupported() =
        BlockingBluetoothAdapter.adapter.isOffloadedScanBatchingSupported

    // Helper class for BLE scan callback.
    private inner class BleScanCallback : ScanCallback() {
        private val resultsFlow = MutableStateFlow<Set<ScanResult>>(emptySet())
        private val batchResultsFlow = MutableStateFlow<List<ScanResult>>(emptyList())
        val results = resultsFlow.asStateFlow()

        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (callbackType == ScanSettings.CALLBACK_TYPE_ALL_MATCHES) {
                resultsFlow.update { currentSet -> currentSet + result }
            }
        }

        override fun onBatchScanResults(results: List<ScanResult>) {
            batchResultsFlow.update { currentList -> currentList + results }
            flushBatchScanDeferred?.complete(Unit)
        }

        fun clear() {
            resultsFlow.value = emptySet()
            batchResultsFlow.value = emptyList()
        }

        fun getScanResults() = resultsFlow.value

        fun getBatchScanResults() = batchResultsFlow.value
    }

    private class TrackingScanCallback : ScanCallback() {
        private val TRACKING_TAG = "$TAG.TrackingScanCallback"
        private val firstMatchDeferred = CompletableDeferred<ScanResult>()

        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (callbackType == ScanSettings.CALLBACK_TYPE_FIRST_MATCH) {
                Log.v(TRACKING_TAG, "Received FIRST_MATCH for address: ${result.device?.address}")
                firstMatchDeferred.complete(result)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e(TRACKING_TAG, "Failed with error code: $errorCode")
        }

        suspend fun awaitFirstMatch(): ScanResult {
            return firstMatchDeferred.await()
        }
    }

    companion object {
        @JvmField @ClassRule @Rule val deviceState = DeviceState()

        private const val EXPECTED_NUMBER_OF_BEACONS = 3

        // This is only required to avoid `ScanCallback.SCAN_FAILED_SCANNING_TOO_FREQUENTLY`. In
        // environments with many beacons, scans may finish too quickly. Since most test
        // functions perform two back-to-back scans—one to create filters and one to verify
        // results—they can easily exceed the allowed scan frequency for a single client.
        private val MIN_SCAN_DURATION = 8.seconds

        private val MAX_SCAN_DURATION = 30.seconds
        private val SCAN_STOP_TIMEOUT = 2.seconds

        private val BATCH_SCAN_REPORT_DELAY = 20.seconds
        private val BATCH_SCAN_TIMEOUT = 5.seconds

        private val PENDING_INTENT_SCAN_DURATION = 20.seconds
    }
}
