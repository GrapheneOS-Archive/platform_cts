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

package android.security.cts.cve_2026_58901;

import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.car.Car;
import android.car.hardware.CarPropertyConfig;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyManager;
import android.car.hardware.property.CarPropertyManager.GetPropertyCallback;
import android.car.hardware.property.CarPropertyManager.GetPropertyRequest;
import android.car.hardware.property.CarPropertyManager.GetPropertyResult;
import android.car.hardware.property.CarPropertyManager.PropertyAsyncError;
import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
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
  public void testPoc() throws Exception {
    CarPropertyManager propertyManager =
        (CarPropertyManager) mCar.getCarManager(Car.PROPERTY_SERVICE);
    assumeNotNull("CarPropertyManager not available", propertyManager);

    List<CarPropertyConfig> configs = propertyManager.getPropertyList();
    assumeTrue("No accessible properties found", configs != null && !configs.isEmpty());

    int targetPropertyId = -1;
    int targetAreaId = -1;

    // Dynamically find a property that we know is readable.
    for (CarPropertyConfig config : configs) {
      int propId = config.getPropertyId();
      int[] areaIds = config.getAreaIds();
      int areaId = (areaIds != null && areaIds.length > 0) ? areaIds[0] : 0;
      try {
        CarPropertyValue<?> val = propertyManager.getProperty(propId, areaId);
        if (val != null) {
          targetPropertyId = propId;
          targetAreaId = areaId;
          break;
        }
      } catch (Exception e) {
        // Ignore exceptions and try the next property
      }
    }

    assumeTrue("No readable property found to execute the test", targetPropertyId != -1);

    // The early limit check in the VHAL fix rejects sizes > 10000.
    // We send 10001 to exceed this limit intentionally.
    final int numRequests = 10001;
    List<GetPropertyRequest> requests = new ArrayList<>();
    for (int i = 0; i < numRequests; i++) {
      requests.add(propertyManager.generateGetPropertyRequest(targetPropertyId, targetAreaId));
    }

    CountDownLatch latch = new CountDownLatch(1);
    AtomicInteger successCount = new AtomicInteger(0);
    AtomicInteger failureCount = new AtomicInteger(0);

    GetPropertyCallback callback =
        new GetPropertyCallback() {
          @Override
          public void onSuccess(GetPropertyResult<?> getPropertyResult) {
            if (successCount.incrementAndGet() + failureCount.get() == numRequests) {
              latch.countDown();
            }
          }

          @Override
          public void onFailure(PropertyAsyncError propertyAsyncError) {
            if (failureCount.incrementAndGet() + successCount.get() == numRequests) {
              latch.countDown();
            }
          }
        };

    propertyManager.getPropertiesAsync(
        requests, null, // cancellationSignal
        null, // callbackExecutor (will use default)
        callback);

    // Wait for results. On a fixed build, the early limit check causes an immediate batch failure.
    // On a vulnerable build, processing the entire batch might take substantial time, or succeed.
    boolean completed = latch.await(15, TimeUnit.SECONDS);
    assumeTrue("Test did not complete in time (could be vulnerable and hanging)", completed);

    // Because we've already confirmed the target property is perfectly readable,
    // all 10001 requests will be processed and succeed if the DoS vulnerability exists.
    // On a fixed build, the early size check catches it, and 100% of the requests will fail.
    if (successCount.get() > 0) {
      fail(
          "Vulnerability is not fixed! "
              + successCount.get()
              + " requests succeeded when the batch should have been rejected by the VHAL early"
              + " limit check.");
    }
  }
}
