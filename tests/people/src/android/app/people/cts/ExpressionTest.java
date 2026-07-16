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
import static org.junit.Assert.assertThrows;

import android.app.people.Expression;
import android.app.people.FeatureId;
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
import java.util.Collections;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class ExpressionTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final int MAX_RECURSION_DEPTH = 256;

    @Test
    public void testExpression_emptyOperators() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new Expression.Builder(Operand.key(FeatureId.FEATURE_CONTACT_IS_STARRED))
                                .build());
    }

    @Test
    public void testExpression_invalidParcel_emptyOperators() throws Exception {
        Parcel parcel = Parcel.obtain();
        parcel.writeTypedList(Collections.emptyList());
        parcel.writeTypedList(Arrays.asList(Operand.key(FeatureId.FEATURE_CONTACT_IS_STARRED)));
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class, () -> Expression.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testExpression_invalidParcel_emptyOperands() throws Exception {
        Parcel parcel = Parcel.obtain();
        parcel.writeTypedList(Arrays.asList(new Operator.Builder(Operator.IDENTITY).build()));
        parcel.writeTypedList(Collections.emptyList());
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class, () -> Expression.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testExpression_invalidParcel_recursionDepthExceededLimit() throws Exception {
        Operator operator = new Operator.Builder(Operator.IDENTITY).build();
        Operand operand = Operand.key(1001);
        Expression expression = new Expression.Builder(operand).addUnaryOperation(operator).build();
        int rep = MAX_RECURSION_DEPTH / 2;
        for (int i = 0; i < rep; i++) {
            operand = Operand.expression(expression);
            expression = new Expression.Builder(operand).addUnaryOperation(operator).build();
        }

        Parcel parcel = Parcel.obtain();
        expression.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalStateException.class, () -> Expression.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testUnaryExpression() {
        Operand operand = Operand.key(FeatureId.FEATURE_CONTACT_IS_STARRED);
        Operator operator = new Operator.Builder(Operator.PRESENT).build();

        Expression expression = new Expression.Builder(operand).addUnaryOperation(operator).build();
        Parcel parcel = Parcel.obtain();
        expression.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Expression parcelled = Expression.CREATOR.createFromParcel(parcel);

        assertThat(expression.getOperators()).containsExactly(operator);
        assertThat(expression.getOperands()).containsExactly(operand);
        assertThat(parcelled).isNotSameInstanceAs(expression);
        assertThat(parcelled).isEqualTo(expression);
    }

    @Test
    public void testBinaryExpression() {
        Operand lhs = Operand.key(FeatureId.FEATURE_CONTACT_IS_STARRED);
        Operand rhs = Operand.key(FeatureId.FEATURE_CONTACT_METHOD_IS_PRIMARY);
        Operator operator = new Operator.Builder(Operator.EQ).build();

        Expression expression =
                new Expression.Builder(lhs).addBinaryOperation(operator, rhs).build();
        Parcel parcel = Parcel.obtain();
        expression.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Expression parcelled = Expression.CREATOR.createFromParcel(parcel);

        assertThat(expression.getOperators()).containsExactly(operator);
        assertThat(expression.getOperands()).containsExactly(lhs, rhs).inOrder();
        assertThat(parcelled).isNotSameInstanceAs(expression);
        assertThat(parcelled).isEqualTo(expression);
    }

    @Test
    public void testListExpression() {
        Operand operand1 = Operand.key(FeatureId.FEATURE_CONTACT_PINNED_POSITION);
        Operand operand2 = Operand.key(FeatureId.FEATURE_SHORTCUT_RANK);
        Operand operand3 = Operand.key(FeatureId.FEATURE_SHORTCUT_IS_PINNED);
        Operator operator = new Operator.Builder(Operator.SUM).setReduce(true).build();

        Expression expression =
                new Expression.Builder(operand1)
                        .addListOperation(operator, operand2, operand3)
                        .build();
        Parcel parcel = Parcel.obtain();
        expression.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Expression parcelled = Expression.CREATOR.createFromParcel(parcel);

        assertThat(expression.getOperators()).containsExactly(operator);
        assertThat(expression.getOperands())
                .containsExactly(operand1, operand2, operand3)
                .inOrder();
        assertThat(parcelled).isNotSameInstanceAs(expression);
        assertThat(parcelled).isEqualTo(expression);
    }

    @Test
    public void testExpression_comprehensive() {
        Operand operand1 = Operand.key(FeatureId.FEATURE_CONTACT_IS_STARRED);
        Operand operand2 = Operand.key(FeatureId.FEATURE_CONTACT_METHOD_IS_PRIMARY);
        Operand operand3 = Operand.key(FeatureId.FEATURE_SHORTCUT_RANK);
        Operand operand4 = Operand.key(FeatureId.FEATURE_SHORTCUT_RANK);
        Operand operand5 = Operand.key(1001);
        Operand operand6 = Operand.key(1002);
        Operator operator1 = new Operator.Builder(Operator.SUB).build();
        Operator operator2 = new Operator.Builder(Operator.ABS).build();
        Operator operator3 = new Operator.Builder(Operator.POW).build();
        Operator operator4 = new Operator.Builder(Operator.DIV).build();
        Operator operator5 = new Operator.Builder(Operator.SUM).setReduce(true).build();
        Operator operator6 = new Operator.Builder(Operator.RELU).build();

        Expression expression =
                new Expression.Builder(operand1)
                        .addBinaryOperation(operator1, operand2)
                        .addUnaryOperation(operator2)
                        .addBinaryOperation(operator3, operand3)
                        .addBinaryOperation(operator4, operand4)
                        .addListOperation(operator5, operand5, operand6)
                        .addUnaryOperation(operator6)
                        .build();
        Parcel parcel = Parcel.obtain();
        expression.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Expression parcelled = Expression.CREATOR.createFromParcel(parcel);

        assertThat(expression.getOperators())
                .containsExactly(operator1, operator2, operator3, operator4, operator5, operator6)
                .inOrder();
        assertThat(expression.getOperands())
                .containsExactly(operand1, operand2, operand3, operand4, operand5, operand6)
                .inOrder();
        assertThat(parcelled).isNotSameInstanceAs(expression);
        assertThat(parcelled).isEqualTo(expression);
    }
}
