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

package android.telecom.cts;

import static android.telecom.cts.TestUtils.TEST_PHONE_ACCOUNT_HANDLE;
import static android.telecom.cts.TestUtils.shouldTestTelecom;

import android.Manifest;
import android.app.UiAutomation;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.telecom.PhoneAccount;
import android.telecom.TelecomManager;

import com.android.compatibility.common.util.ApiTest;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** CTS test for OEM Call Screening Service enablement APIs and binding behavior. */
public class OemCallScreeningServiceTest extends BaseTelecomTestWithMockServices {

    private static final Uri TEST_NUMBER = Uri.fromParts("tel", "5551234", null);
    private static final PhoneAccount TEST_PHONE_ACCOUNT =
            PhoneAccount.builder(TEST_PHONE_ACCOUNT_HANDLE, "OEM Call Screening Account")
                    .setAddress(Uri.fromParts("tel", "5551234", null))
                    .setSubscriptionAddress(Uri.fromParts("tel", "5551234", null))
                    .setCapabilities(
                            PhoneAccount.CAPABILITY_CALL_PROVIDER
                                    | PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION)
                    .build();

    private Context mContext;
    private TelecomManager mTelecomManager;
    private UiAutomation mUiAutomation;
    private boolean mInitialOemCallScreeningEnabled = true;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        mContext = getInstrumentation().getContext();
        mTelecomManager = mContext.getSystemService(TelecomManager.class);
        mUiAutomation = getInstrumentation().getUiAutomation();
        if (shouldTestTelecom(mContext)
                && isFlagEnabled(() -> android.telecom.flags.Flags.oemCallScreeningHook())) {
            mUiAutomation.adoptShellPermissionIdentity(
                    Manifest.permission.READ_PRIVILEGED_PHONE_STATE);
            try {
                if (mTelecomManager != null
                        && mTelecomManager.isOemCallScreeningServiceAvailable()) {
                    mInitialOemCallScreeningEnabled =
                            mTelecomManager.isOemCallScreeningServiceEnabled();
                }
            } finally {
                mUiAutomation.dropShellPermissionIdentity();
            }

            setupConnectionService();
            MockCallScreeningService.enableService(mContext);
            TestUtils.executeShellCommand(
                    getInstrumentation(),
                    "cmd telecom set-test-oem-call-screening-app " + TestUtils.PACKAGE);
        }
    }

    @Override
    protected void tearDown() throws Exception {
        if (shouldTestTelecom(mContext)
                && isFlagEnabled(() -> android.telecom.flags.Flags.oemCallScreeningHook())) {
            mUiAutomation.adoptShellPermissionIdentity(
                    Manifest.permission.READ_PRIVILEGED_PHONE_STATE,
                    Manifest.permission.MODIFY_PHONE_STATE);
            try {
                if (mTelecomManager != null
                        && mTelecomManager.isOemCallScreeningServiceAvailable()) {
                    mTelecomManager.setOemCallScreeningServiceEnabled(
                            mInitialOemCallScreeningEnabled);
                }
            } catch (Exception e) {
                // Ignore cleanup errors
            } finally {
                mUiAutomation.dropShellPermissionIdentity();
            }

            TestUtils.executeShellCommand(
                    getInstrumentation(), "cmd telecom set-test-oem-call-screening-app default");
            MockCallScreeningService.setCallbacks(null);
            MockCallScreeningService.disableService(mContext);
        }
        super.tearDown();
    }

    private void setupConnectionService() throws Exception {
        this.connectionService = new MockConnectionService();
        CtsConnectionService.setUp(this.connectionService);
        mUiAutomation.adoptShellPermissionIdentity(Manifest.permission.REGISTER_SIM_SUBSCRIPTION);
        try {
            mTelecomManager.registerPhoneAccount(TEST_PHONE_ACCOUNT);
            TestUtils.enablePhoneAccount(getInstrumentation(), TEST_PHONE_ACCOUNT_HANDLE);
            assertPhoneAccountEnabled(TEST_PHONE_ACCOUNT_HANDLE);
        } catch (Exception e) {
            CtsConnectionService.tearDown();
            throw e;
        } finally {
            mUiAutomation.dropShellPermissionIdentity();
        }
    }

    /** Tests that the OEM call screening enablement APIs on TelecomManager function correctly. */
    @ApiTest(
            apis = {
                "android.telecom.TelecomManager#isOemCallScreeningServiceAvailable",
                "android.telecom.TelecomManager#isOemCallScreeningServiceEnabled",
                "android.telecom.TelecomManager#setOemCallScreeningServiceEnabled"
            })
    public void testOemCallScreeningEnablementApis() throws Exception {
        if (!shouldTestTelecom(mContext)
                || !isFlagEnabled(() -> android.telecom.flags.Flags.oemCallScreeningHook())) {
            return;
        }

        mUiAutomation.adoptShellPermissionIdentity(
                Manifest.permission.READ_PRIVILEGED_PHONE_STATE,
                Manifest.permission.MODIFY_PHONE_STATE);
        try {
            assertTrue(mTelecomManager.isOemCallScreeningServiceAvailable());

            // Ensure initial state is true
            mTelecomManager.setOemCallScreeningServiceEnabled(true);
            assertTrue(mTelecomManager.isOemCallScreeningServiceEnabled());

            // Toggle to false
            mTelecomManager.setOemCallScreeningServiceEnabled(false);
            assertFalse(mTelecomManager.isOemCallScreeningServiceEnabled());

            // Toggle back to true
            mTelecomManager.setOemCallScreeningServiceEnabled(true);
            assertTrue(mTelecomManager.isOemCallScreeningServiceEnabled());
        } finally {
            mUiAutomation.dropShellPermissionIdentity();
        }
    }

    /**
     * Tests that registering an OemCallScreeningEnabledCallback receives updates on state changes.
     */
    @ApiTest(
            apis = {
                "android.telecom.TelecomManager#registerOemCallScreeningEnabledCallback",
                "android.telecom.TelecomManager#unregisterOemCallScreeningEnabledCallback",
                "android.telecom.TelecomManager.OemCallScreeningEnabledCallback"
                        + "#onOemCallScreeningEnabledChanged"
            })
    public void testOemCallScreeningCallback() throws Exception {
        if (!shouldTestTelecom(mContext)
                || !isFlagEnabled(() -> android.telecom.flags.Flags.oemCallScreeningHook())) {
            return;
        }

        mUiAutomation.adoptShellPermissionIdentity(
                Manifest.permission.READ_PRIVILEGED_PHONE_STATE,
                Manifest.permission.MODIFY_PHONE_STATE);
        try {
            assertTrue(mTelecomManager.isOemCallScreeningServiceAvailable());

            final CountDownLatch latchFalse = new CountDownLatch(1);
            final CountDownLatch latchTrue = new CountDownLatch(1);
            final AtomicBoolean callbackReceivedFalse = new AtomicBoolean(false);
            final AtomicBoolean callbackReceivedTrue = new AtomicBoolean(false);

            TelecomManager.OemCallScreeningEnabledCallback callback =
                    new TelecomManager.OemCallScreeningEnabledCallback() {
                        @Override
                        public void onOemCallScreeningEnabledChanged(boolean enabled) {
                            if (!enabled) {
                                callbackReceivedFalse.set(true);
                                latchFalse.countDown();
                            } else {
                                callbackReceivedTrue.set(true);
                                latchTrue.countDown();
                            }
                        }
                    };

            // Set initial state true
            mTelecomManager.setOemCallScreeningServiceEnabled(true);

            // Register callback
            mTelecomManager.registerOemCallScreeningEnabledCallback(
                    mContext.getMainExecutor(), callback);

            // Toggle to false and verify callback received
            mTelecomManager.setOemCallScreeningServiceEnabled(false);
            assertTrue(
                    "Callback was not invoked when OEM call screening was disabled",
                    latchFalse.await(
                            TestUtils.WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(callbackReceivedFalse.get());

            // Toggle to true and verify callback received
            mTelecomManager.setOemCallScreeningServiceEnabled(true);
            assertTrue(
                    "Callback was not invoked when OEM call screening was enabled",
                    latchTrue.await(
                            TestUtils.WAIT_FOR_STATE_CHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            assertTrue(callbackReceivedTrue.get());

            // Unregister callback
            mTelecomManager.unregisterOemCallScreeningEnabledCallback(callback);

            // Reset latches and toggle again; verify callback is not invoked
            final CountDownLatch latchAfterUnregister = new CountDownLatch(1);
            TelecomManager.OemCallScreeningEnabledCallback callback2 =
                    new TelecomManager.OemCallScreeningEnabledCallback() {
                        @Override
                        public void onOemCallScreeningEnabledChanged(boolean enabled) {
                            latchAfterUnregister.countDown();
                        }
                    };
            mTelecomManager.registerOemCallScreeningEnabledCallback(
                    mContext.getMainExecutor(), callback2);
            mTelecomManager.unregisterOemCallScreeningEnabledCallback(callback2);

            mTelecomManager.setOemCallScreeningServiceEnabled(false);
            assertFalse(
                    "Unregistered callback should not be invoked",
                    latchAfterUnregister.await(500, TimeUnit.MILLISECONDS));
        } finally {
            mUiAutomation.dropShellPermissionIdentity();
        }
    }

    /** Tests that Telecom binds to the OEM CallScreeningService for incoming calls when enabled. */
    @ApiTest(
            apis = {
                "android.telecom.TelecomManager#isOemCallScreeningServiceEnabled",
                "android.telecom.TelecomManager#setOemCallScreeningServiceEnabled"
            })
    public void testOemCallScreeningService_bindsWhenEnabled() throws Exception {
        if (!shouldTestTelecom(mContext)
                || !isFlagEnabled(() -> android.telecom.flags.Flags.oemCallScreeningHook())) {
            return;
        }

        mUiAutomation.adoptShellPermissionIdentity(
                Manifest.permission.READ_PRIVILEGED_PHONE_STATE,
                Manifest.permission.MODIFY_PHONE_STATE);
        try {
            mTelecomManager.setOemCallScreeningServiceEnabled(true);
        } finally {
            mUiAutomation.dropShellPermissionIdentity();
        }

        MockCallScreeningService.CallScreeningServiceCallbacks callbacks = createCallbacks();
        MockCallScreeningService.setCallbacks(callbacks);

        addNewIncomingCall(TEST_NUMBER);

        assertTrue(
                "OEM CallScreeningService was not bound for incoming call",
                callbacks.lock.tryAcquire(
                        TestUtils.WAIT_FOR_CALL_ADDED_TIMEOUT_S, TimeUnit.SECONDS));
    }

    /**
     * Tests that Telecom does NOT bind to the OEM CallScreeningService when disabled by the user.
     */
    @ApiTest(
            apis = {
                "android.telecom.TelecomManager#isOemCallScreeningServiceEnabled",
                "android.telecom.TelecomManager#setOemCallScreeningServiceEnabled"
            })
    public void testOemCallScreeningService_doesNotBindWhenDisabled() throws Exception {
        if (!shouldTestTelecom(mContext)
                || !isFlagEnabled(() -> android.telecom.flags.Flags.oemCallScreeningHook())) {
            return;
        }

        mUiAutomation.adoptShellPermissionIdentity(
                Manifest.permission.READ_PRIVILEGED_PHONE_STATE,
                Manifest.permission.MODIFY_PHONE_STATE);
        try {
            mTelecomManager.setOemCallScreeningServiceEnabled(false);
        } finally {
            mUiAutomation.dropShellPermissionIdentity();
        }

        MockCallScreeningService.CallScreeningServiceCallbacks callbacks = createCallbacks();
        MockCallScreeningService.setCallbacks(callbacks);

        addNewIncomingCall(TEST_NUMBER);

        assertFalse(
                "OEM CallScreeningService should NOT bind when disabled",
                callbacks.lock.tryAcquire(
                        TestUtils.WAIT_FOR_CALL_ADDED_TIMEOUT_S, TimeUnit.SECONDS));
    }

    private MockCallScreeningService.CallScreeningServiceCallbacks createCallbacks() {
        return new MockCallScreeningService.CallScreeningServiceCallbacks() {
            @Override
            public void onScreenCall(Call.Details callDetails) {
                this.lock.release();
                if (getService() != null) {
                    getService()
                            .respondToCall(
                                    callDetails,
                                    new CallScreeningService.CallResponse.Builder().build());
                }
            }
        };
    }

    private void addNewIncomingCall(Uri incomingHandle) {
        Bundle extras = new Bundle();
        extras.putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, incomingHandle);
        mTelecomManager.addNewIncomingCall(TEST_PHONE_ACCOUNT_HANDLE, extras);
    }
}
