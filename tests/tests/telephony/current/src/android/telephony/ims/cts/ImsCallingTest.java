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

package android.telephony.ims.cts;

import static android.telephony.CarrierConfigManager.ImsVoice.ALERTING_SRVCC_SUPPORT;
import static android.telephony.CarrierConfigManager.ImsVoice.BASIC_SRVCC_SUPPORT;
import static android.telephony.CarrierConfigManager.ImsVoice.MIDCALL_SRVCC_SUPPORT;
import static android.telephony.CarrierConfigManager.ImsVoice.PREALERTING_SRVCC_SUPPORT;
import static android.telephony.PreciseCallState.PRECISE_CALL_STATE_ACTIVE;
import static android.telephony.PreciseCallState.PRECISE_CALL_STATE_HOLDING;
import static android.telephony.PreciseCallState.PRECISE_CALL_STATE_INCOMING;
import static android.telephony.PreciseCallState.PRECISE_CALL_STATE_INCOMING_SETUP;
import static android.telephony.TelephonyManager.SRVCC_STATE_HANDOVER_CANCELED;
import static android.telephony.TelephonyManager.SRVCC_STATE_HANDOVER_COMPLETED;
import static android.telephony.TelephonyManager.SRVCC_STATE_HANDOVER_STARTED;
import static android.telephony.mockmodem.MockImsService.LATCH_WAIT_FOR_SRVCC_CALL_INFO;
import static android.telephony.mockmodem.MockSimService.MOCK_SIM_PROFILE_ID_TWN_CHT;

import static junit.framework.Assert.assertNotNull;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telecom.Call;
import android.telecom.PhoneAccount;
import android.telecom.TelecomManager;
import android.telephony.AccessNetworkConstants;
import android.telephony.CallState;
import android.telephony.CarrierConfigManager;
import android.telephony.PreciseCallState;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.telephony.cts.InCallServiceStateValidator;
import android.telephony.emergency.EmergencyNumber;
import android.telephony.ims.ImsCallProfile;
import android.telephony.ims.ImsCallSessionListener;
import android.telephony.ims.ImsReasonInfo;
import android.telephony.ims.ImsStreamMediaProfile;
import android.telephony.ims.MediaQualityStatus;
import android.telephony.ims.SrvccCall;
import android.telephony.ims.feature.MmTelFeature;
import android.telephony.mockmodem.MockModemManager;
import android.telephony.mockmodem.MockSrvccCall;
import android.text.TextUtils;
import android.util.Log;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.ShellIdentityUtils;
import com.android.internal.telephony.flags.Flags;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/** CTS tests for ImsCall . */
@RunWith(AndroidJUnit4.class)
public class ImsCallingTest extends ImsCallingBase {

    protected static final String LOG_TAG = "CtsImsCallingTest";

    private Call mCall1 = null;
    private Call mCall2 = null;
    private Call mCall3 = null;
    private Call mConferenceCall = null;
    private TestImsCallSessionImpl mCallSession1 = null;
    private TestImsCallSessionImpl mCallSession2 = null;
    private TestImsCallSessionImpl mCallSession3 = null;
    private TestImsCallSessionImpl mConfCallSession = null;

    // the timeout to wait result in milliseconds
    private static final int WAIT_UPDATE_TIMEOUT_MS = 3000;
    private static final long WAIT_FOR_STATE_CHANGE_TIMEOUT_MS = 10000;

    private static TelephonyManager sTelephonyManager;
    private static MockModemManager sMockModemManager;
    // Can not assert/assume in beforeAllTests, so track if the setup was successful here.
    private static boolean sTestPreconditionsSet;
    private static boolean sSupportsImsHal = false;

    static {
        initializeLatches();
    }

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    @BeforeClass
    public static void beforeAllTests() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        sTelephonyManager =
                (TelephonyManager) getContext().getSystemService(Context.TELEPHONY_SERVICE);

        Pair<Integer, Integer> halVersion =
                sTelephonyManager.getHalVersion(TelephonyManager.HAL_SERVICE_IMS);
        if (!(halVersion.equals(TelephonyManager.HAL_VERSION_UNKNOWN)
                || halVersion.equals(TelephonyManager.HAL_VERSION_UNSUPPORTED))) {
            sSupportsImsHal = true;
        }

        MockModemManager.enforceMockModemDeveloperSetting();
        sMockModemManager = new MockModemManager();
        // SLOT 0
        sTestPreconditionsSet =
                sMockModemManager.connectMockModemService();
        if (!sTestPreconditionsSet) {
            Log.w(LOG_TAG, "beforeAllTests: couldn't connect mock modem");
            return;
        }

        sMockModemManager.insertSimCard(sTestSlot, MOCK_SIM_PROFILE_ID_TWN_CHT);

        // Wait for SIM to be ready
        long startTime = System.currentTimeMillis();
        boolean simReady = false;
        while (System.currentTimeMillis() - startTime < 30000) {
            if (isSimReady()) {
                simReady = true;
                break;
            }
            TimeUnit.MILLISECONDS.sleep(500);
        }
        sTestPreconditionsSet &= simReady;
        if (!sTestPreconditionsSet) {
            Log.w(LOG_TAG, "beforeAllTests: SIM state not ready");
            return;
        }

        int subId = SubscriptionManager.getSubscriptionId(sTestSlot);
        sTestPreconditionsSet &= SubscriptionManager.isValidSubscriptionId(subId);
        if (!sTestPreconditionsSet) {
            Log.w(LOG_TAG, "beforeAllTests: subId is not valid, subId=" + subId);
            return;
        }
        sTestSub = subId;

