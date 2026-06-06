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

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.google.common.truth.Truth.assertThat;

import static src.android.provider.cts.media.modern.MediaStoreTestUtils.queryDeletedFiles;

import android.app.AppOpsManager;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

/** CTS test for the new queryDeletedFiles API in MediaStore. */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_DELETED_FILES_API)
@RunWith(Parameterized.class)
public class MediaStore_DeletedFilesTest {

    private static final TestApp APP_A_HAS_READ_MEDIA_IMAGES =
            new TestApp(
                    "TestAppA",
                    "tests.mediaprovider.modern.testApp.TestAppA",
                    /* versionCode= */ 1,
                    /* isApex= */ false,
                    "CtsMediaProviderTestAppA.apk");
    private static final TestApp APP_B_NO_PERM =
            new TestApp(
                    "TestAppB",
                    "tests.mediaprovider.modern.testApp.TestAppB",
                    /* versionCode= */ 1,
                    /* isApex= */ false,
                    "CtsMediaProviderTestAppB.apk");
    private static final TestApp APP_C_HAS_MANAGE_EXTERNAL_STORAGE =
            new TestApp(
                    "TestAppC",
                    "tests.mediaprovider.modern.testApp.TestAppC",
                    /* versionCode= */ 1,
                    /* isApex= */ false,
                    "CtsMediaProviderTestAppC.apk");

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private final List<Long> mImageIds = new ArrayList<>();
    private final List<Long> mDocumentIds = new ArrayList<>();

    /** The name of the volume being tested. */
    @Parameter(0)
    public String mVolumeName;

    private Context mContext;
    private ContentResolver mContentResolver;

    /** Provides the shared volume names to be used as parameters for the test. */
    @Parameters
    public static Iterable<? extends Object> data() {
        return MediaProviderTestUtils.getSharedVolumeNames();
    }

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getTargetContext();
        mContentResolver = mContext.getContentResolver();

        setUpApps();
    }

    private void setUpApps() throws Exception {
        final int uid =
                mContext.getPackageManager()
                        .getPackageUid(
                                APP_C_HAS_MANAGE_EXTERNAL_STORAGE.getPackageName(), /* flags= */ 0);
        setAppOpsModeForUid(
                uid, AppOpsManager.MODE_ALLOWED, AppOpsManager.OPSTR_MANAGE_EXTERNAL_STORAGE);
    }

    @After
    public void tearDown() throws Exception {
        final int uid =
                mContext.getPackageManager()
                        .getPackageUid(
                                APP_C_HAS_MANAGE_EXTERNAL_STORAGE.getPackageName(), /* flags= */ 0);
        setAppOpsModeForUid(
                uid, AppOpsManager.MODE_DEFAULT, AppOpsManager.OPSTR_MANAGE_EXTERNAL_STORAGE);
    }

    private void setAppOpsModeForUid(int uid, int mode, @NonNull String... ops) {
        getInstrumentation().getUiAutomation().adoptShellPermissionIdentity();
        try {
            for (String op : ops) {
                mContext.getSystemService(AppOpsManager.class).setUidMode(op, uid, mode);
            }
        } finally {
            getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
        }
    }

    /**
     * Verifies that queryDeletedFiles API respects MANAGE_EXTERNAL_STORAGE permission. App with
     * this permission can read all deleted files (images and documents).
     */
    @Test
    public void testQueryDeletedFiles_fullAccess() throws Exception {
        prepareDeletedFiles();

        Set<Long> deletedIds = toSet(queryDeletedFiles(APP_C_HAS_MANAGE_EXTERNAL_STORAGE));
        // Should contain both images and documents
        assertThat(deletedIds).containsAtLeastElementsIn(mImageIds);
        assertThat(deletedIds).containsAtLeastElementsIn(mDocumentIds);
    }

    /**
     * Verifies that queryDeletedFiles API respects media-only permissions. App with
     * READ_MEDIA_IMAGES but NO document permission can only read deleted images.
     */
    @Test
    public void testQueryDeletedFiles_mediaOnlyAccess() throws Exception {
        prepareDeletedFiles();

        // APP_A has READ_MEDIA_IMAGES/VIDEO/AUDIO but NO permission for documents.
        Set<Long> deletedIds = toSet(queryDeletedFiles(APP_A_HAS_READ_MEDIA_IMAGES));
        // Should contain all images
        assertThat(deletedIds).containsAtLeastElementsIn(mImageIds);
        // Should NOT contain any documents
        assertThat(deletedIds).containsNoneIn(mDocumentIds);
    }

    /**
     * Verifies that queryDeletedFiles API respects no permissions. App with no permissions should
     * not see any results.
     */
    @Test
    public void testQueryDeletedFiles_noAccess() throws Exception {
        prepareDeletedFiles();

        Set<Long> deletedIds = toSet(queryDeletedFiles(APP_B_NO_PERM));
        // Should NOT contain any of our created files
        assertThat(deletedIds).containsNoneIn(mImageIds);
        assertThat(deletedIds).containsNoneIn(mDocumentIds);
    }

    private void prepareDeletedFiles() throws Exception {
        mImageIds.clear();
        mDocumentIds.clear();

        // Create and delete 3 images
        for (int i = 0; i < 3; i++) {
            Uri uri = stageFile(R.raw.volantis, ".jpg");
            mImageIds.add(ContentUris.parseId(uri));
            assertThat(mContentResolver.delete(uri, /* extras= */ null)).isEqualTo(1);
        }

        // Create and delete 2 documents
        for (String ext : new String[] {".txt", ".pdf"}) {
            Uri uri = stageFile(R.raw.volantis, ext);
            mDocumentIds.add(ContentUris.parseId(uri));
            assertThat(mContentResolver.delete(uri, /* extras= */ null)).isEqualTo(1);
        }
    }

    private Set<Long> toSet(long[] array) {
        if (array == null) return new HashSet<>();
        return LongStream.of(array).boxed().collect(Collectors.toSet());
    }

    private Uri stageFile(int resId, String extension) throws Exception {
        File dir = MediaProviderTestUtils.stageDownloadDir(mVolumeName);
        File file = new File(dir, "cts" + System.nanoTime() + extension);
        MediaProviderTestUtils.stageFile(resId, file);
        return MediaProviderTestUtils.scanFile(file);
    }
}
