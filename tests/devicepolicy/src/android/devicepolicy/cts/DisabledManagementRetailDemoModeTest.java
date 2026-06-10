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

package android.devicepolicy.cts;

import static com.android.bedstead.permissions.CommonPermissions.MANAGE_PROFILE_AND_DEVICE_OWNERS;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.admin.DevicePolicyManager;
import android.app.admin.flags.Flags;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.UserHandle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.util.Log;

import com.android.bedstead.enterprise.annotations.EnsureHasNoDeviceOwner;
import com.android.bedstead.enterprise.annotations.EnsureHasNoProfileOwner;
import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.harrier.annotations.RequireDoesNotHaveFeature;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.devicepolicy.DeviceOwner;
import com.android.bedstead.nene.devicepolicy.ProfileOwner;
import com.android.bedstead.nene.users.UserReference;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.bedstead.testapp.TestApp;
import com.android.bedstead.testapp.TestAppProvider;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.PollingCheck;
import com.android.internal.R;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests that should be validating the behavior of the retail mode package when the device
 * management feature is disabled.
 */
@RunWith(BedsteadJUnit4.class)
public final class DisabledManagementRetailDemoModeTest {
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final String TAG = DisabledManagementRetailDemoModeTest.class.getSimpleName();
    private static final Context sContext = TestApis.context().instrumentedContext();
    private static final DevicePolicyManager sDevicePolicyManager =
            sContext.getSystemService(DevicePolicyManager.class);
    private static final TestAppProvider sTestAppProvider = new TestAppProvider();

    private static final String MANAGE_DEVICE_ADMINS = "android.permission.MANAGE_DEVICE_ADMINS";
    private static final String INTERACT_ACROSS_USERS = "android.permission.INTERACT_ACROSS_USERS";
    private static final String QUERY_USERS = "android.permission.QUERY_USERS";

    private static String sReceiver = ".DeviceAdminReceiver";

    private ComponentName mAdminComponent;
    private String mPkg;

    @Before
    public void setUp() throws Exception {
        // Retrieve the configured retail demo package name.
        mPkg = sContext.getString(R.string.config_retailDemoPackage);
        assumeTrue("Test requires a valid package", mPkg != null && !mPkg.isEmpty());

        TestApp testApp = sTestAppProvider.query().wherePackageName().isEqualTo(mPkg).get();
        testApp.install(TestApis.users().instrumented());

        // Identifying the DeviceAdminReceiver declared under the Test app.
        PackageInfo pkgInfo =
                sContext.getPackageManager().getPackageInfo(mPkg, PackageManager.GET_RECEIVERS);
        for (ActivityInfo activityInfo : pkgInfo.receivers) {
            if (activityInfo != null && activityInfo.name.contains(sReceiver)) {
                sReceiver = activityInfo.name;
                break;
            }
        }
        mAdminComponent = new ComponentName(mPkg, sReceiver);

        // For multi-user space enable the retail demo pkg to all the users to set as active admin.
        for (UserReference user : TestApis.users().all()) {
            TestApis.packages().find(mPkg).enable(user);
        }
    }

