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

import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.Manifest.permission.BLUETOOTH_SCAN
import android.bluetooth.BluetoothAssignedNumbers.OrganizationId
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.TransportBlockFilter
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Parcel
import android.os.ParcelUuid
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Unit test cases for Bluetooth LE scan filters. */
@RunWith(AndroidJUnit4::class)
@SmallTest
class ScanFilterTest {

    private val adapter = BlockingBluetoothAdapter.adapter

    private lateinit var scanResult: ScanResult
    private lateinit var filterBuilder: ScanFilter.Builder

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().context
        Assume.assumeTrue(context.isBleSupported())

        val scanRecord =
            byteArrayOf(
                0x02,
                0x01,
                0x1a, // advertising flags
                0x05,
                0x02,
                0x0b,
                0x11,
                0x0a,
                0x11, // 16 bit service uuids
                0x04,
                0x09,
                0x50,
                0x65,
                0x64, // setName
                0x02,
                0x0A,
                0xec.toByte(), // tx power level
                0x05,
                0x16,
                0x0b,
                0x11,
                0x50,
                0x64, // service data
                0x05,
                0xff.toByte(),
                0xe0.toByte(),
                0x00,
                0x02,
                0x15, // manufacturer specific data
                0x05,
                0x14,
                0x0c,
                0x11,
                0x0a,
                0x11, // 16 bit service solicitation uuids
                0x03,
                0x50,
                0x01,
                0x02, // an unknown data type won't cause trouble
                0x07,
                0x2E,
                0x01,
                0x02,
                0x03,
                0x04,
                0x05,
                0x06, // resolvable set identifier
            )

