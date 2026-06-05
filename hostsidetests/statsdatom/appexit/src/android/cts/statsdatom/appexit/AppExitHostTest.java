/*
 * Copyright (C) 2021 The Android Open Source Project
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

package android.cts.statsdatom.appexit;

import static android.app.AppExitReasonCode.REASON_EXIT_SELF;
import static android.app.AppExitReasonCode.REASON_OTHER;
import static android.app.AppExitReasonCode.REASON_PERMISSION_CHANGE;
import static android.app.AppExitSubReasonCode.SUBREASON_ISOLATED_NOT_NEEDED;
import static android.app.Importance.IMPORTANCE_CACHED;
import static android.app.Importance.IMPORTANCE_SERVICE;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import android.app.cts.AppExitInfoConstants;
import android.cts.statsdatom.lib.AtomTestUtils;
import android.cts.statsdatom.lib.ConfigUtils;
import android.cts.statsdatom.lib.DeviceUtils;
import android.cts.statsdatom.lib.ReportUtils;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.host.HostFlagsValueProvider;

import com.android.os.AtomsProto;
import com.android.os.StatsLog;
import com.android.tradefed.build.IBuildInfo;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.IBuildReceiver;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.RunUtil;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Host-side test for AppExitInfo statsd atoms.
 *
 * <p>This test leverages the device-side CTS test {@link
 * android.app.cts.ActivityManagerAppExitInfoTest} to trigger specific app exit scenarios (e.g.,
 * crashes, self-exits, kills) on the device. It then verifies that the corresponding statsd atoms
 * are correctly logged on the host side.
 */
@RunWith(DeviceJUnit4ClassRunner.class)
public class AppExitHostTest extends BaseHostJUnit4Test implements IBuildReceiver {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            HostFlagsValueProvider.createCheckFlagsRule(this::getDevice);

    private IBuildInfo mCtsBuild;

    @Before
    public void setUp() throws Exception {
        assertThat(mCtsBuild).isNotNull();
        ConfigUtils.removeConfig(getDevice());
        ReportUtils.clearReports(getDevice());
        DeviceUtils.installTestApp(
                getDevice(),
                AppExitInfoConstants.TEST_APK,
                AppExitInfoConstants.TEST_PKG,
                mCtsBuild);
        DeviceUtils.installTestApp(
                getDevice(),
                AppExitInfoConstants.HELPER_APK1,
                AppExitInfoConstants.HELPER_PKG1,
                mCtsBuild);
        DeviceUtils.installTestApp(
                getDevice(),
                AppExitInfoConstants.HELPER_APK2,
                AppExitInfoConstants.STUB_PACKAGE_NAME,
                mCtsBuild);
        RunUtil.getDefault().sleep(AtomTestUtils.WAIT_TIME_LONG);
        getDevice()
                .executeShellCommand(
                        "cmd deviceidle tempwhitelist -r " + AppExitInfoConstants.HELPER_PKG1);
        getDevice()
                .executeShellCommand(
                        "cmd deviceidle tempwhitelist -r "
                                + AppExitInfoConstants.STUB_PACKAGE_NAME);
        getDevice()
                .executeShellCommand(
                        "pm grant "
                                + AppExitInfoConstants.TEST_PKG
                                + " "
                                + AppExitInfoConstants.PERM_PACKAGE_USAGE_STATS);
        getDevice()
                .executeShellCommand(
                        "pm grant "
                                + AppExitInfoConstants.TEST_PKG
                                + " "
                                + AppExitInfoConstants.PERM_READ_LOGS);
    }

    @After
    public void tearDown() throws Exception {
        ConfigUtils.removeConfig(getDevice());
        ReportUtils.clearReports(getDevice());
        getDevice()
                .executeShellCommand(
                        "pm revoke "
                                + AppExitInfoConstants.TEST_PKG
                                + " "
                                + AppExitInfoConstants.PERM_PACKAGE_USAGE_STATS);
        getDevice()
                .executeShellCommand(
                        "pm revoke "
                                + AppExitInfoConstants.TEST_PKG
                                + " "
                                + AppExitInfoConstants.PERM_READ_LOGS);
        DeviceUtils.uninstallTestApp(getDevice(), AppExitInfoConstants.TEST_PKG);
        DeviceUtils.uninstallTestApp(getDevice(), AppExitInfoConstants.HELPER_PKG1);
        DeviceUtils.uninstallTestApp(getDevice(), AppExitInfoConstants.STUB_PACKAGE_NAME);
    }

    @Override
    public void setBuild(IBuildInfo buildInfo) {
        mCtsBuild = buildInfo;
    }

    @Test
    public void testLogStatsdPermChanged() throws Exception {
        final String helperPackage = AppExitInfoConstants.STUB_PACKAGE_NAME;
        final int expectedUid = getAppUid(helperPackage);
        performLogStatsdTest(
                "testPermissionChange",
                helperPackage,
                1,
                appDied -> {
                    assertThat(appDied.getUid()).isEqualTo(expectedUid);
                    assertThat(appDied.getProcessName()).isEqualTo(helperPackage);
                    assertThat(appDied.getReason()).isEqualTo(REASON_PERMISSION_CHANGE);
                    assertThat(appDied.getImportance()).isEqualTo(IMPORTANCE_CACHED);
                    assertThat(appDied.getPss()).isAtLeast(0);
                    assertThat(appDied.getRss()).isAtLeast(0);
                });
    }

