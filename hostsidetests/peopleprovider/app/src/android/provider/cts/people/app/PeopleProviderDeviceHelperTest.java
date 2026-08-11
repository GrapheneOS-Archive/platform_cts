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

package android.provider.cts.people.app;

import static android.provider.Flags.FLAG_ENABLE_PEOPLE_CONTRACT;

import static com.google.common.truth.Truth.assertThat;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.PeopleContract;

import android.provider.cts.people.CtsFakePeopleDirectoryProvider;
import android.provider.cts.people.CtsFakePeopleDirectoryProvider.FakePerson;
import android.provider.cts.people.PeopleContract_BaseTest;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.google.common.base.Preconditions;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class PeopleProviderDeviceHelperTest extends PeopleContract_BaseTest {

    private static final String DIRECTORY_AUTHORITY =
            "android.provider.cts.people.app.peopledirectory";

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
    }

    @After
    @Override
    public void tearDown() throws Exception {
        super.tearDown();
    }

    @Override
    protected String getTargetAuthority() {
        return DIRECTORY_AUTHORITY;
    }

    private String getAppPackageName() {
        Context context = ApplicationProvider.getApplicationContext();
        return context.getPackageName();
    }

    private void notifyAndAwait(Bundle queryArgs) {
        boolean success =
                PeopleContract.Directory.notifyChange(
                        ApplicationProvider.getApplicationContext(),
                        PeopleContract.Persons.CONTENT_URI,
                        queryArgs,
                        null);
        Preconditions.checkState(success, "notifyChange failed");
        // Sleep to ensure the JobScheduler job is scheduled
        SystemClock.sleep(1500);
    }

    private ExpectedPersonRow createExpectedRow(
            FakePerson person, String selectionType, String selectionValue) {
        return ExpectedPersonRow.fromPerson(
                person, selectionType, selectionValue, DIRECTORY_AUTHORITY, getAppPackageName());
    }

    // --- ACTION BLOCKS (Prep & Notify) ---

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void actionPrep_lookupKey() {
        String targetPkg = getAppPackageName();
        FakePerson person = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(targetPkg, List.of(person.lookupKey()))
                        .build();
        notifyAndAwait(queryArgs);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void actionPrep_phone() {
        String targetPkg = getAppPackageName();
        FakePerson person = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(targetPkg, List.of(person.phoneNumber()))
                        .build();
        notifyAndAwait(queryArgs);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void actionPrep_email() {
        String targetPkg = getAppPackageName();
        FakePerson person = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addEmailQuery(targetPkg, List.of(person.email()))
                        .build();
        notifyAndAwait(queryArgs);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void actionPrep_groupLookupKey() {
        String targetPkg = getAppPackageName();
        FakePerson person = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addGroupQuery(targetPkg, List.of(person.groupLookupKey()))
                        .build();
        notifyAndAwait(queryArgs);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void actionPrep_multipleValidQueries() {
        String targetPkg = getAppPackageName();
        FakePerson person1 = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;
        FakePerson person2 = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_2;
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(targetPkg, List.of(person1.phoneNumber()))
                        .addPhoneQuery(targetPkg, List.of(person2.phoneNumber()))
                        .build();
        notifyAndAwait(queryArgs);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void actionPrep_requestRefresh() throws Exception {
        waitForDiscovery();
        Context context = ApplicationProvider.getApplicationContext();
        ContentResolver resolver = context.getContentResolver();

        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        "android.permission.READ_CONTACTS",
                        "android.permission.WRITE_CONTACTS",
                        "android.permission.MANAGE_CONTACTS",
                        "android.permission.READ_CALL_LOG",
                        "android.permission.WRITE_CALL_LOG");
        try {
            // Insert local contact with DEFAULT_PERSON_3's email
            ContentValues rawContactValues = new ContentValues();
            rawContactValues.put(ContactsContract.RawContacts.ACCOUNT_NAME, "cts_account");
            rawContactValues.put(ContactsContract.RawContacts.ACCOUNT_TYPE, "cts_account_type");
            Uri rawContactUri =
                    resolver.insert(ContactsContract.RawContacts.CONTENT_URI, rawContactValues);
            assertThat(rawContactUri).isNotNull();
            long rawContactId = ContentUris.parseId(rawContactUri);

            ContentValues emailValues = new ContentValues();
            emailValues.put(ContactsContract.Data.RAW_CONTACT_ID, rawContactId);
            emailValues.put(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE);
            emailValues.put(
                    ContactsContract.CommonDataKinds.Email.ADDRESS,
                    CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_3.email());
            resolver.insert(ContactsContract.Data.CONTENT_URI, emailValues);

            // Insert call log entry with DEFAULT_PERSON_4's phone number and lookup URI (from
            // setContactUri)
            ContentValues callLogValues = new ContentValues();
            callLogValues.put(
                    CallLog.Calls.NUMBER,
                    CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_4.phoneNumber());
            callLogValues.put(CallLog.Calls.TYPE, CallLog.Calls.INCOMING_TYPE);
            callLogValues.put(CallLog.Calls.DATE, System.currentTimeMillis());
            callLogValues.put(
                    CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
                    getAppPackageName() + "/" + getAppPackageName() + ".TestService");
            callLogValues.put(
                    CallLog.Calls.CACHED_LOOKUP_URI,
                    PeopleContract.Persons.CONTENT_LOOKUP_URI
                            .buildUpon()
                            .appendPath(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_4.lookupKey())
                            .build()
                            .toString());
            resolver.insert(CallLog.Calls.CONTENT_URI, callLogValues);

        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }

        boolean success = PeopleContract.Directory.requestRefresh(context, null);
        assertThat(success).isTrue();
    }

    // --- ASSERTION BLOCKS (Verification) ---

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void assertVerify_lookupKey() {
        String targetPkg = getAppPackageName();
        FakePerson person = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(targetPkg, List.of(person.lookupKey()))
                        .build();

        verifyPersonQueryResult(
                queryArgs,
                createExpectedRow(
                        person,
                        PeopleContract.Persons.Query.SELECTION_TYPE_LOOKUP_KEY,
                        person.lookupKey()));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void assertVerify_phone() {
        String targetPkg = getAppPackageName();
        FakePerson person = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(targetPkg, List.of(person.phoneNumber()))
                        .build();

        verifyPersonQueryResult(
                queryArgs,
                createExpectedRow(
                        person,
                        PeopleContract.Persons.Query.SELECTION_TYPE_PHONE,
                        person.phoneNumber()));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void assertVerify_email() {
        String targetPkg = getAppPackageName();
        FakePerson person = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addEmailQuery(targetPkg, List.of(person.email()))
                        .build();

        verifyPersonQueryResult(
                queryArgs,
                createExpectedRow(
                        person, PeopleContract.Persons.Query.SELECTION_TYPE_EMAIL, person.email()));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void assertVerify_groupLookupKey() {
        String targetPkg = getAppPackageName();
        FakePerson person = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addGroupQuery(targetPkg, List.of(person.groupLookupKey()))
                        .build();

        verifyPersonQueryResult(
                queryArgs,
                createExpectedRow(
                        person,
                        PeopleContract.Persons.Query.SELECTION_TYPE_GROUP_LOOKUP_KEY,
                        person.groupLookupKey()));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void assertVerify_multipleValidQueries() {
        String targetPkg = getAppPackageName();
        FakePerson person1 = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_1;
        FakePerson person2 = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_2;

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(targetPkg, List.of(person1.phoneNumber()))
                        .addPhoneQuery(targetPkg, List.of(person2.phoneNumber()))
                        .build();

        verifyPersonQueryResult(
                queryArgs,
                createExpectedRow(
                        person1,
                        PeopleContract.Persons.Query.SELECTION_TYPE_PHONE,
                        person1.phoneNumber()),
                createExpectedRow(
                        person2,
                        PeopleContract.Persons.Query.SELECTION_TYPE_PHONE,
                        person2.phoneNumber()));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void assertVerify_requestRefresh() {
        String targetPkg = getAppPackageName();
        FakePerson person3 = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_3;
        FakePerson person4 = CtsFakePeopleDirectoryProvider.DEFAULT_PERSON_4;

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addEmailQuery(targetPkg, List.of(person3.email()))
                        .addLookupQuery(targetPkg, List.of(person4.lookupKey()))
                        .build();

        verifyPersonQueryResult(
                queryArgs,
                createExpectedRow(
                        person3,
                        PeopleContract.Persons.Query.SELECTION_TYPE_EMAIL,
                        person3.email()),
                createExpectedRow(
                        person4,
                        PeopleContract.Persons.Query.SELECTION_TYPE_LOOKUP_KEY,
                        person4.lookupKey()));
    }

    private static final String[] COMPREHENSIVE_PROJECTION = {
        PeopleContract.Persons.DISPLAY_NAME,
        PeopleContract.Persons.LOOKUP_KEY,
        PeopleContract.Persons.PHOTO_URI,
        PeopleContract.Persons.CAPABILITY,
        PeopleContract.Persons.IS_KNOWN,
        PeopleContract.QUERY_ARG_SELECTION_TYPE,
        PeopleContract.QUERY_ARG_SELECTION_VALUE,
        PeopleContract.Directory.DIRECTORY_AUTHORITY,
        PeopleContract.Directory.PACKAGE_NAME
    };

    private void verifyPersonQueryResult(Bundle queryArgs, ExpectedPersonRow... expectedRows) {
        List<ExpectedPersonRow> actualRows = new ArrayList<>();
        // We do many retries to wait for the scheduled job to complete.
        int retries = 100;
        while (retries > 0) {
            actualRows = queryPersonRows(mResolver, queryArgs);
            if (actualRows.size() == expectedRows.length) {
                break;
            }
            SystemClock.sleep(200);
            retries--;
        }
        assertThat(actualRows).containsExactlyElementsIn(Arrays.asList(expectedRows));
    }

    private static List<ExpectedPersonRow> queryPersonRows(
            ContentResolver resolver, Bundle queryArgs) {
        List<ExpectedPersonRow> rows = new ArrayList<>();
        try (Cursor result =
                resolver.query(
                        PeopleContract.Persons.CONTENT_URI,
                        COMPREHENSIVE_PROJECTION,
                        queryArgs,
                        null)) {
            if (result == null) {
                return rows;
            }
            int nameIdx = result.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            int keyIdx = result.getColumnIndex(PeopleContract.Persons.LOOKUP_KEY);
            int photoIdx = result.getColumnIndex(PeopleContract.Persons.PHOTO_URI);
            int capIdx = result.getColumnIndex(PeopleContract.Persons.CAPABILITY);
            int isKnownIdx = result.getColumnIndex(PeopleContract.Persons.IS_KNOWN);
            int typeIdx = result.getColumnIndex(PeopleContract.QUERY_ARG_SELECTION_TYPE);
            int valIdx = result.getColumnIndex(PeopleContract.QUERY_ARG_SELECTION_VALUE);
            int authIdx = result.getColumnIndex(PeopleContract.Directory.DIRECTORY_AUTHORITY);
            int pkgIdx = result.getColumnIndex(PeopleContract.Directory.PACKAGE_NAME);
            while (result.moveToNext()) {
                rows.add(
                        new ExpectedPersonRow(
                                result.getString(nameIdx),
                                result.getString(keyIdx),
                                result.getString(photoIdx),
                                result.getInt(capIdx),
                                result.getInt(isKnownIdx),
                                result.getString(typeIdx),
                                result.getString(valIdx),
                                result.getString(authIdx),
                                result.getString(pkgIdx)));
            }
        }
        return rows;
    }

    private record ExpectedPersonRow(
            String displayName,
            String lookupKey,
            String photoUri,
            int capability,
            int isKnown,
            String selectionType,
            String selectionValue,
            String authority,
            String packageName) {

        static ExpectedPersonRow fromPerson(
                CtsFakePeopleDirectoryProvider.FakePerson person,
                String selectionType,
                String selectionValue,
                String authority,
                String packageName) {
            return new ExpectedPersonRow(
                    person.displayName(),
                    person.lookupKey(),
                    person.photoUri(),
                    person.capability(),
                    person.isKnown() ? 1 : 0,
                    selectionType,
                    selectionValue,
                    authority,
                    packageName);
        }
    }
}
