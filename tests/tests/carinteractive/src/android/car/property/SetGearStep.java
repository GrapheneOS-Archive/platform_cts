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

package android.car.property;

import android.car.VehicleGear;

import com.android.interactive.annotations.NotFullyAutomated;

import java.util.function.Supplier;

/** Step to instruct operator to set the gear selection and wait for property update. */
@NotFullyAutomated(reason = "Requires operator to manually change gear selector")
public class SetGearStep extends SetPropertyAndWaitStep {

    /** Execute the step to wait for the gear selection change. */
    public static void execute(int targetGear, Supplier<Boolean> condition) throws Exception {
        String instruction = "Move the gear selector to " + VehicleGear.toString(targetGear);
        SetPropertyAndWaitStep.execute(SetGearStep.class, instruction, condition);
    }
}