        sTestPreconditionsSet &= sMockModemManager.changeNetworkService(sTestSlot, 310260, true);
        if (!sTestPreconditionsSet) {
            Log.w(LOG_TAG, "beforeAllTests: couldn't change network service");
            return;
        }
        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        beforeAllTestsBase();
    }

    private static boolean isSimReady() {
        if (sTelephonyManager.getSimState(sTestSlot) != TelephonyManager.SIM_STATE_READY) {
            Log.d(LOG_TAG, "sim is not READY");
            return false;
        }
        return true;
    }

    @AfterClass
    public static void afterAllTests() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        afterAllTestsBase();

        // Rebind all interfaces which is binding to MockModemService to default.
        if (sMockModemManager != null) {
            sMockModemManager.removeSimCard(sTestSlot);
            boolean success = sMockModemManager.disconnectMockModemService();
            if (!success) {
                Log.w(LOG_TAG, "afterAllTests: couldn't disconnect mock modem");
            }
            sMockModemManager = null;
            TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        }
    }

    @Before
    public void beforeTest() throws Exception {
        assumeTrue("IMS calls not supported", ImsUtils.shouldTestImsCall());
        if (!sTestPreconditionsSet) {
            fail("Couldn't set up mock modem, so test can not be run");
        }
        if (!isSimReady()) {
            fail("This test requires that there is a SIM in the device that is ready!");
        }

        if (sMockModemManager != null) {
            sMockModemManager.resetImsAllLatchCountdown();
        }

        // Correctness check: ensure that the subscription hasn't changed between tests.
        int subId = SubscriptionManager.getSubscriptionId(sTestSlot);
        if (subId != sTestSub) {
            fail("The found subId " + subId + " does not match the test sub id " + sTestSub);
        }
    }

    @After
    public void afterTest() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        overrideCarrierConfig(null);

        if (sMockModemManager != null) {
            sMockModemManager.clearAllCalls(sTestSlot, android.telephony.DisconnectCause.LOCAL);
        }

        if (mServiceCallBack != null && mServiceCallBack.getService() != null) {
            for (Call call : mServiceCallBack.getService().getCalls()) {
                call.disconnect();
            }
        }
        mCalls.clear();
        TimeUnit.MILLISECONDS.sleep(1000);

        resetCallSessionObjects();

        if (!mCalls.isEmpty() && (mCurrentCallId != null)) {
            Call call = mCalls.get(mCurrentCallId);
            call.disconnect();
        }

        initializeLatches();

        if (sServiceConnector != null && sIsBound) {
            TestImsService imsService = sServiceConnector.getCarrierService();
            sServiceConnector.disconnectCarrierImsService();
            sIsBound = false;
            imsService.waitForExecutorFinish();
        }

        tearDownEmergencyCalling();
    }

    @Test
    public void testOutGoingCall() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        waitForCallSessionToNotBe(null);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        TestImsCallSessionImpl callSession = sServiceConnector.getCarrierService().getMmTelFeature()
                .getImsCallsession();

        isCallActive(call, callSession);
        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testOutGoingCallStartFailed() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        assertNotNull("Unable to get callSession, its null", callSession);
        callSession.addTestType(TestImsCallSessionImpl.TEST_TYPE_MO_FAILED);

        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testIncomingCall() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        Bundle extras = new Bundle();
        sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        if (call.getDetails().getState() == Call.STATE_RINGING) {
            call.answer(0);
        }

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);
        callSession.terminateIncomingCall();

        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @RequiresFlagsEnabled(android.telecom.flags.Flags.FLAG_MULTI_PARTY_ANCHOR_CONF)
    @Test
    @ApiTest(apis={"android.telecom.Conference#setConferenceables",
            "android.telecom.Conference#onMerge"})
    public void testMultiPartyAnchorConferenceCall() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        PersistableBundle bundle = new PersistableBundle();
        // Enable multi party anchor conference calling support:
        bundle.putBoolean(CarrierConfigManager.KEY_SUPPORT_MULTI_PARTY_ANCHOR_CONFERENCE_BOOL, true);
        bundle.putBoolean(CarrierConfigManager.KEY_SUPPORT_CONFERENCE_CALL_BOOL, true);
        bundle.putBoolean(CarrierConfigManager.KEY_SUPPORT_IMS_CONFERENCE_CALL_BOOL, true);
        overrideCarrierConfig(bundle);

        // Create the initial locally hosted conference:
        makeConferenceCall();

        // Add the 3rd standalone call:
        addThirdOutgoingCall();
        mCallSession3.addTestType(TestImsCallSessionImpl.TEST_TYPE_MULTI_PARTY_ANCHOR_CONFERENCE);

        // Initiate the third call becoming a remotely hosted conference call:
        mCallSession3.changeMultipartyState(true);

        // Ensure that the third call is converted into a conference:
        waitForCallProperties(mCall3, Call.Details.PROPERTY_CONFERENCE);

        // Merge the 2 conferences together:
        mCall3.conference(mConferenceCall);

        // Wait for the locally hosted conference to resume after merge and become ACTIVE:
        isCallActive(mConferenceCall, mConfCallSession);
        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);

        // verify third call disconnected after the multi-party anchor conference call merged:
         assertParticipantDisconnected(mCall3);

        // verify all 3 conference participant connections are connected:
        assertParticipantAddedToConference(3);

        // disconnect and cleanup the conference call
        mConferenceCall.disconnect();
        assertParticipantAddedToConference(0);
        isCallDisconnected(mConferenceCall, mConfCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_GUARD_CONCURRENT_SWAP_MERGE_HOLD)
    public void testConcurrentHoldAndMergeDuringCallActivity() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        overrideLatchCount(LATCH_IS_ON_MERGE_START, 2);
        addOutgoingCalls();

        // Trigger concurrent merge and hold operations during call activity
        addConferenceCall(mCall1, mCall2);
        mCall2.hold();

        assertTrue(
                "Merge start latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_MERGE_START, WAIT_FOR_CALL_STATE));

        // Verify both calls remain valid in the call session without illegal state exceptions
        assertNotNull("Call 1 should remain valid", mCall1);
        assertNotNull("Call 2 should remain valid", mCall2);

        // Complete merge sequence
        callingTestLatchCountdown(LATCH_IS_ON_MERGE_COMPLETE, WAIT_FOR_CALL_STATE);
        callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE);
        callingTestLatchCountdown(LATCH_IS_ON_MERGE_COMPLETE, WAIT_FOR_CALL_STATE);
        callingTestLatchCountdown(LATCH_IS_ON_CONFERENCE_CALL_ADDED, WAIT_FOR_CALL_STATE);
        callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE);

        mConferenceCall = mServiceCallBack.getService().getLastConferenceCall();
        if (mConferenceCall != null) {
            ConferenceHelper confHelper = sServiceConnector.getCarrierService().getMmTelFeature()
                    .getConferenceHelper();
            mConfCallSession = confHelper.getConferenceSession();
            mConferenceCall.disconnect();
            if (mConfCallSession != null) {
                isCallDisconnected(mConferenceCall, mConfCallSession);
            }
        } else {
            mCall2.disconnect();
            mCall1.disconnect();
        }
        waitForUnboundService();
    }

    @Test
    public void testIncomingCallBecomesRemotelyHostedConference() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        setConferenceCallSupportOverride(true);

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        Bundle extras = new Bundle();
        sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        if (call.getDetails().getState() == Call.STATE_RINGING) {
            call.answer(0);
        }

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        // Initiate this call becoming a remotely hosted conference call:
        callSession.changeMultipartyState(true);

        // Ensure that the original call is converted into a conference:
        waitForCallProperties(call, Call.Details.PROPERTY_CONFERENCE);

        // Ensure the original call was reused for the conference and thus is still ACTIVE:
        isCallActive(call, callSession);

        // Verify that hold capabilities are present.
        int capabilities = call.getDetails().getCallCapabilities();
        assertTrue(
                "Call should have CAPABILITY_SUPPORT_HOLD when in a remotely hosted conf.",
                (capabilities & Call.Details.CAPABILITY_SUPPORT_HOLD) != 0);
        assertTrue(
                "Call should have CAPABILITY_HOLD when in a remotely hosted conf..",
                (capabilities & Call.Details.CAPABILITY_HOLD) != 0);

        // End the conference call and ensure it is cleaned up correctly:
        callSession.terminateIncomingCall();
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testIgnoreStartRemoteConferenceWhenUsingSimCallManager() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        try {
            enableCarrierUseSimCallManager();

            bindImsService();
            mServiceCallBack = new ServiceCallBack();
            InCallServiceStateValidator.setCallbacks(mServiceCallBack);

            Bundle extras = new Bundle();
            sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
            assertTrue(
                    "Call added latch countdown failed",
                    callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

            Call call = getCall(mCurrentCallId);
            if (call.getDetails().getState() == Call.STATE_RINGING) {
                call.answer(0);
            }

            waitForCallSessionToNotBe(null);
            TestImsCallSessionImpl callSession =
                    sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

            isCallActive(call, callSession);

            // Initiate this call becoming a remotely hosted conference call:
            callSession.changeMultipartyState(true);

            // Calls that don't use a SIM call manager would take time to convert to a conference:
            ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE_MULTIPARTY_STATE_CHANGED);

            // Ensure that request to convert this call into a conference was ignored:
            assertFalse("Call should not have been converted to a conference since a SIM "
                            + "call manager is in use.",
                    call.getDetails().hasProperty(Call.Details.PROPERTY_CONFERENCE));

            // Ensure the call was not disconnected and thus is still ACTIVE:
            isCallActive(call, callSession);

            // End the call and ensure it is cleaned up correctly:
            callSession.terminateIncomingCall();
            isCallDisconnected(call, callSession);
            assertTrue(
                    "Call removed latch countdown failed",
                    callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
            waitForUnboundService();
        } finally {
            overrideCarrierConfig(null);
        }
    }


    @Test
    public void testIncomingCallReturnListener() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        Bundle extras = new Bundle();
        ImsCallSessionListener isl = sServiceConnector.getCarrierService().getMmTelFeature()
                .onIncomingCallReceivedReturnListener(extras);
        assertTrue("failed to get ImsCallSessionListener..", Objects.nonNull(isl));
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        if (call.getDetails().getState() == Call.STATE_RINGING) {
            call.answer(0);
        }

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);
        callSession.terminateIncomingCall();

        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testIncomingCallReject() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        Bundle extras = new Bundle();
        sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        if (call.getDetails().getState() == Call.STATE_RINGING) {
            call.reject(504);
        }

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testOutGoingCallForExecutor() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        sServiceConnector.setExecutorTestType(true);
        bindImsService();

        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);
        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testOutGoingCallHoldResume() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        // Put on hold
        call.hold();
        assertTrue(
                "Call holding latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_HOLDING, WAIT_FOR_CALL_STATE));

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        // Put on resume
        call.unhold();
        isCallActive(call, callSession);
        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testOutGoingCallHoldFailure() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);
        callSession.addTestType(TestImsCallSessionImpl.TEST_TYPE_HOLD_FAILED);

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        call.hold();
        assertTrue("call is not in Active State", (call.getDetails().getState()
                == call.STATE_ACTIVE));

        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testOutGoingCallResumeFailure() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        // Put on hold
        call.hold();
        assertTrue(
                "Call holding latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_HOLDING, WAIT_FOR_CALL_STATE));

        callSession.addTestType(TestImsCallSessionImpl.TEST_TYPE_RESUME_FAILED);
        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        call.unhold();
        assertTrue("Call is not in Hold State", (call.getDetails().getState()
                == call.STATE_HOLDING));

        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testOutGoingCallReceivedHoldResume() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        isCallActive(call, callSession);

        // received hold and checking it is still active and received the connection event
        // EVENT_CALL_REMOTELY_HELD
        callSession.sendHoldReceived();
        assertTrue("Call is not in Active State", (call.getDetails().getState()
                == Call.STATE_ACTIVE));
        assertTrue(
                "Call remotely held latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOTELY_HELD, WAIT_FOR_CALL_STATE));

        // received resume and checking it is still active and received the connection event
        // EVENT_CALL_REMOTELY_UNHELD
        callSession.sendResumeReceived();
        assertTrue("Call is not in Active State", (call.getDetails().getState()
                == Call.STATE_ACTIVE));
        assertTrue("Call remotely unheld latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOTELY_UNHELD, WAIT_FOR_CALL_STATE));

        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testOutGoingIncomingMultiCall() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call moCall = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl moCallSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        isCallActive(moCall, moCallSession);
        assertTrue("Call is not in Active State", (moCall.getDetails().getState()
                == Call.STATE_ACTIVE));

        extras.putBoolean("android.telephony.ims.feature.extra.IS_USSD", false);
        extras.putBoolean("android.telephony.ims.feature.extra.IS_UNKNOWN_CALL", false);
        extras.putString("android:imsCallID", String.valueOf(++sCounter));
        extras.putLong("android:phone_id", 123456);
        sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call mtCall = null;
        if (mCurrentCallId != null) {
            mtCall = getCall(mCurrentCallId);
            if (mtCall.getDetails().getState() == Call.STATE_RINGING) {
                mtCall.answer(0);
            }
        }

        assertTrue(
                "Call holding latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_HOLDING, WAIT_FOR_CALL_STATE));
        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl mtCallSession = sServiceConnector.getCarrierService()
                .getMmTelFeature().getImsCallsession();
        isCallActive(mtCall, mtCallSession);
        assertTrue("Call is not in Active State", (mtCall.getDetails().getState()
                == Call.STATE_ACTIVE));

        mtCall.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mtCall, mtCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        isCallActive(moCall, moCallSession);
        assertTrue("Call is not in Active State", (moCall.getDetails().getState()
                == Call.STATE_ACTIVE));

        moCall.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(moCall, moCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        waitForUnboundService();
    }

    @Test
    public void testOutGoingIncomingMultiCallAcceptTerminate() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call moCall = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl moCallSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        isCallActive(moCall, moCallSession);
        assertTrue("Call is not in Active State", (moCall.getDetails().getState()
                == Call.STATE_ACTIVE));

        extras.putBoolean("android.telephony.ims.feature.extra.IS_USSD", false);
        extras.putBoolean("android.telephony.ims.feature.extra.IS_UNKNOWN_CALL", false);
        extras.putString("android:imsCallID", String.valueOf(++sCounter));
        extras.putLong("android:phone_id", 123456);
        sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));
        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl mtCallSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        // do not generate an auto hold response here, need to simulate a timing issue.
        moCallSession.addTestType(TestImsCallSessionImpl.TEST_TYPE_HOLD_NO_RESPONSE);

        Call mtCall = null;
        if (mCurrentCallId != null) {
            mtCall = getCall(mCurrentCallId);
            if (mtCall.getDetails().getState() == Call.STATE_RINGING) {
                mtCall.answer(0);
            }
        }

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        // simulate user hanging up the MT call at the same time as accept.
        mtCallSession.terminateIncomingCall();
        isCallDisconnected(mtCall, mtCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        // then send hold response, which should be reversed, since MT call was disconnected.
        moCallSession.sendHoldResponse();

        // MO call should move back to active.
        isCallActive(moCall, moCallSession);
        assertTrue("Call is not in Active State", (moCall.getDetails().getState()
                == Call.STATE_ACTIVE));

        moCall.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(moCall, moCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        waitForUnboundService();
    }

    @Test
    public void testOutGoingIncomingMultiCallHoldFailedTerminateByRemote() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call moCall = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl moCallSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        isCallActive(moCall, moCallSession);
        assertTrue("Call is not in Active State", (moCall.getDetails().getState()
                == Call.STATE_ACTIVE));

        sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));
        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl mtCallSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        moCallSession.addTestType(TestImsCallSessionImpl.TEST_TYPE_HOLD_NO_RESPONSE);

        Call mtCall = null;
        if (mCurrentCallId != null) {
            mtCall = getCall(mCurrentCallId);
            if (mtCall.getDetails().getState() == Call.STATE_RINGING) {
                mtCall.answer(0);
            }
        }

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        // received holdFailed because the other party of the outgoing call terminated the call
        waitCallRenegotiating(moCallSession);
        moCallSession.sendHoldFailRemoteTerminated();
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        isCallDisconnected(moCall, moCallSession);

        // incoming call accept again
        mtCall.answer(0);
        isCallActive(mtCall, mtCallSession);
        assertTrue("Call is not in Active State", (mtCall.getDetails().getState()
                == Call.STATE_ACTIVE));

        mtCall.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mtCall, mtCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @RequiresFlagsEnabled(Flags.FLAG_SUPPORT_TARGETED_HOLD_ACTIONS)
    @Test
    public void testTargetedSwapConcurrentCalls() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        // 1. DUT make a MO call
        final Uri imsUri1 = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras1 = new Bundle();
        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);
        telecomManager.placeCall(imsUri1, extras1);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        mCall1 = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));
        waitForCallSessionToNotBe(null);
        mCallSession1 = sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        isCallActive(mCall1, mCallSession1);

        // 2. Enable delayed hold response for the first call to mimic race condition
        mCallSession1.addTestType(TestImsCallSessionImpl.TEST_TYPE_DELAYED_HOLD_RESPONSE);

        // 3. DUT received MT call
        Bundle extras2 = new Bundle();
        sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras2);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        mCall2 = getCall(mCurrentCallId);
        assertTrue("Call is not in Ringing State", (mCall2.getDetails().getState()
                == Call.STATE_RINGING));

        // 4. DUT answer the second call. This will trigger Telecom to hold the first call.
        // Due to TEST_TYPE_DELAYED_HOLD_RESPONSE, the hold for mCall1 will be slow.
        mCall2.answer(0);

        // Wait for mCall2 to become active.
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return mCall2.getDetails().getState() == Call.STATE_ACTIVE;
                    }
                }, 15000, "Call 2 in Active State");

        // Now mCall2 is ACTIVE, but mCall1 hold is still pending (delayed for 10s).
        // Telecom still sees mCall1 as ACTIVE.
        // Mimic Telecom sending a redundant hold request for mCall1.
        mCall1.hold();

        // Wait a bit more to allow the race condition to occur.
        Thread.sleep(3000);

        // Assert that mCall2 is STILL active. If the bug is present, it will be in HOLDING
        // because TelephonyConnection.performHold() will target the "active" call (which is mCall2).
        assertEquals("Call 2 should still be ACTIVE but it was erroneously HELD",
                Call.STATE_ACTIVE, mCall2.getDetails().getState());

        // Cleanup
        mCall1.disconnect();
        mCall2.disconnect();
        waitForUnboundService();
    }

    @Test
    public void testOutGoingCallSwap() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);
        addOutgoingCalls();

        // Swap the call
        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        mCall1.unhold();
        assertTrue(
                "Call holding latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_HOLDING, WAIT_FOR_CALL_STATE));
        assertTrue("Call is not in Hold State", (mCall2.getDetails().getState()
                == Call.STATE_HOLDING));
        isCallActive(mCall1, mCallSession1);

        // After successful call swap disconnect the call
        mCall1.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall1, mCallSession1);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        //Wait till second call is in active state
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return (mCall2.getDetails().getState() == Call.STATE_ACTIVE)
                                ? true : false;
                    }
                }, WAIT_FOR_CALL_STATE_ACTIVE, "Call in Active State");

        isCallActive(mCall2, mCallSession2);
        mCall2.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall2, mCallSession2);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testOutGoingCallSwapFail() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);
        addOutgoingCalls();

        mCallSession1.addTestType(TestImsCallSessionImpl.TEST_TYPE_RESUME_FAILED);
        // Swap the call
        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        mCall1.unhold();
        assertTrue(
                "Call holding latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_HOLDING, WAIT_FOR_CALL_STATE));
        assertTrue("Call is not in Hold State", (mCall1.getDetails().getState()
                == Call.STATE_HOLDING));

        // Wait till second call is in active state
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return (mCall2.getDetails().getState() == Call.STATE_ACTIVE)
                                ? true : false;
                    }
                }, WAIT_FOR_CALL_STATE_ACTIVE, "Call in Active State");

        isCallActive(mCall2, mCallSession2);
        mCallSession1.removeTestType(TestImsCallSessionImpl.TEST_TYPE_RESUME_FAILED);
        mCall2.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall2, mCallSession2);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        // Wait till second call is in active state
        isCallActive(mCall1, mCallSession1);
        mCall1.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall1, mCallSession1);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testConferenceCall() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        setConferenceCallSupportOverride(true);
        Log.i(LOG_TAG, "testConference ");
        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        makeConferenceCall();

        //Disconnect the conference call.
        mConferenceCall.disconnect();

        // Verify conference participant connections are disconnected.
        assertParticipantAddedToConference(0);
        isCallDisconnected(mConferenceCall, mConfCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testConferenceCallFailure() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        setConferenceCallSupportOverride(true);
        Log.i(LOG_TAG, "testConferenceCallFailure ");
        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);
        addOutgoingCalls();
        mCallSession2.addTestType(TestImsCallSessionImpl.TEST_TYPE_CONFERENCE_FAILED);
        addConferenceCall(mCall1, mCall2);

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE_MERGE_FAILED);
        //Verify foreground call is in Active state after merge failed.
        assertTrue("Call is not in Active State", (mCall2.getDetails().getState()
                == Call.STATE_ACTIVE));
        //Verify background call is in Hold state after merge failed.
        assertTrue("Call is not in Holding State", (mCall1.getDetails().getState()
                == Call.STATE_HOLDING));

        mCall2.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall2, mCallSession2);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        //Wait till background call is in active state
        isCallActive(mCall1, mCallSession1);
        mCall1.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall1, mCallSession1);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testConferenceCallFailureByRemoteTerminated() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        setConferenceCallSupportOverride(true);

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);
        addOutgoingCalls();
        mCallSession2.addTestType(
                TestImsCallSessionImpl.TEST_TYPE_CONFERENCE_FAILED_REMOTE_TERMINATED);
        addConferenceCall(mCall1, mCall2);
        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);

        // first call is terminated by remote
        mCallSession1.sendTerminatedByRemote();
        // received mergeFailed due to terminated first call
        mCallSession2.sendMergedFailed();

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        // verify foreground call is in Active state after merge failed.
        assertTrue("Call is not in Active State", (mCall2.getDetails().getState()
                == Call.STATE_ACTIVE));
        // verify background call is in Disconnected state.
        isCallDisconnected(mCall1, mCallSession1);
        assertTrue("Call is not in Disconnected State", (mCall1.getDetails().getState()
                == Call.STATE_DISCONNECTED));

        mCall2.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall2, mCallSession2);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testCallJoinExistingConferenceCall() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        setConferenceCallSupportOverride(true);

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        makeConferenceCall();
        // add third outgoing call, third call : active , conference call : hold
        addThirdOutgoingCall();
        mCallSession3.addTestType(TestImsCallSessionImpl.TEST_TYPE_JOIN_EXIST_CONFERENCE);

        mCall3.conference(mConferenceCall);
        // Wait for merge complete for the third call:
        assertTrue(
                "Merge complete latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_MERGE_COMPLETE, WAIT_FOR_CALL_STATE));
        isCallActive(mConferenceCall, mConfCallSession);

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        // verify third call disconnected after conference Merge success
        assertParticipantDisconnected(mCall3);

        // verify conference participant connections are connected.
        assertParticipantAddedToConference(3);

        mConferenceCall.disconnect();

        assertParticipantAddedToConference(0);
        isCallDisconnected(mConferenceCall, mConfCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testCallJoinExistingConferenceCallAfterCallSwap() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        setConferenceCallSupportOverride(true);

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        makeConferenceCall();
        // add third outgoing call, third call : active , conference call : hold
        addThirdOutgoingCall();

        // swap the call
        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        mConferenceCall.unhold();
        isCallHolding(mCall3, mCallSession3);
        assertTrue("Call is not in Hold State", (mCall3.getDetails().getState()
                == Call.STATE_HOLDING));
        isCallActive(mConferenceCall, mConfCallSession);

        mConfCallSession.addTestType(
                TestImsCallSessionImpl.TEST_TYPE_JOIN_EXIST_CONFERENCE_AFTER_SWAP);

        // merge call
        mConferenceCall.conference(mCall3);
        assertTrue(
                "Merge start latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_MERGE_START, WAIT_FOR_CALL_STATE));

        // verify third call disconnected.
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        assertParticipantDisconnected(mCall3);

        // verify conference participant connections are connected.
        assertTrue(
                "Merge complete latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_MERGE_COMPLETE, WAIT_FOR_CALL_STATE));
        assertTrue(
                "Children changed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CHILDREN_CHANGED, WAIT_FOR_CALL_STATE));
        assertParticipantAddedToConference(3);

        isCallActive(mConferenceCall, mConfCallSession);

        // disconnect the conference call.
        mConferenceCall.disconnect();

        // verify conference participant connections are disconnected.
        assertParticipantAddedToConference(0);
        isCallDisconnected(mConferenceCall, mConfCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testCallJoinExistingConferenceCallAfterCallSwapFail() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        setConferenceCallSupportOverride(true);

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        makeConferenceCall();
        // add third outgoing call, third call : active , conference call : hold
        addThirdOutgoingCall();

        // swap the call
        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        mConferenceCall.unhold();
        isCallHolding(mCall3, mCallSession3);
        assertTrue("Call is not in Hold State", (mCall3.getDetails().getState()
                == Call.STATE_HOLDING));
        isCallActive(mConferenceCall, mConfCallSession);

        // fail to merge
        mConfCallSession.addTestType(
                TestImsCallSessionImpl.TEST_TYPE_JOIN_EXIST_CONFERENCE_FAILED_AFTER_SWAP);

        mConferenceCall.conference(mCall3);
        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE_MERGE_FAILED);

        // verify foreground call is in Active state after merge failed.
        assertTrue("Call is not in Active State", (mConferenceCall.getDetails().getState()
                == Call.STATE_ACTIVE));
        // verify background call is in Hold state after merge failed.
        assertTrue("Call is not in Holding State", (mCall3.getDetails().getState()
                == Call.STATE_HOLDING));

        // disconnect the conference call.
        mConferenceCall.disconnect();

        // verify conference participant connections are disconnected.
        assertParticipantAddedToConference(0);
        isCallDisconnected(mConferenceCall, mConfCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        // verify third call is active
        isCallActive(mCall3, mCallSession3);
        mCall3.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall3, mCallSession3);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SUPPORT_SAME_URI_CONFERENCE_SRVCC)
    public void testConferenceCallSameUri() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        setConferenceCallSupportOverride(true);
        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);
        String address = "5551212";
        makeConferenceCall(
                Uri.fromParts(PhoneAccount.SCHEME_TEL, address, null),
                Uri.fromParts(PhoneAccount.SCHEME_TEL, address, null));

        mConferenceCall.disconnect();
        isCallDisconnected(mConferenceCall, mConfCallSession);
        waitForUnboundService();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_SUPPORT_SAME_URI_CONFERENCE_SRVCC)
    public void testConferenceSrvccSameUri() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        setConferenceCallSupportOverride(true);

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);
        String partAddress = "+15555550000";

        makeConferenceCall(
                Uri.fromParts(PhoneAccount.SCHEME_TEL, partAddress, null),
                Uri.fromParts(PhoneAccount.SCHEME_TEL, partAddress, null));
        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        assertEquals(1, mServiceCallBack.getService().getConferenceCallCount());
        assertEquals(2, mConferenceCall.getChildren().size());

        // Trigger SRVCC for the conference call, the only call tracked in IMS is the ims conf host.
        verifySrvccStateChange(SRVCC_STATE_HANDOVER_STARTED);
        verifySrvccStateChange(SRVCC_STATE_HANDOVER_COMPLETED);
        // followed by the conf participants
        assertTrue(
                sMockModemManager.triggerHandoverCall(
                        sTestSlot, partAddress, true /*isMultiparty*/));
        assertTrue(
                sMockModemManager.triggerHandoverCall(
                        sTestSlot, partAddress, true /*isMultiparty*/));

        // ImsCallSession should be terminated in favor of GsmConnection.
        isCallSessionTerminated(mConfCallSession);
        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        // Get the new conference session based on GsmConference
        mConferenceCall = mServiceCallBack.getService().getLastConferenceCall();
        assertNotNull("Unable to add conference call, its null", mConferenceCall);
        assertEquals(1, mServiceCallBack.getService().getConferenceCallCount());
        assertEquals(2, mConferenceCall.getChildren().size());

        mConferenceCall.disconnect();
        isCallDisconnected(mConferenceCall, mConfCallSession);
        waitForUnboundService();
    }

    @Test
    public void testSetCallAudioHandler() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);
        AudioManager mAudioManager = (AudioManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.AUDIO_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        mAudioManager.setMode(AudioManager.MODE_NORMAL);
        Log.i(LOG_TAG, "testSetCallAudioHandler - Reset AudioMode: " + mAudioManager.getMode());

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);

        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        sServiceConnector.getCarrierService().getMmTelFeature()
                .setCallAudioHandler(MmTelFeature.AUDIO_HANDLER_ANDROID);
        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);

        assertNotEquals(AudioManager.MODE_NORMAL, mAudioManager.getMode());
        assertEquals(AudioManager.MODE_IN_COMMUNICATION, mAudioManager.getMode());

        call.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        initializeLatches();

        // Place the 2nd outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        callSession = sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        sServiceConnector.getCarrierService().getMmTelFeature()
                .setCallAudioHandler(MmTelFeature.AUDIO_HANDLER_BASEBAND);
        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);

        assertNotEquals(AudioManager.MODE_NORMAL, mAudioManager.getMode());
        assertEquals(AudioManager.MODE_IN_CALL, mAudioManager.getMode());

        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testNotifyCallStateChanged() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);
        String callSessionId = callSession.getCallId();

        LinkedBlockingQueue<List<CallState>> queue = new LinkedBlockingQueue<>();
        ImsCallingTest.TestTelephonyCallbackForCallStateChange testCb =
                new ImsCallingTest.TestTelephonyCallbackForCallStateChange(queue);

        // test registration without permission
        try {
            sTelephonyManager.registerTelephonyCallback(Runnable::run, testCb);
            fail("registerTelephonyCallback requires READ_PRECISE_PHONE_STATE permission.");
        } catch (SecurityException e) {
            //expected
        }

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                sTelephonyManager, (tm) -> tm.registerTelephonyCallback(Runnable::run, testCb));

        // Expect to receive cached CallState in TelephonyRegistry when the listener register event.
        List<CallState> callStateList = queue.poll(ImsUtils.TEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        assertNotNull(callStateList);
        assertEquals(1, callStateList.size());
        assertEquals(
                PreciseCallState.PRECISE_CALL_STATE_ACTIVE, callStateList.get(0).getCallState());
        assertEquals(callSessionId, callStateList.get(0).getImsCallSessionId());
        assertEquals(ImsCallProfile.CALL_TYPE_VOICE, callStateList.get(0).getImsCallType());
        assertEquals(ImsCallProfile.SERVICE_TYPE_NORMAL,
                callStateList.get(0).getImsCallServiceType());

        // Hold Call.
        ImsStreamMediaProfile mediaProfile = new ImsStreamMediaProfile(
                ImsStreamMediaProfile.AUDIO_QUALITY_AMR,
                ImsStreamMediaProfile.DIRECTION_SEND_RECEIVE,
                ImsStreamMediaProfile.VIDEO_QUALITY_QCIF,
                ImsStreamMediaProfile.DIRECTION_SEND_RECEIVE,
                ImsStreamMediaProfile.RTT_MODE_DISABLED);
        callSession.hold(mediaProfile);

        //Check receiving CallState change callback.
        callStateList = queue.poll(ImsUtils.TEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        assertNotNull(callStateList);
        assertEquals(1, callStateList.size());
        assertEquals(
                PreciseCallState.PRECISE_CALL_STATE_HOLDING, callStateList.get(0).getCallState());
        assertEquals(callSessionId, callStateList.get(0).getImsCallSessionId());
        assertEquals(ImsCallProfile.CALL_TYPE_VOICE, callStateList.get(0).getImsCallType());
        assertEquals(ImsCallProfile.SERVICE_TYPE_NORMAL,
                callStateList.get(0).getImsCallServiceType());

        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testNotifyMediaCallStatusChanged() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);
        String callSessionId = callSession.getCallId();

        LinkedBlockingQueue<MediaQualityStatus> queue = new LinkedBlockingQueue<>();
        ImsCallingTest.TestTelephonyCallback testCb =
                new ImsCallingTest.TestTelephonyCallback(queue);

        // test registration without permission
        try {
            sTelephonyManager.registerTelephonyCallback(Runnable::run, testCb);
            fail("registerTelephonyCallback requires READ_PRECISE_PHONE_STATE permission.");
        } catch (SecurityException e) {
            //expected
        }

        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                sTelephonyManager,
                (tm) -> tm.registerTelephonyCallback(Runnable::run, testCb));

        MediaQualityStatus status = queue.poll(ImsUtils.TEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        assertNotNull(status);
        assertEquals(callSessionId, status.getCallSessionId());
        assertEquals(MediaQualityStatus.MEDIA_SESSION_TYPE_AUDIO, status.getMediaSessionType());
        assertEquals(AccessNetworkConstants.TRANSPORT_TYPE_WWAN, status.getTransportType());
        assertEquals(0, status.getRtpPacketLossRate());
        assertEquals(0, status.getRtpJitterMillis());
        assertEquals(0, status.getRtpInactivityMillis());

        //Notify a new media quality status.
        sServiceConnector.getCarrierService().getMmTelFeature()
                .notifyMediaQualityStatusChanged(new MediaQualityStatus(callSessionId,
                        MediaQualityStatus.MEDIA_SESSION_TYPE_AUDIO,
                        AccessNetworkConstants.TRANSPORT_TYPE_WWAN,
                        TEST_RTP_THRESHOLD_PACKET_LOSS_RATE,
                        TEST_RTP_THRESHOLD_JITTER_MILLIS,
                        TEST_RTP_THRESHOLD_INACTIVITY_TIME_MILLIS));

        status = queue.poll(ImsUtils.TEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        assertNotNull(status);
        assertEquals(callSessionId, status.getCallSessionId());
        assertEquals(MediaQualityStatus.MEDIA_SESSION_TYPE_AUDIO, status.getMediaSessionType());
        assertEquals(AccessNetworkConstants.TRANSPORT_TYPE_WWAN, status.getTransportType());
        assertEquals(TEST_RTP_THRESHOLD_PACKET_LOSS_RATE, status.getRtpPacketLossRate());
        assertEquals(TEST_RTP_THRESHOLD_JITTER_MILLIS, status.getRtpJitterMillis());
        assertEquals(TEST_RTP_THRESHOLD_INACTIVITY_TIME_MILLIS, status.getRtpInactivityMillis());

        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testOutGoingEmergencyCall() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        boolean supportDomainSelection =
                ShellIdentityUtils.invokeMethodWithShellPermissions(sTelephonyManager,
                        (tm) -> tm.isDomainSelectionSupported());

        if (supportDomainSelection) {
            return;
        }

        LinkedBlockingQueue<List<CallState>> queue = new LinkedBlockingQueue<>();
        ImsCallingTest.TestTelephonyCallbackForCallStateChange testCb =
                new ImsCallingTest.TestTelephonyCallbackForCallStateChange(queue);
        testCb.setTestEmergencyNumber(TEST_EMERGENCY_NUMBER);
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                sTelephonyManager, (tm) -> tm.registerTelephonyCallback(Runnable::run, testCb));
        setupForEmergencyCalling(TEST_EMERGENCY_NUMBER);
        assertTrue(
                "Failed to receive test emergency number configured",
                testCb.waitForTestEmergencyNumberConfigured());

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        // It is possible on some devices (particularly wearables) that
        // the packages/services/Telephony/res/values/config.xml value
        // `config_pstnCanPlaceEmergencyCalls` is `FALSE`.  In this case, there will be no
        // TelephonyConnectionService phone account registered with
        // `CAPABILITY_PLACE_EMERGENCY_CALLS`; as a consequence this test would fail because Telecom
        // will not be able to find a phone account capable of placing an emergency call, even
        // though we're using a test ImsService.
        assumeTrue(
                "Device has `config_pstnCanPlaceEmergencyCalls` set `false`, skipping",
                ImsUtils.hasEmergencyCallCapablePhoneAccount());

        // Place outgoing emergency call
        telecomManager.placeCall(TEST_EMERGENCY_URI, new Bundle());

        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));
        Call call = getCall(mCurrentCallId);
        waitForCallSessionToNotBe(null);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        assertTrue(
                "Failed to receive outgoing emergency call",
                testCb.waitForOutgoingEmergencyCall(TEST_EMERGENCY_NUMBER));
        assertTrue("Failed to receive call active state", testCb.waitForCallActive());

        TestImsCallSessionImpl callSession = sServiceConnector.getCarrierService().getMmTelFeature()
                .getImsCallsession();
        isCallActive(call, callSession);

        call.disconnect();
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IGNORE_INCALL_MMI_FOR_EMERGENCY)
    public void testOutgoingEmergencyCall_InCallMmiCode() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        boolean supportDomainSelection =
                ShellIdentityUtils.invokeMethodWithShellPermissions(sTelephonyManager,
                        (tm) -> tm.isDomainSelectionSupported());

        // A similar test is implemented in EmergencyCallDomainSelectionTestOnMockModem to test the
        // case where domain selection is supported.
        if (supportDomainSelection) {
            return;
        }

        LinkedBlockingQueue<List<CallState>> queue = new LinkedBlockingQueue<>();
        ImsCallingTest.TestTelephonyCallbackForCallStateChange testCb =
                new ImsCallingTest.TestTelephonyCallbackForCallStateChange(queue);
        testCb.setTestEmergencyNumber(TEST_EMERGENCY_NUMBER);
        ShellIdentityUtils.invokeMethodWithShellPermissionsNoReturn(
                sTelephonyManager, (tm) -> tm.registerTelephonyCallback(Runnable::run, testCb));
        setupForEmergencyCalling(TEST_EMERGENCY_NUMBER);
        assertTrue(
                "Failed to receive test emergency number configured",
                testCb.waitForTestEmergencyNumberConfigured());

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        // It is possible on some devices (particularly wearables) that
        // the packages/services/Telephony/res/values/config.xml value
        // `config_pstnCanPlaceEmergencyCalls` is `FALSE`.  In this case, there will be no
        // TelephonyConnectionService phone account registered with
        // `CAPABILITY_PLACE_EMERGENCY_CALLS`; as a consequence this test would fail because Telecom
        // will not be able to find a phone account capable of placing an emergency call, even
        // though we're using a test ImsService.
        assumeTrue(
                "Device has `config_pstnCanPlaceEmergencyCalls` set `false`, skipping",
                ImsUtils.hasEmergencyCallCapablePhoneAccount());

        // Place outgoing emergency call
        telecomManager.placeCall(TEST_EMERGENCY_URI, new Bundle());

        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));
        Call call = getCall(mCurrentCallId);
        waitForCallSessionToNotBe(null);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        assertTrue(
                "Failed to receive outgoing emergency call",
                testCb.waitForOutgoingEmergencyCall(TEST_EMERGENCY_NUMBER));
        assertTrue("Failed to receive call active state", testCb.waitForCallActive());

        TestImsCallSessionImpl callSession = sServiceConnector.getCarrierService().getMmTelFeature()
                .getImsCallsession();
        isCallActive(call, callSession);

        // Send InCall MMI code to hang up the emergency call and ensure it does not affect the
        // ACTIVE emergency call.
        telecomManager.placeCall(TEST_HANG_UP_IN_CALL_MMI_URI, new Bundle());
        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        isCallActive(call, callSession);

        call.disconnect();
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testCallSessionTransferred() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);
        addOutgoingCalls();
        mCallSession1.addTestType(TestImsCallSessionImpl.TEST_TYPE_TRANSFERRED);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);
        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(4), null);
        Bundle extras = new Bundle();

        telecomManager.placeCall(imsUri, extras);

        // Wait for transfer result notification
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return mCallSession1.isTransferResultNotified();
                    }
                }, WAIT_FOR_CALL_STATE_ACTIVE, "Notify IMS call session transfer result");

        isCallDisconnected(mCall1, mCallSession1);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        // Terminate the other call to mimic network behavior after the call transfer
        mCallSession2.terminate(ImsReasonInfo.CODE_USER_TERMINATED);
        isCallDisconnected(mCall2, mCallSession2);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        waitForUnboundService();
    }

    @Test
    public void testCallSessionTransferFailed() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);
        addOutgoingCalls();
        mCallSession1.addTestType(TestImsCallSessionImpl.TEST_TYPE_TRANSFER_FAILED);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);
        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(4), null);
        Bundle extras = new Bundle();

        telecomManager.placeCall(imsUri, extras);

        // Wait for transfer result notification
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return mCallSession1.isTransferResultNotified();
                    }
                }, WAIT_FOR_CONDITION, "Notify IMS call session transfer result");

        mCall2.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall2, mCallSession2);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        mCall1.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall1, mCallSession1);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        waitForUnboundService();
    }

    @Test
    public void testSrvccActiveCall() throws Exception {
        assumeTrue("IMS calls not supported", ImsUtils.shouldTestImsCall());
        assumeTrue("IMS HAL not supported", sSupportsImsHal);

        bindImsService();

        // Place outgoing call
        Call call = placeOutgoingCall();

        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        List<SrvccCall> profiles = new ArrayList<>();
        List<SrvccCall> effectiveProfiles = new ArrayList<>();
        PersistableBundle bundle = new PersistableBundle();
        bundle.putIntArray(
                CarrierConfigManager.ImsVoice.KEY_SRVCC_TYPE_INT_ARRAY,
                new int[] {
                    BASIC_SRVCC_SUPPORT,
                });
        SrvccCall srvccProfile =
                new SrvccCall(
                        callSession.getCallId(),
                        PRECISE_CALL_STATE_ACTIVE,
                        callSession.getCallProfile());
        profiles.add(srvccProfile);
        effectiveProfiles.add(srvccProfile);

        verifySrvccTypeFiltered(bundle, profiles, effectiveProfiles);

        profiles.clear();
        effectiveProfiles.clear();

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testSendAnbrQuery() throws Exception {
        assumeTrue("IMS calls not supported", ImsUtils.shouldTestImsCall());
        assumeTrue("IMS HAL not supported", sSupportsImsHal);

        bindImsService();

        // Place outgoing call
        Call call = placeOutgoingCall();

        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        sMockModemManager.resetAnbrValues(sTestSlot);
        callSession.callSessionSendAnbrQuery(2, 1, 24400);
        TimeUnit.MILLISECONDS.sleep(500);

        int[] retValues = sMockModemManager.getAnbrValues(sTestSlot);
        assertNotNull(retValues);
        assertEquals(2, retValues[0]);
        assertEquals(1, retValues[1]);
        assertEquals(24400, retValues[2]);

        call.disconnect();
        waitForUnboundService();
    }

    @Test
    public void testNotifyAnbr() throws Exception {
        assumeTrue("IMS calls not supported", ImsUtils.shouldTestImsCall());
        assumeTrue("IMS HAL not supported", sSupportsImsHal);

        bindImsService();

        // Place outgoing call
        Call call = placeOutgoingCall();

        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        callSession.resetAnbrValues();
        assertTrue("Notify ANBR failed", sMockModemManager.notifyAnbr(sTestSlot, 2, 1, 24400));
        TimeUnit.MILLISECONDS.sleep(500);

        int[] retValues = callSession.getAnbrValues();
        assertNotNull(retValues);
        assertEquals(2, retValues[0]);
        assertEquals(1, retValues[1]);
        assertEquals(24400, retValues[2]);

        call.disconnect();
        waitForUnboundService();
    }

    @Test
    public void testSrvccIncomingCall() throws Exception {
        assumeTrue("IMS calls not supported", ImsUtils.shouldTestImsCall());
        assumeTrue("IMS HAL not supported", sSupportsImsHal);

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        Bundle extras = new Bundle();
        sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        if (call.getDetails().getState() == call.STATE_RINGING) {
            TimeUnit.MILLISECONDS.sleep(5000);
            TestImsCallSessionImpl callSession =
                    sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

            List<SrvccCall> profiles = new ArrayList<>();
            List<SrvccCall> effectiveProfiles = new ArrayList<>();
            PersistableBundle bundle = new PersistableBundle();
            bundle.putIntArray(
                    CarrierConfigManager.ImsVoice.KEY_SRVCC_TYPE_INT_ARRAY,
                    new int[] {
                        BASIC_SRVCC_SUPPORT,
                    });
            SrvccCall srvccProfile =
                    new SrvccCall(
                            callSession.getCallId(),
                            PRECISE_CALL_STATE_INCOMING,
                            callSession.getCallProfile());
            profiles.add(srvccProfile);

            verifySrvccTypeFiltered(bundle, profiles, effectiveProfiles);

            bundle = new PersistableBundle();
            bundle.putIntArray(
                    CarrierConfigManager.ImsVoice.KEY_SRVCC_TYPE_INT_ARRAY,
                    new int[] {
                        BASIC_SRVCC_SUPPORT, ALERTING_SRVCC_SUPPORT,
                    });
            effectiveProfiles.add(srvccProfile);

            verifySrvccTypeFiltered(bundle, profiles, effectiveProfiles);

            profiles.clear();
            effectiveProfiles.clear();

            call.answer(0);
        }

        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        callSession.terminateIncomingCall();

        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testSrvccPreAlertingIncomingCall() throws Exception {
        assumeTrue("IMS calls not supported", ImsUtils.shouldTestImsCall());
        assumeTrue("IMS HAL not supported", sSupportsImsHal);

        bindImsService();

        List<SrvccCall> profiles = new ArrayList<>();
        List<SrvccCall> effectiveProfiles = new ArrayList<>();
        PersistableBundle bundle = new PersistableBundle();
        bundle.putIntArray(
                CarrierConfigManager.ImsVoice.KEY_SRVCC_TYPE_INT_ARRAY,
                new int[] {
                    BASIC_SRVCC_SUPPORT,
                });
        SrvccCall srvccProfile =
                new SrvccCall("", PRECISE_CALL_STATE_INCOMING_SETUP, new ImsCallProfile());
        profiles.add(srvccProfile);

        verifySrvccTypeFiltered(bundle, profiles, effectiveProfiles);

        bundle = new PersistableBundle();
        bundle.putIntArray(
                CarrierConfigManager.ImsVoice.KEY_SRVCC_TYPE_INT_ARRAY,
                new int[] {
                    BASIC_SRVCC_SUPPORT, PREALERTING_SRVCC_SUPPORT,
                });
        effectiveProfiles.add(srvccProfile);

        verifySrvccTypeFiltered(bundle, profiles, effectiveProfiles);

        profiles.clear();
        effectiveProfiles.clear();
    }

    @Test
    public void testSrvccHoldingCall() throws Exception {
        assumeTrue("IMS calls not supported", ImsUtils.shouldTestImsCall());
        assumeTrue("IMS HAL not supported", sSupportsImsHal);

        bindImsService();

        // Place outgoing call
        Call call = placeOutgoingCall();

        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        TimeUnit.MILLISECONDS.sleep(WAIT_UPDATE_TIMEOUT_MS);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        // Put on hold
        call.hold();
        assertTrue(
                "Call holding latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_HOLDING, WAIT_FOR_CALL_STATE));

        List<SrvccCall> profiles = new ArrayList<>();
        List<SrvccCall> effectiveProfiles = new ArrayList<>();
        PersistableBundle bundle = new PersistableBundle();
        bundle.putIntArray(
                CarrierConfigManager.ImsVoice.KEY_SRVCC_TYPE_INT_ARRAY,
                new int[] {
                    BASIC_SRVCC_SUPPORT,
                });
        SrvccCall srvccProfile =
                new SrvccCall(
                        callSession.getCallId(),
                        PRECISE_CALL_STATE_HOLDING,
                        callSession.getCallProfile());
        profiles.add(srvccProfile);

        verifySrvccTypeFiltered(bundle, profiles, effectiveProfiles);

        bundle = new PersistableBundle();
        bundle.putIntArray(
                CarrierConfigManager.ImsVoice.KEY_SRVCC_TYPE_INT_ARRAY,
                new int[] {
                    BASIC_SRVCC_SUPPORT, MIDCALL_SRVCC_SUPPORT,
                });
        effectiveProfiles.add(srvccProfile);

        verifySrvccTypeFiltered(bundle, profiles, effectiveProfiles);

        profiles.clear();
        effectiveProfiles.clear();

        ImsUtils.waitInCurrentState(WAIT_IN_CURRENT_STATE);
        call.disconnect();

        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }

    @Test
    public void testRttHoldIsDisabledByCarrierConfig() throws Exception {
        bindImsService();
        PersistableBundle bundle = new PersistableBundle();
        // Disable RTT hold.
        bundle.putBoolean(CarrierConfigManager.KEY_ALLOW_HOLD_IN_RTT_CALL_BOOL, false);
        bundle.putBoolean(CarrierConfigManager.KEY_ALLOW_HOLD_IN_IMS_CALL_BOOL, true);
        overrideCarrierConfig(bundle);

        // Place outgoing call.
        Call call = placeOutgoingCall();
        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        // Trigger the RTT session.
        ImsCallProfile profile = callSession.getCallProfile();
        ImsStreamMediaProfile mediaProfile = profile.getMediaProfile();
        mediaProfile.setRttMode(ImsStreamMediaProfile.RTT_MODE_FULL);
        callSession.update(profile.getCallType(), mediaProfile);

        waitForRttActive(call, true);

        // Verify that hold capabilities are NOT present.
        waitForCallCapabilitiesToBeRemoved(call, Call.Details.CAPABILITY_SUPPORT_HOLD);
        waitForCallCapabilitiesToBeRemoved(call, Call.Details.CAPABILITY_HOLD);

        call.disconnect();
        waitForUnboundService();
        overrideCarrierConfig(null);
    }

    @Test
    public void testRttHoldIsEnabledByCarrierConfig() throws Exception {
        bindImsService();
        PersistableBundle bundle = new PersistableBundle();
        // Enable RTT hold.
        bundle.putBoolean(CarrierConfigManager.KEY_ALLOW_HOLD_IN_RTT_CALL_BOOL, true);
        bundle.putBoolean(CarrierConfigManager.KEY_ALLOW_HOLD_IN_IMS_CALL_BOOL, true);
        overrideCarrierConfig(bundle);

        // Place outgoing call.
        Call call = placeOutgoingCall();
        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        // Trigger the RTT session.
        ImsCallProfile profile = callSession.getCallProfile();
        ImsStreamMediaProfile mediaProfile = profile.getMediaProfile();
        mediaProfile.setRttMode(ImsStreamMediaProfile.RTT_MODE_FULL);
        callSession.update(profile.getCallType(), mediaProfile);

        waitForRttActive(call, true);

        // Verify that hold capabilities are present.
        waitForCallCapabilities(call, Call.Details.CAPABILITY_SUPPORT_HOLD);
        waitForCallCapabilities(call, Call.Details.CAPABILITY_HOLD);

        call.disconnect();
        waitForUnboundService();
        overrideCarrierConfig(null);
    }

    @Test
    public void testNonRttNormalCallHoldIsEnabled() throws Exception {
        bindImsService();
        PersistableBundle bundle = new PersistableBundle();
        // Disable RTT hold.
        bundle.putBoolean(CarrierConfigManager.KEY_ALLOW_HOLD_IN_RTT_CALL_BOOL, false);
        bundle.putBoolean(CarrierConfigManager.KEY_ALLOW_HOLD_IN_IMS_CALL_BOOL, true);
        overrideCarrierConfig(bundle);

        // Place outgoing non-RTT call.
        Call call = placeOutgoingCall();
        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        // Verify that hold capabilities are present.
        waitForCallCapabilities(call, Call.Details.CAPABILITY_SUPPORT_HOLD);
        waitForCallCapabilities(call, Call.Details.CAPABILITY_HOLD);

        call.disconnect();
        waitForUnboundService();
        overrideCarrierConfig(null);
    }

    @RequiresFlagsEnabled(Flags.FLAG_SUPPORT_AUTO_UNHOLD)
    @Test
    public void testAutoUnholdBgCallOnRemoteDisconnect_ConfigSupported() throws Exception {
        verifyAutoUnholdFeature(true /* enableAutoUnhold */);
    }

    @RequiresFlagsEnabled(Flags.FLAG_SUPPORT_AUTO_UNHOLD)
    @Test
    public void testAutoUnholdBgCallOnRemoteDisconnect_ConfigNotSupported() throws Exception {
        verifyAutoUnholdFeature(false /* enableAutoUnhold */);
    }

    @RequiresFlagsEnabled(Flags.FLAG_LOG_CALLS_ANSWERED_ELSEWHERE)
    @ApiTest(apis = "android.telephony.CarrierConfigManager#KEY_LOG_CALLS_ANSWERED_ELSEWHERE_BOOL")
    @Test
    public void testAnsweredElsewhere_doNotLogExtra() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        // Set carrier config to NOT log calls answered elsewhere.
        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_LOG_CALLS_ANSWERED_ELSEWHERE_BOOL, false);
        overrideCarrierConfig(bundle);

        try {
            bindImsService();
            mServiceCallBack = new ServiceCallBack();
            InCallServiceStateValidator.setCallbacks(mServiceCallBack);

            // Set up incoming call
            Bundle extras = new Bundle();
            sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
            assertTrue(
                    "Call added latch countdown failed",
                    callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

            Call call = getCall(mCurrentCallId);
            waitForCallState(call, Call.STATE_RINGING);

            waitForCallSessionToNotBe(null);
            TestImsCallSessionImpl callSession =
                    sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
            callSession.simulateCallDisconnection(ImsReasonInfo.CODE_ANSWERED_ELSEWHERE);
            isCallDisconnected(call, callSession);

            // The TelephonyConnection will be set to disconnected and should have the extra.
            Bundle callDetailsExtras = call.getDetails().getExtras();
            assertNotNull(callDetailsExtras);
            assertTrue("EXTRA_DO_NOT_LOG_CALL should be present",
                    callDetailsExtras.getBoolean(TelecomManager.EXTRA_DO_NOT_LOG_CALL));

            assertTrue(
                    "Call removed latch countdown failed",
                    callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
            waitForUnboundService();
        } finally {
            // Cleanup
            overrideCarrierConfig(null);
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_LOG_CALLS_ANSWERED_ELSEWHERE)
    @ApiTest(apis = "android.telephony.CarrierConfigManager#KEY_LOG_CALLS_ANSWERED_ELSEWHERE_BOOL")
    @Test
    public void testAnsweredElsewhere_isLoggedByDefault() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        // Set carrier config to default (log calls answered elsewhere).
        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_LOG_CALLS_ANSWERED_ELSEWHERE_BOOL, true);
        overrideCarrierConfig(bundle);

        try {
            bindImsService();
            mServiceCallBack = new ServiceCallBack();
            InCallServiceStateValidator.setCallbacks(mServiceCallBack);

            // Set up incoming call
            Bundle extras = new Bundle();
            sServiceConnector.getCarrierService().getMmTelFeature().onIncomingCallReceived(extras);
            assertTrue(
                    "Call added latch countdown failed",
                    callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

            Call call = getCall(mCurrentCallId);
            waitForCallState(call, Call.STATE_RINGING);

            waitForCallSessionToNotBe(null);
            TestImsCallSessionImpl callSession =
                    sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

            // Terminate with ANSWERED_ELSEWHERE.
            callSession.simulateCallDisconnection(ImsReasonInfo.CODE_ANSWERED_ELSEWHERE);
            isCallDisconnected(call, callSession);

            // The TelephonyConnection will be set to disconnected and should NOT have the extra.
            Bundle callDetailsExtras = call.getDetails().getExtras();
            assertFalse("EXTRA_DO_NOT_LOG_CALL should not be present",
                    callDetailsExtras != null && callDetailsExtras.containsKey(
                            TelecomManager.EXTRA_DO_NOT_LOG_CALL));

            assertTrue(
                    "Call removed latch countdown failed",
                    callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
            waitForUnboundService();
        } finally {
            // Cleanup
            overrideCarrierConfig(null);
        }
    }

    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_VT_CALL_LOW_BATTERY_CONFIG)
    @Test
    public void testIncomingVideoCallInLowBattery() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(
                CarrierConfigManager.KEY_ALLOW_VIDEO_CALL_IN_LOW_BATTERY_BOOL,
                false);

        overrideCarrierConfig(bundle);

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        try {
            Bundle extras = new Bundle();
            extras.putBoolean(ImsCallProfile.EXTRA_LOW_BATTERY, true);

            // Call should be auto rejected when the incoming call is received
            sServiceConnector
                    .getCarrierService()
                    .getMmTelFeature()
                    .onIncomingCallReceived(extras, ImsCallProfile.CALL_TYPE_VT);

            waitForCallSessionToNotBe(null);
            TestImsCallSessionImpl callSession =
                    sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
            assertNotNull("Unable to get callSession, its null", callSession);
            // The call is rejected early in ImsPhoneCallTracker and onCreateIncomingConnection
            // fails in TelephonyConnectionService.
            // As a result, the call is NEVER added to the InCallService.
            assertFalse(
                    "Call should NOT be added to InCallService",
                    callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));
        } finally {
            // Cleanup
            overrideCarrierConfig(null);
        }
    }

    @Test
    @RequiresFlagsEnabled(android.telecom.flags.Flags.FLAG_EXPLICIT_CALL_TRANSFER)
    public void testBlindTransfer() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        callSession.addTestType(TestImsCallSessionImpl.TEST_TYPE_TRANSFERRED);

        final Uri imsTransferUri = Uri.fromParts(PhoneAccount.SCHEME_TEL,
                                                 String.valueOf(++sCounter), null);
        call.transfer(imsTransferUri, false);

        // The transferor call had to be terminated
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
    }

    @Test
    @RequiresFlagsEnabled(android.telecom.flags.Flags.FLAG_EXPLICIT_CALL_TRANSFER)
    public void testAssuredTransfer() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }


        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        callSession.addTestType(TestImsCallSessionImpl.TEST_TYPE_TRANSFERRED);

        final Uri imsTransferUri = Uri.fromParts(PhoneAccount.SCHEME_TEL,
                                                 String.valueOf(++sCounter), null);
        call.transfer(imsTransferUri, true);

        // The transferor call had to be terminated in order to
        // mimic network behavior after the call transfer
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        waitForUnboundService();

    }

    @Test
    @RequiresFlagsEnabled(android.telecom.flags.Flags.FLAG_EXPLICIT_CALL_TRANSFER)
    public void testAssuredTransferFailed() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));

        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl callSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(call, callSession);

        callSession.addTestType(TestImsCallSessionImpl.TEST_TYPE_TRANSFER_FAILED);

        final Uri imsTransferUri = Uri.fromParts(PhoneAccount.SCHEME_TEL,
                                                 String.valueOf(++sCounter), null);
        call.transfer(imsTransferUri, true);

        // The transferor call has to be active in order to
        // mimic network behavior after the call transfer
        isCallActive(call, callSession);

        call.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(call, callSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        waitForUnboundService();
    }

    @Test
    @RequiresFlagsEnabled(android.telecom.flags.Flags.FLAG_EXPLICIT_CALL_TRANSFER)
    public void testConsultativeTransfer() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        // Places 2 outgoing calls. mCall1 and mCall2.
        // mCall1 is on hold, mCall2 is active
        addOutgoingCalls();

        // Initiate a Consultative Transfer
        mCallSession1.addTestType(TestImsCallSessionImpl.TEST_TYPE_TRANSFERRED);
        mCall2.transfer(mCall1);


        // Wait for transfer result notification
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return mCallSession1.isTransferResultNotified();
                    }
                }, WAIT_FOR_CALL_STATE_ACTIVE, "Notify IMS call session transfer result");

        // Verify if both the calls are disconnected from Transferor point of view.
        isCallDisconnected(mCall1, mCallSession1);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        mCallSession2.terminate(ImsReasonInfo.CODE_USER_TERMINATED);

        isCallDisconnected(mCall2, mCallSession2);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        waitForUnboundService();
    }

    @Test
    @RequiresFlagsEnabled(android.telecom.flags.Flags.FLAG_EXPLICIT_CALL_TRANSFER)
    public void testConsultativeTransferFailed() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }


        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        // Places 2 outgoing calls. mCall1 and mCall2.
        // mCall1 is on hold, mCall2 is active
        addOutgoingCalls();

        // Initiate a Consultative Transfer
        mCallSession1.addTestType(TestImsCallSessionImpl.TEST_TYPE_TRANSFER_FAILED);
        mCall2.transfer(mCall1);


        // Wait for transfer result notification
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return mCallSession1.isTransferResultNotified();
                    }
                }, WAIT_FOR_CALL_STATE_ACTIVE, "Notify IMS call session transfer result");

        // Verify if both the calls are still held & active since the transfer failed.
        assertTrue("Call is not in Hold State", (mCall1.getDetails().getState()
                == Call.STATE_HOLDING));

        assertTrue("Call is not in Active State", (mCall2.getDetails().getState()
                == Call.STATE_ACTIVE));

        // Disconnect both the calls.
        mCall2.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall2, mCallSession2);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        mCall1.disconnect();
        assertTrue(
                "Call disconnecting latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DISCONNECTING, WAIT_FOR_CALL_STATE));
        isCallDisconnected(mCall1, mCallSession1);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));

        waitForUnboundService();
    }

    private void verifySrvccStateChange(int state) throws Exception {
        assertTrue(
                "SRVCC state notify failed", sMockModemManager.srvccStateNotify(sTestSlot, state));
        sServiceConnector
                .getCarrierService()
                .getMmTelFeature()
                .getSrvccStateLatch()
                .await(WAIT_UPDATE_TIMEOUT_MS, TimeUnit.MILLISECONDS);

        assertEquals(
                state, sServiceConnector.getCarrierService().getMmTelFeature().getSrvccState());
    }

    private void verifySrvccTypeFiltered(
            PersistableBundle bundle, List<SrvccCall> profiles, List<SrvccCall> effectiveProfiles)
            throws Exception {
        // Trigger carrier config changed
        overrideCarrierConfig(bundle);

        // HANDOVER_STARTED
        verifySrvccStateChange(SRVCC_STATE_HANDOVER_STARTED);

        sServiceConnector.getCarrierService().getMmTelFeature().notifySrvccCall(profiles);
        assertTrue(
                "Timed out waiting for SRVCC call info",
                waitForMockImsStateLatchCountdown(LATCH_WAIT_FOR_SRVCC_CALL_INFO));

        List<MockSrvccCall> srvccCalls = sMockModemManager.getSrvccCalls(sTestSlot);
        assertNotNull(srvccCalls);
        assertEquals(effectiveProfiles.size(), srvccCalls.size());

        // HANDOVER_CANCELED
        verifySrvccStateChange(SRVCC_STATE_HANDOVER_CANCELED);
    }

    private static void enableCarrierUseSimCallManager() throws Exception {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString(
                CarrierConfigManager.KEY_DEFAULT_SIM_CALL_MANAGER_STRING,
                "test_sim_call_manager"
        );
        bundle.putBoolean(CarrierConfigManager.KEY_SUPPORT_CONFERENCE_CALL_BOOL, true);
        bundle.putBoolean(CarrierConfigManager.KEY_SUPPORT_IMS_CONFERENCE_CALL_BOOL, true);
        overrideCarrierConfig(bundle);
    }

    private Call placeOutgoingCall() throws Exception {
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        TelecomManager telecomManager =
                (TelecomManager)
                        InstrumentationRegistry.getInstrumentation()
                                .getContext()
                                .getSystemService(Context.TELECOM_SERVICE);

        final Uri imsUri = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras = new Bundle();

        // Place outgoing call
        telecomManager.placeCall(imsUri, extras);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        Call call = getCall(mCurrentCallId);

        return call;
    }

    private boolean waitForMockImsStateLatchCountdown(int latchIndex) {
        return waitForMockImsStateLatchCountdown(latchIndex, WAIT_UPDATE_TIMEOUT_MS);
    }

    private boolean waitForMockImsStateLatchCountdown(int latchIndex, int waitMs) {
        return sMockModemManager.waitForImsLatchCountdown(latchIndex, waitMs);
    }

    private class TestTelephonyCallback extends TelephonyCallback
            implements TelephonyCallback.MediaQualityStatusChangedListener {
        LinkedBlockingQueue<MediaQualityStatus> mTestMediaQualityStatusQueue;
        TestTelephonyCallback(LinkedBlockingQueue<MediaQualityStatus> queue) {
            mTestMediaQualityStatusQueue = queue;
        }
        @Override
        public void onMediaQualityStatusChanged(@NonNull MediaQualityStatus status) {
            mTestMediaQualityStatusQueue.offer(status);
        }
    }

    private class TestTelephonyCallbackForCallStateChange extends TelephonyCallback implements
            TelephonyCallback.CallAttributesListener,
            TelephonyCallback.PreciseCallStateListener,
            TelephonyCallback.OutgoingEmergencyCallListener,
            TelephonyCallback.EmergencyNumberListListener {
        LinkedBlockingQueue<List<CallState>> mTestCallStateListeQueue;
        LinkedBlockingQueue<PreciseCallState> mPreciseCallStateQueue = new LinkedBlockingQueue<>();
        private EmergencyNumber mLastOutgoingEmergencyNumber;
        private String mTestEmergencyNumber;
        private Semaphore mOutgoingEmergencyCallSemaphore = new Semaphore(0);
        private Semaphore mActiveCallStateSemaphore = new Semaphore(0);
        private Semaphore mTestEmergencyNumberSemaphore = new Semaphore(0);
        TestTelephonyCallbackForCallStateChange(LinkedBlockingQueue<List<CallState>> queue) {
            mTestCallStateListeQueue = queue;
        }
        @Override
        public void onCallStatesChanged(@NonNull List<CallState> states) {
            mTestCallStateListeQueue.offer(states);
        }

        @Override
        public void onPreciseCallStateChanged(@NonNull PreciseCallState callState) {
            Log.i(LOG_TAG, "onPreciseCallStateChanged: state=" + callState);
            mPreciseCallStateQueue.offer(callState);
            if (callState.getForegroundCallState() == PreciseCallState.PRECISE_CALL_STATE_ACTIVE) {
                mActiveCallStateSemaphore.release();
            }
        }

        public LinkedBlockingQueue<PreciseCallState> getPreciseCallStateQueue() {
            return mPreciseCallStateQueue;
        }

        @Override
        public void onOutgoingEmergencyCall(EmergencyNumber emergencyNumber, int subscriptionId) {
            Log.i(LOG_TAG, "onOutgoingEmergencyCall: emergencyNumber=" + emergencyNumber);
            mLastOutgoingEmergencyNumber = emergencyNumber;
            mOutgoingEmergencyCallSemaphore.release();
        }

        @Override
        public void onEmergencyNumberListChanged(@NonNull Map<Integer,
                        List<EmergencyNumber>> emergencyNumberList) {
            if (!TextUtils.isEmpty(mTestEmergencyNumber)) {
                for (List<EmergencyNumber> emergencyNumbers : emergencyNumberList.values()) {
                    Log.i(LOG_TAG, "onEmergencyNumberListChanged: emergencyNumbers="
                            + emergencyNumbers.stream().map(Object::toString).collect(
                                    Collectors.joining(", ")));
                    for (EmergencyNumber emergencyNumber : emergencyNumbers) {
                        if (TextUtils.equals(mTestEmergencyNumber, emergencyNumber.getNumber())) {
                            mTestEmergencyNumberSemaphore.release();
                            break;
                        }
                    }
                }
            }
        }

        public boolean waitForCallActive() {
            try {
                if (!mActiveCallStateSemaphore.tryAcquire(
                        WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                    Log.e(LOG_TAG, "Timed out to receive active call state");
                    return false;
                }
            } catch (InterruptedException ex) {
                Log.e(LOG_TAG, "waitForCallActive: ex=" + ex);
                return false;
            }
            return true;
        }

        public boolean waitForOutgoingEmergencyCall(String expectedNumber) {
            try {
                if (!mOutgoingEmergencyCallSemaphore.tryAcquire(
                        WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                    Log.e(LOG_TAG, "Timed out to receive OutgoingEmergencyCall");
                    return false;
                }
            } catch (InterruptedException ex) {
                Log.e(LOG_TAG, "waitForOutgoingEmergencyCall: ex=" + ex);
                return false;
            }

            // At this point we can only be sure that we got AN update, but not necessarily the one
            // we are looking for; wait until we see the state we want before verifying further.
            waitUntilConditionIsTrueOrTimeout(
                    new Condition() {
                        @Override
                        public Object expected() {
                            return true;
                        }

                        @Override
                        public Object actual() {
                            return mLastOutgoingEmergencyNumber != null
                                    && mLastOutgoingEmergencyNumber.getNumber().equals(
                                            expectedNumber);
                        }
                    },
                    WAIT_FOR_STATE_CHANGE_TIMEOUT_MS,
                    "Expected emergency number: " + expectedNumber);
            return TextUtils.equals(expectedNumber, mLastOutgoingEmergencyNumber.getNumber());
        }

        public void setTestEmergencyNumber(String testEmergencyNumber) {
            mTestEmergencyNumber = testEmergencyNumber;
        }

        public boolean waitForTestEmergencyNumberConfigured() {
            try {
                if (!mTestEmergencyNumberSemaphore.tryAcquire(
                        WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                    Log.e(LOG_TAG, "Timed out to receive expected test emergency number "
                            + "configured");
                    return false;
                }
            } catch (InterruptedException ex) {
                Log.e(LOG_TAG, "waitForTestEmergencyNumberConfigured: ex=" + ex);
                return false;
            }
            return true;
        }
    }

    private void setConferenceCallSupportOverride(boolean isSupported) throws Exception {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_SUPPORT_CONFERENCE_CALL_BOOL, isSupported);
        bundle.putBoolean(CarrierConfigManager.KEY_SUPPORT_IMS_CONFERENCE_CALL_BOOL, isSupported);
        overrideCarrierConfig(bundle);
    }

    void addConferenceCall(Call call1, Call call2) {
        // set the test host number as this device's temporary conference host number.
        sServiceConnector
                .getCarrierService()
                .getImsService()
                .getRegistrationForSubscription(sTestSlot, sTestSub)
                .onSubscriberAssociatedUriChanged(
                        new Uri[] {
                            Uri.fromParts(
                                    PhoneAccount.SCHEME_TEL,
                                    TestImsCallSessionImpl.TEST_CONF_HOST_ADDRESS,
                                    null)
                        });

        // Verify that the calls have each other on their conferenceable list before proceeding
        List<Call> callConfList = new ArrayList<>();
        callConfList.add(call2);
        assertCallConferenceableList(call1, callConfList);

        callConfList.clear();
        callConfList.add(call1);
        assertCallConferenceableList(call2, callConfList);

        call2.conference(call1);
    }

    void assertCallConferenceableList(final Call call, final List<Call> conferenceableList) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return conferenceableList;
                    }

                    @Override
                    public Object actual() {
                        return call.getConferenceableCalls();
                    }
                }, WAIT_FOR_CONDITION,
                        "Call: " + call + " does not have the correct conferenceable call list."
        );
    }

    private void assertParticipantDisconnected(Call call) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return ((call.getState() == Call.STATE_DISCONNECTED)) ? true : false;
                    }
                }, WAIT_FOR_CONDITION, "Call Disconnected");
    }

    private void assertParticipantAddedToConference(int count) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return count;
                    }

                    @Override
                    public Object actual() {
                        if (count == 0 && mConferenceCall != null
                                && mParticipantCount != 0
                                && mConferenceCall.getState() == Call.STATE_DISCONNECTED) {
                            Log.i(LOG_TAG, "assertParticipantAddedToConference: conference call "
                                    + "disconnected, resetting mParticipantCount to 0");
                            mParticipantCount = 0;
                        }
                        return mParticipantCount;
                    }
                },
                WAIT_FOR_CONDITION,
                "Call Added");
    }

    private void addOutgoingCalls() throws Exception {
        addOutgoingCalls(null, null);
    }

    private void addOutgoingCalls(Uri uri1, Uri uri2) throws Exception {
        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);

        // Place first outgoing call
        final Uri imsUri1 = (uri1 != null) ? uri1
                : Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras1 = new Bundle();

        telecomManager.placeCall(imsUri1, extras1);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        mCall1 = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));
        waitForCallSessionToNotBe(null);
        mCallSession1 = sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        isCallActive(mCall1, mCallSession1);
        assertTrue("Call is not in Active State", (mCall1.getDetails().getState()
                == Call.STATE_ACTIVE));

        // Place second outgoing call
        final Uri imsUri2 = (uri2 != null) ? uri2
                : Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter), null);
        Bundle extras2 = new Bundle();

        telecomManager.placeCall(imsUri2, extras2);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));

        mCall2 = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));
        assertTrue(
                "Call holding latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_HOLDING, WAIT_FOR_CALL_STATE));
        assertTrue("Call is not in Hold State", (mCall1.getDetails().getState()
                == Call.STATE_HOLDING));

        // Wait till the object of TestImsCallSessionImpl for second call created.
        waitForCallSessionToNotBe(mCallSession1);
        mCallSession2 = sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        isCallActive(mCall2, mCallSession2);
        assertTrue("Call is not in Active State", (mCall2.getDetails().getState()
                == Call.STATE_ACTIVE));
    }

    private void addThirdOutgoingCall() {
        // add a third outgoing call when a conference call already exists.
        TelecomManager telecomManager = (TelecomManager) InstrumentationRegistry
                .getInstrumentation().getContext().getSystemService(Context.TELECOM_SERVICE);
        final Uri imsUri3 = Uri.fromParts(PhoneAccount.SCHEME_TEL, String.valueOf(++sCounter),
                null);
        Bundle extras3 = new Bundle();

        telecomManager.placeCall(imsUri3, extras3);
        assertTrue(
                "Call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));
        waitNextCallAdded(String.valueOf(sCounter));

        mCall3 = getCall(mCurrentCallId);
        assertTrue(
                "Call dialing latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_DIALING, WAIT_FOR_CALL_STATE));
        assertTrue(
                "Call holding latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_CALL_HOLDING, WAIT_FOR_CALL_STATE));
        assertTrue("Call is not in Hold State", (mConferenceCall.getDetails().getState()
                == Call.STATE_HOLDING));

        waitForCallSessionToNotBe(mCallSession2);
        mCallSession3 =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();

        isCallActive(mCall3, mCallSession3);
        assertTrue("Call is not in Active State", (mCall3.getDetails().getState()
                == Call.STATE_ACTIVE));
    }

    /**
     * Asserts that a call's properties are as expected.
     *
     * @param call The call.
     * @param properties The expected properties.
     */
    public void waitForCallProperties(final Call call, final int properties) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return call.getDetails().hasProperty(properties);
                    }
                },
                WAIT_FOR_CONDITION,
                "Call should have properties " + properties
        );
    }

    /**
     * Asserts that a call's state is as expected.
     *
     * @param call The call.
     * @param state The expected state.
     */
    public void waitForCallState(final Call call, final int state) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return state;
                    }

                    @Override
                    public Object actual() {
                        return call.getDetails().getState();
                    }
                },
                WAIT_FOR_CONDITION,
                "Call should be in state " + state + "; but was in state "
                        + call.getDetails().getState()
        );
    }

    /**
     * Asserts that a call's capabilities are present within the timeout.
     *
     * @param call The call.
     * @param capabilities The expected capabilities.
     */
    public void waitForCallCapabilities(final Call call, final int capabilities) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return (call.getDetails().getCallCapabilities() & capabilities) == capabilities;
                    }
                },
                WAIT_FOR_CONDITION,
                "Call should have capabilities " + capabilities
        );
    }

    /**
     * Asserts that a call's capabilities are removed within the timeout.
     *
     * @param call The call.
     * @param capabilities The capabilities expected to be removed.
     */
    public void waitForCallCapabilitiesToBeRemoved(final Call call, final int capabilities) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return (call.getDetails().getCallCapabilities() & capabilities) == 0;
                    }
                },
                WAIT_FOR_CONDITION,
                "Call should NOT have capabilities " + capabilities
        );
    }

    /**
     * Asserts that a call's RTT active state is as expected within the timeout.
     *
     * @param call The call.
     * @param expectActive The expected RTT active state.
     */
    public void waitForRttActive(final Call call, final boolean expectActive) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return expectActive;
                    }

                    @Override
                    public Object actual() {
                        return call.isRttActive();
                    }
                },
                WAIT_FOR_CONDITION,
                "Call RTT active state should be " + expectActive
        );
    }

    private void waitForCallSessionToNotBe(TestImsCallSessionImpl previousCallSession) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        TestMmTelFeature mmtelfeatue = sServiceConnector.getCarrierService()
                                .getMmTelFeature();
                        return (mmtelfeatue != null && mmtelfeatue.getImsCallsession()
                                != previousCallSession) ? true : false;
                    }
                }, WAIT_FOR_CONDITION, "CallSession Created");
    }

    private void waitNextCallAdded(String expectedUri) {
        callingTestLatchCountdown(LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE);
        final String[] actualUri = {getCall(mCurrentCallId).getDetails().getHandle().toString()};
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        if (!actualUri[0].contains(expectedUri)) {
                            assertTrue(
                                    "Call added latch countdown failed",
                                    callingTestLatchCountdown(
                                            LATCH_IS_ON_CALL_ADDED, WAIT_FOR_CALL_STATE));
                            actualUri[0] =
                                    getCall(mCurrentCallId).getDetails().getHandle().toString();
                            return false;
                        }
                        return true;
                    }
                },
                WAIT_FOR_CONDITION,
                "Next Call added");
    }

    private void waitCallRenegotiating(TestImsCallSessionImpl callSession) {
        waitUntilConditionIsTrueOrTimeout(
                new Condition() {
                    @Override
                    public Object expected() {
                        return true;
                    }

                    @Override
                    public Object actual() {
                        return callSession.isRenegotiating() ? true : false;
                    }
                }, WAIT_FOR_CONDITION, callSession.getState() + ", waitCallRenegotiating");
    }

    private void makeConferenceCall() throws Exception {
        makeConferenceCall(null, null);
    }

    private void makeConferenceCall(Uri uri1, Uri uri2) throws Exception {
        // Initialize the MERGE_START latch with a count of 2 (one for each call of the conference):
        overrideLatchCount(LATCH_IS_ON_MERGE_START, 2);

        addOutgoingCalls(uri1, uri2);
        addConferenceCall(mCall1, mCall2);

        // Wait for merge start first and second call
        assertTrue(
                "Merge start latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_MERGE_START, WAIT_FOR_CALL_STATE));
        // Wait for merge complete background call:
        assertTrue(
                "Merge complete latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_MERGE_COMPLETE, WAIT_FOR_CALL_STATE));
        // Wait for remove first call
        callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE);
        // Wait for merge complete foreground call:
        assertTrue(
                "Merge complete latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_MERGE_COMPLETE, WAIT_FOR_CALL_STATE));
        // Wait for conference call added
        assertTrue("Conference call added latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CONFERENCE_CALL_ADDED, WAIT_FOR_CALL_STATE));
        // Wait for remove second call
        callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE);
        // Wait to add participants in conference
        assertTrue("Conference call is not added", mServiceCallBack.getService()
                .getConferenceCallCount() > 0);

        mConferenceCall = mServiceCallBack.getService().getLastConferenceCall();
        assertNotNull("Unable to add conference call, its null", mConferenceCall);

        ConferenceHelper confHelper = sServiceConnector.getCarrierService().getMmTelFeature()
                .getConferenceHelper();

        mConfCallSession = confHelper.getConferenceSession();
        isCallActive(mConferenceCall, mConfCallSession);
        assertTrue("Conference call is not Active", mConfCallSession.isInCall());

        //Verify mCall1 and mCall2 disconnected after conference Merge success
        assertParticipantDisconnected(mCall1);
        assertParticipantDisconnected(mCall2);

        // Verify conference participant connections are connected as well as host.
        assertTrue(
                "Children changed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CHILDREN_CHANGED, WAIT_FOR_CALL_STATE));
        assertParticipantAddedToConference(2);

        // Since the conference call has been made, remove session1&2 from the confHelper session.
        confHelper.removeSession(mCallSession1);
        confHelper.removeSession(mCallSession2);
    }

    private void resetCallSessionObjects() {
        mCall1 = mCall2 = mCall3 = mConferenceCall = null;
        mCallSession1 = mCallSession2 = mCallSession3 = mConfCallSession = null;
        if (sServiceConnector == null
                || sServiceConnector.getCarrierService() == null
                || sServiceConnector.getCarrierService().getMmTelFeature() == null) {
            return;
        }
        ConferenceHelper confHelper = sServiceConnector.getCarrierService().getMmTelFeature()
                .getConferenceHelper();
        if (confHelper != null) {
            confHelper.clearSessions();
        }
    }


    private void verifyAutoUnholdFeature(boolean enableAutoUnhold) throws Exception {
        bindImsService();
        PersistableBundle bundle = new PersistableBundle();
        bundle.putBoolean(CarrierConfigManager.KEY_ALLOW_HOLD_IN_IMS_CALL_BOOL, true);
        // Disable the corresponding carrier config key to verify that auto-unhold doesn't happen.
        bundle.putBoolean(
                CarrierConfigManager.KEY_AUTO_UNHOLD_ON_REMOTE_DISCONNECT_BOOL, enableAutoUnhold);
        overrideCarrierConfig(bundle);

        // Place outgoing call.
        Call firstCall = placeOutgoingCall();
        waitForCallSessionToNotBe(null);
        TestImsCallSessionImpl firstCallSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        isCallActive(firstCall, firstCallSession);

        // Place second call
        Call secondCall = placeOutgoingCall();
        waitForCallSessionToNotBe(firstCallSession);
        TestImsCallSessionImpl secondCallSession =
                sServiceConnector.getCarrierService().getMmTelFeature().getImsCallsession();
        // Ensure that the first call is held and the new call is active.
        isCallHolding(firstCall, firstCallSession);
        isCallActive(secondCall, secondCallSession);

        // Remotely disconnect the active call.
        secondCallSession.simulateCallDisconnection(ImsReasonInfo.CODE_USER_TERMINATED_BY_REMOTE);
        isCallDisconnected(secondCall, secondCallSession);

        // Verify either the bg call was unheld or not depending on the state of the carrier config
        // (KEY_AUTO_UNHOLD_ON_REMOTE_DISCONNECT_BOOL) value.
        if (enableAutoUnhold) {
            isCallActive(firstCall, firstCallSession);
        } else {
            assertTrue("Call should be in holding state",
                    firstCallSession.isSessionOnHold()
                            && firstCall.getDetails().getState() == Call.STATE_HOLDING);
        }
    }

    @Test
    public void testConferenceHostAsParticipant() throws Exception {
        if (!ImsUtils.shouldTestImsCall()) {
            return;
        }
        setConferenceCallSupportOverride(true);

        bindImsService();
        mServiceCallBack = new ServiceCallBack();
        InCallServiceStateValidator.setCallbacks(mServiceCallBack);

        makeConferenceCall(null, null);

        List<Call> children = mConferenceCall.getChildren();
        Call hostParticipantCall = null;
        for (Call child : children) {
            Uri handle = child.getDetails().getHandle();
            if (handle != null) {
                String handleNumber = handle.getSchemeSpecificPart();
                if (handleNumber.contains(TestImsCallSessionImpl.TEST_CONF_HOST_ADDRESS)) {
                    hostParticipantCall = child;
                    break;
                }
            }
        }

        if (hostParticipantCall != null) {
            Bundle callExtras = hostParticipantCall.getDetails().getExtras();
            assertNotNull(callExtras);
            assertTrue("TelecomManager.EXTRA_DO_NOT_LOG_CALL should be present",
                    callExtras.getBoolean(TelecomManager.EXTRA_DO_NOT_LOG_CALL));
        }

        mConferenceCall.disconnect();
        isCallDisconnected(mConferenceCall, mConfCallSession);
        assertTrue(
                "Call removed latch countdown failed",
                callingTestLatchCountdown(LATCH_IS_ON_CALL_REMOVED, WAIT_FOR_CALL_STATE));
        waitForUnboundService();
    }
}
