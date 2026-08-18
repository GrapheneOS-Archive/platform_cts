/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.bedstead.multiuser.annotations;

import static com.android.bedstead.multiuser.annotations.EnsureHasPrivateProfile.ENSURE_HAS_PRIVATE_PROFILE_PRECEDENCE;

import com.android.bedstead.harrier.annotations.FailureMode;
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority;
import com.android.bedstead.harrier.annotations.meta.UsesAnnotationExecutor;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;


/**
 * Mark that a test method should run only if private space is supported on the device.
 *
 * <p>Your test configuration may be configured so that this test is only run on a user which
 * supports private space. The annotation uses {@code com.android.bedstead.nene.users.Users#canAddPrivateProfile()}
 * to check if private space is supported.
 */
@Target({ElementType.METHOD, ElementType.ANNOTATION_TYPE, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@AnnotationPriority(ENSURE_HAS_PRIVATE_PROFILE_PRECEDENCE - 1)
@UsesAnnotationExecutor(UsesAnnotationExecutor.MULTI_USER)
public @interface RequirePrivateSpaceSupported {
    FailureMode failureMode() default FailureMode.SKIP;
}
