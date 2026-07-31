/*
 * Copyright (C) 2016 The Android Open Source Project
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
 * limitations under the License
 */

package android.telecom.cts;

import static android.media.AudioManager.MODE_IN_CALL;
import static android.media.AudioManager.MODE_NORMAL;
import static android.telecom.cts.TestUtils.WAIT_FOR_STATE_CHANGE_TIMEOUT_MS;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import android.app.AppOpsManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import com.android.compatibility.common.util.AppOpsUtils;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import android.telecom.Call;
import androidx.annotation.RequiresApi;
import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.DisconnectCause;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telecom.flags.Flags;

/**
 * Tests which verify functionality related to {@link android.telecom.Connection}s and
 * {@link android.telecom.Call}s with the
 * {@link android.telecom.Connection#PROPERTY_IS_EXTERNAL_CALL} and
 * {@link android.telecom.Call.Details#PROPERTY_IS_EXTERNAL_CALL} properties, respectively, set.
 */
public class ExternalCallTest extends BaseTelecomTestWithMockServices {
    public static final int CONNECTION_PROPERTIES = Connection.PROPERTY_IS_EXTERNAL_CALL;
    public static final int CONNECTION_CAPABILITIES = Connection.CAPABILITY_CAN_PULL_CALL;
    private static final int TIME_BETWEEN_FOCUS_ATTEMPTS_MILLIS = 500;
    private static final int MAX_FOCUS_ATTEMPTS = 10;

