/*
 * Copyright (C) 2011 The Android Open Source Project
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
package android.app.cts.downloadmanager;

import static android.Manifest.permission.WRITE_MEDIA_STORAGE;
import static android.content.pm.PackageManager.PERMISSION_DENIED;
import static android.content.pm.PackageManager.PERMISSION_GRANTED;

import static com.android.compatibility.common.util.SystemUtil.runShellCommand;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertTrue;

import android.app.DownloadManager;
import android.app.DownloadManager.Query;
import android.app.DownloadManager.Request;
import android.app.stubs.GetResultActivity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.FileUtils;
import android.os.ParcelFileDescriptor;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.util.Log;
import android.util.LongSparseArray;
import android.util.Pair;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.FlakyTest;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiObject;
import androidx.test.uiautomator.UiObjectNotFoundException;
import androidx.test.uiautomator.UiSelector;

import com.android.bedstead.multiuser.annotations.RequireRunNotOnVisibleBackgroundNonProfileUser;
import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.SystemUtil;
import com.android.providers.downloads.flags.Flags;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLHandshakeException;

@RunWith(AndroidJUnit4.class)
public final class DownloadManagerTest extends DownloadManagerTestBase {
    private static final String DOWNLOAD_STORAGE_PROVIDER_AUTHORITY =
            "com.android.providers.downloads.documents";
    private static final String TEST_TITLE = "Test title";
    private static final String TEST_DESC = "Test desc";
    private static final boolean IS_MEDIA_SCANNER_SCANNABLE = true;
    private static final String CONTENT_TYPE = "text/plain";
    private static final boolean SHOW_NOTIFICATION = true;
    private static final String ANDROID_SHELL = "com.android.shell";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @FlakyTest
    @Test
    public void testDownloadManager() throws Exception {
        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            IntentFilter intentFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

            long goodId = mDownloadManager.enqueue(new Request(getGoodUrl()));
            long badId = mDownloadManager.enqueue(new Request(getBadUrl()));

            int allDownloads = getTotalNumberDownloads();
            assertThat(allDownloads).isEqualTo(2);

            assertDownloadQueryableById(goodId);
            assertDownloadQueryableById(badId);

            receiver.waitForDownloadComplete(SHORT_TIMEOUT, goodId, badId);

            assertDownloadQueryableByStatus(DownloadManager.STATUS_SUCCESSFUL);
            assertDownloadQueryableByStatus(DownloadManager.STATUS_FAILED);

            assertRemoveDownload(goodId, allDownloads - 1);
            assertRemoveDownload(badId, allDownloads - 2);
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    @FlakyTest
    @Test
    public void testDownloadManagerSupportsHttp() throws Exception {
        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            IntentFilter intentFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

            long id = mDownloadManager.enqueue(new Request(getGoodUrl()));

            assertThat(getTotalNumberDownloads()).isEqualTo(1);

            assertDownloadQueryableById(id);

            receiver.waitForDownloadComplete(SHORT_TIMEOUT, id);

            assertDownloadQueryableByStatus(DownloadManager.STATUS_SUCCESSFUL);

            assertRemoveDownload(id, 0);
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    @FlakyTest
    @Test
    public void testDownloadManagerSupportsHttpWithExternalWebServer() throws Exception {
        if (!hasInternetConnection()) {
            Log.i(
                    TAG,
                    "testDownloadManagerSupportsHttpWithExternalWebServer() ignored on device"
                            + " without Internet");
            return;
        }

        // As a result of testDownloadManagerSupportsHttpsWithExternalWebServer relying on an
        // external resource https://www.android.com this test uses http://www.android.com to help
        // disambiguate errors from testDownloadManagerSupportsHttpsWithExternalWebServer.
        String urlString = "http://www.android.com";

        checkServerConnectivityHttp(urlString);

        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            IntentFilter intentFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

            long id = mDownloadManager.enqueue(new Request(Uri.parse(urlString)));

            assertThat(getTotalNumberDownloads()).isEqualTo(1);

            assertDownloadQueryableById(id);

            receiver.waitForDownloadComplete(LONG_TIMEOUT, id);

            assertDownloadQueryableByStatus(DownloadManager.STATUS_SUCCESSFUL);

            assertRemoveDownload(id, 0);
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    @Test
    public void testDownloadManagerSupportsHttpsWithExternalWebServer() throws Exception {
        if (!hasInternetConnection()) {
            Log.i(
                    TAG,
                    "testDownloadManagerSupportsHttpsWithExternalWebServer() ignored on device"
                            + " without Internet");
            return;
        }

        // For HTTPS, DownloadManager trusts only SSL server certs issued by CAs trusted by the
        // system. Unfortunately, this means that it cannot trust the mock web server's SSL cert.
        // Until this is resolved (e.g., by making it possible to specify additional CA certs to
        // trust for a particular download), this test relies on https://www.android.com being
        // operational and reachable from the Android under test.
        String urlString = "https://www.android.com";

        checkServerConnectivityHttps(urlString);

        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            IntentFilter intentFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

            long id = mDownloadManager.enqueue(new Request(Uri.parse(urlString)));

            assertThat(getTotalNumberDownloads()).isEqualTo(1);

            assertDownloadQueryableById(id);

            receiver.waitForDownloadComplete(LONG_TIMEOUT, id);

            assertDownloadQueryableByStatus(DownloadManager.STATUS_SUCCESSFUL);

            assertRemoveDownload(id, 0);
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    @CddTest(requirement = "7.6.1")
    @Test
    public void testMinimumDownload() throws Exception {
        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            IntentFilter intentFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

            long id = mDownloadManager.enqueue(new Request(getMinimumDownloadUrl()));
            receiver.waitForDownloadComplete(LONG_TIMEOUT, id);

            try (ParcelFileDescriptor fileDescriptor = mDownloadManager.openDownloadedFile(id)) {
                assertThat(fileDescriptor.getStatSize()).isEqualTo(MINIMUM_DOWNLOAD_BYTES);
            }

            try (Cursor cursor = mDownloadManager.query(new Query().setFilterById(id))) {
                assertThat(cursor.moveToNext()).isTrue();
                assertThat(cursor.getInt(cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)))
                        .isEqualTo(DownloadManager.STATUS_SUCCESSFUL);
                assertThat(
                                cursor.getInt(
                                        cursor.getColumnIndex(
                                                DownloadManager.COLUMN_TOTAL_SIZE_BYTES)))
                        .isEqualTo(MINIMUM_DOWNLOAD_BYTES);
                assertThat(cursor.moveToNext()).isFalse();
            }

            assertRemoveDownload(id, 0);
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    /**
     * Set download locations and verify that file is downloaded to correct location.
     *
     * <p>Checks three different methods of setting location: directly via setDestinationUri, and
     * indirectly through setDestinationInExternalFilesDir and setDestinationInExternalPublicDir.
     */
    @FlakyTest
    @Test
    public void testDownloadManagerDestination() throws Exception {
        File uriLocation = new File(mContext.getExternalFilesDir(null), "uriFile.bin");
        deleteFromShell(uriLocation);

        File extFileLocation = new File(mContext.getExternalFilesDir(null), "extFile.bin");
        deleteFromShell(extFileLocation);

        File publicLocation =
                new File(
                        Environment.getExternalStoragePublicDirectory(
                                Environment.DIRECTORY_DOWNLOADS),
                        "publicFile.bin");
        deleteFromShell(publicLocation);

        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            IntentFilter intentFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

            Request requestUri = new Request(getGoodUrl());
            requestUri.setDestinationUri(Uri.fromFile(uriLocation));
            long uriId = mDownloadManager.enqueue(requestUri);

            Request requestExtFile = new Request(getGoodUrl());
            requestExtFile.setDestinationInExternalFilesDir(mContext, null, "extFile.bin");
            long extFileId = mDownloadManager.enqueue(requestExtFile);

            Request requestPublic = new Request(getGoodUrl());
            requestPublic.setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS, "publicFile.bin");
            long publicId = mDownloadManager.enqueue(requestPublic);

            int allDownloads = getTotalNumberDownloads();
            assertThat(allDownloads).isEqualTo(3);

            receiver.waitForDownloadComplete(SHORT_TIMEOUT, uriId, extFileId, publicId);

            assertSuccessfulDownload(uriId, uriLocation);
            assertSuccessfulDownload(extFileId, extFileLocation);
            assertSuccessfulDownload(publicId, publicLocation);

            assertRemoveDownload(uriId, allDownloads - 1);
            assertRemoveDownload(extFileId, allDownloads - 2);
            assertRemoveDownload(publicId, allDownloads - 3);
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    /**
     * Set the download location and verify that the extension of the file name is left unchanged.
     */
    @Test
    public void testDownloadManagerDestinationExtension() throws Exception {
        String noExt = "noiseandchirps";
        File noExtLocation = new File(mContext.getExternalFilesDir(null), noExt);
        deleteFromShell(noExtLocation);

        String wrongExt = "noiseandchirps.wrong";
        File wrongExtLocation = new File(mContext.getExternalFilesDir(null), wrongExt);
        deleteFromShell(wrongExtLocation);

        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            IntentFilter intentFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

            Request requestNoExt = new Request(getAssetUrl(noExt));
            requestNoExt.setDestinationUri(Uri.fromFile(noExtLocation));
            long noExtId = mDownloadManager.enqueue(requestNoExt);

            Request requestWrongExt = new Request(getAssetUrl(wrongExt));
            requestWrongExt.setDestinationUri(Uri.fromFile(wrongExtLocation));
            long wrongExtId = mDownloadManager.enqueue(requestWrongExt);

            int allDownloads = getTotalNumberDownloads();
            assertThat(allDownloads).isEqualTo(2);

            receiver.waitForDownloadComplete(SHORT_TIMEOUT, noExtId, wrongExtId);

            assertSuccessfulDownload(noExtId, noExtLocation);
            assertSuccessfulDownload(wrongExtId, wrongExtLocation);

            assertRemoveDownload(noExtId, allDownloads - 1);
            assertRemoveDownload(wrongExtId, allDownloads - 2);
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    @Test
    public void testSetDestinationUri_privateAppDir() throws Exception {
        // Make sure the private app directory exists
        runShellCommand("mkdir -p /sdcard/Android/data/com.android.shell -m 2770");
        final File path =
                new File(
                        "/sdcard/Android/data/com.android.shell/"
                                + TAG
                                + System.currentTimeMillis());

        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            IntentFilter intentFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

            DownloadManager.Request requestPublic = new DownloadManager.Request(getGoodUrl());
            requestPublic.setDestinationUri(Uri.fromFile(path));
            mDownloadManager.enqueue(requestPublic);
            assertWithMessage("Cannot download files into other app's private directories").fail();
        } catch (SecurityException expected) {
            // expected
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    @Test
    public void testSetDestinationUri_invalidRequests() throws Exception {
        final File documentsFile =
                new File(Environment.getExternalStoragePublicDirectory("TestDir"), "uriFile.bin");
        deleteFromShell(documentsFile);

        final Request badRequest = new Request(getGoodUrl());
        badRequest.setDestinationUri(Uri.fromFile(documentsFile));
        try {
            mDownloadManager.enqueue(badRequest);
            assertWithMessage(documentsFile + " is not valid for setDestinationUri()").fail();
        } catch (Exception e) {
            // Expected
        }

        final Uri badUri =
                Uri.parse(
                        "file:///sdcard/Android/data/"
                                + mContext.getPackageName()
                                + "/../uriFile.bin");
        final Request badRequest2 = new Request(getGoodUrl());
        badRequest2.setDestinationUri(badUri);
        try {
            mDownloadManager.enqueue(badRequest2);
            assertWithMessage(badUri + " is not valid for setDestinationUri()").fail();
        } catch (Exception e) {
            // Expected
        }

        final File sdcardPath = new File("/sdcard/uriFile.bin");
        final Request badRequest3 = new Request(getGoodUrl());
        badRequest3.setDestinationUri(Uri.fromFile(sdcardPath));
        try {
            mDownloadManager.enqueue(badRequest2);
            assertWithMessage(sdcardPath + " is not valid for setDestinationUri()").fail();
        } catch (Exception e) {
            // Expected
        }
    }

    @Test
    public void testSetDestinationUri() throws Exception {
        final File[] destinationFiles = {
            new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    System.nanoTime() + "_uriFile.bin"),
            new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    System.nanoTime() + "_file.jpg"),
        };

        for (File downloadsFile : destinationFiles) {
            final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
            try {
                IntentFilter intentFilter =
                        new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
                mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

                DownloadManager.Request request = new DownloadManager.Request(getGoodUrl());
                request.setDestinationUri(Uri.fromFile(downloadsFile));
                long id = mDownloadManager.enqueue(request);

                int allDownloads = getTotalNumberDownloads();
                assertThat(allDownloads).isEqualTo(1);

                receiver.waitForDownloadComplete(SHORT_TIMEOUT, id);
                assertSuccessfulDownload(id, downloadsFile);

                assertRemoveDownload(id, 0);
            } finally {
                mContext.unregisterReceiver(receiver);
            }
        }
    }

    @Test
    public void testSetDestinationInExternalPublicDownloadDir() throws Exception {
        final String[] destinations = {
            Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DCIM,
        };
        final String[] subPaths = {
            "testing/" + System.nanoTime() + "_publicFile.bin", System.nanoTime() + "_file.jpg",
        };

        for (int i = 0; i < destinations.length; ++i) {
            final String destination = destinations[i];
            final String subPath = subPaths[i];

            final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
            try {
                IntentFilter intentFilter =
                        new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
                mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

                DownloadManager.Request requestPublic = new DownloadManager.Request(getGoodUrl());
                requestPublic.setDestinationInExternalPublicDir(destination, subPath);
                long id = mDownloadManager.enqueue(requestPublic);

                int allDownloads = getTotalNumberDownloads();
                assertThat(allDownloads).isEqualTo(1);

                receiver.waitForDownloadComplete(SHORT_TIMEOUT, id);
                assertSuccessfulDownload(
                        id,
                        new File(
                                Environment.getExternalStoragePublicDirectory(destination),
                                subPath));

                assertRemoveDownload(id, 0);
            } finally {
                mContext.unregisterReceiver(receiver);
            }
        }
    }

    @Test
    public void testSetDestinationInExternalPublicDir_invalidRequests() {
        final Request badRequest2 = new Request(getGoodUrl());
        try {
            badRequest2.setDestinationInExternalPublicDir("TestDir", "uriFile.bin");
            mDownloadManager.enqueue(badRequest2);
            assertWithMessage(
                            "/sdcard/TestDir/uriFile.bin"
                                    + " is not valid for setDestinationInExternalPublicDir()")
                    .fail();
        } catch (Exception e) {
            // Expected
        }
    }

    private String canonicalizeProcessName(ApplicationInfo ai) {
        return canonicalizeProcessName(ai.processName, ai);
    }

    private String canonicalizeProcessName(String process, ApplicationInfo ai) {
        if (process == null) {
            return null;
        }
        // Handle private scoped process names.
        if (process.startsWith(":")) {
            return ai.packageName + process;
        }
        return process;
    }

    private int getExternalVolumeMediaStoreFilesCount() {
        Uri rootUri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL);
        String[] projection = {MediaStore.MediaColumns._ID};
        int count;
        try (Cursor cursor = mContext.getContentResolver().query(rootUri, projection, null, null)) {
            count = cursor.getCount();
        }
        return count;
    }

    @FlakyTest
    @Test
    public void testProviderAcceptsCleartext() throws Exception {
        // Check that all the applications that share an android:process with the DownloadProvider
        // accept cleartext traffic. Otherwise process loading races can lead to inconsistent flags.
        final PackageManager pm = mContext.getPackageManager();
        ProviderInfo downloadInfo = pm.resolveContentProvider("downloads", 0);
        assertThat(downloadInfo).isNotNull();
        String downloadProcess =
                canonicalizeProcessName(downloadInfo.processName, downloadInfo.applicationInfo);

        for (PackageInfo pi : mContext.getPackageManager().getInstalledPackages(0)) {
            if (downloadProcess.equals(canonicalizeProcessName(pi.applicationInfo))) {
                assertWithMessage(
                                "package: "
                                        + pi.applicationInfo.packageName
                                        + " must set android:usesCleartextTraffic=true")
                        .that(
                                (pi.applicationInfo.flags
                                                & ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
                                        != 0)
                        .isTrue();
            }
        }
    }

    /**
     * Test that a download marked as not visible in Downloads ui can be successfully downloaded.
     */
    @Test
    public void testDownloadNotVisibleInUi() throws Exception {
        File uriLocation = new File(mContext.getExternalFilesDir(null), "uriFile.bin");
        deleteFromShell(uriLocation);

        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            IntentFilter intentFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

            final Request request = new Request(getGoodUrl());
            request.setDestinationUri(Uri.fromFile(uriLocation)).setVisibleInDownloadsUi(false);
            long uriId = mDownloadManager.enqueue(request);

            int allDownloads = getTotalNumberDownloads();
            assertThat(allDownloads).isEqualTo(1);

            receiver.waitForDownloadComplete(SHORT_TIMEOUT, uriId);

            assertSuccessfulDownload(uriId, uriLocation);

            assertRemoveDownload(uriId, 0);
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    // TODO(b/130797842): Remove FlakyTest annotation after that bug is fixed.
    @FlakyTest
    @Test
    public void testAddCompletedDownload() throws Exception {
        final String fileContents = "RED;GREEN;BLUE";
        final File file = createFile(mContext.getExternalFilesDir(null), "colors.txt");

        writeToFile(file, fileContents);

        final long id =
                mDownloadManager.addCompletedDownload(
                        file.getName(),
                        TEST_DESC,
                        IS_MEDIA_SCANNER_SCANNABLE,
                        CONTENT_TYPE,
                        file.getPath(),
                        fileContents.getBytes().length,
                        SHOW_NOTIFICATION);
        final String actualContents = readFromFile(mDownloadManager.openDownloadedFile(id));
        assertThat(actualContents).isEqualTo(fileContents);

        final Uri downloadUri = mDownloadManager.getUriForDownloadedFile(id);
        mContext.grantUriPermission(
                ANDROID_SHELL, downloadUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        final String rawFilePath = getRawFilePath(downloadUri);
        final String rawFileContents = readFromRawFile(rawFilePath);
        assertThat(rawFileContents).isEqualTo(fileContents);
        assertRemoveDownload(id, 0);
    }

    @Test
    public void testAddCompletedDownload_downloadDir() throws Exception {
        final String path =
                createFile(
                                Environment.getExternalStoragePublicDirectory(
                                        Environment.DIRECTORY_DOWNLOADS),
                                "file1.txt")
                        .getPath();

        final String fileContents = "Test content:" + path + "_" + System.nanoTime();

        final File file = new File(path);
        writeToFile(new File(path), fileContents);

        final long id =
                mDownloadManager.addCompletedDownload(
                        file.getName(),
                        TEST_DESC,
                        IS_MEDIA_SCANNER_SCANNABLE,
                        CONTENT_TYPE,
                        path,
                        fileContents.getBytes().length,
                        SHOW_NOTIFICATION);
        final String actualContents = readFromFile(mDownloadManager.openDownloadedFile(id));
        assertThat(actualContents).isEqualTo(fileContents);

        final Uri downloadUri = mDownloadManager.getUriForDownloadedFile(id);
        mContext.grantUriPermission(
                ANDROID_SHELL, downloadUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        final String rawFilePath = getRawFilePath(downloadUri);
        final String rawFileContents = readFromRawFile(rawFilePath);
        assertThat(rawFileContents).isEqualTo(fileContents);
        assertRemoveDownload(id, 0);
    }

    @Test
    public void testAddCompletedDownload_invalidPaths() throws Exception {
        final String fileContents = "RED;GREEN;BLUE";

        // Try adding internal path
        File file = createFile(mContext.getFilesDir(), "colors.txt");
        writeToFile(file, fileContents);
        try {
            mDownloadManager.addCompletedDownload(
                    TEST_TITLE,
                    TEST_DESC,
                    IS_MEDIA_SCANNER_SCANNABLE,
                    CONTENT_TYPE,
                    file.getPath(),
                    fileContents.getBytes().length,
                    SHOW_NOTIFICATION);
            assertWithMessage("addCompletedDownload should have failed for adding internal path")
                    .fail();
        } catch (Exception e) {
            // expected
        }

        // Try adding path in top-level documents dir
        file =
                new File(
                        Environment.getExternalStoragePublicDirectory(
                                Environment.DIRECTORY_DOCUMENTS),
                        "colors.txt");
        writeToFileWithDelegator(file, fileContents);
        try {
            mDownloadManager.addCompletedDownload(
                    TEST_TITLE,
                    TEST_DESC,
                    IS_MEDIA_SCANNER_SCANNABLE,
                    CONTENT_TYPE,
                    file.getPath(),
                    fileContents.getBytes().length,
                    SHOW_NOTIFICATION);
            assertWithMessage("addCompletedDownload should have failed for top-level download dir")
                    .fail();
        } catch (SecurityException e) {
            // expected
        }

        // Try adding top-level sdcard path
        final String path = "/sdcard/test-download.txt";
        writeToFileWithDelegator(new File(path), fileContents);
        try {
            mDownloadManager.addCompletedDownload(
                    TEST_TITLE,
                    TEST_DESC,
                    IS_MEDIA_SCANNER_SCANNABLE,
                    CONTENT_TYPE,
                    path,
                    fileContents.getBytes().length,
                    SHOW_NOTIFICATION);
            assertWithMessage("addCompletedDownload should have failed for top-level sdcard path")
                    .fail();
        } catch (SecurityException e) {
            // expected
        }

        final String path2 =
                "/sdcard/Android/data/" + mContext.getPackageName() + "/../uriFile.bin";
        try {
            mDownloadManager.addCompletedDownload(
                    TEST_TITLE,
                    TEST_DESC,
                    IS_MEDIA_SCANNER_SCANNABLE,
                    CONTENT_TYPE,
                    path2,
                    fileContents.getBytes().length,
                    SHOW_NOTIFICATION);
            assertWithMessage(path2 + " is not valid for addCompleteDownload()").fail();
        } catch (Exception e) {
            // Expected
        }

        // Try adding non-existent path
        try {
            mDownloadManager.addCompletedDownload(
                    TEST_TITLE,
                    TEST_DESC,
                    IS_MEDIA_SCANNER_SCANNABLE,
                    CONTENT_TYPE,
                    new File(mContext.getExternalFilesDir(null), "test_file.mp4").getPath(),
                    fileContents.getBytes().length,
                    SHOW_NOTIFICATION);
            assertWithMessage(
                            "addCompletedDownload should have failed for adding non-existent path")
                    .fail();
        } catch (Exception e) {
            // expected
        }

        // Try adding random string
        try {
            mDownloadManager.addCompletedDownload(
                    TEST_TITLE,
                    TEST_DESC,
                    IS_MEDIA_SCANNER_SCANNABLE,
                    CONTENT_TYPE,
                    "RANDOM",
                    fileContents.getBytes().length,
                    SHOW_NOTIFICATION);
            assertWithMessage("addCompletedDownload should have failed for adding random string")
                    .fail();
        } catch (Exception e) {
            // expected
        }
    }

    @Test
    public void testDownload_mediaScanned() throws Exception {
        final String[] destinations = {
            Environment.DIRECTORY_MUSIC, Environment.DIRECTORY_DOWNLOADS,
        };
        final String[] subPaths = {
            "testmp3.mp3", "testvideo.3gp",
        };
        final Pair<String, String>[] expectedMediaAttributes =
                new Pair[] {
                    Pair.create(MediaStore.Audio.AudioColumns.IS_MUSIC, "1"),
                    Pair.create(MediaStore.Video.VideoColumns.DURATION, "11047"),
                };

        for (int i = 0; i < destinations.length; ++i) {
            final String destination = destinations[i];
            final String subPath = subPaths[i];

            final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
            try {
                IntentFilter intentFilter =
                        new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
                mContext.registerReceiver(receiver, intentFilter, Context.RECEIVER_EXPORTED);

                DownloadManager.Request requestPublic =
                        new DownloadManager.Request(getAssetUrl(subPath));
                requestPublic.setDestinationInExternalPublicDir(destination, subPath);
                long id = mDownloadManager.enqueue(requestPublic);

                int allDownloads = getTotalNumberDownloads();
                assertThat(allDownloads).isEqualTo(1);

                int countBeforeDownload = getExternalVolumeMediaStoreFilesCount();
                receiver.waitForDownloadComplete(SHORT_TIMEOUT, id);
                assertSuccessfulDownload(
                        id,
                        new File(
                                Environment.getExternalStoragePublicDirectory(destination),
                                subPath));

                int countAfterDownload = getExternalVolumeMediaStoreFilesCount();
                // Asserts that only one row entry is added for 1 download
                assertThat(countAfterDownload).isEqualTo((countBeforeDownload + 1));
                final Uri downloadUri = mDownloadManager.getUriForDownloadedFile(id);
                mContext.grantUriPermission(
                        ANDROID_SHELL, downloadUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                final Uri mediaStoreUri = getMediaStoreUri(downloadUri);
                assertThat(
                                getMediaStoreColumnValue(
                                        mediaStoreUri, expectedMediaAttributes[i].first))
                        .isEqualTo(expectedMediaAttributes[i].second);
                final int expectedSize =
                        getTotalBytes(mContext.getContentResolver().openInputStream(downloadUri));
                assertThat(
                                Integer.parseInt(
                                        getMediaStoreColumnValue(
                                                mediaStoreUri, MediaStore.MediaColumns.SIZE)))
                        .isEqualTo(expectedSize);

                assertRemoveDownload(id, 0);
            } finally {
                mContext.unregisterReceiver(receiver);
            }
        }
    }

    // TODO(b/374851711): remove the annotation once DocumentsUI supports visible background users.
    @RequireRunNotOnVisibleBackgroundNonProfileUser(
            reason =
                    "This test uses DocumentsUI package to check downloaded file. On Automotive OS,"
                            + " the DocumentsUI does not support visible background users at the"
                            + " moment, so skipping these tests for"
                            + " secondary_user_on_secondary_display.")
    @Test
    public void testDownload_onMediaStoreDownloadsDeleted() throws Exception {
        assumeDocumentsUiAvailableOnFormFactor();

        // prepare file
        File file =
                new File(
                        Environment.getExternalStoragePublicDirectory(
                                Environment.DIRECTORY_DOWNLOADS),
                        "cts" + System.nanoTime() + ".mp3");
        try {
            stageFile("testmp3.mp3", file);
            Uri mediaStoreUri = MediaStore.scanFile(mContext.getContentResolver(), file);

            // setup for activity
            GetResultActivity activity = setUpForActivity();

            // call activity as we want uri permission grant on DownloadStorageProvider Uri
            final Intent intent = new Intent();
            intent.setAction(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            Uri rootUri =
                    DocumentsContract.buildRootUri(
                            DOWNLOAD_STORAGE_PROVIDER_AUTHORITY, "downloads");
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, rootUri);
            activity.startActivityForResult(intent, REQUEST_CODE);
            mDevice.waitForIdle();

            findDocument(file.getName()).click();
            final GetResultActivity.Result result = activity.getResult();
            final Uri uri = result.data.getData();

            assertThat(checkUriPermission(uri)).isEqualTo(PERMISSION_GRANTED);

            // onMediaStoreDownloadsDeleted API is called on MediaProvider#delete()
            // for download files. This API revokes grants on DownloadStorageProvider granted Uris
            LongSparseArray<String> lpa = new LongSparseArray<>();
            final long mediaStoreId =
                    Long.parseLong(
                            getMediaStoreColumnValue(
                                    mediaStoreUri, MediaStore.Files.FileColumns._ID));
            final String mimeType =
                    getMediaStoreColumnValue(mediaStoreUri, MediaStore.Files.FileColumns.MIME_TYPE);
            lpa.put(mediaStoreId, mimeType);
            // This API is permission protected
            mInstrumentation.getUiAutomation().adoptShellPermissionIdentity(WRITE_MEDIA_STORAGE);
            try {
                mDownloadManager.onMediaStoreDownloadsDeleted(lpa);
            } finally {
                mInstrumentation.getUiAutomation().dropShellPermissionIdentity();
            }

            assertThat(checkUriPermission(uri)).isEqualTo(PERMISSION_DENIED);
        } finally {
            file.delete();
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_SET_VISIBLE_DOWNLOADS_AS_UIDT)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, codeName = "UpsideDownCake")
    @Test
    public void testVisibleDownloadJobsAreMarkedAsUidt() throws Exception {

        // The package name for the Download Manager provider
        String packageName = "com.android.providers.downloads";

        // Run the command before the test logic to remove logs from other tests
        SystemUtil.runShellCommand(
                InstrumentationRegistry.getInstrumentation(),
                "cmd jobscheduler clear " + packageName);

        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            mContext.registerReceiver(
                    receiver,
                    new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                    Context.RECEIVER_EXPORTED);

            // Create a download request that is visible in the UI.
            final Request request = new Request(getGoodUrl());
            request.setVisibleInDownloadsUi(true);

            final long id = mDownloadManager.enqueue(request);

            // Execute the dumpsys command filtered by the package name
            String dumpsysOutput =
                    SystemUtil.runShellCommand(
                            InstrumentationRegistry.getInstrumentation(),
                            "dumpsys jobscheduler " + packageName);

            // Look for the line that confirms it was started as a User-Initiated Job (UIJ).
            String expectedLogLine = "userInitiatedApproved: true (started as UIJ: true)";

            // Assert that the filtered dumpsys output contains the confirmation line.
            assertTrue(
                    "Job was not scheduled as a user-initiated job.",
                    dumpsysOutput.contains(expectedLogLine));

            int allDownloads = getTotalNumberDownloads();
            assertThat(allDownloads).isEqualTo(1);
            assertDownloadQueryableById(id);

            receiver.waitForDownloadComplete(SHORT_TIMEOUT, id);

            assertDownloadQueryableByStatus(DownloadManager.STATUS_SUCCESSFUL);
            assertRemoveDownload(id, 0);
        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }

    private GetResultActivity setUpForActivity() {
        final PackageManager pm = mContext.getPackageManager();
        final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        final ResolveInfo ri = pm.resolveActivity(intent, 0);
        mDocumentsUiPackageId = ri.activityInfo.packageName;

        final Intent intent2 = new Intent(mContext, GetResultActivity.class);
        intent2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        GetResultActivity activity =
                (GetResultActivity) mInstrumentation.startActivitySync(intent2);
        mInstrumentation.waitForIdleSync();
        activity.clearResult();
        return activity;
    }

    private int checkUriPermission(Uri uri) {
        return mContext.checkUriPermission(
                uri,
                android.os.Process.myPid(),
                android.os.Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    private UiObject findDocument(String label) throws UiObjectNotFoundException {
        final UiSelector docList =
                new UiSelector().resourceId(getDocumentsUiPackageId() + ":id/dir_list");

        // Wait for the first list item to appear
        assertWithMessage("First list item")
                .that(
                        new UiObject(docList.childSelector(new UiSelector()))
                                .waitForExists(LONG_TIMEOUT))
                .isTrue();

        try {
            // Enforce to set the list mode
            // Because UiScrollable can't reach the real bottom (when WEB_LINKABLE_FILE item)
            // in grid mode when screen landscape mode
            new UiObject(
                            new UiSelector()
                                    .resourceId(getDocumentsUiPackageId() + ":id/sub_menu_list"))
                    .click();
            mDevice.waitForIdle();
        } catch (UiObjectNotFoundException e) {
            // do nothing, already be in list mode.
        }

        // Repeat swipe gesture to find our item
        // (UiScrollable#scrollIntoView does not seem to work well with SwipeRefreshLayout)
        UiObject targetObject = new UiObject(docList.childSelector(new UiSelector().text(label)));
        UiObject saveButton = findSaveButton();
        int stepLimit = 10;
        while (stepLimit-- > 0) {
            if (targetObject.exists()) {
                boolean targetObjectFullyVisible =
                        !saveButton.exists()
                                || targetObject.getVisibleBounds().bottom
                                        <= saveButton.getVisibleBounds().top;
                if (targetObjectFullyVisible) {
                    break;
                }
            }

            mDevice.swipe(
                    /* startX= */ mDevice.getDisplayWidth() / 2,
                    /* startY= */ mDevice.getDisplayHeight() / 2,
                    /* endX= */ mDevice.getDisplayWidth() / 2,
                    /* endY= */ 0,
                    /* steps= */ 40);
        }
        return targetObject;
    }

    private UiObject findSaveButton() {
        return new UiObject(
                new UiSelector()
                        .resourceId(getDocumentsUiPackageId() + ":id/container_save")
                        .childSelector(new UiSelector().resourceId("android:id/button1")));
    }

    private String getDocumentsUiPackageId() {
        return mDocumentsUiPackageId;
    }

    private File stageFile(String resId, File file) throws IOException {
        // The caller may be trying to stage into a location only available to
        // the shell user, so we need to perform the entire copy as the shell
        final File dir = file.getParentFile();
        dir.mkdirs();
        if (!dir.exists()) {
            throw new FileNotFoundException("Failed to create parent for " + file);
        }
        try (InputStream source = mContext.getAssets().open(resId);
                OutputStream target = new FileOutputStream(file)) {
            FileUtils.copy(source, target);
        }
        return file;
    }

    private void checkServerConnectivityHttp(String urlString) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlString);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(5000); // 5 seconds timeout
            connection.connect();
        } catch (IOException e) {
            // If we encounter an IOException, we skip the test as the server might be unreachable.
            Assume.assumeNoException("Skipping test due to connectivity issue with the server", e);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private void checkServerConnectivityHttps(String urlString) {
        HttpsURLConnection connection = null;
        try {
            URL url = new URL(urlString);
            connection = (HttpsURLConnection) url.openConnection();
            connection.setConnectTimeout(5000); // 5 seconds timeout
            connection.connect();
        } catch (SSLHandshakeException handshakeException) {
            Assume.assumeNoException(
                    "Skipping test due to SSL handshake failure with external server: " + urlString,
                    handshakeException);
        } catch (IOException ioException) {
            Assume.assumeNoException(
                    "Skipping test due to connectivity issue with external server: " + urlString,
                    ioException);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_SET_VISIBLE_DOWNLOADS_AS_UIDT)
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, codeName = "UpsideDownCake")
    @Test
    public void testVisibleDownloadJobsWithIdleConstraintAreNotMarkedAsUidt() throws Exception {
        // The package name for the Download Manager provider
        String packageName = "com.android.providers.downloads";

        // Run the command before the test logic to remove logs from other tests
        SystemUtil.runShellCommand(
                InstrumentationRegistry.getInstrumentation(),
                "cmd jobscheduler clear " + packageName);

        final DownloadCompleteReceiver receiver = new DownloadCompleteReceiver();
        try {
            mContext.registerReceiver(
                    receiver,
                    new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                    Context.RECEIVER_EXPORTED);

            // Create a download request that is visible in the UI but requires device idle.
            // This constraint is incompatible with UIDT jobs.
            final Request request = new Request(getGoodUrl());
            request.setVisibleInDownloadsUi(true);
            request.setRequiresDeviceIdle(true);

            final long id = mDownloadManager.enqueue(request);

            // Execute the dumpsys command filtered by the package name
            String dumpsysOutput =
                    SystemUtil.runShellCommand(
                            InstrumentationRegistry.getInstrumentation(),
                            "dumpsys jobscheduler " + packageName);

            // Extract our specific job's details block from the dumpsys output.
            Pattern pattern = Pattern.compile("JOB #\\w+/" + id + ":[\\s\\S]+?(?=\\n {0,2}\\S|\\z)");
            Matcher matcher = pattern.matcher(dumpsysOutput);
            assertTrue("Job " + id + " details not found in dumpsys", matcher.find());
            String jobDetails = matcher.group(0);

            // Assert it has Foreground Service (FGS) Bias (Bias 35)
            assertThat(jobDetails).contains("Bias: 35");

            // Assert it was NOT scheduled as a User-Initiated Job (UIJ)
            assertThat(jobDetails).doesNotContain("started as UIJ: true");

        } finally {
            mContext.unregisterReceiver(receiver);
        }
    }
}
