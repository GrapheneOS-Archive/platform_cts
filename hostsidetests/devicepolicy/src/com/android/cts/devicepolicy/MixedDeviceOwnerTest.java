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

package com.android.cts.devicepolicy;

import android.app.admin.flags.Flags;
import android.platform.test.annotations.FlakyTest;
import android.platform.test.annotations.LargeTest;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.host.HostFlagsValueProvider;

import com.android.cts.devicepolicy.DeviceAdminFeaturesCheckerRule.IgnoreOnHeadlessSystemUserMode;
import com.android.cts.devicepolicy.DeviceAdminFeaturesCheckerRule.TemporarilyIgnoreOnHeadlessSystemUserMode;
import com.android.cts.devicepolicy.SingleUserDeviceManagementRule.RequiresSingleUserDeviceManagementModes;
import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.log.LogUtil.CLog;

import org.junit.Ignore;
import org.junit.Rule;
import org.junit.Test;

import java.io.FileNotFoundException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Set of tests for device owner use cases that also apply to profile owners. Tests that should be
 * run identically in both cases are added in DeviceAndProfileOwnerTest.
 */
@RequiresSingleUserDeviceManagementModes
public final class MixedDeviceOwnerTest extends DeviceAndProfileOwnerTest {

    private static final String ARG_SECURITY_LOGGING_BATCH_NUMBER = "batchNumber";
    private static final int SECURITY_EVENTS_BATCH_SIZE = 100;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            HostFlagsValueProvider.createCheckFlagsRule(this::getDevice, this.getClass());

    @Override
    public void setUp() throws Exception {
        super.setUp();

        mUserId = mDeviceOwnerUserId;

        CLog.i("%s.setUp(): mUserId=%d", getClass().getSimpleName(), mUserId);

        installAndSetDeviceOwner(DEVICE_ADMIN_APK, DEVICE_ADMIN_PKG, ADMIN_RECEIVER_TEST_CLASS);
    }

    @Override
    public void tearDown() throws Exception {
        removeAndUninstallDeviceOwnerIfSet();

        super.tearDown();
    }

