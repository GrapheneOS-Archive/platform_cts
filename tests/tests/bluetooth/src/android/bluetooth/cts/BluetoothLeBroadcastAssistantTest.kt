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
import android.Manifest.permission.BLUETOOTH_SCAN
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothLeAudioCodecConfigMetadata
import android.bluetooth.BluetoothLeAudioContentMetadata
import android.bluetooth.BluetoothLeBroadcastAssistant
import android.bluetooth.BluetoothLeBroadcastChannel
import android.bluetooth.BluetoothLeBroadcastMetadata
import android.bluetooth.BluetoothLeBroadcastReceiveState
import android.bluetooth.BluetoothLeBroadcastSubgroup
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_ALLOWED
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_UNKNOWN
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.BluetoothStatusCodes.FEATURE_SUPPORTED
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.android.modules.utils.build.SdkLevel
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
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothLeBroadcastAssistantTest {
    @get:Rule val mockitoRule = MockitoJUnit.rule()

    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener
    @Mock private lateinit var callback: BluetoothLeBroadcastAssistant.Callback

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("EF:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val executor = Executor { it.run() } // synchronous Executor

    private lateinit var service: BluetoothLeBroadcastAssistant

    @Before
    fun setUp() {
        assumeTrue(SdkLevel.isAtLeastT())
        assumeTrue(context.isBleSupported())
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assumeTrue(adapter.isLeAudioBroadcastAssistantSupported == FEATURE_SUPPORTED)
        assertThat(BluetoothProperties.isProfileBapBroadcastAssistEnabled().orElse(false)).isTrue()

        assertThat(
                adapter.getProfileProxy(
                    context,
                    listener,
                    BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT,
                )
            )
            .isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT), captor.capture())
        service = captor.firstValue as BluetoothLeBroadcastAssistant
        assertThat(service).isNotNull()

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED, BLUETOOTH_SCAN)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT, service)
        }
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun closeProfileProxy() {
        service.close()
        verify(listener, timeout(PROXY_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT))
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun addSource() {
        val publicBroadcastMetadata =
            BluetoothLeAudioContentMetadata.Builder().setProgramInfo("Test").build()

        val metadata =
            BluetoothLeBroadcastMetadata.Builder()
                .setEncrypted(false)
                .setPublicBroadcast(false)
                .setBroadcastName("Test")
                .setSourceDevice(device, BluetoothDevice.ADDRESS_TYPE_RANDOM)
                .setSourceAdvertisingSid(1234)
                .setBroadcastId(42)
                .setBroadcastCode(null)
                .setPaSyncInterval(100)
                .setPresentationDelayMicros(345)
                .setAudioConfigQuality(1)
                .addSubgroup(createBroadcastSubgroup())
                .setPublicBroadcastMetadata(publicBroadcastMetadata)
                .build()

        // Verifies that it throws exception when no callback is registered
        assertFailsWith<IllegalStateException> { service.addSource(device, metadata, true) }

        service.registerCallback(executor, callback)

        // Verify that adding source without scanned/local broadcaster will fail
        service.addSource(device, metadata, true)
        verify(callback, timeout(PROXY_TIMEOUT.toMillis()))
            .onSourceAddFailed(device, metadata, BluetoothStatusCodes.ERROR_BAD_PARAMETERS)

        // Verify that removing unknown device will fail
        service.removeSource(device, 0)
        verify(callback, timeout(PROXY_TIMEOUT.toMillis()))
            .onSourceRemoveFailed(device, 0, BluetoothStatusCodes.ERROR_REMOTE_LINK_ERROR)

        // Do not forget to unregister callbacks
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getAllSources() {
        // Verify returns empty list if a device is not connected
        assertThat(service.getAllSources(device)).isEmpty()

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.getAllSources(device)).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun setConnectionPolicy() {
        // Verify that it returns unknown for an unknown test device
        assertThat(service.getConnectionPolicy(device)).isEqualTo(CONNECTION_POLICY_UNKNOWN)

        // Verify that it returns true even for an unknown test device
        assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_ALLOWED)).isTrue()

        // Verify that it returns the same value we set before
        assertThat(service.getConnectionPolicy(device)).isEqualTo(CONNECTION_POLICY_ALLOWED)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getMaximumSourceCapacity() {
        // Verifies that it returns 0 for an unknown test device
        assertThat(service.getMaximumSourceCapacity(device)).isEqualTo(0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getSourceMetadata() {
        val testSourceId = 1

        // Verifies permissions
        Permissions.enforceEachPermissions(
            { service.getSourceMetadata(device, testSourceId)!! },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )

        // Source id expect in range [0, 255]
        assertFailsWith<IllegalArgumentException> { service.getSourceMetadata(device, -1) }
        assertFailsWith<IllegalArgumentException> { service.getSourceMetadata(device, 256) }

        service.getSourceMetadata(device, testSourceId)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun isSearchInProgress() {
        // Verify that it returns false when search is not in progress
        assertThat(service.isSearchInProgress).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun modifySource() {
        val metadata =
            BluetoothLeBroadcastMetadata.Builder()
                .setEncrypted(false)
                .setPublicBroadcast(false)
                .setBroadcastName("Test")
                .setSourceDevice(device, BluetoothDevice.ADDRESS_TYPE_RANDOM)
                .setSourceAdvertisingSid(1234)
                .setBroadcastId(42)
                .setBroadcastCode(null)
                .setPaSyncInterval(100)
                .setPresentationDelayMicros(345)
                .addSubgroup(createBroadcastSubgroup())
                .build()

        // Verifies that it throws exception when callback is not registered
        assertFailsWith<IllegalStateException> { service.modifySource(device, 0, metadata) }

        service.registerCallback(executor, callback)

        // Verify failure callback when test device is not connected
        service.modifySource(device, 0, metadata)
        verify(callback, timeout(PROXY_TIMEOUT.toMillis()))
            .onSourceModifyFailed(device, 0, BluetoothStatusCodes.ERROR_REMOTE_LINK_ERROR)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun registerCallback() {
        // Verify that register and unregister callback will not cause any crush issues
        service.registerCallback(executor, callback)
        service.unregisterCallback(callback)
    }

    @Test
    // CTS doesn't run with a compatible remote device.
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    @Suppress("DirectInvocationOnMock")
    fun fakeCallbackCoverage() {
        callback.onReceiveStateChanged(
            mock<BluetoothDevice>(),
            0,
            mock<BluetoothLeBroadcastReceiveState>(),
        )
        callback.onSearchStartFailed(0)
        callback.onSearchStopFailed(0)
        callback.onSearchStopped(0)
        callback.onSourceAdded(mock<BluetoothDevice>(), 0, 0)
        callback.onSourceFound(mock<BluetoothLeBroadcastMetadata>())
        callback.onSourceLost(0)
        callback.onSourceModified(mock<BluetoothDevice>(), 0, 0)
        callback.onSourceRemoved(mock<BluetoothDevice>(), 0, 0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun startSearchingForSources() {
        // Verifies that it throws exception when no callback is registered
        assertFailsWith<IllegalStateException> { service.startSearchingForSources(emptyList()) }

        service.registerCallback(executor, callback)

        // Verify that starting search triggers callback with the right reason
        service.startSearchingForSources(emptyList())
        verify(callback, timeout(PROXY_TIMEOUT.toMillis()))
            .onSearchStarted(BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST)

        // Verify search state is right
        assertThat(service.isSearchInProgress).isTrue()

        // Verify that stopping search triggers the callback with the right reason
        service.stopSearchingForSources()
        verify(callback, timeout(PROXY_TIMEOUT.toMillis()))
            .onSearchStarted(BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST)

        // Verify search state is right
        assertThat(service.isSearchInProgress).isFalse()

        // Do not forget to unregister callbacks
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectedDevices() {
        // Verify returns empty list if no broadcast assistant device is connected
        assertThat(service.connectedDevices).isEmpty()

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.connectedDevices).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getDevicesMatchingConnectionStates() {
        val states = intArrayOf(BluetoothProfile.STATE_CONNECTED)

        // Verify returns empty list if no broadcast assistant device is connected
        assertThat(service.getDevicesMatchingConnectionStates(states)).isEmpty()

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns empty list if bluetooth is not enabled
        assertThat(service.getDevicesMatchingConnectionStates(states)).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectionState() {
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify returns false if bluetooth is not enabled
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
    }

    fun createBroadcastSubgroup(): BluetoothLeBroadcastSubgroup {
        val codecMetadata =
            BluetoothLeAudioCodecConfigMetadata.Builder()
                .setAudioLocation(0x01) // FRONT_LEFT
                .setSampleRate(0x01 shl 6) // SAMPLE_RATE_44100
                .setFrameDuration(0x01 shl 1) // FRAME_DURATION_10000
                .setOctetsPerFrame(100) // OCTETS_PER_FRAME
                .build()
        val contentMetadata =
            BluetoothLeAudioContentMetadata.Builder()
                .setProgramInfo("Test")
                .setLanguage("deu") // German language code in ISO 639-3
                .build()
        val builder =
            BluetoothLeBroadcastSubgroup.Builder()
                .setCodecId(42)
                .setCodecSpecificConfig(codecMetadata)
                .setContentMetadata(contentMetadata)
        val emptyMetadata = BluetoothLeAudioCodecConfigMetadata.Builder().build()
        val channel =
            BluetoothLeBroadcastChannel.Builder()
                .setChannelIndex(42)
                .setSelected(true)
                .setCodecMetadata(emptyMetadata)
                .build()
        builder.addChannel(channel)
        return builder.build()
    }

    companion object {
        private val PROXY_TIMEOUT = Duration.ofMillis(1000)
    }
}
