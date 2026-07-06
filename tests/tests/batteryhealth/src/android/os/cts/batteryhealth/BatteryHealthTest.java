/*
 * Copyright (C) 2023 The Android Open Source Project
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
package android.os.cts.batteryhealth;

import static android.os.Flags.stateOfHealthPublic;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.fail;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.InstrumentationRegistry;

import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.RequireAutomotive;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.permissions.PermissionContext;
import com.android.bedstead.permissions.annotations.EnsureDoesNotHavePermission;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.compatibility.common.util.ApiTest;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;

public class BatteryHealthTest {
    @ClassRule
    @Rule
    public static final DeviceState sDeviceState = new DeviceState();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TAG = "BatteryHealthTest";

    // Battery usage date: check the range from 2020-12-01 to 2038-01-19
    private static final long BATTERY_USAGE_DATE_IN_EPOCH_MIN = 1606780800;
    private static final long BATTERY_USAGE_DATE_IN_EPOCH_MAX = 2147472000;

    // Battery state_of_health: value must be in the range 0 to 100
    private static final int BATTERY_STATE_OF_HEALTH_MIN = 0;
    private static final int BATTERY_STATE_OF_HEALTH_MAX = 100;

    // Battery capacity representing full battery level
    private static final int BATTERY_PROPERTY_FULL_CAPACITY = 100;

    // ChargingPolicy
    private static final int CHARGING_POLICY_DEFAULT = 1;

    private BatteryManager mBatteryManager;

    @Before
    public void setUp() {
        final Context context = InstrumentationRegistry.getContext();

        mBatteryManager = context.getSystemService(BatteryManager.class);
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_MANUFACTURING_DATE"})
    @EnsureHasPermission(android.Manifest.permission.BATTERY_STATS)
    public void testManufacturingDate_dataInRange() {
        final long manufacturingDate = mBatteryManager.getLongProperty(BatteryManager
                .BATTERY_PROPERTY_MANUFACTURING_DATE);

        if (manufacturingDate > 0) {
            assertThat(manufacturingDate).isAtLeast(BATTERY_USAGE_DATE_IN_EPOCH_MIN);
            assertThat(manufacturingDate).isLessThan(BATTERY_USAGE_DATE_IN_EPOCH_MAX + 1);
        }
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_FIRST_USAGE_DATE"})
    @EnsureHasPermission(android.Manifest.permission.BATTERY_STATS)
    public void testFirstUsageDate_dataInRange() {
        final long firstUsageDate = mBatteryManager.getLongProperty(BatteryManager
                .BATTERY_PROPERTY_FIRST_USAGE_DATE);

        if (firstUsageDate > 0) {
            assertThat(firstUsageDate).isAtLeast(BATTERY_USAGE_DATE_IN_EPOCH_MIN);
            assertThat(firstUsageDate).isLessThan(BATTERY_USAGE_DATE_IN_EPOCH_MAX + 1);
        }
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_CHARGING_POLICY"})
    @EnsureHasPermission(android.Manifest.permission.BATTERY_STATS)
    public void testChargingPolicy_dataInRange() {
        final int chargingPolicy = mBatteryManager.getIntProperty(BatteryManager
                .BATTERY_PROPERTY_CHARGING_POLICY);

        if (chargingPolicy >= 0) {
            assertThat(chargingPolicy).isAtLeast(CHARGING_POLICY_DEFAULT);
        }
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_STATE_OF_HEALTH"})
    public void testBatteryStateOfHealth_dataInRange() {
        if (stateOfHealthPublic()) {
            // When the feature is enabled, the API is public and should work without privileged
            // permissions.
            verifyBatteryStateOfHealth();
        } else {
            // When the feature is disabled, the API is restricted and requires BATTERY_STATS.
            try (PermissionContext p =
                    TestApis.permissions()
                            .withPermission(android.Manifest.permission.BATTERY_STATS)) {
                verifyBatteryStateOfHealth();
            }
        }
    }

    private void verifyBatteryStateOfHealth() {
        final int stateOfHealth =
                mBatteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATE_OF_HEALTH);

        if (stateOfHealth >= 0) {
            assertThat(stateOfHealth).isAtLeast(BATTERY_STATE_OF_HEALTH_MIN);
            assertThat(stateOfHealth).isLessThan(BATTERY_STATE_OF_HEALTH_MAX + 1);
        }
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_SERIAL_NUMBER"})
    @EnsureHasPermission(android.Manifest.permission.BATTERY_STATS)
    public void testBatterySerialNumber_dataValid() {
        final String serialNumber = mBatteryManager.getStringProperty(BatteryManager
                .BATTERY_PROPERTY_SERIAL_NUMBER);

        if (serialNumber != null) {
            assertThat(serialNumber).isNotEmpty();
        }
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_PART_STATUS"})
    @EnsureHasPermission(android.Manifest.permission.BATTERY_STATS)
    public void testBatteryPartStatus_dataInRange() {
        final int partStatus = mBatteryManager.getIntProperty(BatteryManager
                .BATTERY_PROPERTY_PART_STATUS);
        if (partStatus == Integer.MIN_VALUE) {
            return;
        }

        assertThat(partStatus).isAtLeast(BatteryManager.PART_STATUS_UNSUPPORTED);
        assertThat(partStatus).isAtMost(BatteryManager.PART_STATUS_REPLACED);
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#EXTRA_CAPACITY_LEVEL"})
    public void testBatteryCapacityLevel_dataValid() {
        final Context context = InstrumentationRegistry.getContext();
        final Intent batteryInfo = context.registerReceiver(null,
                                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        final int batteryCapacityLevel = batteryInfo.getIntExtra(BatteryManager
                .EXTRA_CAPACITY_LEVEL, -1);

        assertThat(batteryCapacityLevel).isAtLeast(-1);
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#EXTRA_CYCLE_COUNT"})
    public void testBatteryCycleCount_dataInRange() {
        final Context context = InstrumentationRegistry.getContext();
        final Intent batteryInfo = context.registerReceiver(null,
                                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        final int batteryCycleCount = batteryInfo.getIntExtra(BatteryManager
                .EXTRA_CYCLE_COUNT, -1);

        assertThat(batteryCycleCount).isAtLeast(0);
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_MANUFACTURER"})
    @RequiresFlagsEnabled("android.os.battery_manufacturer_diagnostics_api")
    @EnsureHasPermission(android.Manifest.permission.BATTERY_STATS)
    public void testBatteryManufacturer_dataValid() {
        final String manufacturer =
                mBatteryManager.getStringProperty(BatteryManager.BATTERY_PROPERTY_MANUFACTURER);

        if (manufacturer != null) {
            assertThat(manufacturer.length()).isAtLeast(2);
            assertThat(isAsciiPrintable(manufacturer)).isTrue();
        }
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_MODEL_NAME"})
    @RequiresFlagsEnabled("android.os.battery_manufacturer_diagnostics_api")
    @EnsureHasPermission(android.Manifest.permission.BATTERY_STATS)
    public void testBatteryModelName_dataValid() {
        final String modelName =
                mBatteryManager.getStringProperty(BatteryManager.BATTERY_PROPERTY_MODEL_NAME);

        if (modelName != null) {
            assertThat(modelName.length()).isAtLeast(2);
            assertThat(isAsciiPrintable(modelName)).isTrue();
        }
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_VOLTAGE_MIN_DESIGN"})
    @RequiresFlagsEnabled("android.os.battery_manufacturer_diagnostics_api")
    @EnsureHasPermission(android.Manifest.permission.BATTERY_STATS)
    public void testBatteryVoltageMinDesign_dataInRange() {
        final long voltageMinDesign =
                mBatteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_VOLTAGE_MIN_DESIGN);

        // 0 if voltage_min_design does not exist, negative if AIDL is not supported.
        if (voltageMinDesign > 0) {
            // 2,000,000 uV = 2V
            assertThat(voltageMinDesign).isAtLeast(2000000L);
        }
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_MANUFACTURING_DATE"})
    @EnsureDoesNotHavePermission(android.Manifest.permission.BATTERY_STATS)
    public void testManufacturingDate_noPermission() {
        try {
            mBatteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_MANUFACTURING_DATE);
        } catch (SecurityException expected) {
            return;
        }
        fail("Didn't throw SecurityException");
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_FIRST_USAGE_DATE"})
    @EnsureDoesNotHavePermission(android.Manifest.permission.BATTERY_STATS)
    public void testFirstUsageDate_noPermission() {
        try {
            mBatteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_FIRST_USAGE_DATE);
        } catch (SecurityException expected) {
            return;
        }
        fail("Didn't throw SecurityException");
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_CHARGING_POLICY"})
    @EnsureDoesNotHavePermission(android.Manifest.permission.BATTERY_STATS)
    public void testChargingPolicy_noPermission() {
        try {
            mBatteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGING_POLICY);
        } catch (SecurityException expected) {
            return;
        }
        fail("Didn't throw SecurityException");
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_SERIAL_NUMBER"})
    @EnsureDoesNotHavePermission(android.Manifest.permission.BATTERY_STATS)
    public void testBatterySerialNumber_noPermission() {
        try {
            mBatteryManager.getStringProperty(BatteryManager.BATTERY_PROPERTY_SERIAL_NUMBER);
        } catch (SecurityException expected) {
            return;
        }
        fail("Didn't throw SecurityException for BATTERY_PROPERTY_SERIAL_NUMBER");
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_MANUFACTURER"})
    @RequiresFlagsEnabled("android.os.battery_manufacturer_diagnostics_api")
    @EnsureDoesNotHavePermission(android.Manifest.permission.BATTERY_STATS)
    public void testBatteryManufacturer_noPermission() {
        try {
            mBatteryManager.getStringProperty(BatteryManager.BATTERY_PROPERTY_MANUFACTURER);
        } catch (SecurityException expected) {
            return;
        }
        fail("Didn't throw SecurityException for BATTERY_PROPERTY_MANUFACTURER");
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_MODEL_NAME"})
    @RequiresFlagsEnabled("android.os.battery_manufacturer_diagnostics_api")
    @EnsureDoesNotHavePermission(android.Manifest.permission.BATTERY_STATS)
    public void testBatteryModelName_noPermission() {
        try {
            mBatteryManager.getStringProperty(BatteryManager.BATTERY_PROPERTY_MODEL_NAME);
        } catch (SecurityException expected) {
            return;
        }
        fail("Didn't throw SecurityException for BATTERY_PROPERTY_MODEL_NAME");
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#BATTERY_PROPERTY_VOLTAGE_MIN_DESIGN"})
    @RequiresFlagsEnabled("android.os.battery_manufacturer_diagnostics_api")
    @EnsureDoesNotHavePermission(android.Manifest.permission.BATTERY_STATS)
    public void testBatteryVoltageMinDesign_noPermission() {
        try {
            mBatteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_VOLTAGE_MIN_DESIGN);
        } catch (SecurityException expected) {
            return;
        }
        fail("Didn't throw SecurityException for BATTERY_PROPERTY_VOLTAGE_MIN_DESIGN");
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#isCharging"})
    @RequireAutomotive(reason = "Auto assumes an always charging and large capacity battery")
    public void testAutomotive_isCharging() {
        assertThat(mBatteryManager.isCharging()).isTrue();
    }

    @Test
    @ApiTest(
            apis = {
                "android.os.BatteryManager#EXTRA_STATUS",
                "android.os.BatteryManager#EXTRA_PLUGGED",
                "android.os.BatteryManager#EXTRA_LEVEL",
                "android.os.BatteryManager#EXTRA_SCALE"
            })
    @RequireAutomotive(reason = "Auto assumes an always charging and large capacity battery")
    public void testAutomotive_getIntExtra() {
        final Context context = InstrumentationRegistry.getContext();
        final Intent batteryInfo = context.registerReceiver(/* receiver */ null,
                                    /* filter */ new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        final int chargingStatus = batteryInfo.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        assertThat(chargingStatus).isEqualTo(BatteryManager.BATTERY_STATUS_CHARGING);

        final int pluggedInfo = batteryInfo.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
        assertThat(pluggedInfo).isEqualTo(BatteryManager.BATTERY_PLUGGED_AC);

        final int batteryLevel = batteryInfo.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        final int batteryScale = batteryInfo.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        assertThat(batteryLevel).isEqualTo(batteryScale);
        assertThat(batteryLevel).isEqualTo(BATTERY_PROPERTY_FULL_CAPACITY);
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#getIntProperty",
            "android.os.BatteryManager#BATTERY_PROPERTY_CAPACITY",
            "android.os.BatteryManager#BATTERY_PROPERTY_CHARGE_COUNTER",
            "android.os.BatteryManager#BATTERY_PROPERTY_CHARGE_NOW",
            "android.os.BatteryManager#BATTERY_PROPERTY_CHARGE_AVERAGE",
            "android.os.BatteryManager#BATTERY_PROPERTY_CHARGE_STATUS"})
    @RequireAutomotive(reason = "Auto assumes an always charging and large capacity battery")
    public void testAutomotive_getIntProperty() {
        int batteryPercent = mBatteryManager.getIntProperty(
                BatteryManager.BATTERY_PROPERTY_CAPACITY);
        assertThat(batteryPercent).isEqualTo(BATTERY_PROPERTY_FULL_CAPACITY);

        final int chargeCounter = mBatteryManager.getIntProperty(
                BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        assertThat(chargeCounter).isAtLeast(0);

        final int currentNow = mBatteryManager.getIntProperty(
                BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        assertThat(currentNow).isAtLeast(1);

        final int chargeAverage = mBatteryManager.getIntProperty(
                BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
        assertThat(chargeAverage).isAtLeast(1);

        final int chargeStatus = mBatteryManager.getIntProperty(
                BatteryManager.BATTERY_PROPERTY_STATUS);
        assertThat(chargeStatus).isEqualTo(BatteryManager.BATTERY_STATUS_CHARGING);
    }

    @Test
    @ApiTest(apis = {"android.os.BatteryManager#getLongProperty",
            "android.os.BatteryManager#BATTERY_PROPERTY_ENERGY_COUNTER"})
    @RequireAutomotive(reason = "Auto assumes an always charging and large capacity battery")
    public void testAutomotive_getLongProperty() {
        final long energyCounter = mBatteryManager.getLongProperty(
                BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER);
        assertThat(energyCounter).isAtLeast(0);
    }

    private static boolean isAsciiPrintable(String s) {
        if (s == null) {
            return true;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            // Check if the character is within the ASCII printable range (space to ~).
            if (c < 32 || c > 126) {
                return false;
            }
        }
        return true;
    }
}
