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
public class CVE_2026_58930 extends RootSecurityTestCase {
  private static final String TEST_PKG = "android.security.cts.cve_2026_58930";
  private static final String TEST_CLASS = TEST_PKG + ".DeviceTest";
  private static final String TEST_APP = "CVE_2026_58930.apk";

  @Test
  @AsbSecurityTest(cveBugId = 513574729)
  public void testPocCVE_2026_58930() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);

    // If the real CarLauncher is installed and defines this provider,
    // we cannot squat on it. The test should gracefully skip.
    String providers = device.executeShellCommand("dumpsys package providers");
    assumeTrue(
        "Conflicting provider exists on device, cannot squat",
        !providers.contains("com.android.car.carlauncher.calmmode"));

    try {
      installPackage(TEST_APP);

      // Restart SystemUI to force it to re-evaluate and bind to providers
      device.executeShellCommand("killall com.android.systemui");
      device.executeShellCommand("killall com.android.car.systemui");

      // Wait for SystemUI to restart and become available
      long deadline = System.currentTimeMillis() + 10000;
      boolean restarted = false;
      while (System.currentTimeMillis() < deadline) {
        String pids =
            device.executeShellCommand("pidof com.android.systemui com.android.car.systemui");
        if (pids != null && !pids.trim().isEmpty()) {
          restarted = true;
          break;
        }
      }
      assumeTrue("SystemUI failed to restart within timeout", restarted);

      runDeviceTests(TEST_PKG, TEST_CLASS, "testPoc");
    } finally {
      uninstallPackage(TEST_PKG);
    }
  }
}
