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

import static com.android.sts.common.CommandUtil.runAndCheck;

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
public class CVE_2026_0087 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 483142784)
    @Test
    public void testPocCVE_2026_0087() {
        try {
            // Install the packages.
            installPackage("CVE-2026-0087-test.apk");
            installPackage("CVE-2026-0087-helper.apk");

            // Run the test by setting required wildcard domain as verified.
            final String packageName = "android.security.cts.CVE_2026_0087_test";
            try (AutoCloseable setAppLink = withVerifiedAppLink(packageName)) {
                runDeviceTests(new DeviceTestRunOptions(packageName));
            }
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }

    // Helper method to manually verify the required domain and reset once done.
    private AutoCloseable withVerifiedAppLink(String packageName)
            throws DeviceNotAvailableException {
        // Force verify the given domain.
        final String wildcardDomain = "*.2026_0087.com";
        final ITestDevice device = getDevice();
        runAndCheck(device, setAppLinksCmd(packageName, "STATE_SUCCESS", wildcardDomain));

        // Reset app link for the package.
        return () -> {
            runAndCheck(device, setAppLinksCmd(packageName, "STATE_NO_RESPONSE", wildcardDomain));
        };
    }

    // Helper method which returns the 'set-app-links' command by formatting with required
    // arguments.
    private String setAppLinksCmd(String packageName, String state, String domain) {
        return String.format("pm set-app-links --package %s %s %s", packageName, state, domain);
    }
}
