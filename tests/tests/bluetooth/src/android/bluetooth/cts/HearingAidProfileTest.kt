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
import android.bluetooth.BluetoothHearingAid
import android.bluetooth.BluetoothHearingAid.AdvertisementServiceData
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothProfile.CONNECTION_POLICY_FORBIDDEN
import android.bluetooth.BluetoothProfile.STATE_CONNECTED
import android.bluetooth.BluetoothProfile.STATE_CONNECTING
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTED
import android.bluetooth.BluetoothProfile.STATE_DISCONNECTING
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.Permissions
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager.FEATURE_AUTOMOTIVE
import android.content.pm.PackageManager.FEATURE_LEANBACK
import android.content.pm.PackageManager.FEATURE_TELEVISION
import android.content.pm.PackageManager.FEATURE_WATCH
import android.os.Parcel
import android.sysprop.BluetoothProperties
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.time.Duration
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.timeout
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify

private const val TAG = "HearingAidProfileTest"

/** Unit test cases for {@link BluetoothHearingAid}. */
@RunWith(AndroidJUnit4::class)
class HearingAidProfileTest {
    @get:Rule val mockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var listener: BluetoothProfile.ServiceListener

    private val adapter = BlockingBluetoothAdapter.adapter
    private val device = adapter.getRemoteDevice("00:11:22:AA:BB:CC")
    private val context = InstrumentationRegistry.getInstrumentation().context
    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

    private lateinit var service: BluetoothHearingAid

