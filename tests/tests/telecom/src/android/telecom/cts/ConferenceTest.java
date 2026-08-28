/*
 * Copyright (C) 2015 The Android Open Source Project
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

package android.telecom.cts;

import static android.telecom.cts.TestUtils.*;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.Call;
import android.telecom.CallEndpoint;
import android.telecom.Conference;
import android.telecom.Conferenceable;
import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.DisconnectCause;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.StatusHints;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;

import android.platform.test.annotations.RequiresFlagsEnabled;

import androidx.test.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Extended suite of tests that use {@link CtsConnectionService} and {@link MockInCallService} to
 * verify the functionality of Call Conferencing.
 */
public class ConferenceTest extends BaseTelecomTestWithMockServices {

    private static final String TEST_EXTRA_KEY_1 = "android.telecom.test.KEY1";
    private static final String TEST_EXTRA_KEY_2 = "android.telecom.test.KEY2";
    private static final String TEST_EXTRA_VALUE_1 = "test";
    private static final int TEST_EXTRA_VALUE_2 = 42;
    private static final Uri CONF_HANDLE = Uri.fromParts(PhoneAccount.SCHEME_TEL, "5551213", null);
    private static final String TEST_CALLER_NAME = "Joe Schmoe";

    public static final int CONF_CAPABILITIES = Connection.CAPABILITY_SEPARATE_FROM_CONFERENCE |
            Connection.CAPABILITY_DISCONNECT_FROM_CONFERENCE | Connection.CAPABILITY_HOLD |
            Connection.CAPABILITY_MERGE_CONFERENCE | Connection.CAPABILITY_SWAP_CONFERENCE;

    private Call mCall1, mCall2, mCall3;
    private MockConnection mConnection1, mConnection2, mConnection3;
    MockInCallService mInCallService;
    Conference mConferenceObject;
    MockConference mConferenceVerificationObject;

    private final LinkedBlockingQueue<Call> mAddedCalls = new LinkedBlockingQueue<>();

    @Override
    protected void setUp() throws Exception {
        boolean isSetUpComplete = false;
        super.setUp();
        if (mShouldTestTelecom) {
            try {
                addOutgoingCalls();
                addConferenceCall(mCall1, mCall2);
                mConferenceVerificationObject = verifyConferenceForOutgoingCall();
                // Use vanilla conference object so that the CTS coverage tool detects the usage.
                mConferenceObject = mConferenceVerificationObject;
                verifyConferenceObject(mConferenceObject, mConnection1, mConnection2);
                isSetUpComplete = true;
            } finally {
                // Force tearDown if setUp errors out to ensure unused listeners are cleaned up.
                if (!isSetUpComplete) {
                    tearDown();
                }
            }
        }
    }

    @Override
    protected void tearDown() throws Exception {
        super.tearDown();
    }

    public void testConferenceCreate() {
        if (!mShouldTestTelecom) {
            return;
        }

        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        if (mCall1.getParent() != conf || mCall2.getParent() != conf) {
            fail("The 2 participating calls should contain the conference call as its parent");
        }
        if (!(conf.getChildren().contains(mCall1) && conf.getChildren().contains(mCall2))) {
            fail("The conference call should contain the 2 participating calls as its children");
        }
        assertTrue(mConferenceObject.getConnections().contains(mConnection1));

        assertNotNull(mConferenceObject.getTelecomCallId());

        assertConnectionState(mConferenceObject.getConnections().get(0), Connection.STATE_ACTIVE);
        assertConnectionState(mConferenceObject.getConnections().get(1), Connection.STATE_ACTIVE);
        assertConferenceState(mConferenceObject, Connection.STATE_ACTIVE);
        assertNotNull(connectionService.getAllConferences());

        LinkedBlockingQueue<Connection> queue = new LinkedBlockingQueue(1);
        runWithShellPermissionIdentity(() ->
                queue.put(mConferenceObject.getPrimaryConnection()));
        try {
            Connection primaryConnection = queue.poll(TestUtils.WAIT_FOR_STATE_CHANGE_TIMEOUT_MS,
                    TimeUnit.MILLISECONDS);
            assertEquals(mConferenceObject.getConnections().get(0), primaryConnection);
        } catch (InterruptedException e) {
            fail("Couldn't get TTY mode.");
        }
    }

