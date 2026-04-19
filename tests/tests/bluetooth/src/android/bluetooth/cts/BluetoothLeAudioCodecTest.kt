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

import android.bluetooth.BluetoothLeAudioCodecConfig
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Parcel
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.bluetooth.flags.Flags
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BluetoothLeAudioCodecTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    private val codecTypeArray =
        intArrayOf(
            BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3,
            BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_INVALID,
        )

    private val codecPriorityArray =
        intArrayOf(
            BluetoothLeAudioCodecConfig.CODEC_PRIORITY_DISABLED,
            BluetoothLeAudioCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothLeAudioCodecConfig.CODEC_PRIORITY_HIGHEST,
        )

    private val sampleRateArray =
        intArrayOf(
            BluetoothLeAudioCodecConfig.SAMPLE_RATE_NONE,
            BluetoothLeAudioCodecConfig.SAMPLE_RATE_8000,
            BluetoothLeAudioCodecConfig.SAMPLE_RATE_16000,
            BluetoothLeAudioCodecConfig.SAMPLE_RATE_24000,
            BluetoothLeAudioCodecConfig.SAMPLE_RATE_32000,
            BluetoothLeAudioCodecConfig.SAMPLE_RATE_44100,
            BluetoothLeAudioCodecConfig.SAMPLE_RATE_48000,
        )

    private val bitsPerSampleArray =
        intArrayOf(
            BluetoothLeAudioCodecConfig.BITS_PER_SAMPLE_NONE,
            BluetoothLeAudioCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothLeAudioCodecConfig.BITS_PER_SAMPLE_24,
            BluetoothLeAudioCodecConfig.BITS_PER_SAMPLE_32,
        )

    private val channelCountArray =
        intArrayOf(
            BluetoothLeAudioCodecConfig.CHANNEL_COUNT_NONE,
            BluetoothLeAudioCodecConfig.CHANNEL_COUNT_1,
            BluetoothLeAudioCodecConfig.CHANNEL_COUNT_2,
        )

    private val frameDurationArray =
        intArrayOf(
            BluetoothLeAudioCodecConfig.FRAME_DURATION_NONE,
            BluetoothLeAudioCodecConfig.FRAME_DURATION_7500,
            BluetoothLeAudioCodecConfig.FRAME_DURATION_10000,
        )

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().context
        assumeTrue(context.isBleSupported())
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getCodecNameAndType() {
        for (codecType in codecTypeArray) {
            val leAudioCodecConfig =
                BluetoothLeAudioCodecConfig.Builder().setCodecType(codecType).build()

            when (codecType) {
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3 ->
                    assertThat(leAudioCodecConfig.codecName).isEqualTo("LC3")
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_INVALID ->
                    assertThat(leAudioCodecConfig.codecName).isEqualTo("INVALID CODEC")
            }

            assertThat(leAudioCodecConfig.codecType).isEqualTo(codecType)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getExtendedCodecNameAndType() {
        val extendedCodecTypeArray =
            intArrayOf(
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3,
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_OPUS,
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_OPUS_HI_RES,
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_INVALID,
            )
        for (codecType in extendedCodecTypeArray) {
            val leAudioCodecConfig =
                BluetoothLeAudioCodecConfig.Builder().setCodecType(codecType).build()

            when (codecType) {
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3 ->
                    assertThat(leAudioCodecConfig.codecName).isEqualTo("LC3")
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_OPUS ->
                    assertThat(leAudioCodecConfig.codecName).isEqualTo("Opus")
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_OPUS_HI_RES ->
                    assertThat(leAudioCodecConfig.codecName).isEqualTo("Opus Hi-Res")
                BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_INVALID ->
                    assertThat(leAudioCodecConfig.codecName).isEqualTo("INVALID CODEC")
            }

            assertThat(leAudioCodecConfig.codecType).isEqualTo(codecType)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getCodecPriority() {
        for (codecPriority in codecPriorityArray) {
            val leAudioCodecConfig =
                BluetoothLeAudioCodecConfig.Builder().setCodecPriority(codecPriority).build()

            assertThat(leAudioCodecConfig.codecPriority).isEqualTo(codecPriority)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getSampleRate() {
        for (sampleRate in sampleRateArray) {
            val leAudioCodecConfig =
                BluetoothLeAudioCodecConfig.Builder().setSampleRate(sampleRate).build()

            assertThat(leAudioCodecConfig.sampleRate).isEqualTo(sampleRate)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getBitsPerSample() {
        for (bitsPerSampleIdx in bitsPerSampleArray.indices) {
            val leAudioCodecConfig =
                BluetoothLeAudioCodecConfig.Builder().setBitsPerSample(bitsPerSampleIdx).build()

            assertThat(leAudioCodecConfig.bitsPerSample).isEqualTo(bitsPerSampleIdx)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getChannelCount() {
        for (channelCount in channelCountArray) {
            val leAudioCodecConfig =
                BluetoothLeAudioCodecConfig.Builder().setChannelCount(channelCount).build()

            assertThat(leAudioCodecConfig.channelCount).isEqualTo(channelCount)
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getFrameDuration() {
        for (frameDurationIdx in frameDurationArray.indices) {
            val leAudioCodecConfig =
                BluetoothLeAudioCodecConfig.Builder().setFrameDuration(frameDurationIdx).build()

            assertThat(leAudioCodecConfig.frameDuration)
                .isEqualTo(frameDurationArray[frameDurationIdx])
        }
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getOctetsPerFrame() {
        val octetsPerFrame = 100
        val leAudioCodecConfig =
            BluetoothLeAudioCodecConfig.Builder().setOctetsPerFrame(octetsPerFrame).build()

        assertThat(leAudioCodecConfig.octetsPerFrame).isEqualTo(octetsPerFrame)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getMinOctetsPerFrame() {
        val minOctetsPerFrame = 100
        val leAudioCodecConfig =
            BluetoothLeAudioCodecConfig.Builder().setMinOctetsPerFrame(minOctetsPerFrame).build()

        assertThat(leAudioCodecConfig.minOctetsPerFrame).isEqualTo(minOctetsPerFrame)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getMaxOctetsPerFrame() {
        val maxOctetsPerFrame = 100
        val leAudioCodecConfig =
            BluetoothLeAudioCodecConfig.Builder().setMaxOctetsPerFrame(maxOctetsPerFrame).build()

        assertThat(leAudioCodecConfig.maxOctetsPerFrame).isEqualTo(maxOctetsPerFrame)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun describeContents() {
        val leAudioCodecConfig = BluetoothLeAudioCodecConfig.Builder().build()
        assertThat(leAudioCodecConfig.describeContents()).isEqualTo(0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun readWriteParcel() {
        val octetsPerFrame = 100
        val parcel = Parcel.obtain()
        val leAudioCodecConfig =
            BluetoothLeAudioCodecConfig.Builder()
                .setCodecType(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)
                .setCodecPriority(BluetoothLeAudioCodecConfig.CODEC_PRIORITY_HIGHEST)
                .setSampleRate(BluetoothLeAudioCodecConfig.SAMPLE_RATE_24000)
                .setBitsPerSample(BluetoothLeAudioCodecConfig.BITS_PER_SAMPLE_24)
                .setChannelCount(BluetoothLeAudioCodecConfig.CHANNEL_COUNT_2)
                .setFrameDuration(BluetoothLeAudioCodecConfig.FRAME_DURATION_7500)
                .setOctetsPerFrame(octetsPerFrame)
                .build()
        leAudioCodecConfig.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val leAudioCodecConfigFromParcel =
            BluetoothLeAudioCodecConfig.CREATOR.createFromParcel(parcel)
        assertThat(leAudioCodecConfigFromParcel.codecType)
            .isEqualTo(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)
        assertThat(leAudioCodecConfigFromParcel.codecPriority)
            .isEqualTo(BluetoothLeAudioCodecConfig.CODEC_PRIORITY_HIGHEST)
        assertThat(leAudioCodecConfigFromParcel.sampleRate)
            .isEqualTo(BluetoothLeAudioCodecConfig.SAMPLE_RATE_24000)
        assertThat(leAudioCodecConfigFromParcel.bitsPerSample)
            .isEqualTo(BluetoothLeAudioCodecConfig.BITS_PER_SAMPLE_24)
        assertThat(leAudioCodecConfigFromParcel.channelCount)
            .isEqualTo(BluetoothLeAudioCodecConfig.CHANNEL_COUNT_2)
        assertThat(leAudioCodecConfigFromParcel.frameDuration)
            .isEqualTo(BluetoothLeAudioCodecConfig.FRAME_DURATION_7500)
        assertThat(leAudioCodecConfigFromParcel.octetsPerFrame).isEqualTo(octetsPerFrame)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun builderWithExistingObject() {
        val octetsPerFrame = 100
        val minOctetsPerFrame = 50
        val maxOctetsPerFrame = 150
        val oriLeAudioCodecConfig =
            BluetoothLeAudioCodecConfig.Builder()
                .setCodecType(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)
                .setCodecPriority(BluetoothLeAudioCodecConfig.CODEC_PRIORITY_HIGHEST)
                .setSampleRate(BluetoothLeAudioCodecConfig.SAMPLE_RATE_24000)
                .setBitsPerSample(BluetoothLeAudioCodecConfig.BITS_PER_SAMPLE_24)
                .setChannelCount(BluetoothLeAudioCodecConfig.CHANNEL_COUNT_2)
                .setFrameDuration(BluetoothLeAudioCodecConfig.FRAME_DURATION_7500)
                .setOctetsPerFrame(octetsPerFrame)
                .setMinOctetsPerFrame(minOctetsPerFrame)
                .setMaxOctetsPerFrame(maxOctetsPerFrame)
                .build()
        val toBuilderCodecConfig =
            BluetoothLeAudioCodecConfig.Builder(oriLeAudioCodecConfig).build()
        assertThat(toBuilderCodecConfig.codecType)
            .isEqualTo(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)
        assertThat(toBuilderCodecConfig.codecPriority)
            .isEqualTo(BluetoothLeAudioCodecConfig.CODEC_PRIORITY_HIGHEST)
        assertThat(toBuilderCodecConfig.sampleRate)
            .isEqualTo(BluetoothLeAudioCodecConfig.SAMPLE_RATE_24000)
        assertThat(toBuilderCodecConfig.bitsPerSample)
            .isEqualTo(BluetoothLeAudioCodecConfig.BITS_PER_SAMPLE_24)
        assertThat(toBuilderCodecConfig.channelCount)
            .isEqualTo(BluetoothLeAudioCodecConfig.CHANNEL_COUNT_2)
        assertThat(toBuilderCodecConfig.frameDuration)
            .isEqualTo(BluetoothLeAudioCodecConfig.FRAME_DURATION_7500)
        assertThat(toBuilderCodecConfig.octetsPerFrame).isEqualTo(octetsPerFrame)
        assertThat(toBuilderCodecConfig.minOctetsPerFrame).isEqualTo(minOctetsPerFrame)
        assertThat(toBuilderCodecConfig.maxOctetsPerFrame).isEqualTo(maxOctetsPerFrame)
    }

    @RequiresFlagsEnabled(Flags.FLAG_LEAUDIO_CODEC_ID_SUPPORT)
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getCodecId() {
        val lc3CodecId = 0x0000_0000_06L
        val vendorSpecificCodecId = 0x0111_2222_ffL

        var leAudioCodecConfig =
            BluetoothLeAudioCodecConfig.Builder()
                .setCodecType(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)
                .build()
        assertThat(leAudioCodecConfig.codecId).isEqualTo(lc3CodecId)

        leAudioCodecConfig = BluetoothLeAudioCodecConfig.Builder().setCodecId(lc3CodecId).build()
        assertThat(leAudioCodecConfig.codecId).isEqualTo(lc3CodecId)
        assertThat(leAudioCodecConfig.codecType)
            .isEqualTo(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)

        leAudioCodecConfig =
            BluetoothLeAudioCodecConfig.Builder().setCodecId(vendorSpecificCodecId).build()
        assertThat(leAudioCodecConfig.codecId).isEqualTo(vendorSpecificCodecId)
        assertThat(leAudioCodecConfig.codecType)
            .isEqualTo(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_VENDOR_SPECIFIC)
    }

    @RequiresFlagsEnabled(Flags.FLAG_LEAUDIO_CODEC_ID_SUPPORT)
    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun setInvalidCodecId() {
        // Invalid codec id 0x7
        val invalidStandardCodecId = 0x0000_0000_07L
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeAudioCodecConfig.Builder().setCodecId(invalidStandardCodecId)
        }

        // Invalid codec id 0xfe
        val invalidVendorSpecificCodecId = 0x0001_00e0_feL
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeAudioCodecConfig.Builder().setCodecId(invalidVendorSpecificCodecId)
        }

        // Invalid codec id longer than 40 bits
        val invalidLongCodecId = 0x1_0001_00e0_ffL
        assertFailsWith<IllegalArgumentException> {
            BluetoothLeAudioCodecConfig.Builder().setCodecId(invalidLongCodecId)
        }
    }
}
