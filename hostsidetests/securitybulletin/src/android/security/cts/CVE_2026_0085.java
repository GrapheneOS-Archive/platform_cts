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
public class CVE_2026_0085 extends NonRootSecurityTestCase {

    @Test
    @AsbSecurityTest(cveBugId = 414389102)
    public void testPocCVE_2026_0085() {
        try {
            // Install the application and run 'DeviceTest'.
            installPackageAsUser(
                    "CVE-2026-0085.apk" /* apkFileName */,
                    false /* grantPermission */,
                    getDevice().getCurrentUser() /* primaryUserId */);
            runDeviceTests(new DeviceTestRunOptions("android.security.cts.CVE_2026_0085"));
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }
}
