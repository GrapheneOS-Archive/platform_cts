/*
 * Copyright (C) 2014 The Android Open Source Project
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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;

import android.platform.test.annotations.AsbSecurityTest;
import android.platform.test.annotations.FlakyTest;
import android.platform.test.annotations.LargeTest;

import com.android.compatibility.common.tradefed.build.CompatibilityBuildHelper;
import com.android.cts.devicepolicy.DeviceAdminFeaturesCheckerRule.IgnoreOnHeadlessSystemUserMode;
import com.android.cts.devicepolicy.SingleUserDeviceManagementRule.RequiresSingleUserDeviceManagementModes;
import com.android.tradefed.log.LogUtil.CLog;
import com.android.tradefed.util.RunUtil;

import org.junit.Ignore;
import org.junit.Test;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.StringTokenizer;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Set of tests for Device Owner use cases. */
@RequiresSingleUserDeviceManagementModes
public final class DeviceOwnerTest extends BaseDeviceOwnerTest {

    private static final String FEATURE_AUTOMOTIVE_SPLITSCREEN_MULTITASKING =
            "android.software.car.splitscreen_multitasking";
    private static final String DEVICE_OWNER_PKG = "com.android.cts.deviceowner";
    private static final String DEVICE_OWNER_APK = "CtsDeviceOwnerApp.apk";

    private static final String ADMIN_RECEIVER_TEST_CLASS = DEVICE_OWNER_PKG
            + ".BasicAdminReceiver";
    private static final String DEVICE_OWNER_COMPONENT = DEVICE_OWNER_PKG + "/"
            + ADMIN_RECEIVER_TEST_CLASS;

    private static final String MANAGED_PROFILE_PKG = "com.android.cts.managedprofile";
    private static final String MANAGED_PROFILE_APK = "CtsManagedProfileApp.apk";
    private static final String MANAGED_PROFILE_ADMIN =
            MANAGED_PROFILE_PKG + ".BaseManagedProfileTest$BasicAdminReceiver";

    private static final String INTENT_RECEIVER_APK = "CtsIntentReceiverApp.apk";

    private static final String SIMPLE_APP_APK ="CtsSimpleApp.apk";
    private static final String SIMPLE_APP_PKG = "com.android.cts.launcherapps.simpleapp";
    private static final String SIMPLE_APP_ACTIVITY = SIMPLE_APP_PKG + ".SimpleActivity";

    private static final String WIFI_CONFIG_CREATOR_PKG =
            "com.android.cts.deviceowner.wificonfigcreator";
    private static final String WIFI_CONFIG_CREATOR_APK = "CtsWifiConfigCreator.apk";

    private static final String TEST_APP_APK = "CtsEmptyTestApp.apk";
    private static final String TEST_APP_PKG = "android.packageinstaller.emptytestapp.cts";
    private static final String TEST_APP_LOCATION = "/data/local/tmp/cts/packageinstaller/";

    private static final String LOCK_TASK_APP_PKG = "com.android.cts.locktask";
    private static final String LOCK_TASK_APP_APK = "CtsLockTaskApp.apk";

    private static final String ARG_PID_BEFORE_STOP = "pidOfSimpleapp";
    private static final long FGS_STOP_PACKAGE_WAIT_TIMEOUT_MILLIS = 10_000;

    private static final int TYPE_NONE = 0;

    /**
     * Copied from {@link android.app.admin.SystemUpdatePolicy}
     */
    private static final int TYPE_INSTALL_AUTOMATIC = 1;
    private static final int TYPE_INSTALL_WINDOWED = 2;
    private static final int TYPE_POSTPONE = 3;

    /**
     * Copied from {@link android.app.admin.DevicePolicyManager}
     */
    private static final String GLOBAL_SETTING_AUTO_TIME = "auto_time";
    private static final String GLOBAL_SETTING_AUTO_TIME_ZONE = "auto_time_zone";
    private static final String GLOBAL_SETTING_DATA_ROAMING = "data_roaming";
    private static final String GLOBAL_SETTING_USB_MASS_STORAGE_ENABLED =
            "usb_mass_storage_enabled";

    @Override
    public void setUp() throws Exception {
        super.setUp();

        installAndSetDeviceOwner(DEVICE_OWNER_APK, DEVICE_OWNER_PKG, ADMIN_RECEIVER_TEST_CLASS);

        // Enable the notification listener
        executeShellCommand("cmd notification allow_listener com.android.cts."
                + "deviceowner/com.android.cts.deviceowner.NotificationListener");
    }

    @Override
    public void tearDown() throws Exception {
        removeAndUninstallDeviceOwnerIfSet();

        super.tearDown();
    }

    @Test
    public void testProxyStaticProxyTest() throws Exception {
        executeDeviceOwnerTest("proxy.StaticProxyTest");
    }

