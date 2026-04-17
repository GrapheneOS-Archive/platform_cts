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
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil.isBleSupported
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BluetoothGattServerTest {

    private val adapter = BlockingBluetoothAdapter.adapter
    private val manager = BlockingBluetoothAdapter.manager
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.context
    private val uiAutomation = instrumentation.uiAutomation

    private var bluetoothGattServer: BluetoothGattServer? = null
    private var latch: CountDownLatch? = null

    @Before
    fun setUp() {
        Assume.assumeTrue(context.isBleSupported())
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        latch = CountDownLatch(1)
        bluetoothGattServer =
            manager?.openGattServer(
                context,
                object : BluetoothGattServerCallback() {
                    override fun onServiceAdded(status: Int, service: BluetoothGattService) {
                        latch?.countDown()
                    }
                },
            )
    }

    @After
    fun tearDown() {
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
        if (adapter != null && bluetoothGattServer != null) {
            bluetoothGattServer?.close()
            bluetoothGattServer = null
        }

        latch = null
        uiAutomation.dropShellPermissionIdentity()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectedDevices() {
        assertFailsWith<UnsupportedOperationException> { bluetoothGattServer?.connectedDevices }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectionState() {
        assertFailsWith<UnsupportedOperationException> {
            bluetoothGattServer?.getConnectionState(null)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getDevicesMatchingConnectionStates() {
        assertFailsWith<UnsupportedOperationException> {
            bluetoothGattServer?.getDevicesMatchingConnectionStates(null)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    @Throws(InterruptedException::class)
    fun getService() {
        // Service is null after initialization with public constructor
        assertThat(bluetoothGattServer?.getService(TEST_UUID)).isNull()
        val characteristic = BluetoothGattCharacteristic(TEST_UUID, 0x0A, 0x11)
        val service = BluetoothGattService(TEST_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)

        service.addCharacteristic(characteristic)
        // If service is added successfully, latch.countDown() happens in the callback
        bluetoothGattServer?.addService(service)
        latch?.await(LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)

        assertThat(bluetoothGattServer?.getService(TEST_UUID)).isEqualTo(service)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getServices() {
        assertThat(bluetoothGattServer?.services).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun readPhy() {
        val testDevice = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { bluetoothGattServer?.readPhy(testDevice) }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun setPreferredPhy() {
        val testDevice = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> {
            bluetoothGattServer?.setPreferredPhy(
                testDevice,
                BluetoothDevice.PHY_LE_1M_MASK,
                BluetoothDevice.PHY_LE_1M_MASK,
                BluetoothDevice.PHY_OPTION_NO_PREFERRED,
            )
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun notifyCharacteristicChanged_withValueOverMaxLength() {
        val testDevice = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
        val characteristic = BluetoothGattCharacteristic(TEST_UUID, 0x0A, 0x11)
        val service = BluetoothGattService(TEST_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        service.addCharacteristic(characteristic)

        // 512 is the max attribute length
        val notification = ByteArray(513)
        notification.fill(0x01.toByte())

        assertFailsWith<IllegalArgumentException> {
            bluetoothGattServer?.notifyCharacteristicChanged(
                testDevice,
                characteristic,
                false,
                notification,
            )
        }
    }

    companion object {
        private const val LATCH_TIMEOUT_MS = 1000L
        private val TEST_UUID = UUID.fromString("0000110a-0000-1000-8000-00805f9b34fb")
    }
}
