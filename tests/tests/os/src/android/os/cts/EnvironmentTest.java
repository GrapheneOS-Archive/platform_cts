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
package android.os.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.privatecompute.flags.Flags;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Environment;
import android.os.UserHandle;
import android.os.storage.StorageManager;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.AppModeSdkSandbox;
import android.platform.test.annotations.DisabledOnRavenwood;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.system.Os;
import android.system.StructStatVfs;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

@AppModeSdkSandbox(reason = "Allow test in the SDK sandbox (does not prevent other modes).")
@RunWith(AndroidJUnit4.class)
public class EnvironmentTest {

    private static final Context sContext =
            InstrumentationRegistry.getInstrumentation().getContext();

    private static void assertAbsolute(String path) {
        assertThat(path).startsWith("/");
    }

    private static void assertAbsolute(File path) {
        assertAbsolute(path.getPath());
    }

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testEnvironment() {
        new Environment();
        assertTrue(Environment.getRootDirectory().isDirectory());
        assertTrue(Environment.getDownloadCacheDirectory().isDirectory());
        assertTrue(Environment.getDataDirectory().isDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getExternalStorageState")
    @DisabledOnRavenwood(blockedBy = StorageManager.class)
    public void testGetExternalStorageState() {
        assertNotNull(Environment.getExternalStorageState());
    }

    @AppModeFull(reason = "External directory not accessible by instant apps")
    @Test
    @DisabledOnRavenwood(blockedBy = StorageManager.class)
    public void testEnvironmentExternal() {
        assertTrue(Environment.getStorageDirectory().isDirectory());
        assertTrue(Environment.getExternalStorageDirectory().isDirectory());
    }

    /**
     * If TMPDIR points to a global shared directory, this could compromise the security of the
     * files.
     */
    @Test
    @DisabledOnRavenwood(reason = "irrelevant on Ravenwood")
    public void testNoTmpDir() {
        assertTrue(System.getenv("TMPDIR").endsWith("android.os.cts/cache"));
    }

    /**
     * Verify that all writable block filesystems are mounted "noatime" to avoid unnecessary flash
     * churn.
     */
    @Test
    public void testNoAtime() throws Exception {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/mounts"))) {
            String line;
            while ((line = br.readLine()) != null) {
                final String[] fields = line.split(" ");
                final String source = fields[0];
                final String options = fields[3];

                if (source.startsWith("/dev/block/") && !options.startsWith("ro,")
                        && !options.contains("noatime")) {
                    fail("Found device mounted at " + source + " without 'noatime' option, "
                            + "which can cause unnecessary flash churn; please update your fstab.");
                }
            }
        }
    }

    /** verify hidepid=2 on /proc */
    @Test
    @DisabledOnRavenwood(reason = "irrelevant on Ravenwood")
    public void testHidePid2() throws Exception {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/mounts"))) {
            String line;
            while ((line = br.readLine()) != null) {
                final String[] fields = line.split(" ");
                final String source = fields[0];
                final String options = fields[3];

                if (source.equals("proc") && !options.contains("hidepid=2")
                        && !options.contains("hidepid=invisible")) {
                    fail("proc filesystem mounted without hidepid=2 or hidepid=invisible");
                }
            }
        }
    }

    @Test
    @DisabledOnRavenwood(reason = "irrelevant on Ravenwood")
    public void testHidePid2_direct() throws Exception {
        assertFalse(new File("/proc/1").exists());
    }

