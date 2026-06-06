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

import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.TransportBlock
import android.bluetooth.le.TransportDiscoveryData
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Parcel
import android.os.ParcelUuid
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Unit test cases for {@link AdvertiseData}. */
@RunWith(AndroidJUnit4::class)
class AdvertiseDataTest {

    private lateinit var advertiseDataBuilder: AdvertiseData.Builder

    @Before
    fun setUp() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(targetContext.isBleSupported())
        advertiseDataBuilder = AdvertiseData.Builder()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun emptyData() {
        val parcel = Parcel.obtain()
        val data = advertiseDataBuilder.build()
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
        assertThat(dataFromParcel.includeDeviceName).isFalse()
        assertThat(dataFromParcel.includeTxPowerLevel).isFalse()
        assertThat(dataFromParcel.manufacturerSpecificData.size()).isEqualTo(0)
        assertThat(dataFromParcel.serviceData).isEmpty()
        assertThat(dataFromParcel.serviceUuids).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun emptyServiceUuid() {
        val parcel = Parcel.obtain()
        val data = advertiseDataBuilder.setIncludeDeviceName(true).build()
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
        assertThat(dataFromParcel.includeDeviceName).isTrue()
        assertThat(dataFromParcel.serviceUuids).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun emptyManufacturerData() {
        val parcel = Parcel.obtain()
        val manufacturerId = 50
        val manufacturerData = byteArrayOf()
        val data =
            advertiseDataBuilder
                .setIncludeDeviceName(true)
                .addManufacturerData(manufacturerId, manufacturerData)
                .build()
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
        assertThat(dataFromParcel.manufacturerSpecificData.get(manufacturerId)).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun emptyServiceData() {
        val parcel = Parcel.obtain()
        val uuid = ParcelUuid.fromString("0000110A-0000-1000-8000-00805F9B34FB")
        val serviceData = byteArrayOf()
        val data =
            advertiseDataBuilder
                .setIncludeDeviceName(true)
                .addServiceData(uuid, serviceData)
                .build()
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
        assertThat(dataFromParcel.serviceData[uuid]).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun serviceUuid() {
        val parcel = Parcel.obtain()
        val uuid = ParcelUuid.fromString("0000110A-0000-1000-8000-00805F9B34FB")
        val uuid2 = ParcelUuid.fromString("0000110B-0000-1000-8000-00805F9B34FB")

        val data =
            advertiseDataBuilder
                .setIncludeDeviceName(true)
                .addServiceUuid(uuid)
                .addServiceUuid(uuid2)
                .build()
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
        assertThat(dataFromParcel.serviceUuids).contains(uuid)
        assertThat(dataFromParcel.serviceUuids).contains(uuid2)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun serviceSolicitationUuids() {
        val emptyData = advertiseDataBuilder.build()
        assertThat(emptyData.serviceSolicitationUuids).isEmpty()

        val parcel = Parcel.obtain()
        val uuid = ParcelUuid.fromString("0000110A-0000-1000-8000-00805F9B34FB")
        val uuid2 = ParcelUuid.fromString("0000110B-0000-1000-8000-00805F9B34FB")

        val data =
            advertiseDataBuilder
                .setIncludeDeviceName(true)
                .addServiceSolicitationUuid(uuid)
                .addServiceSolicitationUuid(uuid2)
                .build()
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
        assertThat(dataFromParcel.serviceSolicitationUuids).contains(uuid)
        assertThat(dataFromParcel.serviceSolicitationUuids).contains(uuid2)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun manufacturerData() {
        val parcel = Parcel.obtain()
        val uuid = ParcelUuid.fromString("0000110A-0000-1000-8000-00805F9B34FB")
        val uuid2 = ParcelUuid.fromString("0000110B-0000-1000-8000-00805F9B34FB")

        val manufacturerId = 50
        val manufacturerData = byteArrayOf(0xF0.toByte(), 0x00, 0x02, 0x15)
        val data =
            advertiseDataBuilder
                .setIncludeDeviceName(true)
                .addServiceUuid(uuid)
                .addServiceUuid(uuid2)
                .addManufacturerData(manufacturerId, manufacturerData)
                .build()

        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
        assertThat(dataFromParcel.manufacturerSpecificData.get(manufacturerId))
            .isEqualTo(manufacturerData)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun serviceData() {
        val parcel = Parcel.obtain()
        val uuid = ParcelUuid.fromString("0000110A-0000-1000-8000-00805F9B34FB")
        val serviceData = byteArrayOf(0xF0.toByte(), 0x00, 0x02, 0x15)
        val data =
            advertiseDataBuilder
                .setIncludeDeviceName(true)
                .addServiceData(uuid, serviceData)
                .build()
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
        assertThat(dataFromParcel.serviceData[uuid]).isEqualTo(serviceData)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun transportDiscoveryData() {
        val parcel = Parcel.obtain()
        val transportBlocks = mutableListOf<TransportBlock>()
        transportBlocks.add(TransportBlock(1, 0, 4, byteArrayOf(0xF0.toByte(), 0x00, 0x02, 0x15)))
        val discoveryData = TransportDiscoveryData(0, transportBlocks)
        val data =
            advertiseDataBuilder
                .setIncludeDeviceName(true)
                .addTransportDiscoveryData(discoveryData)
                .build()
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)

        assertThat(dataFromParcel.transportDiscoveryData[0].transportDataType)
            .isEqualTo(discoveryData.transportDataType)

        assertThat(dataFromParcel.transportDiscoveryData[0].transportBlocks[0].orgId)
            .isEqualTo(discoveryData.transportBlocks[0].orgId)

        assertThat(dataFromParcel.transportDiscoveryData[0].transportBlocks[0].tdsFlags)
            .isEqualTo(discoveryData.transportBlocks[0].tdsFlags)

        assertThat(dataFromParcel.transportDiscoveryData[0].transportBlocks[0].totalBytes())
            .isEqualTo(discoveryData.transportBlocks[0].totalBytes())

        assertThat(dataFromParcel.transportDiscoveryData).containsExactly(discoveryData)

        assertThat(dataFromParcel).isEqualTo(data)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun includeTxPower() {
        val parcel = Parcel.obtain()
        val data = advertiseDataBuilder.setIncludeTxPowerLevel(true).build()
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = AdvertiseData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel.includeTxPowerLevel).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun describeContents() {
        val data = AdvertiseData.Builder().build()
        assertThat(data.describeContents()).isEqualTo(0)
    }
}
