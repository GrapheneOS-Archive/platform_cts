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

import static org.junit.Assume.assumeNotNull;

import android.platform.test.annotations.AsbSecurityTest;
import com.android.sts.common.tradefed.testtype.RootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_58895 extends RootSecurityTestCase {
  private static final String TEST_PKG = "android.security.cts.cve_2026_58895";
  private static final String TEST_CLASS = TEST_PKG + ".DeviceTest";
  private static final String TEST_APP = "CVE_2026_58895.apk";

  @Test
  @AsbSecurityTest(cveBugId = 513578954)
  public void testPocCVE_2026_58895() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);

    // Disable hidden API policy to allow reflection on internal car-lib classes inside the test app
    String hiddenApiPolicy =
        device.executeShellCommand("settings get global hidden_api_policy").trim();
    try {
      device.executeShellCommand("settings put global hidden_api_policy 1");
      installPackage(TEST_APP);
      runDeviceTests(TEST_PKG, TEST_CLASS, "testPoc");
    } finally {
      uninstallPackage(TEST_PKG);
      if ("null".equals(hiddenApiPolicy) || hiddenApiPolicy.isEmpty()) {
        device.executeShellCommand("settings delete global hidden_api_policy");
      } else {
        device.executeShellCommand("settings put global hidden_api_policy " + hiddenApiPolicy);
      }
    }
  }
}
