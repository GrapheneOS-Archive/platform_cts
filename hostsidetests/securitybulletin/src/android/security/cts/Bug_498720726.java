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

import android.platform.test.annotations.AsbSecurityTest;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.sts.common.tradefed.testtype.RootSecurityTestCase;
import com.android.sts.common.util.TombstoneUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.regex.Pattern;

@RunWith(DeviceJUnit4ClassRunner.class)
public class Bug_498720726 extends RootSecurityTestCase {
    private static final String TEST_PKG = "android.security.cts.bug_498720726.poc";
    private static final String TEST_APK = "BUG-498720726-POC.apk";

    @Before
    public void setUp() throws Exception {
        getDevice().uninstallPackage(TEST_PKG);
        installPackage(TEST_APK);
    }

    @After
    public void tearDown() throws Exception {
        getDevice().uninstallPackage(TEST_PKG);
    }

    @Test
    @AsbSecurityTest(cveBugId = 498720726)
    public void testPocBug_498720726() throws Exception {
        ITestDevice device = getDevice();

        // Check for system_server crashes. The vulnerability is expected to cause a native crash.
        TombstoneUtils.Config crashConfig = new TombstoneUtils.Config()
                .setProcessPatterns(Pattern.compile("system_server"));

        try (AutoCloseable a = TombstoneUtils.withAssertNoSecurityCrashes(device, crashConfig)) {
            // Run the device-side test. If it crashes system_server, the device will likely
            // disconnect or TombstoneUtils will catch the crash. If it passes without crashing,
            // TradeFed will return normally.
            runDeviceTests(TEST_PKG, TEST_PKG + ".DeviceTest", "testbug_498720726_poc");
        }
    }
}
