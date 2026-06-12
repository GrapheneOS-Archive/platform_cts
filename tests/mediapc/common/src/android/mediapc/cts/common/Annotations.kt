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

package android.mediapc.cts.common

import kotlin.jvm.JvmRepeatable

@JvmRepeatable(Requires.Container::class)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class Requires(val value: PreconditionType) {
    @Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
    @Retention(AnnotationRetention.RUNTIME)
    annotation class Container(val value: Array<Requires>)
}

enum class PreconditionType(val precondition: Precondition) {
    REQUIRES_1080P_30_DECODER(
        Precondition.create(
            "Device must support 1080p 30 fps hardware decoder",
            30,
            { Utils.hasHardwareDecoderForFormat(1920, 1080, 30) },
        )
    ),
    REQUIRES_1080P_60_DECODER(
        Precondition.create(
            "Device must support 1080p 60 fps hardware decoder",
            31,
            { Utils.hasHardwareDecoderForFormat(1920, 1080, 60) },
        )
    ),
    REQUIRES_4K_60_DECODER(
        Precondition.create(
            "Device must support 4k 60 fps hardware decoder",
            34,
            { Utils.hasHardwareDecoderForFormat(3840, 2160, 60) },
        )
    ),
}