    @Postsubmit(reason = "new test")
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @RequiresFlagsEnabled(Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS)
    @EnsureHasPermission(MANAGE_PROFILE_AND_DEVICE_OWNERS)
    @Test
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#checkProvisioningPrecondition")
    public void testCheckProvisioningPreCondition_success() throws Exception {
        List<UserReference> allUsers = new ArrayList<>(TestApis.users().all());
        Map<UserReference, Boolean> originalSetupCompleteMap = new HashMap<>();

        // Save original state.
        for (UserReference user : allUsers) {
            originalSetupCompleteMap.put(user, user.getSetupComplete());
        }
        try {
            // Mark all users as setup incomplete.
            for (UserReference user : allUsers) {
                user.setSetupComplete(false);
            }
            // Checks if the RetailDemo package meets the preconditions to initiate provisioning.
            int provisionStatus =
                    sDevicePolicyManager.checkProvisioningPrecondition(
                            DevicePolicyManager.ACTION_PROVISION_MANAGED_DEVICE, mPkg);

            assertTrue(
                    String.format(
                            "Expected provisioning to be allowed (0:STATUS_OK) but found %s",
                            provisionStatus),
                    provisionStatus == DevicePolicyManager.STATUS_OK);
        } finally {
            for (UserReference user : allUsers) {
                Boolean originalState = originalSetupCompleteMap.get(user);
                if (originalState != null) {
                    try {
                        user.setSetupComplete(originalState);
                    } catch (RuntimeException e) {
                        Log.e(TAG, "Failed to restore setup complete state for user: " + user, e);
                    }
                }
            }
        }
    }

