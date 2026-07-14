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

package android.security.cts;

import static com.google.common.truth.TruthJUnit.assume;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.UserUtils.SecondaryUser;
import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2025_48628 extends NonRootSecurityTestCase {
    @Test
    @AsbSecurityTest(cveBugId = 376462130)
    public void testPocCVE_2025_48628() {
        try {
            final ITestDevice device = getDevice();
            final int primaryUserId = device.getCurrentUser();

            // Install 'test' application in primary user.
            installPackageAsUser(
                    "CVE-2025-48628-test.apk", false /* grantPermission */, primaryUserId);

            // Create a 'secondary' user.
            final SecondaryUser secondaryUser =
                    new SecondaryUser(device)
                            .name("cve_2025_48628_secondaryUser")
                            .doSkipSetupWizard();

            try (AutoCloseable withsecondaryUser = secondaryUser.withUser()) {
                final int secondaryUserId = secondaryUser.getTestUserId();

                // Install 'test' application in secondary user as well to prevent cross-user
                // LoadedApk crashes.
                installPackageAsUser(
                        "CVE-2025-48628-test.apk", false /* grantPermission */, secondaryUserId);

                // Install 'helper' application in secondary user.
                installPackageAsUser(
                        "CVE-2025-48628-helper.apk", false /* grantPermission */, secondaryUserId);

                // Run DeviceTest and pass 'secondaryUserId' as an instrumentation argument.
                runDeviceTests(
                        new DeviceTestRunOptions("android.security.cts.CVE_2025_48628_test")
                                .addInstrumentationArg(
                                        "secondaryUserId", String.valueOf(secondaryUserId)));
            }
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }
}
