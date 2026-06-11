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
package com.android.bedstead.harrier.host

import com.android.bedstead.harrier.annotations.meta.AnnotationPriority
import com.android.bedstead.harrier.sortedByPriority
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class AnnotationSorterTest {

    // region Test Annotations
    @Retention(AnnotationRetention.RUNTIME)
    @AnnotationPriority(AnnotationPriority.FIRST)
    internal annotation class FirstPriority

    @Retention(AnnotationRetention.RUNTIME)
    @AnnotationPriority(AnnotationPriority.MIDDLE)
    internal annotation class MiddlePriority

    @Retention(AnnotationRetention.RUNTIME)
    @AnnotationPriority(AnnotationPriority.LATE)
    internal annotation class LatePriority

    @Retention(AnnotationRetention.RUNTIME)
    internal annotation class NoPriority // No priority() method
    // endregion

    // region Test Helper Classes
    /**
     * A helper class just to hold annotation instances for easy reflective access.
     */
    internal class AnnotationHolder {
        @FirstPriority
        fun first() {
        }

        @MiddlePriority
        fun middle() {
        }

        @LatePriority
        fun late() {
        }

        @NoPriority
        fun no() {
        }
    }
    // endregion

    // region Helper Methods
    /**
     * Helper to get an actual annotation instance from our holder class.
     */
    private fun getAnnotation(methodName: String): Annotation {
        return AnnotationHolder::class.java.getMethod(methodName).annotations.first()
    }

    /**
     * Helper to assert the final order of annotations.
     */
    private fun assertOrder(sorted: List<Annotation>, vararg expected: Annotation) {
        Assert.assertEquals("The sorted order is incorrect.", expected.toList(), sorted)
    }
    //endregion

    @Test
    fun testSort_reflectivePriority_sortsCorrectly() {
        val first = getAnnotation("first")
        val middle = getAnnotation("middle")
        val late = getAnnotation("late")

        // Add in jumbled order
        val annotations = mutableListOf(middle, late, first)
        val sortedAnnotations = annotations.sortedByPriority()

        // Assert they are sorted by priority number, ascending
        assertOrder(sortedAnnotations, first, middle, late)
    }

    @Test
    fun testSort_noPriorityMethod_defaultsToNotImportant() {
        val first = getAnnotation("first") // Priority 0
        val noPriority = getAnnotation("no") // Defaults to PRECEDENCE_NOT_IMPORTANT (20000)

        val annotations = mutableListOf(noPriority, first)
        val sortedAnnotations = annotations.sortedByPriority()

        // PRECEDENCE_NOT_IMPORTANT (20000) comes after FIRST (0)
        assertOrder(sortedAnnotations, first, noPriority)
    }

    @Test
    fun testSort_emptyList_doesNotThrow() {
        val annotations = mutableListOf<Annotation>()
        val sorted = annotations.sortedByPriority()
        Assert.assertTrue("Sorted list should be empty", sorted.isEmpty())
    }

    @Test
    fun testSort_withDuplicateInstances_sortsCorrectly() {
        val first = getAnnotation("first")
        val late = getAnnotation("late")

        // Add duplicates of the *same instances*
        val annotations = mutableListOf(late, first, late, first)
        val sortedAnnotations = annotations.sortedByPriority()

        // The sort should be stable and correct, hitting the cache for duplicates
        assertOrder(sortedAnnotations, first, first, late, late)
    }
}