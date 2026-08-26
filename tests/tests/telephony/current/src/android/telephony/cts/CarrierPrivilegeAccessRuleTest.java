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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;

import android.os.BadParcelableException;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.CarrierPrivilegeAccessRule;
import android.telephony.UiccAccessRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.internal.telephony.flags.Flags;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;

@RunWith(AndroidJUnit4.class)
public class CarrierPrivilegeAccessRuleTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    // Reusing test constants
    private static final byte[] CERT_HASH = {1 << 4 | 2, 3 << 4 | 4};
    private static final String PACKAGE_NAME = "com.example.test";
    private static final long ACCESS_TYPE = 1;

    private static final UiccAccessRule TEST_UICC_RULE =
            new UiccAccessRule(CERT_HASH, PACKAGE_NAME, ACCESS_TYPE);

    @Test
    @SmallTest
    @RequiresFlagsEnabled(Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    public void testCarrierPrivilegeAccessRule_CreationAndGetters() {
        int[] expectedSegments =
                new int[] {
                    CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS,
                    CarrierPrivilegeAccessRule.SEGMENT_READ_MESSAGE_GROUP
                };

        CarrierPrivilegeAccessRule rule =
                new CarrierPrivilegeAccessRule(TEST_UICC_RULE, expectedSegments);

        assertEquals(TEST_UICC_RULE, rule.getUiccAccessRule());
        assertArrayEquals(expectedSegments, rule.getSegments());

        // Verify null checks in constructor
        assertThrows(
                NullPointerException.class,
                () -> new CarrierPrivilegeAccessRule(null, expectedSegments));
        assertThrows(
                NullPointerException.class,
                () -> new CarrierPrivilegeAccessRule(TEST_UICC_RULE, null));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CarrierPrivilegeAccessRule(TEST_UICC_RULE, new int[] {-1}));

        // Verify immutability of the returned segments array
        int[] returnedSegments = rule.getSegments();
        returnedSegments[0] = CarrierPrivilegeAccessRule.SEGMENT_EMERGENCY;
        assertArrayEquals(expectedSegments, rule.getSegments());
    }

    @Test
    @SmallTest
    @RequiresFlagsEnabled(Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    public void testCarrierPrivilegeAccessRule_Parcelable() {
        int[] segments = new int[] {CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS};
        CarrierPrivilegeAccessRule rule = new CarrierPrivilegeAccessRule(TEST_UICC_RULE, segments);

        Parcel parcel = Parcel.obtain();
        rule.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);

        CarrierPrivilegeAccessRule fromParcel =
                CarrierPrivilegeAccessRule.CREATOR.createFromParcel(parcel);

        assertEquals(rule, fromParcel);
        assertEquals(0, rule.describeContents());
        parcel.recycle();
    }

    @Test
    @SmallTest
    @RequiresFlagsEnabled(Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    public void testCarrierPrivilegeAccessRule_EqualsAndHashCode() {
        int[] segments1 = new int[] {CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS};
        CarrierPrivilegeAccessRule rule1 =
                new CarrierPrivilegeAccessRule(TEST_UICC_RULE, segments1);

        int[] segments2 = new int[] {CarrierPrivilegeAccessRule.SEGMENT_READ_DEVICE_IDENTIFIERS};
        CarrierPrivilegeAccessRule rule2 =
                new CarrierPrivilegeAccessRule(TEST_UICC_RULE, segments2);

        int[] segments3 = new int[] {CarrierPrivilegeAccessRule.SEGMENT_READ_MESSAGE_GROUP};
        CarrierPrivilegeAccessRule rule3 =
                new CarrierPrivilegeAccessRule(TEST_UICC_RULE, segments3);

        assertEquals(rule1, rule2);
        assertEquals(rule1.hashCode(), rule2.hashCode());

        assertNotEquals(rule1, rule3);
        assertNotEquals(rule1.hashCode(), rule3.hashCode());
    }

    @Test
    @SmallTest
    @RequiresFlagsEnabled(Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    public void testCarrierPrivilegeAccessRule_canonicalizationAndEquality() {
        CarrierPrivilegeAccessRule rule1 =
                new CarrierPrivilegeAccessRule(
                        TEST_UICC_RULE,
                        new int[] {
                            CarrierPrivilegeAccessRule.SEGMENT_READ_TELEPHONY_STATE,
                            CarrierPrivilegeAccessRule.SEGMENT_READ_IMS_STATE
                        });
        CarrierPrivilegeAccessRule rule2 =
                new CarrierPrivilegeAccessRule(
                        TEST_UICC_RULE,
                        new int[] {
                            CarrierPrivilegeAccessRule.SEGMENT_READ_IMS_STATE,
                            CarrierPrivilegeAccessRule.SEGMENT_READ_TELEPHONY_STATE
                        });
        CarrierPrivilegeAccessRule rule3 =
                new CarrierPrivilegeAccessRule(
                        TEST_UICC_RULE,
                        new int[] {
                            CarrierPrivilegeAccessRule.SEGMENT_READ_IMS_STATE,
                            CarrierPrivilegeAccessRule.SEGMENT_READ_TELEPHONY_STATE,
                            CarrierPrivilegeAccessRule.SEGMENT_READ_IMS_STATE
                        });

        assertEquals(rule1, rule2);
        assertEquals(rule2, rule3);
        assertEquals(rule1.hashCode(), rule2.hashCode());
        assertEquals(rule2.hashCode(), rule3.hashCode());
        assertArrayEquals(
                new int[] {
                    CarrierPrivilegeAccessRule.SEGMENT_READ_IMS_STATE,
                    CarrierPrivilegeAccessRule.SEGMENT_READ_TELEPHONY_STATE
                },
                rule1.getSegments());
    }

    @Test
    @SmallTest
    @RequiresFlagsEnabled(Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    public void testCarrierPrivilegeAccessRule_invalidSegmentThrows() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CarrierPrivilegeAccessRule(TEST_UICC_RULE, new int[] {-1}));
    }

    @Test
    @SmallTest
    @RequiresFlagsEnabled(Flags.FLAG_CARRIER_PRIVILEGE_SEGMENTATION)
    public void testCarrierPrivilegeAccessRule_parcelNullRuleOrInvalidSegmentThrows() {
        // Test null UiccAccessRule in parcel
        Parcel parcelWithNullRule = Parcel.obtain();
        parcelWithNullRule.writeParcelable(null, 0);
        parcelWithNullRule.writeIntArray(
                new int[] {CarrierPrivilegeAccessRule.SEGMENT_READ_TELEPHONY_STATE});
        parcelWithNullRule.setDataPosition(0);
        assertThrows(
                BadParcelableException.class,
                () -> CarrierPrivilegeAccessRule.CREATOR.createFromParcel(parcelWithNullRule));
        parcelWithNullRule.recycle();

        // Test invalid segment in parcel
        Parcel parcelWithInvalidSegment = Parcel.obtain();
        parcelWithInvalidSegment.writeParcelable(TEST_UICC_RULE, 0);
        parcelWithInvalidSegment.writeIntArray(new int[] {9999});
        parcelWithInvalidSegment.setDataPosition(0);
        assertThrows(
                BadParcelableException.class,
                () ->
                        CarrierPrivilegeAccessRule.CREATOR.createFromParcel(
                                parcelWithInvalidSegment));
        parcelWithInvalidSegment.recycle();
    }
}
