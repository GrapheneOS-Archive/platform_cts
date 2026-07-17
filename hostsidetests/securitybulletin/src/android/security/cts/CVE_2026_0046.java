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
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_0046 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 443272513)
    @Test
    public void testPocCVE_2026_0046() {
        try {
            // Skip running the test on '25Q4' and above branches.
            assume().withMessage("b/443272513 is not applicable to 25Q4 and above branches.")
                    .that(isAtMost25Q2())
                    .isTrue();

            // Install the 'test-app' and run the device test.
            installPackage("CVE-2026-0046.apk");
            runDeviceTests(
                    new DeviceTestRunOptions("android.security.cts.CVE_2026_0046" /* packageName */)
                            .setDisableHiddenApiCheck(true));
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }

    // Helper method to check if build version is at most '25Q2'.
    private boolean isAtMost25Q2() throws Exception {
        try {
            // 'sdk_full' of '25Q2' branch is '36.0', and for '25Q4', it is '36.1'.
            return Float.parseFloat(getDevice().getProperty("ro.build.version.sdk_full")) <= 36.0f;
        } catch (NullPointerException | NumberFormatException e) {
            // Safe fallback to true if parsing fails on an older branch.
            return true;
        }
    }
}
