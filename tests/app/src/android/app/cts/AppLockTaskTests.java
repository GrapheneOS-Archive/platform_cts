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

package android.app.cts;

import static android.app.cts.CtsAppTestUtils.getAppTask;
import static android.app.cts.CtsAppTestUtils.removeAllAppTasks;
import static android.app.cts.CtsAppTestUtils.waitAndAssertCondition;
import static android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK;
import static android.content.Intent.FLAG_ACTIVITY_NEW_DOCUMENT;
import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;
import static android.content.pm.cts.util.PackageTestUtils.APP_LOCK_SUPPORTED_PACKAGE_NAME;
import static android.content.pm.cts.util.PackageTestUtils.installPackageScoped;
import static android.content.pm.cts.util.PackageTestUtils.setPackageAppLockEnabledScoped;
import static android.server.wm.WindowManagerState.STATE_RESUMED;
import static android.server.wm.WindowManagerState.STATE_STOPPED;

import static com.android.server.biometrics.nano.BiometricServiceStateProto.STATE_SHOWING_DEVICE_CREDENTIAL;

import static org.junit.Assert.assertFalse;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Instrumentation;
import android.app.stubs.MockActivity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.cts.util.AppLockSupportRule;
import android.content.pm.cts.util.RequiresAppLockSupported;
import android.os.SystemClock;
import android.platform.test.annotations.DisabledOnRavenwood;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.server.biometrics.util.Utils;
import android.server.wm.WindowManagerStateHelper;

import androidx.test.filters.MediumTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.ActivityTestRule;
import androidx.test.runner.AndroidJUnit4;
import androidx.test.uiautomator.UiDevice;

import com.android.compatibility.common.util.ApiTest;
import com.android.sts.common.LockSettingsUtil;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * atest CtsAppTestCases:AppLockTaskTests
 */
@MediumTest
@RunWith(AndroidJUnit4.class)
public class AppLockTaskTests {

    private static final String TAG = AppLockTaskTests.class.getSimpleName();

    private static final long APP_LOCK_PROCESSING_TIME_MS = 100;

    private static final String APP_LOCK_SUPPORTED_APK =
            "/data/local/tmp/cts/apps/CtsAppLockSupportedTestApp.apk";
    private static final String APP_LOCK_SUPPORTED_ACTIVITY_NAME = APP_LOCK_SUPPORTED_PACKAGE_NAME
            + ".MainActivity";
    private static final ComponentName APP_LOCK_SUPPORTED_COMPONENT_NAME =
            new ComponentName(APP_LOCK_SUPPORTED_PACKAGE_NAME, APP_LOCK_SUPPORTED_ACTIVITY_NAME);

    private Instrumentation mInstrumentation;
    private Context mTargetContext;
    private UiDevice mDevice;
    private WindowManagerStateHelper mWmState;

    @Rule
    public final AppLockSupportRule mAppLockSupportRule = new AppLockSupportRule();

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule
    public ActivityTestRule<MockActivity> mActivityRule = new ActivityTestRule<MockActivity>(
            MockActivity.class, false /* initialTouchMode */, false /* launchActivity */) {
                @Override
                public Intent getActivityIntent() {
                    Intent intent = new Intent();
                    intent.setFlags(FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_NEW_DOCUMENT
                            | FLAG_ACTIVITY_MULTIPLE_TASK);
                    return intent;
                }
            };

    @Before
    public void setUp() throws Exception {
        mInstrumentation = InstrumentationRegistry.getInstrumentation();
        mTargetContext = mInstrumentation.getTargetContext();
        mDevice = UiDevice.getInstance(mInstrumentation);
        mWmState = new WindowManagerStateHelper();
        removeAllAppTasks(mTargetContext);
    }

