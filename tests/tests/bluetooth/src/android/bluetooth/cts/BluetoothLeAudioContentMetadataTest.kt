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
import android.bluetooth.BluetoothLeAudioContentMetadata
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
class BluetoothLeAudioContentMetadataTest {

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
    fun createContentMetadataFromBuilder() {
        val contentMetadata =
            BluetoothLeAudioContentMetadata.Builder()
                .setProgramInfo(TEST_PROGRAM_INFO)
                .setLanguage(TEST_LANGUAGE)
                .build()
        assertThat(contentMetadata.programInfo).isEqualTo(TEST_PROGRAM_INFO)
        assertThat(contentMetadata.language).isEqualTo(TEST_LANGUAGE)
        assertThat(contentMetadata.rawMetadata).isEqualTo(TEST_METADATA_BYTES)

        // Verifies that the language string is stripped when generating the raw metadata
        val contentMetadataStrippedLanguage =
            BluetoothLeAudioContentMetadata.Builder()
                .setProgramInfo(TEST_PROGRAM_INFO)
                .setLanguage(TEST_LANGUAGE_WITH_WHITESPACE.lowercase().trim())
                .build()
        assertThat(contentMetadataStrippedLanguage.rawMetadata)
            .isEqualTo(contentMetadata.rawMetadata)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createContentMetadataFromCopy() {
        val contentMetadata =
            BluetoothLeAudioContentMetadata.Builder()
                .setProgramInfo(TEST_PROGRAM_INFO)
                .setLanguage(TEST_LANGUAGE)
                .build()
        val contentMetadataCopy = BluetoothLeAudioContentMetadata.Builder(contentMetadata).build()
        assertThat(contentMetadataCopy.programInfo).isEqualTo(TEST_PROGRAM_INFO)
        assertThat(contentMetadataCopy.language).isEqualTo(TEST_LANGUAGE)
        assertThat(contentMetadataCopy.rawMetadata).isEqualTo(TEST_METADATA_BYTES)
    }

    @CddTest(requirements = ["7.4.3/C-2-1"])
    @Test
    fun createContentMetadataFromBytes() {
        val contentMetadata = BluetoothLeAudioContentMetadata.fromRawBytes(TEST_METADATA_BYTES)
        val metadataBytes = contentMetadata.rawMetadata
        assertThat(metadataBytes).isEqualTo(TEST_METADATA_BYTES)
        assertThat(contentMetadata.programInfo).isEqualTo(TEST_PROGRAM_INFO)
        assertThat(contentMetadata.language).isEqualTo(TEST_LANGUAGE)
    }

    companion object {
        // "Test" in UTF-8 is "54 65 73 74"
        private const val TEST_PROGRAM_INFO = "Test"

        // German language code in ISO 639-3
        // In byte it is ASCII, 0x64, 0x65, 0x75
        private const val TEST_LANGUAGE = "deu"

        // Same as TEST_LANGUAGE, but with whitespace before and after
        private const val TEST_LANGUAGE_WITH_WHITESPACE = "   deu     "

        // See Page 6 of Generic Audio assigned number specification
        private val TEST_METADATA_BYTES =
            byteArrayOf(
                // length is 0x05, type is 0x03, data is "Test" in UTF-8 "54 65 73 74" hex
                0x05,
                0x03,
                0x54,
                0x65,
                0x73,
                0x74,
                // length is 0x04, type is 0x04, data is "deu" in ASCII "64 65 75" hex
                0x04,
                0x04,
                0x64,
                0x65,
                0x75,
            )
    }
}