        val device = adapter.getRemoteDevice(DEVICE_MAC)
        scanResult =
            ScanResult(device, TestUtil.parseScanRecord(scanRecord), -10, 1397545200000000L)
        filterBuilder = ScanFilter.Builder()
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_PRIVILEGED)
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
    }

    @After
    fun tearDown() {
        if (::filterBuilder.isInitialized) {
            TestUtil.dropPermissionAsShellUid()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setNameFilter() {
        var filter = filterBuilder.setDeviceName(LOCAL_NAME).build()
        assertThat(filter.deviceName).isEqualTo(LOCAL_NAME)
        assertThat(filter.matches(scanResult)).isTrue()

        filter = filterBuilder.setDeviceName("Pem").build()
        assertThat(filter.matches(scanResult)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun deviceAddressFilter() {
        var filter = filterBuilder.setDeviceAddress(DEVICE_MAC).build()
        assertThat(filter.deviceAddress).isEqualTo(DEVICE_MAC)
        assertThat(filter.matches(scanResult)).isTrue()

        filter = filterBuilder.setDeviceAddress("11:22:33:44:55:66").build()
        assertThat(filter.matches(scanResult)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setDeviceAddressForTypeAndIrk() {
        val irk = ByteArray(ScanFilter.Builder.LEN_IRK_OCTETS)
        assertFailsWith<IllegalArgumentException> {
            filterBuilder.setDeviceAddress("AA:INVALID", BluetoothDevice.ADDRESS_TYPE_PUBLIC, irk)
        }

        val invalidIrkLength = ByteArray(0)
        assertFailsWith<IllegalArgumentException> {
            filterBuilder.setDeviceAddress(
                DEVICE_MAC,
                BluetoothDevice.ADDRESS_TYPE_PUBLIC,
                invalidIrkLength,
            )
        }

        assertFailsWith<IllegalArgumentException> {
            filterBuilder.setDeviceAddress(DEVICE_MAC, BluetoothDevice.ADDRESS_TYPE_UNKNOWN, irk)
        }

        var filter =
            filterBuilder
                .setDeviceAddress(DEVICE_MAC, BluetoothDevice.ADDRESS_TYPE_PUBLIC, irk)
                .build()
        assertThat(filter.addressType).isEqualTo(BluetoothDevice.ADDRESS_TYPE_PUBLIC)
        assertThat(filter.irk).isEqualTo(irk)

        assertFailsWith<IllegalArgumentException> {
            filterBuilder.setDeviceAddress(
                DEVICE_MAC_RANDOM_RESOLVABLE,
                BluetoothDevice.ADDRESS_TYPE_RANDOM,
                irk,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            filterBuilder.setDeviceAddress(
                DEVICE_MAC_RANDOM_NON_RESOLVABLE,
                BluetoothDevice.ADDRESS_TYPE_RANDOM,
                irk,
            )
        }

        filter =
            filterBuilder
                .setDeviceAddress(
                    DEVICE_MAC_RANDOM_STATIC,
                    BluetoothDevice.ADDRESS_TYPE_RANDOM,
                    irk,
                )
                .build()
        assertThat(filter.addressType).isEqualTo(BluetoothDevice.ADDRESS_TYPE_RANDOM)
        assertThat(filter.irk).isEqualTo(irk)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setServiceUuidFilter() {
        var filter = filterBuilder.setServiceUuid(ParcelUuid.fromString(UUID1)).build()
        assertThat(filter.serviceUuid.toString()).isEqualTo(UUID1)
        assertThat(filter.matches(scanResult)).isTrue()

        filter = filterBuilder.setServiceUuid(ParcelUuid.fromString(UUID3)).build()
        assertThat(filter.serviceUuid.toString()).isEqualTo(UUID3)
        assertThat(filter.matches(scanResult)).isFalse()

        val mask = ParcelUuid.fromString("FFFFFFF0-FFFF-FFFF-FFFF-FFFFFFFFFFFF")
        filter = filterBuilder.setServiceUuid(ParcelUuid.fromString(UUID3), mask).build()
        assertThat(filter.serviceUuidMask.toString()).isEqualTo(mask.toString())
        assertThat(filter.matches(scanResult)).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setServiceSolicitationUuidFilter() {
        var filter = filterBuilder.setServiceSolicitationUuid(ParcelUuid.fromString(UUID1)).build()
        assertThat(filter.serviceSolicitationUuid.toString()).isEqualTo(UUID1)
        assertThat(filter.matches(scanResult)).isTrue()

        filter = filterBuilder.setServiceSolicitationUuid(ParcelUuid.fromString(UUID2)).build()
        assertThat(filter.serviceSolicitationUuid.toString()).isEqualTo(UUID2)
        assertThat(filter.matches(scanResult)).isFalse()

        val mask = ParcelUuid.fromString("FFFFFFF0-FFFF-FFFF-FFFF-FFFFFFFFFFFF")
        filter =
            filterBuilder.setServiceSolicitationUuid(ParcelUuid.fromString(UUID3), mask).build()
        assertThat(filter.serviceSolicitationUuidMask.toString()).isEqualTo(mask.toString())
        assertThat(filter.matches(scanResult)).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setServiceDataFilter() {
        val setServiceData = byteArrayOf(0x50, 0x64)
        val serviceDataUuid = ParcelUuid.fromString(UUID2)
        var filter = filterBuilder.setServiceData(serviceDataUuid, setServiceData).build()
        assertThat(filter.serviceDataUuid).isEqualTo(serviceDataUuid)
        assertThat(filter.matches(scanResult)).isTrue()

        val emptyData = ByteArray(0)
        filter = filterBuilder.setServiceData(serviceDataUuid, emptyData).build()
        assertThat(filter.matches(scanResult)).isTrue()

        val prefixData = byteArrayOf(0x50)
        filter = filterBuilder.setServiceData(serviceDataUuid, prefixData).build()
        assertThat(filter.matches(scanResult)).isTrue()

        val nonMatchData = byteArrayOf(0x51, 0x64)
        val mask = byteArrayOf(0x00.toByte(), 0xFF.toByte())
        filter = filterBuilder.setServiceData(serviceDataUuid, nonMatchData, mask).build()
        assertThat(filter.serviceData).isEqualTo(nonMatchData)
        assertThat(filter.serviceDataMask).isEqualTo(mask)
        assertThat(filter.matches(scanResult)).isTrue()

        filter = filterBuilder.setServiceData(serviceDataUuid, nonMatchData).build()
        assertThat(filter.matches(scanResult)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setManufacturerSpecificData() {
        val manufacturerData = byteArrayOf(0x02, 0x15)
        val manufacturerId = 0xE0
        var filter = filterBuilder.setManufacturerData(manufacturerId, manufacturerData).build()
        assertThat(filter.manufacturerId).isEqualTo(manufacturerId)
        assertThat(filter.manufacturerData).isEqualTo(manufacturerData)
        assertThat(filter.matches(scanResult)).isTrue()

        val emptyData = ByteArray(0)
        filter = filterBuilder.setManufacturerData(manufacturerId, emptyData).build()
        assertThat(filter.matches(scanResult)).isTrue()

        val prefixData = byteArrayOf(0x02)
        filter = filterBuilder.setManufacturerData(manufacturerId, prefixData).build()
        assertThat(filter.matches(scanResult)).isTrue()

        // Test data mask
        val nonMatchData = byteArrayOf(0x02, 0x14)
        filter = filterBuilder.setManufacturerData(manufacturerId, nonMatchData).build()
        assertThat(filter.matches(scanResult)).isFalse()
        val mask = byteArrayOf(0xFF.toByte(), 0x00.toByte())
        filter = filterBuilder.setManufacturerData(manufacturerId, nonMatchData, mask).build()
        assertThat(filter.manufacturerId).isEqualTo(manufacturerId)
        assertThat(filter.manufacturerData).isEqualTo(nonMatchData)
        assertThat(filter.manufacturerDataMask).isEqualTo(mask)
        assertThat(filter.matches(scanResult)).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setAdvertisingDataTypeWithData() {
        val adData = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06)
        val adDataMask =
            byteArrayOf(
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
            )
        var filter =
            filterBuilder
                .setAdvertisingDataTypeWithData(
                    AD_TYPE_RESOLVABLE_SET_IDENTIFIER,
                    adData,
                    adDataMask,
                )
                .build()
        assertThat(filter.advertisingDataType).isEqualTo(AD_TYPE_RESOLVABLE_SET_IDENTIFIER)
        assertThat(filter.advertisingData).isEqualTo(adData)
        assertThat(filter.advertisingDataMask).isEqualTo(adDataMask)
        assertThat(filter.matches(scanResult)).isTrue()
        filter = filterBuilder.setAdvertisingDataTypeWithData(0x01, adData, adDataMask).build()
        assertThat(filter.matches(scanResult)).isFalse()
        val nonMatchAdData = byteArrayOf(0x01, 0x02, 0x04, 0x04, 0x05, 0x06)
        filter =
            filterBuilder
                .setAdvertisingDataTypeWithData(
                    AD_TYPE_RESOLVABLE_SET_IDENTIFIER,
                    nonMatchAdData,
                    adDataMask,
                )
                .build()
        assertThat(filter.matches(scanResult)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun readWriteParcel() {
        var filter = filterBuilder.build()
        testReadWriteParcelForFilter(filter)

        filter = filterBuilder.setDeviceName(LOCAL_NAME).build()
        testReadWriteParcelForFilter(filter)

        filter = filterBuilder.setDeviceAddress("11:22:33:44:55:66").build()
        testReadWriteParcelForFilter(filter)

        filter = filterBuilder.setServiceUuid(ParcelUuid.fromString(UUID3)).build()
        testReadWriteParcelForFilter(filter)

        filter =
            filterBuilder
                .setServiceUuid(
                    ParcelUuid.fromString(UUID3),
                    ParcelUuid.fromString("FFFFFFF0-FFFF-FFFF-FFFF-FFFFFFFFFFFF"),
                )
                .build()
        testReadWriteParcelForFilter(filter)

        val serviceData = byteArrayOf(0x50, 0x64)

        val serviceDataUuid = ParcelUuid.fromString(UUID2)
        filter = filterBuilder.setServiceData(serviceDataUuid, serviceData).build()
        testReadWriteParcelForFilter(filter)

        filter = filterBuilder.setServiceData(serviceDataUuid, ByteArray(0)).build()
        testReadWriteParcelForFilter(filter)

        val serviceDataMask = byteArrayOf(0xFF.toByte(), 0xFF.toByte())
        filter = filterBuilder.setServiceData(serviceDataUuid, serviceData, serviceDataMask).build()
        testReadWriteParcelForFilter(filter)

        val manufacturerData = byteArrayOf(0x02, 0x15)
        val manufacturerId = 0xE0
        filter = filterBuilder.setManufacturerData(manufacturerId, manufacturerData).build()
        testReadWriteParcelForFilter(filter)

        filter = filterBuilder.setServiceData(serviceDataUuid, ByteArray(0)).build()
        testReadWriteParcelForFilter(filter)

        val manufacturerDataMask = byteArrayOf(0xFF.toByte(), 0xFF.toByte())
        filter =
            filterBuilder
                .setManufacturerData(manufacturerId, manufacturerData, manufacturerDataMask)
                .build()
        testReadWriteParcelForFilter(filter)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun describeContents() {
        val expected = 0
        assertThat(ScanFilter.Builder().build().describeContents()).isEqualTo(expected)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun builderSetTransportBlockFilter() {
        val orgId = OrganizationId.BLUETOOTH_SIG
        val tdsFlag = 0x2
        val tdsFlagMask = 0b11
        val transportData = byteArrayOf(0x42, 0x43)
        val transportDataMask = byteArrayOf(0x44, 0x45)

        val transportBlockFilter =
            TransportBlockFilter.Builder(orgId)
                .setTdsFlags(tdsFlag, tdsFlagMask)
                .setTransportData(transportData, transportDataMask)
                .build()

        val scanFilter =
            if (Flags.removeScanFilterBuilderException()) {
                filterBuilder.setTransportBlockFilter(transportBlockFilter).build()
            } else {
                Permissions.withPermissions(BLUETOOTH_SCAN, BLUETOOTH_PRIVILEGED).use {
                    filterBuilder.setTransportBlockFilter(transportBlockFilter).build()
                }
            }
        val returnedTransportBlockFilter = scanFilter.transportBlockFilter
        assertThat(returnedTransportBlockFilter).isNotNull()
        assertThat(returnedTransportBlockFilter!!.orgId).isEqualTo(orgId)
        assertThat(returnedTransportBlockFilter.tdsFlags).isEqualTo(tdsFlag)
        assertThat(returnedTransportBlockFilter.tdsFlagsMask).isEqualTo(tdsFlagMask)
        assertThat(returnedTransportBlockFilter.transportData).isEqualTo(transportData)
        assertThat(returnedTransportBlockFilter.transportDataMask).isEqualTo(transportDataMask)
    }

    private fun testReadWriteParcelForFilter(filter: ScanFilter) {
        val parcel = Parcel.obtain()
        filter.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val filterFromParcel = ScanFilter.CREATOR.createFromParcel(parcel)
        assertThat(filterFromParcel).isEqualTo(filter)
    }

    companion object {
        private const val LOCAL_NAME = "Ped"
        private const val DEVICE_MAC = "01:02:03:04:05:AB"
        private const val DEVICE_MAC_RANDOM_STATIC = "C1:02:03:04:05:AB"
        private const val DEVICE_MAC_RANDOM_RESOLVABLE = "41:02:03:04:05:AB"
        private const val DEVICE_MAC_RANDOM_NON_RESOLVABLE = "01:02:03:04:05:AB"

        private const val UUID1 = "0000110a-0000-1000-8000-00805f9b34fb"
        private const val UUID2 = "0000110b-0000-1000-8000-00805f9b34fb"
        private const val UUID3 = "0000110c-0000-1000-8000-00805f9b34fb"
        private const val AD_TYPE_RESOLVABLE_SET_IDENTIFIER = 0x2e
    }
}
