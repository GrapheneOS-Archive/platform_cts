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
package com.android.bedstead.settings.appfunctions

import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.google.common.truth.Truth.assertThat
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
class AppFunctionsRepositoryTest {

    @Test
    fun useRepositoryToRestoreOriginalValue_originalValueIsRestored() {
        val repository = deviceState.getAppFunctionsRepository()
        val exampleDeviceStateItem = repository.allPerScreenDeviceStates(
            arrayOf("getNotificationsDeviceState")
        ).flatMap {
            it.deviceStateItems
        }.first {
            it.metadata?.writable == true
        }

        val response = repository.setDeviceStateItem(
            exampleDeviceStateItem,
            exampleDeviceStateItem.metadata!!.arbitraryValue(exampleDeviceStateItem.value!!)
        )

        assertThat(response.isSuccessful).isTrue()
        assertThat(
            repository.getDeviceStateItem(exampleDeviceStateItem.key).value
        ).isNotEqualTo(exampleDeviceStateItem.value)

        repository.restoreOriginalValues()

        assertThat(
            repository.getDeviceStateItem(exampleDeviceStateItem.key).value
        ).isEqualTo(exampleDeviceStateItem.value)
    }

    @Test
    fun dumpMetadata() {
        val repository = deviceState.getAppFunctionsRepository()
        val metadataList = repository.getDeviceStateMetadata()
        for (screenMetadata in metadataList) {
            for (itemMetadata in screenMetadata.deviceStateItemsMetadata) {
                android.util.Log.i("JETS_DUMP", "ITEM: ${itemMetadata.key}, POSS_VALS: ${itemMetadata.possibleValues}")
            }
        }
    }

    companion object {
        @JvmField
        @ClassRule
        @Rule
        val deviceState = DeviceState()
    }
}
