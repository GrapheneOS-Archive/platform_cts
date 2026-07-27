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

package android.packageinstaller.criticaluserjourney.cts;

import static com.google.common.truth.TruthJUnit.assume;

import android.permission.flags.Flags;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;

@RequiresFlagsEnabled(Flags.FLAG_REGISTERED_APP_STORE)
public class InstallRegisteredAppStoreViaIntentTest extends InstallationTestBase {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @BeforeClass
    public static void setUpClass() throws Exception {
        clearShellAllowlist();
        ensurePlaceholderAllowlistEntry();
    }

    @AfterClass
    public static void tearDownClass() throws Exception {
        clearShellAllowlist();
    }

    @Before
    @Override
    public void setup() throws Exception {
        super.setup();
        assume().withMessage("App Distributor CUJs are only available on Pia V2")
                .that(sUsePiaV2)
                .isTrue();
        removeAllowlistRegisteredAppStorePackage(REGISTERED_APP_STORE_PACKAGE_NAME);
        uninstallPackage(EMPTY_TEST_APP_PACKAGE_NAME);
        uninstallPackage(REGISTERED_APP_STORE_PACKAGE_NAME);
    }

    @After
    @Override
    public void tearDown() throws Exception {
        removeAllowlistRegisteredAppStorePackage(REGISTERED_APP_STORE_PACKAGE_NAME);
        uninstallPackage(EMPTY_TEST_APP_PACKAGE_NAME);
        uninstallPackage(REGISTERED_APP_STORE_PACKAGE_NAME);
        getUiDevice().pressHome();
        super.tearDown();
    }

    @Test
    public void newInstall_launchRegisteredAppStoreUI_success() throws Exception {
        allowlistRegisteredAppStorePackage(REGISTERED_APP_STORE_PACKAGE_NAME);

        startInstallationViaIntentWithRegisteredAppStore();

        // Installing an app distributor should bypass the Settings page

        assertTestRegisteredAppStoreInstallDialog();

        clickInstallButton();

        // Wait for success dialog and verify title
        assertTitleIncludes(STORE_INSTALLED_LABEL);

        // Verify Done and Open buttons are present and click Done
        findPackageInstallerObject(BUTTON_OPEN_LABEL);
        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_DONE_LABEL));
    }

    @Test
    public void newInstall_launchRegisteredAppStoreUI_missingPermission_regularUIShown()
            throws Exception {
        allowlistRegisteredAppStorePackage(REGISTERED_APP_STORE_PACKAGE_NAME);
        grantRequestInstallPackagesPermission();

        startInstallationViaIntentWithRegisteredAppStoreMissingPermission();

        // UI for App Distributor doesn't show up, so regular UI shows "Install this app"
        assertTestAppInstallDialog();

        clickInstallButton();

        // Wait for success dialog and verify title
        assertTitleIncludes(APP_INSTALLED_LABEL);

        // Verify Done and Open buttons are present and click Done
        findPackageInstallerObject(BUTTON_OPEN_LABEL);
        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_DONE_LABEL));
    }

    @Test
    public void newInstall_launchRegisteredAppStoreUI_notAllowlisted_regularUIShown()
            throws Exception {
        grantRequestInstallPackagesPermission();

        startInstallationViaIntentWithRegisteredAppStore();

        // Not allowlisted, so regular UI shows "Install this app"
        assertTestAppInstallDialog();

        clickInstallButton();

        // Wait for success dialog and verify title
        assertTitleIncludes(APP_INSTALLED_LABEL);

        // Verify Done and Open buttons are present and click Done
        findPackageInstallerObject(BUTTON_OPEN_LABEL);
        clickAndWaitForNewWindow(findPackageInstallerObject(BUTTON_DONE_LABEL));
    }
}
