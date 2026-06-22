/*
 * Copyright (C) 2012 The Android Open Source Project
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

import static android.provider.cts.media.modern.MediaProviderTestUtils.containsId;
import static android.provider.cts.media.modern.MediaProviderTestUtils.createMediaInDownloads;
import static android.provider.cts.media.modern.MediaProviderTestUtils.resolveVolumeName;
import static android.provider.cts.media.modern.MediaStoreTest.TAG;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.MediaStore;
import android.provider.MediaStore.Files.FileColumns;
import android.provider.MediaStore.MediaColumns;
import android.provider.cts.ProviderTestUtils;
import android.util.Log;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.SdkSuppress;

import com.android.providers.media.flags.Flags;

import com.google.common.truth.Truth;

import org.junit.Before;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

@SdkSuppress(minSdkVersion = Build.VERSION_CODES.R)
@RunWith(Parameterized.class)
public class MediaStore_FilesTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();
    private Context mContext;
    private ContentResolver mResolver;

    private Uri mExternalAudio;
    private Uri mExternalImages;
    private Uri mExternalFiles;

    @Parameter(0)
    public String mVolumeName;

    @Parameters
    public static Iterable<? extends Object> data() {
        return MediaProviderTestUtils.getSharedVolumeNames();
    }

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getTargetContext();
        mResolver = mContext.getContentResolver();

        Log.d(TAG, "Using volume " + mVolumeName);
        mExternalAudio = MediaStore.Audio.Media.getContentUri(mVolumeName);
        mExternalImages = MediaStore.Images.Media.getContentUri(mVolumeName);
        mExternalFiles = MediaStore.Files.getContentUri(mVolumeName);
    }

    @Test
    @Ignore("b/369795989")
    public void testGetContentUri() throws Exception {
        Uri allFilesUri = mExternalFiles;

        ContentValues values = new ContentValues();

        // Add a path for a file and check that the returned uri appends a
        // path properly.
        String dataPath = new File(MediaProviderTestUtils.stageDir(mVolumeName),
                "does_not_really_exist.txt").getAbsolutePath();
        values.put(MediaColumns.DATA, dataPath);
        Uri fileUri = mResolver.insert(allFilesUri, values);
        long fileId = ContentUris.parseId(fileUri);
        assertEquals(fileUri, ContentUris.withAppendedId(allFilesUri, fileId));

        // Check that getContentUri with the file id produces the same url
        Uri rowUri = ContentUris.withAppendedId(mExternalFiles, fileId);
        assertEquals(fileUri, rowUri);

        // Check that the file count has increased.
        assertTrue(containsId(allFilesUri, fileId));

        // Check that the path we inserted was stored properly.
        assertStringColumn(fileUri, MediaColumns.DATA, dataPath);

        // Update the path and check that the database changed.
        String updatedPath = new File(MediaProviderTestUtils.stageDir(mVolumeName),
                "still_does_not_exist.txt").getAbsolutePath();
        values.put(MediaColumns.DATA, updatedPath);
        assertEquals(1, mResolver.update(fileUri, values, null, null));
        assertStringColumn(fileUri, MediaColumns.DATA, updatedPath);

        // check that inserting a duplicate entry updates previous entry.
        Uri foo = mResolver.insert(allFilesUri, values);
        assertEquals(foo, fileUri);

        // Delete the file and observe that the file count decreased.
        assertEquals(1, mResolver.delete(fileUri, null, null));
        assertFalse(containsId(allFilesUri, fileId));

        // Make sure the deleted file is not returned by the cursor.
        Cursor cursor = mResolver.query(fileUri, null, null, null, null);
        try {
            assertFalse(cursor.moveToNext());
        } finally {
            cursor.close();
        }

        // insert file and check its parent
        values.clear();
        try {
            File stageDir = new File(MediaProviderTestUtils.stageDir(mVolumeName),
                    Environment.DIRECTORY_MUSIC);
            stageDir.mkdirs();
            String b = stageDir.getAbsolutePath();
            values.put(MediaColumns.DATA, b + "/testing" + System.nanoTime());
            fileUri = mResolver.insert(allFilesUri, values);
            cursor = mResolver.query(fileUri, new String[] { MediaStore.Files.FileColumns.PARENT },
                    null, null, null);
            assertEquals(1, cursor.getCount());
            cursor.moveToFirst();
            long parentid = cursor.getLong(0);
            assertTrue("got 0 parent for non root file", parentid != 0);

            cursor.close();
            cursor = mResolver.query(ContentUris.withAppendedId(allFilesUri, parentid),
                    new String[] { MediaColumns.DATA }, null, null, null);
            assertEquals(1, cursor.getCount());
            cursor.moveToFirst();
            String parentPath = cursor.getString(0);
            assertEquals(b, parentPath);

            mResolver.delete(fileUri, null, null);
        } catch (IOException e) {
            fail(e.getMessage());
        } finally {
            cursor.close();
        }

        assertEquals(ContentUris.withAppendedId(MediaStore.Files.getContentUri(mVolumeName), 42),
                MediaStore.Files.getContentUri(mVolumeName, 42));
    }

    @Test
    @Ignore("b/369795989")
    public void testCaseSensitivity() throws IOException {
        assumeTrue(MediaProviderTestUtils.isDeviceInitialSdkIntR());
        final String name = "Test-" + System.nanoTime() + ".Mp3";
        final File dir = MediaProviderTestUtils.stageDir(mVolumeName);
        final File file = new File(dir, name);
        final File fileLower = new File(dir, name.toLowerCase());
        MediaProviderTestUtils.stageFile(R.raw.testmp3, file);

        Uri allFilesUri = mExternalFiles;
        ContentValues values = new ContentValues();
        values.put(MediaColumns.DATA, fileLower.getAbsolutePath());
        Uri fileUri = mResolver.insert(allFilesUri, values);
        try (ParcelFileDescriptor pfd = mResolver.openFileDescriptor(fileUri, "r")) {
            pfd.close();
        } finally {
            mResolver.delete(fileUri, null, null);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_INFERRED_MEDIA_DATE)
    public void testStandardSorting() throws Exception {
        mResolver.delete(MediaStore.Downloads.getContentUri(mVolumeName),
                null);
        try {
            File fileA = createMediaInDownloads(mResolver, mVolumeName);
            File fileB = createMediaInDownloads(mResolver, mVolumeName);
            File fileC = createMediaInDownloads(mResolver, mVolumeName);

            final Bundle extras = new Bundle();
            extras.putBoolean(MediaStore.QUERY_ARG_MEDIA_STANDARD_SORT_ORDER, true);

            // This sorting rule will be overridden
            extras.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                    MediaColumns.DATE_MODIFIED + " ASC");

            // Verify that querying with QUERY_ARG_MEDIA_STANDARD_SORT_ORDER
            // returns the media files based on date_modified (DESC, newest first)
            try (Cursor c = mResolver.query(
                    MediaStore.Downloads.getContentUri(mVolumeName),
                    new String[]{MediaColumns.DATA, MediaColumns.INFERRED_DATE}, extras,
                    null)) {
                assumeTrue(c.getCount() == 3);

                c.moveToFirst();
                assertEquals(fileC.getAbsolutePath(), c.getString(0));
                assertTrue(c.getLong(1) > 0);
                c.moveToNext();
                assertEquals(fileB.getAbsolutePath(), c.getString(0));
                assertTrue(c.getLong(1) > 0);
                c.moveToNext();
                assertEquals(fileA.getAbsolutePath(), c.getString(0));
                assertTrue(c.getLong(1) > 0);
            }
        } finally {
            mResolver.delete(MediaStore.Downloads.getContentUri(mVolumeName),
                    null);
        }
    }

    @Test
    @Ignore("b/369795989")
    public void testAccessInternal() throws Exception {
        final Uri internalFiles = MediaStore.Files.getContentUri(MediaStore.VOLUME_INTERNAL);

        for (String valid : new String[] {
                "/system/media/" + System.nanoTime() + ".ogg",
        }) {
            final ContentValues values = new ContentValues();
            values.put(MediaColumns.DATA, valid);

            final Uri uri = mResolver.insert(internalFiles, values);
            assertNotNull(valid, uri);
            mResolver.delete(uri, null, null);
        }

        // Trigger scan to update latest metadata in DB
        MediaStore.scanVolume(mResolver, MediaStore.VOLUME_INTERNAL);
        try(Cursor c = mResolver.query(internalFiles, null, null, null, null)){
            assertTrue(c.getCount() > 0);
        }

        for (String invalid : new String[] {
                "/data/media/" + System.nanoTime() + ".jpg",
                "/data/system/appops.xml",
                "/data/data/com.android.providers.media/databases/internal.db",
                new File(Environment.getExternalStorageDirectory(), System.nanoTime() + ".jpg")
                        .getAbsolutePath(),
        }) {
            final ContentValues values = new ContentValues();
            values.put(MediaColumns.DATA, invalid);
            assertNull(invalid, mResolver.insert(internalFiles, values));
        }
    }

    @Test
    @Ignore("b/369795989")
    public void testAccess() throws Exception {
        final String path = MediaProviderTestUtils.getVolumePath(resolveVolumeName(mVolumeName))
                .getAbsolutePath();
        final Uri updateUri = ContentUris.withAppendedId(mExternalFiles,
                ContentUris.parseId(
                        MediaProviderTestUtils.stageMedia(R.raw.volantis, mExternalImages)));

        for (String valid : new String[] {
                path + "/" + System.nanoTime() + ".jpg",
                path + "/DCIM/" + System.nanoTime() + ".jpg",
        }) {
            final ContentValues values = new ContentValues();
            values.put(MediaColumns.DATA, valid);

            final Uri uri = mResolver.insert(mExternalFiles, values);
            assertNotNull(valid, uri);
            mResolver.delete(uri, null, null);

            final int count = mResolver.update(updateUri, values, null, null);
            assertEquals(valid, 1, count);
        }

        for (String invalid : new String[] {
                "/data/media/" + System.nanoTime() + ".jpg",
                "/data/system/appops.xml",
                "/data/data/com.android.providers.media/databases/internal.db",
                path + "/../../../../../data/system/appops.xml",
        }) {
            final ContentValues values = new ContentValues();
            values.put(MediaColumns.DATA, invalid);

            try {
                assertNull(invalid, mResolver.insert(mExternalFiles, values));
            } catch (SecurityException tolerated) {
            }

            try {
                assertEquals(invalid, 0, mResolver.update(updateUri, values, null, null));
            } catch (SecurityException tolerated) {
            }
        }
    }

    @Test
    @Ignore("b/369795989")
    public void testUpdateMediaType() throws Exception {
        final File file = new File(MediaProviderTestUtils.stageDir(mVolumeName),
                "test" + System.nanoTime() + ".mp3");
        MediaProviderTestUtils.stageFile(R.raw.testmp3, file);

        Uri allFilesUri = mExternalFiles;
        ContentValues values = new ContentValues();
        values.put(MediaColumns.DATA, file.getAbsolutePath());
        values.put(FileColumns.MEDIA_TYPE, FileColumns.MEDIA_TYPE_AUDIO);
        Uri fileUri = mResolver.insert(allFilesUri, values);

        // There is special logic in MediaProvider#update() to update paths when a folder was moved
        // or renamed. It only checks whether newValues only has one column but assumes the provided
        // column is _data. We need to guard the case where there is only one column in newValues
        // and it's not _data.
        ContentValues newValues = new ContentValues(1);
        newValues.put(FileColumns.MEDIA_TYPE, FileColumns.MEDIA_TYPE_NONE);
        mResolver.update(fileUri, newValues, null, null);

        try (Cursor c = mResolver.query(
                fileUri, new String[] { FileColumns.MEDIA_TYPE }, null, null, null)) {
            c.moveToNext();
            assertEquals(FileColumns.MEDIA_TYPE_NONE,
                    c.getInt(c.getColumnIndex(FileColumns.MEDIA_TYPE)));
        }
    }

    @Test
    @Ignore
    public void testInsertDocumentFile() throws Exception {
        final File file = new File(MediaProviderTestUtils.stageDir(mVolumeName),
                "test" + System.nanoTime() + ".txt");

        Uri allFilesUri = mExternalFiles;
        ContentValues values = new ContentValues();
        values.put(MediaColumns.DATA, file.getAbsolutePath());
        values.put(FileColumns.MEDIA_TYPE, FileColumns.MEDIA_TYPE_NONE);
        Uri fileUri = mResolver.insert(allFilesUri, values);

        try (Cursor c = mResolver.query(
                fileUri, new String[] { FileColumns.MEDIA_TYPE }, null, null, null)) {
            c.moveToNext();
            assertEquals(FileColumns.MEDIA_TYPE_DOCUMENT,
                    c.getInt(c.getColumnIndex(FileColumns.MEDIA_TYPE)));
        }
    }

    @Test
    @Ignore("b/369795989")
    public void testDateAddedFrozen() throws Exception {
        final long startTime = (System.currentTimeMillis() / 1000);
        final File file = new File(MediaProviderTestUtils.stageDir(mVolumeName),
                "test" + System.nanoTime() + ".mp3");
        MediaProviderTestUtils.stageFile(R.raw.testmp3, file);

        final ContentValues values = new ContentValues();
        values.put(MediaColumns.DATA, file.getAbsolutePath());
        values.put(MediaColumns.DATE_ADDED, 32);
        final Uri uri = mResolver.insert(mExternalFiles, values);

        assertTrue(queryLong(uri, MediaColumns.DATE_ADDED) >= startTime);

        values.clear();
        values.put(MediaColumns.DATE_ADDED, 64);
        mResolver.update(uri, values, null, null);

        assertTrue(queryLong(uri, MediaColumns.DATE_ADDED) >= startTime);
    }

    @Test
    @Ignore("b/369795989")
    public void testInPlaceUpdate_mediaFileWithInvalidRelativePath() throws Exception {
        final File file = new File(MediaProviderTestUtils.stageDownloadDir(mVolumeName),
                "test" + System.nanoTime() + ".mp3");
        MediaProviderTestUtils.stageFile(R.raw.testmp3, file);
        Log.d(TAG, "Staged audio file at " + file.getAbsolutePath());

        // Since file is created by shell, package name in MediaStore database row for this file
        // will not be test app's package name. To treat the insert as upsert, package name in
        // database must be test app's package name. Force test app to be the owner of database row.
        final Uri scannedUri = MediaProviderTestUtils.scanFile(file);
        MediaProviderTestUtils.setOwner(scannedUri,
                InstrumentationRegistry.getContext().getPackageName());

        final ContentValues insertValues = new ContentValues();
        insertValues.put(MediaColumns.DATA, file.getAbsolutePath());
        insertValues.put(MediaStore.Audio.AudioColumns.BOOKMARK, 42L);
        final Uri uri = mResolver.insert(mExternalAudio, insertValues);
        assertEquals(42L, queryLong(uri, MediaStore.Audio.AudioColumns.BOOKMARK));

        final ContentValues updateValues = new ContentValues();
        updateValues.put(MediaStore.Audio.AudioColumns.BOOKMARK, 43L);
        assertEquals(1, mResolver.update(uri, updateValues, null, null));
        assertEquals(43L, queryLong(uri, MediaStore.Audio.AudioColumns.BOOKMARK));
    }

    @Test
    public void testGeneration() throws Exception {
        final long before = MediaStore.getGeneration(mContext, mVolumeName);

        final ContentProviderOperation redAdd = ContentProviderOperation.newInsert(mExternalImages)
                .withValue(MediaColumns.DISPLAY_NAME, "red" + System.nanoTime() + ".png")
                .withValue(MediaColumns.MIME_TYPE, "image/png").build();
        final ContentProviderOperation greAdd = ContentProviderOperation.newInsert(mExternalImages)
                .withValue(MediaColumns.DISPLAY_NAME, "green" + System.nanoTime() + ".png")
                .withValue(MediaColumns.MIME_TYPE, "image/png").build();
        final ContentProviderOperation bluAdd = ContentProviderOperation.newInsert(mExternalImages)
                .withValue(MediaColumns.DISPLAY_NAME, "blue" + System.nanoTime() + ".png")
                .withValue(MediaColumns.MIME_TYPE, "image/png").build();
        final ContentProviderResult[] first = mResolver.applyBatch(mExternalImages.getAuthority(),
                new ArrayList<>(Arrays.asList(redAdd)));
        final ContentProviderResult[] second = mResolver.applyBatch(mExternalImages.getAuthority(),
                new ArrayList<>(Arrays.asList(greAdd, bluAdd)));
        final long afterAdd = MediaStore.getGeneration(mContext, mVolumeName);

        final Uri red = first[0].uri;
        final Uri gre = second[0].uri;
        final Uri blu = second[1].uri;

        final ContentProviderOperation redMod = ContentProviderOperation.newUpdate(red)
                .withValue(MediaColumns.IS_FAVORITE, 1).build();
        final ContentProviderOperation greMod = ContentProviderOperation.newUpdate(gre)
                .withValue(MediaColumns.IS_FAVORITE, 1).build();
        final ContentProviderResult[] third = mResolver.applyBatch(mExternalImages.getAuthority(),
                new ArrayList<>(Arrays.asList(redMod, greMod)));
        final long afterMod = MediaStore.getGeneration(mContext, mVolumeName);

        final long radd = queryLong(red, MediaColumns.GENERATION_ADDED);
        final long rmod = queryLong(red, MediaColumns.GENERATION_MODIFIED);
        final long gadd = queryLong(gre, MediaColumns.GENERATION_ADDED);
        final long gmod = queryLong(gre, MediaColumns.GENERATION_MODIFIED);
        final long badd = queryLong(blu, MediaColumns.GENERATION_ADDED);
        final long bmod = queryLong(blu, MediaColumns.GENERATION_MODIFIED);

        assertTrue("before < radd", before < radd);
        assertTrue("radd < gadd", radd < gadd);
        assertTrue("gadd == badd", gadd == badd);
        assertTrue("badd <= afterAdd", badd <= afterAdd);
        assertTrue("afterAdd < rmod", afterAdd < rmod);
        assertTrue("rmod == gmod", rmod == gmod);
        assertTrue("gmod <= afterMod", gmod <= afterMod);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_OEM_METADATA_UPDATE)
    public void testOemMetadataUpdate_withoutPermission_throwsSecurityException() throws Exception {
        final File file =
                new File(
                        MediaProviderTestUtils.stageDownloadDir(mVolumeName),
                        "test" + System.nanoTime() + ".mp3");
        MediaProviderTestUtils.stageFile(R.raw.testmp3, file);
        final Uri uri = MediaStore.scanFile(mResolver, file);

        try {
            ContentValues contentValues = new ContentValues();
            Map<String, String> updatedData = Map.of("a1", "b1", "a2", "b2");
            contentValues.put(FileColumns.OEM_METADATA, updatedData.toString());
            mResolver.update(uri, contentValues, null);
            fail("Expected to fail with security exception");
        } catch (SecurityException e) {
            // Expected exception
        } finally {
            file.delete();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_OEM_METADATA_UPDATE)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void testOemMetadataUpdate_withPermission_updatesOemMetadata() throws Exception {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        MediaStore.ACCESS_OEM_METADATA_PERMISSION,
                        MediaStore.UPDATE_OEM_METADATA_PERMISSION);
        final File file =
                new File(
                        MediaProviderTestUtils.stageDownloadDir(mVolumeName),
                        "test" + System.nanoTime() + ".mp3");
        MediaProviderTestUtils.stageFile(R.raw.testmp3, file);
        final Uri uri = MediaStore.scanFile(mResolver, file);
        long generationModifiedBefore, generationModifiedAfter;
        generationModifiedBefore = queryLong(uri, FileColumns.GENERATION_MODIFIED);

        try {
            ContentValues contentValues = new ContentValues();
            Map<String, String> updatedData = Map.of("a1", "b1", "a2", "b2");
            contentValues.put(FileColumns.OEM_METADATA, updatedData.toString());
            mResolver.update(uri, contentValues, null);

            try (Cursor c =
                    mResolver.query(
                            uri,
                            new String[] {
                                FileColumns.GENERATION_MODIFIED, FileColumns.OEM_METADATA
                            },
                            null,
                            null,
                            null)) {
                assertTrue(c.moveToFirst());
                generationModifiedAfter = c.getLong(0);
                assertTrue(generationModifiedAfter > generationModifiedBefore);
                byte[] oemData = c.getBlob(1);
                Truth.assertThat(oemData).isNotNull();
                Map<String, String> map = convertStringToOemMetadataMap(new String(oemData));
                Truth.assertThat(map.keySet()).containsExactly("a1", "a2");
            }
        } finally {
            file.delete();
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_OEM_METADATA_UPDATE)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void testBulkUpdateOemMetadataInNextScan_withPermission() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(MediaStore.UPDATE_OEM_METADATA_PERMISSION);

        try {
            // Verify that UPDATE_OEM_METADATA_PERMISSION is required to call this API
            MediaStore.bulkUpdateOemMetadataInNextScan(mContext);
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_OEM_METADATA_UPDATE)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
    public void testBulkUpdateOemMetadataInNextScan_withoutPermission_throwsSecurityException() {
        try {
            // Verify that UPDATE_OEM_METADATA_PERMISSION is required to call this API
            MediaStore.bulkUpdateOemMetadataInNextScan(mContext);
            fail("Should not be able to call bulkUpdateOemMetadataInNextScan without permission.");
        } catch (SecurityException e) {
            // expected
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_SPECIAL_FORMAT_COLUMN)
    public void testSpecialFormatMediaColumn_enabled() throws Exception {
        final Uri uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL);
        final File file =
                new File(
                        MediaProviderTestUtils.stageDownloadDir(mVolumeName),
                        "test" + System.nanoTime() + ".jpg");

        MediaProviderTestUtils.stageFile(R.raw.test_motion_photo, file);
        Uri imageUri = MediaStore.scanFile(mResolver, file);

        String[] projection = new String[] {FileColumns.MIME_TYPE, FileColumns.SPECIAL_FORMAT};
        String selection = FileColumns.DATA + " LIKE ?";
        String[] selectionArgs = new String[] {file.getAbsolutePath()};

        try (Cursor c = mResolver.query(uri, projection, selection, selectionArgs, null)) {
            assertTrue(c.moveToFirst());
            assertEquals("image/jpeg", c.getString(0));
            assertEquals(FileColumns.SPECIAL_FORMAT_MOTION_PHOTO, c.getLong(1));
        } finally {
            mResolver.delete(imageUri, null);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_SPECIAL_FORMAT_COLUMN)
    public void testSpecialFormatMediaColumn_defaultValueNone() throws Exception {
        final Uri uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL);
        final File file =
                new File(
                        MediaProviderTestUtils.stageDownloadDir(mVolumeName),
                        "test" + System.nanoTime() + ".mp3");

        MediaProviderTestUtils.stageFile(R.raw.iso88591_11, file);
        Uri imageUri = MediaStore.scanFile(mResolver, file);

        String[] projection = new String[] {FileColumns.MIME_TYPE, FileColumns.SPECIAL_FORMAT};
        String selection = FileColumns.DATA + " LIKE ?";
        String[] selectionArgs = new String[] {file.getAbsolutePath()};

        try (Cursor c = mResolver.query(uri, projection, selection, selectionArgs, null)) {
            assertTrue(c.moveToFirst());
            assertEquals("audio/mpeg", c.getString(0));
            assertEquals(FileColumns.SPECIAL_FORMAT_NONE, c.getLong(1));
        } finally {
            mResolver.delete(imageUri, null);
        }
    }

    /**
     * Verifies that staging a file in a default directory (after deletion) results in the
     * recreation of that directory and successful file creation.
     */
    @Test
    public void testDefaultFolderCreationWhenFileCreatedInDefaultFolder() throws Exception {
        // Staging audio files (MP3) in generic-supported directories
        String[] genericSupportedDirs = {
            Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DOCUMENTS
        };
        for (String relativePath : genericSupportedDirs) {
            verifyFolderCreationFlow(
                    relativePath, MediaStore.Files.getContentUri(mVolumeName), "audio/mpeg", "mp3");
        }

        // Staging music files (MP3) in Audio-supported directories
        String[] audioSupportedDirs = {
            Environment.DIRECTORY_MUSIC,
            Environment.DIRECTORY_PODCASTS,
            Environment.DIRECTORY_RINGTONES,
            Environment.DIRECTORY_ALARMS,
            Environment.DIRECTORY_NOTIFICATIONS,
            Environment.DIRECTORY_AUDIOBOOKS,
            Environment.DIRECTORY_RECORDINGS
        };
        for (String relativePath : audioSupportedDirs) {
            verifyFolderCreationFlow(
                    relativePath,
                    MediaStore.Audio.Media.getContentUri(mVolumeName),
                    "audio/mpeg",
                    "mp3");
        }

        // Staging image files (JPG) in Image-supported directories
        String[] imageSupportedDirs = {Environment.DIRECTORY_DCIM, Environment.DIRECTORY_PICTURES};
        for (String relativePath : imageSupportedDirs) {
            verifyFolderCreationFlow(
                    relativePath,
                    MediaStore.Images.Media.getContentUri(mVolumeName),
                    "image/jpeg",
                    "jpg");
        }

        // Staging video files (MP4) in Video-supported directories
        String[] videoSupportedDirs = {Environment.DIRECTORY_MOVIES};
        for (String relativePath : videoSupportedDirs) {
            verifyFolderCreationFlow(
                    relativePath,
                    MediaStore.Video.Media.getContentUri(mVolumeName),
                    "video/mp4",
                    "mp4");
        }
    }

    private void verifyFolderCreationFlow(String relativePath, Uri collectionUri,
            String mimeType, String extension) throws Exception {
        assumeFalse(MediaStore.VOLUME_EXTERNAL.equals(mVolumeName));
        File volumePath = MediaProviderTestUtils.getVolumePath(mVolumeName);
        File targetDir = new File(volumePath, relativePath);
        String fileName = "cts_recreation_test_" + System.currentTimeMillis() + "." + extension;

        // 1. Attempt to delete directory safely if it exists
        deleteDirectoryWithManageExternalStorage(targetDir);
        assumeFalse(relativePath + " was not deleted", targetDir.exists());

        // 2. Insert file using ContentResolver
        // This forces MediaProvider to evaluate permissions
        ContentValues values = new ContentValues();
        values.put(MediaColumns.DISPLAY_NAME, fileName);
        values.put(MediaColumns.MIME_TYPE, mimeType);
        values.put(MediaColumns.RELATIVE_PATH, relativePath + "/");

        Uri fileUri = null;
        try {
            fileUri = mResolver.insert(collectionUri, values);
            assertNotNull("Failed to insert file via MediaStore", fileUri);

            // Try to open stream to actually write and force physical creation
            try (OutputStream os = mResolver.openOutputStream(fileUri)) {
                os.write(0);
            }

            // 3. Check that the directory and file successfully exist
            File stagedFile = new File(targetDir, fileName);
            assertTrue("Directory was not recreated: " + relativePath, targetDir.exists());
            assertTrue("File was not created in directory: " + fileName, stagedFile.exists());
        } finally {
            if (fileUri != null) {
                mResolver.delete(fileUri, null, null);
            }
            deleteDirectoryWithManageExternalStorage(targetDir);
        }
    }

    /**
     * Verifies metadata stored inside various media formats (images, videos, audio) is correctly
     * extracted and indexed after a scan pass.
     */
    @Test
    public void testMetadataExtraction() throws Exception {
        final File dir = MediaProviderTestUtils.stageDir(mVolumeName);
        final long timestamp = System.currentTimeMillis();

        // 1. Stage files with timestamp-based unique names
        final File imageFile = new File(dir, "cts_metadata_test_" + timestamp + ".jpg");
        final File videoFile = new File(dir, "cts_metadata_test_" + timestamp + ".mp4");
        final File audioFile = new File(dir, "cts_metadata_test_" + timestamp + ".mp3");

        MediaProviderTestUtils.stageFile(R.raw.lg_g4_iso_800_jpg, imageFile);
        MediaProviderTestUtils.stageFile(R.raw.testvideo_meta, videoFile);
        MediaProviderTestUtils.stageFile(R.raw.iso88591_11, audioFile);

        try {
            // Scan the staged assets
            final Uri imageUri = MediaStore.scanFile(mResolver, imageFile);
            final Uri videoUri = MediaStore.scanFile(mResolver, videoFile);
            final Uri audioUri = MediaStore.scanFile(mResolver, audioFile);

            MediaProviderTestUtils.waitForIdle();

            assertNotNull("Failed to obtain Uri for image", imageUri);
            assertNotNull("Failed to obtain Uri for video", videoUri);
            assertNotNull("Failed to obtain Uri for audio", audioUri);

            // 2. Verify complete image Exif metadata
            try (Cursor c =
                    mResolver.query(
                            imageUri,
                            new String[] {
                                MediaStore.Images.ImageColumns.DATE_TAKEN,
                                MediaStore.Images.ImageColumns.WIDTH,
                                MediaStore.Images.ImageColumns.HEIGHT
                            },
                            /* selection= */ null,
                            /* selectionArgs= */ null,
                            /* sortOrder= */ null)) {
                assertTrue("Image cursor should not be empty", c.moveToFirst());
                assertThat(c.getLong(0)).isGreaterThan(0L); // Date Taken
                assertThat(c.getInt(1)).isGreaterThan(0); // Width
                assertThat(c.getInt(2)).isGreaterThan(0); // Height
            }

            // 3. Verify complete video XMP/ISO metadata
            try (Cursor c =
                    mResolver.query(
                            videoUri,
                            new String[] {
                                MediaStore.Video.VideoColumns.DATE_TAKEN,
                                MediaStore.Video.VideoColumns.DURATION,
                                MediaStore.Video.VideoColumns.WIDTH,
                                MediaStore.Video.VideoColumns.HEIGHT
                            },
                            /* selection= */ null,
                            /* selectionArgs= */ null,
                            /* sortOrder= */ null)) {
                assertTrue("Video cursor should not be empty", c.moveToFirst());
                assertThat(c.getLong(0)).isGreaterThan(0L); // Date Taken
                assertThat(c.getLong(1)).isGreaterThan(0L); // Duration
                assertThat(c.getInt(2)).isGreaterThan(0); // Width
                assertThat(c.getInt(3)).isGreaterThan(0); // Height
            }

            // 4. Verify complete audio structural metadata
            try (Cursor c =
                    mResolver.query(
                            audioUri,
                            new String[] {
                                MediaStore.Audio.AudioColumns.TRACK,
                                MediaStore.Audio.AudioColumns.DURATION
                            },
                            /* selection= */ null,
                            /* selectionArgs= */ null,
                            /* sortOrder= */ null)) {
                assertTrue("Audio cursor should not be empty", c.moveToFirst());
                assertThat(c.getInt(0)).isGreaterThan(0); // Track ID
                assertThat(c.getLong(1)).isGreaterThan(0L); // Duration
            }

        } finally {
            imageFile.delete();
            videoFile.delete();
            audioFile.delete();
        }
    }

    private long queryLong(Uri uri, String columnName) {
        try (Cursor c = mResolver.query(uri, new String[] { columnName }, null, null, null)) {
            assertTrue(c.moveToFirst());
            return c.getLong(0);
        }
    }

    private String queryString(Uri uri, String columnName) {
        try (Cursor c = mResolver.query(uri, new String[] { columnName }, null, null, null)) {
            assertTrue(c.moveToFirst());
            return c.getString(0);
        }
    }

    private void assertStringColumn(Uri fileUri, String columnName, String expectedValue) {
        assertEquals(expectedValue, queryString(fileUri, columnName));
    }

    private static Map<String, String> convertStringToOemMetadataMap(String stringMapping) {
        Map<String, String> map = new HashMap<>();
        if (stringMapping == null || stringMapping.isEmpty()) {
            return map;
        }
        stringMapping = stringMapping.substring(1, stringMapping.length() - 1);
        // Split into key-value pairs
        String[] pairs = stringMapping.split(", ");

        for (String pair : pairs) {
            String[] keyValue = pair.split("=");
            String key = keyValue[0];
            String value = keyValue[1];
            if (key != null) {
                map.put(key, value);
            }
        }
        return map;
    }

    private void deleteDirectoryWithManageExternalStorage(File dir) throws Exception  {
        if (dir == null || !dir.exists()) {
            return;
        }
        try {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity("android.permission.MANAGE_EXTERNAL_STORAGE");
            MediaProviderTestUtils.deleteContentsAndDir(dir);
            if (dir.exists()) {
            ProviderTestUtils.executeShellCommand("rm -rf " + dir.getAbsolutePath());
            }
        } finally {
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }
}
