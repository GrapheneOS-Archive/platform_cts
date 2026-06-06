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
import android.bluetooth.BluetoothLeAudioCodecStatus
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.CddTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BluetoothLeAudioCodecStatusTest {

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().context
        Assume.assumeTrue(context.isBleSupported())
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getInputCodecConfig() {
        assertThat(LE_CODEC_STATUS.inputCodecConfig).isEqualTo(LC3_16KHZ_CONFIG)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getOutputCodecConfig() {
        assertThat(LE_CODEC_STATUS.outputCodecConfig).isEqualTo(LC3_48KHZ_CONFIG)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getInputCodecLocalCapabilities() {
        assertThat(LE_CODEC_STATUS.inputCodecLocalCapabilities).isEqualTo(INPUT_CAPABILITIES_CONFIG)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getOutputCodecLocalCapabilities() {
        assertThat(LE_CODEC_STATUS.outputCodecLocalCapabilities)
            .isEqualTo(OUTPUT_CAPABILITIES_CONFIG)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getInputCodecSelectableCapabilities() {
        assertThat(LE_CODEC_STATUS.inputCodecSelectableCapabilities)
            .isEqualTo(INPUT_SELECTABLE_CONFIG)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun getOutputCodecSelectableCapabilities() {
        assertThat(LE_CODEC_STATUS.outputCodecSelectableCapabilities)
            .isEqualTo(OUTPUT_SELECTABLE_CONFIG)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isInputCodecConfigSelectable() {
        assertThat(LE_CODEC_STATUS.isInputCodecConfigSelectable(LC3_16KHZ_CONFIG)).isTrue()
        assertThat(LE_CODEC_STATUS.isInputCodecConfigSelectable(LC3_48KHZ_CONFIG)).isFalse()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun isOutputCodecConfigSelectable() {
        assertThat(LE_CODEC_STATUS.isOutputCodecConfigSelectable(LC3_16KHZ_CONFIG)).isTrue()
        assertThat(LE_CODEC_STATUS.isOutputCodecConfigSelectable(LC3_48KHZ_CONFIG)).isTrue()
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun describeContents() {
        assertThat(LE_CODEC_STATUS.describeContents()).isEqualTo(0)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun readWriteParcel() {
        val parcel = Parcel.obtain()
        LE_CODEC_STATUS.writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val codecStatusFromParcel = BluetoothLeAudioCodecStatus.CREATOR.createFromParcel(parcel)
        assertThat(codecStatusFromParcel.inputCodecConfig).isEqualTo(LC3_16KHZ_CONFIG)
        assertThat(codecStatusFromParcel.outputCodecConfig).isEqualTo(LC3_48KHZ_CONFIG)
        assertThat(codecStatusFromParcel.inputCodecLocalCapabilities)
            .isEqualTo(INPUT_CAPABILITIES_CONFIG)
        assertThat(codecStatusFromParcel.outputCodecLocalCapabilities)
            .isEqualTo(OUTPUT_CAPABILITIES_CONFIG)
        assertThat(codecStatusFromParcel.inputCodecSelectableCapabilities)
            .isEqualTo(INPUT_SELECTABLE_CONFIG)
        assertThat(codecStatusFromParcel.outputCodecSelectableCapabilities)
            .isEqualTo(OUTPUT_SELECTABLE_CONFIG)
        parcel.recycle()
    }

    companion object {
        private val LC3_16KHZ_CONFIG =
            BluetoothLeAudioCodecConfig.Builder()
                .setCodecType(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)
                .setSampleRate(BluetoothLeAudioCodecConfig.SAMPLE_RATE_16000)
                .build()
        private val LC3_48KHZ_CONFIG =
            BluetoothLeAudioCodecConfig.Builder()
                .setCodecType(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)
                .setSampleRate(BluetoothLeAudioCodecConfig.SAMPLE_RATE_48000)
                .build()
        private val LC3_48KHZ_16KHZ_CONFIG =
            BluetoothLeAudioCodecConfig.Builder()
                .setCodecType(BluetoothLeAudioCodecConfig.SOURCE_CODEC_TYPE_LC3)
                .setSampleRate(
                    BluetoothLeAudioCodecConfig.SAMPLE_RATE_48000 or
                        BluetoothLeAudioCodecConfig.SAMPLE_RATE_16000
                )
                .build()
        private val INPUT_CAPABILITIES_CONFIG = listOf(LC3_48KHZ_16KHZ_CONFIG)
        private val OUTPUT_CAPABILITIES_CONFIG = listOf(LC3_48KHZ_16KHZ_CONFIG)
        private val INPUT_SELECTABLE_CONFIG = listOf(LC3_16KHZ_CONFIG)
        private val OUTPUT_SELECTABLE_CONFIG = listOf(LC3_48KHZ_16KHZ_CONFIG)
        private val LE_CODEC_STATUS =
            BluetoothLeAudioCodecStatus(
                LC3_16KHZ_CONFIG,
                LC3_48KHZ_CONFIG,
                INPUT_CAPABILITIES_CONFIG,
                OUTPUT_CAPABILITIES_CONFIG,
                INPUT_SELECTABLE_CONFIG,
                OUTPUT_SELECTABLE_CONFIG,
            )
    }
}
