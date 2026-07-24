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

package android.telephony.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.pm.PackageManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;

import androidx.test.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Test;

public class SubscriptionInfoTest {

    @Before
    public void setUp() {
        PackageManager pm = InstrumentationRegistry.getContext().getPackageManager();
        assumeTrue(pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY));
    }

    @Test
    public void testIsActive_mepRules() {
        SubscriptionInfo embeddedNoPort = new SubscriptionInfo.Builder()
                .setSimSlotIndex(0)
                .setEmbedded(true)
                .setPortIndex(TelephonyManager.INVALID_PORT_INDEX)
                .build();
        assertFalse(embeddedNoPort.isActive());

        SubscriptionInfo embeddedWithPort = new SubscriptionInfo.Builder()
                .setSimSlotIndex(0)
                .setEmbedded(true)
                .setPortIndex(0)
                .build();
        assertTrue(embeddedWithPort.isActive());

        SubscriptionInfo physicalNoPort = new SubscriptionInfo.Builder()
                .setSimSlotIndex(0)
                .setEmbedded(false)
                .setPortIndex(TelephonyManager.INVALID_PORT_INDEX)
                .build();
        assertTrue(physicalNoPort.isActive());

        SubscriptionInfo remoteSim = new SubscriptionInfo.Builder()
                .setSimSlotIndex(SubscriptionManager.INVALID_SIM_SLOT_INDEX)
                .setType(SubscriptionManager.SUBSCRIPTION_TYPE_REMOTE_SIM)
                .build();
        assertTrue(remoteSim.isActive());
    }

    @Test
    public void testParcelUnparcel() {
        SubscriptionInfo info = new SubscriptionInfo.Builder()
                .setId(101)
                .setIccId("8901234567890123456")
                .setSimSlotIndex(1)
                .setDisplayName("Test Display Name 1")
                .setCarrierName("Test Carrier Name 1")
                .setDisplayNameSource(SubscriptionManager.NAME_SOURCE_CARRIER_ID)
                .setIconTint(255)
                .setNumber("12345")
                .setDataRoaming(SubscriptionManager.DATA_ROAMING_DISABLE)
                .setMcc("123")
                .setMnc("456")
                .setCountryIso("us")
                .setEmbedded(true)
                .setPortIndex(2)
                .build();

        android.os.Parcel p = android.os.Parcel.obtain();
        try {
            info.writeToParcel(p, 0);
            p.setDataPosition(0);
            SubscriptionInfo copy = SubscriptionInfo.CREATOR.createFromParcel(p);
            assertEquals(info, copy);
        } finally {
            p.recycle();
        }
    }

    @Test
    public void testSubProperties() {
        SubscriptionInfo info = new SubscriptionInfo.Builder()
                .setId(102)
                .setSimSlotIndex(3)
                .setDisplayName("Test Display Name 2")
                .setCarrierName("Test Carrier Name 2")
                .setCountryIso("us")
                .setEmbedded(true)
                .setPortIndex(4)
                .build();

        assertEquals(102, info.getSubscriptionId());
        assertEquals(3, info.getSimSlotIndex());
        assertEquals("Test Display Name 2", info.getDisplayName().toString());
        assertEquals("Test Carrier Name 2", info.getCarrierName().toString());
        assertEquals("us", info.getCountryIso());
        assertTrue(info.isEmbedded());
        assertEquals(4, info.getPortIndex());
    }

    @Test
    public void testEquals() {
        SubscriptionInfo base = new SubscriptionInfo.Builder()
                .setId(103)
                .setSimSlotIndex(0)
                .setDisplayName("Test Carrier A")
                .build();

        SubscriptionInfo copy = new SubscriptionInfo.Builder(base).build();
        SubscriptionInfo differentName = new SubscriptionInfo.Builder(base)
                .setDisplayName("Test Carrier B")
                .build();

        assertEquals(base, copy);
        assertNotEquals(base, differentName);
    }
}
