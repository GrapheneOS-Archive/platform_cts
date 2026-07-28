/*
 * Copyright (C) 2025 The Android Open Source Project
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

package android.packageinstaller.criticaluserjourney.cts;

import static org.junit.Assume.assumeTrue;

import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;

import java.util.Arrays;
import java.util.stream.Collectors;

public class DeveloperVerificationTestBase extends InstallationTestBase {
    @Rule
    public final CheckFlagsRule checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    static final int RESPONSE_COMPLETE_WITH_PASS = 1;
    static final int RESPONSE_COMPLETE_WITH_REJECT = 2;
    static final int RESPONSE_INCOMPLETE_UNKNOWN = 3;
    static final int RESPONSE_INCOMPLETE_NETWORK = 4;
    static final int RESPONSE_INCOMPLETE_TIMEOUT = 5;
    static final int RESPONSE_INCOMPLETE_DISCONNECT = 6;
    static final int RESPONSE_INCOMPLETE_INFEASIBLE = 7;

    @Before
    @Override
    public void setup() throws Exception {
        super.setup();
        // Developer verification CUJs are only available on Pia V2
        assumeTrue(sUsePiaV2);
        // Only run these tests on devices that have configured a developer verification provider.
        assumeTrue(hasDeveloperVerificationProvider());

        uninstallPackage(EMPTY_TEST_APP_PACKAGE_NAME);
    }

    private boolean hasDeveloperVerificationProvider() {
        String verifierComponentNameStr =
                SystemUtil.runShellCommand("pm get-developer-verification-service-provider").trim();
        // No verifier installed
        if ("No verification service provider specified.".equals(verifierComponentNameStr)) {
            return false;
        }
        return true;
    }

    @After
    @Override
    public void tearDown() throws Exception {
        uninstallPackage(EMPTY_TEST_APP_PACKAGE_NAME);
        // Clear any developer verification experiment configuration for all potential test apps
        clearDeveloperVerificationResult(TEST_APP_PACKAGE_NAME);
        clearDeveloperVerificationResult(EMPTY_TEST_APP_PACKAGE_NAME);
        super.tearDown();
    }

    void grantPermissionAndAbortOnDeveloperVerificationDialog(
            boolean assertBypassAllowed, boolean isAppUpdating) throws Exception {
        waitForUiIdle();

        if (android.content.pm.Flags.useThreeButtonSideloadingAppScreen()) {
            clickAlwaysAllowButton();
        } else {
            clickSettingsButton();
            toggleToGrantRequestInstallPackagesPermission();
        }

        if (isAppUpdating) {
            assertTestAppUpdateDialog();
        } else {
            assertTestAppInstallDialog();
        }

        if (isAppUpdating) {
            clickUpdateButton(
                    /* checkInstallingDialog= */ false,
                    /* isUpdatedViaPackageUri= */ false,
                    /* expectingDeveloperVerificationDialog= */ true);
        } else {
            clickInstallButton(
                    /* checkInstallingDialog= */ true,
                    /* expectingDeveloperVerificationDialog= */ true);
        }

        assertDeveloperVerificationUserConfirmationDialog(assertBypassAllowed, isAppUpdating);

        // OK means user aborts the developer verification. Expect the installation to fail.
        clickOkButton();

        // Expecting the App Not Installed dialog in the end
        assertAppNotInstalledDialog();
        clickCloseButton();
    }

    void grantPermissionAndBypassOnDeveloperVerificationDialog(boolean isAppUpdating)
            throws Exception {
        clickTillDeveloperVerificationUserConfirmationDialog(isAppUpdating);

        assertDeveloperVerificationUserConfirmationDialog(
                /* assertBypassAllowed= */ true, isAppUpdating);

        clickInstallWithoutVerifyingButton(isAppUpdating, /* expectingMoreDialogs= */ false);
    }

    void grantPermissionAndRetryOnDeveloperVerificationDialog(boolean isAppUpdating, int retryCount)
            throws Exception {
        clickTillDeveloperVerificationUserConfirmationDialog(isAppUpdating);

        assertDeveloperVerificationUserConfirmationDialog(
                /* assertBypassAllowed= */ false, isAppUpdating);

        clickRetryButton(retryCount);
    }

    void clickTillDeveloperVerificationUserConfirmationDialog(boolean isAppUpdating)
            throws Exception {
        waitForUiIdle();

        if (android.content.pm.Flags.useThreeButtonSideloadingAppScreen()) {
            clickAlwaysAllowButton();
        } else {
            clickSettingsButton();
            toggleToGrantRequestInstallPackagesPermission();
        }

        if (isAppUpdating) {
            assertTestAppUpdateDialog();
        } else {
            assertTestAppInstallDialog();
        }

        if (isAppUpdating) {
            clickUpdateButton(
                    /* checkInstallingDialog= */ false,
                    /* isUpdatedViaPackageUri= */ false,
                    /* expectingDeveloperVerificationDialog= */ true);
        } else {
            clickInstallButton(
                    /* checkInstallingDialog= */ true,
                    /* expectingDeveloperVerificationDialog= */ true);
        }
    }

    static boolean setDeveloperVerificationResult(
            String packageToInstall, int policy, int... results) {
        String output =
                SystemUtil.runShellCommand(
                        String.format(
                                "pm set-developer-verification-result %s %d %s",
                                packageToInstall,
                                policy,
                                Arrays.stream(results)
                                        .mapToObj(String::valueOf)
                                        .collect(Collectors.joining(" "))));
        return !output.contains("Failure");
    }

    private static void clearDeveloperVerificationResult(String packageName) {
        SystemUtil.runShellCommand(
                String.format("pm clear-developer-verification-result %s", packageName));
    }
}
