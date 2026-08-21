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

package com.android.cts.packagemanager.stats.host;

import static com.android.cts.packagemanager.stats.host.Utils.isPiaMetricsSupported;

import static org.junit.Assume.assumeTrue;

import android.cts.statsdatom.lib.AtomTestUtils;
import android.cts.statsdatom.lib.ConfigUtils;
import android.cts.statsdatom.lib.DeviceUtils;
import android.cts.statsdatom.lib.ReportUtils;

import com.android.os.StatsLog;
import com.android.os.packagemanager.InstallStage;
import com.android.os.packagemanager.PackageInstallerActivityDialogActionReported;
import com.android.os.packagemanager.PackageInstallerActivityDialogActionReported.UserAction;
import com.android.os.packagemanager.PackagemanagerExtensionAtoms;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.RunUtil;

import com.google.common.truth.Truth;
import com.google.protobuf.ExtensionRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(DeviceJUnit4ClassRunner.class)
public class PackageInstallerActivityDialogActionReportedStatsTest extends BaseHostJUnit4Test {

    private static final String DEVICE_TEST_PKG = "android.packageinstaller.install.cts";
    private static final String DEVICE_TEST_CLASS = ".PiaTelemetryTrackerTest";

    private static final String DEVICE_TEST_PKG_CUJ =
            "android.packageinstaller.criticaluserjourney.cts.installation";
    private static final String DEVICE_TEST_CLASS_INSTALLATION_VIA_INTENT_ACTION =
            "android.packageinstaller.criticaluserjourney.cts.InstallationViaIntentActionViewTest";

    @Before
    public void setUp() throws Exception {
        ConfigUtils.removeConfig(getDevice());
        ReportUtils.clearReports(getDevice());
        assumeTrue(isPiaMetricsSupported(getDevice()));
    }

    @After
    public void tearDown() throws Exception {
        ConfigUtils.removeConfig(getDevice());
        ReportUtils.clearReports(getDevice());
    }

    @Test
    public void testPiaInstall_uriBasedInstall_DialogActionReported() throws Exception {
        String piPackageName = getPackageInstallerPackageName();
        Truth.assertThat(piPackageName).isNotNull();

        ConfigUtils.uploadConfigForPushedAtom(
                getDevice(),
                piPackageName,
                PackagemanagerExtensionAtoms
                        .PACKAGE_INSTALLER_ACTIVITY_DIALOG_ACTION_REPORTED_FIELD_NUMBER);

        DeviceUtils.runDeviceTests(
                getDevice(),
                DEVICE_TEST_PKG,
                DEVICE_TEST_CLASS,
                "testTracker_UriBasedInstall_ExecutesWithoutCrashing");

        RunUtil.getDefault().sleep(AtomTestUtils.WAIT_TIME_LONG);

        ExtensionRegistry registry = ExtensionRegistry.newInstance();
        PackagemanagerExtensionAtoms.registerAllExtensions(registry);

        List<StatsLog.EventMetricData> data =
                ReportUtils.getEventMetricDataList(getDevice(), registry);
        Truth.assertThat(data).isNotEmpty();

        boolean foundTargetAtom = false;
        for (StatsLog.EventMetricData event : data) {
            if (event.getAtom()
                    .hasExtension(
                            PackagemanagerExtensionAtoms
                                    .packageInstallerActivityDialogActionReported)) {
                PackageInstallerActivityDialogActionReported atom =
                        event.getAtom()
                                .getExtension(
                                        PackagemanagerExtensionAtoms
                                                .packageInstallerActivityDialogActionReported);

                Truth.assertThat(atom.getInstallStagesList().size()).isGreaterThan(0);
                Truth.assertThat(atom.getUserActionsList().size()).isGreaterThan(0);

                Truth.assertThat(atom.getUserActionsList())
                        .containsExactly(UserAction.ACTION_POSITIVE);
                Truth.assertThat(atom.getInstallStagesList())
                        .containsExactly(InstallStage.STAGE_INSTALL_CONFIRMATION_SCREEN);

                foundTargetAtom = true;
                break;
            }
        }

        Truth.assertThat(foundTargetAtom).isTrue();
    }

