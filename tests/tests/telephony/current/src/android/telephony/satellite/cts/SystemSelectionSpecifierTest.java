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

package android.telephony.satellite.cts;

import static com.google.common.truth.Truth.assertThat;

import android.os.Parcel;
import android.telephony.satellite.EarfcnRange;
import android.telephony.satellite.SatelliteInfo;
import android.telephony.satellite.SatellitePosition;
import android.telephony.satellite.SystemSelectionSpecifier;

import org.junit.Test;

import java.util.List;
import java.util.UUID;

public class SystemSelectionSpecifierTest {
    private static final String MCC_MNC = "90198";
    private static final int[] BANDS = new int[]{255, 256};
    private static final int[] EARFCNS = new int[]{1000, 2000};
    private static final int[] TAG_IDS = new int[]{1, 2};
    private static final String ICC_ID = "8901260123456789012";
    private static final String[] MCC_MNCS = new String[]{"90198", "310260"};

    private static final SatelliteInfo SATELLITE_INFO = new SatelliteInfo(
            UUID.fromString("568b9842-554a-4efb-a4f3-1ce79832cbfe"),
            new SatellitePosition(90.0, 10.0),
            List.of(259, 260),
            List.of(new EarfcnRange(3000, 4300)));

    @Test
    public void testBuilderAndGetters() {
        SystemSelectionSpecifier specifier = new SystemSelectionSpecifier.Builder()
                .setMccMnc(MCC_MNC)
                .setBands(BANDS)
                .setEarfcns(EARFCNS)
                .setSatelliteInfos(List.of(SATELLITE_INFO))
                .setTagIds(TAG_IDS)
                .setIccId(ICC_ID)
                .setMccMncs(MCC_MNCS)
                .build();

        assertThat(specifier.getMccMnc()).isEqualTo(MCC_MNC);
        assertThat(specifier.getBands()).isEqualTo(BANDS);
        assertThat(specifier.getEarfcns()).isEqualTo(EARFCNS);
        assertThat(specifier.getSatelliteInfos()).isEqualTo(List.of(SATELLITE_INFO));
        assertThat(specifier.getTagIds()).isEqualTo(TAG_IDS);
        assertThat(specifier.getIccId()).isEqualTo(ICC_ID);
        assertThat(specifier.getMccMncs()).isEqualTo(MCC_MNCS);
    }

    @Test
    public void testParcel() {
        SystemSelectionSpecifier original = new SystemSelectionSpecifier.Builder()
                .setMccMnc(MCC_MNC)
                .setBands(BANDS)
                .setEarfcns(EARFCNS)
                .setSatelliteInfos(List.of(SATELLITE_INFO))
                .setTagIds(TAG_IDS)
                .setIccId(ICC_ID)
                .setMccMncs(MCC_MNCS)
                .build();

        Parcel parcel = Parcel.obtain();
        original.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        SystemSelectionSpecifier fromParcel =
                SystemSelectionSpecifier.CREATOR.createFromParcel(parcel);
        parcel.recycle();

        assertThat(fromParcel).isEqualTo(original);
        assertThat(fromParcel.getMccMnc()).isEqualTo(MCC_MNC);
        assertThat(fromParcel.getBands()).isEqualTo(BANDS);
        assertThat(fromParcel.getEarfcns()).isEqualTo(EARFCNS);
        assertThat(fromParcel.getSatelliteInfos()).isEqualTo(List.of(SATELLITE_INFO));
        assertThat(fromParcel.getTagIds()).isEqualTo(TAG_IDS);
        assertThat(fromParcel.getIccId()).isEqualTo(ICC_ID);
        assertThat(fromParcel.getMccMncs()).isEqualTo(MCC_MNCS);
    }

    @Test
    public void testEqualsAndHashCode() {
        SystemSelectionSpecifier specifier1 = new SystemSelectionSpecifier.Builder()
                .setMccMnc(MCC_MNC)
                .setBands(BANDS)
                .setEarfcns(EARFCNS)
                .setSatelliteInfos(List.of(SATELLITE_INFO))
                .setTagIds(TAG_IDS)
                .setIccId(ICC_ID)
                .setMccMncs(MCC_MNCS)
                .build();

        SystemSelectionSpecifier specifier2 = new SystemSelectionSpecifier.Builder()
                .setMccMnc(MCC_MNC)
                .setBands(BANDS)
                .setEarfcns(EARFCNS)
                .setSatelliteInfos(List.of(SATELLITE_INFO))
                .setTagIds(TAG_IDS)
                .setIccId(ICC_ID)
                .setMccMncs(MCC_MNCS)
                .build();

        assertThat(specifier1).isEqualTo(specifier2);
        assertThat(specifier1.hashCode()).isEqualTo(specifier2.hashCode());
    }
}

