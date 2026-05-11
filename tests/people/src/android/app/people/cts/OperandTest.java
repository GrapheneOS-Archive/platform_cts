/**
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
import static org.junit.Assert.assertThrows;

import android.app.people.Expression;
import android.app.people.Feature;
import android.app.people.Operand;
import android.app.people.Operator;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import java.util.Arrays;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class OperandTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testOperand_key_null() {
        assertThrows(NullPointerException.class, () -> Operand.key(null));
    }

    @Test
    public void testOperand_constant_null() {
        assertThrows(NullPointerException.class, () -> Operand.constant(null));
    }

    @Test
    public void testOperand_expression_null() {
        assertThrows(NullPointerException.class, () -> Operand.expression(null));
    }

    @Test
    public void testOperand_key_invalidParcel() {
        int type = Operand.TYPE_KEY;
        String value = null;

        Parcel parcel = Parcel.obtain();
        parcel.writeInt(type);
        parcel.writeString(value);
        parcel.setDataPosition(0);

        assertThrows(NullPointerException.class, () -> Operand.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testOperand_constant_invalidParcel() {
        int type = Operand.TYPE_CONSTANT;
        Feature value = null;

        Parcel parcel = Parcel.obtain();
        parcel.writeInt(type);
        parcel.writeTypedObject(value, 0);
        parcel.setDataPosition(0);

        assertThrows(NullPointerException.class, () -> Operand.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testOperand_expression_invalidParcel() {
        int type = Operand.TYPE_EXPRESSION;
        Expression value = null;

        Parcel parcel = Parcel.obtain();
        parcel.writeInt(type);
        parcel.writeTypedObject(value, 0);
        parcel.setDataPosition(0);

        assertThrows(NullPointerException.class, () -> Operand.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testOperand_unsupportedType_invalidParcel() {
        int type = -1;
        String value = "foo";

        Parcel parcel = Parcel.obtain();
        parcel.writeInt(type);
        parcel.writeString(value);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class, () -> Operand.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testOperand_key() {
        String key = "foo";

        Operand operand = Operand.key(key);
        Parcel parcel = Parcel.obtain();
        operand.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Operand parcelled = Operand.CREATOR.createFromParcel(parcel);

        assertThat(operand.getType()).isEqualTo(Operand.TYPE_KEY);
        assertThat(operand.getKey()).isEqualTo(key);
        assertThat(operand.getConstant()).isNull();
        assertThat(operand.getExpression()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(operand);
        assertThat(parcelled).isEqualTo(operand);
    }

    @Test
    public void testOperand_constant() {
        Feature constant = Feature.booleanFeature(Arrays.asList(true, false));

        Operand operand = Operand.constant(constant);
        Parcel parcel = Parcel.obtain();
        operand.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Operand parcelled = Operand.CREATOR.createFromParcel(parcel);

        assertThat(operand.getType()).isEqualTo(Operand.TYPE_CONSTANT);
        assertThat(operand.getKey()).isNull();
        assertThat(operand.getConstant()).isEqualTo(constant);
        assertThat(operand.getExpression()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(operand);
        assertThat(parcelled).isEqualTo(operand);
    }

    @Test
    public void testOperand_expression() {
        Expression expression =
                new Expression.Builder(Operand.key("foo"))
                        .addBinaryOperation(
                                new Operator.Builder(Operator.EQ).build(), Operand.key("bar"))
                        .build();

        Operand operand = Operand.expression(expression);
        Parcel parcel = Parcel.obtain();
        operand.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Operand parcelled = Operand.CREATOR.createFromParcel(parcel);

        assertThat(operand.getType()).isEqualTo(Operand.TYPE_EXPRESSION);
        assertThat(operand.getKey()).isNull();
        assertThat(operand.getConstant()).isNull();
        assertThat(operand.getExpression()).isEqualTo(expression);
        assertThat(parcelled).isNotSameInstanceAs(operand);
        assertThat(parcelled).isEqualTo(operand);
    }
}
