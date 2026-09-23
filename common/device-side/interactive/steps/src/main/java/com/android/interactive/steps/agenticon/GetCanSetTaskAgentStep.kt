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

package com.android.interactive.steps.agenticon

import android.app.Flags
import android.app.StatusBarManager
import com.android.bedstead.nene.TestApis
import com.android.interactive.Step
import java.util.Optional

/** [Step] to check if the app can currently set a task agent. */
class GetCanSetTaskAgentStep : Step<Boolean>() {
    override fun getValue(): Optional<Boolean> {
        if (!Flags.statusBarAgentIcon()) {
            return Optional.of(false)
        }
        val sbm: StatusBarManager = TestApis.context().instrumentationContext()
            .getSystemService(StatusBarManager::class.java) ?: return Optional.of(false)
        return Optional.of(sbm.canSetAgentTask())
    }

    override fun interact() {
        show("Checking if app can set task agent")
    }
}
