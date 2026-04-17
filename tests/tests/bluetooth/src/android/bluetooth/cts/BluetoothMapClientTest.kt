/*
 * Copyright (C) 2024 The Android Open Source Project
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
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothMapClient
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_ALLOWED
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_UNKNOWN
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager.FEATURE_BLUETOOTH
import android.net.Uri
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.modules.utils.build.SdkLevel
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
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
@LargeTest
class BluetoothMapClientTest {
    @get:Rule val mockito = MockitoJUnit.rule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

    private lateinit var service: BluetoothMapClient

    @Before
    fun setUp() {
        assumeTrue(SdkLevel.isAtLeastT())
        assumeTrue(context.packageManager.hasSystemFeature(FEATURE_BLUETOOTH))
        assumeTrue(BluetoothProperties.isProfileMapClientEnabled().orElse(false))

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.MAP_CLIENT)).isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.MAP_CLIENT), captor.capture())
        service = captor.firstValue as BluetoothMapClient
        assertThat(service).isNotNull()

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.MAP_CLIENT, service)
        }
        uiAutomation.dropShellPermissionIdentity()
    }

    @Test
    fun closeProfileProxy() {
        service.close()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.MAP_CLIENT))
    }

    @Test
    fun getConnectedDevices() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.connectedDevices).isEmpty()
    }

    @Test
    fun getConnectionPolicy() {
        // Verify returns false when invalid input is given
        assertThat(service.getConnectionPolicy(mock<BluetoothDevice>()))
            .isEqualTo(CONNECTION_POLICY_FORBIDDEN)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.getConnectionPolicy(device)).isEqualTo(CONNECTION_POLICY_FORBIDDEN)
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
    fun getDevicesMatchingConnectionStates() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.getDevicesMatchingConnectionStates(intArrayOf())).isEmpty()
    }

    @Test
    fun sendMessage() {
        val contacts = HashSet<Uri>()
        val message = ""
        val sentIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(ACTION_MESSAGE_SENT_SUCCESSFULLY),
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
            )
        val deliveredIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(ACTION_MESSAGE_DELIVERED_SUCCESSFULLY),
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
            )

        // Verify returns false when invalid input device is given
        assertThat(
                service.sendMessage(
                    mock<BluetoothDevice>(),
                    contacts,
                    message,
                    sentIntent,
                    deliveredIntent,
                )
            )
            .isFalse()

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.sendMessage(device, contacts, message, sentIntent, deliveredIntent))
            .isFalse()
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
        private const val ACTION_MESSAGE_SENT_SUCCESSFULLY =
            "android.bluetooth.cts.BluetoothMapClientTest.MESSAGE_SENT_SUCCESSFULLY"
        private const val ACTION_MESSAGE_DELIVERED_SUCCESSFULLY =
            "android.bluetooth.cts.BluetoothMapClientTest.MESSAGE_DELIVERED_SUCCESSFULLY"

        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
    }
}
