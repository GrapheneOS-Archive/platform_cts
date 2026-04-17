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

import android.Manifest.permission.BLUETOOTH_ADVERTISE
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.BLUETOOTH_PRIVILEGED
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetCallback.ADVERTISE_SUCCESS
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNotNull
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class BluetoothLeAdvertiserTest {

    @get:Rule val mockito = MockitoJUnit.rule()

    @Mock private lateinit var callback: AdvertisingSetCallback

    private val adapter = BlockingBluetoothAdapter.adapter
    private val manager = BlockingBluetoothAdapter.manager
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.context
    private val uiAutomation = instrumentation.uiAutomation

    private lateinit var advertiser: BluetoothLeAdvertiser

    @Before
    fun setUp() {
        Assume.assumeTrue(context.isBleSupported())
        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_CONNECT, BLUETOOTH_ADVERTISE)
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
        advertiser = adapter.bluetoothLeAdvertiser!!
    }

    @After
    fun tearDown() {
        if (::advertiser.isInitialized) {
            advertiser.stopAdvertisingSet(callback)
            verify(callback, timeout(TIMEOUT_MS)).onAdvertisingSetStopped(any())
        }
        uiAutomation.dropShellPermissionIdentity()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun startAdvertisingSetWithCallbackAndHandler() {
        advertiser.startAdvertisingSet(
            ADVERTISING_SET_PARAMETERS,
            null,
            null,
            null,
            null,
            callback,
            Handler(Looper.getMainLooper()),
        )
        verify(callback, timeout(TIMEOUT_MS))
            .onAdvertisingSetStarted(isNotNull(), any(), eq(ADVERTISE_SUCCESS))
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun startAdvertisingSetWithDurationAndCallback() {
        advertiser.startAdvertisingSet(
            ADVERTISING_SET_PARAMETERS,
            null,
            null,
            null,
            null,
            0,
            0,
            callback,
        )
        verify(callback, timeout(TIMEOUT_MS))
            .onAdvertisingSetStarted(isNotNull(), any(), eq(ADVERTISE_SUCCESS))
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun startAdvertisingSetWithDurationCallbackAndHandler() {
        advertiser.startAdvertisingSet(
            ADVERTISING_SET_PARAMETERS,
            null,
            null,
            null,
            null,
            0,
            0,
            callback,
            Handler(Looper.getMainLooper()),
        )
        verify(callback, timeout(TIMEOUT_MS))
            .onAdvertisingSetStarted(isNotNull(), any(), eq(ADVERTISE_SUCCESS))
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun startAdvertisingSetWithDurationCallbackGattServerAndHandler() {
        val gattServer = manager.openGattServer(context, object : BluetoothGattServerCallback() {})

        assertFailsWith<SecurityException>("No BLUETOOTH_PRIVILEGED permission") {
            advertiser.startAdvertisingSet(
                ADVERTISING_SET_USING_NRPA_PARAMETERS,
                null,
                null,
                null,
                null,
                0,
                0,
                gattServer,
                callback,
                Handler(Looper.getMainLooper()),
            )
        }

        uiAutomation.adoptShellPermissionIdentity(BLUETOOTH_PRIVILEGED)

        advertiser.startAdvertisingSet(
            ADVERTISING_SET_USING_NRPA_PARAMETERS,
            null,
            null,
            null,
            null,
            0,
            0,
            gattServer,
            callback,
            Handler(Looper.getMainLooper()),
        )
        verify(callback, timeout(TIMEOUT_MS))
            .onAdvertisingSetStarted(isNotNull(), any(), eq(ADVERTISE_SUCCESS))
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getAdvertisingSetId() {
        advertiser.startAdvertisingSet(
            ADVERTISING_SET_PARAMETERS,
            null,
            null,
            null,
            null,
            0,
            0,
            callback,
            Handler(Looper.getMainLooper()),
        )
        val captor = argumentCaptor<AdvertisingSet>()

        verify(callback, timeout(TIMEOUT_MS))
            .onAdvertisingSetStarted(captor.capture(), any(), eq(ADVERTISE_SUCCESS))

        assertThat(captor.firstValue.advertiserId).isAtLeast(0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun enableAdvertisingSet_triggersOnAdvertisingEnabledCallback() {
        advertiser.startAdvertisingSet(
            ADVERTISING_SET_PARAMETERS,
            null,
            null,
            null,
            null,
            0,
            0,
            callback,
            Handler(Looper.getMainLooper()),
        )
        val captor = argumentCaptor<AdvertisingSet>()

        verify(callback, timeout(TIMEOUT_MS))
            .onAdvertisingSetStarted(captor.capture(), any(), eq(ADVERTISE_SUCCESS))

        val advertisingSet = captor.firstValue
        assertThat(advertisingSet).isNotNull()

        // Enabled by default when started, so disable it now to test the state change callback
        advertisingSet.enableAdvertising(false, 0, 0)

        verify(callback, timeout(TIMEOUT_MS))
            .onAdvertisingEnabled(eq(advertisingSet), eq(false), eq(ADVERTISE_SUCCESS))
    }

    companion object {
        private const val TIMEOUT_MS = 5000L
        private val ADVERTISING_SET_PARAMETERS =
            AdvertisingSetParameters.Builder().setLegacyMode(true).build()
        private val ADVERTISING_SET_USING_NRPA_PARAMETERS =
            AdvertisingSetParameters.Builder()
                .setLegacyMode(true)
                .setOwnAddressType(AdvertisingSetParameters.ADDRESS_TYPE_RANDOM_NON_RESOLVABLE)
                .build()
    }
}