    @Test
    @RequiresFlagsEnabled(
            com.android.server.am.Flags
                    .FLAG_PREPEND_CLIENT_PACKAGE_TO_EXTERNAL_SERVICE_PROCESS_NAME)
    public void testLogStatsdOther() throws Exception {
        final String helperPackage = AppExitInfoConstants.HELPER_PKG1;
        final int expectedUid = getAppUid(AppExitInfoConstants.TEST_PKG);
        performLogStatsdTest(
                "testOther",
                AppExitInfoConstants.TEST_PKG,
                2,
                appDied -> {
                    assertThat(appDied.getUid()).isEqualTo(expectedUid);
                    assertThat(appDied.getProcessName())
                            .isEqualTo(
                                    AppExitInfoConstants.TEST_PKG
                                            + ":"
                                            + helperPackage
                                            + ":android.externalservice.service"
                                            + ".ExternalServiceWithZygote");
                    assertThat(appDied.getReason()).isEqualTo(REASON_OTHER);
                    assertThat(appDied.getSubReason()).isEqualTo(SUBREASON_ISOLATED_NOT_NEEDED);
                    assertThat(appDied.getImportance()).isEqualTo(IMPORTANCE_SERVICE);
                });
    }

    @Test
    @RequiresFlagsDisabled(
            com.android.server.am.Flags
                    .FLAG_PREPEND_CLIENT_PACKAGE_TO_EXTERNAL_SERVICE_PROCESS_NAME)
    public void testLogStatsdOther_legacyProcName() throws Exception {
        final String helperPackage = AppExitInfoConstants.HELPER_PKG1;
        final int expectedUid = getAppUid(AppExitInfoConstants.TEST_PKG);
        performLogStatsdTest(
                "testOther",
                AppExitInfoConstants.TEST_PKG,
                2,
                appDied -> {
                    assertThat(appDied.getUid()).isEqualTo(expectedUid);
                    assertThat(appDied.getProcessName())
                            .isEqualTo(
                                    helperPackage
                                            + ":android.externalservice.service"
                                            + ".ExternalServiceWithZygote");
                    assertThat(appDied.getReason()).isEqualTo(REASON_OTHER);
                    assertThat(appDied.getSubReason()).isEqualTo(SUBREASON_ISOLATED_NOT_NEEDED);
                    assertThat(appDied.getImportance()).isEqualTo(IMPORTANCE_SERVICE);
                });
    }

    @Test
    public void testLogStatsdExitSelf() throws Exception {
        final String helperPackage = AppExitInfoConstants.STUB_PACKAGE_NAME;
        final int expectedUid = getAppUid(helperPackage);
        performLogStatsdTest(
                "testExitCode",
                helperPackage,
                1,
                appDied -> {
                    assertThat(appDied.getUid()).isEqualTo(expectedUid);
                    assertThat(appDied.getProcessName()).isEqualTo(helperPackage);
                    assertThat(appDied.getReason()).isEqualTo(REASON_EXIT_SELF);
                    assertThat(appDied.getExitStatus()).isEqualTo(AppExitInfoConstants.EXIT_CODE);
                });
    }

    /**
     * Helper method to run a device-side test and verify the resulting statsd atom.
     *
     * @param testMethod The name of the method in {@link
     *     android.app.cts.ActivityManagerAppExitInfoTest} to execute.
     * @param targetPackage The package name expected in the logged atom.
     * @param expectedSize The expected number of atoms to be collected.
     * @param verifier The consumer to verify the collected atom.
     */
    private void performLogStatsdTest(
            String testMethod,
            String targetPackage,
            int expectedSize,
            Consumer<AtomsProto.AppProcessDied> verifier)
            throws Exception {
        final int atomTag = AtomsProto.Atom.APP_PROCESS_DIED_FIELD_NUMBER;

        ConfigUtils.removeConfig(getDevice());
        ReportUtils.clearReports(getDevice());
        ConfigUtils.uploadConfigForPushedAtomWithUid(getDevice(), targetPackage,
                atomTag, /* useUidAttributionChain= */ false);

        DeviceUtils.runDeviceTests(
                getDevice(),
                AppExitInfoConstants.TEST_PKG,
                AppExitInfoConstants.TEST_CLASS,
                testMethod);

        List<StatsLog.EventMetricData> data = ReportUtils.getEventMetricDataList(getDevice());

        assertThat(data).isNotNull();
        assertThat(data.size()).isEqualTo(expectedSize);

        verifier.accept(data.get(0).getAtom().getAppProcessDied());
    }

    private int getAppUid(String pkgName) throws Exception {
        final int currentUser = getDevice().getCurrentUser();
        final String uidLine =
                getDevice()
                        .executeShellCommand(
                                "cmd package list packages -U --user "
                                        + currentUser
                                        + " "
                                        + pkgName);
        final Pattern pattern = Pattern.compile("package:" + pkgName + " uid:(\\d+)");
        final Matcher matcher = pattern.matcher(uidLine);
        assertWithMessage("Pkg not found: " + pkgName).that(matcher.find()).isTrue();
        final int appUid = Integer.parseInt(matcher.group(1));
        return appUid;
    }
}
