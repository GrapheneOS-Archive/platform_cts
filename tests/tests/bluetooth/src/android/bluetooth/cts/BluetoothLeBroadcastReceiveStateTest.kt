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
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothLeAudioContentMetadata
import android.bluetooth.BluetoothLeBroadcastReceiveState
import android.bluetooth.BluetoothStatusCodes.FEATURE_SUPPORTED
import android.bluetooth.test_utils.BlockingBluetoothAdapter
import android.bluetooth.test_utils.TestUtil
import android.bluetooth.test_utils.TestUtil.isBleSupported
import android.os.Build
import android.os.Parcel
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
class BluetoothLeBroadcastReceiveStateTest {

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
    fun createBroadcastReceiveState() {
        val bisSyncState = 1L
        val contentMetadata = listOf<BluetoothLeAudioContentMetadata?>(null)
        val testDevice = adapter.getRemoteLeDevice(TEST_MAC_ADDRESS, TEST_SOURCE_ADDRESS_TYPE)
        val state =
            createBroadcastReceiveStateForTest(
                TEST_SOURCE_ID,
                TEST_SOURCE_ADDRESS_TYPE,
                testDevice,
                TEST_ADVERTISER_SID,
                TEST_BROADCAST_ID,
                TEST_PA_SYNC_STATE,
                TEST_BIG_ENCRYPTION_STATE,
                null /* badCode */,
                TEST_NUM_SUBGROUPS,
                listOf(bisSyncState),
                contentMetadata,
            )
        assertThat(state.sourceId).isEqualTo(TEST_SOURCE_ID)
        assertThat(state.sourceAddressType).isEqualTo(TEST_SOURCE_ADDRESS_TYPE)
        assertThat(state.sourceDevice).isEqualTo(testDevice)
        assertThat(state.sourceAdvertisingSid).isEqualTo(TEST_ADVERTISER_SID)
        assertThat(state.broadcastId).isEqualTo(TEST_BROADCAST_ID)
        assertThat(state.paSyncState).isEqualTo(TEST_PA_SYNC_STATE)
        assertThat(state.bigEncryptionState).isEqualTo(TEST_BIG_ENCRYPTION_STATE)
        assertThat(state.badCode).isNull()
        assertThat(state.numSubgroups).isEqualTo(TEST_NUM_SUBGROUPS)
        assertThat(state.bisSyncState).containsExactly(bisSyncState)
        assertThat(state.subgroupMetadata).containsExactlyElementsIn(contentMetadata)
    }

    companion object {
        private const val TEST_SOURCE_ID = 42
        private const val TEST_SOURCE_ADDRESS_TYPE = BluetoothDevice.ADDRESS_TYPE_RANDOM
        private const val TEST_MAC_ADDRESS = "00:11:22:33:44:55"
        private const val TEST_ADVERTISER_SID = 1234
        private const val TEST_BROADCAST_ID = 45
        private const val TEST_PA_SYNC_STATE =
            BluetoothLeBroadcastReceiveState.PA_SYNC_STATE_SYNCHRONIZED
        private const val TEST_BIG_ENCRYPTION_STATE =
            BluetoothLeBroadcastReceiveState.BIG_ENCRYPTION_STATE_NOT_ENCRYPTED
        private const val TEST_NUM_SUBGROUPS = 1

        internal fun createBroadcastReceiveStateForTest(
            sourceId: Int,
            sourceAddressType: Int,
            sourceDevice: BluetoothDevice?,
            sourceAdvertisingSid: Int,
            broadcastId: Int,
            paSyncState: Int,
            bigEncryptionState: Int,
            badCode: ByteArray?,
            numSubgroups: Int,
            bisSyncState: List<Long>,
            subgroupMetadata: List<BluetoothLeAudioContentMetadata?>,
        ): BluetoothLeBroadcastReceiveState {
            val out = Parcel.obtain()
            out.writeInt(sourceId)
            out.writeInt(sourceAddressType)
            out.writeTypedObject(sourceDevice, 0)
            out.writeInt(sourceAdvertisingSid)
            out.writeInt(broadcastId)
            out.writeInt(paSyncState)
            out.writeInt(bigEncryptionState)
            out.writeByteArray(badCode)
            out.writeInt(numSubgroups)
            out.writeList(bisSyncState)
            out.writeTypedList(subgroupMetadata)
            out.setDataPosition(0) // reset position of parcel before passing to constructor
            return BluetoothLeBroadcastReceiveState.CREATOR.createFromParcel(out)
        }
    }
}
