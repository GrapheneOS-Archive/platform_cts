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
public class CVE_2026_58916 extends RootSecurityTestCase {
  private static final String TEST_PKG = "android.security.cts.cve_2026_58916";
  private static final String TEST_CLASS = TEST_PKG + ".DeviceTest";
  private static final String TEST_APP = "CVE_2026_58916.apk";

  @Test
  @AsbSecurityTest(cveBugId = 513576716)
  public void testPocCVE_2026_58916() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);
    assumeTrue("Not an automotive device", device.hasFeature("android.hardware.type.automotive"));

    try {
      installPackage(TEST_APP);

      // 1. Run preliminary device test to find a passenger display ID and write it to settings.
      // This avoids complex parsing of dumpsys CarOccupantZoneManager on the host.
      runDeviceTests(TEST_PKG, TEST_CLASS, "testFindPassengerDisplay");

      String displayIdStr =
          device.executeShellCommand("settings get global sts_passenger_display").trim();
      assumeTrue(
          "No passenger display found via Settings",
          !displayIdStr.equals("null") && !displayIdStr.isEmpty());
      int displayId = Integer.parseInt(displayIdStr);

      // 2. Create passenger user
      int passengerUserId = device.createUser("sts_passenger");
      assumeTrue("Failed to create user", passengerUserId >= 10);

      try {
        // 3. Setup user with a password, install the app, and set the Active Admin
        device.executeShellCommand(
            "locksettings set-password --user " + passengerUserId + " 123456");
        device.executeShellCommand(
            "pm install-existing --user " + passengerUserId + " " + TEST_PKG);
        device.executeShellCommand(
            "dpm set-active-admin --user " + passengerUserId + " " + TEST_PKG + "/.AdminReceiver");

        // 4. Start the user on the specific passenger display and wait for keyguard initialization
        device.executeShellCommand("am start-user -w -d " + displayId + " " + passengerUserId);
        Thread.sleep(5000); // Wait for keyguard view to be inflated on the display

        // 5. Inject a wrong password multiple times
        device.executeShellCommand("input keyevent KEYCODE_WAKEUP");
        device.executeShellCommand("input -d " + displayId + " text wrongpassword");
        device.executeShellCommand("input -d " + displayId + " keyevent 66"); // ENTER
        Thread.sleep(1000);
        device.executeShellCommand("input -d " + displayId + " text wrongpassword");
        device.executeShellCommand("input -d " + displayId + " keyevent 66"); // ENTER

        Thread.sleep(2000); // Wait for the authentication attempt to process and record

        // 6. Run the device test AS the passenger user to verify if the failed attempts were logged
        // using 'am instrument --user' to ensure it runs under the passenger user's context.
        String instrumentOut =
            device.executeShellCommand(
                "am instrument --user "
                    + passengerUserId
                    + " -w -e class "
                    + TEST_CLASS
                    + "#testCheckFailedPasswordAttempts "
                    + TEST_PKG
                    + "/androidx.test.runner.AndroidJUnitRunner");

        assumeTrue(
            "Instrumentation failed to run or crashed: " + instrumentOut,
            instrumentOut.contains("OK (1 test)") || instrumentOut.contains("FAILURES!!!"));

        assertTrue(
            "Failed password attempt was not reported! Device is vulnerable to CVE-2026-58916.",
            instrumentOut.contains("OK (1 test)"));
      } finally {
        device.removeUser(passengerUserId);
      }
    } finally {
      device.executeShellCommand("settings delete global sts_passenger_display");
      uninstallPackage(TEST_PKG);
    }
  }
}
