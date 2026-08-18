/*
 * Copyright (C) 2025 The Android Open Source Project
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

import static android.telephony.mockmodem.MockSimService.MOCK_SIM_PROFILE_ID_TWN_CHT;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_NO_RESOURCES;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.radio.RadioError;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.provider.Telephony;
import android.telephony.CarrierConfigManager;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.cts.util.DefaultSmsAppHelper;
import android.telephony.satellite.SatelliteAccessConfiguration;
import android.telephony.satellite.SatelliteManager;
import android.telephony.satellite.SatelliteModemEnableRequestAttributes;
import android.telephony.satellite.SatelliteSubscriberInfo;
import android.telephony.satellite.SatelliteSubscriberProvisionStatus;
import android.telephony.satellite.SystemSelectionSpecifier;
import android.telephony.satellite.stub.SatelliteModemState;
import android.telephony.satellite.stub.SatelliteResult;
import android.text.TextUtils;
import android.util.Pair;

import com.android.internal.telephony.RILConstants;
import com.android.internal.telephony.flags.Flags;
import com.android.internal.telephony.nano.PersistAtomsProto;
import com.android.internal.telephony.nano.PersistAtomsProto.IncomingSms;
import com.android.internal.telephony.nano.PersistAtomsProto.OutgoingSms;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public class ManualConnectCarrierRoamingSatelliteTest extends CarrierRoamingSatelliteTestBase {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TAG = "ManualConnectCarrierRoamingSatelliteTest";
    private static final int ESOS_SLOT_ID = SLOT_ID_0;
    private static final int ESOS_SIM_PROFILE_ID = MOCK_SIM_PROFILE_ID_TWN_CHT;
    private static final String ESOS_PHONE_NUMBER = PHONE_NUMBER_0;
    private static final String ESOS_ICC_ID = "89886920042507847155";
    private static final String ESOS_NIDD_APN = NIDD_APN_NAME;
    private static final int ESOS_CARRIER_ID = 1884;
    private static final String SMS_SEND_ACTION = "CTS_SMS_SEND_ACTION";
    private static final String TEST_DEST_ADDR = "1234567890";
    private static final String SATELLITE_PLMN = "46692";

    /**
     * Setup before all tests.
     *
     * @throws Exception exception
     */
    @BeforeClass
    public static void beforeAllTests() throws Exception {
        logd(TAG, "beforeAllTests");
        sActiveSubscriptionRequired = false;
        if (!shouldTestSatelliteWithMockService()) return;

        beforeAllCarrierRoamingTestsBase();
        setUpManualConnectTestEnvironment(
                ESOS_SLOT_ID, ESOS_SIM_PROFILE_ID, ESOS_PHONE_NUMBER, true, true, true);
    }

    /**
     * Cleanup resources after all tests.
     *
     * @throws Exception exception
     */
    @AfterClass
    public static void afterAllTests() throws Exception {
        logd(TAG, "afterAllTests");
        if (!shouldTestSatelliteWithMockService()) return;
        cleanUpManualConnectTestEnvironment(ESOS_SLOT_ID, ESOS_SIM_PROFILE_ID);
        afterAllCarrierRoamingTestsBase();
    }

    @Before
    public void setUp() throws Exception {
        logd(TAG, "setUp()");
        assumeTrue(
                "This test requires manual connect carrier roaming.",
                shouldTestManualConnectCarrierRoaming());
        assumeTrue(
                "MockSatelliteServiceManager should not be null.",
                sMockSatelliteServiceManager != null);

        clearAllEventsInMockServiceManagers();

        setUpEsosSubscription(true);
        enableCarrierRoamingSatelliteConfigs(
                ESOS_SLOT_ID, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        addCtsPackageToSupportedSmsApps(sEsosSubId);

        moveSimToInService(ESOS_SLOT_ID, ESOS_SIM_PROFILE_ID);
        assertTrue(
                "Failed to set satellite ignore cellular service state.",
                sMockSatelliteServiceManager.setSatelliteIgnoreCellularServiceState(true));
        assertTrue(
                "Failed to set satellite TN scanning support.",
                sMockSatelliteServiceManager.setSatelliteTnScanningSupport(false, false, true));
        assertTrue(
                "Failed to set support disable satellite while enable in progress",
                sMockSatelliteServiceManager.setSupportDisableSatelliteWhileEnableInProgress(
                        false, true));
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_SUCCESS);
        sMockSatelliteServiceManager.setWaitToSend(false);
        sMockSatelliteServiceManager.setShouldRespondTelephony(true);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        sMockSatelliteServiceManager.mIsPointingUiOverridden = false;
        setUpSatelliteAccessAllowedAtDefaultTestLocation();
    }

    @After
    public void tearDown() throws Exception {
        logd(TAG, "tearDown()");
        if (!shouldTestManualConnectCarrierRoaming()) return;
        assumeTrue(
                "MockSatelliteServiceManager should not be null.",
                sMockSatelliteServiceManager != null);

        assertTrue(
                "Failed to reset satellite ignore cellular service state",
                sMockSatelliteServiceManager.setSatelliteIgnoreCellularServiceState(false));
        assertTrue(
                "Failed to reset satellite TN scanning support",
                sMockSatelliteServiceManager.setSatelliteTnScanningSupport(true, false, false));
        assertTrue(
                "Failed to reset support disable satellite while enable in progress",
                sMockSatelliteServiceManager.setSupportDisableSatelliteWhileEnableInProgress(
                        true, false));

        // Move satellite to off state to clean up all pending resources
        // and reset telephony states.
        moveSatelliteToOffState();
    }

    @Test
    public void testCarrierRoamingNtnEligible() throws Exception {
        if (!shouldTestManualConnectCarrierRoaming()) return;

        CarrierRoamingNtnListenerTest carrierRoamingNtnListener =
                new CarrierRoamingNtnListenerTest();
        ServiceStateListenerTest serviceStateListener = registerServiceStateListener(sEsosSubId);
        adoptShellIdentity();
        boolean originalWifiState = sWifiManager.isWifiEnabled();
        logd(TAG, "originalWifiState: " + originalWifiState);

        try {
            // Make the device is connected to a TN cell
            // Disable satellite PLMNs so that the network is considered as a TN network
            disableSatellitePlmns(ESOS_SLOT_ID);
            // Move device to out of service state
            sMockModemManager.changeNetworkService(ESOS_SLOT_ID, ESOS_SIM_PROFILE_ID, false);
            assertTrue(
                    "Timed out waiting for out of service",
                    serviceStateListener.waitUntilOutOfService());
            // Move device to in service state.
            sMockModemManager.changeNetworkService(ESOS_SLOT_ID, ESOS_SIM_PROFILE_ID, true);
            assertTrue(
                    "Timed out waiting for service state to be IN_SERVICE",
                    serviceStateListener.waitUntilInService());

            // Get NTN eligibility immediately after registering
            sTelephonyManager.registerTelephonyCallback(
                    getContext().getMainExecutor(), carrierRoamingNtnListener);
            assertTrue(
                    "Timeout waiting for NTN eligible callback",
                    carrierRoamingNtnListener.waitForNtnEligible(1));
            assertFalse(
                    "Failed to verify NTN eligibility is disabled",
                    carrierRoamingNtnListener.getNtnEligible());
            carrierRoamingNtnListener.clearModeChanges();

            // Enable satellite PLMNs to make sure the device is registered to a NTN
            enableCarrierRoamingSatelliteConfigs(
                    ESOS_SLOT_ID, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);

            if (originalWifiState) {
                logd(TAG, "Disabling wifi");
                sWifiManager.setWifiEnabled(false);
                sWifiStateReceiver.setWifiExpectedState(false);
                assertTrue(
                        "Timed out waiting for wifi state change",
                        sWifiStateReceiver.waitUntilWifiStateChanged());
                carrierRoamingNtnListener.clearModeChanges();
            }

            // Network is lost
            logd(TAG, "Move device to out of service state");
            sMockModemManager.changeNetworkService(ESOS_SLOT_ID, ESOS_SIM_PROFILE_ID, false);
            assertTrue(
                    "Timeout waiting for device to go out of service",
                    serviceStateListener.waitUntilOutOfService());
            // The disconnected state will be processed only after hysteresis timeout
            assertFalse(
                    "Unexpectedly received NTN eligible callback",
                    carrierRoamingNtnListener.waitForNtnEligible(1));
            carrierRoamingNtnListener.clearModeChanges();

            // Callback is received after hysteresis timeout
            assertTrue(
                    "Timed out waiting for NTN eligible callback",
                    carrierRoamingNtnListener.waitForNtnEligible(1));
            assertTrue(
                    "Failed to verify NTN eligibility is enabled",
                    carrierRoamingNtnListener.getNtnEligible());
        } finally {
            if (originalWifiState) {
                logd(TAG, "Restoring wifi enabled state");
                sWifiManager.setWifiEnabled(true);
                sWifiStateReceiver.setWifiExpectedState(true);
                assertTrue(
                        "Timed out waiting for wifi state change",
                        sWifiStateReceiver.waitUntilWifiStateChanged());
            }
            sTelephonyManager.unregisterTelephonyCallback(carrierRoamingNtnListener);
            sTelephonyManager.unregisterTelephonyCallback(serviceStateListener);
            dropShellIdentity();
        }
    }

    @Test
    public void testSendSms_success() throws Exception {
        logd(TAG, "testSendSms_success");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        // Test non-default SMS app
        sendSms(TEST_DEST_ADDR, Activity.RESULT_OK);

        // Test default SMS app
        DefaultSmsAppHelper.ensureDefaultSmsApp();
        sendSms(TEST_DEST_ADDR, Activity.RESULT_OK);
        DefaultSmsAppHelper.stopBeingDefaultSmsApp();
    }

    @Test
    public void testReceiveSms_success() throws Exception {
        logd(TAG, "testReceiveSms_success");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        receiveSmsSuccessfully();
    }

    @Test
    public void testSendSms_failure() throws Exception {
        logd(TAG, "testSendSms_failure");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        // Set the SMS error code and RIL error code
        sMockModemManager.setSendSmsErrorCode(
                ESOS_SLOT_ID, RadioError.NETWORK_REJECT, RILConstants.NETWORK_ERR);
        try {
            // Test non-default SMS app
            sendSms(TEST_DEST_ADDR, SmsManager.RESULT_RIL_NETWORK_ERR);

            // Test default SMS app
            DefaultSmsAppHelper.ensureDefaultSmsApp();
            sendSms(TEST_DEST_ADDR, SmsManager.RESULT_RIL_NETWORK_ERR);
            DefaultSmsAppHelper.stopBeingDefaultSmsApp();
        } finally {
            // Reset the SMS error code and RIL error code
            sMockModemManager.setSendSmsErrorCode(
                    ESOS_SLOT_ID, RadioError.NONE, RILConstants.SUCCESS);
        }
    }

    @Test
    public void testSmsAtomCheckPlmn_ManualConnect() throws Exception {
        logd(TAG, "testSmsAtomCheckPlmn_ManualConnect");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        // Clear existing atoms to ensure we verify only fresh events.
        // --saveFileImmediately forces the clear to persist immediately.
        sMockSatelliteServiceManager.executeTelephonyDebugServiceDumpsys(
                "--clearatoms", "--saveFileImmediately");

        // Send an SMS (Outgoing)
        // This sends a text message while in satellite mode.
        sendSms(TEST_DEST_ADDR, Activity.RESULT_OK);

        // Receive an SMS (Incoming)
        // This triggers an incoming SMS from the mock modem.
        receiveSmsSuccessfully();

        // Pull the generated metrics atoms
        PersistAtomsProto.PersistAtoms atoms =
                sMockSatelliteServiceManager.pullMetricsAtomsViaDumpsys(false);
        assertNotNull("PersistAtoms should not be null", atoms);

        // Verify the OutgoingSms atom
        boolean outgoingSmsFound = false;
        if (atoms.outgoingSms != null) {
            for (OutgoingSms atom : atoms.outgoingSms) {
                // Check if the atom is marked as NTN (Non-Terrestrial Network) or NB-IoT NTN
                if (atom.isNtn || atom.isNbIotNtn) {
                    logd(TAG, "Found OutgoingSms atom. PLMN: " + atom.plmn);

                    // Assert the PLMN matches the expected satellite network value
                    assertEquals(
                            "Outgoing SMS PLMN should match the satellite network",
                            SATELLITE_PLMN,
                            atom.plmn);

                    outgoingSmsFound = true;
                }
            }
        }
        assertTrue("Did not find NTN OutgoingSms atom with correct PLMN", outgoingSmsFound);

        // Verify the IncomingSms atom
        boolean incomingSmsFound = false;
        if (atoms.incomingSms != null) {
            for (IncomingSms atom : atoms.incomingSms) {
                // Check if the atom is marked as NTN or NB-IoT NTN
                if (atom.isNtn || atom.isNbIotNtn) {
                    logd(TAG, "Found IncomingSms atom. PLMN: " + atom.plmn);

                    // Assert the PLMN matches the expected satellite network value
                    assertEquals(
                            "Incoming SMS PLMN should match the satellite network",
                            SATELLITE_PLMN,
                            atom.plmn);

                    incomingSmsFound = true;
                }
            }
        }
        assertTrue("Did not find NTN IncomingSms atom with correct PLMN", incomingSmsFound);
    }

    @Test
    public void testRequestSatelliteDisplayName() {
        logd(TAG, "testRequestSatelliteDisplayName");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        grantSatellitePermission();
        try {
            Pair<CharSequence, Integer> pairResult = requestSatelliteDisplayName();
            if (pairResult == null) {
                fail("requestSatelliteDisplayName: null");
            }
            assertNull(pairResult.second);
            if (TextUtils.isEmpty(pairResult.first)) {
                assumeTrue(
                        "Skipping tests because default subscription ID is invalid",
                        sEsosSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID);

                String displayName = "Satellite";
                PersistableBundle bundle = new PersistableBundle();
                bundle.putString(
                        CarrierConfigManager.KEY_SATELLITE_DISPLAY_NAME_STRING, displayName);
                overrideCarrierConfig(sEsosSubId, bundle);

                pairResult = requestSatelliteDisplayName();
                if (pairResult == null) {
                    fail("requestSatelliteDisplayName: null");
                }
                assertTrue(
                        "Display name mismatch in pair result",
                        TextUtils.equals(displayName, (CharSequence) pairResult.first));
                assertNull(pairResult.second);
            }
        } finally {
            revokeSatellitePermission();
        }
    }

    @Test
    @Ignore("b/438236284 - Need to fix and re-enable this test.")
    public void testQuerySatelliteEntitlementService_success() throws Exception {
        logd(TAG, "testQuerySatelliteEntitlementService_success");
        if (!shouldTestManualConnectCarrierRoaming()) return;
        testQuerySatelliteEntitlementService_success(
                ESOS_SLOT_ID, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL);
    }

    @Test
    public void testVerifySatelliteModemEnableRequestAttributes() throws Exception {
        logd(TAG, "testVerifySatelliteModemEnableRequestAttributes");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        // Move satellite to off state before enabling satellite mode.
        moveSatelliteToOffState();

        int result = requestSatelliteEnabledWithResult(true, TIMEOUT);
        assertTrue(
                "Timed out waiting for event on request satellite enabled",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        SatelliteModemEnableRequestAttributes enableAttributes =
                sMockSatelliteServiceManager.getRequestSatelliteEnabledAttributes();
        assertEquals(true, enableAttributes.isEnabled());
        assertEquals(false, enableAttributes.isForDemoMode());
        assertEquals(false, enableAttributes.isForEmergencyMode());
        assertNotNull(enableAttributes.getSatelliteSubscriptionInfo());
        assertEquals(ESOS_NIDD_APN, enableAttributes.getSatelliteSubscriptionInfo().getNiddApn());
        assertEquals(ESOS_ICC_ID, enableAttributes.getSatelliteSubscriptionInfo().getIccId());

        // Move satellite to off state to clean up all pending resources
        // and reset telephony satellite states.
        moveSatelliteToOffState();
    }

    @Test
    public void testVerifySatelliteSubscriberProvisionStatus() {
        logd("testVerifySatelliteSubscriberProvisionStatus");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        grantSatellitePermission();
        try {
            Pair<List<SatelliteSubscriberProvisionStatus>, Integer> pairResult =
                    requestSatelliteSubscriberProvisionStatus();
            if (pairResult == null) {
                fail("testVerifySatelliteSubscriberProvisionStatus: "
                        + "no satellite provision status available");
            }
            assertNotNull(pairResult.first);
            assertThat(pairResult.first.size()).isGreaterThan(0);
            for (SatelliteSubscriberProvisionStatus provisionStatus : pairResult.first) {
                logd(TAG, "testVerifySatelliteSubscriberProvisionStatus: provisionStatus: "
                        + provisionStatus);
                SatelliteSubscriberInfo subscriberInfo =
                        provisionStatus.getSatelliteSubscriberInfo();
                assertNotNull(subscriberInfo);
                if (subscriberInfo.getSubscriptionId() == sEsosSubId
                        && subscriberInfo.getSubscriberIdType()
                                == SatelliteSubscriberInfo.SUBSCRIBER_ID_TYPE_IMSI_MSISDN) {
                    assertTrue(
                            "Failed to verify provision status is provisioned",
                            provisionStatus.isProvisioned());
                    assertThat(subscriberInfo.getSubscriberId()).contains(ESOS_PHONE_NUMBER);
                    assertEquals(ESOS_CARRIER_ID, subscriberInfo.getCarrierId());
                    assertEquals(ESOS_NIDD_APN, subscriberInfo.getNiddApn());
                    assertTrue(
                            "Failed to verify subscription ID is active",
                            isActiveSubId(subscriberInfo.getSubscriptionId()));
                    break;
                }
            }
        } finally {
            revokeSatellitePermission();
        }
    }

    /** Helper method to check whether manual connection mode can be tested. */
    public static boolean shouldTestManualConnectCarrierRoaming() {
        if (!shouldTestSatelliteWithMockService()) return false;
        if (!isActiveSubId(sEsosSubId)) {
            logd(TAG, "Skip the test because the ESOS subId is not active.");
            return false;
        }
        return true;
    }

    @Test
    public void testReceiveIntentAfterChangedToOnlyHaveIsNtnOnlyCase() {
        logd(TAG, "testReceiveIntentAfterChangedToOnlyHaveIsNtnOnlyCase:");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        Context context = getContext();
        SubscriptionManager sm = context.getSystemService(SubscriptionManager.class);
        List<SubscriptionInfo> subscriptionInfoList = sm.getAllSubscriptionInfoList();

        boolean isNtnOnlySimExist = false;
        for (SubscriptionInfo info : subscriptionInfoList) {
            if (info.isOnlyNonTerrestrialNetwork()) {
                isNtnOnlySimExist = true;
                logd(TAG, "isNtnOnlySimExist is " + isNtnOnlySimExist);
            }
        }

        if (isNtnOnlySimExist) {
            SatelliteSubscriberIdListChangedReceiver receiver =
                    registerSatelliteSubscriberIdListChangedReceiver();

            grantSatellitePermission();
            boolean eSosSupported =
                    getConfigForSubId(
                                    context,
                                    sEsosSubId,
                                    CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL)
                            .getBoolean(
                                    CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL, false);
            PersistableBundle bundle = new PersistableBundle();
            try {
                logd(TAG, "Set carrier config KEY_SATELLITE_ESOS_SUPPORTED_BOOL to true.");
                if (!eSosSupported) {
                    bundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL, true);
                    overrideCarrierConfig(sEsosSubId, bundle);
                }

                logd(
                        TAG,
                        "When only is_ntn_only_sim exists for supporting the satellite, "
                                + "check if the ACTION_SATELLITE_SUBSCRIBER_ID_LIST_CHANGED "
                                + "intent has been sent.");
                receiver.clearQueue();
                bundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL, false);
                overrideCarrierConfig(sEsosSubId, bundle);
                assertTrue(
                        "Timeout waiting for receiver state to change",
                        receiver.waitUntilChanged());
            } finally {
                if (eSosSupported) {
                    bundle.putBoolean(
                            CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL, eSosSupported);
                    overrideCarrierConfig(sEsosSubId, bundle);
                }
                unregisterSatelliteSubscriberIdListChangedReceiver(context, receiver);
                revokeSatellitePermission();
            }
        }
    }

    @Test
    public void testReceiveIntentActionSatelliteSubscriberIdListChangedAfterCarrierConfigChanged() {
        logd(
                TAG,
                "testReceiveIntentActionSatelliteSubscriberIdListChanged"
                        + "AfterCarrierConfigChanged");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        SatelliteSubscriberIdListChangedReceiver receiver =
                registerSatelliteSubscriberIdListChangedReceiver();
        Context context = getContext();
        grantSatellitePermission();
        try {
            logd(
                    TAG,
                    "ACTION_SATELLITE_SUBSCRIBER_ID_LIST_CHANGED is not sent "
                            + "when satellite is enabled.");
            if (isSatelliteEnabled()) {
                logd(TAG, "Disable satellite");
                SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
                long registerResult =
                        sSatelliteManager.registerForModemStateChanged(
                                getContext().getMainExecutor(), callback);
                assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
                assertTrue(
                        "Timed out waiting for modem state change callback",
                        callback.waitUntilResult(1));

                requestSatelliteEnabled(false);
                assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
                assertFalse(isSatelliteEnabled());

                sSatelliteManager.unregisterForModemStateChanged(callback);
            }

            receiver.clearQueue();
            logd(
                    TAG,
                    "Check if the ACTION_SATELLITE_SUBSCRIBER_ID_LIST_CHANGED intent is sent by"
                            + " reading carrier config KEY_SATELLITE_ESOS_SUPPORTED_BOOL value and"
                            + " setting the opposite value.");
            boolean eSosSupported =
                    getConfigForSubId(
                                    context,
                                    sEsosSubId,
                                    CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL)
                            .getBoolean(
                                    CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL, false);
            PersistableBundle bundle = new PersistableBundle();
            bundle.putBoolean(
                    CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL, !eSosSupported);
            overrideCarrierConfig(sEsosSubId, bundle);
            assertTrue("Timeout waiting for receiver state to change", receiver.waitUntilChanged());
        } finally {
            unregisterSatelliteSubscriberIdListChangedReceiver(context, receiver);
            revokeSatellitePermission();
        }
    }

    @Test
    public void
            testReceiveIntentActionSatelliteSubscriberIdListChangedAfterDefaultSmsSubIdChanged() {
        logd(
                TAG,
                "testReceiveIntentActionSatelliteSubscriberIdListChanged"
                        + "AfterDefaultSmsSubIdChanged");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        assumeTrue(
                "Device does not have FEATURE_TELEPHONY_MESSAGING",
                getContext()
                        .getPackageManager()
                        .hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING));
        SatelliteSubscriberIdListChangedReceiver receiver =
                registerSatelliteSubscriberIdListChangedReceiver();
        Context context = getContext();
        SubscriptionManager subscriptionManager =
                context.getSystemService(SubscriptionManager.class);
        int defaultSmsSubId = subscriptionManager.getDefaultSmsSubscriptionId();
        grantSatellitePermission();
        try {
            logd(
                    TAG,
                    "ACTION_SATELLITE_SUBSCRIBER_ID_LIST_CHANGED is not sent"
                            + "when satellite is enabled.");
            if (isSatelliteEnabled()) {
                logd(TAG, "Disable satellite");
                SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
                long registerResult =
                        sSatelliteManager.registerForModemStateChanged(
                                getContext().getMainExecutor(), callback);
                assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
                assertTrue(
                        "Timed out waiting for modem state change callback",
                        callback.waitUntilResult(1));

                requestSatelliteEnabled(false);
                assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
                assertFalse(isSatelliteEnabled());

                sSatelliteManager.unregisterForModemStateChanged(callback);
            }

            boolean eSosSupported =
                    getConfigForSubId(
                                    context,
                                    sEsosSubId,
                                    CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL)
                            .getBoolean(
                                    CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL, false);
            logd(TAG, "Set carrier config KEY_SATELLITE_ESOS_SUPPORTED_BOOL to true.");
            if (!eSosSupported) {
                PersistableBundle bundle = new PersistableBundle();
                bundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL, true);
                overrideCarrierConfig(sEsosSubId, bundle);
            }
            receiver.clearQueue();
            logd(
                    TAG,
                    "When the default SMS subId changes, check if the "
                            + "ACTION_SATELLITE_SUBSCRIBER_ID_LIST_CHANGED intent has been sent");
            setDefaultSmsSubId(context, SubscriptionManager.INVALID_SUBSCRIPTION_ID);
            assertTrue("Timeout waiting for receiver state to change", receiver.waitUntilChanged());
        } finally {
            unregisterSatelliteSubscriberIdListChangedReceiver(context, receiver);
            setDefaultSmsSubId(context, defaultSmsSubId);
            revokeSatellitePermission();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SYSTEM_SELECTION_SPECIFIER_ENHANCEMENT)
    public void testUpdateSelectionChannel() throws Exception {
        logd("testUpdateSelectionChannel");
        if (!shouldTestManualConnectCarrierRoaming()) return;

        logd("testUpdateSelectionChannel: Enable default supported services for carrier PLMNs");
        List<String> expectedCarrierPlmnList = new ArrayList<>();
        expectedCarrierPlmnList.add("310280");
        expectedCarrierPlmnList.add("311480");
        List<String> allCarrierPlmnList = new ArrayList<>();
        allCarrierPlmnList.addAll(expectedCarrierPlmnList);
        allCarrierPlmnList.add("310240");
        Map<String, List<Integer>> supportedSatelliteTechnologyPerPlmn = new HashMap<>();
        List<Integer> supportedSatTechList1 = new ArrayList<>();
        supportedSatTechList1.add(SatelliteManager.NT_RADIO_TECHNOLOGY_NB_IOT_NTN);
        List<Integer> supportedSatTechList2 = new ArrayList<>();
        supportedSatTechList2.add(SatelliteManager.NT_RADIO_TECHNOLOGY_NR_NTN);
        supportedSatelliteTechnologyPerPlmn.put("310280", supportedSatTechList1);
        supportedSatelliteTechnologyPerPlmn.put("311480", supportedSatTechList1);
        supportedSatelliteTechnologyPerPlmn.put("310240", supportedSatTechList2);
        enableDefaultSupportedServicesForCarrier(sEsosSubId, supportedSatelliteTechnologyPerPlmn,
                CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
        waitForCarrierPlmnListAvailableInTelephony(sEsosSubId, allCarrierPlmnList);

        final long timeOut = TimeUnit.SECONDS.toMillis(1);
        grantSatellitePermission();
        SatelliteCommunicationAccessStateCallbackTest allowStateCallback =
                new SatelliteCommunicationAccessStateCallbackTest();
        long registerResultAllowState =
                sSatelliteManager.registerForCommunicationAccessStateChanged(
                        getContext().getMainExecutor(), allowStateCallback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResultAllowState);
        assertTrue(
                "Timeout waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        assertNull(allowStateCallback.getSatelliteAccessConfiguration());
        allowStateCallback.drainPermits();
        Pair<SatelliteAccessConfiguration, Integer> resultReceiver =
                requestSatelliteAccessConfigurationForCurrentLocation();
        SatelliteAccessConfiguration queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNull(queriedSatelliteAccessConfiguration);
        assertEquals(SATELLITE_RESULT_NO_RESOURCES, (int) resultReceiver.second);

        logd("testUpdateSelectionChannel: Test access controller using on-device data");
        assertTrue(
                "Failed to set satellite access control overlay configs for on-device data",
                sMockSatelliteServiceManager.setSatelliteAccessControlOverlayConfigs(
                        false,
                        true,
                        SATELLITE_S2_FILE_WITH_CONFIG_ID,
                        TimeUnit.MINUTES.toNanos(10),
                        "US",
                        SATELLITE_ACCESS_CONFIGURATION_FILE));
        allowStateCallback.drainPermits();
        registerTestLocationProvider();
        grantSatellitePermission();
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        logd("testUpdateSelectionChannel: callback is " + callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue(
                "Timed out waiting for modem state change callback", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
        }

        logd("testUpdateSelectionChannel: Set current location to Google San Diego office");
        setTestProviderLocation(32.909808231041644, -117.18185788819781);
        verifyIsSatelliteAllowed(true);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        SatelliteAccessConfiguration notifiedSatelliteAccessConfiguration =
                allowStateCallback.getSatelliteAccessConfiguration();
        assertNotNull(notifiedSatelliteAccessConfiguration);
        resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
        queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNotNull(queriedSatelliteAccessConfiguration);

        logd(
                "testUpdateSelectionChannel: "
                        + "Trigger updateSystemSelectionChannels by enabling satellite.");
        assertFalse(isSatelliteEnabled());
        allowStateCallback.drainPermits();
        requestSatelliteEnabled(true);
        assertTrue("Satellite should be enabled after request", isSatelliteEnabled());
        assertFalse(
                "Satellite access configuration changed event should not be received",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));

        logd("testUpdateSelectionChannel: Use first configuration for San-Diego Office");
        SatelliteAccessConfiguration expectedConfiguration =
                getExpectedSatelliteConfiguration().getFirst();
        // Verify notified satellite access configuration has same value with expected.
        assertEquals(expectedConfiguration, notifiedSatelliteAccessConfiguration);
        // Verify return value for requestSatelliteAccessConfigurationForCurrentLocation has same
        // value with expected.
        assertEquals(expectedConfiguration, queriedSatelliteAccessConfiguration);
        // Verify modem received satellite access configuration has same value with expected.
        SystemSelectionSpecifier configuredSystemSelectionSpecifier =
                sMockSatelliteServiceManager.getSystemSelectionChannels().getFirst();
        logd("testUpdateSelectionChannel: configuredSystemSelectionSpecifier: "
                + configuredSystemSelectionSpecifier);
        verifySatelliteAccessConfiguration(
                expectedConfiguration, configuredSystemSelectionSpecifier);
        grantSatelliteAndReadPrivilegedPhoneStatePermissions();
        SubscriptionInfo esosSubInfo = sSubscriptionManager.getActiveSubscriptionInfo(sEsosSubId);
        logd("testUpdateSelectionChannel: esosSubInfo= " + esosSubInfo.toString());
        verifySystemSelectionSpecifier(
                configuredSystemSelectionSpecifier,
                expectedCarrierPlmnList,
                esosSubInfo.getIccId(),
                expectedCarrierPlmnList.get(0));
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sSatelliteManager.unregisterForCommunicationAccessStateChanged(allowStateCallback);
        revokeSatellitePermission();
    }

    private static void sendSms(String destAddr, int resultCode) throws Exception {
        logd(TAG, "sendSms destAddr:" + destAddr + ", resultCode:" + resultCode);

        logd(TAG, "sendSms: Satellite modem will be in NOT_CONNECTED state after being powered on");
        enableSatelliteMode();

        logd(TAG, "sendSms: Register callbacks for sending SMS state changes");
        SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                startTransmissionUpdates();
        SmsMmsBroadcastReceiver sendReceiver = registerSmsMmsBroadcastReceiver(SMS_SEND_ACTION);
        PendingIntent sendPendingIntent = createSendPendingIntent();

        try {
            getSmsManager()
                    .sendTextMessage(
                            destAddr,
                            null,
                            String.valueOf(SystemClock.elapsedRealtimeNanos()),
                            sendPendingIntent,
                            null);

            logd(TAG, "sendSms: Datagram transfer state should change from IDLE to "
                    + "WAITING_TO_CONNECT");
            assertTrue(
                    "Timed out waiting for send datagram state changed",
                    transmissionUpdateCallback.waitUntilOnSendDatagramStateChanged(1));
            assertThat(transmissionUpdateCallback.getNumOfSendDatagramStateChanges()).isEqualTo(1);
            assertThat(transmissionUpdateCallback.getSendDatagramStateChange(0)).isEqualTo(
                    new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                            SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_WAITING_TO_CONNECT,
                            1, SatelliteManager.SATELLITE_RESULT_SUCCESS));

            logd(TAG, "sendSms: Move satellite to IN_SERVICE state");
            transmissionUpdateCallback.clearSendDatagramStateChanges();
            sMockSatelliteServiceManager.sendOnSatelliteModemStateChanged(
                    SatelliteModemState.SATELLITE_MODEM_STATE_IN_SERVICE);

            logd(TAG, "sendSms: Datagram transfer state should change from WAITING_TO_CONNECT "
                    + "to SENDING, SEND_SUCCESS, and then IDLE");
            assertTrue(
                    "Timed out waiting for send datagram state changed",
                    transmissionUpdateCallback.waitUntilOnSendDatagramStateChanged(3));
            assertThat(transmissionUpdateCallback.getNumOfSendDatagramStateChanges()).isEqualTo(3);
            assertThat(transmissionUpdateCallback.getSendDatagramStateChange(0)).isEqualTo(
                    new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                            SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                            1, SatelliteManager.SATELLITE_RESULT_SUCCESS));
            if (resultCode == Activity.RESULT_OK) {
                assertThat(transmissionUpdateCallback.getSendDatagramStateChange(1)).isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                                0, SatelliteManager.SATELLITE_RESULT_SUCCESS));
            } else {
                assertThat(transmissionUpdateCallback.getSendDatagramStateChange(1)).isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_FAILED,
                                0, SatelliteManager.SATELLITE_RESULT_NETWORK_ERROR));
            }
            assertThat(transmissionUpdateCallback.getSendDatagramStateChange(2)).isEqualTo(
                    new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                            SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                            0, SatelliteManager.SATELLITE_RESULT_SUCCESS));

            assertTrue("Timeout waiting for expected broadcast", sendReceiver.waitForBroadcast(1));
            assertEquals(resultCode, sendReceiver.getResultCode());

            logd(TAG, "sendSms: Move satellite to off state to clean up all pending resources "
                    + "and reset telephony satellite states.");
            moveSatelliteToOffState();
        } finally {
            getContext().unregisterReceiver(sendReceiver);
            stopTransmissionUpdates(transmissionUpdateCallback);
        }
    }

    private static void receiveSmsSuccessfully() throws Exception {
        logd(TAG, "receiveSmsSuccessfully: starting...");

        // Satellite modem will be in NOT_CONNECTED state after being powered on
        enableSatelliteMode();

        // Register callbacks for receiving SMS state changes
        SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                startTransmissionUpdates();
        SmsMmsBroadcastReceiver receiveReceiver =
                registerSmsMmsBroadcastReceiver(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
        try {
            // Set device not aligned to satellite
            sSatelliteManager.setDeviceAlignedWithSatellite(false);

            // Move satellite to IN_SERVICE state
            sMockSatelliteServiceManager.sendOnSatelliteModemStateChanged(
                    SatelliteModemState.SATELLITE_MODEM_STATE_IN_SERVICE);

            // MT SMS polling should not be triggered since device is not aligned to satellite
            assertFalse(transmissionUpdateCallback.waitUntilOnSendDatagramStateChanged(1));

            // Set device aligned to satellite
            sSatelliteManager.setDeviceAlignedWithSatellite(true);

            // MT SMS polling should be triggered, and send datagram transfer state should change
            // from
            // IDLE to SENDING, SEND_SUCCESS, and then IDLE
            assertTrue(
                    "Timed out waiting for send datagram state changed",
                    transmissionUpdateCallback.waitUntilOnSendDatagramStateChanged(3));
            assertThat(transmissionUpdateCallback.getNumOfSendDatagramStateChanges()).isEqualTo(3);
            SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument
                    firstSendDatagramStateChange =
                            transmissionUpdateCallback.getSendDatagramStateChange(0);
            assertThat(firstSendDatagramStateChange).isEqualTo(
                    new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                            SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                            1, SatelliteManager.SATELLITE_RESULT_SUCCESS));
            assertEquals(
                    SatelliteManager.DATAGRAM_TYPE_CHECK_PENDING_INCOMING_SMS,
                    firstSendDatagramStateChange.datagramType);
            assertThat(transmissionUpdateCallback.getSendDatagramStateChange(1)).isEqualTo(
                    new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                            SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                            0, SatelliteManager.SATELLITE_RESULT_SUCCESS));
            assertThat(transmissionUpdateCallback.getSendDatagramStateChange(2)).isEqualTo(
                    new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                            SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                            0, SatelliteManager.SATELLITE_RESULT_SUCCESS));

            // Trigger incoming SMS
            assertTrue(
                    "Failed to trigger incoming SMS",
                    sMockModemManager.triggerIncomingSms(ESOS_SLOT_ID));

            // Receive datagram transfer state should change from IDLE to RECEIVING,
            // RECEIVE_SUCCESS,
            // and then IDLE
            assertTrue(
                    "Timed out waiting for receive datagram state changed",
                    transmissionUpdateCallback.waitUntilOnReceiveDatagramStateChanged(3));
            assertThat(transmissionUpdateCallback.getNumOfReceiveDatagramStateChanges())
                    .isEqualTo(3);
            assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(0)).isEqualTo(
                    new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                            SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVING,
                            0, SatelliteManager.SATELLITE_RESULT_SUCCESS));
            assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(1)).isEqualTo(
                    new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                            SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVE_SUCCESS,
                            0, SatelliteManager.SATELLITE_RESULT_SUCCESS));
            assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(2)).isEqualTo(
                    new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                            SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                            0, SatelliteManager.SATELLITE_RESULT_SUCCESS));

            // Receive SMS broadcast should be received
            assertTrue(
                    "Timeout waiting for incoming SMS broadcast",
                    receiveReceiver.waitForBroadcast(1));

            // Move satellite to off state to clean up all pending resources
            // and reset telephony satellite states.
            moveSatelliteToOffState();
        } finally {
            getContext().unregisterReceiver(receiveReceiver);
            stopTransmissionUpdates(transmissionUpdateCallback);
        }
    }
}
