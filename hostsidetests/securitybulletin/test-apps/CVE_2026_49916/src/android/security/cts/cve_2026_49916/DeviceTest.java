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

package android.security.cts.cve_2026_49916;

import android.car.Car;
import android.car.VehiclePropertyIds;
import android.car.hardware.property.CarPropertyManager;
import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import java.lang.reflect.Field;
import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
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
    Assume.assumeNotNull("Context is null", mContext);

    mCar = Car.createCar(mContext);
    Assume.assumeNotNull("Car is null", mCar);

    mCarPropertyManager = (CarPropertyManager) mCar.getCarManager(Car.PROPERTY_SERVICE);
    Assume.assumeNotNull("CarPropertyManager is null", mCarPropertyManager);
  }

  @After
  public void tearDown() {
    if (mCar != null) {
      mCar.disconnect();
    }
  }

  @Test
  public void testPoc() throws Exception {
    int privilegedPropertyId = VehiclePropertyIds.INFO_VIN;

    // 1. Get the ICarProperty binder service via reflection
    Object carPropertyService = null;
    try {
      Field serviceField = CarPropertyManager.class.getDeclaredField("mService");
      serviceField.setAccessible(true);
      carPropertyService = serviceField.get(mCarPropertyManager);
    } catch (Exception e) {
      Assume.assumeNoException("Failed to reflect mService", e);
    }
    Assume.assumeNotNull(carPropertyService);

    IBinder serviceBinder = null;
    try {
      serviceBinder =
          (IBinder) carPropertyService.getClass().getMethod("asBinder").invoke(carPropertyService);
    } catch (Exception e) {
      Assume.assumeNoException("Failed to get IBinder", e);
    }
    Assume.assumeNotNull(serviceBinder);

    // 2. Construct PropIdAreaId using reflection to bypass sdk_version constraints
    Class<?> propIdAreaIdClass = null;
    Object propId = null;
    try {
      propIdAreaIdClass = Class.forName("com.android.car.internal.property.PropIdAreaId");
      propId = propIdAreaIdClass.getDeclaredConstructor().newInstance();

      Field fPropId = propIdAreaIdClass.getDeclaredField("propId");
      fPropId.setAccessible(true);
      fPropId.setInt(propId, privilegedPropertyId);

      Field fAreaId = propIdAreaIdClass.getDeclaredField("areaId");
      fAreaId.setAccessible(true);
      fAreaId.setInt(propId, 0);
    } catch (Exception e) {
      Assume.assumeNoException("Failed to construct PropIdAreaId", e);
    }

    // 3. Get the transaction code for getAndDispatchInitialValue
    int transactionCode = -1;
    try {
      Class<?> stubClass = Class.forName("android.car.hardware.property.ICarProperty$Stub");
      Field fTrans = stubClass.getDeclaredField("TRANSACTION_getAndDispatchInitialValue");
      fTrans.setAccessible(true);
      transactionCode = fTrans.getInt(null);
    } catch (Exception e) {
      Assume.assumeNoException("Failed to get TRANSACTION_getAndDispatchInitialValue", e);
    }

    // 4. Send the binder transaction
    Parcel data = Parcel.obtain();
    Parcel reply = Parcel.obtain();
    try {
      data.writeInterfaceToken("android.car.hardware.property.ICarProperty");

      // Write List<PropIdAreaId> (list size, non-null flag, writeToParcel)
      data.writeInt(1); // List size = 1
      data.writeInt(1); // Element is not null
      propIdAreaIdClass.getMethod("writeToParcel", Parcel.class, int.class).invoke(propId, data, 0);

      // Write ICarPropertyEventListener callback
      Binder listenerBinder = new Binder();
      data.writeStrongBinder(listenerBinder);

      serviceBinder.transact(transactionCode, data, reply, 0);

      // If the vulnerability is patched, validateGetParameters is called synchronously
      // on the binder thread and will throw a SecurityException into the reply parcel.
      reply.readException();

      // If we reach here, no exception was thrown synchronously. The vulnerability is present!
      Assert.fail(
          "Vulnerability triggered: Permissions are not checked synchronously on the binder thread"
              + " in getAndDispatchInitialValue!");
    } catch (SecurityException e) {
      // Expected secure behavior! The vulnerability is patched and permission is denied
      // synchronously.
    } catch (IllegalArgumentException e) {
      // If INFO_VIN is unsupported on this specific emulator, it will throw
      // IllegalArgumentException synchronously in patched versions.
      // We treat this as secure behavior (graceful fallback on devices without the property).
    } catch (Exception e) {
      // Other reflection/invocation exceptions
      Assume.assumeNoException("Failed to transact property get request", e);
    } finally {
      data.recycle();
      reply.recycle();
    }
  }
}
