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
import android.app.people.Operand;
import android.app.people.Operator;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class ExpressionTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testExpression_nullOperands() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new Expression.Builder(Operator.SUM).setOperands(null).build());
    }

    @Test
    public void testExpression_emptyOperands() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new Expression.Builder(Operator.SUM)
                                .setOperands(Collections.emptyList())
                                .build());
    }

    @Test
    public void testExpression_invalidParcel() throws Exception {
        List<Operand> operands = new ArrayList<>();

        Parcel parcel = Parcel.obtain();
        parcel.writeInt(Operator.SUM);
        parcel.writeTypedList(operands);
        parcel.writeBoolean(false);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class, () -> Expression.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testUnaryExpression() {
        Operand operand = Operand.key("foo");

        Expression expression =
                new Expression.Builder(Operator.PRESENT)
                        .setOperands(Arrays.asList(operand))
                        .build();
        Parcel parcel = Parcel.obtain();
        expression.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Expression parcelled = Expression.CREATOR.createFromParcel(parcel);

        assertThat(expression.getOperator()).isEqualTo(Operator.PRESENT);
        assertThat(expression.getOperands()).containsExactly(operand);
        assertThat(expression.isReduce()).isFalse();
        assertThat(parcelled).isNotSameInstanceAs(expression);
        assertThat(parcelled).isEqualTo(expression);
    }

    @Test
    public void testBinaryExpression() {
        Operand lhs = Operand.key("foo");
        Operand rhs = Operand.key("bar");

        Expression expression =
                new Expression.Builder(Operator.EQ).setOperands(Arrays.asList(lhs, rhs)).build();
        Parcel parcel = Parcel.obtain();
        expression.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Expression parcelled = Expression.CREATOR.createFromParcel(parcel);

        assertThat(expression.getOperator()).isEqualTo(Operator.EQ);
        assertThat(expression.getOperands()).containsExactly(lhs, rhs).inOrder();
        assertThat(expression.isReduce()).isFalse();
        assertThat(parcelled).isNotSameInstanceAs(expression);
        assertThat(parcelled).isEqualTo(expression);
    }

    @Test
    public void testListExpression() {
        List<Operand> operands =
                Arrays.asList(Operand.key("foo"), Operand.key("bar"), Operand.key("baz"));

        Expression expression =
                new Expression.Builder(Operator.SUM).setOperands(operands).setReduce(true).build();
        Parcel parcel = Parcel.obtain();
        expression.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Expression parcelled = Expression.CREATOR.createFromParcel(parcel);

        assertThat(expression.getOperator()).isEqualTo(Operator.SUM);
        assertThat(expression.getOperands()).containsExactlyElementsIn(operands).inOrder();
        assertThat(expression.isReduce()).isTrue();
        assertThat(parcelled).isNotSameInstanceAs(expression);
        assertThat(parcelled).isEqualTo(expression);
    }
}
