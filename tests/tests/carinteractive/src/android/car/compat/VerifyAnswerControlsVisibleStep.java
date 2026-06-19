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

package android.car.compat;

import com.android.bedstead.nene.TestApis;
import com.android.interactive.Step;
import com.android.interactive.annotations.NotFullyAutomated;

@NotFullyAutomated(reason = "Manual notification UI verification required")
public class VerifyAnswerControlsVisibleStep extends Step<Boolean> {

    @Override
    public void interact() {
        show(
                "Are alternative dialer controls for answering visible on the screen? "
                        + "Controls should display the caller name (Caller), the number (1234567), "
                        + "as well as include a way to answer or decline the call. "
                        + "You may dismiss/hide the call HUN if needed.");
        addButton("Yes", () -> pass(true));
        addButton("No", () -> pass(false));
        addSwapButton();

        TestApis.context()
                .instrumentationContext()
                .getMainExecutor()
                .execute(
                        () -> {
                            swap();
                        });
    }
}
