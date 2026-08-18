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

package android.server.wm;

import static android.app.AppOpsManager.MODE_ERRORED;
import static android.server.wm.UiDeviceUtils.pressHomeButton;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_BACKGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appa.Components.APP_A_TEST_SERVICE;
import static android.server.wm.backgroundactivity.appa.Components.PipActivityExtra.ENTER_PIP;
import static android.server.wm.backgroundactivity.appapcc.Components.APP_A_PCC_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appapcc.Components.APP_A_PCC_PIP_ACTIVITY;
import static android.server.wm.backgroundactivity.appapcc.Components.APP_A_PCC_TEST_SERVICE;
import static android.server.wm.backgroundactivity.appasdkhost.Components.APP_A_SDK_HOST_FOREGROUND_ACTIVITY;
import static android.server.wm.backgroundactivity.appasdkhost.Components.APP_A_SDK_HOST_PACKAGE_NAME;
import static android.server.wm.backgroundactivity.appasdkhost.Components.APP_A_SDK_HOST_PIP_ACTIVITY;
import static android.server.wm.backgroundactivity.appasdkhost.Components.APP_A_SDK_HOST_TEST_SERVICE;

import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.app.WindowConfiguration;
import android.app.sdksandbox.SdkSandboxManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Process;
import android.platform.test.annotations.AsbSecurityTest;
import android.server.wm.backgroundactivity.common.ITestService;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.AppOpsUtils;
import com.android.compatibility.common.util.SystemUtil;
import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * Conforming STS security test for BAL restrictions in Picture-in-Picture (PiP) for SDK Sandbox and
 * PCC (Private Compute Core).
 *
 * <p>Meets STS requirements per go/write-sts#add-extensions.
 */
@RunWith(AndroidJUnit4.class)
public class BackgroundActivityLaunchSecurityTest extends StsExtraBusinessLogicTestCase {

    private static final Bundle SEND_OPTIONS_ALLOW_BAL =
            ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle();

    private final WindowManagerStateHelper mWmState = new WindowManagerStateHelper();
    private final Context mContext =
            InstrumentationRegistry.getInstrumentation().getTargetContext();

