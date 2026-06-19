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

package android.car.common;

import com.android.interactive.annotations.NotFullyAutomated;
import com.android.interactive.steps.YesNoStep;

/** Step to ask user to navigate to the Home screen. */
@NotFullyAutomated(reason = "Requires user to navigate home")
public class NavigateHomeStep extends YesNoStep {
    public NavigateHomeStep() {
        super("Navigate to the Home screen. Did you navigate to the Home screen?");
    }
}
