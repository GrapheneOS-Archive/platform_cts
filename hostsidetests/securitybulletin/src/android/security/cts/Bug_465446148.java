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

package android.security.cts;

import static com.android.sts.common.SystemUtil.withSetting;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Verification test for Autofill Save UI HTML link vulnerability. */
@RunWith(DeviceJUnit4ClassRunner.class)
public class Bug_465446148 extends NonRootSecurityTestCase {

    // Approved state to force domain verification (Android 12+) and bypass DAL checks.
    private static final String STATE_APPROVED = "2";

    // Authoritative domain used in intent filters and verified by the platform.
    private static final String CTS_DOMAIN = "bug465446148.security.cts.com";

    // Package names for helper and test applications.
    private static final String HELPER_PKG = "android.security.cts.bug_465446148_helperapp";
    private static final String TEST_PKG = "android.security.cts.bug_465446148_testapp";

    /** Verifies HTML links in standard description aren't clickable. */
    @AsbSecurityTest(cveBugId = 465446148)
    @Test
    public void testAutofillSaveUiStandardDescriptionHtmlLinkExploit() throws Exception {
        runAutofillSaveUiTest(
                ".PocStandardDescriptionAutofillService", "testAutofillSaveUiHtmlLinkExploit");
    }

    /** Verifies HTML links in custom description aren't clickable. */
    @AsbSecurityTest(cveBugId = 465446148)
    @Test
    public void testAutofillSaveUiCustomDescriptionHtmlLinkExploit() throws Exception {
        runAutofillSaveUiTest(
                ".PocCustomDescriptionAutofillService", "testAutofillSaveUiHtmlLinkExploit");
    }

    /** Verifies mutable PendingIntents in link spans cannot be hijacked. */
    @AsbSecurityTest(cveBugId = 465446148)
    @Test
    public void testAutofillSaveUiPendingIntentHijackExploit() throws Exception {
        runAutofillSaveUiTest(
                ".PocHijackExtraAutofillService", "testAutofillSaveUiPendingIntentHijackExploit");
    }

    private void runAutofillSaveUiTest(String serviceNameSuffix, String testMethodName)
            throws Exception {
        // Install 'helper-app' and 'test-app'.
        installPackage("Bug-465446148-helperApp.apk");
        installPackage("Bug-465446148-testApp.apk");

        // Force system-level verification approval (Android 12+).
        if (getDevice().getApiLevel() >= 31) {
            // Pre-configure App Link routing to bypass browser redirects and chooser prompts.
            getDevice()
                    .executeShellCommand(
                            "pm set-app-links-user-selection --package "
                                    + TEST_PKG
                                    + " --user "
                                    + getDevice().getCurrentUser()
                                    + " true "
                                    + CTS_DOMAIN);
            getDevice()
                    .executeShellCommand(
                            "pm set-app-links --package "
                                    + TEST_PKG
                                    + " "
                                    + STATE_APPROVED
                                    + " "
                                    + CTS_DOMAIN);
        }

        // Force-stop packages to clean up any stale instrumentations or processes
        // and prevent ActivityManager race conditions during startup.
        getDevice().executeShellCommand("am force-stop " + TEST_PKG);
        getDevice().executeShellCommand("am force-stop " + HELPER_PKG);

        // Run the action test.
        try (AutoCloseable withPocAutofillServiceAsDefault =
                withSetting(
                        getDevice(),
                        "secure",
                        "autofill_service",
                        HELPER_PKG + "/" + HELPER_PKG + serviceNameSuffix)) {

            DeviceTestRunOptions actionOptions = new DeviceTestRunOptions(TEST_PKG);
            actionOptions.setTestClassName(TEST_PKG + ".DeviceTest");
            actionOptions.setTestMethodName(testMethodName);
            runDeviceTests(actionOptions);
        }
    }
}
