/*
 * Copyright 2026 The Android Open Source Project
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

import com.android.bedstead.nene.TestApis;
import com.android.interactive.steps.ActAndWaitStep;

/** Step for driving for five seconds, displayed at the bottom of the screen. */
public class DriveForDurationStepSwapped extends ActAndWaitStep {
    public DriveForDurationStepSwapped() {
        super("Please drive for at least 5 seconds.", BaseDrivingTest::hasMovedForDuration);
    }

    @Override
    public void interact() {
        super.interact();
        TestApis.context()
                .instrumentationContext()
                .getMainExecutor()
                .execute(
                        () -> {
                            swap();
                        });
    }
}
