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

import static android.provider.Flags.FLAG_ENABLE_PEOPLE_CONTRACT;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.Manifest;
import android.app.AppOpsManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.PeopleContract;

import androidx.test.runner.AndroidJUnit4;

import com.android.bedstead.nene.appops.AppOpsMode;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class PeopleContract_QueryTest extends PeopleContract_BaseTest {

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_routesAndPreservesComprehensiveColumns_lookupKey() {
        String suffix = generateUniqueSuffix("lk");
        String phoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(suffix, phoneSuffix);
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(person.lookupKey()))
                        .build();
        verifyPersonQueryResult(
                queryArgs,
                person,
                PeopleContract.Persons.Query.SELECTION_TYPE_LOOKUP_KEY,
                person.lookupKey());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_routesAndPreservesComprehensiveColumns_phone() {
        String suffix = generateUniqueSuffix("phone");
        String phoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(suffix, phoneSuffix);
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(
                                TARGET_PACKAGE,
                                List.of(person.phoneNumber()))
                        .build();
        verifyPersonQueryResult(
                queryArgs,
                person,
                PeopleContract.Persons.Query.SELECTION_TYPE_PHONE,
                person.phoneNumber());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_routesAndPreservesComprehensiveColumns_email() {
        String suffix = generateUniqueSuffix("email");
        String phoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(suffix, phoneSuffix);
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addEmailQuery(
                                TARGET_PACKAGE,
                                List.of(person.email()))
                        .build();
        verifyPersonQueryResult(
                queryArgs,
                person,
                PeopleContract.Persons.Query.SELECTION_TYPE_EMAIL,
                person.email());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_routesAndPreservesComprehensiveColumns_groupLookupKey() {
        String suffix = generateUniqueSuffix("group");
        String phoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.registerUniqueGroup(suffix);
        CtsFakePeopleDirectoryProvider.FakePerson person =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(suffix, phoneSuffix);
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addGroupQuery(
                                TARGET_PACKAGE,
                                List.of(person.groupLookupKey()))
                        .build();
        verifyPersonQueryResult(
                queryArgs,
                person,
                PeopleContract.Persons.Query.SELECTION_TYPE_GROUP_LOOKUP_KEY,
                person.groupLookupKey());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_nullQueryArgs_returnsEmptyCursor() {
        try (Cursor result =
                mResolver.query(PeopleContract.Persons.CONTENT_URI, null, null, null, null)) {
            assertThat(result).isNotNull();
            assertThat(result.getCount()).isEqualTo(0);
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_unknownUri_throwsIllegalArgumentException() {
        Uri invalidUri = Uri.parse("content://" + PeopleContract.AUTHORITY + "/invalid_cts_path");
        IllegalArgumentException thrown =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> mResolver.query(invalidUri, null, null, null, null));
        assertThat(thrown).hasMessageThat().contains("Unsupported URI");
    }

    @Test
    @RequiresFlagsEnabled({FLAG_ENABLE_PEOPLE_CONTRACT})
    public void testQuery_withoutManageContacts_throwsSecurityException() {
        String op = AppOpsManager.permissionToOp(Manifest.permission.MANAGE_CONTACTS);
        setAppOpsMode(AppOpsMode.ERRORED, op);

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.lookupKey()))
                        .build();

        assertThrows(
                SecurityException.class,
                () -> mResolver.query(PeopleContract.Persons.CONTENT_URI, null, queryArgs, null));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_mixedValidAndEmptyQueries_firstValid_returnsValid() {
        String suffix = generateUniqueSuffix("mixed1");
        String phoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(suffix, phoneSuffix);
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(TARGET_PACKAGE, List.of(person.phoneNumber()))
                        .addPhoneQuery(TARGET_PACKAGE, List.of("555-non-existent"))
                        .build();
        verifyPersonQueryResult(
                queryArgs,
                person,
                PeopleContract.Persons.Query.SELECTION_TYPE_PHONE,
                person.phoneNumber());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_mixedValidAndEmptyQueries_secondValid_returnsValid() {
        String suffix = generateUniqueSuffix("mixed2");
        String phoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(suffix, phoneSuffix);
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(TARGET_PACKAGE, List.of("555-non-existent"))
                        .addPhoneQuery(TARGET_PACKAGE, List.of(person.phoneNumber()))
                        .build();
        verifyPersonQueryResult(
                queryArgs,
                person,
                PeopleContract.Persons.Query.SELECTION_TYPE_PHONE,
                person.phoneNumber());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_multipleValidQueries_returnsAll() {
        String suffix1 = generateUniqueSuffix("multi1");
        String phoneSuffix1 = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person1 =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(suffix1, phoneSuffix1);
        String suffix2 = generateUniqueSuffix("multi2");
        String phoneSuffix2 = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person2 =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(suffix2, phoneSuffix2);
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(TARGET_PACKAGE, List.of(person1.phoneNumber()))
                        .addPhoneQuery(TARGET_PACKAGE, List.of(person2.phoneNumber()))
                        .build();

        try (Cursor result =
                CtsPeopleTestUtils.queryAndWaitForNotification(
                        mResolver, PeopleContract.Persons.CONTENT_URI, null, queryArgs)) {
            assertThat(result).isNotNull();
            assertThat(result.getCount()).isEqualTo(2);
            List<String> names = new ArrayList<>();
            int nameIdx = result.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            while (result.moveToNext()) {
                names.add(result.getString(nameIdx));
            }
            assertThat(names).containsExactly(person1.displayName(), person2.displayName());
        }
    }

    private void verifyPersonQueryResult(
            Bundle queryArgs,
            CtsFakePeopleDirectoryProvider.FakePerson expectedPerson,
            String expectedSelectionType,
            String expectedSelectionValue) {
        String[] comprehensiveProjection = {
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

        try (Cursor result =
                CtsPeopleTestUtils.queryAndWaitForNotification(
                        mResolver, PeopleContract.Persons.CONTENT_URI, comprehensiveProjection, queryArgs)) {
            assertThat(result).isNotNull();
            assertThat(result.getCount()).isEqualTo(1);

            result.moveToFirst();

            int nameIdx = result.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            int keyIdx = result.getColumnIndex(PeopleContract.Persons.LOOKUP_KEY);
            int photoIdx = result.getColumnIndex(PeopleContract.Persons.PHOTO_URI);
            int capIdx = result.getColumnIndex(PeopleContract.Persons.CAPABILITY);
            int isKnownIdx = result.getColumnIndex(PeopleContract.Persons.IS_KNOWN);
            int typeIdx = result.getColumnIndex(PeopleContract.QUERY_ARG_SELECTION_TYPE);
            int valIdx = result.getColumnIndex(PeopleContract.QUERY_ARG_SELECTION_VALUE);
            int authIdx = result.getColumnIndex(PeopleContract.Directory.DIRECTORY_AUTHORITY);
            int pkgIdx = result.getColumnIndex(PeopleContract.Directory.PACKAGE_NAME);

            assertThat(result.getString(nameIdx))
                    .isEqualTo(expectedPerson.displayName());
            assertThat(result.getString(keyIdx)).isEqualTo(expectedPerson.lookupKey());
            assertThat(result.getString(photoIdx))
                    .isEqualTo(expectedPerson.photoUri());
            assertThat(result.getInt(capIdx))
                    .isEqualTo(expectedPerson.capability());
            assertThat(result.getInt(isKnownIdx))
                    .isEqualTo(expectedPerson.isKnown() ? 1 : 0);
            assertThat(result.getString(typeIdx)).isEqualTo(expectedSelectionType);
            assertThat(result.getString(valIdx)).isEqualTo(expectedSelectionValue);
            assertThat(result.getString(authIdx)).isEqualTo(TARGET_AUTHORITY);
            assertThat(result.getString(pkgIdx)).isEqualTo(TARGET_PACKAGE);
        }
    }
}
