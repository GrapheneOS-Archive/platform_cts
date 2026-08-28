/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.ondeviceintelligence.cts;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static android.app.ondeviceintelligence.flags.Flags.FLAG_ON_DEVICE_INTELLIGENCE_26Q4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeNoException;

import android.Manifest;
import androidx.annotation.NonNull;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.UserHandle;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.text.TextUtils;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class OnDeviceIntelligenceServiceTest {
    private static final String TAG = "OnDeviceIntelligenceServiceTest";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;
    private String sanboxedServiceComponentName;
    private String intelligenceServiceComponentName;
    private String gatewayServiceComponentName;

    @Before
    public void setUp() throws Exception {
        mContext = getInstrumentation().getContext();
        sanboxedServiceComponentName =
                getSystemConfigString("config_defaultOnDeviceSandboxedInferenceService");
        intelligenceServiceComponentName =
                getSystemConfigString("config_defaultOnDeviceIntelligenceService");
        gatewayServiceComponentName =
                getSystemConfigString("config_defaultGatewayInferenceService");
    }

    @After
    public void tearDown() throws Exception {
        getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
    }

    private String getSystemConfigString(String resName) {
        int resId = mContext.getResources().getIdentifier(resName, "string", "android");
        if (resId <= 0) {
            return null;
        }
        return mContext.getResources().getString(resId);
    }

    @Test
    public void bothServicesShouldBeConfiguredIfEitherIsNotEmpty() {
        assumeFalse("Services not configured.",
                TextUtils.isEmpty(sanboxedServiceComponentName) && TextUtils.isEmpty(
                        intelligenceServiceComponentName));

        if (!TextUtils.isEmpty(sanboxedServiceComponentName) || !TextUtils.isEmpty(
                intelligenceServiceComponentName)) {
            assertFalse(TextUtils.isEmpty(sanboxedServiceComponentName));
            assertFalse(TextUtils.isEmpty(intelligenceServiceComponentName));
        }
    }

    @Test
    public void sandboxedServiceConfiguredShouldBeIsolated() throws Exception {
        assumeFalse("Service not configured.", TextUtils.isEmpty(sanboxedServiceComponentName));
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        Manifest.permission.INTERACT_ACROSS_USERS_FULL,
                        Manifest.permission.QUERY_ALL_PACKAGES);
        try {
            validateSandboxedService(sanboxedServiceComponentName);
        } catch (PackageManager.NameNotFoundException e) {
            assumeNoException("Service not present in the device.", e);
        } finally {
            getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
        }
    }

    private void validateSandboxedService(String serviceName)
            throws PackageManager.NameNotFoundException {
        ComponentName serviceComponent = ComponentName.unflattenFromString(
                serviceName);
        Context systemUserContext = mContext.createContextAsUser(UserHandle.SYSTEM, 0);
        ServiceInfo serviceInfo = systemUserContext.getPackageManager().getServiceInfo(
                serviceComponent,
                PackageManager.MATCH_DIRECT_BOOT_AWARE
                        | PackageManager.MATCH_DIRECT_BOOT_UNAWARE
                        | PackageManager.MATCH_DISABLED_COMPONENTS);
        assertNotNull("Remote service is not configured to complete the request.", serviceInfo);
        final String permission = serviceInfo.permission;
        String requiredPermission =
                Manifest.permission.BIND_ON_DEVICE_SANDBOXED_INFERENCE_SERVICE;
        assertEquals(String.format(
                "Service %s requires %s permission. Found %s permission",
                serviceInfo.name,
                requiredPermission,
                serviceInfo.permission), permission, requiredPermission);
        assertTrue("Configuration required an isolated service, but the configured "
                        + "service: " + serviceName + ", is not isolated",
                isIsolatedService(serviceInfo));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ON_DEVICE_INTELLIGENCE_26Q4)
    public void gatewayServicePackageShouldHaveProvideOdiPermission() throws Exception {
        assumeFalse("Service not configured.", TextUtils.isEmpty(gatewayServiceComponentName));
        getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(
                        Manifest.permission.INTERACT_ACROSS_USERS_FULL,
                        Manifest.permission.QUERY_ALL_PACKAGES);
        try {
            validateGatewayServicePermission(gatewayServiceComponentName);
        } catch (PackageManager.NameNotFoundException e) {
            assumeNoException("Service not present in the device.", e);
        } finally {
            getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
        }
    }

    private void validateGatewayServicePermission(String serviceName)
            throws PackageManager.NameNotFoundException {
        ComponentName serviceComponent = ComponentName.unflattenFromString(serviceName);
        Context systemUserContext = mContext.createContextAsUser(UserHandle.SYSTEM, 0);
        systemUserContext.getPackageManager().getServiceInfo(
                serviceComponent,
                PackageManager.MATCH_DIRECT_BOOT_AWARE
                        | PackageManager.MATCH_DIRECT_BOOT_UNAWARE
                        | PackageManager.MATCH_DISABLED_COMPONENTS);
        assertEquals(
                String.format(
                        "Package %s requires PROVIDE_ON_DEVICE_INTELLIGENCE permission.",
                        serviceComponent.getPackageName()),
                PackageManager.PERMISSION_GRANTED,
                systemUserContext.getPackageManager().checkPermission(
                        Manifest.permission.PROVIDE_ON_DEVICE_INTELLIGENCE,
                        serviceComponent.getPackageName()));
    }

    private static boolean isIsolatedService(@NonNull ServiceInfo serviceInfo) {
        return (serviceInfo.flags & ServiceInfo.FLAG_ISOLATED_PROCESS) != 0
                && (serviceInfo.flags & ServiceInfo.FLAG_EXTERNAL_SERVICE) == 0;
    }
}
