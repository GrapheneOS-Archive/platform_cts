/*
 * Copyright (C) 2025 The Android Open Source Project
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

package android.provider.cts.contacts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.ContentResolver;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.ContactsContract;
import android.provider.ContactsContract.Contacts;
import android.provider.ContactsContract.Directory;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class ContactsContract_DirectoryDeviceTest {

    private ContentResolver mResolver;

    @Before
    public void setUp() throws Exception {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        "android.permission.READ_COMPAT_CHANGE_CONFIG",
                        "android.permission.LOG_COMPAT_CHANGE");

        mResolver = ApplicationProvider.getApplicationContext().getContentResolver();
    }

    @After
    public void tearDown() throws Exception {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();
        CtsDirectoryProvider.resetPhoneLookupQueryCount();
    }

    @Test
    public void testQueryDirectoryWithWriteContactsPermission() throws Exception {
        // Assert for clarity that the host side setup permissions correctly
        assertSelfPermissionGranted(Manifest.permission.WRITE_CONTACTS);
        assertSelfPermissionDenied(Manifest.permission.READ_CALL_LOG);
        final long directoryId = waitForDirectoryId();
        final Uri contactsFilterUri = getContactsFilterUri(directoryId);
        try (Cursor c = mResolver.query(contactsFilterUri, null, null, null, null)) {
            assertNotNull(c);
        }
        final Uri phoneLookupUri = getPhoneLookupUri(directoryId);
        try (Cursor c = mResolver.query(phoneLookupUri, null, null, null, null)) {
            assertNull(
                    "Directories without READ_CALL_LOG should not handle PhoneLookup queries.", c);
        }
        // Phone lookup queries shouldn't be received by the provider.
        assertEquals(0, CtsDirectoryProvider.getPhoneLookupQueryCount());
    }

    @Test
    public void testQueryDirectoryWithWriteContactsAndReadCallLogPermissions() throws Exception {
        // Assert for clarity that the host side setup permissions correctly
        assertSelfPermissionGranted(Manifest.permission.WRITE_CONTACTS);
        assertSelfPermissionGranted(Manifest.permission.READ_CALL_LOG);
        final long directoryId = waitForDirectoryId();
        final Uri phoneLookupUri = getPhoneLookupUri(directoryId);
        try (Cursor c = mResolver.query(phoneLookupUri, null, null, null, null)) {
            assertNotNull(c);
        }
    }

    @Test
    public void testQueryDirectoryWithReadCallLogPermissions() throws Exception {
        // Assert for clarity that the host side setup permissions correctly
        assertSelfPermissionDenied(Manifest.permission.WRITE_CONTACTS);
        assertSelfPermissionGranted(Manifest.permission.READ_CALL_LOG);
        final long directoryId = waitForDirectoryId();
        final Uri contactsFilterUri = getContactsFilterUri(directoryId);
        try (Cursor c = mResolver.query(contactsFilterUri, null, null, null, null)) {
            assertNull(c);
        }
        final Uri phoneLookupUri = getPhoneLookupUri(directoryId);
        try (Cursor c = mResolver.query(phoneLookupUri, null, null, null, null)) {
            assertNull(c);
        }
    }

    @Test
    public void testQueryDirectoryWithoutPermissions() throws Exception {
        // Assert for clarity that the host side setup permissions correctly
        assertSelfPermissionDenied(Manifest.permission.WRITE_CONTACTS);
        assertSelfPermissionDenied(Manifest.permission.READ_CALL_LOG);
        final long directoryId = waitForDirectoryId();
        final Uri contactsFilterUri = getContactsFilterUri(directoryId);
        try (Cursor c = mResolver.query(contactsFilterUri, null, null, null, null)) {
            // Without permissions, the query should fail and return null.
            assertNull("Directories without WRITE_CONTACTS should not receive queries", c);
        }
    }

    @Test
    public void testQueryDirectoryWithoutPermissions_requirePermissionsForDirectoryQueriesDisabled()
            throws Exception {
        // Assert for clarity that the host side setup permissions correctly
        assertSelfPermissionDenied(Manifest.permission.WRITE_CONTACTS);
        assertSelfPermissionDenied(Manifest.permission.READ_CALL_LOG);
        final long directoryId = waitForDirectoryId();
        final Uri contactsFilterUri = getContactsFilterUri(directoryId);
        try (Cursor c = mResolver.query(contactsFilterUri, null, null, null, null)) {
            assertNotNull(c);
        }
        final Uri phoneLookupUri = getPhoneLookupUri(directoryId);
        try (Cursor c = mResolver.query(phoneLookupUri, null, null, null, null)) {
            assertNotNull(c);
        }
    }

    private Uri getPhoneLookupUri(long directoryId) {
        return ContactsContract.PhoneLookup.CONTENT_FILTER_URI
                .buildUpon()
                .appendPath("123")
                .appendQueryParameter(
                        ContactsContract.DIRECTORY_PARAM_KEY, String.valueOf(directoryId))
                .build();
    }

    private Uri getContactsFilterUri(long directoryId) {
        return Contacts.CONTENT_FILTER_URI
                .buildUpon()
                .appendPath("a")
                .appendQueryParameter(
                        ContactsContract.DIRECTORY_PARAM_KEY, String.valueOf(directoryId))
                .build();
    }

    /**
     * Blocks until a directory row to exist and for the directory to be queryable.
     *
     * Directories are created asynchronously by the contacts provider and there doesn't appear to
     * be any guarantee that a new provider will be detected before returning the result for the
     * query.
     */
    private long waitForDirectoryId() throws Exception {
        // Use a sequence of increasing delays rather than PollingCheck to avoid introducing
        // contention that may interfere with the provider being able to actually do the
        // initialization we're waiting for. Maximum wait time is 31 seconds not counting the
        // latency of doing the queries.
        long[] delays = {0, 1000, 2000, 4000, 8000, 16000};
        long directoryId = -1;

        // 1. Wait for directory row to exist
        for (long delay : delays) {
            if (delay > 0) {
                SystemClock.sleep(delay);
            }
            directoryId = getDirectoryId();
            if (directoryId != -1) {
                break;
            }
        }

        assertNotEquals("waitForDirectory timeout", -1, directoryId);

        // 2. Use a dummy query to verify mDirectoryCache in ContactsProvider is populated.
        // We temporarily adopt WRITE_CONTACTS permission to verify the directory is queryable
        // regardless of the permissions granted/revoked to the package for the test.
        final Uri checkUri =
                ContactsContract.Contacts.CONTENT_FILTER_URI
                        .buildUpon()
                        .appendPath("a")
                        .appendQueryParameter(
                                ContactsContract.DIRECTORY_PARAM_KEY, String.valueOf(directoryId))
                        .build();

        boolean queryable = false;
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        "android.permission.READ_COMPAT_CHANGE_CONFIG",
                        "android.permission.LOG_COMPAT_CHANGE",
                        "android.permission.WRITE_CONTACTS");
        try {
            for (long delay : delays) {
                if (delay > 0) {
                    SystemClock.sleep(delay);
                }
                try (Cursor c = mResolver.query(checkUri, null, null, null, null)) {
                    if (c != null) {
                        queryable = true;
                        break;
                    }
                } catch (Exception e) {
                    // Ignore exceptions during startup
                }
            }
        } finally {
            // Restore the original adopted permissions
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(
                            "android.permission.READ_COMPAT_CHANGE_CONFIG",
                            "android.permission.LOG_COMPAT_CHANGE");
        }

        assertTrue("Timeout waiting for directory to be queryable", queryable);

        return directoryId;
    }


    private long getDirectoryId() {
        try (Cursor c =
                mResolver.query(
                        Directory.CONTENT_URI,
                        new String[] {Directory._ID},
                        Directory.DIRECTORY_AUTHORITY + "=?",
                        new String[] {CtsDirectoryProvider.AUTHORITY},
                        null)) {
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        }
        return -1;
    }

    private void assertSelfPermissionGranted(String permission) {
        assertEquals(
                PackageManager.PERMISSION_GRANTED,
                ApplicationProvider.getApplicationContext().checkSelfPermission(permission));
    }

    private void assertSelfPermissionDenied(String permission) {
        assertEquals(
                PackageManager.PERMISSION_DENIED,
                ApplicationProvider.getApplicationContext().checkSelfPermission(permission));
    }
}
