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

package android.provider.cts.people;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.PeopleContract;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

/** Mock directory provider registered in manifest to test out-of-process proxy orchestration. */
public class CtsFakePeopleDirectoryProvider extends ContentProvider {

    public static record FakePerson(
            String displayName,
            String lookupKey,
            String photoUri,
            int capability,
            boolean isKnown,
            String phoneNumber,
            String email,
            String groupLookupKey) {

        public boolean matches(String queryType, String queryVal) {
            if (queryVal == null || queryType == null) return false;
            return switch (queryType) {
                case PeopleContract.Persons.Query.SELECTION_TYPE_LOOKUP_KEY ->
                        queryVal.equals(lookupKey);
                case PeopleContract.Persons.Query.SELECTION_TYPE_PHONE ->
                        queryVal.equals(phoneNumber);
                case PeopleContract.Persons.Query.SELECTION_TYPE_EMAIL -> queryVal.equals(email);
                case PeopleContract.Persons.Query.SELECTION_TYPE_GROUP_LOOKUP_KEY ->
                        queryVal.equals(groupLookupKey);
                default -> false;
            };
        }

        public Object[] toCursorRow(String queryType, String queryVal) {
            return new Object[] {
                displayName, lookupKey, photoUri, capability, isKnown ? 1 : 0, queryType, queryVal
            };
        }
    }

    public static record FakeGroup(String displayName, String lookupKey) {

        public boolean matches(String queryType, String queryVal) {
            if (queryVal == null || queryType == null) return false;
            return switch (queryType) {
                case PeopleContract.Groups.Query.SELECTION_TYPE_LOOKUP_KEY ->
                        queryVal.equals(lookupKey);
                default -> false;
            };
        }

        public Object[] toCursorRow(String queryType, String queryVal) {
            return new Object[] {displayName, lookupKey, queryType, queryVal};
        }
    }

    private static final List<FakePerson> sPersons = new CopyOnWriteArrayList<>();
    private static final List<FakeGroup> sGroups = new CopyOnWriteArrayList<>();
    public static volatile CountDownLatch sQueryLatch = null;

    public static final FakePerson DEFAULT_PERSON_1 =
            new FakePerson(
                    "CTS Integrated Person 1",
                    "cts_person_valid",
                    "https://cts.example.com/photos/1.jpg",
                    3,
                    true,
                    "555-1234",
                    "cts@android.com",
                    "cts_group_valid");

    public static final FakePerson DEFAULT_PERSON = DEFAULT_PERSON_1;

    public static final FakePerson DEFAULT_PERSON_2 =
            new FakePerson(
                    "CTS Integrated Person 2",
                    "cts_person_valid_2",
                    "https://cts.example.com/photos/2.jpg",
                    3,
                    true,
                    "555-5678",
                    "cts2@android.com",
                    "cts_group_valid_2");

    public static final FakePerson DEFAULT_PERSON_3 =
            new FakePerson(
                    "CTS Integrated Person 3",
                    "cts_person_valid_3",
                    "https://cts.example.com/photos/3.jpg",
                    3,
                    true,
                    "555-9012",
                    "cts3@android.com",
                    "cts_group_valid_3");

    public static final FakePerson DEFAULT_PERSON_4 =
            new FakePerson(
                    "CTS Integrated Person 4",
                    "cts_person_valid_4",
                    "https://cts.example.com/photos/4.jpg",
                    3,
                    true,
                    "555-3456",
                    "cts4@android.com",
                    "cts_group_valid_4");

    public static final FakeGroup DEFAULT_GROUP_1 =
            new FakeGroup("CTS Integrated Person 1", "cts_group_valid");

    public static final FakeGroup DEFAULT_GROUP = DEFAULT_GROUP_1;

    public static final FakeGroup DEFAULT_GROUP_2 =
            new FakeGroup("CTS Integrated Person 2", "cts_group_valid_2");

    public static final FakeGroup DEFAULT_GROUP_3 =
            new FakeGroup("CTS Integrated Person 3", "cts_group_valid_3");

    public static final FakeGroup DEFAULT_GROUP_4 =
            new FakeGroup("CTS Integrated Person 4", "cts_group_valid_4");


