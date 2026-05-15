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

package android.security.cts;

import static com.google.common.truth.TruthJUnit.assume;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;
import com.android.tradefed.util.CommandResult;
import com.android.tradefed.util.CommandStatus;

import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeTrue;

import com.android.compatibility.common.tradefed.build.CompatibilityBuildHelper;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2025_22442 extends NonRootSecurityTestCase {
    static final String TEST_PKG = "android.security.cts.CVE_2025_22442_test";
    static final String TEST_APK = "CVE-2025-22442.apk";
    static final String TEST_ADMIN = TEST_PKG + ".PocDeviceAdminReceiver";
    static final String FEATURE_DEVICE_ADMIN = "android.software.device_admin";

    private ITestDevice mDevice;
    private String mOutput;
    private boolean mIsInstallSuccess = false;
    private volatile boolean mDeviceTestFinished = false;

    @AsbSecurityTest(cveBugId = 382064697)
    @Test
    public void testPocCVE_2025_22442() throws Exception {
        mDevice = getDevice();
        assumeTrue("Device does not support admin", mDevice.hasFeature(FEATURE_DEVICE_ADMIN));

        String adminComponent = TEST_PKG + "/" + TEST_ADMIN;
        int nextUserId = getNextAvailableUserId();

        try {
            installPackage(TEST_APK);
            mDevice.executeShellCommand("dpm set-active-admin " + adminComponent);

            CompatibilityBuildHelper buildHelper = new CompatibilityBuildHelper(getBuild());
            File apkFile = buildHelper.getTestFile("CVE-2025-22442_dummy.apk");

            Thread spamThread = new Thread(() -> spamInstallPackage(nextUserId, apkFile));
            spamThread.start();

            runDeviceTests(
                    new DeviceTestRunOptions(TEST_PKG)
                            .setTestClassName(TEST_PKG + ".DeviceTest")
                            .setTestMethodName("createAndProvisionManagedProfile"));
            mDeviceTestFinished = true;

            spamThread.join();
            assertFalse("Package installation succeeded.\nOutput: " + mOutput, mIsInstallSuccess);
        } catch (Exception e) {
            assume().that(e).isNull();
        } finally {
            if (nextUserId != -1) {
                mDevice.executeShellCommand("pm remove-user " + nextUserId);
            }
            mDevice.executeShellCommand("dpm remove-active-admin " + adminComponent);
        }
    }

    private void spamInstallPackage(int userId, File apkFile) {
        try {
            String remotePath = "/data/local/tmp/CVE-2025-22442_dummy.apk";
            mDevice.pushFile(apkFile, remotePath);

            // Spam install the package for 2 minutes or until the device test is finished.
            long endTime = System.currentTimeMillis() + 120_000;
            while (System.currentTimeMillis() < endTime && !mDeviceTestFinished) {
                CommandResult result =
                        mDevice.executeShellV2Command(
                                "pm install --user " + userId + " " + remotePath);

                CommandStatus status = result.getStatus();
                String stdout = result.getStdout();
                if (status == CommandStatus.SUCCESS) {
                    mOutput = stdout;
                    mIsInstallSuccess = true;
                    break;
                }
                mOutput = result.getStderr();
            }
            mDevice.executeShellCommand("rm " + remotePath);
        } catch (Exception e) {
            // Ignore exceptions during spamming
        }
    }

    /**
     * Determines the next available user ID that can be used for a new user or profile.
     *
     * <p>To avoid ID conflicts and reuse issues, this method checks both currently active users
     * (via {@code pm list users}) and recently removed users (via {@code dumpsys user}). {@code
     * UserManagerService} retains recently removed IDs for a period to prevent data leakage or
     * state confusion, so those IDs cannot be immediately reused.
     *
     * @return an integer representing the next available user ID.
     */
    private int getNextAvailableUserId() throws Exception {
        java.util.List<Integer> existingUsers = new java.util.ArrayList<>();
        String pmListOutput = mDevice.executeShellCommand("pm list users");
        for (String line : pmListOutput.split("\\n")) {
            if (line.contains("UserInfo{")) {
                try {
                    String idStr = line.substring(line.indexOf("{") + 1, line.indexOf(":"));
                    existingUsers.add(Integer.parseInt(idStr));
                } catch (Exception e) {
                    // Ignore parsing errors for individual lines
                }
            }
        }

        java.util.List<Integer> recentlyRemovedIds = new java.util.ArrayList<>();
        String dumpsysOutput = mDevice.executeShellCommand("dumpsys user");
        for (String line : dumpsysOutput.split("\\n")) {
            if (line.trim().startsWith("Recently removed userIds:")) {
                try {
                    String idsStr = line.substring(line.indexOf("[") + 1, line.indexOf("]"));
                    for (String idStr : idsStr.split(",")) {
                        if (!idStr.trim().isEmpty()) {
                            recentlyRemovedIds.add(Integer.parseInt(idStr.trim()));
                        }
                    }
                } catch (Exception e) {
                    // Ignore parsing errors
                }
            }
        }

        for (int i = 10; i < 1000; i++) {
            if (!existingUsers.contains(i) && !recentlyRemovedIds.contains(i)) {
                return i;
            }
        }
        return 10;
    }
}
