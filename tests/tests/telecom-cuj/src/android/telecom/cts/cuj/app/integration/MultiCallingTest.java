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

package android.telecom.cts.cuj.app.integration;

import static android.telecom.Call.STATE_ACTIVE;
import static android.telecom.Call.STATE_DISCONNECTED;
import static android.telecom.Call.STATE_HOLDING;
import static android.telecom.cts.apps.TelecomTestApp.ConnectionServiceVoipAppMain;
import static android.telecom.cts.apps.TelecomTestApp.ManagedConnectionServiceApp;
import static android.telecom.cts.apps.TelecomTestApp.TransactionalVoipAppMain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.telecom.Call;
import android.telecom.CallAttributes;
import android.telecom.VideoProfile;
import android.telecom.cts.apps.AppControlWrapper;
import android.telecom.cts.apps.Condition;
import android.telecom.cts.apps.WaitUntil;
import android.telecom.cts.cuj.BaseAppVerifier;
import android.telecom.cts.cuj.CujInCallService;

import android.platform.test.annotations.RequiresFlagsEnabled;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.util.ArrayList;
import java.util.List;

/**
 * This test class should be used to test calling scenarios involving multiple calling applications
 */
@RunWith(JUnit4.class)
public class MultiCallingTest extends BaseAppVerifier {

    /**
     * Test the scenario where there is an <b>MANAGED</b> ongoing call and a new <b>MANAGED</b>
     * incoming call is answered on the <b>SAME</b> application. The expectation is the previous
     * active call is placed on hold through a callback and the incoming call is answered. There
     * should never be two active calls at once.
     */
    @Test
    public void testMultiCalling_SingleApp_ManagedApp() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        CallAttributes outgoingAttributes =
                getDefaultAttributes(ManagedConnectionServiceApp, true /*isOutgoing*/);
        CallAttributes incomingAttributes =
                getDefaultAttributes(ManagedConnectionServiceApp, false /*isOutgoing*/);
        AppControlWrapper managedApp = null;

