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

import android.bluetooth.le.TransportBlock
import android.bluetooth.le.TransportDiscoveryData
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
 * Unit test cases for [TransportDiscoveryData].
 *
 * To run the test, use adb shell am instrument -e class
 * 'android.bluetooth.le.TransportDiscoveryDataTest' -w
 * 'com.android.bluetooth.tests/android.bluetooth.BluetoothTestRunner'
 */
@RunWith(AndroidJUnit4::class)
class TransportDiscoveryDataTest {

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().context
        Assume.assumeTrue(TestUtils.isBleSupported(context))
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun initList() {
        val parcel = Parcel.obtain()
        val transportBlocks = mutableListOf<TransportBlock>()
        transportBlocks.add(TransportBlock(1, 0, 4, byteArrayOf(0xF0.toByte(), 0x00, 0x02, 0x15)))
        val data = TransportDiscoveryData(1, transportBlocks)
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportDiscoveryData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun initByteArray() {
        val parcel = Parcel.obtain()
        val data =
            TransportDiscoveryData(
                byteArrayOf(0x01, 0x01, 0x00, 0x04, 0xF0.toByte(), 0x00, 0x02, 0x15)
            )
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportDiscoveryData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun getValues() {
        val parcel = Parcel.obtain()
        val data =
            TransportDiscoveryData(
                byteArrayOf(0x01, 0x01, 0x00, 0x04, 0xF0.toByte(), 0x00, 0x02, 0x15)
            )
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportDiscoveryData.CREATOR.createFromParcel(parcel)
        assertThat(data.transportBlocks.size).isEqualTo(1)
        assertThat(dataFromParcel.transportBlocks.size).isEqualTo(1)
        assertThat(data.transportBlocks[0]).isEqualTo(dataFromParcel.transportBlocks[0])
        assertThat(data.transportDataType).isEqualTo(1)
        assertThat(dataFromParcel.transportDataType).isEqualTo(1)
        assertThat(data).isEqualTo(dataFromParcel)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun totalBytes() {
        val parcel = Parcel.obtain()
        val data =
            TransportDiscoveryData(
                byteArrayOf(0x01, 0x01, 0x00, 0x04, 0xF0.toByte(), 0x00, 0x02, 0x15)
            )
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportDiscoveryData.CREATOR.createFromParcel(parcel)
        assertThat(data.totalBytes()).isEqualTo(8)
        assertThat(dataFromParcel.totalBytes()).isEqualTo(8)
        assertThat(data).isEqualTo(dataFromParcel)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun toByteArray() {
        val parcel = Parcel.obtain()
        val data =
            TransportDiscoveryData(
                byteArrayOf(0x01, 0x01, 0x00, 0x04, 0xF0.toByte(), 0x00, 0x02, 0x15)
            )
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportDiscoveryData.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel.toByteArray()).isEqualTo(data.toByteArray())
        assertThat(data).isEqualTo(dataFromParcel)
    }
}
