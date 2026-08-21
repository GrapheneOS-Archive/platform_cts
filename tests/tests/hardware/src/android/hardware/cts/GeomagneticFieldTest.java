/*
 * Copyright (C) 2009 The Android Open Source Project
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

package android.hardware.cts;

import static org.junit.Assert.assertEquals;

import android.hardware.GeomagneticField;
import android.hardware.flags.Flags;
import android.platform.test.annotations.Presubmit;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Calendar;
import java.util.TimeZone;

@RunWith(AndroidJUnit4.class)
public class GeomagneticFieldTest {
    private static final float DECLINATION_THRESHOLD = 0.01f;
    private static final float INCLINATION_THRESHOLD = 0.01f;
    private static final float FIELD_STRENGTH_THRESHOLD = 1;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @Presubmit
    @RequiresFlagsDisabled(Flags.FLAG_UPDATE_WMM_2025)
    public void testGeomagneticField_wmm2020() {
        // Reference values calculated from NOAA online calculator for WMM 2020
        // https://www.ngdc.noaa.gov/geomag-web/#igrfwmm
        // Mountain View, CA, USA on 2022/1/1
        assertMagneticField(37.386f, -122.083f, 32f, 2022, Calendar.JANUARY, 1,
                13.0859f, 60.9203f, 47672.9f);
        // Chengdu, China on 2022/8/8
        assertMagneticField(30.658f, 103.935f, 500f, 2022, Calendar.AUGUST, 8,
                -2.4528f, 48.3264f, 51119.6f);
        // Sao Paulo, Brazil on 2023/12/25
        assertMagneticField(-23.682f, -46.875f, 760f, 2023, Calendar.DECEMBER, 25,
                -21.7186f, -40.0321f, 22830.8f);
        // Boston, MA, USA on 2024/2/10
        assertMagneticField(42.313f, -71.127f, 43f, 2024, Calendar.FEBRUARY, 10,
                -14.0899f, 66.3987f, 51413.4f);
        // Cape Town, South Africa on 2024/5/1
        assertMagneticField(-33.913f, 18.095f, 100f, 2024, Calendar.MAY, 1,
                -25.7008f, -65.1060f, 25053.5f);
        // Sydney, Australia on 2024/12/31
        assertMagneticField(-33.847f, 150.791f, 19f, 2024, Calendar.DECEMBER, 31,
                12.6845f, -64.4769f, 57114.9f);
    }

    @Test
    @Presubmit
    @RequiresFlagsEnabled(Flags.FLAG_UPDATE_WMM_2025)
    public void testGeomagneticField_wmm2025() {
        // Reference values calculated from NOAA online calculator for WMM 2025
        // https://www.ngdc.noaa.gov/geomag-web/#igrfwmm
        // Mountain View, CA, USA on 2025/1/1
        assertMagneticField(
                37.386f, -122.083f, 32f, 2025, Calendar.JANUARY, 1, 12.8571f, 60.8349f, 47352.5f);
        // Chengdu, China on 2025/8/8
        assertMagneticField(
                30.658f, 103.935f, 500f, 2025, Calendar.AUGUST, 8, -2.4091f, 48.4406f, 51196.3f);
        // Sao Paulo, Brazil on 2026/12/25
        assertMagneticField(
                -23.682f,
                -46.875f,
                760f,
                2026,
                Calendar.DECEMBER,
                25,
                -21.7929f,
                -40.8925f,
                22751.1f);
        // Boston, MA, USA on 2027/2/10
        assertMagneticField(
                42.313f, -71.127f, 43f, 2027, Calendar.FEBRUARY, 10, -13.8721f, 66.1092f, 51086.4f);
        // Cape Town, South Africa on 2027/5/1
        assertMagneticField(
                -33.913f, 18.095f, 100f, 2027, Calendar.MAY, 1, -26.7529f, -64.6053f, 24890.0f);
        // Sydney, Australia on 2027/12/31
        assertMagneticField(
                -33.847f,
                150.791f,
                19f,
                2027,
                Calendar.DECEMBER,
                31,
                12.6936f,
                -64.4361f,
                57012.7f);
    }

    private void assertMagneticField(float lat, float lon, float altitude, int year, int month,
                                     int day, float dec, float inc, float strength) {
        long time = new Calendar.Builder()
                .setDate(year, month, day)
                .setTimeZone(TimeZone.getTimeZone("UTC"))
                .build()
                .getTimeInMillis();

        GeomagneticField field = new GeomagneticField(lat, lon, altitude, time);
        assertEquals(dec, field.getDeclination(), DECLINATION_THRESHOLD);
        assertEquals(inc, field.getInclination(), INCLINATION_THRESHOLD);
        assertEquals(strength, field.getFieldStrength(), FIELD_STRENGTH_THRESHOLD);
        float horizontalFieldStrengthNanoTesla = (float) (
                Math.cos(Math.toRadians(inc)) * strength);
        assertEquals(horizontalFieldStrengthNanoTesla, field.getHorizontalStrength(),
                FIELD_STRENGTH_THRESHOLD);
        float verticalFieldStrengthNanoTesla = (float) (Math.sin(Math.toRadians(inc)) * strength);
        assertEquals(verticalFieldStrengthNanoTesla, field.getZ(), FIELD_STRENGTH_THRESHOLD);
        float declinationDegree = (float) (
                Math.toDegrees(Math.atan2(field.getY(), field.getX())));
        assertEquals(dec, declinationDegree, DECLINATION_THRESHOLD);
        assertEquals(horizontalFieldStrengthNanoTesla,
                Math.sqrt(field.getX() * field.getX() + field.getY() * field.getY()),
                FIELD_STRENGTH_THRESHOLD);
    }
}
