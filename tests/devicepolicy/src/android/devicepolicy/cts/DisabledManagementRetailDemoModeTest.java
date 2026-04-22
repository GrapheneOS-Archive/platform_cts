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

import com.android.bedstead.harrier.BedsteadJUnit4;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.harrier.annotations.Postsubmit;
import com.android.bedstead.harrier.annotations.RequireDoesNotHaveFeature;
import com.android.bedstead.nene.TestApis;
import com.android.bedstead.nene.users.UserReference;
import com.android.bedstead.permissions.CommonPermissions;
import com.android.bedstead.permissions.annotations.EnsureHasPermission;
import com.android.bedstead.testapp.TestApp;
import com.android.bedstead.testapp.TestAppProvider;
import com.android.compatibility.common.util.ApiTest;
import com.android.internal.R;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Tests that should be validating the behavior of the retail mode package when the device
 * management feature is disabled.
 */
@RunWith(BedsteadJUnit4.class)
public final class DisabledManagementRetailDemoModeTest {
    @ClassRule @Rule public static final DeviceState sDeviceState = new DeviceState();

    private static final Context sContext = TestApis.context().instrumentedContext();
    private static final DevicePolicyManager sDevicePolicyManager =
            sContext.getSystemService(DevicePolicyManager.class);
    private static final TestAppProvider sTestAppProvider = new TestAppProvider();

    private static final String MANAGE_DEVICE_ADMINS = "android.permission.MANAGE_DEVICE_ADMINS";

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
        String receiver = ".DeviceAdminReceiver";
        PackageInfo pkgInfo =
                sContext.getPackageManager().getPackageInfo(mPkg, PackageManager.GET_RECEIVERS);
        for (ActivityInfo activityInfo : pkgInfo.receivers) {
            if (activityInfo != null && activityInfo.name.contains(receiver)) {
                receiver = activityInfo.name;
                break;
            }
        }
        mAdminComponent = new ComponentName(mPkg, receiver);

        // For multi-user space enable the retail demo pkg to all the users to set as active admin.
        for (UserReference user : TestApis.users().all()) {
            TestApis.packages().find(mPkg).enable(user);
        }
    }

    @Postsubmit(reason = "new test")
    @RequireDoesNotHaveFeature(PackageManager.FEATURE_DEVICE_ADMIN)
    @EnsureHasPermission({CommonPermissions.MANAGE_PROFILE_AND_DEVICE_OWNERS, MANAGE_DEVICE_ADMINS})
    @RequiresFlagsEnabled({
        Flags.FLAG_REMOVE_DEVICE_ADMIN_FEATURE_CHECKS,
        "android.app.admin.flags.force_remove_admin_skip_feature_check_for_retail_demo"
    })
    @Test
    @ApiTest(apis = "android.app.admin.DevicePolicyManager#setActiveAdmin")
    public void testSetActiveAdmin_disabledDeviceManagementInDemoMode_success() {
        // Set the Retail demo app component as the active device admin.
        sDevicePolicyManager.setActiveAdmin(mAdminComponent, false);

        assertTrue(
                "Expected admin component to be active, but it was not found in active admins",
                sDevicePolicyManager.getActiveAdmins().contains(mAdminComponent));

        // Removing the active admin set on the Retaildemo app.
        sDevicePolicyManager.forceRemoveActiveAdmin(mAdminComponent, UserHandle.getCallingUserId());
    }
}
