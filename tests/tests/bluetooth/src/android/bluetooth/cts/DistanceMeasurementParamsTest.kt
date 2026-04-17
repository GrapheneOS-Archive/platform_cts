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

import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothStatusCodes.FEATURE_SUPPORTED
import android.bluetooth.le.ChannelSoundingParams
import android.bluetooth.le.ChannelSoundingParams.CS_SECURITY_LEVEL_TWO
import android.bluetooth.le.ChannelSoundingParams.LOCATION_TYPE_OUTDOOR
import android.bluetooth.le.ChannelSoundingParams.SIGHT_TYPE_LINE_OF_SIGHT
import android.bluetooth.le.DistanceMeasurementMethod.DISTANCE_MEASUREMENT_METHOD_RSSI
import android.bluetooth.le.DistanceMeasurementParams
import android.bluetooth.le.DistanceMeasurementParams.REPORT_FREQUENCY_HIGH
import android.bluetooth.le.DistanceMeasurementParams.REPORT_FREQUENCY_LOW
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Build
import android.os.Parcel
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiLevelUtil
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DistanceMeasurementParamsTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val adapter = BlockingBluetoothAdapter.adapter
    private val context = InstrumentationRegistry.getInstrumentation().context

    private lateinit var device: BluetoothDevice

    @Before
    fun setUp() {
        Assume.assumeTrue(ApiLevelUtil.isAtLeast(Build.VERSION_CODES.TIRAMISU))
        Assume.assumeTrue(context.isBleSupported())
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        Assume.assumeTrue(adapter.isDistanceMeasurementSupported == FEATURE_SUPPORTED)
        device = adapter.getRemoteDevice("11:22:33:44:55:66")
    }

    @After
    fun tearDown() {
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createFromParcel() {
        val parcel = Parcel.obtain()
        try {
            val params = DistanceMeasurementParams.Builder(device).build()
            params.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val paramsFromParcel = DistanceMeasurementParams.CREATOR.createFromParcel(parcel)
            assertParamsEquals(params, paramsFromParcel)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun defaultParameters() {
        val params = DistanceMeasurementParams.Builder(device).build()
        assertThat(params.durationSeconds)
            .isEqualTo(DistanceMeasurementParams.getDefaultDurationSeconds())
        assertThat(params.frequency).isEqualTo(REPORT_FREQUENCY_LOW)
        assertThat(params.methodId).isEqualTo(DISTANCE_MEASUREMENT_METHOD_RSSI)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetDevice() {
        val params = DistanceMeasurementParams.Builder(device).build()
        assertThat(params.device).isEqualTo(device)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetDurationSeconds() {
        val params = DistanceMeasurementParams.Builder(device).setDurationSeconds(120).build()
        assertThat(params.durationSeconds).isEqualTo(120)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetFrequency() {
        val params =
            DistanceMeasurementParams.Builder(device).setFrequency(REPORT_FREQUENCY_HIGH).build()
        assertThat(params.frequency).isEqualTo(REPORT_FREQUENCY_HIGH)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetMethodId() {
        val params =
            DistanceMeasurementParams.Builder(device)
                .setMethodId(DISTANCE_MEASUREMENT_METHOD_RSSI)
                .build()
        assertThat(params.methodId).isEqualTo(DISTANCE_MEASUREMENT_METHOD_RSSI)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetChannelSoundingParams() {
        val csParams =
            ChannelSoundingParams.Builder().setSightType(SIGHT_TYPE_LINE_OF_SIGHT).build()
        val params =
            DistanceMeasurementParams.Builder(device).setChannelSoundingParams(csParams).build()
        assertThat(params.channelSoundingParams).isEqualTo(csParams)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun readWriteParcelForCs() {
        val parcel = Parcel.obtain()
        try {
            val csParams =
                ChannelSoundingParams.Builder()
                    .setSightType(SIGHT_TYPE_LINE_OF_SIGHT)
                    .setLocationType(LOCATION_TYPE_OUTDOOR)
                    .setCsSecurityLevel(CS_SECURITY_LEVEL_TWO)
                    .build()
            val params =
                DistanceMeasurementParams.Builder(device).setChannelSoundingParams(csParams).build()
            params.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val paramsFromParcel = DistanceMeasurementParams.CREATOR.createFromParcel(parcel)
            val csParamsFromParcel = paramsFromParcel.channelSoundingParams!!
            assertThat(csParamsFromParcel.sightType).isEqualTo(csParams.sightType)
            assertThat(csParamsFromParcel.locationType).isEqualTo(csParams.locationType)
            assertThat(csParamsFromParcel.csSecurityLevel).isEqualTo(csParams.csSecurityLevel)
        } finally {
            parcel.recycle()
        }
    }

    private fun assertParamsEquals(p: DistanceMeasurementParams, other: DistanceMeasurementParams) {
        assertThat(p).isNotNull()
        assertThat(other).isNotNull()

        assertThat(other.device).isEqualTo(p.device)
        assertThat(other.durationSeconds).isEqualTo(p.durationSeconds)
        assertThat(other.frequency).isEqualTo(p.frequency)
        assertThat(other.methodId).isEqualTo(p.methodId)
    }
}
