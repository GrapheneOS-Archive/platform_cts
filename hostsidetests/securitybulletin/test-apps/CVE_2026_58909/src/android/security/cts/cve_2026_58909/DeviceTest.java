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

package android.security.cts.cve_2026_58909;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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
    assumeTrue(
        "Test only applies to automotive devices",
        mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));
  }

  @Test
  public void testPoc() throws Exception {
    mDevice.pressHome();

    // Check if the AAOS Car SystemUI Dock is present on screen
    UiObject2 dock =
        mDevice.wait(Until.findObject(By.clazz("com.android.car.docklib.view.DockView")), 5000);
    assumeNotNull("DockView not found on screen, test does not apply to this form factor", dock);
    Rect dockRect = dock.getVisibleBounds();

    // Start MainActivity (which contains the draggable view)
    Intent intent = new Intent(mContext, MainActivity.class);
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    mContext.startActivity(intent);

    UiObject2 dragButton = mDevice.wait(Until.findObject(By.text("DRAG ME")), 5000);
    assumeNotNull("Drag button not found in MainActivity", dragButton);
    Rect buttonRect = dragButton.getVisibleBounds();

    // Reset latch before executing the exploit
    TestTargetActivity.sLatch = new CountDownLatch(1);

    // Perform the drag and drop gesture from the button to the dock.
    // The swipe will trigger ACTION_DOWN (starting drag-and-drop globally),
    // move the pointer to the dock, and release (dropping the item over the DockView).
    mDevice.swipe(
        buttonRect.centerX(), buttonRect.centerY(), dockRect.centerX(), dockRect.centerY(), 100);

    // Check if the target activity icon was successfully pinned to the dock
    // TestTargetActivity sets android:label="TestTargetActivity" which is used as the content
    // description.
    UiObject2 targetIcon = mDevice.wait(Until.findObject(By.desc("TestTargetActivity")), 5000);
    if (targetIcon == null) {
      // Mitigation applied: The unexported/non-launcher activity was rejected by DockViewModel
      return;
    }

    // If pinned, tap the icon to execute the confused deputy launch
    targetIcon.click();

    // Wait to see if TestTargetActivity (an unexported internal activity) is launched
    boolean launched = TestTargetActivity.sLatch.await(5, TimeUnit.SECONDS);

    // Fail if the unexported activity successfully launched via the vulnerable DockDragListener
    // mechanism
    assertFalse(
        "Vulnerable to CVE-2026-58909: Unexported Activity launched by Car SystemUI Confused"
            + " Deputy!",
        launched);
  }
}
