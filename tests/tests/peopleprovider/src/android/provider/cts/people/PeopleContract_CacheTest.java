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

import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.PeopleContract;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class PeopleContract_CacheTest extends PeopleContract_BaseTest {

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_cacheHitReturnsOldDataWithoutInvalidation() throws Exception {
        String suffix = generateUniqueSuffix("cachehit");
        String phoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(suffix, phoneSuffix);
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(
                                TARGET_PACKAGE,
                                List.of(person.phoneNumber()))
                        .build();

        // Perform initial query to warm up the ContactsProvider cache.
        try (Cursor c =
                CtsPeopleTestUtils.queryAndWaitForNotification(
                        mResolver, PeopleContract.Persons.CONTENT_URI, null, queryArgs)) {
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
                        true,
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
        String obs1Suffix = generateUniqueSuffix("obs1");
        String obs1PhoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person1 =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(obs1Suffix, obs1PhoneSuffix);
        // Register a secondary email contact to verify observer isolation (ensuring
        // change notifications for a phone query do not bleed into email observers).
        String obs2Suffix = generateUniqueSuffix("obs2");
        CtsFakePeopleDirectoryProvider.FakePerson secondaryEmailPerson =
                new CtsFakePeopleDirectoryProvider.FakePerson(
                        "CTS Integrated Person " + obs2Suffix,
                        "cts_person_" + obs2Suffix,
                        "content://cts_photo",
                        3,
                        true,
                        null,
                        "secondary_obs_" + obs2Suffix + "@android.com", // Unique email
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
                CtsPeopleTestUtils.queryAndWaitForNotification(
                        mResolver, PeopleContract.Persons.CONTENT_URI, null, queryPhone)) {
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
                CtsPeopleTestUtils.queryAndWaitForNotification(
                        mResolver, PeopleContract.Persons.CONTENT_URI, null, queryEmail)) {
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
        String evict1Suffix = generateUniqueSuffix("evict1");
        String evict1PhoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person1 =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(evict1Suffix, evict1PhoneSuffix);
        String evict2Suffix = generateUniqueSuffix("evict2");
        CtsFakePeopleDirectoryProvider.FakePerson secondaryEmailPerson =
                new CtsFakePeopleDirectoryProvider.FakePerson(
                        "CTS Integrated Person " + evict2Suffix,
                        "cts_person_" + evict2Suffix,
                        "content://cts_photo",
                        3,
                        true,
                        null,
                        "secondary_evict_" + evict2Suffix + "@android.com", // Unique email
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
                CtsPeopleTestUtils.queryAndWaitForNotification(
                        mResolver, PeopleContract.Persons.CONTENT_URI, null, queryPhone)) {
            assertThat(c).isNotNull();
            assertThat(c.moveToFirst()).isTrue();
            int nameIdx = c.getColumnIndex(PeopleContract.Persons.DISPLAY_NAME);
            assertThat(c.getString(nameIdx))
                    .isEqualTo(person1.displayName());
        }

        try (Cursor c =
                CtsPeopleTestUtils.queryAndWaitForNotification(
                        mResolver, PeopleContract.Persons.CONTENT_URI, null, queryEmail)) {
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
                        true,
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
        String groupSuffix = generateUniqueSuffix("notifyg");
        CtsFakePeopleDirectoryProvider.FakeGroup group =
                CtsFakePeopleDirectoryProvider.registerUniqueGroup(groupSuffix);
        Bundle queryArgs =
                new PeopleContract.Groups.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(group.lookupKey()))
                        .build();

        try (Cursor c =
                CtsPeopleTestUtils.queryAndWaitForNotification(
                        mResolver, PeopleContract.Groups.CONTENT_URI, null, queryArgs)) {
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
        String prefetchSuffix = generateUniqueSuffix("prefetch");
        String prefetchPhoneSuffix = generateUniquePhoneSuffix();
        CtsFakePeopleDirectoryProvider.FakePerson person =
                CtsFakePeopleDirectoryProvider.registerUniquePerson(prefetchSuffix, prefetchPhoneSuffix);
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
                            true,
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
            SystemClock.sleep(1000);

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
}
