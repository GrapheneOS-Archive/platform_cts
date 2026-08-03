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
import android.Manifest.permission.LOCAL_MAC_ADDRESS
import android.bluetooth.AdapterSuspendCallback
import android.bluetooth.BluetoothActivityEnergyInfo
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothAdapter.BT_SNOOP_LOG_MODE_DISABLED
import android.bluetooth.BluetoothAdapter.BT_SNOOP_LOG_MODE_FILTERED
import android.bluetooth.BluetoothAdapter.BT_SNOOP_LOG_MODE_FULL
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothDevice.ADDRESS_TYPE_PUBLIC
import android.bluetooth.BluetoothDevice.ADDRESS_TYPE_RANDOM
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.STATE_CONNECTED
import android.bluetooth.BluetoothProfile.STATE_CONNECTING
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTING
import android.bluetooth.BluetoothQualityReport
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil.hasBluetooth
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import android.os.SystemProperties
import android.platform.test.annotations.PlatinumTest
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
import com.android.compatibility.common.util.ApiLevelUtil
import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executor
import kotlin.test.assertFailsWith
import org.hamcrest.Matcher
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.not
import org.hamcrest.core.AllOf
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.hamcrest.MockitoHamcrest
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify

/** Very basic test, just of the static methods of [BluetoothAdapter]. */
@RunWith(AndroidJUnit4::class)
@MediumTest
class BluetoothAdapterTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val context = InstrumentationRegistry.getInstrumentation().context

    private lateinit var adapter: BluetoothAdapter

    @Before
    fun setUp() {
        if (context.hasBluetooth()) {
            adapter = BlockingBluetoothAdapter.adapter
            assertThat(adapter).isNotNull()
            assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        }
    }

    @Suppress("DEPRECATION") // Testing deprecated adapter
    @Test
    fun getDefaultAdapter() {
        /*
         * Note: If the target doesn't support Bluetooth at all, then
         * this method should return null.
         */
        if (context.hasBluetooth()) {
            assertThat(BluetoothAdapter.getDefaultAdapter()).isNotNull()
        } else {
            assertThat(BluetoothAdapter.getDefaultAdapter()).isNull()
        }
    }

    @Test
    fun checkBluetoothAddress() {
        // Can't be null.
        assertThat(BluetoothAdapter.checkBluetoothAddress(null)).isFalse()

        // Must be 17 characters long.
        assertThat(BluetoothAdapter.checkBluetoothAddress("")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("0")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:0")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:0")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:0")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:00:")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:00:0")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:00:00:")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:00:00:0")).isFalse()

        // Must have colons between octets.
        assertThat(BluetoothAdapter.checkBluetoothAddress("00x00:00:00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00.00:00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00-00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:00900:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:00:00?00")).isFalse()

        // Hex letters must be uppercase.
        assertThat(BluetoothAdapter.checkBluetoothAddress("a0:00:00:00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("0b:00:00:00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:c0:00:00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:0d:00:00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:e0:00:00:00")).isFalse()
        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:0f:00:00:00")).isFalse()

        assertThat(BluetoothAdapter.checkBluetoothAddress("00:00:00:00:00:00")).isTrue()
        assertThat(BluetoothAdapter.checkBluetoothAddress("12:34:56:78:9A:BC")).isTrue()
        assertThat(BluetoothAdapter.checkBluetoothAddress("DE:F0:FE:DC:B8:76")).isTrue()
    }

    @Test
    @PlatinumTest(focusArea = "bluetooth")
    fun enableDisable() {
        assumeTrue(context.hasBluetooth())

        for (i in 0 until 5) {
            assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
            assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        }
    }

    @Test
    fun getAddress() {
        assumeTrue(context.hasBluetooth())

        assertFailsWith<SecurityException> { adapter.address }

        val address = Permissions.with(BLUETOOTH_CONNECT, LOCAL_MAC_ADDRESS).use { adapter.address }

        assertThat(BluetoothAdapter.checkBluetoothAddress(address)).isTrue()
    }

    @Test
    fun setName_getName() {
        assumeTrue(context.hasBluetooth())
        val setNameTimeout = Duration.ofSeconds(5)

        assertFailsWith<SecurityException> { adapter.name = "The name" }
        assertFailsWith<SecurityException> { adapter.name }

        val filter =
            IntentFilter().apply {
                addAction(BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED)
                priority = IntentFilter.SYSTEM_HIGH_PRIORITY
            }
        val mockReceiver = mock<BroadcastReceiver>()
        context.registerReceiver(mockReceiver, filter)
        try {

            Permissions.with(BLUETOOTH_CONNECT).use {
                val originalName = adapter.name
                // combine with original name to make sure the new name is different
                val genericName = "Generic - $originalName"
                assertThat(originalName).isNotNull()

                // Check renaming the adapter
                assertThat(adapter.setName(genericName)).isTrue()
                verifyIntentReceived(
                    mockReceiver,
                    setNameTimeout,
                    hasAction(BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED),
                    hasExtra(BluetoothAdapter.EXTRA_LOCAL_NAME, genericName),
                )
                assertThat(adapter.name).isEqualTo(genericName)

                // Check setting adapter back to original name
                assertThat(adapter.setName(originalName)).isTrue()
                verifyIntentReceived(
                    mockReceiver,
                    setNameTimeout,
                    hasAction(BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED),
                    hasExtra(BluetoothAdapter.EXTRA_LOCAL_NAME, originalName),
                )
                assertThat(adapter.name).isEqualTo(originalName)
            }
        } finally {
            context.unregisterReceiver(mockReceiver)
        }
    }

    @Test
    fun getBondedDevices() {
        assumeTrue(context.hasBluetooth())

        assertFailsWith<SecurityException> { adapter.bondedDevices }

        Permissions.with(BLUETOOTH_CONNECT).use { assertThat(adapter.bondedDevices).isNotNull() }

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(adapter.bondedDevices).isEmpty()
    }

    @Test
    fun getProfileConnectionState() {
        assumeTrue(context.hasBluetooth())

        Permissions.with(BLUETOOTH_CONNECT).use {
            assertThat(adapter.getProfileConnectionState(BluetoothProfile.A2DP))
                .isEqualTo(STATE_DISCONNECTED)
        }
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        Permissions.with(BLUETOOTH_CONNECT).use {
            assertThat(adapter.getProfileConnectionState(BluetoothProfile.A2DP))
                .isEqualTo(STATE_DISCONNECTED)
        }
        // getProfileConnectionState is caching its return value and cts test doesn't know how to
        // deal with it
        // assertFailsWith<SecurityException> {
        //     adapter.getProfileConnectionState(BluetoothProfile.A2DP)
        // }
    }

    @Test
    fun getRemoteDevice() {
        assumeTrue(context.hasBluetooth())

        // getRemoteDevice() should work even with Bluetooth disabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // test bad addresses
        assertFailsWith<IllegalArgumentException> { adapter.getRemoteDevice(null as String?) }
        assertFailsWith<IllegalArgumentException> {
            adapter.getRemoteDevice("00:00:00:00:00:00:00:00")
        }
        assertFailsWith<IllegalArgumentException> { adapter.getRemoteDevice(null as ByteArray?) }
        assertFailsWith<IllegalArgumentException> {
            adapter.getRemoteDevice(byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00))
        }

        // test success
        var device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
        assertThat(device.address).isEqualTo("00:11:22:AA:BB:CC")
        device = adapter.getRemoteDevice(byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06))
        assertThat(device.address).isEqualTo("01:02:03:04:05:06")
    }

    @Test
    fun getRemoteLeDevice() {
        assumeTrue(context.hasBluetooth())

        // getRemoteLeDevice() should work even with Bluetooth disabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()

        // test bad addresses
        assertFailsWith<IllegalArgumentException> {
            adapter.getRemoteLeDevice("01:02:03:04:05:06:07:08", ADDRESS_TYPE_PUBLIC)
        }
        assertFailsWith<IllegalArgumentException> {
            adapter.getRemoteLeDevice("01:02:03:04:05", ADDRESS_TYPE_PUBLIC)
        }
        assertFailsWith<IllegalArgumentException> {
            adapter.getRemoteLeDevice("00:01:02:03:04:05", ADDRESS_TYPE_RANDOM + 1)
        }
        assertFailsWith<IllegalArgumentException> {
            adapter.getRemoteLeDevice("00:01:02:03:04:05", ADDRESS_TYPE_PUBLIC - 1)
        }

        // test success
        assertThat(adapter.getRemoteLeDevice("00:11:22:AA:BB:CC", ADDRESS_TYPE_PUBLIC).address)
            .isEqualTo("00:11:22:AA:BB:CC")
        assertThat(adapter.getRemoteLeDevice("01:02:03:04:05:06", ADDRESS_TYPE_RANDOM).address)
            .isEqualTo("01:02:03:04:05:06")
    }

    @Test
    fun isLeAudioSupported() {
        assumeTrue(context.hasBluetooth())

        assertThat(adapter.isLeAudioSupported).isNotEqualTo(BluetoothStatusCodes.ERROR_UNKNOWN)
    }

    @Test
    fun isLeAudioBroadcastSourceSupported() {
        assumeTrue(context.hasBluetooth())

        assertThat(adapter.isLeAudioBroadcastSourceSupported)
            .isNotEqualTo(BluetoothStatusCodes.ERROR_UNKNOWN)
    }

    @Test
    fun isLeAudioBroadcastAssistantSupported() {
        assumeTrue(context.hasBluetooth())

        assertThat(adapter.isLeAudioBroadcastAssistantSupported)
            .isNotEqualTo(BluetoothStatusCodes.ERROR_UNKNOWN)
    }

    @Test
    fun isLeCocSocketOffloadSupported() {
        assumeTrue(context.hasBluetooth())

        assertFailsWith<SecurityException> { adapter.isLeCocSocketOffloadSupported }

        Permissions.with(BLUETOOTH_PRIVILEGED).use {
            assertThat(adapter.isLeCocSocketOffloadSupported).isAnyOf(true, false)
        }
    }

    @Test
    fun isRfcommSocketOffloadSupported() {
        assumeTrue(context.hasBluetooth())

        assertFailsWith<SecurityException> { adapter.isRfcommSocketOffloadSupported }

        Permissions.with(BLUETOOTH_PRIVILEGED).use {
            assertThat(adapter.isRfcommSocketOffloadSupported).isAnyOf(true, false)
        }
    }

    @Test
    fun isDistanceMeasurementSupported() {
        assumeTrue(context.hasBluetooth())

        Permissions.with(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(adapter.isDistanceMeasurementSupported)
                .isNotEqualTo(BluetoothStatusCodes.ERROR_UNKNOWN)
        }
    }

    @Test
    fun isLeHighDataThroughputPhySupported() {
        assumeTrue(context.hasBluetooth())

        assertThat(adapter.isLeHighDataThroughputPhySupported)
            .isNotEqualTo(BluetoothStatusCodes.ERROR_UNKNOWN)
    }

    @Test
    fun getMaxConnectedAudioDevices() {
        assumeTrue(context.hasBluetooth())
        assertFailsWith<SecurityException> { adapter.maxConnectedAudioDevices }

        Permissions.with(BLUETOOTH_CONNECT).use {
            // Range defined in com.android.bluetooth.btservice.AdapterProperties
            assertThat(adapter.maxConnectedAudioDevices).isIn(Range.closed(1, 5))
        }
    }

    @Test
    fun listenUsingRfcommWithServiceRecord() {
        assumeTrue(context.hasBluetooth())

        val socket: BluetoothServerSocket? =
            Permissions.with(BLUETOOTH_CONNECT).use {
                adapter.listenUsingRfcommWithServiceRecord("test", UUID.randomUUID())
            }
        assertThat(socket).isNotNull()
        socket?.close()

        assertFailsWith<SecurityException> {
            adapter.listenUsingRfcommWithServiceRecord("test", UUID.randomUUID())
        }
    }

    @Test
    fun discoverableTimeout() {
        assumeTrue(context.hasBluetooth())

        val minutes = Duration.ofMinutes(2)

        assertFailsWith<IllegalArgumentException> {
            adapter.setDiscoverableTimeout(Duration.ofDays(25000))
        }
        Permissions.enforce(listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_SCAN)) {
            adapter.setDiscoverableTimeout(minutes)
        }
        Permissions.with(BLUETOOTH_SCAN, BLUETOOTH_PRIVILEGED).use {
            assertThat(adapter.setDiscoverableTimeout(minutes))
                .isEqualTo(BluetoothStatusCodes.SUCCESS)
            assertThat(adapter.discoverableTimeout).isEqualTo(minutes)
        }
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(adapter.discoverableTimeout).isNull()
        assertThat(adapter.setDiscoverableTimeout(minutes))
            .isEqualTo(BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED)
    }

    @Test
    fun getConnectionState() {
        assumeTrue(context.hasBluetooth())

        // Verify return value if Bluetooth is not enabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(adapter.connectionState).isEqualTo(STATE_DISCONNECTED)
    }

    @Test
    fun getMostRecentlyConnectedDevices() {
        assumeTrue(context.hasBluetooth())

        // Verify throws SecurityException without permission.BLUETOOTH_PRIVILEGED
        assertFailsWith<SecurityException> { adapter.mostRecentlyConnectedDevices }

        // Verify return value if Bluetooth is not enabled
        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(adapter.mostRecentlyConnectedDevices).isEmpty()
    }

    @Test
    fun getUuids() {
        assumeTrue(context.hasBluetooth())

        Permissions.enforce(BLUETOOTH_CONNECT, adapter::getUuidsList)
        assertFailsWith<SecurityException> { adapter.uuidsList }

        Permissions.with(BLUETOOTH_CONNECT).use { assertThat(adapter.uuidsList).isNotNull() }

        assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
        assertThat(adapter.uuidsList).isEmpty()
    }

    @Test
    fun nameForState() {
        assertThat(BluetoothAdapter.nameForState(BluetoothAdapter.STATE_ON)).isEqualTo("ON")
        assertThat(BluetoothAdapter.nameForState(BluetoothAdapter.STATE_OFF)).isEqualTo("OFF")
        assertThat(BluetoothAdapter.nameForState(BluetoothAdapter.STATE_TURNING_ON))
            .isEqualTo("TURNING_ON")
        assertThat(BluetoothAdapter.nameForState(BluetoothAdapter.STATE_TURNING_OFF))
            .isEqualTo("TURNING_OFF")

        assertThat(BluetoothAdapter.nameForState(BluetoothAdapter.STATE_BLE_ON)).isEqualTo("BLE_ON")
    }

    @Test
    fun BluetoothConnectionCallback_disconnectReasonText() {
        assertThat(
                BluetoothAdapter.BluetoothConnectionCallback.disconnectReasonToString(
                    BluetoothStatusCodes.ERROR_UNKNOWN
                )
            )
            .isEqualTo("Reason unknown")
    }

    @Test
    fun registerBluetoothConnectionCallback() {
        assumeTrue(context.hasBluetooth())

        val executor = mock<Executor>()
        val callback = object : BluetoothAdapter.BluetoothConnectionCallback() {}

        // placeholder call for coverage
        callback.onDeviceConnected(mock<BluetoothDevice>())
        callback.onDeviceDisconnected(mock<BluetoothDevice>(), BluetoothStatusCodes.ERROR_UNKNOWN)

        Permissions.with(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(adapter.registerBluetoothConnectionCallback(executor, callback)).isTrue()
            assertThat(adapter.unregisterBluetoothConnectionCallback(callback)).isTrue()
        }
    }

    @Test
    fun requestControllerActivityEnergyInfo() {
        assumeTrue(context.hasBluetooth())

        val executor = mock<Executor>()
        val callback = mock<BluetoothAdapter.OnBluetoothActivityEnergyInfoCallback>()

        // placeholder call for coverage
        Permissions.with(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            adapter.requestControllerActivityEnergyInfo(executor, callback)
        }
    }

    @Test
    fun fakeActivityEnergyInfoCallbackCoverage() {
        val callback = mock<BluetoothAdapter.OnBluetoothActivityEnergyInfoCallback>()

        fun createBluetoothActivityEnergyInfo(): BluetoothActivityEnergyInfo {
            val parcel = Parcel.obtain()
            try {
                parcel.writeLong(0L)
                parcel.writeInt(0)
                parcel.writeLong(0L)
                parcel.writeLong(0L)
                parcel.writeLong(0L)
                parcel.writeLong(0L)
                parcel.writeTypedList(null as List<android.bluetooth.UidTraffic>?)
                parcel.setDataPosition(0)
                return BluetoothActivityEnergyInfo.CREATOR.createFromParcel(parcel)
            } finally {
                parcel.recycle()
            }
        }

        val bluetoothActivityEnergyInfo = createBluetoothActivityEnergyInfo()
        callback.onBluetoothActivityEnergyInfoAvailable(bluetoothActivityEnergyInfo)
        callback.onBluetoothActivityEnergyInfoError(0)
    }

    @Test
    fun clearBluetooth_Permissions() {
        assumeTrue(context.hasBluetooth())

        Permissions.enforce(
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT),
            adapter::clearBluetooth,
        )
        Permissions.with(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT).use { adapter.clearBluetooth() }

        assertThat(BlockingBluetoothAdapter.disable()).isTrue()
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
    }

    @Test
    fun clearBluetooth_eraseBluetoothName() {
        assumeTrue(context.hasBluetooth())
        val setNameTimeout = Duration.ofSeconds(5)

        val filter =
            IntentFilter().apply {
                addAction(BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED)
                priority = IntentFilter.SYSTEM_HIGH_PRIORITY
            }
        val mockReceiver = mock<BroadcastReceiver>()
        try {
            context.registerReceiver(mockReceiver, filter)
            Permissions.with(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT).use {
                val name = "This is a custom name for clearBluetooth_eraseBluetoothName"
                adapter.setName(name)

                adapter.clearBluetooth()
                verifyIntentReceived(
                    mockReceiver,
                    setNameTimeout,
                    hasAction(BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED),
                    hasExtra(equalTo(BluetoothAdapter.EXTRA_LOCAL_NAME), not(equalTo(name))),
                )
                assertThat(adapter.name).isNotEqualTo(name)
            }
        } finally {
            context.unregisterReceiver(mockReceiver)
        }
        assertThat(BlockingBluetoothAdapter.disable()).isTrue()
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
    }

    private fun assertConnectionStateName(connectionState: Int, name: String) {
        assertThat(BluetoothProfile.getConnectionStateName(connectionState)).isEqualTo(name)
    }

    @Test
    fun BluetoothProfile_getConnectionStateName() {
        assumeTrue(context.hasBluetooth())

        assertConnectionStateName(STATE_DISCONNECTED, "STATE_DISCONNECTED")
        assertConnectionStateName(STATE_CONNECTED, "STATE_CONNECTED")
        assertConnectionStateName(STATE_CONNECTING, "STATE_CONNECTING")
        assertConnectionStateName(STATE_CONNECTED, "STATE_CONNECTED")
        assertConnectionStateName(STATE_DISCONNECTING, "STATE_DISCONNECTING")
        assertConnectionStateName(STATE_DISCONNECTING + 1, "STATE_UNKNOWN")
    }

    private fun assertProfileName(profile: Int, name: String) {
        assertThat(BluetoothProfile.getProfileName(profile)).isEqualTo(name)
    }

    @Test
    fun BluetoothProfile_getProfileName() {
        assertProfileName(BluetoothProfile.HEADSET, "HEADSET")
        assertProfileName(BluetoothProfile.A2DP, "A2DP")
        assertProfileName(BluetoothProfile.HID_HOST, "HID_HOST")
        assertProfileName(BluetoothProfile.PAN, "PAN")
        assertProfileName(BluetoothProfile.PBAP, "PBAP")
        assertProfileName(BluetoothProfile.GATT, "GATT")
        assertProfileName(BluetoothProfile.GATT_SERVER, "GATT_SERVER")
        assertProfileName(BluetoothProfile.MAP, "MAP")
        assertProfileName(BluetoothProfile.SAP, "SAP")
        assertProfileName(BluetoothProfile.A2DP_SINK, "A2DP_SINK")
        assertProfileName(BluetoothProfile.AVRCP_CONTROLLER, "AVRCP_CONTROLLER")
        assertProfileName(BluetoothProfile.HEADSET_CLIENT, "HEADSET_CLIENT")
        assertProfileName(BluetoothProfile.PBAP_CLIENT, "PBAP_CLIENT")
        assertProfileName(BluetoothProfile.MAP_CLIENT, "MAP_CLIENT")
        assertProfileName(BluetoothProfile.HID_DEVICE, "HID_DEVICE")
        assertProfileName(BluetoothProfile.OPP, "OPP")
        assertProfileName(BluetoothProfile.HEARING_AID, "HEARING_AID")
        assertProfileName(BluetoothProfile.LE_AUDIO, "LE_AUDIO")
        assertProfileName(BluetoothProfile.HAP_CLIENT, "HAP_CLIENT")

        if (!ApiLevelUtil.isAtLeast(Build.VERSION_CODES.TIRAMISU)) {
            return
        }

        assertProfileName(BluetoothProfile.VOLUME_CONTROL, "VOLUME_CONTROL")
        assertProfileName(BluetoothProfile.CSIP_SET_COORDINATOR, "CSIP_SET_COORDINATOR")
        assertProfileName(BluetoothProfile.LE_AUDIO_BROADCAST, "LE_AUDIO_BROADCAST")
        assertProfileName(
            BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT,
            "LE_AUDIO_BROADCAST_ASSISTANT",
        )
    }

    @Test
    fun autoOnApi() {
        assumeTrue(context.hasBluetooth())

        assertFailsWith<SecurityException> { adapter.isAutoOnSupported }
        assertFailsWith<SecurityException> { adapter.isAutoOnEnabled }
        assertFailsWith<SecurityException> { adapter.isAutoOnEnabled = false }

        Permissions.with(BLUETOOTH_PRIVILEGED).use {
            // Not all devices support the auto on feature
            assumeTrue(adapter.isAutoOnSupported)

            adapter.isAutoOnEnabled = false
            assertThat(adapter.isAutoOnEnabled).isFalse()

            adapter.isAutoOnEnabled = true
            assertThat(adapter.isAutoOnEnabled).isTrue()
        }
    }

    @Test
    fun getSetBluetoothHciSnoopLoggingMode() {
        assumeTrue(context.hasBluetooth())

        assertFailsWith<SecurityException> {
            adapter.setBluetoothHciSnoopLoggingMode(BT_SNOOP_LOG_MODE_FULL)
        }
        assertFailsWith<SecurityException> { adapter.bluetoothHciSnoopLoggingMode }

        Permissions.with(BLUETOOTH_PRIVILEGED).use {
            assertFailsWith<IllegalArgumentException> {
                adapter.setBluetoothHciSnoopLoggingMode(-1)
            }

            assertThat(adapter.setBluetoothHciSnoopLoggingMode(BT_SNOOP_LOG_MODE_FULL))
                .isEqualTo(BluetoothStatusCodes.SUCCESS)
            assertThat(adapter.bluetoothHciSnoopLoggingMode).isEqualTo(BT_SNOOP_LOG_MODE_FULL)

            assertThat(adapter.setBluetoothHciSnoopLoggingMode(BT_SNOOP_LOG_MODE_FILTERED))
                .isEqualTo(BluetoothStatusCodes.SUCCESS)
            assertThat(adapter.bluetoothHciSnoopLoggingMode).isEqualTo(BT_SNOOP_LOG_MODE_FILTERED)

            assertThat(adapter.setBluetoothHciSnoopLoggingMode(BT_SNOOP_LOG_MODE_DISABLED))
                .isEqualTo(BluetoothStatusCodes.SUCCESS)
            assertThat(adapter.bluetoothHciSnoopLoggingMode).isEqualTo(BT_SNOOP_LOG_MODE_DISABLED)
        }
    }

    @Test
    fun setPreferredAudioProfiles_getPreferredAudioProfiles() {
        assumeTrue(context.hasBluetooth())

        val deviceAddress = "00:11:22:AA:BB:CC"
        val device = adapter.getRemoteDevice(deviceAddress)

        val preferences = Bundle()
        preferences.putInt(BluetoothAdapter.AUDIO_MODE_OUTPUT_ONLY, BluetoothProfile.HEADSET)

        preferences.putInt(BluetoothAdapter.AUDIO_MODE_OUTPUT_ONLY, BluetoothProfile.HID_HOST)
        assertFailsWith<IllegalArgumentException> {
            adapter.setPreferredAudioProfiles(device, preferences)
        }

        preferences.putInt(BluetoothAdapter.AUDIO_MODE_OUTPUT_ONLY, BluetoothProfile.LE_AUDIO)
        preferences.putInt(BluetoothAdapter.AUDIO_MODE_DUPLEX, BluetoothProfile.A2DP)
        assertFailsWith<IllegalArgumentException> {
            adapter.setPreferredAudioProfiles(device, preferences)
        }

        preferences.putInt(BluetoothAdapter.AUDIO_MODE_DUPLEX, BluetoothProfile.GATT)
        assertFailsWith<IllegalArgumentException> {
            adapter.setPreferredAudioProfiles(device, preferences)
        }

        preferences.putInt(BluetoothAdapter.AUDIO_MODE_DUPLEX, BluetoothProfile.HEADSET)

        Permissions.enforce(listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT)) {
            adapter.getPreferredAudioProfiles(device)
        }
        Permissions.enforce(listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT)) {
            adapter.setPreferredAudioProfiles(device, preferences)
        }
        // Check what happens when the device is not bonded
        Permissions.with(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(adapter.getPreferredAudioProfiles(device).isEmpty()).isTrue()
            assertThat(adapter.setPreferredAudioProfiles(device, preferences))
                .isEqualTo(BluetoothStatusCodes.ERROR_DEVICE_NOT_BONDED)
        }
    }

    @Test
    fun preferredAudioProfileCallbacks() {
        assumeTrue(context.hasBluetooth())

        val executor = context.mainExecutor
        val callback = mock<BluetoothAdapter.PreferredAudioProfilesChangedCallback>()

        Permissions.enforce(listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT)) {
            adapter.registerPreferredAudioProfilesChangedCallback(executor, callback)
        }
        assertFailsWith<IllegalArgumentException> {
            adapter.unregisterPreferredAudioProfilesChangedCallback(callback)
        }

        Permissions.with(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            if (SystemProperties.getBoolean(ENABLE_DUAL_MODE_AUDIO, false)) {
                assertThat(
                        adapter.registerPreferredAudioProfilesChangedCallback(executor, callback)
                    )
                    .isEqualTo(BluetoothStatusCodes.SUCCESS)
                assertThat(adapter.unregisterPreferredAudioProfilesChangedCallback(callback))
                    .isEqualTo(BluetoothStatusCodes.SUCCESS)
            } else {
                assertThat(
                        adapter.registerPreferredAudioProfilesChangedCallback(executor, callback)
                    )
                    .isEqualTo(BluetoothStatusCodes.FEATURE_NOT_SUPPORTED)
                assertFailsWith<IllegalArgumentException> {
                    adapter.unregisterPreferredAudioProfilesChangedCallback(callback)
                }
            }
        }
    }

    // CTS doesn't run with a compatible remote device.
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    @Test
    fun fakePreferredAudioProfilesCallbackCoverage() {
        assumeTrue(context.hasBluetooth())
        val deviceAddress = "00:11:22:AA:BB:CC"
        val device = adapter.getRemoteDevice(deviceAddress)

        val callback = mock<BluetoothAdapter.PreferredAudioProfilesChangedCallback>()
        callback.onPreferredAudioProfilesChanged(device, Bundle.EMPTY, 0)
    }

    @Test
    fun bluetoothQualityReportReadyCallbacks() {
        assumeTrue(context.hasBluetooth())

        val deviceAddress = "00:11:22:AA:BB:CC"
        val device = adapter.getRemoteDevice(deviceAddress)

        val executor = context.mainExecutor
        val callback = mock<BluetoothAdapter.BluetoothQualityReportReadyCallback>()

        Permissions.enforce(listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_CONNECT)) {
            adapter.registerBluetoothQualityReportReadyCallback(executor, callback)
        }
        assertFailsWith<IllegalArgumentException> {
            adapter.unregisterBluetoothQualityReportReadyCallback(callback)
        }

        Permissions.with(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED).use {
            assertThat(adapter.registerBluetoothQualityReportReadyCallback(executor, callback))
                .isEqualTo(BluetoothStatusCodes.SUCCESS)
            assertThat(adapter.unregisterBluetoothQualityReportReadyCallback(callback))
                .isEqualTo(BluetoothStatusCodes.SUCCESS)
        }
    }

    // CTS doesn't run with a compatible remote device.
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    @Test
    fun fakeQualityReportCallbackCoverage() {
        assumeTrue(context.hasBluetooth())
        val deviceAddress = "00:11:22:AA:BB:CC"
        val device = adapter.getRemoteDevice(deviceAddress)

        val minimalRawData =
            ByteArray(85).apply {
                this[0] = 0x01 // BluetoothQualityReport.QUALITY_REPORT_ID_MONITOR
            }

        val bluetoothQualityReport =
            BluetoothQualityReport.Builder(minimalRawData)
                .setRemoteAddress("00:11:22:33:44:55")
                .setRemoteName("FakeDevice")
                .build()

        val callback = mock<BluetoothAdapter.BluetoothQualityReportReadyCallback>()
        callback.onBluetoothQualityReportReady(device, bluetoothQualityReport, 0)
    }

    @Test
    fun notifyActiveDeviceChangeApplied() {
        assumeTrue(context.hasBluetooth())

        val deviceAddress = "00:11:22:AA:BB:CC"
        val device = adapter.getRemoteDevice(deviceAddress)

        assertThat(adapter.notifyActiveDeviceChangeApplied(device))
            .isEqualTo(BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ALLOWED)
    }

    @Test
    fun getAdapterProxy() {
        assumeTrue(context.hasBluetooth())
        val listener = mock<BluetoothProfile.ServiceListener>()

        assertThat(adapter.getProfileProxy(null, listener, BluetoothProfile.A2DP)).isFalse()
        assertThat(adapter.getProfileProxy(context, null, BluetoothProfile.A2DP)).isFalse()
        assertThat(adapter.getProfileProxy(context, listener, 99)).isFalse()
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
    fun getSupportedGattOffloadCapabilities() {
        assumeTrue(context.hasBluetooth())

        assertFailsWith<SecurityException> { adapter.supportedGattOffloadCapabilities }

        Permissions.with(BLUETOOTH_PRIVILEGED).use {
            assertThat(adapter.supportedGattOffloadCapabilities).isNotNull()
            assertThat(adapter.supportedGattOffloadCapabilities!!.isClientOffloadSupported)
                .isAnyOf(true, false)
            assertThat(adapter.supportedGattOffloadCapabilities!!.isServerOffloadSupported)
                .isAnyOf(true, false)
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_POWERED_OFF_FINDING_CALLBACKS)
    @Test
    fun isAdapterSuspendSupported() {
        assumeTrue(context.hasBluetooth())

        assertFailsWith<SecurityException> { adapter.isAdapterSuspendSupported }

        Permissions.with(BLUETOOTH_PRIVILEGED).use {
            assertThat(adapter.isAdapterSuspendSupported).isAnyOf(true, false)
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_POWERED_OFF_FINDING_CALLBACKS)
    @Test
    fun registerForAdapterSuspendCallbacks() {
        assumeTrue(context.hasBluetooth())

        val callback =
            object : AdapterSuspendCallback {
                override fun onSuspended() {}

                override fun onResumed() {}
            }

        assertFailsWith<SecurityException> {
            adapter.registerForAdapterSuspendCallbacks(context.mainExecutor, callback)
        }

        Permissions.with(BLUETOOTH_PRIVILEGED).use {
            if (adapter.isAdapterSuspendSupported) {
                assertThat(
                        adapter.registerForAdapterSuspendCallbacks(context.mainExecutor, callback)
                    )
                    .isTrue()
                // Re-registering the same callback should return false
                assertThat(
                        adapter.registerForAdapterSuspendCallbacks(context.mainExecutor, callback)
                    )
                    .isFalse()
                // Unregister should return true
                assertThat(adapter.unregisterForAdapterSuspendCallbacks(callback)).isTrue()
            } else {
                assertFailsWith<UnsupportedOperationException> {
                    adapter.registerForAdapterSuspendCallbacks(context.mainExecutor, callback)
                }
            }
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_POWERED_OFF_FINDING_CALLBACKS)
    @Test
    fun unregisterForAdapterSuspendCallbacks() {
        assumeTrue(context.hasBluetooth())

        val callback =
            object : AdapterSuspendCallback {
                override fun onSuspended() {}

                override fun onResumed() {}
            }

        assertFailsWith<SecurityException> {
            adapter.unregisterForAdapterSuspendCallbacks(callback)
        }

        Permissions.with(BLUETOOTH_PRIVILEGED).use {
            if (adapter.isAdapterSuspendSupported) {
                // Not registered, should return false
                assertThat(adapter.unregisterForAdapterSuspendCallbacks(callback)).isFalse()
            } else {
                assertFailsWith<UnsupportedOperationException> {
                    adapter.unregisterForAdapterSuspendCallbacks(callback)
                }
            }
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_POWERED_OFF_FINDING_CALLBACKS)
    @Test
    // CTS doesn't run with a compatible remote device.
    // In order to trigger the callbacks, there is no alternative to a direct call on mock
    @Suppress("DirectInvocationOnMock")
    fun adapterSuspendCallbackCoverage() {
        val mockCallback = mock<AdapterSuspendCallback>()

        mockCallback.onSuspended()
        mockCallback.onResumed()
    }

    companion object {
        private const val ENABLE_DUAL_MODE_AUDIO = "persist.bluetooth.enable_dual_mode_audio"
    }
}