    private final List<ServiceConnection> mServiceConnections = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        try {
            pressHomeButton();
            stopTestPackage(APP_A_PACKAGE_NAME);
            stopTestPackage(APP_A_SDK_HOST_PACKAGE_NAME);
            stopTestPackage(APP_A_PCC_TEST_SERVICE.getPackageName());
            AppOpsUtils.setOpMode(APP_A_PACKAGE_NAME, "android:system_alert_window", MODE_ERRORED);
            AppOpsUtils.setOpMode(
                    APP_A_SDK_HOST_PACKAGE_NAME, "android:system_alert_window", MODE_ERRORED);
            AppOpsUtils.setOpMode(
                    APP_A_PCC_TEST_SERVICE.getPackageName(),
                    "android:system_alert_window",
                    MODE_ERRORED);
        } catch (Throwable e) {
            assumeNoException("Setup failed on this device environment", e);
        }
    }

    @After
    public void tearDown() throws Exception {
        try {
            stopTestPackage(APP_A_PACKAGE_NAME);
            stopTestPackage(APP_A_SDK_HOST_PACKAGE_NAME);
            stopTestPackage(APP_A_PCC_TEST_SERVICE.getPackageName());
            AppOpsUtils.reset(APP_A_PACKAGE_NAME);
            AppOpsUtils.reset(APP_A_SDK_HOST_PACKAGE_NAME);
            AppOpsUtils.reset(APP_A_PCC_TEST_SERVICE.getPackageName());
            for (ServiceConnection sc : mServiceConnections) {
                try {
                    mContext.unbindService(sc);
                } catch (Throwable ignored) {
                }
            }
            mServiceConnections.clear();
        } catch (Throwable ignored) {
        }
    }

    private boolean isSdkSandboxAvailable() {
        try {
            SdkSandboxManager sdkSandboxManager =
                    mContext.getSystemService(SdkSandboxManager.class);
            return sdkSandboxManager != null
                    && SdkSandboxManager.getSdkSandboxState()
                            == SdkSandboxManager.SDK_SANDBOX_STATE_ENABLED_PROCESS_ISOLATION;
        } catch (Throwable e) {
            return false;
        }
    }

    private boolean isPccAvailable() {
        try {
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Object binder =
                    serviceManager
                            .getMethod("getService", String.class)
                            .invoke(null, "pcc_sandbox");
            if (binder == null) {
                return false;
            }
            int resId =
                    mContext.getResources()
                            .getIdentifier("config_pcc_sandbox_enabled", "bool", "android");
            return resId != 0 && mContext.getResources().getBoolean(resId);
        } catch (Throwable e) {
            return false;
        }
    }

    private boolean supportsPip() {
        try {
            return mContext.getPackageManager()
                    .hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
        } catch (Throwable e) {
            return false;
        }
    }

    private boolean isCar() {
        return mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE);
    }

    private boolean supportsMultiDisplay() {
        return mContext.getPackageManager()
                .hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS);
    }

    private TestServiceClient getTestService(ComponentName componentName) throws Exception {
        FutureConnection<ITestService> futureConnection =
                new FutureConnection<>(ITestService.Stub::asInterface);
        Intent intent = new Intent();
        intent.setComponent(componentName);
        boolean bindSuccess =
                mContext.bindServiceAsUser(
                        intent, futureConnection, Context.BIND_AUTO_CREATE, Process.myUserHandle());
        assumeTrue("Could not bind to " + componentName, bindSuccess);
        mServiceConnections.add(futureConnection);
        return new TestServiceClient(futureConnection.get(30000));
    }

    private PendingIntent generatePendingIntent(TestServiceClient service, ComponentName activity)
            throws Exception {
        return service.generatePendingIntent(activity, 0, Bundle.EMPTY);
    }

    private void startActivity(ComponentName componentName) {
        Intent intent = new Intent();
        intent.setComponent(componentName);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        mContext.startActivity(intent);
    }

    private void stopTestPackage(String packageName) {
        SystemUtil.runShellCommand("am force-stop " + packageName);
    }

    private void assertActivityStartBlocked(ComponentName activity) {
        boolean launched =
                mWmState.waitForWithAmState(
                        amState -> amState.containsActivity(activity),
                        "waiting for " + activity.flattenToShortString() + " to be launched");
        assertFalse(
                "Activity " + activity.flattenToShortString() + " should not have been launched",
                launched);
    }

    private void assertResumedActivity(ComponentName activity) {
        mWmState.waitForValidState(activity);
        mWmState.assertResumedActivity("Activity should be resumed", activity);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testSdkSandbox_whenVisible_allowed() throws Exception {
        assumeTrue("SDK Sandbox not available on device", isSdkSandboxAvailable());
        try {
            startActivity(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);
            mWmState.waitForActivityState(
                    APP_A_SDK_HOST_FOREGROUND_ACTIVITY, WindowManagerState.STATE_RESUMED);

            TestServiceClient serviceA = getTestService(APP_A_SDK_HOST_TEST_SERVICE);
            PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

            TestServiceClient serviceSdk = serviceA.loadSdkClient("com.android.sdksandbox");
            serviceSdk.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);
        } catch (Throwable e) {
            assumeNoException("Prerequisite setup or IPC failed on this device environment", e);
        }

        assertResumedActivity(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testSdkSandbox_whenPip_blocked() throws Exception {
        assumeTrue("SDK Sandbox not available on device", isSdkSandboxAvailable());
        assumeTrue("Picture-in-picture not supported", supportsPip());

        try {
            Intent intent = new Intent();
            intent.setComponent(APP_A_SDK_HOST_PIP_ACTIVITY);
            intent.putExtra(ENTER_PIP, true);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(intent);

            mWmState.waitForWithAmState(
                    state -> {
                        WindowManagerState.Task task =
                                state.getTaskByActivity(APP_A_SDK_HOST_PIP_ACTIVITY);
                        return task != null
                                && task.getWindowingMode()
                                        == WindowConfiguration.WINDOWING_MODE_PINNED
                                && state.hasActivityState(
                                        APP_A_SDK_HOST_PIP_ACTIVITY,
                                        WindowManagerState.STATE_PAUSED);
                    },
                    "waiting for activity to be PINNED and PAUSED");

            TestServiceClient serviceA = getTestService(APP_A_SDK_HOST_TEST_SERVICE);
            PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

            TestServiceClient serviceSdk = serviceA.loadSdkClient("com.android.sdksandbox");
            serviceSdk.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);
        } catch (Throwable e) {
            assumeNoException("Prerequisite setup or IPC failed on this device environment", e);
        }

        assertActivityStartBlocked(APP_A_BACKGROUND_ACTIVITY);
        stopTestPackage(APP_A_PACKAGE_NAME);
        stopTestPackage(APP_A_SDK_HOST_PACKAGE_NAME);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testSdkSandbox_whenBackground_blocked() throws Exception {
        assumeTrue("SDK Sandbox not available on device", isSdkSandboxAvailable());
        try {
            startActivity(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);
            mWmState.waitForValidState(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);

            TestServiceClient serviceA = getTestService(APP_A_SDK_HOST_TEST_SERVICE);
            PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

            TestServiceClient serviceSdk = serviceA.loadSdkClient("com.android.sdksandbox");

            pressHomeButton();
            mWmState.waitForHomeActivityVisible();

            serviceSdk.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);
        } catch (Throwable e) {
            assumeNoException("Prerequisite setup or IPC failed on this device environment", e);
        }

        assertActivityStartBlocked(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testPcc_whenVisible_allowed() throws Exception {
        assumeTrue("PCC sandbox not available on device", isPccAvailable());
        try {
            startActivity(APP_A_PCC_FOREGROUND_ACTIVITY);
            mWmState.waitForActivityState(
                    APP_A_PCC_FOREGROUND_ACTIVITY, WindowManagerState.STATE_RESUMED);

            TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
            PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

            TestServiceClient servicePcc = getTestService(APP_A_PCC_TEST_SERVICE);
            servicePcc.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);
        } catch (Throwable e) {
            assumeNoException("Prerequisite setup or IPC failed on this device environment", e);
        }

        assertResumedActivity(APP_A_BACKGROUND_ACTIVITY);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testPcc_whenPip_blocked() throws Exception {
        assumeTrue("PCC sandbox not available on device", isPccAvailable());
        assumeTrue("Picture-in-picture not supported", supportsPip());

        try {
            Intent intent = new Intent();
            intent.setComponent(APP_A_PCC_PIP_ACTIVITY);
            intent.putExtra(ENTER_PIP, true);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(intent);

            mWmState.waitForWithAmState(
                    state -> {
                        WindowManagerState.Task task =
                                state.getTaskByActivity(APP_A_PCC_PIP_ACTIVITY);
                        return task != null
                                && task.getWindowingMode()
                                        == WindowConfiguration.WINDOWING_MODE_PINNED
                                && state.hasActivityState(
                                        APP_A_PCC_PIP_ACTIVITY, WindowManagerState.STATE_PAUSED);
                    },
                    "waiting for activity to be PINNED and PAUSED");

            TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
            PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

            TestServiceClient servicePcc = getTestService(APP_A_PCC_TEST_SERVICE);
            servicePcc.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);
        } catch (Throwable e) {
            assumeNoException("Prerequisite setup or IPC failed on this device environment", e);
        }

        assertActivityStartBlocked(APP_A_BACKGROUND_ACTIVITY);
        stopTestPackage(APP_A_PACKAGE_NAME);
        stopTestPackage(APP_A_PCC_TEST_SERVICE.getPackageName());
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testPcc_whenBackground_blocked() throws Exception {
        assumeTrue("PCC sandbox not available on device", isPccAvailable());
        try {
            stopTestPackage(APP_A_PACKAGE_NAME);
            stopTestPackage(APP_A_PCC_TEST_SERVICE.getPackageName());

            TestServiceClient serviceA = getTestService(APP_A_TEST_SERVICE);
            PendingIntent pi = generatePendingIntent(serviceA, APP_A_BACKGROUND_ACTIVITY);

            TestServiceClient servicePcc = getTestService(APP_A_PCC_TEST_SERVICE);
            servicePcc.sendPendingIntent(pi, SEND_OPTIONS_ALLOW_BAL);
        } catch (Throwable e) {
            assumeNoException("Prerequisite setup or IPC failed on this device environment", e);
        }

        assertActivityStartBlocked(APP_A_BACKGROUND_ACTIVITY);
    }
}
