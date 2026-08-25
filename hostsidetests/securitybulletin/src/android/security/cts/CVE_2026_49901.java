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
public class CVE_2026_49901 extends RootSecurityTestCase {
  private static final String TEST_PKG = "android.security.cts.cve_2026_49901";
  private static final String TEST_CLASS = TEST_PKG + ".DeviceTest";
  private static final String TEST_APP = "CVE_2026_49901.apk";

  @Test
  @AsbSecurityTest(cveBugId = 513573810)
  public void testPocCVE_2026_49901() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);

    // Test is only applicable to Automotive OS devices running CarLauncher
    assumeTrue(
        "This test requires Automotive OS", device.hasFeature("android.hardware.type.automotive"));

    String carLauncherDump =
        device.executeShellCommand("pm list packages com.android.car.carlauncher");
    assumeTrue(
        "CarLauncher is not installed", carLauncherDump.contains("com.android.car.carlauncher"));

    try {
      installPackage(TEST_APP);

      // Force stop CarLauncher to clear its state and ensure it re-resolves the
      // map intent when it is automatically restarted by AMS or by the DeviceTest.
      device.executeShellCommand("am force-stop com.android.car.carlauncher");

      runDeviceTests(TEST_PKG, TEST_CLASS, "testPoc");
    } finally {
      uninstallPackage(TEST_PKG);
    }
  }
}
