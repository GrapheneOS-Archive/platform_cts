/*
 * Copyright (C) 2022 The Android Open Source Project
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

package android.bluetooth.cts;

import static android.Manifest.permission.BLUETOOTH_CONNECT;
import static android.Manifest.permission.BLUETOOTH_PRIVILEGED;
import static android.bluetooth.BluetoothStatusCodes.FEATURE_SUPPORTED;
import static android.bluetooth.le.DistanceMeasurementResult.NADM_ATTACK_IS_VERY_UNLIKELY;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.DistanceMeasurementResult;
import android.bluetooth.test_utils.BlockingBluetoothAdapter;
import android.bluetooth.test_utils.TestUtil;
import android.content.Context;
import android.os.Build;
import android.os.Parcel;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.bluetooth.flags.Flags;
import com.android.compatibility.common.util.ApiLevelUtil;
import com.android.compatibility.common.util.CddTest;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class DistanceMeasurementResultTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private final BluetoothAdapter mAdapter = BlockingBluetoothAdapter.getAdapter();
    private final Context mContext = InstrumentationRegistry.getInstrumentation().getContext();

    @Before
    public void setUp() {
        Assume.assumeTrue(ApiLevelUtil.isAtLeast(Build.VERSION_CODES.TIRAMISU));
        Assume.assumeTrue(TestUtil.isBleSupported(mContext));
        assertThat(BlockingBluetoothAdapter.enable()).isTrue();
        TestUtil.adoptPermissionAsShellUid(BLUETOOTH_CONNECT, BLUETOOTH_PRIVILEGED);
        Assume.assumeTrue(mAdapter.isDistanceMeasurementSupported() == FEATURE_SUPPORTED);
    }

    @After
    public void tearDown() {
        TestUtil.dropPermissionAsShellUid();
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void createFromParcel() {
        final Parcel parcel = Parcel.obtain();
        try {
            DistanceMeasurementResult result =
                    new DistanceMeasurementResult.Builder(121.0, 120.0)
                            .setAzimuthAngle(90)
                            .setErrorAzimuthAngle(45)
                            .setAltitudeAngle(60)
                            .setErrorAltitudeAngle(30)
                            .build();
            result.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            DistanceMeasurementResult resultFromParcel =
                    DistanceMeasurementResult.CREATOR.createFromParcel(parcel);
            assertResultEquals(result, resultFromParcel);
        } finally {
            parcel.recycle();
        }
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetResultMeters() {
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0).build();
        assertThat(result.getResultMeters()).isEqualTo(121.0);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetErrorMeters() {
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0).build();
        assertThat(result.getErrorMeters()).isEqualTo(120.0);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetAzimuthAngle() {
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0).setAzimuthAngle(60).build();
        assertThat(result.getAzimuthAngle()).isEqualTo(60.0);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetErrorAzimuthAngle() {
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0)
                        .setErrorAzimuthAngle(60)
                        .build();
        assertThat(result.getErrorAzimuthAngle()).isEqualTo(60.0);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetAltitudeAngle() {
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0).setAltitudeAngle(60).build();
        assertThat(result.getAltitudeAngle()).isEqualTo(60.0);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetErrorAltitudeAngle() {
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0)
                        .setErrorAltitudeAngle(60)
                        .build();
        assertThat(result.getErrorAltitudeAngle()).isEqualTo(60.0);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetDelaySpreadMeters() {
        DistanceMeasurementResult.Builder builder =
                new DistanceMeasurementResult.Builder(121.0, 120.0);
        assertThrows(IllegalArgumentException.class, () -> builder.setDelaySpreadMeters(-1));
        DistanceMeasurementResult result = builder.setDelaySpreadMeters(60).build();
        assertThat(result.getDelaySpreadMeters()).isEqualTo(60.0);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetConfidenceLevel() {
        DistanceMeasurementResult.Builder builder =
                new DistanceMeasurementResult.Builder(121.0, 120.0);
        assertThrows(IllegalArgumentException.class, () -> builder.setConfidenceLevel(101));
        DistanceMeasurementResult result = builder.setConfidenceLevel(0.5).build();
        assertThat(result.getConfidenceLevel()).isEqualTo(0.5);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetDetectedAttackLevel() {
        DistanceMeasurementResult.Builder builder =
                new DistanceMeasurementResult.Builder(121.0, 120.0);
        assertThrows(IllegalArgumentException.class, () -> builder.setDetectedAttackLevel(60));
        DistanceMeasurementResult result =
                builder.setDetectedAttackLevel(NADM_ATTACK_IS_VERY_UNLIKELY).build();
        assertThat(result.getDetectedAttackLevel()).isEqualTo(NADM_ATTACK_IS_VERY_UNLIKELY);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetVelocityMetersPerSecond() {
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0)
                        .setVelocityMetersPerSecond(60)
                        .build();
        assertThat(result.getVelocityMetersPerSecond()).isEqualTo(60.0);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void setGetMeasurementTimestampNanos() {
        long timestamp = SystemClock.elapsedRealtimeNanos();
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0)
                        .setMeasurementTimestampNanos(timestamp)
                        .build();
        assertThat(result.getMeasurementTimestampNanos()).isEqualTo(timestamp);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_INCLUDE_POWER_AND_RSSI_IN_DISTANCE_MEASUREMENT_RESULT)
    public void setGetRemoteTxPower() {
        int remoteTxPowerDbm = -10;
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0)
                        .setRemoteTxPowerDbm(remoteTxPowerDbm)
                        .build();
        assertThat(result.getRemoteTxPowerDbm()).isEqualTo(remoteTxPowerDbm);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_INCLUDE_POWER_AND_RSSI_IN_DISTANCE_MEASUREMENT_RESULT)
    public void setGetRssiDbm() {
        int rssiDbm = -20;
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(121.0, 120.0).setRssiDbm(rssiDbm).build();
        assertThat(result.getRssiDbm()).isEqualTo(rssiDbm);
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void readWriteParcelForCs() {
        Parcel parcel = Parcel.obtain();
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(10.0, 5.0)
                        .setDelaySpreadMeters(20)
                        .setConfidenceLevel(0.5)
                        .setDetectedAttackLevel(NADM_ATTACK_IS_VERY_UNLIKELY)
                        .setVelocityMetersPerSecond(30)
                        .build();
        result.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        DistanceMeasurementResult resultFromParcel =
                DistanceMeasurementResult.CREATOR.createFromParcel(parcel);
        assertThat(resultFromParcel.getDelaySpreadMeters())
                .isEqualTo(result.getDelaySpreadMeters());
        assertThat(resultFromParcel.getConfidenceLevel()).isEqualTo(result.getConfidenceLevel());
        assertThat(resultFromParcel.getDetectedAttackLevel())
                .isEqualTo(result.getDetectedAttackLevel());
        assertThat(resultFromParcel.getVelocityMetersPerSecond())
                .isEqualTo(result.getVelocityMetersPerSecond());
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void readWriteParcelForCsMeasurementTimestamp() {
        Parcel parcel = Parcel.obtain();
        long timestamp = SystemClock.elapsedRealtimeNanos();
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(10.0, 5.0)
                        .setMeasurementTimestampNanos(timestamp)
                        .build();
        result.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        DistanceMeasurementResult resultFromParcel =
                DistanceMeasurementResult.CREATOR.createFromParcel(parcel);
        assertThat(resultFromParcel.getMeasurementTimestampNanos())
                .isEqualTo(result.getMeasurementTimestampNanos());
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_INCLUDE_POWER_AND_RSSI_IN_DISTANCE_MEASUREMENT_RESULT)
    public void readWriteParcelForCsMeasurementTxPowerDbmAndReflectorRssiDbm() {
        int remoteTxPowerDbm = -10;
        int reflectorRssiDbm = -20;
        Parcel parcel = Parcel.obtain();
        DistanceMeasurementResult result =
                new DistanceMeasurementResult.Builder(10.0, 5.0)
                        .setRemoteTxPowerDbm(remoteTxPowerDbm)
                        .setRssiDbm(reflectorRssiDbm)
                        .build();
        result.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        DistanceMeasurementResult resultFromParcel =
                DistanceMeasurementResult.CREATOR.createFromParcel(parcel);
        assertThat(resultFromParcel.getRemoteTxPowerDbm()).isEqualTo(result.getRemoteTxPowerDbm());
        assertThat(resultFromParcel.getRssiDbm()).isEqualTo(result.getRssiDbm());
    }

    @CddTest(requirements = {"7.4.3/C-2-1"})
    @Test
    public void illegalArgument() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new DistanceMeasurementResult.Builder(-1.0, 0.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new DistanceMeasurementResult.Builder(10.0, -1.0));
        DistanceMeasurementResult.Builder result = new DistanceMeasurementResult.Builder(10.0, 5.0);
        assertThrows(IllegalArgumentException.class, () -> result.setAzimuthAngle(380));
        assertThrows(IllegalArgumentException.class, () -> result.setErrorAzimuthAngle(380));
        assertThrows(IllegalArgumentException.class, () -> result.setAltitudeAngle(180));
        assertThrows(IllegalArgumentException.class, () -> result.setErrorAltitudeAngle(181));
    }

    private void assertResultEquals(DistanceMeasurementResult p, DistanceMeasurementResult other) {
        assertThat(p).isNotNull();
        assertThat(other).isNotNull();

        assertThat(p.getResultMeters()).isEqualTo(other.getResultMeters());
        assertThat(p.getErrorMeters()).isEqualTo(other.getErrorMeters());
        assertThat(p.getAzimuthAngle()).isEqualTo(other.getAzimuthAngle());
        assertThat(p.getErrorAzimuthAngle()).isEqualTo(other.getErrorAzimuthAngle());
        assertThat(p.getAltitudeAngle()).isEqualTo(other.getAltitudeAngle());
        assertThat(p.getErrorAltitudeAngle()).isEqualTo(other.getErrorAltitudeAngle());
    }
}
