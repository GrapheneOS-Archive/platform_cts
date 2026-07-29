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

package android.app.cts

import android.app.AppInteractionSession
import android.os.Bundle
import android.permission.flags.Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED
import com.android.bedstead.flags.annotations.RequireFlagsEnabled
import com.android.bedstead.harrier.BedsteadJUnit4
import com.android.bedstead.harrier.DeviceState
import com.google.common.truth.Truth.assertThat
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppInteractionSessionUpdateParamsTest {

    @Test
    fun testUpdateParams_getAdditionalTargetPackages() {
        val additionalTargetPackages = listOf("com.example.app2")
        val updateParams = AppInteractionSession.UpdateParams.Builder()
            .setOnStartIntentSenderCallback({ it.run() }, {})
            .setAdditionalTargetPackages(additionalTargetPackages)
            .build()
        assertThat(updateParams.additionalTargetPackages).isEqualTo(additionalTargetPackages)
    }

    @Test
    fun testUpdateParams_getExtras() {
        val extras = Bundle().apply { putString("key", "value") }
        val updateParams = AppInteractionSession.UpdateParams.Builder()
            .setOnStartIntentSenderCallback({ it.run() }, {})
            .setExtras(extras)
            .build()
        assertThat(updateParams.extras.getString("key")).isEqualTo("value")
    }

    companion object {
        @JvmField @ClassRule @Rule val sDeviceState: DeviceState = DeviceState()
    }
}
