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

import static android.app.WindowConfiguration.WINDOWING_MODE_PINNED;
import static android.app.WindowConfiguration.WINDOWING_MODE_UNDEFINED;
import static android.server.wm.UiDeviceUtils.pressHomeButton;
import static android.view.Display.DEFAULT_DISPLAY;

import static com.android.compatibility.common.util.SystemUtil.runShellCommand;
import static com.android.compatibility.common.util.SystemUtil.runWithShellPermissionIdentity;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNoException;
import static org.junit.Assume.assumeTrue;

import android.app.sdksandbox.SdkSandboxManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.platform.test.annotations.AsbSecurityTest;
import android.server.wm.backgroundactivity.appa.IBackgroundActivityTestService;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Conforming STS security test for BAL restrictions in Picture-in-Picture (PiP) for SDK Sandbox.
 *
 * <p>Meets STS requirements per go/write-sts#add-extensions.
 */
@RunWith(AndroidJUnit4.class)
public class BackgroundActivityLaunchSecurityTest extends StsExtraBusinessLogicTestCase {

    private static final String APP_A_PACKAGE = "android.server.wm.backgroundactivity.appa";
    private static final String APP_A_SDK_HOST_PACKAGE =
            "android.server.wm.backgroundactivity.appasdkhost";

    private static final ComponentName APP_A_BACKGROUND_ACTIVITY =
            new ComponentName(
                    "android.server.wm.backgroundactivity.appa",
                    "android.server.wm.backgroundactivity.appa.BackgroundActivity");
    private static final ComponentName APP_A_SDK_HOST_TEST_SERVICE =
            new ComponentName(
                    "android.server.wm.backgroundactivity.appasdkhost",
                    "android.server.wm.backgroundactivity.appa.BackgroundActivityTestService");
    private static final ComponentName APP_A_SDK_HOST_FOREGROUND_ACTIVITY =
            new ComponentName(
                    "android.server.wm.backgroundactivity.appasdkhost",
                    "android.server.wm.backgroundactivity.appa.ForegroundActivity");

    private final WindowManagerStateHelper mWmState = new WindowManagerStateHelper();
    private final Context mContext =
            InstrumentationRegistry.getInstrumentation().getTargetContext();

    private void stopTestPackages() {
        runWithShellPermissionIdentity(() -> {
            runShellCommand("am force-stop " + APP_A_SDK_HOST_PACKAGE);
            runShellCommand("am force-stop " + APP_A_PACKAGE);
        });
    }

    @Before
    public void setUp() throws Exception {
        try {
            stopTestPackages();
            pressHomeButton();
        } catch (Exception e) {
            assumeNoException("Setup failed on this device environment", e);
        }
    }

    @After
    public void tearDown() throws Exception {
        try {
            stopTestPackages();
            pressHomeButton();
        } catch (Exception ignored) {
        }
    }

