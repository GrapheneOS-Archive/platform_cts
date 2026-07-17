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
package android.openxr.cts;

import android.openxr.flags.Flags;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.host.HostFlagsValueProvider;

import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.SdkVersionUtil;

import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Tests OpenXR runtime configuration and loading functionality.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
@RequiresFlagsEnabled(Flags.FLAG_OPENXR_LOADER_FLAG)
public class CtsOpenXrHostTest extends BaseHostJUnit4Test {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            HostFlagsValueProvider.createCheckFlagsRule(this::getDevice);

    private static final String[] CLIENT_PACKAGES = {"android.openxr.cts.test_application", "android.openxr.cts.test_application_layer"};
    private static final String GLOBAL_RUNTIME_FILE = "/system/etc/openxr/1/active_runtime.json";
    private static final int CINNAMON_BUN_2 = SdkVersionUtil.parseFullVersion("37.2");

    @Before
    public void init() throws Exception {
        Assume.assumeTrue(
                "Requires Android 17.2 or greater",
                getDevice().getApiLevelFull() >= CINNAMON_BUN_2);
        for (String pkg : CLIENT_PACKAGES) {
            getDevice().executeAdbCommand("shell", "am", "force-stop", pkg);
        }
    }

    @After
    public void cleanup() throws Exception {
        getDevice()
                .executeAdbCommand(
                        "shell", "settings", "delete", "global", "openxr_runtime_package");
    }

    private void runTestWithRuntime(String runtimePackage, String testMethod) throws Exception {
        applySetting("openxr_runtime_package", runtimePackage);
        runDeviceTests(
                "android.openxr.cts.test_application",
                "android.openxr.cts.test_application.CtsOpenXrDeviceTest",
                testMethod);
    }

    @Test
    public void testRuntimeInterfaceNoRuntime() throws Exception {
        // If the runtime package is null ...
        applySetting("openxr_runtime_package", "");

        // ... then runtime interface fails with XR_ERROR_INITIALIZATION_FAILED.
        runDeviceTests(
                "android.openxr.cts.test_application",
                "android.openxr.cts.test_application.CtsOpenXrDeviceTest",
                "testRuntimeInterfaceWithoutInitLoader");
    }

    @Test
    public void testLoaderInterfaceNoRuntime() throws Exception {
        // If the runtime package is null ...
        applySetting("openxr_runtime_package", "");

        // ... then loader interface fails with XR_ERROR_RUNTIME_UNAVAILABLE.
        runDeviceTests(
                "android.openxr.cts.test_application",
                "android.openxr.cts.test_application.CtsOpenXrDeviceTest",
                "testLoaderInterfaceWithoutInitLoader");
    }

    // Tests with Ext runtime (libs extracted)

    @Test
    public void testRuntimeInterfaceWithRuntimeExt() throws Exception {
        runTestWithRuntime(
                "android.openxr.cts.test_runtime.ext", "testRuntimeInterfaceWithInitLoader");
    }

    @Test
    public void testLoaderInterfaceWithRuntimeExt() throws Exception {
        runTestWithRuntime(
                "android.openxr.cts.test_runtime.ext", "testLoaderInterfaceWithInitLoader");
    }

    @Test
    public void testRuntimeJniWithRuntimeExt() throws Exception {
        runTestWithRuntime("android.openxr.cts.test_runtime.ext", "testRuntimeJni");
    }

    // Tests with NoExt runtime (libs embedded)

    @Test
    public void testRuntimeInterfaceWithRuntimeNoExt() throws Exception {
        runTestWithRuntime(
                "android.openxr.cts.test_runtime.noext", "testRuntimeInterfaceWithInitLoader");
    }

    @Test
    public void testLoaderInterfaceWithRuntimeNoExt() throws Exception {
        runTestWithRuntime(
                "android.openxr.cts.test_runtime.noext", "testLoaderInterfaceWithInitLoader");
    }

    @Test
    public void testRuntimeJniWithRuntimeNoExt() throws Exception {
        runTestWithRuntime("android.openxr.cts.test_runtime.noext", "testRuntimeJni");
    }

    @Test
    public void testRuntimeInterfaceUnsupportedVersion() throws Exception {
        runTestWithRuntime(
                "android.openxr.cts.test_runtime.ext", "testRuntimeInterfaceUnsupportedVersion");
    }

    // Tests loading of bundled API layers.

    @Test
    public void testLayerLoadedWhenRequested() throws Exception {
        applySetting("openxr_runtime_package", "android.openxr.cts.test_runtime.ext");
        runDeviceTests(
                "android.openxr.cts.test_application_layer",
                "android.openxr.cts.test_application_layer.CtsOpenXrLayerDeviceTest",
                "testLayerLoadedWhenRequested");
    }

    @Test
    public void testLayerNotLoadedWhenNotRequested() throws Exception {
        applySetting("openxr_runtime_package", "android.openxr.cts.test_runtime.ext");
        runDeviceTests(
                "android.openxr.cts.test_application_layer",
                "android.openxr.cts.test_application_layer.CtsOpenXrLayerDeviceTest",
                "testLayerNotLoadedWhenNotRequested");
    }

    @Test
    public void testGlobalActiveRuntime() throws Exception {
        // Ensure backwards compatibility with application-bundled loader.
        String expectedConfiguration =
                """
                {
                    "file_format_version": "1.0.0",
                    "runtime": {
                        "library_path": "/system/lib64/libopenxr.so",
                        "functions": {
                            "xrInitializeLoaderKHR": "xrInitializeLoaderKHR"
                        }
                    }
                }\
                """;

        String result = getDevice().executeAdbCommand("shell", "cat", GLOBAL_RUNTIME_FILE);
        Assert.assertEquals(expectedConfiguration, result);
    }

    private void applySetting(String setting, String value) throws Exception {
        getDevice().executeShellCommand("settings put global " + setting + " " + value);
        getDevice().executeShellCommand("am refresh-settings-cache");
    }
}
