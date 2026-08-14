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

package com.android.cts.verifier.audio.analyzers.metric;

/**
 * SingleMetric performs comparison checks on comparable values of type T against a threshold.
 *
 * @param <T> the type of value to compare, implementing Comparable<T>
 */
public class SingleMetric<T extends Comparable<T>> {
    public enum Operator {
        GREATER_THAN,
        GREATER_THAN_OR_EQUAL,
        LESS_THAN,
        LESS_THAN_OR_EQUAL,
        EQUAL
    }

    private T mThreshold;
    private Operator mOperator;

    public SingleMetric(Operator operator, T threshold) {
        mOperator = operator;
        mThreshold = threshold;
    }

    public T getThreshold() {
        return mThreshold;
    }

    public Operator getOperator() {
        return mOperator;
    }

    public boolean evaluate(T value) {
        if (value == null || mThreshold == null) {
            return false;
        }
        int cmp = value.compareTo(mThreshold);
        return switch (mOperator) {
            case GREATER_THAN -> cmp > 0;
            case GREATER_THAN_OR_EQUAL -> cmp >= 0;
            case LESS_THAN -> cmp < 0;
            case LESS_THAN_OR_EQUAL -> cmp <= 0;
            case EQUAL -> cmp == 0;
        };
    }
}
