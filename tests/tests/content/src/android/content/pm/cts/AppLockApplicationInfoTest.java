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

package android.content.pm.cts;

import static android.Manifest.permission.TEST_LOCK_APPS;
import static android.content.pm.cts.util.PackageTestUtils.APP_LOCK_SUPPORTED_APK;
import static android.content.pm.cts.util.PackageTestUtils.APP_LOCK_SUPPORTED_PACKAGE_NAME;
import static android.content.pm.cts.util.PackageTestUtils.installPackageScoped;
import static android.content.pm.cts.util.PackageTestUtils.installPackageScopedForUser;
import static android.content.pm.cts.util.PackageTestUtils.setHomeRoleHolderScoped;
import static android.content.pm.cts.util.PackageTestUtils.setLskfScoped;
import static android.security.Flags.FLAG_APP_LOCK_APIS;
import static android.security.Flags.FLAG_APP_LOCK_CORE;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.workProfile;
import static com.android.bedstead.multiuser.MultiUserDeviceStateExtensionsKt.secondaryUser;

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.cts.util.AppLockSupportRule;
import android.content.pm.cts.util.RequiresAppLockSupported;
import android.os.UserHandle;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.DisabledOnRavenwood;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.bedstead.enterprise.annotations.EnsureHasWorkProfile;
import com.android.bedstead.harrier.DeviceState;
import com.android.bedstead.multiuser.annotations.EnsureHasSecondaryUser;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.SystemUtil;

import org.junit.Before;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
@AppModeFull
public class AppLockApplicationInfoTest {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public final AppLockSupportRule mAppLockSupportRule = new AppLockSupportRule();

    @ClassRule
    @Rule
    public static final DeviceState sDeviceState = new DeviceState();

