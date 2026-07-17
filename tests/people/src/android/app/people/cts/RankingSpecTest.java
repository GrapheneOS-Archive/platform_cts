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
import android.app.people.Feature;
import android.app.people.FeatureId;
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

    private static final int MAX_COLLECTION_SIZE = 2048;

    @Test
    public void testRankingSpec_parcelNullFeatureSpec() {
        String predefinedSpecName = null;
        int featureSize = 1;
        int featureKey = 1001;
        FeatureSpec featureSpec = null;
        List<HeuristicInferrer> heuristicInferrers = Collections.emptyList();

        Parcel parcel = Parcel.obtain();
        parcel.writeString(predefinedSpecName);
        parcel.writeInt(featureSize);
        parcel.writeInt(featureKey);
        parcel.writeTypedObject(featureSpec, 0);
        parcel.writeTypedList(heuristicInferrers);
        parcel.setDataPosition(0);

        assertThrows(
                NullPointerException.class, () -> RankingSpec.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testRankingSpec_parcelTooManyFeatureSpecs() {
        String predefinedSpecName = null;
        int featureSize = MAX_COLLECTION_SIZE + 1;
        FeatureSpec featureSpec =
                new FeatureSpec.Builder(
                                new Expression.Builder(Operand.key(1001))
                                        .addUnaryOperation(
                                                new Operator.Builder(Operator.IDENTITY).build())
                                        .build())
                        .build();
        List<HeuristicInferrer> heuristicInferrers = Collections.emptyList();

        Parcel parcel = Parcel.obtain();
        parcel.writeString(predefinedSpecName);
        parcel.writeInt(featureSize);
        for (int i = 0; i < featureSize; i++) {
            parcel.writeInt(i);
            parcel.writeTypedObject(featureSpec, 0);
        }
        parcel.writeTypedList(heuristicInferrers);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalStateException.class, () -> RankingSpec.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testRankingSpec_parcelTooManyEntityLabelers() {
        String predefinedSpecName = null;
        int featureSize = 0;
        List<HeuristicInferrer> heuristicInferrers = Collections.emptyList();
        int labelersSize = MAX_COLLECTION_SIZE + 1;
        Expression expression =
                new Expression.Builder(Operand.key(1001))
                        .addUnaryOperation(new Operator.Builder(Operator.IDENTITY).build())
                        .build();

        Parcel parcel = Parcel.obtain();
        parcel.writeString(predefinedSpecName);
        parcel.writeInt(featureSize);
        parcel.writeTypedList(heuristicInferrers);
        parcel.writeInt(labelersSize);
        for (int i = 0; i < labelersSize; i++) {
            parcel.writeString("labeler_" + i);
            parcel.writeTypedObject(expression, 0);
        }
        parcel.setDataPosition(0);

        assertThrows(
                IllegalStateException.class, () -> RankingSpec.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testRankingSpec_valid() {
        int previousScoreKey = -1;
        int featureKey1 = 1001;
        int featureKey2 = 1002;
        FeatureSpec featureSpec1 =
                new FeatureSpec.Builder(
                                new Expression.Builder(Operand.key(FeatureId.FEATURE_SHORTCUT_RANK))
                                        .addUnaryOperation(
                                                new Operator.Builder(Operator.SGN).build())
                                        .build())
                        .build();
        FeatureSpec featureSpec2 =
                new FeatureSpec.Builder(
                                new Expression.Builder(
                                                Operand.key(
                                                        FeatureId.FEATURE_CONTACT_PINNED_POSITION))
                                        .addUnaryOperation(
                                                new Operator.Builder(Operator.SIGMOID).build())
                                        .build())
                        .build();
        Map<Integer, FeatureSpec> features = new HashMap<>();
        features.put(featureKey1, featureSpec1);
        features.put(featureKey2, featureSpec2);
        Operand feature1 = Operand.key(featureKey1);
        Operand feature2 = Operand.key(featureKey2);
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
                new Expression.Builder(Operand.key(previousScoreKey))
                        .addListOperation(
                                new Operator.Builder(Operator.PRODUCT).setReduce(true).build(),
                                feature1,
                                feature2)
                        .build();

        HeuristicInferrer inferrer =
                new HeuristicInferrer.Builder()
                        .addFilters(filter1)
                        .addFilters(filter2)
                        .addScorers(scorer1)
                        .addScorers(scorer2)
                        .build();
        String labelerName1 = "labeler1";
        String labelerName2 = "labeler2";
        Expression labeler1 =
                new Expression.Builder(feature1)
                        .addUnaryOperation(new Operator.Builder(Operator.PRESENT).build())
                        .build();
        Expression labeler2 =
                new Expression.Builder(feature2)
                        .addBinaryOperation(
                                new Operator.Builder(Operator.GT).build(),
                                Operand.constant(Feature.doubleFeature(0.5)))
                        .build();

        RankingSpec rankingSpec =
                new RankingSpec.Builder()
                        .setFeatures(features)
                        .addHeuristicInferrers(inferrer)
                        .addEntityLabeler(labelerName1, labeler1)
                        .addEntityLabeler(labelerName2, labeler2)
                        .build();
        Parcel parcel = Parcel.obtain();
        rankingSpec.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        RankingSpec parcelled = RankingSpec.CREATOR.createFromParcel(parcel);

        assertThat(rankingSpec.getFeatures())
                .containsExactly(featureKey1, featureSpec1, featureKey2, featureSpec2);
        assertThat(rankingSpec.getHeuristicInferrers()).containsExactly(inferrer);
        assertThat(rankingSpec.getEntityLabelers())
                .containsExactly(labelerName1, labeler1, labelerName2, labeler2);
        assertThat(parcelled).isNotSameInstanceAs(rankingSpec);
        assertThat(parcelled).isEqualTo(rankingSpec);
    }

    @Test
    public void testRankingSpec_predefined() {
        int featureKey = 1001;
        FeatureSpec featureSpec =
                new FeatureSpec.Builder(
                                new Expression.Builder(Operand.key(FeatureId.FEATURE_SHORTCUT_RANK))
                                        .addUnaryOperation(
                                                new Operator.Builder(Operator.SGN).build())
                                        .build())
                        .build();
        Map<Integer, FeatureSpec> features = Map.of(featureKey, featureSpec);
        Expression scorer =
                new Expression.Builder(Operand.key(featureKey))
                        .addBinaryOperation(
                                new Operator.Builder(Operator.POW).build(),
                                Operand.constant(Feature.doubleFeature(1.5)))
                        .build();
        HeuristicInferrer inferrer = new HeuristicInferrer.Builder().addScorers(scorer).build();
        String labelerName = "test_labeler";
        Expression labeler =
                new Expression.Builder(Operand.key(featureKey))
                        .addUnaryOperation(new Operator.Builder(Operator.PRESENT).build())
                        .build();
        String predefinedSpecName = "test_predefined_spec";

        RankingSpec rankingSpec =
                new RankingSpec.Builder()
                        .setPredefinedSpecName(predefinedSpecName)
                        .setFeatures(features)
                        .addHeuristicInferrers(inferrer)
                        .addEntityLabeler(labelerName, labeler)
                        .build();
        Parcel parcel = Parcel.obtain();
        rankingSpec.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        RankingSpec parcelled = RankingSpec.CREATOR.createFromParcel(parcel);

        assertThat(rankingSpec.getPredefinedSpecName()).isEqualTo(predefinedSpecName);
        assertThat(rankingSpec.getFeatures()).isEmpty();
        assertThat(rankingSpec.getHeuristicInferrers()).isEmpty();
        assertThat(rankingSpec.getEntityLabelers()).isEmpty();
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

    @Test
    public void testRankingSpec_invalid_addNullEntityLabelerName() {
        String labelerName = null;
        Expression expression =
                new Expression.Builder(Operand.key(1001))
                        .addUnaryOperation(new Operator.Builder(Operator.PRESENT).build())
                        .build();

        assertThrows(
                IllegalArgumentException.class,
                () -> new RankingSpec.Builder().addEntityLabeler(labelerName, expression).build());
    }

    @Test
    public void testRankingSpec_invalid_addEmptyEntityLabelerName() {
        String labelerName = "";
        Expression expression =
                new Expression.Builder(Operand.key(1001))
                        .addUnaryOperation(new Operator.Builder(Operator.PRESENT).build())
                        .build();

        assertThrows(
                IllegalArgumentException.class,
                () -> new RankingSpec.Builder().addEntityLabeler(labelerName, expression).build());
    }

    @Test
    public void testRankingSpec_invalid_addNullEntityLabelerExpression() {
        String labelerName = "test_labeler";
        Expression expression = null;

        assertThrows(
                NullPointerException.class,
                () -> new RankingSpec.Builder().addEntityLabeler(labelerName, expression).build());
    }
}
