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
import android.bluetooth.le.DistanceMeasurementManager
import android.bluetooth.le.DistanceMeasurementMethod
import android.bluetooth.le.DistanceMeasurementParams
import android.bluetooth.le.DistanceMeasurementResult
import android.bluetooth.le.DistanceMeasurementSession
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.content.pm.PackageManager.FEATURE_BLUETOOTH_LE_CHANNEL_SOUNDING
import android.os.Build
import android.os.CancellationSignal
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiLevelUtil
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Correspondence
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DistanceMeasurementManagerTest {

    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val adapter = BlockingBluetoothAdapter.adapter
    private val context = InstrumentationRegistry.getInstrumentation().context
    private lateinit var device: BluetoothDevice
    private lateinit var distanceMeasurementManager: DistanceMeasurementManager

    private val testCallback =
        object : DistanceMeasurementSession.Callback {
            override fun onStarted(session: DistanceMeasurementSession) {}

            override fun onStartFail(reason: Int) {}

            override fun onStopped(session: DistanceMeasurementSession, reason: Int) {}

            override fun onResult(device: BluetoothDevice, result: DistanceMeasurementResult) {}
        }

    @Before
    fun setUp() {
        Assume.assumeTrue(ApiLevelUtil.isAtLeast(Build.VERSION_CODES.TIRAMISU))
        Assume.assumeTrue(context.isBleSupported())
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        Assume.assumeTrue(adapter.isDistanceMeasurementSupported == FEATURE_SUPPORTED)
        distanceMeasurementManager = adapter.distanceMeasurementManager!!
        device = adapter.getRemoteDevice("11:22:33:44:55:66")
    }

    @After
    fun tearDown() {
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun startMeasurementSession() {
        val params =
            DistanceMeasurementParams.Builder(device)
                .setDurationSeconds(15)
                .setFrequency(DistanceMeasurementParams.REPORT_FREQUENCY_LOW)
                .build()
        val signal: CancellationSignal? =
            distanceMeasurementManager.startMeasurementSession(
                params,
                context.mainExecutor,
                testCallback,
            )
        assertThat(signal).isNotNull()
        signal?.cancel()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getSupportedMethods() {
        val list = distanceMeasurementManager.supportedMethods
        assertThat(list).isNotNull()

        if (context.packageManager.hasSystemFeature(FEATURE_BLUETOOTH_LE_CHANNEL_SOUNDING)) {
            assertThat(list)
                .comparingElementsUsing(METHOD_ID_EQUALS)
                .contains(DistanceMeasurementMethod.DISTANCE_MEASUREMENT_METHOD_CHANNEL_SOUNDING)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getChannelSoundingMaxSupportedSecurityLevel() {
        val securityLevel =
            distanceMeasurementManager.getChannelSoundingMaxSupportedSecurityLevel(device)
        assertThat(securityLevel).isAtLeast(ChannelSoundingParams.CS_SECURITY_LEVEL_UNKNOWN)
        assertThat(securityLevel).isAtMost(ChannelSoundingParams.CS_SECURITY_LEVEL_FOUR)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getLocalChannelSoundingMaxSupportedSecurityLevel() {
        val securityLevel = distanceMeasurementManager.localChannelSoundingMaxSupportedSecurityLevel
        assertThat(securityLevel).isAtLeast(ChannelSoundingParams.CS_SECURITY_LEVEL_UNKNOWN)
        assertThat(securityLevel).isAtMost(ChannelSoundingParams.CS_SECURITY_LEVEL_FOUR)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getChannelSoundingSupportedSecurityLevels() {
        if (context.packageManager.hasSystemFeature(FEATURE_BLUETOOTH_LE_CHANNEL_SOUNDING)) {
            assertThat(distanceMeasurementManager.channelSoundingSupportedSecurityLevels)
                .isNotEmpty()
        } else {
            assertThrows(UnsupportedOperationException::class.java) {
                distanceMeasurementManager.channelSoundingSupportedSecurityLevels
            }
        }
    }

    companion object {
        private val METHOD_ID_EQUALS: Correspondence<DistanceMeasurementMethod, Int> =
            Correspondence.from({ method, methodId -> method.methodId == methodId }, "is equal to")
    }
}