    private Context mContext;
    private PackageManager mPackageManager;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mPackageManager = mContext.getPackageManager();
    }

    private void uninstallPackageForUser(String packageName, int userId) {
        SystemUtil.runShellCommand("pm uninstall --user " + userId + " " + packageName);
    }

    private void installExistingPackageForUser(String packageName, int userId) {
        SystemUtil.runShellCommand("pm install-existing --user " + userId + " " + packageName);
    }

    @Test
    @EnsureHasWorkProfile
    @RequiresFlagsEnabled({FLAG_APP_LOCK_APIS, FLAG_APP_LOCK_CORE})
    @RequiresAppLockSupported
    @ApiTest(
            apis = {
                "android.content.pm.PackageManager#getApplicationInfoAsUser",
                "android.content.pm.PackageManager#GET_APP_LOCK_INFO",
            })
    public void testGetApplicationInfo_managedProfile_returnsIsAppLockSupportedFalse()
            throws Exception {
        final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        final PackageManager packageManager = context.getPackageManager();
        final UserHandle managedProfile = workProfile(sDeviceState).userHandle();

        try (AutoCloseable roleContext = setHomeRoleHolderScoped(context);
                AutoCloseable targetApp = installPackageScopedForUser(APP_LOCK_SUPPORTED_APK,
                        APP_LOCK_SUPPORTED_PACKAGE_NAME, managedProfile)) {
            final ApplicationInfo infoWithPermission =
                    packageManager.getApplicationInfoAsUser(
                            APP_LOCK_SUPPORTED_PACKAGE_NAME,
                            PackageManager.ApplicationInfoFlags.of(
                                    PackageManager.GET_APP_LOCK_INFO),
                            managedProfile.getIdentifier());

            assertThat(infoWithPermission.isAppLockSupported).isFalse();
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = PackageManager.class)
    @RequiresFlagsEnabled({FLAG_APP_LOCK_APIS, FLAG_APP_LOCK_CORE})
    @RequiresAppLockSupported
    @ApiTest(apis = {
        "android.content.pm.PackageManager#setPackageAppLockEnabled",
        "android.content.pm.ApplicationInfo#isAppLockEnabled"
    })
    public void reinstallApp_withAppLockEnabled_retainsAppLockState() throws Exception {
        try (AutoCloseable withLockAppsPermission = setHomeRoleHolderScoped(mContext);
                AutoCloseable lockScreen = setLskfScoped()) {

            // Install an app and enable App Lock.
            try (AutoCloseable installApp = installPackageScoped(APP_LOCK_SUPPORTED_APK,
                    APP_LOCK_SUPPORTED_PACKAGE_NAME)) {
                SystemUtil.runWithShellPermissionIdentity(() -> {
                    assertThat(mPackageManager.setPackageAppLockEnabled(
                            APP_LOCK_SUPPORTED_PACKAGE_NAME, /* enabled= */ true)).isTrue();
                }, TEST_LOCK_APPS);

                final ApplicationInfo info = mPackageManager.getApplicationInfo(
                        APP_LOCK_SUPPORTED_PACKAGE_NAME, PackageManager.ApplicationInfoFlags.of(
                                PackageManager.GET_APP_LOCK_INFO));

                assertThat(info.isAppLockEnabled).isTrue();
            } // The app is uninstalled here.

            // Reinstall the app for the primary user and verify that App Lock is still enabled.
            try (AutoCloseable reinstallApp = installPackageScoped(APP_LOCK_SUPPORTED_APK,
                    APP_LOCK_SUPPORTED_PACKAGE_NAME)) {
                final ApplicationInfo info = mPackageManager.getApplicationInfo(
                        APP_LOCK_SUPPORTED_PACKAGE_NAME, PackageManager.ApplicationInfoFlags.of(
                                PackageManager.GET_APP_LOCK_INFO));

                assertThat(info.isAppLockEnabled).isTrue();
            }
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = PackageManager.class)
    @RequiresFlagsEnabled({FLAG_APP_LOCK_APIS, FLAG_APP_LOCK_CORE})
    @RequiresAppLockSupported
    @ApiTest(apis = {
        "android.content.pm.PackageManager#setPackageAppLockEnabled",
        "android.content.pm.ApplicationInfo#isAppLockEnabled"
    })
    public void removeLskf_withAppLockEnabled_clearsAppLockState() throws Exception {
        try (AutoCloseable withLockAppsPermission = setHomeRoleHolderScoped(mContext)) {
            try (AutoCloseable lockScreen = setLskfScoped()) {
                // Install an app and enable App Lock.
                try (AutoCloseable installApp = installPackageScoped(APP_LOCK_SUPPORTED_APK,
                        APP_LOCK_SUPPORTED_PACKAGE_NAME)) {
                    SystemUtil.runWithShellPermissionIdentity(() -> {
                        assertThat(mPackageManager.setPackageAppLockEnabled(
                                APP_LOCK_SUPPORTED_PACKAGE_NAME, /* enabled= */ true)).isTrue();
                    }, TEST_LOCK_APPS);

                    final ApplicationInfo info = mPackageManager.getApplicationInfo(
                            APP_LOCK_SUPPORTED_PACKAGE_NAME, PackageManager.ApplicationInfoFlags.of(
                                    PackageManager.GET_APP_LOCK_INFO));

                    assertThat(info.isAppLockEnabled).isTrue();
                } // The app is uninstalled here.
            } // Screen lock is removed here.

            // Re-add screen lock and verify that App Lock is disabled after reinstall.
            try (AutoCloseable lockScreen = setLskfScoped();
                    AutoCloseable reinstallApp = installPackageScoped(APP_LOCK_SUPPORTED_APK,
                            APP_LOCK_SUPPORTED_PACKAGE_NAME)) {
                final ApplicationInfo info = mPackageManager.getApplicationInfo(
                        APP_LOCK_SUPPORTED_PACKAGE_NAME, PackageManager.ApplicationInfoFlags.of(
                                PackageManager.GET_APP_LOCK_INFO));

                assertThat(info.isAppLockEnabled).isFalse();
            }
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = PackageManager.class)
    @EnsureHasSecondaryUser
    @RequiresFlagsEnabled({FLAG_APP_LOCK_APIS, FLAG_APP_LOCK_CORE})
    @RequiresAppLockSupported
    @ApiTest(apis = {
        "android.content.pm.PackageManager#setPackageAppLockEnabled",
        "android.content.pm.ApplicationInfo#isAppLockEnabled"
    })
    public void reinstallAppMultiUser_withAppLockEnabled_retainsAppLockState() throws Exception {
        final int secondaryUserId = secondaryUser(sDeviceState).id();

        try (AutoCloseable primaryLskf = setLskfScoped();
                AutoCloseable primaryHomeRole = setHomeRoleHolderScoped(mContext);
                AutoCloseable primaryApp = installPackageScoped(APP_LOCK_SUPPORTED_APK,
                        APP_LOCK_SUPPORTED_PACKAGE_NAME)) {
            // Install the same app for the secondary user.
            installExistingPackageForUser(APP_LOCK_SUPPORTED_PACKAGE_NAME, secondaryUserId);

            // Enable App Lock for the app in primary user.
            SystemUtil.runWithShellPermissionIdentity(() -> {
                assertThat(mPackageManager.setPackageAppLockEnabled(
                        APP_LOCK_SUPPORTED_PACKAGE_NAME, /* enabled= */ true)).isTrue();
            }, TEST_LOCK_APPS);

            ApplicationInfo infoPrimary = mPackageManager.getApplicationInfo(
                    APP_LOCK_SUPPORTED_PACKAGE_NAME, PackageManager.ApplicationInfoFlags.of(
                            PackageManager.GET_APP_LOCK_INFO));

            assertThat(infoPrimary.isAppLockEnabled).isTrue();

            // Uninstall only for the primary user.
            uninstallPackageForUser(APP_LOCK_SUPPORTED_PACKAGE_NAME, mContext.getUserId());

            // Reinstall the app for the primary user and verify that App Lock is still
            // enabled.
            installExistingPackageForUser(APP_LOCK_SUPPORTED_PACKAGE_NAME,
                    mContext.getUserId());
            infoPrimary = mPackageManager.getApplicationInfo(
                    APP_LOCK_SUPPORTED_PACKAGE_NAME, PackageManager.ApplicationInfoFlags.of(
                            PackageManager.GET_APP_LOCK_INFO));

            assertThat(infoPrimary.isAppLockEnabled).isTrue();
        }
    }
}
