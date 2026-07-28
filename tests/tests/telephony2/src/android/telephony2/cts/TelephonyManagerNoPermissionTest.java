/*
 * Copyright (C) 2021 The Android Open Source Project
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

package android.telephony2.cts;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeNotNull;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.OutcomeReceiver;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.telephony.cts.util.TelephonyUtils;

import androidx.annotation.RequiresApi;
import androidx.test.InstrumentationRegistry;

import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/**
 * Test APIs when the package does not have READ_PHONE_STATE.
 */
public class TelephonyManagerNoPermissionTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private PackageManager mPackageManager;
    private TelephonyManager mTelephonyManager;

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        mTelephonyManager = mContext.getSystemService(TelephonyManager.class);
        mPackageManager = mContext.getPackageManager();
    }

    @After
    public void tearDown() throws Exception {
        TelephonyUtils.resetCompatCommand(InstrumentationRegistry.getInstrumentation(),
                TelephonyUtils.CTS_APP_PACKAGE2,
                TelephonyUtils.ENABLE_GET_CALL_STATE_PERMISSION_PROTECTION_STRING);
    }

    @Test
    public void testGetCallState_redirectToTelecom() throws Exception {
        assumeTrue(mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY));

        TelephonyUtils.enableCompatCommand(InstrumentationRegistry.getInstrumentation(),
                TelephonyUtils.CTS_APP_PACKAGE2,
                TelephonyUtils.ENABLE_GET_CALL_STATE_PERMISSION_PROTECTION_STRING);

        long timeoutMillis = 1000;
        long startTime = SystemClock.elapsedRealtime();
        boolean threwException = false;
        while (SystemClock.elapsedRealtime() - startTime < timeoutMillis) {
            try {
                mTelephonyManager.getCallState();
                SystemClock.sleep(100);
            } catch (SecurityException e) {
                threwException = true;
                break;
            }
        }
        if (!threwException) {
            fail("TelephonyManager#getCallState must require READ_PHONE_STATE if "
                    + "TelecomManager#ENABLE_GET_CALL_STATE_PERMISSION_PROTECTION is enabled.");
        }
    }

    @Test
    public void testGetCallStateForSubscription() throws Exception {
        assumeTrue(mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY));

        TelephonyUtils.enableCompatCommand(InstrumentationRegistry.getInstrumentation(),
                TelephonyUtils.CTS_APP_PACKAGE2,
                TelephonyUtils.ENABLE_GET_CALL_STATE_PERMISSION_PROTECTION_STRING);

        long timeoutMillis = 1000;
        long startTime = SystemClock.elapsedRealtime();
        boolean threwException = false;
        while (SystemClock.elapsedRealtime() - startTime < timeoutMillis) {
            try {
                mTelephonyManager.getCallStateForSubscription();
                SystemClock.sleep(100);
            } catch (SecurityException e) {
                threwException = true;
                break;
            }
        }
        if (!threwException) {
            fail("TelephonyManager#getCallStateForSubscription must require READ_PHONE_STATE "
                    + "if TelecomManager#ENABLE_GET_CALL_STATE_PERMISSION_PROTECTION is "
                    + "enabled.");
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_MACRO_BASED_OPPORTUNISTIC_NETWORKS)
    @Test
    public void testIsMultiSimSupported() throws Exception {
        assumeTrue(mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY));

        assertThrows(SecurityException.class, () -> mTelephonyManager.isMultiSimSupported());
    }

    @Test
    public void testIsModemEnabledForSlot() throws Exception {
        assumeTrue(mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY));

        assertThrows(SecurityException.class, () -> mTelephonyManager.isModemEnabledForSlot(0));
    }

    /** Tests that a SecurityException is thrown when trying to access UiccCardsInfo. */
    @Test
    public void testGetUiccCardsInfoException() {
        assumeTrue(mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_SUBSCRIPTION));

        assertThrows(SecurityException.class, () -> mTelephonyManager.getUiccCardsInfo());
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    @Test
    public void getCarrierRestrictionRules_SecurityException() {
        try {
            assumeNotNull(mTelephonyManager.getCarrierRestrictionRules());
            mTelephonyManager.getCarrierRestrictionRules();
            fail();
        } catch (SecurityException se) {
            // expected
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_REQUEST_SIGNAL_STRENGTH)
    @Test
    public void testSignalStrengthRequiresReadPhoneState() throws Exception {
        assumeTrue(mPackageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS));
        assertThrows(
                SecurityException.class,
                () -> {
                    mTelephonyManager.requestSignalStrengthUpdate(
                            Runnable::run,
                            new OutcomeReceiver<SignalStrength, Exception>() {
                                @Override
                                public void onResult(SignalStrength ignored) {}

                                @Override
                                public void onError(Exception e) {}
                            });
                });
    }
}
