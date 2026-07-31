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

import static org.junit.Assume.assumeNoException;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class BUG_475542441 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 475542441)
    @Test
    public void testPocBUG_475542441() {
        try {
            // Install helper apps
            installPackage("BUG-475542441-attacker.apk");
            installPackage("BUG-475542441-redirector.apk");

            // Run DeviceTest in AttackerApp to trigger the exploit
            final String testPkg = "android.security.cts.bug_475542441.attacker";
            runDeviceTests(
                    new DeviceTestRunOptions(testPkg)
                            .setDisableHiddenApiCheck(/* disableHiddenApiCheck= */ true));
        } catch (Exception e) {
            assumeNoException(e);
        }
    }
}
