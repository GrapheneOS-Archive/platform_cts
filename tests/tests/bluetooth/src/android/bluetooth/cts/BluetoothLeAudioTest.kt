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
import android.bluetooth.BluetoothLeAudio
import android.bluetooth.BluetoothLeAudioCodecConfig
import android.bluetooth.BluetoothLeAudioCodecStatus
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.android.modules.utils.build.SdkLevel
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import kotlin.test.assertFailsWith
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
class BluetoothLeAudioTest {
    @get:Rule val mockitoRule = MockitoJUnit.rule()
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Mock private lateinit var callback: BluetoothLeAudio.Callback
    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val executor = context.mainExecutor

    private lateinit var service: BluetoothLeAudio

    @Before
    fun setUp() {
        assumeTrue(SdkLevel.isAtLeastT())
        assumeTrue(context.isBleSupported())
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assumeTrue(adapter.isLeAudioSupported == BluetoothStatusCodes.FEATURE_SUPPORTED)

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.LE_AUDIO)).isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.LE_AUDIO), captor.capture())
        service = captor.firstValue as BluetoothLeAudio
        assertThat(service).isNotNull()

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.LE_AUDIO, service)
        }
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun closeProfileProxy() {
        service.close()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.LE_AUDIO))
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getConnectedDevices() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.connectedDevices).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getDevicesMatchingConnectionStates() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.getDevicesMatchingConnectionStates(intArrayOf())).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getConnectionState() {
        // Verify returns false when invalid input is given
        assertThat(service.getConnectionState(mock<BluetoothDevice>()))
            .isEqualTo(STATE_DISCONNECTED)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getAudioLocation() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.getAudioLocation(device))
            .isEqualTo(BluetoothLeAudio.AUDIO_LOCATION_UNKNOWN)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isInbandRingtoneEnabled() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.isInbandRingtoneEnabled(BluetoothLeAudio.GROUP_ID_INVALID)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetConnectionPolicy() {
        assertThat(service.setConnectionPolicy(mock<BluetoothDevice>(), 0)).isFalse()
        assertThat(service.getConnectionPolicy(null)).isEqualTo(CONNECTION_POLICY_FORBIDDEN)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun registerCallbackNoPermission() {
        TestUtil.dropPermissionAsShellUid()
        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.registerCallback(executor, callback) }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun registerUnregisterCallback() {
        service.registerCallback(executor, callback)
        service.unregisterCallback(callback)
    }

    @Test
    // CTS doesn't run with a compatible remote device.
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    @Suppress("DirectInvocationOnMock")
    fun fakeCallbackCoverage() {
        callback.onBroadcastToUnicastFallbackGroupChanged(0)
        callback.onCodecConfigChanged(0, mock<BluetoothLeAudioCodecStatus>())
        callback.onGroupNodeAdded(mock<BluetoothDevice>(), 0)
        callback.onGroupNodeRemoved(mock<BluetoothDevice>(), 0)
        callback.onGroupStatusChanged(0, 0)
        callback.onGroupStreamStatusChanged(0, 0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getConnectedGroupLeadDevice() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        val groupId = 1

        // Verify returns null for unknown group id
        assertThat(service.getConnectedGroupLeadDevice(groupId)).isNull()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setVolume() {
        service.setVolume(42)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getCodecStatus() {
        assertThat(service.getCodecStatus(0)).isNull()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setCodecConfigPreference() {
        val codecConfig =
            BluetoothLeAudioCodecConfig.Builder()
                .setCodecType(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)
                .setCodecPriority(0)
                .build()

        service.setCodecConfigPreference(0, codecConfig, codecConfig)
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1"])
    @Test
    fun getGroupId() {
        try {
            TestUtil.dropPermissionAsShellUid()
            TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)
            service.getGroupId(device)
        } finally {
            TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun broadcastToUnicastFallbackGroup() {
        val groupId = 1

        Permissions.enforceEachPermissions(
            {
                service.broadcastToUnicastFallbackGroup = groupId
                listOf<String>()
            },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )

        Permissions.enforceEachPermissions(
            { service.broadcastToUnicastFallbackGroup },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )

        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            service.broadcastToUnicastFallbackGroup = groupId

            /* There is no such group - verify if it's not updated */
            assertThat(service.broadcastToUnicastFallbackGroup)
                .isEqualTo(BluetoothLeAudio.GROUP_ID_INVALID)
        }
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
    }
}
