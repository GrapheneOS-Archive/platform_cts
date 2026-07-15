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

package android.view.textclassifier.cts;

import static com.android.compatibility.common.util.ShellUtils.runShellCommand;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.app.privatecompute.flags.Flags;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.SystemClock;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.textclassifier.TextClassification;
import android.view.textclassifier.TextClassificationManager;
import android.view.textclassifier.TextClassifier;

import androidx.test.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.RequiredServiceRule;
import com.android.compatibility.common.util.SafeCleanerRule;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;
import org.junit.runner.RunWith;

/**
 * End-to-end integration tests for TextClassifierService stability crash backoff. Verifies the
 * platform enters a stability cooldown quarantine on PCC-sandboxed service crashes.
 */
@RunWith(AndroidJUnit4.class)
@Ignore("Tests flaky on certain builds.")
public final class TextClassifierServiceCrashTest {

    private static final String CRASH_TRIGGER_TEXT = "trigger_crash";

    // Cooldown duration under test: 10 seconds
    private static final String COOLDOWN_DURATION_KEY = "stability_cooldown_duration_ms";
    private static final String COOLDOWN_DURATION_VAL = "10000";

    // Polling timeouts to eliminate flaky fixed sleeps on slow hardware
    private static final int CRASH_DETECTION_TIMEOUT_MS = 5000;
    private static final int RECOVERY_TIMEOUT_MS = 15000;
    private static final int BYPASS_TIMEOUT_MS = 8000;

    // --- Rules & Setup Fields ---
    private final TextClassifierTestWatcher mTestWatcher =
            CtsTextClassifierService.getTestWatcher();
    private final SafeCleanerRule mSafeCleanerRule = mTestWatcher.newSafeCleaner();
    private final RequiredServiceRule mRequiredServiceRule =
            new RequiredServiceRule(Context.TEXT_CLASSIFICATION_SERVICE);

    @Rule
    public final RuleChain mAllRules =
            RuleChain.outerRule(mRequiredServiceRule).around(mTestWatcher).around(mSafeCleanerRule);

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    // Cache original values for perfect state-safe restoration in tearDown.
    private String mOriginalCooldownVal;
    private String mOriginalShowErrorDialogs;

    @Before
    public void setUp() throws Exception {
        // Read original values to ensure perfect state-safe restoration in tearDown.
        mOriginalCooldownVal =
                runShellCommand("cmd device_config get textclassifier " + COOLDOWN_DURATION_KEY)
                        .trim();
        mOriginalShowErrorDialogs =
                runShellCommand("settings get global show_error_dialogs").trim();

        // Temporarily override cooldown to 10 seconds
        runShellCommand(
                "cmd device_config put textclassifier "
                        + COOLDOWN_DURATION_KEY
                        + " "
                        + COOLDOWN_DURATION_VAL);

        // Temporarily disable error dialogs to prevent crashed service from hanging
        runShellCommand("settings put global show_error_dialogs 0");

        // Dynamically toggle services:
        // Disable CtsTextClassifierService, Enable CtsCrashTextClassifierService
        setServiceComponentEnabled(CtsTextClassifierService.class, false);
        setServiceComponentEnabled(CtsCrashTextClassifierService.class, true);
    }

    @After
    public void tearDown() throws Exception {
        // State-safe restoration: restore any pre-existing textclassifier config
        if (mOriginalCooldownVal == null
                || "null".equals(mOriginalCooldownVal)
                || mOriginalCooldownVal.isEmpty()) {
            runShellCommand("cmd device_config delete textclassifier " + COOLDOWN_DURATION_KEY);
        } else {
            runShellCommand(
                    "cmd device_config put textclassifier "
                            + COOLDOWN_DURATION_KEY
                            + " "
                            + mOriginalCooldownVal);
        }

        // State-safe restoration: restore show_error_dialogs
        if (mOriginalShowErrorDialogs == null
                || "null".equals(mOriginalShowErrorDialogs)
                || mOriginalShowErrorDialogs.isEmpty()) {
            runShellCommand("settings delete global show_error_dialogs");
        } else {
            runShellCommand("settings put global show_error_dialogs " + mOriginalShowErrorDialogs);
        }

        // Dynamically toggle services back to default
        setServiceComponentEnabled(CtsTextClassifierService.class, true);
        setServiceComponentEnabled(CtsCrashTextClassifierService.class, false);
    }

