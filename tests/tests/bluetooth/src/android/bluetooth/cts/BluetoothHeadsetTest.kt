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
import android.Manifest.permission.MODIFY_PHONE_STATE
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_ALLOWED
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_UNKNOWN
import android.bluetooth.BluetoothProfile.STATE_CONNECTED
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil.hasBluetooth
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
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
class BluetoothHeadsetTest {

    @get:Rule val mockitoRule = MockitoJUnit.rule()
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

    private lateinit var service: BluetoothHeadset

    @Before
    fun setUp() {
        assumeTrue(context.hasBluetooth())
        assumeTrue(BluetoothProperties.isProfileHfpAgEnabled().orElse(false))

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.HEADSET)).isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.HEADSET), captor.capture())
        service = captor.firstValue as BluetoothHeadset
        assertThat(service).isNotNull()

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.HEADSET, service)
        }
        uiAutomation.dropShellPermissionIdentity()
    }

    @Test
    fun closeProfileProxy() {
        adapter.closeProfileProxy(BluetoothProfile.HEADSET, service)
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.HEADSET))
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
    fun isAudioConnected() {
        assertThat(service.isAudioConnected(device)).isFalse()
        assertThat(service.isAudioConnected(null)).isFalse()

        // Verify the method returns false when Bluetooth is off and you supply a valid device
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.isAudioConnected(device)).isFalse()
    }

    @Test
    fun isNoiseReductionSupported() {
        assertThat(service.isNoiseReductionSupported(device)).isFalse()
        assertThat(service.isNoiseReductionSupported(mock<BluetoothDevice>())).isFalse()

        // Verify the method returns false when Bluetooth is off and you supply a valid device
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.isNoiseReductionSupported(device)).isFalse()
    }

    @Test
    fun isVoiceRecognitionSupported() {
        assertThat(service.isVoiceRecognitionSupported(device)).isFalse()
        assertThat(service.isVoiceRecognitionSupported(mock<BluetoothDevice>())).isFalse()

        // Verify the method returns false when Bluetooth is off and you supply a valid device
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.isVoiceRecognitionSupported(device)).isFalse()
    }

    @Test
    fun sendVendorSpecificResultCode() {
        assertFailsWith<IllegalArgumentException> {
            service.sendVendorSpecificResultCode(device, null, null)
        }

        assertThat(service.sendVendorSpecificResultCode(device, "", "")).isFalse()
        assertThat(service.sendVendorSpecificResultCode(null, "", "")).isFalse()

        // Verify the method returns false when Bluetooth is off and you supply a valid device
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.sendVendorSpecificResultCode(device, "", "")).isFalse()
    }

    @Test
    fun connect() {
        // Verify returns false when invalid input is given
        assertThat(service.connect(null)).isFalse()

        // Verify it returns false for a device that has CONNECTION_POLICY_FORBIDDEN
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, MODIFY_PHONE_STATE)
        if (Flags.enforceBluetoothPrivilegedForHeadset()) {
            assertFailsWith<SecurityException> { service.connect(device) }
            uiAutomation.adoptShellPermissionIdentity(
                BLUETOOTH_CONNECT,
                MODIFY_PHONE_STATE,
                BLUETOOTH_PRIVILEGED,
            )
        }
        assertThat(service.connect(device)).isFalse()

        // Verify returns false if bluetooth is not enabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.connect(device)).isFalse()
    }

    @Test
    fun disconnect() {
        // Verify returns false when invalid input is given
        assertThat(service.disconnect(null)).isFalse()

        // Verify it returns false for a device that has CONNECTION_POLICY_FORBIDDEN
        if (Flags.enforceBluetoothPrivilegedForHeadset()) {
            assertFailsWith<SecurityException> { service.disconnect(device) }
            uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        }
        assertThat(service.disconnect(device)).isFalse()

        // Verify returns false if bluetooth is not enabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.disconnect(device)).isFalse()
    }

    @Test
    fun getConnectionPolicy() {
        // Verify returns false when invalid input is given
        assertThat(service.getConnectionPolicy(mock<BluetoothDevice>()))
            .isEqualTo(CONNECTION_POLICY_FORBIDDEN)

        // Verify returns CONNECTION_POLICY_FORBIDDEN if bluetooth is not enabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.getConnectionPolicy(device)).isEqualTo(CONNECTION_POLICY_FORBIDDEN)
    }

    @Test
    fun setConnectionPolicy() {
        // Verify returns false when invalid input is given
        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_UNKNOWN)).isFalse()
        assertThat(service.setConnectionPolicy(mock<BluetoothDevice>(), CONNECTION_POLICY_ALLOWED))
            .isFalse()

        // Verify returns false if bluetooth is not enabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_FORBIDDEN)).isFalse()
    }

    @Test
    fun getAudioState() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(service.getAudioState(device))
            .isEqualTo(BluetoothHeadset.STATE_AUDIO_DISCONNECTED)
    }

    @Test
    fun connectAudio() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(service.connectAudio()).isEqualTo(BluetoothStatusCodes.ERROR_NO_ACTIVE_DEVICES)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.connectAudio())
            .isEqualTo(BluetoothStatusCodes.ERROR_PROFILE_SERVICE_NOT_BOUND)
    }

    @Test
    fun disconnectAudio() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(service.disconnectAudio())
            .isEqualTo(BluetoothStatusCodes.ERROR_NO_ACTIVE_DEVICES)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.disconnectAudio())
            .isEqualTo(BluetoothStatusCodes.ERROR_PROFILE_SERVICE_NOT_BOUND)
    }

    @Test
    fun startScoUsingVirtualVoiceCall() {
        uiAutomation.adoptShellPermissionIdentity(
            BLUETOOTH_CONNECT,
            BLUETOOTH_PRIVILEGED,
            MODIFY_PHONE_STATE,
        )

        assertThat(service.startScoUsingVirtualVoiceCall()).isFalse()
    }

    @Test
    fun stopScoUsingVirtualVoiceCall() {
        uiAutomation.adoptShellPermissionIdentity(
            BLUETOOTH_CONNECT,
            BLUETOOTH_PRIVILEGED,
            MODIFY_PHONE_STATE,
        )

        assertThat(service.stopScoUsingVirtualVoiceCall()).isFalse()
    }

    @Test
    fun isInbandRingingEnabled() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.isInbandRingingEnabled).isFalse()
    }

    @Test
    fun setGetAudioRouteAllowed() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(service.setAudioRouteAllowed(true)).isEqualTo(BluetoothStatusCodes.SUCCESS)
        assertThat(service.audioRouteAllowed).isEqualTo(BluetoothStatusCodes.ALLOWED)

        assertThat(service.setAudioRouteAllowed(false)).isEqualTo(BluetoothStatusCodes.SUCCESS)
        assertThat(service.audioRouteAllowed).isEqualTo(BluetoothStatusCodes.NOT_ALLOWED)
    }

    @RequiresFlagsEnabled(Flags.FLAG_HFP_GET_CODEC_API)
    @Test
    fun getCodecType() {
        assertThat(service.getCodecType(device)).isEqualTo(BluetoothHeadset.CODEC_TYPE_UNSUPPORTED)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.getCodecType(device)).isEqualTo(BluetoothHeadset.CODEC_TYPE_UNSUPPORTED)
    }

    @RequiresFlagsEnabled(Flags.FLAG_HFP_GET_CODEC_API)
    @Test
    fun getCodecType_withoutPermission_throwsSecurityException() {
        Permissions.enforce(BLUETOOTH_CONNECT) { service.getCodecType(device) }
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
    }
}
