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
        mResolver = ApplicationProvider.getApplicationContext().getContentResolver();

        // Grant MANAGE_CONTACTS AppOp by default for all tests in this class
        mManageContactsOp = AppOpsManager.permissionToOp(Manifest.permission.MANAGE_CONTACTS);
        setAppOpsMode(AppOpsMode.ALLOWED, mManageContactsOp);

        waitForDiscovery();
    }

    @After
    public void tearDown() throws Exception {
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
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.VALID_LOOKUP_KEY))
                        .build();
        verifyQueryResult(
                queryArgs,
                PeopleContract.Persons.Query.SELECTION_TYPE_LOOKUP_KEY,
                CtsFakePeopleDirectoryProvider.VALID_LOOKUP_KEY);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_routesAndPreservesComprehensiveColumns_phone() {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addPhoneQuery(
                                TARGET_PACKAGE, List.of(CtsFakePeopleDirectoryProvider.VALID_PHONE))
                        .build();
        verifyQueryResult(
                queryArgs,
                PeopleContract.Persons.Query.SELECTION_TYPE_PHONE,
                CtsFakePeopleDirectoryProvider.VALID_PHONE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_routesAndPreservesComprehensiveColumns_email() {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addEmailQuery(
                                TARGET_PACKAGE, List.of(CtsFakePeopleDirectoryProvider.VALID_EMAIL))
                        .build();
        verifyQueryResult(
                queryArgs,
                PeopleContract.Persons.Query.SELECTION_TYPE_EMAIL,
                CtsFakePeopleDirectoryProvider.VALID_EMAIL);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testQuery_routesAndPreservesComprehensiveColumns_groupLookupKey() {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addGroupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.VALID_GROUP_KEY))
                        .build();
        verifyQueryResult(
                queryArgs,
                PeopleContract.Persons.Query.SELECTION_TYPE_GROUP_LOOKUP_KEY,
                CtsFakePeopleDirectoryProvider.VALID_GROUP_KEY);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_PEOPLE_CONTRACT)
    public void testObserver_crossProcessNotifyChange_triggersClientObserver() throws Exception {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.VALID_LOOKUP_KEY))
                        .build();

        Uri notificationUri = null;
        try (Cursor result =
                mResolver.query(PeopleContract.Persons.CONTENT_URI, null, queryArgs, null)) {
            assertThat(result).isNotNull();
            Bundle extras = result.getExtras();
            if (extras != null) {
                notificationUri =
                        extras.getParcelable(PeopleContract.EXTRA_NOTIFICATION_URI, Uri.class);
            }
        }
        assertThat(notificationUri).isNotNull();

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
            // Trigger out-of-process invalidation targeting our directory package
            boolean refreshSent =
                    PeopleContract.Directory.notifyChange(
                            ApplicationProvider.getApplicationContext(),
                            PeopleContract.Persons.CONTENT_URI
                                    .buildUpon()
                                    .authority(TARGET_AUTHORITY)
                                    .build(),
                            queryArgs,
                            null);
            assertThat(refreshSent).isTrue();

            // Assert cross-process invalidation successfully arrives
            boolean notified = latch.await(5, TimeUnit.SECONDS);
            assertThat(notified).isTrue();
        } finally {
            mResolver.unregisterContentObserver(observer);
        }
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
                                List.of(CtsFakePeopleDirectoryProvider.VALID_LOOKUP_KEY))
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
                                TARGET_PACKAGE, List.of(CtsFakePeopleDirectoryProvider.VALID_PHONE))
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
                                TARGET_PACKAGE, List.of(CtsFakePeopleDirectoryProvider.VALID_EMAIL))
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
                                List.of(CtsFakePeopleDirectoryProvider.VALID_GROUP_KEY))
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

    @Test
    @RequiresFlagsEnabled({FLAG_ENABLE_PEOPLE_CONTRACT})
    public void testQuery_withoutManageContacts_throwsSecurityException() {
        String op = AppOpsManager.permissionToOp(Manifest.permission.MANAGE_CONTACTS);
        setAppOpsMode(AppOpsMode.ERRORED, op);

        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.VALID_LOOKUP_KEY))
                        .build();

        assertThrows(
                SecurityException.class,
                () -> mResolver.query(PeopleContract.Persons.CONTENT_URI, null, queryArgs, null));
    }

    private void verifyQueryResult(
            Bundle queryArgs, String expectedSelectionType, String expectedSelectionValue) {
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
                        PeopleContract.Persons.CONTENT_URI,
                        comprehensiveProjection,
                        queryArgs)) {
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
                    .isEqualTo(CtsFakePeopleDirectoryProvider.VALID_DISPLAY_NAME);
            assertThat(result.getString(keyIdx))
                    .isEqualTo(CtsFakePeopleDirectoryProvider.VALID_LOOKUP_KEY);
            assertThat(result.getString(photoIdx))
                    .isEqualTo(CtsFakePeopleDirectoryProvider.VALID_PHOTO_URI);
            assertThat(result.getInt(capIdx))
                    .isEqualTo(CtsFakePeopleDirectoryProvider.VALID_CAPABILITY);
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
                notificationUriArr[0] = extras.getParcelable(
                        PeopleContract.EXTRA_NOTIFICATION_URI, Uri.class);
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
}
