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

package android.provider.cts.contacts;

import static org.junit.Assert.fail;

import android.Manifest;
import android.app.AppOpsManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Process;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.ContactsContract;
import android.provider.ContactsContract.Contacts;
import android.provider.ContactsContract.RawContacts;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import junit.framework.AssertionFailedError;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;

import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Map;

/**
 * Abstract base class for running the comprehensive ContactsContract_AllUriTest suite
 * across different permission conditions (Standard, MANAGE_CONTACTS Fallback, Soft Denial).
 */
public abstract class AbstractContactsContract_AllUriTest {
    private static final String TAG = "AbstractAllUriTest";
    private static final String OPSTR_MANAGE_CONTACTS = "android:manage_contacts";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    public enum PermissionMode {
        STANDARD_PERMISSIONS,
        MANAGE_CONTACTS_FALLBACK,
        SOFT_DENIAL_NO_PERMISSIONS
    }

    protected abstract PermissionMode getPermissionMode();

    private static final String[][] URIs = ContactsUriUtils.URIs;
    private static final Map<String, ContentValues> URI_INSERT_VALUES =
            ContactsUriUtils.URI_INSERT_VALUES;
    private static final String[] ARG1 = {"-1"};

    private Context mContext;
    private ContentResolver mResolver;
    private AppOpsManager mAppOpsManager;
    private ArrayList<String> mFailures;

    protected Context getContext() {
        return mContext;
    }

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mFailures = new ArrayList<>();
        mResolver = mContext.getContentResolver();
        mAppOpsManager = mContext.getSystemService(AppOpsManager.class);

