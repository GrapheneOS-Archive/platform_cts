/*
 * Copyright (C) 2019 The Android Open Source Project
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
package android.gputools.cts;

import com.android.compatibility.common.util.CddTest;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.RunUtil;

import java.util.List;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Scanner;

/**
 * Tests that exercise Rootless GPU Debug functionality supported by the loader.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
public class CtsRootlessGpuDebugHostTest extends BaseHostJUnit4Test {

    public static final String TAG = "RootlessGpuDebugService";

    // This class contains a set of tests of the Vulkan and GLES loaders to ensure
    // correct behavior, as specified.  GLES only supports implicit layers, where
    // Vulkan supports the following types of layers:
    //
    // - Implicit layers
    // - Explicit layers
    // - Platform layers
    // - OEM layers
    //
    // There are three test application APKs:
    //
    // - RELEASE  This is a non-debuggable APK, and can only see explicit layers
    // - DEBUG    This is similar to RELEASE, but is flagged as debuggable
    // - INJECT   This is similar to RELEASE, but is flagged as inject-able
    //
    // The RELEASE APK contains one explicit layer (VK_LAYER_C) to ensure that
    // implicit layers can not be used with release applications.  The DEBUG APK
    // contains one explicit layer (VK_LAYER_C) to enable testing various
    // combinations of implicit, explicit, Platform, and OEM layers.
    //
    // The layers themselves are practically null, only enough functionality to
    // satisfy loader enumerating and loading.
    //
    // In addition, the LAYERS and GLES_LAYERS APKs are mainly a conduit for getting
    // layers onto the device without affecting the other APKs.
    //
    // The tests use Settings and Properties to configure which implicit, OEM, and
    // platform layers to use.  Several positive and negative scenarios are tested
    // (see the description in the comment above each test).

    private static final String API_VULKAN = "Vulkan";
    private static final String API_GLES = "GLES";
    private static final String API_BOTH = "Both";
    private static final String IMPLICIT_ONLY = "implicit_only";
    private static final String EXPLICIT_TOO = "explicit_too";
    private static final String OPL_TOO = "opl_too";
    private static final String EVERYTHING = "everything";
    private static final String VK_LAYER_LIB_PREFIX = "libVkLayer_nullLayer";
    private static final String VK_LAYER_A_LIB = VK_LAYER_LIB_PREFIX + "A.so";
    private static final String VK_LAYER_B_LIB = VK_LAYER_LIB_PREFIX + "B.so";
    private static final String VK_LAYER_C_LIB = VK_LAYER_LIB_PREFIX + "C.so";
    private static final String VK_LAYER_D_LIB = VK_LAYER_LIB_PREFIX + "D.so";
    private static final String VK_LAYER_E_LIB = VK_LAYER_LIB_PREFIX + "E.so";
    private static final String VK_LAYER_NAME_PREFIX = "VK_LAYER_ANDROID_nullLayer";
    private static final String VK_LAYER_A = VK_LAYER_NAME_PREFIX + "A";
    private static final String VK_LAYER_B = VK_LAYER_NAME_PREFIX + "B";
    private static final String VK_LAYER_C = VK_LAYER_NAME_PREFIX + "C";
    private static final String VK_LAYER_D = VK_LAYER_NAME_PREFIX + "D";
    private static final String VK_LAYER_E = VK_LAYER_NAME_PREFIX + "E";
    private static final String VK_LAYER_MISNAMED = VK_LAYER_NAME_PREFIX + "Misnamed";
    private static final String DEBUG_APP = "android.rootlessgpudebug.DEBUG.app";
    private static final String RELEASE_APP = "android.rootlessgpudebug.RELEASE.app";
    private static final String INJECT_APP = "android.rootlessgpudebug.INJECT.app";
    private static final String LAYERS_APP = "android.rootlessgpudebug.LAYERS.app";
    private static final String GLES_LAYERS_APP = "android.rootlessgpudebug.GLES_LAYERS.app";

    private static final String GLES_LAYER_A = "glesLayerA";
    private static final String GLES_LAYER_B = "glesLayerB";
    private static final String GLES_LAYER_C = "glesLayerC";
    private static final String GLES_LAYER_A_LIB = "libGLES_" + GLES_LAYER_A + ".so";
    private static final String GLES_LAYER_B_LIB = "libGLES_" + GLES_LAYER_B + ".so";
    private static final String GLES_LAYER_C_LIB = "libGLES_" + GLES_LAYER_C + ".so";

    // This is how long we'll scan the log for a result before giving up. This limit will only
    // be reached if something has gone wrong
    private static final long LOG_SEARCH_TIMEOUT_MS = 5000;
    private static final long SETTING_APPLY_TIMEOUT_MS = 5000;

    private static boolean initialized = false;

    private String removeWhitespace(String input) {
        return input.replaceAll(System.getProperty("line.separator"), "").trim();
    }

    /**
     * Return current timestamp in format accepted by logcat
     */
    private String getTime() throws Exception {
        // logcat will accept "MM-DD hh:mm:ss.mmm"
        return getDevice().executeShellCommand("date +\"%m-%d %H:%M:%S.%3N\"");
    }

    /**
     * Apply a setting and refresh the platform's cache
     */
    private void applySetting(String setting, String value) throws Exception {
        getDevice().executeShellCommand("settings put global " + setting + " " + value);
        getDevice().executeShellCommand("am refresh-settings-cache");
    }

    /**
     * Delete a setting and refresh the platform's cache
     */
    private void deleteSetting(String setting) throws Exception {
        getDevice().executeShellCommand("settings delete global " + setting);
        getDevice().executeShellCommand("am refresh-settings-cache");
    }

    /**
     * Extract the requested layer from APK and copy to tmp
     */
    private void setupLayer(String layer, String layerApp) throws Exception {

        // We use the LAYERS apk to facilitate getting layers onto the device for mixing and matching
        String libPath = getDevice().executeAdbCommand("shell", "pm", "path", layerApp);
        libPath = libPath.replaceAll("package:", "");
        libPath = libPath.replaceAll("base.apk", "");
        libPath = removeWhitespace(libPath);
        libPath += "lib/";

        // Use find to get the .so so we can ignore ABI
        String layerPath = getDevice().executeAdbCommand("shell", "find", libPath + " -name " + layer);
        layerPath = removeWhitespace(layerPath);
        getDevice().executeAdbCommand("shell", "cp", layerPath + " /data/local/tmp");
    }

    /**
     * Check that the layer's vkCreateInstance is called by checking the log after startTime.
     */
    private void assertVkLayerInitialized(String startTime, String layerName, boolean loaded) throws Exception {
        String searchString = "nullCreateInstance called in " + layerName;
        LogScanResult result = scanLog(TAG + "," + layerName, searchString, startTime);
        if (loaded) {
            Assert.assertTrue(layerName + " was not loaded", result.found);
        } else {
            Assert.assertFalse(layerName + " was loaded", result.found);
        }
    }

    /**
     * Check that a list of layers' vkCreateInstance were called, and in order,
     * by checking the log after startTime.
     */
    private void assertVkLayersInitializedInOrder(String startTime,
                                                  List<String> layerNames) throws Exception {
        String previousLayerName = null;

        // Build a logcat tag string with all of the layers in layerNames
        String tag = null;
        for (String layerName : layerNames) {
            if (previousLayerName == null) {
                tag = TAG + "," + layerName;
            } else {
                tag = tag + "," + layerName;
            }
            previousLayerName  = layerName;
        }

        // Using a logcat tag with all layer names, ensure that each layer's
        // vkCreateInstance function was called, and in order
        previousLayerName = null;
        int previousLineNumber = 0;
        for (String layerName : layerNames) {
            // Ensure the layer's vkCreateInstance was called
            String searchString = "nullCreateInstance called in " + layerName;
            LogScanResult result = scanLog(tag, searchString, startTime);
            Assert.assertTrue(layerName + " was not loaded", result.found);

            // Ensure it was called after the previous layer's vkCreateInstance
            // was called
            Assert.assertTrue(previousLayerName + " was initialized at line " +
                previousLineNumber + " which is after when " + layerName +
                " was initialized at line " + result.lineNumber,
                              previousLineNumber < result.lineNumber);

            // Prepare for the next iteration through the loop
            previousLayerName  = layerName;
            previousLineNumber = result.lineNumber;
        }
    }

    /**
     * Check that the layer is discovered by checking the log after startTime.
     */
    private void assertVkLayerDiscovery(String startTime, String layerName, boolean enumerated) throws Exception {
        String searchString = layerName + " loaded";
        LogScanResult result = scanLog(TAG + "," + layerName, searchString, startTime);
        if (enumerated) {
            Assert.assertTrue(layerName + " was not enumerated", result.found);
        } else {
            Assert.assertFalse(layerName + " was enumerated", result.found);
        }
    }

    /**
     * Check that vkEnumerateInstanceLayerProperties returned the layer by checking
     * the log after startTime.
     */
    private void assertVkInstanceLayerEnumerated(String startTime, String layerName, boolean enumerated)
            throws Exception {
        String searchString = "vkEnumerateInstanceLayerProperties returned layer " + layerName;
        LogScanResult result = scanLog(TAG + "," + layerName, searchString, startTime);
        if (enumerated) {
            Assert.assertTrue(
                    "vkEnumerateInstanceLayerProperties failed to return layer " + layerName,
                    result.found);
        } else {
            Assert.assertFalse(
                    "vkEnumerateInstanceLayerProperties returned layer "
                            + layerName
                            + " when it should not have",
                    result.found);
        }
    }

    /**
     * Check whether an extension is properly advertised by only checking the log after startTime.
     */
    private void assertVkExtension(String startTime, String extensionName, int specVersion) throws Exception {
        String searchString = extensionName + ": " + specVersion;
        LogScanResult result = scanLog(TAG + ",RootlessGpuDebug", searchString, startTime);
        Assert.assertTrue(extensionName + "with spec version: " + specVersion + " was not advertised", result.found);
    }

    /**
     * Simple helper class for returning multiple results
     */
    public class LogScanResult {
        public boolean found;
        public int lineNumber;
    }

    private LogScanResult scanLog(String tag, String searchString, String appStartTime) throws Exception {
        return scanLog(tag, searchString, "", appStartTime);
    }

    /**
     * Scan the logcat for requested layer tag, returning if found and which line
     */
    private LogScanResult scanLog(String tag, String searchString, String endString, String appStartTime) throws Exception {

        LogScanResult result = new LogScanResult();
        result.found = false;
        result.lineNumber = -1;

        // Scan until output from app is found
        boolean scanComplete= false;

        // Let the test run a reasonable amount of time before moving on
        long hostStartTime = System.currentTimeMillis();

        while (!scanComplete && ((System.currentTimeMillis() - hostStartTime) < LOG_SEARCH_TIMEOUT_MS)) {

            // Give our activity a chance to run and fill the log
            RunUtil.getDefault().sleep(1000);

            // Pull the logcat since the app started, filter for tags
            // This command should look something like this:
            // adb logcat -d -t '03-27 21:35:05.392' -s "RootlessGpuDebugDeviceActivity,nullLayerC"
            String logcat = getDevice().executeShellCommand(
                    "logcat -d " +
                    "-t '" + removeWhitespace(appStartTime) + "' " +
                    "-s \"" + tag + "\"");
            int lineNumber = 0;
            Scanner apkIn = new Scanner(logcat);
            while (apkIn.hasNextLine()) {
                lineNumber++;
                String line = apkIn.nextLine();
                if (line.contains(searchString) && line.endsWith(endString)) {
                    result.found = true;
                    result.lineNumber = lineNumber;
                }
                if (line.contains("RootlessGpuDebugService complete")) {
                    // Once we've got output from the app, we've collected what we need
                    scanComplete= true;
                }
            }
            apkIn.close();
        }

        // If this assert fires , try increasing the timeout
        Assert.assertTrue("Log scanning did not complete before timout (" +
                LOG_SEARCH_TIMEOUT_MS + "ms)", scanComplete);

        return result;
    }

    /**
     * Remove any temporary files on the device, clear any settings, kill the apps after each test
     */
    @After
    public void cleanup() throws Exception {
        int currentUser = getDevice().getCurrentUser();
        StringBuilder sb = new StringBuilder();

        // 1. Safe Isolation: Wipes the data sandbox and force-stops the apps instantly
        sb.append("pm clear --user ").append(currentUser).append(" ").append(DEBUG_APP).append("; ");
        sb.append("pm clear --user ").append(currentUser).append(" ").append(RELEASE_APP).append("; ");
        sb.append("pm clear --user ").append(currentUser).append(" ").append(INJECT_APP).append("; ");

        // 2. Clean up temporary files in /data/local/tmp
        sb.append("rm -f /data/local/tmp/").append(VK_LAYER_A_LIB).append("; ");
        sb.append("rm -f /data/local/tmp/").append(VK_LAYER_B_LIB).append("; ");
        sb.append("rm -f /data/local/tmp/").append(VK_LAYER_C_LIB).append("; ");
        sb.append("rm -f /data/local/tmp/").append(GLES_LAYER_A_LIB).append("; ");
        sb.append("rm -f /data/local/tmp/").append(GLES_LAYER_B_LIB).append("; ");
        sb.append("rm -f /data/local/tmp/").append(GLES_LAYER_C_LIB).append("; ");

        // 3. Reset Global Settings and Properties
        sb.append("settings delete global enable_gpu_debug_layers; ");
        sb.append("settings delete global gpu_debug_app; ");
        sb.append("settings delete global gpu_debug_layers; ");
        sb.append("settings delete global gpu_debug_layers_gles; ");
        sb.append("settings delete global gpu_debug_layer_app; ");
        sb.append("setprop debug.vulkan.layers '' ; ");
        sb.append("setprop debug.gles.layers '' ; ");

        // 4. Force refresh the system settings cache to apply deletions immediately
        sb.append("am refresh-settings-cache");

        // Execute all of the above in ONE single ADB roundtrip (~350ms total)
        getDevice().executeShellCommand(sb.toString());
    }

    /**
     * Clean up before starting any tests, and ensure supporting packages are installed
     */
    @Before
    public void init() throws Exception {
        if (!initialized) {
            cleanup();
            initialized = true;
        }
    }

    /**
     * Launch our test as a background service, avoiding any platform rendering code
     */
    private void launchBackgroundService(String appName, String Api) throws Exception {

        launchBackgroundService(appName, Api, IMPLICIT_ONLY);
    }


    /**
     * Launch our test as a background service, avoiding any platform rendering code
     */
    private void launchBackgroundService(String appName, String Api,
                                         String testScenario) throws Exception {

        // Allow the app to be launched as a background service
        getDevice().executeAdbCommand("shell", "cmd", "deviceidle", "tempwhitelist", appName);

        // Start the service and tell it to init Vulkan/GLES/Both
        getDevice().executeAdbCommand("shell", "am", "startservice", "-a",
                                      "android.service.action.TARGET_API_SERVICE",
                                      "--es", "API", Api,
                                      "--es", "TEST_SCENARIO", testScenario, appName);
    }


    /**
     * Positive: This test pushes layers to a debuggable app and ensures they are
     * loaded in the correct order.  Specific things tested include:
     *
     * - Ensure we can set the setting that enables implicit layers, as well as the
     *   settings for what layer(s) to enable for a single debuggable app
     * - Ensure we can copy a layer(s) to, and that the layer(s) can be loaded from
     *   a debuggable app's installed "data" directory (using "run-as")
     * - Ensure we can specify the order that implicit layers should be loaded from
     *   app's data directory
     */
    @CddTest(requirements = "7.1.4.2/C-1-4")
    @Test
    public void testDebugLayerLoadVulkan() throws Exception {

        // Set up layers to be loaded
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers", VK_LAYER_A + ":" + VK_LAYER_B);

        // Copy the layers from our LAYERS APK to tmp
        setupLayer(VK_LAYER_A_LIB, LAYERS_APP);
        setupLayer(VK_LAYER_B_LIB, LAYERS_APP);

        // Copy them over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_A_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_A_LIB, ";", "chmod", "700", VK_LAYER_A_LIB + "\'");
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_B_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_B_LIB, ";", "chmod", "700", VK_LAYER_B_LIB + "\'");

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_VULKAN);

        // Check that both layers were loaded, in the correct order
        String searchStringA = "nullCreateInstance called in " + VK_LAYER_A;
        LogScanResult resultA = scanLog(TAG + "," + VK_LAYER_A + "," + VK_LAYER_B, searchStringA, appStartTime);
        Assert.assertTrue("LayerA was not loaded", resultA.found);

        String searchStringB = "nullCreateInstance called in " + VK_LAYER_B;
        LogScanResult resultB = scanLog(TAG + "," + VK_LAYER_A + "," + VK_LAYER_B, searchStringB, appStartTime);
        Assert.assertTrue("LayerB was not loaded", resultB.found);

        Assert.assertTrue("LayerA should be loaded before LayerB", resultA.lineNumber < resultB.lineNumber);
    }

    public void testLayerNotLoadedVulkan(final String APP_NAME) throws Exception {

        // Set up a layers to be loaded for RELEASE or INJECT app
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", APP_NAME);
        applySetting("gpu_debug_layers", VK_LAYER_A + ":" + VK_LAYER_B);

        // Copy a layer from our LAYERS APK to tmp
        setupLayer(VK_LAYER_A_LIB, LAYERS_APP);

        // Attempt to copy them over to our RELEASE or INJECT app (this should fail)
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_A_LIB, "|",
            "run-as", APP_NAME, "--user", Integer.toString(getDevice().getCurrentUser()),
            "sh", "-c", "\'cat", ">", VK_LAYER_A_LIB, ";", "chmod", "700", VK_LAYER_A_LIB + "\'", "||", "echo", "run-as", "failed");

        // Kick off our app
        String appStartTime = getTime();
        launchBackgroundService(APP_NAME, API_VULKAN);

        // Ensure we don't discover/load the layer in base dir
        assertVkLayerDiscovery(appStartTime, VK_LAYER_A, false);
    }

    /**
     * Negative: This test ensures that we cannot push an implicit layer to a
     * release app.  Specific things tested include:
     *
     * - Ensure we cannot copy a layer(s) to a non-debuggable app's installed
     *   "data" directory (using "run-as"); and that as a result, such a layer(s)
     *   will not be discovered by the loader, regardless of the debug settings
     */
    @CddTest(requirements = "7.1.4.2/C-1-5")
    @Test
    public void testReleaseLayerLoadVulkan() throws Exception {
        testLayerNotLoadedVulkan(RELEASE_APP);
    }

    /**
     * Negative: This test ensures that we cannot push an implicit layer to an
     * injectable app.  Specific things tested include:
     *
     * - Ensure we cannot copy a layer(s) to a non-debuggable app's installed
     *   "data" directory (using "run-as"); and that as a result, such a layer(s)
     *   will not be discovered by the loader, regardless of the debug settings
     */
    @CddTest(requirements = "7.1.4.2/C-1-5")
    @Test
    public void testInjectLayerLoadVulkan() throws Exception {
        testLayerNotLoadedVulkan(INJECT_APP);
    }

    /**
     * Negative: This test ensures implicit layers are not discovered by the loader
     * with debuggable apps if "enable_gpu_debug_layers" is not enabled.  Specific
     * things tested include:
     *
     * - Ensure that even if we can copy a layer(s) to a debuggable app's installed
     *   "data" directory (using "run-as"), that it will not be discovered by the
     *   loader if "enable_gpu_debug_layers" is not enabled.
     */
    @CddTest(requirements = "7.1.4.2/C-1-5")
    @Test
    public void testDebugNotEnabledVulkan() throws Exception {

        // Ensure the global layer enable settings is NOT enabled
        applySetting("enable_gpu_debug_layers", "0");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers", VK_LAYER_A);

        // Copy a layer from our LAYERS APK to tmp
        setupLayer(VK_LAYER_A_LIB, LAYERS_APP);

        // Copy it over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_A_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_A_LIB, ";", "chmod", "700", VK_LAYER_A_LIB + "\'");

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_VULKAN);

        // Ensure we don't discover/load the layer in base dir
        assertVkLayerDiscovery(appStartTime, VK_LAYER_A, false);
    }

    /**
     * Negative: This test ensures implicit layers are not discovered by the loader
     * with debuggable apps if the "gpu_debug_app" setting does not match.  Specific
     * things tested include:
     *
     * - An attempt is made to copy an implicit layer to a debuggable app's
     *   installed "data" directory (using run-as"), which fails because the debug
     *   settings specify a different/release app, and which is verified because
     *   the loader did not discover the layer.
     * - If the "gpu_debug_app" setting names a different/release app, and if the
     *   launched debug app does not already contain an explicit layer with the
     *   name in the "gpu_debug_layers) setting, that named layer is not discovered
     *   nor loaded by the loader.
     */
    @CddTest(requirements = "7.1.4.2/C-1-5")
    @Test
    public void testDebugWrongAppVulkan() throws Exception {

        // Ensure the gpu_debug_app does not match what we launch
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", RELEASE_APP);
        applySetting("gpu_debug_layers", VK_LAYER_A);

        // Copy a layer from our LAYERS APK to tmp
        setupLayer(VK_LAYER_A_LIB, LAYERS_APP);

        // Copy it over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_A_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_A_LIB, ";", "chmod", "700", VK_LAYER_A_LIB + "\'");

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_VULKAN);

        // Ensure we don't discover/load the layer in base dir
        assertVkLayerDiscovery(appStartTime, VK_LAYER_A, false);
    }

    /**
     * Negative: This test ensures that if the "gpu_debug_layers" setting contains the
     * name(s) of an unknown implicit layer(s), that no implicit layer by that
     * name(s) is discovered nor loaded.  Specific things tested include:
     *
     * - Ensure we can copy a layer(s) to, and that the layer(s) can be loaded from
     *   a debuggable app's installed "data" directory (using "run-as")
     * - Ensure the copied layer is discovered by the loader
     * - Ensure that if the "gpu_debug_layers" setting names an unknown layer, that
     *   the loader does not discover that unknown layer
     */
    @CddTest(requirements = "7.1.4.2/C-1-5")
    @Test
    public void testDebugNoLayersEnabledVulkan() throws Exception {

        // Ensure the global layer enable settings is NOT enabled
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers", "foo");

        // Copy a layer from our LAYERS APK to tmp
        setupLayer(VK_LAYER_A_LIB, LAYERS_APP);

        // Copy it over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_A_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_A_LIB, ";", "chmod", "700", VK_LAYER_A_LIB + "\'");

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_VULKAN);

        // Ensure we don't discover the missing layer, but do discover layer A
        assertVkLayerDiscovery(appStartTime, "foo", false);
        assertVkLayerDiscovery(appStartTime, VK_LAYER_A, true);

        // Ensure layerA is not initialized
        assertVkLayerInitialized(appStartTime, VK_LAYER_A, false);
    }

    /**
     * Negative: This test ensures that a misnamed layer library won't be discovered
     * by the loader.  Specific things tested include:
     *
     * - Ensure the loader will discover, load, and initialize a properly-named
     *   implicit layer from a layer APK, but not even discover a misnamed implicit
     *   layer from the same layer APK
     */
    @CddTest(requirements = "7.1.4.2/C-1-5")
    @Test
    public void testMisnamedLayerLibraryVulkan() throws Exception {

        // Ensure the global layer enable settings is NOT enabled
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers", VK_LAYER_A + ":" + VK_LAYER_MISNAMED);

        // Specify the external app that hosts layers
        applySetting("gpu_debug_layer_app", LAYERS_APP);

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_VULKAN);

        // Ensure we discover layerA, but not the misnamed layer
        assertVkLayerDiscovery(appStartTime, VK_LAYER_MISNAMED, false);
        assertVkLayerDiscovery(appStartTime, VK_LAYER_A, true);

        // Ensure layerA is initialized
        assertVkLayerInitialized(appStartTime, VK_LAYER_A, true);
    }

    /**
     * Positive: This test implicitly enables an explicit layer that a release app
     * did not explicitly enable.  Specific things tested include:
     *
     * - Ensure that the "debug.vulkan.layers" system property can be used to
     *   implicitly enable a layer(s) in conjunction with the
     *   "enable_gpu_debug_layers" and "gpu_debug_app" settings.
     * - Ensure that we can implicitly enable an explicit layer that a release app
     *   did not explicitly enable
     */
    @CddTest(requirements = "7.1.4.2/C-1-4")
    @Test
    public void testSystemPropertyEnableVulkan() throws Exception {

        // Don't enable any layers via settings
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", RELEASE_APP);
        deleteSetting("gpu_debug_layers");

        // Enable layerC (which is packaged with the RELEASE app) with system properties
        getDevice().executeAdbCommand("shell", "setprop", "debug.vulkan.layers " + VK_LAYER_C);

        // Kick off our RELEASE app
        String appStartTime = getTime();
        launchBackgroundService(RELEASE_APP, API_VULKAN);

        // Check that only layerC was discovered and initialized
        assertVkLayerDiscovery(appStartTime, VK_LAYER_A, false);
        assertVkLayerInitialized(appStartTime, VK_LAYER_C, true);
    }

    /**
     * Negative: This test ensures that if the user attempts to enable implicit
     * layers via both settings and the "debug.vulkan.layers" system property,
     * the property is ignored.  Specific things tested include:
     *
     * - Ensure we can copy a layer(s) to, and that the layer(s) can be loaded from
     *   a debuggable app's installed "data" directory (using "run-as")
     * - Ensure that if the "gpu_debug_layers" setting is used, that the
     *   "debug.vulkan.layers" system property is ignored for selecting which
     *   implicit layer(s) is loaded for a debuggable app
     */
    @CddTest(requirements = "7.1.4.2/C-1-4")
    @Test
    public void testSystemPropertyIgnoreVulkan() throws Exception {

        // Set up layerA to be loaded, but not layerB
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers", VK_LAYER_A);

        // Copy the layers from our LAYERS APK
        setupLayer(VK_LAYER_A_LIB, LAYERS_APP);
        setupLayer(VK_LAYER_B_LIB, LAYERS_APP);

        // Copy them over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_A_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_A_LIB, ";", "chmod", "700", VK_LAYER_A_LIB + "\'");
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_B_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_B_LIB, ";", "chmod", "700", VK_LAYER_B_LIB + "\'");

        // Enable layerB with system properties
        getDevice().executeAdbCommand("shell", "setprop", "debug.vulkan.layers " + VK_LAYER_B);

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_VULKAN);

        // Ensure only layerA is initialized
        assertVkLayerInitialized(appStartTime, VK_LAYER_A, true);
        assertVkLayerInitialized(appStartTime, VK_LAYER_B, false);
    }

    /**
     * The common functionality to load layers from an external package.
     * Returns the app start time.
     */
    public String testLayerLoadExternalVulkan(final String APP_NAME, String layers) throws Exception {

        // Set up layers to be loaded
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", APP_NAME);
        applySetting("gpu_debug_layers", layers);

        // Specify the external app that hosts layers
        applySetting("gpu_debug_layer_app", LAYERS_APP);

        // Kick off our app
        String appStartTime = getTime();
        launchBackgroundService(APP_NAME, API_VULKAN);

        String[] layerNames = layers.split(":");
        for (String layerName : layerNames) {
            assertVkLayerInitialized(appStartTime, layerName, true);
        }
        return appStartTime;
    }

    /**
     * Positive: This test ensures a debuggable app can load an implicit layer(s)
     * from an external APK
     */
    @CddTest(requirements = "7.1.4.2/C-1-4")
    @Test
    public void testDebugLayerLoadExternalVulkan() throws Exception {
        testLayerLoadExternalVulkan(DEBUG_APP, VK_LAYER_C);
    }

    /**
     * Positive: This test ensures an injectLayers app can load implicit layers
     * from an external APK
     */
    @CddTest(requirements = "7.1.4.2/C-1-4")
    @Test
    public void testInjectLayerLoadExternalVulkan() throws Exception {
        testLayerLoadExternalVulkan(INJECT_APP, VK_LAYER_C);
    }

    /**
     * Positive: Test that vkEnumerateInstanceExtensionProperties() will include
     * the instance extension included in an implicit layer
     */
    @CddTest(requirements = "7.1.4.2/C-1-4")
    @Test
    public void testInstanceExtensionPropertiesFromImplicitLayerVulkanBasic() throws Exception {
        String appStartTime = testLayerLoadExternalVulkan(DEBUG_APP, VK_LAYER_D);
        assertVkExtension(appStartTime, "VK_EXT_debug_utils", 1);
    }

    /**
     * Positive: Test that when multiple implicit layers are enabled, if multiple
     * layers include the same instance extension (i.e. have the same name), only
     * the extension that is closer to the application (i.e. is listed earlier in
     * the setting or property) is returned by
     * vkEnumerateInstanceExtensionProperties()
     */
    @CddTest(requirements = "7.1.4.2/C-1-4")
    @Test
    public void testInstanceExtensionPropertiesFromImplicitLayerVulkanMultipleLayers() throws Exception {
        String appStartTime = testLayerLoadExternalVulkan(DEBUG_APP, VK_LAYER_E + ":" + VK_LAYER_D);
        assertVkExtension(appStartTime, "VK_EXT_debug_utils", 2);
    }

    /**
     * Positive: This test ensures a release app can enumerate and enable an
     * explicit layer.  Specific things tested include:
     *
     * - Ensures that vkEnumerateInstanceLayerProperties returns the explicit layer
     * - Ensures that if the explicit layer was given to vkCreateInstance that the
     *   loader initialized the layer
     */
    @CddTest(requirements = "7.1.4.2/C-1-4")
    @Test
    public void testExplicitLayerVulkan() throws Exception {

        // Don't enable any layers via settings
        deleteSetting("enable_gpu_debug_layers");
        deleteSetting("gpu_debug_app");
        deleteSetting("gpu_debug_layers");

        // Kick off our RELEASE app, told to test explicit layers
        String appStartTime = getTime();
        launchBackgroundService(RELEASE_APP, API_VULKAN, EXPLICIT_TOO);

        // Check that layerC was returned by vkEnumerateInstanceLayerProperties
        assertVkInstanceLayerEnumerated(appStartTime, VK_LAYER_C, true);

        // Check that layerC was initialized
        assertVkLayerInitialized(appStartTime, VK_LAYER_C, true);
    }


    /**
     * Negative: This test ensures a release app can enumerate and enable an
     * explicit layer, and that implicit layers won't be discovered by the loader.
     * Specific things tested include:
     *
     * - Ensure we cannot copy a layer(s) to a non-debuggable app's installed
     *   "data" directory (using "run-as"); and that as a result, such a layer(s)
     *   will not be discovered by the loader, regardless of the debug settings
     * - Ensures that vkEnumerateInstanceLayerProperties returns the explicit layer
     * - Ensures that if the explicit layer was given to vkCreateInstance that the
     *   loader initialized the layer
     */
    @CddTest(requirements = "7.1.4.2/C-1-5")
    @Test
    public void testExplicitLoadAndNoImplicitVulkan() throws Exception {

        // Set up to select implicit layer A, but not B
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers", VK_LAYER_A);

        // Copy layers layers A and B from our LAYERS APK to tmp
        setupLayer(VK_LAYER_A_LIB, LAYERS_APP);
        setupLayer(VK_LAYER_B_LIB, LAYERS_APP);

        // Copy them over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_A_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_A_LIB, ";", "chmod", "700", VK_LAYER_A_LIB + "\'");
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_B_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_B_LIB, ";", "chmod", "700", VK_LAYER_B_LIB + "\'");

        // Kick off our RELEASE app, told to test explicit layers
        String appStartTime = getTime();
        launchBackgroundService(RELEASE_APP, API_VULKAN, EXPLICIT_TOO);

        // Check that only layerC was discovered
        assertVkLayerDiscovery(appStartTime, VK_LAYER_A, false);
        assertVkLayerDiscovery(appStartTime, VK_LAYER_B, false);
        assertVkLayerDiscovery(appStartTime, VK_LAYER_C, true);

        // Check that only layerC was returned by vkEnumerateInstanceLayerProperties
        assertVkInstanceLayerEnumerated(appStartTime, VK_LAYER_A, false);
        assertVkInstanceLayerEnumerated(appStartTime, VK_LAYER_B, false);
        assertVkInstanceLayerEnumerated(appStartTime, VK_LAYER_C, true);

        // Check that only layerC was initialized
        assertVkLayerInitialized(appStartTime, VK_LAYER_A, false);
        assertVkLayerInitialized(appStartTime, VK_LAYER_B, false);
        assertVkLayerInitialized(appStartTime, VK_LAYER_C, true);
    }


    /**
     * Positive: This test implicitly loads 2 implicit layers (A and B, in that
     * order) and 1 explicit layer (C).  The layers should be initialized in an
     * A, B, C order.  Specific things tested include:
     *
     * - Ensure we can copy a layer(s) to, and that the layer(s) can be loaded from
     *   a debuggable app's installed "data" directory (using "run-as")
     * - Ensures that the loader discovered the explicit and implicit layers
     * - Ensures that vkEnumerateInstanceLayerProperties returns the explicit and
     *   implicit layers
     * - Ensures that if the explicit layer was given to vkCreateInstance that the
     *   loader initialized the layer (this is true since the explicit layer was not
     *   listed in the debug settings)
     * - Ensures that the implicit layers are also initialized, and that they are
     *   initialized:
     *   - In order w.r.t. each other
     *   - Before the explicit layer
     */
    @CddTest(requirements = "7.1.4.2/C-1-5")
    @Test
    public void testImplicitAndExplicitLoadOrderVulkan() throws Exception {

        // Set up layers to be loaded
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers", VK_LAYER_A + ":" + VK_LAYER_B);

        // Copy the layers from our LAYERS APK to tmp
        setupLayer(VK_LAYER_A_LIB, LAYERS_APP);
        setupLayer(VK_LAYER_B_LIB, LAYERS_APP);

        // Copy them over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_A_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_A_LIB, ";", "chmod", "700", VK_LAYER_A_LIB + "\'");
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_B_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_B_LIB, ";", "chmod", "700", VK_LAYER_B_LIB + "\'");

        // Kick off our DEBUG app, told to test explicit layers
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_VULKAN, EXPLICIT_TOO);

        // Check that layerC was returned by vkEnumerateInstanceLayerProperties
        assertVkInstanceLayerEnumerated(appStartTime, VK_LAYER_C, true);

        // Check that all 3 layers were initialized
        List<String> layerNames = List.of(VK_LAYER_A, VK_LAYER_B, VK_LAYER_C);
        assertVkLayersInitializedInOrder(appStartTime, layerNames);
    }


    /**
     * Positive: This test implicitly loads 2 implicit and 1 explicit layers (C, B,
     * and A, in that order), with one of those implicit layers having the same
     * name as the explicit layer (C).  The layers should be initialized in C, B, A
     * order.  Specific things tested include:
     *
     * - Ensure we can copy a layer(s) to, and that the layer(s) can be loaded from
     *   a debuggable app's installed "data" directory (using "run-as")
     * - Ensures that the loader discovered the layers
     * - Ensures that vkEnumerateInstanceLayerProperties returns the layers
     * - Ensures that the layers were initialized in the order specified by the
     *   debug settings, with the name of the original explicit layer before the
     *   original implicit layers
     */
    @CddTest(requirements = "7.1.4.2/C-1-5")
    @Test
    public void testExplicitAsImplicitLoadOrderVulkan() throws Exception {

        // Set up layers to be loaded
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers", VK_LAYER_C + ":" + VK_LAYER_B + ":" + VK_LAYER_A);

        // Copy the layers from our LAYERS APK to tmp
        setupLayer(VK_LAYER_B_LIB, LAYERS_APP);
        setupLayer(VK_LAYER_A_LIB, LAYERS_APP);

        // Copy them over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_B_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_B_LIB, ";", "chmod", "700", VK_LAYER_B_LIB + "\'");
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + VK_LAYER_A_LIB, "|",
                "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
                "sh", "-c", "\'cat", ">", VK_LAYER_A_LIB, ";", "chmod", "700", VK_LAYER_A_LIB + "\'");

        // Kick off our DEBUG app, told to test explicit layers
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_VULKAN, EXPLICIT_TOO);

        // Check that layerC was returned by vkEnumerateInstanceLayerProperties
        assertVkInstanceLayerEnumerated(appStartTime, VK_LAYER_C, true);

        // Check that all 3 layers were initialized
        List<String> layerNames = List.of(VK_LAYER_C, VK_LAYER_B, VK_LAYER_A);
        assertVkLayersInitializedInOrder(appStartTime, layerNames);
    }


    /**
     * Positive: This test pushes GLES layers to a debuggable app and ensures they
     * are loaded in the correct order.  Specific things tested include:
     *
     * - Ensure we can set the setting that enables implicit layers, as well as the
     *   settings for what layer(s) to enable for a single debuggable app
     * - Ensure we can copy a layer(s) to, and that the layer(s) can be loaded from
     *   a debuggable app's installed "data" directory (using "run-as")
     * - Ensure we can specify the order that implicit layers should be loaded from
     *   app's data directory
     */
    @Test
    public void testDebugLayerLoadGLES() throws Exception {

        // Set up layers to be loaded
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers_gles", GLES_LAYER_A_LIB + ":" + GLES_LAYER_B_LIB);

        // Copy the layers from our LAYERS APK to tmp
        setupLayer(GLES_LAYER_A_LIB, GLES_LAYERS_APP);
        setupLayer(GLES_LAYER_B_LIB, GLES_LAYERS_APP);

        // Copy them over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + GLES_LAYER_A_LIB, "|",
            "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
            "sh", "-c", "\'cat", ">", GLES_LAYER_A_LIB, ";", "chmod", "700", GLES_LAYER_A_LIB + "\'");
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + GLES_LAYER_B_LIB, "|",
            "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
            "sh", "-c", "\'cat", ">", GLES_LAYER_B_LIB, ";", "chmod", "700", GLES_LAYER_B_LIB + "\'");

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_GLES);

        // Check that both layers were loaded, in the correct order
        String searchStringA = "glesLayer_eglChooseConfig called in " + GLES_LAYER_A;
        LogScanResult resultA = scanLog(TAG + "," + GLES_LAYER_A + "," + GLES_LAYER_B, searchStringA, appStartTime);
        Assert.assertTrue(GLES_LAYER_A + " was not loaded", resultA.found);

        String searchStringB = "glesLayer_eglChooseConfig called in " + GLES_LAYER_B;
        LogScanResult resultB = scanLog(TAG + "," + GLES_LAYER_A + "," + GLES_LAYER_B, searchStringB, appStartTime);
        Assert.assertTrue(GLES_LAYER_B + " was not loaded", resultB.found);

        Assert.assertTrue(GLES_LAYER_A + " should be loaded before " + GLES_LAYER_B, resultA.lineNumber < resultB.lineNumber);
    }

    /**
     * Negative: This test ensures that we cannot push an implicit layer to a
     * release GLES app.  Specific things tested include:
     *
     * - Ensure we cannot copy a layer(s) to a non-debuggable GLES app's installed
     *   "data" directory (using "run-as"); and that as a result, such a layer(s)
     *   will not be discovered by the loader, regardless of the debug settings
     */
    @Test
    public void testReleaseLayerLoadGLES() throws Exception {

        // Set up a layers to be loaded for RELEASE app
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", RELEASE_APP);
        applySetting("gpu_debug_layers_gles", GLES_LAYER_A_LIB + ":" + GLES_LAYER_B_LIB);
        deleteSetting("gpu_debug_layer_app");

        // Copy a layer from our LAYERS APK to tmp
        setupLayer(GLES_LAYER_A_LIB, GLES_LAYERS_APP);

        // Attempt to copy them over to our RELEASE app (this should fail)
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + GLES_LAYER_A_LIB, "|", "run-as", RELEASE_APP,
                                   "sh", "-c", "\'cat", ">", GLES_LAYER_A_LIB, ";", "chmod", "700", GLES_LAYER_A_LIB + "\'", "||", "echo", "run-as", "failed");

        // Kick off our RELEASE app
        String appStartTime = getTime();
        launchBackgroundService(RELEASE_APP, API_GLES);

        // Ensure we don't load the layer in base dir
        String searchStringA = GLES_LAYER_A + " loaded";
        LogScanResult resultA = scanLog(TAG + "," + GLES_LAYER_A, searchStringA, appStartTime);
        Assert.assertFalse(GLES_LAYER_A + " was enumerated", resultA.found);
    }

    /**
     * Negative: This test ensures implicit GLES layers are not discovered by the
     * EGL loader with debuggable apps if "enable_gpu_debug_layers" is not enabled.
     */
    @Test
    public void testDebugNotEnabledGLES() throws Exception {

        // Ensure the global layer enable settings is NOT enabled
        applySetting("enable_gpu_debug_layers", "0");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers_gles", GLES_LAYER_A_LIB);

        // Copy a layer from our LAYERS APK to tmp
        setupLayer(GLES_LAYER_A_LIB, GLES_LAYERS_APP);

        // Copy it over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + GLES_LAYER_A_LIB, "|", "run-as", DEBUG_APP,
                                  "sh", "-c", "\'cat", ">", GLES_LAYER_A_LIB, ";", "chmod", "700", GLES_LAYER_A_LIB + "\'");

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_GLES);

        // Ensure we don't load the layer in base dir
        String searchStringA = GLES_LAYER_A + " loaded";
        LogScanResult resultA = scanLog(TAG + "," + GLES_LAYER_A, searchStringA, appStartTime);
        Assert.assertFalse(GLES_LAYER_A + " was enumerated", resultA.found);
    }

    /**
     * Negative: This test ensures layers are not discovered with debuggable GLES
     * apps if gpu_debug_app does not match.
     */
    @Test
    public void testDebugWrongAppGLES() throws Exception {

        // Ensure the gpu_debug_app does not match what we launch
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", RELEASE_APP);
        applySetting("gpu_debug_layers_gles", GLES_LAYER_A_LIB);

        // Copy a layer from our LAYERS APK to tmp
        setupLayer(GLES_LAYER_A_LIB, GLES_LAYERS_APP);

        // Copy it over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + GLES_LAYER_A_LIB, "|", "run-as", DEBUG_APP,
                                  "sh", "-c", "\'cat", ">", GLES_LAYER_A_LIB, ";", "chmod", "700", GLES_LAYER_A_LIB + "\'");

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_GLES);

        // Ensure we don't load the layer in base dir
        String searchStringA = GLES_LAYER_A + " loaded";
        LogScanResult resultA = scanLog(TAG + "," + GLES_LAYER_A, searchStringA, appStartTime);
        Assert.assertFalse(GLES_LAYER_A + " was enumerated", resultA.found);
    }

    /**
     * Negative: This test ensures implicit layers are not discovered by the EGL
     * loader with debuggable apps if "enable_gpu_debug_layers" is not enabled.
     */
    @Test
    public void testDebugNoLayersEnabledGLES() throws Exception {

        // Ensure the global layer enable settings is NOT enabled
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers_gles", "foo");

        // Copy a layer from our LAYERS APK to tmp
        setupLayer(GLES_LAYER_A_LIB, GLES_LAYERS_APP);

        // Copy it over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + GLES_LAYER_A_LIB, "|", "run-as", DEBUG_APP,
                                  "sh", "-c", "\'cat", ">", GLES_LAYER_A_LIB, ";", "chmod", "700", GLES_LAYER_A_LIB + "\'");

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_GLES);

        // Ensure layerA is not loaded
        String searchStringA = "glesLayer_eglChooseConfig called in " + GLES_LAYER_A;
        LogScanResult resultA = scanLog(TAG + "," + GLES_LAYER_A, searchStringA, appStartTime);
        Assert.assertFalse(GLES_LAYER_A + " was loaded", resultA.found);
    }

    /**
     * Positive: This test ensures we can still use properties if no GLES layers
     * are specified.
     */
    @Test
    public void testSystemPropertyEnableGLES() throws Exception {

        // Set up layerA to be loaded, but not layerB or layerC
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", RELEASE_APP);
        deleteSetting("gpu_debug_layers_gles");

        // Enable layerC (which is packaged with the RELEASE app) with system properties
        getDevice().executeAdbCommand("shell", "setprop", "debug.gles.layers " + GLES_LAYER_C_LIB);

        // Kick off our RELEASE app
        String appStartTime = getTime();
        launchBackgroundService(RELEASE_APP, API_GLES);

        // Check that both layers were loaded, in the correct order
        String searchStringA = GLES_LAYER_A + "loaded";
        LogScanResult resultA = scanLog(TAG + "," + GLES_LAYER_A, searchStringA, appStartTime);
        Assert.assertFalse(GLES_LAYER_A + " was enumerated", resultA.found);

        String searchStringC = "glesLayer_eglChooseConfig called in " + GLES_LAYER_C;
        LogScanResult resultC = scanLog(TAG + "," + GLES_LAYER_C, searchStringC, appStartTime);
        Assert.assertTrue(GLES_LAYER_C + " was not loaded", resultC.found);
    }

    /**
     * Positive: This test ensures system properties are ignored if Settings load
     * a GLES layer
     */
    @Test
    public void testSystemPropertyIgnoreGLES() throws Exception {

        // Set up layerA to be loaded, but not layerB
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers_gles", GLES_LAYER_A_LIB);

        // Copy the layers from our LAYERS APK
        setupLayer(GLES_LAYER_A_LIB, GLES_LAYERS_APP);
        setupLayer(GLES_LAYER_B_LIB, GLES_LAYERS_APP);

        // Copy them over to our DEBUG app
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + GLES_LAYER_A_LIB, "|",
            "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
            "sh", "-c", "\'cat", ">", GLES_LAYER_A_LIB, ";", "chmod", "700", GLES_LAYER_A_LIB + "\'");
        getDevice().executeAdbCommand("shell", "cat", "/data/local/tmp/" + GLES_LAYER_B_LIB, "|",
            "run-as", DEBUG_APP, "--user", Integer.toString(getDevice().getCurrentUser()),
            "sh", "-c", "\'cat", ">", GLES_LAYER_B_LIB, ";", "chmod", "700", GLES_LAYER_B_LIB + "\'");

        // Enable layerB with system properties
        getDevice().executeAdbCommand("shell", "setprop", "debug.gles.layers " + GLES_LAYER_B_LIB);

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_GLES);

        // Ensure only layerA is loaded
        String searchStringA = "glesLayer_eglChooseConfig called in " + GLES_LAYER_A;
        LogScanResult resultA = scanLog(TAG + "," + GLES_LAYER_A, searchStringA, appStartTime);
        Assert.assertTrue(GLES_LAYER_A + " was not loaded", resultA.found);

        String searchStringB = "glesLayer_eglChooseConfig called in " + GLES_LAYER_B;
        LogScanResult resultB = scanLog(TAG + "," + GLES_LAYER_B, searchStringB, appStartTime);
        Assert.assertFalse(GLES_LAYER_B + " was loaded", resultB.found);
    }

    public void testLayerLoadExternalGLES(final String APP_NAME) throws Exception {
        // Set up layers to be loaded
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", APP_NAME);
        applySetting("gpu_debug_layers_gles", GLES_LAYER_C_LIB);

        // Specify the external app that hosts layers
        applySetting("gpu_debug_layer_app", GLES_LAYERS_APP);

        // Kick off our app
        String appStartTime = getTime();
        launchBackgroundService(APP_NAME, API_GLES);

        // Check that our external layer was loaded
        String searchStringC = "glesLayer_eglChooseConfig called in " + GLES_LAYER_C;
        LogScanResult resultC = scanLog(TAG + "," + GLES_LAYER_C, searchStringC, appStartTime);
        Assert.assertTrue(GLES_LAYER_C + " was not loaded", resultC.found);
    }

    /**
     * Positive: This test ensures a debuggable GLES app can load an implicit
     * layer(s) from an external APK
     */
    @Test
    public void testDebugLayerLoadExternalGLES() throws Exception {
        testLayerLoadExternalGLES(DEBUG_APP);
    }

    /**
     * Positive: This test ensures an injectLayers GLES app can load implicit layers
     * from an external APK
     */
    @Test
    public void testInjectLayerLoadExternalGLES() throws Exception {
        testLayerLoadExternalGLES(INJECT_APP);
    }

    /**
     * Positive: This test ensures that a debuggable app can use both a Vulkan and
     * GLES layer(s) at the same time, via debug settings.  Specific things tested
     * include:
     *
     * - Ensure that we can implicitly enable an explicit layer that a debuggable
     *   app did not explicitly enable
     * - Ensure that a debuggable GLES app can load an implicit layer(s) from an
     *   external APK
     */
    @Test
    public void testMultipleExternalApps() throws Exception {

        // Set up layers to be loaded
        applySetting("enable_gpu_debug_layers", "1");
        applySetting("gpu_debug_app", DEBUG_APP);
        applySetting("gpu_debug_layers", VK_LAYER_C);
        applySetting("gpu_debug_layers_gles", GLES_LAYER_C_LIB);

        // Specify multple external apps that host layers
        applySetting("gpu_debug_layer_app", LAYERS_APP + ":" + GLES_LAYERS_APP);

        // Kick off our DEBUG app
        String appStartTime = getTime();
        launchBackgroundService(DEBUG_APP, API_BOTH);

        // Check that external layers were initialized from both apps
        assertVkLayerInitialized(appStartTime, VK_LAYER_C, true);

        String glesString = "glesLayer_eglChooseConfig called in " + GLES_LAYER_C;
        LogScanResult glesResult = scanLog(TAG + "," + GLES_LAYER_C, glesString, appStartTime);
        Assert.assertTrue(GLES_LAYER_C + " was not loaded", glesResult.found);
    }
}
