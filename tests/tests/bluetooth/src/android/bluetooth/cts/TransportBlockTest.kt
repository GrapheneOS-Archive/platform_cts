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
 * Unit test cases for [TransportBlock].
 *
 * To run the test, use adb shell am instrument -e class 'android.bluetooth.le.TransportBlockTest'
 * -w 'com.android.bluetooth.tests/android.bluetooth.BluetoothTestRunner'
 */
@RunWith(AndroidJUnit4::class)
class TransportBlockTest {

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().context
        Assume.assumeTrue(TestUtils.isBleSupported(context))
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun init() {
        val parcel = Parcel.obtain()
        val data = TransportBlock(1, 0, 2, byteArrayOf(0xF0.toByte(), 0x00))
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportBlock.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun initEmpty() {
        val parcel = Parcel.obtain()
        val data = TransportBlock(1, 0, 0, null)
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportBlock.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel).isEqualTo(data)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun totalBytes() {
        val parcel = Parcel.obtain()
        val data = TransportBlock(1, 0, 2, byteArrayOf(0xF0.toByte(), 0x00))
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportBlock.CREATOR.createFromParcel(parcel)
        assertThat(data.totalBytes()).isEqualTo(5)
        assertThat(dataFromParcel.totalBytes()).isEqualTo(5)
        assertThat(dataFromParcel).isEqualTo(data)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun getValues() {
        val parcel = Parcel.obtain()
        val data = TransportBlock(1, 3, 2, byteArrayOf(0xF0.toByte(), 0x00))
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportBlock.CREATOR.createFromParcel(parcel)
        assertThat(data.orgId).isEqualTo(1)
        assertThat(dataFromParcel.orgId).isEqualTo(1)
        assertThat(data.tdsFlags).isEqualTo(3)
        assertThat(dataFromParcel.tdsFlags).isEqualTo(3)
        assertThat(data.transportDataLength).isEqualTo(2)
        assertThat(dataFromParcel.transportDataLength).isEqualTo(2)
        assertThat(dataFromParcel.transportData).isEqualTo(data.transportData)
        assertThat(dataFromParcel).isEqualTo(data)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun toByteArray() {
        val parcel = Parcel.obtain()
        val data = TransportBlock(1, 0, 2, byteArrayOf(0xF0.toByte(), 0x00))
        data.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val dataFromParcel = TransportBlock.CREATOR.createFromParcel(parcel)
        assertThat(dataFromParcel.toByteArray()).isEqualTo(data.toByteArray())
        assertThat(dataFromParcel).isEqualTo(data)
    }
}
