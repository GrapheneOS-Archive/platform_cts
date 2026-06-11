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
package com.android.bedstead.multiuser.annotations

import com.android.bedstead.harrier.annotations.meta.AnnotationPriority.Companion.EARLY
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import com.android.bedstead.harrier.annotations.meta.UsesAnnotationExecutor

/**
 * Mark that a test method should only be run on devices which are able to run at least [value]
 * users at the same time
 */
@UsesAnnotationExecutor(UsesAnnotationExecutor.MULTI_USER)
@AnnotationPriority(EARLY)
annotation class RequireMaxRunningUsersAtLeast(

    /**
     * The minimum number of users that can be running at a time in the system
     * corresponding to the "config_multiuserMaxRunningUsers" value
     */
    val value: Int
)
