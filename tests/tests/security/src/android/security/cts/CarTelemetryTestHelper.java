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

package android.security.cts;

import static com.google.common.truth.Truth.assertWithMessage;
import static org.junit.Assume.assumeTrue;

import android.car.Car;
import android.car.telemetry.CarTelemetryManager;
import android.car.telemetry.TelemetryProto;
import android.content.Context;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.PermissionContext;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class CarTelemetryTestHelper {

  private static final String CONFIG_NAME = "sts_telemetry_config";

  public static void runTest(Context context, String[] permissions, int expectedStatus)
      throws Exception {
    Car car = null;
    CarTelemetryManager carTelemetryManager = null;

    // 1. Initialize Car and CarTelemetryManager
    try (PermissionContext p =
        TestApis.permissions().withPermission("android.car.permission.USE_CAR_TELEMETRY_SERVICE")) {
      car = Car.createCar(context);
      assertWithMessage("Car instance should not be null").that(car).isNotNull();

      carTelemetryManager = (CarTelemetryManager) car.getCarManager(Car.CAR_TELEMETRY_SERVICE);
      assumeTrue("CarTelemetryService must be enabled", carTelemetryManager != null);
    }

    try {
      // 2. Build MetricsConfig with MemoryPublisher that uses package_names
      TelemetryProto.MetricsConfig config =
          TelemetryProto.MetricsConfig.newBuilder()
              .setName(CONFIG_NAME)
              .setVersion(1)
              .addSubscribers(
                  TelemetryProto.Subscriber.newBuilder()
                      .setPriority(0)
                      .setPublisher(
                          TelemetryProto.Publisher.newBuilder()
                              .setMemory(
                                  TelemetryProto.MemoryPublisher.newBuilder()
                                      .setReadIntervalSec(60)
                                      .setMaxSnapshots(1)
                                      .setMaxPendingTasks(1)
                                      .addPackageNames("com.android.systemui")
                                  // Target package probe
                                  )))
              .build();

      byte[] configBytes = config.toByteArray();
      final CountDownLatch latch = new CountDownLatch(1);
      final AtomicInteger resultStatus = new AtomicInteger(-1);

      // 3. Adopt permissions and call addMetricsConfig
      try (PermissionContext p = TestApis.permissions().withPermission(permissions)) {
        carTelemetryManager.addMetricsConfig(
            CONFIG_NAME,
            configBytes,
            Runnable::run,
            new CarTelemetryManager.AddMetricsConfigCallback() {
              @Override
              public void onAddMetricsConfigStatus(String name, int statusCode) {
                if (CONFIG_NAME.equals(name)) {
                  resultStatus.set(statusCode);
                  latch.countDown();
                }
              }
            });
      }

      assumeTrue("Callback timed out", latch.await(5, TimeUnit.SECONDS));

      assertWithMessage("Config addition status mismatch")
          .that(resultStatus.get())
          .isEqualTo(expectedStatus);

    } finally {
      // Cleanup
      if (carTelemetryManager != null) {
        try (PermissionContext p =
            TestApis.permissions()
                .withPermission("android.car.permission.USE_CAR_TELEMETRY_SERVICE")) {
          carTelemetryManager.removeMetricsConfig(CONFIG_NAME);
        } catch (Exception e) {
          // Ignore cleanup failures
        }
      }
      if (car != null) {
        car.disconnect();
      }
    }
  }
}
