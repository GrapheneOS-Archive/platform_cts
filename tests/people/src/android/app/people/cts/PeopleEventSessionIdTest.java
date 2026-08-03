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

import android.app.people.GetPeopleByIdResponse;
import android.app.people.ListTopPeopleResponse;
import android.app.people.PeopleEventSessionId;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import java.util.Collections;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class PeopleEventSessionIdTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testConstructor_ListTopPeopleResponse_nullId() {
        ListTopPeopleResponse response =
                new ListTopPeopleResponse.Builder()
                        .setRequestTimeMillis(100L)
                        .setResults(Collections.emptyList())
                        .build();
        assertThrows(NullPointerException.class, () -> new PeopleEventSessionId(null, response));
    }

    @Test
    public void testConstructor_ListTopPeopleResponse_nullResponse() {
        String id = "test-session-id";
        ListTopPeopleResponse response = null;
        assertThrows(NullPointerException.class, () -> new PeopleEventSessionId(id, response));
    }

    @Test
    public void testConstructor_GetPeopleByIdResponse_nullId() {
        GetPeopleByIdResponse response =
                new GetPeopleByIdResponse.Builder()
                        .setRequestTimeMillis(100L)
                        .setResults(Collections.emptyMap())
                        .build();
        assertThrows(NullPointerException.class, () -> new PeopleEventSessionId(null, response));
    }

    @Test
    public void testConstructor_GetPeopleByIdResponse_nullResponse() {
        String id = "test-session-id";
        GetPeopleByIdResponse response = null;
        assertThrows(NullPointerException.class, () -> new PeopleEventSessionId(id, response));
    }

    @Test
    public void testConstructor_ListTopPeopleResponse_valid() {
        String id = "test-session-id";
        long requestTimeMillis = 100L;
        ListTopPeopleResponse response =
                new ListTopPeopleResponse.Builder()
                        .setRequestTimeMillis(requestTimeMillis)
                        .setResults(Collections.emptyList())
                        .build();
        PeopleEventSessionId sessionId = new PeopleEventSessionId(id, response);

        assertThat(sessionId.getId()).isEqualTo(id);
        assertThat(sessionId.getInferenceTimeMillis()).isEqualTo(requestTimeMillis);
    }

    @Test
    public void testConstructor_GetPeopleByIdResponse_valid() {
        String id = "test-session-id";
        long requestTimeMillis = 100L;
        GetPeopleByIdResponse response =
                new GetPeopleByIdResponse.Builder()
                        .setRequestTimeMillis(requestTimeMillis)
                        .setResults(Collections.emptyMap())
                        .build();
        PeopleEventSessionId sessionId = new PeopleEventSessionId(id, response);

        assertThat(sessionId.getId()).isEqualTo(id);
        assertThat(sessionId.getInferenceTimeMillis()).isEqualTo(requestTimeMillis);
    }

    @Test
    public void testParcelable() {
        String id = "test-session-id";
        long requestTimeMillis = 100L;
        GetPeopleByIdResponse response =
                new GetPeopleByIdResponse.Builder()
                        .setRequestTimeMillis(requestTimeMillis)
                        .setResults(Collections.emptyMap())
                        .build();
        PeopleEventSessionId sessionId = new PeopleEventSessionId(id, response);

        Parcel parcel = Parcel.obtain();
        sessionId.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        PeopleEventSessionId parcelled = PeopleEventSessionId.CREATOR.createFromParcel(parcel);

        assertThat(parcelled).isNotSameInstanceAs(sessionId);
        assertThat(parcelled).isEqualTo(sessionId);
    }
}