    @Postsubmit(reason = "new test")
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasPermission({MANAGE_PROFILE_AND_DEVICE_OWNERS, MANAGE_DEVICE_ADMINS})
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        Flags.FLAG_FORCE_REMOVE_ADMIN_SKIP_FEATURE_CHECK_FOR_RETAIL_DEMO
    })
    @Test
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#setActiveAdmin",
                "android.app.admin.DevicePolicyManager#getActiveAdmins",
            })
    public void testSetActiveAdmin_success() {
        // Get the active admins.
        List<ComponentName> activeAdmins = sDevicePolicyManager.getActiveAdmins();

        // Initially admin list is expected to be empty.
        assertTrue(activeAdmins == null || activeAdmins.isEmpty());

        try {
            // Set the active device admin.
            sDevicePolicyManager.setActiveAdmin(mAdminComponent, false);

            // Get the active admins and validate it.
            activeAdmins = sDevicePolicyManager.getActiveAdmins();
            assertNotNull(activeAdmins);
            assertFalse(activeAdmins.isEmpty());
            assertTrue(activeAdmins.contains(mAdminComponent));
        } finally {
            // Removing the active admin set on the retail demo app.
            sDevicePolicyManager.forceRemoveActiveAdmin(
                    mAdminComponent, UserHandle.getCallingUserId());
            // Wait and check the active admin is removed.
            PollingCheck.waitFor(
                    5000,
                    () -> {
                        List<ComponentName> currentAdmins = sDevicePolicyManager.getActiveAdmins();
                        return currentAdmins == null || currentAdmins.isEmpty();
                    });
        }
    }

    @Postsubmit(reason = "new test")
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasNoProfileOwner
    @EnsureHasPermission({MANAGE_PROFILE_AND_DEVICE_OWNERS, MANAGE_DEVICE_ADMINS})
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        Flags.FLAG_FORCE_REMOVE_ADMIN_SKIP_FEATURE_CHECK_FOR_RETAIL_DEMO
    })
    @Test
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#setProfileOwner")
    public void testSetProfileOwner_success() throws Exception {
        try {
            // Set the Retail demo app component as the profile owner.
            setOwner(OwnerType.PROFILE);

            assertTrue(
                    "Profile owner should not be null",
                    TestApis.devicePolicy().getProfileOwner() != null);
            assertTrue(
                    "Retail demo package failed to be set as profile owner",
                    TestApis.devicePolicy().getProfileOwner().toString().contains(mPkg));
        } finally {
            // Remove the ProfileOwner set on the RetailDemo component.
            ProfileOwner profileOwner = TestApis.devicePolicy().getProfileOwner();
            if (profileOwner != null) {
                profileOwner.remove();
            }
        }
    }

    @Postsubmit(reason = "new test")
    @EnsureHasNoDeviceOwner
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasPermission({
        MANAGE_PROFILE_AND_DEVICE_OWNERS,
        MANAGE_DEVICE_ADMINS,
        INTERACT_ACROSS_USERS,
        QUERY_USERS
    })
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        Flags.FLAG_FORCE_REMOVE_ADMIN_SKIP_FEATURE_CHECK_FOR_RETAIL_DEMO
    })
    @Test
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#setDeviceOwner")
    public void testSetDeviceOwner_success() throws Exception {
        try {
            // Set the Retail demo app component as the device owner.
            setOwner(OwnerType.DEVICE);

            assertTrue(
                    "Device owner should not be null",
                    TestApis.devicePolicy().getDeviceOwner() != null);
            assertTrue(
                    "Retail demo package failed to be set as device owner",
                    TestApis.devicePolicy().getDeviceOwner().toString().contains(mPkg));
        } finally {
            // Remove the DeviceOwner set on the RetailDemo component.
            DeviceOwner deviceOwner = TestApis.devicePolicy().getDeviceOwner();
            if (deviceOwner != null) {
                deviceOwner.remove();
            }
        }
    }

    @Postsubmit(reason = "new test")
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasPermission({MANAGE_PROFILE_AND_DEVICE_OWNERS, MANAGE_DEVICE_ADMINS})
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        Flags.FLAG_FORCE_REMOVE_ADMIN_SKIP_FEATURE_CHECK_FOR_RETAIL_DEMO
    })
    @Test
    @ApiTest(
            apis = {
                "android.app.admin.DevicePolicyManager#isAdminActive",
                "android.app.admin.DevicePolicyManager#setActiveAdmin",
            })
    public void testIsAdminActive_success() throws Exception {
        // Verify that retail demo package is not registered as an active device admin.
        assertFalse(
                "Retail demo package should not be the active admin",
                sDevicePolicyManager.isAdminActive(mAdminComponent));

        try {
            // Set the active device admin.
            sDevicePolicyManager.setActiveAdmin(mAdminComponent, false);

            // Verify that retail demo package is registered as an active device admin.
            assertTrue(
                    "Retail demo package should be the active admin",
                    sDevicePolicyManager.isAdminActive(mAdminComponent));
        } finally {
            // Removing the active admin set on the retail demo app.
            sDevicePolicyManager.forceRemoveActiveAdmin(
                    mAdminComponent, UserHandle.getCallingUserId());
        }
    }

    @Postsubmit(reason = "new test")
    @EnsureHasNoDeviceOwner
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasPermission({
        MANAGE_PROFILE_AND_DEVICE_OWNERS,
        MANAGE_DEVICE_ADMINS,
        INTERACT_ACROSS_USERS,
        QUERY_USERS
    })
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        Flags.FLAG_FORCE_REMOVE_ADMIN_SKIP_FEATURE_CHECK_FOR_RETAIL_DEMO
    })
    @Test
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#getDeviceOwnerUserId")
    public void testGetDeviceOwnerUserId_success() throws Exception {
        try {
            // Set the Retail demo app component as the device owner.
            setOwner(OwnerType.DEVICE);

            assertTrue(
                    "Device Owner should not be a null",
                    TestApis.devicePolicy().getDeviceOwner() != null);

            // Verifies that the current calling user is the device owner.
            assertEquals(
                    sDevicePolicyManager.getDeviceOwnerUserId(), UserHandle.getCallingUserId());
        } finally {
            // Remove the device owner from retail demo package.
            DeviceOwner deviceOwner = TestApis.devicePolicy().getDeviceOwner();
            if (deviceOwner != null) {
                deviceOwner.remove();
            }
        }
    }

    @Postsubmit(reason = "new test")
    @EnsureHasNoDeviceOwner
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasPermission({
        MANAGE_PROFILE_AND_DEVICE_OWNERS,
        MANAGE_DEVICE_ADMINS,
        INTERACT_ACROSS_USERS,
        QUERY_USERS
    })
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        Flags.FLAG_FORCE_REMOVE_ADMIN_SKIP_FEATURE_CHECK_FOR_RETAIL_DEMO
    })
    @Test
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#getDeviceOwnerComponentOnCallingUser")
    public void testGetDeviceOwnerComponentOnUser_success() throws Exception {
        try {
            // Set the Retail demo app component as the device owner.
            setOwner(OwnerType.DEVICE);

            assertTrue(
                    "Device Owner should not be a null",
                    TestApis.devicePolicy().getDeviceOwner() != null);

            // Verify that the device owner set on the calling user is actually the retail demo.
            assertEquals(
                    sDevicePolicyManager.getDeviceOwnerComponentOnCallingUser(), mAdminComponent);
        } finally {
            DeviceOwner deviceOwner = TestApis.devicePolicy().getDeviceOwner();
            if (deviceOwner != null) {
                deviceOwner.remove();
            }
        }
    }

    @Postsubmit(reason = "new test")
    @EnsureHasNoDeviceOwner
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasPermission({
        MANAGE_PROFILE_AND_DEVICE_OWNERS,
        MANAGE_DEVICE_ADMINS,
        INTERACT_ACROSS_USERS,
        QUERY_USERS
    })
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        Flags.FLAG_FORCE_REMOVE_ADMIN_SKIP_FEATURE_CHECK_FOR_RETAIL_DEMO
    })
    @Test
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#getUserProvisioningState")
    public void testGetUserProvisioningState_success() throws Exception {
        // DUT is expected to be in an unmanaged state.
        assertProvisioningState(DevicePolicyManager.STATE_USER_UNMANAGED);

        try {
            // Set the Retail demo app component as the device owner.
            setOwner(OwnerType.DEVICE);

            assertTrue(
                    "Device Owner should not be a null",
                    TestApis.devicePolicy().getDeviceOwner() != null);

            // DUT is expected to be in the setup finalized state.
            assertProvisioningState(DevicePolicyManager.STATE_USER_SETUP_FINALIZED);
        } finally {
            // Remove the device owner from retail demo package.
            DeviceOwner deviceOwner = TestApis.devicePolicy().getDeviceOwner();
            if (deviceOwner != null) {
                deviceOwner.remove();
            }

            // DUT is expected to be in an unmanaged state at the end.
            assertProvisioningState(DevicePolicyManager.STATE_USER_UNMANAGED);
        }
    }

    @Postsubmit(reason = "new test")
    @EnsureHasNoDeviceOwner
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasPermission({
        MANAGE_PROFILE_AND_DEVICE_OWNERS,
        MANAGE_DEVICE_ADMINS,
        INTERACT_ACROSS_USERS,
        QUERY_USERS
    })
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        Flags.FLAG_FORCE_REMOVE_ADMIN_SKIP_FEATURE_CHECK_FOR_RETAIL_DEMO
    })
    @Test
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#setUserProvisioningState")
    public void testSetUserProvisioningState_success() throws Exception {
        try {
            // Set the Retail demo app component as the device owner.
            setOwner(OwnerType.DEVICE);

            assertTrue(
                    "Device Owner should not be a null",
                    TestApis.devicePolicy().getDeviceOwner() != null);

            // Set and verify the DUT in the setup complete state.
            sDevicePolicyManager.setUserProvisioningState(
                    DevicePolicyManager.STATE_USER_SETUP_COMPLETE, UserHandle.USER_SYSTEM);
            assertProvisioningState(DevicePolicyManager.STATE_USER_SETUP_COMPLETE);

            // Set and verify the DUT in the setup finalized state.
            sDevicePolicyManager.setUserProvisioningState(
                    DevicePolicyManager.STATE_USER_SETUP_FINALIZED, UserHandle.USER_SYSTEM);
            assertProvisioningState(DevicePolicyManager.STATE_USER_SETUP_FINALIZED);
        } finally {
            // Remove the device owner from retail demo package.
            DeviceOwner deviceOwner = TestApis.devicePolicy().getDeviceOwner();
            if (deviceOwner != null) {
                deviceOwner.remove();
            }
        }
    }

    @Postsubmit(reason = "new test")
    @EnsureHasNoDeviceOwner
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasPermission({
        MANAGE_PROFILE_AND_DEVICE_OWNERS,
        MANAGE_DEVICE_ADMINS,
        INTERACT_ACROSS_USERS,
        QUERY_USERS
    })
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        Flags.FLAG_FORCE_REMOVE_ADMIN_SKIP_FEATURE_CHECK_FOR_RETAIL_DEMO
    })
    @Test
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#isAffiliatedUser")
    public void testIsAffiliatedUser_success() throws Exception {
        assertFalse(
                "User should not be affiliated without a Device Owner",
                sDevicePolicyManager.isAffiliatedUser(UserHandle.getCallingUserId()));
        try {
            // Set the Retail demo app component as the DeviceOwner.
            setOwner(OwnerType.DEVICE);

            assertTrue(
                    "Device Owner should not be a null",
                    TestApis.devicePolicy().getDeviceOwner() != null);

            assertTrue(
                    "User should be affiliated when they have a Device Owner",
                    sDevicePolicyManager.isAffiliatedUser(UserHandle.getCallingUserId()));
        } finally {
            // Remove the device owner from retail demo package.
            DeviceOwner deviceOwner = TestApis.devicePolicy().getDeviceOwner();
            if (deviceOwner != null) {
                deviceOwner.remove();
            }
        }
    }

    /**
     * Sets the instrumented application as either a Profile Owner or a Device Owner on the current
     * instrumented user.
     *
     * <p>This method temporarily marks the user's setup as incomplete to allow the setting of a
     * device or profile owner. It first captures the current setup completion state, sets it to
     * {@code false}, and then proceeds to set the provided {@code mAdminComponent} as an active
     * admin. Depending on the {@code type} parameter, it will then call either {@link
     * android.app.admin.DevicePolicyManager#setProfileOwner(ComponentName, int)} or {@link
     * android.app.admin.DevicePolicyManager#setDeviceOwner(ComponentName, int)}. The original setup
     * completion state is guaranteed to be restored in a {@code finally} block, ensuring proper
     * cleanup even if an exception occurs.
     *
     * @param type The type of owner to set. Use {@link OwnerType#PROFILE} to set a Profile Owner,
     *     or {@link OwnerType#DEVICE} to set a Device Owner.
     */
    private void setOwner(OwnerType type) {
        UserReference user = TestApis.users().instrumented();

        // Capture the initial state.
        boolean initialSetupState = user.getSetupComplete();
        try {
            user.setSetupComplete(false);

            // Set the Retail demo app component as the active device admin.
            sDevicePolicyManager.setActiveAdmin(mAdminComponent, false);

            switch (type) {
                case PROFILE -> {
                    // Set the Retail demo app component as the profile owner.
                    sDevicePolicyManager.setProfileOwner(
                            mAdminComponent, TestApis.users().instrumented().id());
                }
                case DEVICE -> {
                    // Set the Retail demo app component as the device owner.
                    sDevicePolicyManager.setDeviceOwner(
                            mAdminComponent, TestApis.users().instrumented().id());
                }
                default -> throw new IllegalArgumentException("Unsupported OwnerType: " + type);
            }
        } finally {
            // Restore the initial state.
            user.setSetupComplete(initialSetupState);
        }
    }

    /**
     * Asserts that the current user provisioning state matches with the expected state.
     *
     * @param expectedState the expected provisioning state.
     */
    private void assertProvisioningState(int expectedState) {
        int provisionState = sDevicePolicyManager.getUserProvisioningState();
        assertTrue(
                String.format(
                        "Provisioning state is expected to be %s, but found %s",
                        expectedState, provisionState),
                provisionState == expectedState);
    }

    /** Enum representing the type of device policy owner. */
    enum OwnerType {
        PROFILE,
        DEVICE
    }
}
