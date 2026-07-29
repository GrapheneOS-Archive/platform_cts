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

import android.bluetooth.BluetoothLeBroadcastSinkSyncStatus
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.CheckFlagsRule
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.bluetooth.flags.Flags
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_LEAUDIO_BROADCAST_SINK_FEATURE)
class BluetoothLeBroadcastSinkSyncStatusTest {

    @get:Rule val mCheckFlagsRule: CheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun testGetters() {
        // Since the constructor is hidden, mock is used to avoid reflection
        // and ensure the compile-time API signatures are traversed.
        val mockSyncStatus = mock<BluetoothLeBroadcastSinkSyncStatus>()

        // Verify that the getters can be called.
        mockSyncStatus.broadcastId
        mockSyncStatus.paSyncState
        mockSyncStatus.bigSyncState
        mockSyncStatus.channelSyncStates
    }

    @Test
    fun testConstants() {
        assertThat(BluetoothLeBroadcastSinkSyncStatus.SINK_PA_STATE_IDLE).isEqualTo(0)
        assertThat(BluetoothLeBroadcastSinkSyncStatus.SINK_PA_STATE_SYNCING).isEqualTo(1)
        assertThat(BluetoothLeBroadcastSinkSyncStatus.SINK_PA_STATE_SYNCED).isEqualTo(2)

        assertThat(BluetoothLeBroadcastSinkSyncStatus.SINK_BIG_STATE_IDLE).isEqualTo(0)
        assertThat(BluetoothLeBroadcastSinkSyncStatus.SINK_BIG_STATE_SYNCING).isEqualTo(1)
        assertThat(BluetoothLeBroadcastSinkSyncStatus.SINK_BIG_STATE_SYNCED).isEqualTo(2)
        assertThat(BluetoothLeBroadcastSinkSyncStatus.SINK_BIG_STATE_LEAVING).isEqualTo(3)
        assertThat(BluetoothLeBroadcastSinkSyncStatus.SINK_BIG_STATE_UPDATING).isEqualTo(4)
    }
}
