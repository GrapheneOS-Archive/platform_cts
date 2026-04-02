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

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanResult
import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Unit test cases for Bluetooth LE scans.
 *
 * To run this test, use adb shell am instrument -e class 'android.bluetooth.ScanResultTest' -w
 * 'com.android.bluetooth.tests/android.bluetooth.BluetoothTestRunner'
 */
@RunWith(AndroidJUnit4::class)
class ScanResultTest {

    private lateinit var bluetoothAdapter: BluetoothAdapter

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().context
        Assume.assumeTrue(TestUtils.isBleSupported(context))
        bluetoothAdapter = context.getSystemService(BluetoothManager::class.java).adapter
    }

    /** Test read and write parcel of ScanResult */
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun scanResultParceling() {
        val device = bluetoothAdapter.getRemoteDevice(DEVICE_ADDRESS)
        val result =
            ScanResult(device, TestUtils.parseScanRecord(SCAN_RECORD), RSSI, TIMESTAMP_NANOS)
        val parcel = Parcel.obtain()
        result.writeToParcel(parcel, 0)
        // Need to reset parcel data position to the beginning.
        parcel.setDataPosition(0)
        val resultFromParcel = ScanResult.CREATOR.createFromParcel(parcel)

        assertThat(resultFromParcel.rssi).isEqualTo(RSSI)
        assertThat(resultFromParcel.timestampNanos).isEqualTo(TIMESTAMP_NANOS)
        assertThat(resultFromParcel.device).isEqualTo(device)
        assertThat(resultFromParcel.scanRecord!!.bytes).isEqualTo(SCAN_RECORD)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun describeContents() {
        val device = bluetoothAdapter.getRemoteDevice(DEVICE_ADDRESS)
        val result =
            ScanResult(device, TestUtils.parseScanRecord(SCAN_RECORD), RSSI, TIMESTAMP_NANOS)
        assertThat(result.describeContents()).isEqualTo(0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun constructor() {
        val device = bluetoothAdapter.getRemoteDevice(DEVICE_ADDRESS)
        val eventType = 0xAAAA
        val primaryPhy = 0xAAAB
        val secondaryPhy = 0xAABA
        val advertisingSid = 0xAABB
        val txPower = 0xABAA
        val rssi = 0xABAB
        val periodicAdvertisingInterval = 0xABBA
        val timestampNanos: Long = 0xABBB
        val result =
            ScanResult(
                device,
                eventType,
                primaryPhy,
                secondaryPhy,
                advertisingSid,
                txPower,
                rssi,
                periodicAdvertisingInterval,
                null,
                timestampNanos,
            )
        assertThat(result.device).isEqualTo(device)
        assertThat(result.scanRecord).isNull()
        assertThat(result.rssi).isEqualTo(rssi)
        assertThat(result.timestampNanos).isEqualTo(timestampNanos)
        assertThat(result.dataStatus).isEqualTo(0x01)
        assertThat(result.primaryPhy).isEqualTo(primaryPhy)
        assertThat(result.secondaryPhy).isEqualTo(secondaryPhy)
        assertThat(result.advertisingSid).isEqualTo(advertisingSid)
        assertThat(result.txPower).isEqualTo(txPower)
        assertThat(result.periodicAdvertisingInterval).isEqualTo(periodicAdvertisingInterval)

        // specific value of event type for isLegacy and isConnectable to be true
        val result2 =
            ScanResult(
                device,
                0x11,
                primaryPhy,
                secondaryPhy,
                advertisingSid,
                txPower,
                rssi,
                periodicAdvertisingInterval,
                null,
                timestampNanos,
            )
        assertThat(result2.isLegacy).isTrue()
        assertThat(result2.isConnectable).isTrue()
    }

    companion object {
        private const val DEVICE_ADDRESS = "01:02:03:04:05:06"
        private val SCAN_RECORD = byteArrayOf(1, 2, 3)
        private const val RSSI = -10
        private const val TIMESTAMP_NANOS = 10000L
    }
}
