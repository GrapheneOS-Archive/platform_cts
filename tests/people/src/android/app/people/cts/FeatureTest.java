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

package android.app.people.cts;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import android.app.people.Feature;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.google.common.truth.Correspondence;

import java.util.Arrays;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class FeatureTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final Correspondence<byte[], byte[]> BYTES_CORRESPONDENCE =
            Correspondence.from(
                    (actual, expected) -> Arrays.equals(actual, expected), "byte arrays equal");

    @Test
    public void testFeature_booleanFeature_checkNotNull() throws Exception {
        List<Boolean> valueList = null;
        boolean[] valueArray = null;

        assertThrows(NullPointerException.class, () -> Feature.booleanFeature(valueList));
        assertThrows(NullPointerException.class, () -> Feature.booleanFeature(valueArray));
    }

    @Test
    public void testFeature_booleanFeature_varArg() throws Exception {
        Feature feature = Feature.booleanFeature(true, false);

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_BOOLEAN);
        assertThat(feature.getBooleanValues()).containsExactly(true, false).inOrder();
        assertThat(feature.getLongValues()).isEmpty();
        assertThat(feature.getDoubleValues()).isEmpty();
        assertThat(feature.getStringValues()).isEmpty();
        assertThat(feature.getBytesValues()).isEmpty();
        assertThat(parcelled).isNotSameInstanceAs(feature);
        assertThat(parcelled).isEqualTo(feature);
    }

    @Test
    public void testFeature_booleanFeature_listArg() throws Exception {
        List<Boolean> values = Arrays.asList(true, false);
        Feature feature = Feature.booleanFeature(values);

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_BOOLEAN);
        assertThat(feature.getBooleanValues()).containsExactlyElementsIn(values).inOrder();
        assertThat(feature.getLongValues()).isEmpty();
        assertThat(feature.getDoubleValues()).isEmpty();
        assertThat(feature.getStringValues()).isEmpty();
        assertThat(feature.getBytesValues()).isEmpty();
        assertThat(parcelled).isNotSameInstanceAs(feature);
        assertThat(parcelled).isEqualTo(feature);
    }

    @Test
    public void testFeature_longFeature_checkNotNull() throws Exception {
        List<Long> valueList = null;
        long[] valueArray = null;

        assertThrows(NullPointerException.class, () -> Feature.longFeature(valueList));
        assertThrows(NullPointerException.class, () -> Feature.longFeature(valueArray));
    }

    @Test
    public void testFeature_longFeature_varArg() throws Exception {
        Feature feature = Feature.longFeature(1L, 2L);

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_LONG);
        assertThat(feature.getBooleanValues()).isEmpty();
        assertThat(feature.getLongValues()).containsExactly(1L, 2L).inOrder();
        assertThat(feature.getDoubleValues()).isEmpty();
        assertThat(feature.getStringValues()).isEmpty();
        assertThat(feature.getBytesValues()).isEmpty();
        assertThat(parcelled).isNotSameInstanceAs(feature);
        assertThat(parcelled).isEqualTo(feature);
    }

    @Test
    public void testFeature_longFeature_listArg() throws Exception {
        List<Long> values = Arrays.asList(1L, 2L);
        Feature feature = Feature.longFeature(values);

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_LONG);
        assertThat(feature.getBooleanValues()).isEmpty();
        assertThat(feature.getLongValues()).containsExactlyElementsIn(values).inOrder();
        assertThat(feature.getDoubleValues()).isEmpty();
        assertThat(feature.getStringValues()).isEmpty();
        assertThat(feature.getBytesValues()).isEmpty();
        assertThat(parcelled).isNotSameInstanceAs(feature);
        assertThat(parcelled).isEqualTo(feature);
    }

    @Test
    public void testFeature_doubleFeature_checkNotNull() throws Exception {
        List<Double> valueList = null;
        double[] valueArray = null;

        assertThrows(NullPointerException.class, () -> Feature.doubleFeature(valueList));
        assertThrows(NullPointerException.class, () -> Feature.doubleFeature(valueArray));
    }

    @Test
    public void testFeature_doubleFeature_varArg() throws Exception {
        Feature feature = Feature.doubleFeature(1.1, 2.2);

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_DOUBLE);
        assertThat(feature.getBooleanValues()).isEmpty();
        assertThat(feature.getLongValues()).isEmpty();
        assertThat(feature.getDoubleValues()).containsExactly(1.1, 2.2).inOrder();
        assertThat(feature.getStringValues()).isEmpty();
        assertThat(feature.getBytesValues()).isEmpty();
        assertThat(parcelled).isNotSameInstanceAs(feature);
        assertThat(parcelled).isEqualTo(feature);
    }

    @Test
    public void testFeature_doubleFeature_listArg() throws Exception {
        List<Double> values = Arrays.asList(1.1, 2.2);
        Feature feature = Feature.doubleFeature(values);

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_DOUBLE);
        assertThat(feature.getBooleanValues()).isEmpty();
        assertThat(feature.getLongValues()).isEmpty();
        assertThat(feature.getDoubleValues()).containsExactlyElementsIn(values).inOrder();
        assertThat(feature.getStringValues()).isEmpty();
        assertThat(feature.getBytesValues()).isEmpty();
        assertThat(parcelled).isNotSameInstanceAs(feature);
        assertThat(parcelled).isEqualTo(feature);
    }

    @Test
    public void testFeature_stringFeature_checkNotNull() throws Exception {
        List<String> valueList = null;
        String[] valueArray = null;

        assertThrows(NullPointerException.class, () -> Feature.stringFeature(valueList));
        assertThrows(NullPointerException.class, () -> Feature.stringFeature(valueArray));
    }

    @Test
    public void testFeature_stringFeature_varArg() throws Exception {
        Feature feature = Feature.stringFeature("a", "b");

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_STRING);
        assertThat(feature.getBooleanValues()).isEmpty();
        assertThat(feature.getLongValues()).isEmpty();
        assertThat(feature.getDoubleValues()).isEmpty();
        assertThat(feature.getStringValues()).containsExactly("a", "b").inOrder();
        assertThat(feature.getBytesValues()).isEmpty();
        assertThat(parcelled).isNotSameInstanceAs(feature);
        assertThat(parcelled).isEqualTo(feature);
    }

    @Test
    public void testFeature_stringFeature_listArg() throws Exception {
        List<String> values = Arrays.asList("a", "b");
        Feature feature = Feature.stringFeature(values);

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_STRING);
        assertThat(feature.getBooleanValues()).isEmpty();
        assertThat(feature.getLongValues()).isEmpty();
        assertThat(feature.getDoubleValues()).isEmpty();
        assertThat(feature.getStringValues()).containsExactlyElementsIn(values).inOrder();
        assertThat(feature.getBytesValues()).isEmpty();
        assertThat(parcelled).isNotSameInstanceAs(feature);
        assertThat(parcelled).isEqualTo(feature);
    }

    @Test
    public void testFeature_bytesFeature_checkNotNull() throws Exception {
        List<byte[]> valueList = null;
        byte[][] valueArray = null;

        assertThrows(NullPointerException.class, () -> Feature.bytesFeature(valueList));
        assertThrows(NullPointerException.class, () -> Feature.bytesFeature(valueArray));
    }

    @Test
    public void testFeature_bytesFeature_varArg() throws Exception {
        Feature feature = Feature.bytesFeature(new byte[] {1, 2}, new byte[] {3, 4});

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_BYTES);
        assertThat(feature.getBooleanValues()).isEmpty();
        assertThat(feature.getLongValues()).isEmpty();
        assertThat(feature.getDoubleValues()).isEmpty();
        assertThat(feature.getStringValues()).isEmpty();
        assertThat(feature.getBytesValues())
                .comparingElementsUsing(BYTES_CORRESPONDENCE)
                .containsExactly(new byte[] {1, 2}, new byte[] {3, 4})
                .inOrder();
        assertThat(parcelled.getKind()).isEqualTo(Feature.KIND_BYTES);
        assertThat(parcelled.getBooleanValues()).isEmpty();
        assertThat(parcelled.getLongValues()).isEmpty();
        assertThat(parcelled.getDoubleValues()).isEmpty();
        assertThat(parcelled.getStringValues()).isEmpty();
        assertThat(parcelled.getBytesValues())
                .comparingElementsUsing(BYTES_CORRESPONDENCE)
                .containsExactly(new byte[] {1, 2}, new byte[] {3, 4})
                .inOrder();
    }

    @Test
    public void testFeature_bytesFeature_listArg() throws Exception {
        List<byte[]> values = Arrays.asList(new byte[] {1, 2}, new byte[] {3, 4});
        Feature feature = Feature.bytesFeature(values);

        Parcel parcel = Parcel.obtain();
        feature.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Feature parcelled = Feature.CREATOR.createFromParcel(parcel);

        assertThat(feature.getKind()).isEqualTo(Feature.KIND_BYTES);
        assertThat(feature.getBooleanValues()).isEmpty();
        assertThat(feature.getLongValues()).isEmpty();
        assertThat(feature.getDoubleValues()).isEmpty();
        assertThat(feature.getStringValues()).isEmpty();
        assertThat(feature.getBytesValues())
                .comparingElementsUsing(BYTES_CORRESPONDENCE)
                .containsExactlyElementsIn(values)
                .inOrder();
        assertThat(parcelled.getKind()).isEqualTo(Feature.KIND_BYTES);
        assertThat(parcelled.getBooleanValues()).isEmpty();
        assertThat(parcelled.getLongValues()).isEmpty();
        assertThat(parcelled.getDoubleValues()).isEmpty();
        assertThat(parcelled.getStringValues()).isEmpty();
        assertThat(parcelled.getBytesValues())
                .comparingElementsUsing(BYTES_CORRESPONDENCE)
                .containsExactlyElementsIn(values)
                .inOrder();
    }
}
