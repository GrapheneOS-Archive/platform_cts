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

package android.ondeviceintelligence.cts.coveragetests;

import static android.app.privatecompute.flags.Flags.FLAG_ENABLE_INTENT_CLASSIFICATION;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.app.ondeviceintelligence.contentprotection.ContentProtectionResponse;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class ContentProtectionResponseTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionResponseMethods_sensitive() {
        long categories =
                ContentProtectionResponse.FLAG_CATEGORY_HEALTH
                        | ContentProtectionResponse.FLAG_CATEGORY_FINANCE;
        ContentProtectionResponse response = ContentProtectionResponse.createSensitive(categories);

        assertThat(response.isSensitive()).isTrue();
        assertThat(response.getDetectedCategories()).isEqualTo(categories);
        assertThat(response.describeContents()).isEqualTo(0);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionResponseMethods_insensitive() {
        ContentProtectionResponse response = ContentProtectionResponse.createInsensitive();

        assertThat(response.isSensitive()).isFalse();
        assertThat(response.getDetectedCategories()).isEqualTo(0L);
        assertThat(response.describeContents()).isEqualTo(0);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionResponse_invalidFactories() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ContentProtectionResponse.createSensitive(0L));
        assertThrows(
                IllegalArgumentException.class,
                () -> ContentProtectionResponse.createSensitive(-1L));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionResponseParceling_sensitive() {
        long categories = ContentProtectionResponse.FLAG_CATEGORY_HEALTH;
        ContentProtectionResponse response = ContentProtectionResponse.createSensitive(categories);

        Parcel parcel = Parcel.obtain();
        response.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        ContentProtectionResponse unparceledResponse =
                ContentProtectionResponse.CREATOR.createFromParcel(parcel);

        assertThat(unparceledResponse.isSensitive()).isEqualTo(response.isSensitive());
        assertThat(unparceledResponse.getDetectedCategories())
                .isEqualTo(response.getDetectedCategories());

        parcel.recycle();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_INTENT_CLASSIFICATION)
    public void testContentProtectionResponseParceling_insensitive() {
        ContentProtectionResponse response = ContentProtectionResponse.createInsensitive();

        Parcel parcel = Parcel.obtain();
        response.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        ContentProtectionResponse unparceledResponse =
                ContentProtectionResponse.CREATOR.createFromParcel(parcel);

        assertThat(unparceledResponse.isSensitive()).isEqualTo(response.isSensitive());
        assertThat(unparceledResponse.getDetectedCategories())
                .isEqualTo(response.getDetectedCategories());

        parcel.recycle();
    }
}
