/*
 * Copyright 2026 The Android Open Source Project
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
package android.car.compat;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.Until;

import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Automated test to trigger Telecom HUN. */
@RunWith(AndroidJUnit4.class)
public class CarAlternativeDialerControlsAutomatedTest {

    private static final String FEATURE_ALTERNATIVE_APP_CONTROLS =
            "com.android.car.background_audio_while_driving";
    private static final String HELPER_APP_PKG = "android.car.cts.voiptestapp";

    private void validateFeatureFlag() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        PackageManager pm = context.getPackageManager();
        assertTrue(
                "Device did not declare com.android.car.background_audio_while_driving. "
                        + "Skipping Test.",
                pm.hasSystemFeature(FEATURE_ALTERNATIVE_APP_CONTROLS));
    }

    @Test
    @CddTest(requirements = {"3.14/A-0-2"})
    public void triggerTelecomHun_isNotAutoDismissed() throws Exception {
        validateFeatureFlag();

        Log.i("CarDialerTests", "Current user handle: " + android.os.Process.myUserHandle());

        // Register accounts via broadcast to run in app profile
        SystemUtil.runShellCommand(
                "am broadcast -a REGISTER_ACCOUNT "
                        + "-n "
                        + HELPER_APP_PKG
                        + "/.VoipBroadcastReceiver");

        // Place outgoing call on Account 1 via broadcast
        SystemUtil.runShellCommand(
                "am broadcast -a PLACE_CALL " + "-n " + HELPER_APP_PKG + "/.VoipBroadcastReceiver");

        // Wait a bit for call to be active
        Thread.sleep(2000);

        // Add incoming call on Account 2 via broadcast
        SystemUtil.runShellCommand(
                "am broadcast -a RECEIVE_CALL "
                        + "-n "
                        + HELPER_APP_PKG
                        + "/.VoipBroadcastReceiver");

        UiDevice uiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());

        // Wait for HUN to appear (Caller name should be displayed)
        assertTrue(
                "HUN did not appear",
                uiDevice.wait(Until.hasObject(By.textContains("Caller")), 5000));

        // Wait to ensure HUN doesn't auto-dismiss (expecting it NOT to disappear)
        boolean disappeared = uiDevice.wait(Until.gone(By.textContains("Caller")), 10000);
        assertFalse("HUN auto-dismissed", disappeared);
    }

    @Test
    @CddTest(requirements = {"3.14/A-0-2"})
    public void testSelfManagedCallNoDialerNotification() throws Exception {
        validateFeatureFlag();

        // Register accounts via broadcast
        SystemUtil.runShellCommand(
                "am broadcast -a REGISTER_ACCOUNT "
                        + "-n "
                        + HELPER_APP_PKG
                        + "/.VoipBroadcastReceiver");

        // Add incoming self-managed call on Account 2 via broadcast
        SystemUtil.runShellCommand(
                "am broadcast -a RECEIVE_CALL "
                        + "-n "
                        + HELPER_APP_PKG
                        + "/.VoipBroadcastReceiver");

        // Verify Dialer notification is NOT visible
        UiDevice uiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());

        // Wait to see if notification appears (expecting it NOT to appear)
        boolean appeared = uiDevice.wait(Until.hasObject(By.text("Caller 2")), 3000);
        assertFalse("Dialer notification should not be present for self-managed call", appeared);
    }

    @After
    public void tearDown() throws Exception {
        // Disconnect all calls (waiting for receiver to process)
        SystemUtil.runShellCommand(
                "am broadcast -W -a HANGUP_CALLS "
                        + "-n "
                        + HELPER_APP_PKG
                        + "/.VoipBroadcastReceiver");
        // Unregister accounts (waiting for receiver to process)
        SystemUtil.runShellCommand(
                "am broadcast -W -a UNREGISTER_ACCOUNTS "
                        + "-n "
                        + HELPER_APP_PKG
                        + "/.VoipBroadcastReceiver");
    }
}
