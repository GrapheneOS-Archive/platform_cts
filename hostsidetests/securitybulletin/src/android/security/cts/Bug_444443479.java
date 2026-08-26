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

package android.security.cts;

import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;
import static java.util.Collections.emptyMap;
import static java.util.Collections.singletonMap;

import android.platform.test.annotations.AsbSecurityTest;

import com.android.sts.common.tradefed.testtype.NonRootSecurityTestCase;
import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.device.ITestDevice;
import com.android.tradefed.log.LogUtil;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Map;
import java.util.UUID;

@RunWith(DeviceJUnit4ClassRunner.class)
public class Bug_444443479 extends NonRootSecurityTestCase {
    private static final String PERSONAL_APP = "Bug-444443479-personal.apk";
    private static final String PERSONAL_PKG = "com.android.security.cts.bug_444443479_personal";
    private static final String TESTWORK_APP = "Bug-444443479-testwork.apk";
    private static final String TESTWORK_PKG = "com.android.security.cts.bug_444443479_testwork";
    private static final String TEST_PREPARATION_CLASS =
            "com.android.security.cts.bug_444443479_test.TestPreparation";
    private static final String TEST_CLASS =
            "com.android.security.cts.bug_444443479_test.DeviceTest";
    private static final String IGNORED_COMPONENTS_FILE_KEY = "ignoredComponentsFile";
    private static final String IGNORED_COMPONENTS_KEY = "ignoredComponents";
    private static final String READ_IGNORED_TARGETS_METHOD = "readIgnoredTargets";

    @Test
    @AsbSecurityTest(cveBugId = 444443479)
    public void testWithApp() {
        ITestDevice device = null;
        int newUser = -1;
        Exception exception = null;
        String fileName = UUID.randomUUID().toString();
        try {
            device = getDevice();
            assumeTrue("could not disable root", device.disableAdbRoot());
            assumeTrue("Test requires multiple users", device.isMultiUserSupported());

            int primaryUser = readPrimaryUserId(device);
            newUser = createWorkUser(device, "TestWork", primaryUser);
            assumeTrue("Unable to create test user", device.startUser(newUser, /* wait */ true));
            installPackage(PERSONAL_APP, "--user " + primaryUser);
            installPackage(TESTWORK_APP, "--user " + newUser);

            // Run a test logic on the device under the primary user to generate a list of
            // components to be excluded from the test.
            assumeTrue(
                    runDeviceTestsWithArgs(
                            PERSONAL_PKG,
                            TEST_PREPARATION_CLASS,
                            READ_IGNORED_TARGETS_METHOD,
                            primaryUser,
                            singletonMap(IGNORED_COMPONENTS_FILE_KEY, fileName)));

            String excludedComponents = readExcludedComponents(device, primaryUser, fileName);

            // Run the actual test in the work user.
            runDeviceTestsWithArgs(
                    TESTWORK_PKG,
                    TEST_CLASS,
                    /* testMethodName */ null,
                    newUser,
                    excludedComponents.isEmpty()
                        ? emptyMap()
                        : singletonMap(IGNORED_COMPONENTS_KEY, excludedComponents));
        } catch (Exception e) {
            exception = e;
        } finally {
            try {
                if (newUser != -1) {
                    // Stop user
                    device.stopUser(newUser);
                    // Remove user
                    device.removeUser(newUser);
                }
                uninstallPackage(PERSONAL_PKG);
                uninstallPackage(TESTWORK_PKG);
            } catch (Exception e) {
                LogUtil.CLog.e("failed to clean up work user %d: %f", newUser, e);
                if (exception != null) {
                    exception.addSuppressed(e);
                }
            }
        }
        assumeNoException(exception);
    }

    public int readPrimaryUserId(ITestDevice device) throws DeviceNotAvailableException {
        String primaryUserIdOutput = device.executeShellCommand("cmd user get-main-user").trim();
        if (primaryUserIdOutput.isEmpty()) {
            LogUtil.CLog.w("Failed to get primary user ID, use 0 as default");
        } else {
            try {
                return Integer.parseInt(primaryUserIdOutput);
            } catch (NumberFormatException e) {
                LogUtil.CLog.w(
                        "Failed to get primary user ID (can not parse \"%s\" as integer), use 0 as "
                        + "default",
                        primaryUserIdOutput);
            }
        }
        return 0;
    }

    private int createWorkUser(ITestDevice device, String name, int primaryUser)
            throws DeviceNotAvailableException, IllegalStateException {
        String command =
                "pm create-user --profileOf " + primaryUser + " --managed " + name;
        final String output = device.executeShellCommand(command);
        if (output.startsWith("Success")) {
            try {
                return Integer.parseInt(output.substring(output.lastIndexOf(" ")).trim());
            } catch (NumberFormatException e) {
                LogUtil.CLog.e("Failed to parse result: %s", output);
            }
        }
        throw new IllegalStateException(String.format("Failed to create user: %s", output));
    }

    private boolean runDeviceTestsWithArgs(
            String testPkg,
            String testClassName,
            String testMethodName,
            int userId,
            Map<String, String> testArgs)
            throws DeviceNotAvailableException {
        final String testRunner = "androidx.test.runner.AndroidJUnitRunner";
        final long defaultTestTimeoutMs = 60 * 1000L;
        final long defaultMaxTimeoutToOutputMs = 60 * 1000L; // 1min
        return runDeviceTests(
                getDevice(),
                testRunner,
                testPkg,
                testClassName,
                testMethodName,
                userId,
                defaultTestTimeoutMs,
                defaultMaxTimeoutToOutputMs,
                /* maxInstrumentationTimeoutMillis */ 0L,
                /* checkResults */ true,
                /* isHiddenApiCheckDisabled */ false,
                testArgs);
    }

    private static String readExcludedComponents(ITestDevice device, int userId, String fileName)
            throws DeviceNotAvailableException {
        String filePath = createFilePath(fileName, userId);
        return device.executeShellCommand("cat " + filePath).trim();
    }

    private static String createFilePath(String fileName, int userId) {
        return "/storage/emulated/" + userId + "/Android/data/" + PERSONAL_PKG + "/files/" + fileName;
    }
}
