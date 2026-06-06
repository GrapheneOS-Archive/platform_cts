/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.bedstead.harrier

import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import kotlin.reflect.KClass

private val ANNOTATION_PRIORITY_CACHE = mutableMapOf<KClass<out Annotation>, Int>()

/**
 * Returns the run priority for this annotation.
 *
 * If no priority is defined,
 * [AnnotationPriority.PRECEDENCE_NOT_IMPORTANT] is returned.
 */
fun Annotation.priority(): Int {
    if (this is DynamicParameterizedAnnotation) {
        return AnnotationPriority.PRECEDENCE_NOT_IMPORTANT
    }
    return ANNOTATION_PRIORITY_CACHE.getOrPut(annotationClass) {
        computeAnnotationPriority()
    }
}

private fun Annotation.computeAnnotationPriority(): Int = annotationClass.java.getAnnotation(
    AnnotationPriority::class.java
)?.value ?: AnnotationPriority.PRECEDENCE_NOT_IMPORTANT

/**
 * Sorts the provided list of annotations using the priority method added to an annotation.
 * Lower priority numbers are earlier in the list.
 * If a priority is not provided,
 * [AnnotationPriority.PRECEDENCE_NOT_IMPORTANT] will be used.
 */
fun List<Annotation>.sortedByPriority(): MutableList<Annotation> = sortedBy {
    it.priority()
}.toMutableList()
