/*
 * Copyright (C) 2017 The Android Open Source Project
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

package android.inputmethodservice.cts.hostside;

import static android.inputmethodservice.cts.common.BusyWaitUtils.pollingCheck;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.inputmethodservice.cts.common.EditTextAppConstants;
import android.inputmethodservice.cts.common.EventProviderConstants.EventTableConstants;
import android.inputmethodservice.cts.common.Ime1Constants;
import android.inputmethodservice.cts.common.Ime2Constants;
import android.inputmethodservice.cts.common.test.DeviceTestConstants;
import android.inputmethodservice.cts.common.test.ShellCommandUtils;
import android.inputmethodservice.cts.common.test.TestInfo;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.AppModeInstant;

import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.testtype.junit4.DeviceTestRunOptions;
import com.android.tradefed.util.CommandStatus;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.TimeUnit;

/**
 * Test general lifecycle events around InputMethodService.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
public class InputMethodServiceLifecycleTest extends BaseHostJUnit4Test {

    private static final long PACKAGE_OP_TIMEOUT = TimeUnit.SECONDS.toMillis(15);

    /** The device's current user id */
    private int mCurrentUserId;

    /**
     * Set up test case.
     */
    @Before
    public void setUp() throws Exception {
        cleanUpTestImes();

        shell(ShellCommandUtils.deleteContent(EventTableConstants.CONTENT_URI));
        mCurrentUserId = getDevice().getCurrentUser();
        installPackageAsUser(DeviceTestConstants.APK,
                true /* grantPermission */, mCurrentUserId, "-r");
    }

    /**
     * Tear down test case.
     */
    @After
    public void tearDown() throws Exception {
        shell(ShellCommandUtils.resetImes(mCurrentUserId));
    }

    /**
     * Install an app apk file synchronously.
     *
     * <p>This methods waits until package is available in PackageManger</p>
     *
     * <p>Note: For installing IME APKs use {@link #installImePackageSync(String, String)}
     * instead.</p>
     *
     * @param apkFileName App apk to install
     * @param packageName packageName of the installed apk
     * @param options     adb shell install options.
     */
    private void installPackageSync(
            String apkFileName, String packageName, String... options) throws Exception {
        installPackageAsUser(apkFileName, true /* grantPermission */, mCurrentUserId, options);
        pollingCheck(() ->
                        shell(ShellCommandUtils.listPackage(packageName)).contains(packageName),
                PACKAGE_OP_TIMEOUT,
                packageName + " should be installed.");
    }

    /**
     * Install IME packages synchronously.
     *
     * <p>This method verifies that IME is available in IMMS.</p>
     *
     * @param apkFileName    IME apk to install
     * @param imeId          of the IME being installed.
     * @param forceQueryable True to enable ime becoming visible on the device.
     */
    private void installImePackageSync(String apkFileName, String imeId, boolean forceQueryable)
            throws Exception {
        final DeviceTestRunOptions options = new DeviceTestRunOptions(null /* unused */);
        options.setApkFileName(apkFileName);
        options.setInstallArgs("-r");
        options.setForceQueryable(forceQueryable);
        options.setUserId(mCurrentUserId);
        installPackage(options);
        waitUntilImesAreAvailable(imeId);
    }

    /**
     * @see #installImePackageSync(String, String, boolean)
     */
    private void installImePackageSync(String apkFileName, String imeId) throws Exception {
        installImePackageSync(apkFileName, imeId, true /* forceQueryable */);
    }

    private void installPossibleInstantPackage(
            String apkFileName, String packageName, boolean instant) throws Exception {
        if (instant) {
            installPackageSync(apkFileName, packageName, "-r", "--instant");
        } else {
            installPackageSync(apkFileName, packageName, "-r");
        }
    }

    private void testSwitchToHandwritingIme(boolean instant) throws Exception {
        installPossibleInstantPackage(
                EditTextAppConstants.APK, EditTextAppConstants.PACKAGE, instant);
        shell(ShellCommandUtils.waitForBroadcastBarrier());
        installImePackageSync(Ime1Constants.APK, Ime1Constants.IME_ID);
        installImePackageSync(Ime2Constants.APK, Ime2Constants.IME_ID);
        shell(ShellCommandUtils.waitForBroadcastBarrier());
        shell(ShellCommandUtils.enableIme(Ime1Constants.IME_ID, mCurrentUserId));
        shell(ShellCommandUtils.enableIme(Ime2Constants.IME_ID, mCurrentUserId));
        waitUntilImesAreEnabled(Ime1Constants.IME_ID, Ime2Constants.IME_ID);
        shell(ShellCommandUtils.setCurrentImeSync(Ime1Constants.IME_ID, mCurrentUserId));

        assertTrue(runDeviceTestMethod(DeviceTestConstants.TEST_SWITCH_TO_HANDWRITING_INPUT));
    }

    /**
     * Test IME switching to stylus handwriting capable IME reports so for full (non-instant) apps.
     */
    @AppModeFull
    @Test
    public void testSwitchToHandwritingImeFull() throws Exception {
        testSwitchToHandwritingIme(false);
    }

    /**
     * TTest IME switching to stylus handwriting capable IME reports so for instant apps.
     */
    @AppModeInstant
    @Test
    public void testSwitchToHandwritingImeInstant() throws Exception {
        testSwitchToHandwritingIme(true);
    }

    private void testSwitchToNextInput(boolean instant, boolean imeForceQueryable)
            throws Exception {
        installPossibleInstantPackage(
                EditTextAppConstants.APK, EditTextAppConstants.PACKAGE, instant);
        installImePackageSync(Ime1Constants.APK, Ime1Constants.IME_ID, imeForceQueryable);
        installImePackageSync(Ime2Constants.APK, Ime2Constants.IME_ID, imeForceQueryable);
        shell(ShellCommandUtils.waitForBroadcastBarrier());
        shell(ShellCommandUtils.enableIme(Ime1Constants.IME_ID, mCurrentUserId));
        // Make sure that there is at least one more IME that specifies
        // supportsSwitchingToNextInputMethod="true"
        shell(ShellCommandUtils.enableIme(Ime2Constants.IME_ID, mCurrentUserId));
        waitUntilImesAreEnabled(Ime1Constants.IME_ID, Ime2Constants.IME_ID);
        shell(ShellCommandUtils.setCurrentImeSync(Ime1Constants.IME_ID, mCurrentUserId));

        assertTrue(runDeviceTestMethod(DeviceTestConstants.TEST_SWITCH_NEXT_INPUT));
    }

    /**
     * Test "InputMethodService#switchToNextInputMethod" API for full (non-instant) apps.
     */
    @AppModeFull
    @Test
    public void testSwitchToNextInputFull() throws Exception {
        testSwitchToNextInput(false, true /* imeForceQueryable */);
    }

    /**
     * Test "InputMethodService#switchToNextInputMethod" API for instant apps.
     */
    @AppModeInstant
    @Test
    public void testSwitchToNextInputInstant() throws Exception {
        testSwitchToNextInput(true, true /* imeForceQueryable */);
    }

    /**
     * Test "InputMethodService#switchToNextInputMethod" API for full (non-instant) apps.
     */
    @AppModeFull
    @Test
    public void testSwitchToNextInputFull_callerCannotSeeTargetInput() throws Exception {
        testSwitchToNextInput(false, false /* imeForceQueryable */);
    }

    /**
     * Test "InputMethodService#switchToNextInputMethod" API for instant apps.
     */
    @AppModeInstant
    @Test
    public void testSwitchToNextInputInstant_callerCannotSeeTargetInput() throws Exception {
        testSwitchToNextInput(true, false /* imeForceQueryable */);
    }

    private void testSwitchToPreviousInput(boolean instant, boolean imeForceQueryable)
            throws Exception {
        installPossibleInstantPackage(
                EditTextAppConstants.APK, EditTextAppConstants.PACKAGE, instant);
        installImePackageSync(Ime1Constants.APK, Ime1Constants.IME_ID, imeForceQueryable);
        installImePackageSync(Ime2Constants.APK, Ime2Constants.IME_ID, imeForceQueryable);
        shell(ShellCommandUtils.waitForBroadcastBarrier());
        shell(ShellCommandUtils.enableIme(Ime1Constants.IME_ID, mCurrentUserId));
        shell(ShellCommandUtils.enableIme(Ime2Constants.IME_ID, mCurrentUserId));
        waitUntilImesAreEnabled(Ime1Constants.IME_ID, Ime2Constants.IME_ID);
        shell(ShellCommandUtils.setCurrentImeSync(Ime1Constants.IME_ID, mCurrentUserId));

        assertTrue(runDeviceTestMethod(DeviceTestConstants.TEST_SWITCH_PREVIOUS_INPUT));
    }

    /**
     * Test "InputMethodService#switchToPreviousInputMethod" API for full (non-instant) apps.
     */
    @AppModeFull
    @Test
    public void testSwitchToPreviousInputFull() throws Exception {
        testSwitchToPreviousInput(false, true /* imeForceQueryable */);
    }

    /**
     * Test "InputMethodService#switchToPreviousInputMethod" API for instant apps.
     */
    @AppModeInstant
    @Test
    public void testSwitchToPreviousInputInstant() throws Exception {
        testSwitchToPreviousInput(true, true /* imeForceQueryable */);
    }

    /**
     * Test "InputMethodService#switchToPreviousInputMethod" API for full (non-instant) apps.
     */
    @AppModeFull
    @Test
    public void testSwitchToPreviousInputFull_callerCannotSeeTargetInput() throws Exception {
        testSwitchToPreviousInput(false, false /* imeForceQueryable */);
    }

    /**
     * Test "InputMethodService#switchToPreviousInputMethod" API for instant apps.
     */
    @AppModeInstant
    @Test
    public void testSwitchToPreviousInputInstant_callerCannotSeeTargetInput() throws Exception {
        testSwitchToPreviousInput(true, false /* imeForceQueryable */);
    }

    private boolean runDeviceTestMethod(TestInfo deviceTest) throws Exception {
        return runDeviceTests(deviceTest.testPackage, deviceTest.testClass, deviceTest.testMethod);
    }

    private String shell(String command) throws Exception {
        final var result = getDevice().executeShellV2Command(command);
        if (!CommandStatus.SUCCESS.equals(result.getStatus())) {
            fail(String.format("Failed command '%s', returned:\nstdout:%s\nstderr:%s",
                    command, result.getStdout(), result.getStderr()));
        }
        return result.getStdout().trim();
    }

    private void cleanUpTestImes() throws Exception {
        uninstallPackageSyncIfExists(Ime1Constants.PACKAGE);
        uninstallPackageSyncIfExists(Ime2Constants.PACKAGE);
    }

    private void uninstallPackageSyncIfExists(String packageName) throws Exception {
        if (isPackageInstalled(getDevice(), packageName)) {
            uninstallPackage(getDevice(), packageName);
            pollingCheck(() -> !isPackageInstalled(getDevice(), packageName), PACKAGE_OP_TIMEOUT,
                    packageName + " should be uninstalled.");
        }
    }

    /**
     * Wait until IMEs are available in IMMS.
     */
    private void waitUntilImesAreAvailable(String... imeIds) throws Exception {
        waitUntilImesAreAvailableOrEnabled(false, imeIds);
    }

    /**
     * Wait until IMEs are enabled in IMMS.
     */
    private void waitUntilImesAreEnabled(String... imeIds) throws Exception {
        waitUntilImesAreAvailableOrEnabled(true, imeIds);
    }

    private void waitUntilImesAreAvailableOrEnabled(
            boolean shouldBeEnabled, String... imeIds) throws Exception {
        final String cmd = shouldBeEnabled
                ? ShellCommandUtils.getEnabledImes(mCurrentUserId)
                : ShellCommandUtils.getAvailableImes(mCurrentUserId);
        for (String imeId : imeIds) {
            pollingCheck(() -> shell(cmd).contains(imeId), PACKAGE_OP_TIMEOUT,
                    imeId + " should be " + (shouldBeEnabled ? "enabled." : "available."));
        }
    }
}
