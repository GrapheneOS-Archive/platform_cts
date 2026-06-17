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

import static org.junit.Assume.assumeTrue;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class Bug_513571538 extends NonRootSecurityTestCase {

    private static final String HELPER_PKG = "android.security.cts.bug_513571538_helper";
    private static final String HELPER_CLASS = HELPER_PKG + ".DeviceTest";
    private static final String HELPER_APK = "BUG_513571538_Helper.apk";

    @Test
    @AsbSecurityTest(cveBugId = 513571538)
    public void testPocBug_513571538() throws Exception {
        assumeTrue(
                "Not an automotive device",
                getDevice().hasFeature("android.hardware.type.automotive"));

        try {
            installPackage(HELPER_APK);
            runDeviceTests(HELPER_PKG, HELPER_CLASS, "testExploit");
        } finally {
            getDevice().uninstallPackage(HELPER_PKG);
        }
    }
}
