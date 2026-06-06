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
import android.bluetooth.BluetoothLeAudioContentMetadata
import android.bluetooth.BluetoothLeBroadcast
import android.bluetooth.BluetoothLeBroadcastMetadata
import android.bluetooth.BluetoothLeBroadcastSettings
import android.bluetooth.BluetoothLeBroadcastSubgroupSettings
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.BluetoothStatusCodes.FEATURE_SUPPORTED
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
import org.mockito.ArgumentCaptor
import org.mockito.Captor
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothLeBroadcastTest {

    @get:Rule val mockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener
    @Mock private lateinit var callback: BluetoothLeBroadcast.Callback

    @Captor private lateinit var broadcastIdCaptor: ArgumentCaptor<Int>

    private val adapter = BlockingBluetoothAdapter.adapter
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val executor = context.mainExecutor

    private lateinit var service: BluetoothLeBroadcast

    @Before
    fun setUp() {
        assumeTrue(SdkLevel.isAtLeastT())
        assumeTrue(context.isBleSupported())
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assumeTrue(adapter.isLeAudioBroadcastSourceSupported == FEATURE_SUPPORTED)
        assertThat(BluetoothProperties.isProfileBapBroadcastSourceEnabled().orElse(false)).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.LE_AUDIO_BROADCAST))
            .isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.LE_AUDIO_BROADCAST), captor.capture())
        service = captor.firstValue as BluetoothLeBroadcast
        assertThat(service).isNotNull()

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.LE_AUDIO_BROADCAST, service)
        }
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun closeProfileProxy() {
        service.close()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.LE_AUDIO_BROADCAST))
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectedDevices() {
        // Verify if asserts as Broadcaster is not connection-oriented profile
        assertFailsWith<UnsupportedOperationException> { service.connectedDevices }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getDevicesMatchingConnectionStates() {
        // Verify if asserts as Broadcaster is not connection-oriented profile
        assertFailsWith<UnsupportedOperationException> {
            service.getDevicesMatchingConnectionStates(intArrayOf())
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectionState() {
        // Verify if asserts as Broadcaster is not connection-oriented profile
        assertFailsWith<UnsupportedOperationException> {
            service.getConnectionState(mock<BluetoothDevice>())
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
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
        callback.onBroadcastMetadataChanged(0, mock<BluetoothLeBroadcastMetadata>())
        callback.onBroadcastStartFailed(0)
        callback.onBroadcastStopFailed(0)
        callback.onBroadcastUpdateFailed(0, 0)
        callback.onBroadcastUpdated(0, 0)
        callback.onPlaybackStarted(0, 0)
        callback.onPlaybackStopped(0, 0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun registerCallbackNoPermission() {
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.registerCallback(executor, callback) }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun startBroadcast() {
        val contentMetadataBuilder = BluetoothLeAudioContentMetadata.Builder()
        val broadcastCode = byteArrayOf(1, 2, 3, 4, 5, 6)

        // Verifies that it throws exception when no callback is registered
        assertFailsWith<IllegalStateException> {
            service.startBroadcast(contentMetadataBuilder.build(), broadcastCode)
        }
        service.registerCallback(executor, callback)

        service.startBroadcast(contentMetadataBuilder.build(), broadcastCode)
        verify(callback, timeout(BROADCAST_CALLBACK_TIMEOUT.toMillis()))
            .onBroadcastStarted(
                eq(BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST),
                broadcastIdCaptor.capture(),
            )

        service.stopBroadcast(broadcastIdCaptor.value)
        verify(callback, timeout(BROADCAST_CALLBACK_TIMEOUT.toMillis()))
            .onBroadcastStopped(eq(BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST), any())

        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun startBroadcastWithoutPrivilegedPermission() {
        val contentMetadataBuilder = BluetoothLeAudioContentMetadata.Builder()
        val broadcastCode = byteArrayOf(1, 2, 3, 4, 5, 6)
        service.registerCallback(executor, callback)

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> {
            service.startBroadcast(contentMetadataBuilder.build(), broadcastCode)
        }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun startBroadcastGroup() {
        val broadcastSettingsBuilder = BluetoothLeBroadcastSettings.Builder()
        val subgroupSettings = arrayOf(createBroadcastSubgroupSettings())
        for (setting in subgroupSettings) {
            broadcastSettingsBuilder.addSubgroupSettings(setting)
        }
        // Verifies that it throws exception when no callback is registered
        assertFailsWith<IllegalStateException> {
            service.startBroadcast(broadcastSettingsBuilder.build())
        }
        service.registerCallback(executor, callback)

        service.startBroadcast(broadcastSettingsBuilder.build())
        verify(callback, timeout(BROADCAST_CALLBACK_TIMEOUT.toMillis()))
            .onBroadcastStarted(
                eq(BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST),
                broadcastIdCaptor.capture(),
            )

        service.stopBroadcast(broadcastIdCaptor.value)
        verify(callback, timeout(BROADCAST_CALLBACK_TIMEOUT.toMillis()))
            .onBroadcastStopped(eq(BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST), any())
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun startBroadcastGroupWithoutPrivilegedPermission() {
        val broadcastSettingsBuilder = BluetoothLeBroadcastSettings.Builder()
        val subgroupSettings = arrayOf(createBroadcastSubgroupSettings())
        for (setting in subgroupSettings) {
            broadcastSettingsBuilder.addSubgroupSettings(setting)
        }
        service.registerCallback(executor, callback)

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> {
            service.startBroadcast(broadcastSettingsBuilder.build())
        }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun updateBroadcast() {
        val contentMetadataBuilder = BluetoothLeAudioContentMetadata.Builder()
        // Verifies that it throws exception when no callback is registered
        assertFailsWith<IllegalStateException> {
            service.updateBroadcast(1, contentMetadataBuilder.build())
        }
        service.registerCallback(executor, callback)

        service.updateBroadcast(1, contentMetadataBuilder.build())
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun updateBroadcastWithoutPrivilegedPermission() {
        val contentMetadataBuilder = BluetoothLeAudioContentMetadata.Builder()
        service.registerCallback(executor, callback)

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> {
            service.updateBroadcast(1, contentMetadataBuilder.build())
        }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun updateBroadcastGroup() {
        val broadcastSettingsBuilder = BluetoothLeBroadcastSettings.Builder()
        val subgroupSettings = arrayOf(createBroadcastSubgroupSettings())
        for (setting in subgroupSettings) {
            broadcastSettingsBuilder.addSubgroupSettings(setting)
        }
        // Verifies that it throws exception when no callback is registered
        assertFailsWith<IllegalStateException> {
            service.updateBroadcast(1, broadcastSettingsBuilder.build())
        }
        service.registerCallback(executor, callback)

        service.updateBroadcast(1, broadcastSettingsBuilder.build())
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun updateBroadcastGroupWithoutPrivilegedPermission() {
        val broadcastSettingsBuilder = BluetoothLeBroadcastSettings.Builder()
        val subgroupSettings = arrayOf(createBroadcastSubgroupSettings())
        for (setting in subgroupSettings) {
            broadcastSettingsBuilder.addSubgroupSettings(setting)
        }
        service.registerCallback(executor, callback)

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> {
            service.updateBroadcast(1, broadcastSettingsBuilder.build())
        }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun stopBroadcast() {
        // Verifies that it throws exception when no callback is registered
        assertFailsWith<IllegalStateException> { service.stopBroadcast(1) }
        service.registerCallback(executor, callback)

        service.stopBroadcast(1)

        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun stopBroadcastWithoutPrivilegedPermission() {
        service.registerCallback(executor, callback)

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.stopBroadcast(1) }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun isPlaying() {
        assertThat(service.isPlaying(1)).isFalse()
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun isPlayingWithoutPrivilegedPermission() {
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.isPlaying(1) }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getAllBroadcastMetadata() {
        assertThat(service.allBroadcastMetadata).isEmpty()
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getAllBroadcastMetadataWithoutPrivilegedPermission() {
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.allBroadcastMetadata }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getMaximumNumberOfBroadcasts() {
        assertThat(service.maximumNumberOfBroadcasts).isEqualTo(1)
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getMaximumNumberOfBroadcastsWithoutPrivilegedPermission() {
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.maximumNumberOfBroadcasts }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getMaximumStreamsPerBroadcast() {
        assertThat(service.maximumStreamsPerBroadcast).isEqualTo(1)
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getMaximumStreamsPerBroadcastWithoutPrivilegedPermission() {
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.maximumStreamsPerBroadcast }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getMaximumSubgroupsPerBroadcast() {
        assertThat(service.maximumSubgroupsPerBroadcast).isEqualTo(1)
    }

    @CddTest(requirements = ["3.5/C-0-9", "7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getMaximumSubgroupsPerBroadcastWithoutPrivilegedPermission() {
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.maximumSubgroupsPerBroadcast }
    }

    private fun createBroadcastSubgroupSettings(): BluetoothLeBroadcastSubgroupSettings {
        val contentMetadata =
            BluetoothLeAudioContentMetadata.Builder()
                .setProgramInfo("Test")
                .setLanguage("deu") // German language code in ISO 639-3
                .build()
        val builder =
            BluetoothLeBroadcastSubgroupSettings.Builder()
                .setPreferredQuality(BluetoothLeBroadcastSubgroupSettings.QUALITY_STANDARD)
                .setContentMetadata(contentMetadata)
        return builder.build()
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
        private val BROADCAST_CALLBACK_TIMEOUT = Duration.ofMillis(2000)
    }
}
