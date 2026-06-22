/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.app.people.cts;

import static com.google.common.truth.Truth.assertThat;

import android.app.people.Operator;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class OperatorTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testOperator_valid() {
        Operator operator = new Operator.Builder(Operator.EQ).setReduce(true).build();
        Parcel parcel = Parcel.obtain();
        operator.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Operator parcelled = Operator.CREATOR.createFromParcel(parcel);

        assertThat(operator.getType()).isEqualTo(Operator.EQ);
        assertThat(operator.reduce()).isTrue();
        assertThat(parcelled).isNotSameInstanceAs(operator);
        assertThat(parcelled).isEqualTo(operator);
        assertThat(parcelled.hashCode()).isEqualTo(operator.hashCode());
    }

    @Test
    public void testOperator_defaultReduce() {
        Operator operator = new Operator.Builder(Operator.EQ).build();
        Parcel parcel = Parcel.obtain();
        operator.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Operator parcelled = Operator.CREATOR.createFromParcel(parcel);

        assertThat(operator.getType()).isEqualTo(Operator.EQ);
        assertThat(operator.reduce()).isFalse();
        assertThat(parcelled).isNotSameInstanceAs(operator);
        assertThat(parcelled).isEqualTo(operator);
        assertThat(parcelled.hashCode()).isEqualTo(operator.hashCode());
    }

    @Test
    public void testOperator_allOpTypesAreUnique() throws Exception {
        List<Field> opFields = new ArrayList<>();
        for (Field field : Operator.class.getDeclaredFields()) {
            if (Modifier.isPublic(field.getModifiers())
                    && Modifier.isStatic(field.getModifiers())
                    && Modifier.isFinal(field.getModifiers())
                    && field.getType().equals(int.class)) {
                opFields.add(field);
            }
        }

        Set<Integer> uniqueOps = new HashSet<>();
        for (Field field : opFields) {
            uniqueOps.add(field.getInt(null));
        }
        assertThat(uniqueOps).isNotEmpty();
        assertThat(uniqueOps).hasSize(opFields.size());
    }
}
