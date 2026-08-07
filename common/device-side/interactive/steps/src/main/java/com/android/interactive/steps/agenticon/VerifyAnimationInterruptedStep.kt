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

import com.android.interactive.steps.YesNoStep

/** [Step] to verify that an animated agent icon is interrupted immediately by a new state with shouldInterruptPreviousAnimation = true. */
class VerifyAnimationInterruptedStep : YesNoStep(
    "Did you see the first animated agent icon (spinning arrow) " +
            "get interrupted when the second icon appeared, " +
            "without waiting for the animation to complete?"
)
