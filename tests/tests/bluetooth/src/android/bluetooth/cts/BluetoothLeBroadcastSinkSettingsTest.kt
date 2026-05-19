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

import android.bluetooth.BluetoothLeBroadcastSinkSettings
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.bluetooth.flags.Flags
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_LEAUDIO_BROADCAST_SINK_FEATURE)
class BluetoothLeBroadcastSinkSettingsTest {

    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    private lateinit var testSettings: BluetoothLeBroadcastSinkSettings

    @Before
    fun setup() {
        testSettings =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setBroadcastCode(testBroadcastCode)
                .setSelectedChannels(testSelectedChannels)
                .build()
    }

    @Test
    fun testCreate_withDefaultBuilder() {
        val settings =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setBroadcastCode(testBroadcastCode)
                .setSelectedChannels(testSelectedChannels)
                .build()
        assertThat(settings.broadcastId).isEqualTo(BROADCAST_ID)
        assertThat(settings.broadcastCode).isEqualTo(testBroadcastCode)
        assertThat(settings.selectedChannels).isEqualTo(testSelectedChannels)
    }

    @Test
    fun testCreateAndGetters() {
        assertThat(testSettings.broadcastId).isEqualTo(BROADCAST_ID)
        assertThat(testSettings.broadcastCode).isEqualTo(testBroadcastCode)
        assertThat(testSettings.selectedChannels).isEqualTo(testSelectedChannels)
    }

    @Test
    fun testCreate_fromSettings() {
        val original = testSettings
        val copy = BluetoothLeBroadcastSinkSettings.Builder(original).build()
        assertThat(copy).isEqualTo(original)
        assertThat(copy.broadcastId).isEqualTo(original.broadcastId)
        assertThat(copy.broadcastCode).isEqualTo(original.broadcastCode)
        assertThat(copy.selectedChannels).isEqualTo(original.selectedChannels)
    }

    @Test
    fun testBroadcastCode_isCopied() {
        val retrievedCode = testSettings.broadcastCode
        assertThat(retrievedCode).isNotNull()
        retrievedCode!![0] = (retrievedCode[0] + 1).toByte()

        assertThat(testSettings.broadcastCode).isEqualTo(testBroadcastCode)
        assertThat(testSettings.broadcastCode!![0]).isEqualTo(testBroadcastCode[0])
    }

    @Test
    fun testCreate_withInvalidBroadcastId_throwsException() {
        // No broadcast id
        assertFailsWith<IllegalStateException> {
            BluetoothLeBroadcastSinkSettings.Builder().build()
        }
        // Less than 0x000000
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeBroadcastSinkSettings.Builder().setBroadcastId(-1)
        }
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeBroadcastSinkSettings.Builder().setBroadcastId(-2)
        }
        // Greater than 0xFFFFFF
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeBroadcastSinkSettings.Builder().setBroadcastId(0x1000000)
        }
    }

    @Test
    fun testCreate_withNullBroadcastCode_success() {
        val settings =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setBroadcastCode(null)
                .setSelectedChannels(testSelectedChannels)
                .build()
        assertThat(settings.broadcastCode).isNull()
    }

    @Test
    fun testCreate_withInvalidBroadcastCodeLength_throwsException() {
        // Less than 4 octets
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setBroadcastCode(byteArrayOf(1, 2, 3))
        }
        // Greater than 16 octets
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setBroadcastCode(
                    byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17)
                )
        }
    }

    @Test
    fun testCreate_withInvalidSelectedChannels_throwsException() {
        // Not set
        assertFailsWith<IllegalStateException> {
            BluetoothLeBroadcastSinkSettings.Builder().setBroadcastId(BROADCAST_ID).build()
        }

        // Empty
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setSelectedChannels(0)
        }

        // Invalid bits set, i.e., the 32nd bit is set.
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setSelectedChannels(0x80000000L)
        }

        // No preference (0xFFFFFFFFL) should be invalid
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setSelectedChannels(0xFFFFFFFFL)
        }
    }

    @Test
    fun testCreate_withValidSelectedChannels_boundaryValues() {
        // Max 31 bits set
        val settingsMax =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setSelectedChannels(0x7FFFFFFFL)
                .build()
        assertThat(settingsMax.selectedChannels).isEqualTo(0x7FFFFFFFL)
    }

    @Test
    fun testEqualsAndHashCode() {
        val newBroadcastId = 99999
        val newBroadcastCode = byteArrayOf(5, 6, 7, 8)
        val newSelectedChannels = 0b101L // BIS_index 1 and 3 are selected

        val settingsSame =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setBroadcastCode(testBroadcastCode)
                .setSelectedChannels(testSelectedChannels)
                .build()
        val settingsDifferentId =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(newBroadcastId)
                .setBroadcastCode(testBroadcastCode)
                .setSelectedChannels(testSelectedChannels)
                .build()
        val settingsDifferentCode =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setBroadcastCode(newBroadcastCode)
                .setSelectedChannels(testSelectedChannels)
                .build()
        val settingsDifferentSelectedChannels =
            BluetoothLeBroadcastSinkSettings.Builder()
                .setBroadcastId(BROADCAST_ID)
                .setBroadcastCode(testBroadcastCode)
                .setSelectedChannels(newSelectedChannels)
                .build()

        // Test equals
        assertThat(testSettings).isEqualTo(settingsSame)
        assertThat(testSettings).isNotEqualTo(settingsDifferentId)
        assertThat(testSettings).isNotEqualTo(settingsDifferentCode)
        assertThat(testSettings).isNotEqualTo(settingsDifferentSelectedChannels)

        // Test hashCode
        assertThat(testSettings.hashCode()).isEqualTo(settingsSame.hashCode())
        assertThat(testSettings.hashCode()).isNotEqualTo(settingsDifferentId.hashCode())
        assertThat(testSettings.hashCode()).isNotEqualTo(settingsDifferentCode.hashCode())
        assertThat(testSettings.hashCode())
            .isNotEqualTo(settingsDifferentSelectedChannels.hashCode())
    }

    @Test
    fun testToString() {
        val settingsString = testSettings.toString()

        assertThat(settingsString).contains(BROADCAST_ID.toString())
        assertThat(settingsString).contains(testBroadcastCode.contentToString())
        assertThat(settingsString).contains(testSelectedChannels.toString())
    }

    private companion object {
        const val BROADCAST_ID = 12345
        val testBroadcastCode = byteArrayOf(1, 2, 3, 4)
        val testSelectedChannels = 0b111L
    }
}
