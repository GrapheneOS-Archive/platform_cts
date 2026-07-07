/*
 * Copyright (C) 2019 The Android Open Source Project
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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.MediaStore.MediaColumns;
import android.util.Log;

import androidx.test.InstrumentationRegistry;
import androidx.test.filters.SdkSuppress;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;

import java.io.File;
import java.io.OutputStream;
import java.util.Optional;

@SdkSuppress(minSdkVersion = Build.VERSION_CODES.R)
@RunWith(Parameterized.class)
public class MediaStorePlacementTest {
    static final String TAG = "MediaStorePlacementTest";

    private static final String MODULE_NAME = "android.provider.cts.media";

    private Context mContext;
    private ContentResolver mContentResolver;

    private Uri mExternalImages;
    private Uri mExternalVideo;
    private boolean mAutomotiveDevice;

    private ContentValues mValues = new ContentValues();
    private Bundle mExtras = new Bundle();

    @Parameter(0)
    public String mVolumeName;

    @Parameters
    public static Iterable<? extends Object> data() {
        return MediaProviderTestUtils.getSharedVolumeNames();
    }

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getTargetContext();
        mContentResolver = mContext.getContentResolver();

        Log.d(TAG, "Using volume " + mVolumeName);
        mExternalImages = MediaStore.Images.Media.getContentUri(mVolumeName);
        mExternalVideo = MediaStore.Video.Media.getContentUri(mVolumeName);
        mAutomotiveDevice = mContext.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_AUTOMOTIVE);

        mValues.clear();
        mExtras.clear();
    }

    @Test
    public void testDefault() throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.drawable.scenery,
                mExternalImages, "image/jpeg");

        // By default placed under "Pictures" with sane name
        final File before = MediaProviderTestUtils.getRelativeFile(uri);
        assertTrue(before.getName().startsWith("cts"));
        assertTrue(before.getName().endsWith("jpg"));
        assertEquals("Pictures", before.getParent());
    }

    @Test
    public void testIgnored() throws Exception {
        // In SDK 34+, apps holding MANAGE_MEDIA (System Gallery privilege) bypass path restrictions
        // in MediaProvider.canSystemGalleryAccessTheFile(). Assume MANAGE_MEDIA is NOT granted
        // so this test only runs in unprivileged contexts and verifies path enforcement.
        Assume.assumeTrue(
                "Test requires MANAGE_MEDIA to not be granted",
                !MediaStore.canManageMedia(mContext));

        final Uri uri = MediaProviderTestUtils.stageMedia(R.drawable.scenery,
                mExternalImages, "image/jpeg");

        {
            final ContentValues values = new ContentValues();
            values.put(MediaColumns.SIZE, 0);
            assertEquals(0, mContentResolver.update(uri, values, null, null));
        }

        // Make sure shady paths can't be passed in
        for (String probe : new String[] {
                "path/.to/dir",
                ".dir",
                "path/../dir",
        }) {
            final ContentValues values = new ContentValues();
            values.put(MediaColumns.RELATIVE_PATH, probe);
            try {
                mContentResolver.update(uri, values, null, null);
                fail();
            } catch (IllegalArgumentException expected) {
            }
        }
    }

    @Test
    public void testDisplayName_SameMime() throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.drawable.scenery,
                mExternalImages, "image/jpeg");

        // Movement within same MIME type is okay
        final File before = MediaProviderTestUtils.getRelativeFile(uri);
        final String name = "CTS" +  System.nanoTime() + ".JPEG";
        assertTrue(updatePlacement(uri, null, Optional.of(name)));

        final File after = MediaProviderTestUtils.getRelativeFile(uri);
        assertEquals(before.getParent(), after.getParent());
        assertEquals(name, after.getName());
    }

    @Test
    public void testDisplayName_DifferentMime() throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.drawable.scenery,
                mExternalImages, "image/jpeg");

        final File before = MediaProviderTestUtils.getRelativeFile(uri);
        assertTrue(before.getName().endsWith(".jpg"));

        // Movement across MIME types is not okay; verify that original MIME
        // type remains intact
        final String name = "cts" +  System.nanoTime() + ".png";
        assertTrue(updatePlacement(uri, null, Optional.of(name)));

        final File after = MediaProviderTestUtils.getRelativeFile(uri);
        assertTrue(after.getName().startsWith(name));
        assertTrue(after.getName().endsWith(".jpg"));
    }

    @Test
    public void testDirectory_Valid() throws Exception {
        final Uri uri = MediaProviderTestUtils.stageMedia(R.drawable.scenery,
                mExternalImages, "image/jpeg");

        final File before = MediaProviderTestUtils.getRelativeFile(uri);
        assertEquals("Pictures", before.getParent());

        {
            assertTrue(updatePlacement(uri,
                    Optional.ofNullable(null), null));
            final File after = MediaProviderTestUtils.getRelativeFile(uri);
            assertEquals("Pictures", after.getParent());
        }
        {
            assertTrue(updatePlacement(uri,
                    Optional.of("DCIM/Vacation"), null));
            final File after = MediaProviderTestUtils.getRelativeFile(uri);
            assertEquals("DCIM/Vacation", after.getParent());
        }
        {
            assertTrue(updatePlacement(uri,
                    Optional.of("DCIM/Misc"), null));
            final File after = MediaProviderTestUtils.getRelativeFile(uri);
            assertEquals("DCIM/Misc", after.getParent());
        }
        {
            assertTrue(updatePlacement(uri,
                    Optional.of("Pictures/Misc"), null));
            final File after = MediaProviderTestUtils.getRelativeFile(uri);
            assertEquals("Pictures/Misc", after.getParent());
        }
        {
            assertTrue(updatePlacement(uri,
                    Optional.of("Pictures"), null));
            final File after = MediaProviderTestUtils.getRelativeFile(uri);
            assertEquals("Pictures", after.getParent());
        }
    }

    @Test
    public void testDirectory_Invalid() throws Exception {
        // In SDK 34+, apps holding MANAGE_MEDIA (System Gallery privilege) bypass path restrictions
        // in MediaProvider.canSystemGalleryAccessTheFile(). Assume MANAGE_MEDIA is NOT granted
        // so this test only runs in unprivileged contexts and verifies path enforcement.
        Assume.assumeTrue(
                "Test requires MANAGE_MEDIA to not be granted",
                !MediaStore.canManageMedia(mContext));

        final Uri uri = MediaProviderTestUtils.stageMedia(R.drawable.scenery,
                mExternalImages, "image/jpeg");

        assertFalse(updatePlacement(uri,
                Optional.of("Random"), null));
        assertFalse(updatePlacement(uri,
                Optional.of(Environment.DIRECTORY_ALARMS), null));
    }

    @Test
    @Ignore("b/369795989")
    public void testDirectory_InsideSandbox() throws Exception {
        Assume.assumeFalse(MediaStore.VOLUME_EXTERNAL.equals(mVolumeName));

        final File dir = MediaProviderTestUtils.getVolumePath(mVolumeName);
        final File file = MediaProviderTestUtils.stageFile(R.drawable.scenery,
                Environment.buildPath(dir, "Android", "media", MODULE_NAME,
                        System.nanoTime() + ".jpg"));
        final Uri uri = MediaProviderTestUtils.scanFile(file);

        assertTrue(updatePlacement(uri, Optional.of("Android/media/" + MODULE_NAME + "/foo"),
                null));
        assertFalse(updatePlacement(uri,
                Optional.of("Android/media/com.example/foo"), null));
        assertTrue(updatePlacement(uri,
                Optional.of("DCIM"), null));
        assertFalse(updatePlacement(uri, Optional.of("Android/media"), null));
    }

    @Test
    @Ignore("b/369795989")
    public void testDirectory_OutsideSandbox() throws Exception {
        Assume.assumeFalse(MediaStore.VOLUME_EXTERNAL.equals(mVolumeName));

        final Uri uri = MediaProviderTestUtils.stageMedia(R.drawable.scenery,
                mExternalImages, "image/jpeg");

        assertTrue(updatePlacement(uri, Optional.of("Android/media/" + MODULE_NAME + "/foo"),
                null));
        assertFalse(updatePlacement(uri,
                Optional.of("Android/media/com.example/foo"), null));
        assertTrue(updatePlacement(uri,
                Optional.of("DCIM"), null));
        assertFalse(updatePlacement(uri, Optional.of("Android/media"), null));
    }

    @Test
    @Ignore("b/369795989")
    public void testRelated() throws Exception {
        final Uri unusualUri = stageImageInDownload();

        // Normal file creation should fail (image in audio)
        mValues.put(MediaColumns.DISPLAY_NAME, "edited" + System.nanoTime());
        mValues.put(MediaColumns.MIME_TYPE, "image/png");
        mValues.put(MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_ALARMS + "/");
        mValues.put(MediaColumns.IS_PENDING, 1);
        try {
            mContentResolver.insert(mExternalImages, mValues, mExtras);
            fail();
        } catch (Exception expected) {
        }

        // But if we leverage item already there, we can succeed
        mExtras.putParcelable(MediaStore.QUERY_ARG_RELATED_URI, unusualUri);
        final Uri probeUri = mContentResolver.insert(mExternalImages, mValues, mExtras);
        assertNotNull(probeUri);
        assertEquals(MediaProviderTestUtils.getRelativeFile(unusualUri).getParent(),
                MediaProviderTestUtils.getRelativeFile(probeUri).getParent());

        // And we should have edit and delete access, since we created it
        try (OutputStream out = mContentResolver.openOutputStream(probeUri)) {
            out.write(42);
        }

        // And we should be able to publish it
        mValues.clear();
        mValues.put(MediaColumns.IS_PENDING, 0);
        assertEquals(1, mContentResolver.update(probeUri, mValues, null));

        // And finally able to delete it
        assertEquals(1, mContentResolver.delete(probeUri, null));
    }

    @Test
    public void testRelated_InvalidMime() throws Exception {
        assumeFalse("not testable in automotive device", mAutomotiveDevice);
        final Uri unusualUri = stageImageInDownload();

        // Normal file creation should fail (video doesn't match related image)
        mValues.put(MediaColumns.DISPLAY_NAME, "edited" + System.nanoTime());
        mValues.put(MediaColumns.MIME_TYPE, "video/mp4");
        mValues.put(MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/");
        mExtras.putParcelable(MediaStore.QUERY_ARG_RELATED_URI, unusualUri);
        try {
            mContentResolver.insert(mExternalVideo, mValues, mExtras);
            fail();
        } catch (Exception expected) {
        }
    }

    @Test
    public void testRelated_InvalidPath() throws Exception {
        assumeFalse("not testable in automotive device", mAutomotiveDevice);
        final Uri unusualUri = stageImageInDownload();

        // Normal file creation should fail (path not exact match)
        mValues.put(MediaColumns.DISPLAY_NAME, "edited" + System.nanoTime());
        mValues.put(MediaColumns.MIME_TYPE, "image/jpeg");
        mValues.put(MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/cts/");
        mExtras.putParcelable(MediaStore.QUERY_ARG_RELATED_URI, unusualUri);
        try {
            mContentResolver.insert(mExternalImages, mValues, mExtras);
            fail();
        } catch (Exception expected) {
        }
    }

    private Uri stageImageInDownload() throws Exception {
        Assume.assumeFalse(MediaStore.VOLUME_EXTERNAL.equals(mVolumeName));

        final String displayName = "cts" + System.nanoTime() + ".jpg";
        final File file = Environment.buildPath(MediaProviderTestUtils.getVolumePath(mVolumeName),
                Environment.DIRECTORY_DOWNLOADS, displayName);
        return MediaProviderTestUtils.scanFileFromShell(
                MediaProviderTestUtils.stageFile(R.raw.scenery, file));
    }

    private boolean updatePlacement(Uri uri, Optional<String> path, Optional<String> displayName)
            throws Exception {
        final ContentValues values = new ContentValues();
        if (path != null) {
            values.put(MediaColumns.RELATIVE_PATH, path.orElse(null));
        }
        if (displayName != null) {
            values.put(MediaColumns.DISPLAY_NAME, displayName.orElse(null));
        }
        try {
            return (mContentResolver.update(uri, values, null, null) == 1);
        } catch (Exception tolerated) {
            return false;
        }
    }
}
