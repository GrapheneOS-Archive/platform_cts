/*
 * Copyright (C) 2023 The Android Open Source Project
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

import static android.telephony.satellite.SatelliteManager.DATAGRAM_TYPE_SOS_MESSAGE;
import static android.telephony.satellite.SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT;
import static android.telephony.satellite.SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_ACCESS_BARRED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_DISABLE_IN_PROGRESS;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_ERROR;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_LOCATION_DISABLED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_MODEM_ERROR;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_NO_RESOURCES;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_REQUEST_ABORTED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_REQUEST_IN_PROGRESS;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_REQUEST_NOT_SUPPORTED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_RESULT_SUCCESS;

import static com.android.internal.telephony.satellite.SatelliteController.TIMEOUT_TYPE_EVALUATE_ESOS_PROFILES_PRIORITIZATION_DURATION_MILLIS;
import static com.android.internal.telephony.satellite.SatelliteController.TIMEOUT_TYPE_LAST_EMERGENCY_CALL_TIME;
import static com.android.internal.telephony.satellite.SatelliteController.TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.PendingIntent;
import android.app.UiAutomation;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.hardware.radio.RadioError;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.nfc.NfcAdapter;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OutcomeReceiver;
import android.os.PersistableBundle;
import android.os.Process;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.provider.Settings;
import android.telephony.CarrierConfigManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.telephony.cts.ServiceStateRadioStateListener;
import android.telephony.satellite.AntennaDirection;
import android.telephony.satellite.AntennaPosition;
import android.telephony.satellite.EarfcnRange;
import android.telephony.satellite.NtnSignalStrength;
import android.telephony.satellite.PointingInfo;
import android.telephony.satellite.PointingUiAppLaunchIntentAttributes;
import android.telephony.satellite.SatelliteAccessConfiguration;
import android.telephony.satellite.SatelliteCapabilities;
import android.telephony.satellite.SatelliteDatagram;
import android.telephony.satellite.SatelliteInfo;
import android.telephony.satellite.SatelliteManager;
import android.telephony.satellite.SatellitePosition;
import android.telephony.satellite.SatelliteSessionStats;
import android.telephony.satellite.SatelliteStateChangeListener;
import android.telephony.satellite.SatelliteSubscriberInfo;
import android.telephony.satellite.SatelliteSubscriberProvisionStatus;
import android.telephony.satellite.SystemSelectionSpecifier;
import android.telephony.satellite.stub.NTRadioTechnology;
import android.telephony.satellite.stub.SatelliteModemState;
import android.telephony.satellite.stub.SatelliteResult;
import android.text.TextUtils;
import android.util.Pair;
import android.uwb.UwbManager;

import androidx.test.InstrumentationRegistry;

import com.android.internal.telephony.flags.Flags;
import com.android.internal.telephony.nano.PersistAtomsProto.PersistAtoms;
import com.android.internal.telephony.satellite.DatagramController;
import com.android.internal.telephony.satellite.SatelliteServiceUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.Ignore;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class SatelliteManagerTestOnMockService extends SatelliteManagerOnMockServiceTestBase {
    private static final String ALLOW_MOCK_MODEM_PROPERTY = "persist.radio.allow_mock_modem";
    private static final boolean DEBUG = !"user".equals(Build.TYPE);
    private static final long TEST_SATELLITE_DEVICE_ALIGN_TIMEOUT_MILLIS = 100;
    private static final long TEST_SATELLITE_DEVICE_ALIGN_FOREVER_TIMEOUT_MILLIS = 100000;
    private static final long TEST_DATAGRAM_DELAY_IN_DEMO_MODE_TIMEOUT_MILLIS = 100;
    private static final long TEST_DATAGRAM_DELAY_IN_DEMO_MODE_TIMEOUT_LONG_MILLIS = 1000;
    private static final long MAX_WAIT_FOR_STATE_CHANGED_SECONDS = 5;
    private static final long MAX_SATELLITE_REQUEST_RETRY = 3;

    /* SatelliteCapabilities constant indicating that the radio technology is proprietary. */
    private static final Set<Integer> SUPPORTED_RADIO_TECHNOLOGIES;

    static {
        SUPPORTED_RADIO_TECHNOLOGIES = new HashSet<>();
        SUPPORTED_RADIO_TECHNOLOGIES.add(SatelliteManager.NT_RADIO_TECHNOLOGY_PROPRIETARY);
    }

    /* SatelliteCapabilities constant antenna position map received from satellite modem. */
    private static final Map<Integer, AntennaPosition> ANTENNA_POSITION_MAP;

    static {
        ANTENNA_POSITION_MAP = new HashMap<>();
        ANTENNA_POSITION_MAP.put(SatelliteManager.DISPLAY_MODE_OPENED,
                new AntennaPosition(new AntennaDirection(1, 1, 1),
                        SatelliteManager.DEVICE_HOLD_POSITION_PORTRAIT));
        ANTENNA_POSITION_MAP.put(SatelliteManager.DISPLAY_MODE_CLOSED,
                new AntennaPosition(new AntennaDirection(2, 2, 2),
                        SatelliteManager.DEVICE_HOLD_POSITION_LANDSCAPE_LEFT));
    }

    // The test data is stored at
    // vendor/google/services/ConfigUpdater/assets/cts_data/telephony_config_update/
    // v14 : [US - not allowed] [KR - allowed] [TW - not allowed]
    private static final String TEST_V14_CONFIG_DATA_CONTENT_LOCAL_URI =
            "file:///cts_test_06122024-test-v14-telephony_config.pb";
    private static final String TEST_V14_CONFIG_DATA_METADATA_LOCAL_URI =
            "file:///cts_test_06122024-test-v14-telephony_config-metadata.txt";
    // v15 : [US - allowed] [KR - allowed] [TW - not allowed]
    private static final String TEST_V15_CONFIG_DATA_CONTENT_LOCAL_URI =
            "file:///cts_test_01212025-test-v15-telephony_config.pb";
    private static final String TEST_V15_CONFIG_DATA_METADATA_LOCAL_URI =
            "file:///cts_test_01212025-test-v15-telephony_config-metadata.txt";
    // v16 : [US - allowed] [KR - allowed] [TW - allowed]
    private static final String TEST_V16_CONFIG_DATA_CONTENT_LOCAL_URI =
            "file:///cts_test_01212025-test-v16-telephony_config.pb";
    private static final String TEST_V16_CONFIG_DATA_METADATA_LOCAL_URI =
            "file:///cts_test_01212025-test-v16-telephony_config-metadata.txt";
    // v17 : [US - allowed] [KR - not allowed] [TW - not allowed]
    private static final String TEST_V17_CONFIG_DATA_CONTENT_LOCAL_URI =
            "file:///cts_test_01212025-test-v17-telephony_config.pb";
    private static final String TEST_V17_CONFIG_DATA_METADATA_LOCAL_URI =
            "file:///cts_test_01212025-test-v17-telephony_config-metadata.txt";

    // v21 has CarrierConfigManager.SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED
    private static final String TEST_V21_CONFIG_DATA_CONTENT_LOCAL_URI =
            "file:///cts_test_v21_telephony_config.pb";
    private static final String TEST_V21_CONFIG_DATA_METADATA_LOCAL_URI =
            "file:///cts_test_v21_telephony_config-metadata.txt";
    // v22 has CarrierConfigManager.SATELLITE_DATA_SUPPORT_ALL
    private static final String TEST_V22_CONFIG_DATA_CONTENT_LOCAL_URI =
            "file:///cts_test_v22_telephony_config.pb";
    private static final String TEST_V22_CONFIG_DATA_METADATA_LOCAL_URI =
            "file:///cts_test_v22_telephony_config-metadata.txt";
    // v23 has CarrierConfigManager.SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED
    private static final String TEST_V23_CONFIG_DATA_CONTENT_LOCAL_URI =
            "file:///cts_test_v23_telephony_config.pb";
    private static final String TEST_V23_CONFIG_DATA_METADATA_LOCAL_URI =
            "file:///cts_test_v23_telephony_config-metadata.txt";

    // v25 : [US - allowed] [KR - not allowed] [TW - not allowed]
    private static final String TEST_V25_CONFIG_DATA_CONTENT_LOCAL_URI =
            "file:///cts_test_v25_telephony_config.pb";
    private static final String TEST_V25_CONFIG_DATA_METADATA_LOCAL_URI =
            "file:///cts_test_v25_telephony_config-metadata.txt";
    // v26 : [US - allowed] [KR - not allowed] [TW - not allowed] with carrier_ids supports
    private static final String TEST_V26_CONFIG_DATA_CONTENT_LOCAL_URI =
            "file:///cts_test_v26_telephony_config.pb";
    private static final String TEST_V26_CONFIG_DATA_METADATA_LOCAL_URI =
            "file:///cts_test_v26_telephony_config-metadata.txt";

    private static final int VZW_CARRIER_ID = 1839;

    @BeforeClass
    public static void beforeAllTests() throws Exception {
        beforeAllSatelliteManagerTestsOnMockService(new int[] {NTRadioTechnology.PROPRIETARY});
    }

    @Test
    public void testServiceIsPublicAccessible() {
        if (!shouldTestSatellite()) {
            return;
        }
        SatelliteManager satelliteManager = (SatelliteManager) getContext().getSystemService(
                Context.SATELLITE_SERVICE);
        assertThat(satelliteManager).isNotNull();
    }

    @Test
    public void testRegisterStateChangeListener_unregisterNotRegistered_noOp() {
        if (!shouldTestSatelliteWithMockService()) {
            return;
        }
        SatelliteStateChangeListener listener = new TestSatelliteStateChangeListener();
        // listener is not registered, unregistering is no-op
        sSatelliteManager.unregisterStateChangeListener(listener);
    }

    @Test
    public void testRegisterStateChangeListener_withReadPhoneStatePermission_noThrows() {
        if (!shouldTestSatelliteWithMockService()) {
            return;
        }

        // READ_PHONE_STATE has been granted for this test suite in AndroidManifest
        assertThat(getContext().checkSelfPermission(Manifest.permission.READ_PHONE_STATE))
                .isEqualTo(PackageManager.PERMISSION_GRANTED);
        SatelliteStateChangeListener listener = new TestSatelliteStateChangeListener();

        try {
            sSatelliteManager.registerStateChangeListener(getContext().getMainExecutor(), listener);
        } finally {
            sSatelliteManager.unregisterStateChangeListener(listener);
        }
    }

    @Test
    public void testStateChangeListener_onRegistration_getNotified() {
        if (!shouldTestSatelliteWithMockService()) {
            return;
        }

        assertThat(mIsEnabled).isTrue();
        SatelliteStateChangeListener listener = new TestSatelliteStateChangeListener();
        try {
            grantSatelliteAndReadBasicPhoneStatePermissions();
            requestSatelliteEnabled(false);
            assertThat(isSatelliteEnabled()).isFalse();

            sSatelliteManager.registerStateChangeListener(getContext().getMainExecutor(), listener);

            assertIsEnabledState(true /* expectedIsEnabledStateChanged */,
                    false /* expectedIsEnabledState */);
        } finally {
            // Clean up
            sSatelliteManager.unregisterStateChangeListener(listener);
            revokeSatellitePermission();
        }
    }

    @Test
    public void testStateChangeListener_duringRegistration_getNotified() {
        if (!shouldTestSatelliteWithMockService()) {
            return;
        }

        assertThat(mIsEnabled).isTrue();
        SatelliteStateChangeListener listener = new TestSatelliteStateChangeListener();
        try {
            grantSatelliteAndReadBasicPhoneStatePermissions();
            sSatelliteManager.registerStateChangeListener(getContext().getMainExecutor(), listener);

            requestSatelliteEnabled(false);
            assertThat(isSatelliteEnabled()).isFalse();

            assertIsEnabledState(true /* expectedIsEnabledStateChanged */,
                    false /* expectedIsEnabledState */);
        } finally {
            sSatelliteManager.unregisterStateChangeListener(listener);
            requestSatelliteEnabled(true);
            revokeSatellitePermission();
        }
    }

    @Test
    public void testStateChangeListener_afterRegistration_notNotified() {
        if (!shouldTestSatelliteWithMockService()) {
            return;
        }

        assertThat(mIsEnabled).isTrue();
        SatelliteStateChangeListener listener = new TestSatelliteStateChangeListener();
        try {
            grantSatelliteAndReadBasicPhoneStatePermissions();
            sSatelliteManager.registerStateChangeListener(getContext().getMainExecutor(), listener);
            sSatelliteManager.unregisterStateChangeListener(listener);

            requestSatelliteEnabled(false);
            assertThat(isSatelliteEnabled()).isFalse();

            assertIsEnabledState(false /* expectedIsEnabledStateChanged */,
                    true /* expectedIsEnabledState */);
        } finally {
            // Clean up. If listener has been unregistered, redo it is a no-op
            sSatelliteManager.unregisterStateChangeListener(listener);
            requestSatelliteEnabled(true);
            revokeSatellitePermission();
        }
    }

    @Test
    public void testProvisionSatelliteService() {
        logd("testProvisionSatelliteService: start");

        grantSatellitePermission();
        try {
            // Obtain carrier id for the active subscription.
            // CTS mark the active subscription as NTN-only, which will make satellite metrics to
            // mark the field is_ntn_only_carrier as true for the active subscription.
            SubscriptionInfo info =
                    sSubscriptionManager.getActiveSubscriptionInfo(sNtnOnlySubId);
            int carrierId = info.getCarrierId();

            LinkedBlockingQueue<Integer> error = new LinkedBlockingQueue<>(1);
            SatelliteProvisionStateCallbackTest satelliteProvisionStateCallback =
                    new SatelliteProvisionStateCallbackTest();
            long registerError = sSatelliteManager.registerForProvisionStateChanged(
                    getContext().getMainExecutor(), satelliteProvisionStateCallback);
            assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerError);
            assertTrue(
                    "Timed out waiting for satellite deprovisioning callback",
                    satelliteProvisionStateCallback.waitUntilResult(1));

            if (isSatelliteProvisioned()) {
                // Do not verify metrics here as metrics data was cleared in setup.
                logd("testProvisionSatelliteService: dreprovision the device");
                deprovisionSatelliteForDevice();
                assertTrue(
                        "Timed out waiting for satellite deprovisioning callback",
                        satelliteProvisionStateCallback.waitUntilResult(1));
                assertFalse(satelliteProvisionStateCallback.isProvisioned);
                // Satellite controller metric: Device is not provisioned.
                verifyMetricsForProvisionSatelliteService(carrierId, false);
            }

            logd("testProvisionSatelliteService: successfully provision");
            satelliteProvisionStateCallback.clearProvisionedStates();
            assertTrue("Failed to provision satellite", provisionSatellite());
            assertTrue(
                    "Timed out waiting for satellite deprovisioning callback",
                    satelliteProvisionStateCallback.waitUntilResult(1));
            assertTrue(
                    "Satellite should be provisioned",
                    satelliteProvisionStateCallback.isProvisioned);
            // Satellite controller metric: Device is provisioned.
            verifyMetricsForProvisionSatelliteService(carrierId, true);

            logd("testProvisionSatelliteService: successfully deprovision");
            satelliteProvisionStateCallback.clearProvisionedStates();
            assertTrue("Failed to deprovision satellite", deprovisionSatellite());
            assertTrue(
                    "Timed out waiting for satellite deprovisioning callback",
                    satelliteProvisionStateCallback.waitUntilResult(1));
            assertFalse(satelliteProvisionStateCallback.isProvisioned);
            // Satellite controller metric: Device is not provisioned.
            verifyMetricsForProvisionSatelliteService(carrierId, false);

            logd("testProvisionSatelliteService: provision and cancel");
            satelliteProvisionStateCallback.clearProvisionedStates();
            CancellationSignal cancellationSignal = new CancellationSignal();
            String mText = "This is test provision data.";
            byte[] testProvisionData = mText.getBytes();
            sSatelliteManager.provisionService(TOKEN, testProvisionData, cancellationSignal,
                    getContext().getMainExecutor(), error::offer);

            Integer errorCode;
            try {
                errorCode = error.poll(TIMEOUT, TimeUnit.MILLISECONDS);
                cancellationSignal.cancel();
            } catch (InterruptedException ex) {
                fail("testProvisionSatelliteService: Got InterruptedException ex=" + ex);
                return;
            }
            assertNotNull(errorCode);
            assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, (long) errorCode);

            // Provision succeeded and then got canceled - deprovisioned
            assertTrue(
                    "Timed out waiting for satellite deprovisioning callback",
                    satelliteProvisionStateCallback.waitUntilResult(2));
            assertEquals(2, satelliteProvisionStateCallback.getTotalCountOfProvisionedStates());
            assertTrue(
                    "Expected satellite provisioned state to be true",
                    satelliteProvisionStateCallback.getProvisionedState(0));
            assertFalse(satelliteProvisionStateCallback.getProvisionedState(1));
            assertFalse(satelliteProvisionStateCallback.isProvisioned);
            assertFalse(isSatelliteProvisioned());
            // Satellite controller metric: Device is not provisioned.
            verifyMetricsForProvisionSatelliteService(carrierId, false);
        } finally {
            revokeSatellitePermission();
        }
    }

    private void verifyMetricsForProvisionSatelliteService(
            int carrierId, boolean expectedProvisionStatus) {
        PersistAtoms atoms = sMockSatelliteServiceManager.pullMetricsAtomsViaDumpsys(false);
        if (atoms != null) {
            boolean isProvisionedFound =
                    Arrays.stream(atoms.satelliteController)
                            .filter(atom -> atom.carrierId == carrierId)
                            .anyMatch(atom -> atom.isNtnOnlyCarrier && atom.isProvisioned);
            assertEquals(expectedProvisionStatus, isProvisionedFound);
        } else {
            fail("verifyMetricsForProvisionSatelliteService: atoms is null");
        }
    }

    @Test
    public void testPointingUICrashHandling() {
        if (!shouldTestSatelliteWithMockService()) {
            return;
        }

        try {
            grantSatellitePermission();

            assertTrue("Satellite should be provisioned", isSatelliteProvisioned());
            assertTrue("Satellite should be enabled", isSatelliteEnabled());

            assertTrue(
                    "Failed to override external satellite pointing UI class name",
                    sMockSatelliteServiceManager.overrideExternalSatellitePointingUiClassName());
            sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();

            // Start Pointing UI app
            sendSatelliteDatagramSuccess(false, false);

            // Forcefully stop the Pointing UI app
            sMockSatelliteServiceManager.clearStopPointingUiActivity();
            assertTrue(
                    "Failed to stop external mock pointing UI",
                    sMockSatelliteServiceManager.stopExternalMockPointingUi());
            assertTrue(
                    "Timed out waiting for mock pointing UI activity to stop",
                    sMockSatelliteServiceManager.waitForEventMockPointingUiActivityStopped(1));
            sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();
            // Check if the Pointing UI app restarted
            assertTrue(
                    "Timed out waiting for mock pointing UI activity to start",
                    sMockSatelliteServiceManager.waitForEventMockPointingUiActivityStarted(1));

            // Kill the Pointing UI app multiple times and check if it is restarted everytime
            for (int i = 0; i < 10; i++) {
                sMockSatelliteServiceManager.clearStopPointingUiActivity();
                // Forcefully stop the Pointing UI app again
                assertTrue(
                        "Failed to stop external mock pointing UI",
                        sMockSatelliteServiceManager.stopExternalMockPointingUi());
                assertTrue(
                        "Timed out waiting for mock pointing UI activity to stop",
                        sMockSatelliteServiceManager.waitForEventMockPointingUiActivityStopped(1));
                sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();
                // Check if the Pointing UI app has restarted
                assertTrue(
                        "Timed out waiting for mock pointing UI activity to start",
                        sMockSatelliteServiceManager.waitForEventMockPointingUiActivityStarted(1));
            }
        } finally {
            revokeSatellitePermission();
            assertTrue(
                    "Failed to restore satellite pointing UI class name",
                    sMockSatelliteServiceManager.overrideSatellitePointingUiClassName());
        }
    }

    @Test
    public void testSatelliteRequestEnabled() throws Exception {
        logd("testSatelliteRequestEnabled");
        assumeTrue(
                "MockSatelliteServiceManager is null but expected not null",
                sMockSatelliteServiceManager != null);
        grantSatellitePermission();

        LocationSettingBroadcastReceiver locationSettingReceiver =
                registerLocationSettingReceiver(getContext());
        logd("testSatelliteRequestEnabled: locationSettingReceiver registered");
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_LAST_EMERGENCY_CALL_TIME, 0));

        /*
         * When the LocationManager is disabled :
         * 1) Set location inside or outside of geofence
         * 2) Check both requestSatelliteEnabled and requestIsCommunicationAllowedForCurrentLocation
         *  - result is SATELLITE_RESULT_LOCATION_DISABLED
         */
        if (sLocationManager.isLocationEnabled()) {
            logd("testSatelliteRequestEnabled: Disable location settings");
            sLocationManager.setLocationEnabledForUser(false, Process.myUserHandle());
            verifyLocationDisabledEventReceived(locationSettingReceiver, TIMEOUT);
        }
        logd(
                "testSatelliteRequestEnabled: "
                        + "Set a location inside of the geofence data (San Diego office)");
        verifySatelliteNotAllowedErrorReason(SATELLITE_RESULT_LOCATION_DISABLED);
        int result = requestSatelliteEnabledWithResult(true, TIMEOUT);
        assertEquals(SatelliteManager.SATELLITE_RESULT_LOCATION_DISABLED, result);

        /*
         * When the LocationManager is enabled and cache is valid :
         * 1) Set location outside of geofence
         * - The result of requestSatelliteEnabled is SATELLITE_RESULT_ACCESS_BARRED
         * 2) Check the result of requestIsCommunicationAllowedForCurrentLocation once more
         */
        logd("testSatelliteRequestEnabled: Enable location settings and wait for processing");
        sLocationManager.setLocationEnabledForUser(true, Process.myUserHandle());
        assertTrue(
                "Failed to set satellite communication allowed for current location cache",
                sMockSatelliteServiceManager
                        .setIsSatelliteCommunicationAllowedForCurrentLocationCache("enable"));
        verifyLocationEnabledEventReceived(locationSettingReceiver, TIMEOUT);
        unregisterLocationSettingReceiver(getContext(), locationSettingReceiver);

        logd(
                "testSatelliteRequestEnabled: Set current location outside of the geofence data"
                        + " (Bangalore office), again");
        setTestProviderLocation(12.997138153769894, 77.66099948612018);
        grantSatellitePermission();
        result = requestSatelliteEnabledWithResult(true, TIMEOUT);
        assertEquals(SATELLITE_RESULT_ACCESS_BARRED, result);
        verifyIsSatelliteAllowed(false);

        logd(
                "testSatelliteRequestEnabled: "
                        + "Set a location inside of the geofence data (San Diego office)");
        setTestProviderLocation(32.909808231041644, -117.18185788819781);
        grantSatellitePermission();
        result = requestSatelliteEnabledWithResult(true, TIMEOUT);
        assertEquals(SATELLITE_RESULT_SUCCESS, result);
        verifyIsSatelliteAllowed(true);

        locationSettingReceiver.drainAllPermits();
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteModemStateChanged() {
        grantSatellitePermission();

        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        boolean originalEnabledState = isSatelliteEnabled();
        boolean registerCallback = false;
        if (originalEnabledState) {
            registerCallback = true;

            long registerResult = sSatelliteManager.registerForModemStateChanged(
                    getContext().getMainExecutor(), callback);
            assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

            requestSatelliteEnabled(false);

            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }
        if (!registerCallback) {
            long registerResult = sSatelliteManager
                    .registerForModemStateChanged(getContext().getMainExecutor(),
                            callback);
            assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
        }

        assertTrue(
                "Failed to connect to satellite gateway service",
                sMockSatelliteServiceManager.connectSatelliteGatewayService());
        sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();
        requestSatelliteEnabled(true);

        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE, callback.getModemState(1));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        assertTrue(
                "Timed out waiting for remote satellite gateway service to connect",
                sMockSatelliteServiceManager.waitForRemoteSatelliteGatewayServiceConnected(1));

        SatelliteModemStateCallbackTest
                callback1 = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager
                .registerForModemStateChanged(getContext().getMainExecutor(), callback1);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback1.waitUntilResult(1));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE, callback1.modemState);
        sSatelliteManager.unregisterForModemStateChanged(callback);

        assertTrue(
                "Failed to set satellite listening timeout duration",
                sMockSatelliteServiceManager.setSatelliteListeningTimeoutDuration(
                        TEST_SATELLITE_LISTENING_TIMEOUT_MILLIS));

        // Verify state transitions: IDLE -> TRANSFERRING -> LISTENING -> IDLE
        sendSatelliteDatagramWithSuccessfulResult(callback1, true);

        assertTrue(
                "Failed to set satellite listening timeout duration",
                sMockSatelliteServiceManager.setSatelliteListeningTimeoutDuration(
                        TEST_SATELLITE_LISTENING_FOREVER_TIMEOUT_MILLIS));

        // Move to LISTENING state
        sendSatelliteDatagramWithSuccessfulResult(callback1, false);

        // Verify state transitions: LISTENING -> TRANSFERRING -> LISTENING
        receiveSatelliteDatagramWithSuccessfulResult(callback1);

        // Verify state transitions: LISTENING -> TRANSFERRING -> IDLE
        sendSatelliteDatagramWithFailedResult(callback1);

        // Move to LISTENING state
        sendSatelliteDatagramWithSuccessfulResult(callback1, false);

        // Verify state transitions: LISTENING -> TRANSFERRING -> IDLE
        receiveSatelliteDatagramWithFailedResult(callback1);

        callback1.clearModemStates();
        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", callback1.waitUntilModemOff());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback1.modemState);
        assertFalse(isSatelliteEnabled());
        assertTrue(
                "Timed out waiting for remote satellite gateway service to disconnect",
                sMockSatelliteServiceManager.waitForRemoteSatelliteGatewayServiceDisconnected(1));

        sSatelliteManager.unregisterForModemStateChanged(callback1);
        assertTrue(
                "Failed to set satellite listening timeout duration",
                sMockSatelliteServiceManager.setSatelliteListeningTimeoutDuration(0));
        assertTrue(
                "Failed to restore satellite gateway service package name",
                sMockSatelliteServiceManager.restoreSatelliteGatewayServicePackageName());

        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteEnableErrorHandling() {
        assumeTrue("TelephonyManager is null but expected not null", sTelephonyManager != null);

        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        boolean originalEnabledState = isSatelliteEnabled();
        boolean registerCallback = false;
        if (originalEnabledState) {
            registerCallback = true;

            long registerResult = sSatelliteManager.registerForModemStateChanged(
                    getContext().getMainExecutor(), callback);
            assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

            requestSatelliteEnabled(false);

            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }
        if (!registerCallback) {
            long registerResult = sSatelliteManager
                    .registerForModemStateChanged(getContext().getMainExecutor(),
                            callback);
            assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
        }

        callback.clearModemStates();
        requestSatelliteEnabled(true, true, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE, callback.getModemState(1));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        requestSatelliteEnabled(true, true, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        requestSatelliteEnabled(true, false, SatelliteManager.SATELLITE_RESULT_SUCCESS);

        callback.clearModemStates();
        turnRadioOff();
        grantSatellitePermission();
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(1));
        assertFalse(isSatelliteEnabled());

        // Cannot turn on satellite when radio is OFF
        requestSatelliteEnabled(true, true, SatelliteManager.SATELLITE_RESULT_INVALID_MODEM_STATE);
        requestSatelliteEnabled(false);

        turnRadioOn();
        grantSatellitePermission();
        assertFalse(callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(1));
        assertFalse(isSatelliteEnabled());

        callback.clearModemStates();
        requestSatelliteEnabled(true, true, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE, callback.getModemState(1));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        callback.clearModemStates();
        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
        assertFalse(isSatelliteEnabled());

        sSatelliteManager.unregisterForModemStateChanged(callback);
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteDatagramReceivedAck() {
        grantSatellitePermission();

        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteDatagramCallbackTest satelliteDatagramCallback =
                new SatelliteDatagramCallbackTest();
        sSatelliteManager.registerForIncomingDatagram(
                getContext().getMainExecutor(), satelliteDatagramCallback);

        String receivedText = "This is a test datagram message from satellite";
        android.telephony.satellite.stub.SatelliteDatagram receivedDatagram =
                new android.telephony.satellite.stub.SatelliteDatagram();
        receivedDatagram.data = receivedText.getBytes();
        sMockSatelliteServiceManager.sendOnSatelliteDatagramReceived(receivedDatagram, 0);

        assertTrue(
                "Timed out waiting for satellite datagram callback",
                satelliteDatagramCallback.waitUntilResult(1));
        assertArrayEquals(
                satelliteDatagramCallback.mDatagram.getSatelliteDatagram(),
                receivedText.getBytes());

        // Compute next received datagramId using current ID and verify it is correct.
        long nextDatagramId =
                ((satelliteDatagramCallback.mDatagramId + 1) % DatagramController.MAX_DATAGRAM_ID);
        sMockSatelliteServiceManager.sendOnSatelliteDatagramReceived(receivedDatagram, 0);
        assertTrue(
                "Timed out waiting for satellite datagram callback",
                satelliteDatagramCallback.waitUntilResult(1));
        assertThat(satelliteDatagramCallback.mDatagramId).isEqualTo(nextDatagramId);

        sSatelliteManager.unregisterForIncomingDatagram(satelliteDatagramCallback);
        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteCapabilities() {
        logd("testRequestSatelliteCapabilities");
        grantSatellitePermission();

        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        final AtomicReference<SatelliteCapabilities> capabilities = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<SatelliteCapabilities, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(SatelliteCapabilities result) {
                        logd("testRequestSatelliteCapabilities: onResult");
                        capabilities.set(result);

                        assertNotNull(result);
                        assertNotNull(result.getSupportedRadioTechnologies());
                        assertThat(SUPPORTED_RADIO_TECHNOLOGIES)
                                .isEqualTo(result.getSupportedRadioTechnologies());
                        assertThat(POINTING_TO_SATELLITE_REQUIRED)
                                .isEqualTo(result.isPointingRequired());
                        assertThat(MAX_BYTES_PER_DATAGRAM)
                                .isEqualTo(result.getMaxBytesPerOutgoingDatagram());
                        assertNotNull(result.getAntennaPositionMap());
                        assertThat(ANTENNA_POSITION_MAP).isEqualTo(result.getAntennaPositionMap());
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        logd("testRequestSatelliteCapabilities: onError");
                        errorCode.set(exception.getErrorCode());
                    }
                };

        sMockSatelliteServiceManager.setSupportedRadioTechnologies(
                new int[] {NTRadioTechnology.PROPRIETARY});
        sSatelliteManager.requestCapabilities(getContext().getMainExecutor(), receiver);

        revokeSatellitePermission();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SYSTEM_SELECTION_SPECIFIER_ENHANCEMENT)
    public void testRequestPointingUiAppLaunchIntent() throws Exception {
        if (!shouldTestSatelliteWithMockService()) {
            logd(
                    "testRequestPointingUiAppLaunchIntent: skipping test due to mock service not"
                            + " available");
            return;
        }

        logd("testRequestPointingUiAppLaunchIntent: start");
        try {
            grantSatellitePermission();

            PointingUiAppLaunchIntentAttributes attributes =
                    new PointingUiAppLaunchIntentAttributes(true, false, true);
            final AtomicReference<PendingIntent> pendingIntent = new AtomicReference<>();
            final AtomicReference<Integer> errorCode = new AtomicReference<>();
            CountDownLatch latch = new CountDownLatch(1);

            OutcomeReceiver<PendingIntent, SatelliteManager.SatelliteException> receiver =
                    new OutcomeReceiver<>() {
                        @Override
                        public void onResult(PendingIntent result) {
                            pendingIntent.set(result);
                            latch.countDown();
                        }

                        @Override
                        public void onError(SatelliteManager.SatelliteException exception) {
                            errorCode.set(exception.getErrorCode());
                            latch.countDown();
                        }
                    };

            sSatelliteManager.requestPointingUiAppLaunchIntent(
                    attributes, getContext().getMainExecutor(), receiver);

            assertTrue(
                    "Timed out waiting for pointing UI app launch intent",
                    latch.await(TIMEOUT, TimeUnit.MILLISECONDS));
            assertNotNull(pendingIntent.get());
            assertNull(errorCode.get());

            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .adoptShellPermissionIdentity("android.permission.GET_INTENT_SENDER_INTENT");

            Intent intent = pendingIntent.get().getIntent();
            assertNotNull(intent);
            assertEquals(
                    sMockSatelliteServiceManager.getPackageName(), intent.getComponent().getPackageName());
            assertEquals(
                    MockPointingUiActivity.class.getName(), intent.getComponent().getClassName());
            assertEquals(
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION | Intent.FLAG_ACTIVITY_CLEAR_TOP,
                    intent.getFlags());

            Bundle bundle = intent.getExtras();
            assertNotNull(bundle);
            assertTrue("needFullScreen should be true", bundle.getBoolean("needFullScreen", true));
            assertFalse(bundle.getBoolean("isDemoMode", false));
            assertTrue("isEmergency should be true", bundle.getBoolean("isEmergency", true));
        } finally {
            revokeSatellitePermission();
        }
    }

    @Test
    public void testSendSatelliteDatagram_success() {
        logd("testSendSatelliteDatagram_success");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        for (int i = 0; i < 5; i++) {
            logd("testSendSatelliteDatagram_success: moveToSendingState");
            assertTrue("Satellite should be enabled", isSatelliteEnabled());
            moveToSendingState();

            logd("testSendSatelliteDatagram_success: Disable satellite");
            SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
            long registerResult =
                    sSatelliteManager.registerForModemStateChanged(
                            getContext().getMainExecutor(), callback);
            assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

            SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                    startTransmissionUpdates();
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();

            // Datagram transfer state should change from SENDING to FAILED and then IDLE.
            assertTrue(
                    "Timed out waiting for send datagram state change",
                    transmissionUpdateCallback.waitUntilOnSendDatagramStateChanged(2));
            assertThat(transmissionUpdateCallback.getNumOfSendDatagramStateChanges()).isEqualTo(2);
            assertThat(transmissionUpdateCallback.getSendDatagramStateChange(0))
                    .isEqualTo(
                            new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                    SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_FAILED,
                                    1,
                                    SATELLITE_RESULT_REQUEST_ABORTED));
            assertThat(transmissionUpdateCallback.getSendDatagramStateChange(1))
                    .isEqualTo(
                            new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                    SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                    0,
                                    SatelliteManager.SATELLITE_RESULT_SUCCESS));
            stopTransmissionUpdates(transmissionUpdateCallback);

            logd("testSendSatelliteDatagram_success: Enable satellite");
            requestSatelliteEnabled(true);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
            assertTrue("Satellite should be enabled", isSatelliteEnabled());
            sSatelliteManager.unregisterForModemStateChanged(callback);

            logd("testSendSatelliteDatagram_success: sendSatelliteDatagramSuccess");
            sendSatelliteDatagramSuccess(true, true);
        }
        revokeSatellitePermission();
    }

    @Test
    public void testSendSatelliteDatagram_failure() {
        logd("testSendSatelliteDatagram_failure");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest callback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, callback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_failure: Got InterruptedException in waiting"
                            + " for the startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        // Send satellite datagram
        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_ERROR);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_failure: Got InterruptedException in waiting"
                            + " for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SATELLITE_RESULT_ERROR);

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) SENDING to SENDING_FAILED
         * 2) SENDING_FAILED to IDLE
         */
        int expectedNumOfEvents = 3;
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(expectedNumOfEvents));
        assertThat(callback.getNumOfSendDatagramStateChanges()).isEqualTo(expectedNumOfEvents);
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_FAILED,
                                0,
                                SATELLITE_RESULT_ERROR));
        assertThat(callback.getSendDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        callback.clearSendDatagramStateChanges();
        sSatelliteManager.stopTransmissionUpdates(
                callback, getContext().getMainExecutor(), resultListener::offer);
        revokeSatellitePermission();
    }

    @Test
    public void testSendMultipleSatelliteDatagrams_success() {
        logd("testSendMultipleSatelliteDatagrams_success");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest callback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, callback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendMultipleSatelliteDatagrams_success: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();

        // Wait to process datagrams so that datagrams are added to pending list.
        sMockSatelliteServiceManager.setWaitToSend(true);

        // Send three datagrams to observe how pendingCount is updated
        // after processing one datagram at a time.
        callback.clearSendDatagramRequested();
        LinkedBlockingQueue<Integer> resultListener1 = new LinkedBlockingQueue<>(1);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener1::offer);
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(1));
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertTrue(
                "Timed out waiting for send datagram requested",
                callback.waitUntilOnSendDatagramRequested(1));
        assertEquals(1, callback.getNumOfSendDatagramRequestedChanges());
        assertEquals(DATAGRAM_TYPE_SOS_MESSAGE, callback.getSendDatagramRequestedType(0));

        callback.clearSendDatagramStateChanges();
        callback.clearSendDatagramRequested();
        LinkedBlockingQueue<Integer> resultListener2 = new LinkedBlockingQueue<>(1);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener2::offer);
        assertTrue(
                "Timed out waiting for send datagram requested",
                callback.waitUntilOnSendDatagramRequested(1));
        assertEquals(1, callback.getNumOfSendDatagramRequestedChanges());
        assertEquals(DATAGRAM_TYPE_SOS_MESSAGE, callback.getSendDatagramRequestedType(0));

        callback.clearSendDatagramRequested();
        LinkedBlockingQueue<Integer> resultListener3 = new LinkedBlockingQueue<>(1);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener3::offer);
        assertTrue(
                "Timed out waiting for send datagram requested",
                callback.waitUntilOnSendDatagramRequested(1));
        assertEquals(1, callback.getNumOfSendDatagramRequestedChanges());
        assertEquals(DATAGRAM_TYPE_SOS_MESSAGE, callback.getSendDatagramRequestedType(0));

        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));

        // Send first datagram: SENDING to SENDING_SUCCESS
        assertTrue(
                "Failed to send saved datagram", sMockSatelliteServiceManager.sendSavedDatagram());

        try {
            errorCode = resultListener1.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendMultipleSatelliteDatagrams_success: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        int expectedNumOfEvents = 1;
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(expectedNumOfEvents));

        // Pending count is 2 as there are 2 datagrams to be sent.
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                                2,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));

        // Send second datagram: SENDING to SENDING_SUCCESS
        // callback.clearSendDatagramStateChanges();
        assertTrue(
                "Failed to send saved datagram", sMockSatelliteServiceManager.sendSavedDatagram());

        try {
            errorCode = resultListener2.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendMultipleSatelliteDatagrams_success: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        expectedNumOfEvents = 2;
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(expectedNumOfEvents));
        assertThat(callback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                2,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));

        // Send third datagram: SENDING - SENDING_SUCCESS - IDLE
        assertTrue(
                "Failed to send saved datagram", sMockSatelliteServiceManager.sendSavedDatagram());

        try {
            errorCode = resultListener3.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendMultipleSatelliteDatagrams_success: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        expectedNumOfEvents = 3;
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(expectedNumOfEvents));
        assertThat(callback.getSendDatagramStateChange(3))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(4))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(5))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
        sMockSatelliteServiceManager.setWaitToSend(false);
        sSatelliteManager.stopTransmissionUpdates(
                callback, getContext().getMainExecutor(), resultListener::offer);
        revokeSatellitePermission();
    }

    @Test
    public void testSendMultipleSatelliteDatagrams_failure() {
        logd("testSendMultipleSatelliteDatagrams_failure");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest callback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, callback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendMultipleSatelliteDatagrams_failure: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();

        // Wait to process datagrams so that datagrams are added to pending list.
        sMockSatelliteServiceManager.setWaitToSend(true);

        // Send three datagrams to observe how pendingCount is updated
        // after processing one datagram at a time.
        LinkedBlockingQueue<Integer> resultListener1 = new LinkedBlockingQueue<>(1);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener1::offer);
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(1));
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        callback.clearSendDatagramStateChanges();
        LinkedBlockingQueue<Integer> resultListener2 = new LinkedBlockingQueue<>(1);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener2::offer);
        LinkedBlockingQueue<Integer> resultListener3 = new LinkedBlockingQueue<>(1);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener3::offer);

        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));

        // Set error and send first datagram: SENDING to SENDING_FAILED
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_ERROR);
        assertTrue(
                "Failed to send saved datagram", sMockSatelliteServiceManager.sendSavedDatagram());

        try {
            errorCode = resultListener1.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendMultipleSatelliteDatagrams_success: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SATELLITE_RESULT_ERROR);

        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));

        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_SUCCESS);
        assertTrue(
                "Failed to send saved datagram", sMockSatelliteServiceManager.sendSavedDatagram());
        try {
            errorCode = resultListener2.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendMultipleSatelliteDatagrams_success: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_SUCCESS);
        assertTrue(
                "Failed to send saved datagram", sMockSatelliteServiceManager.sendSavedDatagram());
        try {
            errorCode = resultListener3.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendMultipleSatelliteDatagrams_success: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(5));
        // Pending count is 2 as there are 2 datagrams to be sent.
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_FAILED,
                                2,
                                SATELLITE_RESULT_ERROR));
        assertThat(callback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                2,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(3))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(4))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
        sMockSatelliteServiceManager.setWaitToSend(false);
        sSatelliteManager.stopTransmissionUpdates(
                callback, getContext().getMainExecutor(), resultListener::offer);
        revokeSatellitePermission();
    }

    @Ignore("b/454548834 - Need to fix and re-enable this test. This test is flaky.")
    @Test
    public void testFrameworkStateUpdateBeforeAndAfterCallbackSent() throws Exception {
        logd("testSendDatagramForEmergency_noRaceCondition");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        // Disable satellite initially
        if (isSatelliteEnabled()) {
            requestSatelliteEnabled(false);
            assertFalse(isSatelliteEnabled());
        }

        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(1));

        sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();
        for (int i = 0; i < 20; i++) {
            // Enable satellite with emergency mode
            logd(
                    "testFrameworkStateUpdateBeforeAndAfterCallbackSent: enabling"
                            + " satellite with real and emergency mode..."
                            + i);
            requestSatelliteEnabledWithEmergencyMode(true, false, true, SATELLITE_RESULT_SUCCESS);
            assertTrue("Satellite should be enabled", isSatelliteEnabled());
            verifyEmergencyMode(true);
            assertTrue(
                    "Timed out waiting for emergency mode change",
                    stateCallback.waitForEmergencyModeChanged(1));
            assertTrue("Expected emergency mode to be enabled", stateCallback.getEmergencyMode());

            // Send satellite datagram
            logd(
                    "testFrameworkStateUpdateBeforeAndAfterCallbackSent: sending"
                            + " satellite datagram in emergency mode ... "
                            + i);
            String mText = "This is a test datagram message from user";
            SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
            LinkedBlockingQueue<Integer> sendDatagramResultListenerEmergency =
                    new LinkedBlockingQueue<>(1);
            sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();
            sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
            sSatelliteManager.sendDatagram(
                    DATAGRAM_TYPE_SOS_MESSAGE,
                    datagram,
                    true,
                    getContext().getMainExecutor(),
                    sendDatagramResultListenerEmergency::offer);

            // Wait for mock PUI to be started and verify emergency mode
            assertTrue(
                    "Timed out waiting for mock pointing UI activity to start",
                    sMockSatelliteServiceManager.waitForEventMockPointingUiActivityStarted(1));
            assertTrue(
                    "Expected PUI emergency mode to be enabled in MockSatelliteServiceManager",
                    sMockSatelliteServiceManager.getPuiEmergencyMode());

            Integer sendDatagramResultEmergency =
                    sendDatagramResultListenerEmergency.poll(TIMEOUT, TimeUnit.MILLISECONDS);
            assertNotNull(
                    "sendDatagram should have received a result", sendDatagramResultEmergency);
            assertEquals(
                    SatelliteManager.SATELLITE_RESULT_SUCCESS, (int) sendDatagramResultEmergency);

            // Wait for the satellite modem to be fully idle or not connected.
            assertTrue(
                    "Timed out waiting for modem to be idle or not connected",
                    stateCallback.waitUntilModemIdleOrNotConnected());

            // Disable Satellite and clean up
            logd("testFrameworkStateUpdateBeforeAndAfterCallbackSent: disabling satellite");
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            assertTrue(
                    "Timed out waiting for emergency mode change",
                    stateCallback.waitForEmergencyModeChanged(1));
            assertFalse(stateCallback.getEmergencyMode());
            stateCallback.clearModemStates();

            // enable satellite with non emergency mode
            logd(
                    "testFrameworkStateUpdateBeforeAndAfterCallbackSent: enabling"
                            + " satellite with real and non-emergency mode..."
                            + i);
            requestSatelliteEnabledWithEmergencyMode(true, false, false, SATELLITE_RESULT_SUCCESS);
            assertTrue("Satellite should be enabled", isSatelliteEnabled());
            verifyEmergencyMode(false);
            assertFalse(stateCallback.getEmergencyMode());

            // send datagram in non emergency mode
            // Send satellite datagram
            logd(
                    "testFrameworkStateUpdateBeforeAndAfterCallbackSent: sending"
                            + " satellite datagram in non-emergency mode ... "
                            + i);
            LinkedBlockingQueue<Integer> sendDatagramResultListenerNonEmergency =
                    new LinkedBlockingQueue<>(1);
            sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();
            sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
            sSatelliteManager.sendDatagram(
                    DATAGRAM_TYPE_SOS_MESSAGE,
                    datagram,
                    true,
                    getContext().getMainExecutor(),
                    sendDatagramResultListenerNonEmergency::offer);

            // Wait for mock PUI to be started and verify emergency mode
            assertTrue(
                    "Timed out waiting for mock pointing UI activity to start",
                    sMockSatelliteServiceManager.waitForEventMockPointingUiActivityStarted(1));
            assertFalse(sMockSatelliteServiceManager.getPuiEmergencyMode());

            Integer sendDatagramResultNonEmergency =
                    sendDatagramResultListenerNonEmergency.poll(TIMEOUT, TimeUnit.MILLISECONDS);
            assertNotNull(
                    "sendDatagram should have received a result", sendDatagramResultNonEmergency);
            assertEquals(
                    SatelliteManager.SATELLITE_RESULT_SUCCESS,
                    (int) sendDatagramResultNonEmergency);

            // Wait for the satellite modem to be fully idle or not connected.
            assertTrue(
                    "Timed out waiting for modem to be idle or not connected",
                    stateCallback.waitUntilModemIdleOrNotConnected());

            // disable satellite and clean up
            logd("testFrameworkStateUpdateBeforeAndAfterCallbackSent: disabling satellite");
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            stateCallback.clearModemStates();
            sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();
        }
        sSatelliteManager.unregisterForModemStateChanged(stateCallback);
        revokeSatellitePermission();
    }

    @Test
    public void testReceiveSatelliteDatagram() {
        logd("testReceiveSatelliteDatagram");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        for (int i = 0; i < 5; i++) {
            logd("testReceiveSatelliteDatagram: moveToReceivingState");
            assertTrue("Satellite should be enabled", isSatelliteEnabled());
            moveToReceivingState();

            logd("testReceiveSatelliteDatagram: Disable satellite");
            SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
            long registerResult = sSatelliteManager.registerForModemStateChanged(
                    getContext().getMainExecutor(), callback);
            assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

            SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                    startTransmissionUpdates();
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();

            // Datagram transfer state should change from RECEIVING to IDLE.
            assertTrue(
                    "Timed out waiting for receive datagram state change",
                    transmissionUpdateCallback.waitUntilOnReceiveDatagramStateChanged(2));
            assertThat(transmissionUpdateCallback.getNumOfReceiveDatagramStateChanges())
                    .isEqualTo(2);
            assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(0))
                    .isEqualTo(
                            new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                    SatelliteManager
                                            .SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVE_FAILED,
                                    0,
                                    SATELLITE_RESULT_REQUEST_ABORTED));
            assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(1))
                    .isEqualTo(
                            new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                    SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                    0,
                                    SatelliteManager.SATELLITE_RESULT_SUCCESS));
            stopTransmissionUpdates(transmissionUpdateCallback);

            logd("testReceiveSatelliteDatagram: Enable satellite");
            requestSatelliteEnabled(true);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
            assertTrue("Satellite should be enabled", isSatelliteEnabled());
            sSatelliteManager.unregisterForModemStateChanged(callback);

            logd("testReceiveSatelliteDatagram: receiveSatelliteDatagramSuccess");
            receiveSatelliteDatagramSuccess();
        }
        revokeSatellitePermission();
    }

    @Test
    public void testReceiveMultipleSatelliteDatagrams() {
        logd("testReceiveMultipleSatelliteDatagrams");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, transmissionUpdateCallback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testReceiveMultipleSatelliteDatagrams: Got InterruptedException in waiting"
                            + " for the startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        SatelliteDatagramCallbackTest satelliteDatagramCallback =
                new SatelliteDatagramCallbackTest();
        sSatelliteManager.registerForIncomingDatagram(
                getContext().getMainExecutor(), satelliteDatagramCallback);

        transmissionUpdateCallback.clearReceiveDatagramStateChanges();
        sMockSatelliteServiceManager.clearPollPendingDatagramPermits();
        sMockSatelliteServiceManager.sendOnPendingDatagrams();

        // Wait for the first datagram to be polled.
        assertTrue(
                "Timed out waiting for poll pending satellite datagrams event",
                sMockSatelliteServiceManager.waitForEventOnPollPendingSatelliteDatagrams(1));

        // Receive first datagram: Datagram state changes from RECEIVING to RECEIVE_SUCCESS
        String receivedText = "This is a test datagram message from satellite";
        android.telephony.satellite.stub.SatelliteDatagram receivedDatagram =
                new android.telephony.satellite.stub.SatelliteDatagram();
        receivedDatagram.data = receivedText.getBytes();
        sMockSatelliteServiceManager.clearPollPendingDatagramPermits();
        sMockSatelliteServiceManager.sendOnSatelliteDatagramReceived(receivedDatagram, 2);
        assertTrue(
                "Timed out waiting for satellite datagram callback",
                satelliteDatagramCallback.waitUntilResult(1));
        assertArrayEquals(
                satelliteDatagramCallback.mDatagram.getSatelliteDatagram(),
                receivedText.getBytes());
        int expectedNumOfEvents = 2;
        assertTrue(
                "Timed out waiting for receive datagram state change",
                transmissionUpdateCallback.waitUntilOnReceiveDatagramStateChanged(
                        expectedNumOfEvents));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVING,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVE_SUCCESS,
                                2,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        // Wait for the second datagram to be polled.
        assertTrue(
                "Timed out waiting for poll pending satellite datagrams event",
                sMockSatelliteServiceManager.waitForEventOnPollPendingSatelliteDatagrams(1));

        // Receive second datagram: Datagram state changes from RECEIVING to RECEIVE_SUCCESS
        sMockSatelliteServiceManager.clearPollPendingDatagramPermits();
        sMockSatelliteServiceManager.sendOnSatelliteDatagramReceived(receivedDatagram, 1);
        assertTrue(
                "Timed out waiting for satellite datagram callback",
                satelliteDatagramCallback.waitUntilResult(1));
        assertArrayEquals(
                satelliteDatagramCallback.mDatagram.getSatelliteDatagram(),
                receivedText.getBytes());
        expectedNumOfEvents = 2;
        assertTrue(
                "Timed out waiting for receive datagram state change",
                transmissionUpdateCallback.waitUntilOnReceiveDatagramStateChanged(2));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVING,
                                2,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(3))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVE_SUCCESS,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        // Wait for the third datagram to be polled.
        assertTrue(
                "Timed out waiting for poll pending satellite datagrams event",
                sMockSatelliteServiceManager.waitForEventOnPollPendingSatelliteDatagrams(1));

        // Receive third datagram: Datagram state changes from RECEIVING - RECEIVE_SUCCESS - IDLE
        sMockSatelliteServiceManager.sendOnSatelliteDatagramReceived(receivedDatagram, 0);
        assertTrue(
                "Timed out waiting for satellite datagram callback",
                satelliteDatagramCallback.waitUntilResult(1));
        assertArrayEquals(
                satelliteDatagramCallback.mDatagram.getSatelliteDatagram(),
                receivedText.getBytes());
        expectedNumOfEvents = 3;
        assertTrue(
                "Timed out waiting for receive datagram state change",
                transmissionUpdateCallback.waitUntilOnReceiveDatagramStateChanged(3));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(4))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(5))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVE_SUCCESS,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(6))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        transmissionUpdateCallback.clearReceiveDatagramStateChanges();
        sSatelliteManager.stopTransmissionUpdates(
                transmissionUpdateCallback, getContext().getMainExecutor(), resultListener::offer);
        sSatelliteManager.unregisterForIncomingDatagram(satelliteDatagramCallback);
        revokeSatellitePermission();
    }

    @Test
    public void testReceiveSatellitePositionUpdate() {
        logd("testReceiveSatellitePositionUpdate");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, transmissionUpdateCallback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testReceiveSatellitePositionUpdate: Got InterruptedException in waiting"
                            + " for the startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        transmissionUpdateCallback.clearPointingInfo();
        android.telephony.satellite.stub.PointingInfo pointingInfo =
                new android.telephony.satellite.stub.PointingInfo();
        pointingInfo.satelliteAzimuth = 10.5f;
        pointingInfo.satelliteElevation = 30.23f;
        PointingInfo expectedPointingInfo = new PointingInfo(10.5f, 30.23f);
        sMockSatelliteServiceManager.sendOnSatellitePositionChanged(pointingInfo);
        assertTrue(
                "Timed out waiting for satellite position change",
                transmissionUpdateCallback.waitUntilOnSatellitePositionChanged(1));
        assertThat(transmissionUpdateCallback.mPointingInfo.getSatelliteAzimuthDegrees())
                .isEqualTo(expectedPointingInfo.getSatelliteAzimuthDegrees());
        assertThat(transmissionUpdateCallback.mPointingInfo.getSatelliteElevationDegrees())
                .isEqualTo(expectedPointingInfo.getSatelliteElevationDegrees());

        transmissionUpdateCallback.clearPointingInfo();
        sSatelliteManager.stopTransmissionUpdates(
                transmissionUpdateCallback, getContext().getMainExecutor(), resultListener::offer);
        revokeSatellitePermission();
    }

    @Test
    public void testReceiveMultipleSatellitePositionUpdates() {
        logd("testReceiveMultipleSatellitePositionUpdates");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, transmissionUpdateCallback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testReceiveMultipleSatellitePositionUpdates: Got InterruptedException in"
                            + " waiting for the startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        // Receive first position update
        transmissionUpdateCallback.clearPointingInfo();
        android.telephony.satellite.stub.PointingInfo pointingInfo =
                new android.telephony.satellite.stub.PointingInfo();
        pointingInfo.satelliteAzimuth = 10.5f;
        pointingInfo.satelliteElevation = 30.23f;
        PointingInfo expectedPointingInfo = new PointingInfo(10.5f, 30.23f);
        sMockSatelliteServiceManager.sendOnSatellitePositionChanged(pointingInfo);
        assertTrue(
                "Timed out waiting for satellite position change",
                transmissionUpdateCallback.waitUntilOnSatellitePositionChanged(1));
        assertThat(transmissionUpdateCallback.mPointingInfo.getSatelliteAzimuthDegrees())
                .isEqualTo(expectedPointingInfo.getSatelliteAzimuthDegrees());
        assertThat(transmissionUpdateCallback.mPointingInfo.getSatelliteElevationDegrees())
                .isEqualTo(expectedPointingInfo.getSatelliteElevationDegrees());

        // Receive second position update
        transmissionUpdateCallback.clearPointingInfo();
        pointingInfo.satelliteAzimuth = 100;
        pointingInfo.satelliteElevation = 120;
        expectedPointingInfo = new PointingInfo(100, 120);
        sMockSatelliteServiceManager.sendOnSatellitePositionChanged(pointingInfo);
        assertTrue(
                "Timed out waiting for satellite position change",
                transmissionUpdateCallback.waitUntilOnSatellitePositionChanged(1));
        assertThat(transmissionUpdateCallback.mPointingInfo.getSatelliteAzimuthDegrees())
                .isEqualTo(expectedPointingInfo.getSatelliteAzimuthDegrees());
        assertThat(transmissionUpdateCallback.mPointingInfo.getSatelliteElevationDegrees())
                .isEqualTo(expectedPointingInfo.getSatelliteElevationDegrees());

        transmissionUpdateCallback.clearPointingInfo();
        sSatelliteManager.stopTransmissionUpdates(
                transmissionUpdateCallback, getContext().getMainExecutor(), resultListener::offer);
        revokeSatellitePermission();
    }

    @Test
    public void testSendAndReceiveSatelliteDatagram_DemoMode_success() {
        logd("testSendSatelliteDatagram_DemoMode_success");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        false,
                        DatagramController.TIMEOUT_TYPE_ALIGN,
                        TEST_SATELLITE_DEVICE_ALIGN_TIMEOUT_MILLIS));

        String mText = "This is a test datagram message from user";
        for (int i = 0; i < 5; i++) {
            logd("testSendSatelliteDatagram_DemoMode_success: moveToSendingState");
            assertTrue("Satellite should be enabled", isSatelliteEnabled());
            moveToSendingState();

            logd("testSendSatelliteDatagram_DemoMode_success: Disable satellite");
            SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
            sSatelliteManager.registerForModemStateChanged(
                    getContext().getMainExecutor(), stateCallback);
            assertTrue(
                    "Timed out waiting for modem state change", stateCallback.waitUntilResult(1));

            SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                    startTransmissionUpdates();
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
            stateCallback.clearModemStates();

            // Datagram transfer state should change from SENDING to FAILED and then IDLE.
            assertTrue(
                    "Timed out waiting for send datagram state change",
                    transmissionUpdateCallback.waitUntilOnSendDatagramStateChanged(2));
            assertThat(transmissionUpdateCallback.getNumOfSendDatagramStateChanges()).isEqualTo(2);
            assertThat(transmissionUpdateCallback.getSendDatagramStateChange(0))
                    .isEqualTo(
                            new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                    SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_FAILED,
                                    1,
                                    SATELLITE_RESULT_REQUEST_ABORTED));
            assertThat(transmissionUpdateCallback.getSendDatagramStateChange(1))
                    .isEqualTo(
                            new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                    SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                    0,
                                    SatelliteManager.SATELLITE_RESULT_SUCCESS));
            stopTransmissionUpdates(transmissionUpdateCallback);

            logd("testSendSatelliteDatagram_DemoMode_success: Enable satellite");
            stateCallback.clearModemStates();
            requestSatelliteEnabledForDemoMode(true);
            assertTrue(
                    "Timed out waiting for modem state change", stateCallback.waitUntilResult(2));
            assertTrue("Satellite should be enabled", isSatelliteEnabled());
            assertTrue("Emergency mode should be enabled", getIsEmergency());
            sSatelliteManager.unregisterForModemStateChanged(stateCallback);

            logd("testSendSatelliteDatagram_DemoMode_success: sendSatelliteDatagramSuccess");
            assertTrue(
                    "Failed to set datagram controller timeout duration",
                    sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                            false,
                            DatagramController.TIMEOUT_TYPE_DATAGRAM_DELAY_IN_DEMO_MODE,
                            TEST_DATAGRAM_DELAY_IN_DEMO_MODE_TIMEOUT_LONG_MILLIS));
            sendSatelliteDatagramDemoModeSuccess(mText);

            // Automatically triggering pollPendingSatelliteDatagrams after successfully sending
            // a callback back to sendSatelliteDatagram for demo mode
            sSatelliteManager.setDeviceAlignedWithSatellite(true);
            transmissionUpdateCallback = startTransmissionUpdates();
            SatelliteDatagramCallbackTest datagramCallback = new SatelliteDatagramCallbackTest();
            assertTrue(
                    "Failed to register for incoming datagram",
                    SatelliteManager.SATELLITE_RESULT_SUCCESS
                            == sSatelliteManager.registerForIncomingDatagram(
                                    getContext().getMainExecutor(), datagramCallback));

            // Because pending count is 0, datagram transfer state changes from
            // IDLE -> RECEIVING -> RECEIVE_SUCCESS -> IDLE.
            int expectedNumOfEvents = 3;
            assertTrue(
                    "Timed out waiting for receive datagram state change",
                    transmissionUpdateCallback.waitUntilOnReceiveDatagramStateChanged(
                            expectedNumOfEvents));
            assertThat(transmissionUpdateCallback.getNumOfReceiveDatagramStateChanges())
                    .isEqualTo(expectedNumOfEvents);
            assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(0))
                    .isEqualTo(
                            new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                    SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVING,
                                    0,
                                    SatelliteManager.SATELLITE_RESULT_SUCCESS));
            assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(1))
                    .isEqualTo(
                            new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                    SatelliteManager
                                            .SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVE_SUCCESS,
                                    0,
                                    SatelliteManager.SATELLITE_RESULT_SUCCESS));
            assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(2))
                    .isEqualTo(
                            new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                    SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                    0,
                                    SatelliteManager.SATELLITE_RESULT_SUCCESS));

            datagramCallback.waitUntilResult(1);
            // Because demo mode is on, the received datagram should be the same as the
            // last sent datagram
            datagramCallback.waitUntilResult(1);
            assertTrue(
                    "Received datagram content mismatch",
                    Arrays.equals(
                            datagramCallback.mDatagram.getSatelliteDatagram(), mText.getBytes()));
            sSatelliteManager.unregisterForIncomingDatagram(datagramCallback);
            transmissionUpdateCallback.clearReceiveDatagramStateChanges();
            stopTransmissionUpdates(transmissionUpdateCallback);
        }

        sSatelliteManager.setDeviceAlignedWithSatellite(false);
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        true, DatagramController.TIMEOUT_TYPE_DATAGRAM_DELAY_IN_DEMO_MODE, 0));
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        true, DatagramController.TIMEOUT_TYPE_ALIGN, 0));
        revokeSatellitePermission();
    }

    @Test
    public void testSendAndReceiveMultipleSatelliteDatagrams_DemoMode_success() {
        logd("testSendAndReceiveMultipleSatelliteDatagrams_DemoMode_success");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());
        assertTrue(
                "Failed to set should send datagram to modem in demo mode",
                sMockSatelliteServiceManager.setShouldSendDatagramToModemInDemoMode(false));

        // Enable demo mode
        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(1));
        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
        assertFalse(isSatelliteEnabled());
        stateCallback.clearModemStates();
        requestSatelliteEnabledForDemoMode(true);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(2));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        sSatelliteManager.setDeviceAlignedWithSatellite(true);

        SatelliteDatagramCallbackTest datagramCallback = new SatelliteDatagramCallbackTest();
        assertTrue(
                SatelliteManager.SATELLITE_RESULT_SUCCESS
                        == sSatelliteManager.registerForIncomingDatagram(
                                getContext().getMainExecutor(), datagramCallback));

        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        false,
                        DatagramController.TIMEOUT_TYPE_DATAGRAM_DELAY_IN_DEMO_MODE,
                        TEST_DATAGRAM_DELAY_IN_DEMO_MODE_TIMEOUT_LONG_MILLIS));

        String[] datagramContentArr = new String[5];
        LinkedBlockingQueue<Integer>[] resultListenerArr = new LinkedBlockingQueue[5];
        for (int i = 0; i < 5; i++) {
            datagramContentArr[i] = "This is a test message " + i;
            resultListenerArr[i] = new LinkedBlockingQueue<>(1);
        }

        // Send satellite datagrams
        for (int i = 0; i < 5; i++) {
            SatelliteDatagram datagram = new SatelliteDatagram(datagramContentArr[i].getBytes());
            sSatelliteManager.sendDatagram(
                    DATAGRAM_TYPE_SOS_MESSAGE,
                    datagram,
                    true,
                    getContext().getMainExecutor(),
                    resultListenerArr[i]::offer);
        }

        // Wait for the results of the send requests
        for (int i = 0; i < 5; i++) {
            Integer errorCode;
            try {
                errorCode = resultListenerArr[i].poll(TIMEOUT, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ex) {
                fail(
                        "testSendAndReceiveMultipleSatelliteDatagrams_DemoMode_success: Got "
                                + "InterruptedException in waiting for the result of datagram "
                                + i);
                return;
            }
            assertNotNull(errorCode);
            assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        }

        // Wait for the loop-back datagrams
        assertTrue("Timed out waiting for datagram callback", datagramCallback.waitUntilResult(5));
        assertEquals(5, datagramCallback.mDatagramList.size());

        // Verify the content of the loop-back datagrams
        for (int i = 0; i < 5; i++) {
            assertTrue(
                    "Received datagram content mismatch",
                    Arrays.equals(
                            datagramContentArr[i].getBytes(),
                            datagramCallback.mDatagramList.get(i).getSatelliteDatagram()));
        }

        sSatelliteManager.unregisterForIncomingDatagram(datagramCallback);
        sSatelliteManager.setDeviceAlignedWithSatellite(false);
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        true, DatagramController.TIMEOUT_TYPE_DATAGRAM_DELAY_IN_DEMO_MODE, 0));
        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
        revokeSatellitePermission();
    }

    @Test
    public void testSendSatelliteDatagram_DemoMode_failure() {
        logd("testSendSatelliteDatagram_DemoMode_failure");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(1));

        // Enable satellite with demo mode on
        if (isSatelliteEnabled()) {
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            stateCallback.clearModemStates();
        }
        requestSatelliteEnabledForDemoMode(true);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(2));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        assertTrue("Emergency mode should be enabled", getIsEmergency());
        assertTrue(
                "Failed to set should send datagram to modem in demo mode",
                sMockSatelliteServiceManager.setShouldSendDatagramToModemInDemoMode(true));

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest callback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, callback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_failure: Got InterruptedException in"
                            + " waiting for the startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        // Send satellite datagram
        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_ERROR);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_failure: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SATELLITE_RESULT_ERROR);

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) IDLE to SENDING
         * 2) SENDING to SENDING_FAILED
         * 3) SENDING_FAILED to IDLE
         */
        int expectedNumOfEvents = 3;
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(expectedNumOfEvents));
        assertThat(callback.getNumOfSendDatagramStateChanges()).isEqualTo(expectedNumOfEvents);
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_FAILED,
                                0,
                                SATELLITE_RESULT_ERROR));
        assertThat(callback.getSendDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        callback.clearSendDatagramStateChanges();
        sSatelliteManager.stopTransmissionUpdates(
                callback, getContext().getMainExecutor(), resultListener::offer);
        sSatelliteManager.unregisterForModemStateChanged(stateCallback);
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteModeRadios() {
        logd("testSatelliteModeRadios: start");
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        Manifest.permission.SATELLITE_COMMUNICATION,
                        Manifest.permission.WRITE_SECURE_SETTINGS,
                        Manifest.permission.UWB_PRIVILEGED);
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(1));

        boolean originalEnabledState = isSatelliteEnabled();
        if (originalEnabledState) {
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            assertSatelliteEnabledInSettings(false);
            stateCallback.clearModemStates();
        }

        // Get satellite mode radios
        String originalSatelliteModeRadios =
                Settings.Global.getString(
                        getContext().getContentResolver(), Settings.Global.SATELLITE_MODE_RADIOS);
        logd("originalSatelliteModeRadios: " + originalSatelliteModeRadios);
        SatelliteModeRadiosUpdater satelliteRadiosModeUpdater =
                new SatelliteModeRadiosUpdater(getContext());

        try {
            identifyRadiosSensitiveToSatelliteMode();
            mTestSatelliteModeRadios = "";
            logd("test satelliteModeRadios: " + mTestSatelliteModeRadios);
            assertTrue(
                    "Failed to set satellite mode radios",
                    satelliteRadiosModeUpdater.setSatelliteModeRadios(mTestSatelliteModeRadios));

            // Enable Satellite and check whether all radios are disabled
            requestSatelliteEnabled(true, EXTERNAL_DEPENDENT_TIMEOUT);
            assertTrue(
                    "Timed out waiting for modem state change", stateCallback.waitUntilResult(1));
            assertSatelliteEnabledInSettings(true);
            assertTrue("All radios should be disabled", areAllRadiosDisabled());

            // Disable satellite and check whether all radios are set to their initial state
            setRadioExpectedState();
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem state change", stateCallback.waitUntilResult(1));
            assertSatelliteEnabledInSettings(false);
            assertTrue(
                    "All radios should be reset to initial state",
                    areAllRadiosResetToInitialState());
        } finally {
            // Restore original satellite mode radios
            logd("restore original satellite mode radios");
            assertTrue(
                    "Failed to set satellite mode radios",
                    satelliteRadiosModeUpdater.setSatelliteModeRadios(originalSatelliteModeRadios));
            sSatelliteManager.unregisterForModemStateChanged(stateCallback);
            unregisterSatelliteModeRadios();
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testSatelliteModeRadios_noRadiosSensitiveToSatelliteMode() {
        logd("testSatelliteModeRadios_noRadiosSensitiveToSatelliteMode: start");
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        Manifest.permission.SATELLITE_COMMUNICATION,
                        Manifest.permission.WRITE_SECURE_SETTINGS,
                        Manifest.permission.UWB_PRIVILEGED);
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(1));

        boolean originalEnabledState = isSatelliteEnabled();
        if (originalEnabledState) {
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            assertSatelliteEnabledInSettings(false);
            stateCallback.clearModemStates();
        }

        // Get satellite mode radios
        String originalSatelliteModeRadios =
                Settings.Global.getString(
                        getContext().getContentResolver(), Settings.Global.SATELLITE_MODE_RADIOS);
        logd("originalSatelliteModeRadios: " + originalSatelliteModeRadios);
        SatelliteModeRadiosUpdater satelliteRadiosModeUpdater =
                new SatelliteModeRadiosUpdater(getContext());

        try {
            mTestSatelliteModeRadios = "";
            logd("test satelliteModeRadios: " + mTestSatelliteModeRadios);
            assertTrue(
                    "Failed to set satellite mode radios",
                    satelliteRadiosModeUpdater.setSatelliteModeRadios(mTestSatelliteModeRadios));

            // Enable Satellite and check whether all radios are disabled
            setRadioExpectedState();
            requestSatelliteEnabled(true, EXTERNAL_DEPENDENT_TIMEOUT);
            assertTrue(
                    "Timed out waiting for modem state change", stateCallback.waitUntilResult(1));
            assertSatelliteEnabledInSettings(true);
            assertTrue("All radios should be disabled", areAllRadiosDisabled());
            assertTrue(
                    "All radios should be reset to initial state",
                    areAllRadiosResetToInitialState());

            // Disable satellite and check whether all radios are set to their initial state
            setRadioExpectedState();
            stateCallback.clearModemStates();
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            assertSatelliteEnabledInSettings(false);
            assertTrue(
                    "All radios should be reset to initial state",
                    areAllRadiosResetToInitialState());
            stateCallback.clearModemStates();
        } finally {
            // Restore original satellite mode radios
            logd("restore original satellite mode radios");
            assertTrue(
                    "Failed to set satellite mode radios",
                    satelliteRadiosModeUpdater.setSatelliteModeRadios(originalSatelliteModeRadios));
            sSatelliteManager.unregisterForModemStateChanged(stateCallback);
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testSatelliteModeRadiosWithAirplaneMode() throws Exception {
        logd("testSatelliteModeRadiosWithAirplaneMode: start");
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        Manifest.permission.SATELLITE_COMMUNICATION,
                        Manifest.permission.WRITE_SECURE_SETTINGS,
                        Manifest.permission.NETWORK_SETTINGS,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.READ_PRIVILEGED_PHONE_STATE,
                        Manifest.permission.UWB_PRIVILEGED);
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        ServiceStateRadioStateListener callback =
                new ServiceStateRadioStateListener(
                        sTelephonyManager.getServiceState(),
                        sTelephonyManager.getRadioPowerState());
        sTelephonyManager.registerTelephonyCallback(Runnable::run, callback);
        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(1));

        boolean originalEnabledState = isSatelliteEnabled();
        if (originalEnabledState) {
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
            stateCallback.clearModemStates();
        }

        ConnectivityManager connectivityManager =
                getContext().getSystemService(ConnectivityManager.class);

        // Get original satellite mode radios and original airplane mode
        String originalSatelliteModeRadios =
                Settings.Global.getString(
                        getContext().getContentResolver(), Settings.Global.SATELLITE_MODE_RADIOS);
        logd("originalSatelliteModeRadios: " + originalSatelliteModeRadios);
        boolean originalAirplaneMode =
                Settings.Global.getInt(
                                getContext().getContentResolver(), Settings.Global.AIRPLANE_MODE_ON)
                        != 0;
        SatelliteModeRadiosUpdater satelliteModeRadiosUpdater =
                new SatelliteModeRadiosUpdater(getContext());

        try {
            identifyRadiosSensitiveToSatelliteMode();
            mTestSatelliteModeRadios = "";
            logd("test satelliteModeRadios: " + mTestSatelliteModeRadios);
            assertTrue(
                    "Failed to set satellite mode radios",
                    satelliteModeRadiosUpdater.setSatelliteModeRadios(mTestSatelliteModeRadios));

            // Enable Satellite and check whether all radios are disabled
            requestSatelliteEnabled(true, EXTERNAL_DEPENDENT_TIMEOUT);
            assertTrue(
                    "Timed out waiting for modem to be idle or not connected",
                    stateCallback.waitUntilModemIdleOrNotConnected());
            assertTrue("Satellite should be enabled", isSatelliteEnabled());
            assertSatelliteEnabledInSettings(true);
            assertTrue("All radios should be disabled", areAllRadiosDisabled());
            stateCallback.clearModemStates();

            // Enable airplane mode, check whether all radios are disabled and
            // also satellite mode is disabled
            connectivityManager.setAirplaneMode(true);
            // Wait for telephony radio power off
            callback.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_OFF);
            // Wait for satellite mode state changed
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
            assertSatelliteEnabledInSettings(false);
            assertTrue("All radios should be disabled", areAllRadiosDisabled());

            // Disable airplane mode, check whether all radios are set to their initial state
            setRadioExpectedState();
            connectivityManager.setAirplaneMode(false);
            callback.waitForRadioStateIntent(TelephonyManager.RADIO_POWER_ON);
            assertTrue(
                    "All radios should be reset to initial state",
                    areAllRadiosResetToInitialState());
        } finally {
            // Restore original satellite mode radios
            logd("restore original satellite mode radios and original airplane mode");
            connectivityManager.setAirplaneMode(originalAirplaneMode);
            callback.waitForRadioStateIntent(
                    originalAirplaneMode
                            ? TelephonyManager.RADIO_POWER_OFF
                            : TelephonyManager.RADIO_POWER_ON);
            assertTrue(
                    "Failed to set satellite mode radios",
                    satelliteModeRadiosUpdater.setSatelliteModeRadios(originalSatelliteModeRadios));
            sTelephonyManager.unregisterTelephonyCallback(callback);
            sSatelliteManager.unregisterForModemStateChanged(stateCallback);
            unregisterSatelliteModeRadios();
            InstrumentationRegistry.getInstrumentation()
                    .getUiAutomation()
                    .dropShellPermissionIdentity();
        }
    }

    @Test
    public void testSendSatelliteDatagram_DemoMode_not_Aligned() {
        logd("testSendSatelliteDatagram_DemoMode_not_Aligned");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(1));
        assertTrue(
                "Failed to set should send datagram to modem in demo mode",
                sMockSatelliteServiceManager.setShouldSendDatagramToModemInDemoMode(true));
        // Enable satellite with demo mode on
        if (isSatelliteEnabled()) {
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            stateCallback.clearModemStates();
        }
        requestSatelliteEnabledForDemoMode(true);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(2));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        assertTrue("Emergency mode should be enabled", getIsEmergency());

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest callback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, callback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_not_Aligned: Got InterruptedException in "
                            + "waiting for the startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        // Send satellite datagram and satellite is not aligned.
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        false,
                        DatagramController.TIMEOUT_TYPE_ALIGN,
                        TEST_SATELLITE_DEVICE_ALIGN_TIMEOUT_MILLIS));
        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        callback.clearSendDatagramStateChanges();
        sSatelliteManager.setDeviceAlignedWithSatellite(false);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_not_Aligned: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_NOT_REACHABLE);

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) IDLE to SENDING
         * 2) SENDING to SENDING_FAILED
         * 3) SENDING_FAILED to IDLE
         */
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(3));
        assertThat(callback.getNumOfSendDatagramStateChanges()).isEqualTo(3);
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_FAILED,
                                0,
                                SatelliteManager.SATELLITE_RESULT_NOT_REACHABLE));
        assertThat(callback.getSendDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        // Move to sending state and wait for satellite alignment forever
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        false,
                        DatagramController.TIMEOUT_TYPE_ALIGN,
                        TEST_SATELLITE_DEVICE_ALIGN_FOREVER_TIMEOUT_MILLIS));
        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        // No response for the request sendDatagram received
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_not_Aligned: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNull(errorCode);

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) IDLE to SENDING
         */
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(1));
        assertThat(callback.getNumOfSendDatagramStateChanges()).isEqualTo(1);
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));
        callback.clearSendDatagramStateChanges();
        sSatelliteManager.setDeviceAlignedWithSatellite(true);

        // Satellite is aligned now. We should get the response of the request
        // sendSatelliteDatagrams.
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_not_Aligned: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) SENDING to SEND_SUCCESS
         * 2) SEND_SUCCESS to IDLE
         */
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(2));
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        // Move to sending state and wait for satellite alignment forever again
        sSatelliteManager.setDeviceAlignedWithSatellite(false);
        callback.clearSendDatagramStateChanges();
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        // No response for the request sendDatagram received
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_not_Aligned: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNull(errorCode);

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) IDLE to SENDING
         */
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(1));
        assertThat(callback.getNumOfSendDatagramStateChanges()).isEqualTo(1);
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        callback.clearSendDatagramStateChanges();
        stateCallback.clearModemStates();
        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
        stateCallback.clearModemStates();

        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_not_Aligned: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SATELLITE_RESULT_REQUEST_ABORTED);

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) SENDING to SENDING_FAILED
         * 2) SENDING_FAILED to IDLE
         */
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(2));
        assertThat(callback.getNumOfSendDatagramStateChanges()).isEqualTo(2);
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_FAILED,
                                1,
                                SATELLITE_RESULT_REQUEST_ABORTED));
        assertThat(callback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        callback.clearSendDatagramStateChanges();
        sSatelliteManager.stopTransmissionUpdates(
                callback, getContext().getMainExecutor(), resultListener::offer);

        // Restore satellite device align time out to default value.
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        true, DatagramController.TIMEOUT_TYPE_ALIGN, 0));
        sSatelliteManager.unregisterForModemStateChanged(stateCallback);
        revokeSatellitePermission();
    }

    @Test
    public void testReceiveSatelliteDatagram_DemoMode_not_Aligned() {
        logd("testReceiveSatelliteDatagram_DemoMode_not_Aligned");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(1));
        SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                startTransmissionUpdates();

        // Request enable satellite with demo mode on
        if (isSatelliteEnabled()) {
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            stateCallback.clearModemStates();
        }
        requestSatelliteEnabledForDemoMode(true);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(2));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        assertTrue("Emergency mode should be enabled", getIsEmergency());

        sSatelliteManager.setDeviceAlignedWithSatellite(true);
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        false,
                        DatagramController.TIMEOUT_TYPE_DATAGRAM_DELAY_IN_DEMO_MODE,
                        TEST_DATAGRAM_DELAY_IN_DEMO_MODE_TIMEOUT_LONG_MILLIS));

        // Send satellite datagram to compare with the received datagram in demo mode
        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        String mText = "This is a test datagram message";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testReceiveSatelliteDatagram_DemoMode_not_Aligned: Got InterruptedException in"
                            + " waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        logd(
                "testReceiveSatelliteDatagram_DemoMode_not_Aligned: sendDatagram "
                        + "errorCode="
                        + errorCode);

        // Test poll pending satellite datagram for demo mode while it is not aligned
        transmissionUpdateCallback.clearReceiveDatagramStateChanges();
        sSatelliteManager.setDeviceAlignedWithSatellite(false);
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        false,
                        DatagramController.TIMEOUT_TYPE_ALIGN,
                        TEST_SATELLITE_DEVICE_ALIGN_TIMEOUT_MILLIS));

        // Datagram transfer state should change from RECEIVING to IDLE.
        assertTrue(
                "Timed out waiting for receive datagram state change",
                transmissionUpdateCallback.waitUntilOnReceiveDatagramStateChanged(3));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVING,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVE_FAILED,
                                0,
                                SatelliteManager.SATELLITE_RESULT_NOT_REACHABLE));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
        stopTransmissionUpdates(transmissionUpdateCallback);
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        true, DatagramController.TIMEOUT_TYPE_ALIGN, 0));
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        true, DatagramController.TIMEOUT_TYPE_DATAGRAM_DELAY_IN_DEMO_MODE, 0));
        sSatelliteManager.unregisterForModemStateChanged(stateCallback);
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteModemBusy_modemSendingDatagram_pollingFailure() {
        logd("testSatelliteModemBusy_modemSendingDatagram_pollingFailure");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();

        // Wait to process datagrams so that datagrams are added to pending list
        // and modem is busy sending datagrams
        sMockSatelliteServiceManager.setWaitToSend(true);

        LinkedBlockingQueue<Integer> sendResultListener = new LinkedBlockingQueue<>(1);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                sendResultListener::offer);

        LinkedBlockingQueue<Integer> pollResultListener = new LinkedBlockingQueue<>(1);
        sSatelliteManager.pollPendingDatagrams(
                getContext().getMainExecutor(), pollResultListener::offer);

        Integer errorCode;
        try {
            errorCode = pollResultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSatelliteModemBusy_modemSendingDatagram_pollingFailure: Got "
                            + "InterruptedException in waiting for the pollPendingDatagrams "
                            + "result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_MODEM_BUSY);

        // Send datagram successfully to bring sending state back to IDLE.
        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));
        assertTrue(
                "Failed to send saved datagram", sMockSatelliteServiceManager.sendSavedDatagram());
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
        sMockSatelliteServiceManager.setWaitToSend(false);
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteModemBusy_modemPollingDatagrams_pollingFailure() {
        logd("testSatelliteModemBusy_modemPollingDatagrams_pollingFailure");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        LinkedBlockingQueue<Integer> pollResultListener1 = new LinkedBlockingQueue<>(1);
        sSatelliteManager.pollPendingDatagrams(
                getContext().getMainExecutor(), pollResultListener1::offer);

        // As we already got one polling request, this second polling request would fail
        LinkedBlockingQueue<Integer> pollResultListener2 = new LinkedBlockingQueue<>(1);
        sSatelliteManager.pollPendingDatagrams(
                getContext().getMainExecutor(), pollResultListener2::offer);

        Integer errorCode;
        try {
            errorCode = pollResultListener2.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSatelliteModemBusy_modemSendingDatagram_pollingFailure: Got "
                            + "InterruptedException in waiting for the pollPendingDatagrams "
                            + "result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_MODEM_BUSY);

        // Receive one datagram successfully to bring receiving state back to IDLE.
        String receivedText = "This is a test datagram message from satellite";
        android.telephony.satellite.stub.SatelliteDatagram receivedDatagram =
                new android.telephony.satellite.stub.SatelliteDatagram();
        receivedDatagram.data = receivedText.getBytes();
        sMockSatelliteServiceManager.sendOnSatelliteDatagramReceived(receivedDatagram, 0);
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteModemBusy_modemPollingDatagram_sendingDelayed() {
        logd("testSatelliteModemBusy_modemPollingDatagram_sendingDelayed");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, transmissionUpdateCallback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSatelliteModemBusy_modemPollingDatagram_sendingDelayed: "
                            + "Got InterruptedException in waiting for the "
                            + "startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        SatelliteDatagramCallbackTest satelliteDatagramCallback =
                new SatelliteDatagramCallbackTest();
        sSatelliteManager.registerForIncomingDatagram(
                getContext().getMainExecutor(), satelliteDatagramCallback);

        transmissionUpdateCallback.clearSendDatagramStateChanges();
        transmissionUpdateCallback.clearReceiveDatagramStateChanges();

        LinkedBlockingQueue<Integer> pollResultListener = new LinkedBlockingQueue<>(1);
        sSatelliteManager.pollPendingDatagrams(
                getContext().getMainExecutor(), pollResultListener::offer);
        // Datagram transfer state changes from IDLE -> RECEIVING.
        assertSingleReceiveDatagramStateChanged(
                transmissionUpdateCallback,
                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVING,
                0,
                SatelliteManager.SATELLITE_RESULT_SUCCESS);

        LinkedBlockingQueue<Integer> sendResultListener = new LinkedBlockingQueue<>(1);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                sendResultListener::offer);
        // Sending datagram will be delayed as modem is in RECEIVING state
        assertFalse(sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));

        String receivedText = "This is a test datagram message from satellite";
        android.telephony.satellite.stub.SatelliteDatagram receivedDatagram =
                new android.telephony.satellite.stub.SatelliteDatagram();
        receivedDatagram.data = receivedText.getBytes();
        transmissionUpdateCallback.clearReceiveDatagramStateChanges();
        sMockSatelliteServiceManager.sendOnSatelliteDatagramReceived(receivedDatagram, 0);
        // As pending count is 0, datagram transfer state changes from
        // RECEIVING -> RECEIVE_SUCCESS -> IDLE.
        int expectedNumOfEvents = 2;
        assertTrue(
                "Timed out waiting for receive datagram state change",
                transmissionUpdateCallback.waitUntilOnReceiveDatagramStateChanged(
                        expectedNumOfEvents));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVE_SUCCESS,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(transmissionUpdateCallback.getReceiveDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        // As polling is completed, now modem will start sending datagrams
        expectedNumOfEvents = 3;
        assertTrue(
                "Timed out waiting for send datagram state change",
                transmissionUpdateCallback.waitUntilOnSendDatagramStateChanged(
                        expectedNumOfEvents));
        assertThat(transmissionUpdateCallback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(transmissionUpdateCallback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(transmissionUpdateCallback.getSendDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        transmissionUpdateCallback.clearSendDatagramStateChanges();
        transmissionUpdateCallback.clearReceiveDatagramStateChanges();
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
        sSatelliteManager.stopTransmissionUpdates(
                transmissionUpdateCallback, getContext().getMainExecutor(), resultListener::offer);
        sSatelliteManager.unregisterForIncomingDatagram(satelliteDatagramCallback);
        revokeSatellitePermission();
    }

    @Test
    public void testRebindToSatelliteService() {
        grantSatellitePermission();
        assertTrue("Satellite should be supported", isSatelliteSupported());

        assertTrue(
                "Failed to connect to external satellite service",
                sMockSatelliteServiceManager.connectExternalSatelliteService());
        assertTrue(
                "Timed out waiting for remote satellite service to connect",
                sMockSatelliteServiceManager.waitForRemoteSatelliteServiceConnected(1));

        // Forcefully stop the external satellite service.
        assertTrue(
                "Failed to stop external satellite service",
                sMockSatelliteServiceManager.stopExternalSatelliteService());
        assertTrue(
                "Timed out waiting for external satellite service to disconnect",
                sMockSatelliteServiceManager.waitForExternalSatelliteServiceDisconnected(1));

        // Reconnect CTS to the external satellite service.
        assertTrue(
                "Failed to set up external satellite service",
                sMockSatelliteServiceManager.setupExternalSatelliteService());
        // Telephony should rebind to the external satellite service after the binding died.
        assertTrue(
                "Timed out waiting for remote satellite service to connect",
                sMockSatelliteServiceManager.waitForRemoteSatelliteServiceConnected(1));

        // Restore original binding states
        sMockSatelliteServiceManager.resetSatelliteService();
        assertTrue(
                "Failed to connect to MockSatelliteService",
                sMockSatelliteServiceManager.connectSatelliteService());

        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult =
                sSatelliteManager.registerForModemStateChanged(
                        getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertTrue(
                "Timed out waiting for modem to turn off",
                callback.waitUntilModemOff(EXTERNAL_DEPENDENT_TIMEOUT));
        callback.clearModemStates();

        // Telephony will disable satellite whenever the vendor service is connected.
        // This will interfere the below tests and make the test flaky.
        requestSatelliteEnabled(true);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE, callback.getModemState(1));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        assertTrue(
                "Failed to stop external satellite service",
                sMockSatelliteServiceManager.stopExternalSatelliteService());
        assertTrue(
                "Timed out waiting for external satellite service to disconnect",
                sMockSatelliteServiceManager.waitForExternalSatelliteServiceDisconnected(1));
        sSatelliteManager.unregisterForModemStateChanged(callback);

        revokeSatellitePermission();
    }

    @Test
    public void testRebindToSatelliteGatewayService() {
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult =
                sSatelliteManager.registerForModemStateChanged(
                        getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

        if (isSatelliteEnabled()) {
            callback.clearModemStates();
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
            assertEquals(2, callback.getTotalCountOfModemStates());
            assertEquals(
                    SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                    callback.getModemState(0));
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(1));
            assertFalse(isSatelliteEnabled());
        }

        assertTrue(
                "Failed to connect to external satellite gateway service",
                sMockSatelliteServiceManager.connectExternalSatelliteGatewayService());
        callback.clearModemStates();
        requestSatelliteEnabled(true);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE, callback.getModemState(1));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        assertTrue(
                "Timed out waiting for remote satellite gateway service to connect",
                sMockSatelliteServiceManager.waitForRemoteSatelliteGatewayServiceConnected(1));

        // Forcefully stop the external satellite gateway service.
        assertTrue(
                "Failed to stop external satellite gateway service",
                sMockSatelliteServiceManager.stopExternalSatelliteGatewayService());
        assertTrue(
                "Timed out waiting for external satellite gateway service to disconnect",
                sMockSatelliteServiceManager.waitForExternalSatelliteGatewayServiceDisconnected(1));

        // Reconnect CTS to the external satellite gateway service.
        assertTrue(
                "Failed to set up external satellite gateway service",
                sMockSatelliteServiceManager.setupExternalSatelliteGatewayService());
        // Telephony should rebind to the external satellite gateway service after the binding died.
        assertTrue(
                "Timed out waiting for remote satellite gateway service to connect",
                sMockSatelliteServiceManager.waitForRemoteSatelliteGatewayServiceConnected(1));

        sSatelliteManager.unregisterForModemStateChanged(callback);
        assertTrue(
                "Failed to restore satellite gateway service package name",
                sMockSatelliteServiceManager.restoreSatelliteGatewayServicePackageName());

        revokeSatellitePermission();
    }

    @Ignore("b/399928350 - Need to fix and re-enable this test.")
    @Test
    public void testSatelliteAttachEnabledForCarrier() {

        logd("testSatelliteAttachEnabledForCarrier");
        grantSatellitePermission();
        beforeSatelliteForCarrierTest();
        @SatelliteManager.SatelliteResult
        int expectedSuccess = SatelliteManager.SATELLITE_RESULT_SUCCESS;
        @SatelliteManager.SatelliteResult int expectedError;

        List<String> allPlmnListBeforeCarrierConfigOverride = getCarrierPlmnList();

        /* Test when satellite is not supported in the carrier config */
        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, false);

        overrideCarrierConfig(sNtnOnlySubId, bundle);
        requestSatelliteAttachEnabledForCarrier(true, SatelliteManager.SATELLITE_RESULT_SUCCESS);

        Pair<Boolean, Integer> pair = requestIsSatelliteAttachEnabledForCarrier();
        assertEquals(true, pair.first.booleanValue());
        assertNull(pair.second);

        /* Test when satellite is supported in the carrier config */
        setSatelliteErrorBasedOnHalVersion(expectedSuccess);
        bundle = new PersistableBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        PersistableBundle plmnBundle = new PersistableBundle();
        int[] intArray1 = {3, 5};
        int[] intArray2 = {3};
        plmnBundle.putIntArray("123411", intArray1);
        plmnBundle.putIntArray("123412", intArray2);
        bundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                plmnBundle);
        overrideCarrierConfig(sNtnOnlySubId, bundle);

        ArrayList<String> expectedCarrierPlmnList = new ArrayList<>();
        expectedCarrierPlmnList.add("123411");
        expectedCarrierPlmnList.add("123412");
        assertTrue(
                "Timed out waiting for the set satellite PLMN event",
                waitForEventOnSetSatellitePlmn(1));

        List<String> carrierPlmnList = getCarrierPlmnList();
        assertNotNull(carrierPlmnList);
        assertEquals(expectedCarrierPlmnList, carrierPlmnList);
        List<String> satellitePlmnListFromOverlayConfig =
                sMockSatelliteServiceManager.getPlmnListFromOverlayConfig();
        List<String> expectedAllSatellitePlmnList =
                SatelliteServiceUtils.mergeStrLists(
                        carrierPlmnList,
                        satellitePlmnListFromOverlayConfig,
                        allPlmnListBeforeCarrierConfigOverride);
        List<String> allSatellitePlmnList = getAllSatellitePlmnList();
        assertNotNull(allSatellitePlmnList);
        boolean listsAreEqual =
                expectedAllSatellitePlmnList.containsAll(allSatellitePlmnList)
                        && allSatellitePlmnList.containsAll(expectedAllSatellitePlmnList);
        assertTrue("Expected the lists to be completely equal, but they differ", listsAreEqual);

        requestSatelliteAttachEnabledForCarrier(true, expectedSuccess);

        pair = requestIsSatelliteAttachEnabledForCarrier();
        assertEquals(true, pair.first.booleanValue());
        assertNull(pair.second);

        /* Test when satellite is supported, and requested satellite disabled */
        requestSatelliteAttachEnabledForCarrier(false, expectedSuccess);
        assertEquals(false, getIsSatelliteEnabledForCarrierFromMockService());
        pair = requestIsSatelliteAttachEnabledForCarrier();
        assertEquals(false, pair.first.booleanValue());
        assertNull(pair.second);

        /* Test when satellite is supported, but modem returns INVALID_MODEM_STATE */
        expectedError = SatelliteManager.SATELLITE_RESULT_INVALID_MODEM_STATE;
        setSatelliteErrorBasedOnHalVersion(expectedError);
        requestSatelliteAttachEnabledForCarrier(true, expectedError);

        pair = requestIsSatelliteAttachEnabledForCarrier();
        assertEquals(true, pair.first.booleanValue());
        assertNull(pair.second);

        /* Test when satellite is supported, and requested satellite disabled */
        expectedError = SatelliteManager.SATELLITE_RESULT_SUCCESS;
        requestSatelliteAttachEnabledForCarrier(false, expectedError);
        assertEquals(false, getIsSatelliteEnabledForCarrierFromMockService());
        pair = requestIsSatelliteAttachEnabledForCarrier();
        assertEquals(false, pair.first.booleanValue());
        assertNull(pair.second);

        /* Test when satellite is supported, but modem returns RADIO_NOT_AVAILABLE */
        expectedError = SatelliteManager.SATELLITE_RESULT_RADIO_NOT_AVAILABLE;
        setSatelliteErrorBasedOnHalVersion(expectedError);
        requestSatelliteAttachEnabledForCarrier(true, expectedError);

        pair = requestIsSatelliteAttachEnabledForCarrier();
        assertEquals(true, pair.first.booleanValue());
        assertNull(pair.second);

        afterSatelliteForCarrierTest();
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteAttachRestrictionForCarrier() {
        logd("testSatelliteAttachRestrictionForCarrier");
        grantSatellitePermission();
        beforeSatelliteForCarrierTest();
        clearSatelliteEnabledForCarrier();
        @SatelliteManager.SatelliteResult
        int expectedSuccess = SatelliteManager.SATELLITE_RESULT_SUCCESS;

        /* Test when satellite is supported but there is a restriction reason */
        setSatelliteErrorBasedOnHalVersion(expectedSuccess);
        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        overrideCarrierConfig(sNtnOnlySubId, bundle);
        int restrictionReason = SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION;
        requestAddSatelliteAttachRestrictionForCarrier(
                restrictionReason, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifySatelliteAttachRestrictionForCarrier(restrictionReason, true);
        requestSatelliteAttachEnabledForCarrier(true, expectedSuccess);
        Pair<Boolean, Integer> pair = requestIsSatelliteAttachEnabledForCarrier();
        assertTrue("Expected the first element of the result pair to be true", pair.first);
        assertNull(pair.second);
        assertFalse(getIsSatelliteEnabledForCarrierFromMockService());

        /* If the restriction reason 'GEOLOCATION' is removed and the restriction reason is
        empty, re-evaluate and trigger enable/disable again */
        requestRemoveSatelliteAttachRestrictionForCarrier(
                restrictionReason, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifySatelliteAttachRestrictionForCarrier(restrictionReason, false);
        assertTrue(
                "Satellite should be enabled for carrier",
                getIsSatelliteEnabledForCarrierFromMockService());

        /* If the restriction reason 'GEOLOCATION' is added and the restriction reason becomes
        'GEOLOCATION', re-evaluate and trigger enable/disable again */
        requestAddSatelliteAttachRestrictionForCarrier(
                restrictionReason, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifySatelliteAttachRestrictionForCarrier(restrictionReason, true);
        assertFalse(getIsSatelliteEnabledForCarrierFromMockService());

        /* If the restriction reason 'ENTITLEMENT' is added and the restriction reasons become
        ‘GEOLOCATION’ and ‘ENTITLEMENT.’ re-evaluate and trigger enable/disable again */
        restrictionReason = SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT;
        requestAddSatelliteAttachRestrictionForCarrier(
                restrictionReason, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifySatelliteAttachRestrictionForCarrier(restrictionReason, true);
        assertFalse(getIsSatelliteEnabledForCarrierFromMockService());

        /* If the restriction reason 'ENTITLEMENT' is removed and the restriction reason becomes
        ‘GEOLOCATION’, re-evaluate and trigger enable/disable again */
        requestRemoveSatelliteAttachRestrictionForCarrier(
                restrictionReason, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        restrictionReason = SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION;
        verifySatelliteAttachRestrictionForCarrier(restrictionReason, true);
        assertFalse(getIsSatelliteEnabledForCarrierFromMockService());

        /* If the restriction reason 'GEOLOCATION' is removed and the restriction reason becomes
        empty, re-evaluate and trigger enable/disable again */
        requestRemoveSatelliteAttachRestrictionForCarrier(
                restrictionReason, SatelliteManager.SATELLITE_RESULT_SUCCESS);
        verifySatelliteAttachRestrictionForCarrier(restrictionReason, false);
        assertTrue(
                "Satellite should be enabled for carrier",
                getIsSatelliteEnabledForCarrierFromMockService());

        afterSatelliteForCarrierTest();
        revokeSatellitePermission();
    }

    @Test
    public void testNtnSignalStrength() {
        logd("testNtnSignalStrength: start");
        grantSatellitePermission();

        NtnSignalStrengthCallbackTest ntnSignalStrengthCallbackTest =
                new NtnSignalStrengthCallbackTest();

        /* register callback for non-terrestrial network signal strength changed event */
        sSatelliteManager.registerForNtnSignalStrengthChanged(
                getContext().getMainExecutor(), ntnSignalStrengthCallbackTest);

        @NtnSignalStrength.NtnSignalStrengthLevel
        int expectedLevel = NtnSignalStrength.NTN_SIGNAL_STRENGTH_NONE;
        @SatelliteManager.SatelliteResult int expectedError;
        setSatelliteError(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        setNtnSignalStrength(expectedLevel);
        Pair<NtnSignalStrength, Integer> pairResult = requestNtnSignalStrength();
        assertEquals(expectedLevel, pairResult.first.getLevel());
        assertNull(pairResult.second);

        expectedLevel = NtnSignalStrength.NTN_SIGNAL_STRENGTH_GOOD;
        expectedError = SATELLITE_RESULT_MODEM_ERROR;
        setSatelliteError(expectedError);
        setNtnSignalStrength(expectedLevel);
        pairResult = requestNtnSignalStrength();
        assertNull(pairResult.first);
        assertEquals(expectedError, pairResult.second.intValue());

        expectedLevel = NtnSignalStrength.NTN_SIGNAL_STRENGTH_GOOD;
        expectedError = SatelliteManager.SATELLITE_RESULT_SUCCESS;
        setSatelliteError(expectedError);
        setNtnSignalStrength(expectedLevel);
        pairResult = requestNtnSignalStrength();
        assertEquals(expectedLevel, pairResult.first.getLevel());
        assertNull(pairResult.second);

        /* As non-terrestrial network signal strength is cached in framework, simple set won't
        affect cached value */
        expectedLevel = NtnSignalStrength.NTN_SIGNAL_STRENGTH_GREAT;
        setNtnSignalStrength(expectedLevel);
        pairResult = requestNtnSignalStrength();
        assertNotEquals(expectedLevel, pairResult.first.getLevel());
        assertNull(pairResult.second);

        /* Cache will be updated when non-terrestrial network signal strength changed event comes */
        ntnSignalStrengthCallbackTest.drainPermits();
        sendOnNtnSignalStrengthChanged(expectedLevel);
        assertTrue(
                "Timed out waiting for NTN signal strength callback result in the test observer",
                ntnSignalStrengthCallbackTest.waitUntilResult(1));
        pairResult = requestNtnSignalStrength();
        assertEquals(expectedLevel, pairResult.first.getLevel());
        assertNull(pairResult.second);
        assertEquals(expectedLevel, ntnSignalStrengthCallbackTest.mNtnSignalStrength.getLevel());

        ntnSignalStrengthCallbackTest.drainPermits();
        expectedLevel = NtnSignalStrength.NTN_SIGNAL_STRENGTH_MODERATE;
        sendOnNtnSignalStrengthChanged(expectedLevel);
        assertTrue(
                "Timed out waiting for NTN signal strength callback result in the test observer",
                ntnSignalStrengthCallbackTest.waitUntilResult(1));
        pairResult = requestNtnSignalStrength();
        assertEquals(expectedLevel, pairResult.first.getLevel());
        assertNull(pairResult.second);
        assertEquals(expectedLevel, ntnSignalStrengthCallbackTest.mNtnSignalStrength.getLevel());

        /* Initialize the non-terrestrial signal strength cache in the framework */
        ntnSignalStrengthCallbackTest.drainPermits();
        expectedLevel = NtnSignalStrength.NTN_SIGNAL_STRENGTH_NONE;
        sendOnNtnSignalStrengthChanged(expectedLevel);
        assertTrue(
                "Timed out waiting for NTN signal strength callback result in the test observer",
                ntnSignalStrengthCallbackTest.waitUntilResult(1));
        pairResult = requestNtnSignalStrength();
        assertEquals(expectedLevel, pairResult.first.getLevel());
        assertNull(pairResult.second);
        assertEquals(expectedLevel, ntnSignalStrengthCallbackTest.mNtnSignalStrength.getLevel());

        /* unregister non-terrestrial network signal strength changed event callback */
        sSatelliteManager.unregisterForNtnSignalStrengthChanged(ntnSignalStrengthCallbackTest);

        revokeSatellitePermission();
    }

    @Test
    public void testRegisterForCapabilitiesChanged() {
        logd("testRegisterForCapabilitiesChanged: start");
        grantSatellitePermission();

        android.telephony.satellite.stub.SatelliteCapabilities capabilities =
                new android.telephony.satellite.stub.SatelliteCapabilities();
        int[] supportedRadioTechnologies =
                new int[] {android.telephony.satellite.stub.NTRadioTechnology.NB_IOT_NTN};
        capabilities.supportedRadioTechnologies = supportedRadioTechnologies;
        int[] antennaPositionKeys =
                new int[] {
                    SatelliteManager.DISPLAY_MODE_OPENED, SatelliteManager.DISPLAY_MODE_CLOSED
                };
        AntennaPosition[] antennaPositionValues =
                new AntennaPosition[] {
                    new AntennaPosition(
                            new AntennaDirection(1, 1, 1),
                            SatelliteManager.DEVICE_HOLD_POSITION_PORTRAIT),
                    new AntennaPosition(
                            new AntennaDirection(2, 2, 2),
                            SatelliteManager.DEVICE_HOLD_POSITION_LANDSCAPE_LEFT)
                };

        capabilities.isPointingRequired = POINTING_TO_SATELLITE_REQUIRED;
        capabilities.maxBytesPerOutgoingDatagram = MAX_BYTES_PER_DATAGRAM;
        capabilities.antennaPositionKeys = antennaPositionKeys;
        capabilities.antennaPositionValues = antennaPositionValues;
        SatelliteCapabilities frameworkCapabilities =
                SatelliteServiceUtils.fromSatelliteCapabilities(capabilities);
        SatelliteCapabilitiesCallbackTest satelliteCapabilitiesCallbackTest =
                new SatelliteCapabilitiesCallbackTest();

        /* register callback for satellite capabilities changed event */
        @SatelliteManager.SatelliteResult
        int registerError =
                sSatelliteManager.registerForCapabilitiesChanged(
                        getContext().getMainExecutor(), satelliteCapabilitiesCallbackTest);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerError);

        assertTrue(
                "Timed out waiting for the satellite capabilities callback result",
                satelliteCapabilitiesCallbackTest.waitUntilResult(1));
        assertNotNull(satelliteCapabilitiesCallbackTest.mSatelliteCapabilities);

        /* Verify whether capability changed event has received */
        sendOnSatelliteCapabilitiesChanged(capabilities);
        assertTrue(
                "Timed out waiting for the satellite capabilities callback result",
                satelliteCapabilitiesCallbackTest.waitUntilResult(1));
        assertEquals(
                frameworkCapabilities, satelliteCapabilitiesCallbackTest.mSatelliteCapabilities);

        /* Verify whether notified and requested capabilities are equal */
        Pair<SatelliteCapabilities, Integer> pairResult = requestSatelliteCapabilities();
        assertEquals(frameworkCapabilities, pairResult.first);
        assertNull(pairResult.second);

        /* datagram size has changed */
        capabilities.maxBytesPerOutgoingDatagram = MAX_BYTES_PER_DATAGRAM + 1;
        frameworkCapabilities = SatelliteServiceUtils.fromSatelliteCapabilities(capabilities);

        /* Verify changed capabilities are reflected */
        sendOnSatelliteCapabilitiesChanged(capabilities);
        assertTrue(
                "Timed out waiting for the satellite capabilities callback result",
                satelliteCapabilitiesCallbackTest.waitUntilResult(1));
        assertEquals(
                frameworkCapabilities, satelliteCapabilitiesCallbackTest.mSatelliteCapabilities);

        pairResult = requestSatelliteCapabilities();
        assertEquals(frameworkCapabilities, pairResult.first);
        assertNull(pairResult.second);

        /* Initialize Radio technology */
        supportedRadioTechnologies =
                new int[] {android.telephony.satellite.stub.NTRadioTechnology.PROPRIETARY};
        capabilities.supportedRadioTechnologies = supportedRadioTechnologies;
        capabilities.maxBytesPerOutgoingDatagram = MAX_BYTES_PER_DATAGRAM;
        sendOnSatelliteCapabilitiesChanged(capabilities);
        /* unregister non-terrestrial network signal strength changed event callback */
        sSatelliteManager.unregisterForCapabilitiesChanged(satelliteCapabilitiesCallbackTest);

        revokeSatellitePermission();
    }

    @Test
    public void testSendSatelliteDatagram_DemoMode_WithDeviceConfig() {
        logd("testSendSatelliteDatagram_DemoMode_WithDeviceConfig");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(1));

        // Enable satellite with demo mode on
        if (isSatelliteEnabled()) {
            requestSatelliteEnabled(false);
            assertTrue(
                    "Timed out waiting for modem to turn off", stateCallback.waitUntilModemOff());
            stateCallback.clearModemStates();
        }
        requestSatelliteEnabledForDemoMode(true);
        assertTrue("Timed out waiting for modem state change", stateCallback.waitUntilResult(2));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        assertTrue("Emergency mode should be enabled", getIsEmergency());
        assertTrue(
                "Failed to set should send datagram to modem in demo mode",
                sMockSatelliteServiceManager.setShouldSendDatagramToModemInDemoMode(false));

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest callback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, callback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_WithDeviceConfig: Got InterruptedException "
                            + "in waiting for the startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        // Send satellite datagram
        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        false,
                        DatagramController.TIMEOUT_TYPE_DATAGRAM_DELAY_IN_DEMO_MODE,
                        TEST_DATAGRAM_DELAY_IN_DEMO_MODE_TIMEOUT_MILLIS));
        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.setErrorCode(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);
        sSatelliteManager.setDeviceAlignedWithSatellite(true);
        // Satellite datagram does not send to satellite modem.
        sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(0);
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagram_DemoMode_WithDeviceConfig: Got InterruptedException "
                            + "in waiting for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) IDLE to SENDING
         * 2) SENDING to SEND_SUCCESS
         * 3) SEND_SUCCESS to IDLE
         */
        int expectedNumOfEvents = 3;
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(expectedNumOfEvents));
        assertThat(callback.getNumOfSendDatagramStateChanges()).isEqualTo(expectedNumOfEvents);
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));

        callback.clearSendDatagramStateChanges();
        sSatelliteManager.stopTransmissionUpdates(
                callback, getContext().getMainExecutor(), resultListener::offer);
        sSatelliteManager.unregisterForModemStateChanged(stateCallback);
        assertTrue(
                "Failed to set datagram controller timeout duration",
                sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                        true, DatagramController.TIMEOUT_TYPE_DATAGRAM_DELAY_IN_DEMO_MODE, 0));
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteAccessControl() {
        grantSatellitePermission();
        SatelliteCommunicationAccessStateCallbackTest allowStateCallback =
                new SatelliteCommunicationAccessStateCallbackTest();
        long registerResultAllowState =
                sSatelliteManager.registerForCommunicationAccessStateChanged(
                        getContext().getMainExecutor(), allowStateCallback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResultAllowState);
        assertTrue(
                "Timed out waiting for access allowed state change",
                allowStateCallback.waitUntilResult(1));
        assumeTrue(
                "Allow State callback is not allowed but expected allowed",
                allowStateCallback.isAllowed);

        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult =
                sSatelliteManager.registerForModemStateChanged(
                        getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        callback.clearModemStates();

        // Set current location to Google Bangalore office
        setTestProviderLocation(12.994021769576554, 12.994021769576554);
        verifyIsSatelliteAllowed(false);
        assertTrue(
                "Timed out waiting for access allowed state change",
                allowStateCallback.waitUntilResult(1));
        assertFalse(allowStateCallback.isAllowed);

        // Since satellite is not allowed at the current location, satellite should be disabled
        assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
        assertFalse(isSatelliteEnabled());

        // Set current location to Google San Diego office
        setTestProviderLocation(32.909808231041644, -117.18185788819781);
        verifyIsSatelliteAllowed(true);
        assertTrue(
                "Timed out waiting for access allowed state change",
                allowStateCallback.waitUntilResult(1));
        assertTrue(
                "Allow State callback is not allowed but expected allowed",
                allowStateCallback.isAllowed);

        // Enable satellite should succeed
        callback.clearModemStates();
        requestSatelliteEnabled(true);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE, callback.getModemState(1));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        sSatelliteManager.unregisterForModemStateChanged(callback);
        revokeSatellitePermission();
    }

    void verifySatelliteAllowedAndEnabledForLocation(double lat, double lng, String countryCode) {
        logd(
                "verifySatelliteAllowedAndEnabledForLocation: verifying if satellite is allowed and"
                        + " enabled for location: lat="
                        + lat
                        + ", lng="
                        + lng
                        + ", country code="
                        + countryCode);

        // setup permission
        grantSatellitePermission();

        // set given lat, lng location
        logd("verifySatelliteAllowedAndEnabledForLocation: setting test provider location");
        setTestProviderLocation(lat, lng);

        // set given country code as network country code
        logd("verifySatelliteAllowedAndEnabledForLocation: setting country code: " + countryCode);
        assertTrue(
                "Failed to set country codes",
                sMockSatelliteServiceManager.setCountryCodes(false, countryCode, null, null, 0));

        // verify satellite is allowed
        logd("verifySatelliteAllowedAndEnabledForLocation: verify satellite is allowed");
        verifyIsSatelliteAllowed(true);
    }

    void verifySatelliteNotAllowedAndNotEnabledForLocation(
            double lat, double lng, String countryCode) {
        logd(
                "verifySatelliteNotAllowedAndNotEnabledForLocation: verifying if satellite is not"
                        + " allowed and not enabled for location: lat="
                        + lat
                        + ", lng="
                        + lng
                        + ", country code="
                        + countryCode);

        // setup permission
        grantSatellitePermission();

        // set give lat, lng location
        logd("verifySatelliteNotAllowedAndNotEnabledForLocation: setting test provider location");
        setTestProviderLocation(lat, lng);

        // set given country code as network country code
        logd(
                "verifySatelliteNotAllowedAndNotEnabledForLocation: setting country code: "
                        + countryCode);
        assertTrue(
                "Failed to set country codes",
                sMockSatelliteServiceManager.setCountryCodes(false, countryCode, null, null, 0));

        // verify satellite is not allowed
        logd("verifySatelliteNotAllowedAndNotEnabledForLocation: verify satellite is not allowed");
        verifyIsSatelliteAllowed(false);
    }

    private void performSatelliteConfigUpdate(String contentUrl, String metadataUrl)
            throws Exception {
        logd(
                "performSatelliteConfigUpdate: contentUrl: "
                        + contentUrl
                        + ", metadataUrl: "
                        + metadataUrl);

        Intent intent =
                new Intent("com.google.android.configupdater.TelephonyConfigUpdate.UPDATE_CONFIG");
        intent.setPackage("com.google.android.configupdater");
        intent.putExtra("CONTENT_URL", contentUrl);
        intent.putExtra("METADATA_URL", metadataUrl);

        // Send the broadcast
        logd("performSatelliteConfigUpdate: Firing broadcast to trigger satellite config update");
        getContext().sendBroadcast(intent);

        logd("performSatelliteConfigUpdate: Sleeping for satellite config to be applied");
        // Wait for the config to be applied (3 seconds)
        Thread.sleep(3000);
    }

    @Test
    public void testSatelliteAccessControlWithSatelliteConfigOta() throws Exception {
        logd("testSatelliteAccessControlWithSatelliteConfigOta");

        logd("testSatelliteAccessControlWithSatelliteConfigOta: check if satellite is supported");
        assumeTrue("Device does not support SATELLITE", shouldTestSatellite());

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: check if configupdater is"
                        + " installed");
        assumeTrue("CONFIGUPDATER is not installed", isAppInstalled(PACKAGE_CONFIGUPDATER));

        assumeSatelliteConfigFilesExistAndFailIfMisconfigured();
        resetSatelliteAccessControlOverlayConfigs();
        grantSatellitePermission();

        final long timeOut = TimeUnit.SECONDS.toMillis(5);

        SatelliteCommunicationAccessStateCallbackTest allowStateCallback =
                new SatelliteCommunicationAccessStateCallbackTest();
        long registerResultAllowState =
                sSatelliteManager.registerForCommunicationAccessStateChanged(
                        getContext().getMainExecutor(), allowStateCallback);

        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResultAllowState);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        assertTrue(
                "Timed out waiting for access allowed state change",
                allowStateCallback.waitUntilResult(1));

        double latUs = 37.7749, lngUs = -122.4194;
        String countryCodeUs = "US";
        double latKr = 37.5665, lngKr = 126.9780;
        String countryCodeKr = "KR";
        double latTw = 25.034, lngTw = 121.565;
        String countryCodeTw = "TW";

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: checking satellite allowance for"
                        + " on device satellite config: v0 [US-YES][KR-NO][TW-NO]");
        verifySatelliteAllowedAndEnabledForLocation(latUs, lngUs, countryCodeUs);
        verifySatelliteNotAllowedAndNotEnabledForLocation(latTw, lngTw, countryCodeTw);
        verifySatelliteNotAllowedAndNotEnabledForLocation(latKr, lngKr, countryCodeKr);

        logd("testSatelliteAccessControlWithSatelliteConfigOta: v14 [US-NO][KR-YES][TW-NO]");
        allowStateCallback.drainPermits();

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: override the config data "
                        + "version so that the new config data can be accepted by Telephony");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(false, 0));

        assertTrue(
                "Failed to update telephony config",
                sMockSatelliteServiceManager.updateTelephonyConfig(
                        TEST_V14_CONFIG_DATA_CONTENT_LOCAL_URI,
                        TEST_V14_CONFIG_DATA_METADATA_LOCAL_URI));
        assertTrue(
                "Timed out waiting for access allowed state change",
                allowStateCallback.waitUntilResult(1));

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: checking satellite allowance for"
                        + " v14 satellite config");
        verifySatelliteNotAllowedAndNotEnabledForLocation(latTw, lngTw, countryCodeTw);
        verifySatelliteAllowedAndEnabledForLocation(latKr, lngKr, countryCodeKr);
        verifySatelliteNotAllowedAndNotEnabledForLocation(latUs, lngUs, countryCodeUs);

        logd("testSatelliteAccessControlWithSatelliteConfigOta: restore the original data");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(true, 0));

        logd("testSatelliteAccessControlWithSatelliteConfigOta: v15 [US-YES][KR-YES][TW-NO]");
        allowStateCallback.drainPermits();

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: override the config data "
                        + "version so that the new config data can be accepted by Telephony");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(false, 0));

        assertTrue(
                "Failed to update telephony config",
                sMockSatelliteServiceManager.updateTelephonyConfig(
                        TEST_V15_CONFIG_DATA_CONTENT_LOCAL_URI,
                        TEST_V15_CONFIG_DATA_METADATA_LOCAL_URI));
        assertTrue(
                "Timed out waiting for access allowed state change",
                allowStateCallback.waitUntilResult(1));

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: checking satellite allowance for"
                        + " v15 satellite config");
        verifySatelliteAllowedAndEnabledForLocation(latUs, lngUs, countryCodeUs);
        verifySatelliteNotAllowedAndNotEnabledForLocation(latKr, lngKr, countryCodeKr);
        verifySatelliteNotAllowedAndNotEnabledForLocation(latTw, lngTw, countryCodeTw);

        logd("testSatelliteAccessControlWithSatelliteConfigOta: restore the original data");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(true, 0));

        logd("testSatelliteAccessControlWithSatelliteConfigOta: v16 [US-YES][KR-YES][TW-YES]");
        allowStateCallback.drainPermits();

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: override the config data "
                        + "version so that the new config data can be accepted by Telephony");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(false, 0));

        assertTrue(
                "Failed to update telephony config",
                sMockSatelliteServiceManager.updateTelephonyConfig(
                        TEST_V16_CONFIG_DATA_CONTENT_LOCAL_URI,
                        TEST_V16_CONFIG_DATA_METADATA_LOCAL_URI));
        assertTrue(
                "Timed out waiting for access allowed state change",
                allowStateCallback.waitUntilResult(1));

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: checking satellite allowance for"
                        + " v16 satellite config");
        verifySatelliteAllowedAndEnabledForLocation(latUs, lngUs, countryCodeUs);
        verifySatelliteAllowedAndEnabledForLocation(latKr, lngKr, countryCodeKr);
        verifySatelliteAllowedAndEnabledForLocation(latTw, lngTw, countryCodeTw);

        logd("testSatelliteAccessControlWithSatelliteConfigOta: restore the original data");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(true, 0));

        logd("testSatelliteAccessControlWithSatelliteConfigOta: v17 [US-YES][KR-NO][TW-NO]");
        allowStateCallback.drainPermits();

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: override the config data "
                        + "version so that the new config data can be accepted by Telephony");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(false, 0));

        assertTrue(
                "Failed to update telephony config",
                sMockSatelliteServiceManager.updateTelephonyConfig(
                        TEST_V17_CONFIG_DATA_CONTENT_LOCAL_URI,
                        TEST_V17_CONFIG_DATA_METADATA_LOCAL_URI));
        assertTrue(
                "Timed out waiting for access allowed state change",
                allowStateCallback.waitUntilResult(1));

        logd(
                "testSatelliteAccessControlWithSatelliteConfigOta: checking satellite allowance for"
                        + " v17 satellite config");
        verifySatelliteAllowedAndEnabledForLocation(latUs, lngUs, countryCodeUs);
        verifySatelliteNotAllowedAndNotEnabledForLocation(latKr, lngKr, countryCodeKr);
        verifySatelliteNotAllowedAndNotEnabledForLocation(latTw, lngTw, countryCodeTw);

        logd("testSatelliteAccessControlWithSatelliteConfigOta: restore the original data");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(true, 0));

        revokeSatellitePermission();
    }

    private boolean verifyRequestSatelliteEnabledWithRetry(boolean enable) {
        for (int i = 0; i < MAX_SATELLITE_REQUEST_RETRY; i++) {
            logd(
                    "Attempt "
                            + (i + 1)
                            + "/"
                            + MAX_SATELLITE_REQUEST_RETRY
                            + " to set satellite enabled="
                            + enable);

            // Call the actual request method using the defined timeout
            int result = requestSatelliteEnabledWithResult(enable, EXTERNAL_DEPENDENT_TIMEOUT);

            if (result == SatelliteManager.SATELLITE_RESULT_SUCCESS) {
                logd("Satellite request succeeded.");
                return true; // Success, exit immediately
            }

            logd("Satellite request failed with result code: " + result);

            // If this wasn't the last attempt, wait before retrying
            if (i < MAX_SATELLITE_REQUEST_RETRY - 1) {
                logd("Waiting " + 500 + "ms before next retry...");
                waitFor(500);
            }
        }
        // If the loop completes without success
        logd("Satellite request failed after " + MAX_SATELLITE_REQUEST_RETRY + " attempts.");
        return false; // Final failure
    }

    @Test
    public void testSatelliteAccessControl_UpdateSelectionChannel() throws Exception {
        logd("testSatelliteAccessControl_UpdateSelectionChannel");

        logd("testCarrierRoamingConfigUpdate: check if satellite is supported");
        assumeTrue("Device does not support SATELLITE", shouldTestSatellite());

        final long timeOut = TimeUnit.SECONDS.toMillis(1);
        grantSatellitePermission();
        SatelliteCommunicationAccessStateCallbackTest allowStateCallback =
                new SatelliteCommunicationAccessStateCallbackTest();
        long registerResultAllowState =
                sSatelliteManager.registerForCommunicationAccessStateChanged(
                        getContext().getMainExecutor(), allowStateCallback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResultAllowState);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        assertNull(allowStateCallback.getSatelliteAccessConfiguration());
        allowStateCallback.drainPermits();
        Pair<SatelliteAccessConfiguration, Integer> resultReceiver =
                requestSatelliteAccessConfigurationForCurrentLocation();
        SatelliteAccessConfiguration queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNull(
                "queriedSatelliteAccessConfiguration should be null",
                queriedSatelliteAccessConfiguration);
        assertEquals(SATELLITE_RESULT_NO_RESOURCES, (int) resultReceiver.second);

        logd("testSAC_UpdateSelectionChannel: Test access controller using on-device data");
        assertTrue(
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
        logd("testSAC_UpdateSelectionChannel: callback is " + callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
        }

        logd("testSAC_UpdateSelectionChannel: Set current location to Google San Diego office");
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
                "testSAC_UpdateSelectionChannel: "
                        + "Trigger updateSystemSelectionChannels by enabling satellite.");
        assertFalse(isSatelliteEnabled());
        allowStateCallback.drainPermits();
        requestSatelliteEnabled(true);
        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));

        logd("testSAC_UpdateSelectionChannel: Use first configuration for San-Diego Office");
        SatelliteAccessConfiguration expectedConfiguration =
                getExpectedSatelliteConfiguration().getFirst();
        // Verify notified satellite access configuration has same value with expected.
        assertEquals(expectedConfiguration, notifiedSatelliteAccessConfiguration);
        // Verify return value for requestSatelliteAccessConfigurationForCurrentLocation has same
        // value with expected.
        assertEquals(expectedConfiguration, queriedSatelliteAccessConfiguration);
        // Verify modem received satellite access configuration has same value with expected.
        SystemSelectionSpecifier actualSystemSelectionSpecifier =
                sMockSatelliteServiceManager.getSystemSelectionChannels().getFirst();
        verifySatelliteAccessConfiguration(expectedConfiguration, actualSystemSelectionSpecifier);

        logd("testSAC_UpdateSelectionChannel: Set current location to Google MTV office");
        setTestProviderLocation(37.422570063203494, -122.08560860200116);
        verifyIsSatelliteAllowed(true);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();
        assertNotNull(notifiedSatelliteAccessConfiguration);
        resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
        queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNotNull(queriedSatelliteAccessConfiguration);

        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        allowStateCallback.drainPermits();
        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
        assertFalse(isSatelliteEnabled());
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));

        // Trigger updateSystemSelectionChannels() by enabling satellite.
        requestSatelliteEnabled(true);
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        logd("testSAC_UpdateSelectionChannel: Use second configuration for MTV Office");
        expectedConfiguration = getExpectedSatelliteConfiguration().get(1);
        // Verify notified satellite access configuration has same value with expected.
        assertEquals(expectedConfiguration, notifiedSatelliteAccessConfiguration);
        // Verify return value for requestSatelliteAccessConfigurationForCurrentLocation has same
        // value with expected.
        assertEquals(expectedConfiguration, queriedSatelliteAccessConfiguration);
        // Verify modem received satellite access configuration has same value with expected.
        actualSystemSelectionSpecifier =
                sMockSatelliteServiceManager.getSystemSelectionChannels().getFirst();
        verifySatelliteAccessConfiguration(expectedConfiguration, actualSystemSelectionSpecifier);

        // Set current location to Hawaii
        setTestProviderLocation(19.50817482973673, -154.89161639216186);
        verifyIsSatelliteAllowed(true);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();
        assertNotNull(notifiedSatelliteAccessConfiguration);

        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        allowStateCallback.drainPermits();
        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
        assertFalse(isSatelliteEnabled());
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));

        // Trigger updateSystemSelectionChannels() by enabling satellite.
        requestSatelliteEnabled(true);
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        logd("testSAC_UpdateSelectionChannel: Use 3rd configuration for Hawaii");
        expectedConfiguration = getExpectedSatelliteConfiguration().get(2);
        // Verify notified satellite access configuration has same value with expected.
        assertEquals(expectedConfiguration, notifiedSatelliteAccessConfiguration);
        // Verify modem received satellite access configuration has same value with expected.
        actualSystemSelectionSpecifier =
                sMockSatelliteServiceManager.getSystemSelectionChannels().getFirst();
        verifySatelliteAccessConfiguration(expectedConfiguration, actualSystemSelectionSpecifier);

        setTestProviderLocation(61.21729700371326, -149.89469126029147);
        verifyIsSatelliteAllowed(true);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();
        assertNotNull(notifiedSatelliteAccessConfiguration);
        resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
        queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNotNull(queriedSatelliteAccessConfiguration);

        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        allowStateCallback.drainPermits();
        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
        assertFalse(isSatelliteEnabled());
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));

        // Trigger updateSystemSelectionChannels() by enabling satellite.
        requestSatelliteEnabled(true);
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        // Verify system selection info is correct
        logd("testSAC_UpdateSelectionChannel: Use 4th configuration for Alaska");
        expectedConfiguration = getExpectedSatelliteConfiguration().get(3);
        // Verify notified satellite access configuration has same value with expected.
        assertEquals(expectedConfiguration, notifiedSatelliteAccessConfiguration);
        // Verify return value for requestSatelliteAccessConfigurationForCurrentLocation has same
        // value with expected.
        assertEquals(expectedConfiguration, queriedSatelliteAccessConfiguration);
        // Verify modem received satellite access configuration has same value with expected.
        actualSystemSelectionSpecifier =
                sMockSatelliteServiceManager.getSystemSelectionChannels().getFirst();
        verifySatelliteAccessConfiguration(expectedConfiguration, actualSystemSelectionSpecifier);

        // Set current location to Puerto Rico
        setTestProviderLocation(18.466531136579068, -66.11359552551347);
        verifyIsSatelliteAllowed(true);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();
        assertNotNull(notifiedSatelliteAccessConfiguration);
        resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
        queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNotNull(queriedSatelliteAccessConfiguration);

        assertTrue("Satellite should be enabled", isSatelliteEnabled());
        allowStateCallback.drainPermits();
        requestSatelliteEnabled(false);
        assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
        assertFalse(isSatelliteEnabled());
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));

        // Trigger updateSystemSelectionChannels() by enabling satellite.
        requestSatelliteEnabled(true);
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        // Verify system selection info is correct
        logd("testSAC_UpdateSelectionChannel: Use 5th configuration for Puerto Rico");
        expectedConfiguration = getExpectedSatelliteConfiguration().get(4);
        // Verify notified satellite access configuration has same value with expected.
        assertEquals(expectedConfiguration, notifiedSatelliteAccessConfiguration);
        // Verify return value for requestSatelliteAccessConfigurationForCurrentLocation has same
        // value with expected.
        assertEquals(expectedConfiguration, queriedSatelliteAccessConfiguration);
        // Verify modem received satellite access configuration has same value with expected.
        actualSystemSelectionSpecifier =
                sMockSatelliteServiceManager.getSystemSelectionChannels().getFirst();
        verifySatelliteAccessConfiguration(expectedConfiguration, actualSystemSelectionSpecifier);

        logd(
                "testSAC_UpdateSelectionChannel: Set current location to Google Bangalore office "
                        + "where not support Satellite");
        setTestProviderLocation(12.994021769576554, 12.994021769576554);
        verifyIsSatelliteAllowed(false);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();

        logd("Those location where it does not have config id should return null");
        assertNull(notifiedSatelliteAccessConfiguration);

        verifyRequestSatelliteEnabledWithRetry(true);
        allowStateCallback.drainPermits();

        verifyRequestSatelliteEnabledWithRetry(false);
        assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
        assertFalse(isSatelliteEnabled());
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        assertEquals(
                SATELLITE_RESULT_ACCESS_BARRED, requestSatelliteEnabledWithResult(true, TIMEOUT));
        assertFalse(isSatelliteEnabled());
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));

        verifyRequestSatelliteEnabledWithRetry(false);

        assertFalse(isSatelliteEnabled());
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));

        revokeSatellitePermission();
    }

    // The test data is stored at vendor/google/services/ConfigUpdater/assets/cts_data
    // /telephony_config_update/cts_test_01212025-test-v15-telephony_config.pb.
    // Refer to b/390075624#comment22 for more details.
    private SatelliteAccessConfiguration getV15TestConfigForUs() {
        logd("getV15TestConfigForUs()");
        return getV15TestConfigForUs(new ArrayList<>());
    }

    private SatelliteAccessConfiguration getV15TestConfigForUs(List<Integer> carrierIds) {
        logd("getV15TestConfigForUs() with carrierIds: + " + carrierIds);

        // SatellitePosition
        SatellitePosition position = new SatellitePosition(-101.3, 35786.0);

        // EarfcnRange List
        List<EarfcnRange> earfcnRanges = new ArrayList<>();
        earfcnRanges.add(new EarfcnRange(229011, 229011));
        earfcnRanges.add(new EarfcnRange(229013, 229013));
        earfcnRanges.add(new EarfcnRange(229015, 229015));
        earfcnRanges.add(new EarfcnRange(229017, 229017));

        // bands List
        List<Integer> bands = List.of(255);

        // SatelliteInfo
        SatelliteInfo satelliteInfo =
                new SatelliteInfo(
                        UUID.fromString("c9d78ffa-ffa5-4d41-a81b-34693b33b496"),
                        position,
                        bands,
                        earfcnRanges);

        // SatelliteInfo List
        List<SatelliteInfo> satelliteInfoList = List.of(satelliteInfo);

        // tagIds List
        List<Integer> tagIds = List.of(11, 1001);

        // create SatelliteAccessConfiguration
        SatelliteAccessConfiguration verificationConfigForUs;
        if (carrierIds.isEmpty() || !Flags.supportCarrierIdsInGeofence()) {
            verificationConfigForUs = new SatelliteAccessConfiguration(satelliteInfoList, tagIds);
        } else {
            verificationConfigForUs =
                    new SatelliteAccessConfiguration(satelliteInfoList, tagIds, carrierIds);
        }

        logd("getV15TestConfigForUs: " + verificationConfigForUs);
        return verificationConfigForUs;
    }

    @Test
    public void testSatelliteAccessControllerLoadSatelliteAccessData() {
        logd("testSatelliteAccessControllerLoadSatelliteAccessData");

        logd("testCarrierRoamingConfigUpdate: check if satellite is supported");
        assumeTrue("Device does not support SATELLITE", shouldTestSatellite());

        logd(
                "testSatelliteAccessControllerLoadSatelliteAccessData: "
                        + "check if configupdater is installed");
        assumeTrue("CONFIGUPDATER is not installed", isAppInstalled(PACKAGE_CONFIGUPDATER));

        // Get rid of the overridden test satellite configs, as we are going
        // to use actual on-device and ota'd satellite configs in this test
        assumeSatelliteConfigFilesExistAndFailIfMisconfigured();
        resetSatelliteAccessControlOverlayConfigs();

        grantSatellitePermission();

        final long timeOut = TimeUnit.SECONDS.toMillis(5);
        SatelliteCommunicationAccessStateCallbackTest allowStateCallback =
                new SatelliteCommunicationAccessStateCallbackTest();
        long registerResultAllowState =
                sSatelliteManager.registerForCommunicationAccessStateChanged(
                        getContext().getMainExecutor(), allowStateCallback);

        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResultAllowState);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        allowStateCallback.waitUntilResult(1);
        SatelliteAccessConfiguration notifiedSatelliteAccessConfiguration =
                allowStateCallback.getSatelliteAccessConfiguration();
        assertNull(notifiedSatelliteAccessConfiguration);

        logd(
                "testSatelliteAccessControllerLoadSatelliteAccessData: override the config data "
                        + "version so that the new config data can be accepted by Telephony");
        assertTrue(
                "Failed to override config data version",
                sMockSatelliteServiceManager.overrideConfigDataVersion(false, 0));
        allowStateCallback.drainPermits();

        logd(
                "testSatelliteAccessControllerLoadSatelliteAccessData:"
                        + "request Telephony to download config data v14 which only support KR "
                        + "also not supporting satellite access configuration");
        assertTrue(
                "Failed to update telephony config",
                sMockSatelliteServiceManager.updateTelephonyConfig(
                        TEST_V14_CONFIG_DATA_CONTENT_LOCAL_URI,
                        TEST_V14_CONFIG_DATA_METADATA_LOCAL_URI));

        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();
        assertNull(notifiedSatelliteAccessConfiguration);
        verifyIsSatelliteAllowed(false);

        double latUs = 37.7749, lngUs = -122.4194;
        double latKr = 37.5665, lngKr = 126.9780;
        String countryCodeUs = "US";
        String countryCodeKr = "KR";

        logd("testSatelliteAccessControllerLoadSatelliteAccessData: check KR");
        assertTrue(
                "Failed to set country codes",
                sMockSatelliteServiceManager.setCountryCodes(false, "KR", null, null, 0));
        verifySatelliteAllowedAndEnabledForLocation(latKr, lngKr, countryCodeKr);

        logd("testSatelliteAccessControllerLoadSatelliteAccessData: check US");
        assertTrue(
                "Failed to set country codes",
                sMockSatelliteServiceManager.setCountryCodes(false, "US", null, null, 0));
        verifySatelliteNotAllowedAndNotEnabledForLocation(latUs, lngUs, countryCodeUs);

        logd("testSatelliteAccessControllerLoadSatelliteAccessData: restore the original data");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(true, 0));

        Pair<SatelliteAccessConfiguration, Integer> resultReceiver =
                requestSatelliteAccessConfigurationForCurrentLocation();
        SatelliteAccessConfiguration queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNull(queriedSatelliteAccessConfiguration);
        assertEquals(SATELLITE_RESULT_NO_RESOURCES, (int) resultReceiver.second);

        logd(
                "testSatelliteAccessControllerLoadSatelliteAccessData: override the config data "
                        + "version so that the new config data can be accepted by Telephony");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(false, 0));

        logd(
                "testSatelliteAccessControllerLoadSatelliteAccessData:"
                        + "request Telephony to download config data v15 support only US");
        allowStateCallback.drainPermits();

        assertTrue(
                "Failed to update telephony config",
                sMockSatelliteServiceManager.updateTelephonyConfig(
                        TEST_V15_CONFIG_DATA_CONTENT_LOCAL_URI,
                        TEST_V15_CONFIG_DATA_METADATA_LOCAL_URI));

        logd("wait for callback for V15");
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();
        assertNotNull(notifiedSatelliteAccessConfiguration);
        assertEquals(getV15TestConfigForUs(), notifiedSatelliteAccessConfiguration);

        verifyIsSatelliteAllowed(true);

        logd("testSatelliteAccessControllerLoadSatelliteAccessData: set KR");
        assertTrue(
                "Failed to set country codes",
                sMockSatelliteServiceManager.setCountryCodes(false, "KR", null, null, 0));
        verifySatelliteNotAllowedAndNotEnabledForLocation(latKr, lngKr, countryCodeKr);

        logd("testSatelliteAccessControllerLoadSatelliteAccessData: set US");
        assertTrue(sMockSatelliteServiceManager.setCountryCodes(false, "US", null, null, 0));
        verifySatelliteAllowedAndEnabledForLocation(latUs, lngUs, countryCodeUs);

        resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
        queriedSatelliteAccessConfiguration = resultReceiver.first;
        logd(
                "testSatelliteAccessControllerLoadSatelliteAccessData:"
                        + " queriedSatelliteAccessConfiguration= "
                        + queriedSatelliteAccessConfiguration);
        assertNotNull(queriedSatelliteAccessConfiguration);
        assertEquals(getV15TestConfigForUs(), notifiedSatelliteAccessConfiguration);
        assertNull(resultReceiver.second);

        logd("testSatelliteAccessControllerLoadSatelliteAccessData: restore the original data");
        assertTrue(
                "Failed to override satellite config data version in MockSatelliteServiceManager",
                sMockSatelliteServiceManager.overrideConfigDataVersion(true, 0));

        if (Flags.supportCarrierIdsInGeofence()) {
            logd(
                    "testSatelliteAccessControllerLoadSatelliteAccessData: override the config "
                            + "data version so the new config data can be accepted by Telephony");
            assertTrue(
                    "Failed to override satellite config data version in"
                            + " MockSatelliteServiceManager",
                    sMockSatelliteServiceManager.overrideConfigDataVersion(false, 0));

            logd(
                    "testSatelliteAccessControllerLoadSatelliteAccessData: set KR for setting "
                            + "the satellite access configuration as null");
            assertTrue(
                    "Failed to set country codes",
                    sMockSatelliteServiceManager.setCountryCodes(false, "KR", null, null, 0));

            logd(
                    "testSatelliteAccessControllerLoadSatelliteAccessData:"
                            + "request Telephony to download config data v26 support US");
            allowStateCallback.drainPermits();
            assertTrue(
                    "Failed to update telephony config",
                    sMockSatelliteServiceManager.updateTelephonyConfig(
                            TEST_V26_CONFIG_DATA_CONTENT_LOCAL_URI,
                            TEST_V26_CONFIG_DATA_METADATA_LOCAL_URI));

            logd("wait for callback for V26");
            assertTrue(
                    "Timed out waiting for satellite access configuration changed event",
                    allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(
                            1, timeOut));
            verifyIsSatelliteAllowed(false);

            allowStateCallback.drainPermits();
            logd("testSatelliteAccessControllerLoadSatelliteAccessData: set US");
            assertTrue(
                    "Failed to set country codes",
                    sMockSatelliteServiceManager.setCountryCodes(false, "US", null, null, 0));
            verifySatelliteAllowedAndEnabledForLocation(latUs, lngUs, countryCodeUs);
            assertTrue(
                    "Timed out waiting for satellite access configuration changed event",
                    allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(
                            1, timeOut));
            notifiedSatelliteAccessConfiguration =
                    allowStateCallback.getSatelliteAccessConfiguration();
            logd(
                    "notifiedSatelliteAccessConfiguration of V26="
                            + notifiedSatelliteAccessConfiguration);
            assertNotNull(notifiedSatelliteAccessConfiguration);
            assertEquals(
                    getV15TestConfigForUs(List.of(VZW_CARRIER_ID)),
                    notifiedSatelliteAccessConfiguration);

            resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
            queriedSatelliteAccessConfiguration = resultReceiver.first;
            logd(
                    "testSatelliteAccessControllerLoadSatelliteAccessData:"
                            + " queriedSatelliteAccessConfiguration= "
                            + queriedSatelliteAccessConfiguration);

            assertNotNull(queriedSatelliteAccessConfiguration);
            assertEquals(
                    getV15TestConfigForUs(List.of(VZW_CARRIER_ID)),
                    queriedSatelliteAccessConfiguration);
            assertNull(resultReceiver.second);
            logd("testSatelliteAccessControllerLoadSatelliteAccessData: restore the original data");
            assertTrue(
                    "Failed to override satellite config data version in"
                            + " MockSatelliteServiceManager",
                    sMockSatelliteServiceManager.overrideConfigDataVersion(true, 0));
        }
    }

    @Test
    public void testSystemSelectionSpecifier() {
        logd("testSystemSelectionSpecifier");
        logd("testCarrierRoamingConfigUpdate: check if satellite is supported");
        assumeTrue("Device does not support SATELLITE", shouldTestSatellite());

        String mccMnc = "310260";
        SatellitePosition position = new SatellitePosition(-101.3, 35786.0);
        List<EarfcnRange> earfcnRanges = new ArrayList<>();
        earfcnRanges.add(new EarfcnRange(229011, 229011));
        earfcnRanges.add(new EarfcnRange(229013, 229013));
        earfcnRanges.add(new EarfcnRange(229015, 229015));
        earfcnRanges.add(new EarfcnRange(229017, 229017));
        List<Integer> bands = List.of(255);
        SatelliteInfo satelliteInfo =
                new SatelliteInfo(
                        UUID.fromString("c9d78ffa-ffa5-4d41-a81b-34693b33b496"),
                        position,
                        bands,
                        earfcnRanges);
        List<SatelliteInfo> satelliteInfoList = List.of(satelliteInfo);
        List<Integer> tagIds = List.of(11, 1001);
        List<Integer> earfcns = List.of(229011, 229013, 229015, 229017);
        String iccId = "12345678901234567890";
        String[] mccMncs = {"310260", "310410"};

        SystemSelectionSpecifier specifier1 =
                new SystemSelectionSpecifier.Builder()
                        .setMccMnc(mccMnc)
                        .setBands(bands.stream().mapToInt(Integer::intValue).toArray())
                        .setEarfcns(earfcns.stream().mapToInt(Integer::intValue).toArray())
                        .setSatelliteInfos(satelliteInfoList)
                        .setTagIds(tagIds.stream().mapToInt(Integer::intValue).toArray())
                        .setIccId(iccId)
                        .setMccMncs(mccMncs)
                        .build();

        SystemSelectionSpecifier specifier2 =
                new SystemSelectionSpecifier.Builder()
                        .setMccMnc(mccMnc)
                        .setBands(bands.stream().mapToInt(Integer::intValue).toArray())
                        .setEarfcns(earfcns.stream().mapToInt(Integer::intValue).toArray())
                        .setSatelliteInfos(satelliteInfoList)
                        .setTagIds(tagIds.stream().mapToInt(Integer::intValue).toArray())
                        .setIccId(iccId)
                        .setMccMncs(mccMncs)
                        .build();

        assertEquals(mccMnc, specifier1.getMccMnc());
        assertArrayEquals(
                bands.stream().mapToInt(Integer::intValue).toArray(), specifier1.getBands());
        assertArrayEquals(
                earfcns.stream().mapToInt(Integer::intValue).toArray(), specifier1.getEarfcns());
        assertEquals(satelliteInfoList, specifier1.getSatelliteInfos());
        assertArrayEquals(
                tagIds.stream().mapToInt(Integer::intValue).toArray(), specifier1.getTagIds());
        assertEquals(iccId, specifier1.getIccId());
        assertArrayEquals(mccMncs, specifier1.getMccMncs());
        assertEquals(specifier1, specifier2);
    }

    @Test
    public void testCarrierRoamingConfigUpdate() throws Exception {
        logd("testCarrierRoamingConfigUpdate");

        logd("testCarrierRoamingConfigUpdate: check if satellite is supported");
        assumeTrue("Device does not support SATELLITE", shouldTestSatellite());

        logd("testCarrierRoamingConfigUpdate: check if configupdater is installed");
        assumeTrue("CONFIGUPDATER is not installed", isAppInstalled(PACKAGE_CONFIGUPDATER));

        logd("testCarrierRoamingConfigUpdate: grant satellite permission");
        grantSatellitePermission();

        logd("testCarrierRoamingConfigUpdate: sub_id with carrier satellite:" + sNtnOnlySubId);
        if (sNtnOnlySubId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            logd("testCarrierRoamingConfigUpdate: no sub_id with carrier satellite, skip the test");
            return;
        }

        // Override datamode from carrier config to CarrierConfigManager.SATELLITE_DATA_SUPPORT_ALL
        logd(
                "testCarrierRoamingConfigUpdate: overriding datamode from carrier config to "
                        + CarrierConfigManager.SATELLITE_DATA_SUPPORT_ALL);
        PersistableBundle bundle = new PersistableBundle();
        int[] defaultSupportedServices = {2, 3, 6};
        bundle.putIntArray(
                CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_DEFAULT_SERVICES_INT_ARRAY,
                defaultSupportedServices);
        bundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                CarrierConfigManager.SATELLITE_DATA_SUPPORT_ALL);
        overrideCarrierConfig(sNtnOnlySubId, bundle);

        // simulate v21 config update
        logd("testCarrierRoamingConfigUpdate: simulate v21 config update");
        assertTrue(
                "Failed to update telephony config",
                sMockSatelliteServiceManager.updateTelephonyConfig(
                        TEST_V21_CONFIG_DATA_CONTENT_LOCAL_URI,
                        TEST_V21_CONFIG_DATA_METADATA_LOCAL_URI));

        logd(
                "testCarrierRoamingConfigUpdate: wait for v21 config update and assert"
                        + " maxAllowedDataMode to be SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED");
        assertTrue(
                "Timed out waiting for data mode change",
                waitUntilDataModeChangedTo(
                        CarrierConfigManager.SATELLITE_DATA_SUPPORT_BANDWIDTH_CONSTRAINED,
                        TIMEOUT));

        // simulate v22 config update
        logd("testCarrierRoamingConfigUpdate: simulate v22 config update");
        assertTrue(
                "Failed to update telephony config",
                sMockSatelliteServiceManager.updateTelephonyConfig(
                        TEST_V22_CONFIG_DATA_CONTENT_LOCAL_URI,
                        TEST_V22_CONFIG_DATA_METADATA_LOCAL_URI));
        logd(
                "testCarrierRoamingConfigUpdate: wait for v22 config update and assert"
                        + " maxAllowedDataMode to be SATELLITE_DATA_SUPPORT_ALL");
        assertTrue(
                "Timed out waiting for data mode change",
                waitUntilDataModeChangedTo(
                        CarrierConfigManager.SATELLITE_DATA_SUPPORT_ALL, TIMEOUT));

        // simulate v23 config update
        logd("testCarrierRoamingConfigUpdate: simulate v23 config update");
        assertTrue(
                "Failed to update telephony config",
                sMockSatelliteServiceManager.updateTelephonyConfig(
                        TEST_V23_CONFIG_DATA_CONTENT_LOCAL_URI,
                        TEST_V23_CONFIG_DATA_METADATA_LOCAL_URI));
        logd(
                "testCarrierRoamingConfigUpdate: wait for v23 config update and assert"
                        + " maxAllowedDataMode to be SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED");
        assertTrue(
                "Timed out waiting for data mode change",
                waitUntilDataModeChangedTo(
                        CarrierConfigManager.SATELLITE_DATA_SUPPORT_ONLY_RESTRICTED, TIMEOUT));
    }

    private boolean waitUntilDataModeChangedTo(int expectedDataMode, long timeout)
            throws Exception {
        long startTime = System.currentTimeMillis();
        while (System.currentTimeMillis() - startTime < timeout) {
            int currentDataMode = sSatelliteManager.getSatelliteDataSupportMode(sNtnOnlySubId);
            logd(
                    "waitUntilDataModeChangedTo: expectedDataMode: "
                            + expectedDataMode
                            + ", currentDataMode: "
                            + currentDataMode);
            if (currentDataMode == expectedDataMode) {
                return true;
            }
            Thread.sleep(1000);
        }
        return false;
    }

    /**
     * Reads country-specific coordinates from the {@code R.raw.satellite_country_coordinates} JSON
     * resource for CTS purposes.
     *
     * <p>The resource file {@code R.raw.satellite_country_coordinates} should include both allowed
     * and not-allowed countries. It's expected to be a JSON object mapping country codes (String)
     * to arrays of location objects (each with "latitude" and "longitude" doubles).
     *
     * <p>Returns an empty map if context is null or if errors occur during reading/parsing.
     *
     * @param context The context to access resources.
     * @return A NonNull Map of country codes to a list of their coordinate pairs (Latitude,
     *     Longitude).
     */
    @NonNull
    private Map<String, List<Pair<Double, Double>>> getLocationsPerCountryConfiguredForCts(
            Context context) {
        Map<String, List<Pair<Double, Double>>> locationsPerCountryMap = new HashMap<>();
        logd("getLocationsPerCountryConfiguredForCts: Attempting to read JSON from resource");

        if (context == null) {
            loge("getLocationsPerCountryConfiguredForCts: Context is null");
            return locationsPerCountryMap;
        }

        InputStream inputStream = null;
        BufferedReader reader = null;
        try {
            int rawResId =
                    context.getResources()
                            .getIdentifier(
                                    "satellite_country_coordinates",
                                    "raw",
                                    context.getPackageName());
            if (rawResId == 0) {
                loge(
                        "getLocationsPerCountryConfiguredForCts: Raw resource not found for"
                                + " satellite_country_coordinates");
                return locationsPerCountryMap;
            }
            inputStream = context.getResources().openRawResource(rawResId);

            reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
            StringBuilder stringBuilder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                stringBuilder.append(line);
            }
            String jsonString = stringBuilder.toString();
            logd(
                    "getLocationsPerCountryConfiguredForCts: JSON string read from resource: "
                            + jsonString);

            JSONObject rootObject = new JSONObject(jsonString);
            Iterator<String> countryCodes = rootObject.keys();

            while (countryCodes.hasNext()) {
                String countryCode = countryCodes.next();
                JSONArray locationsArray = rootObject.getJSONArray(countryCode);
                List<Pair<Double, Double>> coordinates = new ArrayList<>();

                if (locationsArray != null) {
                    for (int i = 0; i < locationsArray.length(); i++) {
                        try {
                            JSONObject locationObject = locationsArray.getJSONObject(i);
                            double latitude = locationObject.getDouble("latitude");
                            double longitude = locationObject.getDouble("longitude");
                            coordinates.add(new Pair<>(latitude, longitude));
                        } catch (JSONException e) {
                            loge(
                                    "getLocationsPerCountryConfiguredForCts: Error parsing location"
                                            + " object: "
                                            + e.getMessage());
                        }
                    }
                }
                locationsPerCountryMap.put(countryCode, coordinates);
            }
            logd(
                    "getLocationsPerCountryConfiguredForCts: Map population successful, final map "
                            + "size: "
                            + locationsPerCountryMap.size());
        } catch (IOException e) {
            loge(
                    "getLocationsPerCountryConfiguredForCts: Error reading raw resource file: "
                            + e.getMessage());
        } catch (JSONException e) {
            loge(
                    "getLocationsPerCountryConfiguredForCts: Error parsing JSON string: "
                            + e.getMessage());
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException e) {
                    loge(
                            "getLocationsPerCountryConfiguredForCts: Error closing reader: "
                                    + e.getMessage());
                }
            }
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (IOException e) {
                    loge(
                            "getLocationsPerCountryConfiguredForCts: Error closing input stream: "
                                    + e.getMessage());
                }
            }
        }
        return locationsPerCountryMap;
    }

    @Test
    public void testSatelliteAccessControllerCheckDeviceGeofenceData() throws Exception {
        logd("testSatelliteAccessControllerCheckDeviceConfiguration");
        // Get rid of the overridden test satellite configs, as we are going
        // to use actual on-device and ota'd satellite configs in this test.
        assumeSatelliteConfigFilesExistAndFailIfMisconfigured();
        resetSatelliteAccessControlOverlayConfigs();
        grantSatellitePermission();

        // Get all the countries and location list to verify.
        // The location list is at res/raw/satellite_country_coordinates.json.
        // If we updated the supported country then this json file need to be updated as well.
        Map<String, List<Pair<Double, Double>>> locationsPerCountryConfiguredForCts =
                getLocationsPerCountryConfiguredForCts(getContext());
        Set<String> countryCodesConfiguredForCts = locationsPerCountryConfiguredForCts.keySet();

        // Get satellite supported country list from the device config.
        List<String> countryCodesSupportedByDevice =
                sMockSatelliteServiceManager.getSupportedCountryCodesFromDeviceConfig();
        logd(
                "testSatelliteAccessControllerCheckDeviceConfiguration: "
                        + "countryCodesSupportedByDevice count: "
                        + countryCodesSupportedByDevice.size());

        int allowedCount = 0;
        int disallowedCount = 0;

        for (String testCountry : countryCodesConfiguredForCts) {
            List<Pair<Double, Double>> locationList =
                    locationsPerCountryConfiguredForCts.get(testCountry);
            if (countryCodesSupportedByDevice.contains(testCountry)) {
                for (Pair<Double, Double> location : locationList) {
                    logd(
                            "Supported country: "
                                    + testCountry
                                    + ", lang: "
                                    + location.first
                                    + ", long: "
                                    + location.second);
                    verifySatelliteAllowedAndEnabledForLocation(
                            location.first, location.second, testCountry);
                }
                allowedCount++;
            } else {
                for (Pair<Double, Double> location : locationList) {
                    logd(
                            "Non-supported country: "
                                    + testCountry
                                    + ", lang: "
                                    + location.first
                                    + ", long: "
                                    + location.second);
                    verifySatelliteNotAllowedAndNotEnabledForLocation(
                            location.first, location.second, testCountry);
                }
                disallowedCount++;
            }
        }
        logd("allowed country count: " + allowedCount);
        assertTrue(
                "Add supported country code and location at satellite_country_coordinates.json",
                allowedCount > 0);
        logd("disallowed country count: " + disallowedCount);
        assertTrue(
                "Add unsupported country code and location at satellite_country_coordinates.json",
                disallowedCount > 0);
    }

    @Test
    public void testSatelliteAccessControl_UpdateSelectionChannel_BackwardCompatibility() {
        final long timeOut = TimeUnit.SECONDS.toMillis(1);
        grantSatellitePermission();
        SatelliteCommunicationAccessStateCallbackTest allowStateCallback =
                new SatelliteCommunicationAccessStateCallbackTest();
        long registerResultAllowState =
                sSatelliteManager.registerForCommunicationAccessStateChanged(
                        getContext().getMainExecutor(), allowStateCallback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResultAllowState);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        assertNull(allowStateCallback.getSatelliteAccessConfiguration());
        allowStateCallback.drainPermits();
        Pair<SatelliteAccessConfiguration, Integer> resultReceiver =
                requestSatelliteAccessConfigurationForCurrentLocation();

        SatelliteAccessConfiguration queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNull(queriedSatelliteAccessConfiguration);
        assertEquals(SATELLITE_RESULT_NO_RESOURCES, (int) resultReceiver.second);

        // Test access controller using on-device data with old format geofence data. no satellite
        // access configuration file.
        assertTrue(
                "Failed to set satellite access control overlay configs",
                sMockSatelliteServiceManager.setSatelliteAccessControlOverlayConfigs(
                        false, true, SATELLITE_S2_FILE, TimeUnit.MINUTES.toNanos(10), "US", null));
        grantSatellitePermission();
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
        }

        allowStateCallback.drainPermits();
        // Set current location to Google San Diego office
        setTestProviderLocation(32.909808231041644, -117.18185788819781);
        // Satellite is allowed but no satellite access configuration is available.
        verifyIsSatelliteAllowed(true);
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        SatelliteAccessConfiguration notifiedSatelliteAccessConfiguration =
                allowStateCallback.getSatelliteAccessConfiguration();
        assertNull(notifiedSatelliteAccessConfiguration);
        resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
        queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNull(queriedSatelliteAccessConfiguration);

        assertFalse(isSatelliteEnabled());
        requestSatelliteEnabled(true);
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        callback.clearModemStates();
        // Set current location to Hawaii, where is not supported from old geofence data.
        setTestProviderLocation(19.50817482973673, -154.89161639216186);
        verifyIsSatelliteAllowed(false);
        // Notification with null object comes as region changed from allowed to not allowed.
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();
        assertNull(notifiedSatelliteAccessConfiguration);
        resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
        queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNull(queriedSatelliteAccessConfiguration);

        // Satellite is disabled because satellite is not allowed for current region.
        assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
        assertFalse(isSatelliteEnabled());

        // Enable will fail because satellite is not allowed
        int result = requestSatelliteEnabledWithResult(true, TIMEOUT);
        assertEquals(SATELLITE_RESULT_ACCESS_BARRED, result);

        allowStateCallback.drainPermits();
        // Set current location to Alaska, where is not supported from old geofence data.
        setTestProviderLocation(61.21729700371326, -149.89469126029147);
        verifyIsSatelliteAllowed(false);
        assertFalse(
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();
        assertNull(notifiedSatelliteAccessConfiguration);
        resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
        queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNull(queriedSatelliteAccessConfiguration);

        // Enabling satellite will fail because satellite is not allowed for current region.
        result = requestSatelliteEnabledWithResult(true, TIMEOUT);
        assertEquals(SATELLITE_RESULT_ACCESS_BARRED, result);

        // Moved to supported region again, current location to Google San Diego office
        setTestProviderLocation(32.909808231041644, -117.18185788819781);
        // Satellite is allowed but no satellite access configuration is available.
        verifyIsSatelliteAllowed(true);
        requestSatelliteEnabled(true);
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        allowStateCallback.drainPermits();
        callback.clearModemStates();
        // Set current location to Puerto Rico, where is not supported from old geofence data.
        setTestProviderLocation(18.466531136579068, -66.11359552551347);
        verifyIsSatelliteAllowed(false);
        // Notification with null configuration comes as region changed from allowed to not allowed
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, timeOut));
        notifiedSatelliteAccessConfiguration = allowStateCallback.getSatelliteAccessConfiguration();
        assertNull(notifiedSatelliteAccessConfiguration);
        resultReceiver = requestSatelliteAccessConfigurationForCurrentLocation();
        queriedSatelliteAccessConfiguration = resultReceiver.first;
        assertNull(queriedSatelliteAccessConfiguration);

        // Satellite is disabled because satellite is not allowed for current region.
        assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
        assertFalse(isSatelliteEnabled());

        revokeSatellitePermission();
    }

    @Ignore("b/399928350 - Need to fix and re-enable this test.")
    @Test
    public void testGetSatellitePlmnsForCarrier() {
        logd("testGetAggregateSatellitePlmnListForCarrier");
        grantSatellitePermission();
        beforeSatelliteForCarrierTest();
        @SatelliteManager.SatelliteResult
        int expectedSuccess = SatelliteManager.SATELLITE_RESULT_SUCCESS;

        List<String> allSatellitePlmnListBeforeCarrierConfigOverride = getAllSatellitePlmnList();

        /* Test when satellite is supported in the carrier config */
        setSatelliteErrorBasedOnHalVersion(expectedSuccess);
        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ATTACH_SUPPORTED_BOOL, true);
        PersistableBundle plmnBundle = new PersistableBundle();
        int[] intArray1 = {3, 5};
        int[] intArray2 = {3};
        plmnBundle.putIntArray("123411", intArray1);
        plmnBundle.putIntArray("123412", intArray2);
        bundle.putPersistableBundle(
                CarrierConfigManager.KEY_CARRIER_SUPPORTED_SATELLITE_SERVICES_PER_PROVIDER_BUNDLE,
                plmnBundle);
        overrideCarrierConfig(sNtnOnlySubId, bundle);

        ArrayList<String> expectedCarrierPlmnList = new ArrayList<>();
        expectedCarrierPlmnList.add("123411");
        expectedCarrierPlmnList.add("123412");
        assertTrue(
                "Timed out waiting for the set satellite PLMN event",
                waitForEventOnSetSatellitePlmn(1));
        List<String> carrierPlmnList = getCarrierPlmnList();
        assertNotNull(carrierPlmnList);
        assertEquals(expectedCarrierPlmnList, carrierPlmnList);

        List<String> aggregatedPlmnList =
                sSatelliteManager.getSatellitePlmnsForCarrier(sNtnOnlySubId);
        assertEquals(expectedCarrierPlmnList, aggregatedPlmnList);

        List<String> satellitePlmnListFromOverlayConfig =
                sMockSatelliteServiceManager.getPlmnListFromOverlayConfig();
        List<String> expectedAllSatellitePlmnList =
                SatelliteServiceUtils.mergeStrLists(
                        carrierPlmnList,
                        satellitePlmnListFromOverlayConfig,
                        allSatellitePlmnListBeforeCarrierConfigOverride);
        List<String> allSatellitePlmnList = getAllSatellitePlmnList();

        assertNotNull(allSatellitePlmnList);
        boolean listsAreEqual =
                expectedAllSatellitePlmnList.containsAll(allSatellitePlmnList)
                        && allSatellitePlmnList.containsAll(expectedAllSatellitePlmnList);
        assertTrue("Expected the lists to be completely equal, but they differ", listsAreEqual);

        afterSatelliteForCarrierTest();
        revokeSatellitePermission();
    }

    @Test
    public void testSendSatelliteDatagrams_timeout() {
        logd("testSendSatelliteDatagrams_timeout");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest callback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), resultListener::offer, callback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagrams_timeout: Got InterruptedException in waiting"
                            + " for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();

        // Wait to process datagrams so that the send request will time out.
        sMockSatelliteServiceManager.setWaitToSend(true);
        // Override the sending timeout duration to 1 second
        sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                false, DatagramController.TIMEOUT_TYPE_WAIT_FOR_DATAGRAM_SENDING_RESPONSE, 1000);

        LinkedBlockingQueue<Integer> resultListener1 = new LinkedBlockingQueue<>(1);
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener1::offer);
        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));

        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(3));
        assertThat(callback.getSendDatagramStateChange(0))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                                1,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(1))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_FAILED,
                                1,
                                SatelliteManager.SATELLITE_RESULT_MODEM_TIMEOUT));
        assertThat(callback.getSendDatagramStateChange(2))
                .isEqualTo(
                        new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                                0,
                                SatelliteManager.SATELLITE_RESULT_SUCCESS));
        try {
            errorCode = resultListener1.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail(
                    "testSendSatelliteDatagrams_timeout: Got InterruptedException in waiting"
                            + " for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_MODEM_TIMEOUT);

        // Respond to the first send request
        callback.clearSendDatagramStateChanges();
        assertTrue(sMockSatelliteServiceManager.sendSavedDatagram());

        // Telephony should ignore the response
        assertFalse(callback.waitUntilOnSendDatagramStateChanged(1));

        // Restore the timeout duration
        sMockSatelliteServiceManager.setDatagramControllerTimeoutDuration(
                true, DatagramController.TIMEOUT_TYPE_WAIT_FOR_DATAGRAM_SENDING_RESPONSE, 0);
    }

    @Test
    public void testRequestSatelliteEnabled_timeout() {
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd("testRequestSatelliteEnabled_timeout: starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            logd("testRequestSatelliteEnabled_timeout: disabling satellite...");
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }

        sMockSatelliteServiceManager.setShouldRespondTelephony(false);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 100));

        // Time out to enable satellite
        logd("testRequestSatelliteEnabled_timeout: enabling satellite...");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        int result = requestSatelliteEnabledWithResult(true, TIMEOUT);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertEquals(SatelliteManager.SATELLITE_RESULT_MODEM_TIMEOUT, result);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(1));
        assertFalse(isSatelliteEnabled());

        // Respond to the above enable request. Telephony should ignore the event.
        logd("testRequestSatelliteEnabled_timeout: Responding the enabling request...");
        callback.clearModemStates();
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        true, MockSatelliteService.NOT_UPDATED_SATELLITE_MODEM_STATE));
        assertFalse(callback.waitUntilResult(1));
        assertFalse(isSatelliteEnabled());

        // Restore the original states
        sMockSatelliteServiceManager.setShouldRespondTelephony(true);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));

        // Successfully enable satellite
        logd("testRequestSatelliteEnabled_timeout: enabling satellite...");
        callback.clearModemStates();
        requestSatelliteEnabled(true);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE, callback.getModemState(1));

        sMockSatelliteServiceManager.setShouldRespondTelephony(false);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 500));

        // Time out to disable satellite. Telephony should respond SATELLITE_RESULT_MODEM_TIMEOUT to
        // clients and stay in SATELLITE_MODEM_STATE_OUT_OF_SERVICE as satellite disable request
        // failed.
        logd("testRequestSatelliteEnabled_timeout: disabling satellite...");
        callback.clearModemStates();
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        result = requestSatelliteEnabledWithResult(false, TIMEOUT);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertEquals(SatelliteManager.SATELLITE_RESULT_MODEM_TIMEOUT, result);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_NOT_CONNECTED, callback.modemState);
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        // Respond to the above disable request. Telephony should ignore the event.
        logd("testRequestSatelliteEnabled_timeout: Responding the disabling request...");
        callback.clearModemStates();
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        false, MockSatelliteService.NOT_UPDATED_SATELLITE_MODEM_STATE));
        assertFalse(callback.waitUntilResult(1));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        // Restore the original states
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setShouldRespondTelephony(true);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteEnabled_EnableDisable_NoResponseForEnable() {
        /*
         * Test scenario:
         * 1) Enable request
         * 2) Disable request
         * 3) Response from modem for the disable request. Note that there is no response for the
         *    enable request from modem
         * 4) Satellite should move to OFF state and the enable request should be aborted
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd("testRequestSatelliteEnabled_EnableDisable_NoResponseForEnable: starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            logd(
                    "testRequestSatelliteEnabled_EnableDisable_NoResponseForEnable: disabling "
                            + "satellite... (1)");
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to enabling state
        logd(
                "testRequestSatelliteEnabled_EnableDisable_NoResponseForEnable: enabling "
                        + "satellite... (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> enableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertFalse(isSatelliteEnabled());

        // Restore the original states
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));

        // Successfully disable satellite while enabling is in progress. No response for enable
        // request from modem
        logd(
                "testRequestSatelliteEnabled_EnableDisable_NoResponseForEnable: disabling "
                        + "satellite... (3)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        requestSatelliteEnabled(false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(1));
        assertFalse(isSatelliteEnabled());
        // The enable request right before the disable request should have been aborted
        assertResult(enableResult, SATELLITE_RESULT_REQUEST_ABORTED);

        // Restore the original states
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setShouldRespondTelephony(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();
        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteEnabled_EnableDisable_SuccessfulResponseForEnable() {
        /*
         * Test scenario:
         * 1) Enable request
         * 2) Disable request
         * 3) Successful response from modem for the enable request
         * 4) Successful response from modem for the disable request
         * 5) Satellite should move to OFF state
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd("testRequestSatelliteEnabled_EnableDisable_SuccessfulResponseForEnable: starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            logd(
                    "testRequestSatelliteEnabled_EnableDisable_SuccessfulResponseForEnable:"
                            + " disabling satellite... (1)");
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to enabling state
        logd(
                "testRequestSatelliteEnabled_EnableDisable_SuccessfulResponseForEnable: enabling"
                        + " satellite... (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> enableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, false, false);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertFalse(isSatelliteEnabled());
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));

        // Disable satellite while enabling is in progress
        logd(
                "testRequestSatelliteEnabled_EnableDisable_SuccessfulResponseForEnable: disabling"
                        + " satellite... (3)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> disableResult =
                requestSatelliteEnabledWithoutWaitingForResult(false, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));

        // Send a successful response for the enable request
        logd(
                "testRequestSatelliteEnabled_EnableDisable_SuccessfulResponseForEnable: responding"
                        + " to the enable request... (4)");
        callback.clearModemStates();
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        true, SatelliteModemState.SATELLITE_MODEM_STATE_OUT_OF_SERVICE));
        assertResult(enableResult, SATELLITE_RESULT_SUCCESS);

        // Send a successful response for the disable request
        logd(
                "testRequestSatelliteEnabled_EnableDisable_SuccessfulResponseForEnable: responding"
                        + " to the disable request... (5)");
        callback.clearModemStates();
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        false, SatelliteModemState.SATELLITE_MODEM_STATE_OFF));
        assertResult(disableResult, SATELLITE_RESULT_SUCCESS);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(0));
        assertFalse(isSatelliteEnabled());

        // Restore the original states
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();
        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteEnabled_EnableDisable_LateResponseForEnable() {
        /*
         * Test scenario:
         * 1) Enable request
         * 2) Disable request
         * 3) Successful response from modem for the disable request
         * 4) Satellite should move to OFF state and the enable request should be aborted
         * 5) Successful response from modem for the enable request
         * 6) Framework should ignore the response from modem for the enable request and stay at
         *    OFF state
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd("testRequestSatelliteEnabled_EnableDisable_LateResponseForEnable: starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            logd(
                    "testRequestSatelliteEnabled_EnableDisable_LateResponseForEnable: disabling"
                            + " satellite... (1)");
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to enabling state
        logd(
                "testRequestSatelliteEnabled_EnableDisable_LateResponseForEnable: enabling"
                        + " satellite... (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> enableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, false, false);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertFalse(isSatelliteEnabled());
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));

        // Disable satellite while enabling is in progress
        logd(
                "testRequestSatelliteEnabled_EnableDisable_LateResponseForEnable: disabling"
                        + " satellite... (3)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> disableResult =
                requestSatelliteEnabledWithoutWaitingForResult(false, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));

        // Send a successful response for the disable request
        logd(
                "testRequestSatelliteEnabled_EnableDisable_LateResponseForEnable: responding to"
                        + " the disable request... (4)");
        callback.clearModemStates();
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        false, SatelliteModemState.SATELLITE_MODEM_STATE_OFF));
        assertResult(disableResult, SATELLITE_RESULT_SUCCESS);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(0));
        assertFalse(isSatelliteEnabled());
        // The enable request right before the disable request should have been aborted
        assertResult(enableResult, SATELLITE_RESULT_REQUEST_ABORTED);

        // Send a successful response for the enable request
        logd(
                "testRequestSatelliteEnabled_EnableDisable_LateResponseForEnable: responding to"
                        + " the enable request... (5)");
        callback.clearModemStates();
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        true, MockSatelliteService.NOT_UPDATED_SATELLITE_MODEM_STATE));
        assertFalse(isSatelliteEnabled());

        // Restore the original states
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();
        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteEnabled_EnableDisable_FailureResponseForEnable() {
        /*
         * Test scenario:
         * 1) Enable request
         * 2) Satellite should move to ENABLING state
         * 3) Disable request
         * 4) Satellite should move to DISABLING state
         * 5) Failure response from modem for the enable request
         * 6) Response from modem for the disable request
         * 7) Satellite should move to OFF state
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd("testRequestSatelliteEnabled_EnableDisable_FailureResponseForEnable: starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            logd(
                    "testRequestSatelliteEnabled_EnableDisable_FailureResponseForEnable: disabling"
                            + " satellite... (1)");
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to enabling state
        logd(
                "testRequestSatelliteEnabled_EnableDisable_FailureResponseForEnable: enabling"
                        + " satellite... (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> enableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertFalse(isSatelliteEnabled());

        // Disable satellite while enabling is in progress
        logd(
                "testRequestSatelliteEnabled_EnableDisable_FailureResponseForEnable: disabling"
                        + " satellite... (3)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> disableResult =
                requestSatelliteEnabledWithoutWaitingForResult(false, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));

        // Send a failure response for the enable request
        logd(
                "testRequestSatelliteEnabled_EnableDisable_FailureResponseForEnable: responding to"
                        + " the enable request... (4)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_REQUEST_ABORTED);
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        true, MockSatelliteService.NOT_UPDATED_SATELLITE_MODEM_STATE));
        assertResult(enableResult, SATELLITE_RESULT_REQUEST_ABORTED);

        // Send a successful response for the disable request
        logd(
                "testRequestSatelliteEnabled_EnableDisable_FailureResponseForEnable: responding to"
                        + " the disable request... (5)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_SUCCESS);
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        false, SatelliteModemState.SATELLITE_MODEM_STATE_OFF));
        assertResult(disableResult, SATELLITE_RESULT_SUCCESS);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(0));
        assertFalse(isSatelliteEnabled());

        // Restore the original states
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteLocationSettingsEnabledDisabled() {
        logd("testSatelliteLocationSettingsEnabledDisabled");
        if (!shouldTestSatelliteWithMockService()) {
            return;
        }
        assumeTrue(
                "MockSatelliteServiceManager is null but expected not null",
                sMockSatelliteServiceManager != null);
        grantSatellitePermission();
        logd(
                "testSatelliteLocationSettingsEnabledDisabled: "
                        + "resetSatelliteAccessControlOverlayConfigs");
        assumeSatelliteConfigFilesExistAndFailIfMisconfigured();
        resetSatelliteAccessControlOverlayConfigs();

        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_LAST_EMERGENCY_CALL_TIME, 0));
        grantSatellitePermission();

        SatelliteCommunicationAccessStateCallbackTest allowStateCallback =
                new SatelliteCommunicationAccessStateCallbackTest();
        long registerResultAllowState =
                sSatelliteManager.registerForCommunicationAccessStateChanged(
                        getContext().getMainExecutor(), allowStateCallback);

        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResultAllowState);
        assertTrue(
                "Timed out waiting for satellite access configuration changed event",
                allowStateCallback.waitUntilSatelliteAccessConfigurationChangedEvent(1, TIMEOUT));
        allowStateCallback.waitUntilResult(1);
        SatelliteAccessConfiguration notifiedSatelliteAccessConfiguration =
                allowStateCallback.getSatelliteAccessConfiguration();
        assertNull(notifiedSatelliteAccessConfiguration);

        String countryCodeUs = "US";
        double latUs = 30.2279, lngUs = -97.7054;
        String countryCodeKr = "KR";
        double latKr = 37.5665, lngKr = 126.9780;

        logd(
                "testSatelliteLocationSettingsEnabledDisabled: verify when KR, location is not"
                        + " allowed and access-config-data is not null");
        verifySatelliteNotAllowedAndNotEnabledForLocation(latKr, lngKr, countryCodeKr);
        verifySatelliteAccessConfigurationExistence(false);

        logd(
                "testSatelliteLocationSettingsEnabledDisabled: "
                        + "verify when US, location is allowed and access-config-data is not null");
        verifySatelliteAllowedAndEnabledForLocation(latUs, lngUs, countryCodeUs);
        verifySatelliteAccessConfigurationExistence(true);

        logd("testSatelliteLocationSettingsEnabledDisabled: enable cache");
        assertTrue(
                "Failed to set satellite communication allowed for current location cache",
                sMockSatelliteServiceManager
                        .setIsSatelliteCommunicationAllowedForCurrentLocationCache("enable"));

        logd("testSatelliteLocationSettingsEnabledDisabled : repeat disable/enable 3 times");
        for (int i = 0; i < 3; i++) {
            logd(
                    "testSatelliteLocationSettingsEnabledDisabled: "
                            + "["
                            + (i + 1)
                            + "] time try: "
                            + "verify when the location-settings disabled,"
                            + "location query error, access-config-data is null");
            LocationSettingBroadcastReceiver locationSettingReceiver =
                    registerLocationSettingReceiver(getContext());
            sLocationManager.setLocationEnabledForUser(false, Process.myUserHandle());
            verifyLocationDisabledEventReceived(locationSettingReceiver, TIMEOUT);
            verifySatelliteNotAllowedErrorReason(SATELLITE_RESULT_LOCATION_DISABLED);
            verifySatelliteAccessConfigurationExistence(false);

            logd(
                    "testSatelliteLocationSettingsEnabledDisabled: "
                            + "["
                            + (i + 1)
                            + "] time try: "
                            + "verify when the location-settings enabled, "
                            + "location is allowed and access-config-data is not null");
            sLocationManager.setLocationEnabledForUser(true, Process.myUserHandle());
            verifyLocationEnabledEventReceived(locationSettingReceiver, TIMEOUT);
            verifySatelliteAllowedAndEnabledForLocation(latUs, lngUs, countryCodeUs);
            verifySatelliteAccessConfigurationExistence(true);
        }

        logd("testSatelliteLocationSettingsEnabledDisabled: disable cache");
        assertTrue(
                "Failed to set satellite communication allowed for current location cache",
                sMockSatelliteServiceManager
                        .setIsSatelliteCommunicationAllowedForCurrentLocationCache("disable"));
    }

    @Test
    public void testRequestSatelliteEnabled_OffToDemoToP2p_FailureResponse() {
        /*
         * Test scenario:
         * 1) Enable request with demo mode
         * 2) Satellite should move to ENABLING state
         * 3) Enable request with P2P mode
         * 4) Failure response from modem for the first enable request
         * 5) Satellite should move to OFF state and the second enable request should be aborted
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd("testRequestSatelliteEnabled_OffToDemoToP2p_FailureResponse: starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            logd(
                    "testRequestSatelliteEnabled_OffToDemoToP2p_FailureResponse: disabling"
                            + " satellite... (1)");
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to enabling state
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2p_FailureResponse: enabling"
                        + " satellite with demo mode... (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> firstEnableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, true, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertFalse(isSatelliteEnabled());

        // Change to real mode while enabling demo mode is in progress
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2p_FailureResponse: updating to real mode"
                        + " ... (3)");
        callback.clearModemStates();
        LinkedBlockingQueue<Integer> secondEnableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, false, false);
        // Wait for some time to make sure SatelliteController receive the second request
        waitFor(500);

        // Send a failure response for the first enable request
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2p_FailureResponse: responding to"
                        + " the first enable request... (4)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_MODEM_ERROR);
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        true, MockSatelliteService.NOT_UPDATED_SATELLITE_MODEM_STATE));
        assertResult(firstEnableResult, SATELLITE_RESULT_MODEM_ERROR);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(0));
        assertResult(secondEnableResult, SATELLITE_RESULT_REQUEST_ABORTED);
        assertFalse(isSatelliteEnabled());

        // Restore the original states
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_SUCCESS);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();
        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteEnabled_OffToDemoToP2pToOff_SuccessfulResponseForEnable() {
        /*
         * Test scenario:
         * 1) Enable request with demo mode
         * 2) Satellite should move to ENABLING state
         * 3) Enable request with P2P mode
         * 4) Disable request
         * 5) Satellite should move to DISABLING state
         * 6) Successful response from modem for the first enable request
         * 7) The second enable request is aborted
         * 8) Successful response from modem for the disable request
         * 9) Satellite should move to OFF state
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_SuccessfulResponseForEnable: "
                        + "starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            logd(
                    "testRequestSatelliteEnabled_OffToDemoToP2pToOff_SuccessfulResponseForEnable: "
                            + "disabling satellite... (1)");
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to enabling state
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_SuccessfulResponseForEnable:"
                        + " enabling satellite with demo mode... (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> firstEnableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, true, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertFalse(isSatelliteEnabled());

        // Change to real mode while enabling demo mode is in progress
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_SuccessfulResponseForEnable: "
                        + "updating to real mode ... (3)");
        callback.clearModemStates();
        LinkedBlockingQueue<Integer> secondEnableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, false, false);
        // Wait for some time to make sure SatelliteController receive the second request
        waitFor(500);

        // Disable satellite while enabling and enable attributes updating are in progress
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_SuccessfulResponseForEnable: "
                        + "disabling satellite... (4)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> disableResult =
                requestSatelliteEnabledWithoutWaitingForResult(false, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));

        // Send a successful response for the first enable request
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_SuccessfulResponseForEnable: "
                        + "responding to the first enable request... (5)");
        callback.clearModemStates();
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        true, SatelliteModemState.SATELLITE_MODEM_STATE_OUT_OF_SERVICE));
        assertResult(firstEnableResult, SATELLITE_RESULT_SUCCESS);
        verifyDemoMode(true);
        assertResult(secondEnableResult, SATELLITE_RESULT_REQUEST_ABORTED);

        // Send a successful response for the disable request
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_SuccessfulResponseForEnable: "
                        + "responding to the disable request... (6)");
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        false, SatelliteModemState.SATELLITE_MODEM_STATE_OFF));
        assertResult(disableResult, SATELLITE_RESULT_SUCCESS);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(0));
        assertFalse(isSatelliteEnabled());

        // Restore the original states
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();
        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteEnabled_OffToDemoToP2pToOff_NoResponseForEnable() {
        /*
         * Test scenario:
         * 1) Enable request with demo mode
         * 2) Enable request with P2P mode
         * 3) Disable request
         * 4) Successful response from modem for the disable request
         * 5) Satellite should move to OFF state and the two enable requests are aborted
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_NoResponseForEnable: "
                        + "starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            logd(
                    "testRequestSatelliteEnabled_OffToDemoToP2pToOff_NoResponseForEnable: "
                            + "disabling satellite... (1)");
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to enabling state
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_NoResponseForEnable: enabling"
                        + " satellite with demo mode... (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> firstEnableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, true, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertFalse(isSatelliteEnabled());

        // Change to real mode while enabling demo mode is in progress
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_NoResponseForEnable: "
                        + "updating to real mode ... (3)");
        callback.clearModemStates();
        LinkedBlockingQueue<Integer> secondEnableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, false, false);
        // Wait for some time to make sure SatelliteController receive the second request
        waitFor(500);

        // Disable satellite while enabling and enable attributes updating are in progress
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_NoResponseForEnable: disabling"
                        + " satellite... (4)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> disableResult =
                requestSatelliteEnabledWithoutWaitingForResult(false, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));

        // Send a successful response for the disable request
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_NoResponseForEnable: "
                        + "responding to the disable request... (5)");
        callback.clearModemStates();
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        false, SatelliteModemState.SATELLITE_MODEM_STATE_OFF));
        assertResult(disableResult, SATELLITE_RESULT_SUCCESS);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(0));
        assertFalse(isSatelliteEnabled());
        assertResult(firstEnableResult, SATELLITE_RESULT_REQUEST_ABORTED);
        assertResult(secondEnableResult, SATELLITE_RESULT_REQUEST_ABORTED);

        // Restore the original states
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();
        revokeSatellitePermission();
    }

    @Test
    public void
            testRequestSatelliteEnabled_OffToDemoToP2pToOff_ModemOff_FailureResponseForDisable() {
        /*
         * Test scenario:
         * 1) Enable request with demo mode
         * 2) Satellite should move to ENABLING state
         * 3) Enable request with P2P mode
         * 4) Disable request
         * 5) Satellite should move to DISABLING state
         * 6) Modem report OFF state
         * 7) Failure response from modem for the disable request
         * 8) Satellite should move to OFF state and the enable requests are aborted
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_ModemOff_FailureResponseForDisable"
                        + ": starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        if (isSatelliteEnabled()) {
            logd(
                    "testRequestSatelliteEnabled_OffToDemoToP2pToOff_ModemOff_"
                            + "FailureResponseForDisable: disabling satellite... (1)");
            requestSatelliteEnabled(false);
            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
            assertFalse(isSatelliteEnabled());
            callback.clearModemStates();
        }

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to enabling state
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_ModemOff_FailureResponseForDisable"
                        + ": enabling satellite with demo mode... (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> firstEnableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, true, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        assertFalse(isSatelliteEnabled());

        // Change to real mode while enabling demo mode is in progress
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_ModemOff_FailureResponseForDisable"
                        + ": updating to real mode ... (3)");
        callback.clearModemStates();
        LinkedBlockingQueue<Integer> secondEnableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, false, false);
        // Wait for some time to make sure SatelliteController receive the second request
        waitFor(500);

        // Disable satellite while enabling and enable attributes updating are in progress
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_ModemOff_FailureResponseForDisable"
                        + ": disabling satellite... (4)");
        callback.clearModemStates();
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        LinkedBlockingQueue<Integer> disableResult =
                requestSatelliteEnabledWithoutWaitingForResult(false, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));

        // Send a failure response for the disable request
        logd(
                "testRequestSatelliteEnabled_OffToDemoToP2pToOff_ModemOff_FailureResponseForDisable"
                        + ": responding to the disable request... (5)");
        callback.clearModemStates();
        // Send the OFF state before sending the failure response for the disable request
        sMockSatelliteServiceManager.sendOnSatelliteModemStateChanged(
                SatelliteModemState.SATELLITE_MODEM_STATE_OFF);
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_NO_RESOURCES);
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        false, MockSatelliteService.NOT_UPDATED_SATELLITE_MODEM_STATE));
        assertResult(disableResult, SATELLITE_RESULT_NO_RESOURCES);
        assertResult(firstEnableResult, SATELLITE_RESULT_REQUEST_ABORTED);
        assertResult(secondEnableResult, SATELLITE_RESULT_REQUEST_ABORTED);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        // Satellite modem state should be reverted back to ENABLING state due to the failure of
        // the disable request.
        assertEquals(
                SatelliteManager.SATELLITE_MODEM_STATE_ENABLING_SATELLITE,
                callback.getModemState(0));
        // Satellite modem state should be changed to OFF state due to the OFF state report from
        // modem.
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.getModemState(1));
        assertFalse(isSatelliteEnabled());

        // Restore the original states
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();
        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteEnabled_DisableEnable() {
        /*
         * Test scenario:
         * 1) Send disable request
         * 2) Send enable request
         * 3) The enable request is rejected
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd("testRequestSatelliteEnabled_DisableEnable: starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to disabling state
        logd("testRequestSatelliteEnabled_DisableEnable: disabling satellite (1)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        callback.clearModemStates();
        LinkedBlockingQueue<Integer> disableResult =
                requestSatelliteEnabledWithoutWaitingForResult(false, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        // Send an enable request
        logd("testRequestSatelliteEnabled_DisableEnable: enabling satellite (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        callback.clearModemStates();
        LinkedBlockingQueue<Integer> enableResult =
                requestSatelliteEnabledWithoutWaitingForResult(true, false, false);
        assertResult(enableResult, SATELLITE_RESULT_DISABLE_IN_PROGRESS);

        // Send a successful response for the disable request
        logd("testRequestSatelliteEnabled_DisableEnable: responding to the disable request (3)");
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        false, SatelliteModemState.SATELLITE_MODEM_STATE_OFF));
        assertResult(disableResult, SATELLITE_RESULT_SUCCESS);
        assertFalse(isSatelliteEnabled());

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();

        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteEnabled_DisableDisable() {
        /*
         * Test scenario:
         * 1) Send disable request
         * 2) Send another disable request
         * 3) The second disable request is rejected
         */
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());

        logd("testRequestSatelliteEnabled_DisableDisable: starting...");
        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(false);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE,
                        WAIT_FOREVER_TIMEOUT_MILLIS));

        // Move to disabling state
        logd("testRequestSatelliteEnabled_DisableDisable: disabling satellite (1)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        callback.clearModemStates();
        LinkedBlockingQueue<Integer> disableResult =
                requestSatelliteEnabledWithoutWaitingForResult(false, false, false);
        assertTrue(
                "Timed out waiting for request satellite enabled event",
                sMockSatelliteServiceManager.waitForEventOnRequestSatelliteEnabled(1));
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DISABLING_SATELLITE,
                callback.getModemState(0));
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        // Send another disable request
        logd("testRequestSatelliteEnabled_DisableDisable: disabling satellite (2)");
        sMockSatelliteServiceManager.clearRequestSatelliteEnabledPermits();
        callback.clearModemStates();
        LinkedBlockingQueue<Integer> enableResult =
                requestSatelliteEnabledWithoutWaitingForResult(false, false, false);
        assertResult(enableResult, SATELLITE_RESULT_REQUEST_IN_PROGRESS);

        // Send a successful response for the disable request
        logd("testRequestSatelliteEnabled_DisableDisable: responding to the disable request (3)");
        assertTrue(
                "Failed to respond to request satellite enabled",
                sMockSatelliteServiceManager.respondToRequestSatelliteEnabled(
                        false, SatelliteModemState.SATELLITE_MODEM_STATE_OFF));
        assertResult(disableResult, SATELLITE_RESULT_SUCCESS);
        assertFalse(isSatelliteEnabled());

        sMockSatelliteServiceManager.setShouldRespondEnableRequest(true);
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true, TIMEOUT_TYPE_WAIT_FOR_SATELLITE_ENABLING_RESPONSE, 0));
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.clearSatelliteEnableRequestQueues();

        revokeSatellitePermission();
    }


    @Test
    public void testRegisterForSupportedStateChanged() {
        logd("testRegisterForSupportedStateChanged: start");
        grantSatellitePermission();

        /* Backup satellite supported state */
        final Pair<Boolean, Integer> originalSupportState = requestIsSatelliteSupported();

        SatelliteSupportedStateCallbackTest satelliteSupportedStateCallbackTest =
                new SatelliteSupportedStateCallbackTest();

        /* Register callback for satellite supported state changed event */
        @SatelliteManager.SatelliteResult int registerError =
                sSatelliteManager.registerForSupportedStateChanged(
                        getContext().getMainExecutor(), satelliteSupportedStateCallbackTest);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerError);
        assertTrue(
                "Timed out waiting for the satellite supported state callback result",
                satelliteSupportedStateCallbackTest.waitUntilResult(1));

        /* Verify redundant report is ignored */
        sendOnSatelliteSupportedStateChanged(true);
        assertFalse(satelliteSupportedStateCallbackTest.waitUntilResult(1));

        /* Satellite is unsupported */
        sendOnSatelliteSupportedStateChanged(false);
        assertTrue(
                "Timed out waiting for the satellite supported state callback result",
                satelliteSupportedStateCallbackTest.waitUntilResult(1));
        assertFalse(satelliteSupportedStateCallbackTest.isSupported);

        /* Verify satellite is disabled */
        Pair<Boolean, Integer> pairResult = requestIsSatelliteSupported();
        assertFalse(pairResult.first);
        assertNull(pairResult.second);

        /* Verify redundant report is ignored */
        sendOnSatelliteSupportedStateChanged(false);
        assertFalse(satelliteSupportedStateCallbackTest.waitUntilResult(1));

        /* Verify whether satellite support changed event has received */
        sendOnSatelliteSupportedStateChanged(true);
        assertTrue(
                "Timed out waiting for the satellite supported state callback result",
                satelliteSupportedStateCallbackTest.waitUntilResult(1));
        assertTrue(
                "The callback reported satellite as not supported, expected it to be supported",
                satelliteSupportedStateCallbackTest.isSupported);

        /* Verify whether notified and requested capabilities are equal */
        pairResult = requestIsSatelliteSupported();
        assertTrue("Expected the result pair to indicate success, but it failed", pairResult.first);
        assertNull(pairResult.second);

        /* Verify redundant report is ignored */
        sendOnSatelliteSupportedStateChanged(true);
        assertFalse(satelliteSupportedStateCallbackTest.waitUntilResult(1));

        /* Restore initial satellite support state */
        sendOnSatelliteSupportedStateChanged(originalSupportState.first);
        satelliteSupportedStateCallbackTest.clearSupportedStates();

        sSatelliteManager.unregisterForSupportedStateChanged(satelliteSupportedStateCallbackTest);
        revokeSatellitePermission();
    }

    @Test
    public void testRequestSessionStats() {
        logd("testRequestSessionStats: start");
        grantSatellitePermission();
        assertTrue("Satellite should be provisioned", isSatelliteProvisioned());
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        SatelliteModemStateCallbackTest stateCallback = new SatelliteModemStateCallbackTest();
        sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), stateCallback);
        assertTrue(stateCallback.waitUntilResult(1));

        try {
            SatelliteSessionStats sessionStats = new SatelliteSessionStats.Builder()
                    .setCountOfSuccessfulUserMessages(0)
                    .setCountOfUnsuccessfulUserMessages(0)
                    .setCountOfTimedOutUserMessagesWaitingForConnection(0)
                    .setCountOfTimedOutUserMessagesWaitingForAck(0)
                    .setCountOfUserMessagesInQueueToBeSent(0)
                    .build();
            Pair<SatelliteSessionStats, Integer> result = requestSessionStats();
            assertEquals(sessionStats, result.first);

            sessionStats = new SatelliteSessionStats.Builder()
                    .setCountOfSuccessfulUserMessages(5)
                    .setCountOfUnsuccessfulUserMessages(2)
                    .setCountOfTimedOutUserMessagesWaitingForConnection(0)
                    .setCountOfTimedOutUserMessagesWaitingForAck(0)
                    .setCountOfUserMessagesInQueueToBeSent(4)
                    .build();

            for (int i = 0; i < 5; i++) {
                sendSatelliteDatagramSuccess(true, true);
            }

            LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
            String mText = "This is a test datagram message from user";
            SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());

            for (int i = 0; i < 2; i++) {
                stateCallback.clearModemStates();
                sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_ERROR);
                sSatelliteManager.sendDatagram(
                        DATAGRAM_TYPE_SOS_MESSAGE,
                        datagram,
                        true,
                        getContext().getMainExecutor(),
                        resultListener::offer);
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1);

                Integer errorCode;
                try {
                    errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
                } catch (InterruptedException ex) {
                    fail("testSendSatelliteDatagram_failure: Got InterruptedException in waiting"
                            + " for the sendSatelliteDatagram result code");
                    return;
                }
                assertNotNull(errorCode);
                assertThat(errorCode).isEqualTo(SATELLITE_RESULT_ERROR);
            }

            // Wait to process datagrams so that datagrams are added to pending list.
            sMockSatelliteServiceManager.setWaitToSend(true);
            for (int i = 0; i < 4; i++) {
                // Send 4 user messages
                sSatelliteManager.sendDatagram(
                        DATAGRAM_TYPE_SOS_MESSAGE,
                        datagram,
                        true,
                        getContext().getMainExecutor(),
                        resultListener::offer);
            }

            // Send 1 keep alive message
            // This should be ignored and not be included in pending datagrams count
            sSatelliteManager.sendDatagram(SatelliteManager.DATAGRAM_TYPE_KEEP_ALIVE,
                    datagram, true, getContext().getMainExecutor(),
                    resultListener::offer);
            sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(5);

            result = requestSessionStats();
            assertEquals(sessionStats, result.first);

            sMockSatelliteServiceManager.setWaitToSend(false);
        } finally {
            revokeSatellitePermission();
        }
    }

    @Test
    public void testRequestSatelliteSubscriberProvisionStatus() {
        logd("testRequestSatelliteSubscriberProvisionStatus:");
        grantSatellitePermission();
        try {
            Pair<List<SatelliteSubscriberProvisionStatus>, Integer> pairResult =
                    requestSatelliteSubscriberProvisionStatus();
            if (pairResult == null) {
                fail("requestSatelliteSubscriberProvisionStatus "
                        + "List<SatelliteSubscriberProvisionStatus> null");
            }
            for (SatelliteSubscriberProvisionStatus status : pairResult.first) {
                SatelliteSubscriberInfo info = status.getSatelliteSubscriberInfo();
                // Check SubscriberIdType is the
                // SatelliteSubscriberInfo.SUBSCRIBER_ID_TYPE_ICCID
                if (info.getSubscriptionId() == sNtnOnlySubId) {
                    assertEquals(
                            SatelliteSubscriberInfo.SUBSCRIBER_ID_TYPE_ICCID,
                            info.getSubscriberIdType());
                }
            }
        } finally {
            revokeSatellitePermission();
        }
    }

    @Test
    public void testSatelliteSubscriptionProvisionStateChanged() {
        logd("testSatelliteSubscriptionProvisionStateChanged:");
        assumeTrue(
                "NTN only SubId is INVALID_SUBSCRIPTION_ID",
                sNtnOnlySubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID);

        SatelliteSubscriptionProvisionStateChangedTest callback =
                registerSubscriberIdProvisionCallback();
        assertTrue(
                "Failed to provision satellite service for the subscriber ID",
                provisionSatelliteForSubscriberId(callback));

        afterSubscriberIdTest(callback);
    }

    private static SatelliteSubscriptionProvisionStateChangedTest registerSubscriberIdProvisionCallback() {
        logd("getSubscriberIdProvisionCallback");
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        false,
                        TIMEOUT_TYPE_EVALUATE_ESOS_PROFILES_PRIORITIZATION_DURATION_MILLIS,
                        5));
        /* Test when this carrier is supported ESOS in the carrier config */
        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_SATELLITE_ESOS_SUPPORTED_BOOL, true);
        overrideCarrierConfig(sNtnOnlySubId, bundle);

        grantSatellitePermission();
        SatelliteSubscriptionProvisionStateChangedTest callback =
                new SatelliteSubscriptionProvisionStateChangedTest();
        long registerError = sSatelliteManager.registerForProvisionStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerError);

        return callback;
    }

    private static void afterSubscriberIdTest(
            SatelliteSubscriptionProvisionStateChangedTest callback) {
        if (callback != null) {
            sSatelliteManager.unregisterForProvisionStateChanged(callback);
        }
        assertTrue(
                "Failed to set satellite controller timeout duration",
                sMockSatelliteServiceManager.setSatelliteControllerTimeoutDuration(
                        true,
                        TIMEOUT_TYPE_EVALUATE_ESOS_PROFILES_PRIORITIZATION_DURATION_MILLIS,
                        0));
        revokeSatellitePermission();
    }

    @Nullable
    private static String getSatelliteS2CellFileFromOverlayConfig(@NonNull Context context) {
        String s2CellFile = null;
        final int resId =
                context.getResources()
                        .getIdentifier(
                                "config_oem_enabled_satellite_s2cell_file", "string", "android");
        if (resId != 0) {
            try {
                s2CellFile = context.getResources().getString(resId);
            } catch (Resources.NotFoundException ex) {
                loge("getSatelliteS2CellFileFromOverlayConfig: got ex=" + ex);
            }
        } else {
            loge(
                    "getSatelliteS2CellFileFromOverlayConfig: Resource ID not found for "
                            + "config_oem_enabled_satellite_s2cell_file");
        }
        return s2CellFile;
    }

    @Nullable
    private static String getSatelliteAccessConfigFromOverlayConfig(@NonNull Context context) {
        String satAccessConfigFile = null;
        final int resId =
                context.getResources()
                        .getIdentifier("satellite_access_config_file", "string", "android");
        if (resId != 0) {
            try {
                satAccessConfigFile = context.getResources().getString(resId);
            } catch (Resources.NotFoundException ex) {
                loge("getSatelliteAccessConfigFromOverlayConfig: got ex=" + ex);
            }
        } else {
            loge(
                    "getSatelliteAccessConfigFromOverlayConfig: Resource ID not found for "
                            + "satellite_access_config_file");
        }
        return satAccessConfigFile;
    }

    /**
     * Verifies the state of the geofence data and access config file and controls the test flow
     * accordingly.
     * - Skip the test if the geofence or access config file paths are not configured.
     * - Fail the test if paths are configured but the file does not exist.
     * - Continue the test if paths are configured and files exist.
     */
    private static void assumeSatelliteConfigFilesExistAndFailIfMisconfigured() {
        String geofenceFilePath = getSatelliteS2CellFileFromOverlayConfig(getContext());
        if (TextUtils.isEmpty(geofenceFilePath)) {
            assumeTrue("Skipping test: Geofence file path is not configured.", false);
        } else {
            logd(
                    "assumeSatelliteConfigFilesExistAndFailIfMisconfigured: "
                            + "the geofence file path="
                            + geofenceFilePath);
            File sats2File = new File(geofenceFilePath);
            assertTrue(
                    "The geofence file path is defined ('"
                            + geofenceFilePath
                            + "') but the file does not exist.",
                    sats2File.exists());
        }

        String accessConfigFilePath = getSatelliteAccessConfigFromOverlayConfig(getContext());
        if (TextUtils.isEmpty(accessConfigFilePath)) {
            assumeTrue("Skipping test: Access config file path is not configured.", false);
        } else {
            logd(
                    "assumeSatelliteConfigFilesExistAndFailIfMisconfigured: "
                            + "the access config file path="
                            + accessConfigFilePath);
            File accessConfigFile = new File(accessConfigFilePath);
            assertTrue(
                    "The access config file path is defined ('"
                            + accessConfigFile
                            + "') but the file does not exist.",
                    accessConfigFile.exists());
        }
    }

    private void deprovisionSatelliteForSubscriberId(
            SatelliteSubscriptionProvisionStateChangedTest callback) {
        List<SatelliteSubscriberInfo> requestDeprovisionSubscriberId =
                getSatelliteSubscriberInfoList(true);
        if (requestDeprovisionSubscriberId.size() == 0) {
            logd("already deprovision this subscriberId");
            return;
        }
        callback.clearProvisionedStates();
        Pair<Boolean, Integer> pairResult = deprovisionSatellite(requestDeprovisionSubscriberId);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertTrue("Expected the result pair to indicate success, but it failed", pairResult.first);
        assertFalse(callback.getResultList().get(0).isProvisioned());

        // Request deprovisioning with the same SatelliteSubscriberInfo that was previously
        // requested, and verify that onSatelliteSubscriptionProvisionStateChanged is not called.
        pairResult = deprovisionSatellite(requestDeprovisionSubscriberId);
        assertFalse(callback.waitUntilResult(1));
        assertTrue("Expected the result pair to indicate success, but it failed", pairResult.first);
        callback.clearProvisionedStates();
    }

    private boolean provisionSatelliteForSubscriberId(
            SatelliteSubscriptionProvisionStateChangedTest callback) {
        Pair<List<SatelliteSubscriberProvisionStatus>, Integer> pairResult =
                requestSatelliteSubscriberProvisionStatus();
        if (pairResult == null) {
            fail("requestSatelliteSubscriberProvisionStatus "
                    + "List<SatelliteSubscriberProvisionStatus> null");
            return false;
        }
        if (pairResult.first.size() > 0) {
            // Get the not provisioned subscriberId List.
            List<SatelliteSubscriberInfo> notProvisionedSubscriberList =
                    getSatelliteSubscriberInfoList(false);
            // If all subscriberIds already provisioned then trigger deprovision.
            if (notProvisionedSubscriberList.size() == 0) {
                deprovisionSatelliteForSubscriberId(callback);
            }

            // Get the not provisioned subscriberId List again.
            notProvisionedSubscriberList = getSatelliteSubscriberInfoList(false);
            // Request provisioning with SatelliteSubscriberInfo that has not been provisioned
            // before, and verify that onSatelliteSubscriptionProvisionStateChanged is called.
            if (notProvisionedSubscriberList.size() > 0) {
                Pair<Boolean, Integer> pairResultForProvisionSatellite = provisionSatellite(
                        notProvisionedSubscriberList);
                assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
                assertTrue(
                        "The API request to provision the satellite failed",
                        pairResultForProvisionSatellite.first);
                assertTrue(
                        "Expected the callback to report the satellite as provisioned, but it"
                                + " reported unprovisioned (false)",
                        callback.getResultList().get(0).isProvisioned());

                // Request provisioning with the same SatelliteSubscriberInfo that was previously
                // requested, and verify that onSatelliteSubscriptionProvisionStateChanged is not
                // called.
                pairResultForProvisionSatellite = provisionSatellite(
                        notProvisionedSubscriberList);
                assertFalse(callback.waitUntilResult(1));
                assertTrue(
                        "The API request to provision the satellite failed",
                        pairResultForProvisionSatellite.first);
            } else {
                logd("provisionSatelliteForSubscriberId: no provisioning list");
                return false;
            }
        }

        logd("provisionSatelliteForSubscriberId true");
        return true;
    }

    @Test
    public void testDeprovisionSatellite() {
        logd("testDeprovisionSatellite:");
        assumeTrue(
                "NTN only SubId is INVALID_SUBSCRIPTION_ID",
                sNtnOnlySubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID);

        SatelliteSubscriptionProvisionStateChangedTest callback =
                registerSubscriberIdProvisionCallback();
        assertTrue(
                "Failed to provision satellite service for the subscriber ID",
                provisionSatelliteForSubscriberId(callback));
        deprovisionSatelliteForSubscriberId(callback);

        afterSubscriberIdTest(callback);
    }

    /**
     * Tests the {@link SatelliteManager#getSatelliteDataSupportMode} by setting different data mode
     * values through CarrierConfig. TODO: Perform satellite config OTA with different
     * maxAllowedDataMode values and assert outcome of getSatelliteDataSupportMode
     */
    @Ignore("b/420927880 - This test is failing with CF devices. Need to fix and re-enable it.")
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_25Q4_APIS)
    public void testGetSatelliteDataSupportMode() {
        logd("testGetSatelliteDataSupportMode");

        if (!shouldTestSatellite()) return;
        grantSatellitePermission();

        logd("sub_id:" + sNtnOnlySubId);
        if (sNtnOnlySubId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            return;
        }

        int maxAllowedDataMode =
                getContext()
                        .getResources()
                        .getInteger(
                                getContext()
                                        .getResources()
                                        .getIdentifier(
                                                "max_allowed_data_mode", "integer", "android"));

        // Update available services with data for the carrier sub id
        PersistableBundle bundle = new PersistableBundle();
        int[] defaultSupportedServices = {2, 3, 6};
        bundle.putIntArray(
                CarrierConfigManager.KEY_CARRIER_ROAMING_SATELLITE_DEFAULT_SERVICES_INT_ARRAY,
                defaultSupportedServices);
        // With data mode: restricted
        bundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SatelliteManager.SATELLITE_DATA_SUPPORT_RESTRICTED);
        overrideCarrierConfig(sNtnOnlySubId, bundle);
        assertEquals(
                Math.min(maxAllowedDataMode, SatelliteManager.SATELLITE_DATA_SUPPORT_RESTRICTED),
                sSatelliteManager.getSatelliteDataSupportMode(sNtnOnlySubId));

        // With data mode: constrained
        bundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SatelliteManager.SATELLITE_DATA_SUPPORT_CONSTRAINED);
        overrideCarrierConfig(sNtnOnlySubId, bundle);
        assertEquals(
                Math.min(maxAllowedDataMode, SatelliteManager.SATELLITE_DATA_SUPPORT_CONSTRAINED),
                sSatelliteManager.getSatelliteDataSupportMode(sNtnOnlySubId));

        // With data mode: UnConstrained
        bundle.putInt(
                CarrierConfigManager.KEY_SATELLITE_DATA_SUPPORT_MODE_INT,
                SatelliteManager.SATELLITE_DATA_SUPPORT_UNCONSTRAINED);
        overrideCarrierConfig(sNtnOnlySubId, bundle);
        assertEquals(
                Math.min(maxAllowedDataMode, SatelliteManager.SATELLITE_DATA_SUPPORT_UNCONSTRAINED),
                sSatelliteManager.getSatelliteDataSupportMode(sNtnOnlySubId));
    }

    /*
     * Before calling this function, caller need to make sure the modem is in LISTENING or IDLE
     * state.
     */
    private void sendSatelliteDatagramWithSuccessfulResult(
            SatelliteModemStateCallbackTest callback, boolean verifyListenToIdleTransition) {
        if (callback.modemState != SatelliteManager.SATELLITE_MODEM_STATE_LISTENING
                && callback.modemState != SatelliteManager.SATELLITE_MODEM_STATE_IDLE) {
            fail("sendSatelliteDatagramWithSuccessfulResult: wrong modem state="
                    + callback.modemState);
            return;
        }

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());

        sMockSatelliteServiceManager.clearListeningEnabledList();
        callback.clearModemStates();
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail("testSatelliteModemStateChanged: Got InterruptedException in waiting"
                    + " for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, (long) errorCode);

        /*
         * Modem state should have the following transitions:
         * 1) IDLE to TRANSFERRING.
         * 2) TRANSFERRING to LISTENING.
         * 3) LISTENING to IDLE.
         *
         * When verifyListenToIdleTransition is true, we expect the above 3 state transitions.
         * Otherwise, we expect only the first 2 transitions since satellite is still in LISTENING
         * state (timeout duration is long when verifyListenToIdleTransition is false).
         */
        int expectedNumberOfEvents = verifyListenToIdleTransition ? 3 : 2;
        assertTrue(
                "Timed out waiting for modem state change",
                callback.waitUntilResult(expectedNumberOfEvents));
        assertEquals(expectedNumberOfEvents, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DATAGRAM_TRANSFERRING,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_LISTENING,
                callback.getModemState(1));

        /*
         * On entering LISTENING state, we expect one event of EventOnSatelliteListeningEnabled with
         * value true. On exiting LISTENING state, we expect one event of
         * EventOnSatelliteListeningEnabled with value false.
         *
         * When verifyListenToIdleTransition is true, we expect satellite entering and then exiting
         * LISTENING state. Otherwise, we expect satellite entering and staying at LISTENING state.
         */
        expectedNumberOfEvents = verifyListenToIdleTransition ? 2 : 1;
        assertTrue(
                "Timed out waiting for the satellite listening state event to reach"
                        + " MockSatelliteServiceManager",
                sMockSatelliteServiceManager.waitForEventOnSatelliteListeningEnabled(
                        expectedNumberOfEvents));
        assertEquals(
                expectedNumberOfEvents,
                sMockSatelliteServiceManager.getTotalCountOfListeningEnabledList());
        assertTrue(
                "Expected the mock service to report satellite listening as enabled , but it was"
                        + " disabled ",
                sMockSatelliteServiceManager.getListeningEnabled(0));

        if (verifyListenToIdleTransition) {
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE,
                    callback.getModemState(2));
            assertFalse(sMockSatelliteServiceManager.getListeningEnabled(1));
        }
        sMockSatelliteServiceManager.clearListeningEnabledList();
    }

    /*
     * Before calling this function, caller need to make sure the modem is in LISTENING or IDLE
     * state.
     */
    private void sendSatelliteDatagramWithFailedResult(SatelliteModemStateCallbackTest callback) {
        if (callback.modemState != SatelliteManager.SATELLITE_MODEM_STATE_LISTENING
                && callback.modemState != SatelliteManager.SATELLITE_MODEM_STATE_IDLE) {
            fail("sendSatelliteDatagramWithFailedResult: wrong modem state=" + callback.modemState);
            return;
        }
        boolean isFirstStateListening =
                (callback.modemState == SatelliteManager.SATELLITE_MODEM_STATE_LISTENING);

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());

        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_ERROR);
        sMockSatelliteServiceManager.clearListeningEnabledList();
        callback.clearModemStates();
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail("testSatelliteModemStateChanged: Got InterruptedException in waiting"
                    + " for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertEquals(SATELLITE_RESULT_ERROR, (long) errorCode);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DATAGRAM_TRANSFERRING,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE,
                callback.getModemState(1));

        if (isFirstStateListening) {
            assertTrue(
                    "Timed out waiting for the satellite listening state event to reach"
                            + " MockSatelliteServiceManager",
                    sMockSatelliteServiceManager.waitForEventOnSatelliteListeningEnabled(1));
            assertEquals(1, sMockSatelliteServiceManager.getTotalCountOfListeningEnabledList());
            assertFalse(sMockSatelliteServiceManager.getListeningEnabled(0));
        }
        sMockSatelliteServiceManager.clearListeningEnabledList();
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_SUCCESS);
    }

    /*
     * Before calling this function, caller need to make sure the modem is in LISTENING state.
     */
    private void receiveSatelliteDatagramWithSuccessfulResult(
            SatelliteModemStateCallbackTest callback) {
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_LISTENING, callback.modemState);

        // TODO (b/275086547): remove the below registerForIncomingDatagram command when the bug
        // is resolved.
        SatelliteDatagramCallbackTest satelliteDatagramCallback =
                new SatelliteDatagramCallbackTest();
        sSatelliteManager.registerForIncomingDatagram(
                getContext().getMainExecutor(), satelliteDatagramCallback);

        sMockSatelliteServiceManager.clearListeningEnabledList();
        callback.clearModemStates();
        sMockSatelliteServiceManager.sendOnPendingDatagrams();
        assertTrue(
                "Timed out waiting for poll pending satellite datagrams event",
                sMockSatelliteServiceManager.waitForEventOnPollPendingSatelliteDatagrams(1));

        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DATAGRAM_TRANSFERRING,
                callback.getModemState(0));

        assertTrue(
                "Timed out waiting for the satellite listening state event to reach"
                        + " MockSatelliteServiceManager",
                sMockSatelliteServiceManager.waitForEventOnSatelliteListeningEnabled(1));
        assertEquals(1, sMockSatelliteServiceManager.getTotalCountOfListeningEnabledList());
        assertFalse(sMockSatelliteServiceManager.getListeningEnabled(0));

        String receivedText = "This is a test datagram message from satellite";
        android.telephony.satellite.stub.SatelliteDatagram receivedDatagram =
                new android.telephony.satellite.stub.SatelliteDatagram();
        receivedDatagram.data = receivedText.getBytes();

        sMockSatelliteServiceManager.clearListeningEnabledList();
        callback.clearModemStates();
        sMockSatelliteServiceManager.sendOnSatelliteDatagramReceived(receivedDatagram, 0);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
        assertEquals(1, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_LISTENING, callback.getModemState(0));

        assertTrue(
                "Timed out waiting for the satellite listening state event to reach"
                        + " MockSatelliteServiceManager",
                sMockSatelliteServiceManager.waitForEventOnSatelliteListeningEnabled(1));
        assertEquals(1, sMockSatelliteServiceManager.getTotalCountOfListeningEnabledList());
        assertTrue(
                "Expected the mock service to report satellite listening as enabled , but it was"
                        + " disabled ",
                sMockSatelliteServiceManager.getListeningEnabled(0));
        sMockSatelliteServiceManager.clearListeningEnabledList();

        sSatelliteManager.unregisterForIncomingDatagram(satelliteDatagramCallback);
    }

    /*
     * Before calling this function, caller need to make sure the modem is in LISTENING state.
     */
    private void receiveSatelliteDatagramWithFailedResult(
            SatelliteModemStateCallbackTest callback) {
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_LISTENING, callback.modemState);

        // TODO (b/275086547): remove the below registerForIncomingDatagram command when the bug
        // is resolved.
        SatelliteDatagramCallbackTest satelliteDatagramCallback =
                new SatelliteDatagramCallbackTest();
        sSatelliteManager.registerForIncomingDatagram(
                getContext().getMainExecutor(), satelliteDatagramCallback);

        sMockSatelliteServiceManager.clearListeningEnabledList();
        callback.clearModemStates();
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_ERROR);
        sMockSatelliteServiceManager.sendOnPendingDatagrams();
        assertTrue(
                "Timed out waiting for poll pending satellite datagrams event",
                sMockSatelliteServiceManager.waitForEventOnPollPendingSatelliteDatagrams(1));

        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(2));
        assertEquals(2, callback.getTotalCountOfModemStates());
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_DATAGRAM_TRANSFERRING,
                callback.getModemState(0));
        assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_IDLE,
                callback.getModemState(1));

        /*
         * On entering LISTENING state, we expect one event of EventOnSatelliteListeningEnabled with
         * value true. On exiting LISTENING state, we expect one event of
         * EventOnSatelliteListeningEnabled with value false.
         *
         * At the beginning of this function, satellite is in LISTENING state. It then transitions
         * to TRANSFERRING state. Thus, we expect one event of EventOnSatelliteListeningEnabled with
         * value false.
         */
        assertTrue(
                "Timed out waiting for the satellite listening state event to reach"
                        + " MockSatelliteServiceManager",
                sMockSatelliteServiceManager.waitForEventOnSatelliteListeningEnabled(1));
        assertEquals(1, sMockSatelliteServiceManager.getTotalCountOfListeningEnabledList());
        assertFalse(sMockSatelliteServiceManager.getListeningEnabled(0));

        sMockSatelliteServiceManager.clearListeningEnabledList();
        sSatelliteManager.unregisterForIncomingDatagram(satelliteDatagramCallback);
        sMockSatelliteServiceManager.setErrorCode(SatelliteResult.SATELLITE_RESULT_SUCCESS);
    }

    private void moveToSendingState() {
        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest callback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(getContext().getMainExecutor(),
                resultListener::offer, callback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail("moveToSendingState: Got InterruptedException in waiting"
                    + " for the startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        // Send satellite datagram
        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        callback.clearSendDatagramStateChanges();
        sMockSatelliteServiceManager.setShouldRespondTelephony(false);
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));

        // Send datagram transfer state should move from IDLE to SENDING.
        assertSingleSendDatagramStateChanged(callback,
                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                1, SatelliteManager.SATELLITE_RESULT_SUCCESS);

        sMockSatelliteServiceManager.setShouldRespondTelephony(true);
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
        callback.clearSendDatagramStateChanges();
        sSatelliteManager.stopTransmissionUpdates(callback, getContext().getMainExecutor(),
                resultListener::offer);
    }

    private void sendSatelliteDatagramSuccess(
            boolean shouldOverridePointingUiClassName, boolean needFullScreenForPointingUi) {
        SatelliteTransmissionUpdateCallbackTest callback = startTransmissionUpdates();

        // Send satellite datagram
        String mText = "This is a test datagram message from user";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());
        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        callback.clearSendDatagramStateChanges();
        callback.clearSendDatagramRequested();
        sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                needFullScreenForPointingUi,
                getContext().getMainExecutor(),
                resultListener::offer);

        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail("testSendSatelliteDatagram_success: Got InterruptedException in waiting"
                    + " for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));
        assertTrue(
                "Timed out waiting for send datagram requested",
                callback.waitUntilOnSendDatagramRequested(1));
        assertEquals(1, callback.getNumOfSendDatagramRequestedChanges());
        assertEquals(DATAGRAM_TYPE_SOS_MESSAGE, callback.getSendDatagramRequestedType(0));

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) IDLE to SENDING
         * 2) SENDING to SENDING_SUCCESS
         * 3) SENDING_SUCCESS to IDLE
         */
        int expectedNumOfEvents = 3;
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(expectedNumOfEvents));
        assertThat(callback.getNumOfSendDatagramStateChanges()).isEqualTo(expectedNumOfEvents);
        assertThat(callback.getSendDatagramStateChange(0)).isEqualTo(
                new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                        SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                        1, SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(1)).isEqualTo(
                new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                        SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                        0, SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(2)).isEqualTo(
                new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                        SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                        0, SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertTrue(
                "Timed out waiting for mock pointing UI activity to start",
                sMockSatelliteServiceManager.waitForEventMockPointingUiActivityStarted(1));
        callback.clearSendDatagramStateChanges();
        sSatelliteManager.stopTransmissionUpdates(callback, getContext().getMainExecutor(),
                resultListener::offer);
    }

    private void sendSatelliteDatagramDemoModeSuccess(String sampleText) {
        SatelliteTransmissionUpdateCallbackTest callback = startTransmissionUpdates();

        // Send satellite datagram
        SatelliteDatagram datagram = new SatelliteDatagram(sampleText.getBytes());
        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        callback.clearSendDatagramStateChanges();
        callback.clearSendDatagramRequested();
        sMockSatelliteServiceManager.clearMockPointingUiActivityStatusChanges();
        sMockSatelliteServiceManager.clearSentSatelliteDatagramInfo();
        sSatelliteManager.setDeviceAlignedWithSatellite(true);
        assertTrue(
                "Failed to set should send datagram to modem in demo mode",
                sMockSatelliteServiceManager.setShouldSendDatagramToModemInDemoMode(true));
        sSatelliteManager.sendDatagram(
                DATAGRAM_TYPE_SOS_MESSAGE,
                datagram,
                true,
                getContext().getMainExecutor(),
                resultListener::offer);

        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail("testSendSatelliteDatagram_success: Got InterruptedException in waiting"
                    + " for the sendDatagram result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);
        assertTrue(
                "Timed out waiting for send satellite datagram event",
                sMockSatelliteServiceManager.waitForEventOnSendSatelliteDatagram(1));
        assertTrue(
                "Timed out waiting for send datagram requested",
                callback.waitUntilOnSendDatagramRequested(1));
        assertEquals(1, callback.getNumOfSendDatagramRequestedChanges());
        assertEquals(DATAGRAM_TYPE_SOS_MESSAGE, callback.getSendDatagramRequestedType(0));

        /*
         * Send datagram transfer state should have the following transitions:
         * 1) IDLE to SENDING
         * 2) SENDING to SENDING_SUCCESS
         * 3) SENDING_SUCCESS to IDLE
         */
        int expectedNumOfEvents = 3;
        assertTrue(
                "Timed out waiting for send datagram state change",
                callback.waitUntilOnSendDatagramStateChanged(expectedNumOfEvents));
        assertThat(callback.getNumOfSendDatagramStateChanges()).isEqualTo(expectedNumOfEvents);
        assertThat(callback.getSendDatagramStateChange(0)).isEqualTo(
                new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                        SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SENDING,
                        1, SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(1)).isEqualTo(
                new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                        SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_SEND_SUCCESS,
                        0, SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertThat(callback.getSendDatagramStateChange(2)).isEqualTo(
                new SatelliteTransmissionUpdateCallbackTest.DatagramStateChangeArgument(
                        SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_IDLE,
                        0, SatelliteManager.SATELLITE_RESULT_SUCCESS));
        assertTrue(
                "Timed out waiting for mock pointing UI activity to start",
                sMockSatelliteServiceManager.waitForEventMockPointingUiActivityStarted(1));

        sSatelliteManager.setDeviceAlignedWithSatellite(false);
        callback.clearSendDatagramStateChanges();
        sSatelliteManager.stopTransmissionUpdates(callback, getContext().getMainExecutor(),
                resultListener::offer);
    }

    private void moveToReceivingState() {
        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                new SatelliteTransmissionUpdateCallbackTest();
        sSatelliteManager.startTransmissionUpdates(getContext().getMainExecutor(),
                resultListener::offer, transmissionUpdateCallback);
        Integer errorCode;
        try {
            errorCode = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail("testReceiveSatelliteDatagram: Got InterruptedException in waiting"
                    + " for the startSatelliteTransmissionUpdates result code");
            return;
        }
        assertNotNull(errorCode);
        assertThat(errorCode).isEqualTo(SatelliteManager.SATELLITE_RESULT_SUCCESS);

        transmissionUpdateCallback.clearReceiveDatagramStateChanges();
        sMockSatelliteServiceManager.sendOnPendingDatagrams();
        assertTrue(
                "Timed out waiting for poll pending satellite datagrams event",
                sMockSatelliteServiceManager.waitForEventOnPollPendingSatelliteDatagrams(1));

        // Datagram transfer state changes from IDLE to RECEIVING.
        assertSingleReceiveDatagramStateChanged(transmissionUpdateCallback,
                SatelliteManager.SATELLITE_DATAGRAM_TRANSFER_STATE_RECEIVING,
                0, SatelliteManager.SATELLITE_RESULT_SUCCESS);

        transmissionUpdateCallback.clearReceiveDatagramStateChanges();
        stopTransmissionUpdates(transmissionUpdateCallback);
    }

    private void receiveSatelliteDatagramSuccess() {
        SatelliteTransmissionUpdateCallbackTest transmissionUpdateCallback =
                startTransmissionUpdates();

        SatelliteDatagramCallbackTest satelliteDatagramCallback =
                new SatelliteDatagramCallbackTest();
        sSatelliteManager.registerForIncomingDatagram(
                getContext().getMainExecutor(), satelliteDatagramCallback);

        transmissionUpdateCallback.clearReceiveDatagramStateChanges();
        sMockSatelliteServiceManager.sendOnPendingDatagrams();
        assertTrue(
                "Timed out waiting for poll pending satellite datagrams event",
                sMockSatelliteServiceManager.waitForEventOnPollPendingSatelliteDatagrams(1));

        // Receive one datagram
        String receivedText = "This is a test datagram message from satellite";
        android.telephony.satellite.stub.SatelliteDatagram receivedDatagram =
                new android.telephony.satellite.stub.SatelliteDatagram();
        receivedDatagram.data = receivedText.getBytes();
        sMockSatelliteServiceManager.sendOnSatelliteDatagramReceived(receivedDatagram, 0);
        assertTrue(
                "Timed out waiting for satellite datagram callback",
                satelliteDatagramCallback.waitUntilResult(1));
        assertArrayEquals(satelliteDatagramCallback.mDatagram.getSatelliteDatagram(),
                receivedText.getBytes());

        // As pending count is 0, datagram transfer state changes from
        // IDLE -> RECEIVING -> RECEIVE_SUCCESS -> IDLE.
        int expectedNumOfEvents = 3;
        assertTrue(
                "Timed out waiting for receive datagram state change",
                transmissionUpdateCallback.waitUntilOnReceiveDatagramStateChanged(
                        expectedNumOfEvents));
        assertThat(transmissionUpdateCallback.getNumOfReceiveDatagramStateChanges())
                .isEqualTo(expectedNumOfEvents);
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

        transmissionUpdateCallback.clearReceiveDatagramStateChanges();
        stopTransmissionUpdates(transmissionUpdateCallback);
        sSatelliteManager.unregisterForIncomingDatagram(satelliteDatagramCallback);
    }

    private void identifyRadiosSensitiveToSatelliteMode() {
        List<String> satelliteModeRadiosList = new ArrayList<>();
        mBTWifiNFCSateReceiver = new BTWifiNFCStateReceiver();
        mUwbAdapterStateCallback = new UwbAdapterStateCallback();
        IntentFilter radioStateIntentFilter = new IntentFilter();

        if (sPackageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)) {
            satelliteModeRadiosList.add(Settings.Global.RADIO_WIFI);
            mWifiInitState = sWifiManager.isWifiEnabled();
            radioStateIntentFilter.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        }

        if (sPackageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)) {
            satelliteModeRadiosList.add(Settings.Global.RADIO_BLUETOOTH);
            mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
            mBTInitState = mBluetoothAdapter.isEnabled();
            radioStateIntentFilter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        }

        if (sPackageManager.hasSystemFeature(PackageManager.FEATURE_NFC)) {
            satelliteModeRadiosList.add(Settings.Global.RADIO_NFC);
            mNfcAdapter = NfcAdapter.getDefaultAdapter(getContext().getApplicationContext());
            mNfcInitState = mNfcAdapter.isEnabled();
            radioStateIntentFilter.addAction(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED);
        }
        getContext().registerReceiver(mBTWifiNFCSateReceiver, radioStateIntentFilter);

        if (sPackageManager.hasSystemFeature(PackageManager.FEATURE_UWB)) {
            satelliteModeRadiosList.add(Settings.Global.RADIO_UWB);
            mUwbManager = getContext().getSystemService(UwbManager.class);
            mUwbInitState = mUwbManager.isUwbEnabled();
            mUwbManager.registerAdapterStateCallback(getContext().getMainExecutor(),
                    mUwbAdapterStateCallback);
        }

        mTestSatelliteModeRadios = String.join(",", satelliteModeRadiosList);
    }

    private boolean isRadioSatelliteModeSensitive(String radio) {
        return mTestSatelliteModeRadios.contains(radio);
    }

    private boolean areAllRadiosDisabled() {
        logd("areAllRadiosDisabled");
        if (isRadioSatelliteModeSensitive(Settings.Global.RADIO_WIFI)) {
            assertFalse(sWifiManager.isWifiEnabled());
        }

        if (isRadioSatelliteModeSensitive(Settings.Global.RADIO_UWB)) {
            assertFalse(mUwbManager.isUwbEnabled());
        }

        if (isRadioSatelliteModeSensitive(Settings.Global.RADIO_NFC)) {
            assertFalse(mNfcAdapter.isEnabled());
        }

        if (isRadioSatelliteModeSensitive(Settings.Global.RADIO_BLUETOOTH)) {
            assertFalse(mBluetoothAdapter.isEnabled());
        }

        return true;
    }

    private boolean areAllRadiosResetToInitialState() {
        logd("areAllRadiosResetToInitialState");

        if (mBTWifiNFCSateReceiver != null
                && isRadioSatelliteModeSensitive(Settings.Global.RADIO_WIFI)) {
            assertTrue(
                    "Timed out waiting for Wi-Fi state change callback (Wi-Fi is sensitive to"
                            + " satellite mode)",
                    mBTWifiNFCSateReceiver.waitUntilOnWifiStateChanged());
        }

        if (mBTWifiNFCSateReceiver != null
                && isRadioSatelliteModeSensitive(Settings.Global.RADIO_NFC)) {
            assertTrue(
                    "Timed out waiting for NFC state change callback (NFC is sensitive to satellite"
                            + " mode)",
                    mBTWifiNFCSateReceiver.waitUntilOnNfcStateChanged());
        }

        if (mUwbAdapterStateCallback != null
                && isRadioSatelliteModeSensitive(Settings.Global.RADIO_UWB)) {
            assertTrue(
                    "Timed out waiting for UWB state change callback (UWB is sensitive to satellite"
                            + " mode)",
                    mUwbAdapterStateCallback.waitUntilOnUwbStateChanged());
        }

        if (mBTWifiNFCSateReceiver != null
                && isRadioSatelliteModeSensitive(Settings.Global.RADIO_BLUETOOTH)) {
            assertTrue(
                    "Timed out waiting for Bluetooth state change callback (Bluetooth is sensitive"
                            + " to satellite mode)",
                    mBTWifiNFCSateReceiver.waitUntilOnBTStateChanged());
        }

        return true;
    }

    private void setRadioExpectedState() {
        // Set expected state of all radios to their initial states
        if (mBTWifiNFCSateReceiver != null) {
            mBTWifiNFCSateReceiver.setBTExpectedState(mBTInitState);
            mBTWifiNFCSateReceiver.setWifiExpectedState(mWifiInitState);
            mBTWifiNFCSateReceiver.setNfcExpectedState(mNfcInitState);
        }

        if (mUwbAdapterStateCallback != null) {
            mUwbAdapterStateCallback.setUwbExpectedState(mUwbInitState);
        }
    }

    private void unregisterSatelliteModeRadios() {
        getContext().unregisterReceiver(mBTWifiNFCSateReceiver);

        if (isRadioSatelliteModeSensitive(Settings.Global.RADIO_UWB)) {
            mUwbManager.unregisterAdapterStateCallback(mUwbAdapterStateCallback);
        }
    }

    private void requestSatelliteAttachEnabledForCarrier(boolean isEnable,
            int expectedResult) {
        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        sSatelliteManager.requestAttachEnabledForCarrier(sNtnOnlySubId,
                isEnable, getContext().getMainExecutor(), resultListener::offer);
        Integer result;
        try {
            result = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail("requestAttachEnabledForCarrier failed with ex=" + ex);
            return;
        }
        assertNotNull(result);
        assertEquals(expectedResult, (int) result);
    }

    private void requestAddSatelliteAttachRestrictionForCarrier(int reason, int expectedResult) {
        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        sSatelliteManager.addAttachRestrictionForCarrier(sNtnOnlySubId,
                reason, getContext().getMainExecutor(), resultListener::offer);
        Integer result;
        try {
            result = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail("requestAddSatelliteAttachRestrictionForCarrier failed with ex=" + ex);
            return;
        }
        assertNotNull(result);
        assertEquals(expectedResult, (int) result);
    }

    private void verifySatelliteAttachRestrictionForCarrier(int reason, boolean isReasonExpected) {
        Set<Integer> restrictionReasons = sSatelliteManager
                .getAttachRestrictionReasonsForCarrier(sNtnOnlySubId);
        assertNotNull(restrictionReasons);
        if (isReasonExpected) {
            assertTrue(
                    "Expected restriction reasons to contain: "
                            + reason
                            + ", but actual reasons were: "
                            + restrictionReasons,
                    restrictionReasons.contains(reason));
        } else {
            assertFalse(restrictionReasons.contains(reason));
        }
    }

    private void requestRemoveSatelliteAttachRestrictionForCarrier(int reason, int expectedResult) {
        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);
        sSatelliteManager.removeAttachRestrictionForCarrier(sNtnOnlySubId,
                reason, getContext().getMainExecutor(), resultListener::offer);
        Integer result;
        try {
            result = resultListener.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            fail("requestRemoveSatelliteAttachRestrictionForCarrier failed with ex=" + ex);
            return;
        }
        assertNotNull(result);
        assertEquals(expectedResult, (int) result);
    }

    private Pair<Boolean, Integer> requestIsSatelliteAttachEnabledForCarrier() {
        final AtomicReference<Boolean> enabled = new AtomicReference<>();
        final AtomicReference<Integer> callback = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        OutcomeReceiver<Boolean, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Boolean result) {
                        logd("onResult: result=" + result);
                        enabled.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        logd("onError: onError=" + exception);
                        callback.set(exception.getErrorCode());
                        latch.countDown();
                    }
                };

        sSatelliteManager.requestIsAttachEnabledForCarrier(sNtnOnlySubId,
                getContext().getMainExecutor(), receiver);
        try {
            assertTrue(
                    "Timed out waiting for satellite registration callback",
                    latch.await(TIMEOUT, TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            fail(e.toString());
        }
        return new Pair<>(enabled.get(), callback.get());
    }

    private Pair<NtnSignalStrength, Integer> requestNtnSignalStrength() {
        final AtomicReference<NtnSignalStrength> ntnSignalStrength = new AtomicReference<>();
        final AtomicReference<Integer> callback = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        OutcomeReceiver<NtnSignalStrength, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(NtnSignalStrength result) {
                        logd("onResult: result=" + result);
                        ntnSignalStrength.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        logd("onError: onError=" + exception);
                        callback.set(exception.getErrorCode());
                        latch.countDown();
                    }
                };

        sSatelliteManager.requestNtnSignalStrength(getContext().getMainExecutor(), receiver);
        try {
            assertTrue(
                    "Timed out waiting for satellite registration callback",
                    latch.await(TIMEOUT, TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            fail(e.toString());
        }
        return new Pair<>(ntnSignalStrength.get(), callback.get());
    }

    private Pair<SatelliteCapabilities, Integer> requestSatelliteCapabilities() {
        final AtomicReference<SatelliteCapabilities> SatelliteCapabilities =
                new AtomicReference<>();
        final AtomicReference<Integer> callback = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        OutcomeReceiver<SatelliteCapabilities, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(SatelliteCapabilities result) {
                        logd("onResult: result=" + result);
                        SatelliteCapabilities.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        logd("onError: onError=" + exception);
                        callback.set(exception.getErrorCode());
                        latch.countDown();
                    }
                };

        sSatelliteManager.requestCapabilities(getContext().getMainExecutor(), receiver);
        try {
            assertTrue(
                    "Timed out waiting for satellite registration callback",
                    latch.await(TIMEOUT, TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            fail(e.toString());
        }
        return new Pair<>(SatelliteCapabilities.get(), callback.get());
    }

    private Pair<SatelliteSessionStats, Integer> requestSessionStats() {
        AtomicReference<SatelliteSessionStats> sessionStats = new AtomicReference<>();
        AtomicReference<Integer> callback = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        OutcomeReceiver<SatelliteSessionStats, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<SatelliteSessionStats, SatelliteManager.SatelliteException>() {
                    @Override
                    public void onResult(SatelliteSessionStats result) {
                        logd("requestSessionStats onResult:" + result);
                        sessionStats.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        logd("requestSessionStats onError:" + exception);
                        callback.set(exception.getErrorCode());
                        latch.countDown();
                    }

                };

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity(Manifest.permission.MODIFY_PHONE_STATE,
                        Manifest.permission.PACKAGE_USAGE_STATS);
        try {
            sSatelliteManager.requestSessionStats(getContext().getMainExecutor(), receiver);
            assertTrue(
                    "Timed out waiting for satellite registration callback",
                    latch.await(TIMEOUT, TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            fail(e.toString());
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
            grantSatellitePermission();
        }

        return new Pair<>(sessionStats.get(), callback.get());
    }

    private Pair<Boolean, Integer> requestIsSatelliteSupported() {
        final AtomicReference<Boolean> supported = new AtomicReference<>();
        final AtomicReference<Integer> callback = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        OutcomeReceiver<Boolean, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Boolean result) {
                        logd("requestIsSatelliteSupported.onResult: result=" + result);
                        supported.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        logd("requestIsSatelliteSupported.onError: onError="
                                + exception.getErrorCode());
                        callback.set(exception.getErrorCode());
                        latch.countDown();
                    }
                };

        sSatelliteManager.requestIsSupported(getContext().getMainExecutor(), receiver);
        try {
            assertTrue(
                    "Timed out waiting for satellite registration callback",
                    latch.await(TIMEOUT, TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            fail(e.toString());
        }
        return new Pair<>(supported.get(), callback.get());
    }

    private abstract static class BaseReceiver extends BroadcastReceiver {
        protected CountDownLatch mLatch = new CountDownLatch(1);

        void clearQueue() {
            mLatch = new CountDownLatch(1);
        }

        void waitForChanged() throws Exception {
            mLatch.await(5000, TimeUnit.MILLISECONDS);
        }
    }

    private void setSatelliteError(@SatelliteManager.SatelliteResult int error) {
        @RadioError int satelliteError;

        switch (error) {
            case SatelliteManager.SATELLITE_RESULT_SUCCESS:
                satelliteError = SatelliteResult.SATELLITE_RESULT_SUCCESS;
                break;
            case SatelliteManager.SATELLITE_RESULT_INVALID_MODEM_STATE:
                satelliteError = SatelliteResult.SATELLITE_RESULT_INVALID_MODEM_STATE;
                break;
            case SATELLITE_RESULT_MODEM_ERROR:
                satelliteError = SatelliteResult.SATELLITE_RESULT_MODEM_ERROR;
                break;
            case SatelliteManager.SATELLITE_RESULT_RADIO_NOT_AVAILABLE:
                satelliteError = SatelliteResult.SATELLITE_RESULT_RADIO_NOT_AVAILABLE;
                break;
            case SATELLITE_RESULT_REQUEST_NOT_SUPPORTED:
            default:
                satelliteError = SatelliteResult.SATELLITE_RESULT_REQUEST_NOT_SUPPORTED;
                break;
        }

        sMockSatelliteServiceManager.setErrorCode(satelliteError);
    }

    private void setSatelliteErrorBasedOnHalVersion(@SatelliteResult int error) {
        if (getHalVersion(TelephonyManager.HAL_SERVICE_NETWORK) < RADIO_HAL_VERSION_2_3) {
            setSatelliteError(error);
            return;
        }

        @RadioError int satelliteError;
        switch (error) {
            case SatelliteManager.SATELLITE_RESULT_SUCCESS:
                satelliteError = RadioError.NONE;
                break;
            case SatelliteManager.SATELLITE_RESULT_INVALID_MODEM_STATE:
                satelliteError = RadioError.INVALID_MODEM_STATE;
                break;
            case SATELLITE_RESULT_MODEM_ERROR:
                satelliteError = RadioError.MODEM_ERR;
                break;
            case SatelliteManager.SATELLITE_RESULT_RADIO_NOT_AVAILABLE:
                satelliteError = RadioError.RADIO_NOT_AVAILABLE;
                break;
            case SATELLITE_RESULT_REQUEST_NOT_SUPPORTED:
                satelliteError = RadioError.REQUEST_NOT_SUPPORTED;
                break;
            default:
                satelliteError = RadioError.GENERIC_FAILURE;
                break;
        }

        if (sMockModemManager != null) {
            sMockModemManager.setSatelliteErrorCode(NTN_ONLY_SLOT_ID, satelliteError);
        }
    }

    private void setNtnSignalStrength(
            @NtnSignalStrength.NtnSignalStrengthLevel int ntnSignalStrengthLevel) {
        sMockSatelliteServiceManager.setNtnSignalStrength(toHAL(ntnSignalStrengthLevel));
    }

    private void sendOnNtnSignalStrengthChanged(
            @NtnSignalStrength.NtnSignalStrengthLevel int ntnSignalStrengthLevel) {
        sMockSatelliteServiceManager.sendOnNtnSignalStrengthChanged(toHAL(ntnSignalStrengthLevel));
    }

    private void sendOnSatelliteCapabilitiesChanged(
            android.telephony.satellite.stub.SatelliteCapabilities satelliteCapabilities) {
        sMockSatelliteServiceManager.sendOnSatelliteCapabilitiesChanged(satelliteCapabilities);
    }

    private void sendOnSatelliteSupportedStateChanged(boolean supported) {
        sMockSatelliteServiceManager.sendOnSatelliteSupportedStateChanged(supported);
    }

    @Nullable
    private android.telephony.satellite.stub.NtnSignalStrength toHAL(
            @NtnSignalStrength.NtnSignalStrengthLevel int signalStrengthLevelFromFramework) {
        android.telephony.satellite.stub.NtnSignalStrength ntnSignalStrength =
                new android.telephony.satellite.stub.NtnSignalStrength();

        switch (signalStrengthLevelFromFramework) {
            case NtnSignalStrength.NTN_SIGNAL_STRENGTH_NONE:
                ntnSignalStrength.signalStrengthLevel = android.telephony.satellite.stub
                        .NtnSignalStrengthLevel.NTN_SIGNAL_STRENGTH_NONE;
                break;
            case NtnSignalStrength.NTN_SIGNAL_STRENGTH_POOR:
                ntnSignalStrength.signalStrengthLevel = android.telephony.satellite.stub
                        .NtnSignalStrengthLevel.NTN_SIGNAL_STRENGTH_POOR;
                break;
            case NtnSignalStrength.NTN_SIGNAL_STRENGTH_MODERATE:
                ntnSignalStrength.signalStrengthLevel = android.telephony.satellite.stub
                        .NtnSignalStrengthLevel.NTN_SIGNAL_STRENGTH_MODERATE;
                break;
            case NtnSignalStrength.NTN_SIGNAL_STRENGTH_GOOD:
                ntnSignalStrength.signalStrengthLevel = android.telephony.satellite.stub
                        .NtnSignalStrengthLevel.NTN_SIGNAL_STRENGTH_GOOD;
                break;
            case NtnSignalStrength.NTN_SIGNAL_STRENGTH_GREAT:
                ntnSignalStrength.signalStrengthLevel = android.telephony.satellite.stub
                        .NtnSignalStrengthLevel.NTN_SIGNAL_STRENGTH_GREAT;
                break;
            default:
                ntnSignalStrength.signalStrengthLevel = android.telephony.satellite.stub
                        .NtnSignalStrengthLevel.NTN_SIGNAL_STRENGTH_NONE;
                break;
        }
        return ntnSignalStrength;
    }

    private boolean getIsSatelliteEnabledForCarrierFromMockService() {
        if (getHalVersion(TelephonyManager.HAL_SERVICE_NETWORK) < RADIO_HAL_VERSION_2_3) {
            Boolean receivedResult = sMockSatelliteServiceManager.getIsSatelliteEnabledForCarrier();
            return receivedResult != null ? receivedResult : false;
        }

        return sMockModemManager.getIsSatelliteEnabledForCarrier(NTN_ONLY_SLOT_ID);
    }

    private boolean getIsEmergency() {
        Boolean receivedResult = sMockSatelliteServiceManager.getIsEmergency();
        return receivedResult != null ? receivedResult : false;
    }

    private void clearSatelliteEnabledForCarrier() {
        if (getHalVersion(TelephonyManager.HAL_SERVICE_NETWORK) < RADIO_HAL_VERSION_2_3) {
            sMockSatelliteServiceManager.clearSatelliteEnabledForCarrier();
            return;
        }
        sMockModemManager.clearSatelliteEnabledForCarrier(NTN_ONLY_SLOT_ID);
    }

    static boolean sPreviousSatelliteAttachEnabled;

    private void beforeSatelliteForCarrierTest() {
        sSubscriptionManager = InstrumentationRegistry.getInstrumentation()
                .getContext().getSystemService(SubscriptionManager.class);
        // Get the default subscription values for COLUMN_SATELLITE_ATTACH_ENABLED_FOR_CARRIER.
        sPreviousSatelliteAttachEnabled =
                sSubscriptionManager.getBooleanSubscriptionProperty(sNtnOnlySubId,
                        SubscriptionManager.SATELLITE_ATTACH_ENABLED_FOR_CARRIER,
                        false,
                        getContext());
        UiAutomation ui = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        try {
            ui.adoptShellPermissionIdentity();
            // Set user Setting as false
            sSubscriptionManager.setSubscriptionProperty(sNtnOnlySubId,
                    SubscriptionManager.SATELLITE_ATTACH_ENABLED_FOR_CARRIER, String.valueOf(0));
        } finally {
            ui.dropShellPermissionIdentity();
        }
    }

    private void afterSatelliteForCarrierTest() {
        // Set user Setting value to previous one.
        UiAutomation ui = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        try {
            ui.adoptShellPermissionIdentity();
            sSubscriptionManager.setSubscriptionProperty(sNtnOnlySubId,
                    SubscriptionManager.SATELLITE_ATTACH_ENABLED_FOR_CARRIER,
                    sPreviousSatelliteAttachEnabled ? "1" : "0");
        } catch (Exception e) {
            loge("afterSatelliteForCarrierTest: exception=" + e);
        } finally {
            ui.dropShellPermissionIdentity();
        }
    }

    private void updateSupportedRadioTechnologies(
            @NonNull int[] supportedRadioTechnologies, boolean needSetUp) {
        logd("updateSupportedRadioTechnologies: supportedRadioTechnologies="
                + supportedRadioTechnologies[0]);
        grantSatellitePermission();

        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
        long registerResult = sSatelliteManager.registerForModemStateChanged(
                getContext().getMainExecutor(), callback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
        assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

        assertTrue(
                "Failed to restore the original satellite service package name in"
                        + " MockSatelliteServiceManager",
                sMockSatelliteServiceManager.restoreSatelliteServicePackageName());
        waitFor(2000);
        sSatelliteManager.unregisterForModemStateChanged(callback);
        sMockSatelliteServiceManager.setSupportedRadioTechnologies(supportedRadioTechnologies);
        try {
            setupMockSatelliteService();
            if (needSetUp) {
                setUp();
            }
        } catch (Exception e) {
            loge("Fail to set up mock satellite service after updating supported radio "
                    + "technologies, e=" + e);
        }

        revokeSatellitePermission();
    }

    private void assertIsEnabledState(boolean expectedIsEnabledStateChanged,
            boolean expectedIsEnabledState) {
        try {
            final boolean isEnabledStateChanged = mIsEnabledStateChangedLatch.await(
                    MAX_WAIT_FOR_STATE_CHANGED_SECONDS, TimeUnit.SECONDS);

            assertThat(isEnabledStateChanged).isEqualTo(expectedIsEnabledStateChanged);
            assertThat(mIsEnabled).isEqualTo(expectedIsEnabledState);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("InterruptedException while waiting for state change.");
        }
    }

    @Nullable
    List<String> getCarrierPlmnList() {
        if (getHalVersion(TelephonyManager.HAL_SERVICE_NETWORK) < RADIO_HAL_VERSION_2_3) {
            return sMockSatelliteServiceManager.getCarrierPlmnList();
        }

        return sMockModemManager.getCarrierPlmnList(NTN_ONLY_SLOT_ID);
    }

    @Nullable
    List<String> getAllSatellitePlmnList() {
        if (getHalVersion(TelephonyManager.HAL_SERVICE_NETWORK) < RADIO_HAL_VERSION_2_3) {
            return sMockSatelliteServiceManager.getAllSatellitePlmnList();
        }

        return sMockModemManager.getAllSatellitePlmnList(NTN_ONLY_SLOT_ID);
    }
}