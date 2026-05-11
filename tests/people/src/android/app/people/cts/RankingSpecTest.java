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
import android.app.people.FeatureSpec;
import android.app.people.HeuristicInferrer;
import android.app.people.Operand;
import android.app.people.Operator;
import android.app.people.RankingSpec;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class RankingSpecTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testRankingSpec_parcelNullFeatureKey() {
        int featureSize = 1;
        String featureKey = null;
        FeatureSpec featureSpec =
                new FeatureSpec.Builder(
                                new Expression.Builder(Operand.key("foo"))
                                        .addUnaryOperation(
                                                new Operator.Builder(Operator.IDENTITY).build())
                                        .build())
                        .build();
        List<HeuristicInferrer> heuristicInferrers = Collections.emptyList();

        Parcel parcel = Parcel.obtain();
        parcel.writeString(null); // mPredefinedSpecName
        parcel.writeInt(featureSize);
        parcel.writeString(featureKey);
        parcel.writeTypedObject(featureSpec, 0);
        parcel.writeTypedList(heuristicInferrers);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class, () -> RankingSpec.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testRankingSpec_parcelNullFeatureSpec() {
        int featureSize = 1;
        String featureKey = "foo";
        FeatureSpec featureSpec = null;
        List<HeuristicInferrer> heuristicInferrers = Collections.emptyList();

        Parcel parcel = Parcel.obtain();
        parcel.writeString(null); // mPredefinedSpecName
        parcel.writeInt(featureSize);
        parcel.writeString(featureKey);
        parcel.writeTypedObject(featureSpec, 0);
        parcel.writeTypedList(heuristicInferrers);
        parcel.setDataPosition(0);

        assertThrows(
                NullPointerException.class, () -> RankingSpec.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testRankingSpec_valid() {
        Operand feature1 = Operand.key("feature1");
        Operand feature2 = Operand.key("feature2");
        FeatureSpec featureSpec1 =
                new FeatureSpec.Builder(
                                new Expression.Builder(feature1)
                                        .addUnaryOperation(
                                                new Operator.Builder(Operator.SGN).build())
                                        .build())
                        .build();
        FeatureSpec featureSpec2 =
                new FeatureSpec.Builder(
                                new Expression.Builder(feature2)
                                        .addUnaryOperation(
                                                new Operator.Builder(Operator.SIGMOID).build())
                                        .build())
                        .build();
        Map<String, FeatureSpec> features = new HashMap<>();
        features.put("feature1", featureSpec1);
        features.put("feature2", featureSpec2);
        Expression filter1 =
                new Expression.Builder(feature1)
                        .addUnaryOperation(new Operator.Builder(Operator.PRESENT).build())
                        .build();
        Expression filter2 =
                new Expression.Builder(feature1)
                        .addBinaryOperation(new Operator.Builder(Operator.GT).build(), feature2)
                        .build();
        Expression scorer1 =
                new Expression.Builder(feature1)
                        .addBinaryOperation(new Operator.Builder(Operator.SUB).build(), feature2)
                        .build();
        Expression scorer2 =
                new Expression.Builder(Operand.key("previous_score"))
                        .addListOperation(
                                new Operator.Builder(Operator.PRODUCT).setReduce(true).build(),
                                feature1,
                                feature2)
                        .build();

        android.app.people.HeuristicInferrer inferrer =
                new android.app.people.HeuristicInferrer.Builder()
                        .addFilters(filter1)
                        .addFilters(filter2)
                        .addScorers(scorer1)
                        .addScorers(scorer2)
                        .build();

        RankingSpec rankingSpec =
                new RankingSpec.Builder()
                        .setFeatures(features)
                        .addHeuristicInferrers(inferrer)
                        .build();
        Parcel parcel = Parcel.obtain();
        rankingSpec.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        RankingSpec parcelled = RankingSpec.CREATOR.createFromParcel(parcel);

        assertThat(rankingSpec.getFeatures())
                .containsExactly("feature1", featureSpec1, "feature2", featureSpec2);
        assertThat(rankingSpec.getHeuristicInferrers()).containsExactly(inferrer);
        assertThat(parcelled).isNotSameInstanceAs(rankingSpec);
        assertThat(parcelled).isEqualTo(rankingSpec);
    }

    @Test
    public void testRankingSpec_invalid_addNullHeuristicInferrer() {
        HeuristicInferrer inferrer = null;

        assertThrows(
                NullPointerException.class,
                () -> new RankingSpec.Builder().addHeuristicInferrers(inferrer).build());
    }
}
