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
import android.app.people.HeuristicInferrer;
import android.app.people.Operand;
import android.app.people.Operator;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class HeuristicInferrerTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testHeuristicInferrer_nullFilter() {
        Expression filter = null;

        assertThrows(
                NullPointerException.class,
                () -> new HeuristicInferrer.Builder().addFilters(filter));
    }

    @Test
    public void testHeuristicInferrer_nullScorer() {
        Expression scorer = null;

        assertThrows(
                NullPointerException.class,
                () -> new HeuristicInferrer.Builder().addScorers(scorer));
    }

    @Test
    public void testHeuristicInferrer_valid() {
        Expression filter1 =
                new Expression.Builder(Operand.key(FeatureId.FEATURE_CONTACT_IS_STARRED))
                        .addUnaryOperation(new Operator.Builder(Operator.PRESENT).build())
                        .build();
        Expression filter2 =
                new Expression.Builder(Operand.key(FeatureId.FEATURE_CONTACT_IS_STARRED))
                        .addBinaryOperation(
                                new Operator.Builder(Operator.EQ).build(),
                                Operand.key(FeatureId.FEATURE_CONTACT_METHOD_IS_PRIMARY))
                        .build();
        Expression scorer1 =
                new Expression.Builder(Operand.key(FeatureId.FEATURE_CONTACT_PINNED_POSITION))
                        .addListOperation(
                                new Operator.Builder(Operator.SUM).setReduce(true).build(),
                                Operand.key(FeatureId.FEATURE_SHORTCUT_RANK),
                                Operand.key(FeatureId.FEATURE_SHORTCUT_IS_PINNED))
                        .build();

        HeuristicInferrer inferrer =
                new HeuristicInferrer.Builder()
                        .addFilters(filter1)
                        .addFilters(filter2)
                        .addScorers(scorer1)
                        .build();
        Parcel parcel = Parcel.obtain();
        inferrer.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        HeuristicInferrer parcelled = HeuristicInferrer.CREATOR.createFromParcel(parcel);

        assertThat(inferrer.getFilters()).containsExactly(filter1, filter2).inOrder();
        assertThat(inferrer.getScorers()).containsExactly(scorer1);
        assertThat(parcelled).isNotSameInstanceAs(inferrer);
        assertThat(parcelled).isEqualTo(inferrer);
    }

    @Test
    public void testHeuristicInferrer_empty() {
        HeuristicInferrer inferrer = new HeuristicInferrer.Builder().build();
        Parcel parcel = Parcel.obtain();
        inferrer.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        HeuristicInferrer parcelled = HeuristicInferrer.CREATOR.createFromParcel(parcel);

        assertThat(inferrer.getFilters()).isEmpty();
        assertThat(inferrer.getScorers()).isEmpty();
        assertThat(parcelled).isNotSameInstanceAs(inferrer);
        assertThat(parcelled).isEqualTo(inferrer);
    }
}
