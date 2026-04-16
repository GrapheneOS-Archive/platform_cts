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
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_ALLOWED
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_UNKNOWN
import android.bluetooth.BluetoothProfile.STATE_CONNECTED
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.content.pm.PackageManager.FEATURE_BLUETOOTH
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.junit.MockitoRule
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
@LargeTest
class BluetoothHidDeviceTest {
    @get:Rule val mockito: MockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

    private lateinit var service: BluetoothHidDevice

    @Before
    fun setUp() {
        assumeTrue(context.packageManager.hasSystemFeature(FEATURE_BLUETOOTH))
        assumeTrue(BluetoothProperties.isProfileHidDeviceEnabled().orElse(false))

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.HID_DEVICE)).isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.HID_DEVICE), captor.capture())
        service = captor.firstValue as BluetoothHidDevice
        assertThat(service).isNotNull()

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
    }

    @After
    fun tearDown() {
        if (this::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, service)
        }
        uiAutomation.dropShellPermissionIdentity()
    }

    @Test
    fun closeProfileProxy() {
        adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, service)
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.HID_DEVICE))
    }

    @Test
    fun getDevicesMatchingConnectionStates() {
        assertThat(service.getDevicesMatchingConnectionStates(intArrayOf(STATE_CONNECTED)))
            .isEmpty()

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.getDevicesMatchingConnectionStates(null)).isEmpty()
    }

    @Test
    fun getConnectionState() {
        // Verify returns STATE_DISCONNECTED when invalid input is given
        assertThat(service.getConnectionState(null)).isEqualTo(STATE_DISCONNECTED)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns STATE_DISCONNECTED if bluetooth is not enabled
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
    }

    @Test
    fun connect() {
        assertThat(service.connect(device)).isFalse()
        uiAutomation.dropShellPermissionIdentity()
        assertThrows(SecurityException::class.java) { service.connect(device) }
    }

    @Test
    fun disconnect() {
        assertThat(service.disconnect(device)).isFalse()
        uiAutomation.dropShellPermissionIdentity()
        assertThrows(SecurityException::class.java) { service.disconnect(device) }
    }

    @Test
    fun getConnectedDevices() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.connectedDevices).isEmpty()
    }

    @Test
    fun setConnectionPolicy() {
        // Verify returns false when invalid input is given
        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_UNKNOWN)).isFalse()
        assertThat(service.setConnectionPolicy(mock<BluetoothDevice>(), CONNECTION_POLICY_ALLOWED))
            .isFalse()

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_FORBIDDEN)).isFalse()
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
    }
}
