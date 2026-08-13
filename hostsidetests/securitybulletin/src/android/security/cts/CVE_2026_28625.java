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
import static org.junit.Assume.assumeTrue;

import android.platform.test.annotations.AsbSecurityTest;
import com.android.sts.common.tradefed.testtype.RootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_28625 extends RootSecurityTestCase {
  private static final String TEST_PKG = "android.security.cts.cve_2026_28625";
  private static final String TEST_CLASS = TEST_PKG + ".DeviceTest";
  private static final String V1_APP = "CVE_2026_28625_V1.apk";
  private static final String V2_APP = "CVE_2026_28625_V2.apk";
  private static final String ADMIN_RECEIVER = TEST_PKG + "/.PocDeviceAdminReceiver";

  @Test
  @AsbSecurityTest(cveBugId = 412351027)
  public void testPocCVE_2026_28625() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);
    assumeTrue(
        "Test only applies to Automotive", device.hasFeature("android.hardware.type.automotive"));

    try {
      // Install V1 helper app
      installPackage(V1_APP);

      // Set the V1 app as an active admin (grants initial policies)
      int currentUser = device.getCurrentUser();
      String command = "dpm set-active-admin --user " + currentUser + " " + ADMIN_RECEIVER;
      device.executeShellCommand(command);

      // Install V2 helper app as an upgrade (contains more dangerous policies in XML)
      installPackage(V2_APP);

      // Run device tests to verify if the new policy is automatically granted
      runDeviceTests(TEST_PKG, TEST_CLASS, "testPoc");
    } finally {
      int currentUser = device.getCurrentUser();
      device.executeShellCommand(
          "dpm remove-active-admin --user " + currentUser + " " + ADMIN_RECEIVER);
      uninstallPackage(TEST_PKG);
    }
  }
}
