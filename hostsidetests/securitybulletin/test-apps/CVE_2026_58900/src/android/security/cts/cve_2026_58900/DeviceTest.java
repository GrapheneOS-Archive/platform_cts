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

package android.security.cts.cve_2026_58900;

import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.car.Car;
import android.car.VehiclePropertyIds;
import android.car.hardware.property.CarPropertyManager;
import android.car.hardware.property.Subscription;
import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;
  private Car mCar;

  @Before
  public void setUp() throws Exception {
    mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);

    mCar = Car.createCar(mContext);
    assumeNotNull("Car service is not available", mCar);
    assumeTrue("Car service is not connected", mCar.isConnected());
  }

  @After
  public void tearDown() {
    if (mCar != null && mCar.isConnected()) {
      mCar.disconnect();
    }
  }

  @Test
  public void testPoc() {
    CarPropertyManager propertyManager =
        (CarPropertyManager) mCar.getCarManager(Car.PROPERTY_SERVICE);
    assumeNotNull("CarPropertyManager not available", propertyManager);

    int propId = VehiclePropertyIds.PERF_VEHICLE_SPEED;

    try {
      new Subscription.Builder(propId).setResolution(1e-37f);
      Assert.fail("Expected IllegalArgumentException when using a very small resolution");
    } catch (IllegalArgumentException e) {
      // expected
    }

    try {
      new Subscription.Builder(propId).setResolution(Float.NaN);
      Assert.fail("Expected IllegalArgumentException when using NaN resolution");
    } catch (IllegalArgumentException e) {
      // expected
    }

    try {
      new Subscription.Builder(propId).setResolution(Float.POSITIVE_INFINITY);
      Assert.fail("Expected IllegalArgumentException when using positive infinity resolution");
    } catch (IllegalArgumentException e) {
      // expected
    }

    try {
      new Subscription.Builder(propId).setResolution(Float.NEGATIVE_INFINITY);
      Assert.fail("Expected IllegalArgumentException when using negative infinity resolution");
    } catch (IllegalArgumentException e) {
      // expected
    }
  }
}
