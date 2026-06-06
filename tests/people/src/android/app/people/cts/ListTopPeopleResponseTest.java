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

import android.app.people.Entity;
import android.app.people.EntityId;
import android.app.people.ListTopPeopleResponse;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import java.util.Arrays;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class ListTopPeopleResponseTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testListTopPeopleResponse_parcel() {
        long requestTimeMillis = 123456789L;
        List<Entity> results =
                Arrays.asList(
                        new Entity.Builder(EntityId.contactId(1L)).build(),
                        new Entity.Builder(EntityId.contactId(2L)).build());

        ListTopPeopleResponse response =
                new ListTopPeopleResponse.Builder()
                        .setRequestTimeMillis(requestTimeMillis)
                        .setResults(results)
                        .build();
        Parcel parcel = Parcel.obtain();
        response.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        ListTopPeopleResponse parcelled = ListTopPeopleResponse.CREATOR.createFromParcel(parcel);

        assertThat(response.getRequestTimeMillis()).isEqualTo(requestTimeMillis);
        assertThat(response.getResults()).containsExactlyElementsIn(results).inOrder();
        assertThat(parcelled).isNotSameInstanceAs(response);
        assertThat(parcelled).isEqualTo(response);
    }

    @Test
    public void testListTopPeopleResponse_invalid_nullResults() {
        assertThrows(
                NullPointerException.class,
                () -> new ListTopPeopleResponse.Builder().setResults(null));
    }
}
