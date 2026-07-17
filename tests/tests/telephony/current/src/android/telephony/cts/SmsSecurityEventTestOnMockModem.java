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

import static android.provider.Telephony.Sms.Intents.SMS_DELIVER_ACTION;
import static android.provider.Telephony.Sms.Intents.SMS_RECEIVED_ACTION;
import static android.telephony.NetworkSecurityEvent.ALERT_CATEGORY_UNAUTH_SMS;
import static android.telephony.NetworkSecurityEvent.ALERT_STATUS_DETECTED;
import static android.telephony.ServiceState.RIL_RADIO_TECHNOLOGY_LTE;
import static android.telephony.cts.util.TelephonyUtils.hexStringToByteArray;
import static android.telephony.mockmodem.MockSimService.MOCK_SIM_PROFILE_ID_US_FI;

import static androidx.test.InstrumentationRegistry.getContext;
import static androidx.test.InstrumentationRegistry.getInstrumentation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.NetworkSecurityEvent;
import android.telephony.ServiceState;
import android.telephony.TelephonyManager;
import android.telephony.cts.util.DefaultSmsAppHelper;
import android.telephony.cts.util.TelephonyUtils;
import android.telephony.mockmodem.MockModemManager;
import android.util.Log;

import com.android.internal.telephony.flags.Flags;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;

import java.util.concurrent.TimeUnit;

public class SmsSecurityEventTestOnMockModem {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TAG = "SmsSecurityEventTestOnMockModem";
    private static final long TIMEOUT_MS = TimeUnit.SECONDS.toMillis(10);
    private static final int SLOT_ID_0 = 0;
    private static final boolean DEBUG = !"user".equals(Build.TYPE);
    private static final int MAX_WAIT_TIME_MS = 100000;
    private static MockModemManager sMockModemManager;
    private static TelephonyManager sTelephonyManager;
    private static SmsActionReceiver sSmsActionReceiver;

