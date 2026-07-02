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
public class BUG_466089378 extends NonRootSecurityTestCase {

    @AsbSecurityTest(cveBugId = 466089378)
    @Test
    public void testPocBUG_466089378() {
        try {
            // Install the 'test-app', 'helper-app' and grant all permissions.
            installPackage("BUG-466089378-helper.apk", /* grantPermission= */ "-g");
            installPackage("BUG-466089378-test.apk");

            // Run the 'DeviceTest'.
            runDeviceTests(new DeviceTestRunOptions("android.security.cts.BUG_466089378_test"));
        } catch (Exception e) {
            assume().that(e).isNull();
        }
    }
}
