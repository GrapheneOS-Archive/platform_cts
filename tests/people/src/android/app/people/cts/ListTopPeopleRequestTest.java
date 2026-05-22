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

import android.app.people.EntityId;
import android.app.people.ListTopPeopleRequest;
import android.app.people.RequestParams;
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
public class ListTopPeopleRequestTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final RequestParams DEFAULT_PARAMS =
            new RequestParams.Builder()
                    .setTargetIdTypes(Arrays.asList(EntityId.TYPE_CONTACT_ID))
                    .build();

    @Test
    public void testListTopPeopleRequest_parcel() {
        int limit = 10;

        ListTopPeopleRequest request =
                new ListTopPeopleRequest.Builder(DEFAULT_PARAMS).setLimit(limit).build();
        Parcel parcel = Parcel.obtain();
        request.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        ListTopPeopleRequest parcelled = ListTopPeopleRequest.CREATOR.createFromParcel(parcel);

        assertThat(request.getParams()).isEqualTo(DEFAULT_PARAMS);
        assertThat(request.getLimit()).isEqualTo(limit);
        assertThat(parcelled).isNotSameInstanceAs(request);
        assertThat(parcelled).isEqualTo(request);
    }

    @Test
    public void testListTopPeopleRequest_invalid_nullParams() {
        assertThrows(NullPointerException.class, () -> new ListTopPeopleRequest.Builder(null));
    }

    @Test
    public void testListTopPeopleRequest_invalid_zeroLimit() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ListTopPeopleRequest.Builder(DEFAULT_PARAMS).setLimit(0));
    }

    @Test
    public void testListTopPeopleRequest_invalid_negativeLimit() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ListTopPeopleRequest.Builder(DEFAULT_PARAMS).setLimit(-1));
    }

    @Test
    public void testListTopPeopleRequest_invalidParcel_nullParams() {
        RequestParams params = null;
        int limit = 10;

        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(params, 0);
        parcel.writeInt(limit);
        parcel.setDataPosition(0);

        assertThrows(
                NullPointerException.class,
                () -> ListTopPeopleRequest.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testListTopPeopleRequest_invalidParcel_zeroLimit() {
        int limit = 0;

        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(DEFAULT_PARAMS, 0);
        parcel.writeInt(limit);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class,
                () -> ListTopPeopleRequest.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testListTopPeopleRequest_invalidParcel_negativeLimit() {
        int limit = -1;

        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(DEFAULT_PARAMS, 0);
        parcel.writeInt(limit);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class,
                () -> ListTopPeopleRequest.CREATOR.createFromParcel(parcel));
    }
}
