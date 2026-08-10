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

package android.security.cts.cve_2026_49906;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.car.Car;
import android.car.CarAppFocusManager;
import android.content.Context;
import androidx.test.runner.AndroidJUnit4;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;
  private Car mCar;

  @Before
  public void setUp() {
    mContext = getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);

    mCar = Car.createCar(mContext);
    assumeNotNull("Car service is not available on this device", mCar);
    assumeTrue("Car service is not connected", mCar.isConnected());
  }

  @After
  public void tearDown() {
    if (mCar != null && mCar.isConnected()) {
      mCar.disconnect();
    }
  }

  @Test
  public void testPoc() throws Exception {
    CarAppFocusManager focusManager =
        (CarAppFocusManager) mCar.getCarManager(Car.APP_FOCUS_SERVICE);
    assumeNotNull("CarAppFocusManager not available", focusManager);

    PocActivity.sLatch = new CountDownLatch(1);

    int result =
        focusManager.requestAppFocus(
            CarAppFocusManager.APP_FOCUS_TYPE_NAVIGATION,
            new CarAppFocusManager.OnAppFocusOwnershipCallback() {
              @Override
              public void onAppFocusOwnershipLost(int appType) {}

              @Override
              public void onAppFocusOwnershipGranted(int appType) {}
            });

    assumeTrue("Failed to request focus", result == CarAppFocusManager.APP_FOCUS_REQUEST_SUCCEEDED);

    // Wait to see if our PocActivity is launched by ClusterHomeSample Confused Deputy flaw.
    // If the device is patched, the Confused Deputy check drops the unauthorized component
    // and our activity will never be started, causing a safe timeout.
    boolean isLaunched = PocActivity.sLatch.await(10, TimeUnit.SECONDS);

    assertFalse(
        "Vulnerable to CVE-2026-49906: Unprivileged app bypassed CAR_DISPLAY_IN_CLUSTER and"
            + " launched arbitrary activity on instrument cluster",
        isLaunched);
  }
}
