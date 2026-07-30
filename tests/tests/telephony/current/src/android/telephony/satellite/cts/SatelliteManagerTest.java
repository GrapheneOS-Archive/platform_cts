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

import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC;
import static android.telephony.CarrierConfigManager.CARRIER_ROAMING_NTN_CONNECT_MANUAL;
import static android.telephony.satellite.SatelliteManager.ACTION_SATELLITE_SUBSCRIBER_ID_LIST_CHANGED;
import static android.telephony.satellite.SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.annotation.NonNull;
import android.content.Context;
import android.content.Intent;
import android.os.CancellationSignal;
import android.os.OutcomeReceiver;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.SubscriptionManager;
import android.telephony.satellite.EnableRequestAttributes;
import android.telephony.satellite.EnableResponse;
import android.telephony.satellite.NtnSignalStrength;
import android.telephony.satellite.NtnSignalStrengthCallback;
import android.telephony.satellite.SatelliteCapabilities;
import android.telephony.satellite.SatelliteCapabilitiesCallback;
import android.telephony.satellite.SatelliteDatagram;
import android.telephony.satellite.SatelliteDisallowedReasonsCallback;
import android.telephony.satellite.SatelliteManager;
import android.telephony.satellite.SatelliteSubscriberInfo;
import android.telephony.satellite.SatelliteSubscriberProvisionStatus;
import android.telephony.satellite.SelectedNbIotSatelliteSubscriptionCallback;
import android.util.Log;
import android.util.Pair;

