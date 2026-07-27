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

import com.android.interactive.Step
import com.android.interactive.steps.YesNoStep

/** [Step] to verify that a box surrounds the agent event UI in the status bar once the event is clicked. */
class VerifyBoxSurroundsEventAfterClickStep : YesNoStep(
    "Do you see the event text 'Tap to open' in the status bar space? If so, " +
            "please tap it quickly. After tap, did a new activity open, " +
            "showing a red box around the event area?"
)
