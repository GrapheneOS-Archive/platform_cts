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
import android.bluetooth.BluetoothLeBroadcastMetadata
import android.bluetooth.BluetoothLeBroadcastSink
import android.bluetooth.BluetoothLeBroadcastSinkSettings
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanSettings
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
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
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_LEAUDIO_BROADCAST_SINK_FEATURE)
class BluetoothLeBroadcastSinkTest {
    @get:Rule val mockitoRule = MockitoJUnit.rule()
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener
    @Mock private lateinit var callback: BluetoothLeBroadcastSink.Callback

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("EF:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val executor = Executor { it.run() } // synchronous Executor

    private lateinit var service: BluetoothLeBroadcastSink

    @Before
    fun setUp() {
        assumeTrue(SdkLevel.isAtLeastV())
        assumeTrue(context.isBleSupported())

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED, BLUETOOTH_SCAN)

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        // Assume support if the hardware features LE Audio Broadcasting Sink
        assumeTrue(BluetoothProfile.LE_AUDIO_BROADCAST_SINK in adapter.supportedProfiles)

        assertThat(
                adapter.getProfileProxy(context, listener, BluetoothProfile.LE_AUDIO_BROADCAST_SINK)
            )
            .isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.LE_AUDIO_BROADCAST_SINK), captor.capture())
        service = captor.firstValue as BluetoothLeBroadcastSink
        assertThat(service).isNotNull()
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.LE_AUDIO_BROADCAST_SINK, service)
        }
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun closeProfileProxy() {
        service.close()
        verify(listener, timeout(PROXY_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.LE_AUDIO_BROADCAST_SINK))
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun registerCallback_unregisterCallback() {
        service.registerCallback(executor, callback)
        service.unregisterCallback(callback)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getConnectedDevices() {
        assertFailsWith<UnsupportedOperationException> { service.connectedDevices }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getDevicesMatchingConnectionStates() {
        val states = intArrayOf(BluetoothProfile.STATE_CONNECTED)
        assertFailsWith<UnsupportedOperationException> {
            service.getDevicesMatchingConnectionStates(states)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getConnectionState() {
        assertFailsWith<UnsupportedOperationException> { service.getConnectionState(device) }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isSearchInProgress() {
        assertThat(service.isSearchInProgress()).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun startSearchingForSources_withoutCallback_throwsIllegalStateException() {
        assertFailsWith<IllegalStateException> { service.startSearchingForSources(emptyList()) }
        val settings = ScanSettings.Builder().build()
        assertFailsWith<IllegalStateException> {
            service.startSearchingForSources(emptyList(), settings)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun stopSearchingForSources_withoutCallback_throwsIllegalStateException() {
        assertFailsWith<IllegalStateException> { service.stopSearchingForSources() }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun startAndStopSearchingForSources() {
        service.registerCallback(executor, callback)
        try {
            // Start searching
            assertThat(service.startSearchingForSources(emptyList()))
                .isEqualTo(BluetoothStatusCodes.SUCCESS)
            verify(callback, timeout(PROXY_TIMEOUT.toMillis())).onSearchStarted()
            assertThat(service.isSearchInProgress()).isTrue()

            // Stop searching
            assertThat(service.stopSearchingForSources()).isEqualTo(BluetoothStatusCodes.SUCCESS)
            verify(callback, timeout(PROXY_TIMEOUT.toMillis()))
                .onSearchStopped(BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST)
            assertThat(service.isSearchInProgress()).isFalse()
        } finally {
            service.stopSearchingForSources()
            service.unregisterCallback(callback)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun startAndStopSearchingForSources_withSettings() {
        service.registerCallback(executor, callback)
        try {
            val settings =
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()

            // Start searching with custom settings
            assertThat(service.startSearchingForSources(emptyList(), settings))
                .isEqualTo(BluetoothStatusCodes.SUCCESS)
            verify(callback, timeout(PROXY_TIMEOUT.toMillis())).onSearchStarted()
            assertThat(service.isSearchInProgress()).isTrue()

            // Stop searching
            assertThat(service.stopSearchingForSources()).isEqualTo(BluetoothStatusCodes.SUCCESS)
            verify(callback, timeout(PROXY_TIMEOUT.toMillis()))
                .onSearchStopped(BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST)
            assertThat(service.isSearchInProgress()).isFalse()
        } finally {
            service.stopSearchingForSources()
            service.unregisterCallback(callback)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun startSearchingForSources_alreadySearching_fails() {
        service.registerCallback(executor, callback)
        try {
            // 1. Start search successfully
            assertThat(service.startSearchingForSources(emptyList()))
                .isEqualTo(BluetoothStatusCodes.SUCCESS)
            verify(callback, timeout(PROXY_TIMEOUT.toMillis())).onSearchStarted()

            // 2. Try starting again and verify return code
            assertThat(service.startSearchingForSources(emptyList()))
                .isEqualTo(BluetoothStatusCodes.ERROR_ALREADY_IN_TARGET_STATE)
        } finally {
            service.stopSearchingForSources()
            service.unregisterCallback(callback)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun stopSearchingForSources_notSearching_fails() {
        service.registerCallback(executor, callback)
        try {
            // Try stopping when not searching and verify return code
            assertThat(service.stopSearchingForSources())
                .isEqualTo(BluetoothStatusCodes.ERROR_ALREADY_IN_TARGET_STATE)
        } finally {
            service.unregisterCallback(callback)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun startSearchingForSources_noPermissions_throwsSecurityException() {
        service.registerCallback(executor, callback)
        // Drop shell permissions Adopted in setUp()
        TestUtil.dropPermissionAsShellUid()

        try {
            // Calling without BLUETOOTH_SCAN must fail
            assertFailsWith<SecurityException> { service.startSearchingForSources(emptyList()) }
        } finally {
            // Re-adopt permissions so teardown executes successfully
            TestUtil.adoptPermissionAsShellUid(
                BLUETOOTH_CONNECT,
                BLUETOOTH_PRIVILEGED,
                BLUETOOTH_SCAN,
            )
            service.unregisterCallback(callback)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun syncSourceStream_noPermissions_throwsSecurityException() {
        val settings =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(1)
                .setSelectedChannels(1L)
                .build()

        service.registerCallback(executor, callback)
        TestUtil.dropPermissionAsShellUid()
        try {
            assertFailsWith<SecurityException> { service.syncSourceStream(settings) }
        } finally {
            TestUtil.adoptPermissionAsShellUid(
                BLUETOOTH_CONNECT,
                BLUETOOTH_PRIVILEGED,
                BLUETOOTH_SCAN,
            )
            service.unregisterCallback(callback)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun unsyncSourceStream_invalidBroadcastId_returnsErrorBadParameters() {
        service.registerCallback(executor, callback)
        try {
            assertThat(service.unsyncSourceStream(-1))
                .isEqualTo(BluetoothStatusCodes.ERROR_BAD_PARAMETERS)
            assertThat(service.unsyncSourceStream(0x1000000))
                .isEqualTo(BluetoothStatusCodes.ERROR_BAD_PARAMETERS)
        } finally {
            service.unregisterCallback(callback)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun syncSourceStream_withoutCallback_throwsIllegalStateException() {
        val settings =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(1)
                .setSelectedChannels(1L)
                .build()

        assertFailsWith<IllegalStateException> { service.syncSourceStream(settings) }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun unsyncSourceStream_withoutCallback_throwsIllegalStateException() {
        assertFailsWith<IllegalStateException> { service.unsyncSourceStream(1) }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun syncSourceStream_validParameters_returnsErrorInvalidBroadcastId() {
        service.registerCallback(executor, callback)
        try {
            val settings =
                BluetoothLeBroadcastSinkSettings.Builder()
                    .setBroadcastId(1)
                    .setSelectedChannels(1L)
                    .build()
            assertThat(service.syncSourceStream(settings))
                .isEqualTo(BluetoothStatusCodes.ERROR_LE_BROADCAST_INVALID_BROADCAST_ID)
        } finally {
            service.unregisterCallback(callback)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun unsyncSourceStream_validParameters_returnsErrorAlreadyInTargetState() {
        service.registerCallback(executor, callback)
        try {
            assertThat(service.unsyncSourceStream(1))
                .isEqualTo(BluetoothStatusCodes.ERROR_ALREADY_IN_TARGET_STATE)
        } finally {
            service.unregisterCallback(callback)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun unsyncSourceStream_noPermissions_throwsSecurityException() {
        service.registerCallback(executor, callback)
        TestUtil.dropPermissionAsShellUid()
        try {
            assertFailsWith<SecurityException> { service.unsyncSourceStream(1) }
        } finally {
            TestUtil.adoptPermissionAsShellUid(
                BLUETOOTH_CONNECT,
                BLUETOOTH_PRIVILEGED,
                BLUETOOTH_SCAN,
            )
            service.unregisterCallback(callback)
        }
    }

    @Test
    // CTS doesn't run with a compatible remote device.
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    @Suppress("DirectInvocationOnMock")
    fun fakeCallbackCoverage() {
        callback.onSearchStarted()
        callback.onSearchStopped(BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST)
        callback.onSourceFound(mock<BluetoothLeBroadcastMetadata>())
        callback.onSourceLost(TEST_BROADCAST_ID)
        callback.onSourceStreamSynced(
            TEST_BROADCAST_ID,
            BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST,
        )
        callback.onSourceStreamSyncFailed(TEST_BROADCAST_ID, BluetoothStatusCodes.ERROR_TIMEOUT)
        callback.onSourceStreamUnsynced(
            TEST_BROADCAST_ID,
            BluetoothStatusCodes.REASON_LOCAL_APP_REQUEST,
        )
        callback.onSourceStreamUnsyncFailed(TEST_BROADCAST_ID, BluetoothStatusCodes.ERROR_UNKNOWN)
        callback.onSourceMetadataChanged(TEST_BROADCAST_ID, mock<BluetoothLeBroadcastMetadata>())
    }

    @Test
    fun getSyncedSources_withoutPermission_throwsSecurityException() {
        TestUtil.dropPermissionAsShellUid()
        try {
            assertFailsWith<SecurityException> {
                service.getSyncedSources()
            }
        } finally {
            TestUtil.adoptPermissionAsShellUid(
                BLUETOOTH_CONNECT,
                BLUETOOTH_PRIVILEGED,
                BLUETOOTH_SCAN,
            )
        }
    }

    @Test
    fun getSyncedSources_withPrivilegedPermission_returnsList() {
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT)
        try {
            val result = service.getSyncedSources()
            assertThat(result).isNotNull()
        } finally {
            TestUtil.adoptPermissionAsShellUid(
                BLUETOOTH_CONNECT,
                BLUETOOTH_PRIVILEGED,
                BLUETOOTH_SCAN,
            )
        }
    }

    @Test
    fun getSourceMetadata_withoutPermission_throwsSecurityException() {
        TestUtil.dropPermissionAsShellUid()
        try {
            assertFailsWith<SecurityException> {
                service.getSourceMetadata(1)
            }
        } finally {
            TestUtil.adoptPermissionAsShellUid(
                BLUETOOTH_CONNECT,
                BLUETOOTH_PRIVILEGED,
                BLUETOOTH_SCAN,
            )
        }
    }

    @Test
    fun getSourceMetadata_withPrivilegedPermission_returnsNullOrMetadata() {
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT)
        try {
            val result = service.getSourceMetadata(1)
            assertThat(result).isNull()
        } finally {
            TestUtil.adoptPermissionAsShellUid(
                BLUETOOTH_CONNECT,
                BLUETOOTH_PRIVILEGED,
                BLUETOOTH_SCAN,
            )
        }
    }

    private companion object {
        val PROXY_TIMEOUT = Duration.ofMillis(500)
        val TEST_BROADCAST_ID = 0x1234
    }
}
