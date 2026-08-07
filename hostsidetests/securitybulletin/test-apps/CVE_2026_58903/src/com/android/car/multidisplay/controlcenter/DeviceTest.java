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

package com.android.car.multidisplay.controlcenter;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNotNull;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.UiScrollable;
import androidx.test.uiautomator.UiSelector;
import androidx.test.uiautomator.Until;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;
  private UiDevice mDevice;

  @Before
  public void setUp() {
    mContext = getInstrumentation().getTargetContext();
    mDevice = UiDevice.getInstance(getInstrumentation());
  }

  @Test
  public void testPoc() throws Exception {
    // Start CarLauncher AppGrid
    Intent intent = new Intent("com.android.car.carlauncher.ACTION_APP_GRID");
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

    try {
      mContext.startActivity(intent);
    } catch (Exception e) {
      // Fallback to default launcher if explicit action fails
      Intent homeIntent = new Intent(Intent.ACTION_MAIN);
      homeIntent.addCategory(Intent.CATEGORY_HOME);
      homeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      mContext.startActivity(homeIntent);
    }

    // Wait for the launcher UI to load and settle
    mDevice.waitForIdle(3000);

    // Look for our app in the grid
    UiObject2 appIcon = mDevice.wait(Until.findObject(By.text("CVE_2026_58903")), 5000);

    if (appIcon == null) {
      try {
        UiScrollable scrollable = new UiScrollable(new UiSelector().scrollable(true));
        scrollable.scrollTextIntoView("CVE_2026_58903");
        appIcon = mDevice.findObject(By.text("CVE_2026_58903"));
      } catch (Exception e) {
        // Ignored, check handled by assumeNotNull below
      }
    }

    assumeNotNull("Could not find CVE_2026_58903 app icon in Launcher", appIcon);

    ProtectedActivity.sStarted = false;

    // Wait to ensure the ControlCenterService has received MSG_REGISTER
    // and replied with MSG_SEND updating the CarLauncher AppGrid redirect intent.
    SystemClock.sleep(2000);

    // Click the app icon. In vulnerable versions, CarLauncher incorrectly parses the unsanitized
    // intent URI from our service payload and uses its elevated privileges to launch it.
    appIcon.click();

    // Wait and check if the unexported ProtectedActivity is launched
    boolean isProtectedStarted = ProtectedActivity.waitForStart(5000);

    assertFalse(
        "Vulnerability CVE-2026-58903 reproduced: Malicious unsanitized redirect intent was"
            + " successfully launched by CarLauncher!",
        isProtectedStarted);
  }
}
