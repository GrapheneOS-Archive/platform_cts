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

import static com.android.sts.common.SystemUtil.withSetting;

import static com.google.common.truth.TruthJUnit.assume;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.SystemUtil.Namespace;
import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_28580 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 481967442)
    @Test
    public void testPocCVE_2026_28580() {
        try {
            // Install the test app.
            final ITestDevice device = getDevice();
            final int userId = device.getCurrentUser();
            installPackageAsUser(device, "CVE-2026-28580.apk", false, userId);

            // Enable hidden API policy to ensure all PoC calls are allowed.
            try (AutoCloseable setting =
                    withSetting(device, Namespace.GLOBAL, "hidden_api_policy", "1")) {

                // Run the device-side logic.
                runDeviceTests(new DeviceTestRunOptions("android.security.cts.CVE_2026_28580"));
            }
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }
}
