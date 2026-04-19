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
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothA2dp.DYNAMIC_BUFFER_SUPPORT_A2DP_SOFTWARE_ENCODING
import android.bluetooth.BluetoothA2dp.DYNAMIC_BUFFER_SUPPORT_NONE
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecType
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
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
@LargeTest
class BluetoothA2dpTest {
    @get:Rule val mockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

    private lateinit var service: BluetoothA2dp

    @Before
    fun setUp() {
        assumeTrue(context.packageManager.hasSystemFeature(FEATURE_BLUETOOTH))
        assumeTrue(BluetoothProperties.isProfileA2dpSourceEnabled().orElse(false))

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.A2DP)).isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.A2DP), captor.capture())
        service = captor.firstValue as BluetoothA2dp
        assertThat(service).isNotNull()

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.A2DP, service)
        }
        uiAutomation.dropShellPermissionIdentity()
    }

    @Test
    fun closeProfileProxy() {
        adapter.closeProfileProxy(BluetoothProfile.A2DP, service)
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.A2DP))
    }

    @Test
    fun closeProfileProxy_onDifferentAdapter() {
        val testContext = context.createAttributionContext("test")
        val testAdapter = testContext.getSystemService(BluetoothManager::class.java).adapter

        assertThat(adapter).isNotEqualTo(testAdapter)

        testAdapter.closeProfileProxy(BluetoothProfile.A2DP, service)
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.A2DP))
    }

    @Test
    fun getConnectedDevices() {
        assertThat(service.connectedDevices).isEmpty()
    }

    @Test
    fun getDevicesMatchingConnectionStates() {
        assertThat(service.getDevicesMatchingConnectionStates(intArrayOf(STATE_CONNECTED)))
            .isEmpty()
    }

    @Test
    fun getConnectionState() {
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
    }

    @Test
    fun isA2dpPlaying() {
        assertThat(service.isA2dpPlaying(device)).isFalse()
    }

    @Test
    fun getSupportedCodecTypes() {
        assertFailsWith<SecurityException> { service.supportedCodecTypes }

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        val supportedCodecTypes = service.supportedCodecTypes
        assertThat(supportedCodecTypes).isNotNull()

        // getSupportedCodecTypes must not return null objects.
        for (codecType in supportedCodecTypes) {
            assertThat(codecType).isNotNull()
        }

        // Supported codecs must contain at least the mandatory SBC codec.
        assertThat(supportedCodecTypes)
            .contains(BluetoothCodecType.createFromType(BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC))
    }

    @Test
    fun getCodecStatus() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(service.getCodecStatus(device)).isNull()
    }

    @Test
    fun setCodecConfigPreference() {
        service.setCodecConfigPreference(mock<BluetoothDevice>(), mock<BluetoothCodecConfig>())
    }

    @Test
    fun setOptionalCodecsEnabled() {
        uiAutomation.dropShellPermissionIdentity()
        service.setOptionalCodecsEnabled(device, BluetoothA2dp.OPTIONAL_CODECS_PREF_UNKNOWN)
        service.setOptionalCodecsEnabled(device, BluetoothA2dp.OPTIONAL_CODECS_PREF_DISABLED)
        service.setOptionalCodecsEnabled(device, BluetoothA2dp.OPTIONAL_CODECS_PREF_ENABLED)
    }

    @Test
    fun getConnectionPolicy() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        assertThat(service.getConnectionPolicy(mock<BluetoothDevice>()))
            .isEqualTo(CONNECTION_POLICY_FORBIDDEN)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.getConnectionPolicy(device)).isEqualTo(CONNECTION_POLICY_FORBIDDEN)
    }

    @Test
    fun setConnectionPolicy() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        // Verify returns false when invalid input is given
        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_UNKNOWN)).isFalse()
        assertThat(service.setConnectionPolicy(mock<BluetoothDevice>(), CONNECTION_POLICY_ALLOWED))
            .isFalse()

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_FORBIDDEN)).isFalse()
    }

    @Test
    fun getDynamicBufferSupport() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        val dynamicBufferSupport = service.dynamicBufferSupport
        assertThat(dynamicBufferSupport).isAtLeast(DYNAMIC_BUFFER_SUPPORT_NONE)
        assertThat(dynamicBufferSupport).isAtMost(DYNAMIC_BUFFER_SUPPORT_A2DP_SOFTWARE_ENCODING)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns DYNAMIC_BUFFER_SUPPORT_NONE if bluetooth is not enabled
        assertThat(service.dynamicBufferSupport).isEqualTo(DYNAMIC_BUFFER_SUPPORT_NONE)
    }

    @Test
    fun getBufferConstraints() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        assertThat(service.bufferConstraints).isNotNull()
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        // Verify returns null if bluetooth is not enabled
        assertThat(service.bufferConstraints).isNull()
    }

    @Test
    fun setBufferLengthMillis() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        val sourceCodecTypeAAC = 1

        assertThat(service.setBufferLengthMillis(sourceCodecTypeAAC, 0)).isTrue()
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        // Verify returns null if bluetooth is not enabled
        assertThat(service.setBufferLengthMillis(sourceCodecTypeAAC, 0)).isFalse()
    }

    @Test
    fun optionalCodecs() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(service.isOptionalCodecsEnabled(device)).isEqualTo(-1)
        assertThat(service.isOptionalCodecsSupported(device)).isEqualTo(-1)

        service.enableOptionalCodecs(device)
        // Device is not in state machine so should not be enabled
        assertThat(service.isOptionalCodecsEnabled(device)).isEqualTo(-1)

        service.disableOptionalCodecs(device)
        assertThat(service.isOptionalCodecsEnabled(device)).isEqualTo(-1)
    }

    @Test
    fun setAvrcpAbsoluteVolume() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        service.setAvrcpAbsoluteVolume(0) // No crash should occurs
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
    }
}