    @Test
    public void testProxyPacProxyTest() throws Exception {
        assumeFalse("Test does not apply to WearOS", mIsWatch);
        executeDeviceOwnerTest("proxy.PacProxyTest");
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_MaxUsers() throws Exception {
        assumeCanCreateOneManagedUser();

        int maxUsers =
                getDevice().getMaxNumberOfUsersSupported("android.os.usertype.full.SECONDARY");

        // On headless system user mode, there should already be a secondary user present
        int existingUsers = isHeadlessSystemUserMode() ? 1 : 0;

        CLog.d("testCreateAndManageUser_MaxUsers(): maxUsers=%d, existingUsers=%d",
                maxUsers, existingUsers);

        for (int i = 0; i < maxUsers - existingUsers; i++) {
            executeCreateAndManageUserTest("testCreateAndManageUser");
        }
        // The next createAndManageUser should return USER_OPERATION_ERROR_MAX_USERS.
        executeCreateAndManageUserTest("testCreateAndManageUser_MaxUsers");
    }

    /**
     * Test creating an user using the DevicePolicyManager's createAndManageUser.
     * {@link android.app.admin.DevicePolicyManager#getSecondaryUsers} is tested.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_GetSecondaryUsers() throws Exception {
        assumeCanCreateOneManagedUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_GetSecondaryUsers");
    }

    /**
     * Test creating an user using the DevicePolicyManager's createAndManageUser method and switch
     * to the user.
     * {@link android.app.admin.DevicePolicyManager#switchUser} is tested.
     */
    @FlakyTest(bugId = 131743223)
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_SwitchUser() throws Exception {
        assumeCanStartNewUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_SwitchUser");
    }

    /**
     * Test creating an user using the DevicePolicyManager's createAndManageUser method and switch
     * to the user to test stop user while target user is in foreground.
     * {@link android.app.admin.DevicePolicyManager#stopUser} is tested.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_CannotStopCurrentUser() throws Exception {
        assumeCanStartNewUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_CannotStopCurrentUser");
    }

    /**
     * Test creating an user using the DevicePolicyManager's createAndManageUser method and start
     * the user in background to test APIs on that user.
     * {@link android.app.admin.DevicePolicyManager#startUserInBackground} is tested.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_StartInBackground() throws Exception {
        assumeCanStartNewUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_StartInBackground");
    }

    /**
     * Test creating an user using the DevicePolicyManager's createAndManageUser method and start
     * the user in background to test APIs on that user.
     * {@link android.app.admin.DevicePolicyManager#startUserInBackground} is tested.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_StartInBackground_MaxRunningUsers() throws Exception {
        assumeCanStartNewUser();

        int maxSecondaryUsers =
                getDevice().getMaxNumberOfUsersSupported("android.os.usertype.full.SECONDARY");
        int maxRunningUsers = getDevice().getMaxNumberOfRunningUsersSupported();

        // System user is already running, so subtract 1 from maxRunningUsers
        int usersToCreateAndStart = Math.min(maxSecondaryUsers, maxRunningUsers - 1);

        // On headless user mode, an extra secondary user is also created and running
        if (isHeadlessSystemUserMode()) {
            usersToCreateAndStart--;
        }

        CLog.d("testCreateAndManageUser_StartInBackground_MaxRunningUsers(): maxSecondaryUsers=%d, "
                + "maxRunningUsers=%d, usersToCreateAndStart=%d", maxSecondaryUsers,
                maxRunningUsers, usersToCreateAndStart);
        for (int i = 0; i < usersToCreateAndStart; i++) {
            executeCreateAndManageUserTest("testCreateAndManageUser_StartInBackground");
        }

        if (maxSecondaryUsers >= maxRunningUsers) {
            // The next startUserInBackground should return USER_OPERATION_ERROR_MAX_RUNNING_USERS.
            executeCreateAndManageUserTest(
                    "testCreateAndManageUser_StartInBackground_MaxRunningUsers");
        } else {
            // The next createAndManageUser should return USER_OPERATION_ERROR_MAX_USERS.
            executeCreateAndManageUserTest("testCreateAndManageUser_MaxUsers");
        }
    }

    /**
     * Test creating an user using the DevicePolicyManager's createAndManageUser method and start
     * the user in background to test APIs on that user.
     * {@link android.app.admin.DevicePolicyManager#stopUser} is tested.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_StopUser() throws Exception {
        assumeCanStartNewUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_StopUser");
        assertNewUserStopped();
    }

    /**
     * Test creating an ephemeral user using the DevicePolicyManager's createAndManageUser method
     * and start the user in background, user is then stopped. The user should be removed
     * automatically even when DISALLOW_REMOVE_USER is set.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_StopEphemeralUser_DisallowRemoveUser() throws Exception {
        assumeCanStartNewUser();

        executeCreateAndManageUserTest(
                "testCreateAndManageUser_StopEphemeralUser_DisallowRemoveUser");
        assertEquals(0, getUsersCreatedByTests().size());
    }

    /**
     * Test creating an user using the DevicePolicyManager's createAndManageUser method, affiliate
     * the user and start the user in background to test APIs on that user.
     * {@link android.app.admin.DevicePolicyManager#logoutUser} is tested.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_LogoutUser() throws Exception {
        assumeCanStartNewUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_LogoutUser");
        assertNewUserStopped();
    }

    /**
     * Tests creating a user using the DevicePolicyManager's createAndManageUser method, affiliates
     * the user and starts the user in background to test APIs on that user.
     *
     * <p>{@link android.app.admin.DevicePolicyManager#logoutUser} (system API version) is tested.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_LogoutUser_systemApi() throws Exception {
        assumeCanStartNewUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_LogoutUser_systemApi");
        assertNewUserStopped();
    }

    /**
     * Test creating an user using the DevicePolicyManager's createAndManageUser method, affiliate
     * the user and start the user in background to test APIs on that user.
     * {@link android.app.admin.DevicePolicyManager#isAffiliatedUser} is tested.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_Affiliated() throws Exception {
        assumeCanStartNewUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_Affiliated");
    }

    /**
     * Test creating an ephemeral user using the DevicePolicyManager's createAndManageUser method,
     * affiliate the user and start the user in background to test APIs on that user.
     * {@link android.app.admin.DevicePolicyManager#isEphemeralUser} is tested.
     */
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_Ephemeral() throws Exception {
        assumeCanStartNewUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_Ephemeral");

        List<Integer> newUsers = getUsersCreatedByTests();
        assertEquals(1, newUsers.size());
        int newUserId = newUsers.get(0);

        // Get the flags of the new user and check the user is ephemeral.
        int flags = getUserFlags(newUserId);
        assertEquals("Ephemeral flag must be set", FLAG_EPHEMERAL, flags & FLAG_EPHEMERAL);
    }


    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_SkipSetupWizard() throws Exception {
        assumeCanCreateOneManagedUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_SkipSetupWizard");
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_AddRestrictionSet() throws Exception {
        assumeCanCreateOneManagedUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_AddRestrictionSet");
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testCreateAndManageUser_RemoveRestrictionSet() throws Exception {
        assumeCanCreateOneManagedUser();

        executeCreateAndManageUserTest("testCreateAndManageUser_RemoveRestrictionSet");
    }

    @FlakyTest(bugId = 126955083)
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testUserAddedOrRemovedBroadcasts() throws Exception {
        assumeCanCreateOneManagedUser();

        executeCreateAndManageUserTest("testUserAddedOrRemovedBroadcasts");
    }

    @Test
    public void testUserSession() throws Exception {
        executeDeviceOwnerTest("UserSessionTest");
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testSetAffiliationId_IllegalArgumentException() throws Exception {
        executeDeviceOwnerTestMethod(".AffiliationTest", "testSetAffiliationId_null");
        executeDeviceOwnerTestMethod(".AffiliationTest",
                "testSetAffiliationId_containsEmptyString");
    }

    @FlakyTest(bugId = 127101449)
    @Test
    public void testWifiConfigLockdown() throws Exception {
        assumeHasWifiFeature();

        try (LocationModeSetter locationModeSetter = new LocationModeSetter(getDevice())) {
            installAppAsUser(WIFI_CONFIG_CREATOR_APK, mDeviceOwnerUserId);
            locationModeSetter.setLocationEnabled(true);
            executeDeviceOwnerTest("WifiConfigLockdownTest");
        } finally {
            getDevice().uninstallPackage(WIFI_CONFIG_CREATOR_PKG);
        }
    }

    @Test
    public void testTethering() throws Exception {
        executeDeviceOwnerTest("TetheringTest");
    }

    /**
     * Execute WifiSetHttpProxyTest as device owner.
     */
    @Test
    public void testWifiSetHttpProxyTest() throws Exception {
        assumeHasWifiFeature();
        try (LocationModeSetter locationModeSetter = new LocationModeSetter(getDevice())) {
            locationModeSetter.setLocationEnabled(true);
            executeDeviceOwnerTest("WifiSetHttpProxyTest");
        }
    }

    @Test
    public void testCannotSetDeviceOwnerAgain() throws Exception {
        // verify that we can't set the same admin receiver as device owner again
        assertFalse(
                setDeviceOwner(
                        DEVICE_OWNER_PKG + "/" + ADMIN_RECEIVER_TEST_CLASS,
                        mDeviceOwnerUserId,
                        /*expectFailure*/ true));

        // verify that we can't set a different admin receiver as device owner
        try {
            installAppAsUser(MANAGED_PROFILE_APK, mDeviceOwnerUserId);
            assertFalse(
                    setDeviceOwner(
                            MANAGED_PROFILE_PKG + "/" + MANAGED_PROFILE_ADMIN,
                            mDeviceOwnerUserId,
                            /*expectFailure*/ true));
        } finally {
            // Remove the device owner in case the test fails.
            removeAdmin(MANAGED_PROFILE_PKG + "/" + MANAGED_PROFILE_ADMIN, mDeviceOwnerUserId);
            getDevice().uninstallPackage(MANAGED_PROFILE_PKG);
        }
    }

    // Execute HardwarePropertiesManagerTest as a device owner.
    @Test
    public void testHardwarePropertiesManagerAsDeviceOwner() throws Exception {
        executeDeviceOwnerTestMethod(".HardwarePropertiesManagerTest",
                "testHardwarePropertiesManager");
    }

    // Execute VrTemperatureTest as a device owner.
    @Test
    public void testVrTemperaturesAsDeviceOwner() throws Exception {
        executeDeviceOwnerTestMethod(".VrTemperatureTest", "testVrTemperatures");
    }

    @Test
    public void testIsManagedDeviceProvisioningAllowed() throws Exception {
        // This case runs when DO is provisioned
        // mHasFeature == true and provisioned, can't provision DO again.
        executeDeviceOwnerTestMethod(".PreDeviceOwnerTest", "testIsProvisioningAllowedFalse");
    }

    @FlakyTest(bugId = 137096267)
    @Test
    public void testAdminActionBookkeeping() throws Exception {
        if (isHeadlessSystemUserMode()) {
            // TODO(b/176993670):ALLOW_TEST_API_ACCESS is needed by DevicePolicyManagerWrapper to
            // access test apis
            allowTestApiAccess(DEVICE_OWNER_PKG);
            // This test has to run as system user since the test will get KeyStore instance for
            // current user.
            executeDeviceOwnerTestMethod(".AdminActionBookkeepingTest",
                    "testGetPolicyInstalledCaCerts");
        } else {
            // This test will be skipped for headless system user mode since headless system user
            // does not have IME.
            executeDeviceOwnerTestMethod(".AdminActionBookkeepingTest",
                    "testGetPolicyInstalledCaCerts");
        }

        executeDeviceOwnerTestMethod(".AdminActionBookkeepingTest", "testRetrieveSecurityLogs");
        executeDeviceOwnerTestMethod(".AdminActionBookkeepingTest",
                "testGetLastNetworkLogRetrievalTime");
        executeDeviceOwnerTestMethod(".AdminActionBookkeepingTest",
                "testDeviceOwnerOrganizationName");
        executeDeviceOwnerTestMethod(".AdminActionBookkeepingTest", "testIsDeviceManaged");
    }

    @Test
    public void testBluetoothRestriction() throws Exception {
        executeDeviceOwnerTest("BluetoothRestrictionTest");
    }

    @Test
    public void testSetLocationEnabled() throws Exception {
        // Currently this method is only available for device owners, so on headless system user
        // it must run on system user.
        executeDeviceOwnerTestOnDeviceOwnerUser("SetLocationEnabledTest");
    }

    /**
     *  Only allow provisioning flow to be disabled if Android TV device
     */
    @Test
    public void testAllowProvisioningProperty() throws Exception {
        boolean isProvisioningAllowedForNormalUsers =
                getBooleanSystemProperty("ro.config.allowuserprovisioning", true);
        assertTrue(isProvisioningAllowedForNormalUsers || isTv());
    }

    /**
     * This test checks if a DO has set DISALLOW_FACTORY_RESET on the device, then a legacy device
     * admin can no longer call wipeData() to factory reset device.
     */
    @Test
    public void testDisallowFactoryReset() throws Exception {
        if (isHeadlessSystemUserMode()) {
            // Need to access dpm.getPolicyExemptApps() which is a TestApi.
            allowTestApiAccess(DEVICE_OWNER_PKG);
        }

        int adminVersion = 24;
        // TODO: this test should have been skipped on HSUM if the DO is set on affiliated mode, as
        // the legacy device admin app wouldn't be installed on system user in that case
        changeUserRestrictionOrFail("no_factory_reset", true, mDeviceOwnerUserId, DEVICE_OWNER_PKG);
        int adminUserId = mDeviceOwnerUserId;

        String deviceAdminPkg = DeviceAdminHelper.getDeviceAdminApkPackage(adminVersion);
        String deviceAdminReceiver = DeviceAdminHelper.getAdminReceiverComponent(adminVersion);
        try {
            installAppAsUser(DeviceAdminHelper.getDeviceAdminApkFileName(adminVersion),
                    adminUserId);
            setDeviceAdmin(deviceAdminReceiver, adminUserId);
            runDeviceTestsAsUser(
                    deviceAdminPkg,
                    DeviceAdminHelper.getDeviceAdminJavaPackage() + ".WipeDataTest",
                    "testWipeDataThrowsSecurityException", adminUserId);
        } finally {
            removeAdmin(deviceAdminReceiver, adminUserId);
            getDevice().uninstallPackage(deviceAdminPkg);
        }
    }

    @Test
    @AsbSecurityTest(cveBugId = 173421434)
    public void testDeviceOwnerCanGetDeviceIdentifiers() throws Exception {
        // The Device Owner should have access to all device identifiers.

        executeDeviceOwnerTestMethod(".DeviceIdentifiersTest",
                "testDeviceOwnerCanGetDeviceIdentifiersWithPermission");
    }

    @Test
    public void testPackageInstallCache() throws Exception {
        CompatibilityBuildHelper buildHelper = new CompatibilityBuildHelper(getBuild());
        final File apk = buildHelper.getTestFile(TEST_APP_APK);
        try {
            getDevice().uninstallPackage(TEST_APP_PKG);
            assertTrue(getDevice().pushFile(apk, TEST_APP_LOCATION + apk.getName()));

            // Install the package in primary user
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG, ".PackageInstallTest", "testPackageInstall",
                    mDeviceOwnerUserId);
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG, ".PackageInstallTest", "testKeepPackageCache",
                    mDeviceOwnerUserId);

            // Remove the package in primary user
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG, ".PackageInstallTest", "testPackageUninstall",
                    mDeviceOwnerUserId);

            // Should be able to enable the cached package in primary user
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG,
                    ".PackageInstallTest",
                    "testInstallExistingPackage",
                    mDeviceOwnerUserId);
        } finally {
            String command = "rm " + TEST_APP_LOCATION + apk.getName();
            getDevice().executeShellCommand(command);
            getDevice().uninstallPackage(TEST_APP_PKG);
        }
    }

