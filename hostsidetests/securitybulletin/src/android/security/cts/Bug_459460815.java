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

import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import com.google.common.base.Ascii;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class Bug_459460815 extends NonRootSecurityTestCase {

    private static final String FEATURE_DEVICE_ADMIN = "android.software.device_admin";

    @AsbSecurityTest(cveBugId = 459460815)
    @Test
    public void testDeviceAdminOnExternalStorage() {
        ITestDevice device = null;
        final String helperPkg = "android.security.cts.bug_459460815_helper";
        final String helperReceiver = helperPkg + ".PocAdminReceiver";
        final String testPkg = "android.security.cts.bug_459460815_test";

        try {
            device = getDevice();
            // Check if device supports feature device admin
            assumeTrue(
                    "Device does not support device admin",
                    device.hasFeature(FEATURE_DEVICE_ADMIN));
            assumeFalse(
                    "Device is running Headless System User Mode (HSUM)",
                    device.isHeadlessSystemUserMode());

            // Install helper app
            installPackage("Bug_459460815_Helper.apk", "-t");

            // Install test app
            installPackage("Bug_459460815_Test.apk");

            final int userId = device.getCurrentUser();
            final String componentName = helperPkg + "/" + helperReceiver;

            // Set the helper app as Device Owner or Active Device Admin
            boolean adminSet = device.setDeviceOwner(componentName, userId);
            if (!adminSet) {
                final String res =
                        device.executeShellCommand(
                                "dpm set-active-admin --user " + userId + " " + componentName);
                adminSet = res != null && Ascii.toLowerCase(res).contains("success");
            }
            assume().withMessage("Unable to set device admin or owner").that(adminSet).isTrue();

            try {
                // Run DeviceTest
                runDeviceTests(new DeviceTestRunOptions(testPkg));
            } finally {
                // Remove helper app as device owner
                device.removeAdmin(componentName, userId);
            }
        } catch (Exception e) {
            assumeNoException(e);
        }
    }
}
