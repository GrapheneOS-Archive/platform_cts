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

import static android.telephony.mockmodem.MockSimService.MOCK_SIM_PROFILE_ID_TWN_FET;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Notification;
import android.content.Context;
import android.os.Bundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.service.notification.StatusBarNotification;
import android.telephony.CarrierConfigManager;
import android.telephony.TelephonyManager;
import android.telephony.satellite.SatelliteManager;
import android.telephony.satellite.cts.SatelliteManagerTestBase.SatelliteModemStateCallbackTest;
import android.telephony.satellite.stub.SatelliteModemState;
import android.telephony.satellite.stub.SatelliteResult;

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.annotations.AfterClass;
import com.android.bedstead.harrier.annotations.BeforeClass;
import com.android.bedstead.harrier.annotations.NotificationsTest;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.notifications.NotificationListener;
import com.android.bedstead.nene.notifications.NotificationListenerQuery;
import com.android.bedstead.nene.utils.Poll;
import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Set;
import java.util.concurrent.TimeUnit;

@RunWith(BedsteadJUnit4.class)
public class HybridConnectCarrierRoamingSatelliteTest extends CarrierRoamingSatelliteTestBase {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TAG = "HybridConnectCarrierRoamingSatelliteTest";

    public static final int ESOS_SLOT_ID = SLOT_ID_0;

    /**
     * Setup before all tests.
     *
     * @throws Exception exception
     */
    @BeforeClass
    public static void beforeAllTests() throws Exception {
        logd(TAG, "beforeAllTests");

        sActiveSubscriptionRequired = false;
        if (!shouldTestHybridConnectCarrierRoamingSatellite()) return;

        TimeUnit.MILLISECONDS.sleep(30000);
        beforeAllCarrierRoamingTestsBase();
    }

    /**
     * Cleanup resources after all tests.
     *
     * @throws Exception exception
     */
    @AfterClass
    public static void afterAllTests() throws Exception {
        logd(TAG, "afterAllTests");
        if (!shouldTestHybridConnectCarrierRoamingSatellite()) return;
        afterAllCarrierRoamingTestsBase();
    }

    @Before
    public void setUp() throws Exception {
        logd(TAG, "setUp()");
        if (!shouldTestHybridConnectCarrierRoamingSatellite()) return;
        clearAllEventsInMockServiceManagers();
    }

    @After
    public void tearDown() throws Exception {
        logd(TAG, "tearDown()");
    }

    protected static boolean shouldTestHybridConnectCarrierRoamingSatellite() {
        return (shouldTestSatelliteWithMockService() && Flags.vzwAstSkyloFallback());
    }

    /**
     * Set up before auto connect test cases
     *
     * @throws Exception exception
     */
    public void setUp_AutoConnect(boolean shouldMoveToInService) throws Exception {
        setUpHybridConnectAutoTestEnvironment(
                SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_FET, "", shouldMoveToInService);
    }

