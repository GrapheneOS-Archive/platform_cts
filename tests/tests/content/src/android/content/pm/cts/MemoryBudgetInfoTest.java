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

package android.content.pm.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.content.pm.MemoryBudgetInfo;
import android.graphics.Rect;
import android.os.Parcel;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.WindowInsets;
import android.view.WindowMetrics;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

@RunWith(AndroidJUnit4.class)
@AppModeFull
@RequiresFlagsEnabled(android.app.Flags.FLAG_MEMORY_BUDGETS_ENABLED)
public class MemoryBudgetInfoTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testConstructors() {
        MemoryBudgetInfo budget1 = new MemoryBudgetInfo(512L, MemoryBudgetInfo.STATE_FOREGROUND);
        assertThat(budget1.getMaxMb()).isEqualTo(512L);
        assertThat(budget1.getState()).isEqualTo(MemoryBudgetInfo.STATE_FOREGROUND);
        assertThat(budget1.getFeature()).isEqualTo(MemoryBudgetInfo.FEATURE_UNSPECIFIED);
        assertThat(budget1.getAdditionalBytesPerDisplayPixel()).isEqualTo(0L);
        assertThat(budget1.getAdditionalMbPerDensity()).isEqualTo(0L);

        MemoryBudgetInfo budget2 = new MemoryBudgetInfo(256L, MemoryBudgetInfo.STATE_PERCEPTIBLE, 15L, 30L);
        assertThat(budget2.getMaxMb()).isEqualTo(256L);
        assertThat(budget2.getState()).isEqualTo(MemoryBudgetInfo.STATE_PERCEPTIBLE);
        assertThat(budget2.getFeature()).isEqualTo(MemoryBudgetInfo.FEATURE_UNSPECIFIED);
        assertThat(budget2.getAdditionalBytesPerDisplayPixel()).isEqualTo(15L);
        assertThat(budget2.getAdditionalMbPerDensity()).isEqualTo(30L);

