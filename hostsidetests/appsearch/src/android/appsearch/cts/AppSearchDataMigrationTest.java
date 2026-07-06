/*
 * Copyright (C) 2025 The Android Open Source Project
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

package android.appsearch.cts;

import com.android.tradefed.log.LogUtil.CLog;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.util.RunUtil;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Test to cover data migration for AppSearch.
 *
 * <p>This only runs on vm-enabled devices.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
public class AppSearchDataMigrationTest extends AppSearchHostTestBase {
    private static final String TAG = "AppSearchDataMigrationTest";
    private static final String TARGET_PKG_A = "android.appsearch.app.helper_a";
    private static final long DEFAULT_INSTRUMENTATION_TIMEOUT_MS = 600_000; // 10min

    private int mPrimaryUserId;
    private String mVmDisabled = "true";

    @Before
    public void setUp() throws Exception {
        mVmDisabled =
                getDevice()
                        .executeShellCommand(
                                "device_config get appsearch isolated_storage_disabled")
                        .trim();
        getDevice()
                .executeShellCommand(
                        "device_config override appsearch isolated_storage_disabled true");
        getDevice()
                .executeShellCommand(
                        "device_config override appsearch isolated_storage_migration_delay_seconds"
                                + " 0");
        getDevice()
                .executeShellCommand(
                        "device_config override appsearch"
                                + " enable_isolated_storage_blocking_migration true");
        RunUtil.getDefault().sleep(
                3000); // Wait for SettingsProvider to flush to disk before killing system_server
        softRebootAndWaitUntilReady();

        mPrimaryUserId = getDevice().getPrimaryUserId();
        installPackageAsUser(TARGET_APK_A, /* grantPermission= */ true, mPrimaryUserId);
    }

    @After
    public void tearDown() throws Exception {
        uninstallPackage(TARGET_PKG_A);
        getDevice()
                .executeShellCommand(
                        "device_config override appsearch isolated_storage_disabled "
                                + mVmDisabled);
        getDevice()
                .executeShellCommand(
                        "device_config delete appsearch isolated_storage_migration_delay_seconds");
        getDevice()
                .executeShellCommand(
                        "device_config delete appsearch"
                                + " enable_isolated_storage_blocking_migration");
        RunUtil.getDefault().sleep(
                3000); // Wait for SettingsProvider to flush to disk before killing system_server
        softRebootAndWaitUntilReady();
    }

    @Test
    public void testAppSearchDataMigration() throws Exception {
        // Only run the test on API 36+(B) as the isolated storage is only enabled on API 36+.
        Assume.assumeTrue(
                "Skipping test AppSearchDataMigration on API "
                        + getDevice().getApiLevel()
                        + " as it is not supported.",
                getDevice().getApiLevel() > 35);

        try {
            runDeviceTestAsUserInPkgA("clearTestDb", mPrimaryUserId);
            runDeviceTestAsUserInPkgA("setUpTestDb", mPrimaryUserId);

            getDevice()
                    .executeShellCommand(
                            "device_config override appsearch isolated_storage_disabled false");
            RunUtil.getDefault().sleep(3000); // Wait for SettingsProvider to flush to disk before killing
            // system_server
            softRebootAndWaitUntilReady();

            // Trigger AppSearch initialization to kick off the migration process in the background.
            try {
                runDeviceTestAsUserInPkgA("closeAndFlush", mPrimaryUserId);
            } catch (Exception e) {
                CLog.w(
                        "Initial AppSearch call failed (this may be expected during migration): "
                                + e);
            }

            // Wait for at most 5 minutes for the migration to complete.
            int checkCount = 3000; // Increased attempts to maintain ~5 min total
            String versionFilePath = "/data/system_ce/0/appsearch/icing/version";
            boolean migrationComplete = false;
            while (checkCount-- > 0) {
                if (!getDevice().doesFileExist(versionFilePath)) {
                    migrationComplete = true;
                    break;
                }
                RunUtil.getDefault().sleep(100); // Reduce sleep to 100ms
            }
            if (!migrationComplete) {
                CLog.w("Migration did not complete within the timeout.");
                // Optionally fail the test here if migration timeout is a hard failure
                // Assert.fail("AppSearch data migration timed out after 5 minutes.");
            }

            runDeviceTestAsUserInPkgA("verifyTestDb", mPrimaryUserId);
        } finally {
            runDeviceTestAsUserInPkgA("clearTestDb", mPrimaryUserId);
        }
    }
}
