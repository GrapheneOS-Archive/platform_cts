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
import android.app.people.GetPeopleByIdRequest;
import android.app.people.RequestParams;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class GetPeopleByIdRequestTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final int MAX_NUM_KEYS = 2048;
    private static final RequestParams DEFAULT_PARAMS =
            new RequestParams.Builder()
                    .setTargetIdTypes(Arrays.asList(EntityId.TYPE_CONTACT_ID))
                    .build();

    @Test
    public void testGetPeopleByIdRequest_parcel() {
        List<EntityId> keys =
                Arrays.asList(EntityId.contactId(1L), EntityId.emailAddress("test@test.com"));

        GetPeopleByIdRequest request =
                new GetPeopleByIdRequest.Builder(DEFAULT_PARAMS).setKeys(keys).build();
        Parcel parcel = Parcel.obtain();
        request.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        GetPeopleByIdRequest parcelled = GetPeopleByIdRequest.CREATOR.createFromParcel(parcel);

        assertThat(request.getParams()).isEqualTo(DEFAULT_PARAMS);
        assertThat(request.getKeys())
                .containsExactly(EntityId.contactId(1L), EntityId.emailAddress("test@test.com"));
        assertThat(parcelled).isNotSameInstanceAs(request);
        assertThat(parcelled).isEqualTo(request);
    }

    @Test
    public void testGetPeopleByIdRequest_invalid_nullParams() {
        assertThrows(NullPointerException.class, () -> new GetPeopleByIdRequest.Builder(null));
    }

    @Test
    public void testGetPeopleByIdRequest_invalid_nullKeys() {
        assertThrows(
                NullPointerException.class,
                () -> new GetPeopleByIdRequest.Builder(DEFAULT_PARAMS).setKeys(null));
    }

    @Test
    public void testGetPeopleByIdRequest_invalid_emptyKeys() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new GetPeopleByIdRequest.Builder(DEFAULT_PARAMS)
                                .setKeys(Collections.emptyList())
                                .build());
    }

    @Test
    public void testGetPeopleByIdRequest_invalid_tooManyKeys() {
        List<EntityId> keys = new ArrayList<>();
        for (int i = 0; i < MAX_NUM_KEYS + 1; i++) {
            keys.add(EntityId.contactId(i));
        }

        assertThrows(
                IllegalArgumentException.class,
                () -> new GetPeopleByIdRequest.Builder(DEFAULT_PARAMS).setKeys(keys).build());
    }

    @Test
    public void testGetPeopleByIdRequest_invalidParcel_nullParams() {
        RequestParams params = null;
        List<EntityId> keys = Arrays.asList(EntityId.contactId(1L));

        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(params, 0);
        parcel.writeTypedList(keys, 0);
        parcel.setDataPosition(0);

        assertThrows(
                NullPointerException.class,
                () -> GetPeopleByIdRequest.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testGetPeopleByIdRequest_invalidParcel_emptyKeys() {
        List<EntityId> keys = Collections.emptyList();

        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(DEFAULT_PARAMS, 0);
        parcel.writeTypedList(keys, 0);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class,
                () -> GetPeopleByIdRequest.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testGetPeopleByIdRequest_invalidParcel_tooManyKeys() {
        List<EntityId> keys = new ArrayList<>();
        for (int i = 0; i < MAX_NUM_KEYS + 1; i++) {
            keys.add(EntityId.contactId(i));
        }

        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(DEFAULT_PARAMS, 0);
        parcel.writeTypedList(keys, 0);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class,
                () -> GetPeopleByIdRequest.CREATOR.createFromParcel(parcel));
    }
}
