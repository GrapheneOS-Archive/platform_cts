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
package android.media.router.cts;


import com.android.compatibility.common.tradefed.build.CompatibilityBuildHelper;
import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.invoker.TestInformation;
import com.android.tradefed.log.LogUtil;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;

import org.junit.Before;

import java.io.FileNotFoundException;

public class BaseMediaRouter2HostSideTest extends BaseHostJUnit4Test {
    /** The maximum period of time to wait for a scan request to take effect, in milliseconds. */
    protected static final long WAIT_MS_SCAN_PROPAGATION = 3000;

    // The hardware timeout multiplier is used to adjust specific tests' timeouts for different
    // devices. We use zero as the uninitialized value to ensure initialization. This means the test
    // will definitely fail if someone inadvertently breaks this field's initialization. This
    // prevents the alternative, which is test flakiness.
    private long mTimeoutMultiplier = 0;

    @Before
    public void setUpTimeouMultiplier() throws DeviceNotAvailableException {
        mTimeoutMultiplier = getDevice().getIntProperty("ro.hw_timeout_multiplier", 1);
    }

    protected boolean forceStopAndWaitForRunningStatus(String packageName) throws Throwable {
        getDevice().executeShellCommand("am force-stop " + packageName);
        return waitForPackageRunningStatus(
                packageName, /* isPackageExpectedToRun= */ false);
    }

    /**
     * Blocks execution until the package with the given name has the given running status.
     *
     * @param packageName The name of the package to check the running status for.
     * @param isPackageExpectedToRun True if the expected running status is "running", and false if
     *     the expected running status is "not running".
     */
    protected boolean waitForPackageRunningStatus(
            String packageName, boolean isPackageExpectedToRun) throws Throwable {
        long start = System.currentTimeMillis();
        long timeoutMs = WAIT_MS_SCAN_PROPAGATION * mTimeoutMultiplier;
        while (isPackageRunning(packageName) != isPackageExpectedToRun) {
            if (System.currentTimeMillis() - start > timeoutMs) {
                return false;
            }
            Thread.sleep(/* millis= */ 200); // Wait a bit before we call adb again.
        }
        return true;
    }

    protected boolean isPackageRunning(String packageName) throws DeviceNotAvailableException {
        return !getDevice().executeShellCommand("pidof " + packageName).isEmpty();
    }

    protected static void installTestApp(TestInformation testInfo, String apkName)
            throws FileNotFoundException, DeviceNotAvailableException {
        LogUtil.CLog.d("Installing app " + apkName);
        CompatibilityBuildHelper buildHelper =
                new CompatibilityBuildHelper(testInfo.getBuildInfo());
        final String result =
                testInfo.getDevice()
                        .installPackage(
                                buildHelper.getTestFile(apkName),
                                /* reinstall= */ true,
                                /* grantPermissions= */ true,
                                /* allow test apps= */ "-t",
                                "--abi",
                                testInfo.getContext()
                                        .getConfigurationDescriptor()
                                        .getAbi()
                                        .getName());
        if (result != null) {
            throw new RuntimeException("Failed to install " + apkName + ": " + result);
        }
    }
}
