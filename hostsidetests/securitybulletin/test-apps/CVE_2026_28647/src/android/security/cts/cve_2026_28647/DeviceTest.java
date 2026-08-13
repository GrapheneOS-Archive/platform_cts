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

package android.security.cts.cve_2026_28647;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject;
import androidx.test.uiautomator.UiScrollable;
import androidx.test.uiautomator.UiSelector;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private static final String HELPER_APP_NAME = "CVE_2026_28647 Helper App";
  private Context mContext;
  private UiDevice mDevice;

  @Before
  public void setUp() {
    mContext = getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);
    assumeTrue(
        "Test only applies to automotive devices",
        mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
    mDevice = UiDevice.getInstance(getInstrumentation());
    assumeNotNull("UiDevice is null", mDevice);
  }

  @Test
  public void testPoc() throws Exception {
    try {
      mDevice.wakeUp();
      mDevice.pressMenu();
    } catch (Exception e) {
      // Ignore wake up errors
    }

    // Start CarSettings security settings where the device admin list is located
    Intent intent = new Intent("android.settings.SECURITY_SETTINGS");
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    mContext.startActivity(intent);

    // Wait for the Settings app to load
    mDevice.waitForIdle(3000);

    // Search for "Vehicle admin apps" or "admin apps" generally (string changes across versions)
    UiSelector adminMenuSelector = new UiSelector().textContains("admin apps");
    UiObject adminMenu = mDevice.findObject(adminMenuSelector);

    if (!adminMenu.exists()) {
      UiScrollable scrollable = new UiScrollable(new UiSelector().scrollable(true));
      try {
        scrollable.scrollIntoView(adminMenuSelector);
      } catch (Exception e) {
        // Ignore scroll errors, proceed to verify existence
      }
    }

    assumeTrue("Could not find Device Admin menu item in CarSettings", adminMenu.exists());
    adminMenu.clickAndWaitForNewWindow();

    mDevice.waitForIdle(3000);

    // Search for our Helper App in the activated apps list
    UiSelector helperAppSelector = new UiSelector().textContains(HELPER_APP_NAME);
    UiObject helperAppItem = mDevice.findObject(helperAppSelector);

    boolean found = helperAppItem.exists();
    if (!found) {
      UiScrollable adminList = new UiScrollable(new UiSelector().scrollable(true));
      try {
        found = adminList.scrollIntoView(helperAppSelector);
      } catch (Exception e) {
        // App not found via scrolling
      }
    }

    // The vulnerability causes non-internal active device admin apps to be completely hidden
    // from the CarSettings UI. Verify that it is properly displayed.
    assertTrue(
        "Active device admin should be visible in CarSettings, but was hidden! "
            + "This indicates the vulnerability (CVE-2026-28647) is still present.",
        found);
  }
}
