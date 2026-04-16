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
import android.Manifest.permission.TETHER_PRIVILEGED
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothPan
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_ALLOWED
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_UNKNOWN
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.content.pm.PackageManager.FEATURE_BLUETOOTH
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import org.junit.After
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
class BluetoothPanTest {
    @get:Rule val mockito: MockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context

    private lateinit var service: BluetoothPan

    @Before
    fun setUp() {
        assumeTrue(context.packageManager.hasSystemFeature(FEATURE_BLUETOOTH))
        assumeTrue(
            BluetoothProperties.isProfilePanPanuEnabled().orElse(false) ||
                BluetoothProperties.isProfilePanNapEnabled().orElse(false)
        )

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.PAN)).isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.PAN), captor.capture())
        service = captor.firstValue as BluetoothPan
        assertThat(service).isNotNull()

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)
    }

    @After
    fun tearDown() {
        if (this::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.PAN, service)
        }
        TestUtil.dropPermissionAsShellUid()
    }

    @Test
    fun closeProfileProxy() {
        adapter.closeProfileProxy(BluetoothProfile.PAN, service)
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.PAN))
    }

    @Test
    fun getConnectedDevices() {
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
    fun getConnectionState() {
        // Verify returns false when invalid input is given
        assertThat(service.getConnectionState(mock<BluetoothDevice>()))
            .isEqualTo(STATE_DISCONNECTED)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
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

    @Test
    fun setAndCheckBluetoothTethering() {
        TestUtil.adoptPermissionAsShellUid(
            BLUETOOTH_CONNECT,
            BLUETOOTH_PRIVILEGED,
            TETHER_PRIVILEGED,
        )

        assertThat(service.isTetheringOn).isFalse()
        service.setBluetoothTethering(true)
        assertThat(service.isTetheringOn).isTrue()
        service.setBluetoothTethering(false)
        assertThat(service.isTetheringOn).isFalse()
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
    }
}
