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

package android.content.pm.cts.zip64;

import static android.content.pm.PackageInstaller.DATA_LOADER_TYPE_INCREMENTAL;
import static android.content.pm.PackageInstaller.DATA_LOADER_TYPE_NONE;
import static android.content.pm.PackageInstaller.DATA_LOADER_TYPE_STREAMING;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.ParcelFileDescriptor;
import android.os.storage.StorageManager;

import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

@RunWith(Parameterized.class)
@LargeTest
public class PackageManagerZip64InstallTest {
    private static final String TEST_APP_PACKAGE = "com.example.helloworld";
    private static final String TEST_APK_PATH = "/data/local/tmp/cts/zip64/";
    private static final String TEST_HW_LARGE_5GB = "HelloWorldLarge5GB.apk";

    /**
     * Minimum allocatable storage space required on device before running tests. Running all tests
     * requires 5.26 GiB for the pushed test APK in /data/local/tmp/, 5.26 GiB for the installed
     * package, 5.26 GiB for the staged update package during testZip64ApkUpdate, plus OS overhead
     * and safety margins, bringing total required partition capacity to 20+ GiB. Since Tradefed
     * pushes the 5.26 GiB test APK to /tmp prior to test execution, the remaining allocatable
     * storage threshold is set to 15 GiB.
     */
    private static final long REQUIRED_STORAGE_BYTES = 15L * 1024 * 1024 * 1024;

    private static boolean sHasEnoughStorage = true;

    @Parameter public int mDataLoaderType;

    /** Parameterized data loaders */
    @Parameters(name = "{0}")
    public static Iterable<Object> initParameters() {
        return Arrays.asList(
                DATA_LOADER_TYPE_NONE, DATA_LOADER_TYPE_STREAMING, DATA_LOADER_TYPE_INCREMENTAL);
    }

    private String mInstall = "";

    private static Context getContext() {
        return InstrumentationRegistry.getInstrumentation().getContext();
    }

    private static String executeShellCommand(String command) throws IOException {
        final ParcelFileDescriptor stdout =
                InstrumentationRegistry.getInstrumentation()
                        .getUiAutomation()
                        .executeShellCommand(command);
        try (InputStream inputStream = new ParcelFileDescriptor.AutoCloseInputStream(stdout)) {
            return readFullStream(inputStream);
        }
    }

    private static String readFullStream(InputStream inputStream) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        writeFullStream(inputStream, result, -1);
        return result.toString("UTF-8");
    }

    private static void writeFullStream(
            InputStream inputStream, OutputStream outputStream, long expected) throws IOException {
        byte[] buffer = new byte[1024];
        long total = 0;
        int length;
        while ((length = inputStream.read(buffer)) != -1) {
            outputStream.write(buffer, 0, length);
            total += length;
        }
        if (expected > 0) {
            assertEquals(expected, total);
        }
    }

    @BeforeClass
    public static void checkStorageSpace() throws IOException {
        StorageManager sm = getContext().getSystemService(StorageManager.class);
        long allocatableBytes = sm.getAllocatableBytes(StorageManager.UUID_DEFAULT);
        sHasEnoughStorage = (allocatableBytes >= REQUIRED_STORAGE_BYTES);
    }

    @Before
    public void onBefore() throws Exception {
        assumeTrue("Skipping test: Insufficient storage space", sHasEnoughStorage);

        boolean hasIncremental =
                getContext()
                        .getPackageManager()
                        .hasSystemFeature(PackageManager.FEATURE_INCREMENTAL_DELIVERY);
        assumeFalse(mDataLoaderType == DATA_LOADER_TYPE_INCREMENTAL && !hasIncremental);

        mInstall =
                mDataLoaderType == DATA_LOADER_TYPE_NONE
                        ? " install "
                        : mDataLoaderType == DATA_LOADER_TYPE_STREAMING
                                ? " install-streaming "
                                : " install-incremental ";

        uninstallPackageSilently(TEST_APP_PACKAGE);
        executeShellCommand("settings put global verifier_verify_adb_installs 0");
    }

    @AfterClass
    public static void onAfterClass() throws Exception {
        uninstallPackageSilently(TEST_APP_PACKAGE);
    }

    @Test
    public void testZip64ApkInstall() throws Exception {
        installPackage(TEST_HW_LARGE_5GB);
        assertTrue(isAppInstalled(TEST_APP_PACKAGE));
    }

    @Test
    public void testZip64ApkUpdate() throws Exception {
        installPackage(TEST_HW_LARGE_5GB);
        assertTrue(isAppInstalled(TEST_APP_PACKAGE));

        updatePackage(TEST_APP_PACKAGE, TEST_HW_LARGE_5GB);
        assertTrue(isAppInstalled(TEST_APP_PACKAGE));
    }

    @Test
    public void testZip64ApkUninstall() throws Exception {
        installPackage(TEST_HW_LARGE_5GB);
        assertTrue(isAppInstalled(TEST_APP_PACKAGE));

        uninstallPackage(TEST_APP_PACKAGE);
        assertFalse(isAppInstalled(TEST_APP_PACKAGE));
    }

    private static boolean isAppInstalled(String packageName) {
        try {
            getContext().getPackageManager().getPackageInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void installPackage(String baseName) throws IOException {
        File file = new File(TEST_APK_PATH + baseName);
        assertThat(file.exists()).isTrue();
        assertEquals(
                "Success\n", executeShellCommand("pm " + mInstall + " -t -g " + file.getPath()));
    }

    private void updatePackage(String packageName, String baseName) throws IOException {
        File file = new File(TEST_APK_PATH + baseName);
        assertThat(file.exists()).isTrue();
        assertEquals(
                "Success\n",
                executeShellCommand(
                        "pm " + mInstall + " -t -p " + packageName + " -g " + file.getPath()));
    }

    private void uninstallPackage(String packageName) throws IOException {
        String result = uninstallPackageSilently(packageName);
        assertTrue(result, result.startsWith("Success"));
    }

    private static String uninstallPackageSilently(String packageName) throws IOException {
        return executeShellCommand("pm uninstall " + packageName);
    }
}
