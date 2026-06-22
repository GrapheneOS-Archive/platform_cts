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
import android.bluetooth.le.ChannelSoundingParams
import android.bluetooth.le.ChannelSoundingParams.CS_SECURITY_LEVEL_ONE
import android.bluetooth.le.ChannelSoundingParams.CS_SECURITY_LEVEL_TWO
import android.bluetooth.le.ChannelSoundingParams.LOCATION_TYPE_OUTDOOR
import android.bluetooth.le.ChannelSoundingParams.LOCATION_TYPE_UNKNOWN
import android.bluetooth.le.ChannelSoundingParams.ROLE_INITIATOR
import android.bluetooth.le.ChannelSoundingParams.ROLE_REFLECTOR
import android.bluetooth.le.ChannelSoundingParams.SIGHT_TYPE_LINE_OF_SIGHT
import android.bluetooth.le.ChannelSoundingParams.SIGHT_TYPE_UNKNOWN
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Parcel
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
import com.android.compatibility.common.util.CddTest
import com.android.modules.utils.build.SdkLevel
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChannelSoundingParamsTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val adapter = BlockingBluetoothAdapter.adapter
    private val context = InstrumentationRegistry.getInstrumentation().context

    @Before
    fun setUp() {
        Assume.assumeTrue(SdkLevel.isAtLeastV())
        Assume.assumeTrue(context.isBleSupported())
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)
        assertFailsWith<SecurityException> { adapter.isDistanceMeasurementSupported }

        // Verify throws SecurityException without permission.BLUETOOTH_CONNECT
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_PRIVILEGED)
        assertFailsWith<SecurityException> { adapter.isDistanceMeasurementSupported }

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
            val params =
                ChannelSoundingParams.Builder()
                    .setSightType(SIGHT_TYPE_LINE_OF_SIGHT)
                    .setLocationType(LOCATION_TYPE_OUTDOOR)
                    .setCsSecurityLevel(CS_SECURITY_LEVEL_TWO)
                    .build()
            params.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val paramsFromParcel = ChannelSoundingParams.CREATOR.createFromParcel(parcel)
            assertParamsEquals(params, paramsFromParcel)
        } finally {
            parcel.recycle()
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun defaultParameters() {
        val params = ChannelSoundingParams.Builder().build()
        assertThat(params.sightType).isEqualTo(SIGHT_TYPE_UNKNOWN)
        assertThat(params.locationType).isEqualTo(LOCATION_TYPE_UNKNOWN)
        assertThat(params.csSecurityLevel).isEqualTo(CS_SECURITY_LEVEL_ONE)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetSightType() {
        val builder = ChannelSoundingParams.Builder()
        assertFailsWith<IllegalArgumentException> { builder.setSightType(-1) }
        val params = builder.setSightType(SIGHT_TYPE_LINE_OF_SIGHT).build()
        assertThat(params.sightType).isEqualTo(SIGHT_TYPE_LINE_OF_SIGHT)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetLocationType() {
        val builder = ChannelSoundingParams.Builder()
        assertFailsWith<IllegalArgumentException> { builder.setLocationType(-1) }
        val params = builder.setLocationType(LOCATION_TYPE_OUTDOOR).build()
        assertThat(params.locationType).isEqualTo(LOCATION_TYPE_OUTDOOR)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetCsSecurityLevel() {
        val builder = ChannelSoundingParams.Builder()
        assertFailsWith<IllegalArgumentException> { builder.setCsSecurityLevel(-1) }
        val params = builder.setCsSecurityLevel(CS_SECURITY_LEVEL_TWO).build()
        assertThat(params.csSecurityLevel).isEqualTo(CS_SECURITY_LEVEL_TWO)
    }

    @RequiresFlagsEnabled(Flags.FLAG_CHANNEL_SOUNDING_API_ENHANCEMENTS)
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createFromParcelWithApiEnhancements() {
        val parcel = Parcel.obtain()
        try {
            val params =
                ChannelSoundingParams.Builder()
                    .setSightType(SIGHT_TYPE_LINE_OF_SIGHT)
                    .setLocationType(LOCATION_TYPE_OUTDOOR)
                    .setCsSecurityLevel(CS_SECURITY_LEVEL_TWO)
                    .setRole(ROLE_REFLECTOR)
                    .setRangingDataAccessibleToResponder(true)
                    .setMovingAverageFilterEnabled(true)
                    .build()
            params.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val paramsFromParcel = ChannelSoundingParams.CREATOR.createFromParcel(parcel)
            assertParamsEquals(params, paramsFromParcel)
            assertThat(paramsFromParcel.role).isEqualTo(ROLE_REFLECTOR)
            assertThat(paramsFromParcel.isRangingDataAccessibleToResponder).isTrue()
            assertThat(paramsFromParcel.isMovingAverageFilterEnabled).isTrue()
        } finally {
            parcel.recycle()
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_CHANNEL_SOUNDING_API_ENHANCEMENTS)
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun defaultParametersWithApiEnhancements() {
        val params = ChannelSoundingParams.Builder().build()
        assertThat(params.role).isEqualTo(ROLE_INITIATOR)
        assertThat(params.isRangingDataAccessibleToResponder).isFalse()
        assertThat(params.isMovingAverageFilterEnabled).isFalse()
    }

    @RequiresFlagsEnabled(Flags.FLAG_CHANNEL_SOUNDING_API_ENHANCEMENTS)
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetRole() {
        val builder = ChannelSoundingParams.Builder()
        assertFailsWith<IllegalArgumentException> { builder.setRole(-1) }
        val params = builder.setRole(ROLE_REFLECTOR).build()
        assertThat(params.role).isEqualTo(ROLE_REFLECTOR)
    }

    @RequiresFlagsEnabled(Flags.FLAG_CHANNEL_SOUNDING_API_ENHANCEMENTS)
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetRangingDataAccessibleToResponder() {
        val builder = ChannelSoundingParams.Builder()
        val params = builder.setRangingDataAccessibleToResponder(true).build()
        assertThat(params.isRangingDataAccessibleToResponder).isTrue()
    }

    @RequiresFlagsEnabled(Flags.FLAG_CHANNEL_SOUNDING_API_ENHANCEMENTS)
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetMovingAverageFilterEnabled() {
        val builder = ChannelSoundingParams.Builder()
        val params = builder.setMovingAverageFilterEnabled(true).build()
        assertThat(params.isMovingAverageFilterEnabled).isTrue()
    }

    private fun assertParamsEquals(p: ChannelSoundingParams, other: ChannelSoundingParams) {
        assertThat(p).isNotNull()
        assertThat(other).isNotNull()

        assertThat(p.sightType).isEqualTo(other.sightType)
        assertThat(p.locationType).isEqualTo(other.locationType)
        assertThat(p.csSecurityLevel).isEqualTo(other.csSecurityLevel)
    }
}