    @ApiTest(apis = {"android.telecom.Conference#getTelemetryId"})
    public void testConferenceTelemetryId() {
        if (!mShouldTestTelecom || !android.telecom.flags.Flags.callMetricsApi()) {
            return;
        }
        waitUntilConditionIsTrueOrTimeout(new Condition() {
            @Override
            public Object expected() {
                return true;
            }

            @Override
            public Object actual() {
                return mConferenceObject.getTelemetryId() != -1;
            }
        }, TestUtils.WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, "Telemetry ID should not be -1");
        int telemetryId = mConferenceObject.getTelemetryId();
        assertTrue("Telemetry ID should be in range 0-2047: " + telemetryId,
                telemetryId >= 0 && telemetryId < 2048);
        assertNotNull(mConferenceObject.getExtras());
        assertEquals(telemetryId,
                mConferenceObject.getExtras().getInt("android.telecom.extra.TELEMETRY_ID"));
    }

    public void testConferenceSplit() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        if (!(mCall1.getParent() == conf) && (conf.getChildren().contains(mCall1))) {
            fail("Call 1 not conferenced");
        }
        assertTrue(mConferenceObject.getConnections().contains(mConnection1));

        splitFromConferenceCall(mCall1);

        if ((mCall1.getParent() == conf) || (conf.getChildren().contains(mCall1))) {
            fail("Call 1 should not be still conferenced");
        }
        // 🤫 It turns out this API, which was added in the original version of Telecom, has NEVER
        // been called by the Telecom framework. The separate operation relies upon the API
        // Conference#onSeparate(connection).
        mConnection1.onSeparate();