    private static final String[] PERSON_PROJECTION = {
        PeopleContract.Persons.DISPLAY_NAME,
        PeopleContract.Persons.LOOKUP_KEY,
        PeopleContract.Persons.PHOTO_URI,
        PeopleContract.Persons.CAPABILITY,
        PeopleContract.Persons.IS_KNOWN,
        PeopleContract.QUERY_ARG_SELECTION_TYPE,
        PeopleContract.QUERY_ARG_SELECTION_VALUE
    };

    private static final String[] GROUP_PROJECTION = {
        PeopleContract.Groups.DISPLAY_NAME,
        PeopleContract.Groups.LOOKUP_KEY,
        PeopleContract.QUERY_ARG_SELECTION_TYPE,
        PeopleContract.QUERY_ARG_SELECTION_VALUE
    };

    public static void registerPerson(FakePerson person) {
        sPersons.add(person);
    }

    public static void registerGroup(FakeGroup group) {
        sGroups.add(group);
    }

    public static FakePerson registerUniquePerson(String suffix) {
        return registerUniquePerson(suffix, suffix, true);
    }

    public static FakePerson registerUniquePerson(String suffix, boolean isKnown) {
        return registerUniquePerson(suffix, suffix, isKnown);
    }

    public static FakePerson registerUniquePerson(String suffix, String phoneSuffix) {
        return registerUniquePerson(suffix, phoneSuffix, true);
    }

    public static FakePerson registerUniquePerson(
            String suffix, String phoneSuffix, boolean isKnown) {
        FakePerson person =
                new FakePerson(
                        "CTS Person " + suffix,
                        "cts_person_" + suffix,
                        "https://cts.example.com/photos/" + suffix + ".jpg",
                        3,
                        isKnown,
                        "555-" + phoneSuffix,
                        suffix + "@android.com",
                        "cts_group_" + suffix);
        registerPerson(person);
        return person;
    }

    public static FakeGroup registerUniqueGroup(String suffix) {
        FakeGroup group = new FakeGroup("CTS Group " + suffix, "cts_group_" + suffix);
        registerGroup(group);
        return group;
    }

    public static void clearPersons() {
        sPersons.clear();
    }

    public static void clearGroups() {
        sGroups.clear();
    }

    public static List<FakePerson> getPersons() {
        return sPersons;
    }

    public static List<FakeGroup> getGroups() {
        return sGroups;
    }

    public static void reset() {
        sPersons.clear();
        sGroups.clear();
        sQueryLatch = null;

        sPersons.add(DEFAULT_PERSON_1);
        sPersons.add(DEFAULT_PERSON_2);
        sPersons.add(DEFAULT_PERSON_3);
        sPersons.add(DEFAULT_PERSON_4);
        sGroups.add(DEFAULT_GROUP_1);
        sGroups.add(DEFAULT_GROUP_2);
        sGroups.add(DEFAULT_GROUP_3);
        sGroups.add(DEFAULT_GROUP_4);
    }

    @Override
    public boolean onCreate() {
        reset();
        return true;
    }

    @Override
    public Cursor query(
            Uri uri, String[] projection, Bundle queryArgs, CancellationSignal cancellationSignal) {
        if (sQueryLatch != null) {
            sQueryLatch.countDown();
        }
        if (queryArgs == null) return null;

        ArrayList<Bundle> queries =
                queryArgs.getParcelableArrayList(PeopleContract.QUERY_ARG_QUERIES, Bundle.class);
        if (queries == null || queries.isEmpty()) return null;

        boolean isGroup = uri.getPath() != null && uri.getPath().startsWith("/groups");
        MatrixCursor cursor = new MatrixCursor(isGroup ? GROUP_PROJECTION : PERSON_PROJECTION);

        for (Bundle request : queries) {
            String type = request.getString(PeopleContract.QUERY_ARG_SELECTION_TYPE);
            String[] values = request.getStringArray(PeopleContract.QUERY_ARG_SELECTION_VALUE);
            if (type == null || values == null) continue;

            for (String val : values) {
                if (isGroup) {
                    for (FakeGroup group : sGroups) {
                        if (group.matches(type, val)) {
                            cursor.addRow(group.toCursorRow(type, val));
                        }
                    }
                } else {
                    for (FakePerson person : sPersons) {
                        if (person.matches(type, val)) {
                            cursor.addRow(person.toCursorRow(type, val));
                        }
                    }
                }
            }
        }

        return cursor;
    }

    @Override
    public Cursor query(
            Uri uri,
            String[] projection,
            String selection,
            String[] selectionArgs,
            String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
