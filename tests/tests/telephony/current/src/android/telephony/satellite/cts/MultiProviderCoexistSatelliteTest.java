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
import static android.telephony.mockmodem.MockSimService.MOCK_SIM_PROFILE_ID_TWN_FET;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.SubscriptionManager;
import android.telephony.satellite.SatelliteManager;
import android.util.Pair;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;

import java.util.concurrent.TimeUnit;

public class MultiProviderCoexistSatelliteTest extends CarrierRoamingSatelliteTestBase {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String TAG = "MultiProviderCoexistSatelliteTest";
    private static final int NTN_ONLY_SLOT_ID = SLOT_ID_0;
    private static final int NTN_ONLY_SIM_PROFILE_ID = MOCK_SIM_PROFILE_ID_TWN_FET;
    private static final String NTN_ONLY_PHONE_NUMBER = PHONE_NUMBER_0;
    private static final int ESOS_SLOT_ID = SLOT_ID_1;
    private static final int ESOS_SIM_PROFILE_ID = MOCK_SIM_PROFILE_ID_TWN_CHT;
    private static final String ESOS_PHONE_NUMBER = PHONE_NUMBER_1;

    private static boolean sIsMultiSimDevice = false;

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
        sIsMultiSimDevice = sTelephonyManager.isMultiSimEnabled();

        grantSatellitePermission();
        setupMockSatelliteService();
        assertTrue("Failed to set CTS mode to true", sMockSatelliteServiceManager.setCtsMode(true));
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