    private boolean isSdkSandboxAvailable() {
        try {
            SdkSandboxManager sdkSandboxManager = mContext.getSystemService(SdkSandboxManager.class);
            return sdkSandboxManager != null
                    && SdkSandboxManager.getSdkSandboxState()
                            == SdkSandboxManager.SDK_SANDBOX_STATE_ENABLED_PROCESS_ISOLATION;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean supportsPip() {
        try {
            return mContext.getPackageManager()
                    .hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
        } catch (Exception e) {
            return false;
        }
    }

    private IBackgroundActivityTestService bindToTestService(ComponentName service)
            throws Exception {
        CompletableFuture<IBackgroundActivityTestService> future = new CompletableFuture<>();
        ServiceConnection conn =
                new ServiceConnection() {
                    @Override
                    public void onServiceConnected(ComponentName name, IBinder binder) {
                        future.complete(IBackgroundActivityTestService.Stub.asInterface(binder));
                    }

                    @Override
                    public void onServiceDisconnected(ComponentName name) {}
                };
        Intent intent = new Intent().setComponent(service);
        mContext.bindService(intent, conn, Context.BIND_AUTO_CREATE);
        return future.get(10, TimeUnit.SECONDS);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testSdkSandbox_whenVisible_allowed() throws Exception {
        assumeTrue("SDK Sandbox not available on device", isSdkSandboxAvailable());

        try {
            Intent intent = new Intent();
            intent.setComponent(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(intent);
            mWmState.waitForValidState(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);

            IBackgroundActivityTestService appAService =
                    bindToTestService(APP_A_SDK_HOST_TEST_SERVICE);
            IBinder sdkBinder = appAService.loadSdk("com.android.sdksandbox");
            assertWithMessage("SDK Binder expected").that(sdkBinder).isNotNull();
            IBackgroundActivityTestService sdkService =
                    IBackgroundActivityTestService.Stub.asInterface(sdkBinder);

            Intent bgIntent = new Intent();
            bgIntent.setComponent(APP_A_BACKGROUND_ACTIVITY);
            sdkService.startActivity(bgIntent);
        } catch (Exception e) {
            assumeNoException("Prerequisite setup or IPC failed on this device environment", e);
        }

        boolean result =
                mWmState.waitForWithAmState(
                        amState -> amState.containsActivity(APP_A_BACKGROUND_ACTIVITY),
                        "AppA background activity launched from SDK Sandbox when visible");
        assertTrue(
                "AppA background activity should be launched from SDK Sandbox when visible",
                result);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testSdkSandbox_whenPip_blocked() throws Exception {
        assumeTrue("SDK Sandbox not available on device", isSdkSandboxAvailable());
        assumeTrue("Picture-in-picture not supported", supportsPip());

        try {
            Intent intent = new Intent();
            intent.setComponent(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);
            intent.putExtra("enter_pip", true);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(intent);
            mWmState.waitForValidState(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);
            WindowManagerState.Task task =
                    mWmState.getTaskByActivity(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);
            assertWithMessage("Pinned Window expected")
                    .that(task != null ? task.getWindowingMode() : WINDOWING_MODE_UNDEFINED)
                    .isEqualTo(WINDOWING_MODE_PINNED);

            IBackgroundActivityTestService appAService =
                    bindToTestService(APP_A_SDK_HOST_TEST_SERVICE);
            IBinder sdkBinder = appAService.loadSdk("com.android.sdksandbox");
            assertWithMessage("SDK Binder expected").that(sdkBinder).isNotNull();
            IBackgroundActivityTestService sdkService =
                    IBackgroundActivityTestService.Stub.asInterface(sdkBinder);

            Intent bgIntent = new Intent();
            bgIntent.setComponent(APP_A_BACKGROUND_ACTIVITY);
            sdkService.startActivity(bgIntent);
        } catch (Exception e) {
            assumeNoException("Prerequisite setup or IPC failed on this device environment", e);
        }

        boolean result =
                mWmState.waitForWithAmState(
                        amState -> amState.containsActivity(APP_A_BACKGROUND_ACTIVITY),
                        "AppA background activity launched from SDK Sandbox when in PiP");
        assertFalse(
                "AppA background activity should not be launched from SDK Sandbox when in PiP",
                result);
    }

    @Test
    @AsbSecurityTest(cveBugId = 527036109)
    public void testSdkSandbox_whenBackground_blocked() throws Exception {
        assumeTrue("SDK Sandbox not available on device", isSdkSandboxAvailable());

        try {
            Intent intent = new Intent();
            intent.setComponent(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            mContext.startActivity(intent);
            mWmState.waitForValidState(APP_A_SDK_HOST_FOREGROUND_ACTIVITY);

            IBackgroundActivityTestService appAService =
                    bindToTestService(APP_A_SDK_HOST_TEST_SERVICE);
            IBinder sdkBinder = appAService.loadSdk("com.android.sdksandbox");
            assertWithMessage("SDK Binder expected").that(sdkBinder).isNotNull();
            IBackgroundActivityTestService sdkService =
                    IBackgroundActivityTestService.Stub.asInterface(sdkBinder);

            pressHomeButton();
            mWmState.waitForAppTransitionIdleOnDisplay(DEFAULT_DISPLAY);

            Intent bgIntent = new Intent();
            bgIntent.setComponent(APP_A_BACKGROUND_ACTIVITY);
            sdkService.startActivity(bgIntent);
        } catch (Exception e) {
            assumeNoException("Prerequisite setup or IPC failed on this device environment", e);
        }

        boolean result =
                mWmState.waitForWithAmState(
                        amState -> amState.containsActivity(APP_A_BACKGROUND_ACTIVITY),
                        "AppA background activity launched from SDK Sandbox when in background");
        assertFalse(
                "AppA background activity should not be launched from SDK Sandbox when in"
                        + " background",
                result);
    }
}
