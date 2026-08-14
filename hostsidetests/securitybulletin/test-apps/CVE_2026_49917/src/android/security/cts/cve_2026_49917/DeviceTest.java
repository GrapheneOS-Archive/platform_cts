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

package android.security.cts.cve_2026_49917;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeNotNull;

import android.car.Car;
import android.content.Context;
import android.os.Binder;
import android.os.IBinder;
import androidx.test.runner.AndroidJUnit4;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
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
    assumeNotNull("Car service is not available", mCar);
  }

  @After
  public void tearDown() {
    if (mCar != null && mCar.isConnected()) {
      mCar.disconnect();
    }
  }

  @Test
  public void testPoc() throws Exception {
    Object carPropertyManager = mCar.getCarManager(Car.PROPERTY_SERVICE);
    assumeNotNull("CarPropertyManager not available", carPropertyManager);

    Field serviceField = carPropertyManager.getClass().getDeclaredField("mService");
    serviceField.setAccessible(true);
    Object carPropertyService = serviceField.get(carPropertyManager);
    assumeNotNull("Could not get ICarProperty service", carPropertyService);

    // Gracefully skip if device version doesn't support AsyncPropertyServiceRequest
    Class<?> requestClass;
    try {
      requestClass = Class.forName("com.android.car.internal.property.AsyncPropertyServiceRequest");
    } catch (ClassNotFoundException e) {
      assumeNoException("Async property requests not supported on this version", e);
      return;
    }

    // Construct mismatched CarPropertyValue targeting INFO_VIN via Reflection
    int privilegedPropertyId = 286261504; // INFO_VIN
    Class<?> carPropValClass = Class.forName("android.car.hardware.CarPropertyValue");
    Constructor<?> carPropValConst =
        carPropValClass.getConstructor(int.class, int.class, Object.class);
    Object mismatchedValue = carPropValConst.newInstance(privilegedPropertyId, 0, "");

    // Construct AsyncPropertyServiceRequest containing the mismatched payload
    int allowedPropertyId = 289408512; // DISTANCE_DISPLAY_UNITS
    Constructor<?> requestConstructor =
        requestClass.getConstructor(int.class, int.class, int.class, carPropValClass);
    Object request = requestConstructor.newInstance(1, allowedPropertyId, 0, mismatchedValue);

    // Construct AsyncPropertyServiceRequestList
    Class<?> listClass =
        Class.forName("com.android.car.internal.property.AsyncPropertyServiceRequestList");
    Constructor<?> listConstructor = listClass.getConstructor(List.class);
    Object requestList = listConstructor.newInstance(List.of(request));

    // Dynamic proxy for the IAsyncPropertyResultCallback AIDL interface
    Class<?> callbackClass =
        Class.forName("com.android.car.internal.property.IAsyncPropertyResultCallback");
    IBinder dummyBinder = new Binder();
    Object proxyCallback =
        Proxy.newProxyInstance(
            mContext.getClassLoader(),
            new Class<?>[] {callbackClass},
            new InvocationHandler() {
              @Override
              public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                String name = method.getName();
                if (name.equals("asBinder")) {
                  return dummyBinder;
                } else if (name.equals("hashCode")) {
                  return dummyBinder.hashCode();
                } else if (name.equals("equals")) {
                  return proxy == args[0];
                } else if (name.equals("toString")) {
                  return "ProxyCallback";
                }
                return null;
              }
            });

    // Call getPropertiesAsync on the raw proxy
    Method getPropertiesAsync =
        carPropertyService
            .getClass()
            .getMethod("getPropertiesAsync", listClass, callbackClass, long.class);

    try {
      getPropertiesAsync.invoke(carPropertyService, requestList, proxyCallback, 5000L);
      fail(
          "Vulnerability triggered! Expected IllegalArgumentException due to mismatched property"
              + " payload.");
    } catch (InvocationTargetException e) {
      Throwable cause = e.getCause();
      if (cause instanceof IllegalArgumentException) {
        // Passed: The patch successfully rejected the GET request containing a smuggled
        // CarPropertyValue payload
      } else {
        fail(
            "Vulnerability triggered! Expected IllegalArgumentException but got: "
                + cause.getClass().getName());
      }
    }
  }
}
