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

package com.android.cts.verifier.audio.rts.base;

import com.android.cts.audiorts.proto.RigCapability;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Declares attributes and dependencies for RTS verification classes. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface AudioRTS {
    enum DisplayMode {
        SINGLE_DISPLAY_MODE,
        MULTIPLE_DISPLAY_MODE,
        FOLDED_DISPLAY_MODE,
    }

    boolean enabled() default true;

    DisplayMode displayMode() default DisplayMode.SINGLE_DISPLAY_MODE;

    RigCapability[] requiredRigCapabilities() default {};

    String[] requiredFeatures() default {};

    String[] excludedFeatures() default {};
}