    /**
     * Verify that all writable block filesystems are mounted with "resgid" to mitigate disk-full
     * trouble.
     */
    @Test
    public void testSaneInodes() throws Exception {
        final File file = Environment.getDataDirectory();
        final StructStatVfs stat = Os.statvfs(file.getAbsolutePath());

        // By default ext4 creates one inode per 16KiB; we're okay with a much
        // wider range, but we want to make sure the device isn't going totally
        // crazy; too few inodes can result in system instability, and too many
        // inodes can result in wasted space.
        final long maxsize = stat.f_blocks * stat.f_frsize;
        final long maxInodes = maxsize / 4096;
        // Assuming the smallest storage would be 4GB, min # of free inodes
        // in EXT4/F2FS must be larger than 128k for Android to work properly.
        long minInodes = 128 * 1024;
        final long size4GB = 4294967296l;
        //If the storage size is smaller than 4GB, let's consider 32k for 1GB.
        if (maxsize < size4GB) {
            minInodes = 32 * 1024;
        }

        if (stat.f_ffree >= minInodes && stat.f_ffree <= maxInodes
            && stat.f_favail <= stat.f_ffree) {
            // Sweet, sounds great!
        } else {
            fail("Number of inodes " + stat.f_ffree + "/" + stat.f_favail
              + " not within sane range for partition of " + maxsize + " bytes; expected ["
              + minInodes + "," + maxInodes + "]");
        }
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getDataCePackageDirectoryForUser")
    @DisabledOnRavenwood(
            blockedBy = ApplicationInfo.class,
            reason = "Context.getApplicationInfo() not supported")
    public void testDataCePackageDirectoryForUser() {
        testDataPackageDirectoryForUser(
                (uuid, userHandle) -> Environment.getDataCePackageDirectoryForUser(
                        uuid, userHandle, sContext.getPackageName()),
                (appInfo) -> appInfo.credentialProtectedDataDir
        );
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getDataDePackageDirectoryForUser")
    @DisabledOnRavenwood(
            blockedBy = ApplicationInfo.class,
            reason = "Context.getApplicationInfo() not supported")
    public void testDataDePackageDirectoryForUser() {
        testDataPackageDirectoryForUser(
                (uuid, userHandle) -> Environment.getDataDePackageDirectoryForUser(
                        uuid, userHandle, sContext.getPackageName()),
                (appInfo) -> appInfo.deviceProtectedDataDir
        );
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getDataSystemDeviceProtectedDirectory")
    public void testGetDataSystemDeviceProtectedDirectory() {
        assertTrue(Environment.getDataSystemDeviceProtectedDirectory().isDirectory());
    }

    private void testDataPackageDirectoryForUser(
            BiFunction<UUID, UserHandle, File> publicApi,
            Function<ApplicationInfo, String> publicProperty) {
        var appInfo = sContext.getApplicationInfo();
        // Check that public API is consistent with the public property
        assertThat(publicApi.apply(appInfo.storageUuid, sContext.getUser()).getAbsolutePath())
                .isEqualTo(publicProperty.apply(appInfo));
    }

    // In the following tests, we just make sure the APIs don't throw,
    // and returned paths are absolute.

    @Test
    @ApiTest(apis = "android.os.Environment#getRootDirectory")
    public void testGetRootDirectory() {
        assertAbsolute(Environment.getRootDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getStorageDirectory")
    public void testGetStorageDirectory() {
        assertAbsolute(Environment.getStorageDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getOemDirectory")
    public void testGetOemDirectory() {
        assertAbsolute(Environment.getOemDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getOdmDirectory")
    public void testGetOdmDirectory() {
        assertAbsolute(Environment.getOdmDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getVendorDirectory")
    public void testGetVendorDirectory() {
        assertAbsolute(Environment.getVendorDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getProductDirectory")
    public void testGetProductDirectory() {
        assertAbsolute(Environment.getProductDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getProductServicesDirectory")
    @SuppressWarnings("deprecation") // For Environment.getProductServicesDirectory()
    public void testGetProductServicesDirectory() {
        assertAbsolute(Environment.getProductServicesDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getSystemExtDirectory")
    public void testGetSystemExtDirectory() {
        assertAbsolute(Environment.getSystemExtDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getInternalMediaDirectories")
    public void testGetInternalMediaDirectories() {
        for (var path : Environment.getInternalMediaDirectories()) {
            assertAbsolute(path);
        }
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getExternalStorageDirectory")
    @DisabledOnRavenwood(blockedBy = StorageManager.class)
    public void testGetExternalStorageDirectory() {
        assertAbsolute(Environment.getExternalStorageDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getExternalStoragePublicDirectory")
    @DisabledOnRavenwood(blockedBy = StorageManager.class)
    public void testGetExternalStoragePublicDirectory() {
        assertAbsolute(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES));
    }

    @Test
    @ApiTest(apis = "android.os.Environment#getDownloadCacheDirectory")
    public void testGetDownloadCacheDirectory() {
        assertAbsolute(Environment.getDownloadCacheDirectory());
    }

    @Test
    @ApiTest(apis = "android.os.Environment#isExternalStorageRemovable")
    @DisabledOnRavenwood(blockedBy = StorageManager.class)
    public void testIsExternalStorageRemovable() {
        Environment.isExternalStorageRemovable();
    }

    @Test
    @ApiTest(apis = "android.os.Environment#isExternalStorageEmulated")
    @DisabledOnRavenwood(blockedBy = StorageManager.class)
    public void testIsExternalStorageEmulated() {
        Environment.isExternalStorageEmulated();
    }

    @Test
    @ApiTest(apis = "android.os.Environment#isExternalStorageLegacy")
    @DisabledOnRavenwood(blockedBy = StorageManager.class)
    public void testIsExternalStorageLegacy() {
        Environment.isExternalStorageLegacy();
    }

    @Test
    @ApiTest(apis = "android.os.Environment#isExternalStorageManager")
    @DisabledOnRavenwood(blockedBy = StorageManager.class)
    public void testIsExternalStorageManager() {
        Environment.isExternalStorageManager();
    }

    @Test
    @ApiTest(apis = "android.os.Environment#buildPath")
    public void testBuildPath() {
        File baseDir = Environment.getDataDirectory();
        var res = Environment.buildPath(baseDir, "a", "b");
        assertEquals(res, new File(new File(baseDir, "a"), "b").getAbsoluteFile());
    }

    @Test
    @ApiTest(
            apis = {
                "android.os.Environment#getPccDataCePackageDirectoryForUser",
                "android.os.Environment#getPccDataDePackageDirectoryForUser"
            })
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_PCC_DATA_DIRECTORY_APIS)
    @DisabledOnRavenwood(blockedBy = StorageManager.class)
    public void testPccDataPackageDirectoryForUser() {
        var appInfo = sContext.getApplicationInfo();
        UUID uuid = appInfo.storageUuid;
        UserHandle user = sContext.getUser();
        String packageName = sContext.getPackageName();

        File ceDir = Environment.getPccDataCePackageDirectoryForUser(uuid, user, packageName);
        File deDir = Environment.getPccDataDePackageDirectoryForUser(uuid, user, packageName);

        assertNotNull(ceDir);
        assertNotNull(deDir);

        assertAbsolute(ceDir);
        assertAbsolute(deDir);

        File expectedCe =
                new File(
                        Environment.getDataCePackageDirectoryForUser(uuid, user, packageName)
                                .getParentFile(),
                        packageName + "-pcc");
        File expectedDe =
                new File(
                        Environment.getDataDePackageDirectoryForUser(uuid, user, packageName)
                                .getParentFile(),
                        packageName + "-pcc");

        assertEquals(expectedCe, ceDir);
        assertEquals(expectedDe, deDir);
    }
}
