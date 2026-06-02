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

package android.net.wifi.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.net.wifi.WifiSignalPollResults;
import android.os.Build;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.filters.SmallTest;

import com.android.wifi.flags.Flags;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/** CTS tests for {@link WifiSignalPollResults}. */
@SmallTest
@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled(Flags.FLAG_WIFICOND_REPLACEMENT_APIS)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA, codeName = "Baklava")
public class WifiSignalPollResultsTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final int MIN_RSSI = -127;

    /**
     * Create a WifiSignalPollResults from parcel data. This is necessary since
     * WifiSignalPollResults does not expose a constructor as part of its API.
     */
    private WifiSignalPollResults createFromParcelData(int bestLinkId, int[][] entriesData) {
        Parcel parcel = Parcel.obtain();
        try {
            parcel.writeInt(bestLinkId);
            parcel.writeInt(entriesData.length);
            for (int[] entry : entriesData) {
                parcel.writeInt(entry[0]); // linkId
                parcel.writeInt(entry[1]); // currentRssiDbm
                parcel.writeInt(entry[2]); // txBitrateMbps
                parcel.writeInt(entry[3]); // rxBitrateMbps
                parcel.writeInt(entry[4]); // frequencyMHz
            }
            parcel.setDataPosition(0);
            return WifiSignalPollResults.CREATOR.createFromParcel(parcel);
        } finally {
            parcel.recycle();
        }
    }

    @Test
    public void testGetters_SingleLink() {
        int[][] entriesData = new int[][] {{1, -60, 120, 240, 5240}};
        WifiSignalPollResults results = createFromParcelData(1, entriesData);

        // Default getters return values of the best link (link 1)
        assertEquals(-60, results.getRssiDbm());
        assertEquals(120, results.getTxLinkSpeedMbps());
        assertEquals(240, results.getRxLinkSpeedMbps());
        assertEquals(5240, results.getFrequencyMhz());

        // Specific link getters
        assertEquals(-60, results.getRssiDbm(1));
        assertEquals(120, results.getTxLinkSpeedMbps(1));
        assertEquals(240, results.getRxLinkSpeedMbps(1));
        assertEquals(5240, results.getFrequencyMhz(1));
        assertTrue(results.isAvailable(1));

        // Missing link getters return default values
        assertEquals(MIN_RSSI, results.getRssiDbm(2));
        assertEquals(0, results.getTxLinkSpeedMbps(2));
        assertEquals(0, results.getRxLinkSpeedMbps(2));
        assertEquals(0, results.getFrequencyMhz(2));
        assertFalse(results.isAvailable(2));
    }

    @Test
    public void testGetters_MultiLink() {
        int[][] entriesData =
                new int[][] {
                    {1, -65 /* Worse RSSI */, 120, 240, 5240},
                    {2, -50 /* Better RSSI */, 600, 800, 5745}
                };
        // Mock best link as link 2
        WifiSignalPollResults results = createFromParcelData(2, entriesData);

        // Default getters return values of the best link (link 2)
        assertEquals(-50, results.getRssiDbm());
        assertEquals(600, results.getTxLinkSpeedMbps());
        assertEquals(800, results.getRxLinkSpeedMbps());
        assertEquals(5745, results.getFrequencyMhz());

        // Link 1 getters
        assertEquals(-65, results.getRssiDbm(1));
        assertEquals(120, results.getTxLinkSpeedMbps(1));
        assertEquals(240, results.getRxLinkSpeedMbps(1));
        assertEquals(5240, results.getFrequencyMhz(1));
        assertTrue(results.isAvailable(1));

        // Link 2 getters
        assertEquals(-50, results.getRssiDbm(2));
        assertEquals(600, results.getTxLinkSpeedMbps(2));
        assertEquals(800, results.getRxLinkSpeedMbps(2));
        assertEquals(5745, results.getFrequencyMhz(2));
        assertTrue(results.isAvailable(2));
    }

    @Test
    public void testEqualsAndHashCode() {
        int[][] entriesData1 =
                new int[][] {
                    {1, -65, 120, 240, 5240},
                    {2, -50, 600, 800, 5745}
                };
        int[][] entriesData2 =
                new int[][] {
                    {1, -65, 120, 240, 5240},
                    {2, -50, 600, 800, 5745}
                };
        int[][] entriesData3 =
                new int[][] {
                    {1, -65, 120, 240, 5240},
                    {2, -55, 600, 800, 5745} // Different RSSI on link 2
                };

        WifiSignalPollResults results1 = createFromParcelData(2, entriesData1);
        WifiSignalPollResults results2 = createFromParcelData(2, entriesData2);
        WifiSignalPollResults results3 = createFromParcelData(2, entriesData3);

        assertEquals(results1, results2);
        assertEquals(results1.hashCode(), results2.hashCode());

        assertFalse(results1.equals(results3));
    }

    @Test
    public void testParcelableWriteAndRead() {
        int[][] entriesData =
                new int[][] {
                    {1, -65, 120, 240, 5240},
                    {2, -50, 600, 800, 5745}
                };
        WifiSignalPollResults resultsOriginal = createFromParcelData(2, entriesData);

        Parcel parcel = Parcel.obtain();
        try {
            resultsOriginal.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            WifiSignalPollResults resultsCreated =
                    WifiSignalPollResults.CREATOR.createFromParcel(parcel);
            assertEquals(resultsOriginal, resultsCreated);
        } finally {
            parcel.recycle();
        }
    }
}
