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
import android.bluetooth.BluetoothDevice.ACCESS_ALLOWED
import android.bluetooth.BluetoothDevice.ACCESS_REJECTED
import android.bluetooth.BluetoothDevice.ACCESS_UNKNOWN
import android.bluetooth.BluetoothDevice.BluetoothAddress
import android.bluetooth.BluetoothDevice.TRANSPORT_AUTO
import android.bluetooth.BluetoothDevice.TRANSPORT_BREDR
import android.bluetooth.BluetoothDevice.TRANSPORT_LE
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattConnectionSettings
import android.bluetooth.BluetoothSinkAudioPolicy
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.BondStatus
import android.bluetooth.EncryptionStatus
import android.bluetooth.OobData
import android.bluetooth.TakStatus
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.hasBluetooth
import android.content.AttributionSource
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.platform.test.annotations.RequiresFlagsDisabled
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.sysprop.BluetoothProperties
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
import com.android.compatibility.common.util.CddTest
import com.android.compatibility.common.util.SystemUtil.runShellCommand
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import java.util.UUID
import kotlin.test.assertFailsWith
import org.hamcrest.Matcher
import org.hamcrest.core.AllOf
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.hamcrest.MockitoHamcrest
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
@LargeTest
class BluetoothDeviceTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val adapter = BlockingBluetoothAdapter.adapter
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.context
    private val uiAutomation = instrumentation.uiAutomation

    private var hasCompanionDevice = false

    private val fakeDeviceAddress = "00:11:22:AA:BB:CC"
    private val fakePsm = 100
    private val fakeUuid = UUID.fromString("0000111E-0000-1000-8000-00805F9B34FB")
    private val fakeKeySize = 16

    private lateinit var fakeDevice: BluetoothDevice

    @Before
    fun setUp() {
        hasCompanionDevice =
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)

        if (context.hasBluetooth() && hasCompanionDevice) {
            uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
            assertThat(BlockingBluetoothAdapter.enable()).isTrue()
            fakeDevice = adapter.getRemoteDevice(fakeDeviceAddress)
        }
    }

    @After
    fun tearDown() {
        if (context.hasBluetooth() && hasCompanionDevice) {
            uiAutomation.dropShellPermissionIdentity()
        }
    }

    @RequiresFlagsEnabled(android.companion.Flags.FLAG_CMD_OPTIONS)
    @Test
    fun setAlias_getAlias() {
        setAlias_getAlias(true)
    }

    @RequiresFlagsDisabled(android.companion.Flags.FLAG_CMD_OPTIONS)
    @Test
    fun setAlias_getAlias_withCmdOptionsDisabled() {
        setAlias_getAlias(false)
    }

    private fun setAlias_getAlias(cmdOptions: Boolean) {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        val userId = context.user.identifier
        val packageName = context.opPackageName

        val source = AttributionSource.myAttributionSource()
        assertThat(source.packageName).isEqualTo("android.bluetooth.cts")

        // Verifies that when there is no alias, we return the device name
        assertThat(fakeDevice.alias).isNull()

        assertFailsWith<IllegalArgumentException> { fakeDevice.setAlias("") }

        val testDeviceAlias = "Test Device Alias"

        // This should throw a SecurityException because there is no CDM association
        assertFailsWith<SecurityException>(
            "BluetoothDevice.setAlias without" +
                " a CDM association or BLUETOOTH_PRIVILEGED permission"
        ) {
            fakeDevice.setAlias(testDeviceAlias)
        }

        associateDevice(cmdOptions)

        val output = runShellCommand("dumpsys companiondevice")
        assertThat(output).contains(packageName)
        assertThat(output.lowercase()).contains(fakeDeviceAddress.lowercase())

        // Takes time to update the CDM cache, so sleep to ensure the association is cached
        try {
            Thread.sleep(1000)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        /*
         * Device properties don't exist for non-existent BluetoothDevice, so calling setAlias with
         * permissions should return false
         */
        assertThat(fakeDevice.setAlias(testDeviceAlias))
            .isEqualTo(BluetoothStatusCodes.ERROR_DEVICE_NOT_BONDED)

        removeAssociation(cmdOptions)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.alias).isNull()
        assertThat(fakeDevice.setAlias(testDeviceAlias))
            .isEqualTo(BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED)
    }

    @Test
    fun getAddressType() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertThat(fakeDevice.addressType).isEqualTo(BluetoothDevice.ADDRESS_TYPE_PUBLIC)
    }

    @Test
    fun getIdentityAddress() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException>("No BLUETOOTH_PRIVILEGED permission") {
            fakeDevice.identityAddress
        }
    }

    @Test
    fun getIdentityAddressWithType() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException>("No BLUETOOTH_PRIVILEGED permission") {
            fakeDevice.identityAddressWithType
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun testBluetoothAddress() {
        val addressType = BluetoothDevice.ADDRESS_TYPE_PUBLIC
        val bluetoothAddress = BluetoothAddress(fakeDeviceAddress, addressType)

        assertThat(bluetoothAddress.address).isEqualTo(fakeDeviceAddress)
        assertThat(bluetoothAddress.addressType).isEqualTo(addressType)
    }

    @Test
    fun getConnectionHandle() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException>("No BLUETOOTH_PRIVILEGED permission") {
            fakeDevice.getConnectionHandle(TRANSPORT_LE)
        }

        // but it should work after we get the permission
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)
        assertThat(fakeDevice.getConnectionHandle(TRANSPORT_LE)).isEqualTo(BluetoothDevice.ERROR)
    }

    @Test
    fun getAnonymizedAddress() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertThat(fakeDevice.anonymizedAddress).isEqualTo("XX:XX:XX:XX:BB:CC")
    }

    @RequiresFlagsEnabled(Flags.FLAG_REPORT_LE_APPEARANCE_TO_APPS)
    @Test
    fun getLeAppearance() {
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Assert Intent constants
        assertThat(BluetoothDevice.ACTION_LE_APPEARANCE_CHANGED)
            .isEqualTo("android.bluetooth.device.action.LE_APPEARANCE_CHANGED")
        assertThat(BluetoothDevice.EXTRA_LE_APPEARANCE)
            .isEqualTo("android.bluetooth.device.extra.LE_APPEARANCE")

        // Valid test
        assertThat(fakeDevice.leAppearance).isEqualTo(0)

        // Bluetooth off test
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.leAppearance).isEqualTo(0)
    }

    @RequiresFlagsEnabled(Flags.FLAG_REPORT_LE_APPEARANCE_TO_APPS)
    @Test
    fun getLeAppearance_withoutPermission() {
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.leAppearance }
    }

    @Test
    fun getBatteryLevel() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertThat(fakeDevice.batteryLevel).isEqualTo(BluetoothDevice.BATTERY_LEVEL_UNKNOWN)

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.batteryLevel }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.batteryLevel).isEqualTo(BluetoothDevice.BATTERY_LEVEL_BLUETOOTH_OFF)
    }

    @Test
    fun isBondingInitiatedLocally() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertThat(fakeDevice.isBondingInitiatedLocally).isFalse()

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.isBondingInitiatedLocally }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.isBondingInitiatedLocally).isFalse()
    }

    @Test
    fun prepareToEnterProcess() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        fakeDevice.prepareToEnterProcess(mock<AttributionSource>())
    }

    @RequiresFlagsEnabled(Flags.FLAG_APAIRING_26Q2_PERMISSION_IMPROVEMENTS)
    @Test
    fun setPin() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Starting with API level 37, setPin() requires BLUETOOTH_PRIVILEGED permission
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertFailsWith<NullPointerException> { fakeDevice.setPin(null as ByteArray?) }

            // check PIN too big
            assertThat(fakeDevice.setPin("12345678901234567")).isFalse()
            assertThat(fakeDevice.setPin("123456")).isFalse() // device is not bonding
        }

        uiAutomation.dropShellPermissionIdentity()
        if (Build.VERSION.SDK_INT >= 37) {
            Permissions.enforceEachPermissions(
                { fakeDevice.setPin("123456") },
                listOf(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED),
            )
        } else {
            assertFailsWith<SecurityException> { fakeDevice.setPin("123456") }
        }

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(fakeDevice.setPin("123456")).isFalse()
        }
    }

    // TODO(delwiche): Remove this test once the flag is fully rolled out.
    @RequiresFlagsDisabled(Flags.FLAG_APAIRING_26Q2_PERMISSION_IMPROVEMENTS)
    @Test
    fun setPinLegacy() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertThat(fakeDevice.setPin("12345678901234567")).isFalse() // check PIN too big

        assertThat(fakeDevice.setPin("123456")).isFalse() // device is not bonding

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.setPin("123456") }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.setPin("123456")).isFalse()
    }

    @Test
    fun connect_disconnect() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException> { fakeDevice.connect() }
        assertFailsWith<SecurityException> { fakeDevice.disconnect() }
    }

    @Test
    fun connect_disconnect_with_permissions() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(fakeDevice.connect()).isEqualTo(BluetoothStatusCodes.SUCCESS)
            assertThat(fakeDevice.disconnect()).isEqualTo(BluetoothStatusCodes.SUCCESS)
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ADD_FORCE_DISCONNECT_API)
    fun disconnect_acl_with_transport() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Scenario 1: Without permission, should fail with SecurityException
        assertFailsWith<SecurityException> {
            fakeDevice.disconnectAcl(BluetoothDevice.TRANSPORT_AUTO)
        }

        // Scenario 2: With permission, should succeed or return expected error
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            val resultAuto = fakeDevice.disconnectAcl(BluetoothDevice.TRANSPORT_AUTO)
            assertThat(
                resultAuto
            ).isAnyOf(BluetoothStatusCodes.SUCCESS, BluetoothStatusCodes.ERROR_UNKNOWN)

            val resultLe = fakeDevice.disconnectAcl(BluetoothDevice.TRANSPORT_LE)
            assertThat(
                resultLe
            ).isAnyOf(BluetoothStatusCodes.SUCCESS, BluetoothStatusCodes.ERROR_UNKNOWN)

            val resultBredr = fakeDevice.disconnectAcl(BluetoothDevice.TRANSPORT_BREDR)
            assertThat(
                resultBredr
            ).isAnyOf(BluetoothStatusCodes.SUCCESS, BluetoothStatusCodes.ERROR_UNKNOWN)
        }
    }

    private fun associateDevice(cmdOptions: Boolean) {
        val userId = context.user.identifier
        val packageName = context.opPackageName
        if (cmdOptions) {
            runShellCommand(
                String.format(
                    "cmd companiondevice associate %d %s --mac-address %s",
                    userId,
                    packageName,
                    fakeDeviceAddress,
                )
            )
        } else {
            runShellCommand(
                String.format(
                    "cmd companiondevice associate %d %s %s",
                    userId,
                    packageName,
                    fakeDeviceAddress,
                )
            )
        }
        val output = runShellCommand("dumpsys companiondevice")
        assertThat(output).contains(packageName)
    }

    private fun removeAssociation(cmdOptions: Boolean) {
        val userId = context.user.identifier
        val packageName = context.opPackageName
        if (cmdOptions) {
            runShellCommand(
                String.format(
                    "cmd companiondevice disassociate %d %s --mac-address %s",
                    userId,
                    packageName,
                    fakeDeviceAddress,
                )
            )
        } else {
            runShellCommand(
                String.format(
                    "cmd companiondevice disassociate %d %s %s",
                    userId,
                    packageName,
                    fakeDeviceAddress,
                )
            )
        }
    }

    @Test
    @RequiresFlagsEnabled(android.companion.Flags.FLAG_CMD_OPTIONS)
    fun connect_disconnect_with_cdm_association() {
        connect_disconnect_with_cdm_association(true)
    }

    @Test
    @RequiresFlagsDisabled(android.companion.Flags.FLAG_CMD_OPTIONS)
    fun connect_disconnect_with_cdm_association_withCmdOptionsDisabled() {
        connect_disconnect_with_cdm_association(false)
    }

    private fun connect_disconnect_with_cdm_association(cmdOptions: Boolean) {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // This should throw a SecurityException because no permissions
        // or no CDM association
        Permissions.enforce(listOf(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)) {
            fakeDevice.connect()
        }
        Permissions.enforce(listOf(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)) {
            fakeDevice.disconnect()
        }

        associateDevice(cmdOptions)
        Permissions.enforce(BLUETOOTH_CONNECT) { fakeDevice.connect() }
        Permissions.enforce(BLUETOOTH_CONNECT) { fakeDevice.disconnect() }

        // This should go through fine with CDM association
        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            assertThat(fakeDevice.connect()).isEqualTo(BluetoothStatusCodes.SUCCESS)
            assertThat(fakeDevice.disconnect()).isEqualTo(BluetoothStatusCodes.SUCCESS)
        }

        removeAssociation(cmdOptions)
    }

    @Test
    fun cancelBondProcess() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.cancelBondProcess() }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.cancelBondProcess()).isFalse()
    }

    @Test
    fun createBond() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.createBond(TRANSPORT_AUTO) }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.createBond(TRANSPORT_AUTO)).isFalse()
    }

    @Test
    fun createBondOutOfBand() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        val data = OobData.ClassicBuilder(ByteArray(16), ByteArray(2), ByteArray(7)).build()

        assertFailsWith<IllegalArgumentException> {
            fakeDevice.createBondOutOfBand(TRANSPORT_AUTO, null, null)
        }

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> {
            fakeDevice.createBondOutOfBand(TRANSPORT_AUTO, data, null)
        }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
    }

    @Test
    fun getUuids() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertThat(fakeDevice.uuids).isNull()
        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.uuids }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.uuids).isNull()
    }

    @Test
    fun isEncrypted() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Device is not connected
        assertThat(fakeDevice.isEncrypted).isFalse()

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.isEncrypted }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.isEncrypted).isFalse()
    }

    @RequiresFlagsEnabled(Flags.FLAG_APAIRING_26Q2_PERMISSION_IMPROVEMENTS)
    @Test
    fun removeBond() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Device is not bonded
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(fakeDevice.removeBond()).isFalse()
        }

        uiAutomation.dropShellPermissionIdentity()

        if (Build.VERSION.SDK_INT >= 37) {
            Permissions.enforceEachPermissions(
                { fakeDevice.removeBond() },
                listOf(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED),
            )
        } else {
            assertFailsWith<SecurityException> { fakeDevice.removeBond() }
        }

        // Starting with API level 37, removeBond() requires BLUETOOTH_PRIVILEGED permission
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(fakeDevice.removeBond()).isFalse()
        }
    }

    // TODO(delwiche): Remove this test once the flag is fully rolled out.
    @RequiresFlagsDisabled(Flags.FLAG_APAIRING_26Q2_PERMISSION_IMPROVEMENTS)
    @Test
    fun removeBondLegacy() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Device is not bonded
        assertThat(fakeDevice.removeBond()).isFalse()

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.removeBond() }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.removeBond()).isFalse()
    }

    @RequiresFlagsEnabled(Flags.FLAG_APAIRING_26Q2_PERMISSION_IMPROVEMENTS)
    @Test
    fun setPinByteArray() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Starting with API level 37, setPin() requires BLUETOOTH_PRIVILEGED permission
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertFailsWith<NullPointerException> { fakeDevice.setPin(null as ByteArray?) }

            // check PIN too big
            assertThat(fakeDevice.setPin(convertPinToBytes("12345678901234567"))).isFalse()
            assertThat(fakeDevice.setPin(convertPinToBytes("123456")))
                .isFalse() // device is not bonding
        }

        uiAutomation.dropShellPermissionIdentity()
        if (Build.VERSION.SDK_INT >= 37) {
            Permissions.enforceEachPermissions(
                { fakeDevice.setPin(convertPinToBytes("123456")) },
                listOf(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED),
            )
        } else {
            assertFailsWith<SecurityException> { fakeDevice.setPin(convertPinToBytes("123456")) }
        }

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(fakeDevice.setPin(convertPinToBytes("123456"))).isFalse()
        }
    }

    // TODO(delwiche): Remove this test once the flag is fully rolled out.
    @RequiresFlagsDisabled(Flags.FLAG_APAIRING_26Q2_PERMISSION_IMPROVEMENTS)
    @Test
    fun setPinByteArrayLegacy() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertFailsWith<NullPointerException> { fakeDevice.setPin(null as ByteArray?) }

        // check PIN too big
        assertThat(fakeDevice.setPin(convertPinToBytes("12345678901234567"))).isFalse()
        assertThat(fakeDevice.setPin(convertPinToBytes("123456")))
            .isFalse() // device is not bonding

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.setPin(convertPinToBytes("123456")) }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.setPin(convertPinToBytes("123456"))).isFalse()
    }

    @Test
    fun connectGatt() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertFailsWith<NullPointerException> {
            fakeDevice.connectGatt(
                context,
                false,
                null,
                TRANSPORT_AUTO,
                BluetoothDevice.PHY_LE_1M_MASK,
            )
        }

        assertFailsWith<NullPointerException> {
            fakeDevice.connectGatt(
                context,
                false,
                null,
                TRANSPORT_AUTO,
                BluetoothDevice.PHY_LE_1M_MASK,
                null,
            )
        }
    }

    /**
     * Test method for [BluetoothDevice.fetchUuids]. This test requires the
     * FLAG_EXPLICIT_UUID_TRANSPORT_API to be enabled.
     */
    @Test
    fun fetchUuids() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // --- Tests below run WITH BLUETOOTH_CONNECT ---
        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            // 2. Test with different Transports
            assertThat(fakeDevice.fetchUuids(TRANSPORT_AUTO)).isTrue()
            assertThat(fakeDevice.fetchUuids(TRANSPORT_BREDR)).isTrue()
            assertThat(fakeDevice.fetchUuids(TRANSPORT_LE)).isTrue()

            // 3. Test with Bluetooth Disabled
            assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
            assertThat(fakeDevice.fetchUuids(TRANSPORT_AUTO)).isFalse()
            assertThat(fakeDevice.fetchUuids(TRANSPORT_BREDR)).isFalse()
        } // Permissions.withPermissions() restores original permission state here.
    }

    /**
     * Test method for [BluetoothDevice.fetchUuids]. This test requires the
     * FLAG_EXPLICIT_UUID_TRANSPORT_API to be enabled.
     */
    @Test
    fun fetchUuidsInvalidTransport() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        Permissions.withPermissions(BLUETOOTH_CONNECT).use {
            // Test with a clearly out-of-range negative value
            val invalidTransportNegative = -1
            assertFailsWith<IllegalArgumentException> {
                fakeDevice.fetchUuids(invalidTransportNegative)
            }

            // Test with a value greater than defined transports
            val invalidTransportPositive = 3 // Assuming valid are 0, 1, 2
            assertFailsWith<IllegalArgumentException> {
                fakeDevice.fetchUuids(invalidTransportPositive)
            }

            // Example of another out-of-range value
            val anotherInvalidTransport = 100
            assertFailsWith<IllegalArgumentException> {
                fakeDevice.fetchUuids(anotherInvalidTransport)
            }
        }
    }

    /**
     * Test method for [BluetoothDevice.fetchUuids]. Tests that SecurityException is thrown when
     * calling fetchUuids without BLUETOOTH_CONNECT permission.
     */
    @Test
    fun fetchUuidsPermissionEnforcement() {
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // setUp() adopts BLUETOOTH_CONNECT, so drop it to test enforcement.
        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.fetchUuids(TRANSPORT_BREDR) }
    }

    @Test
    fun fetchUuidsWithSdp() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertThat(fakeDevice.fetchUuidsWithSdp()).isTrue()

        // TRANSPORT_AUTO doesn't need BLUETOOTH_PRIVILEGED permission
        assertThat(fakeDevice.fetchUuidsWithSdp(TRANSPORT_AUTO)).isTrue()

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException> { fakeDevice.fetchUuidsWithSdp(TRANSPORT_BREDR) }
        assertFailsWith<SecurityException> { fakeDevice.fetchUuidsWithSdp(TRANSPORT_LE) }

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.fetchUuidsWithSdp(TRANSPORT_AUTO)).isFalse()
    }

    @Test
    fun messageAccessPermission() {
        // Skip the test if bluetooth or companion device are not present
        // or if MAP is not enabled.
        assumeTrue(
            context.hasBluetooth() &&
                hasCompanionDevice &&
                BluetoothProperties.isProfileMapServerEnabled().orElse(false)
        )

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException> { fakeDevice.setMessageAccessPermission(ACCESS_ALLOWED) }
        assertFailsWith<SecurityException> { fakeDevice.setMessageAccessPermission(ACCESS_UNKNOWN) }
        assertFailsWith<SecurityException> {
            fakeDevice.setMessageAccessPermission(ACCESS_REJECTED)
        }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        // Should be able to set permissions after adopting the BLUETOOTH_PRIVILEGED permission
        assertThat(fakeDevice.setMessageAccessPermission(ACCESS_UNKNOWN)).isTrue()
        assertThat(fakeDevice.messageAccessPermission).isEqualTo(ACCESS_UNKNOWN)
        assertThat(fakeDevice.setMessageAccessPermission(ACCESS_ALLOWED)).isTrue()
        assertThat(fakeDevice.messageAccessPermission).isEqualTo(ACCESS_ALLOWED)
        assertThat(fakeDevice.setMessageAccessPermission(ACCESS_REJECTED)).isTrue()
        assertThat(fakeDevice.messageAccessPermission).isEqualTo(ACCESS_REJECTED)
    }

    @Test
    fun phonebookAccessPermission() {
        // Skip the test if bluetooth or companion device are not present
        // or if PBAP is not enabled.
        assumeTrue(
            context.hasBluetooth() &&
                hasCompanionDevice &&
                BluetoothProperties.isProfilePbapServerEnabled().orElse(false)
        )

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException> {
            fakeDevice.setPhonebookAccessPermission(ACCESS_ALLOWED)
        }
        assertFailsWith<SecurityException> {
            fakeDevice.setPhonebookAccessPermission(ACCESS_UNKNOWN)
        }
        assertFailsWith<SecurityException> {
            fakeDevice.setPhonebookAccessPermission(ACCESS_REJECTED)
        }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        // Should be able to set permissions after adopting the BLUETOOTH_PRIVILEGED permission
        assertThat(fakeDevice.setPhonebookAccessPermission(ACCESS_UNKNOWN)).isTrue()
        assertThat(fakeDevice.phonebookAccessPermission).isEqualTo(ACCESS_UNKNOWN)
        assertThat(fakeDevice.setPhonebookAccessPermission(ACCESS_ALLOWED)).isTrue()
        assertThat(fakeDevice.phonebookAccessPermission).isEqualTo(ACCESS_ALLOWED)
        assertThat(fakeDevice.setPhonebookAccessPermission(ACCESS_REJECTED)).isTrue()
        assertThat(fakeDevice.phonebookAccessPermission).isEqualTo(ACCESS_REJECTED)
    }

    @Test
    fun simAccessPermission() {
        // Skip the test if bluetooth or companion device are not present
        // or if SAP is not enabled.
        assumeTrue(
            context.hasBluetooth() &&
                hasCompanionDevice &&
                BluetoothProperties.isProfileSapServerEnabled().orElse(false)
        )

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException> { fakeDevice.setSimAccessPermission(ACCESS_ALLOWED) }
        assertFailsWith<SecurityException> { fakeDevice.setSimAccessPermission(ACCESS_UNKNOWN) }
        assertFailsWith<SecurityException> { fakeDevice.setSimAccessPermission(ACCESS_REJECTED) }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        // Should be able to set permissions after adopting the BLUETOOTH_PRIVILEGED permission
        assertThat(fakeDevice.setSimAccessPermission(ACCESS_UNKNOWN)).isTrue()
        assertThat(fakeDevice.simAccessPermission).isEqualTo(ACCESS_UNKNOWN)
        assertThat(fakeDevice.setSimAccessPermission(ACCESS_ALLOWED)).isTrue()
        assertThat(fakeDevice.simAccessPermission).isEqualTo(ACCESS_ALLOWED)
        assertThat(fakeDevice.setSimAccessPermission(ACCESS_REJECTED)).isTrue()
        assertThat(fakeDevice.simAccessPermission).isEqualTo(ACCESS_REJECTED)
    }

    @Test
    fun isRequestAudioPolicyAsSinkSupported() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        assertFailsWith<SecurityException> { fakeDevice.isRequestAudioPolicyAsSinkSupported }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(fakeDevice.isRequestAudioPolicyAsSinkSupported)
            .isEqualTo(BluetoothStatusCodes.FEATURE_NOT_CONFIGURED)
    }

    @Test
    fun setGetAudioPolicy() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        val demoAudioPolicy = BluetoothSinkAudioPolicy.Builder().build()

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException> { fakeDevice.requestAudioPolicyAsSink(demoAudioPolicy) }
        assertFailsWith<SecurityException> { fakeDevice.requestedAudioPolicyAsSink }

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(fakeDevice.requestAudioPolicyAsSink(demoAudioPolicy))
            .isEqualTo(BluetoothStatusCodes.ERROR_DEVICE_NOT_BONDED)
        assertThat(fakeDevice.requestedAudioPolicyAsSink).isNull()

        val newPolicy =
            BluetoothSinkAudioPolicy.Builder(demoAudioPolicy)
                .setCallEstablishPolicy(BluetoothSinkAudioPolicy.POLICY_ALLOWED)
                .setActiveDevicePolicyAfterConnection(BluetoothSinkAudioPolicy.POLICY_NOT_ALLOWED)
                .setInBandRingtonePolicy(BluetoothSinkAudioPolicy.POLICY_ALLOWED)
                .build()

        assertThat(fakeDevice.requestAudioPolicyAsSink(newPolicy))
            .isEqualTo(BluetoothStatusCodes.ERROR_DEVICE_NOT_BONDED)
        assertThat(fakeDevice.requestedAudioPolicyAsSink).isNull()

        assertThat(newPolicy.callEstablishPolicy).isEqualTo(BluetoothSinkAudioPolicy.POLICY_ALLOWED)
        assertThat(newPolicy.activeDevicePolicyAfterConnection)
            .isEqualTo(BluetoothSinkAudioPolicy.POLICY_NOT_ALLOWED)
        assertThat(newPolicy.inBandRingtonePolicy)
            .isEqualTo(BluetoothSinkAudioPolicy.POLICY_ALLOWED)
    }

    private fun convertPinToBytes(pin: String?): ByteArray? {
        if (pin == null) {
            return null
        }
        return try {
            pin.toByteArray(charset("UTF-8"))
        } catch (uee: java.io.UnsupportedEncodingException) {
            null
        }
    }

    @Test
    fun getPackageNameOfBondingApplication() {
        val filter = IntentFilter()
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        filter.priority = IntentFilter.SYSTEM_HIGH_PRIORITY
        val mockReceiver = mock<BroadcastReceiver>()
        context.registerReceiver(mockReceiver, filter)

        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.packageNameOfBondingApplication }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
        assertFailsWith<SecurityException> { fakeDevice.packageNameOfBondingApplication }

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT)
        // Since no application actually start bonding with this device, this should return null
        assertThat(fakeDevice.packageNameOfBondingApplication).isNull()

        fakeDevice.createBond()
        assertThat(fakeDevice.packageNameOfBondingApplication).isEqualTo(context.packageName)
        verifyIntentReceived(
            mockReceiver,
            Duration.ofSeconds(5),
            hasAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
            hasExtra(BluetoothDevice.EXTRA_DEVICE, fakeDevice),
            hasExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_BONDING),
        )

        // Clean up create bond
        // Either cancel the bonding process or remove bond
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            fakeDevice.cancelBondProcess()
            fakeDevice.removeBond()
        }

        verifyIntentReceived(
            mockReceiver,
            Duration.ofSeconds(5),
            hasAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
            hasExtra(BluetoothDevice.EXTRA_DEVICE, fakeDevice),
            hasExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE),
        )
    }

    @Test
    fun setActiveAudioDevicePolicy_getActiveAudioDevicePolicy() {
        if (!context.hasBluetooth() || !hasCompanionDevice) {
            // Skip the test if bluetooth or companion device are not present.
            return
        }
        val deviceAddress = "00:11:22:AA:AA:AA"
        val device = adapter.getRemoteDevice(deviceAddress)

        // This should throw a SecurityException because no BLUETOOTH_CONNECT permission
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_PRIVILEGED)
        assertFailsWith<SecurityException> {
            device.setActiveAudioDevicePolicy(
                BluetoothDevice.ACTIVE_AUDIO_DEVICE_POLICY_ALL_PROFILES_INACTIVE_UPON_CONNECTION
            )
        }
        assertFailsWith<SecurityException> { device.activeAudioDevicePolicy }

        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
        assertFailsWith<SecurityException> {
            device.setActiveAudioDevicePolicy(
                BluetoothDevice.ACTIVE_AUDIO_DEVICE_POLICY_ALL_PROFILES_INACTIVE_UPON_CONNECTION
            )
        }
        assertFailsWith<SecurityException> { device.activeAudioDevicePolicy }

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(device.activeAudioDevicePolicy)
            .isEqualTo(BluetoothDevice.ACTIVE_AUDIO_DEVICE_POLICY_DEFAULT)
        assertThat(
                device.setActiveAudioDevicePolicy(
                    BluetoothDevice.ACTIVE_AUDIO_DEVICE_POLICY_ALL_PROFILES_INACTIVE_UPON_CONNECTION
                )
            )
            .isEqualTo(BluetoothStatusCodes.ERROR_DEVICE_NOT_BONDED)
    }

    @Test
    fun setMicrophonePreferredForCalls_isMicrophonePreferredForCalls() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Use alternate address to prevent another test from having unwanted consequences here
        fakeDevice = adapter.getRemoteDevice("AB:11:22:AA:BB:CC")
        Permissions.enforceEachPermissions(
            { fakeDevice.setMicrophonePreferredForCalls(false) },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )
        Permissions.enforceEachPermissions(
            { fakeDevice.isMicrophonePreferredForCalls },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )

        // default value should be true
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(fakeDevice.isMicrophonePreferredForCalls).isTrue()
            assertThat(fakeDevice.setMicrophonePreferredForCalls(true))
                .isEqualTo(BluetoothStatusCodes.ERROR_DEVICE_NOT_BONDED)
        }
    }

    @Test
    fun getKeyMissingCount() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Device is not bonded, so key missing count should be -1.
        fakeDevice = adapter.getRemoteDevice("AB:11:22:AA:BB:DD")
        assertThat(fakeDevice.keyMissingCount).isEqualTo(-1)

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.keyMissingCount }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        fakeDevice.createBond()
        if (fakeDevice.isConnected) {
            assertThat(fakeDevice.keyMissingCount).isEqualTo(0)
        }
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            fakeDevice.removeBond()
        }
    }

    @Test
    fun testSetOnHeadDetectionEnabled_permissionsAndEdgeCases() {
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        Permissions.enforceEachPermissions(
            { fakeDevice.setOnHeadDetectionEnabled(true) },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            // Test when Bluetooth is disabled
            assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
            assertThat(fakeDevice.setOnHeadDetectionEnabled(true))
                .isEqualTo(BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED)
        }
    }

    @Test
    fun testSetOnHead_permissionsAndEdgeCases() {
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        Permissions.enforceEachPermissions(
            { fakeDevice.setOnHead(true) },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
        )
        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            // Test when Bluetooth is disabled
            assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
            assertThat(fakeDevice.setOnHead(true))
                .isEqualTo(BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED)
        }
    }

    private fun verifyIntentReceived(
        receiver: BroadcastReceiver,
        timeout: Duration,
        vararg matchers: Matcher<Intent>,
    ) {
        verify(receiver, timeout(timeout.toMillis()))
            .onReceive(any(), MockitoHamcrest.argThat(AllOf.allOf(matchers.toList())))
    }

    @Test
    fun isConnected_getEncryptionStatus() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Device is not bonded, so key missing count should be -1.
        fakeDevice = adapter.getRemoteDevice("AB:11:22:AA:BB:FF")
        assertThat(fakeDevice.isConnected(TRANSPORT_BREDR)).isEqualTo(false)
        assertThat(fakeDevice.getEncryptionStatus(TRANSPORT_BREDR)).isNull()

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.isConnected(TRANSPORT_BREDR) }
        assertFailsWith<SecurityException> { fakeDevice.getEncryptionStatus(TRANSPORT_BREDR) }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)

        // Create a fake encryption status and verify the values, mocking the values is not possible
        // as the BluetoothDevice class is final.
        val encryptionStatus =
            EncryptionStatus(fakeKeySize, BluetoothDevice.ENCRYPTION_ALGORITHM_AES)
        assertThat(encryptionStatus.algorithm).isEqualTo(BluetoothDevice.ENCRYPTION_ALGORITHM_AES)
        assertThat(encryptionStatus.keySize).isEqualTo(fakeKeySize)
    }

    @Test
    fun getBondStatus() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        // Device is not bonded.
        fakeDevice = adapter.getRemoteDevice("AB:11:22:AA:BB:DE")
        // For an unbonded device, this should return null.
        assertThat(fakeDevice.getBondStatus(TRANSPORT_BREDR)).isNull()
        assertThat(fakeDevice.getBondStatus(TRANSPORT_LE)).isNull()

        // TRANSPORT_AUTO is not a valid transport for getBondStatus.
        assertFailsWith<IllegalArgumentException> { fakeDevice.getBondStatus(TRANSPORT_AUTO) }

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.getBondStatus(TRANSPORT_BREDR) }
        assertFailsWith<SecurityException> { fakeDevice.getBondStatus(TRANSPORT_LE) }

        // Create a fake bond status and verify the getters.
        val bondStatus =
            BondStatus(
                BluetoothDevice.PAIRING_ALGORITHM_BREDR_SSP,
                BluetoothDevice.PAIRING_VARIANT_PASSKEY_CONFIRMATION,
            )
        assertThat(bondStatus.pairingVariant)
            .isEqualTo(BluetoothDevice.PAIRING_VARIANT_PASSKEY_CONFIRMATION)
        assertThat(bondStatus.pairingAlgorithm)
            .isEqualTo(BluetoothDevice.PAIRING_ALGORITHM_BREDR_SSP)
    }

    @Test
    fun connectGattUsingConnectionSettingsTest() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        val settings =
            BluetoothGattConnectionSettings.Builder()
                .setTransport(TRANSPORT_LE)
                .setAutoConnectEnabled(false)
                .setOpportunisticEnabled(false)
                .setAutomaticMtuEnabled(true)
                .build()

        val callback = object : BluetoothGattCallback() {}
        val gatt = fakeDevice.connectGatt(settings, context.mainExecutor, callback)

        assertThat(gatt).isNotNull()
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ADD_CARKIT_RDI_METADATA_API)
    fun rdiMetadataSetters() {
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.setCarManufacturerName("Test") }
        assertFailsWith<SecurityException> { fakeDevice.setCarModelName("Test") }
        assertFailsWith<SecurityException> { fakeDevice.setCarModelYear("Test") }
        assertFailsWith<SecurityException> { fakeDevice.setHeadUnitManufacturerName("Test") }
        assertFailsWith<SecurityException> { fakeDevice.setHeadUnitModelName("Test") }
        assertFailsWith<SecurityException> { fakeDevice.setHeadUnitBuild("Test") }
        assertFailsWith<SecurityException> { fakeDevice.setHeadUnitSoftwareVersion("Test") }

        Permissions.withPermissions(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(fakeDevice.setCarManufacturerName("Make")).isTrue()
            assertThat(fakeDevice.setCarModelName("Model")).isTrue()
            assertThat(fakeDevice.setCarModelYear("2026")).isTrue()
            assertThat(fakeDevice.setHeadUnitManufacturerName("HU_Make")).isTrue()
            assertThat(fakeDevice.setHeadUnitModelName("HU_Model")).isTrue()
            assertThat(fakeDevice.setHeadUnitBuild("HU_Build")).isTrue()
            assertThat(fakeDevice.setHeadUnitSoftwareVersion("HU_SW")).isTrue()
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENCRYPTION_USING_TRANSIENT_APPLICATION_KEY)
    @Test
    fun startTakSession() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        val key = ByteArray(16) { 1 }
        val uuid = ParcelUuid(UUID.randomUUID())
        val callback = mock<BluetoothDevice.TakCallback>()

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> {
            fakeDevice.startTakSession(key, uuid, context.mainExecutor, callback)
        }

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        fakeDevice.startTakSession(key, uuid, context.mainExecutor, callback)
        verify(callback, timeout(2_000))
            .onTakSessionStatusChanged(
                eq(fakeDevice),
                argThat { status ->
                    status.statusCode == BluetoothStatusCodes.ERROR_TAK_UNAVAILABLE_NOT_CONNECTED &&
                        status.uuid == uuid &&
                        status.state == BluetoothDevice.TAK_STATE_NONE
                },
            )

        // Verify invalid key length throws IllegalArgumentException
        val invalidKey = ByteArray(10)
        assertFailsWith<IllegalArgumentException> {
            fakeDevice.startTakSession(invalidKey, uuid, context.mainExecutor, callback)
        }

        // Verify behavior when Bluetooth is disabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        val callbackDisabled = mock<BluetoothDevice.TakCallback>()
        fakeDevice.startTakSession(key, uuid, context.mainExecutor, callbackDisabled)
        verify(callbackDisabled, timeout(2_000))
            .onTakSessionStatusChanged(
                eq(fakeDevice),
                argThat { status ->
                    status.statusCode == BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED &&
                        status.uuid == uuid &&
                        status.state == BluetoothDevice.TAK_STATE_NONE
                },
            )
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENCRYPTION_USING_TRANSIENT_APPLICATION_KEY)
    @Test
    fun getTakStatus() {
        // Skip the test if bluetooth or companion device are not present.
        assumeTrue(context.hasBluetooth() && hasCompanionDevice)

        uiAutomation.dropShellPermissionIdentity()
        assertFailsWith<SecurityException> { fakeDevice.takStatus }
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(fakeDevice.takStatus).isNull()

        val sampleUuid = ParcelUuid(UUID.randomUUID())
        val takStatus =
            TakStatus(sampleUuid, BluetoothDevice.TAK_STATE_NONE, BluetoothStatusCodes.SUCCESS)
        assertThat(takStatus.uuid).isEqualTo(sampleUuid)
        assertThat(takStatus.state).isEqualTo(BluetoothDevice.TAK_STATE_NONE)
        assertThat(takStatus.statusCode).isEqualTo(BluetoothStatusCodes.SUCCESS)

        // Verify behavior when Bluetooth is disabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(fakeDevice.takStatus).isNull()
    }
}