        try {
            managedApp = bindToApp(ManagedConnectionServiceApp);

            String mo = addCallAndVerify(managedApp, outgoingAttributes);
            setCallStateAndVerify(managedApp, mo, STATE_ACTIVE);

            String mt = addCallAndVerify(managedApp, incomingAttributes);
            answerViaInCallServiceAndVerify(mt, VideoProfile.STATE_AUDIO_ONLY);
            verifyCallIsInState(mo, STATE_HOLDING);

            setCallStateAndVerify(managedApp, mt, STATE_DISCONNECTED);
            setCallStateAndVerify(managedApp, mo, STATE_ACTIVE);
            setCallStateAndVerify(managedApp, mo, STATE_DISCONNECTED);
        } finally {
            tearDownApp(managedApp);
        }
    }

    /**
     * Test the scenario where there is an <b>SELF-MANAGED (backed by a ConnectionService) </b>
     * ongoing call and a new <b>SELF-MANAGED (backed by a ConnectionService) </b> incoming call is
     * answered on the <b>SAME</b> application. The expectation is the previous active call is
     * placed on hold through a callback and the incoming call is answered. There should never be
     * two active calls at once.
     */
    @Test
    public void testMultiCalling_SingleApp_ConnectionServiceVoipAppMain() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        CallAttributes outgoingAttributes =
                getDefaultAttributes(ConnectionServiceVoipAppMain, true /*isOutgoing*/);
        CallAttributes incomingAttributes =
                getDefaultAttributes(ConnectionServiceVoipAppMain, false /*isOutgoing*/);
        AppControlWrapper voipCsApp = null;
        try {
            voipCsApp = bindToApp(ConnectionServiceVoipAppMain);

            String mo = addCallAndVerify(voipCsApp, outgoingAttributes);
            setCallStateAndVerify(voipCsApp, mo, STATE_ACTIVE);

            String mt = addCallAndVerify(voipCsApp, incomingAttributes);
            setCallStateAndVerify(voipCsApp, mt, STATE_ACTIVE);
            verifyCallIsInState(mo, STATE_HOLDING);

            setCallStateAndVerify(voipCsApp, mt, STATE_DISCONNECTED);
            setCallStateAndVerify(voipCsApp, mo, STATE_ACTIVE);
            setCallStateAndVerify(voipCsApp, mo, STATE_DISCONNECTED);
        } finally {
            tearDownApp(voipCsApp);
        }
    }

    /**
     * Test the scenario where there is an <b>SELF-MANAGED (backed by a TransactionalService) </b>
     * ongoing call and a new <b>SELF-MANAGED (backed by a TransactionalService) </b> incoming call
     * is answered on the <b>SAME</b> application. The expectation is the previous active call is
     * placed on hold through a callback and the incoming call is answered. There should never be
     * two active calls at once.
     */
    @Test
    public void testMultiCalling_SingleApp_TransactionalApp() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        CallAttributes outgoingAttributes =
                getDefaultAttributes(TransactionalVoipAppMain, true /*isOutgoing*/);
        CallAttributes incomingAttributes =
                getDefaultAttributes(TransactionalVoipAppMain, false /*isOutgoing*/);
        AppControlWrapper transactionalApp = null;
        try {
            transactionalApp = bindToApp(TransactionalVoipAppMain);

            String mo = addCallAndVerify(transactionalApp, outgoingAttributes);
            setCallStateAndVerify(transactionalApp, mo, STATE_ACTIVE);

            String mt = addCallAndVerify(transactionalApp, incomingAttributes);
            setCallStateAndVerify(transactionalApp, mt, STATE_ACTIVE);
            verifyCallIsInState(mo, STATE_HOLDING);

            setCallStateAndVerify(transactionalApp, mt, STATE_DISCONNECTED);
            setCallStateAndVerify(transactionalApp, mo, STATE_ACTIVE);
            setCallStateAndVerify(transactionalApp, mo, STATE_DISCONNECTED);
        } finally {
            tearDownApp(transactionalApp);
        }
    }

    /*********************************************************************************************
     *                               Multiple Apps
     * *******************************************************************************************/

    /**
     * Test the scenario where there is an <b>MANAGED</b> ongoing call and a new <b>SELF-MANAGED
     * (backed by a TransactionalService) </b> incoming call is answered on <b>DIFFERENT</b>
     * applications. The expectation is the previous active call is placed on hold through a
     * callback and the incoming call is answered. There should never be two active calls at once.
     */
    @Test
    public void testManagedAndTransactional() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        CallAttributes outgoingAttributes =
                getDefaultAttributes(ManagedConnectionServiceApp, true /*isOutgoing*/);
        CallAttributes incomingAttributes =
                getDefaultAttributes(TransactionalVoipAppMain, false /*isOutgoing*/);
        AppControlWrapper managedApp = null;
        AppControlWrapper transactionalApp = null;

        try {
            managedApp = bindToApp(ManagedConnectionServiceApp);
            String mo = addCallAndVerify(managedApp, outgoingAttributes);
            setCallStateAndVerify(managedApp, mo, STATE_ACTIVE);

            transactionalApp = bindToApp(TransactionalVoipAppMain);
            String mt = addCallAndVerify(transactionalApp, incomingAttributes);
            setCallStateAndVerify(transactionalApp, mt, STATE_ACTIVE);
            verifyCallIsInState(mo, STATE_HOLDING);

            setCallStateAndVerify(transactionalApp, mt, STATE_DISCONNECTED);
            setCallStateAndVerify(managedApp, mo, STATE_ACTIVE);
            setCallStateAndVerify(managedApp, mo, STATE_DISCONNECTED);
        } finally {
            List<AppControlWrapper> controls = new ArrayList<>();
            controls.add(managedApp);
            controls.add(transactionalApp);
            tearDownApps(controls);
        }
    }

    /**
     * Test the scenario where there is an <b>SELF-MANAGED (backed by a TransactionalService) </b>
     * ongoing call and a new <b>MANAGED</b> incoming call is answered on <b>DIFFERENT</b>
     * applications. The expectation is the previous active call is placed on hold through a
     * callback and the incoming call is answered. There should never be two active calls at once.
     */
    @Test
    public void testTransactionalAndManaged() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        CallAttributes outgoingAttributes =
                getDefaultAttributes(TransactionalVoipAppMain, true /*isOutgoing*/);
        CallAttributes incomingAttributes =
                getDefaultAttributes(ManagedConnectionServiceApp, false /*isOutgoing*/);
        AppControlWrapper transactionalApp = null;
        AppControlWrapper managedApp = null;

        try {
            transactionalApp = bindToApp(TransactionalVoipAppMain);
            String mo = addCallAndVerify(transactionalApp, outgoingAttributes);
            setCallStateAndVerify(transactionalApp, mo, STATE_ACTIVE);

            managedApp = bindToApp(ManagedConnectionServiceApp);
            String mt = addCallAndVerify(managedApp, incomingAttributes);
            answerViaInCallServiceAndVerify(mt, VideoProfile.STATE_AUDIO_ONLY);
            verifyCallIsInState(mo, STATE_HOLDING);

            setCallStateAndVerify(managedApp, mt, STATE_DISCONNECTED);
            setCallStateAndVerify(transactionalApp, mo, STATE_ACTIVE);
            setCallStateAndVerify(transactionalApp, mo, STATE_DISCONNECTED);
        } finally {
            List<AppControlWrapper> controls = new ArrayList<>();
            controls.add(transactionalApp);
            controls.add(managedApp);
            tearDownApps(controls);
        }
    }

    /**
     * Test the scenario where there is an <b>MANAGED</b> ongoing call and a new <b>SELF-MANAGED
     * (backed by a ConnectionService) </b> incoming call is answered on <b>DIFFERENT</b>
     * applications. The expectation is the previous active call is placed on hold through a
     * callback and the incoming call is answered. There should never be two active calls at once.
     */
    @Test
    public void testManagedAndSelfManaged() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        CallAttributes outgoingAttributes =
                getDefaultAttributes(ManagedConnectionServiceApp, true /*isOutgoing*/);
        CallAttributes incomingAttributes =
                getDefaultAttributes(ConnectionServiceVoipAppMain, false /*isOutgoing*/);
        AppControlWrapper managedApp = null;
        AppControlWrapper csApp = null;

        try {
            managedApp = bindToApp(ManagedConnectionServiceApp);
            String mo = addCallAndVerify(managedApp, outgoingAttributes);
            setCallStateAndVerify(managedApp, mo, STATE_ACTIVE);

            csApp = bindToApp(ConnectionServiceVoipAppMain);
            String mt = addCallAndVerify(csApp, incomingAttributes);
            setCallStateAndVerify(csApp, mt, STATE_ACTIVE);
            verifyCallIsInState(mo, STATE_HOLDING);

            setCallStateAndVerify(csApp, mt, STATE_DISCONNECTED);
            setCallStateAndVerify(managedApp, mo, STATE_ACTIVE);
            setCallStateAndVerify(managedApp, mo, STATE_DISCONNECTED);
        } finally {
            List<AppControlWrapper> controls = new ArrayList<>();
            controls.add(managedApp);
            controls.add(csApp);
            tearDownApps(controls);
        }
    }

    /**
     * Test the scenario where there is a <b>SELF-MANAGED (backed by a ConnectionService) </b>
     * ongoing call and a new <b>MANAGED</b> incoming call is answered on <b>DIFFERENT</b>
     * applications. The expectation is the previous active call is placed on hold through a
     * callback and the incoming call is answered. There should never be two active calls at once.
     */
    @Test
    public void testSelfManagedAndManaged() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        CallAttributes outgoingAttributes =
                getDefaultAttributes(ConnectionServiceVoipAppMain, true /*isOutgoing*/);
        CallAttributes incomingAttributes =
                getDefaultAttributes(ManagedConnectionServiceApp, false /*isOutgoing*/);
        AppControlWrapper csApp = null;
        AppControlWrapper managedApp = null;

        try {
            csApp = bindToApp(ConnectionServiceVoipAppMain);
            String mo = addCallAndVerify(csApp, outgoingAttributes);
            setCallStateAndVerify(csApp, mo, STATE_ACTIVE);

            managedApp = bindToApp(ManagedConnectionServiceApp);
            String mt = addCallAndVerify(managedApp, incomingAttributes);
            answerViaInCallServiceAndVerify(mt, VideoProfile.STATE_AUDIO_ONLY);
            verifyCallIsInState(mo, STATE_HOLDING);

            setCallStateAndVerify(managedApp, mt, STATE_DISCONNECTED);
            setCallStateAndVerify(csApp, mo, STATE_ACTIVE);
            setCallStateAndVerify(csApp, mo, STATE_DISCONNECTED);
        } finally {
            List<AppControlWrapper> controls = new ArrayList<>();
            controls.add(csApp);
            controls.add(managedApp);
            tearDownApps(controls);
        }
    }

    /**
     * Asserts that rejecting an incoming self-managed transactional call while another managed call
     * is active correctly transitions the transactional call to the DISCONNECTED state and notifies
     * the bound InCallService instead of silently destroying the call.
     *
     * <p>High-level steps:
     *
     * <ul>
     *   <li>1. Establish an active managed call (simulates HFP/ongoing call) to keep InCallService
     *       bound.
     *   <li>2. Receive an incoming self-managed transactional call (simulates a VoIP app).
     *   <li>3. Obtain the call object from InCallService and reject it via InCallService API.
     *   <li>4. Assert that the transactional call transitions to the DISCONNECTED state.
     *   <li>5. Assert that the transactional call is successfully removed from InCallService.
     *   <li>6. Assert that the original managed call remains active and InCallService stays bound.
     * </ul>
     */
    @Test
    public void testRejectTransactionalCallWithActiveManagedCall() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        CallAttributes outgoingAttributes =
                getDefaultAttributes(ManagedConnectionServiceApp, true /*isOutgoing*/);
        CallAttributes incomingAttributes =
                getDefaultAttributes(TransactionalVoipAppMain, false /*isOutgoing*/);
        AppControlWrapper managedApp = null;
        AppControlWrapper transactionalApp = null;

        try {
            // 1. Start an ongoing Managed call (simulates HFP)
            managedApp = bindToApp(ManagedConnectionServiceApp);
            String mo = addCallAndVerify(managedApp, outgoingAttributes);
            setCallStateAndVerify(managedApp, mo, STATE_ACTIVE);

            // 2. Start an incoming Transactional call (simulates Meet)
            transactionalApp = bindToApp(TransactionalVoipAppMain);
            String mt = addCallAndVerify(transactionalApp, incomingAttributes);

            // 3. Get the Call object for the transactional call from InCallService
            Call call = CujInCallService.getLastAddedCall();
            assertNotNull("Last added call is null", call);

            // 4. Reject the transactional call
            call.reject(true, "Intentionally rejecting the call in test");

            // 5. Verify:
            // (1) transactional call state -> DISCONNECTED
            // (2) transactional call is removed from CujInCallService
            // (3) managed call 'mo' remains ACTIVE (and InCallService stays bound)

            WaitUntil.waitUntilConditionIsTrueOrTimeout(
                    new Condition() {
                        @Override
                        public Object expected() {
                            return STATE_DISCONNECTED;
                        }

                        @Override
                        public Object actual() {
                            return call.getState();
                        }
                    },
                    10000,
                    "Transactional call did not move to DISCONNECTED");

            WaitUntil.waitUntilConditionIsTrueOrTimeout(
                    new Condition() {
                        @Override
                        public Object expected() {
                            return false;
                        }

                        @Override
                        public Object actual() {
                            return CujInCallService.sCallIdToCall.containsKey(mt);
                        }
                    },
                    10000,
                    "Transactional call was not removed from InCallService");

            // Verify managed call is still active
            verifyCallIsInState(mo, STATE_ACTIVE);
            assertTrue("InCallService should still be bound", CujInCallService.isServiceBound());
            setCallStateAndVerify(managedApp, mo, STATE_DISCONNECTED);

        } finally {
            List<AppControlWrapper> controls = new ArrayList<>();
            controls.add(managedApp);
            controls.add(transactionalApp);
            tearDownApps(controls);
        }
    }

    /**
     * Test the scenario where there is a <b>MANAGED</b> ongoing call and a new <b>MANAGED</b>
     * incoming call is answered on the <b>SAME</b> application, and then the calls are conferenced.
     * The expectation is both participants retain unique telemetry IDs.
     */
    @Test
    @RequiresFlagsEnabled(android.telecom.flags.Flags.FLAG_CALL_METRICS_API)
    public void testMultiCalling_SingleApp_ConferenceUniqueTelemetryIds() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        CallAttributes outgoingAttributes =
                getDefaultAttributes(ManagedConnectionServiceApp, true /*isOutgoing*/);
        CallAttributes incomingAttributes =
                getDefaultAttributes(ManagedConnectionServiceApp, false /*isOutgoing*/);
        AppControlWrapper managedApp = null;

        try {
            managedApp = bindToApp(ManagedConnectionServiceApp);

            // Add first call
            String mo = addCallAndVerify(managedApp, outgoingAttributes);
            setCallStateAndVerify(managedApp, mo, STATE_ACTIVE);

            // Add second call
            String mt = addCallAndVerify(managedApp, incomingAttributes);
            answerViaInCallServiceAndVerify(mt, VideoProfile.STATE_AUDIO_ONLY);
            verifyCallIsInState(mo, STATE_HOLDING);

            // Wait for both calls to be added to in-call service
            android.telecom.Call call1 = CujInCallService.sCallIdToCall.get(mo);
            android.telecom.Call call2 = CujInCallService.sCallIdToCall.get(mt);
            assertNotNull("Call 1 should exist", call1);
            assertNotNull("Call 2 should exist", call2);

            // Conference the calls
            call1.conference(call2);

            // Verify telemetry IDs
            int call1TelemetryId = call1.getDetails().getTelemetryId();
            int call2TelemetryId = call2.getDetails().getTelemetryId();

            assertTrue("Call 1 telemetry ID should be valid", call1TelemetryId >= 0);
            assertTrue("Call 2 telemetry ID should be valid", call2TelemetryId >= 0);
            assertTrue("Telemetry IDs must be unique for each participant", call1TelemetryId != call2TelemetryId);

            // Cleanup
            setCallStateAndVerify(managedApp, mo, STATE_DISCONNECTED);
            setCallStateAndVerify(managedApp, mt, STATE_DISCONNECTED);
            WaitUntil.waitUntilConditionIsTrueOrTimeout(
                    new Condition() {
                        @Override
                        public Object expected() {
                            return 0;
                        }

                        @Override
                        public Object actual() {
                            return CujInCallService.getCurrentCallCount();
                        }
                    },
                    10000,
                    "Conference call was not removed from InCallService");
        } finally {
            tearDownApp(managedApp);
        }
    }
}
