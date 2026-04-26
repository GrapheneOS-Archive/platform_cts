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
import android.bluetooth.AudioInputControl
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_ALLOWED
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_UNKNOWN
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.BluetoothVolumeControl
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil
import android.content.pm.PackageManager.FEATURE_BLUETOOTH
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import java.util.concurrent.Executor
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.timeout
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class BluetoothVolumeControlTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    @get:Rule val mockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var callback: BluetoothVolumeControl.Callback
    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val executor = context.mainExecutor

    private lateinit var service: BluetoothVolumeControl

    @Before
    fun setUp() {
        assumeTrue(context.packageManager.hasSystemFeature(FEATURE_BLUETOOTH))

        /* If Le Audio is supported then Volume Control shall be supported */
        assertThat(
                !BluetoothProperties.isProfileBapUnicastClientEnabled().orElse(false) ||
                    BluetoothProperties.isProfileVcpControllerEnabled().orElse(false)
            )
            .isTrue()
        assumeTrue(BluetoothProperties.isProfileVcpControllerEnabled().orElse(false))

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.VOLUME_CONTROL))
            .isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.VOLUME_CONTROL), captor.capture())
        service = captor.firstValue as BluetoothVolumeControl
        assertThat(service).isNotNull()

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.VOLUME_CONTROL, service)
        }
        TestUtil.dropPermissionAsShellUid()
    }

    @Test
    fun closeProfileProxy() {
        service.close()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.VOLUME_CONTROL))
    }

    @Test
    fun getConnectedDevices() {
        Permissions.enforceEachPermissions(
            { service.connectedDevices },
            listOf(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED),
        )

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.connectedDevices).isEmpty()
    }

    @Test
    fun getDevicesMatchingConnectionStates() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.getDevicesMatchingConnectionStates(null)).isEmpty()
    }

    @Test
    fun registerUnregisterCallback() {
        service.registerCallback(executor, callback)
        service.unregisterCallback(callback)

        TestUtil.dropPermissionAsShellUid()
        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.registerCallback(executor, callback) }
    }

    @Test
    // CTS doesn't run with a compatible remote device.
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    fun fakeCallbackCoverage() {
        callback.onVolumeOffsetChanged(mock<BluetoothDevice>(), 0)
        callback.onVolumeOffsetChanged(mock<BluetoothDevice>(), 0, 0)
        callback.onVolumeOffsetAudioLocationChanged(mock<BluetoothDevice>(), 0, 0)
        callback.onVolumeOffsetAudioDescriptionChanged(mock<BluetoothDevice>(), 0, "foo")
        callback.onDeviceVolumeChanged(mock<BluetoothDevice>(), 0)
    }

    @Test
    fun setVolumeOffset() {
        service.setVolumeOffset(device, 0)

        enforceConnectAndPrivileged { service.setVolumeOffset(device, 0) }
        enforceConnectAndPrivileged { service.setVolumeOffset(device, 0, 0) }
    }

    @Test
    fun setDeviceVolume() {
        val testVolume = 43

        service.setDeviceVolume(device, testVolume, true)
        service.setDeviceVolume(device, testVolume, false)

        // volume expect in range [0, 255]
        assertFailsWith<IllegalArgumentException> { service.setDeviceVolume(device, -1, true) }
        assertFailsWith<IllegalArgumentException> { service.setDeviceVolume(device, 256, true) }

        enforceConnectAndPrivileged { service.setDeviceVolume(device, testVolume, true) }
    }

    @Test
    fun isVolumeOffsetAvailable() {
        enforceConnectAndPrivileged { service.isVolumeOffsetAvailable(device) }

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        assertThat(service.isVolumeOffsetAvailable(device)).isFalse()
    }

    @Test
    fun getNumberOfVolumeOffsetInstances() {
        enforceConnectAndPrivileged { service.getNumberOfVolumeOffsetInstances(device) }

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns 0 if bluetooth is not enabled
        assertThat(service.getNumberOfVolumeOffsetInstances(device)).isEqualTo(0)
    }

    @Test
    fun getConnectionState() {
        // Verify returns false when invalid input is given
        assertThat(service.getConnectionState(null)).isEqualTo(STATE_DISCONNECTED)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
    }

    @Test
    fun getConnectionPolicy() {
        // Verify returns false when invalid input is given
        assertThat(service.getConnectionPolicy(mock<BluetoothDevice>()))
            .isEqualTo(CONNECTION_POLICY_FORBIDDEN)

        enforceConnectAndPrivileged { service.getConnectionPolicy(device) }

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.getConnectionPolicy(device)).isEqualTo(CONNECTION_POLICY_FORBIDDEN)
    }

    @Test
    fun setConnectionPolicy() {
        // Verify returns false when invalid input is given
        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_UNKNOWN)).isFalse()
        assertThat(service.setConnectionPolicy(mock<BluetoothDevice>(), CONNECTION_POLICY_ALLOWED))
            .isFalse()

        enforceConnectAndPrivileged {
            service.setConnectionPolicy(device, CONNECTION_POLICY_ALLOWED)
        }
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_FORBIDDEN)).isFalse()
    }

    @Test
    fun getAudioInputControlServices() {
        Permissions.enforceEachPermissions(
            { service.getAudioInputControlServices(device) },
            listOf(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED),
        )

        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(service.getAudioInputControlServices(device)).isNotNull()
        }
    }

    // CTS doesn't run with a compatible remote device.
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    @Test
    fun fakeAicsCallbackCoverage() {
        val aics = mock<AudioInputControl>()
        val aicsCallback = mock<AudioInputControl.AudioInputCallback>()
        aics.registerCallback(mock<Executor>(), aicsCallback)
        aics.unregisterCallback(aicsCallback)
        aics.audioInputType
        aics.gainSettingUnit
        aics.gainSettingMin
        aics.gainSettingMax
        aics.description
        aics.isDescriptionWritable
        val description = "description"
        aics.description = description
        aics.audioInputStatus
        aics.gainSetting
        aics.gainSetting = 0
        aics.gainMode
        aics.setGainMode(0)
        aics.mute
        aics.setMute(0)
        aicsCallback.onDescriptionChanged(description)
        aicsCallback.onAudioInputStatusChanged(0)
        aicsCallback.onGainSettingChanged(0)
        aicsCallback.onSetGainSettingFailed()
        aicsCallback.onMuteChanged(0)
        aicsCallback.onSetMuteFailed()
        aicsCallback.onGainModeChanged(0)
        aicsCallback.onSetGainModeFailed()
    }

    private fun enforceConnectAndPrivileged(runnable: () -> Unit) {
        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)
        assertFailsWith<SecurityException> { runnable() }

        // Verify throws SecurityException without permission.BLUETOOTH_CONNECT
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_PRIVILEGED)
        assertFailsWith<SecurityException> { runnable() }
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
    }
}
