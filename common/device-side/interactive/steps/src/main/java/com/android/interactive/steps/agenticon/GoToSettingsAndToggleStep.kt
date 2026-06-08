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

import com.android.interactive.steps.ActAndConfirmStep

/** [Step] asking the tester to go to settings and toggle the assistant agent. */
sealed class GoToSettingsAndToggleStep(enabled: Boolean) : ActAndConfirmStep(
    "Go to the settings page containing the toggle for the assistant agent and set it " +
            "to ${if (enabled) "enabled" else "disabled"}. Confirm once done."
)

/** [Step] asking the tester to disable the assistant agent in settings. */
class GoToSettingsAndToggleOffStep : GoToSettingsAndToggleStep(false)

/** [Step] asking the tester to enable the assistant agent in settings. */
class GoToSettingsAndToggleOnStep : GoToSettingsAndToggleStep(true)
