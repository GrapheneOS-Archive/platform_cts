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
import android.bluetooth.BluetoothStatusCodes.FEATURE_SUPPORTED
import android.bluetooth.le.DistanceMeasurementResult
import android.bluetooth.le.DistanceMeasurementResult.NADM_ATTACK_IS_VERY_UNLIKELY
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Build
import android.os.Parcel
import android.os.SystemClock
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
import com.android.compatibility.common.util.ApiLevelUtil
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DistanceMeasurementResultTest {

    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val adapter = BlockingBluetoothAdapter.adapter
    private val context = InstrumentationRegistry.getInstrumentation().context

    @Before
    fun setUp() {
        Assume.assumeTrue(ApiLevelUtil.isAtLeast(Build.VERSION_CODES.TIRAMISU))
        Assume.assumeTrue(context.isBleSupported())
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        Assume.assumeTrue(adapter.isDistanceMeasurementSupported == FEATURE_SUPPORTED)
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
            val result =
                DistanceMeasurementResult.Builder(121.0, 120.0)
                    .setAzimuthAngle(90.0)
                    .setErrorAzimuthAngle(45.0)
                    .setAltitudeAngle(60.0)
                    .setErrorAltitudeAngle(30.0)
                    .build()
            result.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val resultFromParcel = DistanceMeasurementResult.CREATOR.createFromParcel(parcel)
            assertResultEquals(result, resultFromParcel)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetResultMeters() {
        val result = DistanceMeasurementResult.Builder(121.0, 120.0).build()
        assertThat(result.resultMeters).isEqualTo(121.0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetErrorMeters() {
        val result = DistanceMeasurementResult.Builder(121.0, 120.0).build()
        assertThat(result.errorMeters).isEqualTo(120.0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetAzimuthAngle() {
        val result = DistanceMeasurementResult.Builder(121.0, 120.0).setAzimuthAngle(60.0).build()
        assertThat(result.azimuthAngle).isEqualTo(60.0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetErrorAzimuthAngle() {
        val result =
            DistanceMeasurementResult.Builder(121.0, 120.0).setErrorAzimuthAngle(60.0).build()
        assertThat(result.errorAzimuthAngle).isEqualTo(60.0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetAltitudeAngle() {
        val result = DistanceMeasurementResult.Builder(121.0, 120.0).setAltitudeAngle(60.0).build()
        assertThat(result.altitudeAngle).isEqualTo(60.0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetErrorAltitudeAngle() {
        val result =
            DistanceMeasurementResult.Builder(121.0, 120.0).setErrorAltitudeAngle(60.0).build()
        assertThat(result.errorAltitudeAngle).isEqualTo(60.0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetDelaySpreadMeters() {
        val builder = DistanceMeasurementResult.Builder(121.0, 120.0)
        assertFailsWith<IllegalArgumentException> { builder.setDelaySpreadMeters(-1.0) }
        val result = builder.setDelaySpreadMeters(60.0).build()
        assertThat(result.delaySpreadMeters).isEqualTo(60.0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetConfidenceLevel() {
        val builder = DistanceMeasurementResult.Builder(121.0, 120.0)
        assertFailsWith<IllegalArgumentException> { builder.setConfidenceLevel(101.0) }
        val result = builder.setConfidenceLevel(0.5).build()
        assertThat(result.confidenceLevel).isEqualTo(0.5)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetDetectedAttackLevel() {
        val builder = DistanceMeasurementResult.Builder(121.0, 120.0)
        assertFailsWith<IllegalArgumentException> { builder.setDetectedAttackLevel(60) }
        val result = builder.setDetectedAttackLevel(NADM_ATTACK_IS_VERY_UNLIKELY).build()
        assertThat(result.detectedAttackLevel).isEqualTo(NADM_ATTACK_IS_VERY_UNLIKELY)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetVelocityMetersPerSecond() {
        val result =
            DistanceMeasurementResult.Builder(121.0, 120.0).setVelocityMetersPerSecond(60.0).build()
        assertThat(result.velocityMetersPerSecond).isEqualTo(60.0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetMeasurementTimestampNanos() {
        val timestamp = SystemClock.elapsedRealtimeNanos()
        val result =
            DistanceMeasurementResult.Builder(121.0, 120.0)
                .setMeasurementTimestampNanos(timestamp)
                .build()
        assertThat(result.measurementTimestampNanos).isEqualTo(timestamp)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_INCLUDE_POWER_AND_RSSI_IN_DISTANCE_MEASUREMENT_RESULT)
    fun setGetRemoteTxPower() {
        val remoteTxPowerDbm = -10
        val result =
            DistanceMeasurementResult.Builder(121.0, 120.0)
                .setRemoteTxPowerDbm(remoteTxPowerDbm)
                .build()
        assertThat(result.remoteTxPowerDbm).isEqualTo(remoteTxPowerDbm)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_INCLUDE_POWER_AND_RSSI_IN_DISTANCE_MEASUREMENT_RESULT)
    fun setGetRssiDbm() {
        val rssiDbm = -20
        val result = DistanceMeasurementResult.Builder(121.0, 120.0).setRssiDbm(rssiDbm).build()
        assertThat(result.rssiDbm).isEqualTo(rssiDbm)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun readWriteParcelForCs() {
        val parcel = Parcel.obtain()
        try {
            val result =
                DistanceMeasurementResult.Builder(10.0, 5.0)
                    .setDelaySpreadMeters(20.0)
                    .setConfidenceLevel(0.5)
                    .setDetectedAttackLevel(NADM_ATTACK_IS_VERY_UNLIKELY)
                    .setVelocityMetersPerSecond(30.0)
                    .build()
            result.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val resultFromParcel = DistanceMeasurementResult.CREATOR.createFromParcel(parcel)
            assertThat(resultFromParcel.delaySpreadMeters).isEqualTo(result.delaySpreadMeters)
            assertThat(resultFromParcel.confidenceLevel).isEqualTo(result.confidenceLevel)
            assertThat(resultFromParcel.detectedAttackLevel).isEqualTo(result.detectedAttackLevel)
            assertThat(resultFromParcel.velocityMetersPerSecond)
                .isEqualTo(result.velocityMetersPerSecond)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun readWriteParcelForCsMeasurementTimestamp() {
        val parcel = Parcel.obtain()
        try {
            val timestamp = SystemClock.elapsedRealtimeNanos()
            val result =
                DistanceMeasurementResult.Builder(10.0, 5.0)
                    .setMeasurementTimestampNanos(timestamp)
                    .build()
            result.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val resultFromParcel = DistanceMeasurementResult.CREATOR.createFromParcel(parcel)
            assertThat(resultFromParcel.measurementTimestampNanos)
                .isEqualTo(result.measurementTimestampNanos)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_INCLUDE_POWER_AND_RSSI_IN_DISTANCE_MEASUREMENT_RESULT)
    fun readWriteParcelForCsMeasurementTxPowerDbmAndReflectorRssiDbm() {
        val remoteTxPowerDbm = -10
        val reflectorRssiDbm = -20
        val parcel = Parcel.obtain()
        try {
            val result =
                DistanceMeasurementResult.Builder(10.0, 5.0)
                    .setRemoteTxPowerDbm(remoteTxPowerDbm)
                    .setRssiDbm(reflectorRssiDbm)
                    .build()
            result.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val resultFromParcel = DistanceMeasurementResult.CREATOR.createFromParcel(parcel)
            assertThat(resultFromParcel.remoteTxPowerDbm).isEqualTo(result.remoteTxPowerDbm)
            assertThat(resultFromParcel.rssiDbm).isEqualTo(result.rssiDbm)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun illegalArgument() {
        assertFailsWith<IllegalArgumentException> { DistanceMeasurementResult.Builder(-1.0, 0.0) }
        assertFailsWith<IllegalArgumentException> { DistanceMeasurementResult.Builder(10.0, -1.0) }
        val result = DistanceMeasurementResult.Builder(10.0, 5.0)
        assertFailsWith<IllegalArgumentException> { result.setAzimuthAngle(380.0) }
        assertFailsWith<IllegalArgumentException> { result.setErrorAzimuthAngle(380.0) }
        assertFailsWith<IllegalArgumentException> { result.setAltitudeAngle(180.0) }
        assertFailsWith<IllegalArgumentException> { result.setErrorAltitudeAngle(181.0) }
    }

    private fun assertResultEquals(p: DistanceMeasurementResult, other: DistanceMeasurementResult) {
        assertThat(p).isNotNull()
        assertThat(other).isNotNull()

        assertThat(p.resultMeters).isEqualTo(other.resultMeters)
        assertThat(p.errorMeters).isEqualTo(other.errorMeters)
        assertThat(p.azimuthAngle).isEqualTo(other.azimuthAngle)
        assertThat(p.errorAzimuthAngle).isEqualTo(other.errorAzimuthAngle)
        assertThat(p.altitudeAngle).isEqualTo(other.altitudeAngle)
        assertThat(p.errorAltitudeAngle).isEqualTo(other.errorAltitudeAngle)
    }
}
