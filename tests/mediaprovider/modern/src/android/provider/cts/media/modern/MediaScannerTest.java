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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.MediaStore.MediaColumns;

import androidx.test.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

@RunWith(AndroidJUnit4.class)
public class MediaScannerTest {
    private static final String IS_SCAN_VOLUME_CALL = "is_scan_volume_call";
    private static final String MEDIA_SERVICE_V2_CALL = "media_service_v2_call";
    private static final String WORK_INFO_STATE = "work_info_state";
    private static final String RUN_IDLE_MAINTENANCE_CALL = "run_idle_maintenance";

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

        // Create .nomedia file first to prevent automatic scanning
        executeShellCommand("mkdir -p " + dir.getAbsolutePath());
        executeShellCommand("touch " + nomedia.getAbsolutePath());
        MediaProviderTestUtils.stageFile(R.raw.testmp3, file);

        try {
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

            // Adopt shell permission to call MEDIA_SERVICE_V2_CALL
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(android.Manifest.permission.WRITE_MEDIA_STORAGE);

            // Remove .nomedia to allow scanning
            executeShellCommand("rm " + nomedia.getAbsolutePath());
            assertFalse("nomedia file should be removed", nomedia.exists());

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
            // Drop shell permission
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
            // Cleanup
            executeShellCommand("rm -rf " + dir.getAbsolutePath());
            mResolver.delete(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    MediaColumns.DATA + "=?",
                    new String[] {file.getAbsolutePath()});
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

        // Create .nomedia file first to prevent automatic scanning
        executeShellCommand("mkdir -p " + dir.getAbsolutePath());
        executeShellCommand("touch " + nomedia.getAbsolutePath());
        MediaProviderTestUtils.stageFile(R.raw.testmp3, file);

        try {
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

            // Adopt shell permissions to call RUN_IDLE_MAINTENANCE_CALL
            // and to perform media storage operations (requires WRITE_MEDIA_STORAGE)
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity(
                            android.Manifest.permission.WRITE_MEDIA_STORAGE,
                            android.Manifest.permission.DUMP);

            // Remove .nomedia to allow scanning
            executeShellCommand("rm " + nomedia.getAbsolutePath());
            assertFalse("nomedia file should be removed", nomedia.exists());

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
            // Drop shell permissions
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
            // Cleanup
            executeShellCommand("rm -rf " + dir.getAbsolutePath());
            mResolver.delete(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    MediaColumns.DATA + "=?",
                    new String[] {file.getAbsolutePath()});
        }
    }
}
