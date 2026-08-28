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

package android.app.appfunctions.testutils

import com.android.extensions.safetyevaluator.SafetyEvaluatorScope
import com.android.extensions.safetyevaluator.SafetyEvaluatorService

/**
 * A dummy SafetyEvaluatorService intended to remain disabled in manifests or at runtime
 * for testing fail-open behavior when the configured service cannot be bound.
 */
class DisabledSafetyEvaluatorService : SafetyEvaluatorService() {
    override fun onOpenScope(): SafetyEvaluatorScope {
        throw UnsupportedOperationException("Service is disabled")
    }
}
