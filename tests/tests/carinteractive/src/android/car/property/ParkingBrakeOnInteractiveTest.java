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

package android.car.property;

import static com.google.common.truth.Truth.assertWithMessage;

import android.car.Car;
import android.car.VehiclePropertyIds;
import android.car.hardware.CarPropertyConfig;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyManager;
import android.util.Log;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.RequireAutomotive;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.CddTest;
import com.android.interactive.annotations.Interactive;

import org.junit.After;
import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Interactive CTS test to verify PARKING_BRAKE_ON is implemented correctly. */
@RunWith(BedsteadJUnit4.class)
@RequireAutomotive(reason = "PARKING_BRAKE_ON test requires an automotive device")
@EnsureHasPermission(Car.PERMISSION_POWERTRAIN)
public class ParkingBrakeOnInteractiveTest {
    private static final String TAG = ParkingBrakeOnInteractiveTest.class.getSimpleName();
    private static final long CALLBACK_TIMEOUT_SEC = 10;

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private final AtomicBoolean mCurrentParkingBrakeOn = new AtomicBoolean(false);
    private final CountDownLatch mInitialCallbackLatch = new CountDownLatch(1);

    private final CarPropertyManager.CarPropertyEventCallback mParkingBrakeCallback =
            new CarPropertyManager.CarPropertyEventCallback() {
                @Override
                @SuppressWarnings("rawtypes")
                public void onChangeEvent(CarPropertyValue value) {
                    if (value.getPropertyStatus() != CarPropertyValue.STATUS_AVAILABLE) {
                        Log.e(TAG, "CarPropertyValue status not available - " + value);
                        return;
                    }
                    Boolean newValue = (Boolean) value.getValue();
                    Log.i(TAG, "New PARKING_BRAKE_ON event: " + newValue);
                    mCurrentParkingBrakeOn.set(newValue);
                    mInitialCallbackLatch.countDown();
                }

                @Override
                public void onErrorEvent(int propId, int areaId) {
                    Log.e(TAG, "onErrorEvent propId: " + propId + " areaId: " + areaId);
                }
            };

    private Car mCar;
    private CarPropertyManager mCarPropertyManager;

    @Before
    public void setup() {
        mCar = Car.createCar(TestApis.context().instrumentedContext());
        mCarPropertyManager = mCar.getCarManager(CarPropertyManager.class);
    }

    @After
    public void tearDown() {
        if (mCarPropertyManager != null) {
            mCarPropertyManager.unsubscribePropertyEvents(
                    VehiclePropertyIds.PARKING_BRAKE_ON, mParkingBrakeCallback);
        }
        if (mCar != null) {
            mCar.disconnect();
        }
    }

    @Test
    @Interactive
    @CddTest(requirements = {"2.5.1"})
    public void testParkingBrakeOn() throws Exception {
        assertWithMessage("Failed to get CarPropertyManager").that(mCarPropertyManager).isNotNull();

        CarPropertyConfig<?> config =
                mCarPropertyManager.getCarPropertyConfig(VehiclePropertyIds.PARKING_BRAKE_ON);

        assertWithMessage("PARKING_BRAKE_ON property is not supported").that(config).isNotNull();
        assertWithMessage("Failed to subscribe to PARKING_BRAKE_ON events")
                .that(
                        mCarPropertyManager.subscribePropertyEvents(
                                VehiclePropertyIds.PARKING_BRAKE_ON,
                                CarPropertyManager.SENSOR_RATE_ONCHANGE,
                                mParkingBrakeCallback))
                .isTrue();
        assertWithMessage("Timed out waiting for initial PARKING_BRAKE_ON callback")
                .that(mInitialCallbackLatch.await(CALLBACK_TIMEOUT_SEC, TimeUnit.SECONDS))
                .isTrue();

        boolean initialState = mCurrentParkingBrakeOn.get();
        for (boolean targetState : new boolean[] {!initialState, initialState}) {
            SetParkingBrakeStep.execute(
                    targetState, () -> targetState == mCurrentParkingBrakeOn.get());
        }
    }
}
