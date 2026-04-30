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

import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_ADVERTISE
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.Manifest.permission.BLUETOOTH_SCAN
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothDevice.TRANSPORT_AUTO
import android.bluetooth.BluetoothDevice.TRANSPORT_BREDR
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.BluetoothUuid
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.ParcelUuid
import android.platform.test.annotations.PlatinumTest
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.provider.Settings
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Expect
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
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.timeout
import org.mockito.hamcrest.MockitoHamcrest
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class SystemBluetoothTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    @get:Rule val expect = Expect.create()

    private val context = InstrumentationRegistry.getInstrumentation().context
    private val adapter = BlockingBluetoothAdapter.adapter
    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

    @Before
    fun setUp() {
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH))

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED)

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
    }

    @After
    fun tearDown() {
        uiAutomation.dropShellPermissionIdentity()
    }

    /** Test enable/disable silence mode and check whether the device is in correct state. */
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun silenceMode() {
        val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
        assertThat(device.setSilenceMode(true)).isTrue()
        assertThat(device.isInSilenceMode).isFalse()

        assertThat(device.setSilenceMode(false)).isTrue()
        assertThat(device.isInSilenceMode).isFalse()
    }

    /**
     * Test whether the metadata would be stored in Bluetooth storage successfully, also test
     * whether OnMetadataChangedListener would callback correct values when metadata is changed.
     */
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetMetadata() {
        val testByteData = "Test Data".toByteArray()
        val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
        val executor = Executor { command -> command.run() }
        val listener = mock<BluetoothAdapter.OnMetadataChangedListener>()

        assertThat(adapter.addOnMetadataChangedListener(device, executor, listener)).isTrue()
        // prevent register device twice
        assertFailsWith<IllegalArgumentException> {
            adapter.addOnMetadataChangedListener(device, executor, listener)
        }

        assertThat(device.setMetadata(BluetoothDevice.METADATA_MANUFACTURER_NAME, testByteData))
            .isTrue()
        assertThat(device.getMetadata(BluetoothDevice.METADATA_MANUFACTURER_NAME))
            .isEqualTo(testByteData)

        verify(listener, timeout(2_000))
            .onMetadataChanged(
                eq(device),
                eq(BluetoothDevice.METADATA_MANUFACTURER_NAME),
                eq(testByteData),
            )

        assertThat(adapter.removeOnMetadataChangedListener(device, listener)).isTrue()
    }

    /**
     * Test whether the zoomed in icon metadata would be stored in Bluetooth storage successfully,
     * also test whether OnMetadataChangedListener would callback correct values when metadata is
     * changed.
     */
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetMetadataZoomedInIcon() {
        val testByteData = "Test Data".toByteArray()
        val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
        val executor = Executor { command -> command.run() }
        val listener = mock<BluetoothAdapter.OnMetadataChangedListener>()

        assertThat(adapter.addOnMetadataChangedListener(device, executor, listener)).isTrue()
        // prevent register device twice
        assertFailsWith<IllegalArgumentException> {
            adapter.addOnMetadataChangedListener(device, executor, listener)
        }

        assertThat(device.setMetadata(BluetoothDevice.METADATA_ZOOMED_IN_ICON, testByteData))
            .isTrue()
        assertThat(device.getMetadata(BluetoothDevice.METADATA_ZOOMED_IN_ICON))
            .isEqualTo(testByteData)

        verify(listener, timeout(1_000))
            .onMetadataChanged(
                eq(device),
                eq(BluetoothDevice.METADATA_ZOOMED_IN_ICON),
                eq(testByteData),
            )

        assertThat(adapter.removeOnMetadataChangedListener(device, listener)).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun discoveryEndMillis() {
        uiAutomation.grantRuntimePermission("android.bluetooth.cts", ACCESS_FINE_LOCATION)

        val filter = IntentFilter()
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
        filter.priority = IntentFilter.SYSTEM_HIGH_PRIORITY

        val mockReceiver = mock<BroadcastReceiver>()
        context.registerReceiver(mockReceiver, filter)

        Permissions.withPermissions(BLUETOOTH_SCAN).use {
            adapter.startDiscovery()
            // Wait for any of ACTION_DISCOVERY_STARTED intent, while holding BLUETOOTH_SCAN
            verify(mockReceiver, timeout(DISCOVERY_START_TIMEOUT)).onReceive(any(), any())
        }

        val discoveryEndTime = adapter.discoveryEndMillis
        val currentTime = System.currentTimeMillis()
        assertThat(discoveryEndTime > currentTime).isTrue()
        assertThat(discoveryEndTime - currentTime < DEFAULT_DISCOVERY_TIMEOUT_MS).isTrue()

        context.unregisterReceiver(mockReceiver)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    @Throws(InterruptedException::class)
    fun startAndCancelDiscoveryCollision() {
        uiAutomation.grantRuntimePermission("android.bluetooth.cts", ACCESS_FINE_LOCATION)

        val filter = IntentFilter()
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        val receiver = mock<BroadcastReceiver>()
        val inOrder = inOrder(receiver)
        context.registerReceiver(receiver, filter)

        Permissions.withPermissions(BLUETOOTH_SCAN, BLUETOOTH_ADVERTISE).use {

            // Call start and cancel discovery in quick succession
            assertThat(adapter.startDiscovery()).isTrue()
            assertThat(adapter.cancelDiscovery()).isTrue()

            inOrder
                .verify(receiver, timeout(DISCOVERY_START_TIMEOUT))
                .onReceive(
                    any(),
                    MockitoHamcrest.argThat(hasAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)),
                )
            inOrder
                .verify(receiver, timeout(DISCOVERY_START_TIMEOUT))
                .onReceive(
                    any(),
                    MockitoHamcrest.argThat(hasAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)),
                )
        }

        context.unregisterReceiver(receiver)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    @Throws(InterruptedException::class)
    fun validateRepeatedDeviceDiscovery() {
        uiAutomation.grantRuntimePermission("android.bluetooth.cts", ACCESS_FINE_LOCATION)

        // Test repeated start/cancel discovery
        val filter = IntentFilter()
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        val receiver = mock<BroadcastReceiver>()
        val inOrder = inOrder(receiver)
        context.registerReceiver(receiver, filter)

        Permissions.withPermissions(BLUETOOTH_SCAN, BLUETOOTH_ADVERTISE).use {
            assertThat(adapter.startDiscovery()).isTrue()
            inOrder
                .verify(receiver, timeout(DISCOVERY_START_TIMEOUT))
                .onReceive(
                    any(),
                    MockitoHamcrest.argThat(hasAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)),
                )

            // Calling startDiscovery again from same package should fail.
            assertThat(adapter.startDiscovery()).isFalse()

            assertThat(adapter.cancelDiscovery()).isTrue()
            inOrder
                .verify(receiver, timeout(DISCOVERY_START_TIMEOUT))
                .onReceive(
                    any(),
                    MockitoHamcrest.argThat(hasAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)),
                )
            assertThat(adapter.cancelDiscovery()).isFalse()
        }

        context.unregisterReceiver(receiver)
    }

    /**
     * Tests whether the static function BluetoothUuid#containsAnyUuid properly identifies whether
     * the ParcelUuid arrays have at least one common element.
     */
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun containsAnyUuid() {
        val deviceAUuids =
            arrayOf(
                BluetoothUuid.A2DP_SOURCE,
                BluetoothUuid.HFP,
                BluetoothUuid.ADV_AUDIO_DIST,
                BluetoothUuid.AVRCP_CONTROLLER,
                BluetoothUuid.BASE_UUID,
                BluetoothUuid.HID,
                BluetoothUuid.HEARING_AID,
            )
        val deviceBUuids =
            arrayOf(
                BluetoothUuid.A2DP_SINK,
                BluetoothUuid.BNEP,
                BluetoothUuid.AVRCP_TARGET,
                BluetoothUuid.HFP_AG,
                BluetoothUuid.HOGP,
                BluetoothUuid.HSP_AG,
            )
        val deviceCUuids =
            arrayOf(
                BluetoothUuid.HSP,
                BluetoothUuid.MAP,
                BluetoothUuid.MAS,
                BluetoothUuid.MNS,
                BluetoothUuid.NAP,
                BluetoothUuid.OBEX_OBJECT_PUSH,
                BluetoothUuid.PANU,
                BluetoothUuid.PBAP_PCE,
                BluetoothUuid.PBAP_PSE,
                BluetoothUuid.SAP,
                BluetoothUuid.A2DP_SOURCE,
            )
        expect.that(BluetoothUuid.containsAnyUuid(null, null)).isTrue()
        expect.that(BluetoothUuid.containsAnyUuid(emptyArray<ParcelUuid>(), null)).isTrue()
        expect.that(BluetoothUuid.containsAnyUuid(null, emptyArray<ParcelUuid>())).isTrue()
        expect.that(BluetoothUuid.containsAnyUuid(null, deviceAUuids)).isFalse()
        expect.that(BluetoothUuid.containsAnyUuid(deviceAUuids, null)).isFalse()
        expect.that(BluetoothUuid.containsAnyUuid(deviceAUuids, deviceBUuids)).isFalse()
        expect.that(BluetoothUuid.containsAnyUuid(deviceAUuids, deviceCUuids)).isTrue()
        expect.that(BluetoothUuid.containsAnyUuid(deviceBUuids, deviceBUuids)).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun parseUuidFrom() {
        val uuid16 = byteArrayOf(0x0B, 0x11)
        assertThat(BluetoothUuid.parseUuidFrom(uuid16)).isEqualTo(BluetoothUuid.A2DP_SINK)

        val uuid32 = byteArrayOf(0xF0.toByte(), 0xFD.toByte(), 0x00, 0x00)
        assertThat(BluetoothUuid.parseUuidFrom(uuid32)).isEqualTo(BluetoothUuid.HEARING_AID)

        val uuid128 =
            byteArrayOf(
                0xFB.toByte(),
                0x34,
                0x9B.toByte(),
                0x5F,
                0x80.toByte(),
                0x00,
                0x00,
                0x80.toByte(),
                0x00,
                0x10,
                0x00,
                0x00,
                0x1F,
                0x11,
                0x00,
                0x00,
            )
        assertThat(BluetoothUuid.parseUuidFrom(uuid128)).isEqualTo(BluetoothUuid.HFP_AG)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun canBondWithoutDialog() {
        // Verify the method returns false on a device that doesn't meet the criteria
        val testDevice = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
        assertThat(testDevice.canBondWithoutDialog()).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    @PlatinumTest(focusArea = "bluetooth")
    fun bleOnlyMode() {
        assumeTrue(context.isBleSupported())

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(BlockingBluetoothAdapter.enableBLE(false)).isFalse()

        try {
            assertThat(BlockingBluetoothAdapter.enableBLE(true)).isTrue()
            assertThat(BlockingBluetoothAdapter.disableBLE()).isTrue()
        } finally {
            // Tests are running with the scan disabled (See AndroidTest.xml)
            Settings.Global.putInt(
                context.contentResolver,
                Settings.Global.BLE_SCAN_ALWAYS_AVAILABLE,
                0,
            )
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setGetOwnAddressType() {
        assumeTrue(context.isBleSupported())

        val paramsBuilder = AdvertisingSetParameters.Builder()
        assertThat(paramsBuilder.setOwnAddressType(AdvertisingSetParameters.ADDRESS_TYPE_DEFAULT))
            .isEqualTo(paramsBuilder)

        assertThat(paramsBuilder.build().ownAddressType)
            .isEqualTo(AdvertisingSetParameters.ADDRESS_TYPE_DEFAULT)

        assertThat(paramsBuilder.setOwnAddressType(AdvertisingSetParameters.ADDRESS_TYPE_PUBLIC))
            .isEqualTo(paramsBuilder)
        assertThat(paramsBuilder.build().ownAddressType)
            .isEqualTo(AdvertisingSetParameters.ADDRESS_TYPE_PUBLIC)

        assertThat(paramsBuilder.setOwnAddressType(AdvertisingSetParameters.ADDRESS_TYPE_RANDOM))
            .isEqualTo(paramsBuilder)
        assertThat(paramsBuilder.build().ownAddressType)
            .isEqualTo(AdvertisingSetParameters.ADDRESS_TYPE_RANDOM)

        val settingsBuilder = AdvertiseSettings.Builder()

        assertThat(settingsBuilder.setOwnAddressType(AdvertisingSetParameters.ADDRESS_TYPE_DEFAULT))
            .isEqualTo(settingsBuilder)
        assertThat(settingsBuilder.build().ownAddressType)
            .isEqualTo(AdvertisingSetParameters.ADDRESS_TYPE_DEFAULT)

        assertThat(settingsBuilder.setOwnAddressType(AdvertisingSetParameters.ADDRESS_TYPE_PUBLIC))
            .isEqualTo(settingsBuilder)
        assertThat(settingsBuilder.build().ownAddressType)
            .isEqualTo(AdvertisingSetParameters.ADDRESS_TYPE_PUBLIC)

        assertThat(settingsBuilder.setOwnAddressType(AdvertisingSetParameters.ADDRESS_TYPE_RANDOM))
            .isEqualTo(settingsBuilder)
        assertThat(settingsBuilder.build().ownAddressType)
            .isEqualTo(AdvertisingSetParameters.ADDRESS_TYPE_RANDOM)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getSupportedProfiles() {
        assertThat(adapter.supportedProfiles).isNotNull()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun enableNoAutoConnect() {
        // Assert that when Bluetooth is already enabled, the method immediately returns true
        assertThat(adapter.enableNoAutoConnect()).isTrue()
    }

    private fun isBluetoothPersistedOff(): Boolean {
        // A value of "0" in Settings.Global.BLUETOOTH_ON means the OFF state was persisted
        return Settings.Global.getInt(context.contentResolver, Settings.Global.BLUETOOTH_ON, -1) ==
            0
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun disableBluetoothPersistFalse() {
        assertThat(BlockingBluetoothAdapter.disable(persist = false)).isTrue()
        assertThat(isBluetoothPersistedOff()).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun disableBluetoothPersistTrue() {
        assertThat(BlockingBluetoothAdapter.disable(persist = true)).isTrue()
        assertThat(isBluetoothPersistedOff()).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setLowLatencyAudioAllowed() {
        val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")

        assertThat(device.setLowLatencyAudioAllowed(true)).isTrue()
        assertThat(device.setLowLatencyAudioAllowed(false)).isTrue()

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(device.setLowLatencyAudioAllowed(true)).isFalse()
        assertThat(device.setLowLatencyAudioAllowed(false)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    @PlatinumTest(focusArea = "bluetooth")
    fun generateLocalOobData() {
        val executor = Executor { it.run() } // synchronous Executor
        val callback = mock<BluetoothAdapter.OobDataCallback>()

        // Invalid transport
        assertFailsWith<IllegalArgumentException> {
            adapter.generateLocalOobData(TRANSPORT_AUTO, executor, callback)
        }

        adapter.generateLocalOobData(TRANSPORT_BREDR, executor, callback)
        verify(callback, timeout(OOB_TIMEOUT.toMillis())).onOobData(any(), any())

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        adapter.generateLocalOobData(TRANSPORT_BREDR, executor, callback)
        verify(callback, timeout(OOB_TIMEOUT.toMillis()))
            .onError(eq(BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED))
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setScanMode() {
        assertFailsWith<IllegalArgumentException> { adapter.setScanMode(0) }

        /* TODO(rahulsabnis): Fix the callback system so these work as intended
        assertThat(adapter.setScanMode(BluetoothAdapter.SCAN_MODE_NONE))
                .isEqualTo(BluetoothStatusCodes.SUCCESS);
        assertThat(adapter.getScanMode()).isEqualTo(BluetoothAdapter.SCAN_MODE_NONE);
        assertThat(adapter.setScanMode(BluetoothAdapter.SCAN_MODE_CONNECTABLE))
                .isEqualTo(BluetoothStatusCodes.SUCCESS);
        assertThat(adapter.getScanMode()).isEqualTo(BluetoothAdapter.SCAN_MODE_CONNECTABLE);

        assertThat(adapter.setDiscoverableTimeout(Duration.ofSeconds(1)))
                .isEqualTo(BluetoothStatusCodes.SUCCESS);
        assertThat(adapter.setScanMode(BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE))
                .isEqualTo(BluetoothStatusCodes.SUCCESS);
        assertThat(adapter.getScanMode())
                .isEqualTo(BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE);
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        assertThat(adapter.getScanMode()).isEqualTo(BluetoothAdapter.SCAN_MODE_CONNECTABLE);
        */

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(adapter.setScanMode(BluetoothAdapter.SCAN_MODE_CONNECTABLE))
            .isEqualTo(BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED)
    }

    companion object {
        private val OOB_TIMEOUT = Duration.ofSeconds(2)
        private const val DEFAULT_DISCOVERY_TIMEOUT_MS = 12800L
        private const val DISCOVERY_START_TIMEOUT = 500L
    }
}
