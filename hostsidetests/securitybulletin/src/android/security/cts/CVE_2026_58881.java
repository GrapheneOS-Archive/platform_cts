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

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.platform.test.annotations.AsbSecurityTest;
import com.android.sts.common.tradefed.testtype.RootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_58881 extends RootSecurityTestCase {

  @Test
  @AsbSecurityTest(cveBugId = 513579602)
  public void testPocCVE_2026_58881() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);

    // Check if the automotive watchdog service exists
    String services = AdbUtils.runCommandLine("dumpsys -l", device);
    assumeTrue(
        "Device does not support android.automotive.watchdog.ICarWatchdog",
        services.contains("android.automotive.watchdog.ICarWatchdog"));

    try {
      // Stop any existing custom collection first to ensure a clean state
      AdbUtils.runCommandLine(
          "dumpsys android.automotive.watchdog.ICarWatchdog/default " + "--stop_perf", device);

      String cmd =
          "dumpsys android.automotive.watchdog.ICarWatchdog/default "
              + "--start_perf --filter_packages";
      String output = AdbUtils.runCommandLine(cmd, device);

      // If the device doesn't support the custom collection feature, it will reject the flags.
      assumeTrue(
          "Device does not support custom performance data collection",
          !output.contains("Invalid car watchdog dumpsys options"));

      // If the vulnerability is fixed, it will properly bounds-check the last argument
      // and return a BAD_VALUE error stating that a value must be provided for the flag.
      // If vulnerable, it skips the check, reads past bounds, and might crash or succeed.
      assertTrue(
          "Vulnerability bypass detected: out-of-bounds read occurred because "
              + "value requirement check was bypassed for '--filter_packages' flag. "
              + "Output was: "
              + output,
          output.contains("Must provide value for '--filter_packages' flag"));
    } finally {
      // Stop custom collection in case the vulnerability was triggered and collection started.
      AdbUtils.runCommandLine(
          "dumpsys android.automotive.watchdog.ICarWatchdog/default " + "--stop_perf", device);
    }
  }
}
