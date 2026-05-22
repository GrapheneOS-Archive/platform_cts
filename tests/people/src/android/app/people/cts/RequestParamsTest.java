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

import android.accounts.Account;
import android.app.people.EntityId;
import android.app.people.RequestParams;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class RequestParamsTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testRequestParams_parcelMinimal() {
        int targetIdType1 = EntityId.TYPE_CONTACT_ID;
        int targetIdType2 = EntityId.TYPE_SHORTCUT_ID;

        RequestParams params =
                new RequestParams.Builder()
                        .setTargetIdTypes(Arrays.asList(targetIdType1, targetIdType2))
                        .build();
        Parcel parcel = Parcel.obtain();
        params.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        RequestParams parcelled = RequestParams.CREATOR.createFromParcel(parcel);

        assertThat(params.getTargetIdTypes()).containsExactly(targetIdType1, targetIdType2);
        assertThat(params.getTargetLabels()).isEmpty();
        assertThat(params.getMimeTypes()).isEmpty();
        assertThat(params.getAccount()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(params);
        assertThat(parcelled).isEqualTo(params);
    }

    @Test
    public void testRequestParams_parcelFull() {
        int targetIdType1 = EntityId.TYPE_CONTACT_ID;
        String targetLabel1 = "label1";
        String targetLabel2 = "label2";
        String mimeType1 = "text/plain";
        String mimeType2 = "image/jpeg";
        Account account = new Account("name", "type");

        RequestParams params =
                new RequestParams.Builder()
                        .setTargetIdTypes(Arrays.asList(targetIdType1))
                        .setTargetLabels(Arrays.asList(targetLabel1, targetLabel2))
                        .setMimeTypes(Arrays.asList(mimeType1, mimeType2))
                        .setAccount(account)
                        .build();
        Parcel parcel = Parcel.obtain();
        params.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        RequestParams parcelled = RequestParams.CREATOR.createFromParcel(parcel);

        assertThat(params.getTargetIdTypes()).containsExactly(targetIdType1);
        assertThat(params.getTargetLabels()).containsExactly(targetLabel1, targetLabel2);
        assertThat(params.getMimeTypes()).containsExactly(mimeType1, mimeType2);
        assertThat(params.getAccount()).isEqualTo(account);
        assertThat(parcelled).isNotSameInstanceAs(params);
        assertThat(parcelled).isEqualTo(params);
    }

    @Test
    public void testRequestParams_invalid_nullTargetIdTypes() {
        assertThrows(
                NullPointerException.class,
                () -> new RequestParams.Builder().setTargetIdTypes(null).build());
    }

    @Test
    public void testRequestParams_invalid_emptyTargetIdTypes() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new RequestParams.Builder()
                                .setTargetIdTypes(Collections.emptyList())
                                .build());
    }

    @Test
    public void testRequestParams_invalid_nullTargetLabels() {
        assertThrows(
                NullPointerException.class,
                () -> new RequestParams.Builder().setTargetLabels(null));
    }
}
