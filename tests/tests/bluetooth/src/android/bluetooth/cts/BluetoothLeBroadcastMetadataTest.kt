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
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothLeAudioCodecConfigMetadata
import android.bluetooth.BluetoothLeAudioContentMetadata
import android.bluetooth.BluetoothLeBroadcastChannel
import android.bluetooth.BluetoothLeBroadcastMetadata
import android.bluetooth.BluetoothLeBroadcastSubgroup
import android.bluetooth.BluetoothStatusCodes.FEATURE_SUPPORTED
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Build
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.sysprop.BluetoothProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.ApiLevelUtil
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothLeBroadcastMetadataTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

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

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2", "7.4.3/C-9-1"])
    @Test
    fun createMetadataFromBuilder() {
        val testDevice =
            adapter.getRemoteLeDevice(TEST_MAC_ADDRESS, BluetoothDevice.ADDRESS_TYPE_RANDOM)
        val publicBroadcastMetadata =
            BluetoothLeAudioContentMetadata.Builder().setProgramInfo(TEST_PROGRAM_INFO).build()
        val subgroup = createBroadcastSubgroup()
        val builder =
            BluetoothLeBroadcastMetadata.Builder()
                .setEncrypted(false)
                .setPublicBroadcast(false)
                .setBroadcastName(TEST_BROADCAST_NAME)
                .setSourceDevice(testDevice, BluetoothDevice.ADDRESS_TYPE_RANDOM)
                .setSourceAdvertisingSid(TEST_ADVERTISER_SID)
                .setBroadcastId(TEST_BROADCAST_ID)
                .setBroadcastCode(null)
                .setPaSyncInterval(TEST_PA_SYNC_INTERVAL)
                .setPresentationDelayMicros(TEST_PRESENTATION_DELAY_MS)
                .setAudioConfigQuality(TEST_AUDIO_QUALITY_STANDARD)
                .setPublicBroadcastMetadata(publicBroadcastMetadata)
                .addSubgroup(subgroup)
        val metadata = builder.build()

        assertThat(metadata.isEncrypted).isFalse()
        assertThat(metadata.isPublicBroadcast).isFalse()
        assertThat(metadata.broadcastName).isEqualTo(TEST_BROADCAST_NAME)
        assertThat(metadata.sourceDevice).isEqualTo(testDevice)
        assertThat(metadata.sourceAddressType).isEqualTo(BluetoothDevice.ADDRESS_TYPE_RANDOM)
        assertThat(metadata.sourceAdvertisingSid).isEqualTo(TEST_ADVERTISER_SID)
        assertThat(metadata.broadcastId).isEqualTo(TEST_BROADCAST_ID)
        assertThat(metadata.broadcastCode).isNull()
        assertThat(metadata.paSyncInterval).isEqualTo(TEST_PA_SYNC_INTERVAL)
        assertThat(metadata.presentationDelayMicros).isEqualTo(TEST_PRESENTATION_DELAY_MS)
        assertThat(metadata.audioConfigQuality).isEqualTo(TEST_AUDIO_QUALITY_STANDARD)
        assertThat(metadata.publicBroadcastMetadata).isEqualTo(publicBroadcastMetadata)
        assertThat(metadata.subgroups).containsExactly(subgroup)
        builder.clearSubgroup()
        // builder expect at least one subgroup
        assertFailsWith<IllegalArgumentException> { builder.build() }
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2", "7.4.3/C-9-1"])
    @Test
    fun createMetadataFromCopy() {
        val testDevice =
            adapter.getRemoteLeDevice(TEST_MAC_ADDRESS, BluetoothDevice.ADDRESS_TYPE_RANDOM)
        val publicBroadcastMetadata =
            BluetoothLeAudioContentMetadata.Builder().setProgramInfo(TEST_PROGRAM_INFO).build()
        val subgroup = createBroadcastSubgroup()
        val metadata =
            BluetoothLeBroadcastMetadata.Builder()
                .setEncrypted(false)
                .setPublicBroadcast(false)
                .setBroadcastName(TEST_BROADCAST_NAME)
                .setSourceDevice(testDevice, BluetoothDevice.ADDRESS_TYPE_RANDOM)
                .setSourceAdvertisingSid(TEST_ADVERTISER_SID)
                .setBroadcastId(TEST_BROADCAST_ID)
                .setBroadcastCode(null)
                .setPaSyncInterval(TEST_PA_SYNC_INTERVAL)
                .setPresentationDelayMicros(TEST_PRESENTATION_DELAY_MS)
                .setAudioConfigQuality(TEST_AUDIO_QUALITY_STANDARD)
                .setPublicBroadcastMetadata(publicBroadcastMetadata)
                .addSubgroup(subgroup)
                .build()

        val metadataCopy = BluetoothLeBroadcastMetadata.Builder(metadata).build()
        assertThat(metadataCopy.isEncrypted).isFalse()
        assertThat(metadataCopy.isPublicBroadcast).isFalse()
        assertThat(metadataCopy.broadcastName).isEqualTo(TEST_BROADCAST_NAME)
        assertThat(metadataCopy.sourceDevice).isEqualTo(testDevice)
        assertThat(metadataCopy.sourceAddressType).isEqualTo(BluetoothDevice.ADDRESS_TYPE_RANDOM)
        assertThat(metadataCopy.sourceAdvertisingSid).isEqualTo(TEST_ADVERTISER_SID)
        assertThat(metadataCopy.broadcastId).isEqualTo(TEST_BROADCAST_ID)
        assertThat(metadataCopy.broadcastCode).isNull()
        assertThat(metadataCopy.paSyncInterval).isEqualTo(TEST_PA_SYNC_INTERVAL)
        assertThat(metadataCopy.presentationDelayMicros).isEqualTo(TEST_PRESENTATION_DELAY_MS)
        assertThat(metadataCopy.audioConfigQuality).isEqualTo(TEST_AUDIO_QUALITY_STANDARD)
        assertThat(metadataCopy.publicBroadcastMetadata).isEqualTo(publicBroadcastMetadata)
        assertThat(metadataCopy.subgroups).containsExactly(subgroup)
    }

    @CddTest(requirements = ["7.4.3/C-2-1", "7.4.3/C-3-2", "7.4.3/C-9-1"])
    @Test
    fun createMetadataFromBuilderAndCheckRssi() {
        val testRssiInvalidMin = -128
        val testRssiInvalidMax = 128
        val testDevice =
            adapter.getRemoteLeDevice(TEST_MAC_ADDRESS, BluetoothDevice.ADDRESS_TYPE_RANDOM)
        val builder =
            BluetoothLeBroadcastMetadata.Builder()
                .setSourceDevice(testDevice, BluetoothDevice.ADDRESS_TYPE_RANDOM)
                .addSubgroup(createBroadcastSubgroup())

        // validate RSSI is unknown if not set
        var metadata = builder.build()
        assertThat(metadata.rssi).isEqualTo(BluetoothLeBroadcastMetadata.RSSI_UNKNOWN)

        // builder expect rssi is in range [-127, 127]
        assertFailsWith<IllegalArgumentException> { builder.setRssi(testRssiInvalidMin) }
        assertFailsWith<IllegalArgumentException> { builder.setRssi(testRssiInvalidMax) }

        builder.setRssi(TEST_RSSI_DBM)
        metadata = builder.build()
        assertThat(metadata.rssi).isEqualTo(TEST_RSSI_DBM)
    }

    private fun createBroadcastSubgroup(): BluetoothLeBroadcastSubgroup {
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
        val channel =
            BluetoothLeBroadcastChannel.Builder()
                .setChannelIndex(42)
                .setSelected(true)
                .setCodecMetadata(BluetoothLeAudioCodecConfigMetadata.Builder().build())
                .build()
        return BluetoothLeBroadcastSubgroup.Builder()
            .setCodecId(TEST_CODEC_ID.toLong())
            .setCodecSpecificConfig(codecMetadata)
            .setContentMetadata(contentMetadata)
            .addChannel(channel)
            .build()
    }

    companion object {
        private const val TEST_MAC_ADDRESS = "00:11:22:33:44:55"
        private const val TEST_BROADCAST_ID = 42
        private const val TEST_ADVERTISER_SID = 1234
        private const val TEST_PA_SYNC_INTERVAL = 100
        private const val TEST_PRESENTATION_DELAY_MS = 345
        private const val TEST_AUDIO_QUALITY_STANDARD = 0x1 shl 0
        private const val TEST_RSSI_DBM = -40
        private const val TEST_BROADCAST_NAME = "TEST"

        private const val TEST_CODEC_ID = 42

        // For BluetoothLeAudioCodecConfigMetadata
        private const val TEST_AUDIO_LOCATION_FRONT_LEFT = 0x01L
        private const val TEST_SAMPLE_RATE_44100 = 0x01 shl 6
        private const val TEST_FRAME_DURATION_10000 = 0x01 shl 1
        private const val TEST_OCTETS_PER_FRAME = 100

        // For BluetoothLeAudioContentMetadata
        private const val TEST_PROGRAM_INFO = "Test"

        // German language code in ISO 639-3
        private const val TEST_LANGUAGE = "deu"
    }
}
