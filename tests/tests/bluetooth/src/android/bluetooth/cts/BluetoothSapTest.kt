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
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.STATE_CONNECTED
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.BluetoothSap
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.content.pm.PackageManager.FEATURE_BLUETOOTH
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.milliseconds
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.timeout
import org.mockito.Mockito.verify
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq

@RunWith(AndroidJUnit4::class)
@MediumTest
class BluetoothSapTest {
    @get:Rule val mockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

    private lateinit var service: BluetoothSap

    @Before
    fun setUp() {
        assumeTrue(context.packageManager.hasSystemFeature(FEATURE_BLUETOOTH))
        assumeTrue(BluetoothProperties.isProfileSapServerEnabled().orElse(false))

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.SAP)).isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.inWholeMilliseconds))
            .onServiceConnected(eq(BluetoothProfile.SAP), captor.capture())
        service = captor.firstValue as BluetoothSap
        if (::service.isInitialized) {
            assertThat(service).isNotNull()
        }

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.SAP, service)
        }
        uiAutomation.dropShellPermissionIdentity()
    }

    @Test
    fun closeProfileProxy() {
        service.close()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.inWholeMilliseconds))
            .onServiceDisconnected(eq(BluetoothProfile.SAP))
    }

    @Test
    @MediumTest
    fun getConnectedDevices() {
        assertThat(service.connectedDevices).isEmpty()

        uiAutomation.dropShellPermissionIdentity()
        assertThrows(SecurityException::class.java) { service.connectedDevices }
    }

    @Test
    @MediumTest
    fun getDevicesMatchingConnectionStates() {
        val connectionState = intArrayOf(STATE_CONNECTED)

        assertThat(service.getDevicesMatchingConnectionStates(connectionState)).isEmpty()

        uiAutomation.dropShellPermissionIdentity()
        assertThrows(SecurityException::class.java) {
            service.getDevicesMatchingConnectionStates(connectionState)
        }
    }

    @Test
    @MediumTest
    fun getConnectionState() {
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)

        uiAutomation.dropShellPermissionIdentity()
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
    }

    @Test
    @MediumTest
    fun setGetConnectionPolicy() {
        uiAutomation.dropShellPermissionIdentity()
        assertThrows(SecurityException::class.java) {
            service.setConnectionPolicy(device, CONNECTION_POLICY_FORBIDDEN)
        }
        assertThrows(SecurityException::class.java) { service.getConnectionPolicy(device) }
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = 500.milliseconds
    }
}
