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
package com.android.interactive.steps.agenticon.eventicons

import com.android.interactive.steps.YesNoStep

/**
 * [Step] to verify a whisper full of icons and text.
 */
class VerifyAllIconsAndTextStep : YesNoStep(
    """
        Did you see an event with text 'Test' and the following icons:
          * A white play icon before the text
          * A red target icon after the text
          * A yellow star icon after the red target
          * A blue star icon after the yellow star
        """.trimIndent()
)