    @Before
    fun setUp() {
        assumeTrue(context.isBleSupported())
        val isAshaEnabledByDefault =
            !(context.packageManager.hasSystemFeature(FEATURE_AUTOMOTIVE) ||
                context.packageManager.hasSystemFeature(FEATURE_WATCH) ||
                context.packageManager.hasSystemFeature(FEATURE_TELEVISION) ||
                context.packageManager.hasSystemFeature(FEATURE_LEANBACK))
        assumeTrue(BluetoothProperties.isProfileAshaCentralEnabled().orElse(isAshaEnabledByDefault))

        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        assertThat(adapter.getProfileProxy(context, listener, BluetoothProfile.HEARING_AID))
            .isTrue()

        val captor = argumentCaptor<BluetoothProfile>()
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceConnected(eq(BluetoothProfile.HEARING_AID), captor.capture())
        service = captor.firstValue as BluetoothHearingAid
        assertThat(service).isNotNull()

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT)
    }

    @After
    fun tearDown() {
        if (::service.isInitialized) {
            adapter.closeProfileProxy(BluetoothProfile.HEARING_AID, service)
        }
        uiAutomation.dropShellPermissionIdentity()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun closeProfileProxy() {
        adapter.closeProfileProxy(BluetoothProfile.HEARING_AID, service)
        verify(listener, timeout(PROXY_CONNECTION_TIMEOUT.toMillis()))
            .onServiceDisconnected(eq(BluetoothProfile.HEARING_AID))
    }

    /** Basic test case to make sure that a fictional device is disconnected. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getConnectionState() {
        assertThat(service.getConnectionState(device)).isEqualTo(STATE_DISCONNECTED)
    }

    /**
     * Basic test case to make sure that a fictional device throw a SecurityException when setting
     * volume.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun setVolume() {
        // This should throw a SecurityException because no BLUETOOTH_PRIVILEGED permission
        assertFailsWith<SecurityException> { service.setVolume(42) }
    }

    /** Basic test case to make sure that a fictional device is unknown side. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getDeviceSide() {
        assertThat(service.getDeviceSide(device)).isEqualTo(BluetoothHearingAid.SIDE_UNKNOWN)
    }

    /** Basic test case to make sure that a fictional device is unknown mode. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getDeviceMode() {
        assertThat(service.getDeviceMode(device)).isEqualTo(BluetoothHearingAid.MODE_UNKNOWN)
    }

    /**
     * Basic test case to make sure that a fictional device's ASHA Advertisement Service Data is
     * null.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getAdvertisementServiceData() {
        Permissions.enforceEachPermissions(
            { service.getAdvertisementServiceData(device)!! },
            listOf(BLUETOOTH_PRIVILEGED, BLUETOOTH_SCAN),
        )
        Permissions.withPermissions(BLUETOOTH_SCAN, BLUETOOTH_PRIVILEGED).use {
            assertThat(service.getAdvertisementServiceData(device)).isNull()
        }
    }

    /**
     * Basic test case to make sure that a fictional device's ASHA Advertisement Service Data's mode
     * is unknown.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getAdvertisementDeviceMode() {
        assertThat(ADVERTISEMENT_DATA.deviceMode).isEqualTo(BluetoothHearingAid.MODE_BINAURAL)
    }

    /**
     * Basic test case to make sure that a fictional device's ASHA Advertisement Service Data's side
     * is unknown.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getAdvertisementDeviceSide() {
        assertThat(ADVERTISEMENT_DATA.deviceSide).isEqualTo(BluetoothHearingAid.SIDE_LEFT)
    }

    /**
     * Basic test case to make sure that a fictional device's truncated HiSyncId is the expected
     * value.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getTruncatedHiSyncId() {
        assertThat(ADVERTISEMENT_DATA.truncatedHiSyncId).isEqualTo(1.toLong())
    }

    /**
     * Basic test case to make sure that a fictional device's ASHA Advertisement Service Data's CSIP
     * is not supported.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun isCsipSupported() {
        assertThat(ADVERTISEMENT_DATA.isCsipSupported).isTrue()
    }

    /**
     * Basic test case to make sure that a fictional device's ASHA Advertisement Service Data's CSIP
     * is not supported.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun isLikelyPairOfBluetoothHearingAid() {
        // Create another fake advertisement data
        val parcel = Parcel.obtain()
        parcel.writeInt(0b111) // CSIP supported, MODE_BINAURAL, SIDE_RIGHT
        parcel.writeInt(1)
        parcel.setDataPosition(0)
        val dataOtherSide = AdvertisementServiceData.CREATOR.createFromParcel(parcel)
        parcel.recycle()
        assertThat(dataOtherSide).isNotNull()

        // two devices should be a pair
        assertThat(ADVERTISEMENT_DATA.isInPairWith(dataOtherSide)).isTrue()
    }

    /** Basic test case to get the list of connected Hearing Aid devices. */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getConnectedDevices() {
        val deviceList = service.connectedDevices
        Log.d(TAG, "getConnectedDevices(): size=${deviceList.size}")
        for (device in deviceList) {
            assertThat(service.getConnectionState(device)).isIn(VALID_CONNECTION_STATES)
        }
    }

    /**
     * Basic test case to get the list of matching Hearing Aid devices for each of the 4 connection
     * states.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getDevicesMatchingConnectionStates() {
        for (connectionState in VALID_CONNECTION_STATES) {
            val deviceList = service.getDevicesMatchingConnectionStates(intArrayOf(connectionState))
            assertThat(deviceList).isNotNull()
            for (device in deviceList) {
                assertWithMessage("Mismatched connection state for device=$device")
                    .that(service.getConnectionState(device))
                    .isEqualTo(connectionState)
            }
        }
    }

    /**
     * Test case to make sure that if the connection changed intent is called, the parameters and
     * device are correct.
     */
    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @MediumTest
    @Test
    fun getConnectionStateChangedIntent() {
        val bondedDeviceList =
            service.getDevicesMatchingConnectionStates(VALID_CONNECTION_STATES.toIntArray())

        val numDevices = bondedDeviceList.size
        assumeTrue(numDevices > 0)

        val mockReceiver = org.mockito.kotlin.mock<BroadcastReceiver>()
        context.registerReceiver(
            mockReceiver,
            IntentFilter(BluetoothHearingAid.ACTION_CONNECTION_STATE_CHANGED),
        )
        val captor = argumentCaptor<Intent>()
        try {
            assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
            assertThat(BlockingBluetoothAdapter.enable()).isTrue()

            verify(mockReceiver, timeout(WAIT_FOR_INTENT_TIMEOUT.toMillis()).times(numDevices))
                .onReceive(any(), captor.capture())
        } finally {
            context.unregisterReceiver(mockReceiver)
        }

        for (intent in captor.allValues) {
            assertThat(intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1))
                .isIn(VALID_CONNECTION_STATES)
            assertThat(intent.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1))
                .isIn(VALID_CONNECTION_STATES)
            assertThat(intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE))
                .isIn(bondedDeviceList)
        }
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
    }

    companion object {
        private val PROXY_CONNECTION_TIMEOUT = Duration.ofMillis(500)
        private val WAIT_FOR_INTENT_TIMEOUT = Duration.ofSeconds(1)

        private val VALID_CONNECTION_STATES =
            listOf(STATE_CONNECTING, STATE_CONNECTED, STATE_DISCONNECTED, STATE_DISCONNECTING)

        private val ADVERTISEMENT_DATA: AdvertisementServiceData by lazy {
            val parcel = Parcel.obtain()
            parcel.writeInt(0b110) // CSIP supported, MODE_BINAURAL, SIDE_LEFT
            parcel.writeInt(1)
            parcel.setDataPosition(0)
            AdvertisementServiceData.CREATOR.createFromParcel(parcel).also { parcel.recycle() }
        }
    }
}
