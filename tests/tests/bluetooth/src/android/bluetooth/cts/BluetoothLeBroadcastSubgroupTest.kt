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
import android.bluetooth.BluetoothLeAudioCodecConfigMetadata
import android.bluetooth.BluetoothLeAudioContentMetadata
import android.bluetooth.BluetoothLeBroadcastChannel
import android.bluetooth.BluetoothLeBroadcastSubgroup
import android.bluetooth.BluetoothStatusCodes.FEATURE_SUPPORTED
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Build
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiLevelUtil
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothLeBroadcastSubgroupTest {

    private val adapter = BlockingBluetoothAdapter.adapter
    private val context = InstrumentationRegistry.getInstrumentation().context

    private var isBroadcastSourceSupported = false
    private var isBroadcastAssistantSupported = false

    @Before
    fun setUp() {
        Assume.assumeTrue(ApiLevelUtil.isAtLeast(Build.VERSION_CODES.TIRAMISU))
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

    @Test
    fun createBroadcastSubgroupFromBuilder() {
        val codecMetadata =
            BluetoothLeAudioCodecConfigMetadata.Builder()
                .setAudioLocation(TEST_AUDIO_LOCATION_FRONT_LEFT)
                .setSampleRate(TEST_SAMPLE_RATE_44100)
                .setFrameDuration(TEST_FRAME_DURATION_10000)
                .setOctetsPerFrame(TEST_OCTETS_PER_FRAME)
                .build()
        val contentMetadata =
            BluetoothLeAudioContentMetadata.Builder()
                .setProgramInfo(TEST_PROGRAM_INFO)
                .setLanguage(TEST_LANGUAGE)
                .build()
        val builder =
            BluetoothLeBroadcastSubgroup.Builder()
                .setCodecId(TEST_CODEC_ID)
                .setCodecSpecificConfig(codecMetadata)
                .setContentMetadata(contentMetadata)
        for (channel in TEST_CHANNELS) {
            builder.addChannel(channel)
        }
        val subgroup = builder.build()
        assertThat(subgroup.codecId).isEqualTo(TEST_CODEC_ID)
        assertThat(subgroup.codecSpecificConfig).isEqualTo(codecMetadata)
        assertThat(subgroup.contentMetadata).isEqualTo(contentMetadata)
        assertThat(subgroup.hasChannelPreference()).isTrue()
        assertThat(subgroup.channels.toTypedArray()).isEqualTo(TEST_CHANNELS)
        builder.clearChannel()
        // builder expect at least one channel
        assertThrows(IllegalArgumentException::class.java) { builder.build() }
    }

    @Test
    fun createBroadcastSubgroupFromCopy() {
        val codecMetadata =
            BluetoothLeAudioCodecConfigMetadata.Builder()
                .setAudioLocation(TEST_AUDIO_LOCATION_FRONT_LEFT)
                .setSampleRate(TEST_SAMPLE_RATE_44100)
                .setFrameDuration(TEST_FRAME_DURATION_10000)
                .setOctetsPerFrame(TEST_OCTETS_PER_FRAME)
                .build()
        val contentMetadata =
            BluetoothLeAudioContentMetadata.Builder()
                .setProgramInfo(TEST_PROGRAM_INFO)
                .setLanguage(TEST_LANGUAGE)
                .build()
        val builder =
            BluetoothLeBroadcastSubgroup.Builder()
                .setCodecId(TEST_CODEC_ID)
                .setCodecSpecificConfig(codecMetadata)
                .setContentMetadata(contentMetadata)
        for (channel in TEST_CHANNELS) {
            builder.addChannel(channel)
        }
        val subgroup = builder.build()
        val subgroupCopy = BluetoothLeBroadcastSubgroup.Builder(subgroup).build()
        assertThat(subgroupCopy.codecId).isEqualTo(TEST_CODEC_ID)
        assertThat(subgroupCopy.codecSpecificConfig).isEqualTo(codecMetadata)
        assertThat(subgroupCopy.contentMetadata).isEqualTo(contentMetadata)
        assertThat(subgroupCopy.hasChannelPreference()).isTrue()
        assertThat(subgroupCopy.channels.toTypedArray()).isEqualTo(TEST_CHANNELS)
        builder.clearChannel()
        // builder expect at least one channel
        assertThrows(IllegalArgumentException::class.java) { builder.build() }
    }

    companion object {
        private const val TEST_CODEC_ID = 42L
        private val TEST_CHANNELS =
            arrayOf(
                BluetoothLeBroadcastChannel.Builder()
                    .setChannelIndex(42)
                    .setSelected(true)
                    .setCodecMetadata(BluetoothLeAudioCodecConfigMetadata.Builder().build())
                    .build()
            )

        // For BluetoothLeAudioCodecConfigMetadata
        private const val TEST_AUDIO_LOCATION_FRONT_LEFT = 0x01L
        private const val TEST_SAMPLE_RATE_44100 = 0x01 shl 6
        private const val TEST_FRAME_DURATION_10000 = 0x01 shl 1
        private const val TEST_OCTETS_PER_FRAME = 100

        // For BluetoothLeAudioContentMetadata
        private const val TEST_PROGRAM_INFO = "Test"
        private const val TEST_LANGUAGE = "deu"
    }
}
