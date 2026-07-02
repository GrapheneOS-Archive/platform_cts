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

package android.security.cts.bug_513572095_helper;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.fail;

import android.car.ICar;
import android.car.VehiclePropertyIds;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.ICarProperty;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.ServiceManager;

import androidx.test.runner.AndroidJUnit4;

import com.android.car.internal.property.AsyncPropertyServiceRequest;
import com.android.car.internal.property.AsyncPropertyServiceRequestList;
import com.android.car.internal.property.GetSetValueResult;
import com.android.car.internal.property.GetSetValueResultList;
import com.android.car.internal.property.IAsyncPropertyResultCallback;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {

    @Test
    public void testExploit() {
        IBinder carBinder = ServiceManager.getService("car_service");
        assertWithMessage("car_service not available").that(carBinder).isNotNull();

        ICarProperty carPropertyService = null;
        try {
            ICar iCar = ICar.Stub.asInterface(carBinder);
            IBinder propertyBinder = iCar.getCarService("property");
            carPropertyService = ICarProperty.Stub.asInterface(propertyBinder);
        } catch (RemoteException e) {
            fail("Failed to get ICarProperty: " + e);
        }
        assertWithMessage("ICarProperty not available").that(carPropertyService).isNotNull();

        int allowedPropertyId = VehiclePropertyIds.GEAR_SELECTION;
        int mismatchedPropertyId = VehiclePropertyIds.PERF_VEHICLE_SPEED;

        CarPropertyValue<Float> mismatchedValue =
                new CarPropertyValue.Builder<Float>(mismatchedPropertyId, 0).setValue(0.0f).build();
        AsyncPropertyServiceRequest request =
                new AsyncPropertyServiceRequest(
                        /* requestId= */ 1, allowedPropertyId, /* areaId= */ 0, mismatchedValue);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Float> leakedSpeed = new AtomicReference<>();

        IAsyncPropertyResultCallback callback =
                new IAsyncPropertyResultCallback.Stub() {
                    @Override
                    public void onGetValueResults(GetSetValueResultList getValueResults) {
                        if (getValueResults != null && !getValueResults.getList().isEmpty()) {
                            GetSetValueResult result = getValueResults.getList().get(0);
                            if (result.getCarPropertyErrorCodes().isOkay()) {
                                CarPropertyValue<?> returnedValue = result.getCarPropertyValue();
                                // The vulnerable service maps the response back to the outer
                                // (allowed) property ID,
                                // but the value payload is the leaked data from the inner
                                // (mismatched) property.
                                if (returnedValue != null
                                        && returnedValue.getPropertyId() == allowedPropertyId
                                        && returnedValue.getValue() instanceof Float) {
                                    leakedSpeed.set((Float) returnedValue.getValue());
                                }
                            }
                        }
                        latch.countDown();
                    }

                    @Override
                    public void onSetValueResults(GetSetValueResultList setValueResults) {
                        // ignore
                    }
                };

        try {
            carPropertyService.getPropertiesAsync(
                    new AsyncPropertyServiceRequestList(List.of(request)),
                    callback,
                    /* timeoutInMs= */ 5000);
        } catch (IllegalArgumentException e) {
            // Expected secure behavior (Fix 1: Rejected at Binder boundary). Test passes.
            return;
        } catch (RemoteException e) {
            fail("RemoteException during call: " + e);
        }

        // If we reach here, it did not throw IllegalArgumentException synchronously.
        // We wait to see if the callback returns the leaked speed (vulnerable behavior).
        try {
            if (latch.await(5, TimeUnit.SECONDS)) {
                Float speed = leakedSpeed.get();
                if (speed != null) {
                    fail("Vulnerable to b/513572095: Leaked speed data: " + speed);
                } else {
                    fail(
                            "Vulnerable to b/513572095: Request succeeded but no data returned"
                                    + " (expected IllegalArgumentException)");
                }
            } else {
                fail(
                        "Vulnerable to b/513572095: Request succeeded but callback timed out"
                                + " (expected IllegalArgumentException)");
            }
        } catch (InterruptedException e) {
            fail("Test interrupted: " + e);
        }
    }
}
