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

// import android.bluetooth.test_utils.Permissions
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.content.AttributionSource
import android.content.pm.PackageManager
import android.os.Handler
import android.os.HandlerThread
import android.platform.test.annotations.RequiresFlagsDisabled
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.android.compatibility.common.util.SystemUtil.runShellCommand
import com.google.common.truth.Truth.assertThat
import java.util.Arrays
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TAG = "BasicBluetoothGattTest"

/**
 * Tests a small part of the {@link BluetoothGatt} methods without a real Bluetooth device. Other
 * tests that run with real bluetooth connections are located in CtsVerifier.
 */
@RunWith(AndroidJUnit4::class)
class BasicBluetoothGattTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context = InstrumentationRegistry.getInstrumentation().context
    private val hasBluetooth =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
    private val hasCompanionDevice =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)
    private val adapter = BlockingBluetoothAdapter.adapter

    private var bluetoothGatt: BluetoothGatt? = null

    @Before
    fun setUp() {
        assumeTrue(context.isBleSupported())
        InstrumentationRegistry.getInstrumentation()
            .uiAutomation
            .adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        val bluetoothDevice = adapter.getRemoteDevice(TEST_DEVICE_ADDRESS)

        val handlerThread = HandlerThread("BluetoothGattTest")
        handlerThread.start()
        val handler = Handler(handlerThread.looper)

        fun connect(): BluetoothGatt? =
            bluetoothDevice.connectGatt(
                context,
                /* autoConnect= */ true,
                object : BluetoothGattCallback() {},
                BluetoothDevice.TRANSPORT_LE,
                BluetoothDevice.PHY_LE_1M,
                handler,
            )
        bluetoothGatt =
            connect()
                ?: run {
                    try {
                        Thread.sleep(500) // Bt is not binded yet. Wait and retry
                    } catch (e: InterruptedException) {
                        Log.e(TAG, "delay connectGatt interrupted")
                    }
                    connect()
                }

        assertThat(bluetoothGatt).isNotNull()
    }

    @After
    fun tearDown() {
        bluetoothGatt?.disconnect()
        InstrumentationRegistry.getInstrumentation().uiAutomation.dropShellPermissionIdentity()

        removeAssociation(cmdOptions = false)
        removeAssociation(cmdOptions = true)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getServices() {
        // getServices() returns an empty list if service discovery has not yet been performed.
        assertThat(bluetoothGatt?.services).isEmpty()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun connect() {
        bluetoothGatt?.connect()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun setPreferredPhy() {
        bluetoothGatt?.setPreferredPhy(
            BluetoothDevice.PHY_LE_1M,
            BluetoothDevice.PHY_LE_1M,
            BluetoothDevice.PHY_OPTION_NO_PREFERRED,
        )
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectedDevices() {
        assertThrows(UnsupportedOperationException::class.java) { bluetoothGatt?.connectedDevices }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getConnectionState() {
        assertThrows(UnsupportedOperationException::class.java) {
            bluetoothGatt?.getConnectionState(null)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun getDevicesMatchingConnectionStates() {
        assertThrows(UnsupportedOperationException::class.java) {
            bluetoothGatt?.getDevicesMatchingConnectionStates(null)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun writeCharacteristic_withValueOverMaxLength() {
        val characteristic = BluetoothGattCharacteristic(TEST_UUID, 0x0A, 0x11)
        val service = BluetoothGattService(TEST_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        service.addCharacteristic(characteristic)

        // 512 is the max attribute length
        val value = ByteArray(513)
        Arrays.fill(value, 0x01.toByte())

        assertThrows(IllegalArgumentException::class.java) {
            bluetoothGatt?.writeCharacteristic(
                characteristic,
                value,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
            )
        }
    }

    @RequiresFlagsEnabled(android.companion.Flags.FLAG_CMD_OPTIONS)
    @Test
    fun requestSubrateMode_withDisabledAdapter() {
        requestSubrateMode_withDisabledAdapter(true)
    }

    @RequiresFlagsDisabled(android.companion.Flags.FLAG_CMD_OPTIONS)
    @Test
    fun requestSubrateMode_withDisabledAdapter_withCmdOptionsDisabled() {
        requestSubrateMode_withDisabledAdapter(false)
    }

    private fun requestSubrateMode_withDisabledAdapter(cmdOptions: Boolean) {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(hasBluetooth && hasCompanionDevice)

        // Remove Associated
        removeAssociation(cmdOptions)

        val userId = context.user.identifier
        val packageName = context.opPackageName
        val source = AttributionSource.myAttributionSource()
        assertThat(source.packageName).isEqualTo("android.bluetooth.cts")

        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            assertThrows(
                "BluetoothGatt.requestSubrateMode without a CDM association or" +
                    " BLUETOOTH_PRIVILEGED permission",
                SecurityException::class.java,
            ) {
                bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_BALANCED)
            }
        }

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // Verify error with Bluetooth disabled
        assertThat(bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_BALANCED))
            .isEqualTo(BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED)

        // Re-enable Adapter
        if (!adapter.isEnabled) {
            assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        }
    }

    @RequiresFlagsEnabled(android.companion.Flags.FLAG_CMD_OPTIONS)
    @Test
    fun requestSubrateMode_verifyPermissionsAndParameters() {
        requestSubrateMode_verifyPermissionsAndParameters(true)
    }

    @RequiresFlagsDisabled(android.companion.Flags.FLAG_CMD_OPTIONS)
    @Test
    fun requestSubrateMode_verifyPermissionsAndParameters_withCmdOptionsDisabled() {
        requestSubrateMode_verifyPermissionsAndParameters(false)
    }

    private fun requestSubrateMode_verifyPermissionsAndParameters(cmdOptions: Boolean) {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(hasBluetooth && hasCompanionDevice)

        // Remove Associated
        removeAssociation(cmdOptions)

        val userId = context.user.identifier
        val source = AttributionSource.myAttributionSource()
        assertThat(source.packageName).isEqualTo("android.bluetooth.cts")

        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            assertThrows(
                "BluetoothGatt.requestSubrateMode without a CDM association or" +
                    " BLUETOOTH_PRIVILEGED permission",
                SecurityException::class.java,
            ) {
                bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_BALANCED)
            }
        }

        associateDevice(cmdOptions)

        // Check API return values under difference parameters
        // It might be with SUCCESS & FEATURE_NOT_SUPPORTED (Remote not support BLE subrating)
        assertThat(bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_HIGH))
            .isAnyOf(BluetoothStatusCodes.SUCCESS, BluetoothStatusCodes.FEATURE_NOT_SUPPORTED)

        assertThat(bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_BALANCED))
            .isAnyOf(BluetoothStatusCodes.SUCCESS, BluetoothStatusCodes.FEATURE_NOT_SUPPORTED)

        assertThat(bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_LOW))
            .isAnyOf(BluetoothStatusCodes.SUCCESS, BluetoothStatusCodes.FEATURE_NOT_SUPPORTED)

        assertThat(bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_OFF))
            .isAnyOf(BluetoothStatusCodes.SUCCESS, BluetoothStatusCodes.FEATURE_NOT_SUPPORTED)

        assertThrows(IllegalArgumentException::class.java) {
            bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_HIGH + 1)
        }

        assertThrows(IllegalArgumentException::class.java) {
            bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_SYSTEM_UPDATE)
        }

        // Remove Associated
        removeAssociation(cmdOptions)

        // This should throw a SecurityException because there is no CDM association
        Permissions.withPermissions(BLUETOOTH_PRIVILEGED).use {
            assertThrows(
                "BluetoothGatt.requestSubrateMode without" +
                    " a CDM association or BLUETOOTH_PRIVILEGED permission",
                SecurityException::class.java,
            ) {
                bluetoothGatt?.requestSubrateMode(BluetoothGatt.SUBRATE_MODE_BALANCED)
            }
        }
    }

    private fun associateDevice(cmdOptions: Boolean) {
        val userId = context.user.identifier
        val packageName = context.opPackageName
        if (cmdOptions) {
            runShellCommand(
                "cmd companiondevice associate $userId $packageName --mac-address" +
                    " $TEST_DEVICE_ADDRESS"
            )
        } else {
            runShellCommand(
                "cmd companiondevice associate $userId $packageName $TEST_DEVICE_ADDRESS"
            )
        }
        val output = runShellCommand("dumpsys companiondevice")
        assertThat(output).contains(packageName)
        assertThat(output).ignoringCase().contains(TEST_DEVICE_ADDRESS)
    }

    private fun removeAssociation(cmdOptions: Boolean) {
        val userId = context.user.identifier
        val packageName = context.opPackageName
        if (cmdOptions) {
            runShellCommand(
                "cmd companiondevice disassociate $userId $packageName --mac-address" +
                    " $TEST_DEVICE_ADDRESS"
            )
        } else {
            runShellCommand(
                "cmd companiondevice disassociate $userId $packageName $TEST_DEVICE_ADDRESS"
            )
        }
    }

    companion object {
        private const val TEST_DEVICE_ADDRESS = "99:11:22:AA:BB:CC"
        private val TEST_UUID = UUID.fromString("0000110a-0000-1000-8000-00805f9b34fb")
    }
}
