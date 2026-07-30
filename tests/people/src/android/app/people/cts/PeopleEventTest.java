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

import android.app.people.EntityId;
import android.app.people.PeopleEvent;
import android.app.people.flags.Flags;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import java.util.Arrays;
import java.util.Map;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class PeopleEventTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final int MAX_COLLECTION_SIZE = 2048;

    @Test
    public void testSubjectBuilder_nullId() {
        assertThrows(NullPointerException.class, () -> new PeopleEvent.Subject.Builder(null));
    }

    @Test
    public void testSubject_invalidParcel() {
        EntityId id = null;
        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(id, 0);
        parcel.writeInt(0);
        parcel.setDataPosition(0);
        assertThrows(
                NullPointerException.class,
                () -> PeopleEvent.Subject.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testSubject_invalidParcelPositionMapTooLarge() {
        EntityId id = EntityId.name("test");
        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(id, 0);
        parcel.writeInt(MAX_COLLECTION_SIZE + 1); // posSize
        parcel.setDataPosition(0);
        assertThrows(
                IllegalStateException.class,
                () -> PeopleEvent.Subject.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testSubject_valid() {
        EntityId id = EntityId.name("test");
        Map<Integer, Integer> position =
                Map.of(PeopleEvent.POSITION_ROW, 1, PeopleEvent.POSITION_COLUMN, 2);
        PeopleEvent.Subject subject =
                new PeopleEvent.Subject.Builder(id).setPosition(position).build();

        Parcel parcel = Parcel.obtain();
        subject.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        PeopleEvent.Subject parcelled = PeopleEvent.Subject.CREATOR.createFromParcel(parcel);

        assertThat(subject.getId()).isEqualTo(id);
        assertThat(subject.getPosition()).isEqualTo(position);

        assertThat(parcelled).isNotSameInstanceAs(subject);
        assertThat(parcelled).isEqualTo(subject);
    }

    @Test
    public void testSubject_default() {
        EntityId id = EntityId.name("test");
        PeopleEvent.Subject subject = new PeopleEvent.Subject.Builder(id).build();

        Parcel parcel = Parcel.obtain();
        subject.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        PeopleEvent.Subject parcelled = PeopleEvent.Subject.CREATOR.createFromParcel(parcel);

        assertThat(subject.getId()).isEqualTo(id);
        assertThat(subject.getPosition()).isEmpty();

        assertThat(parcelled).isNotSameInstanceAs(subject);
        assertThat(parcelled).isEqualTo(subject);
    }

    @Test
    public void testPeopleEventBuilder_nullSubjects() {
        assertThrows(
                NullPointerException.class,
                () -> new PeopleEvent.Builder(PeopleEvent.TYPE_SHOW).setSubjects(null));
    }

    @Test
    public void testPeopleEvent_invalidParcelNullSubject() {
        Parcel parcel = Parcel.obtain();
        parcel.writeInt(PeopleEvent.TYPE_SHOW);
        parcel.writeLong(12345L);
        parcel.writeInt(1); // list size
        parcel.writeInt(0); // null subject
        parcel.setDataPosition(0);

        assertThrows(
                NullPointerException.class, () -> PeopleEvent.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testPeopleEvent_invalidParcelTooManySubjects() {
        Parcel parcel = Parcel.obtain();
        parcel.writeInt(PeopleEvent.TYPE_SHOW);
        parcel.writeLong(12345L);
        parcel.writeInt(MAX_COLLECTION_SIZE + 1); // list size exceeds MAX_COLLECTION_SIZE
        parcel.setDataPosition(0);

        assertThrows(
                IllegalStateException.class, () -> PeopleEvent.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testPeopleEvent_valid() {
        EntityId id = EntityId.name("test");
        PeopleEvent.Subject subject = new PeopleEvent.Subject.Builder(id).build();
        long eventTimeMillis = 123456789L;
        PeopleEvent event =
                new PeopleEvent.Builder(PeopleEvent.TYPE_CLICK)
                        .setEventTimeMillis(eventTimeMillis)
                        .setSubjects(Arrays.asList(subject))
                        .build();

        Parcel parcel = Parcel.obtain();
        event.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        PeopleEvent parcelled = PeopleEvent.CREATOR.createFromParcel(parcel);

        assertThat(event.getType()).isEqualTo(PeopleEvent.TYPE_CLICK);
        assertThat(event.getEventTimeMillis()).isEqualTo(eventTimeMillis);
        assertThat(event.getSubjects()).containsExactly(subject);

        assertThat(parcelled).isNotSameInstanceAs(event);
        assertThat(parcelled).isEqualTo(event);
    }

    @Test
    public void testPeopleEventBuilder_invalidEventTimeMillis() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new PeopleEvent.Builder(PeopleEvent.TYPE_SHOW).build());
    }

    @Test
    public void testPeopleEvent_invalidParcelEventTimeMillis() {
        Parcel parcel = Parcel.obtain();
        parcel.writeInt(PeopleEvent.TYPE_SHOW);
        parcel.writeLong(0L); // invalid time
        parcel.writeInt(0);
        parcel.setDataPosition(0);

        assertThrows(
                IllegalArgumentException.class, () -> PeopleEvent.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testPeopleEvent_default() {
        long eventTimeMillis = 1000L;
        PeopleEvent event =
                new PeopleEvent.Builder(PeopleEvent.TYPE_SHOW)
                        .setEventTimeMillis(eventTimeMillis)
                        .build();

        Parcel parcel = Parcel.obtain();
        event.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        PeopleEvent parcelled = PeopleEvent.CREATOR.createFromParcel(parcel);

        assertThat(event.getType()).isEqualTo(PeopleEvent.TYPE_SHOW);
        assertThat(event.getEventTimeMillis()).isEqualTo(eventTimeMillis);
        assertThat(event.getSubjects()).isEmpty();

        assertThat(parcelled).isNotSameInstanceAs(event);
        assertThat(parcelled).isEqualTo(event);
    }
}
