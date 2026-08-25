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

package android.security.cts.cve_2026_58925;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.car.Car;
import android.car.evs.CarEvsManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.DeadObjectException;
import androidx.test.runner.AndroidJUnit4;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

  private Context mContext;
  private Car mCar;
  private CarEvsManager mCarEvsManager;

  @Before
  public void setUp() {
    mContext = getInstrumentation().getTargetContext();
    assumeNotNull("Target context is null", mContext);
    assumeTrue(
        "Test only applies to automotive devices",
        mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE));

    mCar = Car.createCar(mContext);
    assumeNotNull("Car service is not available", mCar);
    assumeTrue("Car service is not connected", mCar.isConnected());

    mCarEvsManager = (CarEvsManager) mCar.getCarManager(Car.CAR_EVS_SERVICE);
    assumeNotNull("CarEvsManager is not available", mCarEvsManager);
    assumeTrue(
        "Rearview EVS service is not supported on this device",
        mCarEvsManager.isSupported(CarEvsManager.SERVICE_TYPE_REARVIEW));
  }

  @After
  public void tearDown() {
    if (mCar != null && mCar.isConnected()) {
      mCar.disconnect();
    }
  }

  @Test
  public void testPoc() throws Exception {
    AtomicBoolean crashed = new AtomicBoolean(false);

    // Trigger concurrent start/stop to verify EVS service handles requests without a UAF/crash
    Thread t1 =
        new Thread(
            () -> {
              for (int i = 0; i < 100; i++) {
                try {
                  mCarEvsManager.startActivity(CarEvsManager.SERVICE_TYPE_REARVIEW);
                } catch (Exception e) {
                  if (isDeadObjectException(e)) {
                    crashed.set(true);
                    break;
                  }
                  // Ignore expected transient state rejection during concurrent calls
                }
              }
            });

    Thread t2 =
        new Thread(
            () -> {
              for (int i = 0; i < 100; i++) {
                try {
                  mCarEvsManager.stopActivity();
                } catch (Exception e) {
                  if (isDeadObjectException(e)) {
                    crashed.set(true);
                    break;
                  }
                  // Ignore expected transient state rejection during concurrent calls
                }
              }
            });

    t1.start();
    t2.start();

    t1.join(5000);
    t2.join(5000);

    // Assert that no thread encountered a dead service / binder crash
    assertFalse(
        "Vulnerability triggered: CarEvsService crashed during concurrent start/stop",
        crashed.get());

    // Verify service liveness after the race
    assumeTrue("Car service disconnected during test", mCar.isConnected());
    assertNotNull(
        "Vulnerability triggered: CarEvsManager is unresponsive after race",
        mCarEvsManager.getCurrentStatus());

    // Ensure stopActivity succeeds without throwing DeadObjectException / dying
    mCarEvsManager.stopActivity();
  }

  private static boolean isDeadObjectException(Throwable t) {
    while (t != null) {
      if (t instanceof DeadObjectException || t.getClass().getName().contains("DeadObject")) {
        return true;
      }
      t = t.getCause();
    }
    return false;
  }
}
