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

package android.app.appfunctions.testutils

import androidx.test.platform.app.InstrumentationRegistry
import com.android.compatibility.common.util.SystemUtil
import android.permission.flags.Flags
import com.google.common.truth.Truth.assertThat
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * A [TestRule] that temporarily sets the test package as an allowed caller for AppFunctions
 * if the allowlist V2 changes are enabled.
 */
class SetTemporaryCallerRule : TestRule {
    override fun apply(base: Statement, description: Description): Statement {
        return object : Statement() {
            override fun evaluate() {
                if (Flags.allowlistV2ChangesEnabled()) {
                    val context = InstrumentationRegistry.getInstrumentation().targetContext
                    val packageName = context.packageName
                    val setOutput =
                        SystemUtil.runShellCommand("cmd app_function set-temporary-caller $packageName")
                    assertThat(setOutput).contains("Set temporary caller to: $packageName")
                    try {
                        base.evaluate()
                    } finally {
                        val clearOutput =
                            SystemUtil.runShellCommand("cmd app_function clear-temporary-caller")
                        assertThat(clearOutput).contains("Cleared temporary caller")
                    }
                } else {
                    base.evaluate()
                }
            }
        }
    }
}