    @LargeTest
    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testPackageInstallCache_multiUser() throws Exception {
        assumeCanCreateAdditionalSecondaryUsers(1);

        final int userId = createAffiliatedSecondaryUser();
        CompatibilityBuildHelper buildHelper = new CompatibilityBuildHelper(getBuild());
        final File apk = buildHelper.getTestFile(TEST_APP_APK);
        try {
            getDevice().uninstallPackage(TEST_APP_PKG);
            assertTrue(getDevice().pushFile(apk, TEST_APP_LOCATION + apk.getName()));

            // Install the package in primary user
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG, ".PackageInstallTest", "testPackageInstall",
                    mDeviceOwnerUserId);

            // Should be able to enable the package in secondary user
            runDeviceTestsAsUser(DEVICE_OWNER_PKG, ".PackageInstallTest",
                    "testInstallExistingPackage", userId);

            // Remove the package in both user
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG, ".PackageInstallTest", "testPackageUninstall",
                    mDeviceOwnerUserId);
            runDeviceTestsAsUser(DEVICE_OWNER_PKG, ".PackageInstallTest",
                    "testPackageUninstall", userId);

            // Install the package in secondary user
            runDeviceTestsAsUser(DEVICE_OWNER_PKG, ".PackageInstallTest",
                    "testPackageInstall", userId);

