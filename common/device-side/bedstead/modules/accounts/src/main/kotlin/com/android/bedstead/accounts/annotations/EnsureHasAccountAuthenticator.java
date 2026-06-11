/*
 * Copyright (C) 2021 The Android Open Source Project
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

package com.android.bedstead.accounts.annotations;

import static com.android.bedstead.harrier.UserType.INSTRUMENTED_USER;
import static com.android.bedstead.harrier.annotations.meta.AnnotationPriority.LATE;

import com.android.bedstead.harrier.UserType;
import com.android.bedstead.harrier.annotations.meta.AnnotationPriority;
import com.android.bedstead.harrier.annotations.meta.UsesAnnotationExecutor;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Annotation to indicate that a test needs an account authenticator.
 */
@Target({ElementType.METHOD, ElementType.ANNOTATION_TYPE, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Repeatable(EnsureHasAccountAuthenticatorGroup.class)
@AnnotationPriority(EnsureHasAccountAuthenticator.ENSURE_HAS_ACCOUNT_AUTHENTICATOR_PRIORITY)
@UsesAnnotationExecutor(UsesAnnotationExecutor.ACCOUNTS)
public @interface EnsureHasAccountAuthenticator {

    int ENSURE_HAS_ACCOUNT_AUTHENTICATOR_PRIORITY = LATE;

    /** Which user type the account authenticator must be installed on. */
    UserType onUser() default INSTRUMENTED_USER;
}
