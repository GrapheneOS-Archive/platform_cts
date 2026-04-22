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

import android.bluetooth.BluetoothDevice.ADDRESS_TYPE_RANDOM
import android.bluetooth.BluetoothDevice.PHY_LE_1M
import android.bluetooth.BluetoothDevice.PHY_LE_2M
import android.bluetooth.BluetoothDevice.PHY_LE_CODED
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.AdvertisingSetParameters.INTERVAL_LOW
import android.bluetooth.le.AdvertisingSetParameters.INTERVAL_MAX
import android.bluetooth.le.AdvertisingSetParameters.INTERVAL_MEDIUM
import android.bluetooth.le.AdvertisingSetParameters.INTERVAL_MIN
import android.bluetooth.le.AdvertisingSetParameters.TX_POWER_MEDIUM
import android.bluetooth.le.AdvertisingSetParameters.TX_POWER_MIN
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Parcel
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdvertisingSetParametersTest {

    @get:Rule val checkFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        Assume.assumeTrue(context.isBleSupported())
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createFromParcel() {
        val parcel = Parcel.obtain()
        try {
            val params = AdvertisingSetParameters.Builder().build()
            params.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val paramsFromParcel = AdvertisingSetParameters.CREATOR.createFromParcel(parcel)
            assertParamsEquals(params, paramsFromParcel)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createFromParcelForDirectedAdvertising() {
        val parcel = Parcel.obtain()
        try {
            val params =
                AdvertisingSetParameters.Builder()
                    .setConnectable(true)
                    .setLegacyMode(true)
                    .setDirected(true)
                    .setHighDutyCycle(true)
                    .setPeerAddress("00:01:02:03:04:05")
                    .setPeerAddressType(ADDRESS_TYPE_RANDOM)
                    .build()
            params.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val paramsFromParcel = AdvertisingSetParameters.CREATOR.createFromParcel(parcel)
            assertThat(paramsFromParcel.isDirected).isTrue()
            assertThat(paramsFromParcel.isHighDutyCycle).isTrue()
            assertThat(paramsFromParcel.peerAddress).isEqualTo("00:01:02:03:04:05")
            assertThat(paramsFromParcel.peerAddressType).isEqualTo(ADDRESS_TYPE_RANDOM)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun defaultParameters() {
        val params = AdvertisingSetParameters.Builder().build()

        assertThat(params.isConnectable).isFalse()
        assertThat(params.isDiscoverable).isTrue()
        assertThat(params.isScannable).isFalse()
        assertThat(params.isLegacy).isFalse()
        assertThat(params.isAnonymous).isFalse()
        assertThat(params.includeTxPower()).isFalse()
        assertThat(params.primaryPhy).isEqualTo(PHY_LE_1M)
        assertThat(params.secondaryPhy).isEqualTo(PHY_LE_1M)
        assertThat(params.interval).isEqualTo(INTERVAL_LOW)
        assertThat(params.txPowerLevel).isEqualTo(TX_POWER_MEDIUM)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isConnectable() {
        val params = AdvertisingSetParameters.Builder().setConnectable(true).build()
        assertThat(params.isConnectable).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isDiscoverable() {
        val params = AdvertisingSetParameters.Builder().setDiscoverable(false).build()
        assertThat(params.isDiscoverable).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isScannable() {
        val params = AdvertisingSetParameters.Builder().setScannable(true).build()
        assertThat(params.isScannable).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isLegacyMode() {
        val params = AdvertisingSetParameters.Builder().setLegacyMode(true).build()
        assertThat(params.isLegacy).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun includeTxPower() {
        val params = AdvertisingSetParameters.Builder().setIncludeTxPower(true).build()
        assertThat(params.includeTxPower()).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setPrimaryPhyWithInvalidValue() {
        assertFailsWith<IllegalArgumentException> {
            AdvertisingSetParameters.Builder().setPrimaryPhy(PHY_LE_2M)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setPrimaryPhyWithLE1M() {
        val params = AdvertisingSetParameters.Builder().setPrimaryPhy(PHY_LE_1M).build()
        assertThat(params.primaryPhy).isEqualTo(PHY_LE_1M)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setPrimaryPhyWithLECoded() {
        val params = AdvertisingSetParameters.Builder().setPrimaryPhy(PHY_LE_CODED).build()
        assertThat(params.primaryPhy).isEqualTo(PHY_LE_CODED)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setSecondaryPhyWithInvalidValue() {
        val invalidSecondaryPhy = -1
        assertFailsWith<IllegalArgumentException> {
            AdvertisingSetParameters.Builder().setSecondaryPhy(invalidSecondaryPhy)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setSecondaryPhyWithLE1M() {
        val params = AdvertisingSetParameters.Builder().setSecondaryPhy(PHY_LE_1M).build()
        assertThat(params.secondaryPhy).isEqualTo(PHY_LE_1M)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setSecondaryPhyWithLE2M() {
        val params = AdvertisingSetParameters.Builder().setSecondaryPhy(PHY_LE_2M).build()
        assertThat(params.secondaryPhy).isEqualTo(PHY_LE_2M)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setSecondaryPhyWithLECoded() {
        val params = AdvertisingSetParameters.Builder().setSecondaryPhy(PHY_LE_CODED).build()
        assertThat(params.secondaryPhy).isEqualTo(PHY_LE_CODED)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setDirected() {
        val params =
            AdvertisingSetParameters.Builder()
                .setDirected(true)
                .setPeerAddress("00:01:02:03:04:05")
                .build()
        assertThat(params.isDirected).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setHighDutyCycle() {
        val params =
            AdvertisingSetParameters.Builder()
                .setConnectable(true)
                .setLegacyMode(true)
                .setDirected(true)
                .setHighDutyCycle(true)
                .setPeerAddress("00:01:02:03:04:05")
                .build()
        assertThat(params.isDirected).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setPeerAddress() {
        val params = AdvertisingSetParameters.Builder().setPeerAddress("00:01:02:03:04:05").build()
        assertThat(params.peerAddress).isEqualTo("00:01:02:03:04:05")
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setPeerAddressType() {
        val params =
            AdvertisingSetParameters.Builder().setPeerAddressType(ADDRESS_TYPE_RANDOM).build()
        assertThat(params.peerAddressType).isEqualTo(ADDRESS_TYPE_RANDOM)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun intervalWithInvalidValues() {
        assertFailsWith<IllegalArgumentException> {
            AdvertisingSetParameters.Builder().setInterval(INTERVAL_MIN - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            AdvertisingSetParameters.Builder().setInterval(INTERVAL_MAX + 1)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun interval() {
        val params = AdvertisingSetParameters.Builder().setInterval(INTERVAL_MEDIUM).build()
        assertThat(params.interval).isEqualTo(INTERVAL_MEDIUM)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun txPowerLevelWithInvalidValues() {
        assertFailsWith<IllegalArgumentException> {
            AdvertisingSetParameters.Builder().setTxPowerLevel(TX_POWER_MIN - 1)
        }
        assertFailsWith<IllegalArgumentException> {
            AdvertisingSetParameters.Builder().setTxPowerLevel(21)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun txPowerLevel() {
        val params = AdvertisingSetParameters.Builder().setTxPowerLevel(TX_POWER_MEDIUM).build()
        assertThat(params.txPowerLevel).isEqualTo(TX_POWER_MEDIUM)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isAnonymous() {
        val params = AdvertisingSetParameters.Builder().setAnonymous(true).build()
        assertThat(params.isAnonymous).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun describeContents() {
        val params = AdvertisingSetParameters.Builder().build()
        assertThat(params.describeContents()).isEqualTo(0)
    }

    private fun assertParamsEquals(p: AdvertisingSetParameters?, other: AdvertisingSetParameters?) {
        assertThat(p).isNotNull()
        assertThat(other).isNotNull()

        assertThat(p!!.isConnectable).isEqualTo(other!!.isConnectable)
        assertThat(p.isDiscoverable).isEqualTo(other.isDiscoverable)
        assertThat(p.isScannable).isEqualTo(other.isScannable)
        assertThat(p.isLegacy).isEqualTo(other.isLegacy)
        assertThat(p.isAnonymous).isEqualTo(other.isAnonymous)
        assertThat(p.includeTxPower()).isEqualTo(other.includeTxPower())
        assertThat(p.primaryPhy).isEqualTo(other.primaryPhy)
        assertThat(p.secondaryPhy).isEqualTo(other.secondaryPhy)
        assertThat(p.interval).isEqualTo(other.interval)
        assertThat(p.txPowerLevel).isEqualTo(other.txPowerLevel)
    }
}
