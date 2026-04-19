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
import android.bluetooth.BluetoothHapClient
import android.bluetooth.BluetoothHapPresetInfo
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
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
@SmallTest
class BluetoothHapClientTest {

    @get:Rule val mockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context

    private lateinit var service: BluetoothHapClient

    @Before
    fun setUp() {
        assumeTrue(SdkLevel.isAtLeastT())
        assumeTrue(context.isBleSupported())
        assumeTrue(BluetoothProperties.isProfileHapClientEnabled().orElse(false))

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.HAP_CLIENT)).isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.HAP_CLIENT), captor.capture())
        service = captor.firstValue as BluetoothHapClient
        assertThat(service).isNotNull()

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.HAP_CLIENT, service)
        }
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun closeProfileProxy() {
        service.close()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.HAP_CLIENT))
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectedDevices() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.connectedDevices).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getDevicesMatchingConnectionStates() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.getDevicesMatchingConnectionStates(intArrayOf())).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectionState() {
        assertThat(service.getConnectionState(mock<BluetoothDevice>()))
            .isEqualTo(STATE_DISCONNECTED)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
    }

    /** Verify getHapGroup() return -1 if Bluetooth is disabled. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getHapGroup() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        assertThat(service.getHapGroup(device)).isEqualTo(-1)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getActivePresetIndex() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns 0 if bluetooth is not enabled
        assertThat(service.getActivePresetIndex(device)).isEqualTo(0)
    }

    /** Verify getActivePresetInfo() return null if Bluetooth is disabled. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getActivePresetInfo() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        assertThat(service.getActivePresetInfo(device)).isNull()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun selectPreset() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        service.selectPreset(device, 1)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun selectPresetForGroup() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        service.selectPresetForGroup(1, 1)
    }

    /** Verify switchToNextPreset() will not cause exception when Bluetooth is disabled. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun switchToNextPreset() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        service.switchToNextPreset(device)
    }

    /** Verify switchToNextPresetForGroup() will not cause exception when Bluetooth is disabled. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun switchToNextPresetForGroup() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        service.switchToNextPresetForGroup(1)
    }

    /** Verify switchToPreviousPreset() doesn't cause exception when Bluetooth is disabled. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun switchToPreviousPreset() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        service.switchToPreviousPreset(device)
    }

    /**
     * Verify switchToPreviousPresetForGroup() doesn't cause exception when Bluetooth is disabled.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun switchToPreviousPresetForGroup() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        service.switchToPreviousPresetForGroup(1)
    }

    /** Verify switchToNextPresetForGroup() doesn't cause exception when Bluetooth is disabled. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getPresetInfo() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns null if bluetooth is not enabled
        assertThat(service.getPresetInfo(device, 1)).isNull()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getAllPresetInfo() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.getAllPresetInfo(device)).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun setPresetName() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        service.setPresetName(device, 1, "New Name")
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun setPresetNameForGroup() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        service.setPresetNameForGroup(1, 1, "New Name")
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun setGetConnectionPolicy() {
        assertThat(service.getConnectionPolicy(null)).isEqualTo(CONNECTION_POLICY_FORBIDDEN)

        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_FORBIDDEN)).isTrue()

        TestUtil.dropPermissionAsShellUid()
        assertFailsWith<SecurityException> {
            service.setConnectionPolicy(device, CONNECTION_POLICY_FORBIDDEN)
        }
        assertFailsWith<SecurityException> { service.getConnectionPolicy(device) }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun registerUnregisterCallback() {
        val executor = context.mainExecutor
        val mockCallback = mock<BluetoothHapClient.Callback>()

        service.registerCallback(executor, mockCallback)
        service.unregisterCallback(mockCallback)

        TestUtil.dropPermissionAsShellUid()
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.registerCallback(executor, mockCallback) }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun registerCallbackNoPermission() {
        TestUtil.dropPermissionAsShellUid()
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        val mockCallback = mock<BluetoothHapClient.Callback>()

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> {
            service.registerCallback(context.mainExecutor, mockCallback)
        }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
    }

    @Test
    // CTS doesn't run with a compatible remote device.
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    @Suppress("DirectInvocationOnMock")
    fun fakeCallbackCoverage() {
        val mockCallback = mock<BluetoothHapClient.Callback>()

        mockCallback.onPresetInfoChanged(
            mock<BluetoothDevice>(),
            mock<List<BluetoothHapPresetInfo>>(),
            0,
        )
        mockCallback.onPresetSelected(mock<BluetoothDevice>(), 0, 0)
        mockCallback.onPresetSelectionFailed(mock<BluetoothDevice>(), 0)
        mockCallback.onPresetSelectionForGroupFailed(0, 0)
        mockCallback.onSetPresetNameFailed(mock<BluetoothDevice>(), 0)
        mockCallback.onSetPresetNameForGroupFailed(0, 0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getHearingAidType() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns 0x00 if bluetooth is not enabled
        assertThat(service.getHearingAidType(device)).isEqualTo(0x00)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun supportsSynchronizedPresets() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.supportsSynchronizedPresets(device)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun supportsIndependentPresets() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.supportsIndependentPresets(device)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun supportsDynamicPresets() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.supportsDynamicPresets(device)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun supportsWritablePresets() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.supportsWritablePresets(device)).isFalse()
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
    }
}
