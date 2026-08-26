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

import android.content.Context
import android.permission.flags.Flags
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.compatibility.common.util.SystemUtil.runShellCommand
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@RequiresFlagsEnabled(Flags.FLAG_APP_INTERACTION_ACCESS_CONTROL_ENABLED)
class AppInteractionDumpsysTest {
    @get:Rule val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Test
    fun testDumpsys_withShellCommand_succeeds() {
        val output = runShellCommand("dumpsys ${Context.APP_INTERACTION_SERVICE}")
        assertThat(output).doesNotContain("Permission Denial")
    }

    @Test
    fun testDumpsys_withAppIdentity_fails() {
        val dumpsysFailed =
            try {
                val process =
                    Runtime.getRuntime().exec("dumpsys ${Context.APP_INTERACTION_SERVICE}")
                val exitCode = process.waitFor()
                val output =
                    process.inputStream.bufferedReader().readText() +
                        process.errorStream.bufferedReader().readText()
                exitCode != 0 || output.contains("Permission Denial")
            } catch (e: IOException) {
                true
            }
        assertThat(dumpsysFailed).isTrue()
    }
}
