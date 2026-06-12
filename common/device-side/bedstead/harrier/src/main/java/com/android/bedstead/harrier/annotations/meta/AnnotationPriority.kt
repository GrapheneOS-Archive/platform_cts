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
package com.android.bedstead.harrier.annotations.meta

/**
 * Priority sets the order that annotations will be resolved.
 *
 * Annotations with a lower priority will be resolved before annotations with a higher
 * priority.
 *
 * If there is an order requirement between annotations, ensure that the priority of the
 * annotation which must be resolved first is lower than the one which must be resolved later.
 *
 * Priority can be set to an [AnnotationPriority] constant, or to any [Int].
 */
annotation class AnnotationPriority(
    /**
     * The priority value. See [AnnotationPriority].
     */
    val value: Int
) {
    companion object {
        // Use to ensure that an annotation is the first to run.
        const val FIRST: Int = 0

        // To run early in the order
        const val EARLY: Int = 5000

        // To run around the middle of the order
        const val MIDDLE: Int = 10000

        // To run late in the order
        const val LATE: Int = 15000

        // To be used when it does not matter when the annotation is run.
        const val PRECEDENCE_NOT_IMPORTANT: Int = 20000

        // Use to ensure that an annotation is the last to run.
        const val LAST: Int = Int.MAX_VALUE

        const val REQUIRE_RUN_ON_PRECEDENCE: Int = EARLY - 1

        //region frequently re-used priorities (that could belong to other modules)
        const val ENSURE_HAS_USER_RESTRICTION_PRIORITY: Int = LATE
        const val DO_PO_PRIORITY: Int = MIDDLE

        // Should run after setting DO/PO
        const val ENSURE_HAS_DELEGATE_PRIORITY: Int = DO_PO_PRIORITY + 1
        const val ENSURE_HAS_SPECIFIED_USER_PRIORITY: Int = REQUIRE_RUN_ON_PRECEDENCE - 1
        //endregion
    }
}
