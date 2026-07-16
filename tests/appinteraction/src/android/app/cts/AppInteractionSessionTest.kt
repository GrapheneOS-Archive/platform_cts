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
import com.google.common.truth.Truth.assertThat
import kotlin.test.assertFailsWith
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(BedsteadJUnit4::class)
@RequireFlagsEnabled(FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppInteractionSessionTest {

    @Test
    fun buildCreateParams_missingOnStartIntentSenderCallback_throwsException() {
        val builder = AppInteractionSession.CreateParams.Builder()

        val exception = assertFailsWith<IllegalStateException> { builder.build() }
    }

    @Test
    fun buildCreateParams_missingTargetPackages_throwsException() {
        val builder =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback({ it.run() }, {})

        val exception = assertFailsWith<IllegalStateException> { builder.build() }
    }

    @Test
    fun buildCreateParams_emptyTargetPackages_throwsException() {
        val builder =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback({ it.run() }, {})
                .setTargetPackages(emptyList())

        val exception = assertFailsWith<IllegalStateException> { builder.build() }
    }

    @Test
    fun buildCreateParams_withExtras_setsExtras() {
        val createParams =
            AppInteractionSession.CreateParams.Builder()
                .setOnStartIntentSenderCallback({ it.run() }, {})
                .setTargetPackages(listOf("com.example.test"))
                .setExtras(Bundle().apply { putString("test_key", "test_value") })
                .build()

        assertThat(createParams.extras.getString("test_key")).isEqualTo("test_value")
    }
}
