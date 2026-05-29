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

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.PeopleContract;
import android.content.ContentValues;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.runner.AndroidJUnit4;
import static android.provider.Flags.FLAG_ENABLE_PEOPLE_CONTRACT;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** End-to-end CTS integration tests verifying out-of-process PeopleProvider orchestration. */
@RunWith(AndroidJUnit4.class)
public class PeopleContract_PeopleProviderTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TARGET_AUTHORITY = "android.provider.cts.people.peopledirectory";
    private static final String TARGET_PACKAGE = "android.provider.cts.people";

    private ContentResolver mResolver;

    @Before
    public void setUp() throws Exception {
        mResolver = ApplicationProvider.getApplicationContext().getContentResolver();
        waitForDiscovery();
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
    public void testQuery_routesAndPreservesComprehensiveColumns() {
        Bundle queryArgs =
                new PeopleContract.Persons.Query.Builder()
                        .addLookupQuery(
                                TARGET_PACKAGE,
                                List.of(CtsFakePeopleDirectoryProvider.VALID_LOOKUP_KEY))
                        .build();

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
                mResolver.query(
                        PeopleContract.Persons.CONTENT_URI,
                        comprehensiveProjection,
                        queryArgs,
                        null)) {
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
            assertThat(result.getString(typeIdx))
                    .isEqualTo(PeopleContract.Persons.Query.SELECTION_TYPE_LOOKUP_KEY);
            assertThat(result.getString(valIdx))
                    .isEqualTo(CtsFakePeopleDirectoryProvider.VALID_LOOKUP_KEY);
            assertThat(result.getString(authIdx)).isEqualTo(TARGET_AUTHORITY);
            assertThat(result.getString(pkgIdx)).isEqualTo(TARGET_PACKAGE);
        }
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
}
