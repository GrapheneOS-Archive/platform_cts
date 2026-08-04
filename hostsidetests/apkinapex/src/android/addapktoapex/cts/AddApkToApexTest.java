/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.addapktoapex.cts;

import static com.android.cts.shim.lib.ShimPackage.SHIM_APEX_PACKAGE_NAME;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeTrue;

import android.cts.install.lib.host.InstallUtilsHost;

import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.device.ITestDevice.ApexInfo;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.RunUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Set;

/**
 * Test AddApkToApex.
 *
 * The test install an apex which doesn't contain any app then update the apex.
 * with a version contains an app and run the app main activity.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
public final class AddApkToApexTest extends BaseHostJUnit4Test {

    private final InstallUtilsHost mHostUtils = new InstallUtilsHost(this);

    private static final int USER_UNLOCK_POLLS = 60;
    private static final long USER_UNLOCK_POLL_INTERVAL_MS = 1000;

    @Before
    public void beforeTest() throws Exception {
        mHostUtils.uninstallShimApexIfNecessary();
    }

    @After
    public void afterTest() throws Exception {
        mHostUtils.uninstallShimApexIfNecessary();
    }

    @Test
    public void updateShimApexAndStartTheApp() throws Exception {
        assumeTrue("Device does not support updating APEX", mHostUtils.isApexUpdateSupported());
        assumeTrue("Shim apex is already updated", getShimApexVersionCode(getDevice()) == 1);
        String apexWithApk = "com.android.apex.cts.shim.v2_add_apk_to_apex.apex";
        String appPackageName = "android.addapktoapex.app";
        String appActivityPath = appPackageName + "/.AddApkToApexDeviceActivity";

        // Update the shim apex and make sure that the app package has been installed.
        updateApexAndReboot(apexWithApk);
        assumeTrue("Shim apex did not get updated", getShimApexVersionCode(getDevice()) == 2);

        // Determine target user (main user for HSUM, current user otherwise)
        int targetUser = getDevice().getCurrentUser();
        if (getDevice().isHeadlessSystemUserMode()) {
            Integer mainUser = getDevice().getMainUserId();
            if (mainUser != null) {
                targetUser = mainUser;
            }
        }
        awaitUserUnlocked(targetUser);

        // Start the app activity and make sure that it has been run successfully.
        getDevice().executeShellCommand(
                "am start -W --user " + targetUser + " -n "
                + appActivityPath
        );
        String result = getDevice().executeShellCommand(
                "dumpsys activity activities | grep -E ' ResumedActivity.*"
                + appActivityPath
                + "'"
            );
        assertThat(result).contains(appActivityPath);
    }

    /**
     * Verifies that if an APK is installed on /data/app with a different signing certificate than
     * an APK introduced in an APEX update, PackageManager automatically removes the incompatible
     * /data/app version and reverts to the APEX version across a reboot.
     */
    @Test
    public void testApkInApex_signatureMismatch_removesDataAppAndRetainsApexVersion()
            throws Exception {
        assumeTrue("Device does not support updating APEX", mHostUtils.isApexUpdateSupported());
        assumeTrue("Shim apex is already updated", getShimApexVersionCode(getDevice()) == 1);

        final String apexWithApk = "com.android.apex.cts.shim.v2_add_apk_to_apex.apex";
        final String diffCertApk = "CtsShimAddApkToApexDiffCertPrebuilt.apk";
        final String appPackageName = "android.addapktoapex.app";
        final String appActivityPath = appPackageName + "/.AddApkToApexDeviceActivity";

        // Step 1: Pre-install the app on /data/app signed with a different certificate (cert_a)
        String installError =
                getDevice().installPackage(mHostUtils.getTestFile(diffCertApk), false, "-t");
        assertThat(installError).isNull();

        // Confirm the pre-installed app is on /data/app and the file exists at the path presented
        // by PackageManager.
        String initialPath = getDevice().executeShellCommand("pm path " + appPackageName);
        assertThat(initialPath).startsWith("package:/data/app/");
        String initialApkPath = initialPath.replace("package:", "").trim();
        assertThat(getDevice().doesFileExist(initialApkPath)).isTrue();

        // Step 2: Stage and install the APEX containing the app signed with cert_b
        updateApexAndReboot(apexWithApk);
        assumeTrue("Shim apex did not get updated", getShimApexVersionCode(getDevice()) == 2);

        // Step 3: Verify that PackageManager removed /data/app and fell back to /apex/
        String postRebootPath = getDevice().executeShellCommand("pm path " + appPackageName);
        assertWithMessage("Incompatible /data/app update should be removed after APEX install")
                .that(postRebootPath)
                .doesNotContain("/data/app/");
        assertWithMessage("Package should fall back to the APEX version on disk")
                .that(postRebootPath)
                .startsWith("package:/apex/");
        assertWithMessage("Previous /data/app APK path should no longer exist on disk")
                .that(getDevice().doesFileExist(initialApkPath))
                .isFalse();

        // Step 4: Verify that the APEX version of the app launches successfully
        getDevice().executeShellCommand("am start -W -n " + appActivityPath);
        String result =
                getDevice()
                        .executeShellCommand(
                                "dumpsys activity activities | grep -E ' ResumedActivity.*"
                                        + appActivityPath
                                        + "'");
        assertThat(result).contains(appActivityPath);
    }

    private void updateApexAndReboot(String apk) throws Exception  {

        String error = mHostUtils.installStagedPackage(mHostUtils.getTestFile(apk));
        assertThat(error).isNull();
        getDevice().reboot();
    }

    private void awaitUserUnlocked(int userId) throws Exception {
        for (int i = 0; i < USER_UNLOCK_POLLS; ++i) {
            String userState = getDevice().executeShellCommand("am get-started-user-state "
                    + userId).trim();
            if ("RUNNING_UNLOCKED".equals(userState)) {
                return;
            }
            RunUtil.getDefault().sleep(USER_UNLOCK_POLL_INTERVAL_MS);
        }
        throw new AssertionError("Timed out waiting for user " + userId + " to unlock");
    }

    private static long getShimApexVersionCode(ITestDevice device) throws Exception  {
        Set<ApexInfo> activeApexes = device.getActiveApexes();
        for (ApexInfo apex : activeApexes) {
            if (SHIM_APEX_PACKAGE_NAME.equals(apex.name)) {
                return apex.versionCode;
            }
        }
        return -1;
    }
}
