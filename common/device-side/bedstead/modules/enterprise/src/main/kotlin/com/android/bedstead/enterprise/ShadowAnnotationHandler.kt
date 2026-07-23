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

package com.android.bedstead.enterprise

import com.android.bedstead.enterprise.ShadowAnnotationHandler.getAnnotationsShadowing
import com.android.bedstead.harrier.DynamicParameterizedAnnotation
import com.android.bedstead.harrier.annotations.meta.ParameterizedAnnotation
import java.util.Collections
import java.lang.annotation.Annotation as JavaAnnotation

/**
 * Utility for handling shadowed and shadowing parameterized annotations.
 *
 * In this context, an annotation defines its shadows using [ParameterizedAnnotation.shadows]. A
 * shadow is a less powerful version of an annotation, e.g. a normal work profile PO would be a
 * shadow state to an organization owned work profile PO.
 */
object ShadowAnnotationHandler {

    private val transitiveShadowsCache =
        mutableMapOf<Class<out Annotation>, Set<Class<out Annotation>>>()

    private fun getDirectShadowAnnotations(
        annotationClass: Class<out Annotation>
    ): Array<out Class<out Annotation>> {
        val parameterizedAnnotation =
            annotationClass.getAnnotation(ParameterizedAnnotation::class.java)
        return parameterizedAnnotation?.shadows?.map { it.java }?.toTypedArray() ?: emptyArray()
    }

    fun getAnnotationsShadowing(
        annotationClass: Class<out Annotation>
    ): Set<Class<out Annotation>> {
        return transitiveShadowsCache.getOrPut(annotationClass) {
            getDirectShadowAnnotations(annotationClass)
                .flatMap { shadow ->
                    setOf(shadow) + getAnnotationsShadowing(shadow)
                }
                .toSet()
        }
    }
}

/**
 * Filter out [Annotation] entries that are shadowed by another entry in the list (directly or
 * indirectly), i.e. we keep the least powerful versions of each shadow chain.
 *
 * In graph terms this means that we only keep the leaf nodes of the shadowing graph, e.g. if the
 * shadow graph looks like this
 * <pre>
 *     A -> B
 *       -> C -> D
 * </pre>
 * we'd return [B,D].
 */
fun List<Annotation>.filterShadowing(): List<Annotation> {
    val annotationTypes: Set<Class<out Annotation>> =
        this.filter { it !is DynamicParameterizedAnnotation }
            .map { (it as JavaAnnotation).annotationType() }
            .toSet()

    return this.filter { annotation ->
        annotation is DynamicParameterizedAnnotation ||
            Collections.disjoint(
                annotationTypes,
                getAnnotationsShadowing((annotation as JavaAnnotation).annotationType()),
            )
    }
}

/**
 * Filter out [Annotation] entries that are shadowing another entry in the list (directly or
 * indirectly), i.e. we keep the most powerful versions of each shadow chain.
 *
 * In graph terms this means that we only keep the root nodes of the shadowing graph, e.g. if the
 * shadow graph looks like this
 * <pre>
 *     A -> B
 *       -> C -> D
 * </pre>
 * we'd return [A].
 */
fun List<Annotation>.filterShadowed(): List<Annotation> {
    val allShadows =
        this.filter { it !is DynamicParameterizedAnnotation }
            .flatMap { getAnnotationsShadowing((it as JavaAnnotation).annotationType()) }
            .toSet()

    return this.filterNot { allShadows.contains((it as JavaAnnotation).annotationType()) }
}
