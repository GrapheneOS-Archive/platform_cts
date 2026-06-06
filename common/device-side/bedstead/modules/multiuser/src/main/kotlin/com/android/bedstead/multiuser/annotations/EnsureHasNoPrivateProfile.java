/*
 * Copyright (C) 2023 The Android Open Source Project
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

import static com.android.bedstead.harrier.UserType.INSTRUMENTED_USER;
import static com.android.bedstead.harrier.annotations.meta.AnnotationPriority.MIDDLE;

import com.android.bedstead.harrier.UserType;
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority;
import com.android.bedstead.harrier.annotations.meta.UsesAnnotationExecutor;
import com.android.bedstead.multiuser.annotations.meta.EnsureHasNoProfileAnnotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Mark that a test method should run on a user which has no private profile.
 *
 * <p>Your test configuration may be configured so that this test is only run on a user which has
 * no private profile. Otherwise, you can use {@code Devicestate} to ensure that the device enters
 * the correct state for the method.
 */
@Target({ElementType.METHOD, ElementType.ANNOTATION_TYPE, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@AnnotationPriority(MIDDLE)
@EnsureHasNoProfileAnnotation("android.os.usertype.profile.PRIVATE")
@UsesAnnotationExecutor(UsesAnnotationExecutor.MULTI_USER)
public @interface EnsureHasNoPrivateProfile {
    /** Which user type the private profile should not be attached to. */
    UserType forUser() default INSTRUMENTED_USER;
}