        assertFalse(mConferenceObject.getConnections().contains(mConnection1));
    }

    public void testConferenceHoldAndUnhold() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        conf.hold();
        assertCallState(conf, Call.STATE_HOLDING);
        assertCallState(mCall1, Call.STATE_HOLDING);
        assertCallState(mCall2, Call.STATE_HOLDING);

        conf.unhold();
        assertCallState(conf, Call.STATE_ACTIVE);
        assertCallState(mCall1, Call.STATE_ACTIVE);
        assertCallState(mCall2, Call.STATE_ACTIVE);
    }

    public void testConferenceMergeAndSwap() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        conf.mergeConference();
        assertCallDisplayName(mCall1, TestUtils.MERGE_CALLER_NAME);
        assertCallDisplayName(mCall2, TestUtils.MERGE_CALLER_NAME);
        Call activeChild = conf.getGenericConferenceActiveChildCall();
        assertNotNull(activeChild);
        assertConnectionCallDisplayName(mConferenceObject.getConnections().get(0),
                TestUtils.MERGE_CALLER_NAME);
        assertConnectionCallDisplayName(mConferenceObject.getConnections().get(1),
                TestUtils.MERGE_CALLER_NAME);

        conf.swapConference();
        assertCallDisplayName(mCall1, TestUtils.SWAP_CALLER_NAME);
        assertCallDisplayName(mCall2, TestUtils.SWAP_CALLER_NAME);
        Call activeChildAfterSwap = conf.getGenericConferenceActiveChildCall();
        assertNotSame(activeChild, activeChildAfterSwap);
        assertConnectionCallDisplayName(mConferenceObject.getConnections().get(0),
                TestUtils.SWAP_CALLER_NAME);
        assertConnectionCallDisplayName(mConferenceObject.getConnections().get(1),
                TestUtils.SWAP_CALLER_NAME);

    }

    public void testConferenceMergeFail() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);
        mConferenceObject.notifyConferenceMergeFailed();
        mOnConnectionEventCounter.waitForCount(1, WAIT_FOR_STATE_CHANGE_TIMEOUT_MS);
        String event = (String) (mOnConnectionEventCounter.getArgs(0)[1]);
        Bundle extras = (Bundle) (mOnConnectionEventCounter.getArgs(0)[2]);
        assertEquals(Connection.EVENT_CALL_MERGE_FAILED, event);
        assertNull(extras);
    }

    public void testAddExistingConnectionToConference() {
        if (!mShouldTestTelecom) {
            return;
        }

        // We already have a base conference ready to go from the setup method
        final Call originalConf = mInCallService.getLastConferenceCall();
        assertCallState(originalConf, Call.STATE_ACTIVE);

        final MockInCallService.InCallServiceCallbacks callbacks = createCallbacks();
        MockInCallService.addCallbacks(callbacks);

        final MockConnection connection = new MockConnection();
        connection.setOnHold();
        CtsConnectionService.addExistingConnectionToConference(
                TEST_PHONE_ACCOUNT_HANDLE, connection, mConferenceObject);

        Call addedCall = null;
        try {
            addedCall = mAddedCalls.poll(WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            fail("Expected new exsisting connection to be added");
        }

        assertNotNull(
                "Expected existing call to be added as part of a conf", addedCall.getParent());
    }

    public void testMergeConnectionToConference() {
        if (!mShouldTestTelecom) {
            return;
        }

        // We already have a base conference ready to go from the setup method
        final Call originalConf = mInCallService.getLastConferenceCall();
        assertCallState(originalConf, Call.STATE_ACTIVE);

        // Make another standalone call.
        // Create the standalone call which will be converted into the second conference:
        placeAndVerifyCall();
        mConnection3 = verifyConnectionForOutgoingCall(2);
        mCall3 = mInCallService.getLastCall();
        assertCallState(mCall3, Call.STATE_DIALING);
        mConnection3.setActive();
        assertCallState(mCall3, Call.STATE_ACTIVE);

        // Setup linked blocking queue to observe offered connection.
        LinkedBlockingQueue<Conferenceable> onMergeQueue = new LinkedBlockingQueue<>();
        mConferenceVerificationObject.setOnMergeQueue(onMergeQueue);

        // Now, request to merge the new call with the existing conference.
        originalConf.conference(mCall3);

        // Ensure we got offered the connection.
        Connection mergedConnection = null;
        try {
            mergedConnection =
                    (Connection)
                            onMergeQueue.poll(
                                    WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            fail("Expected to be offered connection");
        }

        assertEquals("Expected to get a connection merged.", mConnection3, mergedConnection);
    }

    /**
     * Verifies the ability to merge two conference calls together and the utility methods that
     * surround that process.
     */
    @ApiTest(
            apis = {
                "android.telecom.Conference#setConferenceables",
                "android.telecom.Conference#onMerge",
                "android.telecom.Conference#getConferenceables"
            })
    public void testSetConferenceables() {
        if (!mShouldTestTelecom) {
            return;
        }
        if (!android.telecom.flags.Flags.multiPartyAnchorConf()) {
            // We have a dependency on this 26Q2 flag.
            return;
        }

        // The existing method of telling a call was added to the ICS is not nice.  It is easier if
        // we just track onCallAdded here.
        final MockInCallService.InCallServiceCallbacks callbacks = createCallbacks();
        MockInCallService.addCallbacks(callbacks);

        // We already have a base conference ready to go from the setup method
        final Call originalConf = mInCallService.getLastConferenceCall();
        assertCallState(originalConf, Call.STATE_ACTIVE);
        Call secondConf = null;
        MockConference newConference = null;
        try {
            // Don't care about the `onCallAdded` for all the previous calls.
            mAddedCalls.clear();

            // Make a new second conference.
            newConference = new MockConference(originalConf.getDetails().getAccountHandle());
            CtsConnectionService.addConferenceToTelecom(newConference);

            // Get the in-call version of that conference by waiting for onCallAdded
            try {
                secondConf =
                        mAddedCalls.poll(WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                assertNotNull("Expected second conference to be added", secondConf);
            } catch (InterruptedException e) {
                fail("Expected second conference to be added");
            }

            // Tell Telecom that the original conference and this new conference are conferenceable.
            ArrayList<Conferenceable> conferenceables = new ArrayList<>();
            conferenceables.add(newConference);
            mConferenceObject.setConferenceables(conferenceables);
            assertEquals(conferenceables, mConferenceObject.getConferenceables());
            // Just a conference, so should be 0.
            assertEquals(0, mConferenceObject.getConferenceableConnections().size());

            // Verify this propagated up to the InCallService as expected.
            ArrayList<Call> expectedCalls = new ArrayList();
            expectedCalls.add(secondConf);
            assertCallConferenceableList(originalConf, expectedCalls);

            // Setup a linked blocking queue that will have the requested merge pushed onto it.
            LinkedBlockingQueue<Conferenceable> onMergeQueue = new LinkedBlockingQueue<>();
            newConference.setOnMergeQueue(onMergeQueue);

            // Now merge the two conferences together.
            secondConf.conference(originalConf);

            // Ensure merge propagates all the way down to the Conference instance.
            Conference onMergeRequest = null;
            try {
                onMergeRequest =
                        (Conference)
                                onMergeQueue.poll(
                                        WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                assertNotNull("Expected conferences to be merged together.", onMergeRequest);
            } catch (InterruptedException e) {
                fail("Expected conferences to be merged together.");
            }
        } finally {
            if (secondConf != null) {
                newConference.destroy();
                assertCallState(secondConf, Call.STATE_DISCONNECTED);
            }
        }
    }

    public void testConferenceSetters() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        placeAndVerifyCall();
        MockConnection newConnection = verifyConnectionForOutgoingCall(2);
        final Call newCall = mInCallService.getLastCall();

        ArrayList<Connection> connectionList = new ArrayList<>();
        connectionList.add(newConnection);
        ArrayList<Call> callList = new ArrayList<>();
        callList.add(newCall);

        assertFalse(conf.getDetails().can(Call.Details.CAPABILITY_MUTE));
        int capabilities = mConferenceObject.getConnectionCapabilities() |
                Connection.CAPABILITY_MUTE;
        mConferenceObject.setConnectionCapabilities(capabilities);
        assertCallCapability(conf, Call.Details.CAPABILITY_MUTE);

        assertFalse(conf.getConferenceableCalls().contains(newCall));
        mConferenceObject.setConferenceableConnections(connectionList);
        assertCallConferenceableList(conf, callList);

        // Consumed internally in Telecom; no verifiable manner to see the end point of this data
        // through public APIs.
        mConferenceObject.setConnectionTime(0);
        mConferenceObject.setConnectionStartElapsedRealtimeMillis(0);
        assertEquals(0, mConferenceObject.getConnectionTime());
        assertEquals(0, mConferenceObject.getConnectTimeMillis());
        assertEquals(0, mConferenceObject.getConnectionStartElapsedRealtimeMillis());
        mConferenceObject.setConnectionStartElapsedRealTime(0);
        mConferenceObject.setConnectTimeMillis(0);

        Bundle extras = new Bundle();
        extras.putString(TelecomManager.EXTRA_CALL_DISCONNECT_MESSAGE, "Test");
        assertFalse(conf.getDetails().getExtras().containsKey(
                TelecomManager.EXTRA_CALL_DISCONNECT_MESSAGE));
        mConferenceObject.setExtras(extras);
        assertCallExtras(conf, TelecomManager.EXTRA_CALL_DISCONNECT_MESSAGE, "Test");

        StatusHints hints = new StatusHints("Test", null, null);
        assertNull(conf.getDetails().getStatusHints());
        mConferenceObject.setStatusHints(hints);
        assertCallStatusHints(conf, hints);

        LinkedBlockingQueue<Connection> connectionQueue = new LinkedBlockingQueue<>();
        mConferenceVerificationObject.setOnConnectionAddedQueue(connectionQueue);
        assertFalse(conf.getChildren().contains(newCall));
        mConferenceObject.addConnection(newConnection);
        assertCallChildrenContains(conf, newCall, true);
        Connection found = null;
        try {
            found = connectionQueue.poll(WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            fail("Expected onConnectionAdded to be called");
        }
        assertEquals(newConnection, found);

        assertTrue(conf.getChildren().contains(newCall));
        mConferenceObject.removeConnection(newConnection);
        assertCallChildrenContains(conf, newCall, false);

        assertVideoState(conf, VideoProfile.STATE_AUDIO_ONLY);
        final MockVideoProvider mockVideoProvider = mConnection1.getMockVideoProvider();
        mConferenceObject.setVideoProvider(mConnection1, mockVideoProvider);
        mConferenceObject.setVideoState(mConnection1, VideoProfile.STATE_BIDIRECTIONAL);
        assertVideoState(conf, VideoProfile.STATE_BIDIRECTIONAL);

        mConferenceObject.setDialing();
        assertCallState(conf, Call.STATE_DIALING);

        mConferenceObject.setRinging();
        assertCallState(conf, Call.STATE_RINGING);

        mConferenceObject.setOnHold();
        assertCallState(conf, Call.STATE_HOLDING);

        mConferenceObject.setActive();
        assertCallState(conf, Call.STATE_ACTIVE);

        mConferenceObject.getAudioState();

        mConferenceObject.setAddress(CONF_HANDLE, TelecomManager.PRESENTATION_ALLOWED);
        assertCallHandle(conf, CONF_HANDLE);
        // Handle presentation is set at same time as address; so no need to wait for it.
        assertEquals(TelecomManager.PRESENTATION_ALLOWED,
                conf.getDetails().getHandlePresentation());

        mConferenceObject.setAddress(null, TelecomManager.PRESENTATION_RESTRICTED);
        assertCallHandle(conf, null);
        // Handle presentation is set at same time as address; so no need to wait for it.
        assertEquals(TelecomManager.PRESENTATION_RESTRICTED,
                conf.getDetails().getHandlePresentation());

        mConferenceObject.setCallerDisplayName(TEST_CALLER_NAME,
                TelecomManager.PRESENTATION_ALLOWED);
        assertCallDisplayName(conf, TEST_CALLER_NAME);
        assertEquals(TelecomManager.PRESENTATION_ALLOWED,
                conf.getDetails().getCallerDisplayNamePresentation());

        mConferenceObject.setCallerDisplayName(null, TelecomManager.PRESENTATION_UNKNOWN);
        assertCallDisplayName(conf, null);
        assertEquals(TelecomManager.PRESENTATION_UNKNOWN,
                conf.getDetails().getCallerDisplayNamePresentation());

        // Expect no change; not calling withe correct permission.
        mConferenceObject.setConferenceState(false);
        assertCallProperties(conf, Call.Details.PROPERTY_CONFERENCE);
        assertEquals(false, mConferenceObject.isMultiparty());

        InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .adoptShellPermissionIdentity("android.permission.MODIFY_PHONE_STATE");
        try {
            mConferenceObject.setConferenceState(false);
            assertDoesNotHaveCallProperties(conf, Call.Details.PROPERTY_CONFERENCE);
            assertEquals(false, mConferenceObject.isMultiparty());

            // The direction of a conference is only applicable when setConferenceState is false.
            mConferenceObject.setCallDirection(Call.Details.DIRECTION_OUTGOING);
            assertCallDirection(conf, Call.Details.DIRECTION_OUTGOING);
            mConferenceObject.setCallDirection(Call.Details.DIRECTION_INCOMING);
            assertCallDirection(conf, Call.Details.DIRECTION_INCOMING);

            mConferenceObject.setConferenceState(true);
            assertCallProperties(conf, Call.Details.PROPERTY_CONFERENCE);
            assertEquals(true, mConferenceObject.isMultiparty());
        } finally {
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                    .dropShellPermissionIdentity();
        }

        assertFalse(mConferenceObject.isRingbackRequested());
        mConferenceObject.setRingbackRequested(true);
        assertTrue(mConferenceObject.isRingbackRequested());

        mConferenceObject.setDisconnected(new DisconnectCause(DisconnectCause.LOCAL));
        assertCallState(conf, Call.STATE_DISCONNECTED);

        // Destroy state is unsupported for conference calls. so, the state remains active.
        mConferenceObject.destroy();
        assertCallState(conf, Call.STATE_DISCONNECTED);
    }

    /**
     * Tests end to end propagation of the {@link Conference} properties to the associated
     * {@link Call}.
     */
    public void testConferenceProperties() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        int properties  = mConferenceObject.getConnectionProperties();
        properties |= Connection.PROPERTY_HAS_CDMA_VOICE_PRIVACY;

        mConferenceObject.setConnectionProperties(properties);

        // Wait for 2nd properties change; the first will be when the conference is marked with
        // Call.Details.PROPERTY_CONFERENCE.
        assertCallProperties(conf, Call.Details.PROPERTY_HAS_CDMA_VOICE_PRIVACY);
        assertTrue(conf.getDetails().hasProperty(Call.Details.PROPERTY_HAS_CDMA_VOICE_PRIVACY));
    }

    /**
     * Verifies {@link Conference#putExtras(Bundle)} calls are propagated to
     * {@link android.telecom.Call.Callback#onDetailsChanged(Call, Call.Details)}.
     */
    public void testConferencePutExtras() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        Bundle extras = new Bundle();
        extras.putString(TEST_EXTRA_KEY_1, TEST_EXTRA_VALUE_1);
        extras.putInt(TEST_EXTRA_KEY_2, TEST_EXTRA_VALUE_2);
        int startInvokeCount = mOnExtrasChangedCounter.getInvokeCount();
        mConferenceObject.putExtras(extras);
        mOnExtrasChangedCounter.waitForCount(startInvokeCount + 1,
                WAIT_FOR_STATE_CHANGE_TIMEOUT_MS);

        Bundle changedExtras = conf.getDetails().getExtras();
        assertTrue(changedExtras.containsKey(TEST_EXTRA_KEY_1));
        assertTrue(changedExtras.containsKey(TEST_EXTRA_KEY_2));
    }

    public void testCreateFailedConference() {
        if (!mShouldTestTelecom) {
            return;
        }
        Conference failedConference = Conference.createFailedConference(
                new DisconnectCause(DisconnectCause.CANCELED), TEST_PHONE_ACCOUNT_HANDLE);
        assertEquals(Connection.STATE_DISCONNECTED, failedConference.getState());
        assertEquals(DisconnectCause.CANCELED, failedConference.getDisconnectCause().getCode());
    }

    /**
     * Verifies {@link Conference#removeExtras(List)} calls are propagated to
     * {@link android.telecom.Call.Callback#onDetailsChanged(Call, Call.Details)}.
     */
    public void testConferenceRemoveExtras() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        setupExtras();

        int startInvokeCount = mOnExtrasChangedCounter.getInvokeCount();
        mConferenceObject.removeExtras(Arrays.asList(TEST_EXTRA_KEY_1));
        mOnExtrasChangedCounter.waitForCount(startInvokeCount + 1,
                WAIT_FOR_STATE_CHANGE_TIMEOUT_MS);
        Bundle extras = mConferenceObject.getExtras();

        assertFalse(extras.containsKey(TEST_EXTRA_KEY_1));
        assertTrue(extras.containsKey(TEST_EXTRA_KEY_2));
    }

    /**
     * Verifies {@link Conference#removeExtras(String[])} calls are propagated to
     * {@link android.telecom.Call.Callback#onDetailsChanged(Call, Call.Details)}.
     */
    public void testConferenceRemoveExtras2() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        setupExtras();

        int startInvokeCount = mOnExtrasChangedCounter.getInvokeCount();
        mConferenceObject.removeExtras(TEST_EXTRA_KEY_1, TEST_EXTRA_KEY_2);
        mOnExtrasChangedCounter.waitForCount(startInvokeCount + 1,
                WAIT_FOR_STATE_CHANGE_TIMEOUT_MS);
        Bundle extras = mConferenceObject.getExtras();

        assertFalse(extras.containsKey(TEST_EXTRA_KEY_1));
        assertFalse(extras.containsKey(TEST_EXTRA_KEY_2));
    }

    private void setupExtras() {
        Bundle extras = new Bundle();
        extras.putString(TEST_EXTRA_KEY_1, TEST_EXTRA_VALUE_1);
        extras.putInt(TEST_EXTRA_KEY_2, TEST_EXTRA_VALUE_2);
        int startInvokeCount = mOnExtrasChangedCounter.getInvokeCount();
        mConferenceObject.putExtras(extras);
        mOnExtrasChangedCounter.waitForCount(startInvokeCount + 1,
                WAIT_FOR_STATE_CHANGE_TIMEOUT_MS);
    }

    /**
     * Verifies {@link android.telecom.Call#putExtras(Bundle)} changes are propagated to
     * {@link Conference#onExtrasChanged(Bundle)}.
     */
    public void testConferenceOnExtraschanged() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        Bundle extras = new Bundle();
        extras.putString(TEST_EXTRA_KEY_1, TEST_EXTRA_VALUE_1);
        extras.putInt(TEST_EXTRA_KEY_2, TEST_EXTRA_VALUE_2);
        int startCount = mConferenceVerificationObject.mOnExtrasChanged.getInvokeCount();
        conf.putExtras(extras);
        mConferenceVerificationObject.mOnExtrasChanged.waitForCount(startCount + 1);

        Bundle changedExtras = mConferenceObject.getExtras();
        assertTrue(changedExtras.containsKey(TEST_EXTRA_KEY_1));
        assertTrue(changedExtras.containsKey(TEST_EXTRA_KEY_2));
    }

    public void testConferenceAddAndRemoveConnection() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        placeAndVerifyCall();
        MockConnection newConnection = verifyConnectionForOutgoingCall(2);
        final Call newCall = mInCallService.getLastCall();

        ArrayList<Connection> connectionList = new ArrayList<>();
        connectionList.add(newConnection);
        ArrayList<Call> callList = new ArrayList<>();
        callList.add(newCall);

        assertFalse(conf.getChildren().contains(newCall));
        mConferenceObject.addConnection(newConnection);
        assertCallChildrenContains(conf, newCall, true);

        assertTrue(conf.getChildren().contains(newCall));
        mConferenceObject.removeConnection(newConnection);
        assertCallChildrenContains(conf, newCall, false);
    }

    public void testConferenceDTMFTone() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        assertTrue(((MockConference)mConferenceObject).getDtmfString().isEmpty());
        conf.playDtmfTone('1');
        assertDtmfString((MockConference)mConferenceObject, "1");
        conf.stopDtmfTone();
        assertDtmfString((MockConference)mConferenceObject, "1.");
        conf.playDtmfTone('3');
        assertDtmfString((MockConference)mConferenceObject, "1.3");
        conf.stopDtmfTone();
        assertDtmfString((MockConference)mConferenceObject, "1.3.");
    }

    public void testConferenceEvent() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        mConferenceObject.sendConferenceEvent("TEST", null);
        mOnConnectionEventCounter.waitForCount(1, WAIT_FOR_STATE_CHANGE_TIMEOUT_MS);
        String event = (String) (mOnConnectionEventCounter.getArgs(0)[1]);
        Bundle extras = (Bundle) (mOnConnectionEventCounter.getArgs(0)[2]);
        assertEquals("TEST", event);
        assertNull(extras);
    }

    /**
     * Verifies {@link Conference#getCurrentCallEndpoint()} call endpoint is notified as
     * {@link #onCallEndpointChanged(CallEndpoint)}.
     */
    public void testGetCurrentCallEndpoint() {
        if (!mShouldTestTelecom) {
            return;
        }
        final Call conf = mInCallService.getLastConferenceCall();
        assertCallState(conf, Call.STATE_ACTIVE);

        mConferenceVerificationObject.mCurrentCallEndpoint.waitForCount(1);
        CallEndpoint endpoint = (CallEndpoint) mConferenceVerificationObject
                .mCurrentCallEndpoint.getArgs(0)[0];
        assertEquals(endpoint, mConferenceObject.getCurrentCallEndpoint());
    }

    /**
     * Verifies mute changes reported from an {@link android.telecom.InCallService} are reported to
     * the conference.
     */
    public void testOnMuteStateChanged() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        LinkedBlockingQueue<Boolean> muteQueue = new LinkedBlockingQueue<>();
        mConferenceVerificationObject.setOnMuteSateChangedQueue(muteQueue);

        AudioManager audioManager = mContext.getSystemService(AudioManager.class);
        boolean newMuteState = !audioManager.isMicrophoneMute();
        mInCallService.setMuted(newMuteState);

        Boolean changedMuteState = null;

        // The mute state is reported as the initial state, so wait for it to become the desired.
        assertEquals(
                newMuteState,
                waitForCondition(
                        new Condition() {
                            @Override
                            public Object expected() {
                                return newMuteState;
                            }

                            @Override
                            public Object actual() {
                                try {
                                    return muteQueue
                                            .poll(
                                                    WAIT_FOR_STATE_CHANGE_TIMEOUT_MS,
                                                    TimeUnit.MILLISECONDS)
                                            .booleanValue();
                                } catch (InterruptedException ie) {
                                    fail("Expected mute change");
                                    return false;
                                }
                            }
                        },
                        WAIT_FOR_STATE_CHANGE_TIMEOUT_MS));

        assertEquals(newMuteState, mConferenceObject.getAudioState().isMuted());
        assertEquals(newMuteState, mConferenceObject.getCallAudioState().isMuted());

        // Revert it back.
        mInCallService.setMuted(!newMuteState);
    }

    @ApiTest(apis = {"android.telecom.ConnectionService#addConferenceFromConnection"})
    public void testAddConferenceFromConnection() {
        if (!mShouldTestTelecom) {
            return;
        }

        // The existing method of telling a call was added to the ICS is not nice.  It is easier if
        // we just track onCallAdded here.
        final MockInCallService.InCallServiceCallbacks callbacks = createCallbacks();
        MockInCallService.addCallbacks(callbacks);

        // We already have a base conference ready to go from the setup method
        final Call originalConf = mInCallService.getLastConferenceCall();
        assertCallState(originalConf, Call.STATE_ACTIVE);

        // Don't care about the `onCallAdded` for all the previous calls.
        mAddedCalls.clear();

        // Create the standalone call which will be converted into the second conference:
        placeAndVerifyCall();
        mConnection3 = verifyConnectionForOutgoingCall(2);
        mCall3 = mInCallService.getLastCall();
        assertCallState(mCall3, Call.STATE_DIALING);
        mConnection3.setActive();
        assertCallState(mCall3, Call.STATE_ACTIVE);
        setAndVerifyConferenceablesForOutgoingConnection(2);

        Call secondConf = null;
        MockConference newConference = null;
        try {
            // Convert the standalone call 3 into a remotely hosted conference:
            newConference = new MockConference(originalConf.getDetails().getAccountHandle());
            CtsConnectionService.addConferenceFromConnectionToTelecom(newConference, mConnection3);

            // Get the in-call version of that remotely hosted conference by waiting for onCallAdded
            try {
                secondConf =
                        mAddedCalls.poll(WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                assertNotNull("Expected second conference to be added", secondConf);
            } catch (InterruptedException e) {
                fail("Expected second conference to be added");
            }

            // Ensure the in-call version of that conference has PROPERTY_CONFERENCE:
            assertCallProperties(secondConf, Call.Details.PROPERTY_CONFERENCE);

            // Ensure that the mCall3 object was reused for the conf and thus is an ACTIVE conf:
            assertCallState(mCall3, Call.STATE_ACTIVE);
            assertCallProperties(mCall3, Call.Details.PROPERTY_CONFERENCE);
        } finally {
            if (secondConf != null) {
                newConference.destroy();
                assertCallState(secondConf, Call.STATE_DISCONNECTED);
            }
        }
    }

    private void verifyConferenceObject(Conference mConferenceObject, MockConnection connection1,
            MockConnection connection2) {
        assertTrue(mConferenceObject.getConferenceables().isEmpty());
        assertTrue(mConferenceObject.getConferenceableConnections().isEmpty());
        assertEquals(connection1.getConnectionCapabilities(),
                mConferenceObject.getConnectionCapabilities());
        assertEquals(connection1.getState(), mConferenceObject.getState());
        assertEquals(connection2.getState(), mConferenceObject.getState());
        assertTrue(mConferenceObject.getConnections().contains(connection1));
        assertTrue(mConferenceObject.getConnections().contains(connection2));
        assertEquals(connection1.getDisconnectCause(), mConferenceObject.getDisconnectCause());
        assertTrue(areBundlesEqual(connection1.getExtras(), mConferenceObject.getExtras()));
        assertEquals(connection1.getPhoneAccountHandle(), mConferenceObject.getPhoneAccountHandle());
        assertEquals(connection1.getStatusHints(), mConferenceObject.getStatusHints());
        assertEquals(VideoProfile.STATE_AUDIO_ONLY, mConferenceObject.getVideoState());
        assertNull(mConferenceObject.getVideoProvider());
    }

    public MockConnectionService mConnectionService;

    private void addOutgoingCalls() {
        try {
            mConnectionService =
                    new MockConnectionService() {
                        @Override
                        public Connection onCreateOutgoingConnection(
                                PhoneAccountHandle connectionManagerPhoneAccount,
                                ConnectionRequest request) {
                            Connection connection =
                                    super.onCreateOutgoingConnection(
                                            connectionManagerPhoneAccount, request);
                            // Modify the connection object created with local values.
                            int capabilities = connection.getConnectionCapabilities();
                            connection.setConnectionCapabilities(capabilities | CONF_CAPABILITIES);
                            return connection;
                        }
                    };
            PhoneAccount account =
                    setupConnectionService(mConnectionService, FLAG_REGISTER | FLAG_ENABLE);
        } catch(Exception e) {
            fail("Error in setting up the connection services");
        }

        placeAndVerifyCall();
        mConnection1 = verifyConnectionForOutgoingCall(0);
        mInCallService = mInCallCallbacks.getService();
        mCall1 = mInCallService.getLastCall();
        assertCallState(mCall1, Call.STATE_DIALING);
        mConnection1.setActive();
        assertCallState(mCall1, Call.STATE_ACTIVE);

        placeAndVerifyCall();
        mConnection2 = verifyConnectionForOutgoingCall(1);
        mCall2 = mInCallService.getLastCall();
        assertCallState(mCall2, Call.STATE_DIALING);
        mConnection2.setActive();
        assertCallState(mCall2, Call.STATE_ACTIVE);

        setAndVerifyConferenceablesForOutgoingConnection(0);
        setAndVerifyConferenceablesForOutgoingConnection(1);
    }

    private void assertCallCapability(final Call call, final int capability) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return call.getDetails().can(capability);
                    }
                },
                WAIT_FOR_STATE_CHANGE_TIMEOUT_MS,
                "Call should have capability " + capability
        );
    }

    private void assertCallConnectTime(final Call call, final int connectTime) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return connectTime;
                    }

                    @Override
                    public Object actual() {
                        return call.getDetails().getConnectTimeMillis();
                    }
                },
                WAIT_FOR_STATE_CHANGE_TIMEOUT_MS,
                "Call should have connect time " + connectTime
        );
    }

    private void assertCallExtras(final Call call, final String key, final String value) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return value;
                    }

                    @Override
                    public Object actual() {
                        return call.getDetails().getExtras() != null ?
                            call.getDetails().getExtras().getString(key) : null;
                    }
                },
                WAIT_FOR_STATE_CHANGE_TIMEOUT_MS,
                "Call should have extra " + key + "=" + value
        );
    }

    private void assertCallStatusHints(final Call call, final StatusHints hints) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return hints;
                    }

                    @Override
                    public Object actual() {
                        return call.getDetails().getStatusHints();
                    }
                },
                WAIT_FOR_STATE_CHANGE_TIMEOUT_MS,
                "Call should have status hints " + hints
        );
    }

    private void assertCallChildrenContains(final Call call, final Call childrenCall,
                                            final boolean expected) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return expected;
                    }

                    @Override
                    public Object actual() {
                        return call.getChildren().contains(childrenCall);
                    }
                },
                WAIT_FOR_STATE_CHANGE_TIMEOUT_MS,
                expected == true ? "Call should have child call " + childrenCall :
                        "Call should not have child call " + childrenCall
        );
    }

    private MockInCallService.InCallServiceCallbacks createCallbacks() {
        final MockInCallService.InCallServiceCallbacks callbacks =
                new MockInCallService.InCallServiceCallbacks() {
                    @Override
                    public void onCallAdded(Call call, int numCalls) {
                        mAddedCalls.offer(call);
                    }
                };
        return callbacks;
    }
}

