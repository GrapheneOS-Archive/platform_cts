/*
 * Copyright (C) 2013 The Android Open Source Project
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

package android.util.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.util.LongSparseArray;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Tests for {@link LongSparseArray}.
 */
@SmallTest
@RunWith(AndroidJUnit4.class)
public class LongSparseArrayTest {
    private static final long[] KEYS = {12, 23, 4, 6, 8, 1, 3, -12, 0, -3, 11, 14, -23};
    private static final int[] VALUES = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};
    private static final int LENGTH = VALUES.length;
    private static final long NON_EXISTED_KEY = 123;
    private static final int VALUE_FOR_NON_EXISTED_KEY = -1;

    @Test
    public void testSparseArrayWithDefaultCapacity() {
        LongSparseArray<Integer> sparseArray = new LongSparseArray<>();
        assertEquals(0, sparseArray.size());

        int length = VALUES.length;

        for (int i = 0; i < length; i++) {
            sparseArray.put(KEYS[i], VALUES[i]);
            assertEquals(i + 1, sparseArray.size());
        }

        for (int i = 0; i < length; i++) {
            assertEquals(new Integer(i), sparseArray.get(KEYS[i]));
        }

        for (int i = 0; i < length; i++) {
            assertEquals(sparseArray.indexOfValue(VALUES[i]), sparseArray.indexOfKey(KEYS[i]));
        }

        // for key already exist, old value will be replaced
        long existKey = KEYS[0];
        Integer oldValue = VALUES[0]; // 0
        Integer newValue = 100;
        assertEquals(oldValue, sparseArray.get(existKey));
        assertEquals(LENGTH, sparseArray.size());
        sparseArray.put(existKey, newValue);
        assertEquals(newValue, sparseArray.get(existKey));
        assertEquals(LENGTH, sparseArray.size());

        assertEquals(
                VALUE_FOR_NON_EXISTED_KEY,
                (int) sparseArray.get(NON_EXISTED_KEY, VALUE_FOR_NON_EXISTED_KEY));
        assertNull(sparseArray.get(NON_EXISTED_KEY)); // the default value is null

        int size = sparseArray.size();
        sparseArray.append(NON_EXISTED_KEY, VALUE_FOR_NON_EXISTED_KEY);
        assertEquals(size + 1, sparseArray.size());
        assertEquals(size, sparseArray.indexOfKey(NON_EXISTED_KEY));
        assertEquals(size, sparseArray.indexOfValue(VALUE_FOR_NON_EXISTED_KEY));
        assertEquals(NON_EXISTED_KEY, sparseArray.keyAt(size));
        assertEquals(VALUE_FOR_NON_EXISTED_KEY, (int) sparseArray.valueAt(size));

        sparseArray.setValueAt(size, VALUES[1]);
        assertTrue(VALUE_FOR_NON_EXISTED_KEY != sparseArray.valueAt(size));
        assertEquals(VALUES[1], (int) sparseArray.valueAt(size));

        size = sparseArray.size();
        assertEquals(VALUES[1], (int) sparseArray.get(KEYS[1]));
        assertFalse(VALUE_FOR_NON_EXISTED_KEY == VALUES[1]);
        sparseArray.delete(KEYS[1]);
        assertEquals(
                VALUE_FOR_NON_EXISTED_KEY,
                (int) sparseArray.get(KEYS[1], VALUE_FOR_NON_EXISTED_KEY));
        assertEquals(size - 1, sparseArray.size());

        size = sparseArray.size();
        assertEquals(VALUES[2], (int) sparseArray.get(KEYS[2]));
        assertFalse(VALUE_FOR_NON_EXISTED_KEY == VALUES[2]);
        sparseArray.remove(KEYS[2]);
        assertEquals(
                VALUE_FOR_NON_EXISTED_KEY,
                (int) sparseArray.get(KEYS[2], VALUE_FOR_NON_EXISTED_KEY));
        assertEquals(size - 1, sparseArray.size());

        sparseArray.clear();
        assertEquals(0, sparseArray.size());
    }

    @Test
    public void testSparseArrayWithSpecifiedCapacity() {
        LongSparseArray<Integer> sparseArray = new LongSparseArray<>(5);
        assertEquals(0, sparseArray.size());

        int length = VALUES.length;

        for (int i = 0; i < length; i++) {
            sparseArray.put(KEYS[i], VALUES[i]);
            assertEquals(i + 1, sparseArray.size());
        }

        for (int i = 0; i < length; i++) {
            assertEquals(VALUES[i], (int) sparseArray.get(KEYS[i]));
        }

        for (int i = 0; i < length; i++) {
            assertEquals(sparseArray.indexOfValue(VALUES[i]), sparseArray.indexOfKey(KEYS[i]));
        }

        // for key already exist, old value will be replaced
        long existKey = KEYS[0];
        Integer oldValue = VALUES[0]; // 0
        Integer newValue = 100;
        assertEquals(oldValue, sparseArray.get(existKey));
        assertEquals(LENGTH, sparseArray.size());
        sparseArray.put(existKey, newValue);
        assertEquals(newValue, sparseArray.get(existKey));
        assertEquals(LENGTH, sparseArray.size());

        assertEquals(
                VALUE_FOR_NON_EXISTED_KEY,
                (int) sparseArray.get(NON_EXISTED_KEY, VALUE_FOR_NON_EXISTED_KEY));
        assertNull(sparseArray.get(NON_EXISTED_KEY)); // the default value is null

        int size = sparseArray.size();
        sparseArray.append(NON_EXISTED_KEY, VALUE_FOR_NON_EXISTED_KEY);
        assertEquals(size + 1, sparseArray.size());
        assertEquals(size, sparseArray.indexOfKey(NON_EXISTED_KEY));
        assertEquals(size, sparseArray.indexOfValue(VALUE_FOR_NON_EXISTED_KEY));
        assertEquals(NON_EXISTED_KEY, sparseArray.keyAt(size));
        assertEquals(VALUE_FOR_NON_EXISTED_KEY, (int) sparseArray.valueAt(size));

        sparseArray.setValueAt(size, VALUES[1]);
        assertTrue(VALUE_FOR_NON_EXISTED_KEY != sparseArray.valueAt(size));
        assertEquals(VALUES[1], (int) sparseArray.valueAt(size));

        size = sparseArray.size();
        assertEquals(VALUES[1], (int) sparseArray.get(KEYS[1]));
        assertFalse(VALUE_FOR_NON_EXISTED_KEY == VALUES[1]);
        sparseArray.delete(KEYS[1]);
        assertEquals(
                VALUE_FOR_NON_EXISTED_KEY,
                (int) sparseArray.get(KEYS[1], VALUE_FOR_NON_EXISTED_KEY));
        assertEquals(size - 1, sparseArray.size());

        size = sparseArray.size();
        assertEquals(VALUES[2], (int) sparseArray.get(KEYS[2]));
        assertFalse(VALUE_FOR_NON_EXISTED_KEY == VALUES[2]);
        sparseArray.remove(KEYS[2]);
        assertEquals(
                VALUE_FOR_NON_EXISTED_KEY,
                (int) sparseArray.get(KEYS[2], VALUE_FOR_NON_EXISTED_KEY));
        assertEquals(size - 1, sparseArray.size());

        sparseArray.clear();
        assertEquals(0, sparseArray.size());
    }

    @Test
    public void testIterationOrder() {
        LongSparseArray<Long> sparseArray = new LongSparseArray<>();
        // No matter in which order they are inserted.
        sparseArray.put(1L, Long.valueOf(2L));
        sparseArray.put(10L, Long.valueOf(20L));
        sparseArray.put(5L, Long.valueOf(40L));
        sparseArray.put(Long.MAX_VALUE, Long.valueOf(Long.MIN_VALUE));
        // The keys are returned in order.
        assertEquals(1L, sparseArray.keyAt(0));
        assertEquals(5L, sparseArray.keyAt(1));
        assertEquals(10L, sparseArray.keyAt(2));
        assertEquals(Long.MAX_VALUE, sparseArray.keyAt(3));
        // The values are returned in the order of the corresponding keys.
        assertEquals(2L, sparseArray.valueAt(0).longValue());
        assertEquals(40L, sparseArray.valueAt(1).longValue());
        assertEquals(20L, sparseArray.valueAt(2).longValue());
        assertEquals(Long.MIN_VALUE, sparseArray.valueAt(3).longValue());
    }

    @Test
    public void testCompute() {
        LongSparseArray<String> sparseArray = new LongSparseArray<>();

        // Test case 1a: Key does not exist, function returns a non-null value.
        // It should insert the new key-value pair and return the new value.
        String value1 = sparseArray.compute(1L, (key, oldValue) -> {
            assertThat(oldValue).isNull();
            assertThat(key).isEqualTo(1L);
            return "one";
        });
        assertThat(value1).isEqualTo("one");
        assertThat(sparseArray.size()).isEqualTo(1);
        assertThat(sparseArray.get(1L)).isEqualTo("one");

        // Test case 1b: Key does not exist, function returns null.
        // It should not insert the key and should return null.
        String value2 = sparseArray.compute(2L, (key, oldValue) -> {
            assertThat(oldValue).isNull();
            assertThat(key).isEqualTo(2L);
            return null;
        });
        assertThat(value2).isNull();
        assertThat(sparseArray.size()).isEqualTo(1);
        assertThat(sparseArray.get(2L)).isNull();

        // Test case 2a: Key exists, function returns a non-null value.
        // It should update the existing value and return the new value.
        String value3 = sparseArray.compute(1L, (key, oldValue) -> {
            assertThat(oldValue).isEqualTo("one");
            assertThat(key).isEqualTo(1L);
            return "new_one";
        });
        assertThat(value3).isEqualTo("new_one");
        assertThat(sparseArray.size()).isEqualTo(1);
        assertThat(sparseArray.get(1L)).isEqualTo("new_one");

        // Test case 2b: Key exists, function returns null.
        // It should not remove the existing mapping and return null.
        String value4 = sparseArray.compute(1L, (key, oldValue) -> {
            assertThat(oldValue).isEqualTo("new_one");
            assertThat(key).isEqualTo(1L);
            return null;
        });
        assertThat(value4).isNull();
        assertThat(sparseArray.size()).isEqualTo(0);
        assertThat(sparseArray.get(1L)).isNull();

        // Test case 3: Key was deleted, behaves like it does not exist.
        sparseArray.put(1L, "one");
        sparseArray.put(2L, "two");
        sparseArray.put(3L, "three");
        assertThat(sparseArray.size()).isEqualTo(3);
        sparseArray.delete(2L); // Sets mGarbage = true, value = DELETED
        assertThat(sparseArray.size()).isEqualTo(2);

        // Function returns non-null for deleted key (should be inserted)
        String value5 = sparseArray.compute(2L, (key, oldValue) -> {
            assertThat(oldValue).isNull();
            assertThat(key).isEqualTo(2L);
            return "new_two";
        });
        assertThat(value5).isEqualTo("new_two");
        assertThat(sparseArray.size()).isEqualTo(3);
        assertThat(sparseArray.get(2L)).isEqualTo("new_two");

        // Function returns null for deleted key (should not be inserted)
        sparseArray.delete(2L); // Sets mGarbage = true, value = DELETED
        assertThat(sparseArray.size()).isEqualTo(2);
        assertThat(sparseArray.get(2L)).isNull();

        String value6 = sparseArray.compute(2L, (key, oldValue) -> {
            assertThat(oldValue).isNull();
            assertThat(key).isEqualTo(2L);
            return null;
        });
        assertThat(value6).isNull();
        assertThat(sparseArray.size()).isEqualTo(2);
        assertThat(sparseArray.get(2L)).isNull();
    }
}
