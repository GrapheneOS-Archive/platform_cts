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

import static android.content.pm.cts.util.PackageTestUtils.APP_LOCK_SUPPORTED_APK;
import static android.content.pm.cts.util.PackageTestUtils.APP_LOCK_SUPPORTED_PACKAGE_NAME;
import static android.content.pm.cts.util.PackageTestUtils.installPackageScopedForUser;
import static android.content.pm.cts.util.PackageTestUtils.setHomeRoleHolderScoped;
import static android.security.Flags.FLAG_APP_LOCK_APIS;
import static android.security.Flags.FLAG_APP_LOCK_CORE;

import static com.android.bedstead.enterprise.EnterpriseDeviceStateExtensionsKt.workProfile;

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.cts.util.AppLockSupportRule;
import android.content.pm.cts.util.RequiresAppLockSupported;
import android.os.UserHandle;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.bedstead.enterprise.annotations.EnsureHasWorkProfile;
import com.android.bedstead.harrier.DeviceState;
import com.android.compatibility.common.util.ApiTest;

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
}