    @Test
    @DisabledOnRavenwood(blockedBy = PackageManager.class)
    @RequiresAppLockSupported
    @RequiresFlagsEnabled({
        android.security.Flags.FLAG_APP_LOCK_APIS,
        android.security.Flags.FLAG_APP_LOCK_CORE
    })
    @ApiTest(apis = "android.app.ActivityManager.AppTask#moveToFront")
    public void testTaskLockedByAppLock() throws Exception {
        // Start activity a of App A.
        final Activity a = mActivityRule.launchActivity(null);
        final String packageName = a.getPackageName();
        final ActivityManager.AppTask task = getAppTask(mTargetContext, a);

        mDevice.pressHome();
        mWmState.waitForActivityState(a.getComponentName(), STATE_STOPPED);

        // Enable App Lock to App A.
        try (AutoCloseable withLockScreen = new LockSettingsUtil(mTargetContext).withLockScreen();
                AutoCloseable withAppLock = setPackageAppLockEnabledScoped(packageName,
                        mTargetContext.getPackageManager())) {
            // Verify, with App Lock enabled to App A, biometric authentication should be
            // required for activity a of App A, when the task is moved to the front.
            // A brief delay is needed to ensure the App Lock state is propagated from the package
            // manager to the system before bringing the task to the front.
            SystemClock.sleep(APP_LOCK_PROCESSING_TIME_MS);
            task.moveToFront();
            waitAndAssertCondition(this::isBiometricPromptShowing, "Biometric prompt should be"
                    + " shown for the authentication");

            // Verify that activity a does not start even after dismissing the prompt.
            mDevice.pressBack();
            waitAndAssertCondition(() -> !isBiometricPromptShowing(),
                    "Biometric prompt should be dismissed");
            mWmState.computeState(a.getComponentName());
            mWmState.assertNotResumedActivity("Activity A should not be resumed",
                    a.getComponentName());
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = PackageManager.class)
    @RequiresAppLockSupported
    @RequiresFlagsEnabled({
        android.security.Flags.FLAG_APP_LOCK_APIS,
        android.security.Flags.FLAG_APP_LOCK_CORE
    })
    @ApiTest(apis = {
            "android.app.ActivityManager.AppTask#moveToFront",
            "android.app.ActivityManager.AppTask#startActivity"
    })
    public void testTopActivityLockedByAppLock() throws Exception {
        try (AutoCloseable withAppLockSupportedApp = installPackageScoped(APP_LOCK_SUPPORTED_APK,
                APP_LOCK_SUPPORTED_PACKAGE_NAME)) {
            // Start activity a of App A.
            final Activity a = mActivityRule.launchActivity(null);
            final ActivityManager.AppTask task = getAppTask(mTargetContext, a);

            // Start activity b of App B on top of activity a in the same task.
            final Intent intentB = new Intent().setComponent(APP_LOCK_SUPPORTED_COMPONENT_NAME);
            task.startActivity(mTargetContext, intentB, null);

            mDevice.pressHome();
            mWmState.waitForActivityState(APP_LOCK_SUPPORTED_COMPONENT_NAME, STATE_STOPPED);

            // Enable App Lock to App B.
            try (AutoCloseable withLockScreen = new LockSettingsUtil(mTargetContext)
                    .withLockScreen();
                    AutoCloseable withAppLock = setPackageAppLockEnabledScoped(
                            APP_LOCK_SUPPORTED_PACKAGE_NAME, mTargetContext.getPackageManager())) {
                // Verify, with App Lock enabled to App B, biometric authentication should be
                // required for activity b of App B, when the task is moved to the front.
                // A brief delay is needed to ensure the App Lock state is propagated from the
                // package manager to the system before bringing the task to the front.
                SystemClock.sleep(APP_LOCK_PROCESSING_TIME_MS);
                task.moveToFront();
                waitAndAssertCondition(this::isBiometricPromptShowing, "Biometric prompt should be"
                        + " shown for the authentication");

                // Verify that activity b does not start even after dismissing the prompt.
                mDevice.pressBack();
                waitAndAssertCondition(() -> !isBiometricPromptShowing(),
                        "Biometric prompt should be dismissed");
                mWmState.computeState(APP_LOCK_SUPPORTED_COMPONENT_NAME);
                mWmState.assertNotResumedActivity("Activity b should not be resumed",
                        APP_LOCK_SUPPORTED_COMPONENT_NAME);
            }
        }
    }

    @Test
    @DisabledOnRavenwood(blockedBy = PackageManager.class)
    @RequiresAppLockSupported
    @RequiresFlagsEnabled({
        android.security.Flags.FLAG_APP_LOCK_APIS,
        android.security.Flags.FLAG_APP_LOCK_CORE
    })
    @ApiTest(apis = {
            "android.app.ActivityManager.AppTask#moveToFront",
            "android.app.ActivityManager.AppTask#startActivity"
    })
    public void testIntermediateActivityLockedByAppLock() throws Exception {
        try (AutoCloseable withAppLockSupportedApp = installPackageScoped(APP_LOCK_SUPPORTED_APK,
                APP_LOCK_SUPPORTED_PACKAGE_NAME)) {
            // Start activity a1 of App A.
            final Activity a1 = mActivityRule.launchActivity(null);
            final ActivityManager.AppTask task = getAppTask(mTargetContext, a1);

            // Start activity b of App B on top of activity a1 in the same task.
            final Intent intentB = new Intent().setComponent(APP_LOCK_SUPPORTED_COMPONENT_NAME);
            task.startActivity(mTargetContext, intentB, null);
            mWmState.waitForActivityState(APP_LOCK_SUPPORTED_COMPONENT_NAME, STATE_RESUMED);

            // Launch activity a2 on top of activity b in the same task.
            final Intent intentA2 = new Intent(mTargetContext, MockActivity.class);
            task.startActivity(mTargetContext, intentA2, null);

            // Wait for activity b to be stopped to ensure activity a2 has fully launched and taken
            // over the foreground before navigating away.
            mWmState.waitForActivityState(APP_LOCK_SUPPORTED_COMPONENT_NAME, STATE_STOPPED);

            mDevice.pressHome();
            mWmState.waitForHomeActivityVisible();

            // Enable App Lock to App B.
            try (AutoCloseable withLockScreen = new LockSettingsUtil(mTargetContext)
                    .withLockScreen();
                    AutoCloseable withAppLock = setPackageAppLockEnabledScoped(
                            APP_LOCK_SUPPORTED_PACKAGE_NAME, mTargetContext.getPackageManager())) {
                // Verify, with App Lock enabled to App B, biometric authentication should not be
                // required for activity a2 of App A, when the task is moved to the front.
                // A brief delay is needed to ensure the App Lock state is propagated from the
                // package manager to the system before bringing the task to the front.
                SystemClock.sleep(APP_LOCK_PROCESSING_TIME_MS);
                task.moveToFront();
                final ComponentName activityA2 = new ComponentName(mTargetContext,
                        MockActivity.class);
                mWmState.computeState(activityA2);
                mWmState.assertResumedActivity("Activity a2 should be resumed", activityA2);
                assertFalse("Biometric prompt should not be shown for App A",
                        isBiometricPromptShowing());

                // Verify that biometric prompt is shown for activity b of App B when activity a2
                // is dismissed.
                mDevice.pressBack();
                waitAndAssertCondition(this::isBiometricPromptShowing, "Biometric prompt should be"
                        + " shown for App B");

                // Verify that activity b does not start even after dismissing the prompt.
                mDevice.pressBack();
                waitAndAssertCondition(() -> !isBiometricPromptShowing(),
                        "Biometric prompt should be dismissed");
                mWmState.computeState(APP_LOCK_SUPPORTED_COMPONENT_NAME);
                mWmState.assertNotResumedActivity("Activity b should not be resumed",
                        APP_LOCK_SUPPORTED_COMPONENT_NAME);
            }
        }
    }

    private boolean isBiometricPromptShowing() {
        try {
            return Utils.getBiometricServiceCurrentState().mState
                    == STATE_SHOWING_DEVICE_CREDENTIAL;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
