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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNoException;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.compatibility.common.tradefed.build.CompatibilityBuildHelper;
import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.sts.common.tradefed.testtype.SecurityTestCase;
import java.io.File;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.util.RunUtil;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class Bug_477024345 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 477024345)
    @Test
    public void testPocBug_477024345() {
        try {
            ITestDevice device = getDevice();

            // Ensure clean state by uninstalling first to reproduce failure to resolve
            device.uninstallPackage("android.security.cts.bug_477024345.attacker");
            device.uninstallPackage("android.security.cts.bug_477024345.forwarder");
            device.uninstallPackage("android.security.cts.bug_477024345.victim");
            waitForUninstall(device, "android.security.cts.bug_477024345.attacker");
            waitForUninstall(device, "android.security.cts.bug_477024345.forwarder");
            waitForUninstall(device, "android.security.cts.bug_477024345.victim");

            // Install the apps manually to avoid --force-queryable flag added by installPackage
            String[] apks = {"Bug_477024345_victim.apk", "Bug_477024345_forwarder.apk", "Bug_477024345_attacker.apk"};
            CompatibilityBuildHelper buildHelper = new CompatibilityBuildHelper(getBuild());
            for (String apk : apks) {
                String remotePath = "/data/local/tmp/" + apk;
                File apkFile = buildHelper.getTestFile(apk);
                device.pushFile(apkFile, remotePath);
                device.executeShellCommand("pm install " + remotePath);
            }

            // Clear logcat immediately before test
            device.executeShellCommand("logcat -c");

            // Launch App A to foreground to bypass BAL restrictions
            device.executeShellCommand("am start -n android.security.cts.bug_477024345.attacker/.IndexActivity");
            waitForActivity(device, "android.security.cts.bug_477024345.attacker/.IndexActivity");

            // Trigger App A to send broadcast to App B (explicit to component to wake up app)
            device.executeShellCommand("am broadcast -a android.security.cts.bug_477024345.action.TRIGGER_BROADCAST -n android.security.cts.bug_477024345.attacker/.TriggerReceiver");

            // Poll logs for blocked signal
            boolean isBlocked = false;
            for (int i = 0; i < 50; i++) {
                String logs = device.executeShellCommand("logcat -d Bug_477024345_Attacker:D *:S");
                if (logs.contains("EXPLOIT_SIGNAL: Blocked by FileNotFoundException")) {
                    isBlocked = true;
                    break;
                }
                if (logs.contains("Vulnerability confirmed: read protected data")) {
                    isBlocked = false;
                    break;
                }
                RunUtil.getDefault().sleep(200);
            }

            assertTrue("Vulnerability not blocked: Expected FileNotFoundException signal",
                    isBlocked);

        } catch (Exception e) {
            assumeNoException(e);
        }
    }

    private void waitForUninstall(ITestDevice device, String packageName) throws Exception {
        for (int i = 0; i < 10; i++) {
            String output = device.executeShellCommand("pm list packages " + packageName);
            if (output == null || !output.contains("package:" + packageName)) {
                return;
            }
            RunUtil.getDefault().sleep(200);
        }
    }

    private void waitForActivity(ITestDevice device, String activityName) throws Exception {
        for (int i = 0; i < 10; i++) {
            String currentActivity = device.executeShellCommand(
                    "dumpsys activity activities | grep mResumedActivity").trim();
            if (currentActivity.contains(activityName)) {
                return;
            }
            RunUtil.getDefault().sleep(200);
        }
    }
}
