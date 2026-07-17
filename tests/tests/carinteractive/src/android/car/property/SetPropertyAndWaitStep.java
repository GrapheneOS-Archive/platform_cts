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

import com.android.interactive.Step;
import com.android.interactive.steps.ActAndWaitStep;

import java.util.function.Supplier;

/**
 * Base step that instructs the operator to modify a property and waits for the corresponding
 * property update event.
 */
public abstract class SetPropertyAndWaitStep extends ActAndWaitStep {

    private record StepArgs(String instruction, Supplier<Boolean> condition) {}

    private static StepArgs sArgs = null;

    /**
     * Base method called by subclasses to queue arguments and trigger execution.
     *
     * @param stepClass The concrete step class for Bedstead to instantiate.
     * @param instruction The UI text to display.
     * @param condition The auto-advance polling condition.
     */
    protected static void execute(
            Class<? extends SetPropertyAndWaitStep> stepClass,
            String instruction,
            Supplier<Boolean> condition)
            throws Exception {
        sArgs = new StepArgs(instruction, condition);
        try {
            Step.execute(stepClass);
        } finally {
            sArgs = null;
        }
    }

    protected SetPropertyAndWaitStep() {
        this(getArgsIfSet());
    }

    private static StepArgs getArgsIfSet() {
        StepArgs args = sArgs;
        sArgs = null;
        if (args == null) {
            throw new IllegalStateException(
                    "Step must be executed via execute(). Do not instantiate directly.");
        }
        return args;
    }

    private SetPropertyAndWaitStep(StepArgs args) {
        super(args.instruction(), args.condition());
    }
}