        MemoryBudgetInfo budget3 =
                new MemoryBudgetInfo(
                        1024L,
                        MemoryBudgetInfo.STATE_BACKGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        20L,
                        40L);
        assertThat(budget3.getMaxMb()).isEqualTo(1024L);
        assertThat(budget3.getState()).isEqualTo(MemoryBudgetInfo.STATE_BACKGROUND);
        assertThat(budget3.getFeature()).isEqualTo(MemoryBudgetInfo.FEATURE_AUTOMOTIVE);
        assertThat(budget3.getAdditionalBytesPerDisplayPixel()).isEqualTo(20L);
        assertThat(budget3.getAdditionalMbPerDensity()).isEqualTo(40L);
    }

    @Test
    public void testCopyConstructor() {
        MemoryBudgetInfo orig =
                new MemoryBudgetInfo(
                        512L, MemoryBudgetInfo.STATE_FOREGROUND, MemoryBudgetInfo.FEATURE_WATCH, 10L, 25L);

        MemoryBudgetInfo copy = new MemoryBudgetInfo(orig);

        assertThat(orig).isNotSameInstanceAs(copy);
        assertThat(orig.getMaxMb()).isEqualTo(copy.getMaxMb());
        assertThat(orig.getState()).isEqualTo(copy.getState());
        assertThat(orig.getFeature()).isEqualTo(copy.getFeature());
        assertThat(orig.getAdditionalBytesPerDisplayPixel())
                .isEqualTo(copy.getAdditionalBytesPerDisplayPixel());
        assertThat(orig.getAdditionalMbPerDensity()).isEqualTo(copy.getAdditionalMbPerDensity());
        assertThat(orig).isEqualTo(copy);
    }

    @Test
    public void testConstructor_invalidMaxMb_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new MemoryBudgetInfo(0L, MemoryBudgetInfo.STATE_FOREGROUND));

        assertThrows(
                IllegalArgumentException.class,
                () -> new MemoryBudgetInfo(-10L, MemoryBudgetInfo.STATE_FOREGROUND));

        assertThrows(
                IllegalArgumentException.class,
                () -> new MemoryBudgetInfo(MemoryBudgetInfo.MAX_MAXMB + 1L, MemoryBudgetInfo.STATE_FOREGROUND));
    }

    @Test
    public void testConstructor_invalidAdditionalBytesPerDisplayPixel_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new MemoryBudgetInfo(512L, MemoryBudgetInfo.STATE_FOREGROUND, -1L, 0L));

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new MemoryBudgetInfo(
                                512L,
                                MemoryBudgetInfo.STATE_FOREGROUND,
                                MemoryBudgetInfo.MAX_ADDITIONAL_BYTES_PER_DISPLAY_PIXEL + 1L,
                                0L));
    }

    @Test
    public void testConstructor_invalidAdditionalMbPerDensity_throwsException() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new MemoryBudgetInfo(512L, MemoryBudgetInfo.STATE_FOREGROUND, 0L, -1L));

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new MemoryBudgetInfo(
                                512L,
                                MemoryBudgetInfo.STATE_FOREGROUND,
                                0L,
                                MemoryBudgetInfo.MAX_ADDITIONAL_MB_PER_DENSITY + 1L));
    }

    @Test
    public void testCalculateBudgetInBytes() {
        MemoryBudgetInfo budget =
                new MemoryBudgetInfo(
                        100L,
                        MemoryBudgetInfo.STATE_FOREGROUND,
                        MemoryBudgetInfo.FEATURE_UNSPECIFIED,
                        2L,
                        10L);

        Rect bounds = new Rect(0, 0, 1000, 2000);
        WindowMetrics wm = new WindowMetrics(bounds, WindowInsets.CONSUMED, 2.0f);

        long expectedBytes =
                100L * 1024 * 1024L + 2L * (1000L * 2000L) + (long) (10L * 2.0f * 1024 * 1024L);

        assertThat(budget.calculateBudgetInBytes(wm)).isEqualTo(expectedBytes);
    }

    @Test
    public void testParceling() {
        MemoryBudgetInfo orig =
                new MemoryBudgetInfo(
                        768L,
                        MemoryBudgetInfo.STATE_PERCEPTIBLE,
                        MemoryBudgetInfo.FEATURE_LEANBACK,
                        5L,
                        12L);

        Parcel parcel = Parcel.obtain();
        try {
            orig.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            MemoryBudgetInfo fromParcel = MemoryBudgetInfo.CREATOR.createFromParcel(parcel);

            assertThat(fromParcel).isNotNull();
            assertThat(orig.getMaxMb()).isEqualTo(fromParcel.getMaxMb());
            assertThat(orig.getState()).isEqualTo(fromParcel.getState());
            assertThat(orig.getFeature()).isEqualTo(fromParcel.getFeature());
            assertThat(orig.getAdditionalBytesPerDisplayPixel())
                    .isEqualTo(fromParcel.getAdditionalBytesPerDisplayPixel());
            assertThat(orig.getAdditionalMbPerDensity())
                    .isEqualTo(fromParcel.getAdditionalMbPerDensity());
            assertThat(orig).isEqualTo(fromParcel);
            assertThat(fromParcel.describeContents()).isEqualTo(0);
        } finally {
            parcel.recycle();
        }
    }

    @Test
    public void testCreatorNewArray() {
        MemoryBudgetInfo[] array = MemoryBudgetInfo.CREATOR.newArray(5);
        assertThat(array).isNotNull();
        assertThat(array.length).isEqualTo(5);
        for (MemoryBudgetInfo budget : array) {
            assertThat(budget).isNull();
        }
    }

    @Test
    public void testEqualsAndHashCode() {
        MemoryBudgetInfo budget1 =
                new MemoryBudgetInfo(
                        512L,
                        MemoryBudgetInfo.STATE_FOREGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        10L,
                        20L);
        MemoryBudgetInfo budget2 =
                new MemoryBudgetInfo(
                        512L,
                        MemoryBudgetInfo.STATE_FOREGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        10L,
                        20L);
        MemoryBudgetInfo budgetDiffMaxMb =
                new MemoryBudgetInfo(
                        256L,
                        MemoryBudgetInfo.STATE_FOREGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        10L,
                        20L);
        MemoryBudgetInfo budgetDiffState =
                new MemoryBudgetInfo(
                        512L,
                        MemoryBudgetInfo.STATE_BACKGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        10L,
                        20L);
        MemoryBudgetInfo budgetDiffFeature =
                new MemoryBudgetInfo(
                        512L, MemoryBudgetInfo.STATE_FOREGROUND, MemoryBudgetInfo.FEATURE_WATCH, 10L, 20L);
        MemoryBudgetInfo budgetDiffAdditionalBytesPerDisplayPixel =
                new MemoryBudgetInfo(
                        512L,
                        MemoryBudgetInfo.STATE_FOREGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        20L,
                        20L);
        MemoryBudgetInfo budgetDiffAdditionalMbPerDensity =
                new MemoryBudgetInfo(
                        512L,
                        MemoryBudgetInfo.STATE_FOREGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        10L,
                        10L);

        assertThat(budget1).isEqualTo(budget2);
        assertThat(budget1.hashCode()).isEqualTo(budget2.hashCode());

        assertThat(budget1).isNotNull();

        assertThat(budget1).isNotEqualTo(budgetDiffMaxMb);
        assertThat(budget1).isNotEqualTo(budgetDiffState);
        assertThat(budget1).isNotEqualTo(budgetDiffFeature);
        assertThat(budget1).isNotEqualTo(budgetDiffAdditionalBytesPerDisplayPixel);
        assertThat(budget1).isNotEqualTo(budgetDiffAdditionalMbPerDensity);
    }

    @Test
    public void testToString() {
        MemoryBudgetInfo budget =
                new MemoryBudgetInfo(
                        512L,
                        MemoryBudgetInfo.STATE_FOREGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        10L,
                        20L);
        String str = budget.toString();

        assertThat(str).contains("maxMb=512");
        assertThat(str).contains("state=foreground");
        assertThat(str).contains("feature=automotive");
        assertThat(str).contains("additionalBytesPerDisplayPixel=10");
        assertThat(str).contains("additionalMbPerDensity=20");
    }

    @Test
    public void testSupportedFeature() {
        assertThat(MemoryBudgetInfo.supportedFeature(MemoryBudgetInfo.FEATURE_UNSPECIFIED)).isTrue();
        assertThat(MemoryBudgetInfo.supportedFeature(MemoryBudgetInfo.FEATURE_AUTOMOTIVE)).isTrue();
        assertThat(MemoryBudgetInfo.supportedFeature(MemoryBudgetInfo.FEATURE_LEANBACK)).isTrue();
        assertThat(MemoryBudgetInfo.supportedFeature(MemoryBudgetInfo.FEATURE_WATCH)).isTrue();
        assertThat(MemoryBudgetInfo.supportedFeature(-1)).isFalse();
        // Some large number that we assume isn't representing any feature yet.
        assertThat(MemoryBudgetInfo.supportedFeature(1000)).isFalse();
    }

    @Test
    public void testAddBudget_replacesDuplicateStateAndFeature() {
        List<MemoryBudgetInfo> budgetList = new ArrayList<>();
        MemoryBudgetInfo initial =
                new MemoryBudgetInfo(
                        512L,
                        MemoryBudgetInfo.STATE_FOREGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        10L,
                        20L);
        MemoryBudgetInfo replacement =
                new MemoryBudgetInfo(
                        1024L,
                        MemoryBudgetInfo.STATE_FOREGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        15L,
                        30L);
        MemoryBudgetInfo distinct =
                new MemoryBudgetInfo(
                        256L,
                        MemoryBudgetInfo.STATE_BACKGROUND,
                        MemoryBudgetInfo.FEATURE_AUTOMOTIVE,
                        5L,
                        10L);

        MemoryBudgetInfo.addBudget(budgetList, initial);
        MemoryBudgetInfo.addBudget(budgetList, distinct);
        assertThat(budgetList.size()).isEqualTo(2);

        MemoryBudgetInfo.addBudget(budgetList, replacement);
        assertThat(budgetList.size()).isEqualTo(2);
        assertThat(budgetList).contains(replacement);
        assertThat(budgetList).contains(distinct);
        assertThat(budgetList).doesNotContain(initial);
    }

    @Test
    public void testAddBudget_maxBudgetsLimit_throwsException() {
        List<MemoryBudgetInfo> budgetList = new ArrayList<>();
        for (int i = 0; i < MemoryBudgetInfo.MAX_BUDGETS; i++) {
            // Give each budget a distinct state so they aren't removed as duplicates.
            budgetList.add(new MemoryBudgetInfo(100L, i));
        }
        assertThat(budgetList.size()).isEqualTo(MemoryBudgetInfo.MAX_BUDGETS);

        MemoryBudgetInfo extra = new MemoryBudgetInfo(100L, MemoryBudgetInfo.MAX_BUDGETS + 1);
        assertThrows(
                IllegalArgumentException.class, () -> MemoryBudgetInfo.addBudget(budgetList, extra));
    }
}
