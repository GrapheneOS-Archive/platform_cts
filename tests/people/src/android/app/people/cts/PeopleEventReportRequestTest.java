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

import android.app.people.EntityId;
import android.app.people.ListTopPeopleResponse;
import android.app.people.PeopleEvent;
import android.app.people.PeopleEventReportRequest;
import android.app.people.PeopleEventSessionId;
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
public class PeopleEventReportRequestTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final int MAX_COLLECTION_SIZE = 2048;

    private static final PeopleEventSessionId DEFAULT_SESSION_ID =
            new PeopleEventSessionId(
                    "test-session-id",
                    new ListTopPeopleResponse.Builder()
                            .setRequestTimeMillis(100L)
                            .setResults(Collections.emptyList())
                            .build());

    @Test
    public void testPeopleEventReportRequest_parcel() {
        EntityId id = EntityId.name("test");
        PeopleEvent.Subject subject = new PeopleEvent.Subject.Builder(id).build();
        PeopleEvent event1 =
                new PeopleEvent.Builder(PeopleEvent.TYPE_SHOW)
                        .setEventTimeMillis(1000L)
                        .setSubjects(Arrays.asList(subject))
                        .build();
        PeopleEvent event2 =
                new PeopleEvent.Builder(PeopleEvent.TYPE_CLICK)
                        .setEventTimeMillis(2000L)
                        .setSubjects(Arrays.asList(subject))
                        .build();

        PeopleEventReportRequest request =
                new PeopleEventReportRequest.Builder(DEFAULT_SESSION_ID)
                        .setEvents(Arrays.asList(event1, event2))
                        .build();

        Parcel parcel = Parcel.obtain();
        request.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        PeopleEventReportRequest parcelled =
                PeopleEventReportRequest.CREATOR.createFromParcel(parcel);

        assertThat(request.getSessionId()).isEqualTo(DEFAULT_SESSION_ID);
        assertThat(request.getEvents()).containsExactly(event1, event2).inOrder();
        assertThat(parcelled).isNotSameInstanceAs(request);
        assertThat(parcelled).isEqualTo(request);
    }

    @Test
    public void testPeopleEventReportRequest_invalid_nullSessionId() {
        assertThrows(NullPointerException.class, () -> new PeopleEventReportRequest.Builder(null));
    }

    @Test
    public void testPeopleEventReportRequest_invalid_nullEvents() {
        assertThrows(
                NullPointerException.class,
                () -> new PeopleEventReportRequest.Builder(DEFAULT_SESSION_ID).setEvents(null));
    }

    @Test
    public void testPeopleEventReportRequest_invalidParcel_nullSessionId() {
        List<PeopleEvent> events =
                Arrays.asList(
                        new PeopleEvent.Builder(PeopleEvent.TYPE_SHOW)
                                .setEventTimeMillis(1000L)
                                .build());

        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(null, 0);
        parcel.writeTypedList(events);
        parcel.setDataPosition(0);

        assertThrows(
                NullPointerException.class,
                () -> PeopleEventReportRequest.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testPeopleEventReportRequest_invalidParcel_tooManyEvents() {
        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(DEFAULT_SESSION_ID, 0);
        parcel.writeInt(MAX_COLLECTION_SIZE + 1);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalStateException.class,
                () -> PeopleEventReportRequest.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testPeopleEventReportRequest_defaultEventsIsEmpty() {
        PeopleEventReportRequest request =
                new PeopleEventReportRequest.Builder(DEFAULT_SESSION_ID).build();

        assertThat(request.getSessionId()).isEqualTo(DEFAULT_SESSION_ID);
        assertThat(request.getEvents()).isEmpty();
    }
}