    @Override
    protected void installAppPermissionAppAsUser()
            throws FileNotFoundException, DeviceNotAvailableException {
        super.installAppPermissionAppAsUser();

        if (isHeadlessSystemUserMode()) {
            installAppPermissionAppAsUser(mDeviceOwnerUserId);
        }
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testLockTask_unaffiliatedUser() throws Exception {
        assumeCanCreateAdditionalSecondaryUsers(1);

        final int userId = createSecondaryUserAsProfileOwner();
        runDeviceTestsAsUser(
                DEVICE_ADMIN_PKG,
                ".AffiliationTest",
                "testLockTaskMethodsThrowExceptionIfUnaffiliated",
                userId);

        setUserAsAffiliatedUserToPrimary(userId);
        runDeviceTestsAsUser(
                DEVICE_ADMIN_PKG,
                ".AffiliationTest",
                "testSetLockTaskPackagesClearedIfUserBecomesUnaffiliated",
                userId);
    }

    @Override
    @Test
    @TemporarilyIgnoreOnHeadlessSystemUserMode(bugId = "218408549",
            reason = "Will be migrated to new test infra")
    public void testDelegationCertSelection() throws Exception {
        super.testDelegationCertSelection();
    }

    @TemporarilyIgnoreOnHeadlessSystemUserMode(bugId = "218408549",
            reason = "Will be migrated to new test infra")
    @Test
    public void testDelegatedCertInstallerDeviceIdAttestation() throws Exception {
        setUpDelegatedCertInstallerAndRunTests(() ->
                runDeviceTestsAsUser("com.android.cts.certinstaller",
                        ".DelegatedDeviceIdAttestationTest",
                        "testGenerateKeyPairWithDeviceIdAttestationExpectingSuccess", mUserId));
    }

    @TemporarilyIgnoreOnHeadlessSystemUserMode(bugId = "218408549",
            reason = "Will be migrated to new test infra")
    @Override
    public void testDelegatedCertInstaller() throws Exception {
        super.testDelegatedCertInstaller();
    }

    @Test
    public void testLockScreenInfo() throws Exception {
        executeDeviceTestClass(".LockScreenInfoTest");
    }

    @Test
    public void testCommonCriteriaMode() throws Exception {
        executeDeviceTestClass(".CommonCriteriaModeTest");
    }

    @LargeTest
    @Test
    @Ignore("b/145932189")
    public void testSystemUpdatePolicy() throws Exception {
        executeDeviceTestClass(".systemupdate.SystemUpdatePolicyTest");
    }

    @Test
    public void testInstallUpdate() throws Exception {
        pushUpdateFileToDevice("notZip.zi");
        pushUpdateFileToDevice("empty.zip");
        pushUpdateFileToDevice("wrongPayload.zip");
        pushUpdateFileToDevice("wrongHash.zip");
        pushUpdateFileToDevice("wrongSize.zip");

        executeInstallUpdateTest(/* testName= */ null);
    }

    private void executeInstallUpdateTest(String testName) throws Exception {
        // This test must run on system user as it calls installSystemUpdate(), which takes a
        // Runnable callback (InstallSystemUpdateCallback) and hence it cannot be easily passed
        // around through IPC (on headless system user mode).
        executeDeviceTestMethodOnDeviceOwnerUser(".systemupdate.InstallUpdateTest", testName);
    }

    // This test sometimes fail on headless system user mode because the DO app doesn't have
    // INTERACT_ACROSS_USERS to use DpmWrapper - given that it will be refactored to use the new
    // test infra, it's not worth to figure out why...
    @FlakyTest(bugId = 137088260)
    @Test
    public void testSecurityLoggingWithSingleUser() throws Exception {
        // Backup stay awake setting because testGenerateLogs() will turn it off.
        final String stayAwake = getDevice().getSetting("global", "stay_on_while_plugged_in");
        try {
            // Turn logging on.
            executeDeviceTestMethod(".SecurityLoggingTest", "testEnablingSecurityLogging");
            // Reboot to ensure ro.device_owner is set to true in logd and logging is on.
            rebootAndWaitUntilReady();
            waitForUserUnlock(mUserId);
            waitForBroadcastIdle();

            // Generate various types of events on device side and check that they are logged.
            executeDeviceTestMethod(".SecurityLoggingTest", "testGenerateLogs");
            getDevice().executeShellCommand("whoami"); // Generate adb command securty event
            executeDeviceTestMethod(".SecurityLoggingTest", "testVerifyGeneratedLogs");

            // Reboot the device, so the security event ids are reset.
            rebootAndWaitUntilReady();
            waitForBroadcastIdle();

            // Verify event ids are consistent across a consecutive batch.
            for (int batchNumber = 0; batchNumber < 3; batchNumber++) {
                generateTestSecurityLogs();
                executeDeviceTestMethod(".SecurityLoggingTest", "testVerifyLogIds",
                        Collections.singletonMap(ARG_SECURITY_LOGGING_BATCH_NUMBER,
                                Integer.toString(batchNumber)));
            }

            // Immediately attempting to fetch events again should fail.
            executeDeviceTestMethod(".SecurityLoggingTest",
                    "testSecurityLoggingRetrievalRateLimited");
        } finally {
            // Turn logging off.
            executeDeviceTestMethod(".SecurityLoggingTest", "testDisablingSecurityLogging");
            // Restore stay awake setting.
            if (stayAwake != null) {
                getDevice().setSetting("global", "stay_on_while_plugged_in", stayAwake);
            }
        }
    }

    @Test
    public void testSecurityLoggingWithTwoUsers() throws Exception {
        assumeCanCreateAdditionalSecondaryUsers(1);

        final int userId = createUser();
        try {
            // The feature can be enabled, but in a "paused" state. Attempting to retrieve logs
            // should throw security exception.
            executeDeviceTestMethod(".SecurityLoggingTest", "testEnablingSecurityLogging");
            executeDeviceTestMethod(".SecurityLoggingTest",
                    "testRetrievingSecurityLogsThrowsSecurityException");
            executeDeviceTestMethod(".SecurityLoggingTest",
                    "testRetrievingPreviousSecurityLogsThrowsSecurityException");
        } finally {
            removeUser(userId);
            executeDeviceTestMethod(".SecurityLoggingTest", "testDisablingSecurityLogging");
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_USER_LOGOUT_SECURITY_LOGGING_ENABLED)
    public void testSecurityLoggingUserLogout() throws Exception {
        // UserController.logoutUser(userId) behavior across different device form factors:
        // 1. Standard Phone/Tablet (non-HSUM): User 0 (USER_SYSTEM) is a full human user. Logging
        //    out a secondary user switches back to User 0 and successfully logs TAG_USER_LOGOUT.
        // 2. HSUM Interactive Desktop / Login Screen: User 0 is headless, but supports being
        //    switched to (config_canSwitchToHeadlessSystemUser = true). Logging out switches to
        //    the login screen and successfully logs TAG_USER_LOGOUT.
        // 3. Non-interactive HSUM (e.g., standard automotive/background-only HSUM without login
        //    screen): User 0 cannot be switched to (config_canSwitchToHeadlessSystemUser = false).
        //    UserController.logoutUser() throws UnsupportedOperationException.
        // Thus we verify that the target device supports UserController.logoutUser().
        assumeLogoutUserSupported();
        assumeCanCreateAdditionalSecondaryUsers(1);

        final int userId = createUser();
        // Turn logging on.
        executeDeviceTestMethod(".SecurityLoggingTest", "testEnablingSecurityLogging");
        try {
            // Start the user in background.
            startUser(userId);

            // Log out the user.
            getDevice().executeShellCommand("am logout-user " + userId);

            // Remove the user before retrieving security logs so unaffiliated user check passes.
            removeUser(userId);

            // Verify on device side that the TAG_USER_LOGOUT event was logged with the target user
            // ID.
            executeDeviceTestMethod(
                    ".SecurityLoggingTest",
                    "testVerifyUserLogoutEvent",
                    Collections.singletonMap("logoutUserId", Integer.toString(userId)));
        } finally {
            // Turn logging off.
            executeDeviceTestMethod(".SecurityLoggingTest", "testDisablingSecurityLogging");
        }
    }

    @Test
    public void testSecurityLoggingDelegate() throws Exception {
        installAppAsUser(DELEGATE_APP_APK, mDeviceOwnerUserId);
        try {
            // Test that the delegate cannot access the logs already
            runDeviceTestsAsUser(DELEGATE_APP_PKG, ".SecurityLoggingDelegateTest",
                    "testCannotAccessApis", mDeviceOwnerUserId);

            // Set security logging delegate
            executeDeviceTestMethodOnDeviceOwnerUser(".SecurityLoggingTest",
                    "testSetDelegateScope_delegationSecurityLogging");

            runSecurityLoggingTests(DELEGATE_APP_PKG, ".SecurityLoggingDelegateTest");
        } finally {
            // Remove security logging delegate
            executeDeviceTestMethodOnDeviceOwnerUser(".SecurityLoggingTest",
                    "testSetDelegateScope_noDelegation");
        }
    }

    private void runSecurityLoggingTests(String packageName, String testClassName)
            throws Exception {
        int userId = mDeviceOwnerUserId;
        try {
            // Turn logging on.
            runDeviceTestsAsUser(packageName, testClassName, "testEnablingSecurityLogging", userId);
            // Reboot to ensure ro.organization_owned is set to true in logd and logging is on.
            rebootAndWaitUntilReady();
            waitForUserUnlock(userId);
            waitForBroadcastIdle();

            // Generate various types of events on device side and check that they are logged.
            runDeviceTestsAsUser(packageName, testClassName, "testGenerateLogs", userId);
            runDeviceTestsAsUser(packageName, testClassName, "testVerifyGeneratedLogs", userId);

            // Immediately attempting to fetch events again should fail.
            runDeviceTestsAsUser(packageName, testClassName,
                    "testSecurityLoggingRetrievalRateLimited", userId);
        } finally {
            // Turn logging off.
            runDeviceTestsAsUser(packageName, testClassName,
                    "testDisablingSecurityLogging", userId);
        }
    }

    @Override
    @Test
    public void testAdminControlOverSensorPermissionGrantsDefault() throws Exception {
        // In Device Owner mode, by default, admin should be able to grant sensors-related
        // permissions.
        executeDeviceTestMethod(".SensorPermissionGrantTest",
                "testAdminCanGrantSensorsPermissions");
    }

    //TODO(b/180413140) Investigate why the test fails on DO mode.
    @Override
    @Test
    public void testPermissionPrompts() throws Exception {
    }


    @Override
    @LargeTest
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "Headless system user doesn't have UI")
    public void testPackageInstallUserRestrictions() throws Exception {
        super.testPackageInstallUserRestrictions();
    }

    @Override
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "Headless system user doesn't launch activities")
    public void testSuspendPackage() throws Exception {
        super.testSuspendPackage();
    }

