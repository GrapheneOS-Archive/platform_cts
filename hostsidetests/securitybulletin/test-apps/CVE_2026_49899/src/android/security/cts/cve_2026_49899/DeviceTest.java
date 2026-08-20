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

package android.security.cts.cve_2026_49899;

import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.car.Car;
import android.car.CarProjectionManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;
  private Car mCar;
  private CarProjectionManager mCarProjectionManager;

  @Before
  public void setUp() throws Exception {
    mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);

    mCar = Car.createCar(mContext);
    assumeNotNull("Car service is not available", mCar);
    assumeTrue("Car service is not connected", mCar.isConnected());

    mCarProjectionManager = (CarProjectionManager) mCar.getCarManager(Car.PROJECTION_SERVICE);
    assumeNotNull("CarProjectionManager is not available", mCarProjectionManager);

    InstrumentationRegistry.getInstrumentation()
        .getUiAutomation()
        .adoptShellPermissionIdentity(Car.PERMISSION_CAR_PROJECTION);
  }

  @After
  public void tearDown() {
    InstrumentationRegistry.getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
    if (mCar != null && mCar.isConnected()) {
      mCar.disconnect();
    }
  }

  @Test
  public void testPoc() {
    // Test 1: Cross-UID binding to an unexported/non-existent service.
    // On an unpatched device, the service delegates binding to CarService's UID without validating
    // if the target service is exported and cross-UID, and swallows failure silently.
    Intent intent = new Intent();
    intent.setComponent(new ComponentName("android", "com.android.server.NonExistentService"));

    try {
      mCarProjectionManager.registerProjectionRunner(intent);
      // Attempt cleanup if it succeeded (on vulnerable device)
      try {
        mCarProjectionManager.unregisterProjectionRunner(intent);
      } catch (Exception ignored) {
      }
      fail(
          "Device is vulnerable: registerProjectionRunner did not throw SecurityException for a"
              + " cross-UID invalid intent.");
    } catch (SecurityException e) {
      // Expected behavior on a patched device
    }

    // Test 2: Intent with a selector.
    // The patch explicitly blocks selector intents to prevent state desynchronization.
    Intent selectorIntent = new Intent();
    selectorIntent.setComponent(new ComponentName(mContext, DummyService.class));
    selectorIntent.setSelector(new Intent("some.action"));

    try {
      mCarProjectionManager.registerProjectionRunner(selectorIntent);
      // Attempt cleanup if it succeeded (on vulnerable device)
      try {
        mCarProjectionManager.unregisterProjectionRunner(selectorIntent);
      } catch (Exception ignored) {
      }
      fail(
          "Device is vulnerable: registerProjectionRunner did not throw SecurityException for an"
              + " intent with a selector.");
    } catch (SecurityException e) {
      // Expected behavior on a patched device
    }
  }
}
