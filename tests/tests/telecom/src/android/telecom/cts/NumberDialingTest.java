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

import android.net.Uri;
import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.UiObjectNotFoundException;
import androidx.test.uiautomator.UiScrollable;
import androidx.test.uiautomator.UiSelector;
import androidx.test.uiautomator.Until;

import com.android.internal.telecom.flags.Flags;

/**
 * Tests that certain numbers make their way through to the connection service.
 */
public class NumberDialingTest extends BaseTelecomTestWithMockServices {

    private static final String TAG = "NumberDialingTest";

    /**
     * Amount of time to wait for an asynchronous method invocation to ConnectionService.
     */
    private static final int CS_WAIT_MILLIS = 2000;
    /**
     * Timeout for waiting for the confirmation dialog UI to appear.
     */
    private static final long UI_TIMEOUT_MS = 5000L;

    /**
     * Short timeout used to verify that no confirmation dialog is asynchronously posted.
     */
    private static final long SHORT_UI_TIMEOUT_MS = 1000L;

    /**
     * Resource ID for the "Forward calls" proceed button. In
     * CallForwardingConfirmationDialogActivity, this secondary action uses
     * AlertDialog.BUTTON_NEGATIVE (android.R.id.button2).
     */
    private static final String PROCEED_BUTTON_RES_ID = "android:id/button2";

    /**
     * Resource ID for the "Cancel" button. In
     * CallForwardingConfirmationDialogActivity, this primary safe action uses
     * AlertDialog.BUTTON_POSITIVE (android.R.id.button1).
     */
    private static final String CANCEL_BUTTON_RES_ID = "android:id/button1";

    private static final Uri CALL_FORWARDING_REGISTER_USSD_URI =
            Uri.fromParts(PhoneAccount.SCHEME_TEL, "**21*1234567#", null);
    private static final Uri CALL_FORWARDING_DEACTIVATE_USSD_URI =
            Uri.fromParts(PhoneAccount.SCHEME_TEL, "#21#", null);

    public void testEndInPound() throws Exception {
        if (!mShouldTestTelecom || !TestUtils.hasTelephonyFeature(mContext)) {
            return;
        }

        final Object[] res = new Object[1];
        Uri address = Uri.fromParts("tel", "*1234#", null);

        PhoneAccount account = setupConnectionService(
                new MockConnectionService() {
                    @Override
                    public Connection onCreateOutgoingConnection(
                            PhoneAccountHandle connectionManagerPhoneAccount,
                            ConnectionRequest request) {
                        res[0] = request.getAddress();
                        synchronized(res) {
                            res.notify();
                        }
                        return null;  // do not actually place the call.
                    }

                }, FLAG_REGISTER | FLAG_ENABLE);

        startCallTo(address, account.getAccountHandle());
        synchronized(res) {
            res.wait(CS_WAIT_MILLIS);
        }
        assertEquals(address, res[0]);
    }

    /**
     * Verifies that dialing a dangerous call forwarding USSD code triggers the confirmation dialog
     * and proceeds to ConnectionService when the user accepts.
     */
    public void testDangerousCallForwarding_userAccepts_callPlaced() throws Exception {
        if (!mShouldTestTelecom || !TestUtils.hasTelephonyFeature(mContext)
                || !TestUtils.hasDialerRole(mContext)
                || !isFlagEnabled(Flags::callForwardingConfirmationDialogEnabled)) {
            return;
        }

        setupConnectionService(null, FLAG_REGISTER | FLAG_ENABLE);
        startCallTo(CALL_FORWARDING_REGISTER_USSD_URI, TestUtils.TEST_PHONE_ACCOUNT_HANDLE);

        UiDevice uiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        try {
            // Wait for Telecom UI confirmation dialog and click proceed ("Forward calls")
            UiObject2 forwardButton = findDialogButton(uiDevice, PROCEED_BUTTON_RES_ID);
            assertNotNull("Confirmation dialog proceed button should appear", forwardButton);
            forwardButton.click();

            // Verify call successfully establishes a Connection in MockConnectionService
            verifyConnectionForOutgoingCall(CALL_FORWARDING_REGISTER_USSD_URI);
        } finally {
            uiDevice.pressHome();
        }
    }

