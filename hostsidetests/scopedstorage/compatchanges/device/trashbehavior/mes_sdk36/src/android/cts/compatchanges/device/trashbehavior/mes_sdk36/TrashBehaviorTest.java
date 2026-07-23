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

package android.cts.compatchanges.device.trashbehavior.mes_sdk36;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.MediaStore.MediaColumns;
import android.provider.cts.media.modern.MediaProviderTestUtils;

import androidx.test.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

@RunWith(AndroidJUnit4.class)
public class TrashBehaviorTest {
    private static final String TAG = "TrashBehaviorTest";

    private Context mContext;
    private ContentResolver mContentResolver;
    private Instrumentation mInstrumentation;
    private String mVolumeName = MediaStore.VOLUME_EXTERNAL_PRIMARY;

    @Before
    public void setUp() throws Exception {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mContext = InstrumentationRegistry.getTargetContext();
        mContentResolver = mContext.getContentResolver();

        mInstrumentation
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        "android.permission.INTERACT_ACROSS_USERS_FULL",
                        "android.permission.MANAGE_EXTERNAL_STORAGE");
    }

    @After
    public void tearDown() throws Exception {
        mInstrumentation.getUiAutomation().dropShellPermissionIdentity();
    }

    @Test
    public void testLegacyTrashBehaviorViaUpdate() throws Exception {
        final String testDirectoryName = "test_media_dir_" + System.nanoTime();
        final File downloadDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File baseTestDirectory = new File(downloadDir, testDirectoryName);

        final File nestedFolder = new File(baseTestDirectory, "nested_folder");

        try {
            nestedFolder.mkdirs();

            final File testImageFile = new File(nestedFolder, "example_image.jpg");
            // use a standard test resource
            MediaProviderTestUtils.stageFile(R.raw.lg_g4_iso_800_jpg, testImageFile);

            MediaProviderTestUtils.scanFile(testImageFile);
            MediaProviderTestUtils.waitForIdle();

            // Apps with MANAGE_EXTERNAL_STORAGE permission also receive directory rows in queries
            // as they are not filtered out by MEDIA_TYPE_NONE.
            // Expected count is 2 (image + directory).
            verifyFileCounts(
                    "Before Trashing: All files should be non-trashed.",
                    /* expectedNonTrashedCount */ 2,
                    /* expectedTrashedCount */ 0,
                    baseTestDirectory.getName());

            // Get URI for the file
            Uri uri = null;
            try (Cursor c =
                    mContentResolver.query(
                            MediaStore.Files.getContentUri(mVolumeName),
                            new String[] {MediaColumns._ID},
                            MediaColumns.DATA + " = ?",
                            new String[] {testImageFile.getAbsolutePath()},
                            null)) {
                if (c != null && c.moveToFirst()) {
                    long id = c.getLong(0);
                    uri = MediaStore.Files.getContentUri(mVolumeName, id);
                }
            }
            assertNotNull("Uri should not be null", uri);

            // Trash the file using ContentResolver update
            final Bundle extras = new Bundle();
            final ContentValues values = new ContentValues();
            values.put(MediaColumns.IS_TRASHED, 1);
            int updated = mContentResolver.update(uri, values, extras);
            assertEquals("Should update 1 row", 1, updated);

            MediaProviderTestUtils.waitForIdle();
            assertFalse("Original file should not exist", testImageFile.exists());

            // The image is now trashed, but the directory remains non-trashed.
            verifyFileCounts(
                    "After Trashing: Expected 1 non-trashed and 1 trashed items.",
                    /* expectedNonTrashedCount */ 1,
                    /* expectedTrashedCount */ 1,
                    baseTestDirectory.getName());

            // Restore the file using ContentResolver update
            values.clear();
            values.put(MediaColumns.IS_TRASHED, 0);
            updated = mContentResolver.update(uri, values, extras);
            assertEquals("Should update 1 row", 1, updated);

            MediaProviderTestUtils.waitForIdle();
            assertTrue("Original file should exist again", testImageFile.exists());

            // Both the image and the directory are non-trashed again.
            verifyFileCounts(
                    "After Restoration: All files should be non-trashed again.",
                    /* expectedNonTrashedCount */ 2,
                    /* expectedTrashedCount */ 0,
                    baseTestDirectory.getName());

        } finally {
            if (baseTestDirectory != null && baseTestDirectory.exists()) {
                MediaProviderTestUtils.deleteContentsAndDir(baseTestDirectory);
            }
        }
    }

    private void verifyFileCounts(
            String message,
            int expectedNonTrashedCount,
            int expectedTrashedCount,
            String directoryName)
            throws Exception {
        int actualNonTrashedCount = getFilesCountInDir(directoryName, MediaStore.MATCH_EXCLUDE);
        int actualTrashedCount = getFilesCountInDir(directoryName, MediaStore.MATCH_ONLY);

        assertEquals(
                message + " (Non-trashed count)", expectedNonTrashedCount, actualNonTrashedCount);
        assertEquals(message + " (Trashed count)", expectedTrashedCount, actualTrashedCount);
    }

    private int getFilesCountInDir(String dirName, int matchTrashValue) {
        String[] projection = new String[] {MediaColumns._ID};
        String selection = MediaColumns.RELATIVE_PATH + " LIKE ?";
        String[] selectionArgs = new String[] {"%/" + dirName + "%"};

        Bundle queryArgs = new Bundle();
        queryArgs.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection);
        queryArgs.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs);
        queryArgs.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, matchTrashValue);

        try (Cursor cursor =
                mContentResolver.query(
                        MediaStore.Files.getContentUri(mVolumeName), projection, queryArgs, null)) {
            return cursor == null ? 0 : cursor.getCount();
        }
    }
}
