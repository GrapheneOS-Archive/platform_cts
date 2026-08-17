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
import com.android.sts.common.util.TombstoneUtils;
import com.android.sts.common.util.TombstoneUtils.Config;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public class CVE_2026_58923 extends RootSecurityTestCase {

  @Test
  @AsbSecurityTest(cveBugId = 513579220)
  public void testPocCVE_2026_58923() throws Exception {
    ITestDevice device = getDevice();
    assumeNotNull("Device is null", device);

    // Find the vehicle HAL service using dumpsys -l
    String dumpsysList = device.executeShellCommand("dumpsys -l");
    List<String> vehicleServices = new ArrayList<>();
    if (dumpsysList != null) {
      for (String line : dumpsysList.split("\n")) {
        line = line.trim();
        if (line.contains("android.hardware.automotive.vehicle")) {
          vehicleServices.add(line);
        }
      }
    }

    // Also check lshal if needed for HIDL or debug interfaces
    String lshalList = device.executeShellCommand("lshal -iq");
    if (lshalList != null) {
      for (String line : lshalList.split("\n")) {
        line = line.trim();
        if (line.contains("android.hardware.automotive.vehicle")
            && !vehicleServices.contains(line)) {
          vehicleServices.add(line);
        }
      }
    }

    assumeTrue("No vehicle HAL services found on target device", !vehicleServices.isEmpty());

    // Construct the oversized JSON payload that triggers the heap out-of-bounds write
    // Property 299896064 corresponds to OBD2_LIVE_FRAME, which uses diagnostic arrays.
    // Providing arrays beyond the expected size (103 elements) will clobber the heap.
    StringBuilder int32Values = new StringBuilder();
    for (int i = 0; i < 1000; i++) {
      if (i > 0) {
        int32Values.append(",");
      }
      int32Values.append("1");
    }

    String jsonPayload =
        String.format(
            "'[{\"timestamp\": 1000000, \"areaId\": 0, \"prop\": 299896064, \"value\":"
                + " {\"int32Values\": [%s], \"floatValues\": [1.0]}}]'",
            int32Values.toString());

    // Configure TombstoneUtils to detect if the VHAL process crashes during attack
    Config crashConfig =
        new Config().setProcessPatterns(".*android\\.hardware\\.automotive\\.vehicle.*");

    // Execution block: The TombstoneUtils wrapper will automatically verify if a crash matching
    // the VHAL process occurred during the test block, and throw an assertion failure if so.
    try (AutoCloseable a = TombstoneUtils.withAssertNoSecurityCrashes(device, crashConfig)) {
      for (String service : vehicleServices) {
        String attackCmd =
            service.contains("::")
                ? "lshal debug " + service + " --genfakedata --startjson --content " + jsonPayload
                : "dumpsys " + service + " --genfakedata --startjson --content " + jsonPayload;

        device.executeShellCommand(attackCmd);
      }
    }
  }
}