    /**
     * Set up before manual connect test cases
     *
     * @throws Exception exception
     */
    public void setUp_ManualConnect(boolean shouldMoveToInService) throws Exception {
        setUpHybridConnectManualTestEnvironment(
                ESOS_SLOT_ID,
                MOCK_SIM_PROFILE_ID_TWN_FET,
                PHONE_NUMBER_0,
                true,
                true,
                shouldMoveToInService);
        assumeTrue(
                "This test requires manual connect carrier roaming.",
                shouldTestManualConnectCarrierRoaming());
        assumeTrue(
                "MockSatelliteServiceManager should not be null.",
                sMockSatelliteServiceManager != null);

        addCtsPackageToSupportedSmsApps(sEsosSubId);

        assertTrue(
                "Failed to set satellite ignore cellular service state",
                sMockSatelliteServiceManager.setSatelliteIgnoreCellularServiceState(true));
        assertTrue(
                "Failed to set satellite TN scanning support",
                sMockSatelliteServiceManager.setSatelliteTnScanningSupport(false, false, true));
        assertTrue("Failed to set support disable satellite while enable in progress",
                sMockSatelliteServiceManager.setSupportDisableSatelliteWhileEnableInProgress(
                        false, true));
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_SUCCESS);
        sMockSatelliteServiceManager.setWaitToSend(false);
        sMockSatelliteServiceManager.setShouldRespondTelephony(true);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        sMockSatelliteServiceManager.mIsPointingUiOverridden = false;
        setUpSatelliteAccessAllowedAtDefaultTestLocation();
    }

    /**
     * Clean up after manual connect test cases
     *
     * @throws Exception exception
     */
    public void tearDown_ManualConnect() throws Exception {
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
        assertTrue("Failed to reset support disable satellite while enable in progress",
                sMockSatelliteServiceManager.setSupportDisableSatelliteWhileEnableInProgress(
                        true, false));

        // Move satellite to off state to clean up all pending resources
        // and reset telephony states.
        moveSatelliteToOffState();

        assertTrue("Failed to restore gateway service package name",
                sMockSatelliteServiceManager.restoreSatelliteGatewayServicePackageName());
        assertTrue("Failed to restore satellite service package name",
                sMockSatelliteServiceManager.restoreSatelliteServicePackageName());
    }

    /**
     * Clean up after auto connect test cases
     *
     * @throws Exception exception
     */
    public void tearDown_AutoConnect() throws Exception {
        cleanUpMockSim(SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_FET, true);
    }

    @Test
    @Ignore("b/449612427 - Need to fix and re-enable this test.")
    public void testCarrierRoamingNtnModeListener_AutoConnect() throws Exception {
        logd(TAG, "testCarrierRoamingNtnModeListener_AutoConnect");
        if (!shouldTestHybridConnectCarrierRoamingSatellite()) return;
        setUp_AutoConnect(true);

        CarrierRoamingNtnListenerTest listener = new CarrierRoamingNtnListenerTest();
        listener.clearModeChanges();

        grantSatellitePermission();
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult =
                sSatelliteManager.registerForModemStateChanged(
                        getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change result", callback.waitUntilResult(1));
        callback.clearModemStates();

        adoptShellIdentity();
        sTelephonyManager.registerTelephonyCallback(getContext().getMainExecutor(), listener);
        try {
            // Get NTN mode immediately after registering
            assertTrue("Timed out waiting for NTN mode change", listener.waitForModeChanged(1));
            assertTrue("Failed to verify NTN mode is enabled", listener.getNtnMode());
            assertEquals(SatelliteModemState.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            listener.clearModeChanges();

            // Satellite network is lost, no callback as hysteresis timeout is not expired
            sMockModemManager.changeNetworkService(SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_FET, false);
            assertFalse(listener.waitForModeChanged(1));
            assertEquals(SatelliteModemState.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            listener.clearModeChanges();

            // Callback is received after hysteresis timeout
            assertTrue(
                    "Timed out waiting for NTN mode change after hysteresis",
                    listener.waitForModeChanged(1, EXTERNAL_DEPENDENT_TIMEOUT));
            assertFalse(listener.getNtnMode());
            assertEquals(SatelliteModemState.SATELLITE_MODEM_STATE_OFF, callback.modemState);

            // Move back to satellite in service mode
            sMockModemManager.changeNetworkService(SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_FET, true);
            assertTrue("Timed out waiting for NTN mode change", listener.waitForModeChanged(1));
            assertTrue("Failed to verify NTN mode is enabled", listener.getNtnMode());
            assertEquals(SatelliteModemState.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            listener.clearModeChanges();
        } finally {
            sTelephonyManager.unregisterTelephonyCallback(listener);
            sSatelliteManager.unregisterForModemStateChanged(callback);
            revokeSatellitePermission();
            dropShellIdentity();
            tearDown_AutoConnect();
        }
    }

    @Test
    public void testCarrierRoamingNtnModeListener_ManualConnect() throws Exception {
        logd(TAG, "testCarrierRoamingNtnModeListener_ManualConnect");
        if (!shouldTestHybridConnectCarrierRoamingSatellite()) return;
        setUp_ManualConnect(true);

        CarrierRoamingNtnListenerTest listener = new CarrierRoamingNtnListenerTest();
        listener.clearModeChanges();

        grantSatellitePermission();
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult =
                sSatelliteManager.registerForModemStateChanged(
                        getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);

        if (!isSatelliteEnabled()) {
            requestSatelliteEnabledWithEmergencyMode(
                    true, false, true, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        }

        assertTrue(
                "Timed out waiting for modem to reach IDLE or NOT_CONNECTED state",
                callback.waitUntilModemIdleOrNotConnected());

        adoptShellIdentity();
        sTelephonyManager.registerTelephonyCallback(getContext().getMainExecutor(), listener);
        try {
            // Send satellite modem to in service
            sMockSatelliteServiceManager.sendOnSatelliteModemStateChanged(
                    SatelliteModemState.SATELLITE_MODEM_STATE_IN_SERVICE);
            assertTrue(
                    "Timed out waiting for modem state change result",
                    callback.waitForModemState(
                            SatelliteModemState.SATELLITE_MODEM_STATE_IN_SERVICE));
            assertTrue("Timed out waiting for NTN mode change", listener.waitForModeChanged(1));
            assertTrue("Failed to verify NTN mode is enabled", listener.getNtnMode());
            listener.clearModeChanges();

            // Satellite network is lost, no callback as hysteresis timeout is not expired
            sMockModemManager.changeNetworkService(SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_FET, false);
            assertFalse(listener.waitForModeChanged(1));
            assertEquals(SatelliteModemState.SATELLITE_MODEM_STATE_IN_SERVICE, callback.modemState);
            sMockSatelliteServiceManager.sendOnSatelliteModemStateChanged(
                    SatelliteModemState.SATELLITE_MODEM_STATE_OUT_OF_SERVICE);

            // Callback is received after hysteresis timeout
            assertTrue(
                    "Timed out waiting for modem state change result",
                    callback.waitForModemState(
                            SatelliteModemState.SATELLITE_MODEM_STATE_OUT_OF_SERVICE));
            assertFalse(listener.getNtnMode());

            // Clean up
            listener.clearModeChanges();
            callback.clearModemStates();
            sMockSatelliteServiceManager.sendOnSatelliteModemStateChanged(
                    SatelliteModemState.SATELLITE_MODEM_STATE_OFF);
            assertTrue(
                    "Timed out waiting for modem to turn off",
                    callback.waitForModemState(SatelliteManager.SATELLITE_MODEM_STATE_OFF));
        } finally {
            sTelephonyManager.unregisterTelephonyCallback(listener);
            sSatelliteManager.unregisterForModemStateChanged(callback);
            revokeSatellitePermission();
            dropShellIdentity();
            tearDown_ManualConnect();
            cleanUpMockSim(SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_FET, true);
        }
    }

    @Test
    @NotificationsTest
    public void testNotificationContent_AutoConnect() throws Exception {
        logd(TAG, "testNotificationContent_AutoConnect");
        if (!shouldTestHybridConnectCarrierRoamingSatellite()) return;

        CarrierRoamingNtnListenerTest ntnStateListener = new CarrierRoamingNtnListenerTest();
        ntnStateListener.clearModeChanges();

        try (NotificationListener listener = TestApis.notifications().createListener()) {
            try {
                adoptShellIdentity();
                sTelephonyManager.registerTelephonyCallback(
                        getContext().getMainExecutor(), ntnStateListener);

                setUp_AutoConnect(true);
                assertTrue(
                        "Timed out waiting for NTN mode change",
                        ntnStateListener.waitForModeChanged(1));
                assertTrue("Failed to verify NTN mode is enabled", ntnStateListener.getNtnMode());

                Context context = getContext();
                String expectedTitle = sMockSatelliteServiceManager.readStringFromOverlayConfig(
                        "satellite_notification_title");
                logd(TAG, "expectedTitle: " + expectedTitle);
                String expectedSummary = sMockSatelliteServiceManager.readStringFromOverlayConfig(
                        "satellite_notification_summary");
                logd(TAG, "expectedSummary: " + expectedSummary);

                NotificationListenerQuery satelliteNotificationQuery =
                        listener.query()
                                .wherePackageName()
                                .isEqualTo("com.android.phone")
                                .whereNotification()
                                .channelId()
                                .isEqualTo("satellite")
                                .whereNotification()
                                .tag()
                                .isEqualTo("SatelliteController");

                com.android.bedstead.nene.notifications.Notification satelliteNotification =
                        satelliteNotificationQuery.poll();

                assertNotNull(satelliteNotification);

                StatusBarNotification statusBarNotification =
                        satelliteNotification.getStatusBarNotification();

                assertNotNull(statusBarNotification);

                Notification notification = statusBarNotification.getNotification();
                assertNotNull(notification);

                Bundle notificationContents = notification.extras;
                assertNotNull(notificationContents);

                String actualTitle = notificationContents.getString(Notification.EXTRA_TITLE);
                logd(TAG, "actualTitle: " + actualTitle);
                String actualText = notificationContents.getString(Notification.EXTRA_TEXT);
                logd(TAG, "actualText: " + actualText);

                assertEquals(expectedTitle, actualTitle);
                assertEquals(expectedSummary, actualText);
            } finally {
                sTelephonyManager.unregisterTelephonyCallback(ntnStateListener);
                dropShellIdentity();
                tearDown_AutoConnect();
            }
        }
    }

    @Test
    @NotificationsTest
    public void testNotificationDismissed_AutoConnect() throws Exception {
        logd(TAG, "testNotificationDismissed_AutoConnect");
        if (!shouldTestHybridConnectCarrierRoamingSatellite()) return;

        CarrierRoamingNtnListenerTest ntnStateListener = new CarrierRoamingNtnListenerTest();
        ntnStateListener.clearModeChanges();

        try {
            adoptShellIdentity();
            sTelephonyManager.registerTelephonyCallback(
                    getContext().getMainExecutor(), ntnStateListener);

            setUp_AutoConnect(true);
            assertTrue(
                    "Timed out waiting for NTN mode change",
                    ntnStateListener.waitForModeChanged(1));
            assertTrue("Failed to verify NTN mode is enabled", ntnStateListener.getNtnMode());
            ntnStateListener.clearModeChanges();
            // triggers the satellite notification

            // satellite notification should be posted
            try (NotificationListener listener = TestApis.notifications().createListener()) {
                NotificationListenerQuery satelliteNotificationQuery =
                        listener.query()
                                .wherePackageName()
                                .isEqualTo("com.android.phone")
                                .whereNotification()
                                .channelId()
                                .isEqualTo("satellite")
                                .whereNotification()
                                .tag()
                                .isEqualTo("SatelliteController");
                Poll.forValue(
                                "testNotificationDismissed_AutoConnect: Notification posting",
                                satelliteNotificationQuery::poll)
                        .toNotBeNull()
                        .errorOnFail("Notification not posted")
                        .await();
            }

            // Satellite network is lost, no callback as hysteresis timeout is not expired
            ntnStateListener.clearModeChanges();
            sMockModemManager.changeNetworkService(SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_FET, false);
            assertFalse(ntnStateListener.waitForModeChanged(1));
            ntnStateListener.clearModeChanges();

            // Callback is received after hysteresis timeout
            assertTrue(
                    "Timed out waiting for NTN mode change after hysteresis",
                    ntnStateListener.waitForModeChanged(1, EXTERNAL_DEPENDENT_TIMEOUT));
            assertFalse(ntnStateListener.getNtnMode());

            try (NotificationListener dismissListener = TestApis.notifications().createListener()) {
                NotificationListenerQuery satelliteNotificationQuery =
                        dismissListener
                                .query()
                                .wherePackageName()
                                .isEqualTo("com.android.phone")
                                .whereNotification()
                                .channelId()
                                .isEqualTo("satellite")
                                .whereNotification()
                                .tag()
                                .isEqualTo("SatelliteController");
                Poll.forValue(
                                "testNotificationDismissed_AutoConnect: Notification dismissal",
                                satelliteNotificationQuery::poll)
                        .toBeNull()
                        .errorOnFail("Notification not dismissed")
                        .await();
            }
        } finally {
            sTelephonyManager.unregisterTelephonyCallback(ntnStateListener);
            dropShellIdentity();
            tearDown_AutoConnect();
        }
    }

    @Test
    @Ignore("b/509718939 - Enablement controller hybrid connect type not supported")
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL)
    public void testHybridUserRestrictionFlow() throws Exception {
        logd(TAG, "testHybridUserRestrictionFlow");
        if (!shouldTestHybridConnectCarrierRoamingSatellite()) return;
        setUp_ManualConnect(true);

        int subId = sEsosSubId;

        adoptShellIdentity();
        try {
            // 1. Check for no restrictions initially (should be enabled)
            verifySatelliteEnabledStatus(subId, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID, true);

            Set<Integer> restrictionReasons = sSatelliteManager
                    .getAttachRestrictionReasonsForCarrier(subId);
            assertFalse(restrictionReasons.contains(
                    SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));

            // 2. Request disabled by USER -> should add restriction
            requestSatelliteEnabled(subId, false, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
            verifySatelliteEnabledStatus(subId, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID, false);

            // 3. Check for USER restrictions
            restrictionReasons = sSatelliteManager.getAttachRestrictionReasonsForCarrier(subId);
            assertTrue(restrictionReasons.contains(
                    SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));

            // 4. Request enabled by USER -> should remove restriction
            requestSatelliteEnabled(subId, true, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
            verifySatelliteEnabledStatus(subId, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID, true);

            // 5. Check for no restrictions
            restrictionReasons = sSatelliteManager.getAttachRestrictionReasonsForCarrier(subId);
            assertFalse(restrictionReasons.contains(
                    SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));

        } finally {
            // Restore to enabled state
            requestSatelliteEnabled(subId, true, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
            dropShellIdentity();
            tearDown_ManualConnect();
            cleanUpMockSim(SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_FET, true);
        }
    }

    @Test
    @Ignore("b/509718939 - Enablement controller hybrid connect type not supported")
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL)
    public void testHybridUserRestrictionFlowWithOos() throws Exception {
        logd(TAG, "testHybridUserRestrictionFlowWithOos");
        if (!shouldTestHybridConnectCarrierRoamingSatellite()) return;
        setUp_ManualConnect(true);

        int subId = sEsosSubId;

        CarrierRoamingNtnListenerTest ntnListener = new CarrierRoamingNtnListenerTest();
        TelephonyManager subscriptionTelephonyManager =
                sTelephonyManager.createForSubscriptionId(subId);
        ServiceStateListenerTest serviceStateListener = registerServiceStateListener(subId);
        adoptShellIdentity();
        boolean originalWifiState = sWifiManager.isWifiEnabled();
        logd(TAG, "originalWifiState: " + originalWifiState);

        try {
            subscriptionTelephonyManager.registerTelephonyCallback(
                    getContext().getMainExecutor(), ntnListener);
            
            // Initially, device is in service (TN) -> should not be eligible
            assertTrue("Timeout waiting for NTN eligible callback",
                    ntnListener.waitForNtnEligible(1));
            assertFalse("Device should not be eligible initially (in service TN)", 
                    ntnListener.getNtnEligible());
            verifySatelliteEnabledStatus(subId, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID, true);
            ntnListener.clearModeChanges();

            if (originalWifiState) {
                logd(TAG, "Disabling wifi");
                sWifiManager.setWifiEnabled(false);
                sWifiStateReceiver.setWifiExpectedState(false);
                assertTrue("Timed out waiting for wifi state change",
                        sWifiStateReceiver.waitUntilWifiStateChanged());
                ntnListener.clearModeChanges();
            }

            // 1. Move device to out of service state to trigger eligibility
            logd(TAG, "Move device to out of service state");
            sMockModemManager.changeNetworkService(ESOS_SLOT_ID, MOCK_SIM_PROFILE_ID_TWN_FET, false);
            assertTrue("Timeout waiting for device to go out of service",
                    serviceStateListener.waitUntilOutOfService());

            // Wait for hysteresis timeout to become eligible
            assertTrue("Timed out waiting for NTN eligible callback after OOS",
                    ntnListener.waitForNtnEligible(1, 10000));
            assertTrue("Device should be eligible after OOS and hysteresis",
                    ntnListener.getNtnEligible());
            ntnListener.clearModeChanges();

            // 2. Request disabled by USER -> should become ineligible (restricted)
            logd(TAG, "Request disabled by USER");
            requestSatelliteEnabled(subId, false, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
            verifySatelliteEnabledStatus(subId, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID, false);

            // Should get callback immediately (or quickly) reporting NOT eligible
            assertTrue("Timeout waiting for NTN eligible callback after user disable",
                    ntnListener.waitForNtnEligible(1));
            assertFalse("Device should not be eligible after user disabled",
                    ntnListener.getNtnEligible());
            ntnListener.clearModeChanges();

            Set<Integer> restrictionReasons = sSatelliteManager.getAttachRestrictionReasonsForCarrier(subId);
            assertTrue(restrictionReasons.contains(
                    SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));

            // 3. Request enabled by USER -> should become eligible again
            logd(TAG, "Request enabled by USER");
            requestSatelliteEnabled(subId, true, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
            verifySatelliteEnabledStatus(subId, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID, true);

            // Should get callback reporting eligible
            assertTrue("Timeout waiting for NTN eligible callback after user enable",
                    ntnListener.waitForNtnEligible(1, 10000));
            assertTrue("Device should be eligible again after user enabled",
                    ntnListener.getNtnEligible());
            ntnListener.clearModeChanges();

            restrictionReasons = sSatelliteManager.getAttachRestrictionReasonsForCarrier(subId);
            assertFalse(restrictionReasons.contains(
                    SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER));

        } finally {
            if (originalWifiState) {
                logd(TAG, "Restoring wifi enabled state");
                sWifiManager.setWifiEnabled(true);
                sWifiStateReceiver.setWifiExpectedState(true);
                assertTrue("Timed out waiting for wifi state change",
                        sWifiStateReceiver.waitUntilWifiStateChanged());
            }
            subscriptionTelephonyManager.unregisterTelephonyCallback(ntnListener);
            sTelephonyManager.unregisterTelephonyCallback(serviceStateListener);
            // Restore to enabled state
            requestSatelliteEnabled(subId, true, CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_HYBRID);
            dropShellIdentity();
            tearDown_ManualConnect();
            cleanUpMockSim(SLOT_ID_0, MOCK_SIM_PROFILE_ID_TWN_FET, true);
        }
    }
}

