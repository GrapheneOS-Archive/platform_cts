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
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothLeAudioCodecConfigMetadataTest {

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

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createCodecConfigMetadataFromBuilder() {
        val codecMetadata =
            BluetoothLeAudioCodecConfigMetadata.Builder()
                .setAudioLocation(TEST_AUDIO_LOCATION_FRONT_LEFT)
                .setSampleRate(TEST_SAMPLE_RATE_44100)
                .setFrameDuration(TEST_FRAME_DURATION_10000)
                .setOctetsPerFrame(TEST_OCTETS_PER_FRAME)
                .build()
        assertThat(codecMetadata.audioLocation).isEqualTo(TEST_AUDIO_LOCATION_FRONT_LEFT)
        assertThat(codecMetadata.sampleRate).isEqualTo(TEST_SAMPLE_RATE_44100)
        assertThat(codecMetadata.frameDuration).isEqualTo(TEST_FRAME_DURATION_10000)
        assertThat(codecMetadata.octetsPerFrame).isEqualTo(TEST_OCTETS_PER_FRAME)
        // TODO: Implement implicit LTV byte conversion in the API class
        // assertThat(codecMetadata.rawMetadata).isEqualTo(TEST_METADATA_BYTES)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createCodecConfigMetadataFromCopy() {
        val codecMetadata =
            BluetoothLeAudioCodecConfigMetadata.Builder()
                .setAudioLocation(TEST_AUDIO_LOCATION_FRONT_LEFT)
                .setSampleRate(TEST_SAMPLE_RATE_44100)
                .setFrameDuration(TEST_FRAME_DURATION_10000)
                .setOctetsPerFrame(TEST_OCTETS_PER_FRAME)
                .build()
        val codecMetadataCopy = BluetoothLeAudioCodecConfigMetadata.Builder(codecMetadata).build()
        assertThat(codecMetadataCopy).isEqualTo(codecMetadata)
        assertThat(codecMetadataCopy.audioLocation).isEqualTo(TEST_AUDIO_LOCATION_FRONT_LEFT)
        assertThat(codecMetadataCopy.sampleRate).isEqualTo(TEST_SAMPLE_RATE_44100)
        assertThat(codecMetadataCopy.frameDuration).isEqualTo(TEST_FRAME_DURATION_10000)
        assertThat(codecMetadataCopy.octetsPerFrame).isEqualTo(TEST_OCTETS_PER_FRAME)
        assertThat(codecMetadataCopy.rawMetadata).isEqualTo(codecMetadata.rawMetadata)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createCodecConfigMetadataFromBytes() {
        val codecMetadata = BluetoothLeAudioCodecConfigMetadata.fromRawBytes(TEST_METADATA_BYTES)
        val metadataBytes = codecMetadata.rawMetadata
        assertThat(metadataBytes).isEqualTo(TEST_METADATA_BYTES)
        assertThat(codecMetadata.audioLocation).isEqualTo(TEST_AUDIO_LOCATION_FRONT_LEFT)
        assertThat(codecMetadata.sampleRate).isEqualTo(TEST_SAMPLE_RATE_44100)
        assertThat(codecMetadata.frameDuration).isEqualTo(TEST_FRAME_DURATION_10000)
        assertThat(codecMetadata.octetsPerFrame).isEqualTo(TEST_OCTETS_PER_FRAME)
    }

    companion object {
        private const val TEST_AUDIO_LOCATION_FRONT_LEFT = 0x01L
        private const val TEST_SAMPLE_RATE_44100 = 0x01 shl 6
        private const val TEST_FRAME_DURATION_10000 = 0x01 shl 1
        private const val TEST_OCTETS_PER_FRAME = 100

        // See Page 5 of Generic Audio assigned number specification
        private val TEST_METADATA_BYTES =
            byteArrayOf(
                // length = 0x05, type = 0x03, value = 0x00000001 (front left)
                0x05,
                0x03,
                0x01,
                0x00,
                0x00,
                0x00,
                // length = 0x02, type = 0x01, value = 0x07 (44100 hz)
                0x02,
                0x01,
                0x07,
                // length = 0x02, type = 0x02, value = 0x01 (10 ms)
                0x02,
                0x02,
                0x01,
                // length = 0x03, type = 0x04, value = 0x64 (100)
                0x03,
                0x04,
                0x64,
                0x00,
            )
    }
}
