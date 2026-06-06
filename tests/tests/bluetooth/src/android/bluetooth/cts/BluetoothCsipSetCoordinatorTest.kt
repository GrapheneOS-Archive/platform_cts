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
import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.bluetooth.BluetoothCsipSetCoordinator
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.BluetoothUuid
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.android.modules.utils.build.SdkLevel
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executor
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume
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

@RunWith(AndroidJUnit4::class)
class BluetoothCsipSetCoordinatorTest {
    @get:Rule val mockito = MockitoJUnit.rule()

    @Mock private lateinit var callback: BluetoothCsipSetCoordinator.ClientLockCallback
    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val executor: Executor = context.mainExecutor

    private lateinit var service: BluetoothCsipSetCoordinator

    @Before
    fun setUp() {
        Assume.assumeTrue(SdkLevel.isAtLeastT())
        Assume.assumeTrue(context.isBleSupported())
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        Assume.assumeTrue(BluetoothProperties.isProfileBapUnicastClientEnabled().orElse(false))
        assertThat(adapter.isLeAudioSupported).isEqualTo(BluetoothStatusCodes.FEATURE_SUPPORTED)

        Assume.assumeTrue(BluetoothProperties.isProfileCsipSetCoordinatorEnabled().orElse(false))

        assertThat(
                adapter.getProfileProxy(context, listener, BluetoothProfile.CSIP_SET_COORDINATOR)
            )
            .isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.CSIP_SET_COORDINATOR), captor.capture())
        service = captor.firstValue as BluetoothCsipSetCoordinator
        assertThat(service).isNotNull()

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.CSIP_SET_COORDINATOR, service)
        }
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun closeProfileProxy() {
        service.close()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.CSIP_SET_COORDINATOR))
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
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getGroupUuidMapByDevice() {
        TestUtil.dropPermissionAsShellUid()
        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.getGroupUuidMapByDevice(device) }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        assertThat(service.getGroupUuidMapByDevice(device)).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun lockUnlockGroup() {
        val groupId = 1
        TestUtil.dropPermissionAsShellUid()
        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { service.lockGroup(groupId, executor, callback) }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        // Lock group
        val isLocked = false
        val opStatus = BluetoothStatusCodes.ERROR_CSIP_INVALID_GROUP_ID
        service.lockGroup(groupId, executor, callback)

        verify(callback, timeout(CALLBACK_TIMEOUT.toMillis()))
            .onGroupLockSet(groupId, opStatus, isLocked)

        val uuidLsb = 0x01L
        val uuidMsb = 0x01L
        val uuid = UUID(uuidMsb, uuidLsb)
        service.unlockGroup(uuid)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getAllGroupIds() {
        TestUtil.dropPermissionAsShellUid()
        assertFailsWith<SecurityException> { service.getAllGroupIds(BluetoothUuid.CAP) }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(service.getAllGroupIds(null)).isEmpty()
    }

    @Test
    fun setGetConnectionPolicy() {
        Permissions.enforceEachPermissions(
            { service.getConnectionPolicy(device) },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )
        Permissions.enforceEachPermissions(
            { service.setConnectionPolicy(device, CONNECTION_POLICY_FORBIDDEN) },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )

        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(service.getConnectionPolicy(null)).isEqualTo(CONNECTION_POLICY_FORBIDDEN)
            assertThat(service.setConnectionPolicy(device, CONNECTION_POLICY_FORBIDDEN)).isTrue()
        }
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
        private val CALLBACK_TIMEOUT = Duration.ofMillis(500)
    }
}
