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
import android.bluetooth.BluetoothLeAudioContentMetadata
import android.bluetooth.BluetoothLeBroadcastSettings
import android.bluetooth.BluetoothLeBroadcastSubgroupSettings
import android.bluetooth.BluetoothStatusCodes.FEATURE_SUPPORTED
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothLeBroadcastSettingsTest {

    private val adapter = BlockingBluetoothAdapter.adapter
    private val context = InstrumentationRegistry.getInstrumentation().context

    private var isBroadcastSourceSupported = false
    private var isBroadcastAssistantSupported = false

    @Before
    fun setUp() {
        Assume.assumeTrue(context.isBleSupported())

        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT)
        assertThat(BlockingBluetoothAdapter.enable()).isTrue()

        isBroadcastAssistantSupported =
            adapter.isLeAudioBroadcastAssistantSupported == FEATURE_SUPPORTED
        if (isBroadcastAssistantSupported) {
            assertThat(BluetoothProperties.isProfileBapBroadcastAssistEnabled().orElse(false))
                .isTrue()
        }

        isBroadcastSourceSupported = adapter.isLeAudioBroadcastSourceSupported == FEATURE_SUPPORTED
        if (isBroadcastSourceSupported) {
            assertThat(BluetoothProperties.isProfileBapBroadcastSourceEnabled().orElse(false))
                .isTrue()
        }

        Assume.assumeTrue(isBroadcastAssistantSupported || isBroadcastSourceSupported)
    }

    @After
    fun tearDown() {
        TestUtil.dropPermissionAsShellUid()
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun createBroadcastSettingsFromBuilder() {
        val publicBroadcastMetadata =
            BluetoothLeAudioContentMetadata.Builder().setProgramInfo(TEST_PROGRAM_INFO).build()
        val builder =
            BluetoothLeBroadcastSettings.Builder()
                .setPublicBroadcast(false)
                .setPublicBroadcastMetadata(publicBroadcastMetadata)
        // builder expect at least one subgroup
        assertFailsWith<IllegalArgumentException> { builder.build() }

        // test invalid code length 0
        assertFailsWith<IllegalArgumentException> { builder.setBroadcastCode(ByteArray(0)) }

        // test invalid code length 18
        assertFailsWith<IllegalArgumentException> {
            builder.setBroadcastCode(
                byteArrayOf(
                    0x01,
                    0x02,
                    0x03,
                    0x04,
                    0x05,
                    0x06,
                    0x07,
                    0x08,
                    0x09,
                    0x0A,
                    0x0B,
                    0x0C,
                    0x0D,
                    0x0E,
                    0x0F,
                    0x10,
                    0x11,
                    0x12,
                )
            )
        }

        // test invalid name length 2
        assertFailsWith<IllegalArgumentException> {
            builder.setBroadcastName(TEST_INVALID_SHORT_BROADCAST_NAME)
        }

        // test invalid name length 34
        assertFailsWith<IllegalArgumentException> {
            builder.setBroadcastName(TEST_INVALID_LONG_BROADCAST_NAME)
        }

        builder.setBroadcastCode(null)
        builder.setBroadcastName(null)

        val subgroupSettings = arrayOf(createBroadcastSubgroupSettings())
        for (setting in subgroupSettings) {
            builder.addSubgroupSettings(setting)
        }
        val broadcastSettings = builder.build()
        assertThat(broadcastSettings.isPublicBroadcast).isFalse()
        assertThat(broadcastSettings.broadcastName).isNull()
        assertThat(broadcastSettings.broadcastCode).isNull()
        assertThat(broadcastSettings.publicBroadcastMetadata).isEqualTo(publicBroadcastMetadata)
        assertThat(broadcastSettings.subgroupSettings.toTypedArray()).isEqualTo(subgroupSettings)
        builder.clearSubgroupSettings()
        // builder expect at least one subgroup
        assertFailsWith<IllegalArgumentException> { builder.build() }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2"])
    @Test
    fun createBroadcastSettingsFromCopy() {
        val publicBroadcastMetadata =
            BluetoothLeAudioContentMetadata.Builder().setProgramInfo(TEST_PROGRAM_INFO).build()
        val builder =
            BluetoothLeBroadcastSettings.Builder()
                .setPublicBroadcast(false)
                .setBroadcastName(TEST_BROADCAST_NAME)
                .setBroadcastCode(null)
                .setPublicBroadcastMetadata(publicBroadcastMetadata)
        // builder expect at least one subgroup
        assertFailsWith<IllegalArgumentException> { builder.build() }
        val subgroupSettings = arrayOf(createBroadcastSubgroupSettings())
        for (setting in subgroupSettings) {
            builder.addSubgroupSettings(setting)
        }
        val broadcastSettings = builder.build()
        val broadcastSettingsCopy = BluetoothLeBroadcastSettings.Builder(broadcastSettings).build()
        assertThat(broadcastSettingsCopy.isPublicBroadcast).isFalse()
        assertThat(broadcastSettingsCopy.broadcastName).isEqualTo(TEST_BROADCAST_NAME)
        assertThat(broadcastSettingsCopy.broadcastCode).isNull()
        assertThat(broadcastSettingsCopy.publicBroadcastMetadata).isEqualTo(publicBroadcastMetadata)
        assertThat(broadcastSettingsCopy.subgroupSettings.toTypedArray())
            .isEqualTo(subgroupSettings)
        builder.clearSubgroupSettings()
        // builder expect at least one subgroup
        assertFailsWith<IllegalArgumentException> { builder.build() }
    }

    private fun createBroadcastSubgroupSettings(): BluetoothLeBroadcastSubgroupSettings {
        val contentMetadata =
            BluetoothLeAudioContentMetadata.Builder()
                .setProgramInfo(TEST_PROGRAM_INFO)
                .setLanguage(TEST_LANGUAGE)
                .build()
        val builder =
            BluetoothLeBroadcastSubgroupSettings.Builder()
                .setPreferredQuality(TEST_QUALITY)
                .setContentMetadata(contentMetadata)
        return builder.build()
    }

    companion object {
        // For BluetoothLeAudioContentMetadata
        private const val TEST_PROGRAM_INFO = "Test"

        // German language code in ISO 639-3
        private const val TEST_LANGUAGE = "deu"

        private const val TEST_BROADCAST_NAME = "TEST"
        private const val TEST_INVALID_SHORT_BROADCAST_NAME = "TE"
        private const val TEST_INVALID_LONG_BROADCAST_NAME = "TESTWITHLENGTH34TESTWITHLENGTH3434"
        private const val TEST_QUALITY = BluetoothLeBroadcastSubgroupSettings.QUALITY_STANDARD
    }
}
