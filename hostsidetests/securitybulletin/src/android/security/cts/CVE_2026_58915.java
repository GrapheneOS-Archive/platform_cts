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
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_58915 extends RootSecurityTestCase {
  private static final String TEST_PKG = "android.security.cts.cve_2026_58915";
  private static final String TEST_CLASS = TEST_PKG + ".DeviceTest";
  private static final String TEST_APP = "CVE_2026_58915.apk";

  @Test
  @AsbSecurityTest(cveBugId = 513575596)
  public void testPocCVE_2026_58915() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);
    assumeTrue(
        "This test requires Automotive OS", device.hasFeature("android.hardware.type.automotive"));

    int initialUser = device.getCurrentUser();
    int userId = -1;
    try {
      // Ensure initial user has no lock to trigger the vulnerability's global lock check flaw
      device.executeShellCommand("locksettings clear --old 1234 --user " + initialUser);
      device.executeShellCommand("input keyevent 82"); // Unlock screen if showing

      userId = device.createUser("CVE_2026_58915_User");
      assumeTrue("Could not create test user", userId != -1);

      device.startUser(userId, true);
      device.executeShellCommand("locksettings set-pin 1234 --user " + userId);

      installPackage(TEST_APP);

      // Switch to secondary user so it becomes active and the lockscreen is presented
      device.switchUser(userId);
      Thread.sleep(5000); // Wait for switch and keyguard to render

      DeviceTestRunOptions options =
          new DeviceTestRunOptions(TEST_PKG)
              .setTestClassName(TEST_CLASS)
              .setTestMethodName("testPoc")
              .setUserId(userId)
              .setTestTimeoutMs(60000L);
      runDeviceTests(options);

    } finally {
      if (userId != -1) {
        device.executeShellCommand("locksettings clear --old 1234 --user " + userId);
        device.switchUser(initialUser);
        device.removeUser(userId);
      }
      uninstallPackage(TEST_PKG);
    }
  }
}
