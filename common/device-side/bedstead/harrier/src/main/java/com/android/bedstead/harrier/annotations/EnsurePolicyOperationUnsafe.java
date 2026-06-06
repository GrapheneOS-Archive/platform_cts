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

package com.android.bedstead.harrier.annotations;

import static com.android.bedstead.harrier.annotations.meta.AnnotationPriority.LATE;

import com.android.bedstead.harrier.annotations.meta.AnnotationPriority;
import com.android.bedstead.harrier.annotations.meta.UsesAnnotationExecutor;
import com.android.bedstead.nene.devicepolicy.CommonDevicePolicy;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Set the next safety operation check.
 */
@Target({ElementType.METHOD, ElementType.ANNOTATION_TYPE, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@AnnotationPriority(LATE)
@UsesAnnotationExecutor(UsesAnnotationExecutor.MAIN)
public @interface EnsurePolicyOperationUnsafe {

    /** The operation to perform when the unsafe operation has been triggered. */
    CommonDevicePolicy.DevicePolicyOperation operation();

    /** Safety reason. */
    CommonDevicePolicy.OperationSafetyReason reason();
}
