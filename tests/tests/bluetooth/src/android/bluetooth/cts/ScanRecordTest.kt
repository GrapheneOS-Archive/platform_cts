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

import android.bluetooth.le.ScanRecord
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.ParcelUuid
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Expect
import com.google.common.truth.Truth.assertThat
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Unit test cases for {@link ScanRecord}. */
@RunWith(AndroidJUnit4::class)
class ScanRecordTest {
    @get:Rule val expect = Expect.create()

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @SmallTest
    @Test
    fun parser() {
        val context = InstrumentationRegistry.getInstrumentation().context
        Assume.assumeTrue(context.isBleSupported())

        val partialScanRecord =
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
                0x64, // name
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
                0x0d,
                0x11, // 16 bit service solicitation uuids
                0x03,
                0x50,
                0x01,
                0x02, // an unknown data type won't cause trouble
            )

        val tdsData =
            byteArrayOf(
                ScanRecord.DATA_TYPE_TRANSPORT_DISCOVERY_DATA.toByte(),
                0x42,
                0x43,
                0x02, /* len */
                0x08,
                0x09,
            )
        val tdsDataLength = byteArrayOf(tdsData.size.toByte())
        val scanRecord = partialScanRecord + tdsDataLength + tdsData
        val data = TestUtil.parseScanRecord(scanRecord)
        assertThat(data).isNotNull()

        expect.that(data!!.advertiseFlags).isEqualTo(0x1a)

        val uuid1 = ParcelUuid.fromString("0000110A-0000-1000-8000-00805F9B34FB")
        val uuid2 = ParcelUuid.fromString("0000110B-0000-1000-8000-00805F9B34FB")
        val uuid3 = ParcelUuid.fromString("0000110C-0000-1000-8000-00805F9B34FB")
        val uuid4 = ParcelUuid.fromString("0000110D-0000-1000-8000-00805F9B34FB")
        expect.that(data.serviceUuids).containsExactly(uuid1, uuid2)
        expect.that(data.serviceSolicitationUuids).containsExactly(uuid3, uuid4)

        expect.that(data.transportDiscoveryData?.toByteArray()).isEqualTo(tdsData)

        expect.that(data.deviceName).isEqualTo("Ped")
        expect.that(data.txPowerLevel).isEqualTo(-20)

        val manufacturerData = byteArrayOf(0x02, 0x15)
        expect.that(data.manufacturerSpecificData[0x00E0]).isEqualTo(manufacturerData)
        expect.that(data.getManufacturerSpecificData(0x00E0)).isEqualTo(manufacturerData)

        val serviceData = byteArrayOf(0x50, 0x64)
        expect.that(data.serviceData[uuid2]).isEqualTo(serviceData)
        expect.that(data.getServiceData(uuid2)).isEqualTo(serviceData)

        val adData = byteArrayOf(0x01, 0x02)
        expect.that(data.advertisingDataMap[0x50]).isEqualTo(adData)
    }
}