import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class SatelliteManagerTest extends SatelliteManagerTestBase {
    private static boolean sIsSatelliteSupported = false;
    private static boolean sOriginalIsSatelliteEnabled = false;
    private static boolean sOriginalIsSatelliteProvisioned = false;
    private static boolean sIsProvisionable = false;
    private static final int SUB_ID_0 = 0;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    @BeforeClass
    public static void beforeAllTests() throws Exception {
        logd("beforeAllTests");

        if (!shouldTestSatellite()) return;

        beforeAllTestsBase();

        grantSatellitePermission();
        sIsSatelliteSupported = isSatelliteSupported();
        if (sIsSatelliteSupported) {
            sOriginalIsSatelliteProvisioned = isSatelliteProvisioned();

            boolean provisioned = sOriginalIsSatelliteProvisioned;
            if (!sOriginalIsSatelliteProvisioned) {
                SatelliteProvisionStateCallbackTest satelliteProvisionStateCallback =
                        new SatelliteProvisionStateCallbackTest();
                long registerError = sSatelliteManager.registerForProvisionStateChanged(
                        getContext().getMainExecutor(), satelliteProvisionStateCallback);
                assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerError);
                assertTrue(
                        "Timed out waiting for provision state change",
                        satelliteProvisionStateCallback.waitUntilResult(1));

                provisioned = provisionSatellite();
                if (provisioned) {
                    sIsProvisionable = true;
                    assertTrue(
                            "Timed out waiting for provision state change",
                            satelliteProvisionStateCallback.waitUntilResult(1));
                    assertTrue(
                            "Satellite should be provisioned",
                            satelliteProvisionStateCallback.isProvisioned);
                }
                sSatelliteManager.unregisterForProvisionStateChanged(
                        satelliteProvisionStateCallback);
            }

            sOriginalIsSatelliteEnabled = isSatelliteEnabled();
            if (provisioned && !sOriginalIsSatelliteEnabled) {
                logd("Enable satellite");

                SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
                long registerResult = sSatelliteManager.registerForModemStateChanged(
                        getContext().getMainExecutor(), callback);
                assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
                assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

                requestSatelliteEnabled(true);

                assertTrue(
                        "Timed out waiting for modem to be idle or not connected",
                        callback.waitUntilModemIdleOrNotConnected());
                assertTrue("Satellite should be enabled", isSatelliteEnabled());
                sSatelliteManager.unregisterForModemStateChanged(callback);
            }
        }
        revokeSatellitePermission();
    }

    @AfterClass
    public static void afterAllTests() {
        logd("afterAllTests");

        if (!shouldTestSatellite()) return;

        grantSatellitePermission();
        if (sIsSatelliteSupported) {
            logd("Restore enabled state");
            if (isSatelliteEnabled() != sOriginalIsSatelliteEnabled) {
                SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();
                long registerResult = sSatelliteManager.registerForModemStateChanged(
                        getContext().getMainExecutor(), callback);
                assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerResult);
                assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

                requestSatelliteEnabled(sOriginalIsSatelliteEnabled);

                assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
                assertEquals(sOriginalIsSatelliteEnabled
                        ? SatelliteManager.SATELLITE_MODEM_STATE_IDLE :
                        SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
                assertTrue(
                        "Satellite enabled state should be restored",
                        isSatelliteEnabled() == sOriginalIsSatelliteEnabled);
                sSatelliteManager.unregisterForModemStateChanged(callback);
            }

            logd("Restore provision state");
            SatelliteProvisionStateCallbackTest satelliteProvisionStateCallback =
                    new SatelliteProvisionStateCallbackTest();
            long registerError = sSatelliteManager.registerForProvisionStateChanged(
                    getContext().getMainExecutor(), satelliteProvisionStateCallback);
            assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerError);

            if (sOriginalIsSatelliteProvisioned) {
                if (!isSatelliteProvisioned()) {
                    boolean provisioned = provisionSatellite();
                    if (provisioned) {
                        sIsProvisionable = true;
                        assertTrue(
                                "Timed out waiting for provision state change",
                                satelliteProvisionStateCallback.waitUntilResult(1));
                        assertTrue(
                                "Satellite should be provisioned",
                                satelliteProvisionStateCallback.isProvisioned);
                    }
                }
            } else {
                if (isSatelliteProvisioned()) {
                    assertTrue("Failed to deprovision satellite", deprovisionSatellite());
                    assertTrue(
                            "Timed out waiting for provision state change",
                            satelliteProvisionStateCallback.waitUntilResult(1));
                    assertFalse(satelliteProvisionStateCallback.isProvisioned);
                }
            }
            sSatelliteManager.unregisterForProvisionStateChanged(
                    satelliteProvisionStateCallback);
        }
        revokeSatellitePermission();

        afterAllTestsBase();
    }

    @Before
    public void setUp() throws Exception {
        logd("setUp");

        if (!shouldTestSatellite()) return;
        assumeTrue("sSatelliteManager is null", sSatelliteManager != null);
    }

    @After
    public void tearDown() {
        logd("tearDown");
        revokeSatellitePermission();
    }

    @Test
    public void testSatelliteTransmissionUpdates() throws Exception {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> error = new LinkedBlockingQueue<>(1);
        SatelliteTransmissionUpdateCallbackTest callback =
                new SatelliteTransmissionUpdateCallbackTest();

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.startTransmissionUpdates(
                        getContext().getMainExecutor(), error::offer, callback));


        grantSatellitePermission();
        sSatelliteManager.startTransmissionUpdates(
                getContext().getMainExecutor(), error::offer, callback);
        Integer errorCode = error.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        assertNotNull(errorCode);
        if (errorCode == SatelliteManager.SATELLITE_RESULT_SUCCESS) {
            Log.d(TAG, "Successfully started transmission updates.");
        } else {
            Log.d(TAG, "Failed to start transmission updates: " + errorCode);
        }
        getContext()
                .getSystemService(SatelliteManager.class)
                .stopTransmissionUpdates(callback, getContext().getMainExecutor(), error::offer);
        errorCode = error.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        assertNotNull(errorCode);
        Log.d(TAG, "Stop transmission updates: " + errorCode);

        sSatelliteManager.stopTransmissionUpdates(
                callback, getContext().getMainExecutor(), error::offer);
        errorCode = error.poll(TIMEOUT, TimeUnit.MILLISECONDS);
        assertNotNull(errorCode);
        assertEquals(SatelliteManager.SATELLITE_RESULT_INVALID_ARGUMENTS, (long) errorCode);
    }

    @Test
    public void testProvisionSatelliteService() {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> error = new LinkedBlockingQueue<>(1);
        String mText = "This is test provision data.";
        byte[] testProvisionData = mText.getBytes();

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.provisionService(
                        "", testProvisionData, null,
                        getContext().getMainExecutor(), error::offer));

        if (!sIsSatelliteSupported) {
            Log.d(TAG, "testProvisionSatelliteService: Satellite is not supported "
                    + "on the device.");
            return;
        }

        grantSatellitePermission();

        SatelliteProvisionStateCallbackTest satelliteProvisionStateCallback =
                new SatelliteProvisionStateCallbackTest();
        long registerError =
                sSatelliteManager.registerForProvisionStateChanged(
                        getContext().getMainExecutor(), satelliteProvisionStateCallback);
        assertEquals(SatelliteManager.SATELLITE_RESULT_SUCCESS, registerError);

        List<SatelliteSubscriberInfo> initialProvisionedList = getSatelliteSubscriberInfoList(true);

        if (isSatelliteProvisioned()) {
            // Deprovision all satellite subscriptions to clear device-level provision status
            deprovisionSatelliteForDevice();
            assertTrue(
                    "Timed out waiting for satellite deprovisioning callback",
                    satelliteProvisionStateCallback.waitUntilResult(1));
            assertFalse(satelliteProvisionStateCallback.isProvisioned);
        }

        try {
            CancellationSignal cancellationSignal = new CancellationSignal();
            sSatelliteManager.provisionService(
                    TOKEN,
                    testProvisionData,
                    cancellationSignal,
                    getContext().getMainExecutor(),
                    error::offer);
            cancellationSignal.cancel();
            Integer errorCode;
            try {
                errorCode = error.poll(TIMEOUT, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ex) {
                fail("testProvisionSatelliteService: Got InterruptedException ex=" + ex);
                return;
            }
            assertNotNull(errorCode);
            Log.d(TAG, "testProvisionSatelliteService: provision result=" + errorCode);

            if (sIsProvisionable) {
                /* Modem might send either 1 or 2 provision state change events. */
                satelliteProvisionStateCallback.waitUntilResult(2);
                assertFalse(satelliteProvisionStateCallback.isProvisioned);
                assertFalse(isSatelliteProvisioned());

                assertTrue("Failed to provision satellite", provisionSatellite());
                assertTrue(
                        "Timed out waiting for provision state change",
                        satelliteProvisionStateCallback.waitUntilResult(1));
                assertTrue(
                        "Satellite should be provisioned",
                        satelliteProvisionStateCallback.isProvisioned);
                assertTrue("Satellite should be provisioned", isSatelliteProvisioned());
            }
        } finally {
            if (!initialProvisionedList.isEmpty()) {
                logd(
                        "Restoring initial provisioned satellite subscriptions: "
                                + initialProvisionedList.size());
                Pair<Boolean, Integer> pairResult = provisionSatellite(initialProvisionedList);
                assertNotNull(pairResult);
                assertTrue("Failed to restore satellite subscriptions", pairResult.first);
                assertTrue(
                        "Timed out waiting for satellite provisioning callback during restore",
                        satelliteProvisionStateCallback.waitUntilResult(1));
                assertTrue(
                        "Satellite should be provisioned after restore",
                        satelliteProvisionStateCallback.isProvisioned);
            }
            sSatelliteManager.unregisterForProvisionStateChanged(satelliteProvisionStateCallback);
        }
    }

    @Test
    public void testDeprovisionSatelliteService() {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> error = new LinkedBlockingQueue<>(1);

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.deprovisionService(
                        "", getContext().getMainExecutor(), error::offer));
    }

    @Test
    public void testRegisterForSatelliteProvisionStateChanged() {
        if (!shouldTestSatellite()) return;

        SatelliteProvisionStateCallbackTest satelliteProvisionStateCallback =
                new SatelliteProvisionStateCallbackTest();

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForProvisionStateChanged(
                        getContext().getMainExecutor(), satelliteProvisionStateCallback));
    }

    @Test
    public void testRequestIsSatelliteProvisioned() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<Boolean> provisioned = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<Boolean, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Boolean result) {
                        provisioned.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.requestIsProvisioned(
                        getContext().getMainExecutor(), receiver));
    }

    @Test
    public void testRequestSatelliteEnabled() throws Exception {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> error = new LinkedBlockingQueue<>(1);

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class, () -> sSatelliteManager.requestEnabled(
                new EnableRequestAttributes.Builder(true).build(),
                getContext().getMainExecutor(), error::offer));
        assertThrows(SecurityException.class, () -> sSatelliteManager.requestEnabled(
                new EnableRequestAttributes.Builder(false).build(),
                getContext().getMainExecutor(), error::offer));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL)
    public void testEnableRequestAttributes() {
        EnableRequestAttributes.Builder builder = new EnableRequestAttributes.Builder(true);
        builder.setConnectType(CARRIER_ROAMING_NTN_CONNECT_MANUAL);
        builder.setSatelliteEnablementRequestReason(
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER);
        builder.setPrioritizedScanningRequired(true);
        builder.setDemoMode(true);
        builder.setEmergencyMode(true);

        // Throws IllegalStateException as mIsPrioritizedScanningRequired is true but
        // mConnectType is CARRIER_ROAMING_NTN_CONNECT_MANUAL
        assertThrows(IllegalStateException.class, builder::build);

        builder.setConnectType(CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC);
        // Throws IllegalStateException as mIsDemoMode is true but
        // mConnectType is CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC
        assertThrows(IllegalStateException.class, builder::build);

        builder.setDemoMode(false);
        // Throws IllegalStateException as mIsEmergencyMode is true but
        // mConnectType is CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC
        assertThrows(IllegalStateException.class, builder::build);

        builder.setEmergencyMode(false);
        EnableRequestAttributes attributes = builder.build();
        assertTrue(
                "Expected EnableRequestAttributes to be enabled (true), but was false",
                attributes.isEnabled());
        assertEquals(CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC, attributes.getConnectType());
        assertEquals(SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER,
                attributes.getSatelliteEnablementRequestReason());
        assertTrue(
                "Expected prioritized scanning to be required (true), but was false",
                attributes.isPrioritizedScanningRequired());
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL_26Q4)
    public void testEnableResponseWithRestrictions() {
        int[] requestReasons = {SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER};
        int[] restrictions = {
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER,
                SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_POWER
        };
        EnableResponse response = new EnableResponse(true, true, true, requestReasons,
                restrictions);

        assertTrue("Expected response to be enabled (true), but was false", response.isEnabled());
        assertTrue(
                "Expected response to be in emergency mode (true), but was false",
                response.isEmergencyMode());
        assertTrue(
                "Expected response to be in demo mode (true), but was false",
                response.isDemoMode());
        assertEquals(Arrays.toString(requestReasons),
                Arrays.toString(response.getSatelliteEnablementRequestReasons()));
        assertEquals(Arrays.toString(restrictions), Arrays.toString(response.getRestrictions()));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL)
    public void testSatelliteEnablementRequestReason() {
        assertEquals(0, SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_UNKNOWN);
        assertEquals(1, SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_PURCHASE);
        assertEquals(2, SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER);
        assertEquals(3, SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_POWER);
        assertEquals(4, SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_CARRIER_CONFIG_UPDATE);
        assertEquals(5, SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_ENTITLEMENT);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL_26Q4)
    public void testSatelliteCommunicationRestrictionReason() {
        assertEquals(0, SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_USER);
        assertEquals(1, SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION);
        assertEquals(2, SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_ENTITLEMENT);
        assertEquals(3, SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_CARRIER_CONFIG);
        assertEquals(4, SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_POWER);
        assertEquals(5, SatelliteManager.SATELLITE_COMMUNICATION_RESTRICTION_REASON_PROVISION);
    }

    @Test
    public void testKeyEnableResponse() {
        assertEquals("enable_response", SatelliteManager.KEY_ENABLE_RESPONSE);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL)
    public void testRequestSatelliteEnabledWithEnableRequestAttributes() {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> error = new LinkedBlockingQueue<>(1);

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class, () -> sSatelliteManager.requestEnabled(
                1,
                new EnableRequestAttributes.Builder(true).build(),
                getContext().getMainExecutor(), error::offer));
        assertThrows(SecurityException.class, () -> sSatelliteManager.requestEnabled(
                1,
                new EnableRequestAttributes.Builder(false).build(),
                getContext().getMainExecutor(), error::offer));
    }

    @Test
    public void testRequestIsSatelliteEnabled() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<Boolean> enabled = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<Boolean, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Boolean result) {
                        Log.d(TAG, "onResult: result=" + result);
                        enabled.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        Log.d(TAG, "onError: onError=" + exception);
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class, () -> sSatelliteManager.requestIsEnabled(
                getContext().getMainExecutor(), receiver));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL)
    public void testRequestIsSatelliteEnabledWithEnableRequestAttributes() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<EnableResponse> enableResponse =
                new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<EnableResponse, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(EnableResponse result) {
                        Log.d(TAG, "onResult: result=" + result);
                        enableResponse.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        Log.d(TAG, "onError: exception=" + exception);
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class, () -> sSatelliteManager.requestIsEnabled(
                1,
                CARRIER_ROAMING_NTN_CONNECT_MANUAL,
                getContext().getMainExecutor(), receiver));
    }

    @Test
    public void testRequestIsSatelliteSupported() throws Exception {
        if (!shouldTestSatellite()) return;

        final AtomicReference<Boolean> supported = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        OutcomeReceiver<Boolean, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Boolean result) {
                        supported.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        errorCode.set(exception.getErrorCode());
                        latch.countDown();
                    }
                };

        sSatelliteManager.requestIsSupported(getContext().getMainExecutor(),
                receiver);
        assertTrue(latch.await(TIMEOUT, TimeUnit.MILLISECONDS));

        Integer error = errorCode.get();
        Boolean isSupported = supported.get();
        if (error == null) {
            assertNotNull(isSupported);
            Log.d(TAG, "testRequestIsSatelliteSupported isSupported=" + isSupported);
        } else {
            assertNull(isSupported);
            Log.d(TAG, "testRequestIsSatelliteSupported error=" + error);
        }
    }

    @Test
    public void testRequestSatelliteCapabilities() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<SatelliteCapabilities> capabilities = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<SatelliteCapabilities, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(SatelliteCapabilities result) {
                        capabilities.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class, () -> sSatelliteManager.requestCapabilities(
                getContext().getMainExecutor(), receiver));
    }

    @Test
    public void testSatelliteModemStateChanged() {
        if (!shouldTestSatellite()) return;

        SatelliteModemStateCallbackTest callback = new SatelliteModemStateCallbackTest();

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.registerForModemStateChanged(
                                getContext().getMainExecutor(), callback));

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () -> sSatelliteManager.unregisterForModemStateChanged(callback));

        if (!sIsSatelliteSupported) {
            Log.d(TAG, "Satellite is not supported on the device");
            return;
        }


        grantSatellitePermission();

        if (!isSatelliteProvisioned()) {
            Log.d(TAG, "Satellite is not provisioned yet");
            return;
        }

        boolean originalEnabledState = isSatelliteEnabled();
        boolean registerCallback = false;
        if (originalEnabledState) {
            registerCallback = true;

            long registerResult =
                    sSatelliteManager.registerForModemStateChanged(
                            getContext().getMainExecutor(), callback);
            assertEquals(
                    "registerForModemStateChanged should be successful",
                    SatelliteManager.SATELLITE_RESULT_SUCCESS,
                    registerResult);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));

            requestSatelliteEnabled(false);

            assertTrue("Timed out waiting for modem to turn off", callback.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
        }
        if (!registerCallback) {
            long registerResult =
                    sSatelliteManager.registerForModemStateChanged(
                            getContext().getMainExecutor(), callback);
            assertEquals(
                    "registerForModemStateChanged should be successful",
                    SatelliteManager.SATELLITE_RESULT_SUCCESS,
                    registerResult);
            assertTrue("Timed out waiting for modem state change", callback.waitUntilResult(1));
            assertEquals(SatelliteManager.SATELLITE_MODEM_STATE_OFF, callback.modemState);
        }

        requestSatelliteEnabled(true);
        assertTrue(
                "Timed out waiting for modem to be idle or not connected",
                callback.waitUntilModemIdleOrNotConnected());
        assertTrue("Satellite should be enabled", isSatelliteEnabled());

        SatelliteModemStateCallbackTest callback1 = new SatelliteModemStateCallbackTest();
        long registerResult =
                sSatelliteManager.registerForModemStateChanged(
                        getContext().getMainExecutor(), callback1);
        assertEquals(
                "registerForModemStateChanged should be successful",
                SatelliteManager.SATELLITE_RESULT_SUCCESS,
                registerResult);
        assertTrue("Timed out waiting for modem state change", callback1.waitUntilResult(1));
        assertTrue(
                "Modem state should be IDLE or NOT_CONNECTED",
                SatelliteManager.SATELLITE_MODEM_STATE_IDLE == callback1.modemState
                        || SatelliteManager.SATELLITE_MODEM_STATE_NOT_CONNECTED
                                == callback1.modemState);
        sSatelliteManager.unregisterForModemStateChanged(callback);

        if (!originalEnabledState) {
            // Restore original modem enabled state.
            requestSatelliteEnabled(false);

            assertTrue("Timed out waiting for modem to turn off", callback1.waitUntilModemOff());
            assertFalse(isSatelliteEnabled());
        }
        sSatelliteManager.unregisterForModemStateChanged(callback1);
    }

    @Test
    public void testSatelliteDatagramCallback() throws Exception {
        if (!shouldTestSatellite()) return;

        SatelliteDatagramCallbackTest callback = new SatelliteDatagramCallbackTest();

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.registerForIncomingDatagram(
                                getContext().getMainExecutor(), callback));

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () -> sSatelliteManager.unregisterForIncomingDatagram(callback));
    }

    @Test
    public void testPollPendingSatelliteDatagrams() throws Exception {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.pollPendingDatagrams(
                                getContext().getMainExecutor(), resultListener::offer));
    }

    @Test
    public void testSendSatelliteDatagram() {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> resultListener = new LinkedBlockingQueue<>(1);

        String mText = "This is a test datagram message";
        SatelliteDatagram datagram = new SatelliteDatagram(mText.getBytes());

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.sendDatagram(
                                SatelliteManager.DATAGRAM_TYPE_SOS_MESSAGE,
                                datagram,
                                true,
                                getContext().getMainExecutor(),
                                resultListener::offer));
        // TODO: add detailed test
    }

    @Test
    public void testRequestIsSatelliteCommunicationAllowedForCurrentLocation() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<Boolean> enabled = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<Boolean, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Boolean result) {
                        enabled.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class, () -> sSatelliteManager.requestIsEnabled(
                getContext().getMainExecutor(), receiver));
    }

    @Test
    public void testRequestTimeForNextSatelliteVisibility() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<Duration> nextVisibilityDuration = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<Duration, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Duration result) {
                        nextVisibilityDuration.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.requestTimeForNextSatelliteVisibility(
                        getContext().getMainExecutor(), receiver));
    }

    @Test
    public void testRequestSelectedNbIotSatelliteSubscriptionId() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<Integer> selectedSubscriptionId = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<Integer, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Integer result) {
                        selectedSubscriptionId.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.requestSelectedNbIotSatelliteSubscriptionId(
                        getContext().getMainExecutor(), receiver));
    }

    @Test
    public void testRegisterForSelectedNbIotSatelliteSubscriptionChanged() {
        if (!shouldTestSatellite()) return;

        SelectedNbIotSatelliteSubscriptionCallback callback =
                selectedSubId ->
                        logd("onSelectedNbIotSatelliteSubscriptionChanged(" + selectedSubId + ")");

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForSelectedNbIotSatelliteSubscriptionChanged(
                        getContext().getMainExecutor(), callback));
    }

    @Test
    public void testUnregisterForSelectedNbIotSatelliteSubscriptionChanged() {
        if (!shouldTestSatellite()) return;

        SelectedNbIotSatelliteSubscriptionCallback callback =
                selectedSubId ->
                        logd("onSelectedNbIotSatelliteSubscriptionChanged(" + selectedSubId + ")");

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForSelectedNbIotSatelliteSubscriptionChanged(
                        getContext().getMainExecutor(), callback));
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.unregisterForSelectedNbIotSatelliteSubscriptionChanged(
                        callback));
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_SYSTEM_APIS)
    public void testRegisterForSelectedNbIotSatelliteSubscriptionChangedWithNull() {
        if (!shouldTestSatellite()) return;

        grantSatellitePermission();

        SelectedNbIotSatelliteSubscriptionCallback callback =
                selectedSubId -> logd("onSelectedNbIotSatelliteSubscriptionChanged("
                        + selectedSubId + ")");

        assertThrows(
                NullPointerException.class,
                () ->
                        sSatelliteManager.registerForSelectedNbIotSatelliteSubscriptionChanged(
                                null, callback));
        assertThrows(
                NullPointerException.class,
                () ->
                        sSatelliteManager.registerForSelectedNbIotSatelliteSubscriptionChanged(
                                getContext().getMainExecutor(), null));

        revokeSatellitePermission();
    }

    @Test
    public void testRequestSatelliteAttachEnabledForCarrier() throws Exception {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> error = new LinkedBlockingQueue<>(1);

        // Throws IllegalArgumentException as it has SubscriptionManager.INVALID_SUBSCRIPTION_ID.
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        sSatelliteManager.requestAttachEnabledForCarrier(
                                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                                true,
                                getContext().getMainExecutor(),
                                error::offer));
        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.requestAttachEnabledForCarrier(
                                SUB_ID_0, true, getContext().getMainExecutor(), error::offer));
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.requestAttachEnabledForCarrier(
                                SUB_ID_0, false, getContext().getMainExecutor(), error::offer));
    }

    @Test
    public void testRequestIsSatelliteAttachEnabledForCarrier() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<Boolean> enabled = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<Boolean, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Boolean result) {
                        Log.d(TAG, "onResult: result=" + result);
                        enabled.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        Log.d(TAG, "onError: onError=" + exception);
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws IllegalArgumentException as it has SubscriptionManager.INVALID_SUBSCRIPTION_ID.
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        sSatelliteManager.requestIsAttachEnabledForCarrier(
                                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                                getContext().getMainExecutor(),
                                receiver));

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.requestIsAttachEnabledForCarrier(
                                SUB_ID_0, getContext().getMainExecutor(), receiver));
    }

    @Test
    public void testAddSatelliteAttachRestrictionForCarrier() {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> error = new LinkedBlockingQueue<>(1);

        // Throws IllegalArgumentException as it has SubscriptionManager.INVALID_SUBSCRIPTION_ID.
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        sSatelliteManager.addAttachRestrictionForCarrier(
                                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION,
                                getContext().getMainExecutor(),
                                error::offer));

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.addAttachRestrictionForCarrier(
                                SUB_ID_0,
                                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION,
                                getContext().getMainExecutor(),
                                error::offer));
    }

    @Test
    public void testRemoveSatelliteAttachRestrictionForCarrier() {
        if (!shouldTestSatellite()) return;

        LinkedBlockingQueue<Integer> error = new LinkedBlockingQueue<>(1);

        // Throws IllegalArgumentException as it has SubscriptionManager.INVALID_SUBSCRIPTION_ID.
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        sSatelliteManager.removeAttachRestrictionForCarrier(
                                SubscriptionManager.INVALID_SUBSCRIPTION_ID,
                                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION,
                                getContext().getMainExecutor(),
                                error::offer));

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.removeAttachRestrictionForCarrier(
                                SUB_ID_0,
                                SATELLITE_COMMUNICATION_RESTRICTION_REASON_GEOLOCATION,
                                getContext().getMainExecutor(),
                                error::offer));
    }

    @Test
    public void testGetSatelliteCommunicationRestrictionReasons() {
        if (!shouldTestSatellite()) return;

        // Throws IllegalArgumentException as it has SubscriptionManager.INVALID_SUBSCRIPTION_ID.
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        sSatelliteManager.getAttachRestrictionReasonsForCarrier(
                                SubscriptionManager.INVALID_SUBSCRIPTION_ID));

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () -> sSatelliteManager.getAttachRestrictionReasonsForCarrier(SUB_ID_0));
    }

    @Test
    public void testRequestNtnSignalStrength() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<NtnSignalStrength> enabled = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<NtnSignalStrength, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(NtnSignalStrength result) {
                        Log.d(TAG, "onResult: result=" + result);
                        enabled.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        Log.d(TAG, "onError: onError=" + exception);
                        errorCode.set(exception.getErrorCode());
                    }
                };
        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.requestNtnSignalStrength(getContext().getMainExecutor(),
                        receiver));
    }

    @Test
    public void testRegisterForNtnSignalStrengthChanged() {
        if (!shouldTestSatellite()) return;

        NtnSignalStrengthCallback callback = new NtnSignalStrengthCallback() {
            @Override
            public void onNtnSignalStrengthChanged(@NonNull NtnSignalStrength ntnSignalStrength) {
                logd("onNtnSignalStrengthChanged(" + ntnSignalStrength + ")");
            }
        };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForNtnSignalStrengthChanged(
                        getContext().getMainExecutor(), callback));
    }

    @Test
    public void testUnregisterForNtnSignalStrengthChanged() {
        if (!shouldTestSatellite()) return;

        NtnSignalStrengthCallback callback = new NtnSignalStrengthCallback() {
            @Override
            public void onNtnSignalStrengthChanged(@NonNull NtnSignalStrength ntnSignalStrength) {
                logd("onNtnSignalStrengthChanged(" + ntnSignalStrength + ")");
            }
        };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForNtnSignalStrengthChanged(
                        getContext().getMainExecutor(), callback));
        try {
            sSatelliteManager.unregisterForNtnSignalStrengthChanged(callback);
            fail("Expected IllegalArgumentException or SecurityException");
        } catch (IllegalArgumentException | SecurityException ex) {
            assertTrue(
                    "Expected IllegalArgumentException or SecurityException, but got: " + ex,
                    ex instanceof IllegalArgumentException || ex instanceof SecurityException);
            logd(ex.toString());
        }
    }

    @Test
    public void testRegisterForSatelliteCapabilitiesChanged() {
        if (!shouldTestSatellite()) return;

        SatelliteCapabilitiesCallback callback =
                capabilities -> logd("onSatelliteCapabilitiesChanged(" + capabilities + ")");

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForCapabilitiesChanged(
                        getContext().getMainExecutor(), callback));
    }

    @Test
    public void testUnregisterForSatelliteCapabilitiesChanged() {
        if (!shouldTestSatellite()) return;

        SatelliteCapabilitiesCallback callback =
                capabilities -> logd("onSatelliteCapabilitiesChanged(" + capabilities + ")");

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForCapabilitiesChanged(
                        getContext().getMainExecutor(), callback));
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.unregisterForCapabilitiesChanged(callback));
    }

    @Test
    public void testGetAggregateSatellitePlmnListForCarrier() {
        if (!shouldTestSatellite()) return;

        // Throws IllegalArgumentException as it has SubscriptionManager.INVALID_SUBSCRIPTION_ID.
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        sSatelliteManager.getSatellitePlmnsForCarrier(
                                SubscriptionManager.INVALID_SUBSCRIPTION_ID));

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () -> sSatelliteManager.getSatellitePlmnsForCarrier(SUB_ID_0));
    }

    @Test
    public void testGetAllSatellitePlmns() {
        if (!shouldTestSatellite()) return;

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () -> sSatelliteManager.getAllSatellitePlmns());
    }

    @Test
    public void testRegisterForSatelliteSupportedStateChanged() {
        if (!shouldTestSatellite()) return;

        SatelliteSupportedStateCallbackTest satelliteSupportedStateCallback =
                new SatelliteSupportedStateCallbackTest();

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForSupportedStateChanged(
                        getContext().getMainExecutor(), satelliteSupportedStateCallback));
    }

    @Test
    public void testRegisterForCommunicationAccessStateChanged() {
        if (!shouldTestSatellite()) return;

        SatelliteCommunicationAccessStateCallbackTest satelliteCommunicationAllowedStateCallback =
                new SatelliteCommunicationAccessStateCallbackTest();

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.registerForCommunicationAccessStateChanged(
                                getContext().getMainExecutor(),
                                satelliteCommunicationAllowedStateCallback));
    }

    @Test
    public void testUnregisterForCommunicationAccessStateChanged() {
        if (!shouldTestSatellite()) return;

        SatelliteCommunicationAccessStateCallbackTest satelliteCommunicationAllowedStateCallback =
                new SatelliteCommunicationAccessStateCallbackTest();

        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.registerForCommunicationAccessStateChanged(
                                getContext().getMainExecutor(),
                                satelliteCommunicationAllowedStateCallback));

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(
                SecurityException.class,
                () ->
                        sSatelliteManager.unregisterForCommunicationAccessStateChanged(
                                satelliteCommunicationAllowedStateCallback));
    }

    @Test
    public void testRequestSatelliteSubscriberProvisionStatus() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<List<SatelliteSubscriberProvisionStatus>> enabled =
                new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<List<SatelliteSubscriberProvisionStatus>,
                SatelliteManager.SatelliteException>
                receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(List<SatelliteSubscriberProvisionStatus> result) {
                        Log.d(TAG, "onResult: result.size=" + result.size());
                        enabled.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        Log.d(TAG, "onError: onError=" + exception);
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.requestSatelliteSubscriberProvisionStatus(
                        getContext().getMainExecutor(), receiver));
    }

    @Test
    public void testRequestSatelliteDisplayName() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<CharSequence> displayNameForSubscription = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        OutcomeReceiver<CharSequence, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(CharSequence result) {
                        displayNameForSubscription.set(result);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.requestSatelliteDisplayName(
                        getContext().getMainExecutor(), receiver));
    }

    @Test
    public void testProvisionSatellite() {
        if (!shouldTestSatellite()) return;

        final AtomicReference<Boolean> enabled = new AtomicReference<>();
        final AtomicReference<Integer> errorCode = new AtomicReference<>();
        final int slotId0 = 0;
        final int idType = SatelliteSubscriberInfo.SUBSCRIBER_ID_TYPE_IMSI_MSISDN;
        final List<SatelliteSubscriberInfo> list =
                new ArrayList<>(
                        Collections.singleton(
                                new SatelliteSubscriberInfo.Builder()
                                        .setSubscriberId("09876543")
                                        .setCarrierId(12345)
                                        .setNiddApn("")
                                        .setSubscriptionId(
                                                SubscriptionManager.getSubscriptionId(slotId0))
                                        .setSubscriberIdType(idType)
                                        .build()));
        OutcomeReceiver<Void, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(Void result) {
                        Log.d(TAG, "onResult");
                        enabled.set(true);
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        Log.d(TAG, "onError: onError=" + exception);
                        errorCode.set(exception.getErrorCode());
                    }
                };

        // Throws SecurityException as we do not have SATELLITE_COMMUNICATION permission.
        assertThrows(SecurityException.class,
                () -> sSatelliteManager.provisionSatellite(list, getContext().getMainExecutor(),
                        receiver));
    }

    @Test
    public void testSendIntent_ActionSatelliteSubscribersChanged() {
        if (!shouldTestSatellite()) return;

        Context context = getContext();
        Intent intent = new Intent(ACTION_SATELLITE_SUBSCRIBER_ID_LIST_CHANGED);
        // Throws SecurityException as it is not a system app.
        assertThrows(SecurityException.class, () -> context.sendBroadcast(intent));
    }

    @Test
    public void testRegisterForSatelliteDisallowedReasonsChanged() {
        if (!shouldTestSatellite()) return;

        SatelliteDisallowedReasonsCallback callback = new SatelliteDisallowedReasonsCallback() {
            @Override
            public void onSatelliteDisallowedReasonsChanged(
                    int[] disallowedReasons) {
                logd("onNtnSignalStrengthChanged(" + Arrays.toString(disallowedReasons) + ")");
            }
        };

        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForSatelliteDisallowedReasonsChanged(
                        getContext().getMainExecutor(), callback));
    }

    @Test
    public void testUnregisterForSatelliteDisallowedReasonsChanged() {
        if (!shouldTestSatellite()) return;

        SatelliteDisallowedReasonsCallback callback = new SatelliteDisallowedReasonsCallback() {
            @Override
            public void onSatelliteDisallowedReasonsChanged(
                    int[] disallowedReasons) {
                logd("onNtnSignalStrengthChanged(" + Arrays.toString(disallowedReasons) + ")");
            }
        };

        assertThrows(SecurityException.class,
                () -> sSatelliteManager.registerForSatelliteDisallowedReasonsChanged(
                        getContext().getMainExecutor(), callback));
        try {
            sSatelliteManager.unregisterForSatelliteDisallowedReasonsChanged(callback);
            fail("Expected IllegalArgumentException or SecurityException");
        } catch (IllegalArgumentException | SecurityException ex) {
            assertTrue(
                    "Expected IllegalArgumentException or SecurityException, but got: " + ex,
                    ex instanceof IllegalArgumentException || ex instanceof SecurityException);
            logd(ex.toString());
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_SYSTEM_APIS)
    public void testRegisterForSatelliteDisallowedReasonsChangedWithNull() {
        if (!shouldTestSatellite()) return;

        grantSatellitePermission();

        SatelliteDisallowedReasonsCallback callback = new SatelliteDisallowedReasonsCallback() {
            @Override
            public void onSatelliteDisallowedReasonsChanged(
                    int[] disallowedReasons) {
                logd("onNtnSignalStrengthChanged(" + Arrays.toString(disallowedReasons) + ")");
            }
        };

        assertThrows(
                NullPointerException.class,
                () ->
                        sSatelliteManager.registerForSatelliteDisallowedReasonsChanged(
                                null, callback));
        assertThrows(
                NullPointerException.class,
                () ->
                        sSatelliteManager.registerForSatelliteDisallowedReasonsChanged(
                                getContext().getMainExecutor(), null));

        revokeSatellitePermission();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_25Q4_APIS)
    public void testGetSatelliteDataOptimizedApps() {
        if (!shouldTestSatellite()) return;
        grantSatellitePermission();

        String ctsPackageName = getContext().getPackageName();
        boolean containsCtsApp = false;
        List<String> resApps = sSatelliteManager.getSatelliteDataOptimizedApps();
        assertFalse(resApps.isEmpty());
        for (String packageName : resApps) {
            if (packageName.equals(ctsPackageName)) {
                containsCtsApp = true;
            }
        }
        assertTrue("Expected the CTS app to be present, but it was not found", containsCtsApp);
    }

    /**
     * Verifies the enablement and status reporting logic for satellite in automatic mode. This
     * tests the redirection path from standard enablement to carrier-specific restriction
     * evaluation and checks the status via the automatic connectType.
     */
    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL)
    public void testAutomaticSatelliteToggleAndStatus() throws Exception {
        if (!shouldTestSatellite()) return;

        grantSatellitePermission();
        try {
            if (!sIsSatelliteSupported) return;

            LinkedBlockingQueue<Integer> resultQueue = new LinkedBlockingQueue<>(1);

            // 1. Create attributes for User-initiated Enablement in Automatic Mode
            EnableRequestAttributes enableAttributes =
                    new EnableRequestAttributes.Builder(true)
                            .setConnectType(CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                            .setSatelliteEnablementRequestReason(
                                    SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER)
                            .build();

            // Request Enable: triggers PhoneInterfaceManager -> SatelliteController evaluation
            sSatelliteManager.requestEnabled(
                    SUB_ID_0, enableAttributes, getContext().getMainExecutor(), resultQueue::offer);
            Integer errorCode = resultQueue.poll(TIMEOUT, TimeUnit.MILLISECONDS);
            assertNotNull("Timeout waiting for requestEnabled result", errorCode);

            // If success, verify that the status reflects enablement (no user restriction)
            if (errorCode == SatelliteManager.SATELLITE_RESULT_SUCCESS) {
                verifyAutomaticIsEnabledStatus(SUB_ID_0, true);
            }

            // 2. Create attributes for User-initiated Disablement in Automatic Mode
            EnableRequestAttributes disableAttributes =
                    new EnableRequestAttributes.Builder(false)
                            .setConnectType(CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                            .setSatelliteEnablementRequestReason(
                                    SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_USER)
                            .build();

            resultQueue.clear();
            sSatelliteManager.requestEnabled(
                    SUB_ID_0,
                    disableAttributes,
                    getContext().getMainExecutor(),
                    resultQueue::offer);
            errorCode = resultQueue.poll(TIMEOUT, TimeUnit.MILLISECONDS);
            assertNotNull("Timeout waiting for disable request result", errorCode);

            // If disable succeeded, verify that status reflects 'disabled' (restriction added)
            if (errorCode == SatelliteManager.SATELLITE_RESULT_SUCCESS) {
                verifyAutomaticIsEnabledStatus(SUB_ID_0, false);
            }
        } finally {
            revokeSatellitePermission();
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SATELLITE_UPSELL)
    public void testAutomaticSatelliteToggle_NotUser_ReturnsNotSupported() throws Exception {
        if (!shouldTestSatellite()) return;

        grantSatellitePermission();
        try {
            if (!sIsSatelliteSupported) return;

            int[] nonUserReasons = {
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_UNKNOWN,
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_PURCHASE,
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_POWER,
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_CARRIER_CONFIG_UPDATE,
                SatelliteManager.SATELLITE_ENABLEMENT_REQUEST_REASON_ENTITLEMENT
            };

            for (int reason : nonUserReasons) {
                LinkedBlockingQueue<Integer> resultQueue = new LinkedBlockingQueue<>(1);

                EnableRequestAttributes enableAttributes =
                        new EnableRequestAttributes.Builder(true)
                                .setConnectType(CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC)
                                .setSatelliteEnablementRequestReason(reason)
                                .build();

                sSatelliteManager.requestEnabled(
                        SUB_ID_0,
                        enableAttributes,
                        getContext().getMainExecutor(),
                        resultQueue::offer);
                Integer errorCode = resultQueue.poll(TIMEOUT, TimeUnit.MILLISECONDS);
                assertNotNull("Timeout waiting for requestEnabled result", errorCode);

                int expectedCode = SatelliteManager.SATELLITE_RESULT_REQUEST_NOT_SUPPORTED;
                assertEquals(expectedCode, errorCode.intValue());
            }
        } finally {
            revokeSatellitePermission();
        }
    }

    /** Helper to query enablement status specifically for the Automatic connection type. */
    private void verifyAutomaticIsEnabledStatus(int subId, boolean expectedEnabled)
            throws Exception {
        final AtomicReference<EnableResponse> enableResponse = new AtomicReference<>();
        final AtomicReference<Integer> statusErrorCode = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        OutcomeReceiver<EnableResponse, SatelliteManager.SatelliteException> receiver =
                new OutcomeReceiver<>() {
                    @Override
                    public void onResult(EnableResponse result) {
                        enableResponse.set(result);
                        latch.countDown();
                    }

                    @Override
                    public void onError(SatelliteManager.SatelliteException exception) {
                        statusErrorCode.set(exception.getErrorCode());
                        latch.countDown();
                    }
                };

        // ConnectType automatic triggers the logic that checks carrier restrictions
        sSatelliteManager.requestIsEnabled(
                subId,
                CARRIER_ROAMING_NTN_CONNECT_AUTOMATIC,
                getContext().getMainExecutor(),
                receiver);

        assertTrue(
                "Timeout waiting for requestIsEnabled result",
                latch.await(TIMEOUT, TimeUnit.MILLISECONDS));

        if (statusErrorCode.get() == null) {
            assertNotNull("EnableResponse should not be null", enableResponse.get());
            assertEquals(
                    "Satellite enabled status mismatch in automatic mode",
                    expectedEnabled,
                    enableResponse.get().isEnabled());
        } else {
            fail("requestIsEnabled failed with error: " + statusErrorCode.get());
        }
    }
}
