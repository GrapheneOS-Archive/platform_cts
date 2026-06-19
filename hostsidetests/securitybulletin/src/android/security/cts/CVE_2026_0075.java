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

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_0075 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 465133716)
    @Test
    public void testPocCVE_2026_0075() {
        try {
            // Install required APKs.
            installPackage("CVE-2026-0075-helper.apk" /* apkFileName */);
            installPackage("CVE-2026-0075-test.apk" /* apkFileName */);

            // Grant permissions to the 'test-app'.
            final String deviceTestPackage = "android.security.cts.CVE_2026_0075_test";
            try (AutoCloseable withPermissions = withPermissions(deviceTestPackage)) {
                // Start the 'test-app'.
                runDeviceTests(new DeviceTestRunOptions(deviceTestPackage));
            }
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }

    // Helper method to grant 'READ' and 'WRITE' contacts permissions and return an AutoCloseable.
    private AutoCloseable withPermissions(String deviceTestPackage)
            throws DeviceNotAvailableException {
        // Grant the permissions.
        final ITestDevice device = getDevice();
        device.executeShellCommand(
                "pm grant " + deviceTestPackage + " android.permission.READ_CONTACTS");
        device.executeShellCommand(
                "pm grant " + deviceTestPackage + " android.permission.WRITE_CONTACTS");

        // Revoke the permissions.
        return () -> {
            device.executeShellCommand(
                    "pm revoke " + deviceTestPackage + " android.permission.READ_CONTACTS");
            device.executeShellCommand(
                    "pm revoke " + deviceTestPackage + " android.permission.WRITE_CONTACTS");
        };
    }
}
