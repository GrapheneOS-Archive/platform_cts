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
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.hasBluetooth
import android.bluetooth.test_utils.TestUtil.isBleSupported
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothCddTest {

    private val adapter = BlockingBluetoothAdapter.adapter
    private val context = InstrumentationRegistry.getInstrumentation().context

    private var hasBluetooth = false

    @Before
    fun setUp() {
        hasBluetooth = context.hasBluetooth()
        Assume.assumeTrue(hasBluetooth)
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED, BLUETOOTH_SCAN)
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()
    }

    @After
    fun tearDown() {
        if (!hasBluetooth) {
            return
        }
        if (adapter.state != BluetoothAdapter.STATE_OFF) {
            if (adapter.state == BluetoothAdapter.STATE_ON) {
                assertThat(BlockingBluetoothAdapter.disable(true)).isTrue()
            }
            try {
                Thread.sleep(BLUETOOTH_TOGGLE_DELAY_MS.toLong())
            } catch (ignored: InterruptedException) {}
        }
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-3-1", "7.4.3/C-3-2"])
    @Test
    fun C_3_BleRequirements() {
        Assume.assumeTrue(context.isBleSupported())
        assertThat(adapter.supportedProfiles).contains(BluetoothProfile.GATT)
    }

    @CddTest(requirements = ["7.4.3/C-7-3", "7.4.3/C-7-5"])
    @Test
    fun C_7_LeAudioUnicastRequirements() {
        // Assert that BluetoothAdapter#isLeAudioSupported() and
        // BluetoothAdapter#getSupportedProfiles() return the same information
        if (adapter.isLeAudioSupported != BluetoothStatusCodes.FEATURE_SUPPORTED) {
            assertThat(adapter.supportedProfiles).doesNotContain(BluetoothProfile.LE_AUDIO)
            return
        }
        assertThat(adapter.supportedProfiles)
            .containsAtLeast(
                BluetoothProfile.LE_AUDIO,
                BluetoothProfile.CSIP_SET_COORDINATOR,
                PROFILE_MCP_SERVER,
                BluetoothProfile.VOLUME_CONTROL,
                PROFILE_LE_CALL_CONTROL,
            )
        assertThat(adapter.isLe2MPhySupported).isTrue()
        assertThat(adapter.isLeExtendedAdvertisingSupported).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-8-2", "7.4.3/C-8-3"])
    @Test
    fun C_8_LeAudioBroadcastSourceRequirements() {
        // Assert that BluetoothAdapter#isLeAudioBroadcastSourceSupported() and
        // BluetoothAdapter#getSupportedProfiles() return the same information
        if (adapter.isLeAudioBroadcastSourceSupported != BluetoothStatusCodes.FEATURE_SUPPORTED) {
            assertThat(adapter.supportedProfiles)
                .doesNotContain(BluetoothProfile.LE_AUDIO_BROADCAST)
        } else {
            assertThat(adapter.supportedProfiles)
                .containsAtLeast(
                    BluetoothProfile.LE_AUDIO_BROADCAST,
                    BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT,
                )
            assertThat(adapter.isLePeriodicAdvertisingSupported).isTrue()
            // TODO: Enforce Periodic Advertising support
        }
    }

    @CddTest(requirements = ["7.4.3/C-9-2"])
    @Test
    fun C_9_LeAudioBroadcastAssistantRequirements() {
        // Assert that BluetoothAdapter#isLeAudioBroadcastAssistantSupported() and
        // BluetoothAdapter#getSupportedProfiles() return the same information
        if (
            adapter.isLeAudioBroadcastAssistantSupported != BluetoothStatusCodes.FEATURE_SUPPORTED
        ) {
            assertThat(adapter.supportedProfiles)
                .doesNotContain(BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT)
        } else {
            assertThat(adapter.supportedProfiles)
                .contains(BluetoothProfile.LE_AUDIO_BROADCAST_ASSISTANT)
            assertThat(adapter.isLePeriodicAdvertisingSupported).isTrue()
            // TODO: Enforce Periodic Advertising support
        }
    }

    companion object {
        private const val PROFILE_MCP_SERVER = 24
        private const val PROFILE_LE_CALL_CONTROL = 27
        // Some devices need some extra time after entering STATE_OFF
        private const val BLUETOOTH_TOGGLE_DELAY_MS = 2000
    }
}
