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
import android.car.VehicleGear;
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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Interactive CTS test to verify GEAR_SELECTION is implemented correctly. */
@RunWith(BedsteadJUnit4.class)
@RequireAutomotive(reason = "GEAR_SELECTION test requires an automotive device")
@EnsureHasPermission(Car.PERMISSION_POWERTRAIN)
public class GearSelectionInteractiveTest {
    private static final String TAG = GearSelectionInteractiveTest.class.getSimpleName();

    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private final AtomicInteger mCurrentGear = new AtomicInteger(VehicleGear.GEAR_UNKNOWN);
    private final CarPropertyManager.CarPropertyEventCallback mGearSelectionCallback =
            new CarPropertyManager.CarPropertyEventCallback() {
                @Override
                @SuppressWarnings("rawtypes")
                public void onChangeEvent(CarPropertyValue value) {
                    if (value.getPropertyStatus() != CarPropertyValue.STATUS_AVAILABLE) {
                        Log.e(TAG, "CarPropertyValue status not available - " + value);
                        return;
                    }
                    Integer newGear = (Integer) value.getValue();
                    Log.i(TAG, "New Gear Selection event: " + VehicleGear.toString(newGear));
                    mCurrentGear.set(newGear);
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
                    VehiclePropertyIds.GEAR_SELECTION, mGearSelectionCallback);
        }
        if (mCar != null) {
            mCar.disconnect();
        }
    }

    @Test
    @Interactive
    @CddTest(requirements = {"2.5.1"})
    public void testGearSelection() throws Exception {
        assertWithMessage("Failed to get CarPropertyManager").that(mCarPropertyManager).isNotNull();

        CarPropertyConfig<?> gearConfig =
                mCarPropertyManager.getCarPropertyConfig(VehiclePropertyIds.GEAR_SELECTION);

        assertWithMessage("GEAR_SELECTION property is not supported").that(gearConfig).isNotNull();
        assertWithMessage("No gears specified in the config array of GEAR_SELECTION property")
                .that(gearConfig.getConfigArray())
                .isNotEmpty();
        assertWithMessage("No GEAR_PARK specified in the config array of GEAR_SELECTION property")
                .that(gearConfig.getConfigArray())
                .contains(VehicleGear.GEAR_PARK);
        assertWithMessage("Failed to subscribe to GEAR_SELECTION events")
                .that(
                        mCarPropertyManager.subscribePropertyEvents(
                                VehiclePropertyIds.GEAR_SELECTION,
                                CarPropertyManager.SENSOR_RATE_ONCHANGE,
                                mGearSelectionCallback))
                .isTrue();

        // Construct gear change order: alternate supported non-PARK gears with GEAR_PARK
        List<Integer> gearOrder = new ArrayList<>();
        for (Integer supportedGear : gearConfig.getConfigArray()) {
            if (supportedGear == VehicleGear.GEAR_PARK) {
                continue;
            }
            gearOrder.add(supportedGear);
            gearOrder.add(VehicleGear.GEAR_PARK);
        }

        for (Integer targetGear : gearOrder) {
            SetGearStep.execute(targetGear, () -> targetGear == mCurrentGear.get());
        }
    }
}
