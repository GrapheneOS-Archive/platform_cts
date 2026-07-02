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

package android.ondeviceintelligence.cts;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assume.assumeTrue;
import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static com.android.compatibility.common.util.ShellUtils.runShellCommand;

import android.Manifest;
import android.app.ondeviceintelligence.OnDeviceIntelligenceManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.text.TextUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Base test class for OnDeviceIntelligenceManager and OnDeviceIntelligenceGatewayService APIs.
 * This class is intended to be used by tests that require a testable implementation of the
 * OnDeviceIntelligenceManagerService and hosts the utils required for setting up and tearing down
 * the testable services.
 */
public abstract class BaseOnDeviceIntelligenceTest {
    protected static final int TEMPORARY_SERVICE_DURATION_MS = 20000;
    protected static final Executor EXECUTOR = Executors.newSingleThreadExecutor();

    public static final String CTS_PACKAGE_NAME = CtsIntelligenceService.class.getPackageName();
    public static final String CTS_INTELLIGENCE_SERVICE_NAME =
            CTS_PACKAGE_NAME + "/" + CtsIntelligenceService.class.getCanonicalName();
    public static final String CTS_INFERENCE_SERVICE_NAME =
            CTS_PACKAGE_NAME + "/" + CtsIsolatedInferenceService.class.getCanonicalName();

    protected Context mContext;
    protected OnDeviceIntelligenceManager mOnDeviceIntelligenceManager;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Before
    public void setUp() throws Exception {
        mContext = getInstrumentation().getContext();
        mOnDeviceIntelligenceManager = mContext.getSystemService(OnDeviceIntelligenceManager.class);
        assumeTrue(isServiceOverlayConfigured());
        clearTestableOnDeviceIntelligenceService();
        bindToTestableOnDeviceIntelligenceServices();
    }

    @After
    public void tearDown() throws Exception {
        getInstrumentation().getUiAutomation().dropShellPermissionIdentity();
        getInstrumentation()
                .getUiAutomation()
                .removeOverridePermissionState(
                        android.os.Process.myUid(),
                        Manifest.permission.PROVIDE_ON_DEVICE_INTELLIGENCE);
        clearTestableOnDeviceIntelligenceService();
    }

    protected void bindToTestableOnDeviceIntelligenceServices() {
        setTestableOnDeviceIntelligenceServiceNames(
                new String[] {CTS_INTELLIGENCE_SERVICE_NAME, CTS_INFERENCE_SERVICE_NAME});
        getInstrumentation()
                .getUiAutomation()
                .addOverridePermissionState(
                        android.os.Process.myUid(),
                        Manifest.permission.PROVIDE_ON_DEVICE_INTELLIGENCE,
                        PackageManager.PERMISSION_GRANTED);
        runShellCommand("cmd on_device_intelligence refresh-backends");
        assertThat(
                        mContext.getPackageManager()
                                .checkPermission(
                                        Manifest.permission.PROVIDE_ON_DEVICE_INTELLIGENCE,
                                        getOnDeviceIntelligencePackageName()))
                .isEqualTo(PackageManager.PERMISSION_GRANTED);
        assertThat(CTS_INFERENCE_SERVICE_NAME).contains(getOnDeviceIntelligencePackageName());
    }

    public static void clearTestableOnDeviceIntelligenceService() {
        runShellCommand("cmd on_device_intelligence set-temporary-services");
    }

    protected String getOnDeviceIntelligencePackageName() {
        return mOnDeviceIntelligenceManager.getRemoteServicePackageName();
    }

    protected boolean isServiceOverlayConfigured() {
        String sandboxedServiceComponentName =
                mContext.getResources()
                        .getString(
                                mContext.getResources()
                                        .getIdentifier(
                                                "config_defaultOnDeviceSandboxedInferenceService",
                                                "string",
                                                "android"));
        String intelligenceServiceComponentName =
                mContext.getResources()
                        .getString(
                                mContext.getResources()
                                        .getIdentifier(
                                                "config_defaultOnDeviceIntelligenceService",
                                                "string",
                                                "android"));

        return !TextUtils.isEmpty(sandboxedServiceComponentName)
                || !TextUtils.isEmpty(intelligenceServiceComponentName);
    }

    protected static void setTestableOnDeviceIntelligenceServiceNames(String[] serviceNames) {
        runShellCommand(
                "cmd on_device_intelligence set-temporary-services %s %s %d",
                serviceNames[0], serviceNames[1], TEMPORARY_SERVICE_DURATION_MS);
    }
}