        assertTrue(sMockSatelliteServiceManager.setCtsMode(false));
        afterAllCarrierRoamingTestsBase();
    }

    @Before
    public void setUp() throws Exception {
        logd(TAG, "setUp()");
        assumeTrue(
                "Device does not support satellite with mock service",
                shouldTestSatelliteWithMockService());
        if (!isSatelliteSupported()) {
            logd(
                    TAG,
                    "setUp: satellite is not supported yet, waiting for state change...");
            SatelliteSupportedStateCallbackTest callbackTest =
                    new SatelliteSupportedStateCallbackTest();
            Context context = InstrumentationRegistry.getInstrumentation().getContext();
            assertEquals(
                    "Failed to register for supported state changed in setUp",
                    SatelliteManager.SATELLITE_RESULT_SUCCESS,
                    sSatelliteManager.registerForSupportedStateChanged(
                            context.getMainExecutor(), callbackTest));
            try {
                for (int i = 0; i < 3; i++) {
                    assertTrue(
                            "Timeout waiting for supported state change in setUp (attempt " + (i + 1) + ")",
                            callbackTest.waitUntilResult(1));
                    if (callbackTest.isSupported) {
                        break;
                    }
                }
                assertTrue(
                        "Satellite is still not supported in setUp after waiting 3 times",
                        callbackTest.isSupported);
            } finally {
                sSatelliteManager.unregisterForSupportedStateChanged(callbackTest);
            }
        }
    }

    @After
    public void tearDown() throws Exception {
        logd(TAG, "tearDown()");
    }

    @Test
    public void testSelectBindingSatelliteSubscription_ntnOnly_manualConnect() throws Exception {
        logd(TAG, "testSelectBindingSatelliteSubscription_ntnOnly_manualConnect");
        assumeTrue(
                "Device does not support satellite with mock service",
                shouldTestSatelliteWithMockService());
        assumeTrue("Skip tests on non multi-SIM devices", sIsMultiSimDevice);
        assertEquals(getNumberOfActiveSubscriptions(), 0L);

        grantSatellitePermission();
        // Check if the device has a binding satellite subscription
        Pair<Integer, Integer> selectedSatelliteSubIdPairResult =
                requestSelectedNbIotSatelliteSubscriptionId();
        boolean isSatelliteSubIdSelected = false;
        int ntnOnlySubId = SubscriptionManager.INVALID_SUBSCRIPTION_ID;
        if (selectedSatelliteSubIdPairResult.first != null
                && selectedSatelliteSubIdPairResult.first
                != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            isSatelliteSubIdSelected = true;
            ntnOnlySubId = selectedSatelliteSubIdPairResult.first;
            assertTrue(isNtnOnlySubscription(ntnOnlySubId));
        }

        // Register callback for satellite subscription id changed event
        SelectedNbIotSatelliteSubscriptionCallbackTest
                selectedNbIotSatelliteSubscriptionCallbackTest =
                        new SelectedNbIotSatelliteSubscriptionCallbackTest();
        long registerResult =
                sSatelliteManager.registerForSelectedNbIotSatelliteSubscriptionChanged(
                        getContext().getMainExecutor(),
                        selectedNbIotSatelliteSubscriptionCallbackTest);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        selectedNbIotSatelliteSubscriptionCallbackTest.drainPermits();

        try {
            if (!isSatelliteSubIdSelected) {
                // Insert NTN-only SIM and set up NTN-only subscription
                logd(
                        TAG,
                        "testSelectBindingSatelliteSubscription_ntnOnly_manualConnect: "
                                + "insert NTN-only SIM and set up NTN-only subscription");
                setUpNtnOnlyTestEnvironment(
                        NTN_ONLY_SLOT_ID, NTN_ONLY_SIM_PROFILE_ID, NTN_ONLY_PHONE_NUMBER);

                // The NTN-only subscription should be selected as the binding
                // satellite subscription.
                waitForSelectedSatelliteSubscriptionChanged(
                        selectedNbIotSatelliteSubscriptionCallbackTest, sNtnOnlySubId);
                ntnOnlySubId = sNtnOnlySubId;
                selectedNbIotSatelliteSubscriptionCallbackTest.drainPermits();
            } else {
                logd(
                        TAG,
                        "testSelectBindingSatelliteSubscription_ntnOnly_manualConnect: "
                                + "no need to set up NTN-only subscription.");
            }

            // Insert manul-connect SIM and set up eSOS support for the subscription
            logd(
                    TAG,
                    "testSelectBindingSatelliteSubscription_ntnOnly_manualConnect: insert"
                        + " manual-connect SIM and set up eSOS support for the subscription");
            setUpManualConnectTestEnvironment(
                    ESOS_SLOT_ID, ESOS_SIM_PROFILE_ID, ESOS_PHONE_NUMBER, false, false, true);

            // The manual-connect subscription should be selected as the binding satellite
            // subscription.
            waitForSelectedSatelliteSubscriptionChanged(
                    selectedNbIotSatelliteSubscriptionCallbackTest, sEsosSubId);
            selectedNbIotSatelliteSubscriptionCallbackTest.drainPermits();

            // Move the device to out of the geofence region of the manual-connect subscription
            logd(
                    TAG,
                    "testSelectBindingSatelliteSubscription_ntnOnly_manualConnect: move the device"
                            + " to out of the geofence region of the manual-connect subscription");
            assertTrue(
                    sMockSatelliteServiceManager.setSatelliteAccessAllowedForSubscriptions(
                            false, null));

            // The NTN-only subscription should be selected as the binding
            // satellite subscription.
            waitForSelectedSatelliteSubscriptionChanged(
                    selectedNbIotSatelliteSubscriptionCallbackTest, ntnOnlySubId);
            selectedNbIotSatelliteSubscriptionCallbackTest.drainPermits();
        } finally {
            logd(
                    TAG,
                    "testSelectBindingSatelliteSubscription_ntnOnly_manualConnect: "
                            + "clean up test environments");
            grantSatellitePermission();
            sSatelliteManager.unregisterForSelectedNbIotSatelliteSubscriptionChanged(
                    selectedNbIotSatelliteSubscriptionCallbackTest);
            cleanUpManualConnectTestEnvironment(ESOS_SLOT_ID, ESOS_SIM_PROFILE_ID);
            cleanUpNtnOnlyTestEnvironment(NTN_ONLY_SLOT_ID, NTN_ONLY_SIM_PROFILE_ID);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SUPPORT_CARRIER_IDS_IN_GEOFENCE)
    public void testSelectBindingSatelliteSubscription_useCarrierIdInGeofence() throws Exception {
        logd(TAG, "testSelectBindingSatelliteSubscription_useCarrierIdInGeofence");
        assumeTrue(
                "Device does not support satellite with mock service",
                shouldTestSatelliteWithMockService());
        assertEquals(getNumberOfActiveSubscriptions(), 0L);

        grantSatellitePermission();
        // Check if the device has a binding satellite subscription
        Pair<Integer, Integer> selectedSatelliteSubIdPairResult =
                requestSelectedNbIotSatelliteSubscriptionId();
        boolean isSatelliteSubIdSelected = false;
        int ntnOnlySubId = SubscriptionManager.INVALID_SUBSCRIPTION_ID;
        if (selectedSatelliteSubIdPairResult.first != null
                && selectedSatelliteSubIdPairResult.first
                != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            isSatelliteSubIdSelected = true;
            ntnOnlySubId = selectedSatelliteSubIdPairResult.first;
            assertTrue(isNtnOnlySubscription(ntnOnlySubId));
        }

        // Register callback for satellite subscription id changed event
        SelectedNbIotSatelliteSubscriptionCallbackTest
                selectedNbIotSatelliteSubscriptionCallbackTest =
                        new SelectedNbIotSatelliteSubscriptionCallbackTest();
        long registerResult =
                sSatelliteManager.registerForSelectedNbIotSatelliteSubscriptionChanged(
                        getContext().getMainExecutor(),
                        selectedNbIotSatelliteSubscriptionCallbackTest);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        selectedNbIotSatelliteSubscriptionCallbackTest.drainPermits();

        try {
            // Insert manul-connect SIM and set up eSOS support for the subscription
            logd(
                    TAG,
                    "testSelectBindingSatelliteSubscription_useCarrierIdInGeofence: insert"
                        + " manual-connect SIM and set up eSOS support for the subscription");
            setUpManualConnectTestEnvironment(
                    SLOT_ID_0, ESOS_SIM_PROFILE_ID, ESOS_PHONE_NUMBER, false, false, true);

            // The manual-connect subscription should be selected as the binding satellite
            // subscription.
            waitForSelectedSatelliteSubscriptionChanged(
                    selectedNbIotSatelliteSubscriptionCallbackTest, sEsosSubId);
            selectedNbIotSatelliteSubscriptionCallbackTest.drainPermits();

            // Move the device to out of the geofence region of the manual-connect subscription
            logd(
                    TAG,
                    "testSelectBindingSatelliteSubscription_useCarrierIdInGeofence: move the device"
                            + " to out of the geofence region of the manual-connect subscription");
            assertTrue(
                    sMockSatelliteServiceManager.setSatelliteAccessAllowedForSubscriptions(
                            false, null));

            if (isSatelliteSubIdSelected) {
                // The NTN-only subscription should be selected as the binding
                // satellite subscription.
                waitForSelectedSatelliteSubscriptionChanged(
                        selectedNbIotSatelliteSubscriptionCallbackTest, ntnOnlySubId);
            } else {
                // No subscription should be selected as the binding satellite subscription.
                waitForSelectedSatelliteSubscriptionChanged(
                        selectedNbIotSatelliteSubscriptionCallbackTest,
                        SubscriptionManager.INVALID_SUBSCRIPTION_ID);
            }
            selectedNbIotSatelliteSubscriptionCallbackTest.drainPermits();

            logd(
                    TAG,
                    "testSelectBindingSatelliteSubscription_useCarrierIdInGeofence: "
                            + "reset the satellite access allowed for subscriptions");
            assertTrue(
                    sMockSatelliteServiceManager.setSatelliteAccessAllowedForSubscriptions(
                            true, null));

            logd(
                    TAG,
                    "testSelectBindingSatelliteSubscription_useCarrierIdInGeofence: "
                            + "override satellite access control config with carrier id");
            assertTrue(
                    sMockSatelliteServiceManager.setSatelliteAccessControlOverlayConfigs(
                            false,
                            true,
                            SATELLITE_S2_FILE_WITH_CONFIG_ID,
                            TimeUnit.MINUTES.toNanos(10),
                            "US",
                            SATELLITE_ACCESS_CONFIGURATION_FILE));

            logd(
                    "testSelectBindingSatelliteSubscription_useCarrierIdInGeofence: Set current"
                            + " location to Google Bangalore office where not support Satellite to"
                            + " clean up SatelliteController's mCurrentLocationCarrierIds cache");
            setTestProviderLocation(12.994021769576554, 12.994021769576554);
            verifyIsSatelliteAllowed(false);

            logd(
                    "testSelectBindingSatelliteSubscription_useCarrierIdInGeofence: Set current"
                            + " location to Google San Diego office");
            setTestProviderLocation(32.909808231041644, -117.18185788819781);
            verifyIsSatelliteAllowed(true);

            /*
             * The carrier ID of MOCK_SIM_PROFILE_ID_TWN_CHT is 1884, which is included in the list
             * of supported carrier IDs in San Diego office. Thus, the manual-connect subscription
             * should be selected as the binding satellite subscription.
             */
            waitForSelectedSatelliteSubscriptionChanged(
                    selectedNbIotSatelliteSubscriptionCallbackTest, sEsosSubId);
            selectedNbIotSatelliteSubscriptionCallbackTest.drainPermits();
        } finally {
            logd(
                    TAG,
                    "testSelectBindingSatelliteSubscription_useCarrierIdInGeofence: "
                            + "clean up test environments");
            grantSatellitePermission();
            sSatelliteManager.unregisterForSelectedNbIotSatelliteSubscriptionChanged(
                    selectedNbIotSatelliteSubscriptionCallbackTest);
            cleanUpManualConnectTestEnvironment(SLOT_ID_0, ESOS_SIM_PROFILE_ID);
        }
    }

    private static void waitForSelectedSatelliteSubscriptionChanged(
            SelectedNbIotSatelliteSubscriptionCallbackTest
                    selectedNbIotSatelliteSubscriptionCallbackTest,
            int expectedSatelliteSubId) throws Exception {
        int i = 0;
        while (i < 3) {
            selectedNbIotSatelliteSubscriptionCallbackTest.waitUntilResult(1);
            if (selectedNbIotSatelliteSubscriptionCallbackTest.mSelectedSubId
                    == expectedSatelliteSubId) {
                break;
            }
            i++;
        }
        if (i == 3) {
            fail("waitForSelectedSatelliteSubscriptionChanged: Timeout to receive "
                    + "onSelectedNbIotSatelliteSubscriptionChanged for subId="
                    + expectedSatelliteSubId);
        }
        selectedNbIotSatelliteSubscriptionCallbackTest.drainPermits();
    }
}
