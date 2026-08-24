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
public class CVE_2026_58904 extends RootSecurityTestCase {
  private static final String TEST_PKG = "android.security.cts.CVE_2026_58904";
  private static final String TEST_CLASS = TEST_PKG + ".DeviceTest";
  private static final String TEST_APP = "CVE_2026_58904.apk";

  @Test
  @AsbSecurityTest(cveBugId = 513576296)
  public void testPocCVE_2026_58904() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);

    // The vulnerability is specific to Android Automotive OS Multi-User Multi-Display (MUMD)
    // environments where visible background users are supported.
    assumeTrue(
        "Device does not support visible background users",
        device.getBooleanProperty("ro.fw.mu.bg_visible", false));

    int testUserId = device.createUser("Passenger");
    try {
      // Start the passenger user in the background.
      // In MUMD environments, this user can become a visible background user.
      device.executeShellCommand("am start-user -w " + testUserId);

      installPackage(TEST_APP);

      // Run device tests specifically as the background passenger user.
      // This ensures that the notification is posted by the passenger, and we can check
      // if the confused deputy vulnerability allows VoiceInteractionService to read it.
      runDeviceTests(device, TEST_PKG, TEST_CLASS, "testPoc", testUserId, 60000L);
    } finally {
      device.removeUser(testUserId);
      uninstallPackage(TEST_PKG);
    }
  }
}
