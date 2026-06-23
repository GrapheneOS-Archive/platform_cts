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

package com.android.compatibility.common.util;

import android.os.Bundle;

import androidx.annotation.VisibleForTesting;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.runner.Description;
import org.junit.runner.notification.Failure;
import org.junit.runner.notification.RunListener;

/**
 * A device-side listener that collects the WarningForApproval annotation from failed tests and
 * reports it as an instrumentation status, so that it can be collected by
 * InstrumentationResultParser as a metric `WarningForApproval: category`.
 */
public class WarningAnnotationDeviceListener extends RunListener {

    @VisibleForTesting static final String WARNING_METRIC_KEY = "WarningForApproval";

    @Override
    public void testFailure(Failure failure) throws Exception {
        Description description = failure.getDescription();
        WarningForApproval warningAnnotation = description.getAnnotation(WarningForApproval.class);
        if (warningAnnotation == null && description.getTestClass() != null) {
            warningAnnotation = description.getTestClass().getAnnotation(WarningForApproval.class);
        }
        if (warningAnnotation != null) {
            Bundle bundle = new Bundle();
            bundle.putString(WARNING_METRIC_KEY, warningAnnotation.category());
            // Send the annotation as a progress status update (code 2 = INST_STATUS_IN_PROGRESS)
            sendStatus(2, bundle);
        }
        super.testFailure(failure);
    }

    @VisibleForTesting
    void sendStatus(int status, Bundle bundle) {
        InstrumentationRegistry.getInstrumentation().sendStatus(status, bundle);
    }
}