            // Should be able to enable the package in primary user
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG,
                    ".PackageInstallTest",
                    "testInstallExistingPackage",
                    mDeviceOwnerUserId);

            // Keep the package in cache
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG, ".PackageInstallTest", "testKeepPackageCache",
                    mDeviceOwnerUserId);

            // Remove the package in both user
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG, ".PackageInstallTest", "testPackageUninstall",
                    mDeviceOwnerUserId);
            runDeviceTestsAsUser(DEVICE_OWNER_PKG, ".PackageInstallTest",
                    "testPackageUninstall", userId);

            // Should be able to enable the cached package in both users
            runDeviceTestsAsUser(DEVICE_OWNER_PKG, ".PackageInstallTest",
                    "testInstallExistingPackage", userId);
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG,
                    ".PackageInstallTest",
                    "testInstallExistingPackage",
                    mDeviceOwnerUserId);
        } finally {
            String command = "rm " + TEST_APP_LOCATION + apk.getName();
            getDevice().executeShellCommand(command);
            getDevice().uninstallPackage(TEST_APP_PKG);
        }
    }

    @Test
    public void testSensorToggleRestriction() throws Exception {
        executeDeviceOwnerTest("SensorToggleRestrictionTest");
    }

    @Test
    public void testOverrideApn() throws Exception {
        assumeHasTelephonyFeature();

        executeDeviceOwnerTest("OverrideApnTest");
    }

    @FlakyTest(bugId = 134487729)
    @Test
    public void testPrivateDnsPolicy() throws Exception {
        executeDeviceOwnerTest("PrivateDnsPolicyTest");
    }

    @Test
    public void testSetUserControlDisabledPackages_singleUser_reboot_verifyPackageNotStopped()
            throws Exception {
        try {
            installAppAsUser(SIMPLE_APP_APK, mDeviceOwnerUserId);
            startProtectedPackage(mDeviceOwnerUserId);
            // Set the package under test as a protected package.
            executeDeviceOwnerTestMethod(".UserControlDisabledPackagesTest",
                    "testSetUserControlDisabledPackages");

            // Reboot and verify protected packages are persisted
            rebootAndWaitUntilReady();

            // The simple app package seems to be set into stopped state on reboot.
            // Launch the activity again to get it out of stopped state on the primary user.
            startProtectedPackage(mDeviceOwnerUserId);
            // Try to force-stop the package under test on the primary user.
            tryForceStoppingProtectedPackage(mDeviceOwnerUserId, /* canUserStopPackage= */ false);
        } finally {
            // Clear the protected packages so that the package under test can be force-stopped.
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG,
                    ".UserControlDisabledPackagesTest",
                    "testClearSetUserControlDisabledPackages",
                    mDeviceOwnerUserId);
            tryForceStoppingProtectedPackage(mDeviceOwnerUserId, /* canUserStopPackage= */ true);

            // Removal of the installed simple app on the primary user is done in tear down.
        }
    }

    @Test
    public void testSetUserControlDisabledPackages_singleUser_reboot_verifyPackageNotFgsStopped()
            throws Exception {
        try {
            installAppAsUser(SIMPLE_APP_APK, mDeviceOwnerUserId);
            startProtectedPackage(mDeviceOwnerUserId);
            // Set the package under test as a protected package.
            executeDeviceOwnerTestMethod(".UserControlDisabledPackagesTest",
                    "testSetUserControlDisabledPackages");

            // Reboot and verify protected packages are persisted
            rebootAndWaitUntilReady();

            // The simple app package seems to be set into stopped state on reboot.
            // Launch the activity again to get it out of stopped state on the primary user.
            startProtectedPackage(mDeviceOwnerUserId);
            // Try to task-manager stop the package under test on the primary user.
            tryFgsStoppingProtectedPackage(mDeviceOwnerUserId, /* canUserStopPackage= */ false);
        } finally {
            // Clear the protected packages so that the package under test can be stopped.
            runDeviceTestsAsUser(
                    DEVICE_OWNER_PKG,
                    ".UserControlDisabledPackagesTest",
                    "testClearSetUserControlDisabledPackages",
                    mDeviceOwnerUserId);
            tryFgsStoppingProtectedPackage(mDeviceOwnerUserId, /* canUserStopPackage= */ true);

            // Removal of the installed simple app on the primary user is done in tear down.
        }
    }

    @Test
    @Ignore("b/230738884")
    public void testSetUserControlDisabledPackages_multiUser_reboot_verifyPackageNotStopped()
            throws Exception {
        assumeCanCreateAdditionalSecondaryUsers(1);
        final int userId = createUser();

        String stopBgUsersOnSwitchValue = getStopBgUsersOnSwitchProperty();
        try {
            // Set it to zero otherwise test will crash on automotive when switching users
            setStopBgUsersOnSwitchProperty("0");
            try {
                installAppAsUser(SIMPLE_APP_APK, userId);
                switchUser(userId);
                startProtectedPackage(userId);
                // Set the package under test as a protected package.
                runDeviceTestsAsUser(
                        DEVICE_OWNER_PKG,
                        ".UserControlDisabledPackagesTest",
                        "testSetUserControlDisabledPackages",
                        mDeviceOwnerUserId);

                // Reboot and verify protected packages are persisted.
                CLog.i("Reboot");
                rebootAndWaitUntilReady();
                CLog.i("Device is ready");

                if (isHeadlessSystemUserMode()) {
                    // Device stars on last user, so we need to explicitly start the user running
                    // the tests
                    startUser(mDeviceOwnerUserId);
                } else {
                    // Device starts on the primary user and not on the last user (i.e. the created
                    // user) before the reboot occurred.
                    switchUser(userId);
                }

                // The simple app package seems to be set into stopped state on reboot.
                // Launch the activity again to get it out of stopped state for the created user.
                startProtectedPackage(userId);
                // Try to force-stop the package under test on the created user.
                tryForceStoppingProtectedPackage(userId, /* canUserStopPackage= */ false);
            } finally {
                // Clear the protected packages so that the package under test can be force-stopped.
                runDeviceTestsAsUser(
                        DEVICE_OWNER_PKG,
                        ".UserControlDisabledPackagesTest",
                        "testClearSetUserControlDisabledPackages",
                        mDeviceOwnerUserId);
                tryForceStoppingProtectedPackage(userId, /* canUserStopPackage= */ true);

                // Removal of the created user and the installed simple app on the created user are
                // done in tear down.
            }
        } finally {
            setStopBgUsersOnSwitchProperty(stopBgUsersOnSwitchValue);
        }
    }

    @Test
    @Ignore("b/204508654")
    public void testSetUserControlDisabledPackages_multiUser_reboot_verifyPackageNotFgsStopped()
            throws Exception {
        assumeCanCreateAdditionalSecondaryUsers(1);
        final int userId = createUser();

        String stopBgUsersOnSwitchValue = getStopBgUsersOnSwitchProperty();
        try {
            // Set it to zero otherwise test will crash on automotive when switching users
            setStopBgUsersOnSwitchProperty("0");
            try {
                installAppAsUser(SIMPLE_APP_APK, userId);
                switchUser(userId);
                startProtectedPackage(userId);
                // Set the package under test as a protected package.
                runDeviceTestsAsUser(
                        DEVICE_OWNER_PKG,
                        ".UserControlDisabledPackagesTest",
                        "testSetUserControlDisabledPackages",
                        mDeviceOwnerUserId);

                // Reboot and verify protected packages are persisted.
                CLog.i("Reboot");
                rebootAndWaitUntilReady();
                CLog.i("Device is ready");

                if (isHeadlessSystemUserMode()) {
                    // Device stars on last user, so we need to explicitly start the user running
                    // the tests
                    startUser(mDeviceOwnerUserId);
                } else {
                    // Device starts on the primary user and not on the last user (i.e. the created
                    // user) before the reboot occurred.
                    switchUser(userId);
                }

                // The simple app package seems to be set into stopped state on reboot.
                // Launch the activity again to get it out of stopped state for the created user.
                startProtectedPackage(userId);
                // Try to force-stop the package under test on the created user.
                tryFgsStoppingProtectedPackage(userId, /* canUserStopPackage= */ false);
            } finally {
                // Clear the protected packages so that the package under test can be force-stopped.
                runDeviceTestsAsUser(
                        DEVICE_OWNER_PKG,
                        ".UserControlDisabledPackagesTest",
                        "testClearSetUserControlDisabledPackages",
                        mDeviceOwnerUserId);
                tryFgsStoppingProtectedPackage(userId, /* canUserStopPackage= */ true);

                // Removal of the created user and the installed simple app on the created user are
                // done in tear down.
            }
        } finally {
            setStopBgUsersOnSwitchProperty(stopBgUsersOnSwitchValue);
        }
    }

    /**
     * Helper when testing {@link DevicePolicyManager#setUserControlDisabledPackages} API that
     * starts the activity for the package that is under test for a given user.
     * @param userId The user Id to start the package for
     */
    private void startProtectedPackage(int userId) throws Exception {
        // Launch the app once before starting the test.
        startActivityAsUser(userId, SIMPLE_APP_PKG, SIMPLE_APP_ACTIVITY);
        executeDeviceOwnerTestMethod(".UserControlDisabledPackagesTest", "testLaunchActivity");
    }

    /**
     * Helper when testing {@link DevicePolicyManager#setUserControlDisabledPackages} API that
     * attempts to force-stop the protected package under test for a given user.
     * @param userId The user Id to stop the package for
     * @param canUserStopPackage Whether the user can force stop the protected package
     */
    private void tryForceStoppingProtectedPackage(int userId, boolean canUserStopPackage)
            throws Exception {
        forceStopPackageForUser(SIMPLE_APP_PKG, userId);
        if (canUserStopPackage) {
            executeDeviceOwnerTestMethod(".UserControlDisabledPackagesTest",
                    "testForceStopWithUserControlEnabled");
        } else {
            executeDeviceOwnerTestMethod(".UserControlDisabledPackagesTest",
                    "testForceStopWithUserControlDisabled");
        }
    }

    /**
     * Helper when testing {@link DevicePolicyManager#setUserControlDisabledPackages} API that
     * attempts to apply the "task-manager" FGS stop operation to the protected package under test
     * for a given user.
     * @param userId The user Id to stop the package for
     * @param canUserStopPackage Whether the user should be able to stop the app
     */
    private void tryFgsStoppingProtectedPackage(int userId, boolean canUserStopPackage)
            throws Exception {
        tryWaitForSuccess(
                () -> !executeShellCommand(String.format("pidof %s", SIMPLE_APP_PKG)).trim().isEmpty(),
                "Failed to get PID for " + SIMPLE_APP_PKG,
                FGS_STOP_PACKAGE_WAIT_TIMEOUT_MILLIS);
        String pid = executeShellCommand(String.format("pidof %s", SIMPLE_APP_PKG)).trim();
        fgsStopPackageForUser(SIMPLE_APP_PKG, userId);
        if (canUserStopPackage) {
            executeDeviceTestMethod(".UserControlDisabledPackagesTest",
                    "testFgsStopWithUserControlEnabled",
                     Collections.singletonMap(ARG_PID_BEFORE_STOP, pid));
        } else {
            executeDeviceTestMethod(".UserControlDisabledPackagesTest",
                    "testFgsStopWithUserControlDisabled",
                     Collections.singletonMap(ARG_PID_BEFORE_STOP, pid));
        }
    }

    @Test
    public void testDevicePolicySafetyCheckerIntegration_allOperations() throws Exception {
        executeDeviceOwnerTestMethod(".DevicePolicySafetyCheckerIntegrationTest",
                "testAllOperations");
    }

    @Test
    public void testDevicePolicySafetyCheckerIntegration_unsafeStateException() throws Exception {
        executeDeviceOwnerTestMethod(".DevicePolicySafetyCheckerIntegrationTest",
                "testUnsafeStateException");
    }

    @Test
    public void testDevicePolicySafetyCheckerIntegration_onOperationSafetyStateChanged()
            throws Exception {
        executeDeviceOwnerTestMethod(".DevicePolicySafetyCheckerIntegrationTest",
                "testOnOperationSafetyStateChanged");
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testListForegroundAffiliatedUsers_notDeviceOwner() throws Exception {
        removeDeviceOwner();

        executeDeviceOwnerTestMethod(".PreDeviceOwnerTest",
                "testListForegroundAffiliatedUsers_notDeviceOwner");
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testListForegroundAffiliatedUsers_onlyForegroundUser() throws Exception {
        executeDeviceOwnerTestMethod(".ListForegroundAffiliatedUsersTest",
                "testListForegroundAffiliatedUsers_onlyForegroundUser");
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testListForegroundAffiliatedUsers_onlyForegroundUserCalledByDeviceOwner()
            throws Exception {
        assumeHeadlessSystemUserMode("redundant, same as "
                + "testListForegroundAffiliatedUsers_onlyForegroundUser");

        // Must temporarily revoke permission to make sure internal checks are allowing it to be
        // called by profile owner
        revokePermission(DEVICE_OWNER_PKG, PERMISSION_INTERACT_ACROSS_USERS, mDeviceOwnerUserId);

        try {
            executeDeviceOwnerTestMethod(".ListForegroundAffiliatedUsersTest",
                    "testListForegroundAffiliatedUsers_onlyForegroundUser");
        } finally {
            grantPermission(DEVICE_OWNER_PKG, PERMISSION_INTERACT_ACROSS_USERS, mDeviceOwnerUserId,
                    /* reason= */ null);
        }
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testListForegroundAffiliatedUsers_extraUser() throws Exception {
        assumeCanCreateAdditionalSecondaryUsers(1);
        createAffiliatedSecondaryUser();

        executeDeviceOwnerTestMethod(".ListForegroundAffiliatedUsersTest",
                "testListForegroundAffiliatedUsers_onlyForegroundUser");
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testListForegroundAffiliatedUsers_notAffiliated() throws Exception {
        assumeCanCreateAdditionalSecondaryUsers(1);
        int userId = createUser();
        switchUser(userId);

        executeListForegroundAffiliatedUsersTest("testListForegroundAffiliatedUsers_empty");
    }

    @Test
    @IgnoreOnHeadlessSystemUserMode(reason = "CreateAndManageUsers is blocked on headless single "
            + "user mode")
    public void testListForegroundAffiliatedUsers_affiliated() throws Exception {
        assumeCanCreateAdditionalSecondaryUsers(1);
        int userId = createAffiliatedSecondaryUser();
        switchUser(userId);

        executeListForegroundAffiliatedUsersTest(
                "testListForegroundAffiliatedUsers_onlyForegroundUser");
    }

    @Test
    public void testWifiNetworkConfigurationWithoutFineLocationPermission() throws Exception {
        executeShellCommand(
                "pm revoke --user %d %s android.permission.ACCESS_FINE_LOCATION",
                mDeviceOwnerUserId, DEVICE_OWNER_PKG);

        executeDeviceOwnerTest("WifiNetworkConfigurationWithoutFineLocationPermissionTest");
    }

    @LargeTest
    @Test
    public void testLockTaskAfterReboot() throws Exception {
        assumeFalse(
                "Automotive's split screen multi-tasking does not support Lock Task Mode",
                hasDeviceFeature(FEATURE_AUTOMOTIVE_SPLITSCREEN_MULTITASKING));
        try {
            // Skip this test on TV
            assumeFalse("Test does not apply to TV", isTv());

            installAppAsUser(LOCK_TASK_APP_APK, mDeviceOwnerUserId);
            // Just start kiosk mode
            executeDeviceOwnerTestMethod(".LockTaskHostDrivenTest", "testStartLockTask");

            // Reboot while in kiosk mode and then unlock the device
            rebootAndWaitUntilReady();

            // Wait for the lock task activity to start and enter lock task mode following reboot.
            executeDeviceOwnerTestMethod(".LockTaskHostDrivenTest", "testLockTaskIsActive");

            // Verify that the lock task isn't interrupted by HOME button.
            executeShellCommand("input keyevent KEYCODE_HOME");
            executeDeviceOwnerTestMethod(".LockTaskHostDrivenTest", "testLockTaskIsActive");

            // Verify that the lock task isn't interrupted by MENU/recents button.
            executeShellCommand("input keyevent KEYCODE_MENU");
            executeDeviceOwnerTestMethod(".LockTaskHostDrivenTest", "testLockTaskIsActive");

            // Verify that the lock task isn't interrupted by BACK button.
            executeShellCommand("input keyevent KEYCODE_BACK");
            executeDeviceOwnerTestMethod(".LockTaskHostDrivenTest", "testLockTaskIsActive");

            // Verify that the lock task isn't interrupted by an attempt to launch settings.
            executeShellCommand("am start -a android.settings.SETTINGS");
            executeDeviceOwnerTestMethod(".LockTaskHostDrivenTest", "testLockTaskIsActive");
        } finally {
            executeDeviceOwnerTestMethod(".LockTaskHostDrivenTest",
                    "testCleanupLockTask_noAsserts");
            getDevice().uninstallPackage(LOCK_TASK_APP_PKG);
            executeShellCommand("input keyevent KEYCODE_HOME");
        }
    }

    /** Install a package and wait for system to stop all processes for this package. */
    private void installAppAndWaitForKill(String apkName, String packageName, int userId)
            throws Exception {
        // Record time in seconds from epoch to read only the most recent lines in logcat.
        // Fractional digits are appended such that logcat interprets -T argument to mean starting
        // time rather than number of last messages.
        String lastLogTimestamp = getDevice().executeShellCommand("date +%s").trim() + ".000";

        installAppAsUser(apkName, userId);

        // Log message emitted when force stopping a package following install looks like this:
        // "Force stopping <PACKAGE_NAME> appid=<NUMBER> user=<USER_ID>: installPackageLI"
        // USER_ID can be -1 (all users) or the specific userId.
        String regex =
                "Force stopping %s appid=\\d+ user=(-1|%d): installPackageLI"
                        .formatted(packageName, userId);
        Predicate<String> predicate = Pattern.compile(regex).asPredicate();

        CLog.i("Waiting for %s to be stopped in user %d after install", packageName, userId);

        long deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() <= deadlineNs) {
            // Retrieve recent logcat messages.
            String logcatOutput =
                    getDevice()
                            .executeShellCommand(
                                    "logcat -t %s -v epoch -b system".formatted(lastLogTimestamp));
            List<String> logLines = logcatOutput
                    .lines()
                    .filter(l -> !l.startsWith("-")) // Filter out "beginning of system" lines.
                    .toList();
            if (!logLines.isEmpty()) {
                if (logLines.stream().anyMatch(predicate)) {
                    CLog.i("Processes were stopped following installation");
                    return;
                } else {
                    // Update last log timestamp so that we only read newer messages next time.
                    lastLogTimestamp = new StringTokenizer(logLines.getLast()).nextToken();
                    CLog.i("Last timestamp updated to %s".formatted(lastLogTimestamp));
                }
            }
            RunUtil.getDefault().sleep(200);
        }
        CLog.e("Failed to find matching log message: " + regex);
    }

    private int createAffiliatedSecondaryUser() throws Exception {
        final int userId = createUser();
        installAppAsUser(INTENT_RECEIVER_APK, userId);
        // For headless system user mode, after DO is setup, PO is already
        // set on the secondary user. Meanwhile, it requires additional permission while
        // using DevicePolicyManagerWrapper while using DPM APIs from secondary user.
        if (!isHeadlessSystemUserMode()) {
            // Wait for processes to get killed, so that it doesn't happen during tests.
            installAppAndWaitForKill(DEVICE_OWNER_APK, DEVICE_OWNER_PKG, userId);
            setProfileOwnerOrFail(DEVICE_OWNER_COMPONENT, userId);
        } else {
            grantDpmWrapperPermissions(DEVICE_OWNER_PKG, userId);
        }
        wakeupAndDismissKeyguard();

        // Setting the same affiliation ids on both users
        CLog.d(
                "createAffiliatedSecondaryUser(): deviceOwnerId="
                        + mDeviceOwnerUserId
                        + ", primaryUserId="
                        + mDeviceOwnerUserId
                        + ", newUserId="
                        + userId);
        affiliateUsers(DEVICE_OWNER_PKG, mDeviceOwnerUserId, userId);

        return userId;
    }

    private void executeDeviceTestMethod(String className, String testName,
            Map<String, String> params) throws Exception {
        runDeviceTestsAsUser(DEVICE_OWNER_PKG, className, testName,
                /* deviceOwnerUserId */ mDeviceOwnerUserId, params);
    }

    private void executeCreateAndManageUserTest(String testMethod) throws Exception {
        // These test must be run on device owner user, as it's the only user that's guaranteed  to
        // be always running (otherwise, the test case would crash on headless system user mode if
        // the current user is switched out)
        // NOTE: there's a setStopBgUsersOnSwitchProperty() method now that would avoid the crash,
        // but it's not worth to change these tests as they will be migrated to the new infra
        executeDeviceOwnerTestMethod(".CreateAndManageUserTest", testMethod);
    }

    private void executeListForegroundAffiliatedUsersTest(String testMethod) throws Exception {
        // These test must be run on device owner user, as it's the only user that's guaranteed  to
        // be always running (otherwise, the test case would crash on headless system user mode if
        // the current user is switched out)
        // NOTE: there's a setStopBgUsersOnSwitchProperty() method now that would avoid the crash,
        // but it's not worth to change these tests as they will be migrated to the new infra
        executeDeviceOwnerTestMethod(".ListForegroundAffiliatedUsersTest", testMethod);
    }

    private void assertNewUserStopped() throws Exception {
        List<Integer> newUsers = getUsersCreatedByTests();
        assertEquals(1, newUsers.size());
        int newUserId = newUsers.get(0);

        assertFalse(getDevice().isUserRunning(newUserId));
    }
}
