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
import android.bluetooth.le.DistanceMeasurementMethod
import android.bluetooth.le.DistanceMeasurementMethod.DISTANCE_MEASUREMENT_METHOD_RSSI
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
import java.util.Objects
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DistanceMeasurementMethodTest {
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
            val method =
                DistanceMeasurementMethod.Builder(DISTANCE_MEASUREMENT_METHOD_RSSI)
                    .setAzimuthAngleSupported(true)
                    .setAltitudeAngleSupported(true)
                    .build()
            method.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val methodFromParcel = DistanceMeasurementMethod.CREATOR.createFromParcel(parcel)
            assertMethodEquals(method, methodFromParcel)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createFromParcelForMethodId() {
        val parcel = Parcel.obtain()
        try {
            val method = DistanceMeasurementMethod.Builder(DISTANCE_MEASUREMENT_METHOD_RSSI).build()
            method.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val methodFromParcel = DistanceMeasurementMethod.CREATOR.createFromParcel(parcel)
            assertThat(methodFromParcel.methodId).isEqualTo(method.methodId)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetId() {
        val method = DistanceMeasurementMethod.Builder(DISTANCE_MEASUREMENT_METHOD_RSSI).build()
        assertThat(method.id).isEqualTo(DISTANCE_MEASUREMENT_METHOD_RSSI)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetMethodId() {
        val method = DistanceMeasurementMethod.Builder(DISTANCE_MEASUREMENT_METHOD_RSSI).build()
        assertThat(method.methodId).isEqualTo(DISTANCE_MEASUREMENT_METHOD_RSSI)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isAzimuthAngleSupported() {
        val method =
            DistanceMeasurementMethod.Builder(DISTANCE_MEASUREMENT_METHOD_RSSI)
                .setAzimuthAngleSupported(true)
                .build()
        assertThat(method.isAzimuthAngleSupported).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isAltitudeAngleSupported() {
        val method =
            DistanceMeasurementMethod.Builder(DISTANCE_MEASUREMENT_METHOD_RSSI)
                .setAltitudeAngleSupported(true)
                .build()
        assertThat(method.isAltitudeAngleSupported).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun validHashCode() {
        val method =
            DistanceMeasurementMethod.Builder(DISTANCE_MEASUREMENT_METHOD_RSSI)
                .setAltitudeAngleSupported(true)
                .build()
        assertThat(method.hashCode()).isEqualTo(Objects.hash(DISTANCE_MEASUREMENT_METHOD_RSSI))
    }

    private fun assertMethodEquals(p: DistanceMeasurementMethod, other: DistanceMeasurementMethod) {
        assertThat(p).isNotNull()
        assertThat(other).isNotNull()

        assertThat(p.id).isEqualTo(other.id)
        assertThat(p.isAzimuthAngleSupported).isEqualTo(other.isAzimuthAngleSupported)
        assertThat(p.isAltitudeAngleSupported).isEqualTo(other.isAltitudeAngleSupported)
    }
}
