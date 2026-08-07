/*
 * Copyright (C) 2024 The Android Open Source Project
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

import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.platform.test.annotations.AsbSecurityTest;
import com.android.sts.common.tradefed.testtype.RootSecurityTestCase;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_58917 extends RootSecurityTestCase {

  @Test
  @AsbSecurityTest(cveBugId = 513576093)
  public void testPocCVE_2026_58917() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);
    assumeTrue(
        "This test requires Automotive", device.hasFeature("android.hardware.type.automotive"));

    int userId = -1;
    try {
      // 1. Find a non-default display ID to target with input events (passenger display)
      String dumpsysDisplay = device.executeShellCommand("dumpsys display");
      Matcher displayMatcher = Pattern.compile("Display Id=(\\d+)").matcher(dumpsysDisplay);
      int passengerDisplayId = -1;
      while (displayMatcher.find()) {
        int displayId = Integer.parseInt(displayMatcher.group(1));
        if (displayId != 0) {
          passengerDisplayId = displayId;
          break;
        }
      }
      assumeTrue("No passenger displays found to test", passengerDisplayId != -1);

      // 2. Create a secure passenger user
      String createUserOutput = device.executeShellCommand("pm create-user CVE_2026_58917_User");
      Matcher m = Pattern.compile("id (\\d+)").matcher(createUserOutput);
      assumeTrue("Failed to create user", m.find());
      userId = Integer.parseInt(m.group(1));

      // Set a PIN to secure the user and trigger keyguard flows
      device.executeShellCommand("cmd lock_settings set-pin 1234 --user " + userId);

      // 3. Start user and monitor for the PassengerKeyguardLoadingDialog
      device.startUser(userId);

      // Launch a DE-aware application (Settings) so an underlying app is exposed if bypassed
      device.executeShellCommand("am start --user " + userId + " -a android.settings.SETTINGS");

      boolean dialogSeen = false;
      boolean bypassDetected = false;
      long startTime = System.currentTimeMillis();

      while (System.currentTimeMillis() - startTime < 15000) { // 15 seconds max polling
        String windows = device.executeShellCommand("dumpsys window windows");
        boolean hasDialog =
            windows.contains("PassengerKeyguardLoadingDialog")
                || windows.contains("LoadingPresentation");

        if (hasDialog) {
          dialogSeen = true;
          // The vulnerability allows dismissing the cancelable dialog via KEYCODE_BACK /
          // KEYCODE_ESCAPE
          device.executeShellCommand("input -d " + passengerDisplayId + " keyevent KEYCODE_BACK");
          device.executeShellCommand("input -d " + passengerDisplayId + " keyevent KEYCODE_ESCAPE");
        }

        // 4. If the dialog was successfully dismissed before the real layer-17 Keyguard is attached
        if (dialogSeen && !hasDialog) {
          boolean keyguardVisible =
              windows.contains("Keyguard")
                  && (windows.contains("mHasSurface=true") || windows.contains("isShowing=true"));

          if (!keyguardVisible) {
            // Check if an underlying passenger application gained focus, confirming the bypass
            String focus = device.executeShellCommand("dumpsys window | grep -i mCurrentFocus");
            if (!focus.contains("Keyguard")
                && !focus.contains("PassengerKeyguard")
                && !focus.contains("null")
                && focus.contains("u" + userId)) {
              bypassDetected = true;
              break;
            }
          }
        }
        Thread.sleep(500);
      }

      assertFalse(
          "Lockscreen bypass detected: PassengerKeyguardLoadingDialog was dismissed via"
              + " KEYCODE_BACK",
          bypassDetected);

    } finally {
      if (userId != -1) {
        device.executeShellCommand("pm remove-user " + userId);
      }
    }
  }
}