    /**
     * Verifies that canceling the call forwarding confirmation dialog aborts the call.
     */
    public void testDangerousCallForwarding_userCancels_noCallPlaced() throws Exception {
        if (!mShouldTestTelecom || !TestUtils.hasTelephonyFeature(mContext)
                || !TestUtils.hasDialerRole(mContext)
                || !isFlagEnabled(Flags::callForwardingConfirmationDialogEnabled)) {
            return;
        }

        setupConnectionService(null, FLAG_REGISTER | FLAG_ENABLE);
        startCallTo(CALL_FORWARDING_REGISTER_USSD_URI, TestUtils.TEST_PHONE_ACCOUNT_HANDLE);

        UiDevice uiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        try {
            // Wait for Telecom UI confirmation dialog and click "Cancel"
            UiObject2 cancelButton = findDialogButton(uiDevice, CANCEL_BUTTON_RES_ID);
            assertNotNull("Confirmation dialog cancel button should appear", cancelButton);
            cancelButton.click();

            uiDevice.waitForIdle();
            assertNull("No connection should be created after canceling dialog",
                    getConnection(CALL_FORWARDING_REGISTER_USSD_URI));
        } finally {
            uiDevice.pressHome();
        }
    }

    /**
     * Finds a confirmation dialog button, scrolling the dialog if necessary on small screen
     * devices (such as watches) where the button panel may be placed below the fold.
     */
    private UiObject2 findDialogButton(UiDevice uiDevice, String resId) {
        BySelector selector = By.res(resId);
        UiObject2 button = uiDevice.wait(Until.findObject(selector), UI_TIMEOUT_MS);
        if (button == null) {
            // Scroll down the dialog; on a device with a small screen the elements may not be
            // visible.
            final UiScrollable scrollable = new UiScrollable(new UiSelector().scrollable(true));
            try {
                if (!scrollable.scrollIntoView(new UiSelector().resourceId(resId))) {
                    Log.e(TAG, "Didn't find " + resId + " when scrolling");
                } else {
                    Log.d(TAG, "Finished scrolling down to " + resId);
                }
            } catch (UiObjectNotFoundException e) {
                Log.d(TAG, "ScrollView not found or not scrollable", e);
            }
            button = uiDevice.wait(Until.findObject(selector), UI_TIMEOUT_MS);
        }
        return button;
    }

    /**
     * Verifies that dialing a safe USSD code (e.g., call forwarding deactivation #21#) does not
     * trigger any confirmation dialog.
     */
    public void testSafeUssd_noDialog_callPlaced() throws Exception {
        if (!mShouldTestTelecom || !TestUtils.hasTelephonyFeature(mContext)
                || !TestUtils.hasDialerRole(mContext)
                || !isFlagEnabled(Flags::callForwardingConfirmationDialogEnabled)) {
            return;
        }

        setupConnectionService(null, FLAG_REGISTER | FLAG_ENABLE);
        startCallTo(CALL_FORWARDING_DEACTIVATE_USSD_URI, TestUtils.TEST_PHONE_ACCOUNT_HANDLE);

        UiDevice uiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        try {
            // Verify call proceeds immediately
            verifyConnectionForOutgoingCall(CALL_FORWARDING_DEACTIVATE_USSD_URI);

            // Bounded wait ensuring no confirmation dialog button was posted
            UiObject2 dialogButton = uiDevice.wait(
                    Until.findObject(By.res(CANCEL_BUTTON_RES_ID)), SHORT_UI_TIMEOUT_MS);
            assertNull("No dialog should be shown for safe USSD codes", dialogButton);
        } finally {
            uiDevice.pressHome();
        }
    }
}
