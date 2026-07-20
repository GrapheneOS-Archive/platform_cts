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

import com.android.compatibility.common.util.UserSettings
import com.android.interactive.Step
import java.util.Optional

/**
 * Automatically enables the secure setting for Agent Task feature
 */
class EnableSettingStep : Step<Unit>() {
    private var done = false
    override fun getValue(): Optional<Unit> {
        return if (done) Optional.of(Unit) else Optional.empty()
    }

    override fun interact() {
        show("Setting value to true")
        UserSettings().syncSet("status_bar_agent_icon_enabled", "1")
        done = true
    }
}