    @BeforeClass
    public static void beforeAllTests() throws Exception {
        if (!DefaultSmsAppHelper.hasSms()) {
            return; // Return early to avoid expensive setup hanging on unsupported devices
        }
        final PackageManager packageManager = getInstrumentation().getContext().getPackageManager();
        assumeTrue(
                "Skipping test that requires FEATURE_TELEPHONY",
                packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY));
        sTelephonyManager =
                (TelephonyManager)
                        getInstrumentation()
                                .getContext()
                                .getSystemService(Context.TELEPHONY_SERVICE);
        try {
            sTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_RADIO);
        } catch (IllegalStateException e) {
            assumeNoException("Skipping tests because Telephony service is null", e);
        }
        try {
            MockModemManager.enforceMockModemDeveloperSetting();
        } catch (IllegalStateException ex) {
            assumeTrue("Skip on user builds", DEBUG);
            throw ex;
        }
        sMockModemManager = new MockModemManager();
        assertNotNull(sMockModemManager);
        assertTrue(sMockModemManager.connectMockModemService());
        assertTrue(sMockModemManager.insertSimCard(SLOT_ID_0, MOCK_SIM_PROFILE_ID_US_FI));
        TimeUnit.MILLISECONDS.sleep(TIMEOUT_MS);
        sMockModemManager.changeNetworkService(SLOT_ID_0, MOCK_SIM_PROFILE_ID_US_FI, true);
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.RECEIVE_RADIO_NETWORK_SECURITY_EVENT,
                        android.Manifest.permission.WRITE_DEVICE_CONFIG,
                        android.Manifest.permission.MODIFY_PHONE_STATE);
        TelephonyUtils.executeShellCommand(
                getInstrumentation(),
                "cmd appops set "
                        + getContext().getPackageName()
                        + " android:receive_radio_network_security_event allow");
        sSmsActionReceiver = new SmsActionReceiver();
        IntentFilter filter = new IntentFilter();
        filter.addAction(SMS_DELIVER_ACTION);
        filter.addAction(SMS_RECEIVED_ACTION);
        filter.addAction(
                android.provider.Telephony.Sms.Intents.ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED);
        getContext().registerReceiver(sSmsActionReceiver, filter, Context.RECEIVER_EXPORTED);
    }

    @AfterClass
    public static void afterAllTests() throws Exception {
        if (sSmsActionReceiver != null) {
            getInstrumentation().getContext().unregisterReceiver(sSmsActionReceiver);
        }
        TelephonyUtils.executeShellCommand(
                getInstrumentation(),
                "cmd appops set "
                        + getContext().getPackageName()
                        + " android:receive_radio_network_security_event default");
        getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
        if (sMockModemManager != null) {
            sMockModemManager.changeNetworkService(SLOT_ID_0, MOCK_SIM_PROFILE_ID_US_FI, false);
            assertTrue(sMockModemManager.removeSimCard(SLOT_ID_0));
            assertTrue(sMockModemManager.disconnectMockModemService());
            sMockModemManager = null;
        }
    }

    @Before
    public void setUp() throws Exception {
        DefaultSmsAppHelper.assumeMessaging();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SMS_NETWORK_SECURITY_EVENTS)
    public void testBothSmsIntentsWithSecurityEvent() throws Exception {
        DefaultSmsAppHelper.ensureDefaultSmsApp();
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.RECEIVE_RADIO_NETWORK_SECURITY_EVENT,
                        android.Manifest.permission.WRITE_DEVICE_CONFIG,
                        android.Manifest.permission.MODIFY_PHONE_STATE);
        try {
            // A sample PDU for a simple text message.
            String pdu = "07916164260220F0040B914151245584F600006060605130308A04D4F29C0E";
            // The NetworkSecurityEvent you want to send.
            NetworkSecurityEvent event =
                    new NetworkSecurityEvent(
                            ALERT_CATEGORY_UNAUTH_SMS,
                            ALERT_STATUS_DETECTED,
                            new int[] {
                                NetworkSecurityEvent.REASON_CODE_DOS_CONNECTION_SETUP_FAIL_LOOP
                            },
                            321L,
                            456,
                            789,
                            "101112",
                            RIL_RADIO_TECHNOLOGY_LTE,
                            false,
                            System.currentTimeMillis());
            android.hardware.radio.network.NetworkSecurityEvent halEvent =
                    new android.hardware.radio.network.NetworkSecurityEvent();
            halEvent.alertCategory = NetworkSecurityEvent.ALERT_CATEGORY_UNAUTH_SMS;
            halEvent.alertStatus = NetworkSecurityEvent.ALERT_STATUS_DETECTED;
            halEvent.reasonCodes =
                    new int[] {NetworkSecurityEvent.REASON_CODE_DOS_CONNECTION_SETUP_FAIL_LOOP};
            halEvent.cellId = 321L;
            halEvent.physicalCellId = 456;
            halEvent.arfcn = 789;
            halEvent.plmn = "101112";
            halEvent.rat = ServiceState.RIL_RADIO_TECHNOLOGY_LTE;
            halEvent.isEmergency = false;
            // Clear any old data from the listener
            AsyncSmsMessageListener.getInstance().clear();
            sMockModemManager.triggerSecureGsmSms(SLOT_ID_0, hexStringToByteArray(pdu), halEvent);
            // Wait for the SmsReceiver to receive the intents and populate the listener
            Intent networkSecurityEventIntent =
                    AsyncSmsMessageListener.getInstance()
                            .waitForSmsNetworkSecurityEventIntent(MAX_WAIT_TIME_MS);
            Intent deliverActionIntent =
                    AsyncSmsMessageListener.getInstance().waitForSmsDeliverIntent(MAX_WAIT_TIME_MS);
            Intent receivedActionIntent =
                    AsyncSmsMessageListener.getInstance()
                            .waitForSmsReceivedIntent(MAX_WAIT_TIME_MS);
            // Verify that all three intents were received
            assertNotNull(
                    "Did not receive ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED intent within the"
                            + " timeout.",
                    networkSecurityEventIntent);
            assertNotNull(
                    "Did not receive SMS_RECEIVED_ACTION intent within the timeout.",
                    receivedActionIntent);
            assertNotNull(
                    "Did not receive SMS_DELIVER_ACTION intent within the timeout.",
                    deliverActionIntent);
            // Verify that the intents contain the correct extras
            assertTrue(
                    "SMS_RECEIVED_ACTION intent does not contain"
                            + " EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY.",
                    receivedActionIntent.hasExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY));
            assertTrue(
                    "SMS_DELIVER_ACTION intent does not contain"
                            + " EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY.",
                    deliverActionIntent.hasExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY));
            assertTrue(
                    "ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED intent does not contain"
                            + " EXTRA_NETWORK_SECURITY_EVENT.",
                    networkSecurityEventIntent.hasExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT));
            // Verify that the received extras match the sent event
            assertEquals(
                    "Alert category from SMS_RECEIVED_ACTION does not match sent event.",
                    event.getAlertCategory(),
                    receivedActionIntent.getIntExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY, -1));
            assertEquals(
                    "Alert category from SMS_DELIVER_ACTION does not match sent event.",
                    event.getAlertCategory(),
                    deliverActionIntent.getIntExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY, -1));
            NetworkSecurityEvent receivedEventFromNetworkSecurityEvent =
                    networkSecurityEventIntent.getParcelableExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT);
            assertNotNull(
                    "NetworkSecurityEvent extra is null in"
                            + " ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED intent.",
                    receivedEventFromNetworkSecurityEvent);
            assertEquals(
                    "NetworkSecurityEvent from ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED does"
                            + " not match sent event.",
                    new NetworkSecurityEvent(
                            event.getAlertCategory(),
                            event.getAlertStatus(),
                            event.getReasonCodes(),
                            event.getCellId(),
                            event.getPhysicalCellId(),
                            event.getArfcn(),
                            event.getPlmn(),
                            event.getRat(),
                            event.isEmergency(),
                            receivedEventFromNetworkSecurityEvent.getTimestampMillis()),
                    receivedEventFromNetworkSecurityEvent);
            // Verify that the default SMS app (SMS_DELIVER_ACTION) receives the full
            // NetworkSecurityEvent
            assertTrue(
                    "SMS_DELIVER_ACTION intent does not contain EXTRA_NETWORK_SECURITY_EVENT.",
                    deliverActionIntent.hasExtra(TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT));
            NetworkSecurityEvent receivedEventFromSmsDeliver =
                    deliverActionIntent.getParcelableExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT,
                            NetworkSecurityEvent.class);
            assertNotNull(
                    "NetworkSecurityEvent extra is null in SMS_DELIVER_ACTION intent.",
                    receivedEventFromSmsDeliver);
            assertEquals(
                    "NetworkSecurityEvent from SMS_DELIVER_ACTION does not match sent event.",
                    new NetworkSecurityEvent(
                            event.getAlertCategory(),
                            event.getAlertStatus(),
                            event.getReasonCodes(),
                            event.getCellId(),
                            event.getPhysicalCellId(),
                            event.getArfcn(),
                            event.getPlmn(),
                            event.getRat(),
                            event.isEmergency(),
                            receivedEventFromSmsDeliver.getTimestampMillis()),
                    receivedEventFromSmsDeliver);

            // Verify that non-default SMS apps (SMS_RECEIVED_ACTION) DO NOT receive the full
            // NetworkSecurityEvent
            assertFalse(
                    "SMS_RECEIVED_ACTION intent contains EXTRA_NETWORK_SECURITY_EVENT "
                            + "(this must be stripped for non-default SMS apps).",
                    receivedActionIntent.hasExtra(TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT));

        } finally {
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SMS_NETWORK_SECURITY_EVENTS)
    public void testSmsIntentsWithoutSecurityEvent() throws Exception {
        DefaultSmsAppHelper.ensureDefaultSmsApp();
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.RECEIVE_RADIO_NETWORK_SECURITY_EVENT,
                        android.Manifest.permission.WRITE_DEVICE_CONFIG,
                        android.Manifest.permission.MODIFY_PHONE_STATE);
        try {
            // Clear any old data from the listener
            AsyncSmsMessageListener.getInstance().clear();
            sMockModemManager.triggerIncomingSms(SLOT_ID_0);
            // Wait for the SmsReceiver to receive the intents and populate the listener
            Intent receivedActionIntent =
                    AsyncSmsMessageListener.getInstance().waitForSmsReceivedIntent(10000);
            Intent deliverActionIntent =
                    AsyncSmsMessageListener.getInstance().waitForSmsDeliverIntent(10000);
            // Verify that both intents were received
            assertNotNull(
                    "Did not receive SMS_RECEIVED_ACTION intent within the timeout.",
                    receivedActionIntent);
            assertNotNull(
                    "Did not receive SMS_DELIVER_ACTION intent within the timeout.",
                    deliverActionIntent);
            // Verify that both intents DO NOT contain the NetworkSecurityEvent extra
            assertFalse(
                    "SMS_RECEIVED_ACTION intent contains EXTRA_NETWORK_SECURITY_EVENT.",
                    receivedActionIntent.hasExtra(TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT));
            assertFalse(
                    "SMS_DELIVER_ACTION intent contains EXTRA_NETWORK_SECURITY_EVENT.",
                    deliverActionIntent.hasExtra(TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT));
            assertFalse(
                    "SMS_RECEIVED_ACTION intent contains"
                            + " EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY.",
                    receivedActionIntent.hasExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY));
            assertFalse(
                    "SMS_DELIVER_ACTION intent contains"
                            + " EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY.",
                    deliverActionIntent.hasExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY));
        } finally {
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SMS_NETWORK_SECURITY_EVENTS)
    public void testSmsIntentsWithSecurityEventNoPermission() throws Exception {
        DefaultSmsAppHelper.ensureDefaultSmsApp();
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.WRITE_DEVICE_CONFIG,
                        android.Manifest.permission.MODIFY_PHONE_STATE);
        try {
            // A sample PDU for a simple text message.
            String pdu = "07916164260220F0040B914151245584F600006060605130308A04D4F29C0E";
            android.hardware.radio.network.NetworkSecurityEvent halEvent =
                    new android.hardware.radio.network.NetworkSecurityEvent();
            halEvent.alertCategory = NetworkSecurityEvent.ALERT_CATEGORY_UNAUTH_SMS;
            halEvent.alertStatus = NetworkSecurityEvent.ALERT_STATUS_DETECTED;
            halEvent.reasonCodes =
                    new int[] {NetworkSecurityEvent.REASON_CODE_DOS_CONNECTION_SETUP_FAIL_LOOP};
            halEvent.cellId = 321L;
            halEvent.physicalCellId = 456;
            halEvent.arfcn = 789;
            halEvent.plmn = "101112";
            halEvent.rat = ServiceState.RIL_RADIO_TECHNOLOGY_LTE;
            halEvent.isEmergency = false;

            // Clear any old data from the listener
            AsyncSmsMessageListener.getInstance().clear();
            sMockModemManager.triggerSecureGsmSms(SLOT_ID_0, hexStringToByteArray(pdu), halEvent);

            // Wait for the SmsReceiver to receive the intents and populate the listener.
            // Since we expect networkSecurityEventIntent to be null (not received), we wait 2
            // seconds.
            Intent networkSecurityEventIntent =
                    AsyncSmsMessageListener.getInstance()
                            .waitForSmsNetworkSecurityEventIntent(2000);
            Intent deliverActionIntent =
                    AsyncSmsMessageListener.getInstance().waitForSmsDeliverIntent(10000);
            Intent receivedActionIntent =
                    AsyncSmsMessageListener.getInstance().waitForSmsReceivedIntent(10000);

            // Verify that SMS intents were received, but ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED
            // was NOT
            assertNull(
                    "Received ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED intent but app lacks"
                        + " permission.",
                    networkSecurityEventIntent);
            assertNotNull(
                    "Did not receive SMS_RECEIVED_ACTION intent within the timeout.",
                    receivedActionIntent);
            assertNotNull(
                    "Did not receive SMS_DELIVER_ACTION intent within the timeout.",
                    deliverActionIntent);

            // Verify that both intents contain the correct alert category extra
            assertTrue(
                    "SMS_RECEIVED_ACTION intent does not contain"
                            + " EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY.",
                    receivedActionIntent.hasExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY));
            assertTrue(
                    "SMS_DELIVER_ACTION intent does not contain"
                            + " EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY.",
                    deliverActionIntent.hasExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY));
            assertEquals(
                    "Alert category from SMS_RECEIVED_ACTION does not match sent event.",
                    NetworkSecurityEvent.ALERT_CATEGORY_UNAUTH_SMS,
                    receivedActionIntent.getIntExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY, -1));
            assertEquals(
                    "Alert category from SMS_DELIVER_ACTION does not match sent event.",
                    NetworkSecurityEvent.ALERT_CATEGORY_UNAUTH_SMS,
                    deliverActionIntent.getIntExtra(
                            TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT_ALERT_CATEGORY, -1));

            // Verify that both intents DO NOT contain the full NetworkSecurityEvent extra
            assertFalse(
                    "SMS_RECEIVED_ACTION intent contains EXTRA_NETWORK_SECURITY_EVENT.",
                    receivedActionIntent.hasExtra(TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT));
            assertFalse(
                    "SMS_DELIVER_ACTION intent contains EXTRA_NETWORK_SECURITY_EVENT.",
                    deliverActionIntent.hasExtra(TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT));

        } finally {
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        }
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_SMS_NETWORK_SECURITY_EVENTS)
    public void testSecureSmsWithFlagDisabled() throws Exception {
        DefaultSmsAppHelper.ensureDefaultSmsApp();
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        android.Manifest.permission.RECEIVE_RADIO_NETWORK_SECURITY_EVENT,
                        android.Manifest.permission.WRITE_DEVICE_CONFIG,
                        android.Manifest.permission.MODIFY_PHONE_STATE);
        try {
            // A sample PDU for a simple text message.
            String pdu = "07916164260220F0040B914151245584F600006060605130308A04D4F29C0E";
            // The NetworkSecurityEvent you want to send.
            android.hardware.radio.network.NetworkSecurityEvent halEvent =
                    new android.hardware.radio.network.NetworkSecurityEvent();
            halEvent.alertCategory = NetworkSecurityEvent.ALERT_CATEGORY_UNAUTH_SMS;
            halEvent.alertStatus = NetworkSecurityEvent.ALERT_STATUS_DETECTED;
            halEvent.reasonCodes = new int[] {NetworkSecurityEvent.REASON_CODE_UNSPECIFIED};
            halEvent.cellId = 123L;
            halEvent.physicalCellId = 456;
            halEvent.arfcn = 789;
            halEvent.plmn = "101112";
            halEvent.rat = ServiceState.RIL_RADIO_TECHNOLOGY_LTE;
            halEvent.isEmergency = false;
            // Clear any old data from the listener
            AsyncSmsMessageListener.getInstance().clear();
            sMockModemManager.triggerSecureGsmSms(SLOT_ID_0, hexStringToByteArray(pdu), halEvent);
            // Wait for the SmsReceiver to receive the intents and populate the listener
            Intent receivedActionIntent =
                    AsyncSmsMessageListener.getInstance().waitForSmsReceivedIntent(10000);
            Intent deliverActionIntent =
                    AsyncSmsMessageListener.getInstance().waitForSmsDeliverIntent(10000);
            // Verify that both intents were received
            assertNotNull(
                    "Did not receive SMS_RECEIVED_ACTION intent within the timeout.",
                    receivedActionIntent);
            assertNotNull(
                    "Did not receive SMS_DELIVER_ACTION intent within the timeout.",
                    deliverActionIntent);
            // Verify that both intents DO NOT contain the NetworkSecurityEvent extra
            assertFalse(
                    "SMS_RECEIVED_ACTION intent contains EXTRA_NETWORK_SECURITY_EVENT.",
                    receivedActionIntent.hasExtra(TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT));
            assertFalse(
                    "SMS_DELIVER_ACTION intent contains EXTRA_NETWORK_SECURITY_EVENT.",
                    deliverActionIntent.hasExtra(TelephonyManager.EXTRA_NETWORK_SECURITY_EVENT));
        } finally {
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        }
    }

    private static class SmsActionReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            Log.i(TAG, "SmsActionReceiver: onReceive " + intent.getAction());
            final String action = intent.getAction();
            if (SMS_DELIVER_ACTION.equals(action)) {
                Log.i(TAG, "SmsActionReceiver: SMS_DELIVER_ACTION");
                AsyncSmsMessageListener.getInstance().offerSmsDeliverIntent(intent);
            } else if (SMS_RECEIVED_ACTION.equals(action)) {
                Log.i(TAG, "SmsActionReceiver: SMS_RECEIVED_ACTION");
                AsyncSmsMessageListener.getInstance().offerSmsReceivedIntent(intent);
            } else if (android.provider.Telephony.Sms.Intents
                    .ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED
                    .equals(action)) {
                Log.i(
                        TAG,
                        "SmsActionReceiver: ACTION_SMS_NETWORK_SECURITY_EVENT_RECEIVED "
                                + intent.toString());
                AsyncSmsMessageListener.getInstance().offerSmsNetworkSecurityEventIntent(intent);
            }
        }
    }
}
