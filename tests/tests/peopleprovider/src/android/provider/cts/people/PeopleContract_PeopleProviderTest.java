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

import static android.permission.flags.Flags.FLAG_MANAGE_CONTACTS_PERMISSION_ENABLED;
import static android.provider.Flags.FLAG_ENABLE_PEOPLE_CONTRACT;
import static android.provider.cts.people.CtsPeopleQueryUtils.assertQueriesEqual;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.Manifest;
import android.app.AppOpsManager;
import android.app.PendingIntent;
import android.util.Log;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.PeopleContract;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.runner.AndroidJUnit4;

import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.appops.AppOpsMode;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** End-to-end CTS integration tests verifying out-of-process PeopleProvider orchestration. */
@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled(FLAG_MANAGE_CONTACTS_PERMISSION_ENABLED)
public class PeopleContract_PeopleProviderTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TARGET_AUTHORITY = "android.provider.cts.people.peopledirectory";
    private static final String TARGET_PACKAGE = "android.provider.cts.people";

    private ContentResolver mResolver;
    private String mManageContactsOp;

    @Before
    public void setUp() throws Exception {
        CtsFakePeopleDirectoryProvider.reset();
        // Clear all data of ContactsProvider to ensure test isolation
        String clearResult = SystemUtil.runShellCommand("pm clear com.android.providers.contacts");
        Log.d("PeopleProviderTest", "setUp: pm clear result: " + clearResult.trim());

        mResolver = ApplicationProvider.getApplicationContext().getContentResolver();

        // Grant MANAGE_CONTACTS AppOp by default for all tests in this class
        mManageContactsOp = AppOpsManager.permissionToOp(Manifest.permission.MANAGE_CONTACTS);
        setAppOpsMode(AppOpsMode.ALLOWED, mManageContactsOp);

        waitForDiscovery();
    }

    @After
    public void tearDown() throws Exception {
        CtsFakePeopleDirectoryProvider.reset();
        if (mManageContactsOp != null) {
            setAppOpsMode(AppOpsMode.DEFAULT, mManageContactsOp);
        }
    }

    private void setAppOpsMode(AppOpsMode mode, String... ops) {
        String packageName = ApplicationProvider.getApplicationContext().getPackageName();
        for (String op : ops) {
            TestApis.packages().find(packageName).appOps().set(op, mode);
        }
    }

    private void waitForDiscovery() throws Exception {
        int retries = 50;
        while (retries > 0) {
            try (Cursor c =
                    mResolver.query(PeopleContract.Directory.CONTENT_URI, null, null, null, null)) {
                if (c != null) {
                    int authIndex = c.getColumnIndex(PeopleContract.Directory.DIRECTORY_AUTHORITY);
                    while (c.moveToNext()) {
                        if (TARGET_AUTHORITY.equals(c.getString(authIndex))) {
                            return;
                        }
                    }
                }
            }
            Thread.sleep(500);
            retries--;
        }
        throw new RuntimeException("CTS integration failed: timeout awaiting provider discovery");
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testDiscovery_systemRegistersCtsDirectory() {
        boolean found = false;
        try (Cursor c =
                mResolver.query(PeopleContract.Directory.CONTENT_URI, null, null, null, null)) {
            assertThat(c).isNotNull();
            int authIndex = c.getColumnIndex(PeopleContract.Directory.DIRECTORY_AUTHORITY);
            while (c.moveToNext()) {
                if (TARGET_AUTHORITY.equals(c.getString(authIndex))) {
                    found = true;
                    break;
                }
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_routesAndPreservesComprehensiveColumns_lookupKey() {
        CtsFakePeopleDirectoryProvider.FakePerson person = registerUniquePerson("lk");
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
        CtsFakePeopleDirectoryProvider.FakePerson person = registerUniquePerson("phone");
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
        CtsFakePeopleDirectoryProvider.FakePerson person = registerUniquePerson("email");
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
        CtsFakePeopleDirectoryProvider.FakeGroup group = registerUniqueGroup("group");
        CtsFakePeopleDirectoryProvider.FakePerson person = registerUniquePerson("group");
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
    public void testQuery_cacheHitReturnsOldDataWithoutInvalidation() throws Exception {
        CtsFakePeopleDirectoryProvider.FakePerson person = registerUniquePerson("cachehit");
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(
                                TARGET_PACKAGE,
                                List.of(person.phoneNumber()))
                        .build();

        // Perform initial query to warm up the ContactsProvider cache.
        try (Cursor c =
                queryAndWaitForNotification(PeopleContract.Persons.CONTENT_URI, null, queryArgs)) {
            assertThat(c).isNotNull();
            assertThat(c.moveToFirst()).isTrue();
            int nameIdx = c.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            assertThat(c.getString(nameIdx))
                    .isEqualTo(person.displayName());
        }

        // Simulate an underlying database update on the remote directory provider.
        CtsFakePeopleDirectoryProvider.clearPersons();
        CtsFakePeopleDirectoryProvider.registerPerson(
                new CtsFakePeopleDirectoryProvider.FakePerson(
                        "Updated CTS Person",
                        person.lookupKey(),
                        person.photoUri(),
                        person.capability(),
                        person.phoneNumber(),
                        person.email(),
                        person.groupLookupKey()));

        // Assert that without an explicit notifyChange() or requestRefresh(), the system
        // serves the stale cached data (cache hit) rather than re-querying the provider.
        try (Cursor c =
                mResolver.query(PeopleContract.Persons.CONTENT_URI, null, queryArgs, null)) {
            assertThat(c).isNotNull();
            assertThat(c.moveToFirst()).isTrue();
            int nameIdx = c.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            assertThat(c.getString(nameIdx))
                    .isEqualTo(person.displayName());
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testObserver_crossProcessNotifyChange_triggersClientObserver() throws Exception {
        // Register a unique person replacing DEFAULT_PERSON for this test
        CtsFakePeopleDirectoryProvider.FakePerson person1 = registerUniquePerson("obs1");
        // Register a secondary email contact to verify observer isolation (ensuring
        // change notifications for a phone query do not bleed into email observers).
        CtsFakePeopleDirectoryProvider.FakePerson secondaryEmailPerson =
                new CtsFakePeopleDirectoryProvider.FakePerson(
                        "CTS Integrated Person",
                        "cts_person_obs2",
                        "content://cts_photo",
                        3,
                        null,
                        "secondary_obs@android.com", // Unique email
                        null);
        CtsFakePeopleDirectoryProvider.registerPerson(secondaryEmailPerson);

        Bundle queryPhone =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(
                                TARGET_PACKAGE,
                                List.of(person1.phoneNumber()))
                        .build();

        Bundle queryEmail =
                new PeopleContract.Persons.Query.Builder()
                        .addEmailQuery(
                                TARGET_PACKAGE,
                                List.of(secondaryEmailPerson.email()))
                        .build();

        // Perform initial queries to populate the ContactsProvider cache and extract
        // the unique EXTRA_NOTIFICATION_URI assigned by the system for each query.
        Uri notificationUriPhone = null;
        try (Cursor result =
                queryAndWaitForNotification(PeopleContract.Persons.CONTENT_URI, null, queryPhone)) {
            assertThat(result).isNotNull();
            Bundle extras = result.getExtras();
            if (extras != null) {
                notificationUriPhone =
                        extras.getParcelable(PeopleContract.EXTRA_NOTIFICATION_URI, Uri.class);
            }
        }
        assertThat(notificationUriPhone).isNotNull();

        Uri notificationUriEmail = null;
        try (Cursor result =
                queryAndWaitForNotification(PeopleContract.Persons.CONTENT_URI, null, queryEmail)) {
            assertThat(result).isNotNull();
            Bundle extras = result.getExtras();
            if (extras != null) {
                notificationUriEmail =
                        extras.getParcelable(PeopleContract.EXTRA_NOTIFICATION_URI, Uri.class);
            }
        }
        assertThat(notificationUriEmail).isNotNull();

        CountDownLatch latchPhone = new CountDownLatch(1);
        ContentObserver observerPhone =
                new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        latchPhone.countDown();
                    }
                };

        CountDownLatch latchEmail = new CountDownLatch(1);
        ContentObserver observerEmail =
                new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        latchEmail.countDown();
                    }
                };

        mResolver.registerContentObserver(notificationUriPhone, false, observerPhone);
        mResolver.registerContentObserver(notificationUriEmail, false, observerEmail);

        try {
            // Trigger out-of-process invalidation specifically targeting the Phone query.
            boolean refreshSent =
                    PeopleContract.Directory.notifyChange(
                            ApplicationProvider.getApplicationContext(),
                            PeopleContract.Persons.CONTENT_URI
                                    .buildUpon()
                                    .authority(TARGET_AUTHORITY)
                                    .build(),
                            queryPhone,
                            null);
            assertThat(refreshSent).isTrue();

            // Verify IPC observer isolation: The Phone observer receives the invalidation,
            // while the Email observer remains unnotified.
            boolean notifiedPhone = latchPhone.await(5, TimeUnit.SECONDS);
            assertThat(notifiedPhone).isTrue();

            boolean notifiedEmail = latchEmail.await(1, TimeUnit.SECONDS);
            assertThat(notifiedEmail).isFalse();
        } finally {
            mResolver.unregisterContentObserver(observerPhone);
            mResolver.unregisterContentObserver(observerEmail);
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testNotifyChange_cacheEvictedAndRefreshedWithNotify() throws Exception {
        CtsFakePeopleDirectoryProvider.FakePerson person1 = registerUniquePerson("evict1");
        CtsFakePeopleDirectoryProvider.FakePerson secondaryEmailPerson =
                new CtsFakePeopleDirectoryProvider.FakePerson(
                        "CTS Integrated Person",
                        "cts_person_evict2",
                        "content://cts_photo",
                        3,
                        null,
                        "secondary_evict@android.com", // Unique email
                        null);
        CtsFakePeopleDirectoryProvider.registerPerson(secondaryEmailPerson);

        Bundle queryPhone =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(
                                TARGET_PACKAGE,
                                List.of(person1.phoneNumber()))
                        .build();
        Bundle queryEmail =
                new PeopleContract.Persons.Query.Builder()
                        .addEmailQuery(
                                TARGET_PACKAGE,
                                List.of(secondaryEmailPerson.email()))
                        .build();

        // Warm up the ContactsProvider cache for both the Phone and Email entities.
        try (Cursor c =
                queryAndWaitForNotification(PeopleContract.Persons.CONTENT_URI, null, queryPhone)) {
            assertThat(c).isNotNull();
            assertThat(c.moveToFirst()).isTrue();
            int nameIdx = c.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            assertThat(c.getString(nameIdx))
                    .isEqualTo(person1.displayName());
        }

        try (Cursor c =
                queryAndWaitForNotification(PeopleContract.Persons.CONTENT_URI, null, queryEmail)) {
            assertThat(c).isNotNull();
            assertThat(c.moveToFirst()).isTrue();
            int nameIdx = c.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            assertThat(c.getString(nameIdx))
                    .isEqualTo(secondaryEmailPerson.displayName());
        }

        // Simulate a remote database update modifying ONLY the Phone contact's display name.
        CtsFakePeopleDirectoryProvider.clearPersons();
        CtsFakePeopleDirectoryProvider.registerPerson(
                new CtsFakePeopleDirectoryProvider.FakePerson(
                        "Updated CTS Person",
                        person1.lookupKey(),
                        person1.photoUri(),
                        person1.capability(),
                        person1.phoneNumber(),
                        person1.email(),
                        person1.groupLookupKey()));
        CtsFakePeopleDirectoryProvider.registerPerson(secondaryEmailPerson);

        Uri refreshUri =
                PeopleContract.Persons.CONTENT_URI.buildUpon().authority(TARGET_AUTHORITY).build();

        // Explicitly evict the Phone query from the ContactsProvider cache.
        boolean success =
                PeopleContract.Directory.notifyChange(
                        ApplicationProvider.getApplicationContext(), refreshUri, queryPhone, null);
        assertThat(success).isTrue();

        // Assert granular cache eviction: The Phone query hits the provider and gets the new name,
        // while the Email query experiences a cache hit and retains its existing cached name.
        try (Cursor c =
                mResolver.query(PeopleContract.Persons.CONTENT_URI, null, queryPhone, null)) {
            assertThat(c).isNotNull();
            assertThat(c.moveToFirst()).isTrue();
            int nameIdx = c.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            assertThat(c.getString(nameIdx)).isEqualTo("Updated CTS Person");
        }

        try (Cursor c =
                mResolver.query(PeopleContract.Persons.CONTENT_URI, null, queryEmail, null)) {
            assertThat(c).isNotNull();
            assertThat(c.moveToFirst()).isTrue();
            int nameIdx = c.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            assertThat(c.getString(nameIdx))
                    .isEqualTo(secondaryEmailPerson.displayName());
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testNotifyChange_groupsCacheEvictedAndRefreshed() throws Exception {
        CtsFakePeopleDirectoryProvider.FakeGroup group = registerUniqueGroup("notifyg");
        Bundle queryArgs =
                new PeopleContract.Groups.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(group.lookupKey()))
                        .build();

        try (Cursor c =
                queryAndWaitForNotification(PeopleContract.Groups.CONTENT_URI, null, queryArgs)) {
            assertThat(c).isNotNull();
            assertThat(c.moveToFirst()).isTrue();
            int nameIdx = c.getColumnIndex(PeopleContract.Groups.DISPLAY_NAME);
            assertThat(c.getString(nameIdx))
                    .isEqualTo(group.displayName());
        }

        CtsFakePeopleDirectoryProvider.clearGroups();
        CtsFakePeopleDirectoryProvider.registerGroup(
                new CtsFakePeopleDirectoryProvider.FakeGroup(
                        "Updated CTS Group",
                        group.lookupKey()));
        Uri refreshUri =
                PeopleContract.Groups.CONTENT_URI.buildUpon().authority(TARGET_AUTHORITY).build();

        boolean success =
                PeopleContract.Directory.notifyChange(
                        ApplicationProvider.getApplicationContext(), refreshUri, queryArgs, null);
        assertThat(success).isTrue();

        try (Cursor c = mResolver.query(PeopleContract.Groups.CONTENT_URI, null, queryArgs, null)) {
            assertThat(c).isNotNull();
            assertThat(c.moveToFirst()).isTrue();
            int nameIdx = c.getColumnIndex(PeopleContract.Groups.DISPLAY_NAME);
            assertThat(c.getString(nameIdx)).isEqualTo("Updated CTS Group");
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testNotifyChange_invalidQueryArgs_returnsFalse() {
        Uri refreshUri =
                PeopleContract.Persons.CONTENT_URI.buildUpon().authority(TARGET_AUTHORITY).build();
        assertThat(
                        PeopleContract.Directory.notifyChange(
                                ApplicationProvider.getApplicationContext(),
                                refreshUri,
                                new Bundle(),
                                null))
                .isFalse();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testRequestRefresh_prefetchWarmsCache() throws Exception {
        CtsFakePeopleDirectoryProvider.FakePerson person = registerUniquePerson("prefetch");
        long rawContactId =
                CtsContactsProviderUtils.insertContactWithPhone(
                        mResolver, person.phoneNumber());

        try {
            CtsFakePeopleDirectoryProvider.clearPersons();
            CtsFakePeopleDirectoryProvider.registerPerson(
                    new CtsFakePeopleDirectoryProvider.FakePerson(
                            "Updated CTS Person",
                            person.lookupKey(),
                            person.photoUri(),
                            person.capability(),
                            person.phoneNumber(),
                            person.email(),
                            person.groupLookupKey()));

            // Arm the latch to await the background prefetch query triggered by ContactsProvider,
            // ensuring the cache is fully warmed before we perform our verification query.
            CountDownLatch prefetchLatch = new CountDownLatch(1);
            CtsFakePeopleDirectoryProvider.sQueryLatch = prefetchLatch;

            boolean success =
                    PeopleContract.Directory.requestRefresh(
                            ApplicationProvider.getApplicationContext(), null);
            assertThat(success).isTrue();

            boolean queried = prefetchLatch.await(5, TimeUnit.SECONDS);
            assertThat(queried).isTrue();

            // Wait for the prefetcher to complete writing to the database
            Thread.sleep(1000);

            // Arm a new latch to detect if the directory provider is queried during verification
            CountDownLatch verificationLatch = new CountDownLatch(1);
            CtsFakePeopleDirectoryProvider.sQueryLatch = verificationLatch;

            Bundle queryArgs =
                    new PeopleContract.Persons.Query.Builder()
                            .addPhoneQuery(
                                    TARGET_PACKAGE,
                                    List.of(person.phoneNumber()))
                            .build();

            try (Cursor c =
                    mResolver.query(
                            PeopleContract.Persons.CONTENT_URI, null, queryArgs, null)) {
                assertThat(c).isNotNull();
                assertThat(c.moveToFirst()).isTrue();
                int nameIdx = c.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
                assertThat(c.getString(nameIdx)).isEqualTo("Updated CTS Person");
            }

            // Verify that the directory provider was NOT queried during our verification query,
            // proving that the verification query was a pure cache hit.
            assertThat(verificationLatch.getCount()).isEqualTo(1);
        } finally {
            CtsContactsProviderUtils.deleteContact(mResolver, rawContactId);
        }
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testContractEnforcement_insertIsUnsupported() {
        assertThrows(
                UnsupportedOperationException.class,
                () -> mResolver.insert(PeopleContract.Persons.CONTENT_URI, new ContentValues()));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testContractEnforcement_updateIsUnsupported() {
        assertThrows(
                UnsupportedOperationException.class,
                () ->
                        mResolver.update(
                                PeopleContract.Persons.CONTENT_URI,
                                new ContentValues(),
                                null,
                                null));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testContractEnforcement_deleteIsUnsupported() {
        assertThrows(
                UnsupportedOperationException.class,
                () -> mResolver.delete(PeopleContract.Persons.CONTENT_URI, null, null));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_routesToDirectoryActivity_lookupKey()
            throws Exception {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.lookupKey()))
                        .build();
        verifyIntentRoutedToDirectoryActivity(queryArgs);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_routesToDirectoryActivity_phone()
            throws Exception {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.phoneNumber()))
                        .build();
        verifyIntentRoutedToDirectoryActivity(queryArgs);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_routesToDirectoryActivity_email()
            throws Exception {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addEmailQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.email()))
                        .build();
        verifyIntentRoutedToDirectoryActivity(queryArgs);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_routesToDirectoryActivity_groupLookupKey()
            throws Exception {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addGroupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.DEFAULT_PERSON.groupLookupKey()))
                        .build();
        verifyIntentRoutedToDirectoryActivity(queryArgs);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_invalidTargetPackage_throwsException() {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery("com.not.a.real.package.name", List.of("some_key"))
                        .build();

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        PeopleContract.createPeopleInteractionRequest(
                                mResolver,
                                PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE,
                                queryArgs));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_multipleQueries_throwsException() {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(TARGET_PACKAGE, List.of("some_key"))
                        .addPhoneQuery(TARGET_PACKAGE, List.of("555-1234"))
                        .build();

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        PeopleContract.createPeopleInteractionRequest(
                                mResolver,
                                PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE,
                                queryArgs));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testCreatePeopleInteractionRequest_emptyQueryArgs_throwsException() {
        Bundle queryArgs = new Bundle();

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        PeopleContract.createPeopleInteractionRequest(
                                mResolver,
                                PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE,
                                queryArgs));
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
            PeopleContract.QUERY_ARG_SELECTION_TYPE,
            PeopleContract.QUERY_ARG_SELECTION_VALUE,
            PeopleContract.Directory.DIRECTORY_AUTHORITY,
            PeopleContract.Directory.PACKAGE_NAME
        };

        try (Cursor result =
                queryAndWaitForNotification(
                        PeopleContract.Persons.CONTENT_URI, comprehensiveProjection, queryArgs)) {
            assertThat(result).isNotNull();
            assertThat(result.getCount()).isEqualTo(1);

            result.moveToFirst();

            int nameIdx = result.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            int keyIdx = result.getColumnIndex(PeopleContract.Persons.LOOKUP_KEY);
            int photoIdx = result.getColumnIndex(PeopleContract.Persons.PHOTO_URI);
            int capIdx = result.getColumnIndex(PeopleContract.Persons.CAPABILITY);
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
            assertThat(result.getString(typeIdx)).isEqualTo(expectedSelectionType);
            assertThat(result.getString(valIdx)).isEqualTo(expectedSelectionValue);
            assertThat(result.getString(authIdx)).isEqualTo(TARGET_AUTHORITY);
            assertThat(result.getString(pkgIdx)).isEqualTo(TARGET_PACKAGE);
        }
    }

    private void verifyIntentRoutedToDirectoryActivity(Bundle queryArgs) throws Exception {
        CtsFakePeopleInteractionActivity.reset();

        PendingIntent pendingIntent =
                PeopleContract.createPeopleInteractionRequest(
                        mResolver, PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE, queryArgs);

        assertThat(pendingIntent).isNotNull();

        // Launch the PendingIntent and verify it starts our Activity with correct extras.
        android.app.ActivityOptions options = android.app.ActivityOptions.makeBasic();
        options.setPendingIntentBackgroundActivityStartMode(
                android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        pendingIntent.send(null, 0, null, null, null, null, options.toBundle());

        boolean launched = CtsFakePeopleInteractionActivity.sLatch.await(5, TimeUnit.SECONDS);
        assertThat(launched).isTrue();

        Intent launchedIntent = CtsFakePeopleInteractionActivity.sLastIntent;
        assertThat(launchedIntent).isNotNull();
        assertThat(launchedIntent.getAction())
                .isEqualTo(PeopleContract.Intents.ACTION_START_PEOPLE_INTERACTION);
        assertThat(launchedIntent.getPackage()).isEqualTo(TARGET_PACKAGE);

        // Verify extras
        assertThat(
                        launchedIntent.getStringExtra(
                                PeopleContract.Intents.EXTRA_PEOPLE_INTERACTION_TYPE))
                .isEqualTo(PeopleContract.Intents.PEOPLE_INTERACTION_TYPE_VOICE);

        // Verify E2E query arguments matches the original queryArgs builder input
        Bundle receivedQueryArgs =
                launchedIntent.getParcelableExtra(
                        PeopleContract.Intents.EXTRA_PEOPLE_QUERY_ARGS, Bundle.class);
        assertQueriesEqual(receivedQueryArgs, queryArgs);
    }

    private Cursor queryAndWaitForNotification(Uri uri, String[] projection, Bundle args) {
        Uri[] notificationUriArr = new Uri[1];
        int initialCount = 0;
        // 1. Initial query
        Cursor initialResult = mResolver.query(uri, projection, args, null);
        if (initialResult != null) {
            initialCount = initialResult.getCount();
            Bundle extras = initialResult.getExtras();
            if (extras != null) {
                notificationUriArr[0] =
                        extras.getParcelable(PeopleContract.EXTRA_NOTIFICATION_URI, Uri.class);
            }
            if (initialCount > 0) {
                // Cache hit! Return this cursor.
                return initialResult;
            }
            initialResult.close();
        }

        Uri notificationUri = notificationUriArr[0];
        if (notificationUri == null) {
            return mResolver.query(uri, projection, args, null);
        }

        CountDownLatch latch = new CountDownLatch(1);
        ContentObserver observer =
                new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        latch.countDown();
                    }
                };

        mResolver.registerContentObserver(notificationUri, false, observer);
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                // timeout, proceed anyway
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupted waiting for backfill notification", e);
        } finally {
            mResolver.unregisterContentObserver(observer);
        }
        return mResolver.query(uri, projection, args, null);
    }

    private CtsFakePeopleDirectoryProvider.FakePerson registerUniquePerson(String suffix) {
        CtsFakePeopleDirectoryProvider.FakePerson person =
                new CtsFakePeopleDirectoryProvider.FakePerson(
                        "CTS Person " + suffix,
                        "cts_person_" + suffix,
                        "content://cts_photo_" + suffix,
                        3,
                        "555-" + suffix,
                        suffix + "@android.com",
                        "cts_group_" + suffix);
        CtsFakePeopleDirectoryProvider.registerPerson(person);
        return person;
    }

    private CtsFakePeopleDirectoryProvider.FakeGroup registerUniqueGroup(String suffix) {
        CtsFakePeopleDirectoryProvider.FakeGroup group =
                new CtsFakePeopleDirectoryProvider.FakeGroup(
                        "CTS Group " + suffix,
                        "cts_group_" + suffix);
        CtsFakePeopleDirectoryProvider.registerGroup(group);
        return group;
    }
}
