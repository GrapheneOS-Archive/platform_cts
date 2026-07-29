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

package android.provider.cts.media.modern;

import static android.provider.cts.ProviderTestUtils.executeShellCommand;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNotNull;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.MediaStore;
import android.provider.MediaStore.MediaColumns;

import androidx.test.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@RunWith(AndroidJUnit4.class)
public class MediaScannerTest {
    private static final String IS_SCAN_VOLUME_CALL = "is_scan_volume_call";
    private static final String MEDIA_SERVICE_V2_CALL = "media_service_v2_call";
    private static final String WORK_INFO_STATE = "work_info_state";
    private static final String RUN_IDLE_MAINTENANCE_CALL = "run_idle_maintenance";
    private static final long POLLING_TIMEOUT_MILLIS = 60000;
    private static final long POLLING_SLEEP_MILLIS = 100;
    private static final int MEDIAPROVIDER_PROCESS_START_TIMEOUT_MILLIS = 40000;
    private static final int MEDIAPROVIDER_PROCESS_START_POLL_TIME_MILLIS = 200;

    private Context mContext;
    private ContentResolver mResolver;

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getTargetContext();
        mResolver = mContext.getContentResolver();
    }

    /**
     * Tests the behavior of the media scanner's total scan functionality.
     *
     * <p>Stages a media file in a directory with a .nomedia file to prevent initial scanning. It
     * then removes the .nomedia file and verifies that the file is not indexed initially and
     * successfully indexed in MediaStore after the total scan completes.
     */
    @Test
    public void testMediaScanner_totalScan_indexesFile() throws Exception {
        // Stage physical resource in a custom directory under Music
        File musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC);
        File dir = new File(musicDir, "CtsMediaScannerTest_" + System.currentTimeMillis());
        File file = new File(dir, "total_scan_cts.mp3");
        File nomedia = new File(dir, ".nomedia");

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();

            // Create .nomedia file first to prevent automatic scanning
            assertTrue("Failed to create directory", dir.mkdirs());
            assertTrue("Failed to create .nomedia file", nomedia.createNewFile());
            MediaProviderTestUtils.stageFile(R.raw.testmp3, file);

            // Wait for any pending scans to finish and verify file is not indexed as audio yet
            MediaStore.waitForIdle(mResolver);
            try (Cursor c =
                    mResolver.query(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            new String[] {MediaColumns.DATA},
                            MediaColumns.DATA + "=?",
                            new String[] {file.getAbsolutePath()},
                            null)) {
                assertNotNull("MediaStore query returned null", c);
                assertEquals("File should not be indexed before scan", 0, c.getCount());
            }

            // Remove .nomedia to allow scanning
            assertTrue("Failed to delete .nomedia file", nomedia.delete());

            // Trigger the Total Scan simulation via MediaProvider service call
            Bundle extras = new Bundle();
            extras.putString(MediaColumns.VOLUME_NAME, MediaStore.VOLUME_EXTERNAL_PRIMARY);
            extras.putBoolean(IS_SCAN_VOLUME_CALL, true);

            // Trigger 'media_service_v2_call' call to initiate the scan
            Bundle result =
                    mResolver.call(MediaStore.AUTHORITY, MEDIA_SERVICE_V2_CALL, null, extras);

            // Verify status is SUCCEEDED
            assertNotNull("Result bundle from media_service_v2_call is null", result);
            assertEquals(
                    "Total scan task did not complete successfully",
                    "SUCCEEDED",
                    result.getString(WORK_INFO_STATE));

            // Wait for idle to ensure database is updated
            MediaStore.waitForIdle(mResolver);

            // Verification: The file should now be indexed and visible in the audio collection
            try (Cursor c =
                    mResolver.query(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            new String[] {MediaColumns.DATA},
                            MediaColumns.DATA + "=?",
                            new String[] {file.getAbsolutePath()},
                            null)) {
                assertNotNull("MediaStore query returned null", c);
                assertEquals("File should be indexed after total scan completion", 1, c.getCount());
            }

        } finally {
            // Cleanup
            if (file != null) {
                file.delete();
            }
            if (nomedia != null) {
                nomedia.delete();
            }
            if (dir != null) {
                dir.delete();
            }
            // Drop shell permission
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    /**
     * Tests the behavior of the media scanner's idle scan functionality.
     *
     * <p>Stages a media file in a directory with a .nomedia file to prevent initial scanning. It
     * then removes the .nomedia file and triggers a simulated idle media scan via a MediaProvider
     * call (RUN_IDLE_MAINTENANCE_CALL). The test verifies that the file is not indexed initially
     * and is successfully indexed in MediaStore after the idle scan completes.
     */
    @Test
    public void testMediaScanner_idleScan_indexesFile() throws Exception {
        // Stage physical resource in a custom directory under Music
        File musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC);
        File dir = new File(musicDir, "CtsMediaScannerTest_" + System.currentTimeMillis());
        File file = new File(dir, "idle_scan_cts.mp3");
        File nomedia = new File(dir, ".nomedia");

        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();

            // Create .nomedia file first to prevent automatic scanning
            assertTrue("Failed to create directory", dir.mkdirs());
            assertTrue("Failed to create .nomedia file", nomedia.createNewFile());
            MediaProviderTestUtils.stageFile(R.raw.testmp3, file);

            // Wait for any pending scans to finish and verify file is not indexed yet
            MediaStore.waitForIdle(mResolver);
            try (Cursor c =
                    mResolver.query(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            new String[] {MediaColumns.DATA},
                            MediaColumns.DATA + "=?",
                            new String[] {file.getAbsolutePath()},
                            null)) {
                assertNotNull("MediaStore query returned null", c);
                assertEquals("File should not be indexed before scan", 0, c.getCount());
            }

            // Remove .nomedia to allow scanning
            assertTrue("Failed to delete .nomedia file", nomedia.delete());

            // Trigger the Idle Maintenance simulation via MediaProvider call
            mResolver.call(MediaStore.AUTHORITY, RUN_IDLE_MAINTENANCE_CALL, null, null);

            // Wait for idle to ensure database is updated
            MediaStore.waitForIdle(mResolver);

            // The file should now be indexed and visible in the audio collection
            try (Cursor c =
                    mResolver.query(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            new String[] {MediaColumns.DATA},
                            MediaColumns.DATA + "=?",
                            new String[] {file.getAbsolutePath()},
                            null)) {
                assertNotNull("MediaStore query returned null", c);
                assertEquals("File should be indexed after idle scan completion", 1, c.getCount());
            }

        } finally {
            // Cleanup
            if (file != null) {
                file.delete();
            }
            if (nomedia != null) {
                nomedia.delete();
            }
            if (dir != null) {
                dir.delete();
            }
            // Drop shell permissions
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testMediaScanner_recoversFilesAfterCacheClear() throws Exception {
        // Stage files and folder
        File downloadDir =
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File dir = new File(downloadDir, "CtsMediaScannerTest_" + System.currentTimeMillis());

        File audioFile = new File(dir, "recovery_audio.mp3");
        File binFile = new File(dir, "recovery_bin.bin");

        dir.mkdirs();
        MediaProviderTestUtils.stageFile(R.raw.testmp3, audioFile);
        binFile.createNewFile();

        // Scan files to ensure they are in the SQLite DB
        MediaStore.scanFile(mResolver, audioFile);
        MediaStore.scanFile(mResolver, binFile);

        // Force a LevelDB backup of the databases
        mResolver.call(MediaStore.AUTHORITY, "idle_maintenance_for_stable_uris", null, null);
        MediaStore.waitForIdle(mResolver);

        try {
            // Adopt shell permissions to call pm clear and query
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();

            // Clear MediaProvider and wait for mount
            clearMediaProvider();
            assertTrue("Audio file missing from disk after clear", audioFile.exists());
            assertTrue("Bin file missing from disk after clear", binFile.exists());

            // Poll for Audio file to be indexed
            pollForCondition(() -> {
                try (Cursor c = mResolver.query(
                        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                        new String[] {MediaStore.Files.FileColumns.MEDIA_TYPE},
                        MediaColumns.DATA + "=?",
                        new String[] {audioFile.getAbsolutePath()},
                        /* sortOrder= */ null)) {
                    return c != null && c.getCount() == 1;
                } catch (Exception e) {
                    return false;
                }
            }, "Timed out waiting for Audio file to be indexed");

            // Poll for Bin file to be indexed
            pollForCondition(() -> {
                try (Cursor c = mResolver.query(
                        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                        new String[] {MediaStore.Files.FileColumns.MEDIA_TYPE},
                        MediaColumns.DATA + "=?",
                        new String[] {binFile.getAbsolutePath()},
                        /* sortOrder= */ null)) {
                    return c != null && c.getCount() == 1 && c.moveToFirst()
                            && c.getInt(0) == MediaStore.Files.FileColumns.MEDIA_TYPE_NONE;
                } catch (Exception e) {
                    return false;
                }
            }, "Timed out waiting for Bin file to be indexed");

        } finally {
            // Cleanup
            audioFile.delete();
            binFile.delete();
            dir.delete();
        }
    }

    public void testMediaScanner_simultaneousScan() throws Exception {
        StorageVolume secondaryVolume = getSecondaryVolume();
        assumeNotNull("Skipping test: No mounted secondary volume found", secondaryVolume);

        String secondaryVolumeName = secondaryVolume.getMediaStoreVolumeName();
        File secondaryVolumeDir = secondaryVolume.getDirectory();
        assertNotNull("Secondary volume directory is null", secondaryVolumeDir);

        int files_count = 100;
        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity();
            // Setup directories
            File downloadDir =
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);

            File primaryDir =
                    new File(
                            downloadDir,
                            "CtsSimultaneousScanPrimary_" + System.currentTimeMillis());
            File secondaryDir =
                    new File(
                            secondaryVolumeDir,
                            "CtsSimultaneousScanSecondary_" + System.currentTimeMillis());

            assertTrue("Failed to create primary directory", primaryDir.mkdirs());
            assertTrue("Failed to create secondary directory", secondaryDir.mkdirs());

            File primaryNomedia = new File(primaryDir, ".nomedia");
            File secondaryNomedia = new File(secondaryDir, ".nomedia");

            // Create .nomedia files to prevent MediaStore from scanning the directories initially.
            assertTrue(primaryNomedia.createNewFile());
            assertTrue(secondaryNomedia.createNewFile());

            // Stage files in both directory
            File[] primaryVolumeFiles = new File[files_count];
            File[] secondaryVolumeFiles = new File[files_count];

            for (int i = 0; i < files_count; i++) {
                primaryVolumeFiles[i] = new File(primaryDir, "file_" + i + ".jpg");
                secondaryVolumeFiles[i] = new File(secondaryDir, "file_" + i + ".jpg");

                assertTrue(primaryVolumeFiles[i].createNewFile());
                assertTrue(secondaryVolumeFiles[i].createNewFile());
            }

            // Verify 0 files are indexed
            verifyFilesCountIndexed(MediaStore.VOLUME_EXTERNAL_PRIMARY, primaryDir, 0);
            verifyFilesCountIndexed(secondaryVolumeName, secondaryDir, 0);

            // Remove .nomedia to allow scanning
            assertTrue(primaryNomedia.delete());
            assertTrue(secondaryNomedia.delete());

            // Trigger scans sequentially
            MediaStore.scanVolume(mResolver, secondaryVolumeName);
            MediaStore.scanVolume(mResolver, MediaStore.VOLUME_EXTERNAL_PRIMARY);

            // Wait for idle to be absolutely sure
            MediaStore.waitForIdle(mResolver);

            // Verify all 100 files in both directories are now indexed
            verifyFilesCountIndexed(MediaStore.VOLUME_EXTERNAL_PRIMARY, primaryDir, files_count);
            verifyFilesCountIndexed(secondaryVolumeName, secondaryDir, files_count);

            // Cleanup
            for (int i = 0; i < files_count; i++) {
                if (primaryVolumeFiles[i] != null) primaryVolumeFiles[i].delete();
                if (secondaryVolumeFiles[i] != null) secondaryVolumeFiles[i].delete();
            }
            primaryDir.delete();
            secondaryDir.delete();

        } finally {
            // Drop shell permissions
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    private StorageVolume getSecondaryVolume() {
        StorageManager sm = mContext.getSystemService(StorageManager.class);
        assertNotNull(sm);
        for (StorageVolume volume : sm.getStorageVolumes()) {
            if (!volume.isPrimary() && Environment.MEDIA_MOUNTED.equals(volume.getState())) {
                return volume;
            }
        }
        return null;
    }

    private void verifyFilesCountIndexed(String volumeName, File dir, int expectedCount) {
        Uri queryUri = MediaStore.Images.Media.getContentUri(volumeName);
        try (Cursor c =
                mResolver.query(
                        queryUri,
                        new String[] {MediaColumns._ID},
                        MediaColumns.BUCKET_DISPLAY_NAME + "=?",
                        new String[] {dir.getName()},
                        /* sortOrder= */ null)) {
            assertNotNull(c);
            assertEquals(
                    "Files count mismatch in directory "
                            + dir.getName()
                            + " on volume "
                            + volumeName,
                    expectedCount,
                    c.getCount());
        }
    }

    private void clearMediaProvider() throws Exception {
        String mpPackage = getMediaProviderPackageName();
        int userId = UserHandle.myUserId();
        executeShellCommand("pm clear --user " + userId + " " + mpPackage);
        waitForMediaProviderProcessToStart();
        waitForMountedAndIdleState(mResolver);
        MediaStore.scanVolume(mResolver, MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }

    private void waitForMediaProviderProcessToStart() throws Exception {
        Uri uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL);
        long start = System.currentTimeMillis();
        while (System.currentTimeMillis() - start < MEDIAPROVIDER_PROCESS_START_TIMEOUT_MILLIS) {
            try (Cursor c =
                         mResolver.query(
                                 uri,
                                 new String[] {MediaStore.MediaColumns._ID},
                                 /* selection */ null,
                                 /* selectionArgs */ null,
                                 /* sortOrder= */ null)) {
                break;
            } catch (Exception e) {
                SystemClock.sleep(MEDIAPROVIDER_PROCESS_START_POLL_TIME_MILLIS);
            }
        }
    }

    private String getMediaProviderPackageName() {
        PackageManager packageManager = mContext.getPackageManager();
        ProviderInfo providerInfo = packageManager.resolveContentProvider(
                MediaStore.AUTHORITY, PackageManager.MATCH_ALL);
        return providerInfo.packageName;
    }

    private static void waitForMountedAndIdleState(ContentResolver resolver) throws Exception {
        pollForExternalStorageMountedState();
        MediaStore.waitForIdle(resolver);
        pollForExternalStorageMountedState();
        MediaStore.waitForIdle(resolver);
    }

    private static void pollForExternalStorageMountedState() throws Exception {
        pollForCondition(
                () ->
                        Environment.MEDIA_MOUNTED.equals(
                                Environment.getExternalStorageState(
                                        Environment.getExternalStorageDirectory())),
                "Timed out while waiting for ExternalStorageState to be MEDIA_MOUNTED");
    }

    public static void pollForCondition(Supplier<Boolean> condition, String errorMessage)
            throws Exception {
        for (int i = 0; i < POLLING_TIMEOUT_MILLIS / POLLING_SLEEP_MILLIS; i++) {
            if (condition.get()) {
                return;
            }
            SystemClock.sleep(POLLING_SLEEP_MILLIS);
        }
        throw new TimeoutException(errorMessage);
    }
}
