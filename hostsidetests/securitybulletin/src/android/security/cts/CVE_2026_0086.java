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
import static com.android.sts.common.DumpsysUtils.getRawDumpsys;
import static com.android.sts.common.DumpsysUtils.isActivityVisible;
import static com.android.sts.common.SystemUtil.poll;

import static com.google.common.truth.Truth.assertWithMessage;
import static com.google.common.truth.TruthJUnit.assume;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_0086 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 476417007)
    @Test
    public void testPocCVE_2026_0086() throws Exception {
        try {
            // Use try-with-resources to handle supervision cleanup
            final ITestDevice device = getDevice();
            try (AutoCloseable supervision = withSupervision(device)) {
                // Confirm if supervision is enabled.
                assume().withMessage("Failed to enable supervision for test")
                        .that(getRawDumpsys(device, "supervision"))
                        .contains("supervisionEnabled: true");

                // Install PoC app.
                installPackage("CVE-2026-0086.apk");

                // Launch 'PocActivity' and check if 'pocActivity' is visible.
                final String pocActivity = "android.security.cts.CVE_2026_0086/.PocActivity";
                runAndCheck(device, "am start -n " + pocActivity);
                assume().withMessage("Unable to launch PocActivity")
                        .that(
                                poll(
                                        () -> {
                                            try {
                                                return isActivityVisible(device, pocActivity);
                                            } catch (Exception throwBack) {
                                                throw new IllegalStateException(throwBack);
                                            }
                                        }))
                        .isTrue();

                // Confirm supervision was NOT disabled (Security check)
                // Without fix, 'getCallingPackage()' returns null, which can match a null system
                // supervision package, bypassing the permission check and allowing unauthorized
                // apps to trigger 'deleteSupervisionData'.
                // With fix, a mandatory null check is performed on the calling package, ensuring
                // that unauthorized callers cannot bypass the security validation, thus keeping
                // supervision enabled.
                assertWithMessage("Device is vulnerable to CVE-2026-0086! Supervision disabled.")
                        .that(getRawDumpsys(device, "supervision"))
                        .contains("supervisionEnabled: true");
            }
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }

    /** Enables supervision for the test and returns an AutoCloseable to disable it. */
    private AutoCloseable withSupervision(final ITestDevice device) throws Exception {
        // Enable supervision on the device (User 0).
        runAndCheck(device, "cmd supervision enable 0");

        // Return a lambda that disables supervision on close()
        return () -> runAndCheck(device, "cmd supervision disable 0");
    }
}
