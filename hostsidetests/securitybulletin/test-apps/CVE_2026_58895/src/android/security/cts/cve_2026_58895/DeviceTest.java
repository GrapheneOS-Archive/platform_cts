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

package android.security.cts.cve_2026_58895;

import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.car.Car;
import android.car.hardware.CarPropertyConfig;
import android.car.hardware.property.CarPropertyManager;
import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import java.lang.reflect.Method;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
  private Context mContext;
  private Car mCar;
  private CarPropertyManager mCarPropertyManager;

  @Before
  public void setUp() {
    mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);

    mCar = Car.createCar(mContext);
    assumeNotNull("Car service is not available on this device", mCar);
    assumeTrue("Car service is not connected", mCar.isConnected());

    mCarPropertyManager = (CarPropertyManager) mCar.getCarManager(Car.PROPERTY_SERVICE);
    assumeNotNull("CarPropertyManager is null", mCarPropertyManager);
  }

  @After
  public void tearDown() {
    if (mCar != null && mCar.isConnected()) {
      mCar.disconnect();
    }
  }

  @Test
  public void testPoc() {
    @SuppressWarnings("rawtypes")
    List<CarPropertyConfig> configs = mCarPropertyManager.getPropertyList();
    assumeNotNull("Property list is null", configs);

    CarPropertyConfig<?> continuousConfig = null;
    for (CarPropertyConfig<?> config : configs) {
      if (config.getChangeMode() == CarPropertyConfig.VEHICLE_PROPERTY_CHANGE_MODE_CONTINUOUS) {
        continuousConfig = config;
        break;
      }
    }
    assumeNotNull(
        "No continuous properties found on this device to test against", continuousConfig);

    try {
      // Reflectively test the underlying sanitization method targeted by the fix.
      // This avoids setting up a physical listener that could induce DoS if vulnerable.
      Class<?> utilsClass =
          Class.forName("com.android.car.internal.property.InputSanitizationUtils");
      Method sanitizeMethod =
          utilsClass.getDeclaredMethod(
              "sanitizeUpdateRateHz", CarPropertyConfig.class, float.class);
      sanitizeMethod.setAccessible(true);

      // Apply Float.NaN as the requested update rate to our test continuous property config
      float sanitized = (Float) sanitizeMethod.invoke(null, continuousConfig, Float.NaN);

      assertFalse(
          "Vulnerability triggered! Float.NaN was not sanitized by InputSanitizationUtils. This"
              + " allows unhandled NaN rates to propagate down to the VHAL and cause an event"
              + " stream DoS.",
          Float.isNaN(sanitized));
    } catch (Exception e) {
      // If reflection fails due to an OEM missing the class/method, the test gracefully drops.
      assumeNoException("Could not invoke InputSanitizationUtils via reflection", e);
    }
  }
}
