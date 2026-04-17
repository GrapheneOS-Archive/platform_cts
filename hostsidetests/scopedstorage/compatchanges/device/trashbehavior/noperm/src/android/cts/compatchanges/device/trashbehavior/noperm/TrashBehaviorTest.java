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

package android.cts.compatchanges.device.trashbehavior.noperm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.app.compat.CompatChanges;
import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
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
    private static final long TRASH_BEHAVIOR_CHANGE = 461429441L;

    private Context mContext;
    private ContentResolver mContentResolver;
    private Instrumentation mInstrumentation;
    private String mVolumeName = MediaStore.VOLUME_EXTERNAL_PRIMARY;

    @Before
    public void setUp() throws Exception {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mContext = InstrumentationRegistry.getTargetContext();
        mContentResolver = mContext.getContentResolver();
    }

    @After
    public void tearDown() throws Exception {
        mInstrumentation.getUiAutomation().dropShellPermissionIdentity();
    }

    @Test
    public void testMarkFileAsTrashed_noPermission_throwsSecurityException() throws Exception {
        mInstrumentation
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        "android.permission.LOG_COMPAT_CHANGE",
                        "android.permission.READ_COMPAT_CHANGE_CONFIG",
                        "android.permission.INTERACT_ACROSS_USERS_FULL");

        assertTrue(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE));
        final String testDirectoryName = "test_media_dir_" + System.nanoTime();
        final File downloadDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File baseTestDirectory = new File(downloadDir, testDirectoryName);

        final File nestedFolder = new File(baseTestDirectory, "nested_folder");
        final File deeplyNestedFolder = new File(nestedFolder, "deeply_nested_folder");

        try {
            deeplyNestedFolder.mkdirs();

            final File testImageFile = new File(deeplyNestedFolder, "example_image.jpg");
            MediaProviderTestUtils.stageFile(
                    android.cts.compatchanges.device.trashbehavior.noperm.R.raw.lg_g4_iso_800_jpg,
                    testImageFile);

            MediaProviderTestUtils.scanFile(testImageFile);

            // before Trashing
            MediaProviderTestUtils.waitForIdle();
            verifyFileCounts(
                    "Before Trashing: file should be non-trashed.",
                    /* expectedNonTrashedCount */ 1,
                    /* expectedTrashedCount */ 0,
                    baseTestDirectory.getName());

            // trashing deeplyNestedFolder should throw SecurityException as this app has no perm
            mInstrumentation
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(
                            "android.permission.LOG_COMPAT_CHANGE",
                            "android.permission.READ_COMPAT_CHANGE_CONFIG",
                            "android.permission.INTERACT_ACROSS_USERS_FULL");

            assertThrows(
                    SecurityException.class,
                    () -> {
                        MediaStore.trashFile(
                                mContentResolver, deeplyNestedFolder.getAbsolutePath());
                    });

            // after Trashing failed
            MediaProviderTestUtils.waitForIdle();
            verifyFileCounts(
                    "After Trashing Failed: file should be non-trashed.",
                    /* expectedNonTrashedCount */ 1,
                    /* expectedTrashedCount */ 0,
                    baseTestDirectory.getName());

            assertTrue("Original nested folder should exist", nestedFolder.exists());
            assertTrue(
                    "Original deeplyNestedFolder folder should exist", deeplyNestedFolder.exists());
            assertTrue("Original file should exist", testImageFile.exists());

        } finally {
            MediaProviderTestUtils.deleteContentsAndDir(baseTestDirectory);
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
