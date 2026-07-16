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

import android.app.people.Constants;
import android.app.people.flags.Flags;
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
public class ConstantsTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static boolean isConstant(Field field) throws Exception {
        int modifiers = field.getModifiers();
        return Modifier.isPublic(modifiers)
                && Modifier.isStatic(modifiers)
                && Modifier.isFinal(modifiers)
                && field.getType().equals(int.class);
    }

    @Test
    public void testConstants_areUnique() throws Exception {
        List<Field> constantFields = new ArrayList<>();
        for (Field field : Constants.class.getDeclaredFields()) {
            if (isConstant(field)) {
                constantFields.add(field);
            }
        }

        Set<Integer> uniqueConstantIds = new HashSet<>();
        for (Field field : constantFields) {
            uniqueConstantIds.add(field.getInt(null));
        }
        assertThat(uniqueConstantIds).isNotEmpty();
        assertThat(uniqueConstantIds).hasSize(constantFields.size());
    }

    @Test
    public void testConstants_areNegative() throws Exception {
        for (Field field : Constants.class.getDeclaredFields()) {
            if (isConstant(field)) {
                assertThat(field.getInt(null)).isLessThan(0);
            }
        }
    }
}
