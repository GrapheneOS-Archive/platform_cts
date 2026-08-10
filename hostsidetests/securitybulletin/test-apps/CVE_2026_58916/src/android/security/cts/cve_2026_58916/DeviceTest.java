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

package android.security.cts.cve_2026_58916;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.app.admin.DevicePolicyManager;
import android.car.Car;
import android.car.CarOccupantZoneManager;
import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.view.Display;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import java.io.FileInputStream;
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

    // Adopt shell permissions to allow interactions with OccupantZoneManager
    InstrumentationRegistry.getInstrumentation().getUiAutomation().adoptShellPermissionIdentity();

    mCar = Car.createCar(mContext);
  }

  @After
  public void tearDown() {
    if (mCar != null && mCar.isConnected()) {
      mCar.disconnect();
    }

    InstrumentationRegistry.getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
  }

  @Test
  public void testFindPassengerDisplay() throws Exception {
    assumeNotNull("Car service not available", mCar);
    assumeTrue("Car service not connected", mCar.isConnected());

    CarOccupantZoneManager ozm =
        (CarOccupantZoneManager) mCar.getCarManager(Car.CAR_OCCUPANT_ZONE_SERVICE);
    assumeNotNull("CarOccupantZoneManager not available", ozm);

    int passengerDisplayId = -1;
    for (CarOccupantZoneManager.OccupantZoneInfo zone : ozm.getAllOccupantZones()) {
      if (zone.occupantType == CarOccupantZoneManager.OCCUPANT_TYPE_FRONT_PASSENGER
          || zone.occupantType == CarOccupantZoneManager.OCCUPANT_TYPE_REAR_PASSENGER) {

        Display display = ozm.getDisplayForOccupant(zone, CarOccupantZoneManager.DISPLAY_TYPE_MAIN);
        if (display != null) {
          passengerDisplayId = display.getDisplayId();
          break;
        }
      }
    }

    assumeTrue("No passenger display found on this device", passengerDisplayId != -1);

    // Write the passenger display ID to a global setting so the host test can read it
    ParcelFileDescriptor pfd =
        InstrumentationRegistry.getInstrumentation()
            .getUiAutomation()
            .executeShellCommand("settings put global sts_passenger_display " + passengerDisplayId);
    try (FileInputStream fis = new ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
      byte[] buf = new byte[1024];
      while (fis.read(buf) != -1) {}
    }
  }

  @Test
  public void testCheckFailedPasswordAttempts() throws Exception {
    DevicePolicyManager dpm = mContext.getSystemService(DevicePolicyManager.class);
    assumeNotNull("DevicePolicyManager not found", dpm);

    // Because this test is executed by am instrument running on the passenger user,
    // it will evaluate the active admin and policies for the passenger user.
    int attempts = dpm.getCurrentFailedPasswordAttempts();

    // If attempts is 0, PassengerKeyguardCredentialViewController omitted reporting the failure.
    // If attempts > 0, the vulnerability fix is verified.
    assertTrue("Failed password attempt was not logged!", attempts > 0);
  }
}