    @Override
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "Headless system user doesn't launch activities")
    public void testSuspendPackageWithPackageManager() throws Exception {
        super.testSuspendPackageWithPackageManager();
    }

    @Override
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "Headless system user doesn't have credentials")
    public void testGetPasswordExpiration() throws Exception {
        super.testGetPasswordExpiration();
    }

    @Override
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "Headless system user doesn't have credentials")
    public void testPasswordExpiration() throws Exception {
        super.testPasswordExpiration();
    }

    @Override
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "Headless system user doesn't launch activities")
    public void testDisallowAutofill_allowed() throws Exception {
        super.testDisallowAutofill_allowed();
    }

    @Override
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "Headless system user doesn't launch activities")
    public void testPermissionAppUpdate() throws Exception {
        super.testPermissionAppUpdate();
    }

    @Override
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "Headless system user doesn't launch activities")
    public void testPermissionPolicy() throws Exception {
        super.testPermissionPolicy();
    }

    @Override
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "Headless system user doesn't launch activities")
    public void testPermissionGrantOfDisallowedPermissionWhileOtherPermIsGranted()
            throws Exception {
        super.testPermissionGrantOfDisallowedPermissionWhileOtherPermIsGranted();
    }

    @Override
    protected void installDelegateApp() throws Exception {
        // TODO(b/176993670): must call installDeviceOwnerApp() - even though it's not one - so
        // the permissions required to use DpmWrapper are set on headless system user mode
        installDeviceOwnerApp(DELEGATE_APP_APK);
    }

    @Override
    protected void runDeviceTestsAsUser(String pkgName, String testClassName, String testName,
            int userId, Map<String, String> params) throws DeviceNotAvailableException {
        Map<String, String> newParams = new HashMap(params);
        Map<String, String> doParams = getParamsForDeviceOwnerTest();
        CLog.d("runDeviceTestsAsUser(): adding device owner params (%s)", doParams);
        newParams.putAll(doParams);
        super.runDeviceTestsAsUser(
                pkgName, testClassName, testName, userId, newParams);
    }

    @Override
    protected String getAdditionalExtrasForSetPolicyActivity() {
        return " --es extra-admin-type DeviceOwner";
    }

    @Override
    protected int getUserIdForAlwaysOnVpnTests() {
        // Running on current user on headless system user would require too many hacky changes on
        // DpmWrapper / VpnTestHelper such as providing a ConnectivityManager and properly waiting
        // for broadcasts
        return mDeviceOwnerUserId;
    }

    @Override
    protected void executeDeviceTestMethod(String className, String testName,
            Map<String, String> params) throws Exception {
        runDeviceTestsAsUser(DEVICE_ADMIN_PKG, className, testName, mUserId, params);
    }

    private void executeDeviceTestMethodOnDeviceOwnerUser(String className, String testName)
            throws Exception {
        executeDeviceTestMethod(className, testName, mDeviceOwnerUserId,
                /* params= */ new HashMap<>());
    }

    private void generateTestSecurityLogs() throws Exception {
        // Trigger security events of type TAG_ADB_SHELL_CMD.
        for (int i = 0; i < SECURITY_EVENTS_BATCH_SIZE; i++) {
            getDevice().executeShellCommand("echo just_testing_" + i);
        }
    }

    private int createSecondaryUserAsProfileOwner() throws Exception {
        final int userId = createUserAndWaitStart();
        installAppAsUser(INTENT_RECEIVER_APK, userId);
        installAppAsUser(DEVICE_ADMIN_APK, userId);
        setProfileOwnerOrFail(DEVICE_ADMIN_COMPONENT_FLATTENED, userId);
        return userId;
    }

    private void setUserAsAffiliatedUserToPrimary(int userId) throws Exception {
        // Setting the same affiliation ids on both users
        runDeviceTestsAsUser(
                DEVICE_ADMIN_PKG, ".AffiliationTest", "testSetAffiliationId1", mDeviceOwnerUserId);
        runDeviceTestsAsUser(
                DEVICE_ADMIN_PKG, ".AffiliationTest", "testSetAffiliationId1", userId);
    }
}
