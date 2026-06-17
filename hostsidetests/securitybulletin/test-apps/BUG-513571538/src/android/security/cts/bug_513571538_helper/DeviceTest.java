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

package android.security.cts.bug_513571538_helper;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.fail;

import android.car.ICar;
import android.car.VehiclePropertyIds;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyEvent;
import android.car.hardware.property.ICarProperty;
import android.car.hardware.property.ICarPropertyEventListener;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.ServiceManager;

import androidx.test.runner.AndroidJUnit4;

import com.android.car.internal.property.PropIdAreaId;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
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

        List<PropIdAreaId> propIdAreaIds = new ArrayList<>();
        PropIdAreaId propIdAreaId = new PropIdAreaId();
        propIdAreaId.propId = VehiclePropertyIds.PERF_VEHICLE_SPEED;
        propIdAreaId.areaId = 0;
        propIdAreaIds.add(propIdAreaId);

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Float> leakedSpeed = new AtomicReference<>();

        ICarPropertyEventListener listener =
                new ICarPropertyEventListener.Stub() {
                    @Override
                    public void onEvent(List<CarPropertyEvent> events) throws RemoteException {
                        if (events != null && !events.isEmpty()) {
                            CarPropertyEvent event = events.get(0);
                            CarPropertyValue<?> carPropertyValue = event.getCarPropertyValue();
                            if (carPropertyValue != null
                                    && carPropertyValue.getPropertyId()
                                            == VehiclePropertyIds.PERF_VEHICLE_SPEED
                                    && carPropertyValue.getValue() instanceof Float) {
                                leakedSpeed.set((Float) carPropertyValue.getValue());
                            }
                        }
                        latch.countDown();
                    }
                };

        try {
            carPropertyService.getAndDispatchInitialValue(propIdAreaIds, listener);
        } catch (SecurityException e) {
            // Expected secure behavior. Test passes.
            return;
        } catch (RemoteException e) {
            fail("RemoteException during call: " + e);
        }

        // If we reach here, no SecurityException was thrown.
        // We wait to see if we receive the value (leak confirmation).
        try {
            if (latch.await(5, TimeUnit.SECONDS)) {
                Float speed = leakedSpeed.get();
                if (speed != null) {
                    fail(
                            "Vulnerable to b/513571538: Bypassed permission check and leaked speed:"
                                    + " "
                                    + speed);
                } else {
                    fail(
                            "Vulnerable to b/513571538: Bypassed permission check (callback"
                                    + " triggered but no speed value received)");
                }
            } else {
                fail(
                        "Vulnerable to b/513571538: getAndDispatchInitialValue succeeded without"
                                + " SecurityException");
            }
        } catch (InterruptedException e) {
            fail("Test interrupted: " + e);
        }
    }
}
