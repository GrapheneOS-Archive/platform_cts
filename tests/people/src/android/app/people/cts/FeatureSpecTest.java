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
public class FeatureSpecTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testFeatureSpec_nullFormula() {
        assertThrows(NullPointerException.class, () -> new FeatureSpec.Builder(null));
    }

    @Test
    public void testFeatureSpec_invalidParcel() {
        Expression formula = null;
        Feature defaultFeature = Feature.booleanFeature(Arrays.asList(true));

        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(formula, 0);
        parcel.writeTypedObject(defaultFeature, 0);
        parcel.setDataPosition(0);

        assertThrows(
                NullPointerException.class, () -> FeatureSpec.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testFeatureSpec_valid() {
        Expression formula =
                new Expression.Builder(Operand.key(FeatureId.FEATURE_CONTACT_IS_STARRED))
                        .addBinaryOperation(
                                new Operator.Builder(Operator.EQ).build(),
                                Operand.key(FeatureId.FEATURE_CONTACT_METHOD_IS_PRIMARY))
                        .build();

        FeatureSpec spec = new FeatureSpec.Builder(formula).setDefaultFeature(null).build();
        Parcel parcel = Parcel.obtain();
        spec.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        FeatureSpec parcelled = FeatureSpec.CREATOR.createFromParcel(parcel);

        assertThat(spec.getFormula()).isEqualTo(formula);
        assertThat(spec.getDefaultFeature()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(spec);
        assertThat(parcelled).isEqualTo(spec);
    }
}