    // --- E2E Crash Backoff Tests ---

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_IMPLEMENT_BACKOFF_ON_PCC_SERVICE_CRASH)
    public void testTextClassifierServiceCrash_triggersStabilityBackoff_pcc() throws Throwable {
        assumeTrue("This test only runs in the PCC sandbox", isPccService());

        TextClassificationManager tcm =
                InstrumentationRegistry.getTargetContext()
                        .getSystemService(TextClassificationManager.class);

        // Send a normal request first and wait until the system server has
        // successfully bound to our mock service.
        ensureServiceBound(tcm);

        // Get the initial process-level session ID (UUID)
        TextClassification resultA = classifyText(tcm, "Hello");
        String sessionIdA = getServiceSessionId(resultA);
        assertNotNull("Failed to get initial service session ID!", sessionIdA);

        // =====================================================================
        // CRASH 1: Trigger the first crash.
        // AMS restart delay is multiplied by (1 - 1) = 0, so it restarts in 1.2s.
        // =====================================================================
        classifyText(tcm, CRASH_TRIGGER_TEXT);

        // Wait until it goes down
        boolean wentDown1 = false;
        long crashStartTime1 = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - crashStartTime1 < CRASH_DETECTION_TIMEOUT_MS) {
            TextClassification result = classifyText(tcm, "Hello");
            if (getServiceSessionId(result) == null) {
                wentDown1 = true;
                break;
            }
            safeSleep(100);
        }
        assertTrue("Service did not enter cooldown/crash 1 within 5 seconds!", wentDown1);

        // Wait for it to automatically recover (AMS restarts it in 1.2s)
        boolean recovered1 = false;
        String sessionIdB = null;
        long recoveryStartTime1 = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - recoveryStartTime1 < RECOVERY_TIMEOUT_MS) {
            TextClassification result = classifyText(tcm, "Hello");
            sessionIdB = getServiceSessionId(result);
            if (sessionIdB != null && !sessionIdB.equals(sessionIdA)) {
                recovered1 = true;
                break;
            }
            safeSleep(200);
        }
        assertTrue("Service failed to recover after crash 1!", recovered1);
        assertNotNull("Failed to get session ID B after crash 1!", sessionIdB);

        // =====================================================================
        // CRASH 2: Trigger the second crash.
        // Now crashCount is 2, so AMS restart delay is multiplied by (2 - 1) = 1.
        // Since it uses the default 30-minute backoff for bound services, it will stay
        // dead during our 10-second test window.
        // =====================================================================
        classifyText(tcm, CRASH_TRIGGER_TEXT);

        // Wait until it goes down
        boolean wentDown2 = false;
        long crashStartTime2 = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - crashStartTime2 < CRASH_DETECTION_TIMEOUT_MS) {
            TextClassification result = classifyText(tcm, "Hello");
            if (getServiceSessionId(result) == null) {
                wentDown2 = true;
                break;
            }
            safeSleep(100);
        }
        assertTrue("Service did not enter cooldown/crash 2 within 5 seconds!", wentDown2);

        // PHASE 1: Verify QUARANTINE. For the first 9.5 seconds (strictly less than the 10s
        // cooldown),
        // all requests MUST fail (return null session ID).
        // Since AMS restart is delayed by 30 minutes, the service is guaranteed not to restart.
        // This proves the system server is actively quarantining the service.
        while (SystemClock.elapsedRealtime() - crashStartTime2 < 9500) {
            TextClassification result = classifyText(tcm, "Hello");
            assertNull(
                    "Service recovered too early during the 10-second cooldown quarantine!",
                    getServiceSessionId(result));
            safeSleep(200); // Poll frequently to catch any premature recovery
        }

        // PHASE 2: Verify RECOVERY. After the 10-second cooldown has expired,
        // poll until the service successfully recovers and returns a NEW process session ID.
        // The first poll here will trigger a new bind attempt, forcing AMS to reconnect.
        boolean recovered2 = false;
        long recoveryStartTime2 = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - recoveryStartTime2 < RECOVERY_TIMEOUT_MS) {
            TextClassification recoveryResult = classifyText(tcm, "Hello");
            String sessionIdC = getServiceSessionId(recoveryResult);
            if (sessionIdC != null && !sessionIdC.equals(sessionIdB)) {
                recovered2 = true;
                break;
            }
            safeSleep(200);
        }
        assertTrue("Service failed to recover after the 10-second cooldown expired!", recovered2);
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_IMPLEMENT_BACKOFF_ON_PCC_SERVICE_CRASH)
    public void testTextClassifierServiceCrash_bypassesStabilityBackoff_pcc_flagDisabled()
            throws Throwable {
        assumeTrue("This test only runs in the PCC sandbox", isPccService());

        TextClassificationManager tcm =
                InstrumentationRegistry.getTargetContext()
                        .getSystemService(TextClassificationManager.class);

        // Send a normal request first and wait until the system server has
        // successfully bound to our mock service.
        ensureServiceBound(tcm);

        // Get the initial process-level session ID (UUID)
        TextClassification initialResult = classifyText(tcm, "Hello");
        String initialSessionId = getServiceSessionId(initialResult);
        assertNotNull("Failed to get initial service session ID!", initialSessionId);

        // Send the "Self-Crash" command to kill the service process asynchronously
        classifyText(tcm, CRASH_TRIGGER_TEXT);

        // DYNAMIC BYPASS DETECTION: Poll until we connect to a NEW service process instance
        // (session ID changes) within 8 seconds (strictly less than the 10s cooldown).
        // The first poll here will trigger an immediate rebind since the flag is off.
        boolean bypassed = false;
        long startTime = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - startTime < BYPASS_TIMEOUT_MS) {
            TextClassification result = classifyText(tcm, "Hello");
            String currentSessionId = getServiceSessionId(result);
            if (currentSessionId != null && !currentSessionId.equals(initialSessionId)) {
                bypassed = true;
                break;
            }
            safeSleep(100);
        }
        assertTrue(
                "Service failed to bypass cooldown and recover as a new process within 8 seconds!",
                bypassed);
    }

    @Test
    public void testTextClassifierServiceCrash_bypassesStabilityBackoff_nonPcc() throws Throwable {
        assumeFalse("This test only runs outside the PCC sandbox", isPccService());

        TextClassificationManager tcm =
                InstrumentationRegistry.getTargetContext()
                        .getSystemService(TextClassificationManager.class);

        // Send a normal request first and wait until the system server has
        // successfully bound to our mock service.
        ensureServiceBound(tcm);

        // Get the initial process-level session ID (UUID)
        TextClassification initialResult = classifyText(tcm, "Hello");
        String initialSessionId = getServiceSessionId(initialResult);
        assertNotNull("Failed to get initial service session ID!", initialSessionId);

        // Send the "Self-Crash" command to kill the service process asynchronously
        classifyText(tcm, CRASH_TRIGGER_TEXT);

        // DYNAMIC BYPASS DETECTION: Poll until we connect to a NEW service process instance
        // (session ID changes) within 8 seconds (strictly less than the 10s cooldown).
        // The first poll here will trigger an immediate rebind since non-PCC is exempt.
        boolean bypassed = false;
        long startTime = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - startTime < BYPASS_TIMEOUT_MS) {
            TextClassification result = classifyText(tcm, "Hello");
            String currentSessionId = getServiceSessionId(result);
            if (currentSessionId != null && !currentSessionId.equals(initialSessionId)) {
                bypassed = true;
                break;
            }
            safeSleep(100);
        }
        assertTrue(
                "Service failed to bypass cooldown and recover as a new process within 8 seconds!",
                bypassed);
    }

    // --- Private Helpers ---

    private TextClassification classifyText(TextClassificationManager tcm, String text) {
        TextClassifier classifier = tcm.getTextClassifier();
        TextClassification.Request request =
                new TextClassification.Request.Builder(text, 0, text.length()).build();
        return classifier.classifyText(request);
    }

    /**
     * Extracts the unique process-level session ID (UUID) from the mock remote action title.
     * Returns null if the result represents a silent fallback to local/NO_OP classifier.
     */
    private String getServiceSessionId(TextClassification result) {
        if (result == null
                || result.getActions() == null
                || result.getActions().isEmpty()
                || result.getActions().get(0) == null
                || result.getActions().get(0).getTitle() == null) {
            return null;
        }
        String title = result.getActions().get(0).getTitle().toString();
        if (title.startsWith("Test Action:")) {
            return title.substring("Test Action:".length());
        }
        return null;
    }

    /**
     * Helper to verify if the request succeeded via our mock service. A request succeeded if we can
     * extract a valid process session ID from it.
     */
    private boolean didRequestSucceed(TextClassification result) {
        return getServiceSessionId(result) != null;
    }

    /** Wrapper method to isolate Thread.sleep warnings to a single place. */
    private void safeSleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new RuntimeException("Test interrupted during sleep", e);
        }
    }

    /** Helper to check if the bound service runs in the PCC sandbox. */
    private boolean isPccService() throws Exception {
        ComponentName componentName =
                new ComponentName(
                        InstrumentationRegistry.getTargetContext().getPackageName(),
                        CtsCrashTextClassifierService.class.getName());
        ServiceInfo serviceInfo =
                InstrumentationRegistry.getTargetContext()
                        .getPackageManager()
                        .getServiceInfo(componentName, PackageManager.MATCH_DISABLED_COMPONENTS);
        return (serviceInfo.flags & 0x80000) != 0; // ServiceInfo.FLAG_RUN_IN_PCC_SANDBOX = 0x80000
    }

    /**
     * Helper to block until the system server binds to the dynamically enabled
     * CtsCrashTextClassifierService.
     */
    private void ensureServiceBound(TextClassificationManager tcm) throws Exception {
        TextClassification result = null;
        for (int i = 0; i < 5; i++) {
            try {
                result = classifyText(tcm, "Hello");
                if (didRequestSucceed(result)) {
                    return;
                }
            } catch (Exception e) {
                // Ignored
            }
            safeSleep(1000);
        }
        assertTrue(
                "Initial connection to CtsCrashTextClassifierService failed!",
                didRequestSucceed(result));
    }

    /** Helper to dynamically enable/disable a service component in our package. */
    private void setServiceComponentEnabled(Class<?> serviceClass, boolean enabled) {
        Context context = InstrumentationRegistry.getTargetContext();
        ComponentName componentName = new ComponentName(context, serviceClass.getName());
        int state =
                enabled
                        ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        context.getPackageManager()
                .setComponentEnabledSetting(componentName, state, PackageManager.DONT_KILL_APP);
    }
}