    @Test
    public void testPiaInstall_installFailed_DialogActionReported() throws Exception {
        String piPackageName = getPackageInstallerPackageName();
        Truth.assertThat(piPackageName).isNotNull();

        ConfigUtils.uploadConfigForPushedAtom(
                getDevice(),
                piPackageName,
                PackagemanagerExtensionAtoms
                        .PACKAGE_INSTALLER_ACTIVITY_DIALOG_ACTION_REPORTED_FIELD_NUMBER);

        DeviceUtils.runDeviceTests(
                getDevice(),
                DEVICE_TEST_PKG,
                DEVICE_TEST_CLASS,
                "testTracker_InstallFails_ExecutesWithoutCrashing");

        RunUtil.getDefault().sleep(AtomTestUtils.WAIT_TIME_LONG);

        ExtensionRegistry registry = ExtensionRegistry.newInstance();
        PackagemanagerExtensionAtoms.registerAllExtensions(registry);

        List<StatsLog.EventMetricData> data =
                ReportUtils.getEventMetricDataList(getDevice(), registry);
        Truth.assertThat(data).isNotEmpty();

        boolean foundTargetAtom = false;
        for (StatsLog.EventMetricData event : data) {
            if (event.getAtom()
                    .hasExtension(
                            PackagemanagerExtensionAtoms
                                    .packageInstallerActivityDialogActionReported)) {
                PackageInstallerActivityDialogActionReported atom =
                        event.getAtom()
                                .getExtension(
                                        PackagemanagerExtensionAtoms
                                                .packageInstallerActivityDialogActionReported);

                Truth.assertThat(atom.getInstallStagesList().size()).isGreaterThan(0);
                Truth.assertThat(atom.getUserActionsList().size()).isGreaterThan(0);

                Truth.assertThat(atom.getUserActionsList()).contains(UserAction.ACTION_NEGATIVE);
                Truth.assertThat(atom.getInstallStagesList())
                        .containsExactly(InstallStage.STAGE_INSTALL_CONFIRMATION_SCREEN);

                foundTargetAtom = true;
                break;
            }
        }

        Truth.assertThat(foundTargetAtom).isTrue();
    }

    @Test
    public void testNewInstall_launchGrantPermission_installButton_successDialogActionReported()
            throws Exception {
        String piPackageName = getPackageInstallerPackageName();
        Truth.assertThat(piPackageName).isNotNull();

        ConfigUtils.uploadConfigForPushedAtom(
                getDevice(),
                piPackageName,
                PackagemanagerExtensionAtoms
                        .PACKAGE_INSTALLER_ACTIVITY_DIALOG_ACTION_REPORTED_FIELD_NUMBER);

        DeviceUtils.runDeviceTests(
                getDevice(),
                DEVICE_TEST_PKG_CUJ,
                DEVICE_TEST_CLASS_INSTALLATION_VIA_INTENT_ACTION,
                "newInstall_launchGrantPermission_installButton_success");

        RunUtil.getDefault().sleep(AtomTestUtils.WAIT_TIME_LONG);

        ExtensionRegistry registry = ExtensionRegistry.newInstance();
        PackagemanagerExtensionAtoms.registerAllExtensions(registry);

        List<StatsLog.EventMetricData> data =
                ReportUtils.getEventMetricDataList(getDevice(), registry);
        Truth.assertThat(data).isNotEmpty();

        boolean foundTargetAtom = false;
        for (StatsLog.EventMetricData event : data) {
            if (event.getAtom()
                    .hasExtension(
                            PackagemanagerExtensionAtoms
                                    .packageInstallerActivityDialogActionReported)) {
                PackageInstallerActivityDialogActionReported atom =
                        event.getAtom()
                                .getExtension(
                                        PackagemanagerExtensionAtoms
                                                .packageInstallerActivityDialogActionReported);

                Truth.assertThat(atom.getInstallStagesList().size()).isGreaterThan(0);
                Truth.assertThat(atom.getUserActionsList().size()).isGreaterThan(0);

                Truth.assertThat(atom.getUserActionsList())
                        .containsExactly(UserAction.ACTION_POSITIVE, UserAction.ACTION_POSITIVE);
                Truth.assertThat(atom.getInstallStagesList())
                        .containsExactly(
                                InstallStage.STAGE_INSTALL_UNKNOWN_APP_THREE_BUTTON_SCREEN,
                                InstallStage.STAGE_INSTALL_CONFIRMATION_SCREEN);

                foundTargetAtom = true;
                break;
            }
        }

        Truth.assertThat(foundTargetAtom).isTrue();
    }

    private String getPackageInstallerPackageName() throws Exception {
        String command =
                "cmd package resolve-activity --brief"
                        + " -a android.intent.action.INSTALL_PACKAGE"
                        + " -d content://com.example/"
                        + " -t application/vnd.android.package-archive";
        String output = getDevice().executeShellCommand(command);
        if (output == null) {
            return null;
        }
        for (String line : output.split("\\r?\\n")) {
            line = line.trim();
            if (line.contains("/")) {
                String[] parts = line.split("/");
                if (parts.length > 0) {
                    return parts[0].trim();
                }
            }
        }
        return null;
    }
}