        applyPermissionMode(getPermissionMode());
    }

    @After
    public void tearDown() throws Exception {
        resetAppOps();
        if (mFailures != null && !mFailures.isEmpty()) {
            fail("mFailures is not empty. Did you forget to call failIfFailed()?");
        }
    }

    private void applyPermissionMode(PermissionMode mode) {
        resetAppOps();
        switch (mode) {
            case STANDARD_PERMISSIONS -> {
                setAppOpMode(AppOpsManager.OPSTR_READ_CONTACTS, AppOpsManager.MODE_ALLOWED);
                setAppOpMode(AppOpsManager.OPSTR_WRITE_CONTACTS, AppOpsManager.MODE_ALLOWED);
                setAppOpMode(OPSTR_MANAGE_CONTACTS, AppOpsManager.MODE_ERRORED);
            }
            case MANAGE_CONTACTS_FALLBACK -> {
                setAppOpMode(AppOpsManager.OPSTR_READ_CONTACTS, AppOpsManager.MODE_ERRORED);
                setAppOpMode(AppOpsManager.OPSTR_WRITE_CONTACTS, AppOpsManager.MODE_ERRORED);
                setAppOpMode(OPSTR_MANAGE_CONTACTS, AppOpsManager.MODE_ALLOWED);
            }
            case SOFT_DENIAL_NO_PERMISSIONS -> {
                setAppOpMode(AppOpsManager.OPSTR_READ_CONTACTS, AppOpsManager.MODE_ERRORED);
                setAppOpMode(AppOpsManager.OPSTR_WRITE_CONTACTS, AppOpsManager.MODE_ERRORED);
                setAppOpMode(OPSTR_MANAGE_CONTACTS, AppOpsManager.MODE_ERRORED);
            }
        }
    }

    private void setAppOpMode(String op, int mode) {
        SystemUtil.runWithShellPermissionIdentity(
                () -> {
                    mAppOpsManager.setUidMode(op, Process.myUid(), mode);
                    mAppOpsManager.setMode(op, Process.myUid(), getContext().getPackageName(), mode);
                },
                Manifest.permission.MANAGE_APP_OPS_MODES);
    }

    private void resetAppOps() {
        // Reset AppOps to MODE_ALLOWED (the default state when permissions are granted in standard environment).
        setAppOpMode(AppOpsManager.OPSTR_READ_CONTACTS, AppOpsManager.MODE_ALLOWED);
        setAppOpMode(AppOpsManager.OPSTR_WRITE_CONTACTS, AppOpsManager.MODE_ALLOWED);
        setAppOpMode(OPSTR_MANAGE_CONTACTS, AppOpsManager.MODE_ALLOWED);
    }

    protected boolean isSoftDenialMode() {
        return getPermissionMode() == PermissionMode.SOFT_DENIAL_NO_PERMISSIONS;
    }

    private void addFailure(String message, Throwable th) {
        Log.e(TAG, "Failed: " + message, th);

        final int MAX = 100;
        if (mFailures.size() == MAX) {
            mFailures.add("Too many failures.");
        } else if (mFailures.size() < MAX) {
            mFailures.add(message);
        }
    }

    private void failIfFailed() {
        if (mFailures == null) {
            fail("mFailures is null");
        }
        if (!mFailures.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append("Following test(s) failed:\n");
            for (String message : mFailures) {
                sb.append(message);
                sb.append("\n");
            }
            mFailures.clear();
            fail(sb.toString());
        }
    }

    private String[] getColumns(Uri uri) {
        try (Cursor c = mResolver.query(uri, null, "1=2", null, null)) {
            if (c != null) {
                return c.getColumnNames();
            }
        } catch (Exception ignored) {
            // Ignored: some URIs do not support query or may fail during column discovery.
        }
        return new String[0];
    }

    private String[] getColumnsWithAdminPermissions(Uri uri) {
        setAppOpMode(AppOpsManager.OPSTR_READ_CONTACTS, AppOpsManager.MODE_ALLOWED);
        setAppOpMode(OPSTR_MANAGE_CONTACTS, AppOpsManager.MODE_ALLOWED);
        try {
            return getColumns(uri);
        } finally {
            applyPermissionMode(getPermissionMode());
        }
    }

    private ContentValues getContentValues(String[] path) {
        ContentValues cv = new ContentValues();
        if (URI_INSERT_VALUES.containsKey(path[0])) {
            cv.putAll(URI_INSERT_VALUES.get(path[0]));
        } else {
            Uri uri = ContactsUriUtils.getUri(path);
            String[] cols = getColumnsWithAdminPermissions(uri);
            if (cols != null && cols.length > 0) {
                cv.put(cols[0], "1");
            } else {
                cv.put("_id", 1);
            }
        }
        return cv;
    }

    private boolean isRejectedInsert(Uri targetUri, Uri resultUri) {
        if (resultUri == null) return true;
        Uri rejectedUri = targetUri.buildUpon().appendPath("0").build();
        return resultUri.equals(rejectedUri);
    }

    private boolean isUnsupportedUpdateUri(Uri uri) {
        return uri.toString().startsWith("content://com.android.contacts/profile/raw_contacts");
    }

    private Uri insertTestRowWithAdminPermissions(Uri uri, String[] path) {
        if (!ContactsUriUtils.supportsInsert(path)) return null;
        ContentValues cv = getContentValues(path);
        setAppOpMode(AppOpsManager.OPSTR_READ_CONTACTS, AppOpsManager.MODE_ALLOWED);
        setAppOpMode(AppOpsManager.OPSTR_WRITE_CONTACTS, AppOpsManager.MODE_ALLOWED);
        setAppOpMode(OPSTR_MANAGE_CONTACTS, AppOpsManager.MODE_ALLOWED);
        try {
            Uri result = mResolver.insert(uri, cv);
            if (result != null && !isRejectedInsert(uri, result)) {
                return result;
            }
        } catch (Exception ignored) {
            // Ignored: URIs that do not support insert will fail gracefully.
        } finally {
            applyPermissionMode(getPermissionMode());
        }
        return null;
    }

    private void cleanupTestRowWithAdminPermissions(Uri insertedUri) {
        if (insertedUri != null) {
            setAppOpMode(AppOpsManager.OPSTR_READ_CONTACTS, AppOpsManager.MODE_ALLOWED);
            setAppOpMode(AppOpsManager.OPSTR_WRITE_CONTACTS, AppOpsManager.MODE_ALLOWED);
            setAppOpMode(OPSTR_MANAGE_CONTACTS, AppOpsManager.MODE_ALLOWED);
            try {
                mResolver.delete(insertedUri, null, null);
            } catch (Exception ignored) {
                // Ignored: best-effort cleanup of temporary test row.
            } finally {
                applyPermissionMode(getPermissionMode());
            }
        }
    }

    private void checkQueryExecutable(Uri uri, String[] path,
            String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        Uri insertedUri = insertTestRowWithAdminPermissions(uri, path);
        try {
            applyPermissionMode(getPermissionMode());

            if (isSoftDenialMode()) {
                assertQuerySoftDenied(uri, projection, selection, selectionArgs, sortOrder);
                return;
            }

            try (Cursor c = mResolver.query(uri, projection, selection,
                    selectionArgs, sortOrder)) {
                if (insertedUri != null && selection == null && (c == null || c.getCount() == 0)) {
                    addFailure("Query on '" + uri + "' returned 0 rows under "
                            + getPermissionMode() + " mode.", null);
                } else if (c != null) {
                    c.moveToFirst();
                }
            } catch (Throwable th) {
                addFailure("Query failed: URI=" + uri + " Message=" + th.getMessage(), th);
            }

            // With CancellationSignal.
            try (Cursor c = mResolver.query(uri, projection, selection,
                    selectionArgs, sortOrder, new CancellationSignal())) {
                if (c != null) c.moveToFirst();
            } catch (Throwable th) {
                addFailure("Query with cancel failed: URI=" + uri + " Message=" + th.getMessage(), th);
            }

            // With limit.
            try (Cursor c = mResolver.query(
                    uri.buildUpon().appendQueryParameter(
                            ContactsContract.LIMIT_PARAM_KEY, "0").build(),
                    projection, selection, selectionArgs, sortOrder)) {
                if (c != null) c.moveToFirst();
            } catch (Throwable th) {
                addFailure("Query with limit failed: URI=" + uri + " Message=" + th.getMessage(), th);
            }

            // With account.
            try (Cursor c = mResolver.query(
                    uri.buildUpon()
                            .appendQueryParameter(RawContacts.ACCOUNT_NAME, "a")
                            .appendQueryParameter(RawContacts.ACCOUNT_TYPE, "b")
                            .appendQueryParameter(RawContacts.DATA_SET, "c")
                            .build(),
                    projection, selection, selectionArgs, sortOrder)) {
                if (c != null) c.moveToFirst();
            } catch (Throwable th) {
                addFailure("Query with account failed: URI=" + uri + " Message=" + th.getMessage(), th);
            }
        } finally {
            cleanupTestRowWithAdminPermissions(insertedUri);
        }
    }

    private void assertQuerySoftDenied(Uri uri,
            String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        try (Cursor c = mResolver.query(uri, projection, selection, selectionArgs, sortOrder)) {
            if (c != null && c.getCount() > 0) {
                addFailure("Query on '" + uri + "' returned " + c.getCount()
                        + " rows under soft denial mode.", null);
            }
        } catch (SecurityException expected) {
            // Expected for manifest path-permissions requiring GLOBAL_SEARCH
        } catch (Exception e) {
            addFailure("Query on '" + uri + "' threw unexpected exception under soft denial: " + e, e);
        }
    }

    private void checkQueryNotExecutable(Uri uri,
            String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        try {
            try (Cursor c = mResolver.query(uri, projection, selection,
                    selectionArgs, sortOrder)) {
                if (c != null) c.moveToFirst();
            }
        } catch (Throwable th) {
            // pass.
            return;
        }
        addFailure("Query on " + uri + " expected to fail, but succeeded.", null);
    }

    // =========================================================================
    // Core Test Suite Methods
    // =========================================================================

    /** Make sure all URLs are accessible with all arguments = null. */
    @Test
    public void testSelect() {
        for (String[] path : URIs) {
            if (!ContactsUriUtils.supportsQuery(path)) continue;
            final Uri uri = ContactsUriUtils.getUri(path);

            checkQueryExecutable(uri, path, null, null, null, null);
        }
        failIfFailed();
    }

    @Test
    public void testNoHiddenColumns() {
        for (String[] path : URIs) {
            if (!ContactsUriUtils.supportsQuery(path)) continue;
            final Uri uri = ContactsUriUtils.getUri(path);

            for (String column : getColumns(uri)) {
                if (column.toLowerCase().startsWith(ContactsContract.HIDDEN_COLUMN_PREFIX)) {
                    addFailure("Uri " + uri + " returned hidden column " + column, null);
                }
            }
        }
        failIfFailed();
    }

    /** Make sure all URLs are accessible with a selection. */
    @Test
    public void testSelectWithSelection() {
        for (String[] path : URIs) {
            if (!ContactsUriUtils.supportsQuery(path)) continue;
            final Uri uri = ContactsUriUtils.getUri(path);

            checkQueryExecutable(uri, path, null, "1=?", ARG1, null);
        }
        failIfFailed();
    }

    /**
     * Make sure all URLs are accessible with a projection.
     */
    @Test
    @Ignore("Temporarily disabled due to taking too much time.")
    public void testSelectWithProjection() {
        for (String[] path : URIs) {
            if (!ContactsUriUtils.supportsQuery(path)) continue;
            final Uri uri = ContactsUriUtils.getUri(path);

            for (String column : getColumns(uri)) {
                // Some columns are not selectable alone due to bugs, and we don't want to fix them
                // in order to avoid expanding the differences between versions, so here're some
                // hacks to make it work...

                String[] projection = {column};

                final String u = path[0];
                if ((u.startsWith("content://com.android.contacts/status_updates")
                        || u.startsWith("content://com.android.contacts/profile/status_updates"))
                        && ("im_handle".equals(column)
                        || "im_account".equals(column)
                        || "protocol".equals(column)
                        || "custom_protocol".equals(column)
                        || "presence_raw_contact_id".equals(column)
                )) {
                    // These columns only show up when the projection contains certain columns.

                    projection = new String[]{"mode", column};
                } else if ((u.startsWith("content://com.android.contacts/search_suggest_query")
                        || u.startsWith("content://contacts/search_suggest_query"))
                        && "suggest_intent_action".equals(column)) {
                    // Can't be included in the projection due to a bug in GlobalSearchSupport.
                    continue;
                } else if (RawContacts.BACKUP_ID.equals(column)) {
                    // Some URIs don't support a projection with BACKUP_ID only.
                    projection = new String[]{RawContacts.BACKUP_ID, RawContacts.SOURCE_ID};
                }

                checkQueryExecutable(uri, path,
                        projection, // projection
                        null, // selection
                        null, // selection args
                        null // sort order
                );
            }
        }
        failIfFailed();
    }

    /**
     * Make sure all URLs are accessible with a selection.
     */
    @Test
    @Ignore("Temporarily disabled due to taking too much time.")
    public void testSelectWithSelectionUsingColumns() {
        for (String[] path : URIs) {
            if (!ContactsUriUtils.supportsQuery(path)) continue;
            final Uri uri = ContactsUriUtils.getUri(path);

            for (String column : getColumns(uri)) {
                checkQueryExecutable(uri, path,
                        null, // projection
                        column + "=?", // selection
                        ARG1, // , // selection args
                        null // sort order
                );
            }
        }
        failIfFailed();
    }

    /**
     * Make sure all URLs are accessible with an order-by.
     */
    @Test
    @Ignore("Temporarily disabled due to taking too much time.")
    public void testSelectWithSortOrder() {
        for (String[] path : URIs) {
            if (!ContactsUriUtils.supportsQuery(path)) continue;
            final Uri uri = ContactsUriUtils.getUri(path);

            for (String column : getColumns(uri)) {
                checkQueryExecutable(uri, path,
                        null, // projection
                        "1=2", // selection
                        null, // , // selection args
                        column // sort order
                );
            }
        }
        failIfFailed();
    }

    /** Make sure all URLs are accessible with all arguments. */
    @Test
    public void testSelectWithAllArgs() {
        for (String[] path : URIs) {
            if (!ContactsUriUtils.supportsQuery(path)) continue;
            final Uri uri = ContactsUriUtils.getUri(path);

            String[] cols = getColumnsWithAdminPermissions(uri);
            if (cols == null || cols.length == 0) continue;
            final String[] projection = {cols[0]};

            checkQueryExecutable(uri, path, projection, "1=?", ARG1, cols[0]);
        }
        failIfFailed();
    }

    @Test
    public void testNonSelect() {
        for (String[] path : URIs) {
            if (ContactsUriUtils.supportsQuery(path)) continue;
            final Uri uri = ContactsUriUtils.getUri(path);

            checkQueryNotExecutable(uri, null, null, null, null);
        }
        failIfFailed();
    }

    private void checkColumnAccessible(Uri uri, String column) {
        try {
            try (Cursor c = mResolver.query(
                    uri, new String[]{column}, column + "=0", null, column
            )) {
                if (c != null) c.moveToFirst();
            }
        } catch (Throwable th) {
            addFailure("Query failed: URI=" + uri + " Message=" + th.getMessage(), th);
        }
    }

    /** Test for {@link #checkColumnAccessible} */
    @Test
    public void testCheckColumnAccessible() {
        if (isSoftDenialMode()) return;
        checkColumnAccessible(Contacts.CONTENT_URI, "x_times_contacted");
        try {
            failIfFailed();
        } catch (AssertionError expected) {
            return; // expected.
        }
        fail("Failed to detect issue.");
    }

    private void checkColumnNotAccessibleInner(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        try {
            try (Cursor c = mResolver.query(uri, projection, selection,
                    selectionArgs, sortOrder)) {
                if (c != null) c.moveToFirst();
            }
        } catch (IllegalArgumentException th) {
            // pass.
            return;
        }
        addFailure("Query on " + uri +
                " expected to throw IllegalArgumentException, but succeeded.", null);
    }

    private void checkColumnNotAccessible(Uri uri, String column) {
        checkColumnNotAccessibleInner(uri, new String[] {column}, null, null, null);
        checkColumnNotAccessibleInner(uri, null, column + "=1", null, null);
        checkColumnNotAccessibleInner(uri, null, null, null, /* order by */ column);
    }

    /** Test for {@link #checkColumnNotAccessible} */
    @Test
    public void testCheckColumnNotAccessible() {
        if (isSoftDenialMode()) return;
        checkColumnNotAccessible(Contacts.CONTENT_URI, "times_contacted");
        try {
            failIfFailed();
        } catch (AssertionError expected) {
            return; // expected.
        }
        fail("Failed to detect issue.");
    }

    /** Make sure the x_ columns are not accessible. */
    @Test
    public void testProhibitedColumns() {
        if (isSoftDenialMode()) return;
        for (String[] path : URIs) {
            final Uri uri = ContactsUriUtils.getUri(path);
            if (ContactsUriUtils.supportsTimesContacted(path)) {
                checkColumnAccessible(uri, "times_contacted");
                checkColumnAccessible(uri, "last_time_contacted");

                checkColumnNotAccessible(uri, "X_times_contacted");
                checkColumnNotAccessible(uri, "X_slast_time_contacted");
            }
            if (ContactsUriUtils.supportsTimesUsed(path)) {
                checkColumnAccessible(uri, "times_used");
                checkColumnAccessible(uri, "last_time_used");

                checkColumnNotAccessible(uri, "X_times_used");
                checkColumnNotAccessible(uri, "X_last_time_used");
            }
        }
        failIfFailed();
    }

    @Test
    public void testAllOperations() {
        for (String[] path : URIs) {
            final Uri uri = ContactsUriUtils.getUri(path);
            final ContentValues cv = getContentValues(path);

            if (ContactsUriUtils.supportsInsert(path)) {
                try {
                    Uri result = mResolver.insert(uri, cv);
                    if (isSoftDenialMode()) {
                        if (!isRejectedInsert(uri, result)) {
                            addFailure("Insert on '" + uri + "' returned valid URI '" + result
                                    + "' under soft denial mode.", null);
                        }
                    } else {
                        if (isRejectedInsert(uri, result)) {
                            addFailure("Insert on '" + uri + "' returned rejected URI '" + result
                                    + "' under authorized mode (" + getPermissionMode() + ").", null);
                        }
                    }
                } catch (Exception e) {
                    addFailure("Insert on '" + uri + "' threw unexpected exception: " + e, e);
                }
            }

            if (ContactsUriUtils.supportsUpdate(path) && !isUnsupportedUpdateUri(uri)) {
                Uri insertedUri = insertTestRowWithAdminPermissions(uri, path);
                try {
                    applyPermissionMode(getPermissionMode());
                    Uri targetUri = (insertedUri != null) ? insertedUri : uri;
                    int count = mResolver.update(targetUri, cv, insertedUri != null ? null : "1=2", null);

                    if (isSoftDenialMode()) {
                        if (count > 0) {
                            addFailure("Update on '" + targetUri + "' updated " + count
                                    + " rows under soft denial mode.", null);
                        }
                    } else if (insertedUri != null) {
                        if (count == 0) {
                            addFailure("Update on '" + insertedUri + "' returned 0 updated rows under "
                                    + getPermissionMode() + " mode.", null);
                        }
                    }
                } catch (Exception e) {
                    addFailure("Update on '" + uri + "' threw unexpected exception: " + e, e);
                } finally {
                    cleanupTestRowWithAdminPermissions(insertedUri);
                }
            }

            if (ContactsUriUtils.supportsDelete(path)) {
                Uri insertedUri = insertTestRowWithAdminPermissions(uri, path);
                try {
                    applyPermissionMode(getPermissionMode());
                    Uri targetUri = (insertedUri != null) ? insertedUri : uri;
                    int count = mResolver.delete(targetUri, insertedUri != null ? null : "1=2", null);

                    if (isSoftDenialMode()) {
                        if (count > 0) {
                            addFailure("Delete on '" + targetUri + "' deleted " + count
                                    + " rows under soft denial mode.", null);
                        }
                    } else if (insertedUri != null) {
                        if (count == 0) {
                            addFailure("Delete on '" + insertedUri + "' returned 0 deleted rows under "
                                    + getPermissionMode() + " mode.", null);
                        }
                    }
                } catch (Exception e) {
                    addFailure("Delete on '" + uri + "' threw unexpected exception: " + e, e);
                } finally {
                    cleanupTestRowWithAdminPermissions(insertedUri);
                }
            }
        }
        failIfFailed();
    }

    @Test
    public void testAllFileOperations() {
        for (String[] path : URIs) {
            final Uri uri = ContactsUriUtils.getUri(path);

            if (ContactsUriUtils.supportsRead(path)) {
                try (InputStream is = mResolver.openInputStream(uri)) {
                    if (isSoftDenialMode()) {
                        addFailure("openInputStream on '" + uri + "' succeeded under soft denial mode.", null);
                    }
                } catch (FileNotFoundException e) {
                    if (isSoftDenialMode()) {
                        if (e.getMessage() == null || !e.getMessage().contains("App op not allowed")) {
                            addFailure("openInputStream on '" + uri + "' threw unexpected FileNotFoundException under soft denial: " + e, e);
                        }
                    } else {
                        if (e.getMessage() != null && e.getMessage().contains("Stream I/O not supported")) {
                            addFailure("openInputStream on '" + uri + "' blocked under " + getPermissionMode() + ": " + e, e);
                        }
                    }
                } catch (SecurityException expected) {
                    // Expected for GLOBAL_SEARCH
                } catch (Exception e) {
                    if (!isSoftDenialMode()) {
                        addFailure("openInputStream on '" + uri + "' threw unexpected exception: " + e, e);
                    }
                }
            }

            if (ContactsUriUtils.supportsWrite(path)) {
                try (OutputStream os = mResolver.openOutputStream(uri)) {
                    if (isSoftDenialMode()) {
                        addFailure("openOutputStream on '" + uri + "' succeeded under soft denial mode.", null);
                    }
                } catch (FileNotFoundException e) {
                    if (isSoftDenialMode()) {
                        if (e.getMessage() == null || !e.getMessage().contains("App op not allowed")) {
                            addFailure("openOutputStream on '" + uri + "' threw unexpected FileNotFoundException under soft denial: " + e, e);
                        }
                    } else {
                        if (e.getMessage() != null && e.getMessage().contains("Stream I/O not supported")) {
                            addFailure("openOutputStream on '" + uri + "' blocked under " + getPermissionMode() + ": " + e, e);
                        }
                    }
                } catch (SecurityException expected) {
                    // Expected for GLOBAL_SEARCH
                } catch (Exception e) {
                    if (!isSoftDenialMode()) {
                        addFailure("openOutputStream on '" + uri + "' threw unexpected exception: " + e, e);
                    }
                }
            }
        }
        failIfFailed();
    }
}
