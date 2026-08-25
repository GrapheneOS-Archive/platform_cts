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

package android.security.cts.cve_2026_28648;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import androidx.test.runner.AndroidJUnit4;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;

  @Before
  public void setUp() {
    mContext = getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);
    assumeTrue(
        "Device is not an automotive device",
        mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
  }

  @Test
  public void testPoc() {
    PackageManager pm = mContext.getPackageManager();
    try {
      PackageInfo info =
          pm.getPackageInfo("com.android.car.settings", PackageManager.GET_ACTIVITIES);
      boolean foundVulnerableActivity = false;

      if (info.activities != null) {
        for (ActivityInfo activityInfo : info.activities) {
          if (activityInfo.name != null
              && (activityInfo.name.contains("InstrumentationActivityInvoker$BootstrapActivity")
                  || activityInfo.name.contains("InstrumentationActivityInvoker$EmptyActivity")
                  || activityInfo.name.contains(
                      "InstrumentationActivityInvoker$EmptyFloatingActivity"))) {

            // In vulnerable versions, these testing activities are inadvertently
            // included and exported, allowing task hijacking. If they are present
            // and exported, the device is vulnerable.
            if (activityInfo.exported) {
              foundVulnerableActivity = true;
              break;
            }
          }
        }
      }

      assertFalse(
          "Vulnerable testing activity is still present and exported in CarSettings",
          foundVulnerableActivity);
    } catch (PackageManager.NameNotFoundException e) {
      // If com.android.car.settings is not installed, the vulnerability is inherently not present.
    }
  }
}
