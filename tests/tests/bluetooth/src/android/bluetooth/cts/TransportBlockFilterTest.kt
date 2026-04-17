/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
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

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.bluetooth.BluetoothAssignedNumbers.OrganizationId
import android.bluetooth.le.TransportBlockFilter
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SmallTest
class TransportBlockFilterTest {
    private val context = InstrumentationRegistry.getInstrumentation().context

    @Before
    fun setUp() {
        Assume.assumeTrue(context.isBleSupported())
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
    }

    @After
    fun tearDown() {
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun emptyTransportBlockFilterFromBuilder() {
        val filter = TransportBlockFilter.Builder(OrganizationId.BLUETOOTH_SIG).build()
        assertThat(filter.orgId).isEqualTo(OrganizationId.BLUETOOTH_SIG)
        assertThat(filter.tdsFlags).isEqualTo(0)
        assertThat(filter.tdsFlagsMask).isEqualTo(0)
        assertThat(filter.transportData).isNull()
        assertThat(filter.transportDataMask).isNull()
        assertThat(filter.wifiNanHash).isNull()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createTransportBlockFilterFromBuilder() {
        val filter =
            TransportBlockFilter.Builder(OrganizationId.WIFI_ALLIANCE_SERVICE_ADVERTISEMENT)
                .setTdsFlags(TEST_TDS_FLAG, TEST_TDS_FLAG_MASK)
                .setTransportData(TEST_TRANSPORT_DATA, TEST_TRANSPORT_DATA_MASK)
                .build()
        assertThat(filter.orgId).isEqualTo(OrganizationId.WIFI_ALLIANCE_SERVICE_ADVERTISEMENT)
        assertThat(filter.tdsFlags).isEqualTo(TEST_TDS_FLAG)
        assertThat(filter.tdsFlagsMask).isEqualTo(TEST_TDS_FLAG_MASK)
        assertThat(filter.transportData).isEqualTo(TEST_TRANSPORT_DATA)
        assertThat(filter.transportDataMask).isEqualTo(TEST_TRANSPORT_DATA_MASK)
        assertThat(filter.wifiNanHash).isNull()
        assertThat(filter.toString()).isNotNull()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createWifiNanTransportBlockFilterFromBuilder() {
        val filter =
            TransportBlockFilter.Builder(OrganizationId.WIFI_ALLIANCE_NEIGHBOR_AWARENESS_NETWORKING)
                .setTdsFlags(TEST_TDS_FLAG, TEST_TDS_FLAG_MASK)
                .setWifiNanHash(TEST_VALID_WIFI_NAN_HASH)
                .build()
        assertThat(filter.orgId)
            .isEqualTo(OrganizationId.WIFI_ALLIANCE_NEIGHBOR_AWARENESS_NETWORKING)
        assertThat(filter.tdsFlags).isEqualTo(TEST_TDS_FLAG)
        assertThat(filter.tdsFlagsMask).isEqualTo(TEST_TDS_FLAG_MASK)
        assertThat(filter.transportData).isNull()
        assertThat(filter.transportDataMask).isNull()
        assertThat(filter.wifiNanHash).isEqualTo(TEST_VALID_WIFI_NAN_HASH)
        assertThat(filter.toString()).isNotNull()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun cannotSetWifiNanHashForWrongOrgId() {
        val builder =
            TransportBlockFilter.Builder(OrganizationId.WIFI_ALLIANCE_SERVICE_ADVERTISEMENT)
                .setTdsFlags(TEST_TDS_FLAG, TEST_TDS_FLAG_MASK)
        assertThrows(IllegalArgumentException::class.java) {
            builder.setWifiNanHash(TEST_VALID_WIFI_NAN_HASH)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setTransportDataNonWifiNan() {
        val builder =
            TransportBlockFilter.Builder(OrganizationId.WIFI_ALLIANCE_SERVICE_ADVERTISEMENT)
                .setTdsFlags(TEST_TDS_FLAG, TEST_TDS_FLAG_MASK)
        assertThrows(IllegalArgumentException::class.java) {
            builder.setTransportData(TEST_TRANSPORT_DATA, TEST_TRANSPORT_DATA_MASK_LONG)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setTransportDataWifiNan() {
        val builder =
            TransportBlockFilter.Builder(OrganizationId.WIFI_ALLIANCE_NEIGHBOR_AWARENESS_NETWORKING)
                .setTdsFlags(TEST_TDS_FLAG, TEST_TDS_FLAG_MASK)
        assertThrows(IllegalArgumentException::class.java) {
            builder.setTransportData(TEST_TRANSPORT_DATA_LONG, TEST_TRANSPORT_DATA_MASK_LONG)
        }
    }

    companion object {
        private const val TEST_TDS_FLAG = 0x3
        private const val TEST_TDS_FLAG_MASK = 0b10
        private val TEST_TRANSPORT_DATA = byteArrayOf(0x0, 0x3, 0x2, 0x3, 0x4, 0x5)
        private val TEST_TRANSPORT_DATA_MASK = byteArrayOf(0x0, 0x1, 0xF, 0xF, 0xF, 0xF)
        private val TEST_TRANSPORT_DATA_LONG = byteArrayOf(0x0, 0x3, 0x2, 0x3, 0x4, 0x5, 0x6)
        private val TEST_TRANSPORT_DATA_MASK_LONG = byteArrayOf(0x0, 0x1, 0xF, 0xF, 0xF, 0xF, 0xF)
        private val TEST_VALID_WIFI_NAN_HASH = byteArrayOf(0x1, 0x2, 0x3, 0x4, 0x5, 0x6, 0x7, 0x8)
    }
}
