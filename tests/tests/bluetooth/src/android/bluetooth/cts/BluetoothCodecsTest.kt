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

import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC
import android.bluetooth.BluetoothCodecConfig.SOURCE_CODEC_TYPE_INVALID
import android.bluetooth.BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC
import android.bluetooth.BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC
import android.bluetooth.BluetoothCodecStatus
import android.bluetooth.BluetoothCodecType
import android.bluetooth.BluetoothCodecType.CODEC_ID_AAC
import android.bluetooth.BluetoothCodecType.CODEC_ID_APTX
import android.bluetooth.BluetoothCodecType.CODEC_ID_APTX_HD
import android.bluetooth.BluetoothCodecType.CODEC_ID_OPUS
import android.bluetooth.BluetoothCodecType.CODEC_ID_SBC
import android.bluetooth.BluetoothCodecType.CODEC_ID_SONY_LDAC
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.bluetooth.flags.Flags
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SmallTest
class BluetoothCodecsTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    // Codec configs: A and B are same; C is different
    private val CONFIG_A =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_SBC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO,
            1000,
            2000,
            3000,
            4000,
        )

    private val CONFIG_B =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_SBC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO,
            1000,
            2000,
            3000,
            4000,
        )

    private val CONFIG_C =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_AAC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO,
            1000,
            2000,
            3000,
            4000,
        )

    // Local capabilities: A and B are same; C is different
    private val LOCAL_CAPABILITY1_A =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_SBC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100 or BluetoothCodecConfig.SAMPLE_RATE_48000,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO or BluetoothCodecConfig.CHANNEL_MODE_MONO,
            1000,
            2000,
            3000,
            4000,
        )

    private val LOCAL_CAPABILITY1_B =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_SBC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100 or BluetoothCodecConfig.SAMPLE_RATE_48000,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO or BluetoothCodecConfig.CHANNEL_MODE_MONO,
            1000,
            2000,
            3000,
            4000,
        )

    private val LOCAL_CAPABILITY1_C =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_SBC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100 or BluetoothCodecConfig.SAMPLE_RATE_48000,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO,
            1000,
            2000,
            3000,
            4000,
        )

    private val LOCAL_CAPABILITY2_A =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_AAC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100 or BluetoothCodecConfig.SAMPLE_RATE_48000,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO or BluetoothCodecConfig.CHANNEL_MODE_MONO,
            1000,
            2000,
            3000,
            4000,
        )

    private val LOCAL_CAPABILITY2_B =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_AAC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100 or BluetoothCodecConfig.SAMPLE_RATE_48000,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO or BluetoothCodecConfig.CHANNEL_MODE_MONO,
            1000,
            2000,
            3000,
            4000,
        )

    private val LOCAL_CAPABILITY2_C =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_AAC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100 or BluetoothCodecConfig.SAMPLE_RATE_48000,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO,
            1000,
            2000,
            3000,
            4000,
        )

    // Selectable capabilities: A and B are same; C is different
    private val SELECTABLE_CAPABILITY1_A =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_SBC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO or BluetoothCodecConfig.CHANNEL_MODE_MONO,
            1000,
            2000,
            3000,
            4000,
        )

    private val SELECTABLE_CAPABILITY1_B =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_SBC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO or BluetoothCodecConfig.CHANNEL_MODE_MONO,
            1000,
            2000,
            3000,
            4000,
        )

    private val SELECTABLE_CAPABILITY1_C =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_SBC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO,
            1000,
            2000,
            3000,
            4000,
        )

    private val SELECTABLE_CAPABILITY2_A =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_AAC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO or BluetoothCodecConfig.CHANNEL_MODE_MONO,
            1000,
            2000,
            3000,
            4000,
        )

    private val SELECTABLE_CAPABILITY2_B =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_AAC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO or BluetoothCodecConfig.CHANNEL_MODE_MONO,
            1000,
            2000,
            3000,
            4000,
        )

    private val SELECTABLE_CAPABILITY2_C =
        buildBluetoothCodecConfig(
            SOURCE_CODEC_TYPE_AAC,
            BluetoothCodecConfig.CODEC_PRIORITY_DEFAULT,
            BluetoothCodecConfig.SAMPLE_RATE_44100,
            BluetoothCodecConfig.BITS_PER_SAMPLE_16,
            BluetoothCodecConfig.CHANNEL_MODE_STEREO,
            1000,
            2000,
            3000,
            4000,
        )

    private val LOCAL_CAPABILITY_A = listOf(LOCAL_CAPABILITY1_A, LOCAL_CAPABILITY2_A)
    private val LOCAL_CAPABILITY_B = listOf(LOCAL_CAPABILITY1_B, LOCAL_CAPABILITY2_B)
    private val LOCAL_CAPABILITY_C = listOf(LOCAL_CAPABILITY1_C, LOCAL_CAPABILITY2_C)

    private val SELECTABLE_CAPABILITY_A = listOf(SELECTABLE_CAPABILITY1_A, SELECTABLE_CAPABILITY2_A)
    private val SELECTABLE_CAPABILITY_B = listOf(SELECTABLE_CAPABILITY1_B, SELECTABLE_CAPABILITY2_B)
    private val SELECTABLE_CAPABILITY_C = listOf(SELECTABLE_CAPABILITY1_C, SELECTABLE_CAPABILITY2_C)

    private val BCS_A =
        BluetoothCodecStatus.Builder()
            .setCodecConfig(CONFIG_A)
            .setCodecsLocalCapabilities(LOCAL_CAPABILITY_A)
            .setCodecsSelectableCapabilities(SELECTABLE_CAPABILITY_A)
            .build()

    private val BCS_B =
        BluetoothCodecStatus.Builder()
            .setCodecConfig(CONFIG_B)
            .setCodecsLocalCapabilities(LOCAL_CAPABILITY_B)
            .setCodecsSelectableCapabilities(SELECTABLE_CAPABILITY_B)
            .build()

    private val BCS_C =
        BluetoothCodecStatus.Builder()
            .setCodecConfig(CONFIG_C)
            .setCodecsLocalCapabilities(LOCAL_CAPABILITY_C)
            .setCodecsSelectableCapabilities(SELECTABLE_CAPABILITY_C)
            .build()

    @Test
    fun bluetoothCodecStatusBuilder() {
        val builderConfig =
            BluetoothCodecStatus.Builder()
                .setCodecConfig(CONFIG_A)
                .setCodecsLocalCapabilities(LOCAL_CAPABILITY_B)
                .setCodecsSelectableCapabilities(SELECTABLE_CAPABILITY_C)
                .build()

        assertThat(builderConfig.codecConfig).isEqualTo(CONFIG_A)
        assertThat(builderConfig.codecsLocalCapabilities).isEqualTo(LOCAL_CAPABILITY_B)
        assertThat(builderConfig.codecsSelectableCapabilities).isEqualTo(SELECTABLE_CAPABILITY_C)
    }

    @Test
    fun bluetoothCodecConfigBuilder() {
        val builder =
            BluetoothCodecConfig.Builder()
                .setCodecType(CONFIG_A.codecType)
                .setCodecPriority(CONFIG_A.codecPriority)
                .setSampleRate(CONFIG_A.sampleRate)
                .setBitsPerSample(CONFIG_A.bitsPerSample)
                .setChannelMode(CONFIG_A.channelMode)
                .setCodecSpecific1(CONFIG_A.codecSpecific1)
                .setCodecSpecific2(CONFIG_A.codecSpecific2)
                .setCodecSpecific3(CONFIG_A.codecSpecific3)
                .setCodecSpecific4(CONFIG_A.codecSpecific4)
                .build()

        assertThat(builder).isEqualTo(CONFIG_A)
        assertThat(builder.isMandatoryCodec).isTrue()
    }

    @Test
    fun bluetoothCodecConfigExtendedBuilder() {
        // Test that setExtendedCodecType has the same effect as setCodecType
        val builder =
            BluetoothCodecConfig.Builder()
                .setExtendedCodecType(CONFIG_A.extendedCodecType)
                .setCodecPriority(CONFIG_A.codecPriority)
                .setSampleRate(CONFIG_A.sampleRate)
                .setBitsPerSample(CONFIG_A.bitsPerSample)
                .setChannelMode(CONFIG_A.channelMode)
                .setCodecSpecific1(CONFIG_A.codecSpecific1)
                .setCodecSpecific2(CONFIG_A.codecSpecific2)
                .setCodecSpecific3(CONFIG_A.codecSpecific3)
                .setCodecSpecific4(CONFIG_A.codecSpecific4)
                .build()

        assertThat(builder).isEqualTo(CONFIG_A)
        assertThat(builder.isMandatoryCodec).isTrue()
    }

    @Test
    fun getCodecConfig() {
        assertThat(BCS_A.codecConfig).isEqualTo(CONFIG_A)
        assertThat(BCS_A.codecConfig).isEqualTo(CONFIG_B)
        assertThat(BCS_A.codecConfig).isNotEqualTo(CONFIG_C)
    }

    @Test
    fun codecsCapabilities() {
        assertThat(BCS_A.codecsLocalCapabilities).isEqualTo(LOCAL_CAPABILITY_A)
        assertThat(BCS_A.codecsLocalCapabilities).isEqualTo(LOCAL_CAPABILITY_B)
        assertThat(BCS_A.codecsLocalCapabilities).isNotEqualTo(LOCAL_CAPABILITY_C)

        assertThat(BCS_A.codecsSelectableCapabilities).isEqualTo(SELECTABLE_CAPABILITY_A)
        assertThat(BCS_A.codecsSelectableCapabilities).isEqualTo(SELECTABLE_CAPABILITY_B)
        assertThat(BCS_A.codecsSelectableCapabilities).isNotEqualTo(SELECTABLE_CAPABILITY_C)
    }

    @Test
    fun isCodecConfigSelectable() {
        assertThat(BCS_A.isCodecConfigSelectable(null)).isFalse()
        assertThat(BCS_A.isCodecConfigSelectable(SELECTABLE_CAPABILITY1_C)).isTrue()
        assertThat(BCS_A.isCodecConfigSelectable(SELECTABLE_CAPABILITY2_C)).isTrue()

        // Not selectable due to multiple channel modes
        assertThat(BCS_A.isCodecConfigSelectable(SELECTABLE_CAPABILITY1_A)).isFalse()
        assertThat(BCS_A.isCodecConfigSelectable(SELECTABLE_CAPABILITY1_B)).isFalse()
        assertThat(BCS_A.isCodecConfigSelectable(SELECTABLE_CAPABILITY2_A)).isFalse()
        assertThat(BCS_A.isCodecConfigSelectable(SELECTABLE_CAPABILITY2_B)).isFalse()
    }

    @Test
    fun codecType_createFromType() {
        val c = BluetoothCodecType.createFromType(SOURCE_CODEC_TYPE_AAC)
        assertThat(c).isNotNull()

        assertThat(BluetoothCodecType.createFromType(SOURCE_CODEC_TYPE_INVALID)).isNull()
    }

    @Test
    fun codecType_getCodecId() {
        val c = BluetoothCodecType.createFromType(SOURCE_CODEC_TYPE_AAC)
        assertThat(c).isNotNull()
        assertThat(c!!.codecId).isEqualTo(CODEC_ID_AAC)
    }

    @Test
    fun codecType_getCodecName() {
        val c = BluetoothCodecType.createFromType(SOURCE_CODEC_TYPE_AAC)
        assertThat(c).isNotNull()
        assertThat(c!!.codecName).isEqualTo("AAC")
    }

    @Test
    fun codecType_isMandatoryCodec() {
        val cA = BluetoothCodecType.createFromType(SOURCE_CODEC_TYPE_AAC)
        assertThat(cA).isNotNull()
        val cB = BluetoothCodecType.createFromType(SOURCE_CODEC_TYPE_SBC)
        assertThat(cB).isNotNull()
        assertThat(cA!!.isMandatoryCodec).isFalse()
        assertThat(cB!!.isMandatoryCodec).isTrue()
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_A2DP_CREATE_CODEC_TYPE_FROM_ID_API)
    fun codecType_createFromId() {
        val codecIds =
            longArrayOf(CODEC_ID_AAC, CODEC_ID_SBC, CODEC_ID_APTX, CODEC_ID_APTX_HD, CODEC_ID_OPUS)
        for (codecId in codecIds) {
            val codec = BluetoothCodecType.createFromId(codecId)
            assertThat(codec).isNotNull()
            assertThat(codec!!.codecId).isEqualTo(codecId)
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_A2DP_CREATE_CODEC_TYPE_FROM_ID_API, Flags.FLAG_A2DP_LDAC_API)
    fun codecType_createFromId_Ldac() {
        val cLDAC = BluetoothCodecType.createFromId(CODEC_ID_SONY_LDAC)
        assertThat(cLDAC).isNotNull()
        assertThat(cLDAC!!.codecId).isEqualTo(CODEC_ID_SONY_LDAC)
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_A2DP_LDAC_API)
    fun codecType_createFromType_Ldac() {
        val c = BluetoothCodecType.createFromType(SOURCE_CODEC_TYPE_LDAC)
        assertThat(c).isNotNull()
        assertThat(c!!.codecId).isEqualTo(CODEC_ID_SONY_LDAC)
    }

    private fun buildBluetoothCodecConfig(
        sourceCodecType: Int,
        codecPriority: Int,
        sampleRate: Int,
        bitsPerSample: Int,
        channelMode: Int,
        codecSpecific1: Long,
        codecSpecific2: Long,
        codecSpecific3: Long,
        codecSpecific4: Long,
    ) =
        BluetoothCodecConfig.Builder()
            .setCodecType(sourceCodecType)
            .setCodecPriority(codecPriority)
            .setSampleRate(sampleRate)
            .setBitsPerSample(bitsPerSample)
            .setChannelMode(channelMode)
            .setCodecSpecific1(codecSpecific1)
            .setCodecSpecific2(codecSpecific2)
            .setCodecSpecific3(codecSpecific3)
            .setCodecSpecific4(codecSpecific4)
            .build()
}