    private MockConnection mExternalConnection;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        if (!mShouldTestTelecom) return;
        TestUtils.executeShellCommand(getInstrumentation(), "telecom cleanup-stuck-calls");
        TestUtils.waitOnAllHandlers(getInstrumentation());
        setupConnectionService(
                new MockConnectionService() {
                    @Override
                    public Connection onCreateOutgoingConnection(
                            PhoneAccountHandle connectionManagerPhoneAccount,
                            ConnectionRequest request) {
                        Connection connection = super.onCreateOutgoingConnection(
                                connectionManagerPhoneAccount,
                                request);
                        if (!request.getAddress().equals(TEST_EMERGENCY_URI)) {
                            // Only get a reference to the non-emergency connection in relation to
                            // pulling.
                            mExternalConnection = (MockConnection) connection;
                            // Modify the connection object created with local values.
                            connection.setConnectionCapabilities(CONNECTION_CAPABILITIES);
                            connection.setConnectionProperties(CONNECTION_PROPERTIES);
                        }

                        lock.release();
                        return connection;
                    }
                }, FLAG_REGISTER | FLAG_ENABLE);
        runWithShellPermissionIdentity(() -> {
            // Make sure there is a sim account registered.
            mTelecomManager.registerPhoneAccount(TestUtils.TEST_SIM_PHONE_ACCOUNT);
        });
        TestUtils.enablePhoneAccount(getInstrumentation(), TestUtils.TEST_SIM_PHONE_ACCOUNT_HANDLE);
    }

    @Override
    protected void tearDown() throws Exception {
        if (mShouldTestTelecom) {
            runWithShellPermissionIdentity(
                    () -> {
                        // Make sure it is unregistered as well.
                        mTelecomManager.unregisterPhoneAccount(
                                TestUtils.TEST_SIM_PHONE_ACCOUNT.getAccountHandle());
                    });
        }
        super.tearDown();
    }

    /**
     * Tests that a request to pull an external call via {@link Call#pullExternalCall()} is
     * communicated to the {@link Connection} via {@link Connection#onPullExternalCall()}.
     */
    public void testPullExternalCall() {
        if (!mShouldTestTelecom) {
            return;
        }
        Call call = placeExternalCall();

        final TestUtils.InvokeCounter counter = mExternalConnection.getInvokeCounter(
                MockConnection.ON_PULL_EXTERNAL_CALL);
        call.pullExternalCall();
        counter.waitForCount(1, WAIT_FOR_STATE_CHANGE_TIMEOUT_MS);
    }

    /**
     * Tests that a request to pull an external call via {@link Call#pullExternalCall()} is
     * not completed when {@link Call.Details#CAPABILITY_CAN_PULL_CALL} is not on the call.
     */
    public void testNonPullableExternalCall() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }
        Call call = placeExternalCall();

        // Remove the pullable attribute of the connection.
        mExternalConnection.setConnectionCapabilities(0);
        assertCallCapabilities(call, 0);
        TestUtils.waitOnAllHandlers(getInstrumentation());

        final TestUtils.InvokeCounter counter = mExternalConnection.getInvokeCounter(
                MockConnection.ON_PULL_EXTERNAL_CALL);
        // Try to pull -- we expect Telecom to absorb the request since the call is not pullable.
        call.pullExternalCall();
        counter.tryWaitForCount(1, 5000L/*ms*/);
        assertEquals(0, counter.getInvokeCount());
    }

    /**
     * Tests that when there is an external call and an emergency call is placed, the
     * CAPABILITY_CAN_PLACE_CALL capability is removed.
     */
    public void testPullCallCapabilityRemovedInEmergencyCall() throws Exception {
        if (!mShouldTestTelecom || !TestUtils.hasTelephonyFeature(mContext)) {
            return;
        }
        setupForEmergencyCalling(TEST_EMERGENCY_NUMBER);
        Call call = placeExternalCall();

        placeAndVerifyEmergencyCall(true /*supportsHold*/);
        Call eCall = getInCallService().getLastCall();
        assertCallState(eCall, Call.STATE_DIALING);
        assertIsInCall(true);
        assertIsInManagedCall(true);
        TestUtils.waitOnAllHandlers(getInstrumentation());

        // Ensure that an emergency call removes the ability to pull the call.
        assertDoesNotHaveCallCapabilities(call, Call.Details.CAPABILITY_CAN_PULL_CALL);
    }

    /**
     * Tests that when an InCallService tries to pull an external call anyway while we are in an
     * ongoing emergency call, the request is not completed.
     */
    public void testTryToPullCallWhileInEmergencyCall() throws Exception {
        if (!mShouldTestTelecom || !TestUtils.hasTelephonyFeature(mContext)) {
            return;
        }
        setupForEmergencyCalling(TEST_EMERGENCY_NUMBER);
        Call call = placeExternalCall();

        placeAndVerifyEmergencyCall(true /*supportsHold*/);
        Call eCall = getInCallService().getLastCall();
        assertCallState(eCall, Call.STATE_DIALING);
        assertIsInCall(true);
        assertIsInManagedCall(true);
        TestUtils.waitOnAllHandlers(getInstrumentation());

        final TestUtils.InvokeCounter counter = mExternalConnection.getInvokeCounter(
                MockConnection.ON_PULL_EXTERNAL_CALL);
        // Try to pull -- we expect Telecom to absorb the request since we are on an emergency
        // call.
        call.pullExternalCall();
        counter.tryWaitForCount(1, 5000L /*ms*/);
        assertEquals(0, counter.getInvokeCount());
    }

    /**
     * test to check external call and pull external call with call and connection states check
     */
    public void testExternalCallAndPullCall() throws Exception {
        if (!mShouldTestTelecom || !TestUtils.hasTelephonyFeature(mContext)) {
            return;
        }

        Call call = placeExternalCall();

        // Set the connection active.
        mExternalConnection.setActive();

        // Check with Telecom if we're in a call. Should not be in call.
        assertIsInCall(false);
        assertIsInManagedCall(false);

        // Ensure AudioManager has Normal audio mode: not ringing and no call established.
        AudioManager audioManager = mContext.getSystemService(AudioManager.class);
        assertAudioMode(audioManager, MODE_NORMAL);

        // Call and Connection state should be active
        assertCallState(call, Call.STATE_ACTIVE);
        assertConnectionState(mExternalConnection, Connection.STATE_ACTIVE);

        // Call properties should have PROPERTY_IS_EXTERNAL_CALL
        assertTrue(call.getDetails().hasProperty(Call.Details.PROPERTY_IS_EXTERNAL_CALL));

        // pull the external call
        final TestUtils.InvokeCounter counter = mExternalConnection.getInvokeCounter(
                MockConnection.ON_PULL_EXTERNAL_CALL);
        call.pullExternalCall();
        counter.waitForCount(1, WAIT_FOR_STATE_CHANGE_TIMEOUT_MS);

        mExternalConnection.setConnectionProperties(0);
        // Set the connection active.
        //mExternalConnection.setActive();

        // Call and Connection state should be active
        assertCallState(call, Call.STATE_ACTIVE);
        assertConnectionState(mExternalConnection, Connection.STATE_ACTIVE);

        // audio mode should be In call audio mode. A telephony call is established.
        assertAudioMode(audioManager, MODE_IN_CALL);

        // Call properties should have PROPERTY_IS_EXTERNAL_CALL
        assertFalse(call.getDetails().hasProperty(Call.Details.PROPERTY_IS_EXTERNAL_CALL));

        // Check with Telecom if we're in a call. should be in call.
        assertIsInCall(true);
        assertIsInManagedCall(true);

        call.disconnect();

        assertIsInCall(false);
        assertIsInManagedCall(false);
    }

    /**
     * Tests that Connection/Call.Details PROPERTY_IS_TETHERED_CALL are successfully set and visible
     * to the InCallService.
     */
    @RequiresApi(Build.VERSION_CODES.N_MR1)
    public void testExternalTetheredCallProperties() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }

        if (Flags.supportTetheredCallProperty()) {
            Call call = placeExternalCall();

            mExternalConnection.setConnectionProperties(
                    Connection.PROPERTY_IS_EXTERNAL_CALL | Connection.PROPERTY_IS_TETHERED_CALL);

            // Check Call details properties updates
            assertCallProperties(
                    call,
                    Call.Details.PROPERTY_IS_EXTERNAL_CALL
                            | Call.Details.PROPERTY_IS_TETHERED_CALL);
            assertTrue(call.getDetails().hasProperty(Call.Details.PROPERTY_IS_TETHERED_CALL));

            // Verify that the local audio mode remains MODE_NORMAL (no local audio path is opened)
            AudioManager audioManager = mContext.getSystemService(AudioManager.class);
            assertAudioMode(audioManager, MODE_NORMAL);

            mExternalConnection.setConnectionProperties(Connection.PROPERTY_IS_EXTERNAL_CALL);
            TestUtils.waitOnAllHandlers(getInstrumentation());

            assertFalse(call.getDetails().hasProperty(Call.Details.PROPERTY_IS_TETHERED_CALL));
        }
    }

    /**
     * b/535134435 - Disable until audio focus is fixed when callrouterf is enabled.
     * Tests that an external tethered call successfully acquires audio focus (pausing active media)
     * and releases focus back to the media player on disconnection.
     */
    @RequiresApi(Build.VERSION_CODES.O)
    public void suppress_testExternalTetheredCallRequestsAndReleasesFocus() throws Exception {
        if (!mShouldTestTelecom) {
            return;
        }

        if (Flags.supportTetheredCallProperty()) {
            // Under Android 17 background audio hardening rules, packages running in the
            // background are blocked from requesting media audio focus, returning failed.
            // Since this instrumentation test runs headlessly in the background, we must
            // explicitly allow the take_audio_focus and control_audio AppOps for our process.
            AppOpsUtils.setOpMode(mContext.getPackageName(), "android:take_audio_focus",
                    AppOpsManager.MODE_ALLOWED);
            AppOpsUtils.setOpMode(mContext.getPackageName(), "android:control_audio",
                    AppOpsManager.MODE_ALLOWED);

            // Establish simulated media focus before placing call
            AudioManager audioManager = mContext.getSystemService(AudioManager.class);
            LinkedBlockingQueue<Integer> focusQueue = new LinkedBlockingQueue<>();
            AudioFocusRequest musicFocusRequest =
                    new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(
                                    new AudioAttributes.Builder()
                                            .setUsage(AudioAttributes.USAGE_MEDIA)
                                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                            .build())
                            .setOnAudioFocusChangeListener(
                                    focusChange -> focusQueue.offer(focusChange))
                            .build();

            int focusResult = requestAudioFocusWithRetry(audioManager, musicFocusRequest);
            assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, focusResult);

            try {
                placeExternalCall();

                // Guard against Telecom properties change race by triggering state transitions
                mExternalConnection.setConnectionProperties(
                        mExternalConnection.getConnectionProperties()
                                & ~Connection.PROPERTY_IS_EXTERNAL_CALL);
                TestUtils.waitOnAllHandlers(getInstrumentation());

                mExternalConnection.setConnectionProperties(
                        mExternalConnection.getConnectionProperties()
                        | Connection.PROPERTY_IS_EXTERNAL_CALL
                        | Connection.PROPERTY_IS_TETHERED_CALL);
                TestUtils.waitOnAllHandlers(getInstrumentation());

                // Verify focus lost (transient loss expected because of the active call)
                Integer newFocus =
                        focusQueue.poll(WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                assertNotNull(
                        "Audio focus loss event was not received when call was active", newFocus);
                assertTrue(
                        "Expected focus loss but was " + newFocus,
                        newFocus == AudioManager.AUDIOFOCUS_LOSS
                                || newFocus == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);

                // Disconnect the call
                mExternalConnection.setConnectionProperties(0);
                mExternalConnection.setDisconnected(new DisconnectCause(DisconnectCause.LOCAL));
                mExternalConnection.destroy();
                TestUtils.waitOnAllHandlers(getInstrumentation());

                // Verify focus is regained (GAIN focus reported to listener)
                Integer regainedFocus =
                        focusQueue.poll(WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                assertNotNull(
                        "Audio focus gain event was not received when call disconnected",
                        regainedFocus);
                assertEquals(AudioManager.AUDIOFOCUS_GAIN, regainedFocus.intValue());

            } finally {
                // Revert AppOps configurations to default
                AppOpsUtils.setOpMode(mContext.getPackageName(), "android:take_audio_focus",
                        AppOpsManager.MODE_DEFAULT);
                AppOpsUtils.setOpMode(mContext.getPackageName(), "android:control_audio",
                        AppOpsManager.MODE_DEFAULT);
                audioManager.abandonAudioFocusRequest(musicFocusRequest);
            }
        }
    }

    private Call placeExternalCall() {
        Uri testNumber = createRandomTestNumber();
        Bundle extras = new Bundle();
        extras.putParcelable(TestUtils.EXTRA_PHONE_NUMBER, testNumber);
        // The external call needs to use a sim phone account handle in order for it to be held
        // during the ECC since non-sim phone accounts will by default not supporting holding for
        // ECC.
        extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE,
                TestUtils.TEST_SIM_PHONE_ACCOUNT_HANDLE);
        placeAndVerifyCall(extras);
        verifyConnectionForOutgoingCall(testNumber);

        Call call = getInCallService().getLastCall();

        assertCallState(call, Call.STATE_DIALING);
        assertCallProperties(call, Call.Details.PROPERTY_IS_EXTERNAL_CALL);
        assertCallCapabilities(call, Call.Details.CAPABILITY_CAN_PULL_CALL);
        return call;
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private int requestAudioFocusWithRetry(AudioManager audioManager, AudioFocusRequest request) {
        final int[] result = {AudioManager.AUDIOFOCUS_REQUEST_FAILED};
        runWithShellPermissionIdentity(() -> {
            for (int attempts = 0; attempts < MAX_FOCUS_ATTEMPTS; attempts++) {
                result[0] = audioManager.requestAudioFocus(request);
                if (result[0] != AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
                    break;
                }
                if (attempts < MAX_FOCUS_ATTEMPTS - 1) {
                    SystemClock.sleep(TIME_BETWEEN_FOCUS_ATTEMPTS_MILLIS);
                }
            }
        });
        return result[0];
    }
}
