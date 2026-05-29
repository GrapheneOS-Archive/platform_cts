/*
 * Copyright (C) 2009 The Android Open Source Project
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

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;

import static src.android.provider.cts.media.modern.MediaStoreTestUtils.FAV_API_EXCEPTION;
import static src.android.provider.cts.media.modern.MediaStoreTestUtils.IS_CALL_SUCCESSFUL;
import static src.android.provider.cts.media.modern.MediaStoreTestUtils.markIsFavoriteStatus;

import android.Manifest;
import android.app.AppOpsManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.BaseColumns;
import android.provider.MediaStore;
import android.provider.MediaStore.MediaColumns;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.test.InstrumentationRegistry;
import androidx.test.filters.SdkSuppress;

import com.android.cts.install.lib.TestApp;
import com.android.providers.media.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@SdkSuppress(minSdkVersion = Build.VERSION_CODES.R)
@RunWith(Parameterized.class)
public class MediaStoreTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    static final String TAG = "MediaStoreTest";

    private static final long SIZE_DELTA = 32_000;
    private static final String[] SYSTEM_GALERY_APPOPS = {
            AppOpsManager.OPSTR_WRITE_MEDIA_IMAGES, AppOpsManager.OPSTR_WRITE_MEDIA_VIDEO};

    private static final TestApp APP_A_HAS_R_M_I = new TestApp("TestAppA",
            "tests.mediaprovider.modern.testApp.TestAppA", 1, false,
            "CtsMediaProviderTestAppA.apk");
    private static final TestApp APP_B_NO_PERM = new TestApp("TestAppB",
            "tests.mediaprovider.modern.testApp.TestAppB", 1, false,
            "CtsMediaProviderTestAppB.apk");

    private static final TestApp APP_C_HAS_M_E_S = new TestApp("TestAppC",
            "tests.mediaprovider.modern.testApp.TestAppC", 1, false,
            "CtsMediaProviderTestAppC.apk");

    private Context mContext;
    private ContentResolver mContentResolver;

    private Uri mExternalImages;

    @Parameter(0)
    public String mVolumeName;

    @Parameters
    public static Iterable<? extends Object> data() {
        return MediaProviderTestUtils.getSharedVolumeNames();
    }

    private Context getContext() {
        return InstrumentationRegistry.getTargetContext();
    }

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getTargetContext();
        mContentResolver = mContext.getContentResolver();

        Log.d(TAG, "Using volume " + mVolumeName + " for user " + mContext.getUserId());
        mExternalImages = MediaStore.Images.Media.getContentUri(mVolumeName);

        setUpApps();
    }

    private void setUpApps() throws Exception {
        final int uid =
                getContext().getPackageManager().getPackageUid(APP_C_HAS_M_E_S.getPackageName(), 0);
        setAppOpsModeForUid(uid, AppOpsManager.MODE_ALLOWED,
                AppOpsManager.OPSTR_MANAGE_EXTERNAL_STORAGE);
    }

    @After
    public void tearDown() throws Exception {
        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .dropShellPermissionIdentity();
    }

    /**
     * Sure this is pointless, but czars demand test coverage.
     */
    @Test
    public void testConstructors() {
        new MediaStore();
        new MediaStore.Audio();
        new MediaStore.Audio.Albums();
        new MediaStore.Audio.Artists();
        new MediaStore.Audio.Artists.Albums();
        new MediaStore.Audio.Genres();
        new MediaStore.Audio.Genres.Members();
        new MediaStore.Audio.Media();
        new MediaStore.Audio.Playlists();
        new MediaStore.Audio.Playlists.Members();
        new MediaStore.Files();
        new MediaStore.Images();
        new MediaStore.Images.Media();
        new MediaStore.Images.Thumbnails();
        new MediaStore.Video();
        new MediaStore.Video.Media();
        new MediaStore.Video.Thumbnails();
    }

    @Test
    public void testRequireOriginal() {
        assertFalse(MediaStore.getRequireOriginal(mExternalImages));
        assertTrue(MediaStore.getRequireOriginal(MediaStore.setRequireOriginal(mExternalImages)));
    }

    @Test
    public void testGetMediaScannerUri() {
        // query
        Cursor c = mContentResolver.query(MediaStore.getMediaScannerUri(), null,
                null, null, null);
        assertEquals(1, c.getCount());
        c.close();
    }

    @Test
    public void testGetVersion() {
        // We should have valid versions to help detect data wipes
        assertNotNull(MediaStore.getVersion(getContext()));
        assertNotNull(MediaStore.getVersion(getContext(), MediaStore.VOLUME_INTERNAL));
        assertNotNull(MediaStore.getVersion(getContext(), MediaStore.VOLUME_EXTERNAL));
        assertNotNull(MediaStore.getVersion(getContext(), MediaStore.VOLUME_EXTERNAL_PRIMARY));
    }

    @Test
    public void testGetExternalVolumeNames() {
        Set<String> volumeNames = MediaStore.getExternalVolumeNames(getContext());

        assertFalse(volumeNames.contains(MediaStore.VOLUME_INTERNAL));
        assertFalse(volumeNames.contains(MediaStore.VOLUME_EXTERNAL));
        assertTrue(volumeNames.contains(MediaStore.VOLUME_EXTERNAL_PRIMARY));
    }

    @Test
    public void testGetRecentExternalVolumeNames() {
        Set<String> volumeNames = MediaStore.getRecentExternalVolumeNames(getContext());

        assertFalse(volumeNames.contains(MediaStore.VOLUME_INTERNAL));
        assertFalse(volumeNames.contains(MediaStore.VOLUME_EXTERNAL));
        assertTrue(volumeNames.contains(MediaStore.VOLUME_EXTERNAL_PRIMARY));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_STORE_OPEN_FILE)
    public void testMediaStoreOpenFile() throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.raw.volantis, mExternalImages);
        final CancellationSignal cg = new CancellationSignal();

        try (ParcelFileDescriptor pfd1 = mContext.getContentResolver()
                .openFileDescriptor(uri, "r", cg)) {
            try (ParcelFileDescriptor pfd2 = MediaStore
                    .openFileDescriptor(mContext.getContentResolver(), uri, "r", cg)) {
                long end1 = Os.lseek(pfd1.getFileDescriptor(), 0, OsConstants.SEEK_END);
                long end2 = Os.lseek(pfd2.getFileDescriptor(), 0, OsConstants.SEEK_END);
                assertThat(end1).isEqualTo(end2);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_STORE_OPEN_FILE)
    public void testMediaStoreOpenAssetFile() throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.raw.volantis, mExternalImages);
        final CancellationSignal cg = new CancellationSignal();

        try (AssetFileDescriptor afd1 = mContext.getContentResolver()
                .openAssetFileDescriptor(uri, "r", cg)) {
            try (AssetFileDescriptor afd2 = MediaStore
                    .openAssetFileDescriptor(mContext.getContentResolver(), uri, "r", cg)) {
                long end1 = Os.lseek(afd1.getFileDescriptor(), 0, OsConstants.SEEK_END);
                long end2 = Os.lseek(afd2.getFileDescriptor(), 0, OsConstants.SEEK_END);
                assertThat(end1).isEqualTo(end2);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_STORE_OPEN_FILE)
    public void testMediaStoreOpenTypedAssetFile() throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.raw.volantis, mExternalImages);
        final CancellationSignal cg = new CancellationSignal();

        try (AssetFileDescriptor afd1 = mContext.getContentResolver()
                .openTypedAssetFileDescriptor(uri, "*/*", null, cg)) {
            try (AssetFileDescriptor afd2 = MediaStore.openTypedAssetFileDescriptor(
                    mContext.getContentResolver(), uri, "*/*", null, cg)) {
                long end1 = Os.lseek(afd1.getFileDescriptor(), 0, OsConstants.SEEK_END);
                long end2 = Os.lseek(afd2.getFileDescriptor(), 0, OsConstants.SEEK_END);
                assertThat(end1).isEqualTo(end2);
            }
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_STORE_OPEN_FILE)
    public void testMediaStoreOpenFile_wrongAuthority() throws Exception {
        final Uri uri = Uri.parse("content://wrong_authority");

        try (ParcelFileDescriptor pfd = MediaStore
                .openFileDescriptor(mContext.getContentResolver(), uri, "r", null)) {
            fail("Expected IllegalArgumentException thrown");
        } catch (IllegalArgumentException e) {
            // Expected
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_STORE_OPEN_FILE)
    public void testMediaStoreOpenAssetFile_wrongAuthority() throws Exception {
        final Uri uri = Uri.parse("content://wrong_authority");

        try (AssetFileDescriptor afd = MediaStore
                .openAssetFileDescriptor(mContext.getContentResolver(), uri, "r", null)) {
            fail("Expected IllegalArgumentException thrown");
        } catch (IllegalArgumentException e) {
            // Expected
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_STORE_OPEN_FILE)
    public void testMediaStoreOpenTypedAssetFile_wrongAuthority() throws Exception {
        final Uri uri = Uri.parse("content://wrong_authority");

        try (AssetFileDescriptor afd = MediaStore.openTypedAssetFileDescriptor(
                mContext.getContentResolver(), uri, "*/*", null, null)) {
            fail("Expected IllegalArgumentException thrown");
        } catch (IllegalArgumentException e) {
            // Expected
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_STORE_OPEN_FILE)
    public void testMediaStoreOpenFile_wrongScheme() throws Exception {
        final Uri uri = Uri.parse("file://authority");

        try (ParcelFileDescriptor pfd = MediaStore
                .openFileDescriptor(mContext.getContentResolver(), uri, "r", null)) {
            fail("Expected IllegalArgumentException thrown");
        } catch (IllegalArgumentException e) {
            // Expected
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_STORE_OPEN_FILE)
    public void testMediaStoreOpenAssetFile_wrongScheme() throws Exception {
        final Uri uri = Uri.parse("file://authority");

        try (AssetFileDescriptor afd = MediaStore
                .openAssetFileDescriptor(mContext.getContentResolver(), uri, "r", null)) {
            fail("Expected IllegalArgumentException thrown");
        } catch (IllegalArgumentException e) {
            // Expected
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_MEDIA_STORE_OPEN_FILE)
    public void testMediaStoreOpenTypedAssetFile_wrongScheme() throws Exception {
        final Uri uri = Uri.parse("file://authority");

        try (AssetFileDescriptor afd = MediaStore
                .openTypedAssetFileDescriptor(
                        mContext.getContentResolver(), uri, "*/*", null, null)) {
            fail("Expected IllegalArgumentException thrown");
        } catch (IllegalArgumentException e) {
            // Expected
        }
    }

    @Test
    public void testGetStorageVolume() throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.raw.volantis, mExternalImages);

        final StorageManager sm = mContext.getSystemService(StorageManager.class);
        final StorageVolume sv = sm.getStorageVolume(uri);

        // We should always have a volume for media we just created
        assertNotNull(sv);

        if (MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(mVolumeName)) {
            assertEquals(sm.getPrimaryStorageVolume(), sv);
        }
    }

    @Test
    public void testGetStorageVolume_Unrelated() throws Exception {
        final StorageManager sm = mContext.getSystemService(StorageManager.class);
        try {
            sm.getStorageVolume(Uri.parse("content://com.example/path/to/item/"));
            fail("getStorageVolume unrelated should throw exception");
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void testRewriteToLegacy() throws Exception {
        final Uri before = MediaStore.Images.Media
                .getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        final Uri after = MediaStore.rewriteToLegacy(before);

        assertEquals(MediaStore.AUTHORITY, before.getAuthority());
        assertEquals(MediaStore.AUTHORITY_LEGACY, after.getAuthority());
    }

    /**
     * When upgrading from an older device, we really need our legacy provider
     * to be present to ensure that we don't lose user data like
     * {@link BaseColumns#_ID} and {@link MediaColumns#IS_FAVORITE}.
     */
    @Test
    public void testLegacy() throws Exception {
        final ProviderInfo legacy = getContext().getPackageManager()
                .resolveContentProvider(MediaStore.AUTHORITY_LEGACY, 0);
        if (legacy == null) {
            if (Build.VERSION.DEVICE_INITIAL_SDK_INT >= Build.VERSION_CODES.R) {
                // If we're a brand new device, we don't require a legacy
                // provider, since there's nothing to upgrade
                return;
            } else {
                fail("Upgrading devices must have a legacy MediaProvider at "
                        + "MediaStore.AUTHORITY_LEGACY to upgrade user data from");
            }
        }

        // Verify that legacy provider is protected
        assertEquals("Legacy provider at MediaStore.AUTHORITY_LEGACY must protect its data",
                android.Manifest.permission.WRITE_MEDIA_STORAGE, legacy.readPermission);
        assertEquals("Legacy provider at MediaStore.AUTHORITY_LEGACY must protect its data",
                android.Manifest.permission.WRITE_MEDIA_STORAGE, legacy.writePermission);

        // And finally verify that legacy provider is headless
        final PackageInfo legacyPackage = getContext().getPackageManager().getPackageInfo(
                legacy.packageName, PackageManager.GET_ACTIVITIES | PackageManager.GET_PROVIDERS
                        | PackageManager.GET_RECEIVERS | PackageManager.GET_SERVICES);
        assertEmpty("Headless legacy MediaProvider must have no activities",
                legacyPackage.activities);
        assertEquals("Headless legacy MediaProvider must have exactly one provider",
                1, legacyPackage.providers.length);
        assertEmpty("Headless legacy MediaProvider must have no receivers",
                legacyPackage.receivers);
        assertEmpty("Headless legacy MediaProvider must have no services",
                legacyPackage.services);
    }

    @Test
    public void testIsCurrentSystemGallery() throws Exception {
        assertThat(
                MediaStore.isCurrentSystemGallery(
                        mContentResolver, Process.myUid(), getContext().getPackageName()))
                .isFalse();

        try {
            setAppOpsModeForUid(Process.myUid(), AppOpsManager.MODE_ALLOWED, SYSTEM_GALERY_APPOPS);
            assertThat(
                    MediaStore.isCurrentSystemGallery(
                            mContentResolver, Process.myUid(), getContext().getPackageName()))
                    .isTrue();
        } finally {
            setAppOpsModeForUid(Process.myUid(), AppOpsManager.MODE_ERRORED, SYSTEM_GALERY_APPOPS);
        }

        assertThat(
                MediaStore.isCurrentSystemGallery(
                        mContentResolver, Process.myUid(), getContext().getPackageName()))
                .isFalse();
    }

    @Test
    @SdkSuppress(minSdkVersion = 31, codeName = "S")
    public void testCanManageMedia() throws Exception {
        final String opString = AppOpsManager.permissionToOp(Manifest.permission.MANAGE_MEDIA);

        // no access
        assertThat(MediaStore.canManageMedia(getContext())).isFalse();
        try {
            // grant access
            setAppOpsModeForUid(Process.myUid(), AppOpsManager.MODE_ALLOWED, opString);

            assertThat(MediaStore.canManageMedia(getContext())).isTrue();
        } finally {
            setAppOpsModeForUid(Process.myUid(), AppOpsManager.MODE_ERRORED, opString);
        }
        // no access
        assertThat(MediaStore.canManageMedia(getContext())).isFalse();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MARK_IS_FAVORITE_STATUS_API)
    public void testMarkMediaAsFavorite_onlyReadPermission_markIsFavoriteStatus()
            throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.raw.lg_g4_iso_800_jpg, mExternalImages);

        assertFalse(isImageMarkedFavorite(uri));

        Bundle response =
                markIsFavoriteStatus(
                        APP_A_HAS_R_M_I, Collections.singletonList(uri), /* areFavorites */ true);

        assertTrue(response.getBoolean(IS_CALL_SUCCESSFUL));
        assertTrue(isImageMarkedFavorite(uri));

        response =
                markIsFavoriteStatus(
                        APP_A_HAS_R_M_I, Collections.singletonList(uri), /* areFavorites */ false);

        assertTrue(response.getBoolean(IS_CALL_SUCCESSFUL));
        assertFalse(isImageMarkedFavorite(uri));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MARK_IS_FAVORITE_STATUS_API)
    public void testMarkMediaAsFavorite_onlyManageExternalStorage_markIsFavoriteStatus()
            throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.raw.lg_g4_iso_800_jpg, mExternalImages);

        assertFalse(isImageMarkedFavorite(uri));

        Bundle response =
                markIsFavoriteStatus(
                        APP_C_HAS_M_E_S, Collections.singletonList(uri), /* areFavorites */ true);

        assertTrue(response.getBoolean(IS_CALL_SUCCESSFUL));
        assertTrue(isImageMarkedFavorite(uri));

        response =
                markIsFavoriteStatus(
                        APP_C_HAS_M_E_S, Collections.singletonList(uri), /* areFavorites */ false);

        assertTrue(response.getBoolean(IS_CALL_SUCCESSFUL));
        assertFalse(isImageMarkedFavorite(uri));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MARK_IS_FAVORITE_STATUS_API)
    public void testMarkMediaAsFavorite_noPermission_throwsException() throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.raw.lg_g4_iso_800_jpg, mExternalImages);

        assertFalse(isImageMarkedFavorite(uri));

        Bundle response =
                markIsFavoriteStatus(
                        APP_B_NO_PERM, Collections.singletonList(uri), /* areFavorites */ true);

        assertFalse(response.getBoolean(IS_CALL_SUCCESSFUL));
        assertNotNull(response.getParcelable(FAV_API_EXCEPTION,
                UnsupportedOperationException.class));
        assertFalse(isImageMarkedFavorite(uri));
    }

    /**
     * Test to verify that multiple images can be marked as favorites and subsequently retrieved
     * using the MATCH_ONLY filter.
     */
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_MARK_IS_FAVORITE_STATUS_API)
    public void testMarkImagesAsFavorites_bulkOperation() throws Exception {
        final int targetCount = 10;
        final List<Uri> stagedUris = new ArrayList<>();
        final ContentResolver resolver = mContext.getContentResolver();
        final File downloadsDir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);

        // 1. Stage images with unique names
        for (int i = 0; i < targetCount; i++) {
            File file = new File(downloadsDir, "a_" + SystemClock.elapsedRealtimeNanos() + ".jpg");
            MediaProviderTestUtils.stageFile(R.raw.lg_g4_iso_800_jpg, file);
            Uri uri = MediaProviderTestUtils.scanFile(file);
            stagedUris.add(uri);
        }

        try {
            // 2. Mark all staged images as favorites
            Bundle response = markIsFavoriteStatus(APP_A_HAS_R_M_I, stagedUris, true);
            assertTrue("Failed to mark URIs as favorite", response.getBoolean(IS_CALL_SUCCESSFUL));

            // 3. Query for favorite images using the QUERY_ARG_MATCH_FAVORITE argument
            Bundle queryArgs = new Bundle();
            // MATCH_ONLY returns only items where IS_FAVORITE = 1
            queryArgs.putInt(MediaStore.QUERY_ARG_MATCH_FAVORITE, MediaStore.MATCH_ONLY);

            try (Cursor c = resolver.query(
                    mExternalImages,
                    new String[] {MediaStore.MediaColumns._ID},
                    queryArgs,
                    /* cancellationSignal */ null)) {

                assertNotNull("Query result should not be null", c);
                assertThat(c.getCount()).isAtLeast(targetCount);

                Set<String> favoriteIds = new HashSet<>();
                while (c.moveToNext()) {
                    favoriteIds.add(c.getString(0));
                }

                // 4. Verify each staged URI exists in the returned favorite set
                for (Uri uri : stagedUris) {
                    assertThat(favoriteIds).contains(uri.getLastPathSegment());
                }
            }
        } finally {
            // 5. Cleanup: Delete staged files
            for (Uri uri : stagedUris) {
                resolver.delete(uri, null, null);
            }
        }
    }

    /** Verifies create, modify, trash/untrash, deletion of media files. */
    @Test
    public void testMediaOperations() throws Exception {
        // Skip the test for the virtual aggregate "external" volume as it doesn't map to a physical
        // directory path for staging files.
        assumeFalse(MediaStore.VOLUME_EXTERNAL.equals(mVolumeName));

        // 1. Image
        verifyMediaOperations(
                R.raw.lg_g4_iso_800_jpg,
                "test_img.jpg",
                MediaStore.MediaColumns.DATE_TAKEN,
                Environment.DIRECTORY_DCIM + "/Camera");

        // 2. Video
        verifyMediaOperations(
                R.raw.testvideo_meta,
                "test_vid.mp4",
                MediaStore.MediaColumns.DATE_TAKEN,
                Environment.DIRECTORY_DCIM + "/Camera");

        // 3. Audio
        verifyMediaOperations(
                R.raw.testmp3,
                "test_aud.mp3",
                MediaStore.MediaColumns.DURATION,
                Environment.DIRECTORY_RECORDINGS);
    }

    private void verifyMediaOperations(
            int resId, String fileName, String metadataColumn, String subDirectory)
            throws Exception {
        File root = MediaProviderTestUtils.getVolumePath(mVolumeName);
        File dir = new File(root, subDirectory);
        if (!dir.exists()) {
            assertTrue("Failed to create directory: " + dir.getAbsolutePath(), dir.mkdirs());
        }
        File file = new File(dir, fileName);
        MediaProviderTestUtils.stageFile(resId, file);
        Uri uri = MediaStore.scanFile(mContentResolver, file);
        assertNotNull("Failed to create file: " + fileName, uri);

        File renamedFile = new File(dir, "modified_" + fileName);
        try {
            // 1. Verify Metadata
            MediaProviderTestUtils.waitForIdle();
            try (Cursor c =
                    mContentResolver.query(
                            uri,
                            new String[] {metadataColumn},
                            /* queryArgs= */ null,
                            /* cancellationSignal= */ null)) {
                assertTrue("Metadata not indexed for " + fileName, c.moveToFirst());
                assertThat(c.getLong(0)).isGreaterThan(0);
            }

            // 2. Modify: Rename the file and verify
            assertTrue("File rename failed: " + file.getPath(), file.renameTo(renamedFile));

            // Force synchronous database update for FUSE rename interception
            MediaStore.scanFile(mContentResolver, file); // Sync deletion of old path
            // Sync insertion of new path
            Uri renamedUri = MediaStore.scanFile(mContentResolver, renamedFile);
            assertNotNull("Renamed file Uri is null", renamedUri);

            try (Cursor c =
                    mContentResolver.query(
                            renamedUri,
                            new String[] {MediaStore.MediaColumns.DISPLAY_NAME},
                            /* queryArgs= */ null,
                            /* cancellationSignal= */ null)) {
                assertTrue("Failed to query renamed file's DISPLAY_NAME", c.moveToFirst());
                assertEquals("modified_" + fileName, c.getString(0));
            }

            // 3. Trash and Untrash: Update via MediaStore, and verify via MediaStore IS_TRASHED
            // column
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.IS_TRASHED, 1);
            assertEquals(
                    "Trash failed for " + fileName,
                    1,
                    mContentResolver.update(renamedUri, values, null));

            try (Cursor c =
                    mContentResolver.query(
                            renamedUri,
                            new String[] {MediaStore.MediaColumns.IS_TRASHED},
                            /* queryArgs= */ null,
                            /* cancellationSignal= */ null)) {
                assertTrue("Failed to query trashed column", c.moveToFirst());
                assertEquals(1, c.getInt(0));
            }

            values.put(MediaStore.MediaColumns.IS_TRASHED, 0);
            assertEquals(
                    "Untrash failed for " + fileName,
                    1,
                    mContentResolver.update(renamedUri, values, null));

            try (Cursor c =
                    mContentResolver.query(
                            renamedUri,
                            new String[] {MediaStore.MediaColumns.IS_TRASHED},
                            /* queryArgs= */ null,
                            /* cancellationSignal= */ null)) {
                assertTrue("Failed to query untrashed column", c.moveToFirst());
                assertEquals(0, c.getInt(0));
            }

            // 4. Verify Deletion
            assertTrue("Failed to delete file via File API", renamedFile.delete());

        } finally {
            // Cleanup
            file.delete();
            renamedFile.delete();
        }
    }

    private boolean isImageMarkedFavorite(Uri uri) {
        final String[] projection = new String[]{MediaColumns.IS_FAVORITE};
        try (Cursor c = mContext.getContentResolver().query(uri, projection, null, null)) {
            assertNotNull(c);
            assertEquals(1, c.getCount());
            assertTrue(c.moveToFirst());

            return "1".equals(c.getString(0));
        }
    }

    private void setAppOpsModeForUid(int uid, int mode, @NonNull String... ops) {
        getInstrumentation().getUiAutomation().adoptShellPermissionIdentity(null);
        try {
            for (String op : ops) {
                getContext().getSystemService(AppOpsManager.class).setUidMode(op, uid, mode);
            }
        } finally {
            getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
        }
    }

    private static <T> void assertEmpty(String message, T[] array) {
        if (array != null && array.length > 0) {
            fail(message);
        }
    }
}
