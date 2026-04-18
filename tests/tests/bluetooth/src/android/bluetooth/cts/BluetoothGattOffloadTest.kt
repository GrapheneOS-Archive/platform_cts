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
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.content.pm.PackageManager
import android.os.Handler
import android.os.HandlerThread
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
import com.google.common.truth.Truth.assertThat
import java.util.UUID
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

/**
 * Tests a small part of the offload methods in {@link BluetoothGatt} and {@link
 * BluetoothGattServer} without a real Bluetooth device.
 */
@RunWith(AndroidJUnit4::class)
class BluetoothGattOffloadTest {

    private val adapter = BlockingBluetoothAdapter.adapter
    private val manager = BlockingBluetoothAdapter.manager
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val hasBluetooth =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)

    private lateinit var bluetoothDevice: BluetoothDevice
    private lateinit var bluetoothGatt: BluetoothGatt
    private lateinit var bluetoothGattServer: BluetoothGattServer
    private lateinit var bluetoothGattService: BluetoothGattService

    @Mock private lateinit var mockGattServerCallback: BluetoothGattServerCallback

    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @get:Rule val mockito = MockitoJUnit.rule()

    @Before
    fun setUp() {
        Assume.assumeTrue(context.isBleSupported())

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        bluetoothDevice = adapter.getRemoteDevice(TEST_DEVICE_ADDRESS)

        val handlerThread = HandlerThread("BluetoothGattOffloadTest")
        handlerThread.start()
        val handler = Handler(handlerThread.looper)

        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            bluetoothGatt =
                bluetoothDevice.connectGatt(
                    context,
                    /* autoConnect= */ true,
                    object : BluetoothGattCallback() {},
                    BluetoothDevice.TRANSPORT_LE,
                    BluetoothDevice.PHY_LE_1M,
                    handler,
                )
            assertThat(bluetoothGatt).isNotNull()
            bluetoothGattServer = manager.openGattServer(context, mockGattServerCallback)
            Assume.assumeNotNull(bluetoothGattServer)
        }
    }

    @After
    fun tearDown() {
        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            if (::bluetoothGatt.isInitialized) {
                bluetoothGatt.disconnect()
            }
            if (::bluetoothGattServer.isInitialized) {
                bluetoothGattServer.close()
            }
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_GATT_OFFLOAD_API)
    @Test
    fun offloadGattClientCharacteristics_verifyPermissions() {
        Assume.assumeTrue(hasBluetooth)
        Assume.assumeTrue(isGattClientOffloadSupported())
        // Get gatt service through gatt server because gatt client can't set attribute handles
        // without real connection.
        createGattService()
        assertThat(bluetoothGattService.characteristics).isNotNull()
        Permissions.enforceEachPermissions(
            {
                bluetoothGatt.offloadCharacteristics(
                    bluetoothGattService,
                    bluetoothGattService.characteristics,
                    TEST_ENDPOINT_ID,
                    TEST_HUB_ID,
                )
            },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )

        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            // Verify IllegalArgumentException without an real connection.
            assertFailsWith<IllegalArgumentException> {
                bluetoothGatt.offloadCharacteristics(
                    bluetoothGattService,
                    bluetoothGattService.characteristics,
                    TEST_ENDPOINT_ID,
                    TEST_HUB_ID,
                )
            }
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_GATT_OFFLOAD_API)
    @Test
    fun offloadGattServerCharacteristics_verifyPermissions() {
        Assume.assumeTrue(hasBluetooth)
        Assume.assumeTrue(isGattServerOffloadSupported())
        createGattService()
        assertThat(bluetoothGattService.characteristics).isNotNull()
        Permissions.enforceEachPermissions(
            {
                bluetoothGattServer.offloadCharacteristics(
                    bluetoothDevice,
                    bluetoothGattService,
                    bluetoothGattService.characteristics,
                    TEST_ENDPOINT_ID,
                    TEST_HUB_ID,
                )
            },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )

        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            // Verify IllegalArgumentException without an real connection.
            assertFailsWith<IllegalArgumentException> {
                bluetoothGattServer.offloadCharacteristics(
                    bluetoothDevice,
                    bluetoothGattService,
                    bluetoothGattService.characteristics,
                    TEST_ENDPOINT_ID,
                    TEST_HUB_ID,
                )
            }
        }
    }

    private fun isGattClientOffloadSupported(): Boolean {
        var result: Boolean
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            result = adapter.supportedGattOffloadCapabilities?.isClientOffloadSupported ?: false
        }
        return result
    }

    private fun isGattServerOffloadSupported(): Boolean {
        var result: Boolean
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            result = adapter.supportedGattOffloadCapabilities?.isServerOffloadSupported ?: false
        }
        return result
    }

    private fun createGattService() {
        val service = BluetoothGattService(TEST_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        service.addCharacteristic(BluetoothGattCharacteristic(TEST_UUID, 0x12, 0x34))
        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            bluetoothGattServer.addService(service)
        }

        val captor = argumentCaptor<BluetoothGattService>()
        verify(mockGattServerCallback, timeout(MOCKITO_TIMEOUT_MS.toLong()))
            .onServiceAdded(eq(BluetoothGatt.GATT_SUCCESS), captor.capture())
        bluetoothGattService = captor.firstValue
        assertThat(bluetoothGattService).isNotNull()
    }

    companion object {
        private const val TEST_DEVICE_ADDRESS = "99:11:22:AA:BB:CC"
        private val TEST_UUID = UUID.fromString("00001234-0000-1000-8000-00805f9b34fb")
        private const val TEST_HUB_ID = 1L
        private const val TEST_ENDPOINT_ID = 2L
        private const val MOCKITO_TIMEOUT_MS = 1000
    }
}
