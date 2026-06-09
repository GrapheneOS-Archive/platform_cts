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
import static org.junit.Assert.fail;

import android.app.Instrumentation;
import android.app.compat.CompatChanges;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.MediaStore.MediaColumns;
import android.provider.cts.media.modern.MediaProviderTestUtils;
import android.util.Log;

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
            MediaProviderTestUtils.stageFile(R.raw.lg_g4_iso_800_jpg, testImageFile);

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
            deleteTestDirectoriesAndTrashedContent(baseTestDirectory, downloadDir);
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
            MediaProviderTestUtils.stageFile(R.raw.lg_g4_iso_800_jpg, testImageFile1);

            MediaProviderTestUtils.scanFile(testImageFile1);

            String trashedPath =
                    MediaStore.trashFile(mContentResolver, testImageFile1.getAbsolutePath());

            // Wait for MediaProvider to process asynchronous empty directory cleanup
            MediaProviderTestUtils.waitForIdle();
            verifyFileCounts(
                    "After Trashing: Expected 0 non-trashed and 1 trashed items.",
                    /* expectedNonTrashedCount */ 0,
                    /* expectedTrashedCount */ 1,
                    baseTestDirectory.getName());

            // now create a file with the same name in the same directory
            final File testImageFile2 = new File(baseTestDirectory, imageFileName);
            MediaProviderTestUtils.stageFile(R.raw.lg_g4_iso_800_jpg, testImageFile2);

            // now restore the trashed file
            String restoredPath =
                    MediaStore.restoreFileFromTrash(mContentResolver, trashedPath, null);

            final File restoredFile = new File(baseTestDirectory, newImageFileName);

            assertThat(testImageFile2.exists()).isTrue();
            assertThat(restoredFile.exists()).isTrue();
            assertThat(restoredPath).isEqualTo(restoredFile.getAbsolutePath());
        } finally {
            deleteTestDirectoriesAndTrashedContent(baseTestDirectory, downloadDir);
        }
    }

    @Test
    public void testDirectAccessToTrashStorage_blocked() throws Exception {
        assertTrue(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE));
        final File trashedDir =
                new File(MediaProviderTestUtils.getVolumePath(mVolumeName), ".trash-storage");

        // 1. Direct mkdirs should fail
        final File newDirInTrash = new File(trashedDir, "direct_dir_" + System.nanoTime());
        assertFalse("Direct mkdirs in .trash-storage should be blocked", newDirInTrash.mkdirs());

        // 2. Direct file creation should fail
        final File newFileInTrash =
                new File(trashedDir, "direct_file_" + System.nanoTime() + ".jpg");
        try {
            newFileInTrash.createNewFile();
            fail("Direct file creation in .trash-storage should be blocked");
        } catch (Exception expected) {
            // FUSE EPERM often maps to IOException
        }

        // 3. Direct rename into .trash-storage should fail
        final File stageDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File stagedFile = new File(stageDir, "stage_file_" + System.nanoTime() + ".jpg");
        try {
            MediaProviderTestUtils.stageFile(R.raw.lg_g4_iso_800_jpg, stagedFile);

            assertFalse(
                    "Direct rename into .trash-storage should be blocked",
                    stagedFile.renameTo(newFileInTrash));
        } finally {
            if (stagedFile.exists()) {
                stagedFile.delete();
            }
        }
    }

    @Test
    public void testTrashAndRestorePrivatePath_throwsSecurityException() throws Exception {
        assertTrue(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE));
        final File volumeRoot = MediaProviderTestUtils.getVolumePath(mVolumeName);
        final File privateVictimDir =
                new File(volumeRoot, "Android/data/com.android.cts.victim/files");

        // 1. Trashing another app's private path should throw SecurityException
        final File privateVictimFile = new File(privateVictimDir, "secret.txt");
        try {
            MediaStore.trashFile(mContentResolver, privateVictimFile.getAbsolutePath());
            fail("Trashing another app's private path should throw SecurityException");
        } catch (SecurityException expected) {
        }

        // Stage a valid public file to test restore restriction
        final String testDirectoryName = "test_media_dir_" + System.nanoTime();
        final File downloadDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File baseTestDirectory = new File(downloadDir, testDirectoryName);
        try {
            baseTestDirectory.mkdirs();

            final File testImageFile = new File(baseTestDirectory, "example.jpg");
            MediaProviderTestUtils.stageFile(R.raw.lg_g4_iso_800_jpg, testImageFile);
            MediaProviderTestUtils.scanFile(testImageFile);
            MediaProviderTestUtils.waitForIdle();

            String trashedPath =
                    MediaStore.trashFile(mContentResolver, testImageFile.getAbsolutePath());
            MediaProviderTestUtils.waitForIdle();

            // 2. Restoring to another app's private path should throw SecurityException
            try {
                MediaStore.restoreFileFromTrash(
                        mContentResolver, trashedPath, privateVictimDir.getAbsolutePath());
                fail("Restoring to another app's private path should throw SecurityException");
            } catch (SecurityException expected) {
            }
        } finally {
            deleteTestDirectoriesAndTrashedContent(baseTestDirectory, downloadDir);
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

    /**
     * Verifies that marking a file as trashed via ContentResolver.update() moves it to the trash
     * directory, and restoring it moves it back.
     */
    @Test
    public void testMarkFileAsTrashedViaUpdate() throws Exception {
        assertTrue(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE));
        final String testDirectoryName = "test_media_dir_" + System.nanoTime();
        final File downloadDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File baseTestDirectory = new File(downloadDir, testDirectoryName);
        try {
            baseTestDirectory.mkdirs();

            final File testImageFile = new File(baseTestDirectory, "image.jpg");
            MediaProviderTestUtils.stageFile(
                    android.cts.compatchanges.device.trashbehavior.mes.R.raw.lg_g4_iso_800_jpg,
                    testImageFile);

            MediaProviderTestUtils.scanFile(testImageFile);
            MediaProviderTestUtils.waitForIdle();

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

            verifyFileCounts(
                    "Before Trashing: All files should be non-trashed.",
                    /* expectedNonTrashedCount */ 1,
                    /* expectedTrashedCount */ 0,
                    baseTestDirectory.getName());

            final Bundle extras = new Bundle();
            final ContentValues values = new ContentValues();
            values.put(MediaColumns.IS_TRASHED, 1);

            // Trash the file via update
            int updated = mContentResolver.update(uri, values, extras);
            assertEquals("Should update 1 row", 1, updated);

            MediaProviderTestUtils.waitForIdle();
            verifyFileCounts(
                    "After Trashing: Expected 0 non-trashed and 1 trashed items.",
                    /* expectedNonTrashedCount */ 0,
                    /* expectedTrashedCount */ 1,
                    baseTestDirectory.getName());

            // Restore the file via update
            values.clear();
            values.put(MediaColumns.IS_TRASHED, 0);
            updated = mContentResolver.update(uri, values, extras);
            assertEquals("Should update 1 row", 1, updated);

            MediaProviderTestUtils.waitForIdle();
            verifyFileCounts(
                    "After Restoration: All files should be non-trashed again.",
                    /* expectedNonTrashedCount */ 1,
                    /* expectedTrashedCount */ 0,
                    baseTestDirectory.getName());
        } finally {
            deleteTestDirectoriesAndTrashedContent(baseTestDirectory, downloadDir);
        }
    }

    /**
     * Verifies that when a trashed item is restored, its parent directory within the trash is also
     * deleted if it becomes empty.
     */
    @Test
    public void testRestoreTrashedFile_deletesEmptyParentInTrash() throws Exception {
        assertTrue(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE));
        final String testDirectoryName = "test_media_dir_" + System.nanoTime();
        final File downloadDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File baseTestDirectory = new File(downloadDir, testDirectoryName);
        try {
            final File subDir = new File(baseTestDirectory, "testDir");
            subDir.mkdirs();

            final File testImageFile = new File(subDir, "image.jpg");
            MediaProviderTestUtils.stageFile(
                    android.cts.compatchanges.device.trashbehavior.mes.R.raw.lg_g4_iso_800_jpg,
                    testImageFile);

            MediaProviderTestUtils.scanFile(testImageFile);
            MediaProviderTestUtils.waitForIdle();

            // Trash the file
            String trashedPath =
                    MediaStore.trashFile(mContentResolver, testImageFile.getAbsolutePath());
            assertNotNull("Trashed path should not be null", trashedPath);

            File trashedFile = new File(trashedPath);
            File trashedParentDir = trashedFile.getParentFile();
            assertTrue(
                    "Parent directory in trash should exist after trashing",
                    trashedParentDir.exists());

            // Restore the file
            MediaStore.restoreFileFromTrash(mContentResolver, trashedPath, null);

            // Verify the parent directory in trash has been cleaned up
            pollUntilDeleted(trashedParentDir);
            assertFalse(
                    "Parent directory in trash should be deleted after restoring last item",
                    trashedParentDir.exists());
            assertTrue("Restored file should exist at original location", testImageFile.exists());
        } finally {
            deleteTestDirectoriesAndTrashedContent(baseTestDirectory, downloadDir);
        }
    }

    /**
     * Verifies that after a trashed item in a subdirectory is permanently deleted on disk, its
     * parent directories that become empty are also removed.
     */
    @Test
    public void testDeleteTrashedFile_deletesEmptyParentInTrash() throws Exception {
        assertTrue(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE));
        final String testDirectoryName = "test_media_dir_" + System.nanoTime();
        final File downloadDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File baseTestDirectory = new File(downloadDir, testDirectoryName);
        try {
            final File subDir = new File(baseTestDirectory, "deleteTestDir");
            subDir.mkdirs();

            final File testImageFile = new File(subDir, "image.jpg");
            MediaProviderTestUtils.stageFile(
                    android.cts.compatchanges.device.trashbehavior.mes.R.raw.lg_g4_iso_800_jpg,
                    testImageFile);

            MediaProviderTestUtils.scanFile(testImageFile);
            MediaProviderTestUtils.waitForIdle();

            // Trash the file
            String trashedPath =
                    MediaStore.trashFile(mContentResolver, testImageFile.getAbsolutePath());
            assertNotNull("Trashed path should not be null", trashedPath);

            File trashedFile = new File(trashedPath);
            File trashedParentDir = trashedFile.getParentFile();
            assertTrue(
                    "Parent directory in trash should exist after trashing",
                    trashedParentDir.exists());

            // Delete the trashed file directly
            assertTrue("Failed to delete trashed file", trashedFile.delete());
            MediaProviderTestUtils.waitForIdle();

            // Verify the parent directory in trash has been cleaned up
            pollUntilDeleted(trashedParentDir);
            assertFalse(
                    "Parent directory in trash should be deleted after deleting the trashed item",
                    trashedParentDir.exists());
            assertFalse("Trashed file should not exist after deletion", trashedFile.exists());
            assertFalse("Original file should also not exist", testImageFile.exists());
        } finally {
            deleteTestDirectoriesAndTrashedContent(baseTestDirectory, downloadDir);
        }
    }

    /**
     * Verifies that when a file with an extremely long name is trashed, the resulting trashed file
     * path is trimmed to stay within the filesystem's limits.
     */
    @Test
    public void testTrashFile_trimsLongFileName() throws Exception {
        assertTrue(CompatChanges.isChangeEnabled(TRASH_BEHAVIOR_CHANGE));
        final String testDirectoryName = "test_media_dir_" + System.nanoTime();
        final File downloadDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        final File baseTestDirectory = new File(downloadDir, testDirectoryName);
        try {
            baseTestDirectory.mkdirs();

            // Create a filename that is already at the MAX_FILENAME_BYTES-byte limit
            final String longName = createExtremeFileName("extremely-long-name-", ".jpg");
            final File testImageFile = new File(baseTestDirectory, longName);
            MediaProviderTestUtils.stageFile(
                    android.cts.compatchanges.device.trashbehavior.mes.R.raw.lg_g4_iso_800_jpg,
                    testImageFile);

            MediaProviderTestUtils.scanFile(testImageFile);
            MediaProviderTestUtils.waitForIdle();

            // Trash the file
            String trashedPath =
                    MediaStore.trashFile(mContentResolver, testImageFile.getAbsolutePath());
            assertNotNull("Trashed path should not be null", trashedPath);

            // Verify the trashed filename is within the MAX_FILENAME_BYTES-byte limit
            String trashedFileName = new File(trashedPath).getName();
            final int maxFilenameBytes = 255; // Standard limit
            assertTrue(
                    "Trashed filename length ("
                            + trashedFileName.getBytes().length
                            + " bytes) should be within "
                            + maxFilenameBytes
                            + " bytes",
                    trashedFileName.getBytes().length <= maxFilenameBytes);
            assertTrue(
                    "Trashed filename should be trimmed (contain '...')",
                    trashedFileName.contains("..."));

            // Verify the file system reflects the move to the trimmed path
            File trashedFile = new File(trashedPath);
            assertTrue("Trashed file should exist on disk at trimmed path", trashedFile.exists());
            assertFalse("Original file should no longer exist", testImageFile.exists());

            // Restore the file
            String restoredPath =
                    MediaStore.restoreFileFromTrash(mContentResolver, trashedPath, null);
            File restoredFile = new File(restoredPath);
            assertTrue("Restored file should exist on disk", restoredFile.exists());

            // Verify the restored path matches the expected trimmed path
            int firstDash = trashedFileName.indexOf('-');
            int secondDash = trashedFileName.indexOf('-', firstDash + 1);
            String expectedRestoredName = trashedFileName.substring(secondDash + 1);
            File expectedRestoredFile = new File(baseTestDirectory, expectedRestoredName);
            assertEquals(
                    "Restored path should match the expected trimmed path",
                    expectedRestoredFile.getAbsolutePath(),
                    restoredPath);
        } finally {
            deleteTestDirectoriesAndTrashedContent(baseTestDirectory, downloadDir);
        }
    }

    private void deleteTestDirectoriesAndTrashedContent(File baseTestDirectory, File downloadDir) {
        if (baseTestDirectory != null && baseTestDirectory.exists()) {
            try {
                MediaProviderTestUtils.deleteContentsAndDir(baseTestDirectory);
            } catch (Exception e) {
                Log.e(TAG, "Error cleaning up " + baseTestDirectory, e);
            }
        }
        if (baseTestDirectory != null && downloadDir != null) {
            try {
                File trashedDir =
                        new File(
                                MediaProviderTestUtils.getVolumePath(mVolumeName),
                                ".trash-storage");
                File trashedDownloadDir = new File(trashedDir, downloadDir.getName());
                File trashedBaseTestDir = new File(trashedDownloadDir, baseTestDirectory.getName());
                if (trashedBaseTestDir.exists()) {
                    MediaProviderTestUtils.deleteContentsAndDir(trashedBaseTestDir);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error cleaning up trashed content for " + baseTestDirectory, e);
            }
        }
    }

    private static String createExtremeFileName(String prefix, String extension) {
        StringBuilder str = new StringBuilder(prefix);
        final int maxFilenameBytes = 255;
        for (int i = 0; i < (maxFilenameBytes - prefix.length() - extension.length()); i++) {
            str.append(i % 10);
        }
        return str.append(extension).toString();
    }

    private static void pollUntilDeleted(File file) {
        final long timeoutMs = 5000;
        final long sleepMs = 100;
        long elapsed = 0;
        while (file.exists() && elapsed < timeoutMs) {
            SystemClock.sleep(sleepMs);
            elapsed += sleepMs;
        }
    }
}
