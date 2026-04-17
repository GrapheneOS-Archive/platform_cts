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

package android.cts.compatchanges.device.trashbehavior.mes;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
                        "android.permission.LOG_COMPAT_CHANGE",
                        "android.permission.READ_COMPAT_CHANGE_CONFIG",
                        "android.permission.INTERACT_ACROSS_USERS_FULL",
                        "android.permission.MANAGE_EXTERNAL_STORAGE");
    }

    @After
    public void tearDown() throws Exception {
        mInstrumentation.getUiAutomation().dropShellPermissionIdentity();
    }

    @Test
    public void verifyCompatChangeIsEnabled() {
        assertThat(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE)).isTrue();
    }

    @Test
    public void verifyCompatChangeIsDisabled() {
        assertThat(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE)).isFalse();
    }

    @Test
    public void testMarkFileAsTrashedAndRestored() throws Exception {
        assertTrue(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE));
        final String testDirectoryName = "test_media_dir_" + System.nanoTime();
        final File downloadDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File baseTestDirectory = new File(downloadDir, testDirectoryName);

        final File nestedFolder = new File(baseTestDirectory, "nested_folder");
        final File deeplyNestedFolder = new File(nestedFolder, "deeply_nested_folder");

        final File trashedDir =
                new File(MediaProviderTestUtils.getVolumePath(mVolumeName), ".trash-storage");

        try {
            deeplyNestedFolder.mkdirs();

            final File testImageFile = new File(deeplyNestedFolder, "example_image.jpg");
            MediaProviderTestUtils.stageFile(
                    android.cts.compatchanges.device.trashbehavior.mes.R.raw.lg_g4_iso_800_jpg,
                    testImageFile);

            MediaProviderTestUtils.scanFile(testImageFile);

            // before Trashing
            MediaProviderTestUtils.waitForIdle();
            verifyFileCounts(
                    "Before Trashing: All files should be non-trashed.",
                    /* expectedNonTrashedCount */ 3,
                    /* expectedTrashedCount */ 0,
                    baseTestDirectory.getName());

            // trashing deeplyNestedFolder
            String trashedPath =
                    MediaStore.trashFile(mContentResolver, deeplyNestedFolder.getAbsolutePath());

            assertFalse("Original folder should not exist", deeplyNestedFolder.exists());
            assertNotNull("Trashed path should not be null", trashedPath);
            assertTrue(
                    "Trashed path should be inside .trash-storage",
                    trashedPath.startsWith(trashedDir.getAbsolutePath()));

            File trashedDownloadDir = new File(trashedDir, downloadDir.getName());
            File trashedTestParentDir = new File(trashedDownloadDir, baseTestDirectory.getName());
            File trashedNestedDir = new File(trashedTestParentDir, nestedFolder.getName());

            assertTrue(
                    trashedTestParentDir.getPath() + " should exist",
                    trashedTestParentDir.exists());
            assertTrue(trashedNestedDir.getPath() + " should exist", trashedNestedDir.exists());

            // after Trashing
            MediaProviderTestUtils.waitForIdle();
            verifyFileCounts(
                    "After Trashing: Expected 2 non-trashed and 2 trashed items.",
                    /* expectedNonTrashedCount */ 2,
                    /* expectedTrashedCount */ 2,
                    baseTestDirectory.getName());

            // restore the trashed folder
            String restoredPath =
                    MediaStore.restoreFileFromTrash(mContentResolver, trashedPath, null);

            assertFalse("Trashed path should not exist", new File(trashedPath).exists());
            assertNotNull("Restored path should not be null", restoredPath);
            assertEquals(
                    "Original path should be equal to the Restored path",
                    deeplyNestedFolder.getAbsolutePath(),
                    restoredPath);

            MediaProviderTestUtils.waitForIdle();
            verifyFileCounts(
                    "After Restoration: All files should be non-trashed again.",
                    /* expectedNonTrashedCount */ 3,
                    /* expectedTrashedCount */ 0,
                    baseTestDirectory.getName());

        } finally {
            MediaProviderTestUtils.deleteContentsAndDir(baseTestDirectory);
            File trashedDownloadDir = new File(trashedDir, downloadDir.getName());
            if (trashedDownloadDir.exists()) {
                MediaProviderTestUtils.deleteContentsAndDir(trashedDownloadDir);
            }
        }
    }

    @Test
    public void testRestoreFileAlreadyExists_appendsSuffixToFileName() throws Exception {
        assertTrue(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE));
        final String testDirectoryName = "test_media_dir_" + System.nanoTime();
        final File downloadDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File baseTestDirectory = new File(downloadDir, testDirectoryName);
        final File trashedDir =
                new File(MediaProviderTestUtils.getVolumePath(mVolumeName), ".trash-storage");

        try {
            final String imageFileName = "image.jpeg";
            final String newImageFileName = "image (1).jpeg";
            baseTestDirectory.mkdirs();
            final File testImageFile1 = new File(baseTestDirectory, imageFileName);
            MediaProviderTestUtils.stageFile(
                    android.cts.compatchanges.device.trashbehavior.mes.R.raw.lg_g4_iso_800_jpg,
                    testImageFile1);

            MediaProviderTestUtils.scanFile(testImageFile1);

            String trashedPath =
                    MediaStore.trashFile(mContentResolver, testImageFile1.getAbsolutePath());

            // now create a file with the same name in the same directory
            final File testImageFile2 = new File(baseTestDirectory, imageFileName);
            MediaProviderTestUtils.stageFile(
                    android.cts.compatchanges.device.trashbehavior.mes.R.raw.lg_g4_iso_800_jpg,
                    testImageFile2);

            // now restore the trashed file
            String restoredPath =
                    MediaStore.restoreFileFromTrash(mContentResolver, trashedPath, null);

            final File restoredFile = new File(baseTestDirectory, newImageFileName);

            assertThat(testImageFile2.exists()).isTrue();
            assertThat(restoredFile.exists()).isTrue();
            assertThat(restoredPath).isEqualTo(restoredFile.getAbsolutePath());
        } finally {
            MediaProviderTestUtils.deleteContentsAndDir(baseTestDirectory);
            File trashedDownloadDir = new File(trashedDir, downloadDir.getName());
            if (trashedDownloadDir.exists()) {
                MediaProviderTestUtils.deleteContentsAndDir(trashedDownloadDir);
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
